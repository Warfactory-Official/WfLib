package com.wf.wflib.gas.api;

import com.wf.wflib.gas.rules.IdList;
import java.util.List;

public interface GasBehavior {
   float density();

   boolean breathable();

   float toxicity();

   boolean flammable();

   float explosive();

   default boolean dangerous() {
      return !this.breathable()
         || this.toxicity() > 0.0F
         || this.lethality() > 0.0F
         || this.flammable()
         || this.explosive() > 0.0F
         || this.effects().stream().anyMatch(effect -> effect.damage() > 0.0F || effect.fireSeconds() > 0);
   }

   default IdList entities() {
      return IdList.ANY;
   }

   default GasLook look() {
      return GasLook.DEFAULT;
   }

   default String displayName() {
      return null;
   }

   default boolean nameWins() {
      return false;
   }

   default boolean filterable() {
      return false;
   }

   default float openSkyDispersal() {
      return 0.0F;
   }

   default float airFade() {
      return 0.0F;
   }

   default GasEvaporation evaporation() {
      return null;
   }

   default float smotherRatio() {
      return !this.breathable() && !this.flammable() ? 0.5F : 0.0F;
   }

   default List<GasEffect> effects() {
      return List.of();
   }

   default GasPockets pockets() {
      return GasPockets.NONE;
   }

   default BirdReaction birdReaction() {
      if (this.lethality() > 0.0F) {
         return BirdReaction.DEFAULT_LETHAL_GAS;
      } else {
         return this.dangerous() ? BirdReaction.DEFAULT_DANGEROUS_GAS : BirdReaction.ignore();
      }
   }

   default String fluid() {
      return null;
   }

   default float lethality() {
      return 0.0F;
   }

   default float cohesion() {
      return 0.0F;
   }
}
