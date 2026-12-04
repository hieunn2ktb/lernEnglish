package com.hieunn.learnenglish.ai;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Persistently manages multiple AI Speaking and AI Writing conversation sessions
 * scoped per lesson (lessonId) or per general language mode.
 */
public class AiConversationHistoryManager {

    private static final String PREF_NAME = "ai_lesson_conversations_v1";
    private static final int MAX_SESSIONS_PER_SCOPE = 20;

    public static class SpeakingSession {
        public String sessionId;
        public String title;
        public String updatedAt;
        public String topic;
        public int levelIndex;
        public int usedVocabCount;
        public int totalVocabCount;
        public List<AiChatMessage> messages = new ArrayList<>();
        public List<GeminiApiClient.ChatTurn> apiHistory = new ArrayList<>();
    }

    public static class WritingSession {
        public String sessionId;
        public String updatedAt;
        public String lang;
        public int mode;
        public int levelIndex;
        public String promptText;
        public String promptHints;
        public String userWriting;
        public String scoreLabel;
        public String summary;
        public String improved;
        public String rawResultJson;
        public int usedVocabCount;
        public int totalVocabCount;
    }

    public static class ListeningSession {
        public String sessionId;
        public String updatedAt;
        public String lang;
        public int mode; // 0 = comprehension, 1 = dictation, 2 = fill blank
        public int levelIndex;
        public String title;
        public String exerciseJson; // Full exercise JSON (lines, questions, sentences, etc.)
        public String scoreLabel;
        public int correctCount;
        public int totalCount;
    }

    public static String speakingScopeKey(int lessonId, String lang) {
        if (lessonId > 0) return "speaking_lesson_" + lessonId;
        return "speaking_general_" + (lang == null ? "en" : lang);
    }

    public static String writingScopeKey(int lessonId, String lang) {
        if (lessonId > 0) return "writing_lesson_" + lessonId;
        return "writing_general_" + (lang == null ? "en" : lang);
    }

    public static String listeningScopeKey(int lessonId, String lang) {
        if (lessonId > 0) return "listening_lesson_" + lessonId;
        return "listening_general_" + (lang == null ? "en" : lang);
    }

    public static String newSessionId() {
        return "sess_" + System.currentTimeMillis();
    }

    public static String formatNow() {
        return new SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(new Date());
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    // ==================== SPEAKING SESSIONS ====================

    public static List<SpeakingSession> getSpeakingSessions(Context context, String scopeKey) {
        List<SpeakingSession> result = new ArrayList<>();
        String raw = prefs(context).getString(scopeKey, "[]");
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                SpeakingSession s = new SpeakingSession();
                s.sessionId = o.optString("sessionId", "");
                s.title = o.optString("title", "Cuộc trò chuyện");
                s.updatedAt = o.optString("updatedAt", "");
                s.topic = o.optString("topic", "");
                s.levelIndex = o.optInt("levelIndex", 0);
                s.usedVocabCount = o.optInt("usedVocabCount", 0);
                s.totalVocabCount = o.optInt("totalVocabCount", 0);

                JSONArray msgArr = o.optJSONArray("messages");
                if (msgArr != null) {
                    for (int j = 0; j < msgArr.length(); j++) {
                        JSONObject m = msgArr.optJSONObject(j);
                        if (m == null) continue;
                        List<String> sug = new ArrayList<>();
                        JSONArray sugArr = m.optJSONArray("suggestions");
                        if (sugArr != null) {
                            for (int k = 0; k < sugArr.length(); k++) {
                                String sv = sugArr.optString(k, "").trim();
                                if (!sv.isEmpty()) sug.add(sv);
                            }
                        }
                        AiChatMessage chatMsg = new AiChatMessage(
                                m.optBoolean("isUser", false),
                                m.optString("text", ""),
                                m.optString("translation", ""),
                                m.optString("feedback", ""),
                                m.optString("betterSentence", ""),
                                sug
                        );
                        chatMsg.showTranslation = m.optBoolean("showTranslation", false);
                        s.messages.add(chatMsg);
                    }
                }

                JSONArray histArr = o.optJSONArray("apiHistory");
                if (histArr != null) {
                    for (int j = 0; j < histArr.length(); j++) {
                        JSONObject h = histArr.optJSONObject(j);
                        if (h == null) continue;
                        s.apiHistory.add(new GeminiApiClient.ChatTurn(
                                h.optString("role", "user"),
                                h.optString("text", "")
                        ));
                    }
                }

                if (!s.sessionId.isEmpty() && !s.messages.isEmpty()) {
                    result.add(s);
                }
            }
        } catch (Exception ignored) {
        }
        return result;
    }

    public static SpeakingSession getLatestSpeakingSession(Context context, String scopeKey) {
        List<SpeakingSession> list = getSpeakingSessions(context, scopeKey);
        return list.isEmpty() ? null : list.get(0);
    }

    public static void saveOrUpdateSpeakingSession(Context context, String scopeKey, SpeakingSession session) {
        if (context == null || session == null || session.sessionId == null || session.messages.isEmpty()) return;
        List<SpeakingSession> list = getSpeakingSessions(context, scopeKey);
        List<SpeakingSession> updated = new ArrayList<>();
        updated.add(session);
        for (SpeakingSession existing : list) {
            if (!session.sessionId.equals(existing.sessionId)) {
                updated.add(existing);
            }
            if (updated.size() >= MAX_SESSIONS_PER_SCOPE) break;
        }
        persistSpeakingSessions(context, scopeKey, updated);
    }

    public static void deleteSpeakingSession(Context context, String scopeKey, String sessionId) {
        List<SpeakingSession> list = getSpeakingSessions(context, scopeKey);
        List<SpeakingSession> updated = new ArrayList<>();
        for (SpeakingSession s : list) {
            if (!s.sessionId.equals(sessionId)) {
                updated.add(s);
            }
        }
        persistSpeakingSessions(context, scopeKey, updated);
    }

    public static void clearSpeakingSessions(Context context, String scopeKey) {
        prefs(context).edit().remove(scopeKey).apply();
    }

    private static void persistSpeakingSessions(Context context, String scopeKey, List<SpeakingSession> sessions) {
        try {
            JSONArray arr = new JSONArray();
            for (SpeakingSession s : sessions) {
                JSONObject o = new JSONObject();
                o.put("sessionId", s.sessionId);
                o.put("title", s.title);
                o.put("updatedAt", s.updatedAt);
                o.put("topic", s.topic);
                o.put("levelIndex", s.levelIndex);
                o.put("usedVocabCount", s.usedVocabCount);
                o.put("totalVocabCount", s.totalVocabCount);

                JSONArray msgArr = new JSONArray();
                for (AiChatMessage m : s.messages) {
                    JSONObject mo = new JSONObject();
                    mo.put("isUser", m.isUser);
                    mo.put("text", m.text);
                    mo.put("translation", m.translation);
                    mo.put("feedback", m.feedback);
                    mo.put("betterSentence", m.betterSentence);
                    mo.put("showTranslation", m.showTranslation);
                    JSONArray sugArr = new JSONArray();
                    if (m.suggestions != null) {
                        for (String sug : m.suggestions) sugArr.put(sug);
                    }
                    mo.put("suggestions", sugArr);
                    msgArr.put(mo);
                }
                o.put("messages", msgArr);

                JSONArray histArr = new JSONArray();
                for (GeminiApiClient.ChatTurn t : s.apiHistory) {
                    JSONObject ho = new JSONObject();
                    ho.put("role", t.role);
                    ho.put("text", t.text);
                    histArr.put(ho);
                }
                o.put("apiHistory", histArr);
                arr.put(o);
            }
            prefs(context).edit().putString(scopeKey, arr.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    // ==================== WRITING SESSIONS ====================

    public static List<WritingSession> getWritingSessions(Context context, String scopeKey) {
        List<WritingSession> result = new ArrayList<>();
        String raw = prefs(context).getString(scopeKey, "[]");
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                WritingSession s = new WritingSession();
                s.sessionId = o.optString("sessionId", "");
                s.updatedAt = o.optString("updatedAt", "");
                s.lang = o.optString("lang", "en");
                s.mode = o.optInt("mode", 0);
                s.levelIndex = o.optInt("levelIndex", 0);
                s.promptText = o.optString("promptText", "");
                s.promptHints = o.optString("promptHints", "");
                s.userWriting = o.optString("userWriting", "");
                s.scoreLabel = o.optString("scoreLabel", "");
                s.summary = o.optString("summary", "");
                s.improved = o.optString("improved", "");
                s.rawResultJson = o.optString("rawResultJson", "");
                s.usedVocabCount = o.optInt("usedVocabCount", 0);
                s.totalVocabCount = o.optInt("totalVocabCount", 0);
                if (!s.sessionId.isEmpty()) {
                    result.add(s);
                }
            }
        } catch (Exception ignored) {
        }
        return result;
    }

    public static WritingSession getLatestWritingSession(Context context, String scopeKey) {
        List<WritingSession> list = getWritingSessions(context, scopeKey);
        return list.isEmpty() ? null : list.get(0);
    }

    public static void saveOrUpdateWritingSession(Context context, String scopeKey, WritingSession session) {
        if (context == null || session == null || session.sessionId == null) return;
        List<WritingSession> list = getWritingSessions(context, scopeKey);
        List<WritingSession> updated = new ArrayList<>();
        updated.add(session);
        for (WritingSession existing : list) {
            if (!session.sessionId.equals(existing.sessionId)) {
                updated.add(existing);
            }
            if (updated.size() >= MAX_SESSIONS_PER_SCOPE) break;
        }
        persistWritingSessions(context, scopeKey, updated);
    }

    public static void deleteWritingSession(Context context, String scopeKey, String sessionId) {
        List<WritingSession> list = getWritingSessions(context, scopeKey);
        List<WritingSession> updated = new ArrayList<>();
        for (WritingSession s : list) {
            if (!s.sessionId.equals(sessionId)) {
                updated.add(s);
            }
        }
        persistWritingSessions(context, scopeKey, updated);
    }

    public static void clearWritingSessions(Context context, String scopeKey) {
        prefs(context).edit().remove(scopeKey).apply();
    }

    private static void persistWritingSessions(Context context, String scopeKey, List<WritingSession> sessions) {
        try {
            JSONArray arr = new JSONArray();
            for (WritingSession s : sessions) {
                JSONObject o = new JSONObject();
                o.put("sessionId", s.sessionId);
                o.put("updatedAt", s.updatedAt);
                o.put("lang", s.lang);
                o.put("mode", s.mode);
                o.put("levelIndex", s.levelIndex);
                o.put("promptText", s.promptText == null ? "" : s.promptText);
                o.put("promptHints", s.promptHints == null ? "" : s.promptHints);
                o.put("userWriting", s.userWriting == null ? "" : s.userWriting);
                o.put("scoreLabel", s.scoreLabel == null ? "" : s.scoreLabel);
                o.put("summary", s.summary == null ? "" : s.summary);
                o.put("improved", s.improved == null ? "" : s.improved);
                o.put("rawResultJson", s.rawResultJson == null ? "" : s.rawResultJson);
                o.put("usedVocabCount", s.usedVocabCount);
                o.put("totalVocabCount", s.totalVocabCount);
                arr.put(o);
            }
            prefs(context).edit().putString(scopeKey, arr.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    // ==================== LISTENING SESSIONS ====================

    public static List<ListeningSession> getListeningSessions(Context context, String scopeKey) {
        List<ListeningSession> result = new ArrayList<>();
        String raw = prefs(context).getString(scopeKey, "[]");
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                ListeningSession s = new ListeningSession();
                s.sessionId = o.optString("sessionId", "");
                s.updatedAt = o.optString("updatedAt", "");
                s.lang = o.optString("lang", "en");
                s.mode = o.optInt("mode", 0);
                s.levelIndex = o.optInt("levelIndex", 0);
                s.title = o.optString("title", "Bài luyện nghe");
                s.exerciseJson = o.optString("exerciseJson", "");
                s.scoreLabel = o.optString("scoreLabel", "");
                s.correctCount = o.optInt("correctCount", 0);
                s.totalCount = o.optInt("totalCount", 0);
                if (!s.sessionId.isEmpty() && !s.exerciseJson.isEmpty()) {
                    result.add(s);
                }
            }
        } catch (Exception ignored) {
        }
        return result;
    }

    public static ListeningSession getLatestListeningSession(Context context, String scopeKey) {
        List<ListeningSession> list = getListeningSessions(context, scopeKey);
        return list.isEmpty() ? null : list.get(0);
    }

    public static void saveOrUpdateListeningSession(Context context, String scopeKey, ListeningSession session) {
        if (context == null || session == null || session.sessionId == null || session.exerciseJson == null || session.exerciseJson.isEmpty()) {
            return;
        }
        List<ListeningSession> list = getListeningSessions(context, scopeKey);
        List<ListeningSession> updated = new ArrayList<>();
        updated.add(session);
        for (ListeningSession existing : list) {
            if (!session.sessionId.equals(existing.sessionId)) {
                updated.add(existing);
            }
            if (updated.size() >= MAX_SESSIONS_PER_SCOPE) break;
        }
        persistListeningSessions(context, scopeKey, updated);
    }

    public static void deleteListeningSession(Context context, String scopeKey, String sessionId) {
        List<ListeningSession> list = getListeningSessions(context, scopeKey);
        List<ListeningSession> updated = new ArrayList<>();
        for (ListeningSession s : list) {
            if (!s.sessionId.equals(sessionId)) {
                updated.add(s);
            }
        }
        persistListeningSessions(context, scopeKey, updated);
    }

    public static void clearListeningSessions(Context context, String scopeKey) {
        prefs(context).edit().remove(scopeKey).apply();
    }

    private static void persistListeningSessions(Context context, String scopeKey, List<ListeningSession> sessions) {
        try {
            JSONArray arr = new JSONArray();
            for (ListeningSession s : sessions) {
                JSONObject o = new JSONObject();
                o.put("sessionId", s.sessionId);
                o.put("updatedAt", s.updatedAt);
                o.put("lang", s.lang);
                o.put("mode", s.mode);
                o.put("levelIndex", s.levelIndex);
                o.put("title", s.title == null ? "" : s.title);
                o.put("exerciseJson", s.exerciseJson == null ? "" : s.exerciseJson);
                o.put("scoreLabel", s.scoreLabel == null ? "" : s.scoreLabel);
                o.put("correctCount", s.correctCount);
                o.put("totalCount", s.totalCount);
                arr.put(o);
            }
            prefs(context).edit().putString(scopeKey, arr.toString()).apply();
        } catch (Exception ignored) {
        }
    }
}
