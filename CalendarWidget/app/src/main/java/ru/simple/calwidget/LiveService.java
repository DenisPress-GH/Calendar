package ru.simple.calwidget;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.database.ContentObserver;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.CalendarContract;
import android.util.Log;

/**
 * Постоянная служба: пока она работает, виджет обновляется сразу после любого изменения
 * календаря. В ожидании ничего не делает, только подписана на изменения.
 */
public class LiveService extends Service {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable update = () -> {
        CalendarWidget.noteBackground(this, "служба слежения");
        CalendarWidget.updateAll(this);
    };
    private ContentObserver observer;

    /** Запускает или останавливает службу в соответствии с настройкой. */
    static void sync(Context context) {
        Intent intent = new Intent(context, LiveService.class);
        if (!Settings.live(context) || context.checkSelfPermission(Manifest.permission.READ_CALENDAR)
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
                    // Синхронизация меняет много записей подряд: обновляемся один раз
                    // Повторяем позже: удаление может завершиться уже после сигнала
                    handler.removeCallbacks(update);
                    handler.postDelayed(update, 1000);
                    handler.postDelayed(update, 6000);
                    handler.postDelayed(update, 20000);
                }
            };
            getContentResolver().registerContentObserver(CalendarContract.CONTENT_URI, true, observer);
            // Пока служба не работала, календарь мог измениться
            handler.post(update);
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        if (observer != null) getContentResolver().unregisterContentObserver(observer);
        observer = null;
        handler.removeCallbacks(update);
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
