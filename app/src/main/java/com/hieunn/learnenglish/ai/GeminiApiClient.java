package com.hieunn.learnenglish.ai;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Pure Java client calling Google Gemini REST API (generativelanguage.googleapis.com).
 * Supports automatic model discovery via ListModels and automatic 404 fallback.
 */
public class GeminiApiClient {

    private static final String BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models/";
    private static final String LIST_MODELS_URL = "https://generativelanguage.googleapis.com/v1beta/models?pageSize=100";
    private static final int CONNECT_TIMEOUT_MS = 20000;
    private static final int READ_TIMEOUT_MS = 45000;

    private static final ExecutorService EXECUTOR = Executors.newCachedThreadPool();
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    public interface Callback {
        void onSuccess(String responseText);
        void onError(String errorMessage);
    }

    public interface TestCallback {
        void onSuccess(String resolvedModel, List<String> availableModels);
        void onError(String errorMessage);
    }

    public static class ChatTurn {
        public final String role; // "user" or "model"
        public final String text;

        public ChatTurn(String role, String text) {
            this.role = role;
            this.text = text;
        }
    }

    private static class HttpResult {
        final int statusCode;
        final String body;

        HttpResult(int statusCode, String body) {
            this.statusCode = statusCode;
            this.body = body;
        }
    }

    public static String sanitizeApiKey(String rawKey) {
        if (rawKey == null) return "";
        return rawKey.replaceAll("\\s+", "").trim();
    }

    public static void generateContent(
            Context context,
            String systemInstruction,
            String userPrompt,
            boolean expectJson,
            Callback callback
    ) {
        String apiKey = GeminiConfig.getApiKey(context);
        String model = GeminiConfig.getModel(context);
        List<ChatTurn> turns = Collections.singletonList(new ChatTurn("user", userPrompt));
        executeRequest(context.getApplicationContext(), apiKey, model, systemInstruction, turns, expectJson, expectJson ? 0.4 : 0.7, callback);
    }

    public static void sendChat(
            Context context,
            String systemInstruction,
            List<ChatTurn> history,
            boolean expectJson,
            Callback callback
    ) {
        String apiKey = GeminiConfig.getApiKey(context);
        String model = GeminiConfig.getModel(context);
        executeRequest(context.getApplicationContext(), apiKey, model, systemInstruction, history, expectJson, 0.7, callback);
    }

    /**
     * Tests the API key, dynamically fetches all generateContent-capable models enabled on the key,
     * and resolves a working model (auto-switching if the preferred model returns 404).
     */
    public static void testConnection(String rawApiKey, String preferredModel, TestCallback callback) {
        final String apiKey = sanitizeApiKey(rawApiKey);
        if (apiKey.isEmpty()) {
            MAIN_HANDLER.post(() -> callback.onError("Vui lòng nhập API Key trước khi kiểm tra."));
            return;
        }

        EXECUTOR.execute(() -> {
            try {
                // Step 1: Discover available models for this exact API key
                HttpResult listRes = getListModelsSync(apiKey);
                List<String> availableModels = new ArrayList<>();
                if (listRes.statusCode >= 200 && listRes.statusCode < 300) {
                    availableModels = parseAvailableModels(listRes.body);
                } else if (listRes.statusCode == 400 || listRes.statusCode == 401 || listRes.statusCode == 403) {
                    String err = buildFriendlyError(listRes.statusCode, listRes.body, preferredModel);
                    MAIN_HANDLER.post(() -> callback.onError(err));
                    return;
                }

                // Step 2: Decide candidate models to try
                List<String> candidates = new ArrayList<>();
                String pref = normalizeModelId(preferredModel);
                if (!pref.isEmpty() && (availableModels.isEmpty() || availableModels.contains(pref))) {
                    candidates.add(pref);
                }
                for (String m : availableModels) {
                    if (!candidates.contains(m)) {
                        candidates.add(m);
                    }
                }
                if (candidates.isEmpty()) {
                    candidates.add(pref.isEmpty() ? GeminiConfig.DEFAULT_MODEL : pref);
                    candidates.add("gemini-flash-latest");
                    candidates.add("gemini-2.0-flash");
                }

                List<ChatTurn> ping = Collections.singletonList(new ChatTurn("user", "Reply OK"));
                HttpResult lastError = null;
                String lastTried = candidates.get(0);

                // Try up to 4 top candidates until one succeeds
                int maxTries = Math.min(candidates.size(), 4);
                for (int i = 0; i < maxTries; i++) {
                    String candidate = candidates.get(i);
                    lastTried = candidate;
                    HttpResult res = postGenerateContentSync(apiKey, candidate, null, ping, false, 0.1);
                    if (res.statusCode >= 200 && res.statusCode < 300) {
                        final String workingModel = candidate;
                        final List<String> finalModels = availableModels.isEmpty()
                                ? Collections.singletonList(workingModel)
                                : availableModels;
                        MAIN_HANDLER.post(() -> callback.onSuccess(workingModel, finalModels));
                        return;
                    }
                    lastError = res;
                    // Only fallback on 404 (not found) or 400 model-unsupported; stop immediately on auth error
                    if (res.statusCode == 401 || res.statusCode == 403) {
                        break;
                    }
                }

                String errMsg = lastError != null
                        ? buildFriendlyError(lastError.statusCode, lastError.body, lastTried)
                        : "Không tìm thấy model Gemini khả dụng cho API Key này.";
                MAIN_HANDLER.post(() -> callback.onError(errMsg));
            } catch (java.net.UnknownHostException e) {
                MAIN_HANDLER.post(() -> callback.onError("Không có kết nối mạng. Vui lòng kiểm tra Wi-Fi hoặc dữ liệu di động."));
            } catch (java.net.SocketTimeoutException e) {
                MAIN_HANDLER.post(() -> callback.onError("Kết nối tới Gemini bị quá thời gian. Vui lòng thử lại."));
            } catch (Exception e) {
                MAIN_HANDLER.post(() -> callback.onError("Lỗi kiểm tra kết nối: " + e.getMessage()));
            }
        });
    }

    private static void executeRequest(
            Context appContext,
            String rawApiKey,
            String model,
            String systemInstruction,
            List<ChatTurn> turns,
            boolean expectJson,
            double temperature,
            Callback callback
    ) {
        final String trimmedKey = sanitizeApiKey(rawApiKey);
        if (trimmedKey.isEmpty()) {
            postError(callback, "Chưa có Gemini API Key. Hãy bấm biểu tượng cài đặt (⚙️) để nhập API Key miễn phí từ Google AI Studio.");
            return;
        }

        final String resolvedModel = normalizeModelId(model).isEmpty()
                ? GeminiConfig.DEFAULT_MODEL
                : normalizeModelId(model);

        EXECUTOR.execute(() -> {
            long startMs = System.currentTimeMillis();
            String activeModel = resolvedModel;
            try {
                HttpResult res = postGenerateContentSync(trimmedKey, resolvedModel, systemInstruction, turns, expectJson, temperature);

                // Automatic 404 recovery: discover available models on the user's key & retry seamlessly!
                if (res.statusCode == 404) {
                    HttpResult listRes = getListModelsSync(trimmedKey);
                    if (listRes.statusCode >= 200 && listRes.statusCode < 300) {
                        List<String> available = parseAvailableModels(listRes.body);
                        int tried = 0;
                        for (String fallbackModel : available) {
                            if (fallbackModel.equals(resolvedModel)) continue;
                            tried++;
                            HttpResult retryRes = postGenerateContentSync(
                                    trimmedKey, fallbackModel, systemInstruction, turns, expectJson, temperature);
                            if (retryRes.statusCode >= 200 && retryRes.statusCode < 300) {
                                // Save working model so future calls work immediately
                                activeModel = fallbackModel;
                                if (appContext != null) {
                                    GeminiConfig.setModel(appContext, fallbackModel);
                                    GeminiConfig.saveDiscoveredModels(appContext, available);
                                }
                                res = retryRes;
                                break;
                            }
                            if (retryRes.statusCode != 404 || tried >= 3) {
                                activeModel = fallbackModel;
                                res = retryRes;
                                break;
                            }
                        }
                    }
                }

                if (appContext != null) {
                    GeminiQuotaTracker.recordCall(
                            appContext,
                            GeminiQuotaTracker.TYPE_CHAT,
                            activeModel,
                            res.statusCode,
                            System.currentTimeMillis() - startMs,
                            res.statusCode >= 200 && res.statusCode < 300 ? "" : res.body
                    );
                }

                if (res.statusCode >= 200 && res.statusCode < 300) {
                    String text = parseResponseText(res.body);
                    if (text == null || text.trim().isEmpty()) {
                        postError(callback, "Gemini không trả về nội dung. Vui lòng thử lại.");
                    } else {
                        postSuccess(callback, text.trim());
                    }
                } else {
                    postError(callback, buildFriendlyError(res.statusCode, res.body, resolvedModel));
                }
            } catch (java.net.UnknownHostException e) {
                postError(callback, "Không có kết nối mạng. Vui lòng kiểm tra Wi-Fi hoặc dữ liệu di động.");
            } catch (java.net.SocketTimeoutException e) {
                postError(callback, "Kết nối tới Gemini bị quá thời gian. Vui lòng thử lại.");
            } catch (Exception e) {
                postError(callback, "Lỗi gọi Gemini AI: " + e.getMessage());
            }
        });
    }

    private static HttpResult getListModelsSync(String apiKey) throws Exception {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(LIST_MODELS_URL);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setRequestProperty("x-goog-api-key", apiKey);

            int statusCode = conn.getResponseCode();
            InputStream is = (statusCode >= 200 && statusCode < 300)
                    ? conn.getInputStream()
                    : conn.getErrorStream();
            return new HttpResult(statusCode, readStream(is));
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static HttpResult postGenerateContentSync(
            String apiKey,
            String modelId,
            String systemInstruction,
            List<ChatTurn> turns,
            boolean expectJson,
            double temperature
    ) throws Exception {
        HttpURLConnection conn = null;
        try {
            String endpoint = BASE_URL + normalizeModelId(modelId) + ":generateContent";
            URL url = new URL(endpoint);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            conn.setRequestProperty("x-goog-api-key", apiKey);

            JSONObject payload = new JSONObject();

            if (systemInstruction != null && !systemInstruction.trim().isEmpty()) {
                JSONObject sysObj = new JSONObject();
                JSONArray sysParts = new JSONArray();
                sysParts.put(new JSONObject().put("text", systemInstruction));
                sysObj.put("parts", sysParts);
                payload.put("system_instruction", sysObj);
            }

            JSONArray contents = new JSONArray();
            if (turns != null) {
                for (ChatTurn turn : turns) {
                    if (turn == null || turn.text == null || turn.text.trim().isEmpty()) continue;
                    JSONObject msgObj = new JSONObject();
                    msgObj.put("role", turn.role);
                    JSONArray parts = new JSONArray();
                    parts.put(new JSONObject().put("text", turn.text));
                    msgObj.put("parts", parts);
                    contents.put(msgObj);
                }
            }
            payload.put("contents", contents);

            JSONObject genConfig = new JSONObject();
            genConfig.put("temperature", temperature);
            genConfig.put("maxOutputTokens", 2048);
            if (expectJson) {
                genConfig.put("responseMimeType", "application/json");
            }
            payload.put("generationConfig", genConfig);

            byte[] bodyBytes = payload.toString().getBytes(StandardCharsets.UTF_8);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(bodyBytes);
                os.flush();
            }

            int statusCode = conn.getResponseCode();
            InputStream is = (statusCode >= 200 && statusCode < 300)
                    ? conn.getInputStream()
                    : conn.getErrorStream();
            return new HttpResult(statusCode, readStream(is));
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static List<String> parseAvailableModels(String rawJson) {
        List<String> models = new ArrayList<>();
        try {
            JSONObject root = new JSONObject(rawJson);
            JSONArray arr = root.optJSONArray("models");
            if (arr == null) return models;

            for (int i = 0; i < arr.length(); i++) {
                JSONObject m = arr.optJSONObject(i);
                if (m == null) continue;
                String name = normalizeModelId(m.optString("name", ""));
                if (name.isEmpty()) continue;

                String lower = name.toLowerCase(Locale.US);
                if (!lower.startsWith("gemini")) continue;
                // Exclude specialized non-chat models (TTS, image generation, embedding, robotics, computer-use)
                if (lower.contains("embedding") || lower.contains("imagen") || lower.contains("veo")
                        || lower.contains("-tts") || lower.contains("image") || lower.contains("robotics")
                        || lower.contains("computer-use") || lower.contains("audio") || lower.contains("aqa")) {
                    continue;
                }

                JSONArray methods = m.optJSONArray("supportedGenerationMethods");
                boolean supportsGenerate = false;
                if (methods != null) {
                    for (int j = 0; j < methods.length(); j++) {
                        if ("generateContent".equals(methods.optString(j))) {
                            supportsGenerate = true;
                            break;
                        }
                    }
                }
                if (supportsGenerate && !models.contains(name)) {
                    models.add(name);
                }
            }

            // Sort models so fast, general-purpose Flash models appear first
            models.sort(Comparator.comparingInt(GeminiApiClient::modelPriority));
        } catch (Exception ignored) {
        }
        return models;
    }

    private static int modelPriority(String modelId) {
        String m = modelId.toLowerCase(Locale.US);
        if (m.equals("gemini-flash-latest")) return 1;
        if (m.equals("gemini-2.5-flash")) return 2;
        if (m.equals("gemini-2.5-flash-lite")) return 3;
        if (m.equals("gemini-2.0-flash")) return 4;
        if (m.equals("gemini-2.0-flash-lite")) return 5;
        if (m.contains("flash") && !m.contains("preview") && !m.contains("exp")) return 10;
        if (m.contains("flash")) return 20;
        if (m.contains("pro") && !m.contains("preview") && !m.contains("exp")) return 30;
        return 50;
    }

    private static String normalizeModelId(String model) {
        if (model == null) return "";
        String m = model.trim();
        if (m.startsWith("models/")) {
            m = m.substring("models/".length());
        }
        return m;
    }

    private static String readStream(InputStream is) throws Exception {
        if (is == null) return "";
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line).append('\n');
            }
        }
        return sb.toString();
    }

    private static String parseResponseText(String rawBody) {
        try {
            JSONObject root = new JSONObject(rawBody);
            JSONArray candidates = root.optJSONArray("candidates");
            if (candidates == null || candidates.length() == 0) return null;

            JSONObject first = candidates.optJSONObject(0);
            if (first == null) return null;

            JSONObject content = first.optJSONObject("content");
            if (content == null) return null;

            JSONArray parts = content.optJSONArray("parts");
            if (parts == null || parts.length() == 0) return null;

            StringBuilder result = new StringBuilder();
            for (int i = 0; i < parts.length(); i++) {
                JSONObject part = parts.optJSONObject(i);
                if (part != null && part.has("text")) {
                    result.append(part.optString("text", ""));
                }
            }
            return result.toString();
        } catch (Exception e) {
            return null;
        }
    }

    private static String buildFriendlyError(int statusCode, String rawBody, String model) {
        String apiMessage = "";
        try {
            JSONObject errRoot = new JSONObject(rawBody);
            JSONObject errObj = errRoot.optJSONObject("error");
            if (errObj != null) {
                apiMessage = errObj.optString("message", "");
            }
        } catch (Exception ignored) {
        }

        if (statusCode == 400 || statusCode == 401 || statusCode == 403) {
            if (apiMessage.toLowerCase(Locale.US).contains("api key") || statusCode == 401 || statusCode == 403) {
                return "API Key không hợp lệ hoặc chưa bật quyền (" + statusCode + "). "
                        + (apiMessage.isEmpty() ? "Hãy kiểm tra lại key từ aistudio.google.com/apikey." : apiMessage);
            }
            return "Yêu cầu không hợp lệ (400): " + apiMessage;
        } else if (statusCode == 404) {
            return "Model \"" + model + "\" không khả dụng (404)"
                    + (apiMessage.isEmpty() ? "." : ": " + apiMessage);
        } else if (statusCode == 429) {
            return "Đã vượt quá giới hạn lượt gọi miễn phí của Gemini (429). Vui lòng chờ một lát rồi thử lại hoặc đổi model khác.";
        } else if (statusCode >= 500) {
            return "Máy chủ Gemini đang bận (" + statusCode + "). Vui lòng thử lại sau vài giây.";
        }
        return "Lỗi Gemini (" + statusCode + "): " + (apiMessage.isEmpty() ? rawBody : apiMessage);
    }

    /**
     * Extracts a JSONObject from a Gemini response even if wrapped in markdown code fences.
     */
    public static JSONObject extractJsonObject(String raw) {
        if (raw == null) return null;
        String cleaned = raw.trim();
        if (cleaned.startsWith("```")) {
            int firstNewline = cleaned.indexOf('\n');
            if (firstNewline >= 0) {
                cleaned = cleaned.substring(firstNewline + 1);
            }
            if (cleaned.endsWith("```")) {
                cleaned = cleaned.substring(0, cleaned.length() - 3);
            }
            cleaned = cleaned.trim();
        }
        try {
            return new JSONObject(cleaned);
        } catch (Exception ignored) {
        }
        int start = cleaned.indexOf('{');
        int end = cleaned.lastIndexOf('}');
        if (start >= 0 && end > start) {
            try {
                return new JSONObject(cleaned.substring(start, end + 1));
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    private static void postSuccess(Callback callback, String text) {
        if (callback == null) return;
        MAIN_HANDLER.post(() -> callback.onSuccess(text));
    }

    private static void postError(Callback callback, String error) {
        if (callback == null) return;
        MAIN_HANDLER.post(() -> callback.onError(error));
    }
}
