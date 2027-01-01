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
import android.util.Log;
import android.util.TypedValue;
import android.net.Uri;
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
        String action = intent.getAction();
        // События самих виджетов уже разобраны в super
        if (action == null || action.startsWith("android.appwidget.")) return;
        // Об изменениях календаря работающая служба узнаёт сама
        if (Intent.ACTION_PROVIDER_CHANGED.equals(action) && LiveService.running) return;
        updateAll(context, "система");
        LiveService.sync(context);
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        updateAll(context, "виджет");
        LiveService.sync(context);
    }

    @Override
    public void onDisabled(Context context) {
        // Убран последний виджет обоих размеров: следить больше не для чего
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        if (ids(context, manager, CalendarWidget.class).length == 0
                && ids(context, manager, CalendarWidgetSmall.class).length == 0) {
            context.stopService(new Intent(context, LiveService.class));
        }
    }

    private static int[] ids(Context context, AppWidgetManager manager, Class<?> provider) {
        return manager.getAppWidgetIds(new ComponentName(context, provider));
    }

    private static boolean allowed(Context context) {
        return context.checkSelfPermission(Manifest.permission.READ_CALENDAR)
                == PackageManager.PERMISSION_GRANTED;
    }

    /** Перерисовывает все виджеты; календарь читается один раз. */
    static void updateAll(Context context, String reason) {
        try {
            List<Event> events = new ArrayList<>();
            long nextRefresh = nextMidnight();
            String message = null;
            if (!allowed(context)) {
                message = "Откройте приложение и разрешите доступ к календарю";
            } else {
                try {
                    nextRefresh = load(context, events, nextRefresh);
                    if (events.isEmpty()) message = "Нет событий";
                } catch (RuntimeException e) {
                    message = "Не удалось прочитать календарь";
                }
            }
            Log.i("CalWidget", "событий: " + events.size() + " (" + reason + ")");

            AppWidgetManager manager = AppWidgetManager.getInstance(context);
            int[] large = ids(context, manager, CalendarWidget.class);
            int[] small = ids(context, manager, CalendarWidgetSmall.class);
            if (large.length == 0 && small.length == 0) return;
            if (large.length > 0) manager.updateAppWidget(large, build(context, false, events, message));
            if (small.length > 0) manager.updateAppWidget(small, build(context, true, events, message));

            ChangeJob.schedule(context);
            PendingIntent refresh = PendingIntent.getBroadcast(context, 0,
                    new Intent(context, CalendarWidget.class).setAction("ru.simple.calwidget.REFRESH"),
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            context.getSystemService(AlarmManager.class).set(AlarmManager.RTC, nextRefresh, refresh);
        } catch (RuntimeException e) {
            Log.e("CalWidget", "ошибка обновления", e);
        }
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

    private static RemoteViews build(Context context, boolean small, List<Event> events, String message) {
        Locale ru = new Locale("ru");
        Date now = new Date();
        RemoteViews views = new RemoteViews(context.getPackageName(),
                small ? R.layout.widget_small : R.layout.widget);
        views.setTextViewText(R.id.weekday, new SimpleDateFormat("EEEE", ru).format(now));
        views.setTextViewText(R.id.day, new SimpleDateFormat("d", ru).format(now));
        String full = new SimpleDateFormat("d MMMM", ru).format(now);
        views.setTextViewText(R.id.month, full.substring(full.indexOf(' ') + 1));

        int color = Settings.textColor(context);
        int laterColor = Settings.secondaryColor(context);
        int size = Settings.textSize(context);
        float scale = Settings.dateSize(context) / 100f;

        int argb = Settings.backgroundColor(context);
        views.setInt(R.id.background, "setColorFilter", 0xFF000000 | argb);
        views.setInt(R.id.background, "setImageAlpha", argb >>> 24);
        int border = Settings.borderColor(context);
        views.setInt(R.id.border, "setColorFilter", 0xFF000000 | border);
        views.setInt(R.id.border, "setImageAlpha", border >>> 24);
        views.setTextColor(R.id.weekday, color);
        views.setTextColor(R.id.day, color);
        views.setTextColor(R.id.month, color);
        views.setTextViewTextSize(R.id.weekday, TypedValue.COMPLEX_UNIT_SP, (small ? 9 : 10.3f) * scale);
        views.setTextViewTextSize(R.id.day, TypedValue.COMPLEX_UNIT_SP, (small ? 26 : 38) * scale);
        views.setTextViewTextSize(R.id.month, TypedValue.COMPLEX_UNIT_SP, (small ? 11 : 13.8f) * scale);

        views.setInt(R.id.divider, "setBackgroundColor", Settings.dividerColor(context));
        // Прокручиваемый список: строки передаются вместе с виджетом, одной командой
        RemoteViews.RemoteCollectionItems.Builder items = new RemoteViews.RemoteCollectionItems.Builder()
                .setViewTypeCount(1)
                .setHasStableIds(false);
        List<RemoteViews> rows = rows(context, events);
        for (int i = 0; i < rows.size(); i++) items.addItem(i, rows.get(i));
        views.setRemoteAdapter(R.id.list, items.build());
        views.setEmptyView(R.id.list, R.id.empty);
        views.setTextViewText(R.id.empty, message == null ? "" : message);
        views.setTextColor(R.id.empty, color);
        views.setTextViewTextSize(R.id.empty, TypedValue.COMPLEX_UNIT_SP, size);
        views.setPendingIntentTemplate(R.id.list, PendingIntent.getActivity(context, 2,
                new Intent(context, OpenEventActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE));

        // Невидимая зона в правом верхнем углу открывает настройки
        views.setOnClickPendingIntent(R.id.settings, PendingIntent.getActivity(context, 1,
                new Intent(context, MainActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));

        // Правый нижний угол: новое событие на весь день сегодня
        Calendar midnight = Calendar.getInstance();
        midnight.set(Calendar.HOUR_OF_DAY, 0);
        midnight.set(Calendar.MINUTE, 0);
        midnight.set(Calendar.SECOND, 0);
        midnight.set(Calendar.MILLISECOND, 0);
        Intent create = new Intent(Intent.ACTION_INSERT)
                .setData(CalendarContract.Events.CONTENT_URI)
                .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, true)
                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, midnight.getTimeInMillis())
                .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, midnight.getTimeInMillis() + TimeUnit.DAYS.toMillis(1))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        views.setOnClickPendingIntent(R.id.create, PendingIntent.getActivity(context, 4, create,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));

        // Остальное, включая дату, открывает календарь; без разрешения это приложение
        Intent open = allowed(context)
                ? new Intent(Intent.ACTION_VIEW, Uri.parse("content://com.android.calendar/time/" + now.getTime()))
                : new Intent(context, MainActivity.class);
        PendingIntent openCalendar = PendingIntent.getActivity(context, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        views.setOnClickPendingIntent(R.id.root, openCalendar);
        views.setOnClickPendingIntent(R.id.dateBox, openCalendar);
        return views;
    }

    /** Строки списка. */
    private static List<RemoteViews> rows(Context context, List<Event> events) {
        List<RemoteViews> rows = new ArrayList<>();
        int color = Settings.textColor(context);
        int later = Settings.secondaryColor(context);
        int size = Settings.textSize(context);
        int gap = Math.round(Settings.rowGap(context) * context.getResources().getDisplayMetrics().density);
        int today = julianDay(System.currentTimeMillis());
        SimpleDateFormat date = new SimpleDateFormat("d MMM", new Locale("ru"));
        boolean showDate = Settings.showDate(context);
        boolean showTime = Settings.showTime(context);
        for (int i = 0; i < events.size() && i < 100; i++) {
            Event e = events.get(i);
            StringBuilder text = new StringBuilder();
            if (e.day != today && showDate) {
                Calendar c = Calendar.getInstance();
                c.add(Calendar.DAY_OF_MONTH, e.day - today);
                text.append('[').append(date.format(c.getTime())).append("] ");
            }
            if (!e.allDay && showTime) {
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
