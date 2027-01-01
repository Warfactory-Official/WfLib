package com.wf.wflib.compat.spacecore;

import com.golem.spacecore.api.space.Air;
import com.golem.spacecore.api.suit.Suit;
import com.golem.spacecore.api.suit.SuitEvent;
import com.wf.wflib.spacesuit.api.SpaceEnvironment;
import com.wf.wflib.spacesuit.api.SpaceSuits;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.NeoForge;

/** Space Core's free suit: flight only, and only as worn suits allow. */
final class SpaceCoreSuits implements SpaceEnvironment {
    /** Earth: y ~1260, above every vehicle's ceiling but rockets'; 0.3 => y ~545. */
    private static final double THINNEST = 0.05;

    private SpaceCoreSuits() {
    }

    static void init() {
        SpaceSuits.install(new SpaceCoreSuits());
        NeoForge.EVENT_BUS.addListener((SuitEvent.Toggle event) -> {
            if (event.on() && SpaceSuits.environment() != null && !SpaceSuits.flies(event.player())) {
                event.setCanceled(true);
            }
        });
        NeoForge.EVENT_BUS.addListener((SuitEvent.Toggled event) -> plainSpeed(event.player()));
        NeoForge.EVENT_BUS.addListener((SuitEvent.SpeedChanged event) -> plainSpeed(event.player()));
    }

    private static void plainSpeed(Player player) {
        if (SpaceSuits.environment() != null && player instanceof ServerPlayer p && !p.hasInfiniteMaterials()
                && Suit.speedMultiplier(p) != 1) {
            Suit.setSpeedMultiplier(p, 1);
        }
    }

    @Override
    public boolean airless(Player player) {
        return !Air.breathable(player) || Air.density(player) < THINNEST;
    }

    @Override
    public boolean flying(Player player) {
        return Suit.isOn(player);
    }

    @Override
    public void stopFlying(ServerPlayer player) {
        Suit.setOn(player, false);
    }
}
