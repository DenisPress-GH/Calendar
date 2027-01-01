package ru.simple.calwidget;

import android.Manifest;
import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.provider.CalendarContract.Calendars;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.HashSet;
import java.util.Set;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;

/** Экран настроек. */
public class MainActivity extends Activity {
    private static final int[] COLORS = {
            0xFFFFFF, 0x000000, 0x9E9E9E, 0x37474F, 0x0D47A1, 0x42A5F5, 0x00695C,
            0x66BB6A, 0xFFEB3B, 0xFF9800, 0xE53935, 0x8E24AA, 0x5D4037};

    private int background;
    private int opacity;   // 0..100
    private int text;
    private int size;
    private LinearLayout calendars;
    private TextView preview;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        // Когда экран открыт при добавлении виджета, виджет должен остаться на столе
        int widgetId = getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,
                AppWidgetManager.INVALID_APPWIDGET_ID);
        setResult(RESULT_OK, new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId));

        int saved = Settings.backgroundColor(this);
        background = saved & 0xFFFFFF;
        opacity = Math.round(Color.alpha(saved) * 100 / 255f);
        text = Settings.textColor(this) & 0xFFFFFF;
        size = Settings.textSize(this);

        LinearLayout root = column();
        int pad = dp(16);
        root.setPadding(pad, pad, pad, pad);

        preview = new TextView(this);
        preview.setText("Пример события");
        preview.setPadding(pad, pad, pad, pad);
        root.addView(preview);

        root.addView(title("Цвет фона"));
        root.addView(palette(background, c -> { background = c; showPreview(); }));
        root.addView(slider("Непрозрачность фона", 0, 100, opacity, v -> v + "%",
                v -> { opacity = v; showPreview(); }));

        root.addView(title("Цвет текста"));
        root.addView(palette(text, c -> { text = c; showPreview(); }));
        root.addView(slider("Размер текста", 8, 24, size, String::valueOf,
                v -> { size = v; showPreview(); }));

        root.addView(title("Календари"));
        calendars = column();
        root.addView(calendars);

        Button save = new Button(this);
        save.setText("Сохранить");
        save.setOnClickListener(v -> save());
        root.addView(save);

        ScrollView scroll = new ScrollView(this);
        scroll.setFitsSystemWindows(true);
        scroll.addView(root);
        setContentView(scroll);
        showPreview();

        if (allowed()) showCalendars();
        else requestPermissions(new String[]{Manifest.permission.READ_CALENDAR}, 1);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        showCalendars();
        CalendarWidget.updateAll(this);
    }

    private boolean allowed() {
        return checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED;
    }

    private void showCalendars() {
        calendars.removeAllViews();
        if (!allowed()) {
            TextView note = new TextView(this);
            note.setText("Нет доступа к календарю. Разрешите его в настройках приложения.");
            calendars.addView(note);
            return;
        }
        Set<String> hidden = Settings.hiddenCalendars(this);
        String[] columns = {Calendars._ID, Calendars.CALENDAR_DISPLAY_NAME,
                Calendars.ACCOUNT_NAME, Calendars.VISIBLE};
        try (Cursor c = getContentResolver().query(Calendars.CONTENT_URI, columns, null, null,
                Calendars.ACCOUNT_NAME + ", " + Calendars.CALENDAR_DISPLAY_NAME)) {
            while (c != null && c.moveToNext()) {
                String id = c.getString(0);
                CheckBox box = new CheckBox(this);
                box.setText(c.getString(1) + "\n" + c.getString(2));
                box.setTag(id);
                box.setChecked(hidden == null ? c.getInt(3) == 1 : !hidden.contains(id));
                calendars.addView(box);
            }
        }
    }

    private void save() {
        SharedPreferences.Editor editor = Settings.prefs(this).edit()
                .putInt("background", backgroundArgb())
                .putInt("text", 0xFF000000 | text)
                .putInt("size", size);
        if (allowed()) {
            Set<String> hidden = new HashSet<>();
            for (int i = 0; i < calendars.getChildCount(); i++) {
                View view = calendars.getChildAt(i);
                if (view instanceof CheckBox && !((CheckBox) view).isChecked()) {
                    hidden.add((String) view.getTag());
                }
            }
            editor.putStringSet("hidden", hidden);
        }
        editor.apply();
        CalendarWidget.updateAll(this);
        finish();
    }

    private int backgroundArgb() {
        return (Math.round(opacity * 255 / 100f) << 24) | background;
    }

    private void showPreview() {
        preview.setTextColor(0xFF000000 | text);
        preview.setTextSize(size);
        // Серая подложка изображает обои, поверх неё выбранный фон
        GradientDrawable under = new GradientDrawable();
        under.setColor(blend(backgroundArgb(), 0xFF607D8B));
        under.setCornerRadius(dp(16));
        preview.setBackground(under);
    }

    private static int blend(int over, int under) {
        float a = Color.alpha(over) / 255f;
        return Color.rgb(
                Math.round(Color.red(over) * a + Color.red(under) * (1 - a)),
                Math.round(Color.green(over) * a + Color.green(under) * (1 - a)),
                Math.round(Color.blue(over) * a + Color.blue(under) * (1 - a)));
    }

    private View palette(int selected, IntConsumer onPick) {
        LinearLayout row = new LinearLayout(this);
        View[] dots = new View[COLORS.length];
        for (int i = 0; i < COLORS.length; i++) {
            final int color = COLORS[i];
            View dot = new View(this);
            dots[i] = dot;
            dot.setBackground(circle(color, color == selected));
            dot.setOnClickListener(v -> {
                for (int j = 0; j < dots.length; j++) {
                    dots[j].setBackground(circle(COLORS[j], COLORS[j] == color));
                }
                onPick.accept(color);
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(40), dp(40));
            params.setMargins(0, 0, dp(8), 0);
            row.addView(dot, params);
        }
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.addView(row);
        return scroll;
    }

    private GradientDrawable circle(int color, boolean selected) {
        GradientDrawable shape = new GradientDrawable();
        shape.setShape(GradientDrawable.OVAL);
        shape.setColor(0xFF000000 | color);
        shape.setStroke(dp(selected ? 4 : 1), selected ? 0xFFFF4081 : 0xFF888888);
        return shape;
    }

    private View slider(String name, int min, int max, int value,
                        IntFunction<String> format, IntConsumer onChange) {
        LinearLayout box = column();
        TextView label = new TextView(this);
        label.setText(name + ": " + format.apply(value));
        SeekBar bar = new SeekBar(this);
        bar.setMin(min);
        bar.setMax(max);
        bar.setProgress(value);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int v, boolean fromUser) {
                label.setText(name + ": " + format.apply(v));
                onChange.accept(v);
            }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { }
        });
        box.addView(label);
        box.addView(bar);
        return box;
    }

    private TextView title(String value) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(18);
        view.setPadding(0, dp(20), 0, dp(8));
        return view;
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
