package com.wf.wflib.orbital.api;

import com.wf.wflib.platform.nbt.Nbt;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;

/**
 * What a satellite's lost parts cost it.
 *
 * @param solar      share of the solar charge rate left, 0..1
 * @param dish       false => contact only within {@link #OVERHEAD_SHARE} of the contact range, no relayed contact
 * @param instrument false => no payload tick, emission or payload verbs
 * @param lost       names of the lost parts, for readouts
 */
public record SatCondition(float solar, boolean dish, boolean instrument, List<String> lost) {

    public static final double OVERHEAD_SHARE = 0.1;
    public static final SatCondition INTACT = new SatCondition(1.0f, true, true, List.of());

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putFloat("Solar", this.solar);
        tag.putBoolean("Dish", this.dish);
        tag.putBoolean("Instrument", this.instrument);
        ListTag names = new ListTag();
        this.lost.forEach(name -> names.add(StringTag.valueOf(name)));
        tag.put("Lost", names);
        return tag;
    }

    public static SatCondition load(CompoundTag tag) {
        ListTag names = Nbt.getList(tag, "Lost", Tag.TAG_STRING);
        List<String> lost = new ArrayList<>(names.size());
        for (int i = 0; i < names.size(); i++) {
            lost.add(names.getString(i));
        }
        return new SatCondition(Nbt.getFloat(tag, "Solar"), Nbt.getBoolean(tag, "Dish"),
                Nbt.getBoolean(tag, "Instrument"), List.copyOf(lost));
    }
}
