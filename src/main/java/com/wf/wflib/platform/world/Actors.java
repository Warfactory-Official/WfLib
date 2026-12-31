package com.wf.wflib.platform.world;

import com.wf.wflib.platform.threading.AnyThread;
import com.wf.wflib.platform.threading.RegionOwned;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import net.minecraft.world.phys.Vec3;

public final class Actors {

    private Actors() {
    }

    /** Unadded entity. */
    @AnyThread
    public static <T extends Entity> @Nullable T create(EntityType<T> type, Level level) {
        return type.create(level);
    }

    /** Position and facing of an entity not yet added. */
    @RegionOwned
    public static void place(Entity entity, double x, double y, double z, float yRot) {
        entity.moveTo(x, y, z, yRot, 0.0F);
    }

    /** Operator level 2: cheats, command blocks. */
    @AnyThread
    public static boolean gameMaster(CommandSourceStack source) {
        return source.hasPermission(2);
    }

    /** Over the hotbar. */
    @RegionOwned
    public static void hint(Player player, Component text) {
        player.displayClientMessage(text, true);
    }

    /** Neither creative nor spectator. */
    @AnyThread
    public static boolean mortal(Player player) {
        return !player.isCreative() && !player.isSpectator();
    }

    /** Blocks per tick; for a player what the client last reported, their server-side motion being near zero. */
    @RegionOwned
    public static Vec3 movement(Entity entity) {
        return entity.getKnownMovement();
    }
}
