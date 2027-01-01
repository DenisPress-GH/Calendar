package ru.simple.calwidget;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Set;

/** Настройки, общие для всех виджетов. */
final class Settings {
    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("settings", Context.MODE_PRIVATE);
    }

    static int backgroundMethod(Context c) { return prefs(c).getInt("method", 2); }
    static int dateSize(Context c) { return prefs(c).getInt("dateSize", 100); }

    /** Растёт при каждом изменении настроек, чтобы виджет пересоздавался целиком. */
    static int revision(Context c) { return prefs(c).getInt("revision", 0); }
    static void changed(Context c) {
        prefs(c).edit().putInt("revision", revision(c) + 1).apply();
    }

    static int backgroundColor(Context c) { return prefs(c).getInt("background", 0x33FFFFFF); }
    static int textColor(Context c) { return prefs(c).getInt("text", 0xFFFFFFFF); }
    static int textSize(Context c) { return prefs(c).getInt("size", 12); }
    static boolean advanced(Context c) { return prefs(c).getBoolean("advanced", false); }

    // Расширенные цвета: пока они выключены, вычисляются из основных
    static int secondaryColor(Context c) {
        int auto = (textColor(c) & 0x00FFFFFF) | 0x80000000;
        return advanced(c) ? prefs(c).getInt("secondary", auto) : auto;
    }
    static int dividerColor(Context c) {
        return advanced(c) ? prefs(c).getInt("divider", 0x55FFFFFF) : 0x55FFFFFF;
    }
    static int borderColor(Context c) {
        return advanced(c) ? prefs(c).getInt("border", 0x33FFFFFF) : 0x33FFFFFF;
    }

    static int daysAhead(Context c) { return prefs(c).getInt("days", 30); }
    static int rowGap(Context c) { return prefs(c).getInt("gap", 2); }
    static boolean showTime(Context c) { return prefs(c).getBoolean("time", true); }
    static boolean showDate(Context c) { return prefs(c).getBoolean("date", true); }
    static boolean hideEnded(Context c) { return prefs(c).getBoolean("hideEnded", true); }

    /** null, если пользователь ещё не выбирал календари. */
    static Set<String> hiddenCalendars(Context c) { return prefs(c).getStringSet("hidden", null); }
}
