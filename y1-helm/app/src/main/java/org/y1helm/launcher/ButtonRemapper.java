package org.y1helm.launcher;

import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.hardware.input.InputManager;
import android.media.AudioManager;
import android.util.Log;
import android.view.InputEvent;
import android.view.KeyEvent;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;


/** Remaps the hardware media buttons while another app is focussed */
public class ButtonRemapper {

    private static final String TAG = "ButtonRemapper";

    /** These apps handle the media keys themselves. Never remap */
    public static final String PACKAGE_ROCKBOX = "org.rockbox";
    public static final String PACKAGE_STOCK_Y1 = "com.innioasis.y1";

    private static final int INJECT_INPUT_EVENT_MODE_ASYNC = 0;

    private static ButtonRemapper instance;

    private final Context context;
    private final AudioManager audioManager;
    private final AppKeyMap keyMap;
    private final ForegroundApp foregroundApp;
    private final ComponentName receiverName;
    private final Map<Integer, Integer> builtinMap = new HashMap<Integer, Integer>();

    private boolean running;

    private boolean launcherVisible;

    private Method injectMethod;
    private InputManager inputManager;
    private boolean injectionBroken;

    private ButtonRemapper(Context context) {
        this.context = context.getApplicationContext();
        this.audioManager = (AudioManager) this.context.getSystemService(Context.AUDIO_SERVICE);
        this.keyMap = new AppKeyMap();
        this.foregroundApp = new ForegroundApp(this.context);
        this.receiverName = new ComponentName(this.context, MediaKeyReceiver.class);

        builtinMap.put(Integer.valueOf(KeyEvent.KEYCODE_MEDIA_NEXT),
                Integer.valueOf(KeyEvent.KEYCODE_DPAD_RIGHT));
        builtinMap.put(Integer.valueOf(KeyEvent.KEYCODE_MEDIA_PREVIOUS),
                Integer.valueOf(KeyEvent.KEYCODE_DPAD_LEFT));
        builtinMap.put(Integer.valueOf(KeyNames.KEY_MEDIA_PLAY),
                Integer.valueOf(KeyEvent.KEYCODE_DPAD_UP));
        builtinMap.put(Integer.valueOf(KeyNames.KEY_MEDIA_PAUSE),
                Integer.valueOf(KeyEvent.KEYCODE_DPAD_DOWN));
        builtinMap.put(Integer.valueOf(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE),
                Integer.valueOf(KeyEvent.KEYCODE_DPAD_CENTER));
    }

    public static synchronized ButtonRemapper get(Context context) {
        if (instance == null) {
            instance = new ButtonRemapper(context);
        }
        return instance;
    }

    public synchronized void start() {
        try {
            audioManager.registerMediaButtonEventReceiver(receiverName);
            running = true;
            Log.i(TAG, "Registered as media button event receiver");
        } catch (Exception e) {
            Log.e(TAG, "Could not register the media button event receiver", e);
        }
    }

    public void invalidateForeground() {
        foregroundApp.invalidate();
    }

    public void setLauncherVisible(boolean visible) {
        launcherVisible = visible;
    }

    public synchronized void stop() {
        if (!running) {
            return;
        }
        try {
            audioManager.unregisterMediaButtonEventReceiver(receiverName);
        } catch (Exception e) {
            Log.e(TAG, "Could not unregister the media button event receiver", e);
        }
        running = false;
    }

    /** True for the apps that must receive the untouched media key */
    public boolean isPassThrough(String packageName) {
        if (packageName == null) {
            return false;
        }
        if (PACKAGE_ROCKBOX.equals(packageName) || PACKAGE_STOCK_Y1.equals(packageName)) {
            return true;
        }
        return context.getPackageName().equals(packageName);
    }

    synchronized void handleBroadcast(MediaKeyReceiver receiver, Intent intent) {
        if (intent == null || !Intent.ACTION_MEDIA_BUTTON.equals(intent.getAction())) {
            return;
        }
        KeyEvent key = (KeyEvent) intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT);
        if (key == null) {
            return;
        }
        int keyCode = key.getKeyCode();
        int action = key.getAction();
        if (action != KeyEvent.ACTION_DOWN && action != KeyEvent.ACTION_UP) {
            return;
        }
        boolean pressed = action == KeyEvent.ACTION_DOWN;
        // The wake guard only applies when the launcher itself owns the screen. pause() -> screen dark when another app
        // is focussed, so calling holds() there would swallow the first media key as a wake press and the remapper would never run
        String packageName = foregroundApp.getPackage();
        boolean launcherForeground = packageName == null
                ? launcherVisible
                : context.getPackageName().equals(packageName);
        Log.d(TAG, "BC key=" + keyCode + " pkg=" + packageName
                + " launcherFg=" + launcherForeground + " visible=" + launcherVisible);
        if (launcherForeground && WakeGuard.holds(keyCode, action)) {
            return;
        }
        if (isPassThrough(packageName)) {
            if (pressed && (PACKAGE_ROCKBOX.equals(packageName)
                    || PACKAGE_STOCK_Y1.equals(packageName))) {
                // Rockbox and the stock app handle the media keys in their own window
                Log.d(TAG, "Pass through key " + keyCode + " for " + packageName);
                Haptics.tick(context, keyCode, false);
            }
            return;
        }
        if (packageName == null && launcherVisible) {
            // The package could not be read while the launcher owns the
            // screen. Its own key handling already covers the key
            return;
        }
        Map<Integer, Integer> mappings = keyMap.get(packageName);
        if (mappings == null) {
            // No key map statement for this package. Fall back to the
            // mediaToDpad mapping of the old MediaButtonReceiver
            mappings = builtinMap;
        } else if (isIdentity(mappings)) {
            // The key map of this app sends every key to itself. 
            Log.d(TAG, "Identity key map for " + describe(packageName)
                    + ", key " + keyCode + " passes through");
            if (pressed) {
                Haptics.tick(context, keyCode, false);
            }
            return;
        }
        Integer target = mappings.get(Integer.valueOf(keyCode));
        if (target == null) {
            return;
        }
        if (target.intValue() == KeyNames.UNCHANGED) {
            // The app wants the original key, both halfs reach it and no
            // key is injected, so a long press stays a long press
            Log.d(TAG, "Key " + keyCode + " in " + describe(packageName) + " stays the same");
            if (pressed) {
                Haptics.tick(context, keyCode, false);
            }
            return;
        }
        if (target.intValue() == KeyNames.NONE) {
            if (pressed) {
                Log.d(TAG, "Swallowed key " + keyCode + " for " + packageName);
                // No key reaches any app, tick records the swallow and
                // adds nothing to the fast run counter
                Haptics.tick(context, keyCode, true);
            }
            abort(receiver);
            return;
        }
        int injected = target.intValue();
        if (pressed) {
            Log.d(TAG, "Key " + keyCode + " in " + describe(packageName) + " becomes " + injected);
            // Next to the injection, never inside injectHalf
            Haptics.tick(context, keyCode, false);
            startRepeatTimer(key, injected);
        } else {
            stopRepeatTimer();
        }
        injectHalf(key.getDownTime(), key.getEventTime(), action, injected, key.getRepeatCount(),
                key.getMetaState());
        abort(receiver);
    }

    // ------------------------------------------------------------------ Repeat// synthesis ------------------------------------------------------------------



    private android.os.HandlerThread repeatThread;
    private android.os.Handler repeatHandler;
    private int repeatKeyCode = -1;
    private long repeatDownTime;
    private int repeatCount;

    private final Runnable repeatRunnable = new Runnable() {
        @Override
        public void run() {
            if (repeatKeyCode < 0) {
                return;
            }
            repeatCount++;
            long now = android.os.SystemClock.uptimeMillis();
            injectHalf(repeatDownTime, now, KeyEvent.ACTION_DOWN, repeatKeyCode,
                    repeatCount, 0);
            repeatHandler.postDelayed(this, 80L);
        }
    };

    private synchronized void startRepeatTimer(KeyEvent original, int injected) {
        stopRepeatTimer();
        if (repeatThread == null) {
            repeatThread = new android.os.HandlerThread("RemapRepeat");
            repeatThread.start();
        }
        if (repeatHandler == null) {
            repeatHandler = new android.os.Handler(repeatThread.getLooper());
        }
        repeatKeyCode = injected;
        repeatDownTime = original.getDownTime();
        repeatCount = 0;
        repeatHandler.postDelayed(repeatRunnable, 400L);
    }

    private synchronized void stopRepeatTimer() {
        if (repeatHandler != null) {
            repeatHandler.removeCallbacks(repeatRunnable);
        }
        repeatKeyCode = -1;
        repeatCount = 0;
    }

    private static String describe(String packageName) {
        return packageName == null ? "unknown app" : packageName;
    }

    private static boolean isIdentity(Map<Integer, Integer> map) {
        if (map.isEmpty()) {
            return false;
        }
        for (Map.Entry<Integer, Integer> entry : map.entrySet()) {
            if (!entry.getKey().equals(entry.getValue())) {
                return false;
            }
        }
        return true;
    }

    private static void abort(BroadcastReceiver receiver) {
        try {
            receiver.abortBroadcast();
        } catch (IllegalStateException e) {
            Log.d(TAG, "Broadcast was not ordered, cannot abort it");
        }
    }

    /** Deliver one half of a press to the app on the screen */
    private void injectHalf(long downTime, long eventTime, int action, int keyCode, int repeat,
            int metaState) {
        if (inject(new KeyEvent(downTime, eventTime, action, keyCode, repeat, metaState))) {
            return;
        }
        if (action == KeyEvent.ACTION_DOWN) {
            RootShell.run("input keyevent " + keyCode);
        }
    }

    private boolean inject(KeyEvent event) {
        if (injectionBroken) {
            return false;
        }
        try {
            if (injectMethod == null) {
                inputManager = (InputManager) context.getSystemService(Context.INPUT_SERVICE);
                injectMethod = InputManager.class.getMethod("injectInputEvent",
                        InputEvent.class, int.class);
            }
            Object result = injectMethod.invoke(inputManager, event, INJECT_INPUT_EVENT_MODE_ASYNC);
            return result == null || Boolean.TRUE.equals(result);
        } catch (Throwable t) {
            injectionBroken = true;
            Log.w(TAG, "injectInputEvent is not usable: " + t);
            return false;
        }
    }

    /** Receives the media key broadcasts */
    public static class MediaKeyReceiver extends BroadcastReceiver {

        @Override
        public void onReceive(Context context, Intent intent) {
            final PendingResult result = goAsync();
            final ButtonRemapper remapper = ButtonRemapper.get(context);
            final MediaKeyReceiver self = this;
            new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        remapper.handleBroadcast(self, intent);
                    } finally {
                        result.finish();
                    }
                }
            }).start();
        }
    }
}
