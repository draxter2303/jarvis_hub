package com.draxter.jarvishub;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

/** Ogni 3 ore rilegge il calendario e riscrive i file di esportazione (anche dopo il riavvio). */
public class SyncJob extends JobService {

    static final int ID = 7;

    public static void schedule(Context c) {
        JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (js == null) return;
        for (JobInfo j : js.getAllPendingJobs()) if (j.getId() == ID) return;
        JobInfo info = new JobInfo.Builder(ID, new ComponentName(c, SyncJob.class))
                .setPeriodic(3 * 3600_000L)
                .setPersisted(true)
                .build();
        try { js.schedule(info); } catch (Exception ignored) {}
    }

    @Override
    public boolean onStartJob(final JobParameters params) {
        Export.background(new Runnable() {
            @Override
            public void run() {
                PlanReader.refresh(getApplicationContext());
                Export.writeNow(getApplicationContext());
                jobFinished(params, false);
            }
        });
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) { return true; }
}
