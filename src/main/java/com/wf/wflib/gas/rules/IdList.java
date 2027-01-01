package com.wf.wflib.gas.rules;

import com.wf.wflib.platform.ids.Ids;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Stream;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;

public final class IdList {
   public static final IdList ANY = new IdList(List.of(), false);
   private final List<String> text;
   private final List<IdList.Entry> only = new ArrayList<>();
   private final List<IdList.Entry> except = new ArrayList<>();

   private IdList(List<String> text, boolean blocks) {
      this.text = text;

      for (String entry : text) {
         if (entry.startsWith("!")) {
            this.except.add(new IdList.Entry(entry.substring(1), blocks));
         } else {
            this.only.add(new IdList.Entry(entry, blocks));
         }
      }
   }

   public static IdList of(String... entries) {
      return of(List.of(entries));
   }

   public static IdList of(List<String> entries) {
      return entries.isEmpty() ? ANY : new IdList(List.copyOf(entries), false);
   }

   public static IdList ofBlocks(String... entries) {
      return ofBlocks(List.of(entries));
   }

   public static IdList ofBlocks(List<String> entries) {
      return entries.isEmpty() ? ANY : new IdList(List.copyOf(entries), true);
   }

   public <T> boolean has(Holder<T> holder, ResourceKey<? extends Registry<T>> registry) {
      return (this.only.isEmpty() || anyMatches(this.only, holder, registry)) && !anyMatches(this.except, holder, registry);
   }

   private static <T> boolean anyMatches(List<IdList.Entry> entries, Holder<T> holder, ResourceKey<? extends Registry<T>> registry) {
      for (IdList.Entry entry : entries) {
         if (entry.matches(holder, registry)) {
            return true;
         }
      }

      return false;
   }

   public boolean has(EntityType<?> type) {
      return this.has(type.builtInRegistryHolder(), Registries.ENTITY_TYPE);
   }

   public boolean names(EntityType<?> type) {
      return anyMatches(this.only, type.builtInRegistryHolder(), Registries.ENTITY_TYPE);
   }

   public boolean has(BlockState block) {
      return (this.only.isEmpty() || anyMatches(this.only, block)) && !anyMatches(this.except, block);
   }

   private static boolean anyMatches(List<IdList.Entry> entries, BlockState block) {
      return entries.stream().anyMatch(entry -> entry.matches(block.getBlockHolder(), Registries.BLOCK) && entry.block.hasState(block));
   }

   public boolean has(Fluid fluid) {
      return this.has(fluid.builtInRegistryHolder(), Registries.FLUID);
   }

   public boolean hasName(String name) {
      return (this.only.isEmpty() || namesIt(this.only, name)) && !namesIt(this.except, name);
   }

   private static boolean namesIt(List<IdList.Entry> entries, String name) {
      return entries.stream().anyMatch(entry -> !entry.isTag && entry.id.toString().equals(name));
   }

   public void checkStates(Function<ResourceLocation, Block> blocks, List<String> problems) {
      Stream.concat(this.only.stream(), this.except.stream()).filter(entry -> !entry.isTag).forEach(entry -> {
         Block block = blocks.apply(entry.id);
         if (block != null) {
            entry.block.check(block, problems);
         }
      });
   }

   public List<ResourceLocation> ids() {
      List<ResourceLocation> ids = new ArrayList<>();
      this.only.stream().filter(entry -> !entry.isTag).forEach(entry -> ids.add(entry.id));
      this.except.stream().filter(entry -> !entry.isTag).forEach(entry -> ids.add(entry.id));
      return ids;
   }

   @Override
   public boolean equals(Object other) {
      return other instanceof IdList list && list.text.equals(this.text);
   }

   @Override
   public int hashCode() {
      return this.text.hashCode();
   }

   @Override
   public String toString() {
      return this.text.toString();
   }

   private static final class Entry {
      final ResourceLocation id;
      final boolean isTag;
      final BlockText block;
      TagKey<?> tag;

      Entry(String text, boolean blocks) {
         this.block = blocks ? BlockText.of(text) : new BlockText(text, Map.of());
         this.isTag = this.block.id().startsWith("#");
         this.id = Ids.tryParse(this.isTag ? this.block.id().substring(1) : this.block.id());
         if (this.id == null || this.id.getPath().isEmpty()) {
            throw new IllegalArgumentException("Not an id or a #tag: \"" + text + "\"");
         }
      }

      <T> boolean matches(Holder<T> holder, ResourceKey<? extends Registry<T>> registry) {
         if (!this.isTag) {
            return holder.is(this.id);
         }

         TagKey<?> key = this.tag;
         if (key == null || key.registry() != registry) {
            key = TagKey.create(registry, this.id);
            this.tag = key;
         }

         return holder.is((TagKey<T>) key);
      }
   }
}
