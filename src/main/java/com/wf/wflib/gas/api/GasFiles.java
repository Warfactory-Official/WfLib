package com.wf.wflib.gas.api;

import net.neoforged.fml.ModLoadingIssue;

import com.wf.wflib.core.api.WFLib;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import com.wf.wflib.gas.content.EngineBlocks;
import com.wf.wflib.gas.sim.GasTable;
import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.neoforged.fml.ModLoader;
import org.slf4j.Logger;

public final class GasFiles {
   private static final Logger LOGGER = LogUtils.getLogger();
   private static final Pattern NAME = Pattern.compile("[a-z0-9_]+");
   private static final String NAMESPACE = WFLib.MODID;
   private static Path folder;
   private static final List<RegisteredGas> CREATED = new ArrayList<>();
   private static final Map<String, GasType> TOUCHED = new TreeMap<>();

   private GasFiles() {
   }

   public static void useFolder(Path path) {
      folder = path;
   }

   static void apply() {
      List<Path> files;
      try {
         Files.createDirectories(folder);

         try (Stream<Path> walk = Files.walk(folder, 2)) {
            files = walk.filter(filex -> filex.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".json") && Files.isRegularFile(filex))
               .sorted()
               .toList();
         }
      } catch (IOException e) {
         LOGGER.error("Could not read the gas files in {}", folder, e);
         return;
      }

      for (Path path : files) {
         String file = folder.relativize(path).toString().replace('\\', '/');
         List<String> problems = new ArrayList<>();
         apply(file, path, problems);
         report(file, problems);
      }
   }

   private static void apply(String file, Path path, List<String> problems) {
      String shortName = file.substring(0, file.length() - ".json".length()).replace('/', ':');

      for (String part : shortName.split(":")) {
         if (!NAME.matcher(part).matches()) {
            problems.add("file ignored: the name can only have a-z, 0-9 and _");
            return;
         }
      }

      JsonObject json;
      try {
         json = GasJson.parse(Files.readString(path), problems);
      } catch (CharacterCodingException e) {
         problems.add("the file must be saved as UTF-8");
         json = new JsonObject();
      } catch (IOException e) {
         problems.add("could not read the file: " + e);
         json = new JsonObject();
      }

      boolean addon = shortName.indexOf(58) >= 0;
      String name = addon ? shortName : "wflib:" + shortName;
      GasBehavior existing = GasTable.find(name);
      if (existing instanceof GasType type) {
         GasJson.edit(json, type, problems);
         TOUCHED.put(file, type);
         LOGGER.info("Gas {} edited by {}", name, file);
      } else if (existing != null || addon) {
         problems.add(existing == null ? "file ignored: there is no gas '" + name + "'" : "file ignored: the gas '" + name + "' cannot be edited");
      } else if (EngineBlocks.BLOCKS.getEntries().stream().anyMatch(block -> block.getId().toString().equals(name))) {
         problems.add("file ignored: the name '" + shortName + "' is already used by a block");
      } else {
         GasType.Builder gas = GasType.builder(name).name(shortName).canister();
         GasJson.apply(json, gas, GasJson.Use.CREATE, problems);
         GasType type = gas.build();
         CREATED.add(GasRegistrar.add(name, type, type.hasCanister()));
         TOUCHED.put(file, type);
         LOGGER.info("Gas {} created from {}", name, file);
      }
   }

   public static void checkIds() {
      TOUCHED.forEach((file, gas) -> {
         List<String> problems = GasDataPacks.missing(gas);
         if (gas.fluid() != null && !GasFluids.exists(gas.fluid())) {
            problems.add("there is no fluid '" + gas.fluid() + "'");
         }

         report(file, problems);
      });
   }

   public static List<RegisteredGas> created() {
      return List.copyOf(CREATED);
   }

   private static void report(String file, List<String> problems) {
      for (String problem : problems) {
         LOGGER.error("Gas file {}: {}", file, problem);
         ModLoader.addLoadingIssue(ModLoadingIssue.warning("message.wflib.gas_file", file, problem));
      }
   }
}
