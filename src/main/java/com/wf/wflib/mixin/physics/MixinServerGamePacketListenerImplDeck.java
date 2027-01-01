package com.wf.wflib.mixin.physics;

import com.wf.wflib.physics.api.DeckAttachment;
import com.wf.wflib.physics.api.VehicleParenting;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** Lets a player standing on a deck move as fast as the deck is carrying it. */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class MixinServerGamePacketListenerImplDeck {

    @Shadow
    public ServerPlayer player;

    @Shadow
    private int receivedMovePacketCount;

    @Shadow
    private int knownMovePacketCount;

    /** 10 s of one move a tick. */
    @Unique
    private static final int WFLIB$MOST_QUEUED = 200;

    /** Moves since the last tick: a server that stalled takes them all at once, while the deck moved one tick. */
    @Unique
    private int wflib$queuedMoves() {
        return Math.clamp(this.receivedMovePacketCount - this.knownMovePacketCount, 1, WFLIB$MOST_QUEUED);
    }

    @ModifyConstant(method = "handleMovePlayer", constant = @Constant(floatValue = 100.0F))
    private float wflib$allowCarriedMotion(float allowance) {
        DeckAttachment attachment = VehicleParenting.attachmentOf(this.player);
        if (attachment == null || !attachment.gripped()) {
            return allowance;
        }
        // allowance is a squared distance.
        int moves = wflib$queuedMoves();
        if (moves <= 5) {
            return allowance + (float) attachment.lastCarrySpeedSqr();
        }
        // Past 5 vanilla stops counting packets (multiplier 1), though the distance is still that of all of them.
        double reach = Math.sqrt(allowance) + moves * Math.sqrt(attachment.lastCarrySpeedSqr());
        return (float) (reach * reach);
    }

    /** Server's deck is 1-2 ticks ahead of client's; widen move tolerance by that lead to avoid snapback. */
    @ModifyConstant(method = "handleMovePlayer", constant = @Constant(doubleValue = 0.0625))
    private double wflib$allowDeckLead(double tolerance) {
        DeckAttachment attachment = VehicleParenting.attachmentOf(this.player);
        if (attachment == null || !attachment.gripped()) {
            return tolerance;
        }
        double slack = Math.sqrt(tolerance) + (1 + wflib$queuedMoves()) * Math.sqrt(attachment.lastCarrySpeedSqr());
        return slack * slack;
    }
}
