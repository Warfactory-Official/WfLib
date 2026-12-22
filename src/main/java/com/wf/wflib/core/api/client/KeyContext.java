package com.wf.wflib.core.api.client;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.client.settings.IKeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyConflictContext;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Where a key mapping fires. Mappings on one key in disjoint contexts never fire together. Never active for
 * spectators.
 */
public enum KeyContext implements ScopedKeyContext {
    /** Not crewing: on foot, or a passenger with free hands. */
    HANDS(State.FOOT, State.FOOT_ARMED, State.PASSENGER, State.PASSENGER_ARMED),
    /** Weapon in hand and free to use it. */
    ARMED(State.FOOT_ARMED, State.PASSENGER_ARMED),
    /** On foot, no weapon in hand. */
    UNARMED(State.FOOT),
    /** No weapon in hand: on foot or in any seat. */
    NOT_ARMED(State.FOOT, State.PASSENGER, State.CREW),
    /** In any seat. */
    RIDING(State.PASSENGER, State.PASSENGER_ARMED, State.CREW),
    /** In a seat, no weapon in hand. */
    CREW(State.PASSENGER, State.CREW),
    /** {@link #HANDS}, or any screen. */
    HANDS_OR_GUI(State.FOOT, State.FOOT_ARMED, State.PASSENGER, State.PASSENGER_ARMED, State.GUI);

    private enum State { FOOT, FOOT_ARMED, PASSENGER, PASSENGER_ARMED, CREW, GUI }

    /** How a player sits: {@code NONE} = on foot, {@code PASSENGER} = hands free, {@code CREW} = hands taken. */
    public enum Seat { NONE, PASSENGER, CREW }

    private static final List<Predicate<LocalPlayer>> WEAPONS = new ArrayList<>();
    private static final List<Function<LocalPlayer, Seat>> SEATS = new ArrayList<>();

    private final int states;

    KeyContext(State... states) {
        int mask = 0;
        for (State state : states) {
            mask |= 1 << state.ordinal();
        }
        this.states = mask;
    }

    /** Held items {@link #ARMED} counts as a weapon. */
    public static void weapon(Predicate<LocalPlayer> holding) {
        WEAPONS.add(holding);
    }

    /** Seats of a vehicle mod; the first answer other than {@link Seat#NONE} wins. */
    public static void seat(Function<LocalPlayer, Seat> seat) {
        SEATS.add(seat);
    }

    /**
     * NeoForge releases only mappings whose context is active => a key let go after its context lapsed stays down.
     */
    public static void releaseInactive() {
        for (KeyMapping key : Minecraft.getInstance().options.keyMappings) {
            if (key.getKeyConflictContext() instanceof ScopedKeyContext scoped && !scoped.isActive()) {
                key.setDown(false);
            }
        }
    }

    /** The seat the player is in, as the registered vehicle mods tell it. */
    public static Seat seatOf(LocalPlayer player) {
        Seat seat = Seat.NONE;
        for (int i = 0; i < SEATS.size() && seat == Seat.NONE; i++) {
            seat = SEATS.get(i).apply(player);
        }
        return seat;
    }

    private static State state(Minecraft mc) {
        if (mc.screen != null) {
            return State.GUI;
        }
        LocalPlayer player = mc.player;
        if (player == null || mc.gameMode == null || mc.gameMode.getPlayerMode() == GameType.SPECTATOR) {
            return null;
        }
        Seat seat = seatOf(player);
        if (seat == Seat.CREW) {
            return State.CREW;
        }
        boolean armed = false;
        for (int i = 0; i < WEAPONS.size() && !armed; i++) {
            armed = WEAPONS.get(i).test(player);
        }
        if (seat == Seat.PASSENGER) {
            return armed ? State.PASSENGER_ARMED : State.PASSENGER;
        }
        return armed ? State.FOOT_ARMED : State.FOOT;
    }

    @Override
    public boolean isActive() {
        State state = state(Minecraft.getInstance());
        return state != null && (states & 1 << state.ordinal()) != 0;
    }

    /**
     * {@code IN_GAME} always conflicts: NeoForge drops an unmodified binding under a held Shift / Ctrl / Alt
     * otherwise.
     */
    @Override
    public boolean conflicts(IKeyConflictContext other) {
        if (other instanceof KeyContext context) {
            return (states & context.states) != 0;
        }
        return other == KeyConflictContext.IN_GAME || other == KeyConflictContext.GUI && this == HANDS_OR_GUI;
    }
}
