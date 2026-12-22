package com.wf.wflib.artifact.api;

import com.wf.wflib.armor.api.ProtectionType;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.List;
import com.wf.wflib.platform.ids.Ids;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArtifactsTest {
    @Test
    void immunitiesStackOneAfterAnother() {
        float crystal = Artifact.CRYSTAL.immunity(Artifact.Hit.BURN);
        float itcher = Artifact.ITCHER.immunity(Artifact.Hit.BURN);
        assertEquals((1 - crystal) * (1 - itcher), Modules.damageScale(List.of(Artifact.CRYSTAL.module(),
                Artifact.ITCHER.module()), ProtectionType.THERMAL), 1e-6F);
        assertEquals(1.0F, Modules.damageScale(List.of(Artifact.CRYSTAL.module()), null));
        assertEquals(1.0F - Artifact.CRYSTAL.immunity(Artifact.Hit.CHEMICAL),
                Modules.damageScale(List.of(Artifact.CRYSTAL.module()), ProtectionType.CHEMICAL), 1e-6F);
    }

    @Test
    void sameKindStacksMultiplicatively() {
        Artifact sponge = Artifact.SPONGE;
        Module m = sponge.module();
        float s = Modules.damageScale(List.of(m, m, m, m, m, m, m, m), ProtectionType.IMPACT);
        assertEquals((float) Math.pow(1 - sponge.immunity(Artifact.Hit.STRIKE), 8), s, 1e-6F);
    }

    @Test
    void registeredChildTypeAnswersWithItsParent() {
        assertEquals(Artifact.CRYSTAL.immunity(Artifact.Hit.BURN), Artifact.CRYSTAL.module().immunity(
                ProtectionType.THERMAL), 1e-6F);
        assertEquals(Artifact.MOONLIGHT.immunity(Artifact.Hit.PSY), Artifact.MOONLIGHT.module().psy(), 1e-6F);
    }

    @Test
    void shieldSoaksUpToItsBudget() {
        assertArrayEquals(new double[] {0.0D, 3.0D}, Modules.shield(2.0D, 5.0D), 1e-9);
        assertArrayEquals(new double[] {1.0D, 0.0D}, Modules.shield(6.0D, 5.0D), 1e-9);
        assertArrayEquals(new double[] {6.0D, 0.0D}, Modules.shield(4.0D, -2.0D), 1e-9);
    }

    @Test
    void shieldRateIsGammaUnitsPerGameSecond() {
        assertEquals(0.00043F * Artifact.TIME_FACTOR * Artifact.RAD_PER_UNIT, Artifact.SOUL.module().radShield(), 1e-4F);
        assertEquals(0.0F, Artifact.CRYSTAL.module().radShield());
    }

    @Test
    void restoresRunOnGameTime() {
        assertEquals(0.0003F * 6.0F * 20.0F, Artifact.SOUL.healthPerSecond(20.0F), 1e-6F);
        assertEquals(0.00408F * 6.0F, Artifact.GLASS_BEADS.bleedingPerSecond(), 1e-6F);
        assertEquals(0.00066D * 6.0D / 20.0D, Artifact.BATTERY.staminaPerTick(), 1e-9D);
        assertEquals(-0.1F * 6.0F * 20.0F, Artifact.DEATH_LAMP.foodPerSecond(), 1e-4F);
        assertEquals(14.0F, Artifact.GRAVI.carry());
    }

    /** Every model, texture (blended glows' bloom too) and particle group an artefact names is in the jar. */
    @Test
    void everyAssetIsThere() {
        for (Artifact a : Artifact.ALL) {
            assertTrue(exists(a.model()), a.model().toString());
            a.slots().forEach((slot, tex) -> {
                assertTrue(exists(tex), a.id() + " " + tex);
                if (Artifact.bloomSlot(slot)) {
                    assertTrue(exists(Artifact.bloomOf(tex)), a.id() + " bloom " + tex);
                }
            });
            for (String fx : new String[] {a.idleFx(), a.showFx()}) {
                if (fx != null) {
                    assertTrue(exists(Ids.of("wflib", "xray/particles/" + fx + ".pg")),
                            a.id() + " " + fx);
                }
            }
        }
    }

    private static boolean exists(ResourceLocation r) {
        return ArtifactsTest.class.getResource("/assets/" + r.getNamespace() + "/" + r.getPath()) != null;
    }

    @Test
    void idsAreUnique() {
        assertEquals(Artifact.ALL.size(), Artifact.ALL.stream().map(Artifact::id).distinct().count());
    }
}
