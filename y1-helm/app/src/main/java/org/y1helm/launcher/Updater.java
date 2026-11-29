package org.y1helm.launcher;

import android.content.Context;

import java.io.Closeable;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Enumeration;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Finds the update archive, unpacks it and starts the script inside it */
public class Updater {

    public static final String ARCHIVE_PATH = "/sdcard/update.zip";
    public static final String SCRIPT_NAME = "update.sh";
    public static final String LOG_PATH = "/sdcard/update.log";
    private static final String FOLDER = "update";

    /** Result of a preparation run */
    public static final int RESULT_MISSING = 0;
    public static final int RESULT_EMPTY = 1;
    public static final int RESULT_BAD_ARCHIVE = 2;
    public static final int RESULT_UNSAFE_ENTRY = 3;
    public static final int RESULT_NO_SCRIPT = 4;
    public static final int RESULT_WRITE_FAILED = 5;
    public static final int RESULT_READY = 6;

    private final Context context;

    public Updater(Context context) {
        this.context = context;
    }

    public int prepare() {
        File archive = new File(ARCHIVE_PATH);
        if (!archive.exists()) {
            // The app UID cannot stat /sdcard on this device because the sdcard is mode 770 owned by media_rw. 
            String rootCheck = RootShell.exec("test -s \"" + ARCHIVE_PATH + "\" && echo yes || echo no");
            if (rootCheck == null || !rootCheck.trim().equals("yes")) {
                // Distinguish missing from empty via root
                String existsCheck = RootShell.exec("test -e \"" + ARCHIVE_PATH + "\" && echo yes || echo no");
                if (existsCheck == null || !existsCheck.trim().equals("yes")) {
                    return RESULT_MISSING;
                }
                return RESULT_EMPTY;
            }
        }
        if (archive.length() <= 0) {
            String rootSize = RootShell.exec("stat -c %s \"" + ARCHIVE_PATH + "\" 2>/dev/null || echo 0");
            if (rootSize != null && !rootSize.trim().isEmpty()) {
                try {
                    if (Long.parseLong(rootSize.trim()) <= 0) {
                        return RESULT_EMPTY;
                    }
                } catch (NumberFormatException e) {
                    return RESULT_EMPTY;
                }
            } else {
                return RESULT_EMPTY;
            }
        }
        ZipFile zip;
        try {
            zip = new ZipFile(archive);
        } catch (IOException e) {
            // The direct open may fail even when root can read the file. 
            File copy = new File(context.getFilesDir(), "update-copy.zip");
            byte[] data = RootShell.execBytes("cat \"" + ARCHIVE_PATH + "\"");
            if (data == null || data.length == 0) {
                return RESULT_BAD_ARCHIVE;
            }
            try {
                FileOutputStream out = new FileOutputStream(copy);
                out.write(data);
                out.close();
                zip = new ZipFile(copy);
            } catch (IOException e2) {
                return RESULT_BAD_ARCHIVE;
            }
        }
        try {
            return unpack(zip);
        } finally {
            closeQuietly(zip);
        }
    }

    private int unpack(ZipFile zip) {
        File staging = new File(context.getFilesDir(), "update-staging");
        File target = new File(context.getFilesDir(), FOLDER);
        deleteTree(staging);
        Enumeration<? extends ZipEntry> entries = zip.entries();
        if (!entries.hasMoreElements()) {
            return RESULT_EMPTY;
        }
        if (!staging.mkdirs()) {
            return RESULT_WRITE_FAILED;
        }
        while (entries.hasMoreElements()) {
            ZipEntry entry = entries.nextElement();
            String name = entry.getName();
            if (!isSafeName(name)) {
                deleteTree(staging);
                return RESULT_UNSAFE_ENTRY;
            }
            File out = new File(staging, name);
            if (!inside(out, staging)) {
                deleteTree(staging);
                return RESULT_UNSAFE_ENTRY;
            }
            if (entry.isDirectory()) {
                if (!out.mkdirs() && !out.isDirectory()) {
                    deleteTree(staging);
                    return RESULT_WRITE_FAILED;
                }
                continue;
            }
            File parent = out.getParentFile();
            if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
                deleteTree(staging);
                return RESULT_WRITE_FAILED;
            }
            if (!copy(zip, entry, out)) {
                deleteTree(staging);
                return RESULT_WRITE_FAILED;
            }
        }
        if (!new File(staging, SCRIPT_NAME).isFile()) {
            deleteTree(staging);
            return RESULT_NO_SCRIPT;
        }
        if (!replace(target, staging)) {
            deleteTree(staging);
            return RESULT_WRITE_FAILED;
        }
        return RESULT_READY;
    }

    /** True for a name that stays inside the unpacked folder */
    private static boolean isSafeName(String name) {
        if (name == null || name.isEmpty()) {
            return false;
        }
        if (name.startsWith("/") || name.startsWith("\\")) {
            return false;
        }
        String[] parts = name.split("[/\\\\]");
        for (int i = 0; i < parts.length; i++) {
            if ("..".equals(parts[i])) {
                return false;
            }
        }
        return true;
    }

    private static boolean inside(File file, File folder) {
        try {
            String base = folder.getCanonicalPath();
            String path = file.getCanonicalPath();
            return path.startsWith(base + File.separator);
        } catch (IOException e) {
            return false;
        }
    }

    private static boolean copy(ZipFile zip, ZipEntry entry, File out) {
        InputStream in = null;
        OutputStream output = null;
        try {
            in = zip.getInputStream(entry);
            output = new FileOutputStream(out);
            byte[] buffer = new byte[8192];
            int count = in.read(buffer);
            while (count > 0) {
                output.write(buffer, 0, count);
                count = in.read(buffer);
            }
            output.flush();
            return true;
        } catch (IOException e) {
            return false;
        } finally {
            closeQuietly(in);
            closeQuietly(output);
        }
    }

    /** Move the unpacked files into place. The old set disappears */
    private static boolean replace(File target, File staging) {
        deleteTree(target);
        return target.getParentFile() != null && staging.renameTo(target);
    }

    private static void closeQuietly(ZipFile zip) {
        try {
            zip.close();
        } catch (IOException e) {
            // Every read of the archive is over at this point
        }
    }

    private static void closeQuietly(Closeable resource) {
        if (resource == null) {
            return;
        }
        try {
            resource.close();
        } catch (IOException e) {
            // Every read and write of the resource is over at this point
        }
    }

    private static void deleteTree(File file) {
        if (file == null || !file.exists()) {
            return;
        }
        File[] children = file.listFiles();
        if (children != null) {
            for (int i = 0; i < children.length; i++) {
                deleteTree(children[i]);
            }
        }
        if (!file.delete()) {
            // A leftover file disappears on the next run
        }
    }


    public boolean launch() {
        String directory = (new File(context.getFilesDir(), FOLDER).getAbsolutePath());
        String command = "cd " + directory
                + " && nohup sh ./" + SCRIPT_NAME + " > " + LOG_PATH + " 2>&1 </dev/null &";
        return RootShell.runBackground(command);
    }
}
