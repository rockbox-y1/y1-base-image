package org.y1helm.launcher.plugins;

import android.content.Context;

import org.y1helm.launcher.ConfigStore;
import org.y1helm.launcher.MenuItem;
import org.y1helm.launcher.MenuScreen;
import org.y1helm.launcher.R;
import org.y1helm.launcher.RootShell;
import org.y1helm.launcher.ScrobbleScheduler;
import org.y1helm.launcher.ScrobbleUploader;
import org.y1helm.launcher.WifiConfig;
import org.y1helm.launcher.WifiControl;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Rockbox scrobbler plugin */
public class ScrobblerPlugin implements HelmPlugin {

    public static final String MENU_SCROBBLER = "scrobbler";
    public static final String MENU_SCROBBLE_SCHEDULE = "scrobble_schedule";
    public static final String MENU_SCROBBLE_PICKER = "scrobble_picker";
    public static final String MENU_SCROBBLE_EXCLUDES = "scrobble_excludes";
    public static final String MENU_SCROBBLE_MIN_PLAY = "scrobble_min_play";

    private static final String PICKER_ROOT = "/sdcard";

    private static final int NO_ICON = 0;

    private final Context context;
    private final ConfigStore config;
    private final WifiControl wifi;

    private String pickerDir;

    private boolean uploadBusy;

    private int uploadTotal;
    private int uploadDone;

    public interface UploadCallback {
        void onProgress(int uploaded, int total);
        void onDone(int uploaded, int total);
    }

    private UploadCallback uploadCallback;

    public ScrobblerPlugin(Context context, ConfigStore config, WifiControl wifi) {
        this.context = context.getApplicationContext();
        this.config = config;
        this.wifi = wifi;
    }

    @Override
    public String id() {
        return MENU_SCROBBLER;
    }

    @Override
    public String menuLabel() {
        return context.getString(R.string.menu_scrobbler);
    }

    @Override
    public int menuIconRes() {
        return R.drawable.ic_note;
    }

    @Override
    public boolean ownsMenu(String menuId) {
        return MENU_SCROBBLER.equals(menuId)
                || MENU_SCROBBLE_SCHEDULE.equals(menuId)
                || MENU_SCROBBLE_PICKER.equals(menuId)
                || MENU_SCROBBLE_EXCLUDES.equals(menuId)
                || MENU_SCROBBLE_MIN_PLAY.equals(menuId);
    }

    @Override
    public MenuScreen buildScreen(String menuId) {
        if (MENU_SCROBBLE_SCHEDULE.equals(menuId)) {
            return buildScheduleScreen();
        }
        if (MENU_SCROBBLE_PICKER.equals(menuId)) {
            return buildPickerScreen();
        }
        if (MENU_SCROBBLE_EXCLUDES.equals(menuId)) {
            return buildExcludesScreen();
        }
        if (MENU_SCROBBLE_MIN_PLAY.equals(menuId)) {
            return buildMinPlayScreen();
        }
        List<MenuItem> inlined_buildScrobblerScreen_items_0 = new ArrayList<MenuItem>();
        inlined_buildScrobblerScreen_items_0.add(new MenuItem(MenuItem.TYPE_SCROBBLE_UPLOAD, null,
        context.getString(R.string.menu_scrobble_upload), R.drawable.ic_update));
        inlined_buildScrobblerScreen_items_0.add(new MenuItem(MenuItem.TYPE_OPEN, MENU_SCROBBLE_SCHEDULE,
        context.getString(R.string.menu_scrobble_schedule), R.drawable.ic_clock));
        inlined_buildScrobblerScreen_items_0.add(new MenuItem(MenuItem.TYPE_OPEN, MENU_SCROBBLE_MIN_PLAY,
        context.getString(R.string.menu_scrobble_min_play), R.drawable.ic_stopwatch));
        inlined_buildScrobblerScreen_items_0.add(new MenuItem(MenuItem.TYPE_OPEN, MENU_SCROBBLE_PICKER,
        context.getString(R.string.menu_scrobble_excludes), R.drawable.ic_apps));
        inlined_buildScrobblerScreen_items_0.add(new MenuItem(MenuItem.TYPE_OPEN, MENU_SCROBBLE_EXCLUDES,
        context.getString(R.string.menu_scrobble_excluded_paths), R.drawable.ic_trash));
        MenuScreen inlined_buildScrobblerScreen_screen_0 = new MenuScreen(context.getString(R.string.title_scrobbler),
        R.drawable.ic_note, inlined_buildScrobblerScreen_items_0);
        inlined_buildScrobblerScreen_screen_0.menuId = MENU_SCROBBLER;
        return (inlined_buildScrobblerScreen_screen_0);
    }


    private MenuScreen buildScheduleScreen() {
        String[] values = context.getResources().getStringArray(R.array.scrobble_schedule_values);
        String[] labels = context.getResources().getStringArray(R.array.scrobble_schedule_labels);
        List<MenuItem> items = new ArrayList<MenuItem>();
        for (int i = 0; i < values.length; i++) {
            items.add(new MenuItem(MenuItem.TYPE_SET_SCROBBLE_SCHEDULE,
                    values[i], labels[i], NO_ICON));
        }
        MenuScreen screen = new MenuScreen(context.getString(R.string.title_scrobble_schedule),
                R.drawable.ic_clock, items);
        screen.menuId = MENU_SCROBBLE_SCHEDULE;
        screen.iconSlotReserved = false;
        screen.selected = indexOfPayload(screen.items,
                String.valueOf(config.getScrobbleSchedule()));
        return screen;
    }

    private MenuScreen buildMinPlayScreen() {
        String[] values = context.getResources().getStringArray(R.array.scrobble_min_play_values);
        String[] labels = context.getResources().getStringArray(R.array.scrobble_min_play_labels);
        List<MenuItem> items = new ArrayList<MenuItem>();
        for (int i = 0; i < values.length; i++) {
            items.add(new MenuItem(MenuItem.TYPE_SET_SCROBBLE_MIN_PLAY,
                    values[i], labels[i], NO_ICON));
        }
        MenuScreen screen = new MenuScreen(context.getString(R.string.title_scrobble_min_play),
                R.drawable.ic_stopwatch, items);
        screen.menuId = MENU_SCROBBLE_MIN_PLAY;
        screen.iconSlotReserved = false;
        screen.selected = indexOfPayload(screen.items,
                String.valueOf(config.getScrobbleMinPlaySeconds()));
        return screen;
    }

    private MenuScreen buildPickerScreen() {
        String dir = pickerDir == null ? PICKER_ROOT : pickerDir;
        List<MenuItem> items = new ArrayList<MenuItem>();
        MenuItem dirRow = new MenuItem(MenuItem.TYPE_TEXT, "dir", "> " + dir, NO_ICON);
        dirRow.bold = true;
        items.add(dirRow);
        if (!PICKER_ROOT.equals(dir) && !"/".equals(dir)) {
            int cut = dir.lastIndexOf('/');
            String parent = cut <= 0 ? "/" : dir.substring(0, cut);
            MenuItem upRow = new MenuItem(MenuItem.TYPE_SCROBBLE_DIR_UP, parent,
                    context.getString(R.string.scrobble_dir_up), NO_ICON);
            upRow.bold = true;
            items.add(upRow);
            // One visible row toggles the exclusion of the folder being browsed
            MenuItem toggleRow = new MenuItem(MenuItem.TYPE_SCROBBLE_TOGGLE_EXCLUDE, dir,
                    context.getString(R.string.scrobble_exclude_this), NO_ICON);
            toggleRow.bold = true;
            items.add(toggleRow);
        }
        List<String> children = listSubdirs(dir);
        for (String child : children) {
            String name = child.substring(child.lastIndexOf('/') + 1);
            items.add(new MenuItem(MenuItem.TYPE_SCROBBLE_DIR, child, name,
                    R.drawable.ic_apps));
        }
        if (children.isEmpty()) {
            items.add(new MenuItem(MenuItem.TYPE_TEXT, null,
                    context.getString(R.string.scrobble_dir_empty), NO_ICON));
        }
        MenuScreen screen = new MenuScreen(context.getString(R.string.title_scrobble_picker),
                R.drawable.ic_apps, items);
        screen.menuId = MENU_SCROBBLE_PICKER;
        screen.iconSlotReserved = false;
        // the current-folder row is a header
        screen.minSelectable = 1;
        screen.selected = items.size() > 1 ? 1 : 0;
        return screen;
    }

    /** List of all excluded folders  */
    private MenuScreen buildExcludesScreen() {
        List<String> excluded = config.getScrobbleExcludes();
        List<MenuItem> items = new ArrayList<MenuItem>();
        if (excluded.isEmpty()) {
            items.add(new MenuItem(MenuItem.TYPE_TEXT, null,
                    context.getString(R.string.scrobble_excluded_empty), NO_ICON));
        } else {
            items.add(new MenuItem(MenuItem.TYPE_TEXT, "hint",
                    context.getString(R.string.scrobble_excluded_hint), NO_ICON));
            for (String path : excluded) {
                items.add(new MenuItem(MenuItem.TYPE_SCROBBLE_TOGGLE_EXCLUDE, path, path, NO_ICON));
            }
            items.add(new MenuItem(MenuItem.TYPE_SCROBBLE_CLEAR_EXCLUDES, null,
                    context.getString(R.string.scrobble_exclude_clear), NO_ICON));
        }
        MenuScreen screen = new MenuScreen(context.getString(R.string.title_scrobble_excluded),
                R.drawable.ic_trash, items);
        screen.menuId = MENU_SCROBBLE_EXCLUDES;
        screen.iconSlotReserved = false;
        return screen;
    }

    @Override
    public void decorate(MenuScreen screen) {
        List<String> excluded = config.getScrobbleExcludes();
        for (MenuItem item : screen.items) {
            item.value = null;
            item.marker = MenuItem.MARKER_NONE;
            if (item.type == MenuItem.TYPE_OPEN && MENU_SCROBBLE_SCHEDULE.equals(item.payload)) {
                item.value = formatScrobbleSchedule(config.getScrobbleSchedule());
                item.marker = MenuItem.MARKER_ARROW;
            } else if (item.type == MenuItem.TYPE_OPEN && MENU_SCROBBLE_MIN_PLAY.equals(item.payload)) {
                item.value = formatScrobbleMinPlay(config.getScrobbleMinPlaySeconds());
                item.marker = MenuItem.MARKER_ARROW;
            } else if (item.type == MenuItem.TYPE_OPEN && MENU_SCROBBLE_EXCLUDES.equals(item.payload)) {
                item.value = "(" + excluded.size() + ")";
                item.marker = MenuItem.MARKER_ARROW;
            } else if (item.type == MenuItem.TYPE_SCROBBLE_UPLOAD) {
                if (uploadBusy) {
                    item.value = (uploadDone + " / " + uploadTotal);
                }
            } else if (item.type == MenuItem.TYPE_SCROBBLE_DIR) {
                if (excluded.contains(item.payload)) {
                    item.marker = MenuItem.MARKER_CHECK;
                }
            } else if (item.type == MenuItem.TYPE_SCROBBLE_TOGGLE_EXCLUDE) {
                if (excluded.contains(item.payload)) {
                    item.marker = MenuItem.MARKER_CHECK;
                    // In the browser the row acts on the browsed folder itself
                    if (MENU_SCROBBLE_PICKER.equals(screen.menuId)) {
                        item.label = context.getString(R.string.scrobble_include_this);
                    }
                } else if (MENU_SCROBBLE_PICKER.equals(screen.menuId)) {
                    item.label = context.getString(R.string.scrobble_exclude_this);
                }
            } else if (item.type == MenuItem.TYPE_SET_SCROBBLE_SCHEDULE) {
                if (item.payload.equals(String.valueOf(config.getScrobbleSchedule()))) {
                    item.marker = MenuItem.MARKER_CHECK;
                }
            } else if (item.type == MenuItem.TYPE_SET_SCROBBLE_MIN_PLAY) {
                if (item.payload.equals(String.valueOf(config.getScrobbleMinPlaySeconds()))) {
                    item.marker = MenuItem.MARKER_CHECK;
                }
            }
        }
    }

    @Override
    public boolean activate(MenuItem item) {
        if (item == null) {
            return false;
        }
        switch (item.type) {
            case MenuItem.TYPE_SCROBBLE_UPLOAD:
                startScrobbleUpload();
                return true;
            case MenuItem.TYPE_SET_SCROBBLE_SCHEDULE:
                int interval = Integer.parseInt(item.payload);
                config.setScrobbleSchedule(interval);
                ScrobbleScheduler.arm(context);
                return true;
            case MenuItem.TYPE_SET_SCROBBLE_MIN_PLAY:
                config.setScrobbleMinPlaySeconds(Integer.parseInt(item.payload));
                return true;
            case MenuItem.TYPE_SCROBBLE_DIR:
            case MenuItem.TYPE_SCROBBLE_DIR_UP:
                pickerDir = item.payload;
                return true;
            case MenuItem.TYPE_SCROBBLE_TOGGLE_EXCLUDE:
                toggleExclude(item.payload);
                return true;
            case MenuItem.TYPE_SCROBBLE_CLEAR_EXCLUDES:
                config.setScrobbleExcludes(new ArrayList<String>());
                return true;
            default:
                return false;
        }
    }

    /** Add the path to the exclusion list, or remove it when it is already there */
    private void toggleExclude(String path) {
        if (path == null || path.isEmpty()) {
            return;
        }
        List<String> excluded = new ArrayList<String>(config.getScrobbleExcludes());
        if (excluded.contains(path)) {
            excluded.remove(path);
        } else {
            excluded.add(path);
        }
        config.setScrobbleExcludes(excluded);
    }

    @Override
    public Runnable longPressAction(final MenuScreen screen) {
        if (screen == null || !MENU_SCROBBLE_PICKER.equals(screen.menuId)) {
            return null;
        }
        return new Runnable() {
            @Override
            public void run() {
                MenuItem row = screen.current();
                if (row == null || row.type != MenuItem.TYPE_SCROBBLE_DIR) {
                    return;
                }
                toggleExclude(row.payload);
            }
        };
    }

    public boolean isUploadBusy() {
        return uploadBusy;
    }



    public void setUploadCallback(UploadCallback callback) {
        this.uploadCallback = callback;
    }

    /** Subdirectories of one folder, sorted by path, with root fallback */
    private static List<String> listSubdirs(String dir) {
        List<String> out = new ArrayList<String>();
        String base = dir.endsWith("/") && dir.length() > 1
                ? dir.substring(0, dir.length() - 1) : dir;
        try {
            File[] files = new File(base).listFiles();
            if (files != null) {
                for (File file : files) {
                    if (file.isDirectory()) {
                        out.add(file.getAbsolutePath());
                    }
                }
            } else {
                listSubdirsViaRoot(base, out);
            }
        } catch (SecurityException denied) {
            // Fall through to the root listing below
            listSubdirsViaRoot(base, out);
        }
        Collections.sort(out);
        return out;
    }

    private static void listSubdirsViaRoot(String base, List<String> out) {
        String output = RootShell.exec("find \"" + base + "/\" -maxdepth 1 -type d");
        if (output != null) {
            for (String line : output.split("\n")) {
                line = line.trim();
                if (line.endsWith("/") && line.length() > 1) {
                    line = line.substring(0, line.length() - 1);
                }
                if (!line.isEmpty() && !line.equals(base)) {
                    out.add(line);
                }
            }
        }
    }

    private String formatScrobbleSchedule(int seconds) {
        String[] values = context.getResources().getStringArray(R.array.scrobble_schedule_values);
        String[] labels = context.getResources().getStringArray(R.array.scrobble_schedule_labels);
        for (int i = 0; i < values.length && i < labels.length; i++) {
            if (Integer.parseInt(values[i]) == seconds) {
                return labels[i];
            }
        }
        return context.getString(R.string.scrobble_schedule_off);
    }

    private String formatScrobbleMinPlay(int seconds) {
        String[] values = context.getResources().getStringArray(R.array.scrobble_min_play_values);
        String[] labels = context.getResources().getStringArray(R.array.scrobble_min_play_labels);
        for (int i = 0; i < values.length && i < labels.length; i++) {
            if (Integer.parseInt(values[i]) == seconds) {
                return labels[i];
            }
        }
        return context.getString(R.string.scrobble_min_play_off);
    }

    private static int indexOfPayload(List<MenuItem> items, String payload) {
        if (payload != null) {
            for (int i = 0; i < items.size(); i++) {
                if (payload.equals(items.get(i).payload)) {
                    return i;
                }
            }
        }
        return 0;
    }

    /** Run one upload pass in a worker thread */
    private void startScrobbleUpload() {
        if (uploadBusy) {
            return;
        }
        uploadBusy = true;
        uploadTotal = 0;
        uploadDone = 0;
        final WifiConfig wifiConfig = new WifiConfig();
        final ScrobbleUploader uploader = new ScrobbleUploader(context, wifi, wifiConfig, config);
        final UploadCallback callback = uploadCallback;
        if (callback != null) {
            uploader.setProgressListener(new ScrobbleUploader.ProgressListener() {
                @Override
                public void onTotal(int total) {
                    uploadTotal = total;
                    callback.onProgress(0, total);
                }

                @Override
                public void onProgress(int uploaded, int total) {
                    uploadDone = uploaded;
                    uploadTotal = total;
                    callback.onProgress(uploaded, total);
                }
            });
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                final ScrobbleUploader.Result result = uploader.uploadNew();
                uploadBusy = false;
                if (callback != null) {
                    callback.onDone(result.uploaded, result.total);
                }
            }
        }).start();
    }
}
