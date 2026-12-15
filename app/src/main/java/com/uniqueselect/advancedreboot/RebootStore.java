package com.uniqueselect.advancedreboot;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

public final class RebootStore {
    private static final String PREFS = "advanced_reboot_prefs";
    private static final String KEY_THEME = "theme_hex";
    private static final String KEY_CONFIRM = "confirm_before_action";
    private static final String KEY_SYNC = "sync_before_reboot";

    public static final String DEFAULT_THEME = "#FF453A";

    private RebootStore() {}

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static String getThemeColor(Context ctx) {
        String hex = prefs(ctx).getString(KEY_THEME, DEFAULT_THEME);
        if (hex == null || !hex.matches("^#[0-9A-Fa-f]{6}$")) {
            return DEFAULT_THEME;
        }
        return hex.toUpperCase();
    }

    public static void saveThemeColor(Context ctx, String hex) {
        if (hex == null) return;
        String clean = hex.trim().toUpperCase();
        if (!clean.startsWith("#")) clean = "#" + clean;
        if (clean.matches("^#[0-9A-F]{6}$")) {
            prefs(ctx).edit().putString(KEY_THEME, clean).apply();
        }
    }

    public static JSONObject getSettings(Context ctx) {
        SharedPreferences p = prefs(ctx);
        JSONObject obj = new JSONObject();
        try {
            obj.put("confirmBeforeAction", p.getBoolean(KEY_CONFIRM, true));
            obj.put("syncBeforeReboot", p.getBoolean(KEY_SYNC, true));
        } catch (Exception ignored) {}
        return obj;
    }

    public static void saveSettings(Context ctx, String jsonStr) {
        if (jsonStr == null || jsonStr.trim().isEmpty()) return;
        try {
            JSONObject obj = new JSONObject(jsonStr);
            SharedPreferences.Editor ed = prefs(ctx).edit();
            if (obj.has("confirmBeforeAction")) {
                ed.putBoolean(KEY_CONFIRM, obj.optBoolean("confirmBeforeAction", true));
            }
            if (obj.has("syncBeforeReboot")) {
                ed.putBoolean(KEY_SYNC, obj.optBoolean("syncBeforeReboot", true));
            }
            ed.apply();
        } catch (Exception ignored) {}
    }
}
