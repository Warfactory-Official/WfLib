package com.wf.wflib.gas.api;

import com.wf.wflib.gas.rules.IdList;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

public record GasDuct(IdList blocks, GasDuct.Open open, List<Direction> sides) {
   private static final List<Direction> UP_AND_DOWN = List.of(Direction.DOWN, Direction.UP);

   static GasDuct of(IdList blocks, GasDuct.Open open) {
      return new GasDuct(blocks, open, open == GasDuct.Open.VERTICAL ? UP_AND_DOWN : List.of());
   }

   static GasDuct of(IdList blocks, List<Direction> sides) {
      return new GasDuct(blocks, GasDuct.Open.SIDES, List.copyOf(sides));
   }

   public static GasDuct vertical(String... blocks) {
      return of(IdList.ofBlocks(blocks), GasDuct.Open.VERTICAL);
   }

   public static GasDuct axis(String... blocks) {
      return of(IdList.ofBlocks(blocks), GasDuct.Open.AXIS);
   }

   public static GasDuct connected(String... blocks) {
      return of(IdList.ofBlocks(blocks), GasDuct.Open.CONNECTED);
   }

   public static GasDuct sides(List<Direction> sides, String... blocks) {
      return of(IdList.ofBlocks(blocks), sides);
   }

   public boolean isOpen(BlockState state, Direction side) {
      return switch (this.open) {
         case VERTICAL, SIDES -> this.sides.contains(side);
         case AXIS -> side.getAxis().getName().equals(value(state, "axis"));
         case CONNECTED -> {
            String value = value(state, side.getName());
            yield value != null && !value.equals("none") && !value.equals("false");
         }
      };
   }

   private static String value(BlockState state, String property) {
      Property<?> found = state.getBlock().getStateDefinition().getProperty(property);
      return found == null ? null : name(state, found);
   }

   private static <T extends Comparable<T>> String name(BlockState state, Property<T> property) {
      return property.getName(state.getValue(property));
   }

   public enum Open {
      VERTICAL,
      AXIS,
      CONNECTED,
      SIDES;
   }
}
