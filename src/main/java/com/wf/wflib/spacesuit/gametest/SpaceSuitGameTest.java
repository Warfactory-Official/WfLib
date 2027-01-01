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
import com.wf.wflib.spacesuit.api.SuitFeed;
import com.wf.wflib.spacesuit.api.SuitPack;
import com.wf.wflib.spacesuit.api.event.BreathEvent;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** Stand-in suit: {@code hazmat_suit}, sealed. */
@PrefixGameTestTemplate(false)
public class SpaceSuitGameTest {
    private static final SpaceSuit SUIT = new SpaceSuit(100);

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

    /** Water = air, lava = fuel; 2 mB a breath, 10 mB a second of thrust. */
    private static final class Pack implements SuitFeed {
        private static final SuitPack.Supply SUPPLY =
                new SuitPack.Supply(f -> f.is(Fluids.WATER), f -> f.is(Fluids.LAVA), 2, 10, 1000, 1000, 6, 3);
        int air;
        int fuel;

        Pack(int air, int fuel) {
            this.air = air;
            this.fuel = fuel;
        }

        @Override
        public SuitPack.Supply supply() {
            return SUPPLY;
        }

        @Override
        public int held(Predicate<FluidStack> fluid) {
            return fluid == SUPPLY.air() ? air : fuel;
        }

        @Override
        public int draw(Predicate<FluidStack> fluid, int mb) {
            int got = Math.min(mb, held(fluid));
            if (fluid == SUPPLY.air()) {
                air -= got;
            } else {
                fuel -= got;
            }
            return got;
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
        return live(p, space, suit, null, seconds);
    }

    private static Breath live(ServerPlayer p, Space space, ItemStack suit, Pack pack, int seconds) {
        Breath last = null;
        for (int i = 0; i < seconds; i++) {
            last = SuitLife.second(p, space, suit, suit.isEmpty() ? null : SUIT, pack);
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
    public static void thePackFeedsAndRefillsTheSuit(GameTestHelper helper) {
        ServerPlayer p = player(helper);
        ItemStack suit = suit();
        suit.set(SpaceSuits.AIR_USED.get(), 40);
        Pack pack = new Pack(120, 0);
        live(p, new Space(), suit, pack, 5);
        helper.assertTrue(pack.air == 30 && SpaceSuits.airLeft(suit, SUIT) == 100, "5 + 40 s drawn, left " + pack.air);
        live(p, new Space(), suit, pack, 20);
        helper.assertTrue(pack.air == 0 && SpaceSuits.airLeft(suit, SUIT) == 95, "own air after the pack's, left " + SpaceSuits.airLeft(suit, SUIT));
        helper.succeed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = "empty", batch = "spacesuit")
    public static void thrustersBurnThePacksAirNotTheSuits(GameTestHelper helper) {
        ServerPlayer p = player(helper);
        Space space = new Space();
        ItemStack suit = suit();
        Pack pack = new Pack(100, 1000);
        space.flying = true;
        for (int i = 0; i < 5; i++) {
            SuitLife.burned(p, space, 1);
        }
        live(p, space, suit, pack, 5);
        helper.assertTrue(pack.fuel == 950 && pack.air == 40 && space.flying, "50 each + 10 breathed: " + pack.fuel + " / " + pack.air);
        pack.air = 0;
        live(p, space, suit, pack, 1);
        helper.assertFalse(space.flying, "no oxygen to burn");
        helper.assertTrue(SpaceSuits.airLeft(suit, SUIT) == 100, "the suit's own air is untouched");
        helper.succeed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = "empty", batch = "spacesuit")
    public static void flightNeedsASuitAndAFuelledPack(GameTestHelper helper) {
        ServerPlayer p = player(helper);
        Space space = new Space();
        ItemStack suit = suit();
        space.flying = true;
        live(p, space, suit, new Pack(500, 500), 1);
        helper.assertTrue(space.flying, "fuel left");
        live(p, space, suit, new Pack(500, 0), 1);
        helper.assertFalse(space.flying, "no methane");
        space.flying = true;
        live(p, space, suit, 1);
        helper.assertFalse(space.flying, "no pack");
        space.flying = true;
        live(p, space, ItemStack.EMPTY, new Pack(500, 500), 1);
        helper.assertFalse(space.flying, "no suit");
        helper.succeed();
    }
}
