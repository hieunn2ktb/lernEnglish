package com.hieunn.learnenglish;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.provider.Settings;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Persistently stores starred (bookmarked) vocabulary words across the entire app
 * and synchronizes them with the Lock Screen flashcard notification.
 */
public class StarredVocabManager {

    private static final String PREF_NAME = "starred_vocab_prefs";
    private static final String KEY_ITEMS = "starred_items_json";
    private static final String KEY_LOCKSCREEN_ENABLED = "lockscreen_enabled";
    private static final String KEY_CURRENT_INDEX = "lockscreen_current_index";

    public static class StarredWord {
        public final String word;
        public final String meaning;
        public final String phonetic;
        public final String wordType;

        public StarredWord(String word, String meaning, String phonetic, String wordType) {
            this.word = word == null ? "" : word.trim();
            this.meaning = meaning == null ? "" : meaning.trim();
            this.phonetic = phonetic == null ? "" : phonetic.trim();
            this.wordType = wordType == null ? "" : wordType.trim();
        }

        public String key() {
            return word.toLowerCase(Locale.US);
        }
    }

    public static List<StarredWord> getAll(Context context) {
        List<StarredWord> list = new ArrayList<>();
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        String raw = prefs.getString(KEY_ITEMS, "[]");
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String w = o.optString("word", "").trim();
                if (w.isEmpty()) continue;
                list.add(new StarredWord(
                        w,
                        o.optString("meaning", ""),
                        o.optString("phonetic", ""),
                        o.optString("wordType", "")
                ));
            }
        } catch (Exception ignored) {
        }
        return list;
    }

    private static void saveAll(Context context, List<StarredWord> list) {
        JSONArray arr = new JSONArray();
        for (StarredWord item : list) {
            try {
                JSONObject o = new JSONObject();
                o.put("word", item.word);
                o.put("meaning", item.meaning);
                o.put("phonetic", item.phonetic);
                o.put("wordType", item.wordType);
                arr.put(o);
            } catch (Exception ignored) {
            }
        }
        context.getApplicationContext()
                .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_ITEMS, arr.toString())
                .apply();
    }

    public static boolean isStarred(Context context, String word) {
        if (word == null || word.trim().isEmpty()) return false;
        String key = word.trim().toLowerCase(Locale.US);
        for (StarredWord item : getAll(context)) {
            if (item.key().equals(key)) return true;
        }
        return false;
    }

    /**
     * Toggles star state for a word. Returns true if now starred, false if unstarred.
     */
    public static boolean toggleStar(Context context, VocabItem item) {
        if (item == null || item.getEnglishWord() == null || item.getEnglishWord().trim().isEmpty()) {
            return false;
        }
        List<StarredWord> list = getAll(context);
        String key = item.getEnglishWord().trim().toLowerCase(Locale.US);
        int existingIdx = -1;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).key().equals(key)) {
                existingIdx = i;
                break;
            }
        }

        boolean nowStarred;
        if (existingIdx >= 0) {
            list.remove(existingIdx);
            nowStarred = false;
        } else {
            // Put newly starred word at the front so it shows immediately on the lock screen!
            list.add(0, new StarredWord(
                    item.getEnglishWord(),
                    item.getVietnameseMeaning(),
                    item.getPhonetic(),
                    item.getWordType()
            ));
            setCurrentIndex(context, 0);
            nowStarred = true;
        }
        saveAll(context, list);

        if (nowStarred && context instanceof Activity) {
            LockScreenVocabHelper.requestPermissionIfNeeded((Activity) context);
        }
        LockScreenVocabHelper.refreshLockScreenCard(context);
        return nowStarred;
    }

    public static void unstarByWord(Context context, String word) {
        if (word == null || word.trim().isEmpty()) return;
        List<StarredWord> list = getAll(context);
        String key = word.trim().toLowerCase(Locale.US);
        boolean removed = false;
        for (int i = list.size() - 1; i >= 0; i--) {
            if (list.get(i).key().equals(key)) {
                list.remove(i);
                removed = true;
            }
        }
        if (removed) {
            saveAll(context, list);
            if (!list.isEmpty()) {
                int idx = getCurrentIndex(context);
                if (idx >= list.size()) setCurrentIndex(context, 0);
            } else {
                setCurrentIndex(context, 0);
            }
            LockScreenVocabHelper.refreshLockScreenCard(context);
        }
    }

    public static boolean isLockScreenEnabled(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_LOCKSCREEN_ENABLED, true);
    }

    public static void setLockScreenEnabled(Context context, boolean enabled) {
        context.getApplicationContext()
                .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_LOCKSCREEN_ENABLED, enabled)
                .apply();
        LockScreenVocabHelper.refreshLockScreenCard(context);
    }

    public static int getCurrentIndex(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .getInt(KEY_CURRENT_INDEX, 0);
    }

    public static void setCurrentIndex(Context context, int idx) {
        context.getApplicationContext()
                .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .edit()
                .putInt(KEY_CURRENT_INDEX, Math.max(0, idx))
                .apply();
    }

    public static void advanceToNextWord(Context context) {
        List<StarredWord> list = getAll(context);
        if (list.isEmpty()) {
            LockScreenVocabHelper.refreshLockScreenCard(context);
            return;
        }
        int next = (getCurrentIndex(context) + 1) % list.size();
        setCurrentIndex(context, next);
        LockScreenVocabHelper.refreshLockScreenCard(context);
    }

    public static void showManagerDialog(Activity activity, Runnable onChanged) {
        List<StarredWord> list = getAll(activity);
        int pad = (int) (18 * activity.getResources().getDisplayMetrics().density);

        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(pad, pad / 2, pad, pad / 2);

        Switch swLockScreen = new Switch(activity);
        swLockScreen.setText("Hiện từ gắn sao trên màn hình khóa");
        swLockScreen.setChecked(isLockScreenEnabled(activity));
        swLockScreen.setTextSize(14);
        swLockScreen.setOnCheckedChangeListener((btn, checked) -> {
            if (checked) {
                LockScreenVocabHelper.requestPermissionIfNeeded(activity);
            }
            setLockScreenEnabled(activity, checked);
            Toast.makeText(activity,
                    checked ? "Đã bật hiện từ trên màn hình khóa!" : "Đã tắt hiện từ trên màn hình khóa",
                    Toast.LENGTH_SHORT).show();
            if (onChanged != null) onChanged.run();
        });
        header.addView(swLockScreen);

        Switch swDailySentence = new Switch(activity);
        swDailySentence.setText("Hiện câu giao tiếp hằng ngày trên màn hình khóa");
        swDailySentence.setChecked(DailySentenceManager.isLockScreenEnabled(activity));
        swDailySentence.setTextSize(14);
        LinearLayout.LayoutParams lpDailySw = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpDailySw.topMargin = pad / 3;
        swDailySentence.setLayoutParams(lpDailySw);
        swDailySentence.setOnCheckedChangeListener((btn, checked) -> {
            if (checked) {
                LockScreenVocabHelper.requestPermissionIfNeeded(activity);
            }
            DailySentenceManager.setLockScreenEnabled(activity, checked);
            Toast.makeText(activity,
                    checked ? "Đã bật câu giao tiếp hằng ngày trên màn hình khóa!" : "Đã tắt câu giao tiếp trên màn hình khóa",
                    Toast.LENGTH_SHORT).show();
            if (onChanged != null) onChanged.run();
        });
        header.addView(swDailySentence);

        android.widget.Button btnWallpaperSetup = new android.widget.Button(activity);
        btnWallpaperSetup.setText(LockScreenWallpaperHelper.isEnabled(activity)
                ? "🖼️ Đang in thẳng lên hình nền khóa (Tùy chỉnh)"
                : "🖼️ In thẳng lên màn hình khóa (Không cần thông báo)");
        btnWallpaperSetup.setAllCaps(false);
        btnWallpaperSetup.setTextSize(12);
        LinearLayout.LayoutParams lpWallBtn = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpWallBtn.topMargin = pad / 2;
        btnWallpaperSetup.setLayoutParams(lpWallBtn);
        btnWallpaperSetup.setOnClickListener(v ->
                activity.startActivity(new Intent(activity, LockScreenWallpaperActivity.class)));
        header.addView(btnWallpaperSetup);

        TextView tvHint = new TextView(activity);
        tvHint.setText(list.isEmpty()
                ? "Chưa có từ nào được gắn sao ⭐.\nHãy bấm biểu tượng ngôi sao ở từ bạn chưa biết để từ đó hiện cùng câu giao tiếp hằng ngày trên màn hình khóa!"
                : "Hiện có " + list.size() + " từ đã gắn sao (hiển thị chung với câu giao tiếp hằng ngày trên màn hình khóa). Tự động đổi từ mỗi 30 phút hoặc bấm trực tiếp trên màn hình khóa.");
        tvHint.setTextSize(12);
        tvHint.setTextColor(ThemeManager.fg(tvHint.getContext(), 0xFF4B5563));
        LinearLayout.LayoutParams lpHint = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpHint.topMargin = pad / 2;
        tvHint.setLayoutParams(lpHint);
        header.addView(tvHint);

        AlertDialog.Builder builder = new AlertDialog.Builder(activity)
                .setTitle("⭐ Từ gắn sao (Màn hình khóa)")
                .setCustomTitle(null)
                .setNegativeButton("Đóng", null)
                .setNeutralButton("Cài đặt thông báo", (d, w) -> {
                    try {
                        Intent intent = new Intent();
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            intent.setAction(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                            intent.putExtra(Settings.EXTRA_APP_PACKAGE, activity.getPackageName());
                        } else {
                            intent.setAction(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                            intent.setData(android.net.Uri.parse("package:" + activity.getPackageName()));
                        }
                        activity.startActivity(intent);
                    } catch (Exception e) {
                        Toast.makeText(activity, "Hãy mở Cài đặt → Ứng dụng → Thông báo → bật 'Màn hình khóa'", Toast.LENGTH_LONG).show();
                    }
                });

        if (list.isEmpty()) {
            builder.setView(header);
        } else {
            String[] labels = new String[list.size()];
            for (int i = 0; i < list.size(); i++) {
                StarredWord w = list.get(i);
                EnglishExampleManager.ExampleSentence ex = EnglishExampleManager.getExample(activity, w.word);
                String line = "⭐ " + w.word + " — " + w.meaning;
                if (ex != null && !ex.english.isEmpty()) {
                    line += "\n    💬 " + ex.english;
                }
                labels[i] = line;
            }
            builder.setCustomTitle(header);
            builder.setItems(labels, (dialog, which) -> {
                StarredWord chosen = list.get(which);
                new AlertDialog.Builder(activity)
                        .setTitle(chosen.word + " — " + chosen.meaning)
                        .setMessage("Bạn muốn thao tác gì với từ này?")
                        .setPositiveButton("Hiện ngay trên màn hình khóa", (d2, w2) -> {
                            setCurrentIndex(activity, which);
                            setLockScreenEnabled(activity, true);
                            LockScreenVocabHelper.requestPermissionIfNeeded(activity);
                            LockScreenVocabHelper.refreshLockScreenCard(activity);
                            Toast.makeText(activity, "Đã ghim \"" + chosen.word + "\" lên màn hình khóa!", Toast.LENGTH_SHORT).show();
                        })
                        .setNegativeButton("✓ Đã thuộc (Bỏ sao)", (d2, w2) -> {
                            unstarByWord(activity, chosen.word);
                            Toast.makeText(activity, "Đã bỏ sao \"" + chosen.word + "\"", Toast.LENGTH_SHORT).show();
                            if (onChanged != null) onChanged.run();
                        })
                        .setNeutralButton("Hủy", null)
                        .show();
            });
            builder.setPositiveButton("Đổi từ ngay", (d, w) -> {
                LockScreenVocabHelper.requestPermissionIfNeeded(activity);
                advanceToNextWord(activity);
                Toast.makeText(activity, "Đã chuyển sang từ gắn sao tiếp theo trên màn hình khóa!", Toast.LENGTH_SHORT).show();
            });
        }

        builder.show();
    }
}
