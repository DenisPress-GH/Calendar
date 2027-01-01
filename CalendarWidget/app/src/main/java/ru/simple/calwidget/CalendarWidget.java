package ru.simple.calwidget;

import android.Manifest;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.TypedValue;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.CalendarContract;
import android.provider.CalendarContract.Instances;
import android.text.format.DateFormat;
import android.widget.RemoteViews;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.TimeUnit;

public class CalendarWidget extends AppWidgetProvider {

    private static class Event {
        int day;          // юлианский номер дня
        boolean allDay;
        long begin;
        long end;
        long id;
        String title;
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        if (!AppWidgetManager.ACTION_APPWIDGET_UPDATE.equals(intent.getAction())) {
            updateAll(context);
        }
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        updateAll(context);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager, int id, Bundle options) {
        updateAll(context);
    }

    static void updateAll(Context context) {
        String time = new SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(new Date());
        try {
            int count = redraw(context);
            Settings.prefs(context).edit()
                    .putString("status", "Виджетов: " + count + ", обновление в " + time).apply();
        } catch (RuntimeException e) {
            Settings.prefs(context).edit().putString("status", "Ошибка в " + time + ": " + e).apply();
        }
    }

    private static int redraw(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        int[] ids = manager.getAppWidgetIds(new ComponentName(context, CalendarWidget.class));
        if (ids.length == 0) return 0;

        List<Event> events = new ArrayList<>();
        long nextRefresh = nextMidnight();
        String message = null;
        if (context.checkSelfPermission(Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
            message = "Откройте приложение и разрешите доступ к календарю";
        } else {
            try {
                nextRefresh = load(context, events, nextRefresh);
                if (events.isEmpty()) message = "Нет событий";
            } catch (RuntimeException e) {
                message = "Не удалось прочитать календарь";
            }
        }

        for (int id : ids) {
            manager.updateAppWidget(id, build(context, id, manager.getAppWidgetOptions(id), message));
        }
        ChangeJob.schedule(context);

        PendingIntent refresh = PendingIntent.getBroadcast(context, 0,
                new Intent(context, CalendarWidget.class).setAction("ru.simple.calwidget.REFRESH"),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        context.getSystemService(AlarmManager.class).set(AlarmManager.RTC, nextRefresh, refresh);
        return ids.length;
    }

    private static long nextMidnight() {
        Calendar c = Calendar.getInstance();
        c.add(Calendar.DAY_OF_MONTH, 1);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 5);
        return c.getTimeInMillis();
    }

    private static int julianDay(long millis) {
        long local = millis + TimeZone.getDefault().getOffset(millis);
        return (int) (local / TimeUnit.DAYS.toMillis(1)) + 2440588;
    }

    private static long load(Context context, List<Event> out, long nextRefresh) {
        long now = System.currentTimeMillis();
        int today = julianDay(now);
        int last = today + Settings.daysAhead(context) - 1;

        Uri.Builder uri = Instances.CONTENT_BY_DAY_URI.buildUpon();
        ContentUris.appendId(uri, today);
        ContentUris.appendId(uri, last);
        String[] columns = {Instances.TITLE, Instances.BEGIN, Instances.END,
                Instances.ALL_DAY, Instances.START_DAY, Instances.END_DAY,
                Instances.EVENT_ID};
        // Пока календари не выбраны в настройках, показываем видимые в приложении «Календарь»
        Set<String> hidden = Settings.hiddenCalendars(context);
        String calendars = CalendarContract.Calendars.VISIBLE + "=1";
        if (hidden != null) {
            List<String> ids = new ArrayList<>();
            for (String id : hidden) ids.add(String.valueOf(Long.parseLong(id)));
            calendars = ids.isEmpty() ? "1=1"
                    : Instances.CALENDAR_ID + " NOT IN (" + String.join(",", ids) + ")";
        }
        String where = calendars + " AND ("
                + Instances.SELF_ATTENDEE_STATUS + " IS NULL OR "
                + Instances.SELF_ATTENDEE_STATUS + "!="
                + CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED + ")";

        try (Cursor c = context.getContentResolver().query(uri.build(), columns, where, null, null)) {
            if (c == null) return nextRefresh;
            while (c.moveToNext()) {
                long begin = c.getLong(1);
                long end = c.getLong(2);
                boolean allDay = c.getInt(3) == 1;
                if (!allDay) {
                    if (end < now && Settings.hideEnded(context)) continue;
                    if (end > now) nextRefresh = Math.min(nextRefresh, end + 1000);
                }
                int from = Math.max(c.getInt(4), today);
                int to = Math.min(c.getInt(5), last);
                for (int day = from; day <= to; day++) {  // многодневные: по строке на день
                    Event e = new Event();
                    e.day = day;
                    e.allDay = allDay;
                    e.begin = begin;
                    e.end = end;
                    e.id = c.getLong(6);
                    String title = c.getString(0);
                    e.title = title == null || title.isEmpty() ? "(без названия)" : title;
                    out.add(e);
                }
            }
        }
        Collections.sort(out, (a, b) -> {
            if (a.day != b.day) return Integer.compare(a.day, b.day);
            if (a.allDay != b.allDay) return a.allDay ? -1 : 1;
            return Long.compare(a.begin, b.begin);
        });
        return nextRefresh;
    }

    private static RemoteViews build(Context context, int id, Bundle options, String message) {
        Locale ru = new Locale("ru");
        Date now = new Date();
        // Чередуем два одинаковых макета: тогда лаунчер строит виджет заново, а не берёт старый фон
        RemoteViews views = new RemoteViews(context.getPackageName(),
                Settings.revision(context) % 2 == 0 ? R.layout.widget : R.layout.widget_alt);
        views.setTextViewText(R.id.weekday, new SimpleDateFormat("EEEE", ru).format(now));
        views.setTextViewText(R.id.day, new SimpleDateFormat("d", ru).format(now));
        String full = new SimpleDateFormat("d MMMM", ru).format(now);
        views.setTextViewText(R.id.month, full.substring(full.indexOf(' ') + 1));

        int color = Settings.textColor(context);
        int laterColor = Settings.secondaryColor(context);
        int size = Settings.textSize(context);
        float scale = Settings.dateSize(context) / 100f;

        int argb = Settings.backgroundColor(context);
        switch (Settings.backgroundMethod(context)) {
            case 1:   // картинка с нужным цветом и прозрачностью
                views.setImageViewBitmap(R.id.background, background(context, options));
                break;
            case 2:   // белая фигура, цвет и прозрачность задаются отдельно
                views.setImageViewResource(R.id.background, R.drawable.bg_shape);
                views.setInt(R.id.background, "setColorFilter", 0xFF000000 | argb);
                views.setInt(R.id.background, "setImageAlpha", argb >>> 24);
                break;
            default:  // простая заливка всего виджета
                views.setInt(R.id.root, "setBackgroundColor", argb);
        }
        views.setTextColor(R.id.weekday, color);
        views.setTextColor(R.id.day, color);
        views.setTextColor(R.id.month, color);
        views.setTextViewTextSize(R.id.weekday, TypedValue.COMPLEX_UNIT_SP, 9.5f * scale);
        views.setTextViewTextSize(R.id.day, TypedValue.COMPLEX_UNIT_SP, 34 * scale);
        views.setTextViewTextSize(R.id.month, TypedValue.COMPLEX_UNIT_SP, 12 * scale);

        views.setInt(R.id.divider, "setBackgroundColor", Settings.dividerColor(context));
        // Прокручиваемый список: строки передаются вместе с виджетом, одной командой
        RemoteViews.RemoteCollectionItems.Builder items = new RemoteViews.RemoteCollectionItems.Builder()
                .setViewTypeCount(1)
                .setHasStableIds(false);
        List<RemoteViews> rows = rows(context);
        for (int i = 0; i < rows.size(); i++) items.addItem(i, rows.get(i));
        views.setRemoteAdapter(R.id.list, items.build());
        views.setEmptyView(R.id.list, R.id.empty);
        views.setTextViewText(R.id.empty, message == null ? "" : message);
        views.setTextColor(R.id.empty, color);
        views.setTextViewTextSize(R.id.empty, TypedValue.COMPLEX_UNIT_SP, size);
        int mutable = Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0;
        views.setPendingIntentTemplate(R.id.list, PendingIntent.getActivity(context, 2,
                new Intent(context, OpenEventActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT | mutable));

        // Невидимая зона в правом верхнем углу открывает настройки
        views.setOnClickPendingIntent(R.id.settings, PendingIntent.getActivity(context, 1,
                new Intent(context, MainActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));

        // Нажатие открывает календарь; без разрешения открывает это приложение
        Intent open = context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
                ? new Intent(Intent.ACTION_VIEW, Uri.parse("content://com.android.calendar/time/" + now.getTime()))
                : new Intent(context, MainActivity.class);
        views.setOnClickPendingIntent(R.id.root, PendingIntent.getActivity(context, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        return views;
    }

    /** Фон с рамкой рисуем картинкой: так цвет и прозрачность не зависят от лаунчера. */
    private static Bitmap background(Context context, Bundle options) {
        int width = Math.max(100, Math.min(600, options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 300)));
        int height = Math.max(100, Math.min(900, options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 180)));
        float k = 1f;
        Bitmap bitmap = Bitmap.createBitmap((int) (width * k), (int) (height * k), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        RectF rect = new RectF(k, k, bitmap.getWidth() - k, bitmap.getHeight() - k);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Settings.backgroundColor(context));
        canvas.drawRoundRect(rect, 24 * k, 24 * k, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(k);
        paint.setColor(Settings.borderColor(context));
        canvas.drawRoundRect(rect, 24 * k, 24 * k, paint);
        return bitmap;
    }

    /** Строки списка. */
    static List<RemoteViews> rows(Context context) {
        List<RemoteViews> rows = new ArrayList<>();
        if (context.checkSelfPermission(Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
            return rows;
        }
        List<Event> events = new ArrayList<>();
        try {
            load(context, events, Long.MAX_VALUE);
        } catch (RuntimeException e) {
            return rows;
        }
        int color = Settings.textColor(context);
        int later = Settings.secondaryColor(context);
        int size = Settings.textSize(context);
        int gap = Math.round(Settings.rowGap(context) * context.getResources().getDisplayMetrics().density);
        int today = julianDay(System.currentTimeMillis());
        SimpleDateFormat date = new SimpleDateFormat("d MMM", new Locale("ru"));
        for (int i = 0; i < events.size() && i < 100; i++) {
            Event e = events.get(i);
            StringBuilder text = new StringBuilder();
            if (e.day != today && Settings.showDate(context)) {
                Calendar c = Calendar.getInstance();
                c.add(Calendar.DAY_OF_MONTH, e.day - today);
                text.append('[').append(date.format(c.getTime())).append("] ");
            }
            if (!e.allDay && Settings.showTime(context)) {
                text.append(DateFormat.getTimeFormat(context).format(new Date(e.begin))).append(' ');
            }
            text.append(e.title);
            RemoteViews row = new RemoteViews(context.getPackageName(), R.layout.row);
            row.setTextViewText(R.id.text, text.toString());
            row.setTextColor(R.id.text, e.day == today ? color : later);
            row.setTextViewTextSize(R.id.text, TypedValue.COMPLEX_UNIT_SP, size);
            row.setViewPadding(R.id.text, 0, gap, 0, gap);
            row.setOnClickFillInIntent(R.id.text, new Intent()
                    .putExtra("id", e.id)
                    .putExtra("begin", e.begin)
                    .putExtra("end", e.end)
                    .putExtra("allDay", e.allDay));
            rows.add(row);
        }
        return rows;
    }
}
