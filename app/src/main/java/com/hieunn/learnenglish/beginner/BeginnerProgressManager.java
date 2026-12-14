package com.hieunn.learnenglish.beginner;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Persists learner progress across the entire 3-Stage Beginner English Ecosystem:
 * Stage 1: 44 IPA sounds, 360 basic topic words (goal 300-500), 12 simple patterns
 * Stage 2: 36 short-sentence shadowing exercises & beginner listening resources
 * Stage 3: English-subtitled cartoon/movie milestones
 */
public class BeginnerProgressManager {

    private static final String PREF_NAME = "beginner_ecosystem_prefs";
    private static final String KEY_IPA_MASTERED = "ipa_mastered_set";
    private static final String KEY_VOCAB_LEARNED = "basic_vocab_learned_set";
    private static final String KEY_PATTERNS_DONE = "patterns_done_set";
    private static final String KEY_SHADOWING_DONE = "shadowing_done_set";
    private static final String KEY_MILESTONES_DONE = "milestones_done_set";

    public static final int TOTAL_IPA = 44;
    public static final int TOTAL_BASIC_VOCAB = 360;
    public static final int TOTAL_PATTERNS = 12;
    public static final int TOTAL_SHADOWING = 36;

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    private static Set<String> getSet(Context context, String key) {
        Set<String> stored = prefs(context).getStringSet(key, null);
        return stored == null ? new HashSet<>() : new HashSet<>(stored);
    }

    private static void saveSet(Context context, String key, Set<String> set) {
        prefs(context).edit().putStringSet(key, new HashSet<>(set)).apply();
    }

    // ---- IPA (44 sounds) ----
    public static boolean isIpaMastered(Context context, String symbol) {
        return symbol != null && getSet(context, KEY_IPA_MASTERED).contains(symbol.trim());
    }

    public static boolean toggleIpaMastered(Context context, String symbol) {
        if (symbol == null || symbol.trim().isEmpty()) return false;
        Set<String> set = getSet(context, KEY_IPA_MASTERED);
        String k = symbol.trim();
        boolean now;
        if (set.contains(k)) {
            set.remove(k);
            now = false;
        } else {
            set.add(k);
            now = true;
        }
        saveSet(context, KEY_IPA_MASTERED, set);
        return now;
    }

    public static int getIpaMasteredCount(Context context) {
        return getSet(context, KEY_IPA_MASTERED).size();
    }

    // ---- Basic Topic Vocab (360 words) ----
    public static boolean isBasicWordLearned(Context context, String word) {
        return word != null && getSet(context, KEY_VOCAB_LEARNED).contains(word.trim().toLowerCase(Locale.US));
    }

    public static void markBasicWordLearned(Context context, String word, boolean learned) {
        if (word == null || word.trim().isEmpty()) return;
        Set<String> set = getSet(context, KEY_VOCAB_LEARNED);
        String k = word.trim().toLowerCase(Locale.US);
        if (learned) set.add(k);
        else set.remove(k);
        saveSet(context, KEY_VOCAB_LEARNED, set);
    }

    public static boolean toggleBasicWordLearned(Context context, String word) {
        boolean next = !isBasicWordLearned(context, word);
        markBasicWordLearned(context, word, next);
        return next;
    }

    public static int getBasicVocabLearnedCount(Context context) {
        return getSet(context, KEY_VOCAB_LEARNED).size();
    }

    // ---- Simple Patterns (12 patterns) ----
    public static boolean isPatternDone(Context context, String patternId) {
        return patternId != null && getSet(context, KEY_PATTERNS_DONE).contains(patternId);
    }

    public static void markPatternDone(Context context, String patternId) {
        if (patternId == null || patternId.trim().isEmpty()) return;
        Set<String> set = getSet(context, KEY_PATTERNS_DONE);
        set.add(patternId.trim());
        saveSet(context, KEY_PATTERNS_DONE, set);
    }

    public static int getPatternsDoneCount(Context context) {
        return getSet(context, KEY_PATTERNS_DONE).size();
    }

    // ---- Stage 2 Shadowing (36 short sentences) ----
    public static boolean isShadowingDone(Context context, String sentenceEn) {
        return sentenceEn != null && getSet(context, KEY_SHADOWING_DONE).contains(sentenceEn.trim().toLowerCase(Locale.US));
    }

    public static void markShadowingDone(Context context, String sentenceEn) {
        if (sentenceEn == null || sentenceEn.trim().isEmpty()) return;
        Set<String> set = getSet(context, KEY_SHADOWING_DONE);
        set.add(sentenceEn.trim().toLowerCase(Locale.US));
        saveSet(context, KEY_SHADOWING_DONE, set);
    }

    public static int getShadowingDoneCount(Context context) {
        return getSet(context, KEY_SHADOWING_DONE).size();
    }

    // ---- Stage 2 & Stage 3 Resource / Movie Milestones ----
    public static boolean isMilestoneDone(Context context, String id) {
        return id != null && getSet(context, KEY_MILESTONES_DONE).contains(id);
    }

    public static boolean toggleMilestoneDone(Context context, String id) {
        if (id == null || id.trim().isEmpty()) return false;
        Set<String> set = getSet(context, KEY_MILESTONES_DONE);
        boolean now;
        if (set.contains(id)) {
            set.remove(id);
            now = false;
        } else {
            set.add(id);
            now = true;
        }
        saveSet(context, KEY_MILESTONES_DONE, set);
        return now;
    }

    public static int getStage1Percent(Context context) {
        float ipa = Math.min(1f, getIpaMasteredCount(context) / (float) TOTAL_IPA);
        float vocab = Math.min(1f, getBasicVocabLearnedCount(context) / (float) TOTAL_BASIC_VOCAB);
        float pat = Math.min(1f, getPatternsDoneCount(context) / (float) TOTAL_PATTERNS);
        return Math.round(((ipa + vocab + pat) / 3f) * 100f);
    }

    public static int getOverallPercent(Context context) {
        float s1 = getStage1Percent(context) / 100f;
        float s2 = Math.min(1f, getShadowingDoneCount(context) / (float) TOTAL_SHADOWING);
        float s3 = Math.min(1f, getSet(context, KEY_MILESTONES_DONE).size() / 6f);
        return Math.round((s1 * 0.65f + s2 * 0.25f + s3 * 0.10f) * 100f);
    }
}
