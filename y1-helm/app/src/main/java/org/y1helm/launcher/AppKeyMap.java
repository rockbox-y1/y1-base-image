package org.y1helm.launcher;

import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Reads the optional key map file /sdcard/.appkeymap */
public class AppKeyMap {

    private static final String TAG = "AppKeyMap";

    public static final String DEFAULT_SECTION = "default";

    private final File file;

    private long stamp = Long.MIN_VALUE;
    private volatile Map<String, Map<Integer, Integer>> sections =
            new HashMap<String, Map<Integer, Integer>>();

    public AppKeyMap() {
        this("/sdcard/.appkeymap");
    }

    public AppKeyMap(String path) {
        file = new File(path);
    }

    public Map<Integer, Integer> get(String packageName) {
        reloadIfChanged();
        if (packageName == null) {
            return sections.get(DEFAULT_SECTION);
        }
        Map<Integer, Integer> own = sections.get(packageName.toLowerCase(Locale.US));
        if (own != null) {
            return own;
        }
        return sections.get(DEFAULT_SECTION);
    }



    private void reloadIfChanged() {
        long modified = stampOf();
        if (modified != stamp) {
            load();
        }
    }

    private long stampOf() {
        if (file.exists()) {
            return file.lastModified();
        }
        String out = RootShell.exec("stat -c %Y \"" + file.getAbsolutePath() + "\" 2>/dev/null");
        if (out != null && !out.trim().isEmpty()) {
            try {
                return Long.parseLong(out.trim());
            } catch (NumberFormatException e) {
                return 0L;
            }
        }
        return 0L;
    }

    private synchronized void load() {
        Map<String, Map<Integer, Integer>> parsed =
                new HashMap<String, Map<Integer, Integer>>();
        String section = null;
        BufferedReader reader = null;
        try {
            InputStreamReader input;
            try {
                input = new InputStreamReader(new FileInputStream(file), "UTF-8");
            } catch (Exception direct) {
                // The app UID cannot read /sdcard directly. Root copies
                // the file into the app private dir and the copy is read
                String copy = RootShell.execOutput(
                        "cat \"" + file.getAbsolutePath() + "\" 2>/dev/null");
                if (copy == null) {
                    throw direct;
                }
                input = new InputStreamReader(
                        new java.io.ByteArrayInputStream(copy.getBytes("UTF-8")), "UTF-8");
            }
            reader = new BufferedReader(input);
            String line;
            boolean firstLine = true;
            while ((line = reader.readLine()) != null) {
                if (firstLine) {
                    firstLine = false;
                    line = stripByteOrderMark(line);
                }
                line = stripComment(line).trim();
                if (line.length() == 0) {
                    continue;
                }
                if (line.startsWith("[")) {
                    section = readSectionName(line);
                    if (section == null) {
                        Log.w(TAG, "Broken section header: " + line);
                        continue;
                    }
                    touchSection(parsed, section);
                    continue;
                }
                int equals = line.indexOf('=');
                if (equals <= 0) {
                    Log.w(TAG, "Ignored line without '=': " + line);
                    continue;
                }
                int from = KeyNames.resolve(line.substring(0, equals));
                int to = KeyNames.resolve(line.substring(equals + 1));
                if (from < 0) {
                    Log.w(TAG, "Unknown source key in line: " + line);
                    continue;
                }
                if (to == KeyNames.UNKNOWN) {
                    Log.w(TAG, "Unknown target key in line: " + line);
                    continue;
                }
                if (section == null) {
                    section = DEFAULT_SECTION;
                }
                touchSection(parsed, section).put(Integer.valueOf(from), Integer.valueOf(to));
            }
        } catch (Exception e) {
            // No file, or no permission. An empty map is the right result
            Log.i(TAG, "Key map not available: " + e);
        } finally {
            if (reader != null) {
                try {
                    reader.close();
                } catch (Exception ignored) {
                }
            }
        }
        stamp = stampOf();
        sections = parsed;
        Log.i(TAG, "Loaded " + parsed.size() + " sections from " + file);
    }

    private static Map<Integer, Integer> touchSection(Map<String, Map<Integer, Integer>> parsed,
                                                      String name) {
        Map<Integer, Integer> map = parsed.get(name);
        if (map == null) {
            map = new HashMap<Integer, Integer>();
            parsed.put(name, map);
        }
        return map;
    }

    private static String readSectionName(String line) {
        int end = line.indexOf(']');
        if (end <= 1) {
            return null;
        }
        String name = line.substring(1, end).trim().toLowerCase(Locale.US);
        if (name.length() == 0) {
            return null;
        }
        return name;
    }

    private static String stripComment(String line) {
        int cut = line.length();
        int hash = line.indexOf('#');
        int semicolon = line.indexOf(';');
        if (hash >= 0) {
            cut = Math.min(cut, hash);
        }
        if (semicolon >= 0) {
            cut = Math.min(cut, semicolon);
        }
        return line.substring(0, cut);
    }

    private static String stripByteOrderMark(String line) {
        if (line.startsWith("\uFEFF")) {
            return line.substring(1);
        }
        return line;
    }
}
