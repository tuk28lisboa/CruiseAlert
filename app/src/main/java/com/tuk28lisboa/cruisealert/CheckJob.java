package com.tuk28lisboa.cruisealert;

import android.app.job.JobParameters;
import android.app.job.JobService;

/** Runs the downloads in the background, off the main thread. */
public class CheckJob extends JobService {
    @Override
    public boolean onStartJob(final JobParameters params) {
        final String kind = params.getExtras().getString("kind", "nightly");
        final boolean force = params.getExtras().getInt("force", 0) == 1;
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    if ("vera".equals(kind)) Checker.vera(getApplicationContext());
                    else Checker.nightly(getApplicationContext(), force);
                } catch (Throwable ignored) {
                } finally {
                    jobFinished(params, false);
                }
            }
        }).start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return false;
    }
}
