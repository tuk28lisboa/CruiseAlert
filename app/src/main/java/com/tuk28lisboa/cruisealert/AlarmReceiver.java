package com.tuk28lisboa.cruisealert;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** The evening alarm: start the check and set tomorrow evening's alarm. */
public class AlarmReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        Alarms.runNightlyJob(c, Alarms.JOB_NIGHTLY, false);
        Alarms.scheduleEvening(c);
    }
}
