package org.y1helm.launcher;

import android.app.Application;
import android.util.Log;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;

/** Starts the stuff that must run as long as the process lives */
public class HelmApplication extends Application {

    private static final String TAG = "HelmLaunch";

    /** Delivers the launch retries */
    private static final ScheduledExecutorService LAUNCH_EXECUTOR =
            Executors.newSingleThreadScheduledExecutor(new ThreadFactory() {
                @Override
                public Thread newThread(Runnable runnable) {
                    Thread thread = new Thread(runnable, "Launch");
                    thread.setDaemon(false);
                    return thread;
                }
            });

    private static final long LAUNCH_WATCH_MS = 120000L;
    private static final long LAUNCH_CHECK_MS = 2000L;

    private static final long BOOT_SETTLE_MAX_MS = 30000L;
    private static final long BOOT_SETTLE_POLL_MS = 500L;
    private static final long BOOT_SETTLE_QUIET_MS = 2000L;

    public static volatile boolean freshBootAtStart = true;

    private AppController appController;
    private String defaultPackage;

    @Override
    public void onCreate() {
        super.onCreate();
        ConfigStore settings = new ConfigStore(this);
        String bootId = ConfigStore.currentBootId(this);
        freshBootAtStart = bootId.isEmpty() || !bootId.equals(settings.getLastBootId());
        Haptics.configure(settings.getHapticBase());

        ButtonRemapper.get(this).start();
        ScrobbleScheduler.arm(this);

        appController = new AppController(this);
        LAUNCH_EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    waitForBootCompleted();
                    settleAfterBoot();
                    waitForSdcardConfig(settings);
                    decideAndLaunch(settings);
                } catch (Exception e) {
                    Log.e(TAG, "Default app launch failed", e);
                }
            }
        });
    }

    private void waitForBootCompleted() {
        for (int attempt = 0; attempt < 120; attempt++) {
            String done = RootShell.execOutput("getprop sys.boot_completed");
            if (done != null && done.trim().equals("1")) {
                return;
            }
            try {
                Thread.sleep(1000L);
            } catch (InterruptedException e) {
                return;
            }
        }
        Log.w(TAG, "boot never completed, launching anyway");
    }

    /* On boot a bunch of config changes are happening that will restart launching apps.
     * On a longer boot (e.g. first boot after flashing), this can result in Android
     * giving up entirely. So let's wait for a bit until all is settled. */
    private void settleAfterBoot() {
        long deadline = System.currentTimeMillis() + BOOT_SETTLE_MAX_MS;
        String last = null;
        long lastChange = System.currentTimeMillis();
        while (System.currentTimeMillis() < deadline) {
            String cfg = currentConfig();
            if (cfg == null) {
                // dumpsys unavailable, don't stall the launch on it
                return;
            }
            long now = System.currentTimeMillis();
            if (!cfg.equals(last)) {
                last = cfg;
                lastChange = now;
            } else if (now - lastChange >= BOOT_SETTLE_QUIET_MS) {
                return;
            }
            try {
                Thread.sleep(BOOT_SETTLE_POLL_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
        Log.w(TAG, "config never settled, launching anyway");
    }

    private static String currentConfig() {
        String out = RootShell.execOutput("dumpsys activity | grep -m1 'mConfiguration:'");
        if (out == null) {
            return null;
        }
        int i = out.indexOf("mConfiguration:");
        return i < 0 ? null : out.substring(i).trim();
    }

    /* The sdcard may not be mounted yet when the app starts, wait for it so the default app is known before we launch it */
    private void waitForSdcardConfig(final ConfigStore settings) {
        for (int attempt = 0; attempt < 120 && !settings.isLoaded(); attempt++) {
            if (ConfigStore.sdcardConfigReadable()) {
                settings.reload();
                Haptics.configure(settings.getHapticBase());
                return;
            }
            try {
                Thread.sleep(1000L);
            } catch (InterruptedException e) {
                return;
            }
        }
        if (!settings.isLoaded()) {
            Log.w(TAG, "sdcard config never became readable, using fallback default app");
        }
    }

    private void decideAndLaunch(ConfigStore settings) {
        /* Nothing configured (fresh install): fall back to Rockbox or stock */
        String defaultApp = settings.getEffectiveDefaultApp(this);
        if (defaultApp == null || ConfigStore.DEFAULT_SELF.equals(defaultApp)) {
            return;
        }
        // Only auto-launch on a fresh boot.
        String bootId = ConfigStore.currentBootId(this);
        String lastBootId = settings.getLastBootId();
        if (!bootId.isEmpty() && bootId.equals(lastBootId)) {
            return;
        }
        // never persist boot state before the real config was read,
        // otherwise an unreadable sdcard would be overwritten with defaults
        if (!bootId.isEmpty() && settings.isLoaded()) {
            settings.setLastBootId(bootId);
        }
        defaultPackage = defaultApp;
        scheduleLaunchRetry();
    }

    /** Hand the retry chain to the worker (worker runs it off the main thread) */
    private void scheduleLaunchRetry() {
        LAUNCH_EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    retryLaunch();
                } catch (Exception e) {
        Log.e(TAG, "Default app " + defaultPackage + " never came up", e);
                }
            }
        });
    }

    private void retryLaunch() throws InterruptedException {
        appController.launchApp(defaultPackage);
        long deadline = System.currentTimeMillis() + LAUNCH_WATCH_MS;
        while (System.currentTimeMillis() < deadline) {
            Thread.sleep(LAUNCH_CHECK_MS);
            if (appController.isRunning(defaultPackage)) {
                return;
            }
            if (!AppController.hasProcess(defaultPackage)) {
                /* only relaunch if defaultPackage is not running yet */
                appController.launchApp(defaultPackage);
            }
        }
    }

}
