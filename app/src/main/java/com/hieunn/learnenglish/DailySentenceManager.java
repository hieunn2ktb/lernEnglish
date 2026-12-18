package com.hieunn.learnenglish;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.os.Build;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import com.hieunn.learnenglish.ai.GeminiApiClient;
import com.hieunn.learnenglish.ai.GeminiConfig;
import com.hieunn.learnenglish.ai.NaturalVoicePlayer;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;

/**
 * Generates and persists ONE everyday conversational English sentence per day
 * (using Gemini AI when configured + curated offline bank for instant & offline availability)
 * and syncs it to the Lock Screen flashcard alongside starred vocabulary words.
 */
public class DailySentenceManager {

    private static final String ASSET_FILE = "daily_english_sentences.json";
    private static final String PREF_NAME = "daily_sentence_prefs";
    private static final String KEY_CURRENT_JSON = "current_daily_sentence_json";
    private static final String KEY_HISTORY_JSON = "daily_sentence_history_json";
    private static final String KEY_LOCKSCREEN_ENABLED = "daily_sentence_lockscreen_enabled";
    private static final String KEY_AI_UPGRADED_DATE = "daily_sentence_ai_upgraded_date";
    private static final String KEY_AI_LAST_TRY_MS = "daily_sentence_ai_last_try_ms";
    private static final String KEY_PERM_ASKED_LAUNCH = "lockscreen_perm_asked_on_launch";

    private static final int MAX_HISTORY = 60;
    private static final long AI_RETRY_COOLDOWN_MS = 30L * 60L * 1000L; // 30 minutes on transient failure

    private static final String[] DAILY_TOPICS = {
            "chào hỏi & bắt chuyện hằng ngày",
            "giao tiếp nơi công sở & làm việc nhóm",
            "hẹn gặp bạn bè & lên kế hoạch",
            "ăn uống, quán cà phê & mua sắm",
            "nhờ giúp đỡ & từ chối lịch sự",
            "thể hiện cảm xúc, đồng tình & phản hồi tự nhiên",
            "di chuyển, thời tiết & tình huống đời thường",
            "động viên, khen ngợi & an ủi bạn bè"
    };

    private static volatile boolean aiUpgradeInFlight = false;
    private static List<DailySentence> cachedOfflineBank;

    public static class DailySentence {
        public final String date;
        public final String english;
        public final String vietnamese;
        public final String situation;
        public final String tip;
        public final boolean fromAi;

        public DailySentence(String date, String english, String vietnamese, String situation, String tip, boolean fromAi) {
            this.date = date == null ? "" : date.trim();
            this.english = english == null ? "" : english.trim();
            this.vietnamese = vietnamese == null ? "" : vietnamese.trim();
            this.situation = situation == null ? "" : situation.trim();
            this.tip = tip == null ? "" : tip.trim();
            this.fromAi = fromAi;
        }

        public JSONObject toJson() {
            JSONObject o = new JSONObject();
            try {
                o.put("date", date);
                o.put("en", english);
                o.put("vi", vietnamese);
                o.put("situation", situation);
                o.put("tip", tip);
                o.put("fromAi", fromAi);
            } catch (Exception ignored) {
            }
            return o;
        }

        public static DailySentence fromJson(JSONObject o) {
            if (o == null) return null;
            String en = o.optString("en", "").trim();
            if (en.isEmpty()) return null;
            return new DailySentence(
                    o.optString("date", ""),
                    en,
                    o.optString("vi", ""),
                    o.optString("situation", ""),
                    o.optString("tip", ""),
                    o.optBoolean("fromAi", false)
            );
        }
    }

    public interface SentenceCallback {
        void onReady(DailySentence sentence, boolean generatedByAi);
    }

    public static String getTodayKey() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    public static String getTodayDisplayDate() {
        return new SimpleDateFormat("dd/MM", Locale.getDefault()).format(new Date());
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

    public static boolean shouldAskPermissionOnLaunch(Context context) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        if (prefs.getBoolean(KEY_PERM_ASKED_LAUNCH, false)) {
            return false;
        }
        prefs.edit().putBoolean(KEY_PERM_ASKED_LAUNCH, true).apply();
        return true;
    }

    /**
     * Synchronously returns today's daily conversational English sentence.
     * If today is a new day (or first run), immediately picks a fresh non-repeating sentence
     * from the offline bank so the Lock Screen and UI are never empty.
     */
    public static synchronized DailySentence getOrCreateTodaySync(Context context) {
        Context appCtx = context.getApplicationContext();
        String today = getTodayKey();
        DailySentence current = loadCurrent(appCtx);
        if (current != null && today.equals(current.date) && !current.english.isEmpty()) {
            return current;
        }

        DailySentence picked = pickUnseenOfflineSentence(appCtx, today, current != null ? current.english : "");
        saveCurrentAndHistory(appCtx, picked);
        return picked;
    }

    /**
     * If Gemini API key is configured and today's sentence has not yet been generated by AI,
     * asynchronously asks Gemini for a fresh everyday conversational English sentence and
     * automatically updates both storage and the Lock Screen notification.
     */
    public static void upgradeTodayWithAiIfNeeded(Context context, SentenceCallback callback) {
        Context appCtx = context.getApplicationContext();
        DailySentence current = getOrCreateTodaySync(appCtx);
        String today = getTodayKey();

        if (!GeminiConfig.hasApiKey(appCtx)) {
            if (callback != null) callback.onReady(current, current.fromAi);
            return;
        }

        SharedPreferences prefs = appCtx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        if (current.fromAi && today.equals(current.date)) {
            if (callback != null) callback.onReady(current, true);
            return;
        }
        if (today.equals(prefs.getString(KEY_AI_UPGRADED_DATE, ""))) {
            if (callback != null) callback.onReady(current, current.fromAi);
            return;
        }

        long lastTry = prefs.getLong(KEY_AI_LAST_TRY_MS, 0L);
        if (aiUpgradeInFlight || (System.currentTimeMillis() - lastTry) < AI_RETRY_COOLDOWN_MS) {
            if (callback != null) callback.onReady(current, current.fromAi);
            return;
        }

        aiUpgradeInFlight = true;
        prefs.edit().putLong(KEY_AI_LAST_TRY_MS, System.currentTimeMillis()).apply();

        requestSentenceFromGemini(appCtx, today, new GeminiSentenceCallback() {
            @Override
            public void onSuccess(DailySentence aiSentence) {
                aiUpgradeInFlight = false;
                saveCurrentAndHistory(appCtx, aiSentence);
                prefs.edit().putString(KEY_AI_UPGRADED_DATE, today).apply();
                LockScreenVocabHelper.refreshLockScreenCard(appCtx);
                if (callback != null) callback.onReady(aiSentence, true);
            }

            @Override
            public void onFailure() {
                aiUpgradeInFlight = false;
                if (callback != null) callback.onReady(current, false);
            }
        });
    }

    /**
     * Generates a brand-new conversational English sentence on demand (e.g. "Gen câu mới").
     * Uses Gemini AI when available; falls back seamlessly to a fresh unseen sentence from the offline bank.
     */
    public static void generateNewSentenceNow(Context context, SentenceCallback callback) {
        Context appCtx = context.getApplicationContext();
        String today = getTodayKey();
        DailySentence previous = loadCurrent(appCtx);
        String prevEnglish = previous != null ? previous.english : "";

        if (!GeminiConfig.hasApiKey(appCtx)) {
            DailySentence offline = pickUnseenOfflineSentence(appCtx, today, prevEnglish);
            saveCurrentAndHistory(appCtx, offline);
            LockScreenVocabHelper.refreshLockScreenCard(appCtx);
            if (callback != null) callback.onReady(offline, false);
            return;
        }

        requestSentenceFromGemini(appCtx, today, new GeminiSentenceCallback() {
            @Override
            public void onSuccess(DailySentence aiSentence) {
                saveCurrentAndHistory(appCtx, aiSentence);
                appCtx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                        .edit()
                        .putString(KEY_AI_UPGRADED_DATE, today)
                        .apply();
                LockScreenVocabHelper.refreshLockScreenCard(appCtx);
                if (callback != null) callback.onReady(aiSentence, true);
            }

            @Override
            public void onFailure() {
                DailySentence offline = pickUnseenOfflineSentence(appCtx, today, prevEnglish);
                saveCurrentAndHistory(appCtx, offline);
                LockScreenVocabHelper.refreshLockScreenCard(appCtx);
                if (callback != null) callback.onReady(offline, false);
            }
        });
    }

    /**
     * Immediately switches to a fresh unseen offline sentence (zero network latency).
     */
    public static DailySentence switchToNextOfflineNow(Context context) {
        Context appCtx = context.getApplicationContext();
        String today = getTodayKey();
        DailySentence previous = loadCurrent(appCtx);
        String prevEnglish = previous != null ? previous.english : "";
        DailySentence offline = pickUnseenOfflineSentence(appCtx, today, prevEnglish);
        saveCurrentAndHistory(appCtx, offline);
        LockScreenVocabHelper.refreshLockScreenCard(appCtx);
        return offline;
    }

    private interface GeminiSentenceCallback {
        void onSuccess(DailySentence sentence);
        void onFailure();
    }

    private static void requestSentenceFromGemini(Context appCtx, String today, GeminiSentenceCallback callback) {
        List<DailySentence> history = getHistory(appCtx);
        StringBuilder avoidList = new StringBuilder();
        int limit = Math.min(history.size(), 15);
        for (int i = 0; i < limit; i++) {
            if (i > 0) avoidList.append(" | ");
            avoidList.append(history.get(i).english);
        }

        int dayOfYear = Calendar.getInstance().get(Calendar.DAY_OF_YEAR);
        String topic = DAILY_TOPICS[(dayOfYear + history.size()) % DAILY_TOPICS.length];

        String prompt = "Hãy tạo ĐÚNG 1 câu tiếng Anh giao tiếp thông dụng hằng ngày (ngắn gọn 3 đến 10 từ, cực kỳ tự nhiên như người bản xứ hay nói) thuộc chủ đề: "
                + topic + ".\n"
                + "Câu này sẽ hiển thị trên màn hình khóa điện thoại để người Việt học mỗi ngày nên cần dễ nhớ, áp dụng được ngay.\n"
                + (avoidList.length() > 0 ? "KHÔNG trùng với các câu gần đây: " + avoidList + "\n" : "")
                + "Trả về JSON hợp lệ theo đúng cấu trúc:\n"
                + "{\n"
                + "  \"en\": \"Câu tiếng Anh tự nhiên\",\n"
                + "  \"vi\": \"Nghĩa tiếng Việt tự nhiên, ngắn gọn\",\n"
                + "  \"situation\": \"Tên chủ đề ngắn (2-4 từ tiếng Việt)\",\n"
                + "  \"tip\": \"1 câu ngắn (tối đa 15 từ tiếng Việt) giải thích khi nào dùng câu này\"\n"
                + "}";

        GeminiApiClient.generateContent(
                appCtx,
                "You are an English communication coach for Vietnamese learners. Always respond strictly in valid JSON with one natural, high-frequency everyday spoken English expression.",
                prompt,
                true,
                new GeminiApiClient.Callback() {
                    @Override
                    public void onSuccess(String responseText) {
                        JSONObject obj = GeminiApiClient.extractJsonObject(responseText);
                        if (obj != null) {
                            String en = obj.optString("en", "").trim();
                            String vi = obj.optString("vi", "").trim();
                            String situation = obj.optString("situation", "Giao tiếp hằng ngày").trim();
                            String tip = obj.optString("tip", "").trim();
                            if (!en.isEmpty() && !vi.isEmpty()) {
                                DailySentence s = new DailySentence(today, en, vi, situation, tip, true);
                                callback.onSuccess(s);
                                return;
                            }
                        }
                        callback.onFailure();
                    }

                    @Override
                    public void onError(String errorMessage) {
                        callback.onFailure();
                    }
                }
        );
    }

    private static DailySentence loadCurrent(Context appCtx) {
        String raw = appCtx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .getString(KEY_CURRENT_JSON, "");
        if (raw == null || raw.trim().isEmpty()) return null;
        try {
            return DailySentence.fromJson(new JSONObject(raw));
        } catch (Exception ignored) {
            return null;
        }
    }

    public static List<DailySentence> getHistory(Context context) {
        List<DailySentence> list = new ArrayList<>();
        String raw = context.getApplicationContext()
                .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .getString(KEY_HISTORY_JSON, "[]");
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                DailySentence s = DailySentence.fromJson(arr.optJSONObject(i));
                if (s != null) list.add(s);
            }
        } catch (Exception ignored) {
        }
        return list;
    }

    private static synchronized void saveCurrentAndHistory(Context appCtx, DailySentence sentence) {
        if (sentence == null || sentence.english.isEmpty()) return;
        SharedPreferences prefs = appCtx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);

        List<DailySentence> history = getHistory(appCtx);
        String normNew = sentence.english.toLowerCase(Locale.US);
        for (int i = history.size() - 1; i >= 0; i--) {
            if (history.get(i).english.toLowerCase(Locale.US).equals(normNew)) {
                history.remove(i);
            }
        }
        history.add(0, sentence);
        while (history.size() > MAX_HISTORY) {
            history.remove(history.size() - 1);
        }

        JSONArray arr = new JSONArray();
        for (DailySentence item : history) {
            arr.put(item.toJson());
        }

        prefs.edit()
                .putString(KEY_CURRENT_JSON, sentence.toJson().toString())
                .putString(KEY_HISTORY_JSON, arr.toString())
                .apply();
    }

    private static synchronized List<DailySentence> loadOfflineBank(Context appCtx) {
        if (cachedOfflineBank != null && !cachedOfflineBank.isEmpty()) {
            return cachedOfflineBank;
        }
        List<DailySentence> list = new ArrayList<>();
        try (InputStream is = appCtx.getAssets().open(ASSET_FILE)) {
            byte[] buf = new byte[is.available()];
            int read = is.read(buf);
            if (read > 0) {
                JSONArray arr = new JSONArray(new String(buf, 0, read, StandardCharsets.UTF_8));
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    String en = o.optString("en", "").trim();
                    String vi = o.optString("vi", "").trim();
                    if (!en.isEmpty()) {
                        list.add(new DailySentence(
                                "",
                                en,
                                vi,
                                o.optString("situation", "Giao tiếp hằng ngày"),
                                o.optString("tip", ""),
                                false
                        ));
                    }
                }
            }
        } catch (Exception ignored) {
        }

        if (list.isEmpty()) {
            list.add(new DailySentence(
                    "",
                    "How's it going?",
                    "Dạo này bạn sao rồi?",
                    "Chào hỏi hằng ngày",
                    "Cách hỏi thăm thân mật, tự nhiên hơn 'How are you?'.",
                    false
            ));
        }
        cachedOfflineBank = list;
        return list;
    }

    private static DailySentence pickUnseenOfflineSentence(Context appCtx, String today, String excludeEnglish) {
        List<DailySentence> bank = loadOfflineBank(appCtx);
        List<DailySentence> history = getHistory(appCtx);

        Set<String> seen = new HashSet<>();
        for (DailySentence h : history) {
            seen.add(h.english.toLowerCase(Locale.US));
        }
        if (excludeEnglish != null && !excludeEnglish.trim().isEmpty()) {
            seen.add(excludeEnglish.trim().toLowerCase(Locale.US));
        }

        List<DailySentence> unseen = new ArrayList<>();
        for (DailySentence item : bank) {
            if (!seen.contains(item.english.toLowerCase(Locale.US))) {
                unseen.add(item);
            }
        }

        List<DailySentence> pool = unseen.isEmpty() ? bank : unseen;
        DailySentence chosen;
        if (pool.size() == 1) {
            chosen = pool.get(0);
        } else {
            int idx = new Random().nextInt(pool.size());
            chosen = pool.get(idx);
            if (excludeEnglish != null && chosen.english.equalsIgnoreCase(excludeEnglish.trim())) {
                chosen = pool.get((idx + 1) % pool.size());
            }
        }

        return new DailySentence(
                today,
                chosen.english,
                chosen.vietnamese,
                chosen.situation,
                chosen.tip,
                false
        );
    }

    /**
     * Opens a clean dialog showing today's conversational English sentence,
     * pronunciation playback, instant regenerate button, Lock Screen toggle, and recent history.
     */
    public static void showDialog(Activity activity, Runnable onChanged) {
        if (activity == null || activity.isFinishing()) return;

        DailySentence initial = getOrCreateTodaySync(activity);
        final DailySentence[] currentHolder = new DailySentence[]{initial};

        int pad = dpToPx(activity, 18);

        ScrollView scroll = new ScrollView(activity);
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, dpToPx(activity, 12), pad, dpToPx(activity, 8));
        scroll.addView(root);

        // Sentence card container
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_card_rounded);
        card.setPadding(dpToPx(activity, 14), dpToPx(activity, 14), dpToPx(activity, 14), dpToPx(activity, 14));
        root.addView(card);

        TextView tvMeta = new TextView(activity);
        tvMeta.setTextSize(11);
        tvMeta.setTextColor(ThemeManager.fg(tvMeta.getContext(), 0xFF2563EB));
        tvMeta.setTypeface(null, Typeface.BOLD);
        card.addView(tvMeta);

        TextView tvEnglish = new TextView(activity);
        tvEnglish.setTextSize(19);
        tvEnglish.setTextColor(ThemeManager.fg(tvEnglish.getContext(), 0xFF111827));
        tvEnglish.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams lpEn = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpEn.topMargin = dpToPx(activity, 6);
        tvEnglish.setLayoutParams(lpEn);
        card.addView(tvEnglish);

        TextView tvVietnamese = new TextView(activity);
        tvVietnamese.setTextSize(15);
        tvVietnamese.setTextColor(ThemeManager.fg(tvVietnamese.getContext(), 0xFF374151));
        LinearLayout.LayoutParams lpVi = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpVi.topMargin = dpToPx(activity, 4);
        tvVietnamese.setLayoutParams(lpVi);
        card.addView(tvVietnamese);

        TextView tvTip = new TextView(activity);
        tvTip.setTextSize(12);
        tvTip.setTextColor(ThemeManager.fg(tvTip.getContext(), 0xFF4B5563));
        LinearLayout.LayoutParams lpTip = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpTip.topMargin = dpToPx(activity, 8);
        tvTip.setLayoutParams(lpTip);
        card.addView(tvTip);

        // Action row: Speak & Regenerate
        LinearLayout actionRow = new LinearLayout(activity);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);
        actionRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lpActions = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpActions.topMargin = dpToPx(activity, 12);
        actionRow.setLayoutParams(lpActions);

        Button btnSpeak = new Button(activity);
        btnSpeak.setText("🔊 Nghe phát âm");
        btnSpeak.setAllCaps(false);
        btnSpeak.setTextSize(12);
        LinearLayout.LayoutParams lpBtn1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lpBtn1.rightMargin = dpToPx(activity, 6);
        btnSpeak.setLayoutParams(lpBtn1);

        Button btnRegen = new Button(activity);
        btnRegen.setText(GeminiConfig.hasApiKey(activity) ? "✨ Gen câu mới" : "🔄 Đổi câu khác");
        btnRegen.setAllCaps(false);
        btnRegen.setTextSize(12);
        LinearLayout.LayoutParams lpBtn2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        btnRegen.setLayoutParams(lpBtn2);

        actionRow.addView(btnSpeak);
        actionRow.addView(btnRegen);
        root.addView(actionRow);

        Button btnWallpaperMode = new Button(activity);
        btnWallpaperMode.setText(LockScreenWallpaperHelper.isEnabled(activity)
                ? "🖼️ Đang in thẳng lên hình nền khóa (Tùy chỉnh)"
                : "🖼️ In thẳng lên màn hình khóa (Không cần thông báo)");
        btnWallpaperMode.setAllCaps(false);
        btnWallpaperMode.setTextSize(12);
        LinearLayout.LayoutParams lpWall = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpWall.topMargin = dpToPx(activity, 8);
        btnWallpaperMode.setLayoutParams(lpWall);
        btnWallpaperMode.setOnClickListener(v ->
                activity.startActivity(new Intent(activity, LockScreenWallpaperActivity.class)));
        root.addView(btnWallpaperMode);

        // Lock screen toggle switch
        Switch swDailyLockScreen = new Switch(activity);
        swDailyLockScreen.setText("Hiện câu giao tiếp hằng ngày trên màn hình khóa");
        swDailyLockScreen.setChecked(isLockScreenEnabled(activity));
        swDailyLockScreen.setTextSize(13);
        LinearLayout.LayoutParams lpSw = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpSw.topMargin = dpToPx(activity, 14);
        swDailyLockScreen.setLayoutParams(lpSw);
        swDailyLockScreen.setOnCheckedChangeListener((btn, checked) -> {
            if (checked) {
                LockScreenVocabHelper.requestPermissionIfNeeded(activity);
            }
            setLockScreenEnabled(activity, checked);
            Toast.makeText(activity,
                    checked ? "Đã bật câu giao tiếp hằng ngày trên màn hình khóa!" : "Đã tắt câu giao tiếp trên màn hình khóa",
                    Toast.LENGTH_SHORT).show();
            if (onChanged != null) onChanged.run();
        });
        root.addView(swDailyLockScreen);

        TextView tvHint = new TextView(activity);
        tvHint.setText("Mỗi ngày hệ thống tự động tạo 1 câu giao tiếp mới và hiển thị chung với từ vựng gắn sao ⭐ ngay trên màn hình khóa để bạn mở máy là học luôn cả 2.");
        tvHint.setTextSize(12);
        tvHint.setTextColor(ThemeManager.fg(tvHint.getContext(), 0xFF6B7280));
        LinearLayout.LayoutParams lpHint = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpHint.topMargin = dpToPx(activity, 6);
        tvHint.setLayoutParams(lpHint);
        root.addView(tvHint);

        // History header + container
        TextView tvHistoryHeader = new TextView(activity);
        tvHistoryHeader.setText("🕒 Các câu gần đây");
        tvHistoryHeader.setTextSize(13);
        tvHistoryHeader.setTypeface(null, Typeface.BOLD);
        tvHistoryHeader.setTextColor(ThemeManager.fg(tvHistoryHeader.getContext(), 0xFF1F2937));
        LinearLayout.LayoutParams lpHistHeader = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpHistHeader.topMargin = dpToPx(activity, 14);
        lpHistHeader.bottomMargin = dpToPx(activity, 4);
        tvHistoryHeader.setLayoutParams(lpHistHeader);
        root.addView(tvHistoryHeader);

        LinearLayout historyContainer = new LinearLayout(activity);
        historyContainer.setOrientation(LinearLayout.VERTICAL);
        root.addView(historyContainer);

        // Pre-warm human voice for today's sentence
        NaturalVoicePlayer.prefetch(activity, initial.english);

        Runnable bindUi = () -> {
            DailySentence s = currentHolder[0];
            String sourceBadge = s.fromAi ? "✨ AI Gemini" : "📚 Kho giao tiếp";
            String sit = s.situation.isEmpty() ? "Giao tiếp hằng ngày" : s.situation;
            tvMeta.setText("📌 " + sit + "  •  " + sourceBadge);
            tvEnglish.setText("\"" + s.english + "\"");
            tvVietnamese.setText("↳ " + s.vietnamese);
            if (!s.tip.isEmpty()) {
                tvTip.setVisibility(View.VISIBLE);
                tvTip.setText("💡 " + s.tip);
            } else {
                tvTip.setVisibility(View.GONE);
            }

            historyContainer.removeAllViews();
            List<DailySentence> hist = getHistory(activity);
            int shown = 0;
            for (DailySentence h : hist) {
                if (h.english.equalsIgnoreCase(s.english)) continue;
                TextView row = new TextView(activity);
                String datePrefix = h.date.length() >= 10
                        ? h.date.substring(8, 10) + "/" + h.date.substring(5, 7) + " • "
                        : "";
                row.setText("• " + datePrefix + h.english + "\n   " + h.vietnamese);
                row.setTextSize(12);
                row.setTextColor(ThemeManager.fg(row.getContext(), 0xFF4B5563));
                row.setPadding(0, dpToPx(activity, 4), 0, dpToPx(activity, 4));
                historyContainer.addView(row);
                shown++;
                if (shown >= 5) break;
            }
            tvHistoryHeader.setVisibility(shown > 0 ? View.VISIBLE : View.GONE);
        };
        bindUi.run();

        btnSpeak.setOnClickListener(v -> NaturalVoicePlayer.speak(activity, currentHolder[0].english, "en"));

        btnRegen.setOnClickListener(v -> {
            btnRegen.setEnabled(false);
            btnRegen.setText("Đang tạo câu...");
            generateNewSentenceNow(activity, (sentence, byAi) -> {
                if (activity.isFinishing()) return;
                currentHolder[0] = sentence;
                bindUi.run();
                btnRegen.setEnabled(true);
                btnRegen.setText(GeminiConfig.hasApiKey(activity) ? "✨ Gen câu mới" : "🔄 Đổi câu khác");
                Toast.makeText(activity,
                        byAi ? "✨ Đã tạo câu giao tiếp mới & cập nhật màn hình khóa!"
                                : "🔄 Đã đổi sang câu giao tiếp mới trên màn hình khóa!",
                        Toast.LENGTH_SHORT).show();
                if (onChanged != null) onChanged.run();
            });
        });

        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("🗣️ Câu giao tiếp hôm nay (" + getTodayDisplayDate() + ")")
                .setView(scroll)
                .setPositiveButton("Ghim lên màn hình khóa", (d, w) -> {
                    LockScreenVocabHelper.requestPermissionIfNeeded(activity);
                    setLockScreenEnabled(activity, true);
                    LockScreenVocabHelper.refreshLockScreenCard(activity);
                    Toast.makeText(activity, "Đã ghim lên màn hình khóa!", Toast.LENGTH_SHORT).show();
                    if (onChanged != null) onChanged.run();
                })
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
                })
                .setNegativeButton("Đóng", null)
                .create();

        dialog.setOnDismissListener(d -> NaturalVoicePlayer.stop());

        dialog.show();
    }

    private static int dpToPx(Context context, int dp) {
        return (int) (dp * context.getResources().getDisplayMetrics().density);
    }
}
