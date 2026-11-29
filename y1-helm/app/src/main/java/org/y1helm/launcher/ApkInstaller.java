package org.y1helm.launcher;

import android.os.Environment;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class ApkInstaller {

    public static final int MAX_FILES = 60;

    public static class Result {

        public final boolean success;
        public final String message;

        public Result(boolean success, String message) {
            this.success = success;
            this.message = message == null ? "" : message;
        }
    }

    public List<ApkFile> scan() {
        List<ApkFile> found = new ArrayList<ApkFile>();
        Set<String> seen = new HashSet<String>();
        List<String> inlined_scanDirs_dirs_0 = new ArrayList<String>();
        String inlined_scanDirs_external_0 = Environment.getExternalStorageDirectory().getAbsolutePath();
        addDir(inlined_scanDirs_dirs_0, inlined_scanDirs_external_0);
        addDir(inlined_scanDirs_dirs_0, "/sdcard");
        addDir(inlined_scanDirs_dirs_0, inlined_scanDirs_external_0 + "/Download");
        addDir(inlined_scanDirs_dirs_0, "/sdcard/Download");
        List<String> dirs = (inlined_scanDirs_dirs_0);
        for (String dir : dirs) {
            File[] children = list(dir);
            if (children == null) {
                continue;
            }
            for (int i = 0; i < children.length; i++) {
                File file = children[i];
                if (!isArchive(file) || !seen.add(canonical(file.getAbsolutePath()))) {
                    continue;
                }
                found.add(new ApkFile(file.getAbsolutePath(), file.getName()));
            }
        }
        if (found.isEmpty()) {
            for (String dir : dirs) {
                scanThroughRoot(dir, found, seen);
            }
        }
        sortByName(found);
        if (found.size() > MAX_FILES) {
            return new ArrayList<ApkFile>(found.subList(0, MAX_FILES));
        }
        return found;
    }


    private static void addDir(List<String> dirs, String dir) {
        String key = canonical(dir);
        for (int i = 0; i < dirs.size(); i++) {
            if (canonical(dirs.get(i)).equals(key)) {
                return;
            }
        }
        dirs.add(dir);
    }

    /** List one folder, or null when the app may not list it */
    private static File[] list(String dir) {
        try {
            return new File(dir).listFiles();
        } catch (SecurityException e) {
            return null;
        }
    }

    private static void scanThroughRoot(String dir, List<ApkFile> found, Set<String> seen) {
        String command = "for f in " + quote(dir) + "/*.apk " + quote(dir) + "/*.APK; "
                + "do [ -f \"$f\" ] && echo \"$f\"; done";
        String output = RootShell.execOutput(command);
        if (output == null) {
            return;
        }
        String[] lines = output.split("\n");
        for (int i = 0; i < lines.length; i++) {
            String path = lines[i].trim();
            if (path.isEmpty()) {
                continue;
            }
            int slash = path.lastIndexOf('/');
            String name = slash >= 0 ? path.substring(slash + 1) : path;
            if (!isArchiveName(name)) {
                continue;
            }
            if (seen.add(canonical(path))) {
                found.add(new ApkFile(path, name));
            }
        }
    }

    /** Path with every symlink resolved for comparison */
    private static String canonical(String path) {
        try {
            return new File(path).getCanonicalPath();
        } catch (Exception e) {
            return path;
        }
    }

    public Result install(String path) {
        String output = RootShell.execOutput("pm install " + quote(path));
        if (output == null) {
            return new Result(false, "");
        }
        return new Result(output.contains("Success"), firstLine(output));
    }

    private static boolean isArchive(File file) {
        return file.isFile() && file.length() > 0 && isArchiveName(file.getName());
    }

    private static boolean isArchiveName(String name) {
        if (name.startsWith(".")) {
            return false;
        }
        return name.toLowerCase(Locale.US).endsWith(".apk");
    }

    /** Protect the path from the shell that su starts */
    private static String quote(String path) {
        return "'" + path.replace("'", "'\\''") + "'";
    }

    /** First line with letters in it. Empty when nothing was written */
    private static String firstLine(String output) {
        String[] lines = output.split("\n");
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (!line.isEmpty()) {
                return line;
            }
        }
        return "";
    }

    private static void sortByName(List<ApkFile> files) {
        Collections.sort(files, new Comparator<ApkFile>() {
            @Override
            public int compare(ApkFile first, ApkFile second) {
                return first.label.compareToIgnoreCase(second.label);
            }
        });
    }

    public static class ApkFile {

        public final String path;
        public final String label;

        public ApkFile(String path, String label) {
            this.path = path;
            this.label = label;
        }
    }
}
