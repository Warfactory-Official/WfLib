package com.wf.wflib.tutorial.client;

import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.platform.nbt.Nbt;
import com.wf.wflib.tutorial.Script;
import com.wf.wflib.tutorial.ScriptParser;
import com.wf.wflib.tutorial.api.Tutorials;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;

/** {@code tutorials/**.json}, and vanilla structure files {@code tutorials/**.nbt} they name. Broken file => logged, skipped. */
final class TutorialLoader extends SimplePreparableReloadListener<Map<ResourceLocation, Script>> {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String ROOT = "tutorials";

    @Override
    protected Map<ResourceLocation, Script> prepare(ResourceManager manager, ProfilerFiller profiler) {
        Map<ResourceLocation, Script> out = new HashMap<>();
        for (Map.Entry<ResourceLocation, Resource> e : manager.listResources(ROOT, f -> f.getPath().endsWith(".json")).entrySet()) {
            String path = e.getKey().getPath();
            ResourceLocation id = Ids.of(e.getKey().getNamespace(), path.substring(ROOT.length() + 1, path.length() - 5));
            try (Reader in = e.getValue().openAsReader()) {
                out.put(id, ScriptParser.parse(id, JsonParser.parseReader(in).getAsJsonObject(), s -> structure(manager, s)));
            } catch (IOException | RuntimeException ex) {
                LOGGER.warn("Tutorial {}: {}: skipped", e.getKey(), ex.getMessage());
            }
        }
        return out;
    }

    @Override
    protected void apply(Map<ResourceLocation, Script> loaded, ResourceManager manager, ProfilerFiller profiler) {
        TutorialSession.closeAll();
        Tutorials.replace(loaded);
        LOGGER.info("Tutorials: {}", loaded.size());
    }

    private static List<ScriptParser.Block> structure(ResourceManager manager, ResourceLocation id) {
        ResourceLocation file = Ids.of(id.getNamespace(), ROOT + "/" + id.getPath() + ".nbt");
        CompoundTag root;
        try (InputStream in = manager.open(file)) {
            root = Nbt.readCompressed(in);
        } catch (IOException e) {
            throw new UncheckedIOException("structure " + file, e);
        }
        ListTag palette = Nbt.getList(root, "palette", Tag.TAG_COMPOUND);
        List<ScriptParser.Block> out = new ArrayList<>();
        for (Tag t : Nbt.getList(root, "blocks", Tag.TAG_COMPOUND)) {
            CompoundTag block = (CompoundTag) t;
            String state = state(Nbt.getCompound(palette, Nbt.getInt(block, "state")));
            if (!state.equals("minecraft:air") && !state.equals("minecraft:structure_void")) {
                ListTag pos = Nbt.getList(block, "pos", Tag.TAG_INT);
                out.add(new ScriptParser.Block(Nbt.getInt(pos, 0), Nbt.getInt(pos, 1), Nbt.getInt(pos, 2), state,
                        Nbt.contains(block, "nbt") ? Nbt.getCompound(block, "nbt") : null));
            }
        }
        return out;
    }

    private static String state(CompoundTag entry) {
        CompoundTag properties = Nbt.getCompound(entry, "Properties");
        StringJoiner out = new StringJoiner(",", Nbt.getString(entry, "Name") + "[", "]").setEmptyValue(Nbt.getString(entry, "Name"));
        for (String key : Nbt.keys(properties)) {
            out.add(key + "=" + Nbt.getString(properties, key));
        }
        return out.toString();
    }
}
