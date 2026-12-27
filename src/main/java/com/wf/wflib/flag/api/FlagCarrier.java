package com.wf.wflib.flag.api;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Entities that take flags on their own surface and keep them. */
public interface FlagCarrier {
    /** @param fraction of the traced ray */
    record Hit(Entity entity, double fraction) {
    }

    /** Nearest surface on {@code from -> to}. */
    @Nullable
    Hit aim(Player player, Vec3 from, Vec3 to);

    boolean carries(Entity entity);

    /**
     * Traces the ray again; reach is the carrier's to check. Uses up one item on success.
     *
     * @param aspect picture width / height
     * @return null: placed
     */
    @Nullable
    FlagRefusal place(ServerPlayer player, ItemStack stack, Entity entity, Vec3 from, Vec3 to, float aspect);

    /** Mod construction or common setup. */
    static void register(FlagCarrier carrier) {
        Carriers.ALL.add(carrier);
    }

    static List<FlagCarrier> all() {
        return Carriers.ALL;
    }

    final class Carriers {
        private static final List<FlagCarrier> ALL = new CopyOnWriteArrayList<>();

        private Carriers() {
        }
    }
}
