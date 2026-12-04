package com.wf.wflib.core.api;

import net.neoforged.fml.ModList;
import net.neoforged.neoforgespi.language.IModInfo;
import net.neoforged.neoforgespi.locating.IModFile;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Systems of a nested mod whose packages the classes of mods depending on it mention: constant-pool scan. */
final class EmbeddedUse {
    private EmbeddedUse() {}

    static Set<String> systems(String modId, List<? extends WFSystem> systems) {
        Map<String, String> markers = new HashMap<>();
        for (WFSystem s : systems) {
            for (String marker : s.embeddedMarkers()) {
                markers.put(marker, s.id());
            }
        }
        Set<IModFile> files = new HashSet<>();
        for (IModInfo mod : ModList.get().getMods()) {
            if (!mod.getModId().equals(modId) && mod.getDependencies().stream().anyMatch(d -> d.getModId().equals(modId))) {
                files.add(mod.getOwningFile().getFile());
            }
        }
        Set<String> out = new TreeSet<>();
        for (IModFile file : files) {
            try (Stream<Path> walk = Files.walk(file.getSecureJar().getRootPath())) {
                for (Path p : (Iterable<Path>) walk.filter(q -> q.toString().endsWith(".class"))::iterator) {
                    scan(Files.readAllBytes(p), markers, out);
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return out;
    }

    private static final Pattern CLASS_NAME = Pattern.compile("com/wf/wflib/[A-Za-z0-9_/$]+");

    private static String owner(String name, Map<String, String> markers) {
        String best = null;
        int length = -1;
        for (Map.Entry<String, String> e : markers.entrySet()) {
            String m = e.getKey();
            boolean hit = m.endsWith("/") ? name.startsWith(m) : name.equals(m) || name.startsWith(m + "$");
            if (hit && m.length() > length) {
                best = e.getValue();
                length = m.length();
            }
        }
        return best;
    }

    private static void scan(byte[] classFile, Map<String, String> markers, Set<String> out) throws IOException {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(classFile));
        in.skipBytes(8);
        int count = in.readUnsignedShort();
        for (int i = 1; i < count; i++) {
            int tag = in.readUnsignedByte();
            switch (tag) {
                case 1 -> {
                    String utf = in.readUTF();
                    for (Matcher m = CLASS_NAME.matcher(utf); m.find(); ) {
                        String id = owner(m.group(), markers);
                        if (id != null) {
                            out.add(id);
                        }
                    }
                }
                case 3, 4, 9, 10, 11, 12, 17, 18 -> in.skipBytes(4);
                case 5, 6 -> {
                    in.skipBytes(8);
                    i++;
                }
                case 7, 8, 16, 19, 20 -> in.skipBytes(2);
                case 15 -> in.skipBytes(3);
                default -> throw new IOException("constant pool tag " + tag);
            }
        }
    }
}
