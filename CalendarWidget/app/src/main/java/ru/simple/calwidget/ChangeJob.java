package ru.simple.calwidget;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.provider.CalendarContract;

/** Обновляет виджет, когда меняется календарь. */
public class ChangeJob extends JobService {
    private static final int ID = 1;

    static void schedule(Context context) {
        JobScheduler scheduler = context.getSystemService(JobScheduler.class);
        if (scheduler.getPendingJob(ID) != null) return;
        scheduler.schedule(info(context));
    }

    private static JobInfo info(Context context) {
        return new JobInfo.Builder(ID, new ComponentName(context, ChangeJob.class))
                .addTriggerContentUri(new JobInfo.TriggerContentUri(CalendarContract.CONTENT_URI,
                        JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS))
                .setTriggerContentUpdateDelay(1000)
                .setTriggerContentMaxDelay(10000)
                .build();
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        // Запасной путь на случай, если система остановила службу
        if (!LiveService.running) CalendarWidget.updateAll(this, "задача");
        // Триггер одноразовый, поэтому ставим задачу заново
        getSystemService(JobScheduler.class).schedule(info(this));
        return false;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return false;
    }
}
