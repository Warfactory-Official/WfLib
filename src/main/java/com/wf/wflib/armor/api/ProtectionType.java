package com.wf.wflib.armor.api;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;
import com.wf.wflib.platform.ids.Ids;

/**
 * The protection axis: what material answers a hit. NOT the wound axis (what injury a hit makes, a separate
 * set): wound axis projects many-to-one into this one.
 *
 * <p>Piercing/slashing merge here: knife and bayonet both defeated by the same weave despite different
 * wounds. A damage with no protection type stays unclassified.
 *
 * <p>Registry: the eight built-ins, then every {@link #FILE} at the root of a mod file ({@code {"<ns>:<path>":
 * {"wear": "impact"|"exposure"|"both", "parent": "<id>"?}}}), read on first use (pack parsing runs at mod
 * construction, before dependents' constructors). A piece without a row for a type answers with its {@link #parent}'s.
 * Classified by damage-type tag {@code <ns>:protection/<path>}, children before parents.
 */
public final class ProtectionType {
    public static final String FILE = "wflib_protection_types.json";

    private static final List<ProtectionType> ALL = new ArrayList<>();
    private static final Map<ResourceLocation, ProtectionType> BY_ID = new LinkedHashMap<>();
    /** Mod-file roots holding {@link #FILE}; null outside a mod loader (unit tests). */
    @Nullable
    private static volatile Supplier<List<Path>> sources;
    private static volatile boolean loaded;

    /** Bullets; the type that most wants a {@code dt} threshold. */
    public static final ProtectionType KINETIC = builtIn("kinetic", WearPath.IMPACT);
    /** Knives, bayonets, spikes, claws. Defeats soft ballistic armour; wants mail or a weave. */
    public static final ProtectionType SHARP = builtIn("sharp", WearPath.IMPACT);
    /** Blunt force/crush incl. backface deformation behind a plate. Padding, never a plate. */
    public static final ProtectionType IMPACT = builtIn("impact", WearPath.IMPACT);
    /** Overpressure + fragmentation: area not point, so coverage beats thickness. */
    public static final ProtectionType BLAST = builtIn("blast", WearPath.IMPACT);
    /** Discrete zap; insulation. No exposure form in this stack: arrives only as a hit. */
    public static final ProtectionType ELECTRIC = builtIn("electric", WearPath.IMPACT);
    /** Fire, laser. Only built-in using both wear paths. */
    public static final ProtectionType THERMAL = builtIn("thermal", WearPath.BOTH);
    /** Gas, corrosives. Near-binary: a seal holds or it does not. */
    public static final ProtectionType CHEMICAL = builtIn("chemical", WearPath.EXPOSURE);
    /** Shielding mass; DR = dose pass-through for {@code hazard.HazardProtection#radiationMod}. */
    public static final ProtectionType RADIATION = builtIn("radiation", WearPath.EXPOSURE);

    private final ResourceLocation id;
    private final WearPath wearPath;
    @Nullable
    private final ProtectionType parent;
    private final int index;

    private ProtectionType(ResourceLocation id, WearPath wearPath, @Nullable ProtectionType parent, int index) {
        this.id = id;
        this.wearPath = wearPath;
        this.parent = parent;
        this.index = index;
    }

    private static ProtectionType builtIn(String path, WearPath wear) {
        ProtectionType t = new ProtectionType(Ids.of("wflib", path), wear, null, ALL.size());
        ALL.add(t);
        BY_ID.put(t.id, t);
        return t;
    }

    /** Mod loader seam: roots of every mod file. */
    public static void sources(Supplier<List<Path>> roots) {
        sources = roots;
    }

    /** Every type, built-ins first; index order. */
    public static List<ProtectionType> all() {
        load();
        return Collections.unmodifiableList(ALL);
    }

    public static int count() {
        load();
        return ALL.size();
    }

    @Nullable
    public static ProtectionType byId(ResourceLocation id) {
        load();
        return BY_ID.get(id);
    }

    /** Bare name => {@code wflib:} built-in. */
    @Nullable
    public static ProtectionType byName(String name) {
        ResourceLocation id = Ids.tryParse(name.contains(":") ? name : "wflib:" + name);
        return id == null ? null : byId(id);
    }

    private static void load() {
        if (loaded) {
            return;
        }
        synchronized (ALL) {
            if (loaded) {
                return;
            }
            Supplier<List<Path>> roots = sources;
            Map<ResourceLocation, JsonObject> declared = new LinkedHashMap<>();
            if (roots != null) {
                for (Path root : roots.get()) {
                    Path file = root.resolve(FILE);
                    if (!Files.isRegularFile(file)) {
                        continue;
                    }
                    try (Reader in = Files.newBufferedReader(file)) {
                        for (Map.Entry<String, JsonElement> e : JsonParser.parseReader(in).getAsJsonObject().entrySet()) {
                            ResourceLocation id = Ids.parse(e.getKey());
                            if (BY_ID.containsKey(id) || declared.put(id, e.getValue().getAsJsonObject()) != null) {
                                throw new IllegalStateException(file + ": protection type " + id + " declared twice");
                            }
                        }
                    } catch (IOException ex) {
                        throw new UncheckedIOException(ex);
                    }
                }
            }
            while (!declared.isEmpty()) {
                int before = declared.size();
                declared.entrySet().removeIf(e -> {
                    JsonObject o = e.getValue();
                    ProtectionType parent = null;
                    if (o.has("parent")) {
                        parent = BY_ID.get(Ids.parse(o.get("parent").getAsString()));
                        if (parent == null) {
                            return false;
                        }
                    }
                    WearPath wear = WearPath.valueOf(o.get("wear").getAsString().toUpperCase(Locale.ROOT));
                    ProtectionType t = new ProtectionType(e.getKey(), wear, parent, ALL.size());
                    ALL.add(t);
                    BY_ID.put(t.id, t);
                    return true;
                });
                if (declared.size() == before) {
                    throw new IllegalStateException("protection types with unknown or cyclic parents: " + declared.keySet());
                }
            }
            loaded = true;
        }
    }

    public ResourceLocation id() {
        return id;
    }

    /** Built-in: path; else the full id. Tooltips, lab tables, JSON keys. */
    public String key() {
        return id.getNamespace().equals("wflib") ? id.getPath() : id.toString();
    }

    @Nullable
    public ProtectionType parent() {
        return parent;
    }

    /** Dense index ({@link #all()} order) for array-backed tables. */
    public int index() {
        return index;
    }

    /** Ancestor depth: classification checks deeper types first. */
    public int depth() {
        return parent == null ? 0 : parent.depth() + 1;
    }

    /** Bullets, blades and their subtypes. */
    public boolean punctures() {
        return this == KINETIC || this == SHARP || parent != null && parent.punctures();
    }

    public WearPath wearPath() {
        return wearPath;
    }

    public boolean takesImpact() {
        return wearPath != WearPath.EXPOSURE;
    }

    public boolean takesExposure() {
        return wearPath != WearPath.IMPACT;
    }

    @Override
    public String toString() {
        return key();
    }

    /**
     * Property of how damage arrives, not of the type: a flamethrower's hit is impact, standing in
     * the fire after is exposure, both resolve as {@link #THERMAL}.
     */
    public enum WearPath {
        IMPACT,
        EXPOSURE,
        BOTH
    }
}
