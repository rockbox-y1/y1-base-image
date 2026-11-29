package org.y1helm.launcher;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Lists the apps the user can see and launch */
public class LaunchableAppStore {

    /** Ignore some stuff */
    private static final String[] HIDDEN = {
            "com.mediatek.",
            "com.android.",
            "org.liskovsoft.androidtv.rukeyboard",
            "com.macxen.memclear",
            "com.svox.pico",
    };

    /** Apps whose menu name differs from the name they carry */
    private static final Map<String, Integer> MENU_NAMES =
            new HashMap<String, Integer>();

    static {
        MENU_NAMES.put(ButtonRemapper.PACKAGE_STOCK_Y1, R.string.name_stock_player);
    }

    /** Sort priority of specific apps */
    private static final Map<String, Integer> SORT_PRIORITY =
            new HashMap<String, Integer>();

    static {
        SORT_PRIORITY.put(ButtonRemapper.PACKAGE_ROCKBOX, 0);
        SORT_PRIORITY.put(ButtonRemapper.PACKAGE_STOCK_Y1, 1);
    }

    public static class AppEntry {
        public final String packageName;
        public final String label;

        public AppEntry(String packageName, String label) {
            this.packageName = packageName;
            this.label = label;
        }
    }

    private final Context context;

    public LaunchableAppStore(Context context) {
        this.context = context;
    }

    public List<AppEntry> getLaunchableApps() {
        List<AppEntry> all = getAllLaunchableApps();
        List<AppEntry> visible = new ArrayList<AppEntry>(all.size());
        for (AppEntry entry : all) {
            if (!isHidden(entry.packageName)) {
                visible.add(entry);
            }
        }
        return visible;
    }

    public List<AppEntry> getAllLaunchableApps() {
        Intent intent = new Intent(Intent.ACTION_MAIN);
        intent.addCategory(Intent.CATEGORY_LAUNCHER);
        PackageManager pm = context.getPackageManager();
        List<ResolveInfo> matches = pm.queryIntentActivities(intent, 0);
        Map<String, String> labels = new HashMap<String, String>();
        String ownPackage = context.getPackageName();
        for (ResolveInfo info : matches) {
            if (info.activityInfo == null) {
                continue;
            }
            String packageName = info.activityInfo.packageName;
            if (packageName.equals(ownPackage)) {
                continue;
            }
            if (!labels.containsKey(packageName)) {
                labels.put(packageName, labelFor(pm, info, packageName));
            }
        }
        List<AppEntry> result = new ArrayList<AppEntry>();
        for (Map.Entry<String, String> entry : labels.entrySet()) {
            result.add(new AppEntry(entry.getKey(), entry.getValue()));
        }
        Collections.sort(result, new Comparator<AppEntry>() {
            @Override
            public int compare(AppEntry left, AppEntry right) {
        Integer inlined_priorityOf_priority_0 = SORT_PRIORITY.get(left.packageName);
                int leftPriority = (inlined_priorityOf_priority_0 == null ? 100 : inlined_priorityOf_priority_0);
        Integer inlined_priorityOf_priority_1 = SORT_PRIORITY.get(right.packageName);
                int rightPriority = (inlined_priorityOf_priority_1 == null ? 100 : inlined_priorityOf_priority_1);
                if (leftPriority != rightPriority) {
                    return leftPriority - rightPriority;
                }
                return left.label.compareToIgnoreCase(right.label);
            }
        });
        return result;
    }


    private String labelFor(PackageManager pm, ResolveInfo info, String packageName) {
        Integer nameRes = MENU_NAMES.get(packageName);
        if (nameRes != null) {
            return context.getString(nameRes);
        }
        CharSequence loaded = info.loadLabel(pm);
        return loaded == null ? packageName : loaded.toString();
    }

    private static boolean isHidden(String packageName) {
        for (String hidden : HIDDEN) {
            if (hidden.endsWith(".")
                    ? packageName.startsWith(hidden)
                    : packageName.equals(hidden)) {
                return true;
            }
        }
        return false;
    }
}
