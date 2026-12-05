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

    /** Delays between the launch checks (unless first launch, happens with 0 delay) */
    private static final long[] RETRY_DELAYS_MS =
            {500L, 1000L, 2000L, 3000L, 5000L, 5000L, 5000L};

    private AppController appController;
    private String defaultPackage;

    @Override
    public void onCreate() {
        super.onCreate();
        ConfigStore settings = new ConfigStore(this);
        Haptics.configure(settings.getHapticBase());

        ButtonRemapper.get(this).start();
        ScrobbleScheduler.arm(this);

        appController = new AppController(this);
        LAUNCH_EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    waitForSdcardConfig(settings);
                    decideAndLaunch(settings);
                } catch (Exception e) {
                    Log.e(TAG, "Default app launch failed", e);
                }
            }
        });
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
        fastLaunch();
        for (int attempt = 0; attempt < RETRY_DELAYS_MS.length; attempt++) {
            Thread.sleep(RETRY_DELAYS_MS[attempt]);
            if (appController.isRunning(defaultPackage)) {
                return;
            }
            fastLaunch();
        }
    }

    /* Faster way of launching the default app (event count is 0 so android
     * doesn't kill the app on slow, first boot after flash) */
    private void fastLaunch() {
        if (!RootShell.runBackground("monkey -p " + defaultPackage
                + " -c android.intent.category.LAUNCHER 0")) {
            appController.launchApp(defaultPackage);
        }
    }

}
