package com.wf.wflib.nvg.gametest;

import com.mojang.authlib.GameProfile;
import com.wf.wflib.armor.api.ArmorPreset;
import com.wf.wflib.armor.api.ArmorPresets;
import com.wf.wflib.nvg.NvgActionPacket;
import com.wf.wflib.nvg.api.NvgComponents;
import com.wf.wflib.nvg.api.NvgDismountRecipe;
import com.wf.wflib.nvg.api.NvgMount;
import com.wf.wflib.nvg.api.NvgContent;
import com.wf.wflib.nvg.NvgServer;
import com.wf.wflib.nvg.api.NvgState;
import com.wf.wflib.nvg.api.NvgWorn;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import net.minecraft.world.item.Items;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.nbt.Tag;
import net.minecraft.core.component.DataComponents;
import com.wf.wflib.nvg.api.NvgBattery;
import com.wf.wflib.armor.api.exo.ExoConfig;
import com.wf.wflib.armor.api.exo.EnergyCellItem;
import com.wf.wflib.armor.api.exo.ArmorBattery;
import com.wf.wflib.armor.ArmorComponents;
import com.wf.wflib.armor.api.ArmorContent;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.nvg.NvgCurios;
import java.util.UUID;
import net.neoforged.fml.ModList;

@PrefixGameTestTemplate(false)
public class NvgGameTest {
    private static final String TEMPLATE = "empty";

    private static ArmorPreset helmetPreset() {
        return ArmorPresets.get(ArmorPreset.rl("combat_helmet"));
    }

    private static ItemStack helmet() {
        return new ItemStack(ArmorContent.item(ArmorPreset.rl("combat_helmet")));
    }

    private static ItemStack goggle(NvgState state) {
        ItemStack nvg = new ItemStack(NvgContent.NVG_PVS14.get());
        nvg.set(NvgComponents.STATE.get(), state);
        return nvg;
    }

    /** Click-mount flips the goggle up; dismount recipe returns it and leaves the bare helmet in the grid. */
    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE)
    public static void mountThenDismount(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        ItemStack helmet = helmet();
        ItemStack cursor = goggle(new NvgState(true, true, 0.5f));
        Slot slot = new Slot(new SimpleContainer(1), 0, 0, 0);
        helper.assertTrue(NvgMount.fit(helmetPreset(), helmet, cursor, slot, player), "mount refused");
        helper.assertTrue(cursor.isEmpty(), "cursor goggle not consumed");
        ItemStack mounted = NvgWorn.mounted(helmet);
        helper.assertTrue(!mounted.isEmpty() && !NvgWorn.state(mounted).down() && NvgWorn.state(mounted).ir(),
                "mounted state " + NvgWorn.state(mounted));
        helper.assertFalse(NvgMount.fit(helmetPreset(), helmet, goggle(NvgState.UP), slot, player), "second goggle mounted");

        NvgDismountRecipe recipe = new NvgDismountRecipe(CraftingBookCategory.EQUIPMENT);
        CraftingInput input = CraftingInput.of(1, 1, List.of(helmet));
        helper.assertTrue(recipe.matches(input, helper.getLevel()), "dismount recipe did not match");
        ItemStack out = recipe.assemble(input, helper.getLevel().registryAccess());
        helper.assertTrue(out.getItem() == NvgContent.NVG_PVS14.get(), "result " + out);
        ItemStack left = recipe.getRemainingItems(input).get(0);
        helper.assertTrue(left.getItem() == helmet.getItem() && NvgWorn.mounted(left).isEmpty(), "remainder " + left);
        helper.assertFalse(recipe.matches(CraftingInput.of(1, 1, List.of(helmet())), helper.getLevel()), "bare helmet matched");
        helper.assertFalse(recipe.matches(CraftingInput.of(2, 1, List.of(helmet, helmet())), helper.getLevel()),
                "matched with a second item");
        helper.succeed();
    }

    /** FLIP: down at the swap tick, not before; IR and gain actions write the mounted goggle. */
    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE)
    public static void flipIrGain(GameTestHelper helper) {
        ServerPlayer player = FakePlayerFactory.get(helper.getLevel(),
                new GameProfile(UUID.randomUUID(), "nvg"));
        ItemStack helmet = helmet();
        Slot slot = new Slot(new SimpleContainer(1), 0, 0, 0);
        NvgMount.fit(helmetPreset(), helmet, goggle(NvgState.UP), slot, player);
        player.setItemSlot(EquipmentSlot.HEAD, helmet);
        NvgServer.act(player, NvgActionPacket.Action.IR);
        NvgServer.act(player, NvgActionPacket.Action.GAIN_UP);
        helper.assertTrue(NvgWorn.state(player).ir() && Math.abs(NvgWorn.state(player).gain() - 0.8f) < 1e-4f,
                "ir/gain " + NvgWorn.state(player));
        NvgServer.act(player, NvgActionPacket.Action.FLIP);
        helper.onEachTick(() -> NvgServer.onTick(new PlayerTickEvent.Post(player)));
        helper.runAtTickTime(NvgServer.SWAP_TICK - 2, () -> helper.assertFalse(NvgWorn.down(player), "down early"));
        helper.runAtTickTime(NvgServer.SWAP_TICK + 2, () -> {
            helper.assertTrue(NvgWorn.down(player), "not down after the swap tick");
            helper.succeed();
        });
    }

    /** A goggle in the Curios head slot is the worn goggle: IR writes it, and the flip brings it down. */
    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE)
    public static void aGoggleInTheCuriosSlotIsWorn(GameTestHelper helper) {
        if (!ModList.get().isLoaded("curios")) {
            helper.succeed();
            return;
        }
        ServerPlayer player = FakePlayerFactory.get(helper.getLevel(),
                new GameProfile(UUID.randomUUID(), "nvgcurio"));
        helper.assertTrue(NvgWorn.nvg(player).isEmpty(), "goggle worn before any was put on");
        helper.assertTrue(NvgCurios.wear(player, goggle(NvgState.UP)), "the Curios head slot took no goggle");
        helper.assertTrue(!NvgWorn.nvg(player).isEmpty(), "a goggle in the Curios slot is not seen as worn");
        NvgServer.act(player, NvgActionPacket.Action.IR);
        helper.assertTrue(NvgWorn.state(NvgCurios.stack(player)).ir(), "IR did not reach the Curios goggle");
        NvgServer.act(player, NvgActionPacket.Action.FLIP);
        helper.onEachTick(() -> NvgServer.onTick(new PlayerTickEvent.Post(player)));
        helper.runAtTickTime(NvgServer.SWAP_TICK + 2, () -> {
            helper.assertTrue(NvgWorn.down(player), "the Curios goggle did not come down");
            helper.succeed();
        });
    }

    private static ItemStack cell() {
        return EnergyCellItem.CELL.get().full();
    }

    private static long charge(ItemStack battery) {
        return ArmorBattery.stored(battery);
    }

    private static ServerPlayer wearer(GameTestHelper helper, ItemStack head) {
        ServerPlayer player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "nvgpower"));
        player.setItemSlot(EquipmentSlot.HEAD, head);
        return player;
    }

    private static void tick(ServerPlayer player, int ticks) {
        for (int i = 0; i < ticks; i++) {
            NvgServer.onTick(new PlayerTickEvent.Post(player));
        }
    }

    private static void energy(boolean enabled, Runnable body) {
        ExoConfig.Values d = ExoConfig.get();
        ExoConfig.override(new ExoConfig.Values(enabled, ExoConfig.Unit.FE, d.euToFe(), d.recoilFloor(), d.swayFloor(),
                d.partAbsorbedShare(), d.lifeSupportDanger(), d.lifeSupportCooldownTicks(), d.lifeSupportDraw(),
                d.repairHp()));
        try {
            body.run();
        } finally {
            ExoConfig.override(d);
        }
    }

    private static void rightClick(ServerPlayer player, int slot) {
        player.inventoryMenu.clicked(slot, 1, ClickType.PICKUP, player);
    }

    /** Menu clicks: insert from a stack of one, swap, take out; charge and components travel with the battery. */
    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE)
    public static void batterySwapsThroughMenuClicks(GameTestHelper helper) {
        ServerPlayer player = wearer(helper, ItemStack.EMPTY);
        Slot slot = player.inventoryMenu.getSlot(36);
        slot.set(goggle(NvgState.UP));
        ItemStack first = cell();
        first.set(DataComponents.CUSTOM_NAME, Component.literal("first"));
        ItemStack second = new ItemStack(EnergyCellItem.CELL.get());
        second.set(ArmorComponents.ENERGY.get(), 1234);

        player.inventoryMenu.setCarried(first.copy());
        rightClick(player, 36);
        helper.assertTrue(player.inventoryMenu.getCarried().isEmpty(), "cursor kept the battery");
        helper.assertTrue(ItemStack.matches(NvgBattery.get(slot.getItem()), first), "battery changed on insert");

        player.inventoryMenu.setCarried(second.copy());
        rightClick(player, 36);
        helper.assertTrue(ItemStack.matches(player.inventoryMenu.getCarried(), first), "old battery not on the cursor");
        helper.assertTrue(ItemStack.matches(NvgBattery.get(slot.getItem()), second), "new battery not in");

        player.inventoryMenu.setCarried(ItemStack.EMPTY);
        rightClick(player, 36);
        helper.assertTrue(ItemStack.matches(player.inventoryMenu.getCarried(), second), "battery not taken out");
        helper.assertTrue(NvgBattery.get(slot.getItem()).isEmpty() && slot.getItem().getCount() == 1, "goggle "
                + slot.getItem());

        player.inventoryMenu.setCarried(new ItemStack(Items.STICK));
        helper.assertFalse(NvgBattery.click(slot.getItem(), player.inventoryMenu.getCarried(), slot, player,
                SlotAccess.NULL), "stick taken as a battery");
        helper.succeed();
    }

    /** Helmet in the head slot with a mounted goggle: same gesture; dismount and remount keep the battery. */
    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE)
    public static void batteryStaysThroughMountingAndSaving(GameTestHelper helper) {
        ItemStack helmet = helmet();
        ServerPlayer player = wearer(helper, ItemStack.EMPTY);
        Slot spare = new Slot(new SimpleContainer(1), 0, 0, 0);
        helper.assertTrue(NvgMount.fit(helmetPreset(), helmet, goggle(NvgState.UP), spare, player), "mount refused");
        player.setItemSlot(EquipmentSlot.HEAD, helmet);
        ItemStack battery = cell();
        player.inventoryMenu.setCarried(battery.copy());
        rightClick(player, 5);
        ItemStack head = player.getItemBySlot(EquipmentSlot.HEAD);
        helper.assertTrue(player.inventoryMenu.getCarried().isEmpty()
                && ItemStack.matches(NvgBattery.get(NvgWorn.mounted(head)), battery), "helmet refused the battery");

        CraftingInput input = CraftingInput.of(1, 1, List.of(head));
        NvgDismountRecipe recipe = new NvgDismountRecipe(CraftingBookCategory.EQUIPMENT);
        ItemStack out = recipe.assemble(input, helper.getLevel().registryAccess());
        helper.assertTrue(ItemStack.matches(NvgBattery.get(out), battery), "dismount lost the battery");
        ItemStack again = helmet();
        NvgMount.fit(helmetPreset(), again, out, spare, player);
        Tag saved = again.save(helper.getLevel().registryAccess());
        ItemStack loaded = ItemStack.parse(helper.getLevel().registryAccess(), saved).orElseThrow();
        helper.assertTrue(ItemStack.matches(NvgBattery.get(NvgWorn.mounted(loaded)), battery), "save lost the battery");

        rightClick(player, 5);
        helper.assertTrue(ItemStack.matches(player.inventoryMenu.getCarried(), battery), "battery not taken from helmet");
        helper.assertTrue(NvgBattery.get(NvgWorn.mounted(head)).isEmpty() && !NvgWorn.mounted(head).isEmpty(),
                "mounted goggle lost");
        helper.succeed();
    }

    /** Up: no draw. Down: 5 s chunks of 8/s; illuminator x1.5; four tubes x2. */
    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE)
    public static void batteryDrainsOnlyWhileDown(GameTestHelper helper) {
        energy(true, () -> {
            long full = charge(cell());
            drained(helper, goggle(NvgState.UP), 300, 0, full);
            drained(helper, goggle(new NvgState(true, false, 0.7f)), 100, 40, full);
            drained(helper, goggle(new NvgState(true, false, 0.7f)), 101, 80, full);
            drained(helper, goggle(new NvgState(true, true, 0.7f)), 100, 60, full);
            ItemStack quad = new ItemStack(NvgContent.NVG_GPNVG18.get());
            quad.set(NvgComponents.STATE.get(), new NvgState(true, false, 0.7f));
            drained(helper, quad, 100, 80, full);
            ItemStack helmet = helmet();
            ServerPlayer player = wearer(helper, ItemStack.EMPTY);
            ItemStack mounted = goggle(NvgState.UP);
            NvgBattery.set(mounted, cell());
            NvgMount.fit(helmetPreset(), helmet, mounted, new Slot(new SimpleContainer(1), 0, 0, 0), player);
            player.setItemSlot(EquipmentSlot.HEAD, helmet);
            NvgWorn.set(player, new NvgState(true, false, 0.7f));
            tick(player, 100);
            long used = full - charge(NvgBattery.get(NvgWorn.nvg(player)));
            helper.assertTrue(used == 40 && NvgWorn.powered(player), "mounted used " + used);
        });
        helper.succeed();
    }

    private static void drained(GameTestHelper helper, ItemStack nvg, int ticks, long expected, long full) {
        NvgBattery.set(nvg, cell());
        ServerPlayer player = wearer(helper, nvg);
        tick(player, ticks);
        long used = full - charge(NvgBattery.get(player.getItemBySlot(EquipmentSlot.HEAD)));
        helper.assertTrue(used == expected, NvgWorn.state(player) + " x" + ticks + ": used " + used);
        helper.assertTrue(NvgWorn.powered(player), "not powered");
    }

    /** No battery, empty battery, last charge spent, battery pulled: unpowered; flip unaffected. */
    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE)
    public static void withoutChargeTheGoggleIsDead(GameTestHelper helper) {
        energy(true, () -> {
            NvgState down = new NvgState(true, true, 0.7f);
            ServerPlayer player = wearer(helper, goggle(down));
            tick(player, 1);
            helper.assertTrue(!NvgWorn.powered(player) && NvgWorn.down(player), "powered without a battery");

            ItemStack head = player.getItemBySlot(EquipmentSlot.HEAD);
            NvgBattery.set(head, new ItemStack(EnergyCellItem.CELL.get()));
            tick(player, 1);
            helper.assertTrue(!NvgWorn.powered(player), "powered by an empty battery");

            ItemStack low = new ItemStack(EnergyCellItem.CELL.get());
            low.set(ArmorComponents.ENERGY.get(), 6);
            NvgBattery.set(head, low);
            tick(player, 1);
            helper.assertTrue(NvgWorn.powered(player), "6 FE left but dead");
            tick(player, 20);
            helper.assertTrue(!NvgWorn.powered(player) && charge(NvgBattery.get(head)) == 0, "outlived its charge");

            NvgBattery.set(head, cell());
            tick(player, 1);
            helper.assertTrue(NvgWorn.powered(player), "fresh battery, dead goggle");
            NvgBattery.set(head, ItemStack.EMPTY);
            tick(player, 1);
            helper.assertTrue(!NvgWorn.powered(player), "prepaid charge outlived the battery");

            NvgServer.act(player, NvgActionPacket.Action.FLIP);
            tick(player, NvgServer.FLIP_TICKS);
            helper.assertTrue(!NvgWorn.down(player), "dead goggle did not flip");
        });
        helper.succeed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE)
    public static void withEnergyOffTheGoggleIsFree(GameTestHelper helper) {
        energy(false, () -> {
            NvgState down = new NvgState(true, true, 0.7f);
            ServerPlayer bare = wearer(helper, goggle(down));
            tick(bare, 1);
            helper.assertTrue(NvgWorn.powered(bare), "energy off but dead");
            ItemStack nvg = goggle(down);
            NvgBattery.set(nvg, cell());
            ServerPlayer player = wearer(helper, nvg);
            tick(player, 300);
            helper.assertTrue(charge(NvgBattery.get(nvg)) == charge(cell()), "energy off but drained");
        });
        helper.succeed();
    }
}
