package org.y1helm.launcher;

import android.content.Context;
import android.content.res.AssetManager;

import java.io.Closeable;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/** Switches the internal speaker off and on */
public class SpeakerControl {

    public static final String POLICY_PATH = "/system/etc/audio_policy.conf";

    private static final String FILE_ON = "audio_policy_speaker.conf";
    private static final String FILE_OFF = "audio_policy_nospeaker.conf";

    public static final int STATE_UNKNOWN = -1;
    public static final int STATE_OFF = 0;
    public static final int STATE_ON = 1;

    /** Result of a write attempt */
    public static final int RESULT_OK = 0;
    public static final int RESULT_MISSING_FILE = 1;
    public static final int RESULT_WRITE_FAILED = 2;

    private final Context context;

    public SpeakerControl(Context context) {
        this.context = context;
    }


    public int readState() {
        String text = RootShell.exec("cat " + POLICY_PATH);
        if (text == null) {
            return STATE_UNKNOWN;
        }
        return text.contains("AUDIO_DEVICE_OUT_SPEAKER") ? STATE_ON : STATE_OFF;
    }

    public boolean prepare() {
        AssetManager assets = context.getAssets();
        File dir = context.getFilesDir();
        return copyAsset(assets, dir, FILE_ON)
                && copyAsset(assets, dir, FILE_OFF);
    }

    public int apply(boolean enable) {
        if (!prepare()) {
            return RESULT_MISSING_FILE;
        }
        File source = new File(context.getFilesDir(), enable ? FILE_ON : FILE_OFF);
        if (!source.exists() || source.length() <= 0) {
            return RESULT_MISSING_FILE;
        }
        String command = "mount -o rw,remount /system"
                + " && cp " + source.getAbsolutePath() + " " + POLICY_PATH
                + " && chmod 644 " + POLICY_PATH
                + " && mount -o ro,remount /system";
        return RootShell.run(command) ? RESULT_OK : RESULT_WRITE_FAILED;
    }

    public boolean reboot() {
        return RootShell.run("reboot");
    }

    private boolean copyAsset(AssetManager assets, File dir, String name) {
        File target = new File(dir, name);
        if (target.exists() && target.length() > 0) {
            return true;
        }
        InputStream in = null;
        OutputStream out = null;
        try {
            in = assets.open(name);
            out = new FileOutputStream(target);
            byte[] buffer = new byte[4096];
            int count = in.read(buffer);
            while (count > 0) {
                out.write(buffer, 0, count);
                count = in.read(buffer);
            }
            out.flush();
            return target.length() > 0;
        } catch (Exception e) {
            return false;
        } finally {
            close(in);
            close(out);
        }
    }

    private static void close(Closeable closeable) {
        if (closeable == null) {
            return;
        }
        try {
            closeable.close();
        } catch (Exception ignored) {
            // Closed stream stays closed
        }
    }
}
