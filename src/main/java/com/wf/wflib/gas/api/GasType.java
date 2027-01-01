package com.wf.wflib.gas.api;

import com.wf.wflib.gas.rules.IdList;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public final class GasType implements GasBehavior {
   private final String id;
   private volatile GasType.Builder values;
   private GasType.Builder launch;

   private GasType(GasType.Builder values) {
      this.id = values.id;
      this.values = values.copy();
   }

   public GasType.Builder toBuilder() {
      return this.values.copy();
   }

   void edit(GasType.Builder edited) {
      this.values = edited.copy();
   }

   public void rememberLaunch() {
      this.launch = this.values;
   }

   GasType.Builder launchValues() {
      return (this.launch == null ? this.values : this.launch).copy();
   }

   public static GasType.Builder builder(String id) {
      return new GasType.Builder(id);
   }

   public String id() {
      return this.id;
   }

   public boolean hasCanister() {
      return this.values.canister;
   }

   @Override
   public String displayName() {
      return this.values.name;
   }

   @Override
   public boolean nameWins() {
      return this.values.nameWins;
   }

   @Override
   public GasLook look() {
      return this.values.look;
   }

   @Override
   public float density() {
      return this.values.density;
   }

   @Override
   public boolean breathable() {
      return this.values.breathable;
   }

   @Override
   public float toxicity() {
      return this.values.toxicity;
   }

   @Override
   public boolean flammable() {
      return this.values.flammable;
   }

   @Override
   public float explosive() {
      return this.values.explosive;
   }

   @Override
   public float lethality() {
      return this.values.lethality;
   }

   @Override
   public float cohesion() {
      return this.values.cohesion;
   }

   @Override
   public boolean filterable() {
      return this.values.filterable;
   }

   @Override
   public float openSkyDispersal() {
      return this.values.openSkyDispersal;
   }

   @Override
   public float airFade() {
      return this.values.airFade;
   }

   @Override
   public GasEvaporation evaporation() {
      return this.values.evaporation;
   }

   @Override
   public float smotherRatio() {
      return this.values.smotherRatio < 0.0F ? GasBehavior.super.smotherRatio() : this.values.smotherRatio;
   }

   @Override
   public IdList entities() {
      return this.values.entities;
   }

   @Override
   public boolean dangerous() {
      return this.values.dangerous == null ? GasBehavior.super.dangerous() : this.values.dangerous;
   }

   @Override
   public List<GasEffect> effects() {
      return this.values.effects;
   }

   @Override
   public GasPockets pockets() {
      return this.values.pockets;
   }

   @Override
   public String fluid() {
      return this.values.fluid;
   }

   @Override
   public BirdReaction birdReaction() {
      return this.values.birdReaction == null ? GasBehavior.super.birdReaction() : this.values.birdReaction;
   }

   public int fingerprint() {
      StringBuilder s = new StringBuilder();
      GasLook look = this.look();
      s.append(this.displayName()).append('|').append(this.nameWins()).append('|');
      if (look != null) {
         number(s, look.red(), look.green(), look.blue(), look.opacity(), look.fogRed(), look.fogGreen(), look.fogBlue(), look.fullAt());
      }

      s.append('|');
      number(
         s, this.density(), this.toxicity(), this.explosive(), this.lethality(), this.cohesion(), this.openSkyDispersal(), this.airFade(), this.smotherRatio()
      );
      s.append(this.evaporation()).append('|');
      s.append(this.breathable()).append(this.flammable()).append(this.filterable()).append(this.pockets());
      s.append('|').append(this.entities()).append(this.dangerous()).append(this.effects());
      BirdReaction bird = this.birdReaction();
      s.append('|').append(this.fluid()).append('|').append(bird.kind()).append(bird.seconds()).append(',').append(bird.senseRadius()).append(',');
      number(s, bird.panicAt());
      return s.toString().hashCode();
   }

   private static void number(StringBuilder s, float... values) {
      for (float value : values) {
         s.append(Integer.toHexString(Float.floatToIntBits(value))).append(',');
      }
   }

   @Override
   public String toString() {
      return "GasType[" + this.id + "]";
   }

   public static final class Builder {
      private final String id;
      private GasLook look = GasLook.DEFAULT;
      private float density = 1.0F;
      private boolean breathable = true;
      private float toxicity;
      private boolean flammable;
      private float explosive;
      private float lethality;
      private float cohesion;
      private boolean filterable;
      private float openSkyDispersal;
      private float airFade;
      private GasEvaporation evaporation;
      private float smotherRatio = -1.0F;
      private List<GasEffect> effects = List.of();
      private IdList entities = IdList.ANY;
      private Boolean dangerous;
      private GasPockets pockets = GasPockets.NONE;
      private BirdReaction birdReaction;
      private String name;
      private boolean nameWins;
      private boolean canister;
      private String fluid;

      private Builder(String id) {
         this.id = id;
      }

      private GasType.Builder copy() {
         GasType.Builder b = new GasType.Builder(this.id);
         b.look = this.look;
         b.density = this.density;
         b.breathable = this.breathable;
         b.toxicity = this.toxicity;
         b.flammable = this.flammable;
         b.explosive = this.explosive;
         b.lethality = this.lethality;
         b.cohesion = this.cohesion;
         b.filterable = this.filterable;
         b.openSkyDispersal = this.openSkyDispersal;
         b.airFade = this.airFade;
         b.evaporation = this.evaporation;
         b.smotherRatio = this.smotherRatio;
         b.effects = this.effects;
         b.entities = this.entities;
         b.dangerous = this.dangerous;
         b.pockets = this.pockets;
         b.birdReaction = this.birdReaction;
         b.name = this.name;
         b.nameWins = this.nameWins;
         b.canister = this.canister;
         b.fluid = this.fluid;
         return b;
      }

      GasLook look() {
         return this.look;
      }

      GasType.Builder breathable(boolean breathable) {
         this.breathable = breathable;
         return this;
      }

      GasType.Builder flammable(boolean flammable) {
         this.flammable = flammable;
         return this;
      }

      GasType.Builder filterable(boolean filterable) {
         this.filterable = filterable;
         return this;
      }

      GasType.Builder canister(boolean canister) {
         this.canister = canister;
         return this;
      }

      GasType.Builder effects(List<GasEffect> effects) {
         this.effects = List.copyOf(effects);
         return this;
      }

      GasType.Builder entities(IdList entities) {
         this.entities = entities;
         return this;
      }

      GasType.Builder fixedName(String name) {
         this.name = name;
         this.nameWins = true;
         return this;
      }

      public GasType.Builder name(String name) {
         this.name = name;
         return this;
      }

      public GasType.Builder canister() {
         this.canister = true;
         return this;
      }

      public GasType.Builder fluid() {
         this.fluid = this.id;
         return this;
      }

      public GasType.Builder fluid(String fluid) {
         this.fluid = fluid;
         return this;
      }

      public GasType.Builder look(GasLook look) {
         this.look = look;
         return this;
      }

      public GasType.Builder invisible() {
         this.look = null;
         return this;
      }

      public GasType.Builder density(float density) {
         this.density = density;
         return this;
      }

      public GasType.Builder unbreathable() {
         this.breathable = false;
         return this;
      }

      public GasType.Builder toxicity(float toxicity) {
         this.toxicity = toxicity;
         return this;
      }

      public GasType.Builder flammable() {
         this.flammable = true;
         return this;
      }

      public GasType.Builder explosive(float explosive) {
         this.explosive = explosive;
         return this;
      }

      public GasType.Builder lethality(float lethality) {
         this.lethality = lethality;
         return this;
      }

      public GasType.Builder cohesion(float cohesion) {
         this.cohesion = cohesion;
         return this;
      }

      public GasType.Builder filterable() {
         this.filterable = true;
         return this;
      }

      public GasType.Builder openSkyDispersal(float fraction) {
         this.openSkyDispersal = fraction;
         return this;
      }

      public GasType.Builder airFade(float fraction) {
         this.airFade = fraction;
         return this;
      }

      public GasType.Builder evaporates(GasEvaporation evaporation) {
         this.evaporation = evaporation;
         return this;
      }

      public GasType.Builder smothers(float minRatio) {
         this.smotherRatio = minRatio;
         return this;
      }

      public GasType.Builder entities(String... entities) {
         return this.entities(IdList.of(entities));
      }

      public GasType.Builder effect(GasEffect effect) {
         List<GasEffect> more = new ArrayList<>(this.effects);
         more.add(effect);
         return this.effects(more);
      }

      public GasType.Builder dangerous(boolean dangerous) {
         this.dangerous = dangerous;
         return this;
      }

      public GasType.Builder pockets(int sealedWeight, int openWeight) {
         return this.pockets(GasPockets.of(sealedWeight, openWeight));
      }

      public GasType.Builder pockets(GasPockets pockets) {
         this.pockets = Objects.requireNonNull(pockets);
         return this;
      }

      public GasType.Builder bird(BirdReaction reaction) {
         this.birdReaction = Objects.requireNonNull(reaction);
         return this;
      }

      public GasType build() {
         return new GasType(this);
      }
   }
}
