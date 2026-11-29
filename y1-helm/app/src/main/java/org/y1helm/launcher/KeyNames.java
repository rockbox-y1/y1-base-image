package org.y1helm.launcher;

import android.view.KeyEvent;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Turns a key name from the key map file into an Android key code */
public final class KeyNames {

    public static final int UNKNOWN = -1;
    public static final int NONE = -2;
    public static final int UNCHANGED = -3;

    public static final int KEY_MEDIA_PLAY = 126;
    public static final int KEY_MEDIA_PAUSE = 127;

    private static Map<String, Integer> table;

    private KeyNames() {
    }

    /** Returns a key code, or one of UNKNOWN, NONE and UNCHANGED */
    public static int resolve(String token) {
        if (token == null) {
            return UNKNOWN;
        }
        String name = token.trim().toUpperCase(Locale.US)
                .replace('-', '_').replace(' ', '_');
        if (name.length() == 0) {
            return UNKNOWN;
        }
        if (name.equals("NONE") || name.equals("NOTHING") || name.equals("BLOCK")) {
            return NONE;
        }
        if (name.equals("SAME") || name.equals("ORIGINAL") || name.equals("KEEP")) {
            return UNCHANGED;
        }
        ensureTable();
        Integer found = table.get(name);
        if (found != null) {
            return found;
        }
        try {
            return Integer.parseInt(name);
        } catch (NumberFormatException e) {
            return UNKNOWN;
        }
    }

    private static void ensureTable() {
        if (table != null) {
            return;
        }
        Map<String, Integer> built = new HashMap<String, Integer>();

        // Every KEYCODE_* field that this platform knows about
        for (Field field : KeyEvent.class.getFields()) {
            String fieldName = field.getName();
            if (!fieldName.startsWith("KEYCODE_")) {
                continue;
            }
            try {
                built.put(fieldName, field.getInt(null));
            } catch (Exception ignored) {
            }
        }

        // The short form of every collected name
        Map<String, Integer> shortForms = new HashMap<String, Integer>();
        for (Map.Entry<String, Integer> entry : built.entrySet()) {
            String shortName = entry.getKey().substring("KEYCODE_".length());
            if (!shortForms.containsKey(shortName)) {
                shortForms.put(shortName, entry.getValue());
            }
        }
        built.putAll(shortForms);

        built.put("KEYCODE_MEDIA_PLAY", KEY_MEDIA_PLAY);
        built.put("MEDIA_PLAY", KEY_MEDIA_PLAY);
        built.put("KEYCODE_MEDIA_PAUSE", KEY_MEDIA_PAUSE);
        built.put("MEDIA_PAUSE", KEY_MEDIA_PAUSE);

        put(built, "UP", KeyEvent.KEYCODE_DPAD_UP);
        put(built, "DOWN", KeyEvent.KEYCODE_DPAD_DOWN);
        put(built, "LEFT", KeyEvent.KEYCODE_DPAD_LEFT);
        put(built, "RIGHT", KeyEvent.KEYCODE_DPAD_RIGHT);
        put(built, "CENTER", KeyEvent.KEYCODE_DPAD_CENTER);
        put(built, "SELECT", KeyEvent.KEYCODE_DPAD_CENTER);
        put(built, "OK", KeyEvent.KEYCODE_DPAD_CENTER);
        put(built, "ACCEPT", KeyEvent.KEYCODE_DPAD_CENTER);
        put(built, "ENTER", KeyEvent.KEYCODE_ENTER);
        put(built, "BACK", KeyEvent.KEYCODE_BACK);
        put(built, "HOME", KeyEvent.KEYCODE_HOME);
        put(built, "MENU", KeyEvent.KEYCODE_MENU);
        put(built, "SEARCH", KeyEvent.KEYCODE_SEARCH);
        put(built, "VOLUP", KeyEvent.KEYCODE_VOLUME_UP);
        put(built, "VOLDOWN", KeyEvent.KEYCODE_VOLUME_DOWN);
        put(built, "VOLUMEUP", KeyEvent.KEYCODE_VOLUME_UP);
        put(built, "VOLUMEDOWN", KeyEvent.KEYCODE_VOLUME_DOWN);
        put(built, "PLAY", KEY_MEDIA_PLAY);
        put(built, "PAUSE", KEY_MEDIA_PAUSE);
        put(built, "PLAYPAUSE", KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
        put(built, "NEXT", KeyEvent.KEYCODE_MEDIA_NEXT);
        put(built, "PREV", KeyEvent.KEYCODE_MEDIA_PREVIOUS);
        put(built, "PREVIOUS", KeyEvent.KEYCODE_MEDIA_PREVIOUS);
        put(built, "STOP", KeyEvent.KEYCODE_MEDIA_STOP);

        table = built;
    }

    private static void put(Map<String, Integer> built, String name, int keyCode) {
        built.put(name, Integer.valueOf(keyCode));
    }
}
