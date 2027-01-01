package com.wf.wflib.compat;

import com.wf.wflib.core.api.WFSystems;
import com.wf.wflib.ammo.api.CartridgeItem;
import com.wf.wflib.round.api.KineticShellItem;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;

import java.util.HashMap;
import java.util.Map;
import com.wf.wflib.missile.api.MissileItem;
import com.wf.wflib.tree.api.WFWood;
import com.wf.wflib.mine.api.MineItem;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.barrel.api.BarrelSpec;
import com.wf.wflib.barrel.api.SpareBarrelItem;

/**
 * Empty unit mass (kg) of wflib items. Presets carry their own mass (missile, mine, shell, calibre); the rest is
 * {@link #TABLE}, keyed by item path, blocks included. 0 = none known. Contents are added by the wfweight provider.
 */
public final class ItemMasses {
    /** Ammo can / drum / pod, devices, worn gear, placed blocks. */
    static final Map<String, Double> TABLE = Map.ofEntries(
            Map.entry("ammo_can_7_62x51", 1.9), Map.entry("ammo_can_12_7x99", 3.0),
            Map.entry("ammo_can_12_7x108", 3.0), Map.entry("ammo_can_40x53", 2.5), Map.entry("drum_20x102", 20.0),
            Map.entry("pod_gmlrs", 450.0), Map.entry("pod_atacms", 300.0),
            Map.entry("smoke_grenade", 0.5), Map.entry("aps_grenade", 1.2), Map.entry("flare_cartridge", 0.3),
            Map.entry("decoy_launcher", 2.5), Map.entry("portable_jammer", 5.0), Map.entry("loudspeaker", 6.0),
            Map.entry("camera_linker", 0.3), Map.entry("detonator", 0.5), Map.entry("door_key", 0.05),
            Map.entry("door_lock", 0.8), Map.entry("grid_key", 0.05), Map.entry("geiger_counter", 0.4),
            Map.entry("pda", 0.4), Map.entry("camera", 0.3), Map.entry("photo", 0.005), Map.entry("building_blueprint", 0.05), Map.entry("data_drive", 0.03), Map.entry("cache_manifest", 0.05), Map.entry("intel_drive", 0.15),
            Map.entry("laptop", 2.0), Map.entry("narcotics_brick", 1.0), Map.entry("battery", 0.09), Map.entry("soul", 0.33),
            Map.entry("crystal", 0.68), Map.entry("itcher", 0.2), Map.entry("sponge", 0.56), Map.entry("fireball", 0.92),
            Map.entry("sparkler", 0.04), Map.entry("glass_beads", 0.86), Map.entry("moonlight", 0.09),
            Map.entry("flash_artifact", 0.04), Map.entry("ice", 0.135), Map.entry("ring", 0.275), Map.entry("dummy", 0.09),
            Map.entry("stone_flower", 1.27), Map.entry("stone_blood", 0.305), Map.entry("lobster_eyes", 0.93),
            Map.entry("jellyfish", 0.78), Map.entry("meat_chunk", 0.31), Map.entry("pin", 0.25), Map.entry("bubble", 0.72),
            Map.entry("black_spray", 0.22), Map.entry("bracelet", 0.25), Map.entry("eye", 0.78), Map.entry("flame", 0.8),
            Map.entry("kolobok", 0.35), Map.entry("firefly", 0.32), Map.entry("wrenched", 1.01), Map.entry("pellicle", 0.4),
            Map.entry("oasis_heart", 0.69),
            Map.entry("compass", 1.89), Map.entry("death_lamp", 6.66), Map.entry("droplets", 0.4),
            Map.entry("empty", 0.19), Map.entry("full_empty", 1.8), Map.entry("goldfish", 0.745),
            Map.entry("gravi", 0.285), Map.entry("volat_emerald", 0.2375), Map.entry("nightstar", 0.2075),
            Map.entry("crystal_thorn", 0.42), Map.entry("sea_urchin", 0.43), Map.entry("thorn", 0.41),
            Map.entry("spring", 0.41), Map.entry("ball", 0.78), Map.entry("bat", 2.771),
            Map.entry("black_angel", 3.25), Map.entry("cell", 1.814), Map.entry("chain", 5.432),
            Map.entry("cocoon", 1.03), Map.entry("dragon_eye", 1.46), Map.entry("electron", 5.1),
            Map.entry("lamp", 0.94), Map.entry("fountain", 1.82), Map.entry("generator", 2.17),
            Map.entry("claw", 1.34), Map.entry("beacon", 1.746), Map.entry("medal", 2.96), Map.entry("moss", 0.62),
            Map.entry("moon", 0.8), Map.entry("thistle", 0.6), Map.entry("sandstone", 1.45),
            Map.entry("seraphim", 1.9), Map.entry("misers_skull", 2.82), Map.entry("spike", 1.498),
            Map.entry("phantom_star", 4.09), Map.entry("sun", 3.29), Map.entry("tapeworm", 0.83),
            Map.entry("scar", 1.3),
            Map.entry("headlamp", 0.12), Map.entry("soldier_spawn_egg", 0.05), Map.entry("test_player_spawn_egg", 0.05), Map.entry("detector_echo", 0.44), Map.entry("detector_bear", 0.36),
            Map.entry("detector_veles", 0.29), Map.entry("bolt", 0.05), Map.entry("cigarette", 0.001), Map.entry("tobacco_seeds", 0.001), Map.entry("tobacco_leaf", 0.05),
            Map.entry("dried_tobacco_leaf", 0.01), Map.entry("cut_tobacco", 0.005), Map.entry("wild_tobacco", 0.2), Map.entry("opium_poppy_seeds", 0.001), Map.entry("poppy_pod", 0.02),
            Map.entry("kerosene_bucket", 4.2), Map.entry("agent_orange_bucket", 4.5), Map.entry("napalm_bucket", 4.0),
            Map.entry("nvg_gen1", 2.0), Map.entry("nvg_pvs7", 0.68), Map.entry("nvg_pvs14", 0.4),
            Map.entry("nvg_pvs31", 0.85), Map.entry("nvg_gpnvg18", 0.5),
            Map.entry("plate_carrier", 2.0), Map.entry("test_ceramic_plate", 2.0), Map.entry("test_steel_plate", 3.2),
            Map.entry("combat_helmet", 1.4), Map.entry("riot_shield", 8.0), Map.entry("hazmat_suit", 4.0),
            Map.entry("mw_6b47", 1.5), Map.entry("mw_bearsuit", 3.0), Map.entry("mw_bearpants", 1.5),
            Map.entry("mw_uniform", 1.5), Map.entry("mw_exo", 12.0), Map.entry("exo_test", 12.0), Map.entry("exo_cell", 1.5), Map.entry("exo_cell_large", 4.0), Map.entry("mw_ghillie", 3.0),

            Map.entry("mining_charge", 5.0), Map.entry("slag", 40.0), Map.entry("fire_extinguisher", 6.0), Map.entry("cloth_flag", 1.0), Map.entry("painted_flag", 0.3), Map.entry("deep_mining_charge", 12.0),
            Map.entry("missile_listener_debug", 1.0), Map.entry("drone_net", 8.0), Map.entry("drone_pad", 40.0),
            Map.entry("cargo_shuttle", 60.0), Map.entry("landing_pad", 120.0), Map.entry("orbital_jammer", 150.0),
            Map.entry("missile_dispenser", 400.0), Map.entry("turret_interceptor", 900.0),
            Map.entry("turret_interceptor_supersonic", 1400.0), Map.entry("glyphid_nest", 200.0),
            Map.entry("glyphid_nest_reinforced", 400.0), Map.entry("glyphid_spawner", 100.0), Map.entry("glyphid_egg", 4.0),
            Map.entry("radar_surveillance", 800.0), Map.entry("early_warning_radar", 1500.0), Map.entry("radar_scope", 25.0), Map.entry("camera_monitor", 6.0),
            Map.entry("security_camera", 3.0), Map.entry("recon_hub", 60.0), Map.entry("grid_power_cell", 80.0),
            Map.entry("probe_radar", 25.0), Map.entry("probe_seismic", 15.0), Map.entry("probe_sonar", 20.0),
            Map.entry("probe_thermal", 12.0), Map.entry("probe_weather", 10.0),
            Map.entry("gravity_anomaly", 10.0), Map.entry("whirligig", 15.0), Map.entry("springboard", 20.0),
            Map.entry("electro", 10.0), Map.entry("burner", 10.0), Map.entry("acid", 10.0),
            Map.entry("steam", 10.0), Map.entry("flash", 10.0), Map.entry("ghost", 10.0), Map.entry("net", 10.0),
            Map.entry("ball_lightning", 10.0), Map.entry("liquid_gold", 10.0), Map.entry("green_dragon", 10.0),
            Map.entry("rebounder", 15.0), Map.entry("mephistopheles", 15.0), Map.entry("burnt_fuzz", 10.0),
            Map.entry("grabber", 10.0), Map.entry("comet", 10.0), Map.entry("radiation_field", 10.0),
            Map.entry("thermal_field", 10.0), Map.entry("acid_field", 10.0), Map.entry("no_gravity", 10.0),
            Map.entry("steam_vent", 10.0), Map.entry("psy_field", 10.0), Map.entry("radar", 10.0), Map.entry("darkness", 10.0),
            Map.entry("fire_door", 150.0), Map.entry("cargo_door", 400.0), Map.entry("blast_door", 1200.0),
            Map.entry("large_vehicle_door", 2000.0), Map.entry("qe_containment", 500.0),
            Map.entry("qe_sliding_door", 350.0), Map.entry("round_airlock_door", 300.0),
            Map.entry("secure_access_door", 120.0), Map.entry("silo_hatch", 3000.0),
            Map.entry("silo_hatch_large", 6000.0), Map.entry("sliding_blast_door", 1500.0),
            Map.entry("sliding_seal_door", 250.0), Map.entry("transition_seal", 200.0),
            Map.entry("vault_door", 2500.0), Map.entry("water_door", 180.0));
    private static final Map<String, Double> WOODS = woods();

    private ItemMasses() {
    }

    private static Map<String, Double> woods() {
        Map<String, Double> out = new HashMap<>();
        for (WFWood wood : WFWood.values()) {
            out.put(wood.id() + "_log", 2.4);
            out.put("stripped_" + wood.id() + "_log", 2.4);
            out.put(wood.id() + "_planks", 0.45);
            out.put(wood.id() + "_leaves", 0.1);
            out.put(wood.id() + "_sapling", 0.2);
            out.put(wood.id() + "_seed", 0.01);
        }
        return out;
    }

    public static double unit(Item item) {
        return switch (item) {
            case CartridgeItem c -> c.calibre().massKg();
            case KineticShellItem k -> k.preset().mass();
            case MissileItem m -> m.preset().massKg();
            case MineItem m when WFSystems.enabled("mine") -> m.preset().massKg();
            case SpareBarrelItem b when WFSystems.enabled("barrel") -> BarrelSpec.DEFAULT.spareKg();
            default -> {
                ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
                if (!id.getNamespace().equals(WFLib.MODID)) {
                    yield 0;
                }
                Double wood = WOODS.get(id.getPath());
                yield wood != null ? wood : TABLE.getOrDefault(id.getPath(), 0.0);
            }
        };
    }
}
