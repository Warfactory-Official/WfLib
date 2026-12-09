package com.wf.wflib.core.api;

import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * {@code <modid>-systems.toml}: one boolean per non-mandatory system id. STARTUP configs load inside {@code registerConfig}.
 * Nested (jar-in-jar) mod: fresh file defaults everything off, requirements turn systems on silently and the file is
 * rewritten to the effective set at {@link WFSystems#close()}.
 */
final class SystemsConfig {
    private SystemsConfig() {}

    static String file(String modId) {
        return modId + "/systems.toml";
    }

    static boolean nested(ModContainer container) {
        return container.getModInfo().getOwningFile().getFile().getDiscoveryAttributes().parent() != null;
    }

    record Loaded(Predicate<String> configured, boolean nested, Consumer<Set<String>> reflect) {}

    static Loaded register(String modId, ModContainer container, List<? extends WFSystem> systems) {
        boolean nested = nested(container);
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.comment("System on/off. A system another one needs is turned on anyway, with a loading warning.")
                .push("systems");
        Map<String, ModConfigSpec.BooleanValue> values = new LinkedHashMap<>();
        for (WFSystem system : systems) {
            if (!system.mandatory()) {
                values.put(system.id(), builder.define(system.id(), !nested && system.defaultEnabled()));
            }
        }
        builder.pop();
        ModConfigSpec spec = builder.build();
        container.registerConfig(ModConfig.Type.STARTUP, spec, file(modId));
        Consumer<Set<String>> reflect = effective -> {
            boolean changed = false;
            for (Map.Entry<String, ModConfigSpec.BooleanValue> e : values.entrySet()) {
                boolean on = effective.contains(e.getKey());
                if (e.getValue().get() != on) {
                    e.getValue().set(on);
                    changed = true;
                }
            }
            if (changed) {
                spec.save();
            }
        };
        return new Loaded(id -> !values.containsKey(id) || values.get(id).get(), nested, reflect);
    }
}
