package com.hieunn.learnenglish.ai;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Generates human-like conversational audio using Gemini 2.5 Flash TTS
 * (single-speaker and multi-speaker with natural pauses, breathing, word stress, and intonation),
 * wraps raw 24kHz PCM into WAV, and caches locally in app cacheDir for instant offline replay.
 */
public class GeminiTtsHelper {

    private static final String BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models/";
    private static final String[] TTS_MODELS = {
            "gemini-2.5-flash-preview-tts",
            "gemini-2.5-flash-tts"
    };

    private static final ExecutorService EXECUTOR = Executors.newFixedThreadPool(2);
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    private static final long RATE_LIMIT_COOLDOWN_MS = 45_000L;
    private static volatile long rateLimitedUntilMs = 0L;

    public static class DialogueTurn {
        public final String speaker;
        public final String text;

        public DialogueTurn(String speaker, String text) {
            this.speaker = speaker == null ? "" : speaker.trim();
            this.text = text == null ? "" : text.trim();
        }
    }

    public interface AudioCallback {
        void onReady(File wavFile);
        void onFallbackNeeded(String reason);
    }

    public static boolean isInRateLimitCooldown() {
        return System.currentTimeMillis() < rateLimitedUntilMs;
    }

    public static long getRateLimitRemainingSeconds() {
        long diff = rateLimitedUntilMs - System.currentTimeMillis();
        return diff > 0 ? (diff + 999L) / 1000L : 0L;
    }

    private static String resolveVoiceName(Context context, String lang) {
        if ("ja".equals(lang)) {
            return "Aoede";
        }
        return GeminiConfig.getTtsVoice(context);
    }

    private static String buildSingleCacheKey(Context context, String text, String lang, boolean slowStyle) {
        String voiceName = resolveVoiceName(context, lang);
        return "v2_single_" + lang + "_" + (slowStyle ? "slow_" : "norm_") + voiceName + "_" + text.trim();
    }

    /**
     * Synchronous check for an already-cached human WAV audio file (0ms instant replay, even offline).
     */
    public static File getCachedSingle(Context context, String text, String lang, boolean slowStyle) {
        if (context == null || text == null || text.trim().isEmpty()) return null;
        File cached = getCacheFile(context, buildSingleCacheKey(context, text, lang, slowStyle));
        if (cached != null && cached.exists() && cached.length() > 100) {
            return cached;
        }
        return null;
    }

    /**
     * Silently pre-fetches and caches natural human audio in the background so playback is instant.
     */
    public static void prefetchSingle(Context context, String text, String lang) {
        if (context == null || text == null || text.trim().isEmpty()) return;
        if (!GeminiConfig.hasApiKey(context) || isInRateLimitCooldown()) return;
        if (getCachedSingle(context, text, lang, false) != null) return;
        synthesizeSingle(context.getApplicationContext(), text, lang, false, new AudioCallback() {
            @Override
            public void onReady(File wavFile) {
            }

            @Override
            public void onFallbackNeeded(String reason) {
            }
        });
    }

    /**
     * Synthesizes a word or sentence with human-like warmth, natural word/sentence stress,
     * and expressive native intonation.
     */
    public static void synthesizeSingle(
            Context context,
            String text,
            String lang,
            boolean slowStyle,
            AudioCallback callback
    ) {
        if (context == null || text == null || text.trim().isEmpty()) {
            if (callback != null) MAIN_HANDLER.post(() -> callback.onFallbackNeeded("Nội dung trống"));
            return;
        }

        final String trimmed = text.trim();
        final File alreadyCached = getCachedSingle(context, trimmed, lang, slowStyle);
        if (alreadyCached != null) {
            if (callback != null) MAIN_HANDLER.post(() -> callback.onReady(alreadyCached));
            return;
        }

        String apiKey = GeminiConfig.getApiKey(context);
        if (apiKey.isEmpty()) {
            if (callback != null) MAIN_HANDLER.post(() -> callback.onFallbackNeeded("Chưa có API Key"));
            return;
        }

        if (isInRateLimitCooldown()) {
            if (callback != null) MAIN_HANDLER.post(() -> callback.onFallbackNeeded("Đang chờ giới hạn lượt gọi"));
            return;
        }

        String voiceName = resolveVoiceName(context, lang);
        boolean isShortWord = trimmed.split("\\s+").length <= 3 && !trimmed.contains(".") && !trimmed.contains("?") && !trimmed.contains("!");

        String direction;
        if ("ja".equals(lang)) {
            direction = slowStyle
                    ? "Speak this Japanese naturally and gently at a clear learner pace with authentic pitch accent (say only the Japanese text):\n"
                    : "Speak this Japanese like a warm, expressive native speaker in real everyday conversation with authentic pitch accent and natural rhythm (say only the Japanese text):\n";
        } else if (isShortWord) {
            direction = slowStyle
                    ? "Pronounce this English word slowly and warmly like a native American English coach, with crisp syllable stress and clear ending sounds (say ONLY the word/phrase itself):\n"
                    : "Pronounce this English word naturally and warmly like a native American English speaker, with authentic word stress and clear ending sounds (say ONLY the word/phrase itself):\n";
        } else {
            direction = slowStyle
                    ? "Speak this English sentence gently and clearly like a warm native English tutor, using natural sentence stress, expressive intonation, and subtle breathing pauses (say ONLY the sentence itself):\n"
                    : "Speak this English sentence like a warm, expressive native American English speaker in real-life conversation — use natural sentence stress, rising or falling intonation, connected speech, and authentic rhythm (say ONLY the sentence itself):\n";
        }

        String prompt = direction + trimmed;
        String cacheKey = buildSingleCacheKey(context, trimmed, lang, slowStyle);

        EXECUTOR.execute(() -> {
            File cached = getCacheFile(context, cacheKey);
            if (cached != null && cached.exists() && cached.length() > 100) {
                if (callback != null) MAIN_HANDLER.post(() -> callback.onReady(cached));
                return;
            }
            try {
                JSONObject speechConfig = new JSONObject();
                JSONObject voiceConfig = new JSONObject();
                JSONObject prebuilt = new JSONObject();
                prebuilt.put("voiceName", voiceName);
                voiceConfig.put("prebuiltVoiceConfig", prebuilt);
                speechConfig.put("voiceConfig", voiceConfig);

                requestAndSaveAudio(context, apiKey, prompt, speechConfig, cached, callback);
            } catch (Exception e) {
                if (callback != null) MAIN_HANDLER.post(() -> callback.onFallbackNeeded(e.getMessage()));
            }
        });
    }

    /**
     * Synthesizes a multi-speaker dialogue with 2 distinct natural human voices
     * (Kore + Charon) and authentic conversational pacing & turn-taking pauses.
     */
    public static void synthesizeDialogue(
            Context context,
            List<DialogueTurn> turns,
            String lang,
            AudioCallback callback
    ) {
        String apiKey = GeminiConfig.getApiKey(context);
        if (apiKey.isEmpty() || turns == null || turns.isEmpty()) {
            if (callback != null) MAIN_HANDLER.post(() -> callback.onFallbackNeeded("Chưa có API Key"));
            return;
        }

        // Normalize to 2 consistent speaker labels ("Speaker1" and "Speaker2")
        StringBuilder script = new StringBuilder();
        String firstSpeakerRaw = null;
        boolean hasTwoSpeakers = false;

        for (int i = 0; i < turns.size(); i++) {
            DialogueTurn t = turns.get(i);
            if (t.text.isEmpty()) continue;
            String label;
            if (!t.speaker.isEmpty()) {
                if (firstSpeakerRaw == null) {
                    firstSpeakerRaw = t.speaker;
                    label = "Speaker1";
                } else if (t.speaker.equalsIgnoreCase(firstSpeakerRaw)) {
                    label = "Speaker1";
                } else {
                    label = "Speaker2";
                    hasTwoSpeakers = true;
                }
            } else {
                label = (i % 2 == 0) ? "Speaker1" : "Speaker2";
                if (i % 2 == 1) hasTwoSpeakers = true;
            }
            script.append(label).append(": ").append(t.text).append("\n");
        }

        final String scriptStr = script.toString().trim();
        if (scriptStr.isEmpty()) {
            if (callback != null) MAIN_HANDLER.post(() -> callback.onFallbackNeeded("Nội dung trống"));
            return;
        }

        final boolean multiSpeaker = hasTwoSpeakers;
        String prompt = ("ja".equals(lang)
                ? "TTS the following natural Japanese conversation between two people with authentic rhythm, gentle emotion, and clear natural pauses between turns:\n"
                : "TTS the following natural English conversation between two people with authentic rhythm, warm intonation, expressive stress, and natural conversational pauses between turns:\n")
                + scriptStr;

        String cacheKey = "dialogue_" + lang + "_" + (multiSpeaker ? "multi_" : "single_") + scriptStr;

        EXECUTOR.execute(() -> {
            File cached = getCacheFile(context, cacheKey);
            if (cached != null && cached.exists() && cached.length() > 100) {
                if (callback != null) MAIN_HANDLER.post(() -> callback.onReady(cached));
                return;
            }
            if (isInRateLimitCooldown()) {
                if (callback != null) MAIN_HANDLER.post(() -> callback.onFallbackNeeded("Đang chờ giới hạn lượt gọi"));
                return;
            }
            try {
                JSONObject speechConfig = new JSONObject();
                if (multiSpeaker) {
                    JSONArray speakers = new JSONArray();

                    JSONObject s1 = new JSONObject();
                    s1.put("speaker", "Speaker1");
                    JSONObject vc1 = new JSONObject();
                    JSONObject pv1 = new JSONObject();
                    pv1.put("voiceName", resolveVoiceName(context, lang));
                    vc1.put("prebuiltVoiceConfig", pv1);
                    s1.put("voiceConfig", vc1);
                    speakers.put(s1);

                    JSONObject s2 = new JSONObject();
                    s2.put("speaker", "Speaker2");
                    JSONObject vc2 = new JSONObject();
                    JSONObject pv2 = new JSONObject();
                    pv2.put("voiceName", "Charon");
                    vc2.put("prebuiltVoiceConfig", pv2);
                    s2.put("voiceConfig", vc2);
                    speakers.put(s2);

                    JSONObject multiCfg = new JSONObject();
                    multiCfg.put("speakerVoiceConfigs", speakers);
                    speechConfig.put("multiSpeakerVoiceConfig", multiCfg);
                } else {
                    JSONObject vc = new JSONObject();
                    JSONObject pv = new JSONObject();
                    pv.put("voiceName", resolveVoiceName(context, lang));
                    vc.put("prebuiltVoiceConfig", pv);
                    speechConfig.put("voiceConfig", vc);
                }

                requestAndSaveAudio(context, apiKey, prompt, speechConfig, cached, callback);
            } catch (Exception e) {
                if (callback != null) MAIN_HANDLER.post(() -> callback.onFallbackNeeded(e.getMessage()));
            }
        });
    }

    private static void requestAndSaveAudio(
            Context context,
            String apiKey,
            String prompt,
            JSONObject speechConfig,
            File targetFile,
            AudioCallback callback
    ) {
        String lastError = "Không thể tạo giọng đọc AI";

        for (String model : TTS_MODELS) {
            HttpURLConnection conn = null;
            long startMs = System.currentTimeMillis();
            try {
                JSONObject root = new JSONObject();
                JSONArray contents = new JSONArray();
                JSONObject userMsg = new JSONObject();
                userMsg.put("role", "user");
                JSONArray parts = new JSONArray();
                JSONObject textPart = new JSONObject();
                textPart.put("text", prompt);
                parts.put(textPart);
                userMsg.put("parts", parts);
                contents.put(userMsg);
                root.put("contents", contents);

                JSONObject genCfg = new JSONObject();
                JSONArray modalities = new JSONArray();
                modalities.put("AUDIO");
                genCfg.put("responseModalities", modalities);
                genCfg.put("speechConfig", speechConfig);
                root.put("generationConfig", genCfg);

                URL url = new URL(BASE_URL + model + ":generateContent");
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("POST");
                conn.setConnectTimeout(12000);
                conn.setReadTimeout(35000);
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                conn.setRequestProperty("x-goog-api-key", apiKey);

                byte[] bodyBytes = root.toString().getBytes(StandardCharsets.UTF_8);
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(bodyBytes);
                }

                int code = conn.getResponseCode();
                InputStream is = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
                String respBody = readStream(is);
                if (context != null) {
                    GeminiQuotaTracker.recordCall(
                            context,
                            GeminiQuotaTracker.TYPE_TTS,
                            model,
                            code,
                            System.currentTimeMillis() - startMs,
                            code >= 200 && code < 300 ? "" : respBody
                    );
                }

                if (code >= 200 && code < 300) {
                    JSONObject json = new JSONObject(respBody);
                    JSONArray candidates = json.optJSONArray("candidates");
                    if (candidates != null && candidates.length() > 0) {
                        JSONObject content = candidates.getJSONObject(0).optJSONObject("content");
                        JSONArray outParts = content != null ? content.optJSONArray("parts") : null;
                        if (outParts != null) {
                            for (int i = 0; i < outParts.length(); i++) {
                                JSONObject inlineData = outParts.getJSONObject(i).optJSONObject("inlineData");
                                if (inlineData != null) {
                                    String base64 = inlineData.optString("data", "");
                                    String mime = inlineData.optString("mimeType", "audio/L16;rate=24000");
                                    if (!base64.isEmpty()) {
                                        byte[] rawAudio = Base64.decode(base64, Base64.DEFAULT);
                                        if (targetFile != null) {
                                            if (mime.toLowerCase().contains("wav")) {
                                                writeBytes(targetFile, rawAudio);
                                            } else {
                                                int sampleRate = parseSampleRate(mime, 24000);
                                                writePcmAsWav(targetFile, rawAudio, sampleRate, 1, 16);
                                            }
                                            if (callback != null) MAIN_HANDLER.post(() -> callback.onReady(targetFile));
                                            return;
                                        }
                                    }
                                }
                            }
                        }
                    }
                    lastError = "Phản hồi âm thanh trống";
                } else {
                    lastError = "HTTP " + code;
                    if (code == 429) {
                        rateLimitedUntilMs = System.currentTimeMillis() + RATE_LIMIT_COOLDOWN_MS;
                        break;
                    }
                    if (code == 401 || code == 403) {
                        break;
                    }
                }
            } catch (Exception e) {
                lastError = e.getMessage() != null ? e.getMessage() : "Lỗi kết nối";
            } finally {
                if (conn != null) conn.disconnect();
            }
        }

        final String finalErr = lastError;
        if (callback != null) MAIN_HANDLER.post(() -> callback.onFallbackNeeded(finalErr));
    }

    private static int parseSampleRate(String mimeType, int fallbackRate) {
        if (mimeType == null) return fallbackRate;
        Matcher m = Pattern.compile("rate=(\\d+)").matcher(mimeType);
        if (m.find()) {
            try {
                return Integer.parseInt(m.group(1));
            } catch (Exception ignored) {
            }
        }
        return fallbackRate;
    }

    private static File getCacheFile(Context context, String key) {
        try {
            File dir = new File(context.getApplicationContext().getCacheDir(), "gemini_tts");
            if (!dir.exists()) dir.mkdirs();
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(key.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (int i = 0; i < 12 && i < hash.length; i++) {
                hex.append(String.format("%02x", hash[i]));
            }
            return new File(dir, "tts_" + hex + ".wav");
        } catch (Exception e) {
            return new File(context.getApplicationContext().getCacheDir(), "tts_" + Math.abs(key.hashCode()) + ".wav");
        }
    }

    private static void writeBytes(File file, byte[] data) throws Exception {
        try (FileOutputStream fos = new FileOutputStream(file)) {
            fos.write(data);
        }
    }

    private static void writePcmAsWav(File file, byte[] pcmData, int sampleRate, int channels, int bitsPerSample) throws Exception {
        int byteRate = sampleRate * channels * bitsPerSample / 8;
        int blockAlign = channels * bitsPerSample / 8;
        int dataSize = pcmData.length;
        int chunkSize = 36 + dataSize;

        byte[] header = new byte[44];
        header[0] = 'R'; header[1] = 'I'; header[2] = 'F'; header[3] = 'F';
        writeIntLE(header, 4, chunkSize);
        header[8] = 'W'; header[9] = 'A'; header[10] = 'V'; header[11] = 'E';
        header[12] = 'f'; header[13] = 'm'; header[14] = 't'; header[15] = ' ';
        writeIntLE(header, 16, 16);
        writeShortLE(header, 20, (short) 1);
        writeShortLE(header, 22, (short) channels);
        writeIntLE(header, 24, sampleRate);
        writeIntLE(header, 28, byteRate);
        writeShortLE(header, 32, (short) blockAlign);
        writeShortLE(header, 34, (short) bitsPerSample);
        header[36] = 'd'; header[37] = 'a'; header[38] = 't'; header[39] = 'a';
        writeIntLE(header, 40, dataSize);

        try (FileOutputStream fos = new FileOutputStream(file)) {
            fos.write(header);
            fos.write(pcmData);
        }
    }

    private static void writeIntLE(byte[] buf, int offset, int value) {
        buf[offset] = (byte) (value & 0xff);
        buf[offset + 1] = (byte) ((value >> 8) & 0xff);
        buf[offset + 2] = (byte) ((value >> 16) & 0xff);
        buf[offset + 3] = (byte) ((value >> 24) & 0xff);
    }

    private static void writeShortLE(byte[] buf, int offset, short value) {
        buf[offset] = (byte) (value & 0xff);
        buf[offset + 1] = (byte) ((value >> 8) & 0xff);
    }

    private static String readStream(InputStream is) {
        if (is == null) return "";
        StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line);
            }
        } catch (Exception ignored) {
        }
        return sb.toString();
    }
}
