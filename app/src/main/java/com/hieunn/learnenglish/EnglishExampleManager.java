package com.hieunn.learnenglish;

import android.content.Context;
import android.content.SharedPreferences;

import com.hieunn.learnenglish.ai.GeminiApiClient;
import com.hieunn.learnenglish.ai.GeminiConfig;

import org.json.JSONObject;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;

/**
 * Provides everyday conversational English example sentences + Vietnamese translations
 * for all English vocabulary words (offline bundled JSON + Gemini AI cache for custom words).
 */
public class EnglishExampleManager {

    private static final String ASSET_FILE = "english_examples.json";
    private static final String PREF_CACHE = "english_examples_ai_cache";

    public static class ExampleSentence {
        public final String english;
        public final String vietnamese;

        public ExampleSentence(String english, String vietnamese) {
            this.english = english == null ? "" : english.trim();
            this.vietnamese = vietnamese == null ? "" : vietnamese.trim();
        }
    }

    public interface GenerateCallback {
        void onGenerated(ExampleSentence example);
        void onError(String message);
    }

    private static Map<String, ExampleSentence> cachedMap;

    private static synchronized void ensureLoaded(Context context) {
        if (cachedMap != null) return;
        cachedMap = new HashMap<>();

        // 1. Load bundled offline examples from assets/english_examples.json
        try (InputStream is = context.getApplicationContext().getAssets().open(ASSET_FILE)) {
            byte[] buf = new byte[is.available()];
            int read = is.read(buf);
            if (read > 0) {
                JSONObject root = new JSONObject(new String(buf, 0, read, StandardCharsets.UTF_8));
                Iterator<String> keys = root.keys();
                while (keys.hasNext()) {
                    String k = keys.next();
                    JSONObject obj = root.optJSONObject(k);
                    if (obj != null) {
                        String en = obj.optString("en", "").trim();
                        String vi = obj.optString("vi", "").trim();
                        if (!en.isEmpty()) {
                            cachedMap.put(normalizeKey(k), new ExampleSentence(en, vi));
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }

        // 2. Overlay any custom AI-generated examples cached in SharedPreferences
        try {
            SharedPreferences prefs = context.getApplicationContext()
                    .getSharedPreferences(PREF_CACHE, Context.MODE_PRIVATE);
            Map<String, ?> all = prefs.getAll();
            for (Map.Entry<String, ?> entry : all.entrySet()) {
                if (entry.getValue() instanceof String) {
                    JSONObject obj = new JSONObject((String) entry.getValue());
                    String en = obj.optString("en", "").trim();
                    String vi = obj.optString("vi", "").trim();
                    if (!en.isEmpty()) {
                        cachedMap.put(normalizeKey(entry.getKey()), new ExampleSentence(en, vi));
                    }
                }
            }
        } catch (Exception ignored) {
        }
    }

    public static ExampleSentence getExample(Context context, String word) {
        if (context == null || word == null || word.trim().isEmpty()) return null;
        if (VocabItem.isJapaneseText(word)) return null;
        ensureLoaded(context);

        String key = normalizeKey(word);
        ExampleSentence found = cachedMap.get(key);
        if (found != null) return found;

        // Try stripping leading "to " (e.g. "to run" -> "run")
        if (key.startsWith("to ")) {
            found = cachedMap.get(key.substring(3).trim());
            if (found != null) return found;
        }
        // Try first variant before "/" (e.g. "autumn/fall" -> "autumn")
        if (key.contains("/")) {
            found = cachedMap.get(key.split("/")[0].trim());
            if (found != null) return found;
        }
        return null;
    }

    public static void generateWithAi(
            Context context,
            String word,
            String meaning,
            GenerateCallback callback
    ) {
        if (context == null || word == null || word.trim().isEmpty() || VocabItem.isJapaneseText(word)) {
            if (callback != null) callback.onError("Không phải từ tiếng Anh hợp lệ.");
            return;
        }
        if (!GeminiConfig.hasApiKey(context)) {
            if (callback != null) callback.onError("Chưa cấu hình Gemini API Key.");
            return;
        }

        String prompt = "Create ONE short, very natural everyday spoken English sentence using the word \""
                + word.trim() + "\""
                + (meaning != null && !meaning.trim().isEmpty() ? " (meaning: " + meaning.trim() + ")" : "")
                + " so a Vietnamese learner can memorize and use it in daily conversation.\n"
                + "Return strictly valid JSON:\n"
                + "{\"en\": \"English sentence\", \"vi\": \"Natural Vietnamese translation\"}";

        GeminiApiClient.generateContent(
                context,
                "You create short, natural everyday English conversation sentences with Vietnamese translations. Respond strictly in JSON.",
                prompt,
                true,
                new GeminiApiClient.Callback() {
                    @Override
                    public void onSuccess(String responseText) {
                        JSONObject obj = GeminiApiClient.extractJsonObject(responseText);
                        if (obj != null) {
                            String en = obj.optString("en", "").trim();
                            String vi = obj.optString("vi", "").trim();
                            if (!en.isEmpty()) {
                                ExampleSentence ex = new ExampleSentence(en, vi);
                                saveCustomExample(context, word, ex);
                                if (callback != null) callback.onGenerated(ex);
                                return;
                            }
                        }
                        if (callback != null) callback.onError("Không thể phân tích câu ví dụ từ AI.");
                    }

                    @Override
                    public void onError(String errorMessage) {
                        if (callback != null) callback.onError(errorMessage);
                    }
                }
        );
    }

    private static synchronized void saveCustomExample(Context context, String word, ExampleSentence ex) {
        ensureLoaded(context);
        String key = normalizeKey(word);
        cachedMap.put(key, ex);
        try {
            JSONObject obj = new JSONObject();
            obj.put("en", ex.english);
            obj.put("vi", ex.vietnamese);
            context.getApplicationContext()
                    .getSharedPreferences(PREF_CACHE, Context.MODE_PRIVATE)
                    .edit()
                    .putString(key, obj.toString())
                    .apply();
        } catch (Exception ignored) {
        }
    }

    private static String normalizeKey(String raw) {
        if (raw == null) return "";
        String cleaned = raw.replaceAll("\\([^)]*\\)", "").trim();
        return cleaned.replaceAll("\\s+", " ").toLowerCase(Locale.US);
    }
}
