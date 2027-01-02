package com.wf.wflib.flag.client;

import com.wf.wflib.flag.api.FlagContent;
import com.wf.wflib.flag.api.FlagChoice;
import com.wf.wflib.flag.FlagItem;
import com.wf.wflib.flag.FlagPlacement;
import com.wf.wflib.flag.api.client.FlagImages;
import com.wf.wflib.flag.message.ClientFlagAsk;
import com.wf.wflib.flag.message.ClientFlagChoose;
import com.wf.wflib.flag.message.ClientFlagPlace;
import com.wf.wflib.flag.message.ServerFlagPicker;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

/** The local player's flag item: place, or pick a picture first. */
public final class FlagHand {
    /** Picker was opened by a click on a surface: confirming places there. */
    private static boolean placeAfter;
    /** WarForge flag id of the own faction, as last told; sizes the footprint. */
    private static String ownFlag = "";

    /** Use key still down since the last placing. */
    private static boolean held;

    private FlagHand() {
    }

    /** Before wflib's probe nodes: a door handle under the crosshair would take the click. One flag per key press. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onUseKey(InputEvent.InteractionKeyMappingTriggered event) {
        Player player = Minecraft.getInstance().player;
        if (!event.isUseItem() || event.getHand() != InteractionHand.MAIN_HAND || player.isPassenger()
                || !(player.getMainHandItem().getItem() instanceof FlagItem) || !onCarrier(player)) {
            return;
        }
        event.setCanceled(true);
        event.setSwingHand(!held);
        if (!held) {
            held = true;
            use(player, InteractionHand.MAIN_HAND, player.getMainHandItem());
        }
    }

    private static boolean onCarrier(Player player) {
        FlagPlacement.Aim aim = FlagPlacement.aim(player);
        return aim != null && aim.carrier() != null;
    }

    /** Item use on a block; one flag per key press. */
    public static void useOn(Player player, InteractionHand hand, ItemStack stack) {
        if (!held) {
            held = true;
            use(player, hand, stack);
        }
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        held &= Minecraft.getInstance().options.keyUse.isDown();
    }

    public static void use(Player player, InteractionHand hand, ItemStack stack) {
        FlagPlacement.Aim aim = FlagPlacement.aim(player);
        FlagChoice choice = stack.get(FlagContent.FLAG_CHOICE.get());
        boolean pick = aim != null && aim.carrier() == null && player.isSecondaryUseActive();
        if (aim != null && choice != null && !pick) {
            place(aim, hand, choice);
            return;
        }
        placeAfter = aim != null && !pick;
        PacketDistributor.sendToServer(new ClientFlagAsk(hand == InteractionHand.OFF_HAND));
    }

    public static void open(InteractionHand hand, boolean locked, @Nullable ServerFlagPicker.Own own) {
        Minecraft minecraft = Minecraft.getInstance();
        ownFlag = own == null ? "" : own.flag();
        ItemStack stack = minecraft.player.getItemInHand(hand);
        if (stack.getItem() instanceof FlagItem item) {
            minecraft.setScreen(new FlagScreen(hand, item.painted, locked, own, stack));
        }
    }

    static void confirm(InteractionHand hand, FlagChoice choice) {
        PacketDistributor.sendToServer(new ClientFlagChoose(hand == InteractionHand.OFF_HAND, choice));
        FlagPlacement.Aim aim = placeAfter ? FlagPlacement.aim(Minecraft.getInstance().player) : null;
        if (aim != null) {
            place(aim, hand, choice);
        }
    }

    private static void place(FlagPlacement.Aim aim, InteractionHand hand, FlagChoice choice) {
        ItemStack stack = Minecraft.getInstance().player.getItemInHand(hand);
        FlagChoice before = stack.get(FlagContent.FLAG_CHOICE.get());
        String flag = before != null && before.image().equals(choice.image())
                ? stack.getOrDefault(FlagContent.FACTION_FLAG.get(), ownFlag) : ownFlag;
        PacketDistributor.sendToServer(new ClientFlagPlace(hand == InteractionHand.OFF_HAND, aim.carrier() == null ? ClientFlagPlace.BLOCK : aim.carrier().getId(),
                aim.from(), aim.to(), FlagImages.aspect(choice.image(), flag)));
    }
}
