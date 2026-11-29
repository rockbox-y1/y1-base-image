package org.y1helm.launcher;

import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;

public class AppController {


    private final Context context;

    public AppController(Context context) {
        this.context = context;
    }

    public boolean launchApp(String packageName) {
        PackageManager pm = context.getPackageManager();
        Intent launchIntent;
        try {
            launchIntent = pm.getLaunchIntentForPackage(packageName);
        } catch (Exception unknownPackage) {
            return false;
        }
        return start(launchIntent);
    }

    public boolean uninstall(String packageName) {
        String output = RootShell.execOutput("pm uninstall " + packageName);
        return output != null && output.contains("Success");
    }

    public static final int KILL_STOPPED = 0;
    public static final int KILL_NOT_RUNNING = 1;

    public int killApp(String packageName) {
        boolean wasRunning = hasProcess(packageName);
        RootShell.run("am force-stop " + packageName);
        boolean stillRunning = hasProcess(packageName);
        if (!wasRunning && !stillRunning) {
            return KILL_NOT_RUNNING;
        }
        return stillRunning ? 2 : KILL_STOPPED;
    }

    private static boolean hasProcess(String packageName) {
        String output = RootShell.execOutput("ps");
        if (output == null) {
            return false;
        }
        for (String line : output.split("\n")) {
            String[] parts = line.trim().split("\\s+");
            if (parts.length == 0) {
                continue;
            }
            String name = parts[parts.length - 1];
            if (name.equals(packageName) || name.startsWith(packageName + ":")) {
                return true;
            }
        }
        return false;
    }

    public boolean launchSettings() {
        Intent explicit = new Intent();
        explicit.setComponent(new ComponentName("com.android.settings", "com.android.settings.Settings"));
        if (start(explicit)) {
            return true;
        }
        return start(new Intent("android.settings.SETTINGS"));
    }

    public boolean launchBluetoothSettings() {
        return start(new Intent("android.settings.BLUETOOTH_SETTINGS"));
    }

    public boolean isRunning(String packageName) {
        return packageName.equals(ForegroundApp.getRunningPackage(context));
    }

    public void applyScreenTimeout(int seconds) {
        int stored = seconds < 0 ? seconds : seconds * 10;
        RootShell.run("settings put system screen_timeout " + stored);
    }

    private boolean start(Intent intent) {
        if (intent == null) {
            return false;
        }
        PackageManager pm = context.getPackageManager();
        if (pm.resolveActivity(intent, 0) == null) {
            return false;
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            context.startActivity(intent);
            return true;
        } catch (ActivityNotFoundException e) {
            return false;
        }
    }
}
