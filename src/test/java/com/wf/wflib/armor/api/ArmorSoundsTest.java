package com.wf.wflib.armor.api;

import com.wf.wflib.armor.ArmorResolver;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ArmorSoundsTest {

    private static ArmorLayer layer(String id, double dt, double blunt, double wornFloor) {
        return ArmorLayer.pristine(ArmorSpec.builder(id, 1000).wornFloor(wornFloor)
                .row(ProtectionType.KINETIC, dt, 0.2D, 2.0D, 0.0D, blunt).build());
    }

    private static ArmorSounds.Struck heard(boolean head, ArmorLayer... worn) {
        List<ArmorLayer> layers = List.of(worn);
        return ArmorSounds.struck(layers, ArmorResolver.resolve(layers, ProtectionType.KINETIC, 10.0D), head);
    }

    @Test
    void thePlateIsHeardThroughItsCarrier() {
        ArmorLayer carrier = layer("carrier", 2, 0.3D, 0.25D);
        assertEquals(ArmorSounds.Struck.SOFT, heard(false, carrier));
        assertEquals(ArmorSounds.Struck.PLATE, heard(false, carrier, layer("steel", 25, 0.1D, 0.4D)));
        assertEquals(ArmorSounds.Struck.CERAMIC, heard(false, carrier, layer("alumina", 35, 0.08D, 0.0D)));
        assertEquals(ArmorSounds.Struck.HELMET, heard(true, carrier));
    }
}
