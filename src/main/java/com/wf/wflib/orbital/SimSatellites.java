package com.wf.wflib.orbital;

import com.wf.wflib.orbital.api.Satellite;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.recon.api.GridNode;
import com.wf.wflib.recon.api.ReconBound;
import com.wf.wflib.recon.api.ReconNet;
import com.wf.wflib.recon.api.ReconNetwork;
import com.wf.wflib.recon.api.ReconOwners;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.sim.api.SimKind;
import com.wf.wflib.sim.api.SimTier;
import com.wf.wflib.sim.api.SimWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Satellite records. World effects: {@link OrbitalManager}, at its own tick order (after recon). */
public final class SimSatellites implements SimKind<Satellite> {

    public static final SimSatellites KIND = new SimSatellites();

    private final Map<SimTier<Satellite>, SatPass> passes = new ConcurrentHashMap<>();

    private SimSatellites() {
    }

    @Override
    public ResourceLocation id() {
        return Ids.of(WFLib.MODID, "satellite");
    }

    @Override
    public CompoundTag save(Satellite record) {
        return record.save();
    }

    @Override
    public Satellite load(CompoundTag tag) {
        return Satellite.load(tag);
    }

    @Override
    public boolean async() {
        return true;
    }

    @Override
    public void prepare(ServerLevel level, SimTier<Satellite> tier) {
        if (tier.passRecords().isEmpty()) {
            this.passes.remove(tier);
            return;
        }
        // Pre runs before the overworld advances its clock; other levels read the advanced one.
        long at = level.getGameTime()
                + (level.dimension() == Level.OVERWORLD && level.tickRateManager().runsNormally() ? 1 : 0);
        SatPass pass = new SatPass(at, at % OrbitalConfig.SLOW_TICK == 0);
        SatBodies.watchers(level, pass.watchers);
        if (pass.slow) {
            for (Satellite sat : tier.passRecords()) {
                if (sat.alive()) {
                    capture(level, sat);
                }
            }
            pass.day = level.isDay();
            for (ReconNetwork net : ReconNet.networks(level)) {
                if (net.grid().rootCount() > 0) {
                    pass.observers.add(net.netId());
                }
                for (GridNode node : net.grid().nodes()) {
                    if (!node.online()) {
                        continue;
                    }
                    double x = node.pos().getX() + 0.5;
                    double z = node.pos().getZ() + 0.5;
                    if (node.root()) {
                        pass.stations.add(new SatPass.Station(net.netId(), x, z));
                    }
                    if (node.jamming()) {
                        pass.jammers.add(new SatPass.Jammer(net.netId(), x, z));
                    }
                }
            }
        }
        this.passes.put(tier, pass);
    }

    @Override
    public void advance(SimTier<Satellite> tier, long gameTime) {
        SatPass pass = this.passes.get(tier);
        if (pass != null) {
            pass.run(tier.ground(), tier.passRecords());
        }
    }

    @Override
    public void resolve(ServerLevel level, SimTier<Satellite> tier) {
    }

    /** This tick's finished pass, once. */
    @Nullable
    SatPass take(ServerLevel level) {
        SimTier<Satellite> tier = SimWorld.get(level).tier(this);
        tier.await();
        return this.passes.remove(tier);
    }

    public void shutdown() {
        this.passes.clear();
    }

    private static void capture(ServerLevel level, Satellite sat) {
        BlockPos station = sat.station();
        if (station == null) {
            return;
        }
        UUID claim = ReconOwners.owningAt(level, station);
        if (claim != null) {
            if (!claim.equals(sat.owner())) {
                sat.setOwner(claim);
                sat.setNetId(ReconNet.netId(claim));
                sat.setReply("station taken: now flying for " + claim);
            }
            return;
        }
        if (level.hasChunk(SectionPos.blockToSectionCoord(station.getX()), SectionPos.blockToSectionCoord(station.getZ()))
                && level.getBlockEntity(station) instanceof ReconBound bound
                && bound.netId() != sat.netId()) {
            sat.setNetId(bound.netId());
        }
    }
}
