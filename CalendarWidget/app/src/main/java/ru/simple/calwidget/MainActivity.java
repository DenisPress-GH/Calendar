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
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;

/** Настройки: главное меню и разделы. */
public class MainActivity extends Activity {
    private static final int[][] TABLE = {
            {0xFFFFFF, 0xFFCDD2, 0xFFE0B2, 0xFFF9C4, 0xC8E6C9, 0xB2DFDB, 0xBBDEFB, 0xE1BEE7},
            {0xBDBDBD, 0xE57373, 0xFFB74D, 0xFFF176, 0x81C784, 0x4DB6AC, 0x64B5F6, 0xBA68C8},
            {0x9E9E9E, 0xF44336, 0xFF9800, 0xFFEB3B, 0x4CAF50, 0x009688, 0x2196F3, 0x9C27B0},
            {0x616161, 0xD32F2F, 0xF57C00, 0xFBC02D, 0x388E3C, 0x00796B, 0x1976D2, 0x7B1FA2},
            {0x37474F, 0xB71C1C, 0xE65100, 0xF57F17, 0x1B5E20, 0x004D40, 0x0D47A1, 0x4A148C},
            {0x000000, 0x3E2723, 0x5D4037, 0x8D6E63, 0x263238, 0x546E7A, 0x78909C, 0xD7CCC8}};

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
        show();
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
            item("Обновить виджет сейчас", Settings.prefs(this).getString("status", null), true, () -> {
                Settings.changed(this);
                CalendarWidget.updateAll(this);
                show();
            });
        }
    }

    private void open(String name) {
        startActivity(new Intent(this, MainActivity.class).putExtra("screen", name));
    }

    private void showLook() {
        header("Основные параметры");
        colorItem("Цвет фона", "background", Settings.backgroundColor(this));
        transparencyItem();
        methodItem();
        colorItem("Цвет текста", "text", Settings.textColor(this));
        sizeItem();
        numberItem("Размер даты слева, %", "dateSize", Settings.dateSize(this), 50, 250, v -> v + "%");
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
        Settings.changed(this);
        CalendarWidget.updateAll(this);
        if (key.equals("advanced")) root.post(this::show);
    }

    private void put(String key, int value) {
        Settings.prefs(this).edit().putInt(key, value).apply();
        Settings.changed(this);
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

    /** Таблица цветов: столбцы по оттенкам, строки от светлых к тёмным. */
    private void pickColor(String title, String key, int current) {
        int[] rgb = {current & 0xFFFFFF};
        int[] opacity = {Math.round(Color.alpha(current) * 100 / 255f)};
        LinearLayout box = dialogBox();

        TextView sample = text("", 15, 0xFF000000);
        sample.setGravity(Gravity.CENTER);
        sample.setPadding(0, dp(12), 0, dp(12));
        Runnable preview = () -> {
            GradientDrawable shape = new GradientDrawable();
            shape.setColor((Math.round(opacity[0] * 255 / 100f) << 24) | rgb[0]);
            shape.setStroke(dp(1), 0xFF888888);
            shape.setCornerRadius(dp(12));
            sample.setBackground(shape);
            sample.setText(String.format("#%06X, прозрачность %d%%", rgb[0], 100 - opacity[0]));
            sample.setTextColor(opacity[0] > 50 && Color.luminance(0xFF000000 | rgb[0]) < 0.35f
                    ? 0xFFFFFFFF : 0xFF000000);
        };

        List<TextView> cells = new ArrayList<>();
        List<Integer> values = new ArrayList<>();
        Runnable mark = () -> {
            for (int i = 0; i < cells.size(); i++) {
                int color = values.get(i);
                GradientDrawable shape = new GradientDrawable();
                shape.setColor(0xFF000000 | color);
                shape.setCornerRadius(dp(6));
                shape.setStroke(dp(1), 0x55888888);
                cells.get(i).setBackground(shape);
                cells.get(i).setText(color == rgb[0] ? "✓" : "");
                cells.get(i).setTextColor(Color.luminance(0xFF000000 | color) < 0.4f
                        ? 0xFFFFFFFF : 0xFF000000);
            }
        };
        for (int[] line : TABLE) {
            LinearLayout row = new LinearLayout(this);
            for (int color : line) {
                TextView cell = text("", 16, 0xFFFFFFFF);
                cell.setGravity(Gravity.CENTER);
                cells.add(cell);
                values.add(color);
                cell.setOnClickListener(v -> {
                    rgb[0] = color;
                    mark.run();
                    preview.run();
                });
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(36), 1);
                params.setMargins(dp(2), dp(2), dp(2), dp(2));
                row.addView(cell, params);
            }
            box.addView(row);
        }
        slider(box, "Прозрачность", 0, 100, 100 - opacity[0], v -> v + "%", v -> {
            opacity[0] = 100 - v;
            preview.run();
        });
        box.addView(sample);
        mark.run();
        preview.run();

        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        dialog(title, scroll, () -> put(key, (Math.round(opacity[0] * 255 / 100f) << 24) | rgb[0]));
    }

    /** Прозрачность фона: виджет меняется сразу, как только отпустили ползунок. */
    private void transparencyItem() {
        int argb = Settings.backgroundColor(this);
        int current = 100 - Math.round(Color.alpha(argb) * 100 / 255f);
        item("Прозрачность фона", current + "%", true, () -> {
            int before = Settings.backgroundColor(this);
            int start = 100 - Math.round(Color.alpha(before) * 100 / 255f);
            LinearLayout box = dialogBox();
            SeekBar bar = slider(box, "Прозрачность", 0, 100, start, v -> v + "%", v -> { });
            TextView hint = text("0% - сплошной фон, 100% - фона не видно", 13, 0xFF757575);
            box.addView(hint);
            TextView label = (TextView) box.getChildAt(0);
            bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar s, int v, boolean fromUser) {
                    label.setText("Прозрачность: " + v + "%");
                }
                @Override public void onStartTrackingTouch(SeekBar s) { }
                @Override public void onStopTrackingTouch(SeekBar s) {
                    int alpha = Math.round((100 - s.getProgress()) * 255 / 100f);
                    Settings.prefs(MainActivity.this).edit()
                            .putInt("background", (alpha << 24) | (before & 0xFFFFFF)).apply();
                    Settings.changed(MainActivity.this);
                    CalendarWidget.updateAll(MainActivity.this);
                }
            });
            new AlertDialog.Builder(this).setTitle("Прозрачность фона").setView(box)
                    .setCancelable(false)
                    .setPositiveButton("Готово", (d, w) -> {
                        int alpha = Math.round((100 - bar.getProgress()) * 255 / 100f);
                        put("background", (alpha << 24) | (before & 0xFFFFFF));
                    })
                    .setNegativeButton("Отмена", (d, w) -> put("background", before))
                    .show();
        });
    }

    private void methodItem() {
        String[] names = {"1. Картинка", "2. Фигура с прозрачностью", "3. Простая заливка"};
        int current = Settings.backgroundMethod(this);
        item("Способ отрисовки фона", names[current - 1], true, () ->
                new AlertDialog.Builder(this).setTitle("Способ отрисовки фона")
                        .setSingleChoiceItems(names, current - 1, (d, which) -> {
                            d.dismiss();
                            put("method", which + 1);
                        })
                        .show());
    }

    /** Размер текста: готовые варианты с образцом и точная подстройка кнопками. */
    private void sizeItem() {
        int current = Settings.textSize(this);
        item("Размер текста", String.valueOf(current), true, () -> {
            int[] value = {Settings.textSize(this)};
            LinearLayout box = dialogBox();
            TextView sample = text("Пример события", value[0], 0xFF212121);
            sample.setGravity(Gravity.CENTER);
            TextView number = text("", 24, 0xFF212121);
            number.setGravity(Gravity.CENTER);
            RadioGroup group = new RadioGroup(this);
            String[] names = {"Мелкий", "Обычный", "Крупный", "Очень крупный"};
            int[] sizes = {10, 12, 14, 17};
            Runnable refresh = () -> {
                sample.setTextSize(value[0]);
                number.setText(String.valueOf(value[0]));
                for (int i = 0; i < sizes.length; i++) {
                    ((RadioButton) group.getChildAt(i)).setChecked(sizes[i] == value[0]);
                }
            };
            for (int i = 0; i < sizes.length; i++) {
                int preset = sizes[i];
                RadioButton button = new RadioButton(this);
                button.setId(View.generateViewId());
                button.setText(names[i]);
                button.setTextSize(preset + 3);
                button.setMinHeight(dp(48));
                button.setOnClickListener(v -> { value[0] = preset; refresh.run(); });
                group.addView(button);
            }
            box.addView(group);

            LinearLayout stepper = new LinearLayout(this);
            stepper.setGravity(Gravity.CENTER);
            Button minus = new Button(this);
            minus.setText("−");
            minus.setTextSize(22);
            minus.setOnClickListener(v -> { value[0] = Math.max(8, value[0] - 1); refresh.run(); });
            Button plus = new Button(this);
            plus.setText("+");
            plus.setTextSize(22);
            plus.setOnClickListener(v -> { value[0] = Math.min(24, value[0] + 1); refresh.run(); });
            stepper.addView(minus);
            stepper.addView(number, new LinearLayout.LayoutParams(dp(72), -2));
            stepper.addView(plus);
            box.addView(stepper);
            sample.setPadding(0, dp(12), 0, dp(4));
            box.addView(sample);
            refresh.run();

            ScrollView scroll = new ScrollView(this);
            scroll.addView(box);
            dialog("Размер текста", scroll, () -> put("size", value[0]));
        });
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

    private SeekBar slider(LinearLayout box, String name, int min, int max, int value,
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
        return bar;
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
