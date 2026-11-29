package org.y1helm.launcher;

import android.content.Context;
import android.os.SystemClock;
import android.os.Vibrator;
import android.util.Log;

/** haptic feedback via vibration motor */
public final class Haptics {

    private static final String TAG = "Haptics";


    /** Lengths up to this many ms run in haptic engine mode, meaning
     * adaptive boost is dropped and the base length is used alone -> snappier click */
    private static int baseMs = 10;

    private static long lastPress;
    private static int runCount;

    private static boolean motorProblemLogged;

    private Haptics() {
    }

    public static void configure(int length) {
        baseMs = length;
    }

    public static void tick(Context context, int keyCode, boolean keyIsSwallowed) {
        if (keyIsSwallowed) {
            return;
        }
        if (keyCode != KeyNames.KEY_MEDIA_PLAY && keyCode != KeyNames.KEY_MEDIA_PAUSE) {
            return;
        }
        if (baseMs <= 0) {
            return;
        }
        long now = SystemClock.uptimeMillis();
        runCount = now - lastPress < 154L ? runCount + 1 : 1;
        lastPress = now;
        boolean engineMode = baseMs <= 3;
        triggerVibration(context, baseMs, engineMode ? 0 : boostFor(runCount));
    }

    private static int boostFor(int count) {
        if (count < 3) {
            return 20;
        }
        if (count < 7) {
            return 8;
        }
        if (count < 15) {
            return 2;
        }
        return 0;
    }

    private static void triggerVibration(final Context context, final int base, final int boost) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    Vibrator vibrator = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
                    if (vibrator == null) {
                        logMissingMotor("Vibrator service is null");
                        return;
                    }
                    if (!vibrator.hasVibrator()) {
                        logMissingMotor("No vibrator on this device");
                        return;
                    }
                    vibrator.vibrate(base + boost);
                } catch (Exception e) {
                    Log.e(TAG, "Vibration failed: " + e.getMessage());
                }
            }
        }).start();
    }

    private static void logMissingMotor(String message) {
        if (motorProblemLogged) {
            return;
        }
        motorProblemLogged = true;
        Log.e(TAG, message);
    }
}
