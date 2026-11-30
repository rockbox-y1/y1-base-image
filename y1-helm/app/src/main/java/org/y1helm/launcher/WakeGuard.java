package org.y1helm.launcher;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.SystemClock;
import android.util.Log;
import android.view.KeyEvent;

/** Decides whether the launcher may act on a button press */
public final class WakeGuard {

    private static final String TAG = "WakeGuard";

    private static boolean screenDark;
    private static int wakeKey = -1;
    private static int wakeAction = -1;
    private static long wakeUntil;

    /** The activity the guard cleans itself up from */
    private static Activity owner;

    /** Watches for the screen going dark */
    private static OffReceiver receiver;

    private WakeGuard() {
    }

    /** Starts the guard. Call it after {@code
     * setContentView}, as the screen state needs a view tree */
    public static void init(Activity activity) {
        if (activity == null) {
            return;
        }
        owner = activity;
        screenDark = false;
        wakeKey = -1;
        receiver = new OffReceiver();
        activity.registerReceiver(receiver, new IntentFilter(Intent.ACTION_SCREEN_OFF));
    }

    public static void pause() {
        wakeKey = -1;
    }

    /** focussed again, drop any pending center press */
    public static void resume() {
        wakeKey = -1;
        wakeAction = -1;
        wakeUntil = 0;
    }

    public static boolean holds(int keyCode, int action) {
        if (isWakeExempt(keyCode)) {
            return false;
        }
        if (screenDark) {
            // The screen was dark when this event arrived. 
            screenDark = false;
            wakeKey = keyCode;
            wakeAction = action;
            wakeUntil = SystemClock.elapsedRealtime() + 1500;
            return true;
        }
        if (keyCode == wakeKey && action != wakeAction
                && SystemClock.elapsedRealtime() < wakeUntil) {
            // The other half of that same wake press, a later press of the same key lands outside the window and acts as usual
            wakeKey = -1;
            wakeAction = -1;
            return true;
        }
        return false;
    }

    /** Keys the player handles itself, they always reach their target */
    private static boolean isWakeExempt(int keyCode) {
        return keyCode == 3 || keyCode == 24 || keyCode == 25
                || keyCode == 26 || keyCode == 164
                || keyCode == android.view.KeyEvent.KEYCODE_BACK;
    }

    public static void finish() {
        if (owner == null) {
            return;
        }
        try {
            if (receiver != null) {
                owner.unregisterReceiver(receiver);
            }
        } catch (RuntimeException error) {
            Log.w(TAG, "screen off receiver stayed registered", error);
        }
        receiver = null;
        owner = null;
        screenDark = false;
        wakeKey = -1;
        wakeAction = -1;
        wakeUntil = 0;
    }

    /** Records the moment the screen goes dark */
    private static class OffReceiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            screenDark = true;
        }
    }
}
