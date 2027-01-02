package com.wf.wflib.emote.gametest;

import com.mojang.authlib.GameProfile;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.emote.EmotePlayback;
import com.wf.wflib.emote.api.Emotes;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

@PrefixGameTestTemplate(false)
public class EmoteGameTest {
    private static final ResourceLocation PUMP = Ids.of(WFLib.MODID, "knee_pump"), KICKS = Ids.of(WFLib.MODID, "squat_kicks");

    private static ServerPlayer stand(GameTestHelper helper, String name) {
        helper.setBlock(new BlockPos(1, 1, 1), Blocks.STONE);
        ServerPlayer p = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.nameUUIDFromBytes(name.getBytes()), name));
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 2, 1.5));
        p.moveTo(at.x, at.y, at.z, 0, 0);
        p.setOnGround(true);
        return p;
    }

    @GameTest(templateNamespace = WFLib.MODID, template = "empty")
    public static void playsSwitchesAndBlendsOut(GameTestHelper helper) {
        ServerPlayer p = stand(helper, "emote_switch");
        helper.assertTrue(Emotes.play(p, PUMP), "refused");
        helper.runAfterDelay(15, () -> {
            helper.assertTrue(PUMP.equals(Emotes.playing(p)), "stopped by itself");
            helper.assertTrue(Emotes.play(p, KICKS) && KICKS.equals(Emotes.playing(p)), "not switched");
            Emotes.stop(p);
            helper.assertTrue(Emotes.playing(p) == null && EmotePlayback.SERVER.active(p.getId()), "cut instead of blended");
        });
        helper.runAfterDelay(60, () -> {
            helper.assertFalse(EmotePlayback.SERVER.active(p.getId()), "never ended");
            helper.succeed();
        });
    }

    @GameTest(templateNamespace = WFLib.MODID, template = "empty")
    public static void onlyAFreeStandingPlayerEmotes(GameTestHelper helper) {
        ServerPlayer p = stand(helper, "emote_free");
        helper.assertFalse(Emotes.play(p, Ids.of(WFLib.MODID, "no_such_emote")), "unknown emote played");
        p.setOnGround(false);
        helper.assertFalse(Emotes.play(p, PUMP), "played in the air");
        p.setOnGround(true);
        helper.assertTrue(Emotes.play(p, PUMP), "refused");
        p.moveTo(p.getX() + 1, p.getY(), p.getZ());
        helper.runAfterDelay(3, () -> {
            helper.assertTrue(Emotes.playing(p) == null, "kept playing after being moved");
            helper.succeed();
        });
    }
}
