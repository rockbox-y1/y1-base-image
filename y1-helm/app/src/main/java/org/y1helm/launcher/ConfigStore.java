package org.y1helm.launcher;

import android.content.Context;

import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/** Reads and writes the launcher config file */
public class ConfigStore {

    public static final String DEFAULT_SELF = "self";

    public static final String DEFAULT_NONE = "none";

    /** Marks a config entry that the file does not hold yet */
    public static final int UNSET = Integer.MIN_VALUE;

    public static final int HAPTIC_BASE_DEFAULT = 10;
    private static final String HAPTIC_BASE = "haptic.base";

    private static final String SCROBBLE_SCHEDULE = "scrobble.schedule";
    private static final String SCROBBLE_LAST_UPLOADED = "scrobble.last_uploaded";
    private static final String SCROBBLE_EXCLUDES = "scrobble.excludes";
    private static final String SCROBBLE_MIN_PLAY_SECONDS = "scrobble.min_play_seconds";

    private static final String THEME = "theme";
    private static final String LAST_BOOT_ID = "last_boot_id";

    public static final int THEME_DARK = 0;
    public static final int THEME_LIGHT = 1;

    /** Sdcard-only config location (survives usrdata wipes). Accessed via root shell. */
    private static final String SDCARD_FILE = "/sdcard/.y1helm/config.properties";

    private final Properties properties = new Properties();
    private boolean loaded;

    public ConfigStore(Context context) {
        load();
    }

    public boolean isLoaded() {
        return loaded;
    }

    public static boolean sdcardConfigReadable() {
        String result = RootShell.exec("test -r \"" + SDCARD_FILE + "\" && echo yes || echo no");
        return result != null && result.trim().equals("yes");
    }

    public void reload() {
        properties.clear();
        load();
    }

    private void load() {
        try {
            String content = RootShell.exec("cat \"" + SDCARD_FILE + "\"");
            if (content != null && !content.trim().isEmpty()) {
                properties.load(new java.io.StringReader(content));
                loaded = true;
            }
        } catch (Exception e) {
            // First start or sdcard not mounted yet. Defaults apply
        }
    }

    private void save() {
        try {
            java.io.StringWriter writer = new java.io.StringWriter();
            properties.store(writer, "Y1 Helm Launcher config");
            RootShell.runWithInput(
                    "mkdir -p /sdcard/.y1helm && cat > \"" + SDCARD_FILE + "\"",
                    writer.toString());
        } catch (Exception e) {
            // Ignore write errors
        }
    }

    public String getDefaultApp() {
        return properties.getProperty("default_app", DEFAULT_NONE);
    }

    public String getEffectiveDefaultApp(Context context) {
        String value = getDefaultApp();
        if (value != null && !DEFAULT_NONE.equals(value)) {
            return value;
        }
        android.content.pm.PackageManager pm = context.getPackageManager();
        try {
            pm.getPackageInfo("org.rockbox", 0);
            return "org.rockbox";
        } catch (Exception notInstalled) {
            return "com.innioasis.y1";
        }
    }

    public void setDefaultApp(String value) {
        properties.setProperty("default_app", value);
        save();
    }

    public int getScreenTimeout() {
        String raw = properties.getProperty("screen_timeout");
        if (raw == null) {
            return UNSET;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            return UNSET;
        }
    }

    public void setScreenTimeout(int seconds) {
        properties.setProperty("screen_timeout", String.valueOf(seconds));
        save();
    }

    public int getHapticBase() {
        String raw = properties.getProperty(HAPTIC_BASE);
        if (raw == null) {
            return HAPTIC_BASE_DEFAULT;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            return HAPTIC_BASE_DEFAULT;
        }
    }

    public void setHapticBase(int milliseconds) {
        properties.setProperty(HAPTIC_BASE, String.valueOf(milliseconds));
        save();
    }

    public int getScrobbleSchedule() {
        String raw = properties.getProperty(SCROBBLE_SCHEDULE);
        if (raw == null) {
            return 0;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    public void setScrobbleSchedule(int seconds) {
        properties.setProperty(SCROBBLE_SCHEDULE, String.valueOf(seconds));
        save();
    }

    /** Minimum play time in seconds for a log entry to count */
    public int getScrobbleMinPlaySeconds() {
        String raw = properties.getProperty(SCROBBLE_MIN_PLAY_SECONDS);
        if (raw == null) {
            return 0;
        }
        try {
            int value = Integer.parseInt(raw.trim());
            return value < 0 ? -1 : value;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    public void setScrobbleMinPlaySeconds(int seconds) {
        properties.setProperty(SCROBBLE_MIN_PLAY_SECONDS, String.valueOf(Math.max(-1, seconds)));
        save();
    }

    public long getScrobbleLastUploaded() {
        String raw = properties.getProperty(SCROBBLE_LAST_UPLOADED);
        if (raw == null) {
            return 0L;
        }
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    public void setScrobbleLastUploaded(long timestamp) {
        properties.setProperty(SCROBBLE_LAST_UPLOADED, String.valueOf(timestamp));
        save();
    }

    public List<String> getScrobbleExcludes() {
        List<String> out = new ArrayList<String>();
        String raw = properties.getProperty(SCROBBLE_EXCLUDES);
        if (raw != null) {
            for (String part : raw.split("\n")) {
                String path = part.trim();
                if (!path.isEmpty()) {
                    out.add(path);
                }
            }
        }
        return out;
    }

    public void setScrobbleExcludes(List<String> paths) {
        java.util.LinkedHashSet<String> unique = new java.util.LinkedHashSet<String>();
        for (String path : paths) {
            if (path == null) {
                continue;
            }
            String normalized = path.trim();
            while (normalized.length() > 1 && normalized.endsWith("/")) {
                normalized = normalized.substring(0, normalized.length() - 1);
            }
            if (!normalized.isEmpty()) {
                unique.add(normalized);
            }
        }
        StringBuilder joined = new StringBuilder();
        for (String normalized : unique) {
            joined.append(normalized).append('\n');
        }
        properties.setProperty(SCROBBLE_EXCLUDES, joined.toString());
        save();
    }

    public int getTheme() {
        String raw = properties.getProperty(THEME);
        if (raw == null) {
            return THEME_DARK;
        }
        try {
            int value = Integer.parseInt(raw.trim());
            return value == THEME_LIGHT ? THEME_LIGHT : THEME_DARK;
        } catch (NumberFormatException e) {
            return THEME_DARK;
        }
    }

    public void setTheme(int theme) {
        properties.setProperty(THEME, String.valueOf(theme));
        save();
    }

    public String getLastBootId() {
        return properties.getProperty(LAST_BOOT_ID, "");
    }

    public void setLastBootId(String bootId) {
        properties.setProperty(LAST_BOOT_ID, bootId == null ? "" : bootId);
        save();
    }

    public static String currentBootId(android.content.Context context) {
        String id = readFirstLine("/proc/sys/kernel/random/boot_id");
        if (id == null || id.isEmpty()) {
            id = RootShell.exec("cat /proc/sys/kernel/random/boot_id");
        }
        return id == null ? "" : id.trim();
    }

    private static String readFirstLine(String path) {
        java.io.BufferedReader reader = null;
        try {
            reader = new java.io.BufferedReader(new java.io.FileReader(path));
            return reader.readLine();
        } catch (Exception e) {
            return null;
        } finally {
            if (reader != null) {
                try {
                    reader.close();
                } catch (Exception ignored) {
                }
            }
        }
    }
}
