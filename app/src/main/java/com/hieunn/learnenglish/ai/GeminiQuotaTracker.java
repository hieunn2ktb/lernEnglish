package com.hieunn.learnenglish.ai;


import com.hieunn.learnenglish.ThemeManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Tracks Gemini API usage in real time (per-minute RPM, per-day RPD, HTTP 429 details, latency)
 * separately for Text/Chat and TTS Human Voice, and provides an interactive in-app diagnostic
 * dialog to probe live quota availability and open Google AI Studio Usage dashboard.
 */
public class GeminiQuotaTracker {

    public static final String TYPE_CHAT = "CHAT";
    public static final String TYPE_TTS = "TTS";

    private static final String PREF_NAME = "gemini_quota_tracker_prefs";
    private static final String KEY_DATE = "quota_date";
    private static final String KEY_CHAT_DAY = "chat_count_day";
    private static final String KEY_TTS_DAY = "tts_count_day";
    private static final String KEY_CHAT_429_DAY = "chat_429_day";
    private static final String KEY_TTS_429_DAY = "tts_429_day";
    private static final String KEY_LAST_CHAT_STATUS = "last_chat_status";
    private static final String KEY_LAST_TTS_STATUS = "last_tts_status";
    private static final String KEY_LOGS_JSON = "recent_call_logs_json";

    private static final int MAX_LOGS = 25;
    private static final long ONE_MINUTE_MS = 60_000L;

    // Rolling 60-second in-memory timestamps for exact live RPM
    private static final List<Long> CHAT_RECENT_TIMESTAMPS = new ArrayList<>();
    private static final List<Long> TTS_RECENT_TIMESTAMPS = new ArrayList<>();

    private static final ExecutorService PROBE_EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    public static class CallLog {
        public final long timeMs;
        public final String type;
        public final String model;
        public final int statusCode;
        public final long latencyMs;
        public final String detail;

        public CallLog(long timeMs, String type, String model, int statusCode, long latencyMs, String detail) {
            this.timeMs = timeMs;
            this.type = type;
            this.model = model == null ? "" : model;
            this.statusCode = statusCode;
            this.latencyMs = latencyMs;
            this.detail = detail == null ? "" : detail;
        }

        public JSONObject toJson() {
            JSONObject o = new JSONObject();
            try {
                o.put("t", timeMs);
                o.put("type", type);
                o.put("model", model);
                o.put("code", statusCode);
                o.put("ms", latencyMs);
                o.put("detail", detail);
            } catch (Exception ignored) {
            }
            return o;
        }

        public static CallLog fromJson(JSONObject o) {
            if (o == null) return null;
            return new CallLog(
                    o.optLong("t", 0),
                    o.optString("type", TYPE_CHAT),
                    o.optString("model", ""),
                    o.optInt("code", 0),
                    o.optLong("ms", 0),
                    o.optString("detail", "")
            );
        }
    }

    public static class ProbeResult {
        public final boolean chatOk;
        public final int chatCode;
        public final long chatMs;
        public final String chatSummary;

        public final boolean ttsOk;
        public final int ttsCode;
        public final long ttsMs;
        public final String ttsSummary;

        public ProbeResult(boolean chatOk, int chatCode, long chatMs, String chatSummary,
                           boolean ttsOk, int ttsCode, long ttsMs, String ttsSummary) {
            this.chatOk = chatOk;
            this.chatCode = chatCode;
            this.chatMs = chatMs;
            this.chatSummary = chatSummary;
            this.ttsOk = ttsOk;
            this.ttsCode = ttsCode;
            this.ttsMs = ttsMs;
            this.ttsSummary = ttsSummary;
        }
    }

    public interface ProbeCallback {
        void onDone(ProbeResult result);
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    private static String todayKey() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    private static synchronized void ensureToday(SharedPreferences p) {
        String today = todayKey();
        if (!today.equals(p.getString(KEY_DATE, ""))) {
            p.edit()
                    .putString(KEY_DATE, today)
                    .putInt(KEY_CHAT_DAY, 0)
                    .putInt(KEY_TTS_DAY, 0)
                    .putInt(KEY_CHAT_429_DAY, 0)
                    .putInt(KEY_TTS_429_DAY, 0)
                    .putString(KEY_LAST_CHAT_STATUS, "Chưa gọi hôm nay")
                    .putString(KEY_LAST_TTS_STATUS, "Chưa gọi hôm nay")
                    .apply();
        }
    }

    /**
     * Records a completed Gemini API call (Chat or TTS) for live RPM/RPD tracking and diagnostics.
     */
    public static synchronized void recordCall(
            Context context,
            String type,
            String model,
            int statusCode,
            long latencyMs,
            String rawErrorBody
    ) {
        if (context == null) return;
        long now = System.currentTimeMillis();

        List<Long> bucket = TYPE_TTS.equals(type) ? TTS_RECENT_TIMESTAMPS : CHAT_RECENT_TIMESTAMPS;
        bucket.add(now);
        pruneOld(bucket, now);

        SharedPreferences p = prefs(context);
        ensureToday(p);

        String summary = formatStatusSummary(statusCode, latencyMs, rawErrorBody);
        boolean isTts = TYPE_TTS.equals(type);
        SharedPreferences.Editor ed = p.edit();

        if (isTts) {
            ed.putInt(KEY_TTS_DAY, p.getInt(KEY_TTS_DAY, 0) + 1);
            if (statusCode == 429) {
                ed.putInt(KEY_TTS_429_DAY, p.getInt(KEY_TTS_429_DAY, 0) + 1);
            }
            ed.putString(KEY_LAST_TTS_STATUS, summary);
        } else {
            ed.putInt(KEY_CHAT_DAY, p.getInt(KEY_CHAT_DAY, 0) + 1);
            if (statusCode == 429) {
                ed.putInt(KEY_CHAT_429_DAY, p.getInt(KEY_CHAT_429_DAY, 0) + 1);
            }
            ed.putString(KEY_LAST_CHAT_STATUS, summary);
        }

        // Prepend to recent call logs
        List<CallLog> logs = getRecentLogs(context);
        logs.add(0, new CallLog(now, type, model, statusCode, latencyMs, summary));
        while (logs.size() > MAX_LOGS) {
            logs.remove(logs.size() - 1);
        }
        JSONArray arr = new JSONArray();
        for (CallLog log : logs) {
            arr.put(log.toJson());
        }
        ed.putString(KEY_LOGS_JSON, arr.toString());
        ed.apply();
    }

    private static void pruneOld(List<Long> list, long now) {
        long cutoff = now - ONE_MINUTE_MS;
        while (!list.isEmpty() && list.get(0) < cutoff) {
            list.remove(0);
        }
    }

    public static synchronized int getRecentRpm(String type) {
        long now = System.currentTimeMillis();
        List<Long> bucket = TYPE_TTS.equals(type) ? TTS_RECENT_TIMESTAMPS : CHAT_RECENT_TIMESTAMPS;
        pruneOld(bucket, now);
        return bucket.size();
    }

    public static synchronized int getTodayCount(Context context, String type) {
        SharedPreferences p = prefs(context);
        ensureToday(p);
        return p.getInt(TYPE_TTS.equals(type) ? KEY_TTS_DAY : KEY_CHAT_DAY, 0);
    }

    public static synchronized int getToday429Count(Context context, String type) {
        SharedPreferences p = prefs(context);
        ensureToday(p);
        return p.getInt(TYPE_TTS.equals(type) ? KEY_TTS_429_DAY : KEY_CHAT_429_DAY, 0);
    }

    public static synchronized String getLastStatus(Context context, String type) {
        SharedPreferences p = prefs(context);
        ensureToday(p);
        return p.getString(TYPE_TTS.equals(type) ? KEY_LAST_TTS_STATUS : KEY_LAST_CHAT_STATUS, "Chưa gọi");
    }

    public static synchronized List<CallLog> getRecentLogs(Context context) {
        List<CallLog> list = new ArrayList<>();
        String raw = prefs(context).getString(KEY_LOGS_JSON, "[]");
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                CallLog log = CallLog.fromJson(arr.optJSONObject(i));
                if (log != null) list.add(log);
            }
        } catch (Exception ignored) {
        }
        return list;
    }

    public static synchronized void clearStats(Context context) {
        CHAT_RECENT_TIMESTAMPS.clear();
        TTS_RECENT_TIMESTAMPS.clear();
        prefs(context).edit()
                .putString(KEY_DATE, todayKey())
                .putInt(KEY_CHAT_DAY, 0)
                .putInt(KEY_TTS_DAY, 0)
                .putInt(KEY_CHAT_429_DAY, 0)
                .putInt(KEY_TTS_429_DAY, 0)
                .putString(KEY_LAST_CHAT_STATUS, "Đã đặt lại")
                .putString(KEY_LAST_TTS_STATUS, "Đã đặt lại")
                .putString(KEY_LOGS_JSON, "[]")
                .apply();
    }

    public static String getCompactSummary(Context context) {
        int chatDay = getTodayCount(context, TYPE_CHAT);
        int ttsDay = getTodayCount(context, TYPE_TTS);
        int err429 = getToday429Count(context, TYPE_CHAT) + getToday429Count(context, TYPE_TTS);
        return "Hôm nay: " + chatDay + " lượt Chat • " + ttsDay + " lượt Giọng AI"
                + (err429 > 0 ? " • ⚠️ " + err429 + " lần chạm giới hạn (429)" : " • 0 lỗi 429");
    }

    /**
     * Parses Google's exact HTTP status & 429 JSON error details to explain whether
     * a rate limit is per-minute (RPM) or per-day (RPD) and how long to wait.
     */
    public static String formatStatusSummary(int statusCode, long latencyMs, String rawBody) {
        if (statusCode >= 200 && statusCode < 300) {
            return "✓ Sẵn sàng (200 OK • " + latencyMs + "ms)";
        }
        if (statusCode == 0) {
            return "✗ Lỗi mạng / không kết nối được";
        }
        if (statusCode == 401 || statusCode == 403) {
            return "✗ API Key không hợp lệ hoặc bị chặn (" + statusCode + ")";
        }
        if (statusCode == 404) {
            return "✗ Model không tồn tại (404)";
        }
        if (statusCode == 429) {
            return parse429Detail(rawBody);
        }
        return "✗ Lỗi HTTP " + statusCode;
    }

    private static String parse429Detail(String rawBody) {
        String lower = rawBody == null ? "" : rawBody.toLowerCase(Locale.US);
        String scope = "";
        if (lower.contains("perday") || lower.contains("per_day") || lower.contains("daily") || lower.contains("requestsperday")) {
            scope = "Hết hạn mức NGÀY (RPD)";
        } else if (lower.contains("perminute") || lower.contains("per_minute") || lower.contains("rpm") || lower.contains("requestsperminute")) {
            scope = "Chạm giới hạn PHÚT (RPM)";
        } else {
            scope = "Chạm giới hạn lượt gọi (429)";
        }

        String retryHint = "";
        if (rawBody != null) {
            Matcher m = Pattern.compile("retry(?:Delay| in)\\D*(\\d+(?:\\.\\d+)?)\\s*s", Pattern.CASE_INSENSITIVE).matcher(rawBody);
            if (m.find()) {
                retryHint = " • Chờ ~" + m.group(1) + "s";
            }
        }
        return "⚠️ " + scope + retryHint;
    }

    /**
     * Actively probes BOTH Gemini Chat and Gemini TTS (1 lightweight call each)
     * to check live availability, latency, and exact 429 quota reason from Google.
     */
    public static void probeLiveQuota(Context context, ProbeCallback callback) {
        Context appCtx = context.getApplicationContext();
        String apiKey = GeminiConfig.getApiKey(appCtx);
        String chatModel = GeminiConfig.getModel(appCtx);
        String voiceName = GeminiConfig.getTtsVoice(appCtx);

        if (apiKey.isEmpty()) {
            ProbeResult empty = new ProbeResult(
                    false, 0, 0, "Chưa nhập Gemini API Key",
                    false, 0, 0, "Chưa nhập Gemini API Key"
            );
            MAIN_HANDLER.post(() -> callback.onDone(empty));
            return;
        }

        PROBE_EXECUTOR.execute(() -> {
            // 1. Probe Gemini Text / Chat
            long t1 = System.currentTimeMillis();
            int chatCode = 0;
            String chatBody = "";
            try {
                JSONObject root = new JSONObject();
                JSONArray contents = new JSONArray();
                JSONObject msg = new JSONObject();
                msg.put("role", "user");
                msg.put("parts", new JSONArray().put(new JSONObject().put("text", "OK")));
                contents.put(msg);
                root.put("contents", contents);
                root.put("generationConfig", new JSONObject().put("maxOutputTokens", 4).put("temperature", 0.0));

                HttpRes res = postJson("https://generativelanguage.googleapis.com/v1beta/models/"
                        + chatModel + ":generateContent", apiKey, root.toString());
                chatCode = res.code;
                chatBody = res.body;
            } catch (Exception e) {
                chatBody = e.getMessage() != null ? e.getMessage() : "Lỗi kết nối";
            }
            long chatMs = System.currentTimeMillis() - t1;
            recordCall(appCtx, TYPE_CHAT, chatModel, chatCode, chatMs, chatBody);
            String chatSummary = formatStatusSummary(chatCode, chatMs, chatBody);

            // 2. Probe Gemini TTS (Human Voice)
            long t2 = System.currentTimeMillis();
            int ttsCode = 0;
            String ttsBody = "";
            String ttsModel = GeminiTtsHelper.getResolvedTtsModel(appCtx);
            try {
                JSONObject root = new JSONObject();
                JSONArray contents = new JSONArray();
                JSONObject msg = new JSONObject();
                msg.put("role", "user");
                msg.put("parts", new JSONArray().put(new JSONObject().put("text", "Say: Hi")));
                contents.put(msg);
                root.put("contents", contents);

                JSONObject genCfg = new JSONObject();
                genCfg.put("responseModalities", new JSONArray().put("AUDIO"));
                JSONObject speechCfg = new JSONObject();
                JSONObject voiceCfg = new JSONObject();
                voiceCfg.put("prebuiltVoiceConfig", new JSONObject().put("voiceName", voiceName));
                speechCfg.put("voiceConfig", voiceCfg);
                genCfg.put("speechConfig", speechCfg);
                root.put("generationConfig", genCfg);

                HttpRes res = postJson("https://generativelanguage.googleapis.com/v1beta/models/"
                        + ttsModel + ":generateContent", apiKey, root.toString());
                ttsCode = res.code;
                ttsBody = res.body;
            } catch (Exception e) {
                ttsBody = e.getMessage() != null ? e.getMessage() : "Lỗi kết nối";
            }
            long ttsMs = System.currentTimeMillis() - t2;
            recordCall(appCtx, TYPE_TTS, ttsModel, ttsCode, ttsMs, ttsBody);
            String ttsSummary = formatStatusSummary(ttsCode, ttsMs, ttsBody);

            ProbeResult result = new ProbeResult(
                    chatCode >= 200 && chatCode < 300, chatCode, chatMs, chatSummary,
                    ttsCode >= 200 && ttsCode < 300, ttsCode, ttsMs, ttsSummary
            );
            MAIN_HANDLER.post(() -> callback.onDone(result));
        });
    }

    private static class HttpRes {
        final int code;
        final String body;
        HttpRes(int code, String body) {
            this.code = code;
            this.body = body;
        }
    }

    private static HttpRes postJson(String urlStr, String apiKey, String jsonBody) throws Exception {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(12000);
            conn.setReadTimeout(35000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            conn.setRequestProperty("x-goog-api-key", apiKey);

            try (OutputStream os = conn.getOutputStream()) {
                os.write(jsonBody.getBytes(StandardCharsets.UTF_8));
            }
            int code = conn.getResponseCode();
            InputStream is = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
            StringBuilder sb = new StringBuilder();
            if (is != null) {
                try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = br.readLine()) != null) {
                        sb.append(line);
                    }
                }
            }
            return new HttpRes(code, sb.toString());
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    /**
     * Opens the interactive Gemini Quota & Rate-Limit Monitor dialog.
     */
    public static void showQuotaDialog(Context context) {
        int pad = dpToPx(context, 18);

        ScrollView scroll = new ScrollView(context);
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, dpToPx(context, 10), pad, dpToPx(context, 8));
        scroll.addView(root);

        TextView tvExplain = new TextView(context);
        tvExplain.setText("Theo dõi số lượt gọi Gemini trong 60 giây qua (RPM), trong ngày (RPD) và kiểm tra trực tiếp xem giọng AI hay Chat có đang bị giới hạn 429 hay không.");
        tvExplain.setTextSize(12);
        tvExplain.setTextColor(ThemeManager.fg(tvExplain.getContext(), 0xFF4B5563));
        root.addView(tvExplain);

        // TTS Card
        LinearLayout ttsCard = buildMetricCard(context);
        root.addView(ttsCard);
        TextView tvTtsTitle = addBoldLine(context, ttsCard, "🔊 Giọng đọc người thật (" + GeminiTtsHelper.getResolvedTtsModel(context) + ")", 0xFF1D4ED8);
        TextView tvTtsStats = addBodyLine(context, ttsCard);
        TextView tvTtsStatus = addBodyLine(context, ttsCard);

        // Chat Card
        LinearLayout chatCard = buildMetricCard(context);
        root.addView(chatCard);
        TextView tvChatTitle = addBoldLine(context, chatCard, "💬 Gemini Chat / AI Học tập (" + GeminiConfig.getModel(context) + ")", 0xFF059669);
        TextView tvChatStats = addBodyLine(context, chatCard);
        TextView tvChatStatus = addBodyLine(context, chatCard);

        // Reference note
        TextView tvRef = new TextView(context);
        tvRef.setText("ℹ️ Gói miễn phí Google AI Studio thường giới hạn: Giọng AI TTS khoảng 3–10 lượt/phút (và giới hạn theo ngày), Gemini Flash Chat khoảng 10–15 lượt/phút. Các từ đã gen giọng được lưu vĩnh viễn trên máy nên phát lại sẽ tốn 0 lượt!");
        tvRef.setTextSize(11);
        tvRef.setTextColor(ThemeManager.fg(tvRef.getContext(), 0xFF6B7280));
        LinearLayout.LayoutParams lpRef = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpRef.topMargin = dpToPx(context, 10);
        tvRef.setLayoutParams(lpRef);
        root.addView(tvRef);

        // Action Buttons Row
        LinearLayout btnRow = new LinearLayout(context);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lpRow = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpRow.topMargin = dpToPx(context, 12);
        btnRow.setLayoutParams(lpRow);

        Button btnProbe = new Button(context);
        btnProbe.setText("🔍 Kiểm tra ngay");
        btnProbe.setAllCaps(false);
        btnProbe.setTextSize(12);
        LinearLayout.LayoutParams lpB1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lpB1.rightMargin = dpToPx(context, 6);
        btnProbe.setLayoutParams(lpB1);

        Button btnOpenStudio = new Button(context);
        btnOpenStudio.setText("🌐 Mở AI Studio");
        btnOpenStudio.setAllCaps(false);
        btnOpenStudio.setTextSize(12);
        LinearLayout.LayoutParams lpB2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        btnOpenStudio.setLayoutParams(lpB2);

        btnRow.addView(btnProbe);
        btnRow.addView(btnOpenStudio);
        root.addView(btnRow);

        // Recent call log section
        TextView tvLogHeader = new TextView(context);
        tvLogHeader.setText("🕒 Lịch sử gọi API gần đây");
        tvLogHeader.setTextSize(13);
        tvLogHeader.setTypeface(null, Typeface.BOLD);
        tvLogHeader.setTextColor(ThemeManager.fg(tvLogHeader.getContext(), 0xFF1F2937));
        LinearLayout.LayoutParams lpLh = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpLh.topMargin = dpToPx(context, 14);
        lpLh.bottomMargin = dpToPx(context, 4);
        tvLogHeader.setLayoutParams(lpLh);
        root.addView(tvLogHeader);

        TextView tvLogs = new TextView(context);
        tvLogs.setTextSize(11);
        tvLogs.setTextColor(ThemeManager.fg(tvLogs.getContext(), 0xFF374151));
        root.addView(tvLogs);

        Runnable refreshUi = () -> {
            int ttsRpm = getRecentRpm(TYPE_TTS);
            int ttsDay = getTodayCount(context, TYPE_TTS);
            int tts429 = getToday429Count(context, TYPE_TTS);
            long coolSec = GeminiTtsHelper.getRateLimitRemainingSeconds();

            tvTtsStats.setText("• 60 giây qua: " + ttsRpm + " lượt/phút  |  Hôm nay: " + ttsDay + " lượt"
                    + (tts429 > 0 ? "  |  Lỗi 429: " + tts429 : ""));
            String ttsSt = getLastStatus(context, TYPE_TTS);
            if (coolSec > 0) {
                ttsSt += " (Đang nghỉ " + coolSec + "s)";
            }
            tvTtsStatus.setText("Trạng thái: " + ttsSt);
            tvTtsStatus.setTextColor(ttsSt.startsWith("✓") ? 0xFF059669 : (ttsSt.startsWith("⚠️") || ttsSt.startsWith("✗") ? 0xFFDC2626 : 0xFF4B5563));

            int chatRpm = getRecentRpm(TYPE_CHAT);
            int chatDay = getTodayCount(context, TYPE_CHAT);
            int chat429 = getToday429Count(context, TYPE_CHAT);
            tvChatStats.setText("• 60 giây qua: " + chatRpm + " lượt/phút  |  Hôm nay: " + chatDay + " lượt"
                    + (chat429 > 0 ? "  |  Lỗi 429: " + chat429 : ""));
            String chatSt = getLastStatus(context, TYPE_CHAT);
            tvChatStatus.setText("Trạng thái: " + chatSt);
            tvChatStatus.setTextColor(chatSt.startsWith("✓") ? 0xFF059669 : (chatSt.startsWith("⚠️") || chatSt.startsWith("✗") ? 0xFFDC2626 : 0xFF4B5563));

            List<CallLog> logs = getRecentLogs(context);
            if (logs.isEmpty()) {
                tvLogs.setText("Chưa có lượt gọi API nào được ghi nhận.");
            } else {
                SimpleDateFormat fmt = new SimpleDateFormat("HH:mm:ss", Locale.getDefault());
                StringBuilder sb = new StringBuilder();
                int limit = Math.min(logs.size(), 12);
                for (int i = 0; i < limit; i++) {
                    CallLog l = logs.get(i);
                    String icon = (l.statusCode >= 200 && l.statusCode < 300) ? "🟢"
                            : (l.statusCode == 429 ? "🟠" : "🔴");
                    sb.append(icon).append(" ")
                            .append(fmt.format(new Date(l.timeMs)))
                            .append(" [").append(TYPE_TTS.equals(l.type) ? "TTS" : "Chat").append("] ")
                            .append(l.detail);
                    if (i < limit - 1) sb.append("\n");
                }
                tvLogs.setText(sb.toString());
            }
        };
        refreshUi.run();

        btnProbe.setOnClickListener(v -> {
            btnProbe.setEnabled(false);
            btnProbe.setText("Đang kiểm tra...");
            tvTtsStatus.setText("Trạng thái: Đang kiểm tra giọng AI trực tiếp...");
            tvTtsStatus.setTextColor(ThemeManager.fg(tvTtsStatus.getContext(), 0xFF2563EB));
            tvChatStatus.setText("Trạng thái: Đang kiểm tra Gemini Chat...");
            tvChatStatus.setTextColor(ThemeManager.fg(tvChatStatus.getContext(), 0xFF2563EB));

            probeLiveQuota(context, result -> {
                btnProbe.setEnabled(true);
                btnProbe.setText("🔍 Kiểm tra ngay");
                refreshUi.run();
                if (result.chatOk && result.ttsOk) {
                    Toast.makeText(context, "✓ Cả Gemini Chat & Giọng AI đều đang sẵn sàng!", Toast.LENGTH_SHORT).show();
                } else if (!result.ttsOk && result.ttsCode == 429) {
                    Toast.makeText(context, "⚠️ Giọng AI đang chạm giới hạn (429): " + result.ttsSummary, Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(context, "Đã hoàn tất kiểm tra — xem chi tiết trạng thái bên trên.", Toast.LENGTH_SHORT).show();
                }
            });
        });

        btnOpenStudio.setOnClickListener(v -> {
            try {
                context.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/usage")));
            } catch (Exception e) {
                Toast.makeText(context, "Mở trình duyệt truy cập: https://aistudio.google.com/usage", Toast.LENGTH_LONG).show();
            }
        });

        // Suppress unused warning on titles
        tvTtsTitle.setTag("tts");
        tvChatTitle.setTag("chat");

        new AlertDialog.Builder(context)
                .setTitle("📊 Kiểm tra giới hạn Gemini (RPM / Ngày)")
                .setView(scroll)
                .setPositiveButton("Đóng", null)
                .setNeutralButton("Đặt lại bộ đếm", (d, w) -> {
                    clearStats(context);
                    Toast.makeText(context, "Đã đặt lại bộ đếm hôm nay", Toast.LENGTH_SHORT).show();
                })
                .show();
    }

    private static LinearLayout buildMetricCard(Context context) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundColor(ThemeManager.bg(card.getContext(), 0xFFF3F4F6));
        int p = dpToPx(context, 12);
        card.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dpToPx(context, 10);
        card.setLayoutParams(lp);
        return card;
    }

    private static TextView addBoldLine(Context context, LinearLayout parent, String text, int color) {
        TextView tv = new TextView(context);
        tv.setText(text);
        tv.setTextSize(13);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setTextColor(color);
        parent.addView(tv);
        return tv;
    }

    private static TextView addBodyLine(Context context, LinearLayout parent) {
        TextView tv = new TextView(context);
        tv.setTextSize(12);
        tv.setTextColor(ThemeManager.fg(tv.getContext(), 0xFF374151));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dpToPx(context, 3);
        tv.setLayoutParams(lp);
        parent.addView(tv);
        return tv;
    }

    private static int dpToPx(Context context, int dp) {
        return (int) (dp * context.getResources().getDisplayMetrics().density);
    }
}
