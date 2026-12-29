package com.wf.wflib.world.site;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.nbt.Nbt;

import it.unimi.dsi.fastutil.ints.Int2BooleanMap;
import it.unimi.dsi.fastutil.ints.Int2BooleanOpenHashMap;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Overworld sites and operator overrides ({@code data/wflib_sites.dat}). Scanned once per world; delete the file to
 * rescan. Server thread.
 */
public final class SiteData extends SavedData {

    private static final String NAME = WFLib.MODID + "_sites";

    private List<ResourceSite> sites = List.of();
    private boolean scanned;
    private final Int2BooleanOpenHashMap overrides = new Int2BooleanOpenHashMap();

    public static SiteData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(SiteData::new, SiteData::load), NAME);
    }

    public boolean scanned() {
        return scanned;
    }

    public void sites(List<ResourceSite> found) {
        sites = List.copyOf(found);
        scanned = true;
        setDirty();
    }

    public List<ResourceSite> sites() {
        return sites;
    }

    @Nullable
    public ResourceSite site(int id) {
        for (ResourceSite s : sites) {
            if (s.id() == id) {
                return s;
            }
        }
        return null;
    }

    public boolean known(ResourceSite site) {
        return overrides.containsKey(site.id()) ? overrides.get(site.id()) : site.rolled();
    }

    public boolean overridden(ResourceSite site) {
        return overrides.containsKey(site.id());
    }

    /** null => back to the rolled value. */
    public void override(ResourceSite site, @Nullable Boolean known) {
        if (known == null) {
            overrides.remove(site.id());
        } else {
            overrides.put(site.id(), known.booleanValue());
        }
        setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putBoolean("scanned", scanned);
        ListTag list = new ListTag();
        for (ResourceSite s : sites) {
            CompoundTag t = new CompoundTag();
            t.putInt("id", s.id());
            t.putString("system", s.system());
            t.putString("target", s.target());
            t.putInt("x", s.x());
            t.putInt("z", s.z());
            t.putInt("radius", s.radius());
            t.putInt("cells", s.cells());
            t.putBoolean("rolled", s.rolled());
            list.add(t);
        }
        tag.put("sites", list);
        CompoundTag set = new CompoundTag();
        for (Int2BooleanMap.Entry e : overrides.int2BooleanEntrySet()) {
            set.putBoolean(Integer.toString(e.getIntKey()), e.getBooleanValue());
        }
        tag.put("overrides", set);
        return tag;
    }

    public static SiteData load(CompoundTag tag, HolderLookup.Provider registries) {
        SiteData data = new SiteData();
        data.scanned = Nbt.getBoolean(tag, "scanned");
        List<ResourceSite> sites = new ArrayList<>();
        for (Tag entry : Nbt.getList(tag, "sites", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) entry;
            sites.add(new ResourceSite(Nbt.getInt(t, "id"), Nbt.getString(t, "system"), Nbt.getString(t, "target"),
                    Nbt.getInt(t, "x"), Nbt.getInt(t, "z"), Nbt.getInt(t, "radius"), Nbt.getInt(t, "cells"),
                    Nbt.getBoolean(t, "rolled")));
        }
        data.sites = List.copyOf(sites);
        CompoundTag set = Nbt.getCompound(tag, "overrides");
        for (String id : Nbt.keys(set)) {
            data.overrides.put(Integer.parseInt(id), Nbt.getBoolean(set, id));
        }
        return data;
    }
}
