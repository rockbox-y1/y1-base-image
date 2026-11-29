package org.y1helm.launcher;

import android.content.Context;
import android.util.Log;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;

/** Runs the scrobble upload on a regular basis when the user set a schedule */
public final class ScrobbleScheduler {

    private static final String TAG = "ScrobbleScheduler";

    private static final ScheduledExecutorService EXECUTOR =
            Executors.newSingleThreadScheduledExecutor(new ThreadFactory() {
                @Override
                public Thread newThread(Runnable runnable) {
                    Thread thread = new Thread(runnable, "ScrobbleUpload");
                    thread.setDaemon(true);
                    return thread;
                }
            });

    private static ScheduledFuture<?> task;

    private ScrobbleScheduler() {
    }

    public static synchronized void arm(Context context) {
        if (task != null) {
            task.cancel(false);
            task = null;
        }
        ConfigStore store = new ConfigStore(context);
        int interval = store.getScrobbleSchedule();
        if (interval <= 0) {
            Log.d(TAG, "schedule off");
            return;
        }
        final Context appContext = context.getApplicationContext();
        task = EXECUTOR.scheduleWithFixedDelay(new Runnable() {
            @Override
            public void run() {
                runOnce(appContext);
            }
        }, interval, interval, TimeUnit.SECONDS);
        Log.d(TAG, "schedule armed: every " + interval + " s");
    }

    private static void runOnce(Context context) {
        try {
            WifiControl wifi = new WifiControl(context);
            WifiConfig wifiConfig = new WifiConfig();
            ConfigStore store = new ConfigStore(context);
            ScrobbleUploader uploader =
                    new ScrobbleUploader(context, wifi, wifiConfig, store);
            ScrobbleUploader.Result result = uploader.uploadNew();
            Log.d(TAG, "scheduled run: uploaded " + result.uploaded
                    + " of " + result.total);
        } catch (Exception e) {
            Log.e(TAG, "scheduled run failed: " + e.getMessage());
        }
    }
}
