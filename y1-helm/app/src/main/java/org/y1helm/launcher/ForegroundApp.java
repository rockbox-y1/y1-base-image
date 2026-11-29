package org.y1helm.launcher;

import android.app.ActivityManager;
import android.content.Context;
import android.os.SystemClock;

import java.util.List;

/** Reports the package of the app that is currently focussed */
public class ForegroundApp {


    private final Context context;
    private final ActivityManager activityManager;

    private String cachedPackage;
    private long cachedAt;

    public ForegroundApp(Context context) {
        this.context = context.getApplicationContext();
        this.activityManager = (ActivityManager) this.context
                .getSystemService(Context.ACTIVITY_SERVICE);
    }

    public static String getRunningPackage(Context context) {
        return new ForegroundApp(context).getPackage();
    }

    /** Returns a package name, or null if nothing is focussed */
    public String getPackage() {
        long now = SystemClock.uptimeMillis();
        if (cachedPackage != null && now - cachedAt < Long.MAX_VALUE) {
            return cachedPackage;
        }
        String found = fromRunningTasks();
        cachedPackage = found;
        cachedAt = now;
        return found;
    }

    public void invalidate() {
        cachedPackage = null;
        cachedAt = 0L;
    }

    private String fromRunningTasks() {
        try {
            List<ActivityManager.RunningTaskInfo> tasks = activityManager.getRunningTasks(1);
            if (tasks == null || tasks.isEmpty()) {
                return null;
            }
            ActivityManager.RunningTaskInfo top = tasks.get(0);
            if (top.topActivity == null) {
                return null;
            }
            return top.topActivity.getPackageName();
        } catch (Exception e) {
            return null;
        }
    }
}
