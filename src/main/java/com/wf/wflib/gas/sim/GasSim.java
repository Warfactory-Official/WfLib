package com.wf.wflib.gas.sim;

import com.wf.wflib.gas.api.GasBehavior;
import com.wf.wflib.gas.api.GasEvaporation;
import com.wf.wflib.gas.rules.GasProperties;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

public final class GasSim {
   private static final int MAX_BACKOFF = 20;
   private static final int EVAPORATION_CYCLES = 8;
   private static final int BURN_RATE = 60;
   private static final int MAX_DECOR_SKIP = 3;
   private static final int ATTRACT_SEARCH_RANGE = 6;
   private static final int ATTRACT_MAX_VISITS = 128;
   private static final long NONE = Long.MIN_VALUE;
   private static final float MIX_RATE = 0.125F;
   private static final int BURN_HEAT = 600;
   private static final int BURN_WARMING = 40;
   private static final int DEFLAGRATION_CELLS = 2048;
   private static final int HEAT_REST = 10;
   private static final int HEAT_SHARE_DIVISOR = 16;
   private static final float NEUTRAL_BAND = 0.02F;
   private static final int LEAK_SOUND_TICKS = 20;
   private static final float LEAK_SOUND_MIN_RATIO = 1.1F;
   private static final int STRONG_FLOW = 150;
   private static final float FAST_RELIEF_RATIO = 3.0F;
   private static final int FAST_RELIEF_PASSES = 4;
   private static final float MAX_JET_RATIO = 5.0F;
   private static final float JET_MIN_RATIO = 2.0F;
   private static final int BURST_TICKS = 20;
   private static final float BURST_BOOST = 2.0F;
   private static final float BREEZE_MAX_RATIO = 1.5F;
   private static final float WIND_MAX_RATIO = 3.0F;
   private static final int DOWN = 0;
   private static final int UP = 1;
   private static final int NORTH = 2;
   private static final int SOUTH = 3;
   private static final int WEST = 4;
   private static final int EAST = 5;
   private static final Comparator<GasSection> DOWNWIND_FIRST = Comparator.<GasSection>comparingInt(section -> section.downwind).reversed();
   private static final int[] DX = new int[]{0, 0, 0, 0, -1, 1};
   private static final int[] DY = new int[]{-1, 1, 0, 0, 0, 0};
   private static final int[] DZ = new int[]{0, 0, -1, 1, 0, 0};
   private static final int[] HORIZONTAL = new int[]{2, 5, 3, 4};
   private static final byte NO_STEP = -1;
   private final GasGrid grid;
   private final GasWorld world;
   private final Random random;
   private final LongArrayFIFOQueue bfsQueue = new LongArrayFIFOQueue();
   private final Long2ByteOpenHashMap bfsFirstStep = new Long2ByteOpenHashMap();
   private final long[] spreadAir = new long[6];
   private final long[] spreadGas = new long[6];
   private final int[] spreadGasDiff = new int[6];
   private final int[] spreadGasRoom = new int[6];
   private GasSection[] sectionBuffer = new GasSection[32];
   private GasSection sec;
   private int slot;
   private int x;
   private int y;
   private int z;
   private int gas;
   private GasBehavior behavior;
   private int amount;
   private int heat;
   private float density;
   private long cycle;
   private float windSpeed;
   private final List<GasSection> windy = new ArrayList<>();
   private double driftX;
   private double driftZ;
   private double nextDriftX;
   private double nextDriftZ;
   private int[] blown = new int[64];
   private int[] blownSorted = new int[64];
   private final int[] blownStart = new int[257];

   public GasSim(GasGrid grid, GasWorld world, Random random) {
      this.grid = grid;
      this.world = world;
      this.random = random;
      grid.world = world;
   }

   private static long pack(int x, int y, int z) {
      return (x & 67108863L) << 38 | (z & 67108863L) << 12 | y & 4095L;
   }

   private static int unpackX(long pos) {
      return (int)(pos >> 38);
   }

   private static int unpackY(long pos) {
      return (int)(pos << 52 >> 52);
   }

   private static int unpackZ(long pos) {
      return (int)(pos << 26 >> 38);
   }

   public void tickColumn(GasGrid.Column column, long cycleIndex) {
      this.tickColumn0(column, cycleIndex);
      this.grid.expiry = 0;
   }

   private void tickColumn0(GasGrid.Column column, long cycleIndex) {
      int sections = column.sections.size();
      if (sections != 0) {
         if (this.sectionBuffer.length < sections) {
            this.sectionBuffer = new GasSection[sections * 2];
         }

         int filled = 0;
         ObjectIterator s = column.sections.values().iterator();

         while (s.hasNext()) {
            GasSection section = (GasSection)s.next();
            this.sectionBuffer[filled++] = section;
         }

         this.cycle = cycleIndex;

         for (int sx = 0; sx < filled; sx++) {
            GasSection section = this.sectionBuffer[sx];
            this.windSpeed = -1.0F;

            for (int i = section.count - 1; i >= 0; i--) {
               if (i < section.count) {
                  this.processCell(section, i);
               }
            }

            this.sectionBuffer[sx] = null;
         }
      }
   }

   public void blow(Iterable<GasGrid.Column> columns) {
      this.blow0(columns);
      this.grid.expiry = 0;
   }

   private void blow0(Iterable<GasGrid.Column> columns) {
      this.windy.clear();

      for (GasGrid.Column column : columns) {
         ObjectIterator var4 = column.sections.values().iterator();

         while (var4.hasNext()) {
            GasSection section = (GasSection)var4.next();
            int x = section.sx << 4;
            int y = section.sy << 4;
            int z = section.sz << 4;
            float windX = this.world.windX(x, y, z);
            float windZ = this.world.windZ(x, y, z);
            if (windX != 0.0F || windZ != 0.0F) {
               section.downwind = (int)(section.sx * Math.signum(windX) + section.sz * Math.signum(windZ));
               this.windy.add(section);
            }
         }
      }

      if (!this.windy.isEmpty()) {
         this.windy.sort(DOWNWIND_FIRST);

         for (GasSection section : this.windy) {
            this.blow(section);
         }

         this.windy.clear();
      }
   }

   private void blow(GasSection section) {
      int cornerX = section.sx << 4;
      int cornerY = section.sy << 4;
      int cornerZ = section.sz << 4;
      float windX = this.world.windX(cornerX, cornerY, cornerZ);
      float windZ = this.world.windZ(cornerX, cornerY, cornerZ);
      double speed = Math.sqrt(windX * windX + windZ * windZ);
      double blocks = Math.min(1.0, speed * GasProperties.tickInterval() / 20.0) / speed;
      this.driftX = section.driftX;
      this.driftZ = section.driftZ;
      this.nextDriftX = this.grid.driftX = section.driftX += windX * blocks;
      this.nextDriftZ = this.grid.driftZ = section.driftZ += windZ * blocks;
      int found = 0;
      int lastGas = 0;
      boolean moves = false;

      for (int i = 0; i < section.count; i++) {
         if (section.gas[i] != lastGas) {
            lastGas = section.gas[i];
            float share = 1.0F - GasTable.behavior(lastGas).cohesion();
            moves = step(this.driftX, this.nextDriftX, share) != 0 || step(this.driftZ, this.nextDriftZ, share) != 0;
         }

         int cell = section.index[i] & '\uffff';
         if (moves && (section.flags[i] & 1) == 0 && this.world.openToSky(cornerX | cell & 15, cornerY | cell >> 8 & 15, cornerZ | cell >> 4 & 15)) {
            if (found == this.blown.length) {
               this.blown = Arrays.copyOf(this.blown, found * 2);
               this.blownSorted = new int[found * 2];
            }

            this.blown[found++] = cell | lastGas << 12;
         }
      }

      if (found != 0) {
         int flip = (windX > 0.0F ? 15 : 0) | (windZ > 0.0F ? 240 : 0);
         Arrays.fill(this.blownStart, 0);

         for (int i = 0; i < found; i++) {
            this.blownStart[((this.blown[i] ^ flip) & 0xFF) + 1]++;
         }

         for (int i = 0; i < 256; i++) {
            this.blownStart[i + 1] = this.blownStart[i + 1] + this.blownStart[i];
         }

         for (int i = 0; i < found; i++) {
            this.blownSorted[this.blownStart[(this.blown[i] ^ flip) & 0xFF]++] = this.blown[i];
         }

         for (int i = 0; i < found; i++) {
            int s = section.slotOf(this.blownSorted[i] & 4095, this.blownSorted[i] >> 12);
            if (s >= 0) {
               this.load(section, s);
               this.carry();
            }
         }
      }
   }

   private static int step(double before, double after, float share) {
      return (int)(Math.floor(after * share) - Math.floor(before * share));
   }

   private void carry() {
      float share = 1.0F - this.behavior.cohesion();
      int stepX = step(this.driftX, this.nextDriftX, share);
      int stepZ = step(this.driftZ, this.nextDriftZ, share);
      long target = stepX == 0 ? Long.MIN_VALUE : this.resolve(this.x, this.y, this.z, stepX > 0 ? 5 : 4);
      if (stepZ != 0) {
         int dir = stepZ > 0 ? 3 : 2;
         long corner = target == Long.MIN_VALUE
            ? this.resolve(this.x, this.y, this.z, dir)
            : this.resolve(unpackX(target), unpackY(target), unpackZ(target), dir);
         target = corner == Long.MIN_VALUE ? target : corner;
      }

      int volume = this.amount + this.sec.pending[this.slot];
      if (target != Long.MIN_VALUE && volume > 0) {
         int nx = unpackX(target);
         int ny = unpackY(target);
         int nz = unpackZ(target);
         int degrees = (int)Math.max(0L, Math.min(3000L, this.sec.energy(this.slot) / volume));
         if ((nx >> 4 != this.x >> 4 || nz >> 4 != this.z >> 4) && !this.world.simulates(nx >> 4, nz >> 4)) {
            this.removeCurrent();
            this.lost(volume, 0);
         } else {
            int moved = Math.min(volume, this.roomAt(nx, ny, nz));
            if (moved > 0) {
               boolean fresh = this.grid.amountOf(nx, ny, nz, this.gas) == 0;
               this.grid.give(nx, ny, nz, this.gas, moved, degrees);
               if (moved == volume) {
                  this.removeCurrent();
               } else {
                  this.grid.take(this.x, this.y, this.z, this.gas, moved);
               }

               if (fresh) {
                  GasSection to = this.grid.section(nx, ny, nz);
                  to.born[to.slotOf(GasSection.index(nx, ny, nz), this.gas)] = this.grid.tick - 1;
               }
            }
         }
      }
   }

   public void tickPressure(GasGrid.Column column) {
      this.tickPressure0(column);
      this.grid.expiry = 0;
   }

   private void tickPressure0(GasGrid.Column column) {
      int sections = column.sections.size();
      if (this.sectionBuffer.length < sections) {
         this.sectionBuffer = new GasSection[sections * 2];
      }

      int filled = 0;
      ObjectIterator moved = column.sections.values().iterator();

      while (moved.hasNext()) {
         GasSection section = (GasSection)moved.next();
         this.sectionBuffer[filled++] = section;
      }

      boolean movedx = false;

      for (int s = 0; s < filled; s++) {
         GasSection section = this.sectionBuffer[s];

         for (int i = section.count - 1; i >= 0; i--) {
            for (int pass = 0; pass < 4 && i < section.count && this.relievePressure(section, i); pass++) {
               movedx = true;
               if (cellPressure(section, section.index[i] & 65535) < 3.0F * GasProperties.maxAmount()) {
                  break;
               }
            }
         }

         this.sectionBuffer[s] = null;
      }

      column.pressureActive = movedx;
      if (!movedx) {
         ObjectIterator var11 = column.sections.values().iterator();

         while (var11.hasNext()) {
            GasSection section = (GasSection)var11.next();
            section.decompressed = false;
         }
      }
   }

   private boolean relievePressure(GasSection section, int cellSlot) {
      if (section.born[cellSlot] == this.grid.tick) {
         return false;
      }

      int cell = section.index[cellSlot] & '\uffff';
      int before = 0;

      for (int s = section.slotAt(cell); s >= 0; s = section.next[s]) {
         before += section.amount[s] + section.pending[s];
      }

      if (before <= GasProperties.maxAmount()) {
         return false;
      }

      this.load(section, cellSlot);
      if (!this.holdsGas()) {
         return false;
      }

      if (this.amount + section.pending[cellSlot] <= 0) {
         return false;
      }

      this.commitPending(section, cellSlot);
      int total = this.amount + this.othersHere();
      int deadband = equalizeDeadband();
      int receivers = 0;

      for (int d = 0; d < 6; d++) {
         long target = this.resolve(this.x, this.y, this.z, d);
         if (target != Long.MIN_VALUE && total - this.grid.cellTotal(unpackX(target), unpackY(target), unpackZ(target)) > deadband) {
            receivers++;
         }
      }

      if (receivers == 0) {
         this.store();
         return false;
      }

      int excess = total - GasProperties.maxAmount();
      float share = (float)this.amount / total;
      int movedTotal = 0;
      boolean intoOpen = false;

      for (int d = 0; d < 6 && excess > 0 && this.amount > 0; d++) {
         long target = this.resolve(this.x, this.y, this.z, d);
         if (target != Long.MIN_VALUE) {
            int nx = unpackX(target);
            int ny = unpackY(target);
            int nz = unpackZ(target);
            int neighborTotal = this.grid.cellTotal(nx, ny, nz);
            int difference = total - neighborTotal;
            if (difference > deadband) {
               int flow = Math.min(difference / (receivers + 1), excess);
               int moved = Math.min(Math.round(flow * share), this.amount);
               if (moved > 0) {
                  this.give(target, moved);
                  intoOpen |= neighborTotal < GasProperties.maxAmount();
                  this.grid.wake(nx, ny, nz);
                  this.amount -= moved;
                  movedTotal += moved;
                  float push = ((float)total / GasProperties.maxAmount() - 2.0F) / 3.0F;
                  if (push > 0.0F) {
                     float burst = this.grid.tick - this.sec.burstTick < 20 ? 2.0F : 1.0F;
                     this.world.gasJet(this.x, this.y, this.z, DX[d], DY[d], DZ[d], Math.min(1.0F, push) * burst * moved / flow);
                  }
               }

               excess -= flow;
            }
         }
      }

      this.store();
      if (movedTotal <= 0) {
         return false;
      }

      this.sec.streak[this.slot] = 0;
      this.grid.wakeAround(this.x, this.y, this.z);
      this.grid.markChanged(this.sec);
      if (intoOpen || movedTotal >= 150) {
         this.playLeak(total, intoOpen);
      }

      return true;
   }

   private boolean touchesEmptyAir() {
      for (int d = 0; d < 6; d++) {
         int nx = this.x + DX[d];
         int ny = this.y + DY[d];
         int nz = this.z + DZ[d];
         if (this.grid.cellTotal(nx, ny, nz) == 0 && this.world.kind(nx, ny, nz) == 0) {
            return true;
         }
      }

      return false;
   }

   private static int cellPressure(GasSection section, int cell) {
      int total = 0;

      for (int s = section.slotAt(cell); s >= 0; s = section.next[s]) {
         total += section.amount[s] + section.pending[s];
      }

      return total;
   }

   private void playLeak(int total, boolean intoOpen) {
      if (!(total < 1.1F * GasProperties.maxAmount()) && this.grid.tick - this.sec.leakSoundTick >= 20) {
         float ratio = (float)total / GasProperties.maxAmount();
         int open = 0;
         int openMask = 0;

         for (int d = 0; d < 6; d++) {
            if (this.world.kind(this.x + DX[d], this.y + DY[d], this.z + DZ[d]) != 2) {
               open++;
               openMask |= 1 << d;
            }
         }

         boolean corridor = open == 2 && (openMask == 3 || openMask == 12 || openMask == 48);
         if (intoOpen || corridor) {
            this.sec.leakSoundTick = this.grid.tick;
            if (corridor && ratio <= 3.0F) {
               this.world.gasLeak(this.x, this.y, this.z, 2, Math.min(1.0F, (ratio - 1.0F) / 2.0F));
            } else if (ratio <= 1.5F) {
               this.world.gasLeak(this.x, this.y, this.z, 0, (ratio - 1.0F) / 0.5F);
            } else if (ratio <= 3.0F) {
               this.world.gasLeak(this.x, this.y, this.z, 1, (ratio - 1.5F) / 1.5F);
            } else if (!this.sec.decompressed) {
               this.sec.decompressed = true;
               this.sec.burstTick = this.grid.tick;
               this.world.gasLeak(this.x, this.y, this.z, 3, Math.min(1.0F, (ratio - 3.0F) / 2.0F));
            } else {
               this.world.gasLeak(this.x, this.y, this.z, corridor ? 2 : 1, 1.0F);
            }
         }
      }
   }

   private void load(GasSection section, int cellSlot) {
      this.sec = section;
      this.slot = cellSlot;
      int cell = section.index[cellSlot] & '\uffff';
      this.x = section.sx << 4 | cell & 15;
      this.z = section.sz << 4 | cell >> 4 & 15;
      this.y = section.sy << 4 | cell >> 8 & 15;
      this.gas = section.gas[cellSlot];
      this.behavior = GasTable.behavior(this.gas);
      this.amount = section.amount[cellSlot];
      this.heat = section.heat[cellSlot];
      this.grid.expiry = section.expires[cellSlot];
      this.density = effectiveDensity(this.behavior, this.heat);
   }

   private static float effectiveDensity(GasBehavior gasBehavior, int degrees) {
      return degrees <= 0 ? gasBehavior.density() : gasBehavior.density() * 300.0F / (300.0F + degrees);
   }

   private void coolAndShareHeat() {
      int exposed = 0;

      for (int d = 0; d < 6; d++) {
         int nx = this.x + DX[d];
         int ny = this.y + DY[d];
         int nz = this.z + DZ[d];
         GasSection section = this.grid.section(nx, ny, nz);
         int first = section == null ? -1 : section.slot(nx, ny, nz);
         if (first >= 0 && this.opensTo(d)) {
            for (int s = d == 0 ? -1 : first; s >= 0; s = section.next[s]) {
               int difference = this.heat - section.heat[s];
               if (difference > 10) {
                  int shared = difference / 16;
                  section.heat[s] = (short)(section.heat[s] + shared);
                  section.streak[s] = 0;
                  this.heat -= shared;
               }
            }
         } else {
            exposed++;
         }
      }

      float loss = this.heat * Math.max(exposed, 0.5F) / 6.0F / (1 << GasProperties.heatCoolingShift());
      int whole = (int)loss;
      this.heat = this.heat - (whole + (this.random.nextFloat() < loss - whole ? 1 : 0));
      if (this.heat < 10) {
         this.heat = 0;
      }
   }

   private void commitPending(GasSection section, int cellSlot) {
      int pending = section.pending[cellSlot];
      long energy = (long)this.amount * this.heat + section.pendingHeat[cellSlot] + (long)Math.min(0, pending) * this.heat;
      this.amount += pending;
      this.heat = this.amount <= 0 ? 0 : (int)Math.max(0L, Math.min(3000L, energy / this.amount));
      section.pending[cellSlot] = 0;
      section.pendingHeat[cellSlot] = 0L;
      section.heat[cellSlot] = (short)this.heat;
   }

   private void processCell(GasSection section, int cellSlot) {
      int expiry = section.expires[cellSlot];
      if (expiry != 0 && this.grid.tick >= expiry) {
         this.load(section, cellSlot);
         if ((section.flags[cellSlot] & 1) != 0) {
            this.removeFireAbove();
         }

         this.removeCurrent();
         return;
      }

      if (section.born[cellSlot] != this.grid.tick) {
         boolean burning = (section.flags[cellSlot] & 1) != 0;
         int streak = section.streak[cellSlot];
         if (section.pending[cellSlot] != 0
            || burning
            || section.heat[cellSlot] != 0
            || streak <= 0
            || this.cycle % Math.min(streak, 20) == 0L
            || this.cycle % 8L == 0L && GasTable.evaporates(section.gas[cellSlot])) {
            this.load(section, cellSlot);
            if (!this.holdsGas()) {
               this.displaceCurrent();
            } else if (this.world.nearWorldTop(this.y)) {
               this.lost(this.amount + section.pending[cellSlot], 0);
               this.removeCurrent();
            } else {
               if (section.pending[cellSlot] != 0) {
                  this.commitPending(section, cellSlot);
                  if (this.amount <= 0) {
                     if (burning) {
                        this.removeFireAbove();
                     }

                     this.removeCurrent();
                     return;
                  }
               }

               if (this.heat > 0) {
                  this.coolAndShareHeat();
                  section.heat[cellSlot] = (short)this.heat;
               }

               this.density = effectiveDensity(this.behavior, burning ? 0 : this.heat);
               int amountAtStart = this.amount;
               if (this.behavior.flammable()) {
                  if (!burning && this.isExposed() && this.shouldIgnite()) {
                     if (this.igniteCurrent()) {
                        return;
                     }

                     burning = (section.flags[cellSlot] & 1) != 0;
                  }

                  if (burning) {
                     this.burnTick();
                     if (this.amount <= 0) {
                        this.removeFireAbove();
                        this.removeCurrent();
                        return;
                     }
                  }
               }

               if (this.behavior.smotherRatio() > 0.0F && this.amount >= this.behavior.smotherRatio() * GasProperties.maxAmount()) {
                  this.world.smother(this.x, this.y, this.z);
               }

               int beforeWarmth = this.amount;
               boolean evaporating = this.behavior.evaporation() != null && this.evaporate(this.behavior.evaporation());
               if (this.amount != beforeWarmth) {
                  amountAtStart -= beforeWarmth - this.amount;
                  this.grid.markChanged(this.sec);
               }

               if (evaporating && this.amount <= GasProperties.minAmount()) {
                  this.lost(this.amount, 3);
                  if (burning) {
                     this.removeFireAbove();
                  }

                  this.removeCurrent();
               } else {
                  this.spawnParticles();
                  int against = this.density > 1.02F ? 1 : (this.density < 0.98F ? 0 : -1);
                  boolean midFall = false;
                  if (against < 0) {
                     if (this.amount < attractThreshold()) {
                        if (!evaporating) {
                           this.attractToRichest(-1, -1);
                        }
                     } else {
                        if (GasProperties.evenSpreadEnabled()) {
                           this.spreadEvenly(-1, -1);
                        } else {
                           for (int d = 0; d < 6 && this.amount > 0; d++) {
                              this.transferNeutral(d, -1);
                           }
                        }

                        this.mixSideways(-1);
                     }
                  } else {
                     boolean canFall = this.favoredHasRoom(against);
                     if (canFall) {
                        this.transferFavored(against);
                     } else {
                        this.sinkThrough(against);
                     }

                     int period = this.fallPeriod();
                     boolean waitingToFall = canFall && period > 1 && this.cycle % period != 0L;
                     midFall = canFall && period > 1;
                     if (!waitingToFall) {
                        int drainDir = this.findDrainDirection(against);
                        if (this.amount < attractThreshold()) {
                           this.attractToRichest(against, drainDir);
                        } else {
                           boolean anySideHadRoom = false;
                           if (GasProperties.evenSpreadEnabled()) {
                              anySideHadRoom = this.spreadEvenly(against, drainDir);
                           } else {
                              for (int d = 0; d < 6 && this.amount > 0; d++) {
                                 if (d != against && d != (against ^ 1) && this.transferNeutral(d, drainDir)) {
                                    anySideHadRoom = true;
                                 }
                              }
                           }

                           int excess = this.amount + this.othersHere() - GasProperties.maxAmount();
                           if (!anySideHadRoom && excess > 0) {
                              this.transferOverflow(against, excess);
                           }

                           this.mixSideways(against);
                        }
                     }
                  }

                  boolean openSky = this.world.openToSky(this.x, this.y, this.z);
                  if (this.amount >= attractThreshold()
                     || this.dissolved()
                     || !openSky
                     || !(this.behavior.cohesion() <= 0.0F) && !(this.random.nextFloat() >= this.behavior.cohesion())) {
                     if (openSky && this.amount > 0 && this.behavior.openSkyDispersal() > 0.0F) {
                        float loss = this.amount * (1.0F - this.behavior.cohesion()) * this.behavior.openSkyDispersal();
                        int whole = (int)loss;
                        this.lose(whole + (this.random.nextFloat() < loss - whole ? 1 : 0), 0);
                     } else if (this.behavior.airFade() > 0.0F && this.amount > 0 && this.touchesEmptyAir()) {
                        float loss = this.amount * this.behavior.airFade();
                        int whole = (int)loss;
                        this.lose(whole + (this.random.nextFloat() < loss - whole ? 1 : 0), 1);
                     }
                  } else {
                     this.lose(GasProperties.dissipationRate(), 0);
                  }

                  this.store();
                  if (this.amount > GasProperties.minAmount() || this.amount > 0 && this.sharesCellOnly()) {
                     if (this.amount != amountAtStart || this.sec.pending[this.slot] != 0 || (this.sec.flags[this.slot] & 1) != 0 || midFall || this.heat != 0) {
                        this.sec.streak[this.slot] = 0;
                        this.grid.markChanged(this.sec);
                     } else if (this.sec.streak[this.slot] < 127) {
                        this.sec.streak[this.slot]++;
                     }
                  } else {
                     if (this.amount > 0) {
                        this.handOffResidual();
                        this.lost(this.amount, openSky ? 0 : 1);
                     }

                     if ((this.sec.flags[this.slot] & 1) != 0) {
                        this.removeFireAbove();
                     }

                     this.removeCurrent();
                  }
               }
            }
         }
      }
   }

   private boolean evaporate(GasEvaporation evaporation) {
      float loss = this.amount
         * evaporation.lost(
            evaporation.byCooling() ? 0.0F : this.world.airCelsius(this.x, this.y, this.z),
            evaporation.byCooling() ? this.world.airCooledBy(this.x, this.y, this.z) : 0.0F,
            this.windOn(evaporation),
            8 * GasProperties.tickInterval() / 20.0F
         );
      if (loss > 0.0F && this.cycle % 8L == 0L) {
         int whole = (int)loss;
         this.lose(whole + (this.random.nextFloat() < loss - whole ? 1 : 0), 3);
      }

      return loss > 0.0F;
   }

   private float windOn(GasEvaporation evaporation) {
      if (evaporation.windLimit() == Float.POSITIVE_INFINITY) {
         return 0.0F;
      }

      if (this.windSpeed < 0.0F) {
         float windX = this.world.windX(this.x, this.y, this.z);
         float windZ = this.world.windZ(this.x, this.y, this.z);
         this.windSpeed = (float)Math.sqrt(windX * windX + windZ * windZ);
      }

      return this.windSpeed > evaporation.windLimit() && this.world.openToSky(this.x, this.y, this.z) ? this.windSpeed : 0.0F;
   }

   private boolean dissolved() {
      for (int s = this.sec.slotAt(this.sec.index[this.slot] & 65535); s >= 0; s = this.sec.next[s]) {
         if (s != this.slot && this.sec.amount[s] + this.sec.pending[s] > 0 && !GasTable.evaporates(this.sec.gas[s])) {
            return true;
         }
      }

      return false;
   }

   private void lose(int volume, int cause) {
      int gone = Math.min(this.amount, volume);
      this.amount -= gone;
      this.lost(gone, cause);
   }

   private void lost(int volume, int cause) {
      if (volume > 0) {
         this.world.dissipated(this.x, this.y, this.z, this.gas, volume, cause);
      }
   }

   private void store() {
      this.sec.amount[this.slot] = this.amount;
      this.sec.heat[this.slot] = (short)this.heat;
      byte level = GasGrid.level(this.gas, this.amount);
      if (this.sec.shown[this.slot] != level) {
         this.sec.shown[this.slot] = level;
         this.grid.markDirty(this.sec, this.sec.index[this.slot] & 65535);
         this.grid.wakeAround(this.x, this.y, this.z);
      }
   }

   private void removeCurrent() {
      this.grid.remove(this.sec, this.slot, this.x, this.y, this.z);
   }

   private int amountAt(int px, int py, int pz) {
      GasSection section = this.grid.section(px, py, pz);
      if (section == null) {
         return 0;
      }

      int s = section.slotOf(GasSection.index(px, py, pz), this.gas);
      return s < 0 ? 0 : section.amount[s];
   }

   private int totalAt(int px, int py, int pz) {
      return this.grid.amountOf(px, py, pz, this.gas);
   }

   private boolean has(int px, int py, int pz) {
      GasSection section = this.grid.section(px, py, pz);
      return section != null && section.slotOf(GasSection.index(px, py, pz), this.gas) >= 0;
   }

   private int roomAt(int px, int py, int pz) {
      return GasProperties.maxAmount() - this.grid.cellTotal(px, py, pz);
   }

   private boolean sharesCellOnly() {
      return this.othersHere() > 0 && !this.hasSameGasNeighbor();
   }

   private int othersHere() {
      int total = 0;

      for (int s = this.sec.slotAt(this.sec.index[this.slot] & 65535); s >= 0; s = this.sec.next[s]) {
         if (s != this.slot) {
            total += this.sec.amount[s] + this.sec.pending[s];
         }
      }

      return total;
   }

   private static int attractThreshold() {
      return Math.max(GasProperties.minAmount() + 1, GasProperties.maxAmount() / 15);
   }

   private static int equalizeDeadband() {
      return Math.max(1, attractThreshold() / 2);
   }

   private int fallPeriod() {
      return periodFor(Math.abs(this.density - 1.0F));
   }

   private static int periodFor(float densityDifference) {
      float speed = Math.min(1.0F, GasProperties.diffusionRate() * Math.min(1.0F, densityDifference));
      return speed <= 0.0F ? Integer.MAX_VALUE : Math.max(1, Math.round(1.0F / speed));
   }

   private long resolve(int px, int py, int pz, int dir) {
      GasSection from = px == this.x && py == this.y && pz == this.z ? this.sec : this.grid.section(px, py, pz);
      if (from != null && !from.opens(GasSection.index(px, py, pz), dir)) {
         return Long.MIN_VALUE;
      }

      int cx = px + DX[dir];
      int cy = py + DY[dir];
      int cz = pz + DZ[dir];

      for (int steps = 0; steps <= 3; steps++) {
         GasSection occupied = this.grid.section(cx, cy, cz);
         if (occupied != null && occupied.slot(cx, cy, cz) >= 0) {
            return occupied.opens(GasSection.index(cx, cy, cz), dir ^ 1) ? pack(cx, cy, cz) : Long.MIN_VALUE;
         }

         int kind = this.world.kind(cx, cy, cz);
         if (GasWorld.holdsGas(kind)) {
            return GasWorld.opens(kind, dir ^ 1) ? pack(cx, cy, cz) : Long.MIN_VALUE;
         }

         if (kind == 2) {
            return Long.MIN_VALUE;
         }

         cx += DX[dir];
         cy += DY[dir];
         cz += DZ[dir];
      }

      return Long.MIN_VALUE;
   }

   private boolean holdsGas() {
      int kind = this.world.kind(this.x, this.y, this.z);
      int cell = GasSection.index(this.x, this.y, this.z);
      if (this.sec.setKind(cell, kind)) {
         this.grid.markDirty(this.sec, cell);
      }

      return GasWorld.holdsGas(kind);
   }

   private boolean opensTo(int dir) {
      int nx = this.x + DX[dir];
      int ny = this.y + DY[dir];
      int nz = this.z + DZ[dir];
      GasSection next = this.grid.section(nx, ny, nz);
      return this.sec.opens(GasSection.index(this.x, this.y, this.z), dir) && (next == null || next.opens(GasSection.index(nx, ny, nz), dir ^ 1));
   }

   private void give(long target, int volume) {
      this.giveGas(unpackX(target), unpackY(target), unpackZ(target), this.gas, volume, this.heat);
   }

   private void giveGas(int px, int py, int pz, int gasId, int volume, int degrees) {
      GasSection section = this.grid.section(px, py, pz);
      int s = section == null ? -1 : section.slotOf(GasSection.index(px, py, pz), gasId);
      if (s >= 0) {
         section.merge(s, this.grid.expiry);
         section.pending[s] = section.pending[s] + volume;
         section.pendingHeat[s] = section.pendingHeat[s] + (long)volume * degrees;
         this.grid.markChanged(section);
      } else {
         this.grid.add(px, py, pz, gasId, volume, degrees);
      }
   }

   private boolean isExposed() {
      for (int d = 0; d < 6; d++) {
         if (!this.has(this.x + DX[d], this.y + DY[d], this.z + DZ[d])) {
            return true;
         }
      }

      return false;
   }

   public boolean igniteAt(int px, int py, int pz) {
      boolean result = this.igniteAt0(px, py, pz);
      this.grid.expiry = 0;
      return result;
   }

   private boolean igniteAt0(int px, int py, int pz) {
      GasSection section = this.grid.section(px, py, pz);
      if (section == null) {
         return false;
      }

      for (int s = section.slot(px, py, pz); s >= 0; s = section.next[s]) {
         this.load(section, s);
         if (this.behavior.flammable() && this.igniteCurrent()) {
            return true;
         }
      }

      return false;
   }

   private boolean shouldIgnite() {
      float scale = (float)this.heat / GasProperties.autoIgnitionHeat();
      return this.world.ignitionNear(this.x, this.y, this.z, Math.max(1, GasProperties.volatility()))
         ? this.random.nextFloat() < 0.5F + 0.5F * Math.min(1.0F, scale)
         : scale >= 1.0F && this.random.nextFloat() < Math.min(1.0F, 0.1F + scale - 1.0F);
   }

   private boolean igniteCurrent() {
      if ((this.sec.flags[this.slot] & 1) == 0 && this.behavior.flammable()) {
         if (this.behavior.explosive() > 0.0F && this.amount >= GasProperties.explosionThreshold()) {
            this.detonate();
            return true;
         } else {
            this.sec.flags[this.slot] = (byte)(this.sec.flags[this.slot] | 1);
            this.grid.markChanged(this.sec);
            return false;
         }
      } else {
         return false;
      }
   }

   private void detonate() {
      int startX = this.x;
      int startY = this.y;
      int startZ = this.z;
      int startGas = this.gas;
      float explosive = this.behavior.explosive();
      LongOpenHashSet pocket = new LongOpenHashSet();
      LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
      pocket.add(pack(this.x, this.y, this.z));
      queue.enqueue(pack(this.x, this.y, this.z));
      long total = this.amount;

      while (!queue.isEmpty() && pocket.size() < 64) {
         long current = queue.dequeueLong();
         int cx = unpackX(current);
         int cy = unpackY(current);
         int cz = unpackZ(current);

         for (int d = 0; d < 6; d++) {
            int nx = cx + DX[d];
            int ny = cy + DY[d];
            int nz = cz + DZ[d];
            if (this.has(nx, ny, nz) && pocket.add(pack(nx, ny, nz))) {
               queue.enqueue(pack(nx, ny, nz));
               total += this.amountAt(nx, ny, nz);
            }
         }
      }

      LongOpenHashSet lit = new LongOpenHashSet();

      while (!queue.isEmpty() && lit.size() < 2048) {
         long current = queue.dequeueLong();
         int cx = unpackX(current);
         int cy = unpackY(current);
         int cz = unpackZ(current);

         for (int d = 0; d < 6; d++) {
            int nx = cx + DX[d];
            int ny = cy + DY[d];
            int nz = cz + DZ[d];
            long key = pack(nx, ny, nz);
            if (!pocket.contains(key) && this.has(nx, ny, nz) && lit.add(key)) {
               queue.enqueue(key);
               GasSection section = this.grid.section(nx, ny, nz);
               int s = section.slotOf(GasSection.index(nx, ny, nz), startGas);
               section.flags[s] = (byte)(section.flags[s] | 1);
               section.heat[s] = (short)Math.max(section.heat[s], 600);
               section.streak[s] = 0;
               this.grid.markChanged(section);
            }
         }
      }

      int size = pocket.size();
      LongIterator var26 = pocket.iterator();

      while (var26.hasNext()) {
         long position = (Long)var26.next();
         int px = unpackX(position);
         int py = unpackY(position);
         int pz = unpackZ(position);
         GasSection section = this.grid.section(px, py, pz);
         int s = section == null ? -1 : section.slotOf(GasSection.index(px, py, pz), startGas);
         if (s >= 0) {
            this.world.dissipated(px, py, pz, startGas, section.amount[s] + section.pending[s], 2);
            this.grid.remove(section, s, px, py, pz);
         }
      }

      float concentration = Math.min(1.0F, (float)total / (size * GasProperties.maxAmount()));
      float power = explosive * Math.min(8.0F, 1.0F + (float)total / GasProperties.maxAmount()) * concentration;
      this.world.explode(startX, startY, startZ, power);
   }

   private void burnTick() {
      this.lose(60, 2);
      this.heat = Math.max(this.heat, 600);
      this.store();
      int top = this.topOfColumn();
      if (this.grid.gasAt(this.x, top, this.z) == 0 && this.world.kind(this.x, top, this.z) == 0) {
         this.world.placeFire(this.x, top, this.z);
      }

      this.world.smoke(this.x, this.y, this.z);

      for (int d = 0; d < 6; d++) {
         int nx = this.x + DX[d];
         int ny = this.y + DY[d];
         int nz = this.z + DZ[d];
         GasSection section = this.grid.section(nx, ny, nz);
         if (section != null && this.opensTo(d)) {
            for (int s = section.slot(nx, ny, nz); s >= 0; s = section.next[s]) {
               if (section.gas[s] == this.gas) {
                  section.flags[s] = (byte)(section.flags[s] | 1);
               } else {
                  section.heat[s] = (short)Math.min(3000, section.heat[s] + 40);
                  section.streak[s] = 0;
               }
            }
         }
      }
   }

   private int topOfColumn() {
      int current = this.y + 1;

      for (int scanned = 0; scanned < 32 && this.has(this.x, current, this.z); scanned++) {
         current++;
      }

      return current;
   }

   private void removeFireAbove() {
      this.world.removeFire(this.x, this.topOfColumn(), this.z);
   }

   private void handOffResidual() {
      for (int d = 0; d < 6; d++) {
         int nx = this.x + DX[d];
         int ny = this.y + DY[d];
         int nz = this.z + DZ[d];
         GasSection section = this.grid.section(nx, ny, nz);
         int s = section == null ? -1 : section.slotOf(GasSection.index(nx, ny, nz), this.gas);
         if (s >= 0 && this.opensTo(d)) {
            section.pending[s] = section.pending[s] + this.amount;
            section.pendingHeat[s] = section.pendingHeat[s] + (long)this.amount * this.heat;
            this.amount = 0;
            return;
         }
      }
   }

   public void displaceAt(int px, int py, int pz) {
      this.displaceAt0(px, py, pz);
      this.grid.expiry = 0;
   }

   private void displaceAt0(int px, int py, int pz) {
      GasSection section = this.grid.section(px, py, pz);
      if (section != null) {
         for (int s = section.slot(px, py, pz); s >= 0; s = section.slot(px, py, pz)) {
            this.load(section, s);
            this.displaceCurrent();
         }
      }
   }

   private void displaceCurrent() {
      int volume = this.amount + this.sec.pending[this.slot];
      int cx = this.x;
      int cy = this.y;
      int cz = this.z;
      int gasId = this.gas;
      this.removeCurrent();
      this.gas = gasId;
      this.x = cx;
      this.y = cy;
      this.z = cz;
      if (volume > 0) {
         long target = this.resolve(cx, cy, cz, 1);

         for (int d = 0; target == Long.MIN_VALUE && d < 6; d++) {
            if (d != 1) {
               target = this.resolve(cx, cy, cz, d);
            }
         }

         if (target != Long.MIN_VALUE) {
            this.give(target, volume);
         } else {
            this.lost(volume, 1);
         }
      }
   }

   private boolean favoredHasRoom(int against) {
      if (this.amount <= 0) {
         return false;
      }

      long target = this.resolve(this.x, this.y, this.z, against ^ 1);
      return target != Long.MIN_VALUE && this.roomAt(unpackX(target), unpackY(target), unpackZ(target)) > 0;
   }

   private void transferFavored(int against) {
      long target = this.resolve(this.x, this.y, this.z, against ^ 1);
      if (target != Long.MIN_VALUE) {
         int period = this.fallPeriod();
         if (period <= 1 || this.cycle % period == 0L) {
            int room = this.roomAt(unpackX(target), unpackY(target), unpackZ(target));
            int moved = Math.min(room, this.amount);
            if (moved > 0) {
               this.give(target, moved);
               this.amount -= moved;
            }
         }
      }
   }

   private void sinkThrough(int against) {
      if (GasProperties.stratificationEnabled() && this.amount > 0) {
         int favored = against ^ 1;
         long target = this.resolve(this.x, this.y, this.z, favored);
         if (target != Long.MIN_VALUE) {
            int nx = unpackX(target);
            int ny = unpackY(target);
            int nz = unpackZ(target);
            GasSection other = this.grid.section(nx, ny, nz);
            if (other != null) {
               float mine = this.density;

               for (int s = other.slot(nx, ny, nz); s >= 0 && this.amount > 0; s = other.next[s]) {
                  float theirs = effectiveDensity(GasTable.behavior(other.gas[s]), other.heat[s]);
                  if (favored == 0 ? mine > theirs + 0.05F : mine < theirs - 0.05F) {
                     int period = periodFor(Math.abs(mine - theirs));
                     if (period != Integer.MAX_VALUE && (period <= 1 || this.cycle % period == 0L)) {
                        if (other.gas[s] == this.gas) {
                           int theirHeat = other.heat[s];
                           other.heat[s] = (short)this.heat;
                           other.streak[s] = 0;
                           this.heat = theirHeat;
                        } else {
                           this.swap(other, s, nx, ny, nz, Math.min(this.amount, other.amount[s] + other.pending[s]));
                        }
                     }
                  }
               }
            }
         }
      }
   }

   private void swap(GasSection other, int otherSlot, int nx, int ny, int nz, int volume) {
      if (volume > 0) {
         int otherGas = other.gas[otherSlot];
         int otherHeat = other.heat[otherSlot];
         other.pending[otherSlot] = other.pending[otherSlot] - volume;
         other.streak[otherSlot] = 0;
         this.giveGas(nx, ny, nz, this.gas, volume, this.heat);
         this.giveGas(this.x, this.y, this.z, otherGas, volume, otherHeat);
         this.amount -= volume;
         this.grid.markChanged(other);
      }
   }

   private void mixSideways(int against) {
      int deadband = equalizeDeadband();
      int minimum = (this.birthMin() + 1) / 2;

      for (int d = 0; d < 6 && this.amount > 0; d++) {
         if (against < 0 || d != against && d != (against ^ 1)) {
            long target = this.resolve(this.x, this.y, this.z, d);
            if (target != Long.MIN_VALUE) {
               int nx = unpackX(target);
               int ny = unpackY(target);
               int nz = unpackZ(target);
               GasSection other = this.grid.section(nx, ny, nz);
               int first = other == null ? -1 : other.slot(nx, ny, nz);
               if (first >= 0 && (other.next[first] >= 0 || other.gas[first] != this.gas) && this.roomAt(nx, ny, nz) <= 0) {
                  int diff = this.amount - this.totalAt(nx, ny, nz);

                  for (int s = first; s >= 0 && diff > deadband; s = other.next[s]) {
                     if (other.gas[s] != this.gas) {
                        int theirs = other.amount[s] + other.pending[s];
                        int theirDiff = theirs - this.grid.amountOf(this.x, this.y, this.z, other.gas[s]);
                        if (theirDiff > deadband) {
                           int moved = Math.min(Math.round(Math.min(diff, theirDiff) * 0.125F), Math.min(this.amount, theirs));
                           if (moved >= minimum) {
                              this.swap(other, s, nx, ny, nz, moved);
                              diff -= 2 * moved;
                           }
                        }
                     }
                  }
               }
            }
         }
      }
   }

   private void transferOverflow(int against, int overflow) {
      long target = this.resolve(this.x, this.y, this.z, against);
      if (target != Long.MIN_VALUE) {
         int nx = unpackX(target);
         int ny = unpackY(target);
         int nz = unpackZ(target);
         int pressure = (this.amount + this.othersHere() - this.grid.cellTotal(nx, ny, nz)) / 2;
         int moved = Math.min(Math.min(overflow, Math.max(this.roomAt(nx, ny, nz), pressure)), this.amount);
         if (moved > 0) {
            this.give(target, moved);
            this.amount -= moved;
         }
      }
   }

   private boolean transferNeutral(int dir, int drainDir) {
      long target = this.resolve(this.x, this.y, this.z, dir);
      if (target == Long.MIN_VALUE) {
         return false;
      }

      int nx = unpackX(target);
      int ny = unpackY(target);
      int nz = unpackZ(target);
      int neighbor = this.totalAt(nx, ny, nz);
      int room = this.roomAt(nx, ny, nz);
      if (room <= 0) {
         return false;
      }

      if (dir == drainDir) {
         int moved = Math.min(Math.round(Math.min(this.amount, room) * GasProperties.diffusionRate()), Math.min(room, this.amount));
         if (moved > 0) {
            this.give(target, moved);
            this.amount -= moved;
         }

         return true;
      } else if (!this.has(nx, ny, nz)) {
         if (this.amount < this.birthMin()) {
            return true;
         }

         int born = Math.min(this.amount / 2, room);
         this.give(target, born);
         this.amount -= born;
         return true;
      } else {
         int diff = this.amount - neighbor;
         if (diff <= equalizeDeadband()) {
            return true;
         }

         int wanted = Math.round(diff / 2.0F * GasProperties.diffusionRate());
         int moved = Math.min(Math.min(wanted, diff / 2), Math.min(room, this.amount));
         if (moved > 0) {
            this.give(target, moved);
            this.amount -= moved;
         }

         return true;
      }
   }

   private int birthMin() {
      return Math.max(2 * GasProperties.minAmount() + 2, Math.round(2 * attractThreshold() * this.behavior.cohesion()));
   }

   private boolean spreadEvenly(int against, int drainDir) {
      boolean anyRoom = false;
      if (drainDir >= 0 && this.transferNeutral(drainDir, drainDir)) {
         anyRoom = true;
      }

      int airCount = 0;
      int gasCount = 0;
      int deadband = equalizeDeadband();

      for (int d = 0; d < 6; d++) {
         if (d != drainDir && (against < 0 || d != against && d != (against ^ 1))) {
            long target = this.resolve(this.x, this.y, this.z, d);
            if (target != Long.MIN_VALUE) {
               int nx = unpackX(target);
               int ny = unpackY(target);
               int nz = unpackZ(target);
               int neighbor = this.totalAt(nx, ny, nz);
               int room = this.roomAt(nx, ny, nz);
               if (room > 0) {
                  anyRoom = true;
                  if (!this.has(nx, ny, nz)) {
                     this.spreadAir[airCount++] = target;
                  } else if (this.amount - neighbor > deadband) {
                     this.spreadGas[gasCount] = target;
                     this.spreadGasDiff[gasCount] = this.amount - neighbor;
                     this.spreadGasRoom[gasCount] = room;
                     gasCount++;
                  }
               }
            }
         }
      }

      if (this.amount <= 0) {
         return anyRoom;
      }

      for (int i = airCount - 1; i > 0; i--) {
         int j = this.random.nextInt(i + 1);
         long swap = this.spreadAir[i];
         this.spreadAir[i] = this.spreadAir[j];
         this.spreadAir[j] = swap;
      }

      if (GasProperties.proportionalSpreadEnabled()) {
         float chance = Math.min(1.0F, (float)this.amount / GasProperties.maxAmount());
         int kept = 0;

         for (int i = 0; i < airCount; i++) {
            if (this.random.nextFloat() < chance) {
               this.spreadAir[kept++] = this.spreadAir[i];
            }
         }

         airCount = kept;
      }

      int minShare = (this.birthMin() + 1) / 2;

      while (airCount > 0 && this.amount / (gasCount + airCount + 1) < minShare) {
         airCount--;
      }

      int receivers = gasCount + airCount;
      if (receivers == 0) {
         return anyRoom;
      }

      int airShare = Math.min(this.amount / (receivers + 1), GasProperties.maxAmount());
      float rate = Math.min(1.0F, GasProperties.diffusionRate());

      for (int i = 0; i < gasCount; i++) {
         int moved = Math.min(Math.min(Math.round((float)this.spreadGasDiff[i] / (receivers + 1) * rate), this.spreadGasRoom[i]), this.amount);
         if (moved > 0) {
            this.give(this.spreadGas[i], moved);
            this.amount -= moved;
         }
      }

      for (int i = 0; i < airCount && this.amount >= airShare; i++) {
         int fits = Math.min(airShare, this.roomAt(unpackX(this.spreadAir[i]), unpackY(this.spreadAir[i]), unpackZ(this.spreadAir[i])));
         if (fits > 0) {
            this.give(this.spreadAir[i], fits);
            this.amount -= fits;
         }
      }

      return anyRoom;
   }

   private boolean isDrain(int px, int py, int pz, int against) {
      long below = this.resolve(px, py, pz, against ^ 1);
      return below != Long.MIN_VALUE && this.roomAt(unpackX(below), unpackY(below), unpackZ(below)) > 0;
   }

   private int findDrainDirection(int against) {
      this.bfsQueue.clear();
      this.bfsFirstStep.clear();
      this.bfsFirstStep.put(pack(this.x, this.y, this.z), (byte)-1);

      for (int dir : HORIZONTAL) {
         long target = this.resolve(this.x, this.y, this.z, dir);
         if (target != Long.MIN_VALUE) {
            if (this.isDrain(unpackX(target), unpackY(target), unpackZ(target), against)) {
               return dir;
            }

            if (!this.bfsFirstStep.containsKey(target)) {
               this.bfsFirstStep.put(target, (byte)dir);
               this.bfsQueue.enqueue(target);
            }
         }
      }

      for (int depth = 2; depth <= GasProperties.drainSearchRange() && !this.bfsQueue.isEmpty(); depth++) {
         int size = this.bfsQueue.size();

         for (int i = 0; i < size; i++) {
            long current = this.bfsQueue.dequeueLong();
            byte step = this.bfsFirstStep.get(current);
            int cx = unpackX(current);
            int cy = unpackY(current);
            int cz = unpackZ(current);

            for (int dir : HORIZONTAL) {
               long target = this.resolve(cx, cy, cz, dir);
               if (target != Long.MIN_VALUE && !this.bfsFirstStep.containsKey(target)) {
                  this.bfsFirstStep.put(target, step);
                  if (this.isDrain(unpackX(target), unpackY(target), unpackZ(target), against)) {
                     return step;
                  }

                  this.bfsQueue.enqueue(target);
               }
            }
         }
      }

      return -1;
   }

   private void attractToRichest(int against, int drainDir) {
      if (drainDir >= 0) {
         long target = this.resolve(this.x, this.y, this.z, drainDir);
         if (target != Long.MIN_VALUE) {
            int room = this.roomAt(unpackX(target), unpackY(target), unpackZ(target));
            int moved = Math.min(this.amount, room);
            if (moved > 0) {
               this.give(target, moved);
               this.amount -= moved;
            }
         }
      } else {
         int bestDir = -1;
         int bestAmount = this.amount + equalizeDeadband();
         int bestRoom = 0;

         for (int d = 0; d < 6; d++) {
            if (d != against) {
               int nx = this.x + DX[d];
               int ny = this.y + DY[d];
               int nz = this.z + DZ[d];
               if (this.has(nx, ny, nz) && this.opensTo(d)) {
                  int neighbor = this.totalAt(nx, ny, nz);
                  int room = this.roomAt(nx, ny, nz);
                  if (neighbor > bestAmount && room > 0) {
                     bestAmount = neighbor;
                     bestDir = d;
                     bestRoom = room;
                  }
               }
            }
         }

         if (bestDir < 0) {
            if (this.behavior.cohesion() > 0.0F && !this.hasSameGasNeighbor()) {
               int walk = this.findAttractDirection();
               if (walk >= 0) {
                  long step = this.resolve(this.x, this.y, this.z, walk);
                  if (step != Long.MIN_VALUE) {
                     this.give(step, this.amount);
                     this.amount = 0;
                  }
               }
            }
         } else {
            int moved = Math.min(this.amount, bestRoom);
            if (moved > 0) {
               this.give(pack(this.x + DX[bestDir], this.y + DY[bestDir], this.z + DZ[bestDir]), moved);
               this.amount -= moved;
            }
         }
      }
   }

   private boolean hasSameGasNeighbor() {
      for (int d = 0; d < 6; d++) {
         if (this.has(this.x + DX[d], this.y + DY[d], this.z + DZ[d]) && this.opensTo(d)) {
            return true;
         }
      }

      return false;
   }

   private int findAttractDirection() {
      int threshold = this.amount + equalizeDeadband();
      this.bfsQueue.clear();
      this.bfsFirstStep.clear();
      this.bfsFirstStep.put(pack(this.x, this.y, this.z), (byte)-1);

      for (int d = 0; d < 6; d++) {
         long target = this.resolve(this.x, this.y, this.z, d);
         if (target != Long.MIN_VALUE && !this.bfsFirstStep.containsKey(target)) {
            this.bfsFirstStep.put(target, (byte)d);
            int tx = unpackX(target);
            int ty = unpackY(target);
            int tz = unpackZ(target);
            if (this.has(tx, ty, tz)) {
               if (this.amountAt(tx, ty, tz) > threshold) {
                  return d;
               }
            } else {
               this.bfsQueue.enqueue(target);
            }
         }
      }

      int visited = this.bfsFirstStep.size();

      for (int depth = 2; depth <= 6 && !this.bfsQueue.isEmpty() && visited < 128; depth++) {
         int size = this.bfsQueue.size();

         for (int i = 0; i < size; i++) {
            long current = this.bfsQueue.dequeueLong();
            byte step = this.bfsFirstStep.get(current);
            int cx = unpackX(current);
            int cy = unpackY(current);
            int cz = unpackZ(current);

            for (int d = 0; d < 6; d++) {
               long target = this.resolve(cx, cy, cz, d);
               if (target != Long.MIN_VALUE && !this.bfsFirstStep.containsKey(target)) {
                  this.bfsFirstStep.put(target, step);
                  visited++;
                  int tx = unpackX(target);
                  int ty = unpackY(target);
                  int tz = unpackZ(target);
                  if (this.has(tx, ty, tz)) {
                     if (this.amountAt(tx, ty, tz) > threshold) {
                        return step;
                     }
                  } else {
                     this.bfsQueue.enqueue(target);
                  }
               }
            }
         }
      }

      return -1;
   }

   private void spawnParticles() {
      if (this.amount > 0 && !(GasProperties.particleIntensity() <= 0.0F)) {
         double ratio = (double)this.amount / GasProperties.maxAmount();
         double target = Math.max(0.0, 5.0 * (Math.log10(ratio) + 2.0) * GasProperties.particleIntensity());
         int count = (int)target;
         if (this.random.nextFloat() < (float)(target - count)) {
            count++;
         }

         if (count > 0) {
            this.world.gasParticles(this.x, this.y, this.z, count);
         }
      }
   }
}
