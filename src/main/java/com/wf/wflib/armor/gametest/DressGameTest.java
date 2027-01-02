package com.wf.wflib.armor.gametest;

import com.mojang.authlib.GameProfile;
import com.wf.wflib.armor.ArmorConfig;
import com.wf.wflib.armor.api.ArmorContent;
import com.wf.wflib.armor.api.ArmorPreset;
import com.wf.wflib.armor.api.Dress;
import com.wf.wflib.carry.api.Carry;
import com.wf.wflib.carry.gametest.CarryGameTest;
import com.wf.wflib.core.api.HitRouter;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.corpse.api.CorpseEntity;
import com.wf.wflib.corpse.api.Corpses;
import com.wf.wflib.probe.api.ProbeActions;
import com.wf.wflib.probe.api.ProbeJobs;
import com.wf.wflib.ragdoll.api.Ragdolls;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.dispenser.BlockSource;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** {@link Dress}: unaided equip/remove gating, the assisted routes and who may use them. */
@PrefixGameTestTemplate(false)
public class DressGameTest {
    private static final String TEMPLATE = "empty";
    private static final int CHEST_MENU_SLOT = 6;
    private static final int CHANNEL = 3;
    private static final int CHEST_ARG = 1;
    private static final UUID RED = UUID.randomUUID();
    private static final UUID BLUE = UUID.randomUUID();

    private static ServerPlayer player(GameTestHelper helper, String name) {
        ServerPlayer p = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), name));
        p.setPos(helper.absoluteVec(new Vec3(1.5, 1, 1.5)));
        return p;
    }

    private static ItemStack suit() {
        return new ItemStack(ArmorContent.item(ArmorPreset.rl("exo_test")));
    }

    private static void selfDress(boolean on, Runnable body) {
        ArmorConfig.Values saved = ArmorConfig.get();
        ArmorConfig.override(new ArmorConfig.Values(saved.manageVanillaArmor(), saved.mobArmor(),
                saved.exposureIntervalTicks(), saved.persistIntervalTicks(), saved.fireTier(), saved.lavaTier(),
                saved.acuteFraction(), on, CHANNEL, CHANNEL));
        try {
            body.run();
        } finally {
            ArmorConfig.override(saved);
        }
    }

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE)
    public static void selfDressIsOnByDefault(GameTestHelper helper) {
        ServerPlayer p = player(helper, "dress");
        p.setItemSlot(EquipmentSlot.CHEST, suit());
        helper.assertTrue(p.inventoryMenu.getSlot(CHEST_MENU_SLOT).mayPickup(p), "worn piece locked by default");
        p.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
        helper.assertTrue(p.inventoryMenu.getSlot(CHEST_MENU_SLOT).mayPlace(suit()), "placement refused by default");
        helper.succeed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE)
    public static void withoutSelfDressTheSlotsRefuseTheWearer(GameTestHelper helper) {
        selfDress(false, () -> {
            ServerPlayer p = player(helper, "dress");
            helper.assertFalse(p.inventoryMenu.getSlot(CHEST_MENU_SLOT).mayPlace(suit()), "placed unaided");
            p.setItemSlot(EquipmentSlot.CHEST, suit());
            helper.assertFalse(p.inventoryMenu.getSlot(CHEST_MENU_SLOT).mayPickup(p), "removed unaided");
            p.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
            p.setItemInHand(InteractionHand.MAIN_HAND, suit());
            helper.assertTrue(p.getMainHandItem().getItem().use(helper.getLevel(), p,
                    InteractionHand.MAIN_HAND).getResult()
                    == InteractionResult.FAIL, "right-click equipped");
        });
        helper.succeed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE)
    public static void anotherPlayerPutsOnAndTakesOff(GameTestHelper helper) {
        selfDress(false, () -> {
            ServerPlayer helperP = player(helper, "helper");
            ServerPlayer target = player(helper, "target");
            helperP.setItemInHand(InteractionHand.MAIN_HAND, suit());
            helper.assertTrue(Dress.putOnSlot(helperP, target) == EquipmentSlot.CHEST, "cannot put on");
            Dress.putOn(helperP, target);
            helper.assertFalse(target.getItemBySlot(EquipmentSlot.CHEST).isEmpty(), "not worn");
            helper.assertTrue(helperP.getMainHandItem().isEmpty(), "hand kept the piece");
            helper.assertFalse(Dress.canTakeOff(target, target, EquipmentSlot.CHEST), "took itself off");
            Dress.takeOff(helperP, target, EquipmentSlot.CHEST);
            helper.assertTrue(target.getItemBySlot(EquipmentSlot.CHEST).isEmpty(), "still worn");
            helper.assertTrue(helperP.getInventory().contains(suit()), "not handed over");
        });
        helper.succeed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE)
    public static void aWearerRemovesItOntoAStand(GameTestHelper helper) {
        selfDress(false, () -> {
            ServerPlayer p = player(helper, "dress");
            ArmorStand stand = new ArmorStand(helper.getLevel(), p.getX(), p.getY(), p.getZ());
            p.setItemSlot(EquipmentSlot.CHEST, suit());
            helper.assertTrue(Dress.canToStand(p, stand, EquipmentSlot.CHEST), "stand refused");
            Dress.toStand(p, stand, EquipmentSlot.CHEST);
            helper.assertTrue(p.getItemBySlot(EquipmentSlot.CHEST).isEmpty(), "still worn");
            helper.assertFalse(stand.getItemBySlot(EquipmentSlot.CHEST).isEmpty(), "not on the stand");
            helper.assertFalse(Dress.canToStand(p, stand, EquipmentSlot.CHEST), "stand slot reused");
        });
        helper.succeed();
    }

    private static void wear(ServerPlayer p) {
        p.setItemSlot(EquipmentSlot.CHEST, suit());
    }

    private static boolean wearing(ServerPlayer p) {
        return !p.getItemBySlot(EquipmentSlot.CHEST).isEmpty();
    }

    private static boolean wearing(ArmorStand stand) {
        return !stand.getItemBySlot(EquipmentSlot.CHEST).isEmpty();
    }

    private static ArmorStand stand(GameTestHelper helper, ServerPlayer near) {
        ArmorStand stand = new ArmorStand(helper.getLevel(), near.getX() + 1, near.getY(), near.getZ());
        helper.getLevel().addFreshEntity(stand);
        return stand;
    }

    private static void factions(Map<UUID, UUID> of, Runnable body) {
        Dress.overrideFactions(of::get);
        try {
            body.run();
        } finally {
            Dress.overrideFactions(null);
        }
    }

    /** Chooses the probe row and sits the channel out. */
    private static void channel(ServerPlayer player, Entity target, ResourceLocation action, int arg) {
        ProbeActions.performEntity(player, target, action, arg);
        for (int i = 0; i < CHANNEL; i++) {
            ProbeJobs.tickAll();
        }
    }

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE)
    public static void aStandDressesAndUndressesALoneWearer(GameTestHelper helper) {
        selfDress(false, () -> {
            ServerPlayer p = player(helper, "alone");
            ArmorStand stand = stand(helper, p);
            Carry.set(p, suit());
            channel(p, p, Dress.PUT_ON, 0);
            helper.assertFalse(wearing(p), "carried suit put on alone");
            channel(p, stand, Dress.ONTO_STAND, 0);
            helper.assertTrue(wearing(stand) && Carry.carried(p).isEmpty(), "carried suit not on the stand");
            channel(p, stand, Dress.FROM_STAND, CHEST_ARG);
            helper.assertTrue(wearing(p) && !wearing(stand), "stand did not dress the wearer");
            channel(p, stand, Dress.TO_STAND, CHEST_ARG);
            helper.assertTrue(!wearing(p) && wearing(stand), "stand did not take the suit");
            wear(p);
            channel(p, stand, Dress.FROM_STAND, CHEST_ARG);
            helper.assertTrue(wearing(p) && wearing(stand), "second suit over the first");
            stand.discard();
        });
        helper.succeed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE)
    public static void aHelperUsesACarriedSuit(GameTestHelper helper) {
        selfDress(false, () -> CarryGameTest.carryOnly(suit().getItem(), () -> {
            ServerPlayer helperP = player(helper, "helper");
            ServerPlayer target = player(helper, "target");
            Carry.set(helperP, suit());
            helperP.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
            Dress.putOn(helperP, target);
            helper.assertTrue(wearing(target), "carried suit not put on");
            helper.assertTrue(Carry.carried(helperP).isEmpty(), "still carried");
            helper.assertTrue(helperP.getMainHandItem().getItem() == Items.STICK, "hand item used");
            Dress.takeOff(helperP, target, EquipmentSlot.CHEST);
            helper.assertTrue(!wearing(target) && Carry.carried(helperP).getItem() == suit().getItem(), "not taken into both hands");
            helper.assertFalse(helperP.getInventory().contains(suit()), "suit in the inventory");
        }));
        helper.succeed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE)
    public static void onlyTheOwnFactionHandlesAnAwakeWearer(GameTestHelper helper) {
        selfDress(false, () -> {
            ServerPlayer wearer = player(helper, "wearer");
            ServerPlayer friend = player(helper, "friend");
            ServerPlayer enemy = player(helper, "enemy");
            ServerPlayer loner = player(helper, "loner");
            factions(Map.of(wearer.getUUID(), RED, friend.getUUID(), RED, enemy.getUUID(), BLUE), () -> {
                for (ServerPlayer other : List.of(enemy, loner)) {
                    String who = other == enemy ? "enemy" : "loner";
                    other.setItemInHand(InteractionHand.MAIN_HAND, suit());
                    Dress.putOn(other, wearer);
                    helper.assertFalse(wearing(wearer), who + " put it on");
                    other.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                    wear(wearer);
                    Dress.takeOff(other, wearer, EquipmentSlot.CHEST);
                    helper.assertTrue(wearing(wearer), who + " took it off");
                    wearer.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
                }
                friend.setItemInHand(InteractionHand.MAIN_HAND, suit());
                Dress.putOn(friend, wearer);
                helper.assertTrue(wearing(wearer), "faction member refused");
                Dress.takeOff(friend, wearer, EquipmentSlot.CHEST);
                helper.assertFalse(wearing(wearer), "faction member could not take it off");
                wear(loner);
                Dress.takeOff(enemy, loner, EquipmentSlot.CHEST);
                helper.assertFalse(wearing(loner), "wearer without a faction protected");
            });
        });
        helper.succeed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE)
    public static void anybodyStripsTheUnconsciousButNotTheKnockedOver(GameTestHelper helper) {
        selfDress(false, () -> {
            ServerPlayer wearer = player(helper, "wearer");
            ServerPlayer enemy = player(helper, "enemy");
            wear(wearer);
            factions(Map.of(wearer.getUUID(), RED, enemy.getUUID(), BLUE), () -> {
                try {
                    Ragdolls.set(wearer, Ragdolls.Reason.KNOCKDOWN, true);
                    Dress.takeOff(enemy, wearer, EquipmentSlot.CHEST);
                    helper.assertTrue(wearing(wearer), "stripped while only knocked over");
                    Ragdolls.set(wearer, Ragdolls.Reason.DOWNED, true);
                    Dress.takeOff(enemy, wearer, EquipmentSlot.CHEST);
                    helper.assertFalse(wearing(wearer), "unconscious wearer protected");
                } finally {
                    Ragdolls.set(wearer, Ragdolls.Reason.DOWNED, false);
                    Ragdolls.set(wearer, Ragdolls.Reason.KNOCKDOWN, false);
                }
            });
        });
        helper.succeed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE)
    public static void wakingUpStopsAnEnemyHalfway(GameTestHelper helper) {
        selfDress(false, () -> {
            ServerPlayer wearer = player(helper, "wearer");
            ServerPlayer enemy = player(helper, "enemy");
            wear(wearer);
            helper.getLevel().addNewPlayer(wearer);
            factions(Map.of(wearer.getUUID(), RED, enemy.getUUID(), BLUE), () -> {
                try {
                    channel(enemy, wearer, Dress.TAKE_OFF, CHEST_ARG);
                    helper.assertTrue(wearing(wearer), "stripped awake");
                    Ragdolls.set(wearer, true);
                    ProbeActions.performEntity(enemy, wearer, Dress.TAKE_OFF, CHEST_ARG);
                    helper.assertTrue(ProbeJobs.busy(enemy), "unconscious wearer refused");
                    Ragdolls.set(wearer, false);
                    ProbeJobs.tickAll();
                    helper.assertFalse(ProbeJobs.busy(enemy), "goes on after the wearer woke up");
                    helper.assertTrue(wearing(wearer), "stripped awake halfway");
                } finally {
                    Ragdolls.set(wearer, false);
                    wearer.remove(Entity.RemovalReason.DISCARDED);
                }
            });
        });
        helper.succeed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE)
    public static void anybodyLootsACorpseButNobodyIsDressedByIt(GameTestHelper helper) {
        selfDress(false, () -> {
            ServerPlayer dead = player(helper, "dead");
            ServerPlayer enemy = player(helper, "enemy");
            wear(dead);
            Ragdolls.set(dead, true);
            Runnable spawn = Corpses.take(dead, dead.getGameProfile(), dead);
            helper.assertTrue(spawn != null, "the corpse system is off");
            HitRouter.inline(spawn);
            CorpseEntity corpse = helper.getLevel().getEntitiesOfClass(CorpseEntity.class,
                    dead.getBoundingBox().inflate(4), c -> c.owner().equals(Optional.of(dead.getUUID()))).getFirst();
            factions(Map.of(dead.getUUID(), RED, enemy.getUUID(), BLUE), () -> {
                helper.assertTrue(corpse.mayOpen(enemy), "corpse closed to others");
                corpse.transfer(enemy);
                helper.assertFalse(wearing(enemy), "looting dressed the looter");
                helper.assertTrue(enemy.getInventory().contains(suit()), "suit not looted");
            });
            corpse.discard();
        });
        helper.succeed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE)
    public static void aDispenserThrowsTheSuitOut(GameTestHelper helper) {
        ServerPlayer near = player(helper, "near");
        ArmorStand stand = stand(helper, near);
        BlockPos pos = stand.blockPosition().above();
        helper.getLevel().setBlockAndUpdate(pos, Blocks.DISPENSER.defaultBlockState()
                .setValue(DispenserBlock.FACING, Direction.DOWN));
        BlockSource source = new BlockSource(helper.getLevel(), pos, helper.getLevel().getBlockState(pos),
                (DispenserBlockEntity) helper.getLevel().getBlockEntity(pos));
        var behaviour = DispenserBlock.DISPENSER_REGISTRY.get(suit().getItem());
        selfDress(false, () -> {
            helper.assertTrue(behaviour.dispense(source, suit()).isEmpty(), "suit kept");
            helper.assertFalse(wearing(stand), "dispenser equipped it");
        });
        selfDress(true, () -> {
            behaviour.dispense(source, suit());
            helper.assertTrue(wearing(stand), "ordinary armour no longer dispensed");
        });
        helper.getLevel().removeBlock(pos, false);
        stand.discard();
        helper.succeed();
    }
}
