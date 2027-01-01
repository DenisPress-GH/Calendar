package ru.simple.calwidget;

import android.content.Context;
import android.content.Intent;
import android.os.Binder;
import android.widget.RemoteViews;
import android.widget.RemoteViewsService;

import java.util.ArrayList;
import java.util.List;

/** Отдаёт лаунчеру строки прокручиваемого списка. */
public class ListService extends RemoteViewsService {
    @Override
    public RemoteViewsFactory onGetViewFactory(Intent intent) {
        Context context = getApplicationContext();
        return new RemoteViewsFactory() {
            private List<RemoteViews> rows = new ArrayList<>();

            @Override
            public void onDataSetChanged() {
                // Читать календарь нужно от своего имени, а не от имени лаунчера
                long token = Binder.clearCallingIdentity();
                try {
                    rows = CalendarWidget.rows(context);
                } finally {
                    Binder.restoreCallingIdentity(token);
                }
            }

            @Override
            public RemoteViews getViewAt(int position) {
                List<RemoteViews> current = rows;
                return position < current.size() ? current.get(position) : null;
            }

            @Override public int getCount() { return rows.size(); }
            @Override public void onCreate() { }
            @Override public void onDestroy() { }
            @Override public RemoteViews getLoadingView() { return null; }
            @Override public int getViewTypeCount() { return 1; }
            @Override public long getItemId(int position) { return position; }
            @Override public boolean hasStableIds() { return false; }
        };
    }
}
