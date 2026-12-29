package com.wf.wflib.armor.gametest;

import com.wf.wflib.core.api.HitRouter;

import com.wf.wflib.armor.api.shield.ShieldItem;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.grenade.api.FragRays;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.round.api.KineticPreset;
import com.wf.wflib.round.api.KineticPresets;
import com.wf.wflib.round.api.Rounds;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Rounds against a held shield. Holder faces +z; rounds come along -z. One batch each: bursts reach the next plot. */
@PrefixGameTestTemplate(false)
public class ShieldGameTest {
    private static final String BATCH = "wflib_shield";
    private static final String PISTOL = "wflib:9x19/ball", RIFLE = "wflib:5.56x45/ball";
    private static final int UP = 8;

    @GameTest(templateNamespace = WFLib.MODID, template = "empty", batch = BATCH + "_a")
    public static void aRaisedShieldStopsAPistolRoundAndWears(GameTestHelper h) {
        Husk holder = husk(h, 0, true);
        ready(h, holder, () -> {
            boolean alive = fire(h, PISTOL, holder, 1.1);
            h.assertTrue(!alive && holder.getHealth() == holder.getMaxHealth(), "hurt " + holder.getHealth() + " alive " + alive);
            h.assertTrue(holder.getOffhandItem().getDamageValue() == 3, "wear " + holder.getOffhandItem().getDamageValue());
        });
    }

    @GameTest(templateNamespace = WFLib.MODID, template = "empty", batch = BATCH + "_b")
    public static void aRifleRoundComesThroughWeaker(GameTestHelper h) {
        Husk holder = husk(h, 0, true);
        Husk bare = husk(h, 6, false);
        ready(h, holder, () -> {
            fire(h, RIFLE, holder, 1.1);
            fire(h, RIFLE, bare, 1.1);
            float shielded = holder.getMaxHealth() - holder.getHealth(), full = bare.getMaxHealth() - bare.getHealth();
            h.assertTrue(shielded > 0 && shielded < full * 0.6F, "shielded " + shielded + " bare " + full);
        });
    }

    @GameTest(templateNamespace = WFLib.MODID, template = "empty", batch = BATCH + "_c")
    public static void whoeverStandsBehindIsCovered(GameTestHelper h) {
        Husk holder = husk(h, 0, true);
        Husk behind = husk(h, 0, false);
        behind.moveTo(holder.getX(), holder.getY(), holder.getZ() - 1.0, 0, 0);
        ready(h, holder, () -> {
            fire(h, PISTOL, behind, 1.1);
            h.assertTrue(behind.getHealth() == behind.getMaxHealth() && holder.getHealth() == holder.getMaxHealth(),
                    "behind " + behind.getHealth() + " holder " + holder.getHealth());
        });
    }

    @GameTest(templateNamespace = WFLib.MODID, template = "empty", batch = BATCH + "_d")
    public static void legsAndALoweredShieldLeaveTheFrontOpen(GameTestHelper h) {
        Husk legs = husk(h, 0, true);
        Husk lowered = husk(h, 6, true);
        ready(h, legs, () -> {
            fire(h, PISTOL, legs, 0.35);
            fire(h, PISTOL, lowered, 1.1);
            h.assertTrue(legs.getHealth() < legs.getMaxHealth(), "legs covered");
            h.assertTrue(lowered.getHealth() < lowered.getMaxHealth(), "lowered shield covers the front");
        });
    }

    /** Seen from 1 m, plate / padded husk box solid angle ~ 1.3 / 3.7 sr. */
    @GameTest(templateNamespace = WFLib.MODID, template = "empty", batch = BATCH + "_e")
    public static void fragmentsStopOnThePlate(GameTestHelper h) {
        Husk holder = husk(h, 0, true);
        Husk bare = husk(h, 12, false);
        ready(h, holder, () -> {
            int shielded = frags(h, holder), open = frags(h, bare);
            h.assertTrue(shielded > 0 && shielded < open * 0.75, "shielded " + shielded + " open " + open);
        });
    }

    private static int frags(GameTestHelper h, Husk at) {
        return FragRays.burst(h.getLevel(), at.position().add(0, 1.2, 1), 4000, 4, 0.01F, 10, null, null,
                RandomSource.create(5)).hits();
    }

    private static void ready(GameTestHelper h, Husk holder, Runnable then) {
        h.runAfterDelay(2, () -> holder.startUsingItem(InteractionHand.OFF_HAND));
        h.runAfterDelay(2 + UP, () -> {
            try {
                then.run();
            } finally {
                h.getLevel().getEntitiesOfClass(Husk.class, holder.getBoundingBox().inflate(16)).forEach(Husk::discard);
            }
            h.succeed();
        });
    }

    private static boolean fire(GameTestHelper h, String preset, Husk at, double height) {
        ServerLevel level = h.getLevel();
        KineticPreset p = KineticPresets.get(Ids.parse(preset));
        long key = Rounds.launch(level, p, at.position().add(0, height, 4), new Vec3(0, 0, -p.muzzleSpeed()), null, null);
        boolean[] alive = new boolean[1];
        HitRouter.inline(() -> alive[0] = Rounds.step(level, key));
        Rounds.destroy(level, key);
        return alive[0];
    }

    private static Husk husk(GameTestHelper h, int x, boolean shield) {
        ServerLevel level = h.getLevel();
        Vec3 at = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(1, 2, 1))).add(x, 10, 0);
        Husk husk = EntityType.HUSK.create(level);
        husk.moveTo(at.x, at.y, at.z, 0, 0);
        husk.setYHeadRot(0);
        husk.setYBodyRot(0);
        husk.setNoAi(true);
        husk.setNoGravity(true);
        husk.setPersistenceRequired();
        if (shield) {
            husk.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(ShieldItem.RIOT.get()));
        }
        level.addFreshEntity(husk);
        return husk;
    }
}
