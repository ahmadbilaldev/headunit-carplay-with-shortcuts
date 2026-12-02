package dev.bilal.headunit;

import android.content.Context;
import android.content.SharedPreferences;

final class Prefs {
    static SharedPreferences p(Context c) { return c.getSharedPreferences("enabler", 0); }
    static boolean enabled(Context c) { return p(c).getBoolean("enabled", false); }
    /** Off by default: a screen that restarts by itself alarms people. */
    static boolean autoRestart(Context c) { return p(c).getBoolean("autoRestart", false); }
    static boolean shortcuts(Context c) { return p(c).getBoolean("shortcuts", false); }
    static void set(Context c, String k, boolean v) { p(c).edit().putBoolean(k, v).commit(); }
    static void set(Context c, String k, String v) { p(c).edit().putString(k, v).commit(); }
    static String get(Context c, String k) { return p(c).getString(k, null); }
}
