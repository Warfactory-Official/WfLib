package com.wf.wflib.radiation.api;

import com.wf.wflib.hazard.api.ContaminationUtil.ContaminationType;
import com.wf.wflib.hazard.api.ContaminationUtil.HazardType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;

/**
 * Another mod's radiation owning field and dose. Installed => WFLib's field sim, chunk storage and entity dose
 * ticking stop; WFLib producers and readers ({@link RadiationField}, {@code LivingHazardProps} radiation statics,
 * {@code ContaminationUtil.contaminate}) route here. Units = WFLib's (RAD, RAD/s).
 */
public interface RadiationProvider {

    enum Quantity { RADIATION, RAD_ENV, RAD_BUF, DIGAMMA }

    double at(ServerLevel level, BlockPos pos);

    /** Dose rate at {@code pos}, ambient floors applied, before protection. */
    double dose(ServerLevel level, BlockPos pos);

    /** Adds {@code amount} up to {@code saturation}; {@link Double#POSITIVE_INFINITY} = unbounded. */
    void add(ServerLevel level, BlockPos pos, double amount, double saturation);

    void set(ServerLevel level, BlockPos pos, double rad);

    double get(LivingEntity entity, Quantity quantity);

    void set(LivingEntity entity, Quantity quantity, double value);

    /** {@code ContaminationUtil.contaminate} contract: true = dose landed. */
    boolean contaminate(LivingEntity entity, HazardType hazard, ContaminationType cont, double amount);

    /** Dose multiplier from worn protection. */
    double radiationMod(LivingEntity entity);

    /** Single owner, set during mod construction. */
    static void install(RadiationProvider provider) {
        if (Holder.provider != null) {
            throw new IllegalStateException("radiation provider already installed: " + Holder.provider);
        }
        Holder.provider = provider;
    }

    @Nullable
    static RadiationProvider installed() {
        return Holder.provider;
    }

    final class Holder {
        private static volatile RadiationProvider provider;

        private Holder() {
        }
    }
}
