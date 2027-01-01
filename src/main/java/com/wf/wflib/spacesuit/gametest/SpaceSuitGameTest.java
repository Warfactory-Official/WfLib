package com.wf.wflib.spacesuit.gametest;

import com.mojang.authlib.GameProfile;
import com.wf.wflib.armor.api.ArmorContent;
import com.wf.wflib.armor.api.ArmorPreset;
import com.wf.wflib.armor.api.ArmorProfiles;
import com.wf.wflib.armor.api.ArmorStacks;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.spacesuit.SuitLife;
import com.wf.wflib.spacesuit.SuitLife.Breath;
import com.wf.wflib.spacesuit.api.SpaceEnvironment;
import com.wf.wflib.spacesuit.api.SpaceSuit;
import com.wf.wflib.spacesuit.api.SpaceSuits;
import com.wf.wflib.spacesuit.api.event.BreathEvent;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

/** Stand-in suit: {@code hazmat_suit}, sealed. */
@PrefixGameTestTemplate(false)
public class SpaceSuitGameTest {
    private static final SpaceSuit SUIT = new SpaceSuit(100, Optional.of(new SpaceSuit.Thrusters(6, 3, 20)));

    private static final class Space implements SpaceEnvironment {
        boolean airless = true;
        boolean flying;

        @Override
        public boolean airless(Player player) {
            return airless;
        }

        @Override
        public boolean flying(Player player) {
            return flying;
        }

        @Override
        public void stopFlying(ServerPlayer player) {
            flying = false;
        }
    }

    private static ServerPlayer player(GameTestHelper helper) {
        ServerPlayer p = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "suit"));
        p.setGameMode(GameType.SURVIVAL);
        return p;
    }

    private static ItemStack suit() {
        return new ItemStack(ArmorContent.item(ArmorPreset.rl("hazmat_suit")));
    }

    private static Breath live(ServerPlayer p, Space space, ItemStack suit, int seconds) {
        Breath last = null;
        for (int i = 0; i < seconds; i++) {
            last = SuitLife.second(p, space, suit, suit.isEmpty() ? null : SUIT);
        }
        return last;
    }

    @GameTest(templateNamespace = WFLib.MODID, template = "empty", batch = "spacesuit")
    public static void aSuitGivesItsAirWhereThereIsNone(GameTestHelper helper) {
        ServerPlayer p = player(helper);
        Space space = new Space();
        ItemStack suit = suit();
        helper.assertTrue(live(p, space, ItemStack.EMPTY, 1) == Breath.NONE, "no suit, no air");
        helper.assertTrue(live(p, space, suit, 10) == Breath.SUIT, "suit");
        helper.assertTrue(SpaceSuits.airLeft(suit, SUIT) == 90, "10 s used, left " + SpaceSuits.airLeft(suit, SUIT));
        space.airless = false;
        helper.assertTrue(live(p, space, suit, 10) == Breath.FREE && SpaceSuits.airLeft(suit, SUIT) == 90, "open air is free");
        space.airless = true;
        suit.set(SpaceSuits.AIR_USED.get(), 100);
        helper.assertTrue(live(p, space, suit, 1) == Breath.NONE, "empty tank");
        helper.succeed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = "empty", batch = "spacesuit")
    public static void aHoledSuitLeaks(GameTestHelper helper) {
        ServerPlayer p = player(helper);
        ItemStack suit = suit();
        ArmorStacks.setCondition(suit, ArmorProfiles.specFor(suit), ArmorProfiles.specFor(suit).maxCondition() * 9 / 10);
        live(p, new Space(), suit, 5);
        int used = 100 - SpaceSuits.airLeft(suit, SUIT);
        helper.assertTrue(used >= 34 && used <= 36, "1 + 60 x 0.1 a second, used " + used);
        helper.succeed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = "empty", batch = "spacesuit")
    public static void aCabinGivesAirUnlessItLeaks(GameTestHelper helper) {
        ServerPlayer p = player(helper);
        boolean[] cabin = {true};
        Consumer<BreathEvent> listener = e -> {
            if (e.player() == p) {
                e.setSupplied(cabin[0]);
            }
        };
        NeoForge.EVENT_BUS.addListener(BreathEvent.class, listener);
        try {
            helper.assertTrue(live(p, new Space(), ItemStack.EMPTY, 1) == Breath.FREE, "cabin air");
            cabin[0] = false;
            helper.assertTrue(live(p, new Space(), ItemStack.EMPTY, 1) == Breath.NONE, "leaking cabin");
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
        }
        helper.succeed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = "empty", batch = "spacesuit")
    public static void flightEndsWithTheFuel(GameTestHelper helper) {
        ServerPlayer p = player(helper);
        Space space = new Space();
        ItemStack suit = suit();
        space.flying = true;
        live(p, space, suit, 1);
        helper.assertTrue(space.flying, "fuel left");
        suit.set(SpaceSuits.FUEL_USED.get(), 20);
        live(p, space, suit, 1);
        helper.assertFalse(space.flying, "tank empty");
        space.flying = true;
        live(p, space, ItemStack.EMPTY, 1);
        helper.assertFalse(space.flying, "no suit");
        helper.succeed();
    }
}
