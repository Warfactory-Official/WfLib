package com.wf.wflib.geom.api;

import java.io.InputStream;
import org.jetbrains.annotations.Nullable;

/** Classpath resources of any mod: WFLib's own module first, else the mod class loader (named modules hide others'). */
public final class JarResources {

    private JarResources() {
    }

    /** @param path absolute, {@code /assets/...} */
    @Nullable
    public static InputStream open(String path) {
        InputStream in = JarResources.class.getResourceAsStream(path);
        return in != null ? in : JarResources.class.getClassLoader().getResourceAsStream(path.substring(1));
    }
}
