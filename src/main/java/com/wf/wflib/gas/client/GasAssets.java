package com.wf.wflib.gas.client;

import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.repository.PackCompatibility;
import java.util.Optional;
import java.util.List;
import net.neoforged.neoforgespi.language.IModFileInfo;

import com.wf.wflib.gas.api.RegisteredGas;
import com.wf.wflib.gas.api.VolatileApi;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PackResources.ResourceOutput;
import net.minecraft.server.packs.metadata.MetadataSectionSerializer;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.world.flag.FeatureFlagSet;
import net.neoforged.neoforge.event.AddPackFindersEvent;
import net.neoforged.fml.ModList;

public final class GasAssets implements PackResources {
   private static final String ID = "wflib_gas_generated";
   private static final int FORMAT = 15;
   private final Map<ResourceLocation, byte[]> files = new HashMap<>();

   private GasAssets() {
      for (RegisteredGas gas : VolatileApi.gases()) {
         this.add(gas.blockId().withPath(path -> "blockstates/" + path + ".json"), "{\"variants\":{\"\":{\"model\":\"minecraft:block/air\"}}}");
         if (gas.hasCanister()) {
            this.add(
               gas.canisterId().withPath(path -> "models/item/" + path + ".json"),
               "{\"parent\":\"minecraft:item/generated\",\"textures\":{\"layer0\":\"minecraft:item/bucket\"}}"
            );
         }
      }
   }

   public static void onAddPacks(AddPackFindersEvent event) {
      if (event.getPackType() == PackType.CLIENT_RESOURCES && !VolatileApi.gases().isEmpty()) {
         GasAssets assets = new GasAssets();
         PackLocationInfo info = new PackLocationInfo(ID, Component.literal("Gas models"), PackSource.BUILT_IN, Optional.empty());
         Pack.ResourcesSupplier supplier = new Pack.ResourcesSupplier() {
            @Override
            public PackResources openPrimary(PackLocationInfo location) {
               return assets;
            }

            @Override
            public PackResources openFull(PackLocationInfo location, Pack.Metadata metadata) {
               return assets;
            }
         };
         Pack.Metadata metadata = new Pack.Metadata(Component.literal("Models of the registered gases"),
               PackCompatibility.COMPATIBLE, FeatureFlagSet.of(), List.of(), true);
         event.addRepositorySource(packs -> packs.accept(
               new Pack(info, supplier, metadata, new PackSelectionConfig(true, Pack.Position.BOTTOM, false))));
      }
   }

   private void add(ResourceLocation id, String json) {
      IModFileInfo mod = ModList.get().getModFileById(id.getNamespace());
      if (mod == null || !Files.exists(mod.getFile().findResource(new String[]{"assets", id.getNamespace(), id.getPath()}))) {
         this.files.put(id, json.getBytes(StandardCharsets.UTF_8));
      }
   }

   public IoSupplier<InputStream> getRootResource(String... path) {
      return null;
   }

   public IoSupplier<InputStream> getResource(PackType type, ResourceLocation id) {
      byte[] file = type == PackType.CLIENT_RESOURCES ? this.files.get(id) : null;
      return file == null ? null : () -> new ByteArrayInputStream(file);
   }

   public void listResources(PackType type, String namespace, String folder, ResourceOutput output) {
      if (type == PackType.CLIENT_RESOURCES) {
         this.files.forEach((id, file) -> {
            if (id.getNamespace().equals(namespace) && id.getPath().startsWith(folder + "/")) {
               output.accept(id, (IoSupplier)() -> new ByteArrayInputStream(file));
            }
         });
      }
   }

   public Set<String> getNamespaces(PackType type) {
      return type == PackType.CLIENT_RESOURCES ? this.files.keySet().stream().<String>map(ResourceLocation::getNamespace).collect(Collectors.toSet()) : Set.of();
   }

   public <T> T getMetadataSection(MetadataSectionSerializer<T> section) {
      return null;
   }

   @Override
   public PackLocationInfo location() {
      return new PackLocationInfo(ID, Component.literal("Gas models"), PackSource.BUILT_IN, Optional.empty());
   }

   public void close() {
   }
}
