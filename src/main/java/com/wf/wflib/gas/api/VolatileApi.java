package com.wf.wflib.gas.api;

import com.wf.wflib.platform.world.Levels;
import com.wf.wflib.gas.sim.GasGrid;
import net.minecraft.util.Mth;



import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.gas.world.DayClimate;
import com.wf.wflib.gas.world.GasSources;
import com.wf.wflib.gas.world.GasStore;
import com.wf.wflib.gas.sim.GasTable;
import com.wf.wflib.gas.rules.GasProperties;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.DoubleSupplier;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;

public final class VolatileApi {
   private static final List<GasSource> SOURCES = new CopyOnWriteArrayList<>();
   private static final List<GasReaction> REACTIONS = new CopyOnWriteArrayList<>();
   private static final List<GasDuct> DUCTS = new CopyOnWriteArrayList<>();
   private static final Map<String, DoubleSupplier> SETTINGS = new ConcurrentHashMap<>();
   private static volatile List<GasSource> sources = List.of();
   private static volatile List<GasReaction> reactions = List.of();
   private static volatile List<GasDuct> ducts = List.of();
   private static volatile GasClimate climate = new DayClimate();
   private static volatile GasWind wind;
   private static final List<LocalHeat> LOCAL_HEAT = new CopyOnWriteArrayList<>();
   private static final List<GasProtection> PROTECTIONS = new CopyOnWriteArrayList<>();
   public static final int MAX_SEARCH_RADIUS = 16;

   private VolatileApi() {
   }

   public static RegisteredGas register(GasType gas) {
      return GasRegistrar.add(checkName(gas.id()), gas, gas.hasCanister());
   }

   public static RegisteredGas register(String name, GasBehavior behavior) {
      return GasRegistrar.add(checkName(name), behavior, false);
   }

   private static String checkName(String name) {
      if (name.indexOf(58) >= 1 && Ids.tryParse(name) != null) {
         return name;
      } else {
         throw new IllegalArgumentException("An id must look like \"mymod:my_gas\" (lowercase), got \"" + name + "\"");
      }
   }

   public static void registerSource(GasSource source) {
      GasTable.checkOpen();
      SOURCES.add(source);
      sources = List.copyOf(SOURCES);
   }

   public static List<GasSource> sources() {
      return sources;
   }

   public static void registerReaction(GasReaction reaction) {
      GasTable.checkOpen();
      REACTIONS.add(reaction);
      reactions = List.copyOf(REACTIONS);
   }

   public static List<GasReaction> reactions() {
      return reactions;
   }

   public static void registerDuct(GasDuct duct) {
      GasTable.checkOpen();
      DUCTS.add(duct);
      ducts = List.copyOf(DUCTS);
   }

   public static List<GasDuct> ducts() {
      return ducts;
   }

   public static void registerSetting(String name, DoubleSupplier value) {
      GasTable.checkOpen();
      if (SETTINGS.putIfAbsent(checkName(name), value) != null) {
         throw new IllegalArgumentException("Setting registered twice: " + name);
      }
   }

   static DoubleSupplier setting(String name) {
      return SETTINGS.get(name);
   }

   static void useDataRules(List<GasSource> dataSources, List<GasReaction> dataReactions, List<GasDuct> dataDucts) {
      ducts = join(DUCTS, dataDucts);
      sources = join(SOURCES, dataSources);
      reactions = join(REACTIONS, dataReactions);
   }

   private static <T> List<T> join(List<T> first, List<T> second) {
      List<T> all = new ArrayList<>(first);
      all.addAll(second);
      return List.copyOf(all);
   }

   private static final List<GasContact> CONTACTS = new CopyOnWriteArrayList<>();

   public static void registerContact(GasContact contact) {
      CONTACTS.add(contact);
   }

   public static List<GasContact> contacts() {
      return CONTACTS;
   }

   /** Fills {@code cells} (packed {@code BlockPos}) with a gas that is gone after {@code duration} ticks. */
   public static void release(ServerLevel level, RegisteredGas gas, long[] cells, int duration) {
      GasStore.of(level).release(GasTable.id(gas.name()), cells, duration);
   }

   /** Blocks of {@code from -> to} lying in gas matching {@code gas}, counted up to {@code enough}. */
   public static double lengthThrough(ServerLevel level, Vec3 from, Vec3 to, Predicate<GasReading.Gas> gas, double enough) {
      return GasReader.lengthThrough(GasStore.of(level).grid, from, to, gas, enough);
   }

   public static void registerProtection(GasProtection protection) {
      GasTable.checkOpen();
      PROTECTIONS.add(protection);
   }

   public static List<GasProtection> protections() {
      return Collections.unmodifiableList(PROTECTIONS);
   }

   public static void useClimate(GasClimate newClimate) {
      climate = Objects.requireNonNull(newClimate);
   }

   public static GasClimate climate() {
      return climate;
   }

   public static void useWind(GasWind newWind) {
      wind = newWind;
   }

   public static GasWind wind() {
      return wind;
   }

   public static Vec3 windAt(ServerLevel level, BlockPos pos) {
      return GasStore.of(level).windOf(pos.getX(), pos.getY(), pos.getZ());
   }

   public static GasAir airAt(Level level, BlockPos pos) {
      return climate.at(level, pos, level.getBrightness(LightLayer.SKY, pos) / 15.0F);
   }

   public static float celsiusAt(ServerLevel level, BlockPos pos) {
      float celsius = airAt(level, pos).celsius() + GasReader.heat(GasStore.of(level).grid, pos.getX(), pos.getY(), pos.getZ());

      for (LocalHeat heat : LOCAL_HEAT) {
         celsius += heat.at(level, pos);
      }

      return celsius;
   }

   public static float gasHeatAt(ServerLevel level, BlockPos pos) {
      return Math.min(GasProperties.maxFeltHeat(), GasReader.heat(GasStore.of(level).grid, pos.getX(), pos.getY(), pos.getZ()));
   }

   public static void addLocalHeat(LocalHeat heat) {
      LOCAL_HEAT.add(Objects.requireNonNull(heat));
   }

   public static List<RegisteredGas> gases() {
      return GasRegistrar.all();
   }

   /** Cheap test ahead of {@link #gasesAt}; false => no gas at either height. */
   public static boolean mayHoldGas(ServerLevel level, double x, double y, double eyeY, double z) {
      GasGrid grid = GasStore.of(level).grid;
      int sx = Mth.floor(x) >> 4;
      int sz = Mth.floor(z) >> 4;
      int low = Mth.floor(y) >> 4;
      int high = Mth.floor(eyeY) >> 4;
      return grid.peek(sx, low, sz) != null || high != low && grid.peek(sx, high, sz) != null;
   }

   public static GasReading gasesAt(ServerLevel level, BlockPos pos) {
      return GasReader.read(GasStore.of(level).grid, pos.getX(), pos.getY(), pos.getZ());
   }

   public static Optional<GasHit> nearestGas(ServerLevel level, BlockPos center, int radius, Predicate<GasHit> condition) {
      checkRadius(radius);
      return GasReader.nearest(GasStore.of(level).grid, center, radius, condition);
   }

   public static List<GasStack> gasIn(ServerLevel level, BlockPos from, BlockPos to) {
      return GasReader.sum(GasStore.of(level).grid, from, to);
   }

   public static List<GasStack> gasIn(ServerLevel level, ChunkPos chunk) {
      return gasIn(
         level, new BlockPos(chunk.getMinBlockX(), Levels.minY(level), chunk.getMinBlockZ()), new BlockPos(chunk.getMaxBlockX(), Levels.maxYExclusive(level), chunk.getMaxBlockZ())
      );
   }

   public static GasHandler cell(ServerLevel level, BlockPos pos) {
      return cell(level, pos, 1.0F);
   }

   public static GasHandler cell(ServerLevel level, BlockPos pos, float maxPressure) {
      return cell(GasStore.of(level), pos.getX(), pos.getY(), pos.getZ(), maxPressure);
   }

   private static GasCell cell(GasStore store, int x, int y, int z, float maxPressure) {
      return new GasCell(store.grid, store, x, y, z, maxPressure);
   }

   public static int emit(ServerLevel level, BlockPos pos, GasStack stack) {
      GasStore store = GasStore.of(level);
      if (GasSources.nearbyGas(store.grid, pos.getX() >> 4, pos.getZ() >> 4, pos.getY()) >= GasProperties.chunkGasCap()) {
         return 0;
      }

      int left = stack.amount();

      for (int rise = 0; rise < 32 && left > 0; rise++) {
         GasCell cell = cell(store, pos.getX(), pos.getY() + rise, pos.getZ(), 1.0F);
         if (!cell.isOpen()) {
            break;
         }

         left -= cell.insert(stack.withAmount(left), false);
      }

      return stack.amount() - left;
   }

   static void checkRadius(int radius) {
      if (radius < 0 || radius > 16) {
         throw new IllegalArgumentException("nearestGas: radius must be between 0 and 16, got " + radius);
      }
   }

   public static ResourceLocation blockId(int gasId) {
      return Ids.parse(GasTable.name(gasId));
   }
}
