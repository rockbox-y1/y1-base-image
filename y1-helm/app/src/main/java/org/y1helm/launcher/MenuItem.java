package org.y1helm.launcher;

public class MenuItem {

    public static final int TYPE_LAUNCH = 1;
    public static final int TYPE_OPEN = 2;
    public static final int TYPE_ANDROID_SETTINGS = 3;
    public static final int TYPE_PICK_DEFAULT = 4;
    public static final int TYPE_SET_TIMEOUT = 5;
    public static final int TYPE_STUB = 6;
    public static final int TYPE_BLUETOOTH = 7;
    public static final int TYPE_SET_HAPTIC_LENGTH = 8;
    public static final int TYPE_SPEAKER = 10;
    public static final int TYPE_SPEAKER_SWITCH = 11;
    public static final int TYPE_CANCEL = 13;
    public static final int TYPE_UPDATE = 14;
    public static final int TYPE_MESSAGE = 16;
    public static final int TYPE_INSTALL_APK = 17;
    public static final int TYPE_SET_TIMEZONE = 23;
    public static final int TYPE_EDITOR = 24;
    public static final int TYPE_APP_KILL = 25;
    public static final int TYPE_APP_REMOVE = 26;
    public static final int TYPE_TEXT = 27;

    public static final int TYPE_VERSION = 35;
    public static final int TYPE_WIFI_TOGGLE = 39;

    public static final int TYPE_SCROBBLE_UPLOAD = 40;
    public static final int TYPE_SET_SCROBBLE_SCHEDULE = 41;
    public static final int TYPE_SCROBBLE_DIR = 42;
    public static final int TYPE_SCROBBLE_DIR_UP = 43;
    public static final int TYPE_SCROBBLE_TOGGLE_EXCLUDE = 45;
    public static final int TYPE_SCROBBLE_CLEAR_EXCLUDES = 46;
    public static final int TYPE_SET_SCROBBLE_MIN_PLAY = 47;

    public static final int TYPE_SET_THEME = 44;

    public static final int MARKER_NONE = 0;
    public static final int MARKER_CHECK = 1;
    public static final int MARKER_ARROW = 2;

    public final int type;
    public final String payload;
    public String label;
    public String value;
    public int iconRes;
    public int marker = MARKER_NONE;
    /** Render the label bold even when the row is not selected */
    public boolean bold = false;

    public MenuItem(int type, String payload, String label) {
        this(type, payload, label, 0);
    }

    public MenuItem(int type, String payload, String label, int iconRes) {
        this.type = type;
        this.payload = payload;
        this.label = label;
        this.iconRes = iconRes;
    }
}
