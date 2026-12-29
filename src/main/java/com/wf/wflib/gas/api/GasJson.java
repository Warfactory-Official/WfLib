package com.wf.wflib.gas.api;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.wf.wflib.gas.rules.IdList;
import com.wf.wflib.gas.rules.JsonFields;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map.Entry;

public final class GasJson extends JsonFields {
   private GasJson(List<String> problems) {
      super(problems);
   }

   public static JsonObject parse(String text, List<String> problems) {
      try {
         JsonElement root = JsonParser.parseString(text.startsWith("\ufeff") ? text.substring(1) : text);
         if (root.isJsonObject()) {
            return root.getAsJsonObject();
         }

         problems.add("the file must be a JSON object: { ... }");
      } catch (JsonParseException e) {
         Throwable cause = (Throwable)(e.getCause() == null ? e : e.getCause());
         problems.add("invalid JSON: " + String.valueOf(cause.getMessage()).lines().findFirst().orElse(""));
      }

      return new JsonObject();
   }

   public static void apply(JsonObject json, GasType.Builder gas, GasJson.Use use, List<String> problems) {
      new GasJson(problems).read(json, gas, use);
   }

   public static void edit(JsonObject json, GasType gas, List<String> problems) {
      GasType.Builder edited = gas.toBuilder();
      apply(json, edited, GasJson.Use.EDIT, problems);
      gas.edit(edited);
   }

   public static void editLive(JsonObject json, GasType gas, List<String> problems) {
      GasType.Builder edited = gas.launchValues();
      if (json != null) {
         apply(json, edited, GasJson.Use.DATAPACK, problems);
      }

      gas.edit(edited);
   }

   private void read(JsonObject json, GasType.Builder gas, GasJson.Use use) {
      this.look(json, gas);

      for (Entry<String, JsonElement> field : json.entrySet()) {
         String key = field.getKey();
         JsonElement value = field.getValue();
         switch (key) {
            case "color":
            case "opacity":
            case "full_at":
            case "fog_color":
            case "visible":
               break;
            case "name":
               String name = this.text(key, value);
               if (name != null) {
                  gas.fixedName(name);
               }
               break;
            case "density":
               gas.density(this.number(key, value, 0.05F, 20.0F, gas.build().density()));
               break;
            case "breathable":
               gas.breathable(this.flag(key, value, gas.build().breathable()));
               break;
            case "toxicity":
               gas.toxicity(this.number(key, value, 0.0F, 1.0F, gas.build().toxicity()));
               break;
            case "flammable":
               gas.flammable(this.flag(key, value, gas.build().flammable()));
               break;
            case "explosive":
               gas.explosive(this.number(key, value, 0.0F, 1.0F, gas.build().explosive()));
               if (gas.build().explosive() > 0.0F && !json.has("flammable")) {
                  gas.flammable(true);
               }
               break;
            case "lethality":
               gas.lethality(this.number(key, value, 0.0F, 1000.0F, gas.build().lethality()));
               break;
            case "cohesion":
               gas.cohesion(this.number(key, value, 0.0F, 1.0F, gas.build().cohesion()));
               break;
            case "filterable":
               gas.filterable(this.flag(key, value, gas.build().filterable()));
               break;
            case "open_sky_dispersal":
               gas.openSkyDispersal(this.number(key, value, 0.0F, 1.0F, gas.build().openSkyDispersal()));
               break;
            case "air_fade":
               gas.airFade(this.number(key, value, 0.0F, 1.0F, gas.build().airFade()));
               break;
            case "evaporates":
               this.evaporates(value, gas);
               break;
            case "smothers":
               float ratio = this.number(key, value, 0.0F, 1.0F, -1.0F);
               if (ratio >= 0.0F) {
                  gas.smothers(ratio);
               }
               break;
            case "effects":
               this.effects(value, gas);
               break;
            case "pockets":
               this.pockets(value, gas);
               break;
            case "bird":
               this.bird(value, gas);
               break;
            case "entities":
               IdList entities = this.ids(key, value);
               if (entities != null) {
                  gas.entities(entities);
               }
               break;
            case "dangerous":
               gas.dangerous(this.flag(key, value, gas.build().dangerous()));
               break;
            case "fluid":
               if (use == GasJson.Use.DATAPACK) {
                  this.problems.add("'fluid' only works in the config folder");
               } else {
                  this.fluid(value, gas);
               }
               break;
            case "canister":
               if (use != GasJson.Use.CREATE) {
                  this.problems.add("'canister' only works in a new gas");
               } else {
                  gas.canister(this.flag(key, value, true));
               }
               break;
            default:
               this.problems.add("unknown field '" + key + "'");
         }
      }
   }

   private void look(JsonObject json, GasType.Builder gas) {
      if (json.has("color") || json.has("opacity") || json.has("full_at") || json.has("fog_color") || json.has("visible")) {
         GasLook look = gas.look() == null ? GasLook.DEFAULT : gas.look();
         float[] color = json.has("color") ? this.color("color", json.get("color")) : null;
         if (color != null) {
            look = GasLook.of(color[0], color[1], color[2], look.opacity()).fullAt(look.fullAt());
         }

         float[] fog = json.has("fog_color") ? this.color("fog_color", json.get("fog_color")) : null;
         if (fog != null) {
            look = look.fog(fog[0], fog[1], fog[2]);
         }

         if (json.has("opacity")) {
            float opacity = this.number("opacity", json.get("opacity"), 0.0F, 1.0F, look.opacity());
            look = new GasLook(look.red(), look.green(), look.blue(), opacity, look.fogRed(), look.fogGreen(), look.fogBlue(), look.fullAt());
         }

         if (json.has("full_at")) {
            look = look.fullAt(this.number("full_at", json.get("full_at"), 0.01F, 1.0F, look.fullAt()));
         }

         gas.look(json.has("visible") && !this.flag("visible", json.get("visible"), true) ? null : look);
      }
   }

   private void effects(JsonElement value, GasType.Builder gas) {
      if (!value.isJsonArray()) {
         this.problems.add("'effects' must be a list: [ ... ]");
      } else {
         List<GasEffect> effects = new ArrayList<>();
         JsonArray list = value.getAsJsonArray();

         for (int i = 0; i < list.size(); i++) {
            GasEffect effect = this.effect("effects[" + i + "]", list.get(i));
            if (effect != null) {
               effects.add(effect);
            }
         }

         gas.effects(effects);
      }
   }

   private GasEffect effect(String at, JsonElement value) {
      JsonObject json = this.object(
         at, value, List.of("effect", "level", "seconds", "damage", "damage_type", "fire_seconds", "entities", "min_fraction", "every")
      );
      if (json == null) {
         return null;
      }

      int before = this.problems.size();
      GasEffect effect = GasEffect.NOTHING;
      if (json.has("effect")) {
         String potion = this.id(at + ".effect", json.get("effect"), "minecraft:speed");
         int level = json.has("level") ? this.whole(at + ".level", json.get("level"), 1, 255, 1) : 1;
         float seconds = json.has("seconds") ? this.number(at + ".seconds", json.get("seconds"), 0.05F, 86400.0F, 5.0F) : 5.0F;
         effect = effect.withPotion(potion, level - 1, Math.max(1, Math.round(seconds * 20.0F)));
      }

      if (json.has("damage")) {
         String type = json.has("damage_type") ? this.id(at + ".damage_type", json.get("damage_type"), "minecraft:on_fire") : null;
         effect = effect.withDamage(this.number(at + ".damage", json.get("damage"), 0.0F, 100000.0F, 0.0F), type == null ? "minecraft:magic" : type);
      }

      if (json.has("fire_seconds")) {
         effect = effect.withFire(this.whole(at + ".fire_seconds", json.get("fire_seconds"), 0, 3600, 0));
      }

      if (json.has("min_fraction")) {
         effect = effect.minFraction(this.number(at + ".min_fraction", json.get("min_fraction"), 0.0F, 1.0F, 0.0F));
      }

      if (json.has("every")) {
         effect = effect.every(this.whole(at + ".every", json.get("every"), 1, 3600, 1));
      }

      if (json.has("entities")) {
         IdList entities = this.ids(at + ".entities", json.get("entities"));
         if (entities == null) {
            return null;
         }

         effect = effect.entities(entities);
      }

      if (effect.doesNothing()) {
         if (this.problems.size() == before) {
            this.problems.add("'" + at + "' needs 'effect', 'damage' or 'fire_seconds'");
         }

         return null;
      } else {
         return effect;
      }
   }

   private void fluid(JsonElement value, GasType.Builder gas) {
      if (isFlag(value)) {
         gas.fluid(value.getAsBoolean() ? gas.build().id() : null);
      } else {
         String fluid = this.id("fluid", value, "othermod:hydrogen");
         if (fluid != null) {
            gas.fluid(fluid);
         }
      }
   }

   private void pockets(JsonElement value, GasType.Builder gas) {
      JsonObject pockets = this.object("pockets", value, List.of("sealed", "open", "min_y", "max_y", "biomes", "radius", "pressure", "volume"));
      if (pockets != null) {
         GasPockets now = gas.build().pockets();
         now = now.weights(
            pockets.has("sealed") ? this.whole("pockets.sealed", pockets.get("sealed"), 0, 100000, now.sealed()) : now.sealed(),
            pockets.has("open") ? this.whole("pockets.open", pockets.get("open"), 0, 100000, now.open()) : now.open()
         );
         now = pockets.has("min_y") ? now.minY(this.whole("pockets.min_y", pockets.get("min_y"), -2048, 2048, now.minY())) : now;
         now = pockets.has("max_y") ? now.maxY(this.whole("pockets.max_y", pockets.get("max_y"), -2048, 2048, now.maxY())) : now;
         IdList biomes = pockets.has("biomes") ? this.ids("pockets.biomes", pockets.get("biomes")) : null;
         now = biomes != null ? now.biomes(biomes) : now;
         now = now.radius(this.range("pockets.radius", pockets.get("radius"), 15, now.radius(), "[2, 4]"));
         now = now.pressure(this.range("pockets.pressure", pockets.get("pressure"), 100000, now.pressure(), "[1000, 5000]"));
         gas.pockets(now.volume(this.range("pockets.volume", pockets.get("volume"), 100000000, now.volume(), "[50000, 150000]")));
      }
   }

   private GasPockets.Range range(String key, JsonElement value, int max, GasPockets.Range now, String example) {
      if (value == null) {
         return now;
      } else {
         int before = this.problems.size();
         boolean two = value.isJsonArray() && value.getAsJsonArray().size() == 2;
         int from = two ? this.whole(key, value.getAsJsonArray().get(0), 1, max, 1) : 1;
         int to = two ? this.whole(key, value.getAsJsonArray().get(1), 1, max, 1) : 0;
         if (this.problems.size() > before) {
            return now;
         } else if (from > to) {
            this.problems.add("'" + key + "' must be two numbers, the smaller first, like " + example);
            return now;
         } else {
            return new GasPockets.Range(from, to);
         }
      }
   }

   private void evaporates(JsonElement value, GasType.Builder gas) {
      if (isFlag(value) && !value.getAsBoolean()) {
         gas.evaporates(null);
      } else {
         JsonObject json = this.object("evaporates", value, List.of("above", "cooled_less_than", "wind_above", "seconds"));
         if (json != null) {
            boolean wind = json.has("wind_above");
            if ((!json.has("above") || !json.has("cooled_less_than")) && (json.has("above") || json.has("cooled_less_than") || wind)) {
               float seconds = json.has("seconds") ? this.number("evaporates.seconds", json.get("seconds"), 0.1F, 86400.0F, 60.0F) : 60.0F;
               float speed = wind
                  ? this.number("evaporates.wind_above", json.get("wind_above"), 0.0F, 100.0F, Float.POSITIVE_INFINITY)
                  : Float.POSITIVE_INFINITY;
               GasEvaporation inAir = json.has("above")
                  ? GasEvaporation.above(this.number("evaporates.above", json.get("above"), -100.0F, 200.0F, 20.0F), seconds)
                  : (
                     json.has("cooled_less_than")
                        ? GasEvaporation.whenCooledLessThan(
                           this.number("evaporates.cooled_less_than", json.get("cooled_less_than"), -100.0F, 100.0F, 0.0F), seconds
                        )
                        : null
                  );
               gas.evaporates(inAir == null ? GasEvaporation.inWindAbove(speed, seconds) : inAir.orInWindAbove(speed));
            } else {
               this.problems.add("'evaporates' needs 'above', 'cooled_less_than' or 'wind_above', and only one of the first two");
            }
         }
      }
   }

   private void bird(JsonElement value, GasType.Builder gas) {
      JsonObject bird;
      if (value.isJsonPrimitive()) {
         bird = new JsonObject();
         bird.add("reaction", value);
      } else {
         bird = this.object("bird", value, List.of("reaction", "seconds", "sense_radius", "panic_at"));
         if (bird == null) {
            return;
         }
      }

      String kind = bird.has("reaction") ? this.text("bird.reaction", bird.get("reaction")) : "";
      BirdReaction reaction;
      switch (kind == null ? "" : kind.toLowerCase(Locale.ROOT)) {
         case "ignore":
            reaction = BirdReaction.ignore();
            break;
         case "restless":
            reaction = BirdReaction.restless();
            break;
         case "agitated":
            reaction = BirdReaction.agitated();
            break;
         case "lethal":
            reaction = BirdReaction.lethal(bird.has("seconds") ? this.whole("bird.seconds", bird.get("seconds"), 1, 3600, 30) : 30);
            break;
         default:
            this.problems.add("'bird' must be \"ignore\", \"restless\", \"agitated\" or \"lethal\"");
            return;
      }

      boolean lethal = reaction.kind() == BirdReaction.Kind.LETHAL;
      if (bird.has("sense_radius")) {
         reaction = reaction.senseRadius(this.whole("bird.sense_radius", bird.get("sense_radius"), 0, 8, 4));
      }

      if (lethal || !bird.has("seconds") && !bird.has("panic_at")) {
         if (bird.has("panic_at")) {
            reaction = reaction.panicAt(this.number("bird.panic_at", bird.get("panic_at"), 0.01F, 1.0F, 0.5F));
         }
      } else {
         this.problems.add("'bird.seconds' and 'bird.panic_at' only work with \"lethal\"");
      }

      gas.bird(reaction);
   }

   public enum Use {
      CREATE,
      EDIT,
      DATAPACK;
   }
}
