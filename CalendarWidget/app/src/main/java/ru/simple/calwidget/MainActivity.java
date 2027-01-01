package ru.simple.calwidget;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.appwidget.AppWidgetManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.provider.CalendarContract.Calendars;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MenuItem;
import android.view.View;
import android.widget.CheckBox;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.HashSet;
import java.util.Set;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;

/** Настройки: главное меню и разделы. */
public class MainActivity extends Activity {
    private static final int[] COLORS = {
            0xFFFFFF, 0x000000, 0x9E9E9E, 0x37474F, 0x0D47A1, 0x42A5F5, 0x00695C,
            0x66BB6A, 0xFFEB3B, 0xFF9800, 0xE53935, 0x8E24AA, 0x5D4037};

    private String screen;
    private LinearLayout root;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        screen = getIntent().getStringExtra("screen");
        if (screen == null) {
            // Когда экран открыт при добавлении виджета, виджет должен остаться на столе
            int widgetId = getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,
                    AppWidgetManager.INVALID_APPWIDGET_ID);
            setResult(RESULT_OK, new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId));
        } else if (getActionBar() != null) {
            getActionBar().setDisplayHomeAsUpEnabled(true);
        }
        setTitle("Настройки виджета");
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(root);
        setContentView(scroll);
        show();
        if (screen == null && !allowed()) {
            requestPermissions(new String[]{Manifest.permission.READ_CALENDAR}, 1);
        }
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        show();
        CalendarWidget.updateAll(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        CalendarWidget.updateAll(this);
    }

    private void show() {
        root.removeAllViews();
        if ("calendars".equals(screen)) showCalendars();
        else if ("look".equals(screen)) showLook();
        else if ("agenda".equals(screen)) showAgenda();
        else {
            icon(item("Календари", "Какие календари показывать", true, () -> open("calendars")), R.drawable.ic_calendars);
            icon(item("Вид", "Цвета и размер текста", true, () -> open("look")), R.drawable.ic_look);
            icon(item("Настройки повестки дня", "Дни, время, интервал между строками", true, () -> open("agenda")), R.drawable.ic_agenda);
        }
    }

    private void open(String name) {
        startActivity(new Intent(this, MainActivity.class).putExtra("screen", name));
    }

    private void showLook() {
        header("Основные параметры");
        colorItem("Цвет фона", "background", Settings.backgroundColor(this));
        colorItem("Цвет текста", "text", Settings.textColor(this));
        numberItem("Размер текста", "size", Settings.textSize(this), 8, 24, String::valueOf);
        header("Расширенные параметры");
        boolean on = Settings.advanced(this);
        check("Вкл. расширенные параметры", "Иначе они подбираются по основным",
                on, v -> put("advanced", v));
        item("Второстепенный текст", "События следующих дней", on,
                () -> pickColor("Второстепенный текст", "secondary", Settings.secondaryColor(this)));
        item("Сетка", "Разделитель даты и списка", on,
                () -> pickColor("Сетка", "divider", Settings.dividerColor(this)));
        item("Окантовка виджета", null, on,
                () -> pickColor("Окантовка виджета", "border", Settings.borderColor(this)));
    }

    private void showAgenda() {
        numberItem("Сколько дней показывать", "days", Settings.daysAhead(this), 1, 60, String::valueOf);
        numberItem("Интервал между строками", "gap", Settings.rowGap(this), 0, 8, String::valueOf);
        check("Показывать время", null, Settings.showTime(this), v -> put("time", v));
        check("Показывать дату у будущих событий", null, Settings.showDate(this), v -> put("date", v));
        check("Скрывать прошедшие сегодня", null, Settings.hideEnded(this), v -> put("hideEnded", v));
    }

    private boolean allowed() {
        return checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED;
    }

    private void showCalendars() {
        if (!allowed()) {
            item("Нет доступа к календарю", "Нажмите, чтобы разрешить", true,
                    () -> requestPermissions(new String[]{Manifest.permission.READ_CALENDAR}, 1));
            return;
        }
        header("Календари");
        Set<String> saved = Settings.hiddenCalendars(this);
        Set<String> hidden = new HashSet<>();
        if (saved != null) hidden.addAll(saved);
        String[] columns = {Calendars._ID, Calendars.CALENDAR_DISPLAY_NAME,
                Calendars.ACCOUNT_NAME, Calendars.VISIBLE};
        try (Cursor c = getContentResolver().query(Calendars.CONTENT_URI, columns, null, null,
                Calendars.ACCOUNT_NAME + ", " + Calendars.CALENDAR_DISPLAY_NAME)) {
            while (c != null && c.moveToNext()) {
                String id = c.getString(0);
                if (saved == null && c.getInt(3) != 1) hidden.add(id);
                String name = String.valueOf(c.getString(1));
                if (name.equals("calendar_displayname_local")) name = "Мои события";
                if (name.equals("calendar_displayname_birthday")) name = "Дни рождения";
                check(name, c.getString(2), !hidden.contains(id), v -> {
                    if (v) hidden.remove(id); else hidden.add(id);
                    Settings.prefs(this).edit().putStringSet("hidden", new HashSet<>(hidden)).apply();
                    CalendarWidget.updateAll(this);
                });
            }
        }
    }

    private void put(String key, boolean value) {
        Settings.prefs(this).edit().putBoolean(key, value).apply();
        CalendarWidget.updateAll(this);
        if (key.equals("advanced")) root.post(this::show);
    }

    private void put(String key, int value) {
        Settings.prefs(this).edit().putInt(key, value).apply();
        CalendarWidget.updateAll(this);
        show();
    }

    // ---- строки меню ----

    private void header(String value) {
        TextView view = text(value, 14, 0xFF666666);
        view.setPadding(dp(16), dp(20), dp(16), dp(4));
        root.addView(view);
    }

    private LinearLayout labels(String title, String subtitle) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(text(title, 17, 0xFF212121));
        if (subtitle != null) box.addView(text(subtitle, 13, 0xFF757575));
        return box;
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(14), dp(16), dp(14));
        TypedValue ripple = new TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true);
        row.setBackgroundResource(ripple.resourceId);
        root.addView(row);
        return row;
    }

    private LinearLayout item(String title, String subtitle, boolean enabled, Runnable action) {
        LinearLayout row = row();
        row.addView(labels(title, subtitle));
        row.setAlpha(enabled ? 1f : 0.35f);
        if (enabled) row.setOnClickListener(v -> action.run());
        return row;
    }

    private void icon(LinearLayout row, int drawable) {
        ImageView image = new ImageView(this);
        image.setImageResource(drawable);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(24), dp(24));
        params.setMarginEnd(dp(24));
        row.addView(image, 0, params);
    }

    private interface Toggle { void set(boolean value); }

    private void check(String title, String subtitle, boolean checked, Toggle onChange) {
        LinearLayout row = row();
        row.addView(labels(title, subtitle), new LinearLayout.LayoutParams(0, -2, 1));
        CheckBox box = new CheckBox(this);
        box.setChecked(checked);
        box.setOnCheckedChangeListener((v, value) -> onChange.set(value));
        row.addView(box);
        row.setOnClickListener(v -> box.toggle());
    }

    // ---- диалоги ----

    private void colorItem(String title, String key, int current) {
        item(title, null, true, () -> pickColor(title, key, current));
    }

    private void pickColor(String title, String key, int current) {
        int[] rgb = {current & 0xFFFFFF};
        int[] opacity = {Math.round(Color.alpha(current) * 100 / 255f)};
        LinearLayout box = dialogBox();
        LinearLayout dots = new LinearLayout(this);
        View[] views = new View[COLORS.length];
        for (int i = 0; i < COLORS.length; i++) {
            int color = COLORS[i];
            View dot = new View(this);
            views[i] = dot;
            dot.setBackground(circle(color, color == rgb[0]));
            dot.setOnClickListener(v -> {
                rgb[0] = color;
                for (int j = 0; j < views.length; j++) {
                    views[j].setBackground(circle(COLORS[j], COLORS[j] == color));
                }
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(40), dp(40));
            params.setMargins(0, 0, dp(8), 0);
            dots.addView(dot, params);
        }
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.addView(dots);
        box.addView(scroll);
        slider(box, "Непрозрачность", 0, 100, opacity[0], v -> v + "%", v -> opacity[0] = v);
        dialog(title, box, () -> put(key, (Math.round(opacity[0] * 255 / 100f) << 24) | rgb[0]));
    }

    private void numberItem(String title, String key, int current, int min, int max,
                            IntFunction<String> format) {
        item(title, format.apply(current), true, () -> {
            int[] value = {current};
            LinearLayout box = dialogBox();
            slider(box, title, min, max, current, format, v -> value[0] = v);
            dialog(title, box, () -> put(key, value[0]));
        });
    }

    private LinearLayout dialogBox() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(16), dp(20), 0);
        return box;
    }

    private void dialog(String title, View content, Runnable onOk) {
        new AlertDialog.Builder(this).setTitle(title).setView(content)
                .setPositiveButton("Готово", (d, w) -> onOk.run())
                .setNegativeButton("Отмена", null).show();
    }

    private void slider(LinearLayout box, String name, int min, int max, int value,
                        IntFunction<String> format, IntConsumer onChange) {
        TextView label = text(name + ": " + format.apply(value), 14, 0xFF444444);
        label.setPadding(0, dp(16), 0, dp(8));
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
    }

    private GradientDrawable circle(int color, boolean selected) {
        GradientDrawable shape = new GradientDrawable();
        shape.setShape(GradientDrawable.OVAL);
        shape.setColor(0xFF000000 | color);
        shape.setStroke(dp(selected ? 4 : 1), selected ? 0xFFFF4081 : 0xFF888888);
        return shape;
    }

    private TextView text(String value, int sp, int color) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(sp);
        view.setTextColor(color);
        return view;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
