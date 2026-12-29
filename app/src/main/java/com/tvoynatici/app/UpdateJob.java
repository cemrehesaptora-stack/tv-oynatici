package com.tvoynatici.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

/** Günde bir kez yeni sürüme bakar ve bildirir. */
public class UpdateJob extends JobService {
    static void schedule(Context c) {
        JobScheduler jobs = c.getSystemService(JobScheduler.class);
        if (jobs.getPendingJob(1) != null) return;
        jobs.schedule(new JobInfo.Builder(1, new ComponentName(c, UpdateJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(24L * 60 * 60 * 1000)
                .setPersisted(true)
                .build());
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        new Thread(() -> {
            Update.check(this);
            tell();
            jobFinished(params, false);
        }).start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return false;
    }

    private void tell() {
        int latest = Store.prefs(this).getInt("latest", 0);
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (!Update.available(this) || !nm.areNotificationsEnabled()
                || Store.prefs(this).getInt("told", 0) == latest) return;
        nm.createNotificationChannel(new NotificationChannel(
                "upd", "Güncellemeler", NotificationManager.IMPORTANCE_DEFAULT));
        nm.notify(1, new Notification.Builder(this, "upd")
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle("TV Oynatıcı: yeni sürüm hazır")
                .setContentText("İndirmek için dokun")
                .setContentIntent(PendingIntent.getActivity(this, 0, Update.download(),
                        PendingIntent.FLAG_IMMUTABLE))
                .setAutoCancel(true)
                .build());
        Store.prefs(this).edit().putInt("told", latest).apply();
    }
}
