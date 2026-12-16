package com.hieunn.learnenglish.ai;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Fetches authentic native human studio pronunciation MP3 recordings for single English words
 * from the free open Free Dictionary API (dictionaryapi.dev) in ~300-500ms with zero API key
 * and zero Gemini quota limits, persisting them permanently in filesDir/human_dict_audio/.
 */
public class HumanDictionaryAudioHelper {

    private static final String API_URL = "https://api.dictionaryapi.dev/api/v2/entries/en/";
    private static final int CONNECT_TIMEOUT_MS = 5000;
    private static final int READ_TIMEOUT_MS = 7000;

    private static final ExecutorService EXECUTOR = Executors.newCachedThreadPool();
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    private static final Set<String> NOT_FOUND_SESSION_CACHE =
            Collections.newSetFromMap(new ConcurrentHashMap<>());

    public interface WordAudioCallback {
        void onReady(File mp3File);
        void onNotFound();
    }

    public interface SequenceAudioCallback {
        void onReady(List<File> mp3Files);
        void onIncomplete();
    }

    /**
     * Normalizes a single English word (e.g. "to run" -> "run", "Apple!" -> "apple").
     * Returns null if the input is a multi-word sentence or not a clean English dictionary word.
     */
    public static String normalizeSingleEnglishWord(String raw) {
        if (raw == null) return null;
        String s = raw.trim();
        // Strip parenthetical annotations like "run (v)"
        s = s.replaceAll("\\([^)]*\\)", "").trim();
        // Strip leading "to " for infinitive verbs
        if (s.toLowerCase(Locale.US).startsWith("to ") && s.length() > 3) {
            s = s.substring(3).trim();
        }
        // Take first variant before "/" if present
        if (s.contains("/")) {
            s = s.split("/")[0].trim();
        }
        // Strip surrounding punctuation
        s = s.replaceAll("^[.,!?;:\"'`]+|[.,!?;:\"'`]+$", "").trim();
        if (s.isEmpty() || s.contains(" ") || s.length() > 32) {
            return null;
        }
        // Must be pure ASCII English word characters (letters, hyphen, apostrophe)
        if (!s.matches("[A-Za-z][A-Za-z'\\-]*")) {
            return null;
        }
        return s.toLowerCase(Locale.US);
    }

    public static File getCachedMp3(Context context, String rawWord) {
        if (context == null) return null;
        String key = normalizeSingleEnglishWord(rawWord);
        if (key == null) return null;
        File f = getWordAudioFile(context, key);
        if (f != null && f.exists() && f.length() > 500) {
            return f;
        }
        return null;
    }

    public static void fetchWordAudio(Context context, String rawWord, WordAudioCallback callback) {
        if (context == null) {
            if (callback != null) MAIN_HANDLER.post(callback::onNotFound);
            return;
        }
        final String word = normalizeSingleEnglishWord(rawWord);
        if (word == null || NOT_FOUND_SESSION_CACHE.contains(word)) {
            if (callback != null) MAIN_HANDLER.post(callback::onNotFound);
            return;
        }

        final Context appCtx = context.getApplicationContext();
        File cached = getCachedMp3(appCtx, word);
        if (cached != null) {
            if (callback != null) MAIN_HANDLER.post(() -> callback.onReady(cached));
            return;
        }

        EXECUTOR.execute(() -> {
            File file = fetchWordAudioSync(appCtx, word);
            if (callback != null) {
                if (file != null) {
                    MAIN_HANDLER.post(() -> callback.onReady(file));
                } else {
                    MAIN_HANDLER.post(callback::onNotFound);
                }
            }
        });
    }

    /**
     * Fetches human studio MP3s for a short list of English words (e.g. 2-3 IPA anchor words
     * or a minimal pair like ["sit", "seat"]) in parallel/sequence.
     */
    public static void fetchWordSequence(Context context, List<String> words, SequenceAudioCallback callback) {
        if (context == null || words == null || words.isEmpty()) {
            if (callback != null) MAIN_HANDLER.post(callback::onIncomplete);
            return;
        }
        final Context appCtx = context.getApplicationContext();
        final List<String> normalized = new ArrayList<>();
        for (String w : words) {
            String nw = normalizeSingleEnglishWord(w);
            if (nw != null) normalized.add(nw);
        }
        if (normalized.isEmpty()) {
            if (callback != null) MAIN_HANDLER.post(callback::onIncomplete);
            return;
        }

        EXECUTOR.execute(() -> {
            List<File> files = new ArrayList<>();
            for (String w : normalized) {
                File f = fetchWordAudioSync(appCtx, w);
                if (f != null) {
                    files.add(f);
                }
            }
            if (callback != null) {
                if (files.size() == normalized.size()) {
                    MAIN_HANDLER.post(() -> callback.onReady(files));
                } else {
                    MAIN_HANDLER.post(callback::onIncomplete);
                }
            }
        });
    }

    private static File fetchWordAudioSync(Context appCtx, String word) {
        File target = getWordAudioFile(appCtx, word);
        if (target != null && target.exists() && target.length() > 500) {
            return target;
        }
        if (NOT_FOUND_SESSION_CACHE.contains(word)) {
            return null;
        }

        String audioUrl = lookupAudioUrlSync(word);
        if (audioUrl == null || audioUrl.isEmpty()) {
            NOT_FOUND_SESSION_CACHE.add(word);
            return null;
        }

        if (downloadToFileSync(audioUrl, target)) {
            return target;
        }
        return null;
    }

    private static String lookupAudioUrlSync(String word) {
        HttpURLConnection conn = null;
        try {
            String encoded = URLEncoder.encode(word, "UTF-8");
            URL url = new URL(API_URL + encoded);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("User-Agent", "LearnEnglishAndroid/1.0");

            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                return null;
            }

            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(
                    new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) {
                    sb.append(line);
                }
            }

            JSONArray entries = new JSONArray(sb.toString());
            String bestUs = null;
            String bestUk = null;
            String bestAny = null;

            for (int i = 0; i < entries.length(); i++) {
                JSONObject entry = entries.optJSONObject(i);
                if (entry == null) continue;
                JSONArray phonetics = entry.optJSONArray("phonetics");
                if (phonetics == null) continue;
                for (int j = 0; j < phonetics.length(); j++) {
                    JSONObject ph = phonetics.optJSONObject(j);
                    if (ph == null) continue;
                    String audio = ph.optString("audio", "").trim();
                    if (audio.isEmpty()) continue;
                    if (audio.startsWith("//")) {
                        audio = "https:" + audio;
                    }
                    String low = audio.toLowerCase(Locale.US);
                    if (low.contains("-us.mp3") || low.contains("_us.mp3") || low.contains("/us/")) {
                        if (bestUs == null) bestUs = audio;
                    } else if (low.contains("-uk.mp3") || low.contains("_uk.mp3") || low.contains("/uk/")) {
                        if (bestUk == null) bestUk = audio;
                    }
                    if (bestAny == null) bestAny = audio;
                }
            }

            if (bestUs != null) return bestUs;
            if (bestUk != null) return bestUk;
            return bestAny;
        } catch (Exception ignored) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static boolean downloadToFileSync(String audioUrl, File targetFile) {
        if (targetFile == null) return false;
        HttpURLConnection conn = null;
        File tmp = new File(targetFile.getParentFile(), targetFile.getName() + ".tmp");
        try {
            URL url = new URL(audioUrl);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", "LearnEnglishAndroid/1.0");

            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) return false;

            long total = 0;
            try (InputStream is = conn.getInputStream();
                 FileOutputStream fos = new FileOutputStream(tmp)) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = is.read(buf)) != -1) {
                    fos.write(buf, 0, n);
                    total += n;
                }
                fos.flush();
            }

            if (total < 500) {
                tmp.delete();
                return false;
            }
            if (!tmp.renameTo(targetFile)) {
                tmp.delete();
                return false;
            }
            return true;
        } catch (Exception ignored) {
            if (tmp.exists()) tmp.delete();
            return false;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static File getWordAudioFile(Context context, String normalizedWord) {
        try {
            File dir = new File(context.getApplicationContext().getFilesDir(), "human_dict_audio");
            if (!dir.exists()) dir.mkdirs();
            String safeName = normalizedWord.replaceAll("[^a-z0-9_\\-]", "_");
            return new File(dir, "w_" + safeName + ".mp3");
        } catch (Exception ignored) {
            return null;
        }
    }
}
