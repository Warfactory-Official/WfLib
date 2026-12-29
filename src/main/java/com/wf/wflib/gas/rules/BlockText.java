package com.wf.wflib.gas.rules;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

public record BlockText(String id, Map<String, String> state) {
   private static final String VALUE = "\\s*[a-z0-9_]+\\s*=\\s*[a-z0-9_]+\\s*";
   private static final Pattern FORM = Pattern.compile(
      "([^\\[\\]]*)(?:\\[(\\s*[a-z0-9_]+\\s*=\\s*[a-z0-9_]+\\s*(?:,\\s*[a-z0-9_]+\\s*=\\s*[a-z0-9_]+\\s*)*)])?"
   );

   public static BlockText of(String text) {
      Matcher matcher = FORM.matcher(text);
      if (!matcher.matches()) {
         throw new IllegalArgumentException("Not a block like minecraft:wheat[age=7]: \"" + text + "\"");
      }

      Map<String, String> state = new LinkedHashMap<>();
      if (matcher.group(2) != null) {
         for (String pair : matcher.group(2).split(",")) {
            String[] sides = pair.split("=");
            state.put(sides[0].trim(), sides[1].trim());
         }
      }

      return new BlockText(matcher.group(1), state);
   }

   boolean hasState(BlockState block) {
      for (Entry<String, String> wanted : this.state.entrySet()) {
         Property<?> property = property(block.getBlock(), wanted.getKey());
         if (property == null || !name(block, property).equals(wanted.getValue())) {
            return false;
         }
      }

      return true;
   }

   public BlockState applyTo(BlockState block) {
      for (Entry<String, String> wanted : this.state.entrySet()) {
         Property<?> property = property(block.getBlock(), wanted.getKey());
         block = property == null ? block : with(block, property, wanted.getValue());
      }

      return block;
   }

   void check(Block block, List<String> problems) {
      this.state.forEach((key, value) -> {
         Property<?> property = property(block, key);
         if (property == null) {
            Collection<String> known = block.getStateDefinition().getProperties().stream().<String>map(Property::getName).toList();
            problems.add("'" + this.id + "' has no property '" + key + "'" + (known.isEmpty() ? "" : ", only " + String.join(", ", known)));
         } else if (property.getValue(value).isEmpty()) {
            problems.add("'" + key + "' of '" + this.id + "' can't be '" + value + "', only " + String.join(", ", names(property)));
         }
      });
   }

   private static Property<?> property(Block block, String name) {
      return block.getStateDefinition().getProperty(name);
   }

   private static <T extends Comparable<T>> String name(BlockState block, Property<T> property) {
      return property.getName(block.getValue(property));
   }

   private static <T extends Comparable<T>> List<String> names(Property<T> property) {
      return property.getPossibleValues().stream().<String>map(property::getName).toList();
   }

   private static <T extends Comparable<T>> BlockState with(BlockState block, Property<T> property, String value) {
      return property.getValue(value).map(known -> (BlockState)block.setValue(property, known)).orElse(block);
   }
}
