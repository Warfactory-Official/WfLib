package com.wf.wflib.gas.api;



import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.core.api.WFLib;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import com.wf.wflib.gas.world.DayClimate;
import com.wf.wflib.gas.world.GasStore;
import com.wf.wflib.gas.net.GasEditsPacket;
import com.wf.wflib.gas.net.GasNetwork;
import com.wf.wflib.gas.sim.GasTable;
import com.wf.wflib.gas.rules.IdList;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BiFunction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import net.neoforged.neoforge.event.TagsUpdatedEvent.UpdateCause;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;

public final class GasDataPacks extends SimplePreparableReloadListener<Map<String, Map<ResourceLocation, JsonElement>>> {
   private static final Gson GSON = new Gson();
   private static final List<String> FOLDERS = List.of("gases", "gas_sources", "gas_reactions", "gas_ducts", "gas_climate");
   private static Map<String, String> edits = Map.of();

   private GasDataPacks() {
   }

   @SubscribeEvent
   public static void onReloadListeners(AddReloadListenerEvent event) {
      event.addListener(new GasDataPacks());
   }

   @SubscribeEvent
   public static void onTags(TagsUpdatedEvent event) {
      if (event.getUpdateCause() == UpdateCause.SERVER_DATA_LOAD) {
         GasStore.forgetRules();
      }
   }

   @SubscribeEvent
   public static void onSync(OnDatapackSyncEvent event) {
      GasEditsPacket packet = new GasEditsPacket(edits);
      event.getRelevantPlayers().forEach(player -> PacketDistributor.sendToPlayer(player, packet));
   }

   protected Map<String, Map<ResourceLocation, JsonElement>> prepare(ResourceManager manager, ProfilerFiller profiler) {
      Map<String, Map<ResourceLocation, JsonElement>> found = new HashMap<>();

      for (String folder : FOLDERS) {
         Map<ResourceLocation, JsonElement> files = new TreeMap<>();
         SimpleJsonResourceReloadListener.scanDirectory(manager, folder, GSON, files);
         found.put(folder, files);
      }

      return found;
   }

   protected void apply(Map<String, Map<ResourceLocation, JsonElement>> found, ResourceManager manager, ProfilerFiller profiler) {
      Map<String, JsonObject> gases = new TreeMap<>();
      found.get("gases").forEach((id, json) -> {
         List<String> problems = new ArrayList<>();
         if (!(GasTable.find(id.toString()) instanceof GasType)) {
            problems.add("there is no gas '" + id + "' to edit. New gases go in config/wflib/gases");
         } else if (!json.isJsonObject()) {
            problems.add("the file must be a JSON object: { ... }");
         } else {
            gases.put(id.toString(), json.getAsJsonObject());
         }

         report("gases", id, problems);
      });
      edit(gases).forEach((gas, problems) -> report("gases", Ids.parse(gas), (List<String>)problems));
      Map<String, String> sent = new TreeMap<>();
      gases.forEach((gas, json) -> sent.put(gas, json.toString()));
      edits = sent;
      List<GasSource> sources = rules("gas_sources", found, GasRuleJson::source, GasDataPacks::check).stream().filter(source -> source.volume() > 0).toList();
      List<GasReaction> reactions = rules("gas_reactions", found, GasRuleJson::reaction, GasDataPacks::check);
      List<GasDuct> ducts = rules("gas_ducts", found, GasRuleJson::duct, (duct, problems) -> checkBlocks(duct.blocks(), problems));
      VolatileApi.useDataRules(sources, reactions, ducts);
      List<DayClimate.Edit> climate = rules("gas_climate", found, GasRuleJson::climate, (edit, problems) -> {});
      DayClimate.use(climate);
      GasStore.forgetRules();
      LogUtils.getLogger()
         .info(
            "Datapacks: {} gas edits, {} gas sources, {} gas reactions, {} gas ducts, {} climate edits",
            new Object[]{gases.size(), sources.size(), reactions.size(), ducts.size(), climate.size()}
         );
   }

   private static Map<String, List<String>> edit(Map<String, JsonObject> gases) {
      Map<String, List<String>> problems = new TreeMap<>();

      for (RegisteredGas gas : VolatileApi.gases()) {
         if (gas.behavior() instanceof GasType type) {
            List<String> found = new ArrayList<>();
            GasJson.editLive(gases.get(gas.name()), type, found);
            if (gases.containsKey(gas.name())) {
               found.addAll(missing(type));
            }

            problems.put(gas.name(), found);
         }
      }

      return problems;
   }

   public static void useServerEdits(Map<String, String> edits) {
      Map<String, JsonObject> gases = new TreeMap<>();
      edits.forEach((gas, json) -> gases.put(gas, GasJson.parse(json, new ArrayList<>())));
      edit(gases);
   }

   private static <T> List<T> rules(
      String folder, Map<String, Map<ResourceLocation, JsonElement>> found, BiFunction<JsonObject, List<String>, T> reader, GasDataPacks.Check<T> check
   ) {
      List<T> rules = new ArrayList<>();
      found.get(folder).forEach((id, json) -> {
         List<String> problems = new ArrayList<>();
         T rule = json.isJsonObject() ? reader.apply(json.getAsJsonObject(), problems) : null;
         if (rule != null) {
            check.check(rule, problems);
            rules.add(rule);
         } else if (problems.isEmpty()) {
            problems.add("the file must be a JSON object: { ... }");
         }

         report(folder, id, problems);
      });
      return List.copyOf(rules);
   }

   private static void check(GasSource source, List<String> problems) {
      checkGas(source.gas(), problems);
      source.days().forEach(day -> checkGas(day.source().gas(), problems));
      if (source.kind() == GasSource.Kind.FLUID) {
         checkIds(source.from(), BuiltInRegistries.FLUID, "fluid", problems);
      } else {
         checkBlocks(source.from(), problems);
      }
   }

   private static void check(GasReaction reaction, List<String> problems) {
      checkBlocks(reaction.blocks(), problems);
      reaction.gases().ids().forEach(gas -> checkGas(gas.toString(), problems));
      if (reaction.releases() != null) {
         checkGas(reaction.releases(), problems);
      }

      if (reaction.becomes() != null && !reaction.becomes().startsWith("[")) {
         checkBlocks(IdList.ofBlocks(reaction.becomes()), problems);
      }
   }

   private static void checkGas(String gas, List<String> problems) {
      if (GasTable.find(gas) == null) {
         problems.add("there is no gas '" + gas + "'");
      }
   }

   private static void checkBlocks(IdList list, List<String> problems) {
      checkIds(list, BuiltInRegistries.BLOCK, "block", problems);
      list.checkStates(id -> BuiltInRegistries.BLOCK.getOptional(id).orElse(null), problems);
   }

   private static void checkIds(IdList list, Registry<?> registry, String what, List<String> problems) {
      for (ResourceLocation id : list.ids()) {
         if (!registry.containsKey(id) && ModList.get().isLoaded(id.getNamespace())) {
            problems.add("there is no " + what + " '" + id + "'");
         }
      }
   }

   static List<String> missing(GasType gas) {
      List<String> problems = new ArrayList<>();
      checkIds(gas.entities(), BuiltInRegistries.ENTITY_TYPE, "entity", problems);

      for (GasEffect effect : gas.effects()) {
         checkIds(effect.entities(), BuiltInRegistries.ENTITY_TYPE, "entity", problems);
         if (effect.potion() != null && !BuiltInRegistries.MOB_EFFECT.containsKey(Ids.parse(effect.potion()))) {
            problems.add("there is no effect '" + effect.potion() + "'");
         }
      }

      return problems;
   }

   private static void report(String folder, ResourceLocation id, List<String> problems) {
      for (String problem : problems) {
         LogUtils.getLogger().error("data/{}/{}/{}.json: {}", new Object[]{id.getNamespace(), folder, id.getPath(), problem});
      }
   }

   private interface Check<T> {
      void check(T var1, List<String> var2);
   }
}
