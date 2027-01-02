package com.wf.wflib.armor;

import com.wf.wflib.armor.api.ArmorPreset;
import com.wf.wflib.armor.api.Dress;
import com.wf.wflib.probe.api.ProbeAction;
import com.wf.wflib.probe.api.ProbeActions;
import com.wf.wflib.probe.api.ProbeProviders;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** Probe rows and handlers for {@link Dress}. */
final class DressProbe {
    private DressProbe() {
    }

    static void registerServer() {
        ProbeActions.registerTimedEntity(Dress.PUT_ON, new ProbeActions.TimedEntity() {
            @Override
            public int ticks(ServerPlayer player, Entity entity, int arg) {
                if (!(entity instanceof ServerPlayer target) || Dress.putOnSlot(player, target) == null) {
                    Dress.refuse(player, "fit");
                    return 0;
                }
                return assist(player, target);
            }

            @Override
            public boolean holds(ServerPlayer player, Entity entity, int arg) {
                return entity instanceof ServerPlayer target && Dress.putOnSlot(player, target) != null
                        && Dress.mayHandle(player, target);
            }

            @Override
            public boolean perform(ServerPlayer player, Entity entity, int arg) {
                if (entity instanceof ServerPlayer target) {
                    Dress.putOn(player, target);
                }
                return true;
            }
        });
        ProbeActions.registerTimedEntity(Dress.TAKE_OFF, new ProbeActions.TimedEntity() {
            @Override
            public int ticks(ServerPlayer player, Entity entity, int arg) {
                if (!(entity instanceof ServerPlayer target) || arg < 0 || arg >= Dress.SLOTS.length
                        || !Dress.canTakeOff(player, target, Dress.SLOTS[arg])) {
                    Dress.refuse(player, "take_off");
                    return 0;
                }
                return assist(player, target);
            }

            @Override
            public boolean holds(ServerPlayer player, Entity entity, int arg) {
                return entity instanceof ServerPlayer target && arg >= 0 && arg < Dress.SLOTS.length
                        && Dress.canTakeOff(player, target, Dress.SLOTS[arg]) && Dress.mayHandle(player, target);
            }

            @Override
            public boolean perform(ServerPlayer player, Entity entity, int arg) {
                if (holds(player, entity, arg)) {
                    Dress.takeOff(player, (ServerPlayer) entity, Dress.SLOTS[arg]);
                }
                return true;
            }
        });
        ProbeActions.registerTimedEntity(Dress.TO_STAND, new ProbeActions.TimedEntity() {
            @Override
            public int ticks(ServerPlayer player, Entity entity, int arg) {
                if (holds(player, entity, arg)) {
                    return ArmorConfig.get().standTicks();
                }
                Dress.refuse(player, "stand");
                return 0;
            }

            @Override
            public boolean holds(ServerPlayer player, Entity entity, int arg) {
                return entity instanceof ArmorStand stand && arg >= 0 && arg < Dress.SLOTS.length
                        && Dress.canToStand(player, stand, Dress.SLOTS[arg]);
            }

            @Override
            public boolean perform(ServerPlayer player, Entity entity, int arg) {
                if (holds(player, entity, arg)) {
                    Dress.toStand(player, (ArmorStand) entity, Dress.SLOTS[arg]);
                }
                return true;
            }
        });
        ProbeActions.registerTimedEntity(Dress.FROM_STAND, new ProbeActions.TimedEntity() {
            @Override
            public int ticks(ServerPlayer player, Entity entity, int arg) {
                if (holds(player, entity, arg)) {
                    return ArmorConfig.get().standTicks();
                }
                Dress.refuse(player, "from_stand");
                return 0;
            }

            @Override
            public boolean holds(ServerPlayer player, Entity entity, int arg) {
                return entity instanceof ArmorStand stand && arg >= 0 && arg < Dress.SLOTS.length
                        && Dress.canFromStand(player, stand, Dress.SLOTS[arg]);
            }

            @Override
            public boolean perform(ServerPlayer player, Entity entity, int arg) {
                if (holds(player, entity, arg)) {
                    Dress.fromStand(player, (ArmorStand) entity, Dress.SLOTS[arg]);
                }
                return true;
            }
        });
        ProbeActions.registerTimedEntity(Dress.ONTO_STAND, new ProbeActions.TimedEntity() {
            @Override
            public int ticks(ServerPlayer player, Entity entity, int arg) {
                if (holds(player, entity, arg)) {
                    return ArmorConfig.get().standTicks();
                }
                Dress.refuse(player, "stand");
                return 0;
            }

            @Override
            public boolean holds(ServerPlayer player, Entity entity, int arg) {
                return entity instanceof ArmorStand stand && Dress.ontoStandSlot(player, stand) != null;
            }

            @Override
            public boolean perform(ServerPlayer player, Entity entity, int arg) {
                if (entity instanceof ArmorStand stand) {
                    Dress.ontoStand(player, stand);
                }
                return true;
            }
        });
    }

    /** Ticks for handling {@code target}'s suit; 0 + message when the faction rule refuses. */
    private static int assist(ServerPlayer player, ServerPlayer target) {
        if (Dress.mayHandle(player, target)) {
            return ArmorConfig.get().assistTicks();
        }
        Dress.refuse(player, "faction");
        return 0;
    }

    static void registerClient() {
        ProbeProviders.addEntities(ArmorPreset.rl("dress"), e -> e instanceof Player || e instanceof ArmorStand,
                (info, ctx, entity) -> {
                    Player self = ctx.player();
                    if (entity instanceof ArmorStand stand) {
                        for (int i = 0; i < Dress.SLOTS.length; i++) {
                            if (Dress.canToStand(self, stand, Dress.SLOTS[i])) {
                                info.action(row(Dress.TO_STAND, i, "wflib.dress.to_stand",
                                        self.getItemBySlot(Dress.SLOTS[i]), ArmorConfig.get().standTicks()));
                            }
                            if (Dress.canFromStand(self, stand, Dress.SLOTS[i])) {
                                info.action(row(Dress.FROM_STAND, i, "wflib.dress.from_stand",
                                        stand.getItemBySlot(Dress.SLOTS[i]), ArmorConfig.get().standTicks()));
                            }
                        }
                        if (Dress.ontoStandSlot(self, stand) != null) {
                            info.action(row(Dress.ONTO_STAND, 0, "wflib.dress.onto_stand", Dress.offered(self),
                                    ArmorConfig.get().standTicks()));
                        }
                        return;
                    }
                    Player target = (Player) entity;
                    EquipmentSlot put = Dress.putOnSlot(self, target);
                    if (put != null) {
                        info.action(row(Dress.PUT_ON, 0, "wflib.dress.put_on", Dress.offered(self),
                                ArmorConfig.get().assistTicks()));
                    }
                    for (int i = 0; i < Dress.SLOTS.length; i++) {
                        if (Dress.canTakeOff(self, target, Dress.SLOTS[i])) {
                            info.action(row(Dress.TAKE_OFF, i, "wflib.dress.take_off",
                                    target.getItemBySlot(Dress.SLOTS[i]), ArmorConfig.get().assistTicks()));
                        }
                    }
                }, ProbeProviders.CAPABILITY_PRIORITY);
    }

    private static ProbeAction row(ResourceLocation id, int arg, String key, ItemStack stack, int ticks) {
        return ProbeAction.of(id, arg, Component.translatable(key, stack.getHoverName())).timed(ticks);
    }
}
