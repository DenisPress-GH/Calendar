package ru.simple.calwidget;

import android.Manifest;
import android.app.Activity;
import android.os.Bundle;
import android.widget.TextView;

public class MainActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        TextView text = new TextView(this);
        text.setText("Разрешите доступ к календарю, затем добавьте виджет «Простой календарь» на рабочий стол.");
        text.setTextSize(18);
        int pad = (int) (24 * getResources().getDisplayMetrics().density);
        text.setPadding(pad, pad * 3, pad, pad);
        setContentView(text);
        requestPermissions(new String[]{Manifest.permission.READ_CALENDAR}, 1);
    }

    @Override
    protected void onResume() {
        super.onResume();
        CalendarWidget.updateAll(this);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        CalendarWidget.updateAll(this);
    }
}
