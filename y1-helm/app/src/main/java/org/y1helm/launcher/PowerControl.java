package org.y1helm.launcher;

import android.content.Context;
import android.content.Intent;
import android.util.Log;

/** Turns the device off */
public class PowerControl {

    private static final String TAG = "PowerControl";

    private static final String SHUTDOWN_ACTION =
            "android.intent.action.ACTION_REQUEST_SHUTDOWN";

    public static boolean shutdown(Context context) {
        Intent intent = new Intent(SHUTDOWN_ACTION);
        intent.putExtra("android.intent.extra.KEY_CONFIRM", false);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            context.startActivity(intent);
        } catch (Exception e) {
            Log.w(TAG, "shutdown request failed", e);
            return false;
        }
        return true;
    }
}
