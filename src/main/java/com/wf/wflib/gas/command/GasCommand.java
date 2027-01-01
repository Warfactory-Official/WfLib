package com.wf.wflib.gas.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.wf.wflib.gas.api.RegisteredGas;
import com.wf.wflib.gas.api.VolatileApi;
import com.wf.wflib.gas.config.EngineConfig;
import com.wf.wflib.gas.world.GasStore;
import com.wf.wflib.gas.sim.GasSection;
import com.wf.wflib.gas.rules.GasProperties;
import com.wf.wflib.gas.rules.GasSpawner;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

public class GasCommand {
   public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
      dispatcher.register(
         (LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)Commands.literal(
                              "volatile"
                           )
                           .requires(source -> source.hasPermission(2)))
                        .then(Commands.literal("get").executes(GasCommand::sendCurrentValues)))
                     .then(
                        ((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)Commands.literal(
                                                                                                                                          "set"
                                                                                                                                       )
                                                                                                                                       .then(
                                                                                                                                          Commands.literal(
                                                                                                                                                "maxAmount"
                                                                                                                                             )
                                                                                                                                             .then(
                                                                                                                                                Commands.argument(
                                                                                                                                                      "value",
                                                                                                                                                      IntegerArgumentType.integer(
                                                                                                                                                         1
                                                                                                                                                      )
                                                                                                                                                   )
                                                                                                                                                   .executes(
                                                                                                                                                      ctx -> {
                                                                                                                                                         GasProperties.maxAmount(IntegerArgumentType.getInteger(
                                                                                                                                                            ctx,
                                                                                                                                                            "value"
                                                                                                                                                         ));
                                                                                                                                                         return feedback(
                                                                                                                                                            (CommandSourceStack)ctx.getSource(),
                                                                                                                                                            "maxAmount",
                                                                                                                                                            GasProperties.maxAmount()
                                                                                                                                                         );
                                                                                                                                                      }
                                                                                                                                                   )
                                                                                                                                             )
                                                                                                                                       ))
                                                                                                                                    .then(
                                                                                                                                       Commands.literal(
                                                                                                                                             "minAmount"
                                                                                                                                          )
                                                                                                                                          .then(
                                                                                                                                             Commands.argument(
                                                                                                                                                   "value",
                                                                                                                                                   IntegerArgumentType.integer(
                                                                                                                                                      0
                                                                                                                                                   )
                                                                                                                                                )
                                                                                                                                                .executes(
                                                                                                                                                   ctx -> {
                                                                                                                                                      GasProperties.minAmount(IntegerArgumentType.getInteger(
                                                                                                                                                         ctx,
                                                                                                                                                         "value"
                                                                                                                                                      ));
                                                                                                                                                      return feedback(
                                                                                                                                                         (CommandSourceStack)ctx.getSource(),
                                                                                                                                                         "minAmount",
                                                                                                                                                         GasProperties.minAmount()
                                                                                                                                                      );
                                                                                                                                                   }
                                                                                                                                                )
                                                                                                                                          )
                                                                                                                                    ))
                                                                                                                                 .then(
                                                                                                                                    Commands.literal(
                                                                                                                                          "diffusionRate"
                                                                                                                                       )
                                                                                                                                       .then(
                                                                                                                                          Commands.argument(
                                                                                                                                                "value",
                                                                                                                                                FloatArgumentType.floatArg(
                                                                                                                                                   0.0F, 5.0F
                                                                                                                                                )
                                                                                                                                             )
                                                                                                                                             .executes(ctx -> {
                                                                                                                                                GasProperties.diffusionRate(FloatArgumentType.getFloat(
                                                                                                                                                   ctx, "value"
                                                                                                                                                ));
                                                                                                                                                return feedback(
                                                                                                                                                   (CommandSourceStack)ctx.getSource(),
                                                                                                                                                   "diffusionRate",
                                                                                                                                                   GasProperties.diffusionRate()
                                                                                                                                                );
                                                                                                                                             })
                                                                                                                                       )
                                                                                                                                 ))
                                                                                                                              .then(
                                                                                                                                 Commands.literal(
                                                                                                                                       "dissipationRate"
                                                                                                                                    )
                                                                                                                                    .then(
                                                                                                                                       Commands.argument(
                                                                                                                                             "value",
                                                                                                                                             IntegerArgumentType.integer(
                                                                                                                                                0
                                                                                                                                             )
                                                                                                                                          )
                                                                                                                                          .executes(ctx -> {
                                                                                                                                             GasProperties.dissipationRate(IntegerArgumentType.getInteger(
                                                                                                                                                ctx, "value"
                                                                                                                                             ));
                                                                                                                                             return feedback(
                                                                                                                                                (CommandSourceStack)ctx.getSource(),
                                                                                                                                                "dissipationRate",
                                                                                                                                                GasProperties.dissipationRate()
                                                                                                                                             );
                                                                                                                                          })
                                                                                                                                    )
                                                                                                                              ))
                                                                                                                           .then(
                                                                                                                              intSetting(
                                                                                                                                 "openPocketRarity",
                                                                                                                                 1,
                                                                                                                                 100000,
                                                                                                                                 v -> GasProperties.openPocketRarity(v)
                                                                                                                              )
                                                                                                                           ))
                                                                                                                        .then(
                                                                                                                           intSetting(
                                                                                                                              "sealedPocketRarity",
                                                                                                                              1,
                                                                                                                              100000,
                                                                                                                              v -> GasProperties.sealedPocketRarity(v)
                                                                                                                           )
                                                                                                                        ))
                                                                                                                     .then(
                                                                                                                        intSetting(
                                                                                                                           "sealedRadiusMin",
                                                                                                                           1,
                                                                                                                           15,
                                                                                                                           v -> GasProperties.sealedRadiusMin(v)
                                                                                                                        )
                                                                                                                     ))
                                                                                                                  .then(
                                                                                                                     intSetting(
                                                                                                                        "sealedRadiusMax",
                                                                                                                        1,
                                                                                                                        15,
                                                                                                                        v -> GasProperties.sealedRadiusMax(v)
                                                                                                                     )
                                                                                                                  ))
                                                                                                               .then(
                                                                                                                  intSetting(
                                                                                                                     "sealedPressureMin",
                                                                                                                     1,
                                                                                                                     100000,
                                                                                                                     v -> GasProperties.sealedPressureMin(v)
                                                                                                                  )
                                                                                                               ))
                                                                                                            .then(
                                                                                                               intSetting(
                                                                                                                  "sealedPressureMax",
                                                                                                                  1,
                                                                                                                  100000,
                                                                                                                  v -> GasProperties.sealedPressureMax(v)
                                                                                                               )
                                                                                                            ))
                                                                                                         .then(
                                                                                                            intSetting(
                                                                                                               "geodeMinAmount",
                                                                                                               1,
                                                                                                               Integer.MAX_VALUE,
                                                                                                               v -> GasProperties.geodeMinAmount(v)
                                                                                                            )
                                                                                                         ))
                                                                                                      .then(
                                                                                                         intSetting(
                                                                                                            "geodeMaxAmount",
                                                                                                            1,
                                                                                                            Integer.MAX_VALUE,
                                                                                                            v -> GasProperties.geodeMaxAmount(v)
                                                                                                         )
                                                                                                      ))
                                                                                                   .then(
                                                                                                      intSetting(
                                                                                                         "emissionInterval",
                                                                                                         1,
                                                                                                         72000,
                                                                                                         v -> GasProperties.emissionInterval(v)
                                                                                                      )
                                                                                                   ))
                                                                                                .then(
                                                                                                   intSetting(
                                                                                                      "emissionSamples",
                                                                                                      0,
                                                                                                      4096,
                                                                                                      v -> GasProperties.emissionSamples(v)
                                                                                                   )
                                                                                                ))
                                                                                             .then(
                                                                                                intSetting(
                                                                                                   "chunkGasCap",
                                                                                                   0,
                                                                                                   Integer.MAX_VALUE,
                                                                                                   v -> GasProperties.chunkGasCap(v)
                                                                                                )
                                                                                             ))
                                                                                          .then(
                                                                                             intSetting(
                                                                                                "autoIgnitionHeat",
                                                                                                1,
                                                                                                3000,
                                                                                                v -> GasProperties.autoIgnitionHeat(v)
                                                                                             )
                                                                                          ))
                                                                                       .then(
                                                                                          floatSetting("daySwing", 0.0F, 50.0F, v -> GasProperties.daySwing(v))
                                                                                       ))
                                                                                    .then(
                                                                                       floatSetting(
                                                                                          "dayVariation", 0.0F, 50.0F, v -> GasProperties.dayVariation(v)
                                                                                       )
                                                                                    ))
                                                                                 .then(
                                                                                    floatSetting(
                                                                                       "shadeCooling", 0.0F, 50.0F, v -> GasProperties.shadeCooling(v)
                                                                                    )
                                                                                 ))
                                                                              .then(
                                                                                 floatSetting("windStrength", 0.0F, 10.0F, v -> GasProperties.windStrength(v))
                                                                              ))
                                                                           .then(intSetting("heatCoolingShift", 1, 14, v -> GasProperties.heatCoolingShift(v))))
                                                                        .then(intSetting("maxFeltHeat", 0, 3000, v -> GasProperties.maxFeltHeat(v))))
                                                                     .then(intSetting("asphyxiaMinPercent", 0, 100, v -> GasProperties.asphyxiaMinPercent(v))))
                                                                  .then(intSetting("nauseaMinPercent", 0, 100, v -> GasProperties.nauseaMinPercent(v))))
                                                               .then(
                                                                  Commands.literal("emissionEnabled")
                                                                     .then(Commands.argument("value", BoolArgumentType.bool()).executes(ctx -> {
                                                                        GasProperties.emissionEnabled(BoolArgumentType.getBool(ctx, "value"));
                                                                        return feedback(
                                                                           (CommandSourceStack)ctx.getSource(),
                                                                           "emissionEnabled",
                                                                           GasProperties.emissionEnabled()
                                                                        );
                                                                     }))
                                                               ))
                                                            .then(
                                                               Commands.literal("tickInterval")
                                                                  .then(Commands.argument("value", IntegerArgumentType.integer(1)).executes(ctx -> {
                                                                     GasProperties.tickInterval(IntegerArgumentType.getInteger(ctx, "value"));
                                                                     return feedback(
                                                                        (CommandSourceStack)ctx.getSource(), "tickInterval", GasProperties.tickInterval()
                                                                     );
                                                                  }))
                                                            ))
                                                         .then(
                                                            Commands.literal("particles")
                                                               .then(Commands.argument("value", FloatArgumentType.floatArg(0.0F, 1.0F)).executes(ctx -> {
                                                                  GasProperties.particleIntensity(FloatArgumentType.getFloat(ctx, "value"));
                                                                  return feedback(
                                                                     (CommandSourceStack)ctx.getSource(), "particles", GasProperties.particleIntensity()
                                                                  );
                                                               }))
                                                         ))
                                                      .then(
                                                         Commands.literal("worldGenEnabled")
                                                            .then(Commands.argument("value", BoolArgumentType.bool()).executes(ctx -> {
                                                               GasProperties.worldGenEnabled(BoolArgumentType.getBool(ctx, "value"));
                                                               return feedback(
                                                                  (CommandSourceStack)ctx.getSource(), "worldGenEnabled", GasProperties.worldGenEnabled()
                                                               );
                                                            }))
                                                      ))
                                                   .then(
                                                      Commands.literal("worldGenMinAmount")
                                                         .then(Commands.argument("value", IntegerArgumentType.integer(1)).executes(ctx -> {
                                                            GasProperties.worldGenMinAmount(IntegerArgumentType.getInteger(ctx, "value"));
                                                            return feedback(
                                                               (CommandSourceStack)ctx.getSource(), "worldGenMinAmount", GasProperties.worldGenMinAmount()
                                                            );
                                                         }))
                                                   ))
                                                .then(
                                                   Commands.literal("worldGenMaxAmount")
                                                      .then(Commands.argument("value", IntegerArgumentType.integer(1)).executes(ctx -> {
                                                         GasProperties.worldGenMaxAmount(IntegerArgumentType.getInteger(ctx, "value"));
                                                         return feedback(
                                                            (CommandSourceStack)ctx.getSource(), "worldGenMaxAmount", GasProperties.worldGenMaxAmount()
                                                         );
                                                      }))
                                                ))
                                             .then(
                                                Commands.literal("drainRange")
                                                   .then(Commands.argument("value", IntegerArgumentType.integer(0, 16)).executes(ctx -> {
                                                      GasProperties.drainSearchRange(IntegerArgumentType.getInteger(ctx, "value"));
                                                      return feedback((CommandSourceStack)ctx.getSource(), "drainRange", GasProperties.drainSearchRange());
                                                   }))
                                             ))
                                          .then(
                                             Commands.literal("mobEffectsEnabled").then(Commands.argument("value", BoolArgumentType.bool()).executes(ctx -> {
                                                GasProperties.mobEffectsEnabled(BoolArgumentType.getBool(ctx, "value"));
                                                return feedback((CommandSourceStack)ctx.getSource(), "mobEffectsEnabled", GasProperties.mobEffectsEnabled());
                                             }))
                                          ))
                                       .then(Commands.literal("evenSpreadEnabled").then(Commands.argument("value", BoolArgumentType.bool()).executes(ctx -> {
                                          GasProperties.evenSpreadEnabled(BoolArgumentType.getBool(ctx, "value"));
                                          return feedback((CommandSourceStack)ctx.getSource(), "evenSpreadEnabled", GasProperties.evenSpreadEnabled());
                                       }))))
                                    .then(
                                       Commands.literal("proportionalSpreadEnabled")
                                          .then(Commands.argument("value", BoolArgumentType.bool()).executes(ctx -> {
                                             GasProperties.proportionalSpreadEnabled(BoolArgumentType.getBool(ctx, "value"));
                                             return feedback(
                                                (CommandSourceStack)ctx.getSource(), "proportionalSpreadEnabled", GasProperties.proportionalSpreadEnabled()
                                             );
                                          }))
                                    ))
                                 .then(Commands.literal("stratificationEnabled").then(Commands.argument("value", BoolArgumentType.bool()).executes(ctx -> {
                                    GasProperties.stratificationEnabled(BoolArgumentType.getBool(ctx, "value"));
                                    return feedback((CommandSourceStack)ctx.getSource(), "stratificationEnabled", GasProperties.stratificationEnabled());
                                 }))))
                              .then(Commands.literal("volatility").then(Commands.argument("value", IntegerArgumentType.integer(1, 6)).executes(ctx -> {
                                 GasProperties.volatility(IntegerArgumentType.getInteger(ctx, "value"));
                                 return feedback((CommandSourceStack)ctx.getSource(), "volatility", GasProperties.volatility());
                              }))))
                           .then(
                              Commands.literal("explosionThreshold").then(Commands.argument("value", IntegerArgumentType.integer(0, 1000)).executes(ctx -> {
                                 GasProperties.explosionThreshold(IntegerArgumentType.getInteger(ctx, "value"));
                                 return feedback((CommandSourceStack)ctx.getSource(), "explosionThreshold", GasProperties.explosionThreshold());
                              }))
                           )
                     ))
                  .then(
                     Commands.literal("spawn")
                        .then(
                           Commands.argument("gas", ResourceLocationArgument.id())
                              .suggests((ctx, builder) -> SharedSuggestionProvider.suggestResource(VolatileApi.gases().stream().map(RegisteredGas::blockId), builder))
                              .then(Commands.argument("amount", IntegerArgumentType.integer(1)).executes(GasCommand::spawnGas))
                        )
                  ))
               .then(Commands.literal("chunk").executes(GasCommand::describeChunk)))
            .then(
               ((LiteralArgumentBuilder)Commands.literal("total").executes(ctx -> countTotal(ctx, 16)))
                  .then(
                     Commands.argument("radius", IntegerArgumentType.integer(1, 64))
                        .executes(ctx -> countTotal(ctx, IntegerArgumentType.getInteger(ctx, "radius")))
                  )
            )
      );
   }

   private static int countTotal(CommandContext<CommandSourceStack> ctx, int radius) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();

      try {
         ServerPlayer player = source.getPlayerOrException();
         ServerLevel level = source.getLevel();
         BlockPos center = player.blockPosition();
         BlockPos min = center.offset(-radius, -radius, -radius);
         BlockPos max = center.offset(radius, radius, radius);
         long total = 0L;
         int cells = 0;
         GasStore store = GasStore.of(level);

         for (BlockPos checkPos : BlockPos.betweenClosed(min, max)) {
            GasSection section = store.grid.section(checkPos.getX(), checkPos.getY(), checkPos.getZ());
            int cellTotal = section == null ? 0 : store.grid.cellTotal(checkPos.getX(), checkPos.getY(), checkPos.getZ());
            if (cellTotal > 0) {
               total += cellTotal;
               cells++;
            }
         }

         long finalTotal = total;
         int finalCells = cells;
         source.sendSuccess(() -> Component.literal("[Gas] radius " + radius + ": " + finalTotal + " gas in " + finalCells + " block(s)"), false);
      } catch (Exception e) {
         source.sendFailure(Component.literal("This command must be run by a player."));
      }

      return 1;
   }

   private static int describeChunk(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      BlockPos pos = BlockPos.containing(source.getPosition());

      for (String line : GasStore.of(source.getLevel()).describeChunk(pos.getX(), pos.getY(), pos.getZ())) {
         source.sendSuccess(() -> Component.literal("[Gas] " + line), false);
      }

      return 1;
   }

   private static LiteralArgumentBuilder<CommandSourceStack> intSetting(String name, int min, int max, IntConsumer apply) {
      return (LiteralArgumentBuilder<CommandSourceStack>)Commands.literal(name)
         .then(Commands.argument("value", IntegerArgumentType.integer(min, max)).executes(ctx -> {
            int value = IntegerArgumentType.getInteger(ctx, "value");
            apply.accept(value);
            return feedback((CommandSourceStack)ctx.getSource(), name, value);
         }));
   }

   private static LiteralArgumentBuilder<CommandSourceStack> floatSetting(String name, float min, float max, Consumer<Float> apply) {
      return (LiteralArgumentBuilder<CommandSourceStack>)Commands.literal(name)
         .then(Commands.argument("value", FloatArgumentType.floatArg(min, max)).executes(ctx -> {
            float value = FloatArgumentType.getFloat(ctx, "value");
            apply.accept(value);
            return feedback((CommandSourceStack)ctx.getSource(), name, value);
         }));
   }

   private static int feedback(CommandSourceStack source, String param, Object value) {
      EngineConfig.persist();
      source.sendSuccess(() -> Component.literal("[Gas] " + param + " = " + value), true);
      return 1;
   }

   private static int sendCurrentValues(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      source.sendSuccess(() -> Component.literal("[Gas] " + EngineConfig.values()), false);

      try {
         ServerPlayer player = source.getPlayerOrException();
         BlockPos pos = player.blockPosition();
         int finalAmountHere = GasStore.of(source.getLevel()).grid.cellTotal(pos.getX(), pos.getY(), pos.getZ());
         source.sendSuccess(() -> Component.literal("[Gas] gas at " + pos.toShortString() + " = " + finalAmountHere), false);
      } catch (Exception var5) {
      }

      return 1;
   }

   private static int spawnGas(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      ResourceLocation name = ResourceLocationArgument.getId(ctx, "gas");
      RegisteredGas gas = VolatileApi.gases().stream().filter(registered -> registered.blockId().equals(name)).findFirst().orElse(null);
      if (gas == null) {
         source.sendFailure(Component.literal("There is no gas '" + name + "'"));
         return 0;
      } else {
         BlockPos origin = BlockPos.containing(source.getPosition());
         GasSpawner.Result result = GasSpawner.spawnPocket(source.getLevel(), origin, gas.block(), IntegerArgumentType.getInteger(ctx, "amount"));
         source.sendSuccess(
            () -> Component.literal(
               "[Gas] "
                  + name
                  + " released at "
                  + origin.toShortString()
                  + " ("
                  + result.cellsFilled()
                  + " block(s)"
                  + (result.remaining() > 0 ? ", " + result.remaining() + " did not fit" : "")
                  + ")"
            ),
            true
         );
         return result.cellsFilled();
      }
   }

   private GasCommand() {
   }
}
