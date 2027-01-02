package com.wf.wflib.flag.gametest;

import com.mojang.authlib.GameProfile;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.flag.FlagPlacement;
import com.wf.wflib.flag.ServerFlags;
import com.wf.wflib.flag.api.FlagChoice;
import com.wf.wflib.flag.api.FlagContent;
import com.wf.wflib.flag.api.FlagDefaults;
import com.wf.wflib.flag.api.FlagEntity;
import com.wf.wflib.flag.api.FlagRefusal;
import com.wf.wflib.flag.api.FlagSize;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Vector3f;

import java.util.List;
import java.util.UUID;

@PrefixGameTestTemplate(false)
public class FlagGameTest {
    private static final BlockPos BLOCK = new BlockPos(1, 3, 1);

    @GameTest(templateNamespace = WFLib.MODID, template = "empty", skyAccess = true, timeoutTicks = 300)
    public static void aPoleStandsAndFallsWithItsBlock(GameTestHelper helper) {
        helper.setBlock(BLOCK, Blocks.STONE);
        FlagEntity flag = put(helper, false, false, new Vec3(0, 1, 0), null);
        Vec3 up = new Vec3(flag.facing().transform(new Vector3f(0, 1, 0)));
        helper.assertTrue(up.y > 0.99, "pole not upright: " + up);
        helper.setBlock(BLOCK, Blocks.AIR);
        helper.runAfterDelay(110, () -> {
            List<ItemEntity> dropped = helper.getLevel().getEntitiesOfClass(ItemEntity.class, area(helper),
                    e -> e.getItem().is(FlagContent.CLOTH_FLAG.get()));
            boolean gone = flag.isRemoved();
            dropped.forEach(ItemEntity::discard);
            flag.discard();
            helper.assertTrue(gone && dropped.size() == 1, "gone " + gone + ", dropped " + dropped.size());
            helper.succeed();
        });
    }

    @GameTest(templateNamespace = WFLib.MODID, template = "empty", skyAccess = true)
    public static void aBannerHangsDownAWallAndUnderACeiling(GameTestHelper helper) {
        helper.setBlock(BLOCK, Blocks.STONE);
        for (Vec3 side : List.of(new Vec3(1, 0, 0), new Vec3(0, -1, 0))) {
            FlagEntity flag = put(helper, false, true, side, null);
            AABB box = flag.getBoundingBox();
            Vec3 out = new Vec3(flag.facing().transform(new Vector3f(0, 0, 1)));
            flag.discard();
            float drop = flag.choice().drop(1.5f);
            helper.assertTrue(flag.choice().turned(1.5f) && drop > flag.choice().edge(1.5f), "wide picture not hung by its hoist");
            helper.assertTrue(Math.abs(flag.getY() - box.minY - drop) < 0.1, side + ": hangs " + (flag.getY() - box.minY));
            helper.assertTrue(side.y != 0 || out.dot(side) > 0.99, "faces " + out);
        }
        put(helper, false, true, new Vec3(0, 1, 0), FlagRefusal.SURFACE);
        helper.setBlock(BLOCK.offset(1, -1, 0), Blocks.STONE);
        put(helper, false, true, new Vec3(1, 0, 0), FlagRefusal.ROOM);
        helper.setBlock(BLOCK.offset(1, -1, 0), Blocks.AIR);
        helper.setBlock(BLOCK, Blocks.AIR);
        helper.succeed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = "empty", skyAccess = true)
    public static void aPaintedFlagLiesFlatAndNeedsAFlatFace(GameTestHelper helper) {
        helper.setBlock(BLOCK, Blocks.STONE);
        FlagEntity flag = put(helper, true, false, new Vec3(0, 0, 1), null);
        Vec3 out = new Vec3(flag.facing().transform(new Vector3f(0, 0, 1)));
        double face = helper.absoluteVec(Vec3.atCenterOf(BLOCK).add(0, 0, 0.5)).z;
        flag.discard();
        helper.assertTrue(out.z > 0.99 && Math.abs(flag.getZ() - face) < 0.02 && flag.roomHeight() > 0.2,
                "faces " + out + ", off the wall " + (flag.getZ() - face) + ", room " + flag.roomHeight());
        helper.setBlock(BLOCK, Blocks.LIGHTNING_ROD);
        put(helper, true, false, new Vec3(0, 0, 1), FlagRefusal.UNEVEN);
        helper.setBlock(BLOCK, Blocks.AIR);
        helper.succeed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = "empty", skyAccess = true)
    public static void aFlagSurvivesSavingAndComesOffAsItsItem(GameTestHelper helper) {
        helper.setBlock(BLOCK, Blocks.STONE);
        FlagEntity flag = put(helper, false, true, new Vec3(1, 0, 0), null);
        CompoundTag saved = new CompoundTag();
        flag.saveWithoutId(saved);
        FlagEntity copy = new FlagEntity(FlagContent.FLAG.get(), helper.getLevel());
        copy.load(saved);
        helper.assertTrue(copy.choice().equals(flag.choice()) && copy.facing().equals(flag.facing(), 1e-5f)
                && copy.getBoundingBox().getCenter().distanceTo(flag.getBoundingBox().getCenter()) < 1e-3, "loaded " + copy.choice());
        FakePlayer player = player(helper);
        helper.assertTrue(flag.interact(player, InteractionHand.MAIN_HAND) == InteractionResult.PASS, "came off without sneaking");
        player.setShiftKeyDown(true);
        flag.interact(player, InteractionHand.MAIN_HAND);
        helper.setBlock(BLOCK, Blocks.AIR);
        helper.assertTrue(flag.isRemoved() && player.getInventory().contains(s -> s.is(FlagContent.CLOTH_FLAG.get())
                && flag.choice().equals(s.get(FlagContent.FLAG_CHOICE.get()))), "item not returned");
        helper.succeed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = "empty", skyAccess = true)
    public static void theServerOffersTheFlagsOfItsMods(GameTestHelper helper) {
        helper.assertTrue(ServerFlags.offers(FlagDefaults.WHITE) && ServerFlags.offers(Ids.of(WFLib.MODID, "country/france"))
                && !ServerFlags.offers(Ids.of(WFLib.MODID, "country/atlantis")), "bundled flags not listed");
        helper.succeed();
    }

    private static AABB area(GameTestHelper helper) {
        return new AABB(helper.absolutePos(BLOCK)).inflate(5);
    }

    private static FakePlayer player(GameTestHelper helper) {
        FakePlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "flag_hand"));
        player.moveTo(helper.absoluteVec(Vec3.atCenterOf(BLOCK).add(2, 0, 2)));
        return player;
    }

    /** Against {@code side} of {@link #BLOCK}; the flag, or null where {@code expected} is a refusal. */
    private static FlagEntity put(GameTestHelper helper, boolean painted, boolean banner, Vec3 side, FlagRefusal expected) {
        ItemStack stack = FlagContent.stack(painted, new FlagChoice(FlagDefaults.PLAIN.image(), painted ? FlagSize.LARGE : FlagSize.SMALL, banner), "");
        Vec3 centre = helper.absoluteVec(Vec3.atCenterOf(BLOCK));
        FlagRefusal refusal = FlagPlacement.place(player(helper), stack, null, centre.add(side.scale(1.2)), centre, 1.5f);
        helper.assertTrue(refusal == expected, side + ": " + refusal + " instead of " + expected);
        helper.assertTrue(stack.getCount() == (refusal == null ? 0 : 1), "stack " + stack.getCount());
        return refusal != null ? null : helper.getLevel().getEntitiesOfClass(FlagEntity.class, area(helper)).getFirst();
    }
}
