package com.wf.wflib.gas.api;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.wf.wflib.gas.world.DayClimate;
import com.wf.wflib.gas.rules.BlockText;
import com.wf.wflib.gas.rules.IdList;
import com.wf.wflib.gas.rules.JsonFields;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.DoubleSupplier;
import net.minecraft.core.Direction;

final class GasRuleJson extends JsonFields {
   private static final String GAS_EXAMPLE = "mymod:smoke";

   private GasRuleJson(List<String> problems) {
      super(problems);
   }

   static GasSource source(JsonObject json, List<String> problems) {
      return new GasRuleJson(problems).source(json);
   }

   static GasReaction reaction(JsonObject json, List<String> problems) {
      return new GasRuleJson(problems).reaction(json);
   }

   static GasDuct duct(JsonObject json, List<String> problems) {
      return new GasRuleJson(problems).duct(json);
   }

   private GasDuct duct(JsonObject json) {
      this.unknown("", json, List.of("blocks", "open"));
      IdList blocks = json.has("blocks") ? this.blocks("blocks", json.get("blocks")) : IdList.ANY;
      if (blocks == null) {
         return null;
      }

      if (blocks == IdList.ANY) {
         this.problems.add("a gas duct needs 'blocks'");
         return null;
      }

      JsonElement open = json.get("open");
      if (open == null) {
         return GasDuct.of(blocks, GasDuct.Open.VERTICAL);
      }

      if (open.isJsonArray()) {
         List<Direction> sides = new ArrayList<>();

         for (JsonElement side : open.getAsJsonArray()) {
            Direction found = side.isJsonPrimitive() ? Direction.byName(side.getAsString()) : null;
            if (found == null) {
               this.problems.add("'open' has " + side + ", which is not one of up, down, north, south, west or east");
               return null;
            }

            sides.add(found);
         }

         return GasDuct.of(blocks, sides);
      } else {
         switch (open.isJsonPrimitive() ? open.getAsString() : "") {
            case "vertical":
               return GasDuct.of(blocks, GasDuct.Open.VERTICAL);
            case "axis":
               return GasDuct.of(blocks, GasDuct.Open.AXIS);
            case "connected":
               return GasDuct.of(blocks, GasDuct.Open.CONNECTED);
            case "all":
               return GasDuct.of(blocks, List.of(Direction.values()));
            default:
               this.problems.add("'open' must be \"vertical\", \"axis\", \"connected\", \"all\" or a list of sides like [\"down\", \"north\"]");
               return null;
         }
      }
   }

   private GasSource source(JsonObject json) {
      this.unknown(
         "", json, List.of("gas", "block", "burner", "fire", "fluid", "surface", "volume", "celsius", "needs_sky", "when", "fill", "height", "cover", "days")
      );
      GasSource source = null;

      for (GasSource.Kind kind : GasSource.Kind.values()) {
         String key = kind.name().toLowerCase(Locale.ROOT);
         if (json.has(key)) {
            if (source != null) {
               this.problems.add("use only one of 'block', 'burner', 'fire', 'fluid' and 'surface' in each file");
               return null;
            }

            IdList from = kind == GasSource.Kind.FLUID ? this.ids(key, json.get(key)) : this.blocks(key, json.get(key));
            if (from == null) {
               return null;
            }

            source = GasSource.of(kind, from);
         }
      }

      String gas = json.has("gas") ? this.id("gas", json.get("gas"), "mymod:smoke") : null;
      int volume = json.has("volume") ? this.whole("volume", json.get("volume"), 0, 1000000, -1) : -1;
      if (source != null && source.from() != IdList.ANY && gas != null && volume >= 0) {
         source = source.gas(gas).volume(volume);
         if (json.has("celsius")) {
            source = source.celsius(this.whole("celsius", json.get("celsius"), 20, 3000, 20));
         }

         if (json.has("needs_sky") && this.flag("needs_sky", json.get("needs_sky"), false)) {
            source = source.needsSky();
         }

         if (json.has("when")) {
            GasWhen when = this.when(json.get("when"));
            if (when == null) {
               return null;
            }

            source = source.when(when);
         }

         if (source.kind() == GasSource.Kind.SURFACE || !json.has("fill") && !json.has("height") && !json.has("cover")) {
            source = this.layer(source, "", json);
            if (json.has("days") && !json.get("days").isJsonArray()) {
               this.problems.add("'days' must be a list like [{ \"weight\": 1, \"height\": 2 }]");
            } else if (json.has("days")) {
               for (JsonElement day : json.get("days").getAsJsonArray()) {
                  source = this.day(source, day);
               }
            }

            return source;
         } else {
            this.problems.add("'fill', 'height' and 'cover' only work with 'surface'");
            return source;
         }
      } else {
         this.problems.add("a gas source needs 'gas', 'volume' and one of 'block', 'burner', 'fire', 'fluid' or 'surface'");
         return null;
      }
   }

   private GasSource layer(GasSource source, String where, JsonObject json) {
      source = json.has("fill") ? source.fill(this.number(where + "fill", json.get("fill"), 0.07F, 1.0F, 1.0F)) : source;
      source = json.has("height") ? source.height(this.whole(where + "height", json.get("height"), 1, 16, 1)) : source;
      return json.has("cover") ? source.cover(this.number(where + "cover", json.get("cover"), 0.0F, 1.0F, 1.0F)) : source;
   }

   private GasSource day(GasSource source, JsonElement value) {
      JsonObject json = this.object("days", value, List.of("weight", "rain_weight", "gas", "volume", "fill", "height", "cover"));
      if (json == null) {
         return source;
      } else if (source.kind() == GasSource.Kind.SURFACE || !json.has("fill") && !json.has("height") && !json.has("cover")) {
         float weight = json.has("weight") ? this.number("days.weight", json.get("weight"), 0.0F, 1000000.0F, 1.0F) : 1.0F;
         float rainWeight = json.has("rain_weight") ? this.number("days.rain_weight", json.get("rain_weight"), 0.0F, 1000000.0F, weight) : weight;
         String gas = json.has("gas") ? this.id("days.gas", json.get("gas"), "mymod:smoke") : null;
         int volume = json.has("volume") ? this.whole("days.volume", json.get("volume"), 0, 1000000, source.volume()) : source.volume();
         return source.day(weight, rainWeight, today -> this.layer(gas == null ? today.volume(volume) : today.gas(gas).volume(volume), "days.", json));
      } else {
         this.problems.add("'fill', 'height' and 'cover' only work with 'surface'");
         return source;
      }
   }

   private DoubleSupplier chance(String key, JsonElement value) {
      if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()) {
         DoubleSupplier setting = VolatileApi.setting(value.getAsString());
         if (setting == null) {
            this.problems.add("'" + key + "' has " + value + ", which no mod registered as a setting");
            return () -> 0.0;
         } else {
            return setting;
         }
      } else {
         float chance = this.number(key, value, 0.0F, 1.0F, 0.0F);
         return () -> chance;
      }
   }

   static DayClimate.Edit climate(JsonObject json, List<String> problems) {
      GasRuleJson reader = new GasRuleJson(problems);
      reader.unknown("", json, List.of("day_swing", "shade_cooling", "day_variation"));
      return new DayClimate.Edit(reader.degrees("day_swing", json), reader.degrees("shade_cooling", json), reader.degrees("day_variation", json));
   }

   private Float degrees(String key, JsonObject json) {
      int before = this.problems.size();
      float degrees = json.has(key) ? this.number(key, json.get(key), 0.0F, 50.0F, 0.0F) : 0.0F;
      return json.has(key) && this.problems.size() == before ? degrees : null;
   }

   private GasWhen when(JsonElement value) {
      int before = this.problems.size();
      JsonObject json = this.object(
         "when",
         value,
         List.of(
            "colder_than",
            "warmer_than",
            "cooled_by",
            "full_after",
            "max_strength",
            "day_chance",
            "rain_boost",
            "hours",
            "wind",
            "open_sky",
            "min_y",
            "max_y",
            "valley",
            "valley_radius",
            "biomes"
         )
      );
      GasWhen when = GasWhen.always();
      if (json == null) {
         return null;
      }

      if (json.has("colder_than")) {
         when = when.colderThan(this.number("when.colder_than", json.get("colder_than"), -100.0F, 200.0F, 0.0F));
      }

      if (json.has("warmer_than")) {
         when = when.warmerThan(this.number("when.warmer_than", json.get("warmer_than"), -100.0F, 200.0F, 0.0F));
      }

      if (json.has("cooled_by")) {
         when = when.cooledBy(this.number("when.cooled_by", json.get("cooled_by"), -100.0F, 100.0F, 0.0F));
      }

      if (json.has("full_after")) {
         when = when.fullAfter(this.number("when.full_after", json.get("full_after"), 0.1F, 100.0F, 1.0F));
      }

      if (json.has("max_strength")) {
         when = when.maxStrength(this.number("when.max_strength", json.get("max_strength"), 1.0F, 100.0F, 1.0F));
      }

      if (json.has("day_chance")) {
         when = when.dayChance(this.chance("when.day_chance", json.get("day_chance")));
      }

      if (json.has("rain_boost")) {
         when = when.rainBoost(this.number("when.rain_boost", json.get("rain_boost"), 0.0F, 1000.0F, 1.0F));
      }

      if (json.has("hours")) {
         JsonElement hours = json.get("hours");
         if (hours.isJsonArray() && hours.getAsJsonArray().size() == 2) {
            when = when.hours(
               this.number("when.hours", hours.getAsJsonArray().get(0), 0.0F, 24.0F, 0.0F),
               this.number("when.hours", hours.getAsJsonArray().get(1), 0.0F, 24.0F, 0.0F)
            );
         } else {
            this.problems.add("'when.hours' must be two hours, like [20, 5]");
         }
      }

      if (json.has("wind")) {
         JsonElement wind = json.get("wind");
         float from = wind.isJsonArray() && wind.getAsJsonArray().size() == 2
            ? this.number("when.wind", wind.getAsJsonArray().get(0), 0.0F, 100.0F, 0.0F)
            : 1.0F;
         float to = wind.isJsonArray() && wind.getAsJsonArray().size() == 2 ? this.number("when.wind", wind.getAsJsonArray().get(1), 0.0F, 100.0F, 0.0F) : 0.0F;
         if (from <= to) {
            when = when.wind(from, to);
         } else {
            this.problems.add("'when.wind' must be two speeds in blocks per second, the weaker first, like [1.8, 3]");
         }
      }

      if (json.has("open_sky") && this.flag("when.open_sky", json.get("open_sky"), false)) {
         when = when.openSky();
      }

      when = json.has("min_y") ? when.minY(this.whole("when.min_y", json.get("min_y"), -2048, 2048, 0)) : when;
      when = json.has("max_y") ? when.maxY(this.whole("when.max_y", json.get("max_y"), -2048, 2048, 0)) : when;
      if (json.has("valley")) {
         JsonElement valley = json.get("valley");
         boolean two = valley.isJsonArray() && valley.getAsJsonArray().size() == 2;
         float from = two ? this.number("when.valley", valley.getAsJsonArray().get(0), 0.0F, 1000.0F, 0.0F) : 1.0F;
         float to = two ? this.number("when.valley", valley.getAsJsonArray().get(1), 0.0F, 1000.0F, 0.0F) : 0.0F;
         int radius = json.has("valley_radius") ? this.whole("when.valley_radius", json.get("valley_radius"), 1, 48, 32) : 32;
         if (from <= to) {
            when = when.valley(from, to, radius);
         } else {
            this.problems.add("'when.valley' must be two heights in blocks above the lowest ground around, the lower first, like [3, 6]");
         }
      } else if (json.has("valley_radius")) {
         this.problems.add("'when.valley_radius' needs 'when.valley'");
      }

      if (json.has("biomes")) {
         IdList biomes = this.ids("when.biomes", json.get("biomes"));
         when = biomes == null ? when : when.biomes(biomes);
      }

      return this.problems.size() == before ? when : null;
   }

   private String becomes(JsonElement value) {
      String text = value.isJsonPrimitive() ? value.getAsString() : "";

      try {
         BlockText block = BlockText.of(text);
         if (block.id().isEmpty() ? !block.state().isEmpty() : ID.matcher(block.id()).matches()) {
            return text;
         }
      } catch (IllegalArgumentException var4) {
      }

      this.problems.add("'becomes' must be a block like \"minecraft:dirt\" or \"minecraft:furnace[lit=false]\", or just a state like \"[lit=false]\"");
      return null;
   }

   private GasReaction reaction(JsonObject json) {
      this.unknown("", json, List.of("gas", "blocks", "seconds", "min_fraction", "becomes", "drops", "consumes", "releases", "grow"));
      IdList blocks = json.has("blocks") ? this.blocks("blocks", json.get("blocks")) : IdList.ANY;
      IdList gases = json.has("gas") ? this.ids("gas", json.get("gas")) : IdList.ANY;
      if (blocks != null && gases != null) {
         String becomes = json.has("becomes") ? this.becomes(json.get("becomes")) : null;
         int consumes = json.has("consumes") ? this.whole("consumes", json.get("consumes"), 0, 1000000, 0) : 0;
         boolean grow = json.has("grow") && this.flag("grow", json.get("grow"), false);
         if (blocks != IdList.ANY && (becomes != null || consumes != 0 || grow)) {
            boolean drops = json.has("drops") && this.flag("drops", json.get("drops"), false);
            String releases = json.has("releases") ? this.id("releases", json.get("releases"), "mymod:smoke") : null;
            if (releases != null && consumes == 0) {
               this.problems.add("'releases' needs 'consumes': the gas used is the gas released");
            }

            return new GasReaction(
               blocks,
               gases,
               json.has("seconds") ? this.whole("seconds", json.get("seconds"), 1, 1000000, 60) : 60,
               json.has("min_fraction") ? this.number("min_fraction", json.get("min_fraction"), 0.0F, 1.0F, 0.0F) : 0.0F,
               becomes,
               drops,
               consumes,
               releases,
               grow
            );
         } else {
            this.problems.add("a gas reaction needs 'blocks' and at least one of 'becomes', 'consumes' or 'grow'");
            return null;
         }
      } else {
         return null;
      }
   }
}
