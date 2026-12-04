package com.wf.wflib.artifact;

import com.wf.wflib.artifact.api.Artifact;
import com.wf.wflib.artifact.api.ArtifactContent;
import com.wf.wflib.artifact.api.ArtifactItem;
import com.wf.wflib.artifact.api.Artifacts;
import com.wf.wflib.artifact.api.ZoneArtifact;
import com.wf.wflib.artifact.client.ZoneArtifactClientSetup;
import com.wf.wflib.core.api.CreativeTabs;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.core.api.WFSystem;
import com.wf.wflib.core.api.WFSystems;
import com.wf.wflib.hazard.api.DoseShields;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.Set;

/** STALKER artefacts (~110 items, worn in Curios) and the {@link ZoneArtifact} that carries one in the world. */
public final class ZoneArtifactSystem implements WFSystem {
    private static final String API = "com/wf/wflib/artifact/";

    @Override
    public String id() {
        return "zone_artifacts";
    }

    @Override
    public Set<String> requires() {
        return Set.of("artifact");
    }

    @Override
    public Set<String> embeddedMarkers() {
        return Set.of(API + "api/Artifact", API + "api/Artifacts", API + "api/ArtifactItem", API + "api/ZoneArtifact",
                API + "api/Element", API + "api/client/ArtifactRenderer", API + "client/",
                API + "detect/client/ZoneArtifactClient", API + "detect/client/ZoneArtifactRenderer");
    }

    @Override
    public void register(IEventBus modBus, ModContainer container) {
        CreativeTabs.contribute("zone_artifacts", 451, out -> ArtifactContent.ARTIFACTS.values().forEach(a -> out.accept(a.get())));
        DeferredRegister<Item> items = DeferredRegister.create(Registries.ITEM, WFLib.MODID);
        for (Artifact a : Artifact.ALL) {
            items.register(a.id(), () -> new ArtifactItem(a, new Item.Properties().stacksTo(1)));
        }
        items.register(modBus);
        DeferredRegister<EntityType<?>> entities = DeferredRegister.create(Registries.ENTITY_TYPE, WFLib.MODID);
        entities.register("zone_artifact", () -> EntityType.Builder.<ZoneArtifact>of(ZoneArtifact::new, MobCategory.MISC)
                .sized(0.3F, 0.3F).clientTrackingRange(4).updateInterval(2).build("zone_artifact"));
        entities.register(modBus);
        Artifacts.register();
        if (WFSystems.enabled("hazard")) {
            DoseShields.SHIELDS.register(ResourceLocation.fromNamespaceAndPath(WFLib.MODID, "artifact"), 0,
                    Artifacts::shieldDose);
        }
    }

    @Override
    public void registerClient(IEventBus modBus) {
        ZoneArtifactClientSetup.register(modBus);
    }
}
