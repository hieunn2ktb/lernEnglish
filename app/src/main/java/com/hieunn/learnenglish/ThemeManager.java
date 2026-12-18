package com.hieunn.learnenglish;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.widget.Toast;

import androidx.annotation.ColorRes;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.content.ContextCompat;

/**
 * Manages Light / Dark / Follow-System theme mode across the entire application.
 */
public final class ThemeManager {

    private static final String PREFS_NAME = "app_theme_prefs";
    private static final String KEY_THEME_MODE = "theme_mode";

    public static final int MODE_LIGHT = 0;
    public static final int MODE_DARK = 1;
    public static final int MODE_SYSTEM = 2;

    private ThemeManager() {
    }

    public static int getThemeMode(Context context) {
        if (context == null) return MODE_LIGHT;
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getInt(KEY_THEME_MODE, MODE_LIGHT);
    }

    public static void setThemeMode(Context context, int mode) {
        if (context == null) return;
        int safeMode = (mode == MODE_DARK || mode == MODE_SYSTEM) ? mode : MODE_LIGHT;
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putInt(KEY_THEME_MODE, safeMode).apply();
        applyMode(safeMode);
    }

    public static void applySavedTheme(Context context) {
        applyMode(getThemeMode(context));
    }

    public static void applyMode(int mode) {
        if (mode == MODE_DARK) {
            AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES);
        } else if (mode == MODE_SYSTEM) {
            AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
        } else {
            AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO);
        }
    }

    public static boolean isDarkMode(Context context) {
        if (context == null) return false;
        int nightFlags = context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return nightFlags == Configuration.UI_MODE_NIGHT_YES;
    }

    public static String getModeLabel(int mode) {
        if (mode == MODE_DARK) return "Tối";
        if (mode == MODE_SYSTEM) return "Theo máy";
        return "Sáng";
    }

    public static void showThemePickerDialog(Context context) {
        if (context == null) return;
        int current = getThemeMode(context);
        String[] labels = {"☀️ Giao diện Sáng", "🌙 Giao diện Tối", "📱 Tự động theo điện thoại"};
        new AlertDialog.Builder(context)
                .setTitle("🎨 Chọn giao diện")
                .setSingleChoiceItems(labels, current, (dialog, which) -> {
                    dialog.dismiss();
                    if (which != getThemeMode(context)) {
                        String msg = which == MODE_DARK
                                ? "Đã chuyển sang giao diện Tối 🌙"
                                : which == MODE_SYSTEM
                                    ? "Giao diện tự động theo điện thoại 📱"
                                    : "Đã chuyển sang giao diện Sáng ☀️";
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show();
                        setThemeMode(context, which);
                    }
                })
                .setNegativeButton("Đóng", null)
                .show();
    }

    public static int color(Context context, @ColorRes int colorResId) {
        return ContextCompat.getColor(context, colorResId);
    }

    /**
     * Adapts a light-mode background/surface hex color for Dark Mode using the app's Slate palette.
     */
    public static int bg(Context context, int lightHex) {
        if (!isDarkMode(context)) return lightHex;
        switch (lightHex) {
            case 0xFFFFFFFF: return color(context, R.color.surface_card);
            case 0xFFF3F4F6: return color(context, R.color.bg_screen);
            case 0xFFF8FAFC:
            case 0xFFF9FAFB: return color(context, R.color.surface_subtle);
            case 0xFFE5E7EB:
            case 0xFFE2E8F0: return color(context, R.color.border_subtle);
            case 0xFFEFF6FF:
            case 0xFFDBEAFE:
            case 0xFFEBF5FF: return color(context, R.color.surface_tint_blue);
            case 0xFFEEF2FF: return color(context, R.color.surface_tint_indigo);
            case 0xFFF0FDF4:
            case 0xFFECFDF5: return color(context, R.color.surface_tint_green);
            case 0xFFD1FAE5: return color(context, R.color.surface_tint_mint);
            case 0xFFFFFBEB: return color(context, R.color.surface_tint_amber);
            case 0xFFFEF3C7: return color(context, R.color.surface_tint_amber_strong);
            case 0xFFFEE2E2: return color(context, R.color.surface_tint_red);
            case 0xFFFEF2F2: return color(context, R.color.surface_tint_red_soft);
            case 0xFFF5F3FF: return color(context, R.color.surface_tint_purple);
            default: return lightHex;
        }
    }

    /**
     * Adapts a light-mode foreground/text hex color for Dark Mode (leaves white-on-accent text untouched).
     */
    public static int fg(Context context, int lightHex) {
        if (!isDarkMode(context)) return lightHex;
        switch (lightHex) {
            case 0xFF1F2937:
            case 0xFF111827:
            case 0xFF0F172A:
            case 0xFF1E293B: return color(context, R.color.text_primary);
            case 0xFF374151:
            case 0xFF4B5563:
            case 0xFF334155:
            case 0xFF475569: return color(context, R.color.text_secondary);
            case 0xFF6B7280:
            case 0xFF64748B: return color(context, R.color.text_muted);
            case 0xFF9CA3AF: return color(context, R.color.text_hint);
            case 0xFF1E3A8A:
            case 0xFF1D4ED8: return color(context, R.color.accent_blue_dark);
            case 0xFF2563EB:
            case 0xFF3B82F6: return color(context, R.color.accent_blue);
            case 0xFF4F46E5: return color(context, R.color.accent_indigo);
            case 0xFF065F46:
            case 0xFF047857:
            case 0xFF166534: return color(context, R.color.accent_green_dark);
            case 0xFF059669:
            case 0xFF15803D:
            case 0xFF16A34A: return color(context, R.color.accent_green);
            case 0xFF92400E:
            case 0xFFB45309: return color(context, R.color.accent_amber_dark);
            case 0xFFD97706: return color(context, R.color.accent_amber);
            case 0xFF991B1B:
            case 0xFFB91C1C: return color(context, R.color.accent_red_dark);
            case 0xFFDC2626:
            case 0xFFEF4444: return color(context, R.color.accent_red);
            case 0xFF7C3AED: return color(context, R.color.accent_purple);
            default: return lightHex;
        }
    }
}
