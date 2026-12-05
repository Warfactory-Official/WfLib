package com.wf.wflib.core.api.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CommandRootTest {
    private static final class Sink implements CommandSource {
        final List<String> messages = new ArrayList<>();

        @Override
        public void sendSystemMessage(Component c) {
            messages.add(c.getString());
        }

        @Override
        public boolean acceptsSuccess() {
            return true;
        }

        @Override
        public boolean acceptsFailure() {
            return true;
        }

        @Override
        public boolean shouldInformAdmins() {
            return false;
        }
    }

    private static CommandSourceStack source(Sink sink, int permission) {
        return new CommandSourceStack(sink, Vec3.ZERO, Vec2.ZERO, null, permission, "t", Component.literal("t"), null, null);
    }

    private static ResourceLocation id(String p) {
        return ResourceLocation.fromNamespaceAndPath("wflib", p);
    }

    private static LiteralArgumentBuilder<CommandSourceStack> lit(String name, List<String> log) {
        return Commands.literal(name).executes(c -> {
            log.add(name);
            return 1;
        });
    }

    @Test
    void contributorsApplyByPriorityAndShapeTheRoot() throws CommandSyntaxException {
        CommandRoot root = CommandRoot.create("t1", CommandGates.OPS);
        List<String> log = new ArrayList<>();
        root.sub(id("low"), 0, () -> lit("low", log));
        root.contribute(id("high"), 5, b -> b.then(lit("high", log)));
        CommandDispatcher<CommandSourceStack> d = new CommandDispatcher<>();
        root.register(d);
        assertEquals(List.of("high", "low"),
                d.getRoot().getChild("t1").getChildren().stream().map(n -> n.getName()).toList());
        d.execute("t1 high", source(new Sink(), 2));
        d.execute("t1 low", source(new Sink(), 2));
        assertEquals(List.of("high", "low"), log);
    }

    @Test
    void gateHidesRootAndAliasesFromNonOps() {
        CommandRoot root = CommandRoot.create("t2", CommandGates.OPS, "t2a", "t2b");
        root.sub(id("x"), 0, () -> lit("x", new ArrayList<>()));
        CommandDispatcher<CommandSourceStack> d = new CommandDispatcher<>();
        root.register(d);
        assertThrows(CommandSyntaxException.class, () -> d.execute("t2 x", source(new Sink(), 0)));
        assertThrows(CommandSyntaxException.class, () -> d.execute("t2a x", source(new Sink(), 0)));
    }

    @Test
    void aliasesRedirectToTheRoot() throws CommandSyntaxException {
        CommandRoot root = CommandRoot.create("t3", CommandGates.OPS, "t3a");
        List<String> log = new ArrayList<>();
        root.sub(id("x"), 0, () -> lit("x", log));
        CommandDispatcher<CommandSourceStack> d = new CommandDispatcher<>();
        root.register(d);
        d.execute("t3a x", source(new Sink(), 2));
        assertEquals(List.of("x"), log);
    }

    @Test
    void duplicateContributorIdThrows() {
        CommandRoot root = CommandRoot.create("t4", CommandGates.OPS);
        root.sub(id("x"), 0, () -> Commands.literal("x"));
        assertThrows(IllegalStateException.class, () -> root.sub(id("x"), 0, () -> Commands.literal("y")));
    }

    @Test
    void feedbackCarriesRootPrefix() {
        CommandRoot root = CommandRoot.create("t5", CommandGates.OPS);
        Sink sink = new Sink();
        assertEquals(1, root.success(source(sink, 2), "ok"));
        assertEquals(0, root.failure(source(sink, 2), "bad"));
        assertEquals(List.of("[t5] ok", "[t5] bad"), sink.messages);
    }

    @Test
    void opsGateFollowsPermissionLevel() {
        assertTrue(CommandGates.OPS.test(source(new Sink(), 2)));
        assertFalse(CommandGates.OPS.test(source(new Sink(), 1)));
    }

    @Test
    void devGateIsAnyOfDevRunSingleplayerOp() {
        assertFalse(CommandGates.dev(false, false, false));
        assertTrue(CommandGates.dev(true, false, false));
        assertTrue(CommandGates.dev(false, true, false));
        assertTrue(CommandGates.dev(false, false, true));
    }

    @Test
    void selfRequiresAPlayer() {
        CommandDispatcher<CommandSourceStack> d = new CommandDispatcher<>();
        d.register(Commands.literal("me").executes(c -> CommandTargets.self(c).size()));
        assertThrows(CommandSyntaxException.class, () -> d.execute("me", source(new Sink(), 2)));
    }
}
