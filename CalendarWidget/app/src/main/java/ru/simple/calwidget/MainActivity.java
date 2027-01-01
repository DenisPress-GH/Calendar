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
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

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
        LiveService.sync(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        CalendarWidget.updateAll(this);
        LiveService.sync(this);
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
            TextView version = text(versionLine(), 13, 0xFF9E9E9E);
            version.setPadding(dp(16), dp(28), dp(16), dp(8));
            root.addView(version);
            String last = Settings.prefs(this).getString("background_update", "ещё не было");
            String status = Settings.prefs(this).getString("status", "");
            if (status.startsWith("Ошибка")) last += "\n" + status;
            String sync = Settings.prefs(this).getString("sync_result", "ещё не запрашивалась");
            icon(item("Обновить виджет", "Последнее фоновое: " + last + "\nСинхронизация: " + sync, true, () -> {
                CalendarWidget.updateAll(this);
                show();
                Toast.makeText(this, "Виджет обновлён", Toast.LENGTH_SHORT).show();
            }), R.drawable.ic_refresh);
            check("Мгновенное обновление", "Служба постоянно следит за календарём",
                    Settings.live(this), v -> {
                        put("live", v);
                        LiveService.sync(this);
                    });
        }
    }

    private String versionLine() {
        try {
            android.content.pm.PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
            return "Версия " + info.versionName + " (сборка " + info.versionCode + ")";
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            return "Версия неизвестна";
        }
    }

    private void open(String name) {
        startActivity(new Intent(this, MainActivity.class).putExtra("screen", name));
    }

    private void showLook() {
        header("Основные параметры");
        colorItem("Цвет фона", "background", Settings.backgroundColor(this));
        transparencyItem();
        colorItem("Цвет текста", "text", Settings.textColor(this));
        sizeItem();
        numberItem("Размер даты слева", "dateSize", Settings.dateSize(this), 50, 250, 5,
                new int[]{80, 100, 125, 150}, new String[]{"Меньше", "Обычный", "Крупнее", "Крупный"},
                v -> v + "%");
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
        numberItem("Сколько дней показывать", "days", Settings.daysAhead(this), 1, 60, 1,
                new int[]{1, 7, 14, 30}, new String[]{"Сегодня", "Неделя", "2 недели", "Месяц"},
                String::valueOf);
        numberItem("Интервал между строками", "gap", Settings.rowGap(this), 0, 8, 1,
                new int[]{0, 2, 4, 6}, new String[]{"Плотный", "Обычный", "Свободный", "Широкий"},
                String::valueOf);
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

    /** Прозрачность фона меняется на виджете сразу. */
    private void transparencyItem() {
        int argb = Settings.backgroundColor(this);
        int current = 100 - Math.round(Color.alpha(argb) * 100 / 255f);
        item("Прозрачность фона", current + "%", true, () -> {
            int before = Settings.backgroundColor(this);
            int[] value = {100 - Math.round(Color.alpha(before) * 100 / 255f)};
            IntConsumer apply = v -> {
                int alpha = Math.round((100 - v) * 255 / 100f);
                Settings.prefs(this).edit()
                        .putInt("background", (alpha << 24) | (before & 0xFFFFFF)).apply();
                Settings.changed(this);
                CalendarWidget.updateAll(this);
            };
            View content = chooser(value, 0, 100, 5, new int[]{0, 50, 80, 100},
                    new String[]{"Сплошной", "Половина", "Лёгкий", "Без фона"},
                    v -> v + "%", v -> { }, apply);
            new AlertDialog.Builder(this).setTitle("Прозрачность фона").setView(scroll(content))
                    .setCancelable(false)
                    .setPositiveButton("Готово", (d, w) -> show())
                    .setNegativeButton("Отмена", (d, w) -> put("background", before))
                    .show();
        });
    }

    private void numberItem(String title, String key, int current, int min, int max, int step,
                            int[] presets, String[] names, IntFunction<String> format) {
        item(title, format.apply(current), true, () -> {
            int[] value = {current};
            View content = chooser(value, min, max, step, presets, names, format, v -> { }, v -> { });
            dialog(title, scroll(content), () -> put(key, value[0]));
        });
    }

    /** Размер текста: то же крупное управление и образец строки. */
    private void sizeItem() {
        int current = Settings.textSize(this);
        item("Размер текста", String.valueOf(current), true, () -> {
            int[] value = {current};
            TextView sample = text("Пример события", current, 0xFF212121);
            sample.setGravity(Gravity.CENTER);
            sample.setMinHeight(dp(56));
            View content = chooser(value, 8, 24, 1, new int[]{10, 12, 14, 17},
                    new String[]{"Мелкий", "Обычный", "Крупный", "Очень крупный"},
                    String::valueOf, v -> sample.setTextSize(v), v -> { });
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.addView(content);
            box.addView(sample);
            dialog("Размер текста", scroll(box), () -> put("size", value[0]));
        });
    }

    /**
     * Крупное управление числом: кнопки «−» и «+», готовые варианты и толстый ползунок.
     * onChange вызывается при любом изменении, onCommit - когда палец отпущен.
     */
    private View chooser(int[] value, int min, int max, int step, int[] presets, String[] names,
                         IntFunction<String> format, IntConsumer onChange, IntConsumer onCommit) {
        LinearLayout box = dialogBox();
        TextView number = text("", 34, 0xFF212121);
        number.setGravity(Gravity.CENTER);
        SeekBar bar = new SeekBar(this);
        IntConsumer set = v -> {
            value[0] = Math.max(min, Math.min(max, v));
            number.setText(format.apply(value[0]));
            bar.setProgress(value[0]);
            onChange.accept(value[0]);
        };

        LinearLayout stepper = new LinearLayout(this);
        stepper.setGravity(Gravity.CENTER_VERTICAL);
        stepper.addView(bigButton("−", 30, () -> { set.accept(value[0] - step); onCommit.accept(value[0]); }),
                new LinearLayout.LayoutParams(dp(84), dp(72)));
        stepper.addView(number, new LinearLayout.LayoutParams(0, -2, 1));
        stepper.addView(bigButton("+", 30, () -> { set.accept(value[0] + step); onCommit.accept(value[0]); }),
                new LinearLayout.LayoutParams(dp(84), dp(72)));
        box.addView(stepper);

        bar.setMin(min);
        bar.setMax(max);
        GradientDrawable thumb = new GradientDrawable();
        thumb.setShape(GradientDrawable.OVAL);
        thumb.setColor(0xFF1976D2);
        thumb.setSize(dp(34), dp(34));
        bar.setThumb(thumb);
        bar.setSplitTrack(false);
        bar.setPadding(dp(20), dp(20), dp(20), dp(20));
        bar.setMinimumHeight(dp(72));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int v, boolean fromUser) {
                if (fromUser) set.accept(v);
            }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { onCommit.accept(value[0]); }
        });
        box.addView(bar, new LinearLayout.LayoutParams(-1, dp(72)));

        LinearLayout line = null;
        for (int i = 0; i < presets.length; i++) {
            if (i % 2 == 0) {
                line = new LinearLayout(this);
                box.addView(line);
            }
            int preset = presets[i];
            line.addView(bigButton(names[i], 16, () -> { set.accept(preset); onCommit.accept(value[0]); }),
                    new LinearLayout.LayoutParams(0, dp(64), 1));
        }
        set.accept(value[0]);
        return box;
    }

    private Button bigButton(String label, int sp, Runnable action) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextSize(sp);
        button.setAllCaps(false);
        button.setOnClickListener(v -> action.run());
        return button;
    }

    private ScrollView scroll(View content) {
        ScrollView view = new ScrollView(this);
        view.addView(content);
        return view;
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
