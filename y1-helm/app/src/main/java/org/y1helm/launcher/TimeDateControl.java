package org.y1helm.launcher;

import android.app.AlarmManager;
import android.content.Context;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/** Sets the clock and the time zone of the device */
public class TimeDateControl {


    private final AlarmManager alarmManager;

    public TimeDateControl(Context context) {
        alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
    }

    public static Calendar now() {
        return Calendar.getInstance();
    }

    public boolean setTime(Calendar moment) {
        long target = moment.getTimeInMillis();
        try {
            alarmManager.setTime(target);
            return true;
        } catch (Exception e) {
            // No SET_TIME permission, root sets the clock instead
        }
        return setTimeThroughRoot(target);
    }

    public boolean setTimeZone(String id) {
        boolean done;
        try {
            alarmManager.setTimeZone(id);
            done = true;
        } catch (Exception e) {
            // No SET_TIME permission, root sets the zone instead
        RootShell.run("service call alarm 5 s16 " + quote(id)
        + "; setprop persist.sys.timezone " + quote(id)
        + "; settings put system time_zone " + quote(id));
        String inlined_setTimeZoneThroughRoot_back_0 = RootShell.execOutput("getprop persist.sys.timezone");
            done = (inlined_setTimeZoneThroughRoot_back_0 != null && id.equals(inlined_setTimeZoneThroughRoot_back_0.trim()));
        }
        if (done) {
            // The default zone is cached per process. Set it here so this process shows the new zone right away
            TimeZone.setDefault(TimeZone.getTimeZone(id));
        }
        return done;
    }

    public static int currentZoneOffsetMinutes() {
        return TimeZone.getDefault().getRawOffset() / 60000;
    }

    private static boolean setTimeThroughRoot(long targetMillis) {
        Calendar utc = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        utc.setTimeInMillis(targetMillis);
        String arg = String.format(Locale.US, "%04d%02d%02d.%02d%02d%02d",
                utc.get(Calendar.YEAR), utc.get(Calendar.MONTH) + 1,
                utc.get(Calendar.DAY_OF_MONTH), utc.get(Calendar.HOUR_OF_DAY),
                utc.get(Calendar.MINUTE), utc.get(Calendar.SECOND));
        String output = RootShell.execOutput(
                "TZ=UTC date -s " + quote(arg) + "; date -u +%Y%m%d.%H%M%S");
        if (output == null) {
            return false;
        }
        long actual = readBackEpochMillis(output);
        return actual >= 0 && Math.abs(actual - targetMillis) <= 2000L;
    }

    private static long readBackEpochMillis(String output) {
        String[] lines = output.split("\n");
        SimpleDateFormat format = new SimpleDateFormat("yyyyMMdd.HHmmss", Locale.US);
        format.setLenient(false);
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        for (int i = lines.length - 1; i >= 0; i--) {
            String line = lines[i].trim();
            if (line.isEmpty()) {
                continue;
            }
            try {
                Date parsed = format.parse(line);
                return parsed == null ? -1L : parsed.getTime();
            } catch (ParseException e) {
                // Try the line before it
            }
        }
        return -1L;
    }

    /** Protect the value from the shell that su starts */
    private static String quote(String value) {
        return "'" + value.replace("'", "'\\''") + "'";
    }
}
