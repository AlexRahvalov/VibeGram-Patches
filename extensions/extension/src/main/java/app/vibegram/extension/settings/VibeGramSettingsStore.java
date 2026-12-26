package app.vibegram.extension.settings;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Process;

/**
 * SharedPreferences-backed storage for VibeGram patch settings.
 * All keys live in a dedicated private preferences file inside the host app.
 */
public final class VibeGramSettingsStore {
    public static final String PREFS_NAME = "vibegram_settings";

    private VibeGramSettingsStore() {
    }

    private static SharedPreferences prefs(Context context) {
        if (context == null || Process.isIsolated()) {
            return null;
        }
        try {
            Context appContext = context.getApplicationContext();
            Context target = appContext != null ? appContext : context;
            return target.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        } catch (Throwable t) {
            VibeGramLog.warn("store.prefs", t);
            return null;
        }
    }

    public static boolean getBoolean(Context context, String key, boolean defaultValue) {
        if (key == null) {
            return defaultValue;
        }
        SharedPreferences sp = prefs(context);
        return sp != null ? sp.getBoolean(key, defaultValue) : defaultValue;
    }

    public static void setBoolean(Context context, String key, boolean value) {
        if (key == null) {
            return;
        }
        SharedPreferences sp = prefs(context);
        if (sp != null) {
            sp.edit().putBoolean(key, value).apply();
        }
    }

    public static boolean toggleBoolean(Context context, String key, boolean defaultValue) {
        boolean next = !getBoolean(context, key, defaultValue);
        setBoolean(context, key, next);
        return next;
    }

    public static String getString(Context context, String key, String defaultValue) {
        if (key == null) {
            return defaultValue;
        }
        SharedPreferences sp = prefs(context);
        return sp != null ? sp.getString(key, defaultValue) : defaultValue;
    }

    public static void setString(Context context, String key, String value) {
        if (key == null) {
            return;
        }
        SharedPreferences sp = prefs(context);
        if (sp != null) {
            sp.edit().putString(key, value).apply();
        }
    }

    public static int getInt(Context context, String key, int defaultValue) {
        if (key == null) {
            return defaultValue;
        }
        SharedPreferences sp = prefs(context);
        return sp != null ? sp.getInt(key, defaultValue) : defaultValue;
    }

    public static void setInt(Context context, String key, int value) {
        if (key == null) {
            return;
        }
        SharedPreferences sp = prefs(context);
        if (sp != null) {
            sp.edit().putInt(key, value).apply();
        }
    }

    public static void clearAll(Context context) {
        SharedPreferences sp = prefs(context);
        if (sp != null) {
            sp.edit().clear().apply();
        }
    }
}
