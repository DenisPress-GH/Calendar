package ru.simple.calwidget;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Set;

/** Настройки, общие для всех виджетов. */
final class Settings {
    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("settings", Context.MODE_PRIVATE);
    }

    static int backgroundColor(Context context) {
        return prefs(context).getInt("background", 0x33FFFFFF);
    }

    static int textColor(Context context) {
        return prefs(context).getInt("text", 0xFFFFFFFF);
    }

    static int textSize(Context context) {
        return prefs(context).getInt("size", 12);
    }

    /** null, если пользователь ещё не выбирал календари. */
    static Set<String> hiddenCalendars(Context context) {
        return prefs(context).getStringSet("hidden", null);
    }
}
