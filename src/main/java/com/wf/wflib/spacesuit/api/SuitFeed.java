package com.wf.wflib.spacesuit.api;

import com.wf.wflib.backpack.api.BackpackContainer;
import com.wf.wflib.backpack.api.BackpackSpec;
import com.wf.wflib.backpack.api.WornGear;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidUtil;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.neoforged.neoforge.fluids.capability.IFluidHandlerItem;
import org.jetbrains.annotations.Nullable;

import java.util.function.Predicate;

/** Contents of a worn {@link SuitPack}, mB. */
public interface SuitFeed {
    SuitPack.Supply supply();

    int held(Predicate<FluidStack> fluid);

    /** Server. Returns what was there, {@code <= mb}. */
    int draw(Predicate<FluidStack> fluid, int mb);

    default double airSeconds() {
        return held(supply().air()) / supply().breath();
    }

    /** At full thrust. */
    default double thrustSeconds() {
        return Math.min(held(supply().air()), held(supply().fuel())) / supply().burn();
    }

    /** Null: no {@link SuitPack} worn. */
    @Nullable
    static SuitFeed of(Player player) {
        return WornGear.BACKPACK.worn(player).getItem() instanceof SuitPack pack ? new Worn(player, pack.supply()) : null;
    }

    record Worn(Player player, SuitPack.Supply supply) implements SuitFeed {
        @Override
        public int held(Predicate<FluidStack> fluid) {
            BackpackContainer pack = WornGear.BACKPACK.container(player);
            BackpackSpec spec = pack.spec();
            int mb = 0;
            for (int i = 0; i < spec.slots() && spec.pouchAt(i) != null; i++) {
                FluidStack in = FluidUtil.getFluidContained(pack.getItem(i)).orElse(FluidStack.EMPTY);
                mb += !in.isEmpty() && fluid.test(in) ? in.getAmount() : 0;
            }
            return mb;
        }

        @Override
        public int draw(Predicate<FluidStack> fluid, int mb) {
            BackpackContainer pack = WornGear.BACKPACK.container(player);
            BackpackSpec spec = pack.spec();
            int left = mb;
            for (int i = 0; i < spec.slots() && spec.pouchAt(i) != null && left > 0; i++) {
                ItemStack tank = pack.getItem(i).copy();
                IFluidHandlerItem handler = FluidUtil.getFluidHandler(tank).orElse(null);
                if (handler == null || !fluid.test(handler.getFluidInTank(0))) {
                    continue;
                }
                int got = handler.drain(left, FluidAction.EXECUTE).getAmount();
                if (got > 0) {
                    left -= got;
                    pack.setItem(i, handler.getContainer());
                }
            }
            if (left < mb) {
                WornGear.BACKPACK.sync(player);
            }
            return mb - left;
        }
    }
}
