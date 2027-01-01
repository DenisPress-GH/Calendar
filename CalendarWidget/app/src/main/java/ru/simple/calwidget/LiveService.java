package ru.simple.calwidget;

import android.Manifest;
import android.accounts.Account;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.database.ContentObserver;
import android.database.Cursor;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.CalendarContract;
import android.util.Log;

import java.util.HashSet;
import java.util.Set;

/**
 * Постоянная служба: обновляет виджет сразу после любого изменения календаря.
 * В ожидании ничего не делает, только подписана на изменения.
 */
public class LiveService extends Service {
    static boolean running;

    private static final long SYNC_PAUSE = 60000;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable update = () -> CalendarWidget.updateAll(this, "служба");
    private long syncedAt = -SYNC_PAUSE;
    private ContentObserver observer;

    static void sync(Context context) {
        Intent intent = new Intent(context, LiveService.class);
        if (context.checkSelfPermission(Manifest.permission.READ_CALENDAR)
                != PackageManager.PERMISSION_GRANTED) {
            context.stopService(intent);
            return;
        }
        try {
            context.startForegroundService(intent);
        } catch (IllegalStateException e) {
            // Из фона Android разрешает запуск не всегда; запустим при следующем случае
            Log.w("CalWidget", "служба не запущена: " + e);
        }
    }

    /**
     * Google Календарь убирает удалённое из общей базы только после синхронизации.
     * Не чаще раза в минуту: сама синхронизация тоже вызывает сигналы об изменениях.
     */
    private void requestSync() {
        if (SystemClock.elapsedRealtime() - syncedAt < SYNC_PAUSE) return;
        syncedAt = SystemClock.elapsedRealtime();
        try (Cursor c = getContentResolver().query(CalendarContract.Calendars.CONTENT_URI,
                new String[]{CalendarContract.Calendars.ACCOUNT_NAME, CalendarContract.Calendars.ACCOUNT_TYPE},
                CalendarContract.Calendars.SYNC_EVENTS + "=1", null, null)) {
            Set<Account> accounts = new HashSet<>();
            while (c != null && c.moveToNext()) {
                accounts.add(new Account(c.getString(0), c.getString(1)));
            }
            Bundle extras = new Bundle();
            extras.putBoolean(ContentResolver.SYNC_EXTRAS_MANUAL, true);
            extras.putBoolean(ContentResolver.SYNC_EXTRAS_EXPEDITED, true);
            for (Account account : accounts) {
                ContentResolver.requestSync(account, CalendarContract.AUTHORITY, extras);
            }
        } catch (RuntimeException e) {
            Log.w("CalWidget", "синхронизация не запрошена: " + e);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        NotificationChannel channel = new NotificationChannel("live", "Слежение за календарём",
                NotificationManager.IMPORTANCE_MIN);
        getSystemService(NotificationManager.class).createNotificationChannel(channel);
        Notification notification = new Notification.Builder(this, "live")
                .setSmallIcon(R.drawable.ic_agenda)
                .setContentTitle("Виджет следит за календарём")
                .setContentIntent(PendingIntent.getActivity(this, 3,
                        new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE))
                .build();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(1, notification);
        }
        if (observer == null && checkSelfPermission(Manifest.permission.READ_CALENDAR)
                == PackageManager.PERMISSION_GRANTED) {
            observer = new ContentObserver(handler) {
                @Override
                public void onChange(boolean selfChange) {
                    requestSync();
                    // Записей меняется много подряд: обновляемся один раз,
                    // и ещё раз позже, потому что удаление может завершиться после сигнала
                    handler.removeCallbacks(update);
                    handler.postDelayed(update, 1000);
                    handler.postDelayed(update, 10000);
                }
            };
            getContentResolver().registerContentObserver(CalendarContract.CONTENT_URI, true, observer);
            running = true;
            // Пока служба не работала, календарь мог измениться
            handler.post(update);
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        if (observer != null) getContentResolver().unregisterContentObserver(observer);
        observer = null;
        running = false;
        handler.removeCallbacks(update);
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
