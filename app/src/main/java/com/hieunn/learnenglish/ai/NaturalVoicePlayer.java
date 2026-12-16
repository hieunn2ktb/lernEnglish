package com.hieunn.learnenglish.ai;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;
import android.widget.Toast;

import com.hieunn.learnenglish.VocabItem;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Unified app-wide natural human voice player with 2-tier human audio:
 * - Single English words & IPA word demos / minimal pairs:
 *     1. Instant 0ms / ~0.3s real native studio MP3 via HumanDictionaryAudioHelper (free, no 429, saved permanently!)
 *     2. Fallback to Gemini 2.5 Flash TTS (32s timeout, saved permanently)
 * - Full English/Japanese sentences:
 *     1. Instant 0ms permanently saved Gemini 2.5 Flash TTS WAV
 *     2. Live Gemini 2.5 Flash TTS (32s timeout, saved permanently)
 * - Offline / unavailable fallback:
 *     Best local offline voice on device (excludes silent HyperOS network voices).
 */
public class NaturalVoicePlayer {

    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    private static final AtomicInteger REQUEST_TOKEN = new AtomicInteger(0);

    private static MediaPlayer mediaPlayer;
    private static TextToSpeech fallbackTts;
    private static boolean fallbackTtsReady = false;
    private static boolean fallbackTtsInitializing = false;
    private static Voice bestEnVoice;
    private static Voice bestJaVoice;

    private static PendingLocalSpeak pendingLocalSpeak;

    public interface StatusCallback {
        void onStatus(String statusText, boolean finished);
    }

    private static class PendingLocalSpeak {
        final String text;
        final String lang;
        final float rate;
        final int token;

        PendingLocalSpeak(String text, String lang, float rate, int token) {
            this.text = text;
            this.lang = lang;
            this.rate = rate;
            this.token = token;
        }
    }

    public static void speak(Context context, String text) {
        if (context == null || text == null || text.trim().isEmpty()) return;
        String lang = VocabItem.isJapaneseText(text) ? "ja" : "en";
        speak(context, text, lang, 1.0f);
    }

    public static void speak(Context context, String text, String lang) {
        speak(context, text, lang, 1.0f);
    }

    public static void speak(Context context, String text, String lang, float speedRate) {
        if (context == null || text == null || text.trim().isEmpty()) return;
        Context appCtx = context.getApplicationContext();
        warnIfMediaMuted(appCtx);

        String resolvedLang = "ja".equalsIgnoreCase(lang) ? "ja" : "en";
        String clean = "ja".equals(resolvedLang) ? VocabItem.getCleanSpeechText(text) : text.trim();
        if (clean.isEmpty()) return;

        boolean slowStyle = speedRate <= 0.78f;
        float clampedSpeed = Math.max(0.65f, Math.min(1.30f, speedRate));

        stop();
        final int token = REQUEST_TOKEN.incrementAndGet();

        // FAST PATH A: Single English word -> real native studio MP3 (~0.3s, 0ms when cached, zero 429!)
        if ("en".equals(resolvedLang)) {
            String singleWord = HumanDictionaryAudioHelper.normalizeSingleEnglishWord(clean);
            if (singleWord != null) {
                File cachedMp3 = HumanDictionaryAudioHelper.getCachedMp3(appCtx, singleWord);
                if (cachedMp3 != null) {
                    playAudioFile(cachedMp3, clampedSpeed, token, appCtx, clean, resolvedLang);
                    return;
                }
                HumanDictionaryAudioHelper.fetchWordAudio(appCtx, singleWord, new HumanDictionaryAudioHelper.WordAudioCallback() {
                    @Override
                    public void onReady(File mp3File) {
                        if (token != REQUEST_TOKEN.get()) return;
                        playAudioFile(mp3File, clampedSpeed, token, appCtx, clean, resolvedLang);
                    }

                    @Override
                    public void onNotFound() {
                        if (token != REQUEST_TOKEN.get()) return;
                        speakViaGeminiOrLocal(appCtx, clean, resolvedLang, slowStyle, clampedSpeed, token);
                    }
                });
                return;
            }

            // FAST PATH B: Short 2-word minimal pair like "sit, seat" -> play both real studio MP3s sequentially!
            List<String> pairWords = parseShortWordList(clean);
            if (pairWords != null) {
                HumanDictionaryAudioHelper.fetchWordSequence(appCtx, pairWords, new HumanDictionaryAudioHelper.SequenceAudioCallback() {
                    @Override
                    public void onReady(List<File> mp3Files) {
                        if (token != REQUEST_TOKEN.get()) return;
                        playAudioSequence(mp3Files, 0, clampedSpeed, 300L, token, appCtx, clean, resolvedLang);
                    }

                    @Override
                    public void onIncomplete() {
                        if (token != REQUEST_TOKEN.get()) return;
                        speakViaGeminiOrLocal(appCtx, clean, resolvedLang, slowStyle, clampedSpeed, token);
                    }
                });
                return;
            }
        }

        // Full sentences & Japanese -> Gemini 2.5 Flash TTS (cached permanently) -> local offline fallback
        speakViaGeminiOrLocal(appCtx, clean, resolvedLang, slowStyle, clampedSpeed, token);
    }

    private static List<String> parseShortWordList(String clean) {
        if (clean == null || !clean.contains(",")) return null;
        String[] parts = clean.split(",");
        if (parts.length < 2 || parts.length > 4) return null;
        List<String> out = new ArrayList<>();
        for (String p : parts) {
            String nw = HumanDictionaryAudioHelper.normalizeSingleEnglishWord(p);
            if (nw == null) return null;
            out.add(nw);
        }
        return out;
    }

    private static void speakViaGeminiOrLocal(
            Context appCtx,
            String clean,
            String resolvedLang,
            boolean slowStyle,
            float clampedSpeed,
            int token
    ) {
        File cached = GeminiTtsHelper.getCachedSingle(appCtx, clean, resolvedLang, slowStyle);
        if (cached != null) {
            playAudioFile(cached, slowStyle ? 0.90f : clampedSpeed, token, appCtx, clean, resolvedLang);
            return;
        }

        if (GeminiConfig.hasApiKey(appCtx) && !GeminiTtsHelper.isInRateLimitCooldown()) {
            GeminiTtsHelper.synthesizeSingle(appCtx, clean, resolvedLang, slowStyle, new GeminiTtsHelper.AudioCallback() {
                @Override
                public void onReady(File wavFile) {
                    if (token != REQUEST_TOKEN.get()) return;
                    playAudioFile(wavFile, slowStyle ? 0.90f : clampedSpeed, token, appCtx, clean, resolvedLang);
                }

                @Override
                public void onFallbackNeeded(String reason) {
                    if (token != REQUEST_TOKEN.get()) return;
                    speakWithBestLocalNeuralVoice(appCtx, clean, resolvedLang, clampedSpeed, token);
                }
            });
        } else {
            speakWithBestLocalNeuralVoice(appCtx, clean, resolvedLang, clampedSpeed, token);
        }
    }

    public static void speakIpaPhoneme(Context context, String ipaSymbol, String anchorWord, boolean slowStyle) {
        speakIpaPhoneme(context, ipaSymbol, anchorWord, slowStyle, null);
    }

    /**
     * Speaks a crystal-clear native studio human demonstration for an IPA phoneme (e.g. /ɪ/ -> "it • sit • big • milk")
     * using real native studio MP3 recordings (~0.3s, zero Gemini 429, cached permanently),
     * falling back to Gemini 2.5 Flash TTS -> offline local voice if needed.
     */
    public static void speakIpaPhoneme(
            Context context,
            String ipaSymbol,
            String anchorWord,
            boolean slowStyle,
            StatusCallback statusCallback
    ) {
        if (context == null || ipaSymbol == null || ipaSymbol.trim().isEmpty()) return;
        Context appCtx = context.getApplicationContext();
        warnIfMediaMuted(appCtx);

        String sym = ipaSymbol.trim();
        String demoWords = GeminiTtsHelper.getIpaDemoWords(sym, anchorWord);
        List<String> wordList = Arrays.asList(demoWords.split("\\s*,\\s*"));
        String prettyLabel = demoWords.replace(", ", " • ");
        float speed = slowStyle ? 0.80f : 0.96f;
        long gapMs = slowStyle ? 420L : 260L;

        stop();
        final int token = REQUEST_TOKEN.incrementAndGet();

        // Check if all studio MP3s are already cached locally (0ms instant!)
        List<File> allCachedMp3 = new ArrayList<>();
        for (String w : wordList) {
            File f = HumanDictionaryAudioHelper.getCachedMp3(appCtx, w);
            if (f != null) allCachedMp3.add(f);
        }
        if (allCachedMp3.size() == wordList.size() && !allCachedMp3.isEmpty()) {
            postStatus(statusCallback, "🔊 Giọng người thật phòng thu (đã lưu): " + prettyLabel, true);
            playAudioSequence(allCachedMp3, 0, speed, gapMs, token, appCtx, demoWords, "en");
            return;
        }

        // Fetch real native studio MP3s (~0.3-0.6s, free, zero 429!)
        postStatus(statusCallback, "⏳ Đang tải giọng người thật phòng thu...", false);
        HumanDictionaryAudioHelper.fetchWordSequence(appCtx, wordList, new HumanDictionaryAudioHelper.SequenceAudioCallback() {
            @Override
            public void onReady(List<File> mp3Files) {
                if (token != REQUEST_TOKEN.get()) return;
                postStatus(statusCallback, "🔊 Giọng người thật phòng thu: " + prettyLabel, true);
                playAudioSequence(mp3Files, 0, speed, gapMs, token, appCtx, demoWords, "en");
            }

            @Override
            public void onIncomplete() {
                if (token != REQUEST_TOKEN.get()) return;
                // Fallback to Gemini 2.5 Flash TTS (32s timeout) -> offline local voice
                File cachedGemini = GeminiTtsHelper.getCachedIpaPhoneme(appCtx, sym, slowStyle);
                if (cachedGemini != null) {
                    postStatus(statusCallback, "🔊 Giọng AI Gemini (đã lưu): " + prettyLabel, true);
                    playAudioFile(cachedGemini, speed, token, appCtx, demoWords, "en");
                    return;
                }
                if (GeminiConfig.hasApiKey(appCtx) && !GeminiTtsHelper.isInRateLimitCooldown()) {
                    postStatus(statusCallback, "⏳ Đang tạo giọng AI Gemini...", false);
                    GeminiTtsHelper.synthesizeIpaPhoneme(appCtx, sym, anchorWord, slowStyle, new GeminiTtsHelper.AudioCallback() {
                        @Override
                        public void onReady(File wavFile) {
                            if (token != REQUEST_TOKEN.get()) return;
                            postStatus(statusCallback, "🔊 Giọng AI Gemini: " + prettyLabel, true);
                            playAudioFile(wavFile, speed, token, appCtx, demoWords, "en");
                        }

                        @Override
                        public void onFallbackNeeded(String reason) {
                            if (token != REQUEST_TOKEN.get()) return;
                            postStatus(statusCallback, "🔊 Giọng máy (" + reason + "): " + prettyLabel, true);
                            speakWithBestLocalNeuralVoice(appCtx, demoWords, "en", slowStyle ? 0.72f : 0.85f, token);
                        }
                    });
                } else {
                    postStatus(statusCallback, "🔊 Giọng máy (offline): " + prettyLabel, true);
                    speakWithBestLocalNeuralVoice(appCtx, demoWords, "en", slowStyle ? 0.72f : 0.85f, token);
                }
            }
        });
    }

    private static void postStatus(StatusCallback cb, String text, boolean finished) {
        if (cb == null) return;
        MAIN_HANDLER.post(() -> cb.onStatus(text, finished));
    }

    private static void warnIfMediaMuted(Context appCtx) {
        try {
            AudioManager am = (AudioManager) appCtx.getSystemService(Context.AUDIO_SERVICE);
            if (am != null && am.getStreamVolume(AudioManager.STREAM_MUSIC) == 0) {
                MAIN_HANDLER.post(() -> Toast.makeText(appCtx,
                        "🔇 Âm lượng đa phương tiện đang ở mức 0%! Hãy bấm nút tăng âm lượng.",
                        Toast.LENGTH_SHORT).show());
            }
        } catch (Exception ignored) {
        }
    }

    public static void prefetch(Context context, String text) {
        if (context == null || text == null || text.trim().isEmpty()) return;
        Context appCtx = context.getApplicationContext();
        String lang = VocabItem.isJapaneseText(text) ? "ja" : "en";
        String clean = "ja".equals(lang) ? VocabItem.getCleanSpeechText(text) : text.trim();
        if ("en".equals(lang)) {
            String singleWord = HumanDictionaryAudioHelper.normalizeSingleEnglishWord(clean);
            if (singleWord != null) {
                HumanDictionaryAudioHelper.fetchWordAudio(appCtx, singleWord, null);
                return;
            }
        }
        GeminiTtsHelper.prefetchSingle(appCtx, clean, lang);
    }

    public static void stop() {
        REQUEST_TOKEN.incrementAndGet();
        pendingLocalSpeak = null;
        MAIN_HANDLER.post(NaturalVoicePlayer::stopPlaybackInternal);
    }

    private static void stopPlaybackInternal() {
        if (mediaPlayer != null) {
            try {
                if (mediaPlayer.isPlaying()) {
                    mediaPlayer.stop();
                }
            } catch (Exception ignored) {
            }
            try {
                mediaPlayer.release();
            } catch (Exception ignored) {
            }
            mediaPlayer = null;
        }
        if (fallbackTts != null) {
            try {
                fallbackTts.stop();
            } catch (Exception ignored) {
            }
        }
    }

    private static void playAudioFile(
            File audioFile,
            float speed,
            int token,
            Context appCtx,
            String fallbackText,
            String lang
    ) {
        List<File> single = new ArrayList<>();
        single.add(audioFile);
        playAudioSequence(single, 0, speed, 0L, token, appCtx, fallbackText, lang);
    }

    private static void playAudioSequence(
            List<File> files,
            int index,
            float speed,
            long gapMs,
            int token,
            Context appCtx,
            String fallbackText,
            String lang
    ) {
        if (files == null || index >= files.size()) return;
        File currentFile = files.get(index);
        MAIN_HANDLER.post(() -> {
            if (token != REQUEST_TOKEN.get()) return;
            stopPlaybackInternal();
            try {
                MediaPlayer mp = new MediaPlayer();
                mp.setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build());
                mp.setDataSource(currentFile.getAbsolutePath());
                mp.setOnPreparedListener(player -> {
                    if (token != REQUEST_TOKEN.get()) {
                        try { player.release(); } catch (Exception ignored) {}
                        return;
                    }
                    try {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && Math.abs(speed - 1.0f) > 0.04f) {
                            PlaybackParams params = player.getPlaybackParams();
                            params.setSpeed(speed);
                            player.setPlaybackParams(params);
                        }
                        player.start();
                    } catch (Exception e) {
                        try { player.start(); } catch (Exception ignored) {}
                    }
                });
                mp.setOnCompletionListener(player -> {
                    if (mediaPlayer == player) {
                        mediaPlayer = null;
                    }
                    try { player.release(); } catch (Exception ignored) {}
                    if (token == REQUEST_TOKEN.get() && index + 1 < files.size()) {
                        MAIN_HANDLER.postDelayed(() ->
                                playAudioSequence(files, index + 1, speed, gapMs, token, appCtx, fallbackText, lang),
                                gapMs);
                    }
                });
                mp.setOnErrorListener((player, what, extra) -> {
                    if (mediaPlayer == player) {
                        mediaPlayer = null;
                    }
                    try { player.release(); } catch (Exception ignored) {}
                    if (token == REQUEST_TOKEN.get()) {
                        speakWithBestLocalNeuralVoice(appCtx, fallbackText, lang, speed, token);
                    }
                    return true;
                });
                mediaPlayer = mp;
                mp.prepareAsync();
            } catch (Exception e) {
                speakWithBestLocalNeuralVoice(appCtx, fallbackText, lang, speed, token);
            }
        });
    }

    private static void speakWithBestLocalNeuralVoice(
            Context appCtx,
            String text,
            String lang,
            float speed,
            int token
    ) {
        MAIN_HANDLER.post(() -> {
            if (token != REQUEST_TOKEN.get()) return;

            if (fallbackTts != null && fallbackTtsReady) {
                dispatchLocalUtterance(text, lang, speed, token);
                return;
            }

            pendingLocalSpeak = new PendingLocalSpeak(text, lang, speed, token);
            if (fallbackTtsInitializing) return;

            fallbackTtsInitializing = true;
            fallbackTts = new TextToSpeech(appCtx, status -> MAIN_HANDLER.post(() -> {
                fallbackTtsInitializing = false;
                if (status == TextToSpeech.SUCCESS && fallbackTts != null) {
                    fallbackTtsReady = true;
                    bestEnVoice = findBestVoice(fallbackTts, "en");
                    bestJaVoice = findBestVoice(fallbackTts, "ja");
                    PendingLocalSpeak p = pendingLocalSpeak;
                    pendingLocalSpeak = null;
                    if (p != null && p.token == REQUEST_TOKEN.get()) {
                        dispatchLocalUtterance(p.text, p.lang, p.rate, p.token);
                    }
                }
            }));
        });
    }

    private static void dispatchLocalUtterance(String text, String lang, float speed, int token) {
        if (fallbackTts == null || !fallbackTtsReady || token != REQUEST_TOKEN.get()) return;
        try {
            Voice preferred = "ja".equals(lang) ? bestJaVoice : bestEnVoice;
            if (preferred != null) {
                int vRes = fallbackTts.setVoice(preferred);
                if (vRes != TextToSpeech.SUCCESS) {
                    fallbackTts.setLanguage("ja".equals(lang) ? Locale.JAPANESE : Locale.US);
                }
            } else {
                fallbackTts.setLanguage("ja".equals(lang) ? Locale.JAPANESE : Locale.US);
            }
            float localRate = Math.max(0.65f, Math.min(1.15f, speed * 0.90f));
            fallbackTts.setSpeechRate(localRate);
            fallbackTts.setPitch(1.02f);

            String[] clauses = text.split("(?<=[,;:.!?—])\\s+");
            if (clauses.length <= 1) {
                int speakRes = fallbackTts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "nat_local_" + token);
                if (speakRes == TextToSpeech.ERROR) {
                    fallbackTts.setLanguage("ja".equals(lang) ? Locale.JAPANESE : Locale.US);
                    fallbackTts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "nat_local_retry_" + token);
                }
            } else {
                for (int i = 0; i < clauses.length; i++) {
                    String part = clauses[i].trim();
                    if (part.isEmpty()) continue;
                    int mode = (i == 0) ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD;
                    fallbackTts.speak(part, mode, null, "nat_local_" + token + "_" + i);
                    if (i < clauses.length - 1) {
                        long pauseMs = (part.endsWith(".") || part.endsWith("?") || part.endsWith("!")) ? 260L : 180L;
                        fallbackTts.playSilentUtterance(pauseMs, TextToSpeech.QUEUE_ADD, "nat_sil_" + token + "_" + i);
                    }
                }
            }
        } catch (Exception ignored) {
        }
    }

    private static Voice findBestVoice(TextToSpeech tts, String targetLang) {
        try {
            Set<Voice> voices = tts.getVoices();
            if (voices == null || voices.isEmpty()) return null;
            List<Voice> candidates = new ArrayList<>();
            for (Voice v : voices) {
                if (v == null || v.getLocale() == null) continue;
                if (!targetLang.equalsIgnoreCase(v.getLocale().getLanguage())) continue;
                if (v.getFeatures() != null && v.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)) {
                    continue;
                }
                String name = v.getName() == null ? "" : v.getName().toLowerCase(Locale.US);
                if (v.isNetworkConnectionRequired() || name.contains("network")) {
                    continue;
                }
                candidates.add(v);
            }
            if (candidates.isEmpty()) return null;
            candidates.sort((a, b) -> Integer.compare(scoreVoice(b, targetLang), scoreVoice(a, targetLang)));
            return candidates.get(0);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static int scoreVoice(Voice v, String targetLang) {
        int score = v.getQuality();
        String name = v.getName() == null ? "" : v.getName().toLowerCase(Locale.US);
        String country = v.getLocale() == null ? "" : v.getLocale().getCountry();
        if ("en".equals(targetLang) && "US".equalsIgnoreCase(country)) score += 60;
        if ("ja".equals(targetLang) && "JP".equalsIgnoreCase(country)) score += 60;
        if (name.contains("local")) score += 40;
        if (v.getLatency() <= Voice.LATENCY_NORMAL) score += 20;
        return score;
    }
}
