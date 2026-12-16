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
    private static final String LIST_MODELS_URL = "https://generativelanguage.googleapis.com/v1beta/models?pageSize=100";
    private static final String PREF_TTS_MODEL = "gemini_tts_resolved_model";
    public static final String DEFAULT_TTS_MODEL = "gemini-2.5-flash-preview-tts";

    private static final String[] FALLBACK_TTS_MODELS = {
            "gemini-2.5-flash-preview-tts",
            "gemini-2.5-pro-preview-tts"
    };

    private static final ExecutorService EXECUTOR = Executors.newCachedThreadPool();
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    private static final int CONNECT_TIMEOUT_MS = 10000;
    private static final int READ_TIMEOUT_MS = 32000;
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

    public static String getResolvedTtsModel(Context context) {
        if (context == null) return DEFAULT_TTS_MODEL;
        String saved = context.getApplicationContext()
                .getSharedPreferences("gemini_ai_prefs", Context.MODE_PRIVATE)
                .getString(PREF_TTS_MODEL, DEFAULT_TTS_MODEL);
        if (saved == null || saved.trim().isEmpty() || "gemini-2.5-flash-tts".equals(saved.trim())) {
            return DEFAULT_TTS_MODEL;
        }
        return saved.trim();
    }

    private static void saveResolvedTtsModel(Context context, String model) {
        if (context == null || model == null || model.trim().isEmpty()) return;
        context.getApplicationContext()
                .getSharedPreferences("gemini_ai_prefs", Context.MODE_PRIVATE)
                .edit()
                .putString(PREF_TTS_MODEL, model.trim())
                .apply();
    }

    private static String buildIpaCacheKey(Context context, String ipaSymbol, boolean slowStyle) {
        String voiceName = resolveVoiceName(context, "en");
        return "v3_ipa_phoneme_" + (slowStyle ? "slow_" : "norm_") + voiceName + "_" + ipaSymbol.trim();
    }

    /**
     * Synchronous check for an already-cached isolated IPA phoneme WAV file (0ms instant replay).
     */
    public static File getCachedIpaPhoneme(Context context, String ipaSymbol, boolean slowStyle) {
        if (context == null || ipaSymbol == null || ipaSymbol.trim().isEmpty()) return null;
        File persistent = getCacheFile(context, buildIpaCacheKey(context, ipaSymbol, slowStyle));
        if (persistent != null && persistent.exists() && persistent.length() > 100) {
            return persistent;
        }
        return null;
    }

    /**
     * Synthesizes an ISOLATED IPA phoneme demonstration (the pure sound itself, not the word)
     * like a real American English phonics coach, and caches permanently in filesDir/gemini_tts.
     */
    public static void synthesizeIpaPhoneme(
            Context context,
            String ipaSymbol,
            String anchorWord,
            boolean slowStyle,
            AudioCallback callback
    ) {
        if (context == null || ipaSymbol == null || ipaSymbol.trim().isEmpty()) {
            if (callback != null) MAIN_HANDLER.post(() -> callback.onFallbackNeeded("Âm IPA trống"));
            return;
        }

        final String sym = ipaSymbol.trim();
        final File alreadyCached = getCachedIpaPhoneme(context, sym, slowStyle);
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

        String voiceName = resolveVoiceName(context, "en");
        String demoWords = getIpaDemoWords(sym, anchorWord);
        // Use 100% real English words (never fake 2-letter spellings like "ih" that TTS spells as "I-H"!)
        String prompt = slowStyle
                ? "Pronounce very slowly and clearly with a short pause between each word: " + demoWords
                : "Pronounce slowly and clearly with a short pause between each word: " + demoWords;

        String cacheKey = buildIpaCacheKey(context, sym, slowStyle);
        Context appCtx = context.getApplicationContext();

        EXECUTOR.execute(() -> {
            File cached = getCacheFile(appCtx, cacheKey);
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

                requestAndSaveAudio(appCtx, apiKey, prompt, speechConfig, cached, callback);
            } catch (Exception e) {
                if (callback != null) MAIN_HANDLER.post(() -> callback.onFallbackNeeded(e.getMessage()));
            }
        });
    }

    /**
     * Returns 3-4 clean, real English words highlighting the target IPA sound.
     * Avoids fake non-word spellings like "ih" or "fff" which TTS engines spell out as letters ("I-H", "F-F-F").
     */
    public static String getIpaDemoWords(String sym, String anchorWord) {
        String w = (anchorWord != null && !anchorWord.trim().isEmpty()) ? anchorWord.trim() : "";
        switch (sym) {
            case "/iː/": return "see, tree, green";
            case "/ɪ/": return "it, sit, big, milk";
            case "/ʊ/": return "book, good, look";
            case "/uː/": return "too, blue, food";
            case "/e/": return "red, pen, bed";
            case "/ə/": return "about, banana, water";
            case "/ɜː/": return "her, bird, work";
            case "/ɔː/": return "or, door, ball";
            case "/æ/": return "at, cat, apple";
            case "/ʌ/": return "up, cup, sun";
            case "/ɑː/": return "are, car, star";
            case "/ɒ/": return "on, hot, dog";
            case "/ɪə/": return "ear, here, near";
            case "/eɪ/": return "day, name, cake";
            case "/ʊə/": return "sure, tour, pure";
            case "/ɔɪ/": return "boy, toy, joy";
            case "/əʊ/": return "oh, go, home";
            case "/eə/": return "air, chair, hair";
            case "/aɪ/": return "eye, I, like";
            case "/aʊ/": return "out, now, house";
            case "/p/": return "pen, park, cup";
            case "/b/": return "book, bag, big";
            case "/t/": return "tea, table, ten";
            case "/d/": return "day, dog, door";
            case "/tʃ/": return "chair, cheese, teacher";
            case "/dʒ/": return "job, juice, jump";
            case "/k/": return "cat, car, cup";
            case "/ɡ/": return "go, good, green";
            case "/f/": return "fish, food, five";
            case "/v/": return "very, five, voice";
            case "/θ/": return "think, thank, three";
            case "/ð/": return "this, that, mother";
            case "/s/": return "sun, six, see";
            case "/z/": return "zoo, zero, music";
            case "/ʃ/": return "she, shoe, shop";
            case "/ʒ/": return "usually, pleasure, television";
            case "/m/": return "man, milk, home";
            case "/n/": return "name, nine, nice";
            case "/ŋ/": return "sing, song, morning";
            case "/h/": return "hello, happy, house";
            case "/l/": return "like, love, look";
            case "/r/": return "red, room, rain";
            case "/w/": return "water, white, work";
            case "/j/": return "yes, you, yellow";
            default: return w.isEmpty() ? "hello" : w;
        }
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
                    ? "Read slowly and naturally in Japanese: "
                    : "Read naturally and warmly in Japanese: ";
        } else if (isShortWord) {
            direction = slowStyle
                    ? "Pronounce slowly and clearly: "
                    : "Say warmly and clearly: ";
        } else {
            direction = slowStyle
                    ? "Say slowly with natural intonation: "
                    : "Say warmly with natural conversational intonation: ";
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

        java.util.List<String> candidates = new java.util.ArrayList<>();
        String primary = getResolvedTtsModel(context);
        candidates.add(primary);
        for (String fb : FALLBACK_TTS_MODELS) {
            if (!candidates.contains(fb)) candidates.add(fb);
        }

        boolean discoveredOn404 = false;
        for (int idx = 0; idx < candidates.size(); idx++) {
            String model = candidates.get(idx);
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
                conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
                conn.setReadTimeout(READ_TIMEOUT_MS);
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
                    JSONArray candidatesJson = json.optJSONArray("candidates");
                    if (candidatesJson != null && candidatesJson.length() > 0) {
                        JSONObject content = candidatesJson.getJSONObject(0).optJSONObject("content");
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
                                            saveResolvedTtsModel(context, model);
                                            if (callback != null) MAIN_HANDLER.post(() -> callback.onReady(targetFile));
                                            return;
                                        }
                                    }
                                }
                            }
                        }
                    }
                    // HTTP 200 succeeded on a valid model, just empty audio — don't try invalid 404 models!
                    lastError = "Phản hồi âm thanh trống";
                    break;
                } else {
                    lastError = "HTTP " + code;
                    if (code == 429) {
                        rateLimitedUntilMs = System.currentTimeMillis() + RATE_LIMIT_COOLDOWN_MS;
                        break;
                    }
                    if (code == 401 || code == 403) {
                        break;
                    }
                    if (code == 404 && !discoveredOn404) {
                        discoveredOn404 = true;
                        for (String discovered : discoverTtsModelsSync(apiKey)) {
                            if (!candidates.contains(discovered)) {
                                candidates.add(discovered);
                            }
                        }
                    }
                }
            } catch (Exception e) {
                lastError = e.getMessage() != null ? e.getMessage() : "Lỗi kết nối";
                break;
            } finally {
                if (conn != null) conn.disconnect();
            }
        }

        final String finalErr = lastError;
        if (callback != null) MAIN_HANDLER.post(() -> callback.onFallbackNeeded(finalErr));
    }

    private static java.util.List<String> discoverTtsModelsSync(String apiKey) {
        java.util.List<String> found = new java.util.ArrayList<>();
        HttpURLConnection conn = null;
        try {
            URL url = new URL(LIST_MODELS_URL);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(15000);
            conn.setRequestProperty("x-goog-api-key", apiKey);
            if (conn.getResponseCode() >= 200 && conn.getResponseCode() < 300) {
                String body = readStream(conn.getInputStream());
                JSONObject root = new JSONObject(body);
                JSONArray arr = root.optJSONArray("models");
                if (arr != null) {
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject m = arr.optJSONObject(i);
                        if (m == null) continue;
                        String name = m.optString("name", "").trim();
                        if (name.startsWith("models/")) name = name.substring(7);
                        String low = name.toLowerCase(java.util.Locale.US);
                        if (low.contains("tts") && !found.contains(name)) {
                            found.add(name);
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (conn != null) conn.disconnect();
        }
        return found;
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
