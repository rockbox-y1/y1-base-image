package org.y1helm.launcher;

import android.content.Context;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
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

    private static final String THEME = "theme";
    private static final String LAST_BOOT_ID = "last_boot_id";

    public static final int THEME_DARK = 0;
    public static final int THEME_LIGHT = 1;

    private final File file;
    private final Properties properties = new Properties();

    public ConfigStore(Context context) {
        file = new File(context.getFilesDir(), "config.properties");
        load();
    }

    private void load() {
        InputStream in = null;
        try {
            in = new FileInputStream(file);
            properties.load(in);
        } catch (Exception e) {
            // First start: no file yet. Defaults apply
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (Exception ignored) {
                }
            }
        }
    }

    private void save() {
        OutputStream out = null;
        try {
            out = new FileOutputStream(file);
            properties.store(out, "Y1 Helm Launcher config");
        } catch (Exception e) {
            // Ignore write errors
        } finally {
            if (out != null) {
                try {
                    out.close();
                } catch (Exception ignored) {
                }
            }
        }
        saveToSdcard();
    }

    private void saveToSdcard() {
        try {
            java.io.StringWriter writer = new java.io.StringWriter();
            properties.store(writer, "Y1 Helm Launcher config");
            RootShell.runWithInput(
                    "mkdir -p /sdcard/.y1helm && cat > /sdcard/.y1helm/config.properties",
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
        StringBuilder joined = new StringBuilder();
        for (String path : paths) {
            joined.append(path).append('\n');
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
