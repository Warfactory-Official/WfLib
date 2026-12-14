package com.wf.wflib.fire.api;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.common.util.INBTSerializable;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.platform.nbt.Nbt;

/** Per-entity fire state: remaining ticks per {@link FireType}, all burning at once. */
public class WFFireData implements INBTSerializable<CompoundTag> {
    private final int[] ticks = new int[FireTypes.count()];

    /** Sets the entity alight with {@code type}, or refreshes that burn ({@link FireType.Burn#ignite}). */
    public void ignite(FireType type, int ticks) {
        int i = type.index();
        this.ticks[i] = type.burn.ignite(this.ticks[i], ticks);
    }

    public boolean isBurning() {
        for (int t : ticks) {
            if (t > 0) {
                return true;
            }
        }
        return false;
    }

    public boolean isBurning(FireType type) {
        return ticks[type.index()] > 0;
    }

    public int getTicks(FireType type) {
        return ticks[type.index()];
    }

    public void setTicks(FireType type, int remaining) {
        ticks[type.index()] = Math.max(remaining, 0);
    }

    public void clear() {
        java.util.Arrays.fill(ticks, 0);
    }

    @Override
    public CompoundTag serializeNBT(HolderLookup.Provider provider) {
        CompoundTag tag = new CompoundTag();
        for (FireType type : FireTypes.all()) {
            if (ticks[type.index()] > 0) {
                tag.putInt(type.id().toString(), ticks[type.index()]);
            }
        }
        return tag;
    }

    /** Unknown ids (type no longer registered) dropped. */
    @Override
    public void deserializeNBT(HolderLookup.Provider provider, CompoundTag nbt) {
        clear();
        for (String key : Nbt.keys(nbt)) {
            FireType type = FireTypes.get(Ids.tryParse(key));
            if (type != null) {
                ticks[type.index()] = Nbt.getInt(nbt, key);
            }
        }
    }
}
