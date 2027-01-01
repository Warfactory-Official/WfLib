package com.wf.wflib.soldier;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.wf.ahf.part.HitboxPart;
import com.wf.ahf.stance.AhfStance;
import com.wf.ahf.stance.Posture;
import com.wf.ahf.stance.StanceRequest;
import com.wf.wflib.corpse.api.CorpseSlot;
import com.wf.wflib.corpse.api.Corpses;
import com.wf.wflib.damage.api.event.ProjectileStrikeEvent;
import com.wf.wflib.platform.world.Actors;
import com.wf.wflib.platform.world.Levels;
import com.wf.wflib.soldier.api.SoldierMedical;
import com.wf.wflib.soldier.api.SoldierPlayer;
import com.wf.wflib.soldier.api.SoldierServices;
import com.wf.wflib.soldier.api.Soldiers;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Players with no client and no AI to shoot at alone: they wear a copy of their owner's gear, tell the owner what each
 * hit did and come back where they stood after dying. Not saved with the world.
 */
final class TestPlayers {
    enum Drill {
        STAND, CROUCH, PRONE, STRAFE;

        static Drill of(String name) {
            return valueOf(name.toUpperCase(Locale.ROOT));
        }
    }

    static final int RESPAWN_TICKS = 60;
    /** Pellets of one shot, and the wounds they become, in one line. */
    private static final int REPORT_TICKS = 10;
    private static final double STRAFE_REACH = 2;

    private record Worn(CorpseSlot slot, String key, ItemStack stack) {
    }

    private static final class Dummy {
        final ServerLevel level;
        final Vec3 at;
        final float yaw;
        final Drill drill;
        final UUID owner;
        final int selected;
        final List<Worn> kit = new ArrayList<>();
        SoldierPlayer body;
        long respawnAt = -1;
        int side = 1;

        private int hits;
        private float damage, healthBefore;
        private long reportAt = -1;
        private final Set<String> parts = new LinkedHashSet<>(), sources = new LinkedHashSet<>();

        Dummy(ServerPlayer owner, Vec3 at, float yaw, Drill drill) {
            this.level = (ServerLevel) owner.level();
            this.at = at;
            this.yaw = yaw;
            this.drill = drill;
            this.owner = owner.getUUID();
            this.selected = owner.getInventory().selected;
            for (CorpseSlot slot : Corpses.slots()) {
                if (!slot.id().equals(Corpses.CARRY)) {
                    slot.each(owner, (key, stack) -> kit.add(new Worn(slot, key, stack.copy())));
                }
            }
        }

        void place() {
            respawnAt = -1;
            reportAt = -1;
            body = Soldiers.body(level, at, yaw, "Test");
            for (Worn worn : kit) {
                worn.slot.put(body, worn.key, worn.stack.copy());
            }
            body.getInventory().selected = selected;
            body.onBlow((source, amount) -> hurt(source.getMsgId(), amount));
        }

        synchronized void struck(ProjectileStrikeEvent e) {
            if (e.parts() != null) {
                for (HitboxPart part : e.parts()) {
                    parts.add(part.getDisplayName().toLowerCase(Locale.ROOT));
                }
            }
            if (e.outcome() != ProjectileStrikeEvent.Outcome.PROCEED) {
                parts.add(e.outcome().name().toLowerCase(Locale.ROOT));
            }
            open();
        }

        synchronized void hurt(String source, float amount) {
            open();
            hits++;
            damage += amount;
            sources.add(source);
        }

        private void open() {
            if (reportAt < 0) {
                reportAt = Levels.time(level) + REPORT_TICKS;
                healthBefore = body.getHealth();
                hits = 0;
                damage = 0;
            }
        }

        synchronized String report(boolean now) {
            if (reportAt < 0 || !now && Levels.time(level) < reportAt) {
                return null;
            }
            reportAt = -1;
            var line = new StringBuilder(body.getScoreboardName()).append(": ").append(hits)
                    .append(hits == 1 ? " hit " : " hits ").append(String.join(", ", sources));
            if (!parts.isEmpty()) {
                line.append(" (").append(String.join(", ", parts)).append(')');
            }
            line.append(String.format(Locale.ROOT, ", %.1f damage | health %.1f -> %.1f", damage, healthBefore, body.getHealth()));
            SoldierMedical medical = SoldierServices.medical();
            if (medical.present()) {
                var c = medical.condition(body);
                line.append(String.format(Locale.ROOT, " | blood %.0f%%, bleeding %.2f, pain %.2f", c.blood() * 100, c.bleeding(), c.pain()));
                if (c.hands()) line.append(", hands out");
                if (c.legs()) line.append(", legs out");
                if (c.downed()) line.append(", DOWN");
            }
            parts.clear();
            sources.clear();
            return line.toString();
        }

        void move() {
            boolean down = SoldierServices.medical().condition(body).downed();
            var stance = AhfStance.get(body);
            if (drill == Drill.PRONE && !down && (stance == null || stance.effective() != Posture.PRONE)) {
                AhfStance.request(body, StanceRequest.STAND.withPosture(Posture.PRONE));      // refused until it has landed
            }
            float strafe = 0;
            if (drill == Drill.STRAFE && !down) {
                double rad = Math.toRadians(yaw);
                double left = (body.getX() - at.x) * Math.cos(rad) + (body.getZ() - at.z) * Math.sin(rad);
                if (left > STRAFE_REACH) side = -1;
                else if (left < -STRAFE_REACH) side = 1;
                strafe = side;
            }
            body.drive(0, strafe, false, drill == Drill.CROUCH && !down);
        }

        void tell(MinecraftServer server, Component line) {
            ServerPlayer p = server.getPlayerList().getPlayer(owner);
            if (p != null) p.sendSystemMessage(line);
        }
    }

    /** Server thread writes; hits read it from region workers. */
    private static volatile List<Dummy> dummies = List.of();

    private TestPlayers() {
    }

    static void struck(ProjectileStrikeEvent e) {
        Dummy d = of(e.target());
        if (d != null) d.struck(e);
    }

    static void fell(LivingDeathEvent e) {
        Dummy d = of(e.getEntity());
        if (d == null) return;
        d.respawnAt = Levels.time(d.level) + RESPAWN_TICKS;
        String last = d.report(true);
        if (last != null) d.tell(d.level.getServer(), Component.literal(last));
        d.tell(d.level.getServer(), e.getSource().getLocalizedDeathMessage(e.getEntity()));
    }

    private static Dummy of(Entity entity) {
        for (Dummy d : dummies) {
            if (d.body == entity) return d;
        }
        return null;
    }

    static ServerPlayer spawn(ServerPlayer owner, Vec3 at, float yaw, Drill drill) {
        Dummy d = new Dummy(owner, at, yaw, drill);
        d.place();
        var next = new ArrayList<>(dummies);
        next.add(d);
        dummies = List.copyOf(next);
        return d.body;
    }

    /** The body standing in for {@code body} now: another entity once it has died and come back. */
    static ServerPlayer successor(ServerPlayer body) {
        for (Dummy d : dummies) {
            if (d.body.getUUID().equals(body.getUUID())) return d.body;
        }
        return null;
    }

    static void remove(ServerPlayer body) {
        dummies = dummies.stream().filter(d -> d.body != body).toList();
        Soldiers.remove(body);
    }

    static int clear() {
        List<Dummy> gone = dummies;
        dummies = List.of();
        gone.forEach(d -> Soldiers.remove(d.body));
        return gone.size();
    }

    static void tick(MinecraftServer server) {
        for (Dummy d : dummies) {
            if (d.respawnAt >= 0) {
                if (Levels.time(d.level) >= d.respawnAt) d.place();
            } else if (d.body.isRemoved() || server.getPlayerList().getPlayer(d.body.getUUID()) != d.body) {
                dummies = dummies.stream().filter(o -> o != d).toList();      // taken out by /soldiers clear or a kick
            } else {
                d.move();
                String line = d.report(false);
                if (line != null) d.tell(server, Component.literal(line));
            }
        }
    }

    static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("testplayer").requires(Actors::gameMaster)
                .then(Commands.literal("spawn")
                        .executes(c -> spawn(c.getSource(), Drill.STAND))
                        .then(Commands.argument("drill", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                        Arrays.stream(Drill.values()).map(d -> d.name().toLowerCase(Locale.ROOT)), b))
                                .executes(c -> {
                                    Drill drill;
                                    try {
                                        drill = Drill.of(StringArgumentType.getString(c, "drill"));
                                    } catch (IllegalArgumentException e) {
                                        c.getSource().sendFailure(Component.literal("stand, crouch, prone or strafe"));
                                        return 0;
                                    }
                                    return spawn(c.getSource(), drill);
                                })))
                .then(Commands.literal("clear").executes(c -> {
                    int n = clear();
                    c.getSource().sendSuccess(() -> Component.literal("test players removed: " + n), false);
                    return n;
                })));
    }

    private static int spawn(CommandSourceStack source, Drill drill) throws CommandSyntaxException {
        spawn(source.getPlayerOrException(), source.getPosition(), source.getRotation().y, drill);
        return 1;
    }
}
