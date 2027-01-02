package ru.simple.calwidget;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ContentUris;
import android.content.Intent;
import android.os.Bundle;
import android.provider.CalendarContract;

/** Невидимый посредник: открывает в календаре событие, по строке которого нажали. */
public class OpenEventActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Intent from = getIntent();
        long id = from.getLongExtra("id", -1);
        if (id >= 0) {
            Intent view = new Intent(Intent.ACTION_VIEW,
                    ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id))
                    .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, from.getLongExtra("begin", 0))
                    .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, from.getLongExtra("end", 0))
                    .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, from.getBooleanExtra("allDay", false))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                startActivity(view);
            } catch (ActivityNotFoundException ignored) {
                // на телефоне нет приложения календаря
            }
        }
        finish();
    }
}
