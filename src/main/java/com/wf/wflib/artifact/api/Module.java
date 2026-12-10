package com.wf.wflib.artifact.api;

import com.wf.wflib.armor.api.ProtectionType;

import java.util.Map;

/**
 * What one worn module does: Curios artefact, or installed in an armour piece's module slots
 * ({@code armor.api.module.ModuleSlots}). Rates per real second.
 *
 * @param immunity  share of a hit of the type taken away (a registered type answers with its nearest ancestor's);
 *                  stacked multiplicatively over every worn module; negative worsens
 * @param psy       share of psy (stress) gain kept off
 * @param health    share of max health restored (negative drains)
 * @param staminaPerTick share of full stamina a tick (WFWeight)
 * @param bleeding  wound closing share (a wound mod's {@link Modules#CLOTTER})
 * @param radiation RAD dosed (negative clears)
 * @param radShield RAD of incoming dose soaked ({@link Modules#shieldDose}; negative adds)
 * @param carry     kg onto carry capacity (WFWeight)
 * @param food      share of a full stomach; only negative applied (exhaustion)
 */
public record Module(Map<ProtectionType, Float> immunity, float psy, float health, double staminaPerTick,
                     float bleeding, float radiation, float radShield, float carry, float food) {
    public static final Module NONE = new Module(Map.of(), 0, 0, 0, 0, 0, 0, 0, 0);

    public Module {
        immunity = Map.copyOf(immunity);
    }

    public float immunity(ProtectionType type) {
        for (ProtectionType t = type; t != null; t = t.parent()) {
            Float v = immunity.get(t);
            if (v != null) {
                return v;
            }
        }
        return 0.0F;
    }
}
