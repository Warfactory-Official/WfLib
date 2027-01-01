package com.wf.wflib.orbital;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import com.wf.wflib.orbital.api.OrbitElements;
import com.wf.wflib.orbital.api.SatId;
import com.wf.wflib.orbital.api.SatSpec;
import com.wf.wflib.orbital.api.Satellite;
import com.wf.wflib.orbital.api.TrackedObject;
import com.wf.wflib.platform.nbt.Nbt;
import com.wf.wflib.sim.api.SimTier;
import com.wf.wflib.sim.api.SimWorld;

public final class OrbitalData extends SavedData {

    public static final String NAME = "wflib_orbital";
    private static final String NEXT_ID = "NextId";

    private final Map<Long, Map<Long, TrackedObject>> catalogues = new LinkedHashMap<>();
    /** Satellite records: the level's sim tier; detached for a {@code new} registry. */
    private SimTier<Satellite> birds = new SimTier<>(SimSatellites.KIND, null);

    public static OrbitalData get(ServerLevel level) {
        OrbitalData data = level.getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(OrbitalData::new, (tag, registries) -> load(tag)), NAME);
        data.birds = SimWorld.get(level).tier(SimSatellites.KIND);
        return data;
    }

    public Satellite add(SatSpec spec, OrbitElements elements) {
        long id = Nbt.getLong(birds.meta(), NEXT_ID) + 1L;
        birds.meta().putLong(NEXT_ID, id);
        Satellite sat = new Satellite(id, spec, elements);
        birds.add(sat);
        return sat;
    }

    @Nullable
    public Satellite byId(SatId id) {
        for (Satellite sat : birds.view()) {
            if (sat.rawId() == id.value()) {
                return sat;
            }
        }
        return null;
    }

    @Nullable
    public Satellite byCallsign(String callsign) {
        String want = callsign.toLowerCase(Locale.ROOT);
        for (Satellite sat : birds.view()) {
            if (sat.callsign().toLowerCase(Locale.ROOT).equals(want)) {
                return sat;
            }
        }
        return null;
    }

    public Collection<Satellite> all() {
        return Collections.unmodifiableCollection(birds.view());
    }

    public List<Satellite> onNet(long netId) {
        List<Satellite> out = new ArrayList<>();
        for (Satellite sat : birds.view()) {
            if (sat.netId() == netId) {
                out.add(sat);
            }
        }
        return out;
    }

    public boolean isEmpty() {
        return birds.view().isEmpty();
    }

    public int size() {
        return birds.view().size();
    }

    public boolean remove(SatId id) {
        Satellite sat = byId(id);
        return sat != null && birds.remove(sat);
    }

    /** Catalogues and records. */
    @Override
    public void setDirty(boolean dirty) {
        super.setDirty(dirty);
        if (dirty) {
            birds.setDirty();
        }
    }

    public void observe(long observerNet, Satellite target, long gameTime) {
        Map<Long, TrackedObject> book = catalogues.computeIfAbsent(observerNet, k -> new LinkedHashMap<>());
        long designator = designator(target);
        TrackedObject held = book.remove(designator);
        int seen = held == null ? 1 : held.observations() + 1;
        book.put(designator, new TrackedObject(designator, target.elements(), gameTime, seen,
                target.emitting(), target.parked(), target.parkX(), target.parkZ()));
        Iterator<Map.Entry<Long, TrackedObject>> it = book.entrySet().iterator();
        while (book.size() > OrbitalConfig.CATALOGUE_CAPACITY && it.hasNext()) {
            it.next();
            it.remove();
        }
        setDirty();
    }

    public List<TrackedObject> catalogue(long netId) {
        Map<Long, TrackedObject> book = catalogues.get(netId);
        return book == null ? List.of() : new ArrayList<>(book.values());
    }

    /** The catalogue number others know a satellite by. */
    public static long designator(Satellite target) {
        long mixed = target.rawId() * 0x9E3779B97F4A7C15L;
        return (mixed >>> 24) & 0xFFFFFFL;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag books = new ListTag();
        for (Map.Entry<Long, Map<Long, TrackedObject>> entry : catalogues.entrySet()) {
            if (entry.getValue().isEmpty()) {
                continue;
            }
            CompoundTag book = new CompoundTag();
            book.putLong("Net", entry.getKey());
            ListTag objects = new ListTag();
            for (TrackedObject object : entry.getValue().values()) {
                objects.add(object.save());
            }
            book.put("Objects", objects);
            books.add(book);
        }
        tag.put("Catalogues", books);
        return tag;
    }

    private static OrbitalData load(CompoundTag tag) {
        OrbitalData registry = new OrbitalData();
        ListTag books = Nbt.getList(tag, "Catalogues", Tag.TAG_COMPOUND);
        for (int i = 0; i < books.size(); i++) {
            CompoundTag book = Nbt.getCompound(books, i);
            Map<Long, TrackedObject> objects = new LinkedHashMap<>();
            ListTag entries = Nbt.getList(book, "Objects", Tag.TAG_COMPOUND);
            for (int j = 0; j < entries.size(); j++) {
                TrackedObject object = TrackedObject.load(Nbt.getCompound(entries, j));
                objects.put(object.designator(), object);
            }
            registry.catalogues.put(Nbt.getLong(book, "Net"), objects);
        }
        return registry;
    }
}
