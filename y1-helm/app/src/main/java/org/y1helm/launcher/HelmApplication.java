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
        if (!bootId.isEmpty()) {
            settings.setLastBootId(bootId);
        }
        appController = new AppController(this);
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

    /* Faster way of launching the default app */
    private void fastLaunch() {
        if (!RootShell.runBackground("monkey -p " + defaultPackage
                + " -c android.intent.category.LAUNCHER 1")) {
            appController.launchApp(defaultPackage);
        }
    }

}
