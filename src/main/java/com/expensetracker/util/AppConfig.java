package com.expensetracker.util;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

/**
 * Read-only view over db.properties. We already parse the same file inside
 * DBConnection for the JDBC settings; this class exposes the *other* keys
 * (notably the optional ai.* block) without duplicating the loading code path.
 *
 * Keys are cached at class-load time \u2014 properties don't change at runtime.
 */
public final class AppConfig {

    private static final String CONFIG_FILE = "db.properties";
    private static final Properties PROPS = load();

    private AppConfig() { }

    public static String get(String key) {
        return PROPS.getProperty(key);
    }

    public static String get(String key, String defaultValue) {
        String v = PROPS.getProperty(key);
        return (v == null || v.isBlank()) ? defaultValue : v.trim();
    }

    private static Properties load() {
        Properties p = new Properties();
        try (InputStream in = AppConfig.class
                .getClassLoader()
                .getResourceAsStream(CONFIG_FILE)) {
            if (in != null) p.load(in);
        } catch (IOException e) {
            // Same defensive stance as DBConnection: surface the failure but
            // do not crash unrelated subsystems if the file is malformed.
            throw new RuntimeException("Failed to load " + CONFIG_FILE, e);
        }
        return p;
    }
}
