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
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Unified app-wide natural human voice player.
 * 1. Replays cached Gemini 2.5 Flash human WAV audio instantaneously (0ms, works offline).
 * 2. Synthesizes expressive human-like voice with natural stress & intonation via GeminiTtsHelper.
 * 3. Automatically falls back to the highest-quality Neural/WaveNet/Studio local Voice with
 *    natural clause pauses when offline or when no API key is set.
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

    /**
     * Speaks text with auto language detection (Japanese vs English) using natural human voice.
     */
    public static void speak(Context context, String text) {
        if (context == null || text == null || text.trim().isEmpty()) return;
        String lang = VocabItem.isJapaneseText(text) ? "ja" : "en";
        speak(context, text, lang, 1.0f);
    }

    /**
     * Speaks text in the specified language ("en" or "ja") at natural conversational speed.
     */
    public static void speak(Context context, String text, String lang) {
        speak(context, text, lang, 1.0f);
    }

    /**
     * Speaks text in the specified language ("en" or "ja") with optional speed multiplier.
     */
    public static void speak(Context context, String text, String lang, float speedRate) {
        if (context == null || text == null || text.trim().isEmpty()) return;
        Context appCtx = context.getApplicationContext();
        String resolvedLang = "ja".equalsIgnoreCase(lang) ? "ja" : "en";
        String clean = "ja".equals(resolvedLang) ? VocabItem.getCleanSpeechText(text) : text.trim();
        if (clean.isEmpty()) return;

        boolean slowStyle = speedRate <= 0.78f;
        float clampedSpeed = Math.max(0.65f, Math.min(1.30f, speedRate));

        stop();
        final int token = REQUEST_TOKEN.incrementAndGet();

        // 1. Instant 0ms playback if already cached on disk
        File cached = GeminiTtsHelper.getCachedSingle(appCtx, clean, resolvedLang, slowStyle);
        if (cached != null) {
            playWavFile(cached, slowStyle ? 0.90f : clampedSpeed, token, appCtx, clean, resolvedLang);
            return;
        }

        // 2. Synthesize natural human voice via Gemini 2.5 Flash TTS
        if (GeminiConfig.hasApiKey(appCtx) && !GeminiTtsHelper.isInRateLimitCooldown()) {
            GeminiTtsHelper.synthesizeSingle(appCtx, clean, resolvedLang, slowStyle, new GeminiTtsHelper.AudioCallback() {
                @Override
                public void onReady(File wavFile) {
                    if (token != REQUEST_TOKEN.get()) return;
                    playWavFile(wavFile, slowStyle ? 0.90f : clampedSpeed, token, appCtx, clean, resolvedLang);
                }

                @Override
                public void onFallbackNeeded(String reason) {
                    if (token != REQUEST_TOKEN.get()) return;
                    speakWithBestLocalNeuralVoice(appCtx, clean, resolvedLang, clampedSpeed, token);
                }
            });
        } else {
            // 3. Best local neural voice fallback (offline or no API key)
            speakWithBestLocalNeuralVoice(appCtx, clean, resolvedLang, clampedSpeed, token);
        }
    }

    public interface StatusCallback {
        void onStatus(String statusText, boolean finished);
    }

    /**
     * Speaks a slow, clear real-word phonics demonstration for an IPA phoneme (e.g. /ɪ/ -> "it, sit, big, milk")
     * using Gemini 2.5 Flash TTS (cached permanently on disk), falling back cleanly to offline local voice.
     */
    public static void speakIpaPhoneme(Context context, String ipaSymbol, String anchorWord, boolean slowStyle) {
        speakIpaPhoneme(context, ipaSymbol, anchorWord, slowStyle, null);
    }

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
        float speed = slowStyle ? 0.82f : 0.95f;

        stop();
        final int token = REQUEST_TOKEN.incrementAndGet();

        // 1. Instant 0ms playback if already saved permanently on disk
        File cached = GeminiTtsHelper.getCachedIpaPhoneme(appCtx, sym, slowStyle);
        if (cached != null) {
            postStatus(statusCallback, "🔊 Đang phát giọng AI (đã lưu): " + demoWords, true);
            playWavFile(cached, speed, token, appCtx, demoWords, "en");
            return;
        }

        // 2. Synthesize clear real-word IPA demo via Gemini 2.5 Flash TTS
        if (GeminiConfig.hasApiKey(appCtx) && !GeminiTtsHelper.isInRateLimitCooldown()) {
            postStatus(statusCallback, "⏳ Đang tạo giọng AI...", false);
            GeminiTtsHelper.synthesizeIpaPhoneme(appCtx, sym, anchorWord, slowStyle, new GeminiTtsHelper.AudioCallback() {
                @Override
                public void onReady(File wavFile) {
                    if (token != REQUEST_TOKEN.get()) return;
                    postStatus(statusCallback, "🔊 Đang phát giọng AI: " + demoWords, true);
                    playWavFile(wavFile, speed, token, appCtx, demoWords, "en");
                }

                @Override
                public void onFallbackNeeded(String reason) {
                    if (token != REQUEST_TOKEN.get()) return;
                    postStatus(statusCallback, "🔊 Đọc giọng máy (" + reason + "): " + demoWords, true);
                    speakWithBestLocalNeuralVoice(appCtx, demoWords, "en", slowStyle ? 0.72f : 0.85f, token);
                }
            });
        } else {
            String reason = !GeminiConfig.hasApiKey(appCtx) ? "chưa có API Key" : "AI đang nghỉ 429";
            postStatus(statusCallback, "🔊 Đọc giọng máy (" + reason + "): " + demoWords, true);
            speakWithBestLocalNeuralVoice(appCtx, demoWords, "en", slowStyle ? 0.72f : 0.85f, token);
        }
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

    /**
     * Silently pre-warms natural human AI audio into disk cache so subsequent playback is instant.
     */
    public static void prefetch(Context context, String text) {
        if (context == null || text == null || text.trim().isEmpty()) return;
        String lang = VocabItem.isJapaneseText(text) ? "ja" : "en";
        String clean = "ja".equals(lang) ? VocabItem.getCleanSpeechText(text) : text.trim();
        GeminiTtsHelper.prefetchSingle(context.getApplicationContext(), clean, lang);
    }

    /**
     * Stops any currently playing voice (both Gemini MediaPlayer and local TTS fallback).
     */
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

    private static void playWavFile(
            File wavFile,
            float speed,
            int token,
            Context appCtx,
            String fallbackText,
            String lang
    ) {
        MAIN_HANDLER.post(() -> {
            if (token != REQUEST_TOKEN.get()) return;
            stopPlaybackInternal();
            try {
                MediaPlayer mp = new MediaPlayer();
                mp.setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build());
                mp.setDataSource(wavFile.getAbsolutePath());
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
            // Slightly relaxed pace & natural warm pitch reduces robotic flatness
            float localRate = Math.max(0.65f, Math.min(1.15f, speed * 0.90f));
            fallbackTts.setSpeechRate(localRate);
            fallbackTts.setPitch(1.02f);

            // Split long sentences on natural clause punctuation for smoother human-like pauses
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
                // IMPORTANT: Exclude network-required Google TTS voices — they frequently fail silently on Xiaomi/HyperOS!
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
