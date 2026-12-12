package com.tuk28lisboa.cruisealert;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.PersistableBundle;

import java.util.Calendar;

/** Sets the evening alarm and the background jobs. */
public class Alarms {
    static final int JOB_NIGHTLY = 100, JOB_VERA = 200, JOB_NOW = 300;

    /** Evening alarm at the chosen time (next occurrence). */
    public static void scheduleEvening(Context c) {
        Store st = new Store(c);
        Calendar t = Calendar.getInstance();
        t.set(Calendar.HOUR_OF_DAY, st.hour());
        t.set(Calendar.MINUTE, st.minute());
        t.set(Calendar.SECOND, 0);
        t.set(Calendar.MILLISECOND, 0);
        if (t.getTimeInMillis() <= System.currentTimeMillis() + 60000) t.add(Calendar.DAY_OF_MONTH, 1);

        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pi = PendingIntent.getBroadcast(c, 1, new Intent(c, AlarmReceiver.class), flags);
        if (Build.VERSION.SDK_INT >= 23) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t.getTimeInMillis(), pi);
        } else {
            am.set(AlarmManager.RTC_WAKEUP, t.getTimeInMillis(), pi);
        }
    }

    /** Run the evening check as soon as there's internet (or within 2 hours regardless). */
    public static void runNightlyJob(Context c, int jobId, boolean forceNotify) {
        PersistableBundle extras = new PersistableBundle();
        extras.putString("kind", "nightly");
        extras.putInt("force", forceNotify ? 1 : 0);
        JobInfo job = new JobInfo.Builder(jobId, new ComponentName(c, CheckJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setOverrideDeadline(2 * 60 * 60 * 1000L)
                .setExtras(extras)
                .build();
        JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (js != null) js.schedule(job);
    }

    /** Look for the Vera Cruz every 3 hours. */
    public static void scheduleVera(Context c) {
        JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (js == null) return;
        for (JobInfo j : js.getAllPendingJobs()) if (j.getId() == JOB_VERA) return; // already set
        PersistableBundle extras = new PersistableBundle();
        extras.putString("kind", "vera");
        JobInfo job = new JobInfo.Builder(JOB_VERA, new ComponentName(c, CheckJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(3 * 60 * 60 * 1000L)
                .setPersisted(true)
                .setExtras(extras)
                .build();
        js.schedule(job);
    }

    public static void setupAll(Context c) {
        scheduleEvening(c);
        scheduleVera(c);
    }
}
