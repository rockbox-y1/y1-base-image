package org.y1helm.launcher;

import android.animation.ObjectAnimator;
import android.app.Activity;
import android.app.ActivityManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInfo;
import android.content.res.Resources;
import android.util.TypedValue;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.StatFs;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.StyleSpan;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.TextView;

import org.y1helm.launcher.plugins.HelmPlugin;
import org.y1helm.launcher.plugins.PluginRegistry;
import org.y1helm.launcher.plugins.ScrobblerPlugin;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.InputStreamReader;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Deque;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {

    private static final int KEY_MEDIA_PLAY = 126;
    private static final int KEY_MEDIA_PAUSE = 127;

    private static final String MENU_ALL_APPS = "all_apps";
    private static final String MENU_APP_ACTION = "app_action";
    private static final String MENU_SETTINGS = "settings";
    private static final String MENU_DEFAULT_APP = "default_app";
    private static final String MENU_SCREEN_TIMEOUT = "screen_timeout";
    private static final String MENU_HAPTIC_LENGTH = "haptic_length";
    private static final String MENU_INSTALL = "install";
    private static final String MENU_TIME_DATE = "time_date";
    private static final String MENU_TIME_SET = "time_set";
    private static final String MENU_DATE_SET = "date_set";
    private static final String MENU_TIMEZONE = "timezone";
    private static final String MENU_LICENSES = "licenses";
    private static final String MENU_THEME = "theme";
    private static final String MENU_SYSTEM_INFO = "system_info";
    private static final String MENU_PLUGINS = "plugins";

    private static final String SPEAKER_TARGET_ON = "on";

    private static final int MARKER_DP = 30;

    private static final int NO_ICON = 0;

    private static final int HINT_MAX_LINES = 3;

    private static final int LICENSE_LINE_CHARS = 32;

    private static final long TICK_MS = 250L;

    private final Deque<MenuScreen> stack = new ArrayDeque<MenuScreen>();

    private TextView titleView;
    private ImageView headerIcon;
    private TextView headerBattery;
    private ListView listView;
    private TextView banner;
    private Updater updater;
    private ApkInstaller apkInstaller;

    private boolean updateBusy;
    private boolean actionBusy;

    private final android.os.Handler ui = new android.os.Handler();
    private View bootScreen;
    private android.graphics.drawable.Drawable windowBackground;
    private View bootGap;
    private TextView bootTitle;
    private TextView bootHint;

    private TextView editorText;
    private float titleBasePx;
    private float cardBasePx;
    private float hintBasePx;

    private static final int ASK_NONE = 0;
    private static final int ASK_REBOOT = 1;
    private static final int ASK_UNINSTALL = 3;
    private static final int ASK_INSTALL = 4;
    private static final int ASK_UPDATE = 5;
    private int askMode = ASK_NONE;
    private String askPackage;
    private String askPath;
    private String askLabel;

    private int holdKey = KeyEvent.KEYCODE_UNKNOWN;
    private Runnable holdAction;
    private boolean holdRan;

    private final Runnable shutdownHold = new Runnable() {
        @Override
        public void run() {
        showCard(getString(R.string.shutdown_ask_title),
        boldKeyHints(getString(R.string.shutdown_ask_hint)));
        askMode = 2;
        }
    };

    private final Runnable appActionsHold = new Runnable() {
        @Override
        public void run() {
            openAppActions();
        }
    };

    private final Runnable holdTimer = new Runnable() {
        @Override
        public void run() {
            if (holdAction == null) {
                return;
            }
            holdRan = true;
            holdAction.run();
        }
    };

    private final Paint textMeasure = new Paint();

    private RowAdapter adapter;
    private ConfigStore config;
    private AppController appController;
    private LaunchableAppStore appStore;
    private ButtonRemapper remapper;
    private SpeakerControl speakerControl;
    private TimeDateControl timeDate;
    private WifiControl wifi;
    private WifiConfig wifiConfig;

    private PluginRegistry plugins;
    private ScrobblerPlugin scrobbler;

    /** Cached version label of the system information screen */
    private String versionLabel;
    /** Cached kernel version token of the system information screen */
    private String kernelLine;

    /** Speaker state from the last read through root */
    private int speakerState = SpeakerControl.STATE_UNKNOWN;

    private List<LaunchableAppStore.AppEntry> apps =
            new LinkedList<LaunchableAppStore.AppEntry>();

    private int accent;
    private int labelOff;
    private int valueOff;
    private int iconOff;
    private int batteryTint;
    private int white;
    private int black;
    private int bgColor;

    private boolean bootPending;
    private boolean launchPending;
    private String launchLabel;
    private boolean leftForeground;

    /** Refreshes the scrobbler screen while an upload runs, so the
     * "working" indicator and progress update live without leaving the menu */
    private final Runnable scrobbleTicker = new Runnable() {
        @Override
        public void run() {
            if (scrobbler == null || !scrobbler.isUploadBusy()) {
                return;
            }
            MenuScreen top = stack.peek();
            if (top != null) {
                decorate(top);
                adapter.notifyDataSetChanged();
            }
            ui.postDelayed(scrobbleTicker, TICK_MS);
        }
    };

    /** Refreshes the settings screen while it is open, so values like
     * the wifi state update on the fly instead of only on re-entry */
    private String settingsSnapshot;
    private final Runnable settingsTicker = new Runnable() {
        @Override
        public void run() {
            MenuScreen top = stack.peek();
            if (top == null || !MENU_SETTINGS.equals(top.menuId)) {
                return;
            }
            decorate(top);
            String snapshot = snapshotValues(top);
            if (!snapshot.equals(settingsSnapshot)) {
                settingsSnapshot = snapshot;
                adapter.notifyDataSetChanged();
            }
            ui.postDelayed(settingsTicker, TICK_MS);
        }
    };

    private static String snapshotValues(MenuScreen screen) {
        StringBuilder sb = new StringBuilder();
        for (MenuItem item : screen.items) {
            sb.append(item.value).append('|').append(item.marker).append(';');
        }
        return sb.toString();
    }

    private void startSettingsTicker() {
        ui.removeCallbacks(settingsTicker);
        ui.postDelayed(settingsTicker, TICK_MS);
    }

    private final Runnable launchWatchdog = new Runnable() {
        @Override
        public void run() {
            if (launchPending && bootScreen.getVisibility() == View.VISIBLE) {
                hideBootScreen();
                showBanner(getString(R.string.error_no_app, launchLabel));
            }
        }
    };

    private static final long BOOT_WATCHDOG_MS = 40000L;

    /** Clock editor */
    private int editHour;
    private int editMinute;
    private int editYear;
    private int editMonth;
    private int editDay;

    private int editFieldIndex;
    private boolean editDirty;

    private static boolean bootHandled = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        titleView = (TextView) findViewById(R.id.menu_title);
        headerIcon = (ImageView) findViewById(R.id.header_icon);
        headerBattery = (TextView) findViewById(R.id.header_battery);
        listView = (ListView) findViewById(R.id.menu_list);
        banner = (TextView) findViewById(R.id.banner);
        bootScreen = findViewById(R.id.boot_screen);
        windowBackground = getWindow().getDecorView().getBackground();
        bootGap = findViewById(R.id.boot_gap);
        bootTitle = (TextView) findViewById(R.id.boot_title);
        bootHint = (TextView) findViewById(R.id.boot_hint);
        editorText = (TextView) findViewById(R.id.editor_text);

        listView.setFocusable(false);
        listView.setItemsCanFocus(false);
        adapter = new RowAdapter();
        listView.setAdapter(adapter);

        Resources res = getResources();
        white = Color.WHITE;
        black = Color.BLACK;

        UiTweaks.shadow(titleView);
        UiTweaks.shadow(bootTitle);
        UiTweaks.shadow(banner);

        config = new ConfigStore(this);
        applyTheme();

        appStore = new LaunchableAppStore(this);
        appController = new AppController(this);
        remapper = ButtonRemapper.get(this);
        speakerControl = new SpeakerControl(this);
        timeDate = new TimeDateControl(this);
        updater = new Updater(this);
        apkInstaller = new ApkInstaller();
        wifi = new WifiControl(this);
        wifiConfig = new WifiConfig();
        apps = appStore.getLaunchableApps();

        plugins = new PluginRegistry();
        scrobbler = new ScrobblerPlugin(this, config, wifi);
        plugins.register(scrobbler);

        WakeGuard.init(this);

        if (!bootHandled) {
            bootHandled = true;
            String defaultApp = config.getEffectiveDefaultApp(this);
            // Only show the boot card on a fresh boot, matching the launch decision in HelmApplication. 
            String bootId = ConfigStore.currentBootId(this);
            String lastBootId = config.getLastBootId();
            boolean freshBoot = bootId.isEmpty() || !bootId.equals(lastBootId);
            if (freshBoot && !ConfigStore.DEFAULT_SELF.equals(defaultApp)) {
                // HelmApplication owns the launch of the default app and
                // its retries. This activity only shows the card
                String label = labelForPackage(defaultApp);
                showCard(getString(R.string.boot_starting, label), "", false);
                bootTitle.setVisibility(View.GONE);
                loadBootImage();
                bootPending = true;
                launchPending = true;
                launchLabel = label;
                ui.removeCallbacks(launchWatchdog);
                ui.postDelayed(launchWatchdog, BOOT_WATCHDOG_MS);
                return;
            }
        }
        ensureStack();
        render();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // wait for sdcard to become ready
        if (!config.isLoaded() && ConfigStore.sdcardConfigReadable()) {
            config.reload();
            Haptics.configure(config.getHapticBase());
            applyTheme();
        }
        // Another app may have taken the media button receiver away
        remapper.start();
        remapper.setLauncherVisible(true);
        remapper.invalidateForeground();
        WakeGuard.resume();
        if (leftForeground && (bootPending || launchPending)
                && bootScreen.getVisibility() == View.VISIBLE) {
            // The user came back to the launcher, the card must not sit in front of the menu
            hideBootScreen();
        }
        leftForeground = true;
        if (stack.isEmpty()) {
            ensureStack();
        }
        apps = appStore.getLaunchableApps();
        wifiConfig = new WifiConfig();
        readBattery();
        render();
        MenuScreen top = stack.peek();
        if (top != null && MENU_SETTINGS.equals(top.menuId)) {
            startSettingsTicker();
        }
    }

    @Override
    protected void onDestroy() {
        ui.removeCallbacks(scrobbleTicker);
        ui.removeCallbacks(settingsTicker);
        WakeGuard.finish();
        super.onDestroy();
    }

    @Override
    protected void onPause() {
        // The launcher no longer focussed, its own key handling no longer runs, so the remapper takes over the media keys
        remapper.setLauncherVisible(false);
        remapper.invalidateForeground();
        WakeGuard.pause();
        ui.removeCallbacks(scrobbleTicker);
        ui.removeCallbacks(settingsTicker);
        if (launchPending && bootScreen.getVisibility() == View.VISIBLE) {
            // The launched app is focussed, remove boot screen
            hideBootScreen();
        }
        super.onPause();
    }

    private void ensureStack() {
        if (stack.isEmpty()) {
            stack.push(buildScreen("root"));
        }
    }

    // Menu construction, todo: works but document this
    private MenuScreen buildScreen(String menuId) {
        MenuScreen screen;
        if (MENU_ALL_APPS.equals(menuId)) {
            screen = buildAllAppsScreen();
        } else if (MENU_SETTINGS.equals(menuId)) {
            screen = buildSettingsScreen();
        } else if (MENU_INSTALL.equals(menuId)) {
            screen = buildInstallScreen();
        } else if (MENU_DEFAULT_APP.equals(menuId)) {
            screen = buildDefaultAppScreen();
        } else if (MENU_SCREEN_TIMEOUT.equals(menuId)) {
            screen = buildTimeoutScreen();
        } else if (MENU_HAPTIC_LENGTH.equals(menuId)) {
            screen = buildHapticLengthScreen();
        } else if (MENU_TIME_DATE.equals(menuId)) {
        List<MenuItem> inlined_buildTimeDateScreen_items_0 = new ArrayList<MenuItem>();
        inlined_buildTimeDateScreen_items_0.add(new MenuItem(MenuItem.TYPE_OPEN, MENU_TIME_SET,
        getString(R.string.menu_time), NO_ICON));
        inlined_buildTimeDateScreen_items_0.add(new MenuItem(MenuItem.TYPE_OPEN, MENU_DATE_SET,
        getString(R.string.menu_date), NO_ICON));
        inlined_buildTimeDateScreen_items_0.add(new MenuItem(MenuItem.TYPE_OPEN, MENU_TIMEZONE,
        getString(R.string.menu_timezone), NO_ICON));
        MenuScreen inlined_buildTimeDateScreen_screen_0 = new MenuScreen(getString(R.string.title_time_date),
        R.drawable.ic_clock, inlined_buildTimeDateScreen_items_0);
        inlined_buildTimeDateScreen_screen_0.iconSlotReserved = false;
            screen = (inlined_buildTimeDateScreen_screen_0);
        } else if (MENU_TIME_SET.equals(menuId)) {
        Calendar inlined_buildTimeSetScreen_now_0 = TimeDateControl.now();
        editHour = inlined_buildTimeSetScreen_now_0.get(Calendar.HOUR_OF_DAY);
        editMinute = inlined_buildTimeSetScreen_now_0.get(Calendar.MINUTE);
        editFieldIndex = 0;
        editDirty = false;
        List<MenuItem> inlined_buildTimeSetScreen_items_0 = new ArrayList<MenuItem>();
        inlined_buildTimeSetScreen_items_0.add(new MenuItem(MenuItem.TYPE_EDITOR, null,
        getString(R.string.title_time), NO_ICON));
        MenuScreen inlined_buildTimeSetScreen_screen_0 = new MenuScreen(getString(R.string.title_time),
        R.drawable.ic_clock, inlined_buildTimeSetScreen_items_0);
        inlined_buildTimeSetScreen_screen_0.iconSlotReserved = false;
            screen = (inlined_buildTimeSetScreen_screen_0);
        } else if (MENU_DATE_SET.equals(menuId)) {
        Calendar inlined_buildDateSetScreen_now_0 = TimeDateControl.now();
        editYear = inlined_buildDateSetScreen_now_0.get(Calendar.YEAR);
        editMonth = inlined_buildDateSetScreen_now_0.get(Calendar.MONTH) + 1;
        editDay = inlined_buildDateSetScreen_now_0.get(Calendar.DAY_OF_MONTH);
        editFieldIndex = 0;
        editDirty = false;
        List<MenuItem> inlined_buildDateSetScreen_items_0 = new ArrayList<MenuItem>();
        inlined_buildDateSetScreen_items_0.add(new MenuItem(MenuItem.TYPE_EDITOR, null,
        getString(R.string.title_date), NO_ICON));
        MenuScreen inlined_buildDateSetScreen_screen_0 = new MenuScreen(getString(R.string.title_date),
        R.drawable.ic_clock, inlined_buildDateSetScreen_items_0);
        inlined_buildDateSetScreen_screen_0.iconSlotReserved = false;
            screen = (inlined_buildDateSetScreen_screen_0);
        } else if (MENU_TIMEZONE.equals(menuId)) {
            screen = buildTimezoneScreen();
        } else if (MENU_THEME.equals(menuId)) {
        List<MenuItem> inlined_buildThemeScreen_items_0 = new ArrayList<MenuItem>();
        inlined_buildThemeScreen_items_0.add(new MenuItem(MenuItem.TYPE_SET_THEME,
        String.valueOf(ConfigStore.THEME_DARK),
        getString(R.string.theme_dark), NO_ICON));
        inlined_buildThemeScreen_items_0.add(new MenuItem(MenuItem.TYPE_SET_THEME,
        String.valueOf(ConfigStore.THEME_LIGHT),
        getString(R.string.theme_light), NO_ICON));
        MenuScreen inlined_buildThemeScreen_screen_0 = new MenuScreen(getString(R.string.title_theme),
        R.drawable.ic_apps, inlined_buildThemeScreen_items_0);
        inlined_buildThemeScreen_screen_0.iconSlotReserved = false;
        inlined_buildThemeScreen_screen_0.selected = indexOfPayload(inlined_buildThemeScreen_screen_0.items,
        String.valueOf(config.getTheme()));
            screen = (inlined_buildThemeScreen_screen_0);
        } else if (MENU_LICENSES.equals(menuId)) {
            screen = buildLicensesScreen();
        } else if (MENU_SYSTEM_INFO.equals(menuId)) {
            screen = buildSystemInfoScreen();
        } else if (MENU_PLUGINS.equals(menuId)) {
            screen = buildPluginsScreen();
        } else {
            MenuScreen pluginScreen = plugins.buildScreen(menuId);
            if (pluginScreen != null) {
                screen = pluginScreen;
            } else {
        List<MenuItem> inlined_buildRootScreen_items_0 = new ArrayList<MenuItem>();
        inlined_buildRootScreen_items_0.add(new MenuItem(MenuItem.TYPE_OPEN, MENU_ALL_APPS,
        getString(R.string.all_apps), R.drawable.ic_apps));
        inlined_buildRootScreen_items_0.add(new MenuItem(MenuItem.TYPE_BLUETOOTH, null,
        getString(R.string.menu_bluetooth), R.drawable.ic_bluetooth));
        inlined_buildRootScreen_items_0.add(new MenuItem(MenuItem.TYPE_OPEN, MENU_PLUGINS,
        getString(R.string.menu_plugins), R.drawable.ic_apps));
        inlined_buildRootScreen_items_0.add(new MenuItem(MenuItem.TYPE_OPEN, MENU_SETTINGS,
        getString(R.string.settings), R.drawable.ic_settings));
        inlined_buildRootScreen_items_0.add(new MenuItem(MenuItem.TYPE_UPDATE, null,
        getString(R.string.menu_update), R.drawable.ic_update));
                screen = (new MenuScreen(getString(R.string.title_root), R.drawable.ic_note, inlined_buildRootScreen_items_0));
            }
        }

        // A screen knows the menu it shows. A long press looks at that id to learn which question it asks here
        screen.menuId = menuId;
        return screen;
    }


    private MenuScreen buildPluginsScreen() {
        List<MenuItem> items = new ArrayList<MenuItem>();
        for (HelmPlugin plugin : plugins.all()) {
            items.add(new MenuItem(MenuItem.TYPE_OPEN, plugin.id(),
                    plugin.menuLabel(), plugin.menuIconRes()));
        }
        return new MenuScreen(getString(R.string.title_plugins),
                R.drawable.ic_apps, items);
    }

    /** Screen with one row per app and, at its end, the
     * entry that opens the list of the installable archives */
    private MenuScreen buildAllAppsScreen() {
        List<MenuItem> items = new ArrayList<MenuItem>();
        for (LaunchableAppStore.AppEntry app : appStore.getLaunchableApps()) {
            items.add(new MenuItem(MenuItem.TYPE_LAUNCH, app.packageName, app.label));
        }
        items.add(new MenuItem(MenuItem.TYPE_OPEN, MENU_INSTALL,
                getString(R.string.menu_install)));
        MenuScreen screen = new MenuScreen(getString(R.string.title_all_apps),
                R.drawable.ic_apps, items);
        screen.iconSlotReserved = false;
        return screen;
    }

    private MenuScreen buildInstallScreen() {
        List<MenuItem> items = new ArrayList<MenuItem>();
        for (ApkInstaller.ApkFile file : apkInstaller.scan()) {
            items.add(new MenuItem(MenuItem.TYPE_INSTALL_APK,
                    file.path, file.label, R.drawable.ic_install));
        }
        if (items.isEmpty()) {
            items.add(new MenuItem(MenuItem.TYPE_MESSAGE, null,
                    getString(R.string.install_none), R.drawable.ic_install));
        }
        items.add(new MenuItem(MenuItem.TYPE_CANCEL, null,
                getString(R.string.install_back), NO_ICON));
        MenuScreen screen = new MenuScreen(getString(R.string.title_install),
                R.drawable.ic_install, items);
        return screen;
    }

    private MenuScreen buildSettingsScreen() {
        // Read wifi.cfg again when the settings screen opens. The file
        // may have appeared or changed while the launcher was running (sdcard mount can take a while)
        wifiConfig = new WifiConfig();
        List<MenuItem> items = new ArrayList<MenuItem>();
        items.add(new MenuItem(MenuItem.TYPE_OPEN, MENU_DEFAULT_APP,
                getString(R.string.menu_default_app), R.drawable.ic_star));
        items.add(new MenuItem(MenuItem.TYPE_OPEN, MENU_SCREEN_TIMEOUT,
                getString(R.string.menu_screen_timeout), R.drawable.ic_clock));
        items.add(new MenuItem(MenuItem.TYPE_OPEN, MENU_HAPTIC_LENGTH,
                getString(R.string.menu_haptic_length), R.drawable.ic_stopwatch));
        items.add(new MenuItem(MenuItem.TYPE_WIFI_TOGGLE, null,
                getString(R.string.menu_wifi), R.drawable.ic_wifi));
        items.add(new MenuItem(MenuItem.TYPE_OPEN, MENU_TIME_DATE,
                getString(R.string.menu_time_date), R.drawable.ic_clock));
        items.add(new MenuItem(MenuItem.TYPE_OPEN, MENU_THEME,
                getString(R.string.menu_theme), R.drawable.ic_apps));
        items.add(new MenuItem(MenuItem.TYPE_ANDROID_SETTINGS, null,
                getString(R.string.menu_android_settings), R.drawable.ic_android_settings));
        items.add(new MenuItem(MenuItem.TYPE_SPEAKER, "speaker",
                getString(R.string.menu_speaker), R.drawable.ic_speaker_off));
        items.add(new MenuItem(MenuItem.TYPE_OPEN, MENU_LICENSES,
                getString(R.string.menu_licenses), R.drawable.ic_note));
        items.add(new MenuItem(MenuItem.TYPE_OPEN, MENU_SYSTEM_INFO,
                getString(R.string.menu_system_info), R.drawable.ic_info));
        return new MenuScreen(getString(R.string.title_settings), R.drawable.ic_settings, items);
    }

    private MenuScreen buildLicensesScreen() {
        List<MenuItem> items = new ArrayList<MenuItem>();
        for (String line : readAssetLines("LICENSE")) {
            addWrappedLines(items, line);
        }
        for (String line : getResources().getStringArray(R.array.license_third_party)) {
            addWrappedLines(items, line);
        }
        MenuScreen screen = new MenuScreen(getString(R.string.title_licenses),
                R.drawable.ic_note, items);
        screen.iconSlotReserved = false;
        return screen;
    }

    private void addWrappedLines(List<MenuItem> items, String line) {
        int start = 0;
        while (line.length() - start > LICENSE_LINE_CHARS) {
            int cut = line.lastIndexOf(' ', start + LICENSE_LINE_CHARS);
            if (cut <= start) {
                cut = start + LICENSE_LINE_CHARS;
            }
            items.add(new MenuItem(MenuItem.TYPE_TEXT, null,
                    line.substring(start, cut), NO_ICON));
            start = cut + 1;
        }
        items.add(new MenuItem(MenuItem.TYPE_TEXT, null,
                line.substring(start), NO_ICON));
    }

    private List<String> readAssetLines(String name) {
        List<String> lines = new ArrayList<String>();
        BufferedReader reader = null;
        try {
            reader = new BufferedReader(
                    new InputStreamReader(getAssets().open(name), "UTF-8"));
            String line;
            while ((line = reader.readLine()) != null) {
                lines.add(line);
            }
        } catch (Exception e) {
            lines.clear();
        } finally {
            if (reader != null) {
                try {
                    reader.close();
                } catch (Exception ignored) {
                }
            }
        }
        if (lines.isEmpty()) {
            lines.add(getString(R.string.license_missing, name));
        }
        return lines;
    }

    /** Screen that shows the build and the hardware of the device: the app version with the commit hash, the
     * Android build, the model, the kernel, the internal storage, the SD card when one is mounted, and the RAM */
    private MenuScreen buildSystemInfoScreen() {
        List<MenuItem> items = new ArrayList<MenuItem>();
        items.add(new MenuItem(MenuItem.TYPE_VERSION, null,
                getString(R.string.info_version), NO_ICON));
        items.add(new MenuItem(MenuItem.TYPE_TEXT, "android",
                getString(R.string.info_android), NO_ICON));
        items.add(new MenuItem(MenuItem.TYPE_TEXT, "model",
                getString(R.string.info_model), NO_ICON));
        items.add(new MenuItem(MenuItem.TYPE_TEXT, "kernel",
                getString(R.string.info_kernel), NO_ICON));
        items.add(new MenuItem(MenuItem.TYPE_TEXT, "storage",
                getString(R.string.info_storage), NO_ICON));
        if (Environment.MEDIA_MOUNTED.equals(Environment.getExternalStorageState())) {
            items.add(new MenuItem(MenuItem.TYPE_TEXT, "sdcard",
                    getString(R.string.info_sdcard), NO_ICON));
        }
        items.add(new MenuItem(MenuItem.TYPE_TEXT, "ram",
                getString(R.string.info_ram), NO_ICON));
        MenuScreen screen = new MenuScreen(getString(R.string.title_system_info),
                R.drawable.ic_info, items);
        screen.iconSlotReserved = false;
        return screen;
    }

    private MenuScreen buildDefaultAppScreen() {
        String currentDefault = config.getDefaultApp();
        if (ConfigStore.DEFAULT_NONE.equals(currentDefault)) {
            currentDefault = config.getEffectiveDefaultApp(this);
        }
        List<MenuItem> items = new ArrayList<MenuItem>();
        items.add(new MenuItem(MenuItem.TYPE_PICK_DEFAULT, ConfigStore.DEFAULT_SELF,
                getString(R.string.self)));
        for (LaunchableAppStore.AppEntry app : appStore.getLaunchableApps()) {
            items.add(new MenuItem(MenuItem.TYPE_PICK_DEFAULT, app.packageName, app.label));
        }
        MenuScreen screen = new MenuScreen(getString(R.string.title_default_app),
                R.drawable.ic_star, items);
        screen.iconSlotReserved = false;
        screen.selected = indexOfPayload(screen.items, currentDefault);
        return screen;
    }

    private MenuScreen buildTimeoutScreen() {
        String[] values = getResources().getStringArray(R.array.timeout_values);
        String[] labels = getResources().getStringArray(R.array.timeout_labels);
        List<MenuItem> items = new ArrayList<MenuItem>();
        for (int i = 0; i < values.length; i++) {
            items.add(new MenuItem(MenuItem.TYPE_SET_TIMEOUT, values[i], labels[i], NO_ICON));
        }
        MenuScreen screen = new MenuScreen(getString(R.string.title_screen_timeout),
                R.drawable.ic_clock, items);
        screen.iconSlotReserved = false;
        screen.selected = indexOfPayload(screen.items, String.valueOf(config.getScreenTimeout()));
        return screen;
    }

    private MenuScreen buildHapticLengthScreen() {
        String[] values = getResources().getStringArray(R.array.haptic_length_values);
        String[] labels = getResources().getStringArray(R.array.haptic_length_labels);
        List<MenuItem> items = new ArrayList<MenuItem>();
        for (int i = 0; i < values.length; i++) {
            items.add(new MenuItem(MenuItem.TYPE_SET_HAPTIC_LENGTH, values[i], labels[i], NO_ICON));
        }
        MenuScreen screen = new MenuScreen(getString(R.string.title_haptic_length),
                R.drawable.ic_stopwatch, items);
        screen.iconSlotReserved = false;
        screen.selected = indexOfPayload(screen.items, String.valueOf(config.getHapticBase()));
        return screen;
    }

    private MenuScreen buildTimezoneScreen() {
        List<MenuItem> items = new ArrayList<MenuItem>();
        for (int offset = (-12 * 60); offset <= (14 * 60);
                offset += 30) {
            items.add(new MenuItem(MenuItem.TYPE_SET_TIMEZONE, String.valueOf(offset),
                    zoneLabel(offset), NO_ICON));
        }
        MenuScreen screen = new MenuScreen(getString(R.string.title_timezone),
                R.drawable.ic_clock, items);
        screen.iconSlotReserved = false;
        screen.selected = indexOfPayload(screen.items,
                String.valueOf(TimeDateControl.currentZoneOffsetMinutes()));
        return screen;
    }


    private void startUpdatePrepare() {
        if (updateBusy) {
            return;
        }
        updateBusy = true;
        adapter.notifyDataSetChanged();
        showBusy(getString(R.string.update_preparing));
        final Updater worker = updater;
        new Thread(new Runnable() {
            @Override
            public void run() {
                final int result = worker.prepare();
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        updateBusy = false;
                        clearBusy();
                        adapter.notifyDataSetChanged();
                        openUpdateScreen(result);
                    }
                });
            }
        }).start();
    }

    private void startUpdateRun() {
        if (updateBusy) {
            return;
        }
        updateBusy = true;
        adapter.notifyDataSetChanged();
        showBusy(getString(R.string.update_starting));
        final Updater worker = updater;
        new Thread(new Runnable() {
            @Override
            public void run() {
                final boolean started = worker.launch();
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        updateBusy = false;
                        clearBusy();
                        adapter.notifyDataSetChanged();
                        if (started) {
                            showBanner(getString(R.string.banner_update_started,
                                    Updater.LOG_PATH));
                        } else {
                            showBanner(getString(R.string.error_update_launch));
                        }
                    }
                });
            }
        }).start();
    }

    private void openUpdateScreen(int result) {
        boolean ready = result == Updater.RESULT_READY;
        if (ready) {
        showCard(getString(R.string.update_ask_title),
        boldKeyHints(getString(R.string.update_ask_hint)));
        askMode = ASK_UPDATE;
        } else {
            showBanner(getString(messageForUpdateResult(result)));
        }
    }

    /** Make the key names before each colon bold in a
     * two-line hint like "Center: Turn off\nBack: Cancel" */
    private SpannableString boldKeyHints(String hint) {
        SpannableString spannable = new SpannableString(hint);
        int firstColon = hint.indexOf(':');
        if (firstColon > 0) {
            spannable.setSpan(new StyleSpan(Typeface.BOLD), 0, firstColon + 1,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        int secondLine = hint.indexOf('\n');
        if (secondLine >= 0) {
            int secondColon = hint.indexOf(':', secondLine + 1);
            if (secondColon > secondLine) {
                spannable.setSpan(new StyleSpan(Typeface.BOLD), secondLine + 1,
                        secondColon + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        return spannable;
    }

    private int messageForUpdateResult(int result) {
        if (result == Updater.RESULT_MISSING) {
            return R.string.update_missing;
        }
        if (result == Updater.RESULT_EMPTY) {
            return R.string.update_empty;
        }
        if (result == Updater.RESULT_BAD_ARCHIVE) {
            return R.string.update_bad_archive;
        }
        if (result == Updater.RESULT_UNSAFE_ENTRY) {
            return R.string.update_unsafe;
        }
        if (result == Updater.RESULT_NO_SCRIPT) {
            return R.string.update_no_script;
        }
        return R.string.update_write_failed;
    }

    private void openSpeakerScreen() {
        int state = speakerControl.readState();
        speakerState = state;
        adapter.notifyDataSetChanged();
        if (state == SpeakerControl.STATE_UNKNOWN) {
            showBanner(getString(R.string.error_speaker_state));
            return;
        }
        boolean enabled = state == SpeakerControl.STATE_ON;
        List<MenuItem> items = new ArrayList<MenuItem>();
        items.add(new MenuItem(MenuItem.TYPE_SPEAKER_SWITCH,
                enabled ? "off" : SPEAKER_TARGET_ON,
                getString(enabled ? R.string.speaker_switch_off : R.string.speaker_switch_on),
                R.drawable.ic_speaker_off));
        items.add(new MenuItem(MenuItem.TYPE_CANCEL, null,
                getString(R.string.speaker_cancel), NO_ICON));
        MenuScreen screen = new MenuScreen(getString(R.string.title_speaker),
                R.drawable.ic_speaker_off, items);
        stack.push(screen);
        render();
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

    private String labelForPackage(String packageName) {
        if (packageName == null) {
            return "";
        }
        if (ConfigStore.DEFAULT_SELF.equals(packageName)) {
            return getString(R.string.self);
        }
        for (LaunchableAppStore.AppEntry app : apps) {
            if (packageName.equals(app.packageName)) {
                return app.label;
            }
        }
        return packageName;
    }

    private void decorate(MenuScreen screen) {
        // Plugin-owned screens are decorated by the plugin itself
        if (plugins.find(screen.menuId) != null) {
            plugins.decorate(screen);
            return;
        }
        int timeout = config.getScreenTimeout();
        String timeoutLabel = timeout == ConfigStore.UNSET ? null : formatTimeout(timeout);
        for (MenuItem item : screen.items) {
            item.value = null;
            item.marker = MenuItem.MARKER_NONE;
            if (item.type == MenuItem.TYPE_OPEN) {
                item.marker = MenuItem.MARKER_ARROW;
                if (MENU_DEFAULT_APP.equals(item.payload)) {
                    item.value = labelForPackage(config.getEffectiveDefaultApp(this));
                } else if (MENU_SCREEN_TIMEOUT.equals(item.payload)) {
                    item.value = timeoutLabel;
                } else if (MENU_HAPTIC_LENGTH.equals(item.payload)) {
                    item.value = formatHapticLength(config.getHapticBase());
                } else if (MENU_TIME_DATE.equals(item.payload)) {
                    Calendar now = TimeDateControl.now();
                    item.value = formatClock(now) + " " + formatDate(now);
                } else if (MENU_TIME_SET.equals(item.payload)) {
                    item.value = formatClock(TimeDateControl.now());
                } else if (MENU_DATE_SET.equals(item.payload)) {
                    item.value = formatDate(TimeDateControl.now());
                } else if (MENU_TIMEZONE.equals(item.payload)) {
                    item.value = zoneLabel(TimeDateControl.currentZoneOffsetMinutes());
                }
            } else if (item.type == MenuItem.TYPE_UPDATE) {
                if (updateBusy) {
                    item.value = getString(R.string.value_working);
                }
            } else if (item.type == MenuItem.TYPE_SPEAKER) {
                item.value = formatSpeakerState(speakerState);
                item.marker = MenuItem.MARKER_ARROW;
            } else if (item.type == MenuItem.TYPE_STUB) {
                // A placeholder row says so on the right hand side
                item.value = getString(R.string.value_soon);
            } else if (item.type == MenuItem.TYPE_WIFI_TOGGLE) {
                item.value = wifiStateLabel();
            } else if (item.type == MenuItem.TYPE_VERSION) {
                item.value = versionLabel();
            } else if (item.type == MenuItem.TYPE_TEXT) {
                if (MENU_SYSTEM_INFO.equals(screen.menuId)) {
                    item.value = systemInfoValue(item.payload);
                }
            } else if (isCurrent(item, timeout)) {
                item.marker = MenuItem.MARKER_CHECK;
            }
        }
    }

    private boolean isCurrent(MenuItem item, int timeout) {
        if (item.payload == null) {
            return false;
        }
        if (item.type == MenuItem.TYPE_PICK_DEFAULT) {
            String current = config.getDefaultApp();
            if (ConfigStore.DEFAULT_NONE.equals(current)) {
                current = config.getEffectiveDefaultApp(this);
            }
            return item.payload.equals(current);
        }
        if (item.type == MenuItem.TYPE_SET_TIMEOUT) {
            return item.payload.equals(String.valueOf(timeout));
        }
        if (item.type == MenuItem.TYPE_SET_HAPTIC_LENGTH) {
            return item.payload.equals(String.valueOf(config.getHapticBase()));
        }
        if (item.type == MenuItem.TYPE_SET_TIMEZONE) {
            return item.payload.equals(String.valueOf(TimeDateControl.currentZoneOffsetMinutes()));
        }
        if (item.type == MenuItem.TYPE_SET_THEME) {
            return item.payload.equals(String.valueOf(config.getTheme()));
        }
        return false;
    }

    private String formatTimeout(int seconds) {
        if (seconds < 0) {
            return getString(R.string.timeout_never);
        }
        if (seconds >= 60 && seconds % 60 == 0) {
            return getString(R.string.timeout_minutes, seconds / 60);
        }
        return getString(R.string.timeout_seconds, seconds);
    }

    private String formatHapticLength(int milliseconds) {
        if (milliseconds <= 0) {
            return getString(R.string.haptic_off);
        }
        String[] values = getResources().getStringArray(R.array.haptic_length_values);
        String[] labels = getResources().getStringArray(R.array.haptic_length_labels);
        for (int i = 0; i < values.length && i < labels.length; i++) {
            if (Integer.parseInt(values[i]) == milliseconds) {
                return labels[i];
            }
        }
        return getString(R.string.haptic_ms, milliseconds);
    }

    private static String formatClock(Calendar moment) {
        return String.format(Locale.US, "%02d:%02d",
                moment.get(Calendar.HOUR_OF_DAY), moment.get(Calendar.MINUTE));
    }

    private static String formatDate(Calendar moment) {
        return String.format(Locale.US, "%04d-%02d-%02d",
                moment.get(Calendar.YEAR), moment.get(Calendar.MONTH) + 1,
                moment.get(Calendar.DAY_OF_MONTH));
    }

    private static String zoneLabel(int offsetMinutes) {
        char sign = offsetMinutes < 0 ? '-' : '+';
        int abs = Math.abs(offsetMinutes);
        return String.format(Locale.US, "UTC%c%02d:%02d", sign, abs / 60, abs % 60);
    }

    private static String zoneId(int offsetMinutes) {
        if (offsetMinutes % 60 == 0) {
            int hours = offsetMinutes / 60;
            if (hours == 0) {
                return "Etc/GMT";
            }
            return hours > 0 ? "Etc/GMT-" + hours : "Etc/GMT+" + (-hours);
        }
        switch (offsetMinutes) {
            case 9 * 60 + 30:
                return "Australia/Darwin";
            case 5 * 60 + 30:
                return "Asia/Kolkata";
            case 4 * 60 + 30:
                return "Asia/Kabul";
            case -4 * 60 - 30:
                return "America/Caracas";
            case -9 * 60 - 30:
                return "Pacific/Marquesas";
            default:
                char sign = offsetMinutes < 0 ? '-' : '+';
                int abs = Math.abs(offsetMinutes);
                return String.format(Locale.US, "GMT%c%02d:%02d", sign, abs / 60, abs % 60);
        }
    }

    private String wifiStateLabel() {
        if (!wifi.isAvailable()) {
            return getString(R.string.wifi_unavailable);
        }
        if (!wifiConfig.isLoaded()) {
            return getString(R.string.wifi_no_config);
        }
        return wifi.isEnabled() ? getString(R.string.wifi_on) : getString(R.string.wifi_off);
    }

    /** Value text for the speaker row. null keeps the row plain */
    private String formatSpeakerState(int state) {
        if (state == SpeakerControl.STATE_UNKNOWN) {
            return null;
        }
        return getString(state == SpeakerControl.STATE_ON
                ? R.string.speaker_state_on : R.string.speaker_state_off);
    }

    /** Version name of the app with the commit hash */
    private String versionLabel() {
        if (versionLabel == null) {
            String name = getString(R.string.info_unknown);
            try {
                PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
                if (info.versionName != null) {
                    name = info.versionName;
                }
            } catch (Exception ignored) {
                // The package of this app always resolves
            }
            versionLabel = getString(R.string.info_version_value,
                    name, getString(R.string.build_commit));
        }
        return versionLabel;
    }

    private String systemInfoValue(String key) {
        if ("android".equals(key)) {
            return Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")";
        }
        if ("model".equals(key)) {
            return Build.MANUFACTURER + " " + Build.MODEL;
        }
        if ("kernel".equals(key)) {
            return kernelLine();
        }
        if ("storage".equals(key)) {
            return storageText(Environment.getDataDirectory().getAbsolutePath());
        }
        if ("sdcard".equals(key)) {
            return storageText(Environment.getExternalStorageDirectory().getAbsolutePath());
        }
        if ("ram".equals(key)) {
            ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
            ((ActivityManager) getSystemService(ACTIVITY_SERVICE)).getMemoryInfo(info);
            return getString(R.string.info_free_of,
                    formatSize(info.availMem), formatSize(info.totalMem));
        }
        return null;
    }

    private String storageText(String path) {
        try {
            StatFs stat = new StatFs(path);
            long total = (long) stat.getBlockCount() * stat.getBlockSize();
            long free = (long) stat.getAvailableBlocks() * stat.getBlockSize();
            return getString(R.string.info_free_of, formatSize(free), formatSize(total));
        } catch (Exception e) {
            return getString(R.string.info_unknown);
        }
    }

    private static String formatSize(long bytes) {
        if (bytes >= 1024L * 1024L * 1024L) {
            return String.format(Locale.US, "%.1f GB", bytes / (1024.0 * 1024.0 * 1024.0));
        }
        return String.format(Locale.US, "%d MB", bytes / (1024L * 1024L));
    }

    private String kernelLine() {
        if (kernelLine == null) {
            String line = readFirstLine("/proc/version");
            String token = null;
            if (line != null) {
                String[] words = line.split(" ");
                if (words.length > 2) {
                    token = words[2];
                }
            }
            kernelLine = token == null || token.isEmpty()
                    ? getString(R.string.info_unknown) : token;
        }
        return kernelLine;
    }

    /** First line of a small system file, or null when it cannot be read */
    private static String readFirstLine(String path) {
        BufferedReader reader = null;
        try {
            reader = new BufferedReader(new FileReader(path));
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

    // Actions

    private void activate(MenuItem item) {
        if (item == null) {
            return;
        }
        switch (item.type) {
            case MenuItem.TYPE_LAUNCH:
                startLaunch(item.payload, item.label);
                break;
            case MenuItem.TYPE_OPEN:
                MenuScreen sub = buildScreen(item.payload);
                decorate(sub);
                stack.push(sub);
                render();
                if (MENU_SETTINGS.equals(sub.menuId)) {
                    startSettingsTicker();
                }
                break;
            case MenuItem.TYPE_PICK_DEFAULT:
                config.setDefaultApp(item.payload);
                decorate(stack.peek());
                adapter.notifyDataSetChanged();
                break;
            case MenuItem.TYPE_SET_TIMEOUT:
                int seconds = Integer.parseInt(item.payload);
                config.setScreenTimeout(seconds);
                appController.applyScreenTimeout(seconds);
                decorate(stack.peek());
                adapter.notifyDataSetChanged();
                break;
            case MenuItem.TYPE_SET_HAPTIC_LENGTH:
                int milliseconds = Integer.parseInt(item.payload);
                config.setHapticBase(milliseconds);
                Haptics.configure(milliseconds);
                decorate(stack.peek());
                adapter.notifyDataSetChanged();
                break;
            case MenuItem.TYPE_SET_TIMEZONE:
                int offset = Integer.parseInt(item.payload);
                if (!timeDate.setTimeZone(zoneId(offset))) {
                    showBanner(getString(R.string.error_set_timezone));
                    break;
                }
                decorate(stack.peek());
                adapter.notifyDataSetChanged();
                showBanner(getString(R.string.banner_timezone_set, zoneLabel(offset)));
                break;
            case MenuItem.TYPE_SET_THEME:
                int theme = Integer.parseInt(item.payload);
                config.setTheme(theme);
                applyTheme();
                decorate(stack.peek());
                adapter.notifyDataSetChanged();
                render();
                break;
            case MenuItem.TYPE_INSTALL_APK:
                showInstallAsk();
                break;
            case MenuItem.TYPE_APP_KILL:
                startKill(item.payload, labelForPackage(item.payload));
                break;
            case MenuItem.TYPE_APP_REMOVE:
                showUninstallAsk();
                break;
            case MenuItem.TYPE_UPDATE:
                startUpdatePrepare();
                break;
            case MenuItem.TYPE_MESSAGE:
                showBanner(item.label);
                break;
            case MenuItem.TYPE_TEXT:
                // A plain text row starts nothing
                break;
            case MenuItem.TYPE_SPEAKER:
                openSpeakerScreen();
                break;
            case MenuItem.TYPE_SPEAKER_SWITCH:
                boolean enable = SPEAKER_TARGET_ON.equals(item.payload);
                int result = speakerControl.apply(enable);
                if (result != SpeakerControl.RESULT_OK) {
                    showBanner(getString(result == SpeakerControl.RESULT_MISSING_FILE
                            ? R.string.error_speaker_files : R.string.error_speaker_write));
                    break;
                }
                speakerState = speakerControl.readState();
                // The policy file only takes effect during boot, so the device has to restart. 
                stack.pop();
                render();
        showCard(getString(R.string.speaker_ask_title),
        getString(R.string.speaker_ask_hint));
        askMode = ASK_REBOOT;
                break;
            case MenuItem.TYPE_CANCEL:
                goBack();
                break;
            case MenuItem.TYPE_ANDROID_SETTINGS:
                if (!appController.launchSettings()) {
                    showBanner(getString(R.string.error_no_screen));
                }
                break;
            case MenuItem.TYPE_BLUETOOTH:
                if (!appController.launchBluetoothSettings()) {
                    showBanner(getString(R.string.error_no_screen));
                }
                break;
            case MenuItem.TYPE_WIFI_TOGGLE:
                toggleWifi();
                break;
            case MenuItem.TYPE_SCROBBLE_UPLOAD:
                startScrobbleUploadWithCard();
                break;
            case MenuItem.TYPE_SET_SCROBBLE_SCHEDULE:
            case MenuItem.TYPE_SCROBBLE_DIR:
            case MenuItem.TYPE_SCROBBLE_DIR_UP: {
                MenuScreen top = stack.peek();
                if (top != null && plugins.activate(item, top.menuId)) {
                    if (item.type == MenuItem.TYPE_SCROBBLE_DIR
                            || item.type == MenuItem.TYPE_SCROBBLE_DIR_UP) {
                        MenuScreen picker = buildScreen(top.menuId);
                        decorate(picker);
                        stack.push(picker);
                        render();
                    } else {
                        decorate(stack.peek());
                        adapter.notifyDataSetChanged();
                    }
                }
                break;
            }
            case MenuItem.TYPE_VERSION:
                break;
            case MenuItem.TYPE_STUB:
            default:
                showBanner(getString(R.string.stub_message));
                break;
        }
    }

    /** Step the active editor field by delta, wrapping around at its range */
    private void adjustField(int delta) {
        if (isDateEditorOpen()) {
            switch (editFieldIndex) {
                case 0:
                    editYear = wrap(editYear + delta, 2000, 2099);
                    break;
                case 1:
                    editMonth = wrap(editMonth + delta, 1, 12);
                    break;
                default:
                    editDay = wrap(editDay + delta, 1, 31);
                    break;
            }
        } else {
            if (editFieldIndex == 0) {
                editHour = wrap(editHour + delta, 0, 23);
            } else {
                editMinute = wrap(editMinute + delta, 0, 59);
            }
        }
        editDirty = true;
        updateEditor();
    }

    /** Move the active field one step in the given direction, wrapping around the field list */
    private void switchField(int direction) {
        int count = isDateEditorOpen() ? 3 : 2;
        editFieldIndex = ((editFieldIndex + direction) % count + count) % count;
        updateEditor();
    }

    /** Fill the editor reading: the edited time or date in large
     * letters, with the active field bold and the others normal */
    private void updateEditor() {
        String reading;
        int start;
        int length;
        if (isDateEditorOpen()) {
            reading = formatEditDate();
            switch (editFieldIndex) {
                case 0:
                    start = 0;
                    length = 4;
                    break;
                case 1:
                    start = 5;
                    length = 2;
                    break;
                default:
                    start = 8;
                    length = 2;
                    break;
            }
        } else {
            reading = formatEditTime();
            start = editFieldIndex == 0 ? 0 : 3;
            length = 2;
        }
        SpannableString text = new SpannableString(reading);
        text.setSpan(new StyleSpan(Typeface.BOLD), start, start + length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        editorText.setText(text);
    }

    private void exitEditor() {
        if (editDirty) {
            boolean date = isDateEditorOpen();
            boolean applied = date ? applyEditedDate() : applyEditedTime();
            if (applied) {
                showBanner(getString(date ? R.string.banner_date_set : R.string.banner_clock_set,
                        date ? formatEditDate() : formatEditTime()));
            } else {
                showBanner(getString(R.string.error_set_time));
            }
        }
        goBack();
    }

    private String formatEditTime() {
        return String.format(Locale.US, "%02d:%02d", editHour, editMinute);
    }

    private String formatEditDate() {
        return String.format(Locale.US, "%04d-%02d-%02d", editYear, editMonth, editDay);
    }

    private static int wrap(int value, int min, int max) {
        int range = max - min + 1;
        return min + ((value - min) % range + range) % range;
    }

    private boolean applyEditedTime() {
        Calendar moment = TimeDateControl.now();
        moment.set(Calendar.HOUR_OF_DAY, editHour);
        moment.set(Calendar.MINUTE, editMinute);
        moment.set(Calendar.SECOND, 0);
        return timeDate.setTime(moment);
    }

    private boolean applyEditedDate() {
        Calendar moment = TimeDateControl.now();
        moment.set(Calendar.YEAR, editYear);
        moment.set(Calendar.MONTH, editMonth - 1);
        int maxDay = moment.getActualMaximum(Calendar.DAY_OF_MONTH);
        moment.set(Calendar.DAY_OF_MONTH, Math.min(editDay, maxDay));
        return timeDate.setTime(moment);
    }

    private void goBack() {
        if (stack.size() <= 1) {
            return;
        }
        stack.pop();
        refreshTopList();
        render();
    }

    private void moveSelection(int delta) {
        MenuScreen screen = stack.peek();
        if (screen == null) {
            return;
        }
        int previous = screen.selected;
        screen.move(delta);
        refreshRow(previous);
        refreshRow(screen.selected);
        final int target = screen.selected;
        listView.post(new Runnable() {
            @Override
            public void run() {
                scrollToSelection(target);
            }
        });
    }

    private void refreshRow(int position) {
        int first = listView.getFirstVisiblePosition();
        int childIndex = position - first;
        if (childIndex >= 0 && childIndex < listView.getChildCount()) {
            View child = listView.getChildAt(childIndex);
            if (child != null) {
                adapter.getView(position, child, listView);
            }
        }
    }

    /** Scroll the list so the selected row is visible */
    private void scrollToSelection(int position) {
        int first = listView.getFirstVisiblePosition();
        int last = listView.getLastVisiblePosition();
        if (last < first) {
            return;
        }
        if (position < first) {
            listView.setSelectionFromTop(position, 0);
        } else if (position > last) {
            // Place the item at the bottom edge. 
            int rowHeight = listView.getChildCount() > 0
                    ? listView.getChildAt(0).getHeight() : 0;
            int y = listView.getHeight() - rowHeight
                    - listView.getPaddingTop() - listView.getPaddingBottom();
            if (y < 0) {
                y = 0;
            }
            listView.setSelectionFromTop(position, y);
        }
    }

    private void startLaunch(final String packageName, final String label) {
        if (actionBusy) {
            return;
        }
        actionBusy = true;
        launchLabel = label;
        // manual launches show no card; the boot card is only for the default app on boot
        ui.removeCallbacks(launchWatchdog);
        ui.postDelayed(launchWatchdog, 12000L);
        final AppController controller = appController;
        new Thread(new Runnable() {
            @Override
            public void run() {
                final boolean started = controller.launchApp(packageName);
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        actionBusy = false;
                        if (!started) {
                            showBanner(getString(R.string.error_no_app, label));
                        }
                    }
                });
            }
        }).start();
    }

    private void hideBootScreen() {
        ui.removeCallbacks(launchWatchdog);
        if (windowBackground != null) {
            getWindow().getDecorView().setBackgroundDrawable(windowBackground);
        }
        android.view.ViewGroup parent = (android.view.ViewGroup) bootScreen.getParent();
        if (parent != null && parent.getChildCount() > 1) {
            parent.getChildAt(0).setVisibility(View.VISIBLE);
        }
        fadeOutCard();
        bootPending = false;
        launchPending = false;
        launchLabel = null;
        askMode = ASK_NONE;
        askPackage = null;
        askPath = null;
        askLabel = null;
    }

    private static final String BOOTANIMATION_ZIP = "/system/media/bootanimation.zip";

    private void loadBootImage() {
        new Thread(new Runnable() {
            @Override
            public void run() {
                Bitmap frame = lastBootanimationFrame();
                if (frame == null) {
                    return;
                }
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (bootPending && bootScreen.getVisibility() == View.VISIBLE) {
                            int vw = bootScreen.getWidth();
                            int vh = bootScreen.getHeight();
                            if (vw <= 0 || vh <= 0) {
                                android.view.Display display =
                                        getWindowManager().getDefaultDisplay();
                                vw = display.getWidth();
                                vh = display.getHeight();
                            }
                            Bitmap bmp = frame;
                            if (vw > 0 && vh > 0) {
                                float scale = Math.max(vw / (float) bmp.getWidth(),
                                        vh / (float) bmp.getHeight());
                                int sw = Math.max(vw, (int) Math.ceil(bmp.getWidth() * scale));
                                int sh = Math.max(vh, (int) Math.ceil(bmp.getHeight() * scale));
                                if (sw != bmp.getWidth() || sh != bmp.getHeight()) {
                                    Bitmap scaled = Bitmap.createScaledBitmap(bmp, sw, sh, false);
                                    if (scaled != null) {
                                        bmp = scaled;
                                    }
                                }
                            }
                            android.graphics.drawable.BitmapDrawable bg =
                                    new android.graphics.drawable.BitmapDrawable(getResources(), bmp);
                            bg.setGravity(android.view.Gravity.CENTER);
                            bootScreen.setBackgroundDrawable(bg);
                        }
                    }
                });
            }
        }).start();
    }

    private static Bitmap lastBootanimationFrame() {
        java.util.zip.ZipFile zip = null;
        try {
            zip = new java.util.zip.ZipFile(BOOTANIMATION_ZIP);
            java.util.List<String> frames = new ArrayList<String>();
            java.util.Enumeration<? extends java.util.zip.ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                String name = entries.nextElement().getName();
                String lower = name.toLowerCase();
                if (lower.endsWith(".jpg") || lower.endsWith(".png")) {
                    frames.add(name);
                }
            }
            if (frames.isEmpty()) {
                return null;
            }
            String lastPart = lastBootanimationPart(zip);
            if (lastPart != null) {
                java.util.List<String> partFrames = new ArrayList<String>();
                String prefix = lastPart.endsWith("/") ? lastPart : lastPart + "/";
                for (String name : frames) {
                    if (name.startsWith(prefix)) {
                        partFrames.add(name);
                    }
                }
                if (!partFrames.isEmpty()) {
                    frames = partFrames;
                }
            }
            java.util.Collections.sort(frames, new java.util.Comparator<String>() {
                @Override
                public int compare(String a, String b) {
                    return compareFrameNames(a, b);
                }
            });
            java.io.InputStream in = zip.getInputStream(zip.getEntry(frames.get(frames.size() - 1)));
            try {
                // match last animation frame in size etc
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inScaled = false;
                return BitmapFactory.decodeStream(in, null, opts);
            } finally {
                in.close();
            }
        } catch (Exception e) {
            return null;
        } finally {
            if (zip != null) {
                try {
                    zip.close();
                } catch (Exception ignored) {
                }
            }
        }
    }

    /** The last part directory in desc.txt play order, or null */
    private static String lastBootanimationPart(java.util.zip.ZipFile zip) {
        try {
            java.util.zip.ZipEntry desc = zip.getEntry("desc.txt");
            if (desc == null) {
                return null;
            }
            java.io.InputStream in = zip.getInputStream(desc);
            String text;
            try {
                java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                }
                text = new String(out.toByteArray(), "UTF-8");
            } finally {
                in.close();
            }
            String last = null;
            for (String line : text.split("\\r?\\n")) {
                line = line.trim();
                if (line.startsWith("p ")) {
                    String[] fields = line.split("\\s+");
                    if (fields.length >= 4) {
                        last = fields[fields.length - 1];
                    }
                }
            }
            return last;
        } catch (Exception e) {
            return null;
        }
    }

    private static int compareFrameNames(String a, String b) {
        java.util.List<Long> na = frameNumbers(a);
        java.util.List<Long> nb = frameNumbers(b);
        int len = Math.min(na.size(), nb.size());
        for (int i = 0; i < len; i++) {
            int cmp = na.get(i).compareTo(nb.get(i));
            if (cmp != 0) {
                return cmp;
            }
        }
        if (na.size() != nb.size()) {
            return na.size() - nb.size();
        }
        return a.compareTo(b);
    }

    private static java.util.List<Long> frameNumbers(String name) {
        java.util.List<Long> numbers = new ArrayList<Long>();
        StringBuilder current = new StringBuilder();
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (c >= '0' && c <= '9') {
                current.append(c);
            } else if (current.length() > 0) {
                numbers.add(Long.valueOf(current.toString()));
                current.setLength(0);
            }
        }
        if (current.length() > 0) {
            numbers.add(Long.valueOf(current.toString()));
        }
        return numbers;
    }

    private void showCard(String title, String hint) {
        showCard(title, (CharSequence) hint, true);
    }

    private void showCard(String title, CharSequence hint) {
        showCard(title, hint, true);
    }

    private void showCard(String title, CharSequence hint, boolean border) {
        if (border) {
            // normal card: small centered panel with accent border
            android.graphics.drawable.GradientDrawable cardBg =
                    new android.graphics.drawable.GradientDrawable();
            cardBg.setColor(bgColor);
            cardBg.setStroke(2, accent);
            cardBg.setCornerRadius(dpToPx(6.0f));
            bootScreen.setBackgroundDrawable(cardBg);
            int padH = (int) dpToPx(6.0f);
            int padV = (int) dpToPx(8.0f);
            bootScreen.setPadding(padH, padV, padH, padV);
            if (bootScreen instanceof android.widget.LinearLayout) {
                ((android.widget.LinearLayout) bootScreen).setGravity(android.view.Gravity.CENTER_HORIZONTAL);
            }
            android.view.ViewGroup.MarginLayoutParams lp =
                    (android.view.ViewGroup.MarginLayoutParams) bootScreen.getLayoutParams();
            lp.width = android.view.ViewGroup.LayoutParams.MATCH_PARENT;
            lp.height = android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
            int margin = (int) dpToPx(4.0f);
            lp.setMargins(margin, 0, margin, 0);
            bootScreen.setLayoutParams(lp);
            android.view.ViewGroup parent = (android.view.ViewGroup) bootScreen.getParent();
            if (parent != null && parent.getChildCount() > 1) {
                parent.getChildAt(0).setVisibility(View.VISIBLE);
            }
        } else {
            // boot card: full screen black, with a thick black border so no
            // launcher UI can show at the edges
            android.graphics.drawable.GradientDrawable blackBg =
                    new android.graphics.drawable.GradientDrawable();
            blackBg.setColor(android.graphics.Color.BLACK);
            blackBg.setStroke((int) dpToPx(8.0f), android.graphics.Color.BLACK);
            bootScreen.setBackgroundDrawable(blackBg);
            getWindow().getDecorView().setBackgroundDrawable(
                    new android.graphics.drawable.ColorDrawable(android.graphics.Color.BLACK));
            bootScreen.setPadding(0, 0, 0, 0);
            if (bootScreen instanceof android.widget.LinearLayout) {
                ((android.widget.LinearLayout) bootScreen).setGravity(android.view.Gravity.CENTER);
            }
            android.view.ViewGroup.MarginLayoutParams lp =
                    (android.view.ViewGroup.MarginLayoutParams) bootScreen.getLayoutParams();
            lp.width = android.view.ViewGroup.LayoutParams.MATCH_PARENT;
            lp.height = android.view.ViewGroup.LayoutParams.MATCH_PARENT;
            lp.setMargins(0, 0, 0, 0);
            bootScreen.setLayoutParams(lp);
            // make sure no launcher UI shines through at the edges
            android.view.ViewGroup parent = (android.view.ViewGroup) bootScreen.getParent();
            if (parent != null && parent.getChildCount() > 1) {
                parent.getChildAt(0).setVisibility(View.GONE);
            }
        }
        if (cardBasePx <= 0f) {
            cardBasePx = bootTitle.getTextSize();
        }
        String hintText = hint == null ? "" : hint.toString();
        int textColor = border ? accent : android.graphics.Color.WHITE;
        if (hintText.isEmpty()) {
            // No bottom text -> only the title
            bootGap.setVisibility(View.GONE);
            bootHint.setVisibility(View.GONE);
        } else {
            bootGap.setVisibility(View.VISIBLE);
            bootHint.setVisibility(View.VISIBLE);
            bootHint.setTextColor(textColor);
            bootHint.setTypeface(Typeface.SANS_SERIF);
            bootHint.setTextSize(TypedValue.COMPLEX_UNIT_PX,
                    fitText(hintText, false, hintBase(), cardTextWidth(), HINT_MAX_LINES));
            bootHint.setText(hint);
        }
        bootTitle.setVisibility(View.VISIBLE);
        bootTitle.setTextColor(textColor);
        bootTitle.setTypeface(Typeface.DEFAULT_BOLD);
        bootTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX,
                fitText(title, true, cardBasePx, cardTextWidth(), 4));
        bootTitle.setText(title);
        bootScreen.animate().cancel();
        bootScreen.setAlpha(1f);
        bootScreen.bringToFront();
        bootScreen.setVisibility(View.VISIBLE);
    }

    private void fadeOutCard() {
        if (bootScreen.getVisibility() != View.VISIBLE) {
            return;
        }
        bootScreen.animate().cancel();
        bootScreen.setAlpha(1f);
        bootScreen.setVisibility(View.VISIBLE);
        bootScreen.animate().alpha(0f).setDuration(220L)
                .withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        bootScreen.setAlpha(1f);
                        bootScreen.setVisibility(View.GONE);
                    }
                })
                .start();
    }

    private float hintBase() {
        if (hintBasePx <= 0f) {
            hintBasePx = bootHint.getTextSize();
        }
        return hintBasePx;
    }

    private float cardTextWidth() {
        return getResources().getDisplayMetrics().widthPixels - dpToPx(20.0f);
    }

    private boolean answerAsk(int keyCode) {
        int question = askMode;
        boolean answeredNo = keyCode != KeyEvent.KEYCODE_DPAD_CENTER
                && keyCode != KeyEvent.KEYCODE_ENTER;

        final String subjectPackage = askPackage;
        final String subjectPath = askPath;
        final String subjectLabel = askLabel;
        hideBootScreen();
        if (question == ASK_UNINSTALL) {
            return answerUninstallAsk(!answeredNo, subjectPackage, subjectLabel);
        }
        if (question == ASK_INSTALL) {
            return answerInstallAsk(!answeredNo, subjectPath, subjectLabel);
        }
        if (answeredNo) {
            return true;
        }
        if (question == ASK_REBOOT) {
            return answerRebootAsk();
        }
        if (question == ASK_UPDATE) {
            startUpdateRun();
            return true;
        }
        return answerShutdownAsk();
    }

    private boolean answerRebootAsk() {
        if (speakerControl.reboot()) {
            showBanner(getString(R.string.banner_speaker_reboot));
            return true;
        }
        showBanner(getString(R.string.error_speaker_reboot));
        return true;
    }

    private boolean answerShutdownAsk() {
        if (!PowerControl.shutdown(this)) {
            showBanner(getString(R.string.error_shutdown));
            return true;
        }
        showBusy(getString(R.string.banner_shutdown));
        return true;
    }

    private void showUninstallAsk() {
        MenuScreen screen = stack.peek();
        MenuItem row = screen == null ? null : screen.current();
        if (row == null || row.type != MenuItem.TYPE_APP_REMOVE) {
            return;
        }
        askPackage = row.payload;
        askLabel = screen.title;
        showCard(getString(R.string.uninstall_ask_title, screen.title),
                getString(R.string.uninstall_ask_hint));
        askMode = ASK_UNINSTALL;
    }

    private void startKill(final String packageName, final String label) {
        if (actionBusy || packageName == null) {
            return;
        }
        actionBusy = true;
        showBusy(getString(R.string.kill_busy));
        final AppController controller = appController;
        new Thread(new Runnable() {
            @Override
            public void run() {
                final int result = controller.killApp(packageName);
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        actionBusy = false;
                        clearBusy();
                        if (result == AppController.KILL_STOPPED) {
                            showBanner(getString(R.string.banner_killed, label));
                        } else if (result == AppController.KILL_NOT_RUNNING) {
                            showBanner(getString(R.string.banner_not_running, label));
                        } else {
                            showBanner(getString(R.string.error_kill, label));
                        }
                    }
                });
            }
        }).start();
    }

    private void showInstallAsk() {
        MenuItem row = currentRow();
        if (row == null || row.type != MenuItem.TYPE_INSTALL_APK) {
            return;
        }
        askPath = row.payload;
        askLabel = row.label;
        showCard(getString(R.string.install_ask_title, row.label),
                getString(R.string.install_ask_hint));
        askMode = ASK_INSTALL;
    }

    private MenuItem currentRow() {
        MenuScreen screen = stack.peek();
        return screen == null ? null : screen.current();
    }

    private boolean answerUninstallAsk(boolean confirm, String packageName,
            String label) {
        if (!confirm || actionBusy || packageName == null) {
            return true;
        }
        actionBusy = true;
        showBusy(getString(R.string.uninstall_busy));
        final AppController controller = appController;
        new Thread(new Runnable() {
            @Override
            public void run() {
                final boolean removed = controller.uninstall(packageName);
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        actionBusy = false;
                        clearBusy();
                        MenuScreen top = stack.peek();
                        if (top != null && MENU_APP_ACTION.equals(top.menuId)) {
                            stack.pop();
                        }
                        resetDefaultApp(packageName);
        apps = appStore.getLaunchableApps();
        refreshTopList();
        render();
                        if (removed) {
                            showBanner(getString(R.string.banner_removed, label));
                        } else {
                            showBanner(getString(R.string.error_uninstall, label));
                        }
                    }
                });
            }
        }).start();
        return true;
    }

    private boolean answerInstallAsk(boolean confirm, String path, String label) {
        if (!confirm || actionBusy || path == null) {
            return true;
        }
        actionBusy = true;
        showBusy(getString(R.string.install_busy));
        final ApkInstaller worker = apkInstaller;
        new Thread(new Runnable() {
            @Override
            public void run() {
                final ApkInstaller.Result result = worker.install(path);
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        actionBusy = false;
                        clearBusy();
        apps = appStore.getLaunchableApps();
        refreshTopList();
        render();
                        if (result.success) {
                            showBanner(getString(R.string.banner_installed, label));
                        } else if (!result.message.isEmpty()) {
                            showBanner(getString(R.string.error_install_reason,
                                    label, result.message));
                        } else {
                            showBanner(getString(R.string.error_install, label));
                        }
                    }
                });
            }
        }).start();
        return true;
    }

    private void resetDefaultApp(String packageName) {
        if (packageName.equals(config.getEffectiveDefaultApp(this))) {
            config.setDefaultApp(ConfigStore.DEFAULT_SELF);
        }
    }


    private void refreshTopList() {
        MenuScreen open = stack.peek();
        if (open == null || open.menuId == null) {
            return;
        }
        if (!MENU_ALL_APPS.equals(open.menuId) && !MENU_INSTALL.equals(open.menuId)) {
            return;
        }
        MenuScreen fresh = buildScreen(open.menuId);
        int last = Math.max(0, fresh.items.size() - 1);
        fresh.selected = Math.min(open.selected, last);
        stack.pop();
        stack.push(fresh);
    }

    private void startScrobbleUploadWithCard() {
        if (scrobbler == null || scrobbler.isUploadBusy()) {
            return;
        }
        showCard(getString(R.string.scrobble_uploading), "");
        scrobbler.setUploadCallback(new ScrobblerPlugin.UploadCallback() {
            @Override
            public void onProgress(final int uploaded, final int total) {
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (bootScreen.getVisibility() != View.VISIBLE) {
                            return;
                        }
                        bootTitle.setText(getString(R.string.scrobble_uploading));
                        bootHint.setText(uploaded + " / " + total);
                    }
                });
            }

            @Override
            public void onDone(final int uploaded, final int total) {
                ui.post(new Runnable() {
                    @Override
                    public void run() {
        ui.removeCallbacks(scrobbleTicker);
                        // Show the result in the card itself, then close it after a short pause
                        final String resultText;
                        if (total == 0) {
                            resultText = getString(R.string.scrobble_empty);
                        } else if (uploaded > 0) {
                            resultText = getString(R.string.scrobble_uploaded, uploaded, total);
                        } else {
                            resultText = getString(R.string.scrobble_failed);
                        }
                        showCard(resultText, "");
                        ui.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                hideBootScreen();
                                MenuScreen top = stack.peek();
                                if (top != null) {
                                    decorate(top);
                                    adapter.notifyDataSetChanged();
                                }
                            }
                        }, 1500L);
                    }
                });
            }
        });
        // Trigger the upload through the plugin and start the live ticker
        MenuScreen top = stack.peek();
        if (top != null) {
            plugins.activate(new MenuItem(MenuItem.TYPE_SCROBBLE_UPLOAD, null, ""), top.menuId);
        }
        ui.removeCallbacks(scrobbleTicker);
        ui.postDelayed(scrobbleTicker, TICK_MS);
    }

    /** Turn wifi on or off (runs in a worker because the connection check takes a while and is blocking */
    private void toggleWifi() {
        if (!wifi.isAvailable()) {
            showBanner(getString(R.string.wifi_unavailable));
            return;
        }
        if (actionBusy) {
            return;
        }
        if (wifi.isEnabled()) {
            wifi.disconnect();
            decorate(stack.peek());
            adapter.notifyDataSetChanged();
            showBanner(getString(R.string.wifi_turned_off));
            return;
        }
        if (!wifiConfig.isLoaded()) {
            showBanner(getString(R.string.wifi_no_config));
            return;
        }
        if (!wifiConfig.hasWifiCredentials()) {
            showBanner(getString(R.string.wifi_no_credentials));
            return;
        }
        actionBusy = true;
        showBusy(getString(R.string.wifi_connecting));
        final WifiControl wifiWorker = wifi;
        final WifiConfig config = wifiConfig;
        new Thread(new Runnable() {
            @Override
            public void run() {
                final int result = wifiWorker.connect(config);
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        actionBusy = false;
                        clearBusy();
                        decorate(stack.peek());
                        adapter.notifyDataSetChanged();
                        if (result == WifiControl.RESULT_OK) {
                            showBanner(getString(R.string.wifi_connected));
                        } else if (result == WifiControl.RESULT_NO_CONFIG) {
                            showBanner(getString(R.string.wifi_no_config));
                        } else {
                            showBanner(getString(R.string.wifi_failed));
                        }
                    }
                });
            }
        }).start();
    }

    /** Largest text size that keeps the text inside the given number of lines */
    private float fitText(String text, boolean bold, float basePx, float lineWidth, int maxLines) {
        float need = measureText(text, bold, basePx);
        if (lineWidth <= 0f || need <= lineWidth) {
            return basePx;
        }
        int lines = (int) Math.ceil(need / lineWidth);
        if (lines > maxLines) {
            lines = maxLines;
        }
        float size = basePx * (lines * lineWidth) / need * 0.98f;
        return size < basePx ? size : basePx;
    }

    private float measureText(String text, boolean bold, float sizePx) {
        textMeasure.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.SANS_SERIF);
        textMeasure.setTextSize(sizePx);
        return textMeasure.measureText(text);
    }

    private float spToPx(float sp) {
        return sp * getResources().getDisplayMetrics().scaledDensity;
    }

    private float dpToPx(float dp) {
        return dp * getResources().getDisplayMetrics().density;
    }

    private int listWidth() {
        if (listView.getWidth() > 0) {
            return listView.getWidth();
        }
        return getResources().getDisplayMetrics().widthPixels;
    }

    /** Show a message as a centered card, the same style as the update prompt */
    private void showBanner(String message) {
        if (askMode != ASK_NONE) {
            return;
        }
        banner.removeCallbacks(bannerHider);
        showCard(message, "");
        bannerTimed = true;
        bannerHider.run();
    }

    /** Busy message that stays as a card until clearBusy */
    private void showBusy(String message) {
        if (askMode != ASK_NONE) {
            return;
        }
        banner.removeCallbacks(bannerHider);
        showCard(message, "");
        bannerTimed = false;
    }

    private void clearBusy() {
        banner.removeCallbacks(bannerHider);
        if (askMode == ASK_NONE) {
            hideBootScreen();
        }
    }

    /** True while the card on screen is a timed banner, not a busy card */
    private boolean bannerTimed;

    private final Runnable bannerHider = new Runnable() {
        @Override
        public void run() {
            ui.postDelayed(new Runnable() {
                @Override
                public void run() {
                    // A key press may have taken the banner down already
                    if (askMode == ASK_NONE && bannerTimed) {
                        bannerTimed = false;
                        fadeOutCard();
                    }
                }
            }, 2600L);
        }
    };

    private void refreshCurrentScreen() {
        MenuScreen screen = stack.peek();
        if (screen != null) {
            decorate(screen);
        }
    }

    private void applyTheme() {
        boolean light = config.getTheme() == ConfigStore.THEME_LIGHT;
        if (light) {
            accent = black;
            bgColor = white;
            labelOff = black;
            valueOff = 0xFF606060;
            iconOff = 0xFF969696;
            batteryTint = 0xFF606060;
        } else {
            accent = white;
            bgColor = black;
            labelOff = white;
            valueOff = 0xFFB0B0B0;
            iconOff = 0x96FFFFFF;
            batteryTint = 0xFFB0B0B0;
        }
        // The root FrameLayout background follows the theme
        ViewGroup content = (ViewGroup) findViewById(android.R.id.content);
        if (content != null && content.getChildCount() > 0) {
            content.getChildAt(0).setBackgroundColor(bgColor);
        }
        // Refresh the title color if the view exists yet
        if (titleView != null) {
            titleView.setTextColor(labelOff);
        }
        // The header divider follows the accent color
        View divider = findViewById(R.id.header_divider);
        if (divider != null) {
            divider.setBackgroundColor(accent);
        }
        // The popup card follows the theme: background matches the screen, border and text are the accent color
        if (bootTitle != null) {
            bootTitle.setTextColor(accent);
        }
        if (bootHint != null) {
            bootHint.setTextColor(accent);
        }
        // The banner follows the theme too
        if (banner != null) {
            banner.setBackgroundColor(bgColor);
            banner.setTextColor(accent);
        }
        // The editor reading keeps the XML white, which vanishes on the light theme, so it follows the label color here
        if (editorText != null) {
            editorText.setTextColor(labelOff);
        }
    }

    private void render() {
        // Every navigation path lands here. 
        refreshCurrentScreen();
        if (isEditorOpen()) {
            // The editor replaces the list in the usual content area: the header stays, the reading sits in the center
            updateEditor();
            editorText.setVisibility(View.VISIBLE);
            listView.setVisibility(View.INVISIBLE);
        } else {
            editorText.setVisibility(View.GONE);
            listView.setVisibility(View.VISIBLE);
        }
        MenuScreen screen = stack.peek();
        adapter.setScreen(screen);
        if (screen == null) {
            headerIcon.setVisibility(View.GONE);
            applyTitle("", NO_ICON);
            return;
        }
        applyTitle(screen.title, screen.titleIconRes);
        scrollToSelection(screen.selected);
    }

    /** Title of the header and the glyph beside it */
    private void applyTitle(String title, int iconRes) {
        if (iconRes == NO_ICON || headerIcon == null) {
            headerIcon.setVisibility(View.GONE);
        } else {
            headerIcon.setVisibility(View.VISIBLE);
            UiTweaks.setGlyph(headerIcon, iconRes, MARKER_DP, accent);
        }
        float base = titleBasePx > 0f ? titleBasePx : titleView.getTextSize();
        titleBasePx = base;
        float free = titleWidth(iconRes != NO_ICON
                && headerIcon.getVisibility() == View.VISIBLE);
        float size = fitText(title, true, base, free, 1);
        float floor = spToPx(20.0f);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_PX, size < floor ? floor : size);
        titleView.setTextColor(labelOff);
        titleView.setText(title);
    }

    private float titleWidth(boolean withGlyph) {
        if (titleView.getWidth() > 0) {
            return titleView.getWidth();
        }
        Resources res = getResources();

        float width = res.getDisplayMetrics().widthPixels
                - res.getDimension(R.dimen.side_margin) * 3
                - res.getDimension(R.dimen.marker_size);
        if (withGlyph) {
            width -= res.getDimension(R.dimen.marker_size) + dpToPx(6.0f);
        }
        return width;
    }

    private void readBattery() {
        Intent sticky = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (sticky == null) {
            headerBattery.setVisibility(View.GONE);
            return;
        }
        int level = sticky.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = sticky.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        if (level < 0 || scale <= 0) {
            headerBattery.setVisibility(View.GONE);
            return;
        }
        int percent = Math.round(100f * level / scale);
        headerBattery.setTextColor(batteryTint);
        headerBattery.setText(percent + "%");
        headerBattery.setVisibility(View.VISIBLE);
    }

    private class RowAdapter extends BaseAdapter {

        private MenuScreen screen;

        private float labelPx;

        /** Cached background drawables to avoid per-scroll allocs */
        private final android.graphics.drawable.ColorDrawable selBgDrawable =
                new android.graphics.drawable.ColorDrawable();
        private final android.graphics.drawable.ColorDrawable clearDrawable =
                new android.graphics.drawable.ColorDrawable(0x00000000);

        void setScreen(MenuScreen screen) {
            this.screen = screen;
            labelPx = fitLabels(screen, listWidth());
            notifyDataSetChanged();
        }

        /** The widest label of a screen sets the size of every row on that screen */
        private float fitLabels(MenuScreen target, int width) {
            Resources res = getResources();
            float base = res.getDimension(R.dimen.text_label);
            if (target == null || target.items.isEmpty() || width <= 0) {
                return base;
            }
            float free = width
                    - res.getDimension(R.dimen.side_margin) * 2
                    - res.getDimension(R.dimen.row_label_gap);
            if (target.iconSlotReserved) {
                free -= res.getDimension(R.dimen.icon_size)
                        + res.getDimension(R.dimen.row_icon_gap);
            }
            float markerWidth = res.getDimension(R.dimen.marker_size);
            float size = base;
            for (MenuItem item : target.items) {
                float room = free;
                if (item.value != null) {
                    room -= res.getDimension(R.dimen.row_value_gap);
                    room -= Math.min(
                            measureText(item.value, false,
                                    res.getDimension(R.dimen.text_value)),
                            res.getDimension(R.dimen.value_max_width));
                }
                if (item.marker != MenuItem.MARKER_NONE) {
                    room -= markerWidth;
                }
                float need = measureText(item.label, true, base);
                if (need > room && room > 0f) {
                    size = Math.min(size, base * room / need * 0.98f);
                }
            }
            float floor = spToPx(16.0f);
            return size < floor ? floor : size;
        }

        @Override
        public int getCount() {
            return screen == null ? 0 : screen.items.size();
        }

        @Override
        public Object getItem(int position) {
            return screen.items.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            ViewGroup row;
            if (convertView instanceof ViewGroup) {
                row = (ViewGroup) convertView;
            } else {
                row = (ViewGroup) View.inflate(parent.getContext(),
                        R.layout.row_menu_item, null);
            }
            TextView label = (TextView) row.findViewById(R.id.row_label);
            TextView value = (TextView) row.findViewById(R.id.row_value);
            ImageView icon = (ImageView) row.findViewById(R.id.row_icon);
            ImageView marker = (ImageView) row.findViewById(R.id.row_marker);

            MenuItem item = screen.items.get(position);
            boolean selected = position == screen.selected;

            int selBg = accent;
            int selFg = bgColor;

            boolean alwaysBold = MENU_ALL_APPS.equals(screen.menuId)
                    && item.type == MenuItem.TYPE_OPEN
                    && MENU_INSTALL.equals(item.payload);
            label.setTypeface(selected || alwaysBold ? Typeface.DEFAULT_BOLD : Typeface.SANS_SERIF);
            label.setTextColor(selected ? selFg : labelOff);
            label.setTextSize(TypedValue.COMPLEX_UNIT_PX, labelPx);
            label.setText(item.label);

            // Visual center vs actual center, stupid workaround
            float nudge = labelPx * 0.13f;
            icon.setTranslationY(nudge);
            marker.setTranslationY(nudge);

            if (item.value == null) {
                value.setVisibility(View.GONE);
            } else {
                value.setVisibility(View.VISIBLE);
                value.setText(item.value);
                value.setTextColor(selected ? selFg : valueOff);
            }

            if (item.iconRes == NO_ICON || !screen.iconSlotReserved) {
                if (screen.iconSlotReserved) {
                    icon.setVisibility(View.INVISIBLE);
                } else {
                    icon.setVisibility(View.GONE);
                }
            } else {
                icon.setVisibility(View.VISIBLE);
                UiTweaks.setGlyph(icon, item.iconRes, 36, selected ? selFg : iconOff);
            }

            if (item.marker == MenuItem.MARKER_NONE) {
                marker.setVisibility(View.GONE);
            } else {
                int glyph = item.marker == MenuItem.MARKER_CHECK
                        ? R.drawable.ic_check : R.drawable.ic_chevron;
                marker.setVisibility(View.VISIBLE);
                UiTweaks.setGlyph(marker, glyph, MARKER_DP, selected ? selFg : iconOff);
            }

            android.graphics.drawable.ColorDrawable bg =
                    selected ? selBgDrawable : clearDrawable;
            if (selected) {
                selBgDrawable.setColor(selBg);
            }
            row.setBackgroundDrawable(bg);
            return row;
        }
    }

    private boolean isEditorOpen() {
        MenuScreen screen = stack.peek();
        return screen != null && (MENU_TIME_SET.equals(screen.menuId)
                || MENU_DATE_SET.equals(screen.menuId));
    }

    private boolean isDateEditorOpen() {
        MenuScreen screen = stack.peek();
        return screen != null && MENU_DATE_SET.equals(screen.menuId);
    }

    private boolean editorKeyDown(int keyCode) {
        switch (keyCode) {
            case KEY_MEDIA_PLAY: // Up button
            case KeyEvent.KEYCODE_DPAD_UP:
                Haptics.tick(this, keyCode, false);
                adjustField(-1);
                return true;
            case KEY_MEDIA_PAUSE: // Down button
            case KeyEvent.KEYCODE_DPAD_DOWN:
                Haptics.tick(this, keyCode, false);
                adjustField(1);
                return true;
            default:
                return false;
        }
    }

    private boolean editorKeyUp(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS: // Left button
                switchField(-1);
                return true;
            case KeyEvent.KEYCODE_MEDIA_NEXT: // Right button
                switchField(1);
                return true;
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                exitEditor();
                return true;
            case KEY_MEDIA_PLAY:
            case KeyEvent.KEYCODE_DPAD_UP:
            case KEY_MEDIA_PAUSE:
            case KeyEvent.KEYCODE_DPAD_DOWN:
                return true;
            default:
                return false;
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        // The guard sits before every other branch
        if (WakeGuard.holds(event.getKeyCode(), event.getAction())) {
            return true;
        }
        if (bootPending && bootScreen.getVisibility() == View.VISIBLE) {
            // The boot card waits for the default app launch, no button
            // may cancel or interfere with that launch
            return true;
        }
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            // Any button press takes a timed banner down at once
            if (bannerTimed) {
                bannerTimed = false;
                banner.removeCallbacks(bannerHider);
                fadeOutCard();
            }
            // On the time editor the Up/Down keys step the field on the down event already, so a held key steps it again and again
            if (isEditorOpen() && editorKeyDown(event.getKeyCode())) {
                return true;
            }
            // Move the selection on the down event for instant response
            int downKey = event.getKeyCode();
            if (downKey == KEY_MEDIA_PLAY || downKey == KeyEvent.KEYCODE_DPAD_UP) {
                if (event.getRepeatCount() == 0) {
                    Haptics.tick(this, downKey, false);
                    moveSelection(-1);
                }
                return true;
            }
            if (downKey == KEY_MEDIA_PAUSE || downKey == KeyEvent.KEYCODE_DPAD_DOWN) {
                if (event.getRepeatCount() == 0) {
                    Haptics.tick(this, downKey, false);
                    moveSelection(1);
                }
                return true;
            }
            return startHold(event);
        }
        if (event.getAction() != KeyEvent.ACTION_UP) {
            return super.dispatchKeyEvent(event);
        }
        int keyCode = event.getKeyCode();
        if (endHold(keyCode)) {
            // The long press asked its question already, the press that ends it should not directly answer that question then
            return true;
        }
        if (bootScreen.getVisibility() == View.VISIBLE) {
            if (askMode != ASK_NONE) {
                return answerAsk(keyCode);
            }
            if (launchPending) {
                // The loading card waits for the app, no button leaves it early
                return true;
            }
        }
        if (isEditorOpen() && editorKeyUp(keyCode)) {
            return true;
        }
        switch (keyCode) {
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS: // Left button
            case KeyEvent.KEYCODE_BACK:
                goBack();
                return true;
            case KeyEvent.KEYCODE_MEDIA_NEXT: // Right button
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                MenuScreen screen = stack.peek();
                activate(screen == null ? null : screen.current());
                return true;
            case KEY_MEDIA_PLAY: // Up button
            case KeyEvent.KEYCODE_DPAD_UP:
            case KEY_MEDIA_PAUSE: // Down button
            case KeyEvent.KEYCODE_DPAD_DOWN:
                // Already handled on ACTION_DOWN, ignore UP
                return true;
            default:
                return super.dispatchKeyEvent(event);
        }
    }

    private boolean startHold(KeyEvent event) {
        int keyCode = event.getKeyCode();
        if (event.getRepeatCount() != 0 || !isConfirmKey(keyCode)) {
            return super.dispatchKeyEvent(event);
        }
        Runnable action = longPressAction();
        if (action == null || bootScreen.getVisibility() == View.VISIBLE) {
            return super.dispatchKeyEvent(event);
        }
        holdKey = keyCode;
        holdAction = action;
        holdRan = false;
        ui.postDelayed(holdTimer, ViewConfiguration.getLongPressTimeout());
        return super.dispatchKeyEvent(event);
    }

    private Runnable longPressAction() {
        if (stack.size() == 1) {
            return shutdownHold;
        }
        MenuScreen screen = stack.peek();
        if (screen != null && MENU_ALL_APPS.equals(screen.menuId)) {
            return appActionsHold;
        }
        if (screen != null) {
            return plugins.longPressAction(screen);
        }
        return null;
    }

    /** screen for killing or removing app  */
    private void openAppActions() {
        MenuItem row = currentRow();
        if (row == null || row.type != MenuItem.TYPE_LAUNCH) {
            return;
        }
        List<MenuItem> items = new ArrayList<MenuItem>();
        items.add(new MenuItem(MenuItem.TYPE_APP_KILL, row.payload,
                getString(R.string.app_action_kill), R.drawable.ic_kill));
        items.add(new MenuItem(MenuItem.TYPE_APP_REMOVE, row.payload,
                getString(R.string.app_action_remove), R.drawable.ic_trash));
        MenuScreen screen = new MenuScreen(row.label, R.drawable.ic_apps, items);
        screen.menuId = MENU_APP_ACTION;
        decorate(screen);
        stack.push(screen);
        render();
    }

    private boolean endHold(int keyCode) {
        if (keyCode != holdKey) {
            return false;
        }
        ui.removeCallbacks(holdTimer);
        boolean ran = holdRan;
        holdKey = KeyEvent.KEYCODE_UNKNOWN;
        holdAction = null;
        holdRan = false;
        return ran;
    }

    private static boolean isConfirmKey(int keyCode) {
        return keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                || keyCode == KeyEvent.KEYCODE_ENTER;
    }
}
