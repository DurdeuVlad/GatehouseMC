package com.gatehousemc;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

/** Version stamped into the jar by the build. */
public final class BuildInfo {
    public static final String VERSION = readVersion();

    private BuildInfo() {}

    private static String readVersion() {
        Properties properties = new Properties();
        try (InputStream stream = BuildInfo.class.getResourceAsStream("/gatehousemc/build.properties")) {
            if (stream != null) properties.load(stream);
        } catch (IOException ignored) {
            // Diagnostics only; an unknown version must not stop the mod.
        }
        return properties.getProperty("version", "unknown");
    }
}
