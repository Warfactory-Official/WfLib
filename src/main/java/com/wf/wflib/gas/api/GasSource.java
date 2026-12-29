package com.wf.wflib.gas.api;

import com.wf.wflib.gas.sim.GasTable;
import com.wf.wflib.gas.rules.IdList;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.function.UnaryOperator;

public final class GasSource {
   public static final int MAX_HEIGHT = 16;
   private final GasSource.Kind kind;
   private final IdList from;
   private String gas = "";
   private IntSupplier volume = () -> 0;
   private IntSupplier heat = () -> 0;
   private boolean needsSky;
   private GasWhen when = GasWhen.ALWAYS;
   private float fill = 1.0F;
   private int height = 1;
   private float cover = 1.0F;
   private List<GasSource.Day> days = List.of();
   private int gasId = -1;

   private GasSource(GasSource.Kind kind, IdList from) {
      this.kind = kind;
      this.from = from;
   }

   static GasSource of(GasSource.Kind kind, IdList from) {
      return new GasSource(kind, from);
   }

   private GasSource with(Consumer<GasSource> change) {
      GasSource copy = new GasSource(this.kind, this.from);
      copy.gas = this.gas;
      copy.volume = this.volume;
      copy.heat = this.heat;
      copy.needsSky = this.needsSky;
      copy.when = this.when;
      copy.fill = this.fill;
      copy.height = this.height;
      copy.cover = this.cover;
      copy.days = this.days;
      change.accept(copy);
      return copy;
   }

   public static GasSource block(String... blocks) {
      return of(GasSource.Kind.BLOCK, IdList.ofBlocks(blocks));
   }

   public static GasSource burner(String... blocks) {
      return of(GasSource.Kind.BURNER, IdList.ofBlocks(blocks));
   }

   public static GasSource fire(String... fuel) {
      return of(GasSource.Kind.FIRE, IdList.ofBlocks(fuel));
   }

   public static GasSource fluid(String... fluids) {
      return of(GasSource.Kind.FLUID, IdList.of(fluids));
   }

   public static GasSource surface(String... blocks) {
      return of(GasSource.Kind.SURFACE, IdList.ofBlocks(blocks));
   }

   public GasSource gas(String gas) {
      return this.with(source -> source.gas = gas);
   }

   public GasSource volume(int volume) {
      return this.volume(() -> volume);
   }

   public GasSource volume(IntSupplier volume) {
      return this.with(source -> source.volume = volume);
   }

   public GasSource celsius(int celsius) {
      int degrees = Math.max(0, celsius - 20);
      return this.heat(() -> degrees);
   }

   public GasSource heat(IntSupplier heat) {
      return this.with(source -> source.heat = heat);
   }

   public GasSource needsSky() {
      return this.with(source -> source.needsSky = true);
   }

   public GasSource when(GasWhen when) {
      return this.with(source -> source.when = when);
   }

   public GasSource fill(float fill) {
      return this.with(source -> source.fill = fill);
   }

   public GasSource height(int blocks) {
      return this.with(source -> source.height = Math.max(1, Math.min(16, blocks)));
   }

   public GasSource cover(float cover) {
      return this.with(source -> source.cover = cover);
   }

   public GasSource day(float weight, float rainWeight, UnaryOperator<GasSource> change) {
      if (weight >= 0.0F && rainWeight >= 0.0F) {
         GasSource.Day day = new GasSource.Day(weight, rainWeight, change.apply(this.with(source -> source.days = List.of())));
         return this.with(source -> {
            source.days = new ArrayList<>(this.days);
            source.days.add(day);
         });
      } else {
         throw new IllegalArgumentException("Day weights cannot be negative: " + weight + ", " + rainWeight);
      }
   }

   public List<GasSource.Day> days() {
      return Collections.unmodifiableList(this.days);
   }

   public GasSource today(long worldSeed, long dayTime, boolean afterRain) {
      double left = this.when.draw(worldSeed, dayTime, this.gas, afterRain);
      if (!(left < 0.0) && !this.days.isEmpty()) {
         double total = 0.0;

         for (GasSource.Day day : this.days) {
            total += afterRain ? day.rainWeight() : day.weight();
         }

         left *= total;

         for (GasSource.Day day : this.days) {
            left -= afterRain ? day.rainWeight() : day.weight();
            if (left < 0.0) {
               return day.source();
            }
         }

         return null;
      } else {
         return left < 0.0 ? null : this;
      }
   }

   public GasSource.Kind kind() {
      return this.kind;
   }

   public IdList from() {
      return this.from;
   }

   public String gas() {
      return this.gas;
   }

   public int volume() {
      return this.volume.getAsInt();
   }

   public int heat() {
      return this.heat.getAsInt();
   }

   public boolean onlyWithSky() {
      return this.needsSky;
   }

   public GasWhen when() {
      return this.when;
   }

   public float fill() {
      return this.fill;
   }

   public int height() {
      return this.height;
   }

   public float cover() {
      return this.cover;
   }

   public int gasId() {
      if (this.gasId <= 0) {
         this.gasId = GasTable.id(this.gas);
      }

      return this.gasId;
   }

   public record Day(float weight, float rainWeight, GasSource source) {
   }

   public enum Kind {
      BLOCK,
      BURNER,
      FIRE,
      FLUID,
      SURFACE;
   }
}
