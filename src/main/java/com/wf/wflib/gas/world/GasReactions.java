package com.wf.wflib.gas.world;

import com.wf.wflib.core.api.HitRouter;

import com.wf.wflib.platform.world.Levels;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.gas.api.GasReaction;
import com.wf.wflib.gas.api.GasReactionEvent;
import com.wf.wflib.gas.api.VolatileApi;
import com.wf.wflib.gas.sim.GasGrid;
import com.wf.wflib.gas.sim.GasTable;
import com.wf.wflib.gas.sim.GasSection;
import com.wf.wflib.gas.rules.BlockText;
import com.wf.wflib.gas.rules.GasProperties;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.common.NeoForge;
import net.minecraft.core.registries.BuiltInRegistries;

public final class GasReactions {
   private static final int PERIOD = 100;
   private static final int[][] TOUCHED = new int[][]{{0, 0, 0}, {0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}};
   private static final GasReaction[] NONE = new GasReaction[0];
   private static final Map<Integer, Map<BlockState, GasReaction[]>> KNOWN = new HashMap<>();
   private final GasStore store;
   private final ServerLevel level;
   private final List<GasReactions.Hit> hits = new ArrayList<>();

   GasReactions(GasStore store, ServerLevel level) {
      this.store = store;
      this.level = level;
   }

   static void forgetKnown() {
      KNOWN.clear();
   }

   void tick(List<GasGrid.Column> columns) {
      if (!VolatileApi.reactions().isEmpty()) {
         long time = Levels.time(this.level);

         for (GasGrid.Column column : columns) {
            if (Math.floorMod(time + column.cx * 31L + column.cz, 100L) == 0L
               && !column.unloading
               && this.level.shouldTickBlocksAt(Levels.chunkKey(column.cx, column.cz))) {
               ObjectIterator var6 = column.sections.values().iterator();

               while (var6.hasNext()) {
                  GasSection section = (GasSection)var6.next();
                  this.look(section);
               }
            }
         }

         for (GasReactions.Hit hit : this.hits) {
            this.react(hit);
         }

         this.hits.clear();
      }
   }

   private void look(GasSection section) {
      MutableBlockPos pos = new MutableBlockPos();

      for (int i = 0; i < section.count; i++) {
         Map<BlockState, GasReaction[]> known = of(section.gas[i]);
         if (known != null) {
            int cell = section.index[i] & '\uffff';
            int x = section.sx << 4 | cell & 15;
            int y = section.sy << 4 | cell >> 8 & 15;
            int z = section.sz << 4 | cell >> 4 & 15;

            for (int[] side : TOUCHED) {
               LevelChunk chunk = this.level.getChunkSource().getChunkNow(x + side[0] >> 4, z + side[2] >> 4);
               if (chunk != null) {
                  BlockState state = chunk.getBlockState(pos.set(x + side[0], y + side[1], z + side[2]));
                  if (!state.isAir()) {
                     String name = GasTable.name(section.gas[i]);

                     for (GasReaction reaction : known.computeIfAbsent(state, block -> matching(name, block))) {
                        if (section.amount[i] >= reaction.minFraction() * GasProperties.maxAmount()
                           && section.amount[i] >= reaction.consumes()
                           && this.level.random.nextFloat() < 1.0 - Math.exp(-5.0 / reaction.seconds())) {
                           this.hits.add(new GasReactions.Hit(new BlockPos(x, y, z), pos.immutable(), state, section.gas[i], reaction));
                        }
                     }
                  }
               }
            }
         }
      }
   }

   private static Map<BlockState, GasReaction[]> of(int gasId) {
      Integer key = gasId;
      if (!KNOWN.containsKey(key)) {
         String name = GasTable.name(gasId);
         KNOWN.put(key, VolatileApi.reactions().stream().anyMatch(reaction -> applies(reaction, name)) ? new IdentityHashMap<>() : null);
      }

      return KNOWN.get(key);
   }

   private static GasReaction[] matching(String gas, BlockState block) {
      GasReaction[] found = VolatileApi.reactions()
         .stream()
         .filter(reaction -> applies(reaction, gas) && reaction.blocks().has(block))
         .toArray(GasReaction[]::new);
      return found.length == 0 ? NONE : found;
   }

   private static boolean applies(GasReaction reaction, String gas) {
      return reaction.gases().hasName(gas)
         && (reaction.becomes() == null || exists(BlockText.of(reaction.becomes())))
         && (reaction.releases() == null || GasTable.find(reaction.releases()) != null);
   }

   private static boolean exists(BlockText becomes) {
      return becomes.id().isEmpty() || BuiltInRegistries.BLOCK.containsKey(Ids.parse(becomes.id()));
   }

   private static BlockState after(GasReaction reaction, BlockState before) {
      BlockText becomes = BlockText.of(reaction.becomes());
      return becomes.applyTo(becomes.id().isEmpty() ? before : BuiltInRegistries.BLOCK.get(Ids.parse(becomes.id())).withPropertiesOf(before));
   }

   private void react(GasReactions.Hit hit) {
      HitRouter.lease(this.level, hit.block(), () -> this.reactNow(hit));
   }

   private void reactNow(GasReactions.Hit hit) {
      GasReaction reaction = hit.reaction();
      BlockPos gas = hit.gas();
      if (this.level.getBlockState(hit.block()) == hit.state()
         && this.store.grid.amountOf(gas.getX(), gas.getY(), gas.getZ(), hit.gasId()) >= Math.max(1, reaction.consumes())) {
         BlockState after = reaction.becomes() == null ? null : after(reaction, hit.state());
         if (after != hit.state()) {
            if (!NeoForge.EVENT_BUS.post(new GasReactionEvent(this.level, hit.block(), hit.state(), GasTable.name(hit.gasId()), reaction)).isCanceled()) {
               if (reaction.consumes() > 0) {
                  int heat = this.store.grid.heatOf(gas.getX(), gas.getY(), gas.getZ(), hit.gasId());
                  this.store.grid.take(gas.getX(), gas.getY(), gas.getZ(), hit.gasId(), reaction.consumes());
                  if (reaction.releases() != null) {
                     this.store.grid.give(gas.getX(), gas.getY(), gas.getZ(), GasTable.id(reaction.releases()), reaction.consumes(), heat);
                  }
               }

               if (reaction.grow() && hit.state().isRandomlyTicking()) {
                  hit.state().randomTick(this.level, hit.block(), this.level.random);
               }

               if (after != null) {
                  if (after.isAir() && reaction.drops()) {
                     this.level.destroyBlock(hit.block(), true);
                  } else {
                     this.level.setBlock(hit.block(), after, 3);
                  }
               }
            }
         }
      }
   }

   private record Hit(BlockPos gas, BlockPos block, BlockState state, int gasId, GasReaction reaction) {
   }
}
