package com.wf.wflib.gas.rules;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.regex.Pattern;

public abstract class JsonFields {
   private static final Pattern COLOR = Pattern.compile("#?[0-9a-fA-F]{6}");
   protected static final Pattern ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
   protected final List<String> problems;

   protected JsonFields(List<String> problems) {
      this.problems = problems;
   }

   protected JsonObject object(String key, JsonElement value, List<String> fields) {
      if (!value.isJsonObject()) {
         this.problems.add("'" + key + "' must be an object: { ... }");
         return null;
      } else {
         this.unknown(key + ".", value.getAsJsonObject(), fields);
         return value.getAsJsonObject();
      }
   }

   protected void unknown(String prefix, JsonObject json, List<String> fields) {
      for (String field : json.keySet()) {
         if (!fields.contains(field)) {
            this.problems.add("unknown field '" + prefix + field + "'");
         }
      }
   }

   protected String text(String key, JsonElement value) {
      if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isString() && !value.getAsString().isBlank()) {
         return value.getAsString();
      }

      this.problems.add("'" + key + "' must be a text in quotes");
      return null;
   }

   protected String id(String key, JsonElement value, String example) {
      if (value.isJsonPrimitive() && ID.matcher(value.getAsString()).matches()) {
         return value.getAsString();
      }

      this.problems.add("'" + key + "' must be an id like \"" + example + "\"");
      return null;
   }

   protected IdList ids(String key, JsonElement value) {
      return this.list(key, value, IdList::of, "an id like \"minecraft:cow\", \"#minecraft:raiders\" or \"!minecraft:cow\"");
   }

   protected IdList blocks(String key, JsonElement value) {
      return this.list(
         key, value, IdList::ofBlocks, "a block like \"minecraft:wheat\", \"minecraft:wheat[age=7]\", \"#minecraft:logs\" or \"!minecraft:wheat\""
      );
   }

   private IdList list(String key, JsonElement value, Function<List<String>, IdList> reader, String example) {
      JsonArray list = value.isJsonArray() ? value.getAsJsonArray() : new JsonArray();
      if (!value.isJsonArray()) {
         list.add(value);
      }

      List<String> entries = new ArrayList<>();

      for (JsonElement entry : list) {
         try {
            String text = entry.getAsString();
            reader.apply(List.of(text));
            entries.add(text);
         } catch (RuntimeException e) {
            this.problems.add("'" + key + "' has " + entry + ", which is not " + example);
         }
      }

      return entries.isEmpty() && !list.isEmpty() ? null : reader.apply(entries);
   }

   protected boolean flag(String key, JsonElement value, boolean fallback) {
      if (isFlag(value)) {
         return value.getAsBoolean();
      }

      this.problems.add("'" + key + "' must be true or false");
      return fallback;
   }

   protected static boolean isFlag(JsonElement value) {
      return value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean();
   }

   protected float number(String key, JsonElement value, float min, float max, float fallback) {
      Double number = parse(value);
      if (number != null && number.floatValue() >= min && number.floatValue() <= max) {
         return number.floatValue();
      }

      this.problems.add("'" + key + "' must be a number between " + shown(min) + " and " + shown(max));
      return fallback;
   }

   protected int whole(String key, JsonElement value, int min, int max, int fallback) {
      Double number = parse(value);
      if (number != null && number == Math.rint(number) && number >= min && number <= max) {
         return number.intValue();
      }

      this.problems.add("'" + key + "' must be a whole number between " + min + " and " + max);
      return fallback;
   }

   private static Double parse(JsonElement value) {
      if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber()) {
         try {
            return Double.parseDouble(value.getAsString());
         } catch (NumberFormatException var2) {
         }
      }

      return null;
   }

   protected float[] color(String key, JsonElement value) {
      if (value.isJsonPrimitive() && COLOR.matcher(value.getAsString()).matches()) {
         String hex = value.getAsString();
         int rgb = Integer.parseInt(hex.substring(hex.length() - 6), 16);
         return new float[]{(rgb >> 16 & 0xFF) / 255.0F, (rgb >> 8 & 0xFF) / 255.0F, (rgb & 0xFF) / 255.0F};
      } else {
         this.problems.add("'" + key + "' must be a color like \"#9E33D1\"");
         return null;
      }
   }

   private static String shown(float number) {
      return number == Math.rint(number) ? Integer.toString((int)number) : Float.toString(number);
   }
}
