package com.yapper.tntopt;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** Plain properties file so every optimization can be turned off individually when bisecting a problem. */
public final class Config {

    public static boolean quietFuse = true;
    public static boolean clearPath = true;
    /** Diagnostic: re-run the real calculation whenever the short circuit fires and compare. */
    public static boolean verifyClearPath = false;

    /** How often the fuse is still synced even in quiet mode, to bound visual drift. */
    public static int fuseResyncInterval = 20;
    /** Below this fuse value the fuse is always synced, so the detonation flash stays in step. */
    public static int fuseAlwaysSyncBelow = 10;
    /** Largest corridor, in blocks, the clear-path check will examine before giving up. */
    public static int clearPathMaxVolume = 4096;

    private Config() {
    }

    public static void load(final Path file) {
        final Properties props = new Properties();
        if (Files.isRegularFile(file)) {
            try (InputStream in = Files.newInputStream(file)) {
                props.load(in);
            } catch (IOException e) {
                TntOptimizer.LOGGER.warn("Could not read {}, using defaults", file, e);
            }
        }

        quietFuse = bool(props, "quiet_fuse", quietFuse);
        clearPath = bool(props, "clear_path", clearPath);
        verifyClearPath = bool(props, "verify_clear_path", verifyClearPath);
        fuseResyncInterval = Math.max(1, integer(props, "fuse_resync_interval", fuseResyncInterval));
        fuseAlwaysSyncBelow = Math.max(0, integer(props, "fuse_always_sync_below", fuseAlwaysSyncBelow));
        clearPathMaxVolume = Math.max(0, integer(props, "clear_path_max_volume", clearPathMaxVolume));

        save(file);
    }

    private static void save(final Path file) {
        final Properties out = new Properties();
        out.setProperty("quiet_fuse", Boolean.toString(quietFuse));
        out.setProperty("clear_path", Boolean.toString(clearPath));
        out.setProperty("verify_clear_path", Boolean.toString(verifyClearPath));
        out.setProperty("fuse_resync_interval", Integer.toString(fuseResyncInterval));
        out.setProperty("fuse_always_sync_below", Integer.toString(fuseAlwaysSyncBelow));
        out.setProperty("clear_path_max_volume", Integer.toString(clearPathMaxVolume));
        try {
            Files.createDirectories(file.getParent());
            try (OutputStream os = Files.newOutputStream(file)) {
                out.store(os, "TNT Optimizer. Set any optimization to false to turn it off.");
            }
        } catch (IOException e) {
            TntOptimizer.LOGGER.warn("Could not write {}", file, e);
        }
    }

    private static boolean bool(final Properties p, final String key, final boolean fallback) {
        final String v = p.getProperty(key);
        return v == null ? fallback : Boolean.parseBoolean(v.trim());
    }

    private static int integer(final Properties p, final String key, final int fallback) {
        final String v = p.getProperty(key);
        if (v == null) {
            return fallback;
        }
        try {
            return Integer.parseInt(v.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
