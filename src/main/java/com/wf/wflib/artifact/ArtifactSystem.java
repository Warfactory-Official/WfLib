package com.wf.wflib.artifact;

import com.wf.wflib.artifact.api.ArtifactContent;
import com.wf.wflib.artifact.api.BoltEntity;
import com.wf.wflib.artifact.api.Bolts;
import com.wf.wflib.artifact.api.DetectorItem;
import com.wf.wflib.artifact.api.DetectorTier;
import com.wf.wflib.artifact.client.ArtifactClientSetup;
import com.wf.wflib.artifact.detect.BoltItem;
import com.wf.wflib.core.api.WFSystem;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.Set;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.artifact.api.ArtifactSounds;
import com.wf.wflib.core.api.CreativeTabs;

/** Detectors, thrown bolts, worn modules ({@code api.Modules}); the artefacts themselves are {@link ZoneArtifactSystem}. */
public final class ArtifactSystem implements WFSystem {
    @Override
    public String id() {
        return "artifact";
    }

    @Override
    public boolean defaultEnabled() {
        return false;
    }

    @Override
    public Set<String> requires() {
        return Set.of("xray", "armor");
    }

    @Override
    public void register(IEventBus modBus, ModContainer container) {
        CreativeTabs.contribute("artifact", 450, out -> {
            out.accept(ArtifactContent.DETECTOR_ECHO.get());
            out.accept(ArtifactContent.DETECTOR_BEAR.get());
            out.accept(ArtifactContent.DETECTOR_VELES.get());
            out.accept(ArtifactContent.BOLT_ITEM.get());
        });
        DeferredRegister<Item> items = DeferredRegister.create(Registries.ITEM, WFLib.MODID);
        items.register("detector_echo", () -> new DetectorItem(DetectorTier.ECHO, new Item.Properties().stacksTo(1)));
        items.register("detector_bear", () -> new DetectorItem(DetectorTier.BEAR, new Item.Properties().stacksTo(1)));
        items.register("detector_veles", () -> new DetectorItem(DetectorTier.VELES, new Item.Properties().stacksTo(1)));
        items.register("bolt", () -> new BoltItem(new Item.Properties()));
        items.register(modBus);
        DeferredRegister<EntityType<?>> entities = DeferredRegister.create(Registries.ENTITY_TYPE, WFLib.MODID);
        entities.register("bolt", () -> EntityType.Builder.<BoltEntity>of(BoltEntity::new, MobCategory.MISC)
                .sized(0.15F, 0.15F).clientTrackingRange(4).updateInterval(1).build("bolt"));
        entities.register(modBus);
        ArtifactSounds.register(modBus);
        Bolts.register();
        com.wf.wflib.artifact.api.Modules.register();
        if (com.wf.wflib.core.api.WFSystems.enabled("hazard")) {
            com.wf.wflib.hazard.api.DoseShields.SHIELDS.register(
                    net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(WFLib.MODID, "modules"), 0,
                    com.wf.wflib.artifact.api.Modules::shieldDose);
        }
    }

    @Override
    public void registerClient(IEventBus modBus) {
        ArtifactClientSetup.register(modBus);
    }
}
