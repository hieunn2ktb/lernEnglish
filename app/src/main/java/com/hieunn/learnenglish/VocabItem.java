package com.hieunn.learnenglish;

import android.content.Context;
import android.text.InputFilter;
import android.widget.EditText;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class VocabItem {
    private String englishWord;
    private String vietnameseMeaning;
    private String phonetic;
    private String wordType;

    public VocabItem(String englishWord, String vietnameseMeaning, String phonetic, String wordType) {
        this.englishWord = englishWord;
        this.vietnameseMeaning = vietnameseMeaning;
        this.phonetic = phonetic;
        this.wordType = wordType;
    }

    public String getEnglishWord() {
        return englishWord;
    }

    public String getVietnameseMeaning() {
        return vietnameseMeaning;
    }

    public String getPhonetic() {
        return phonetic;
    }

    public String getWordType() {
        return wordType;
    }

    public boolean isJapanese() {
        return isJapaneseText(englishWord);
    }

    public static boolean isJapaneseChar(char c) {
        return (c >= 0x3040 && c <= 0x309F)      // Hiragana
                || (c >= 0x30A0 && c <= 0x30FF)  // Katakana
                || (c >= 0x4E00 && c <= 0x9FAF)  // CJK Kanji
                || (c >= 0xFF65 && c <= 0xFF9F)  // Halfwidth Katakana
                || (c >= 0x3001 && c <= 0x303F); // CJK / Japanese punctuation
    }

    public static boolean isJapaneseText(String text) {
        if (text == null) return false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            // Hiragana: 0x3040-0x309F, Katakana: 0x30A0-0x30FF, CJK Kanji: 0x4E00-0x9FAF
            if ((c >= 0x3040 && c <= 0x309F) || (c >= 0x30A0 && c <= 0x30FF) || (c >= 0x4E00 && c <= 0x9FAF)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Attaches an InputFilter to block Japanese characters whenever English-only mode is active.
     * Japanese mode remains completely unaffected.
     */
    public static void attachEnglishOnlyFilter(EditText editText, BooleanSupplier isEnglishOnlyMode) {
        if (editText == null) return;
        final long[] lastToastMs = {0L};
        InputFilter blockJapaneseFilter = (source, start, end, dest, dstart, dend) -> {
            if (isEnglishOnlyMode != null && !isEnglishOnlyMode.getAsBoolean()) {
                return null;
            }
            StringBuilder kept = null;
            for (int i = start; i < end; i++) {
                char c = source.charAt(i);
                if (isJapaneseChar(c)) {
                    if (kept == null) {
                        kept = new StringBuilder();
                        kept.append(source, start, i);
                    }
                } else if (kept != null) {
                    kept.append(c);
                }
            }
            if (kept != null) {
                long now = System.currentTimeMillis();
                if (now - lastToastMs[0] > 1800) {
                    lastToastMs[0] = now;
                    Context ctx = editText.getContext();
                    if (ctx != null) {
                        Toast.makeText(ctx, "Phần Tiếng Anh không hỗ trợ nhập tiếng Nhật", Toast.LENGTH_SHORT).show();
                    }
                }
                return kept.toString();
            }
            return null;
        };

        InputFilter[] existing = editText.getFilters();
        List<InputFilter> updated = new ArrayList<>();
        if (existing != null) {
            updated.addAll(Arrays.asList(existing));
        }
        updated.add(blockJapaneseFilter);
        editText.setFilters(updated.toArray(new InputFilter[0]));
    }

    public static String getCleanSpeechText(String word) {
        if (word == null) return "";
        String clean = word.replaceAll("【[^】]*】", "").trim();
        int parenIdx = clean.indexOf('(');
        if (parenIdx > 0) {
            clean = clean.substring(0, parenIdx).trim();
        }
        int fullParenIdx = clean.indexOf('（');
        if (fullParenIdx > 0) {
            clean = clean.substring(0, fullParenIdx).trim();
        }
        return clean;
    }

    public static String normalizeText(String s) {
        if (s == null) return "";
        return s.replace('\u3000', ' ')
                .replace('’', '\'')
                .replace('‘', '\'')
                .replace('`', '\'')
                .replace('“', '"')
                .replace('”', '"')
                .replace('–', '-')
                .replace('—', '-')
                .replace('？', '?')
                .replace('！', '!')
                .replace('：', ':')
                .replace('；', ';')
                .replace('，', ',')
                .replace('、', ',')
                .replace('。', '.')
                .replace('．', '.')
                .replace('～', '~')
                .replace('〜', '~')
                .replace('〰', '~')
                .replace('＊', '*')
                .replace('／', '/')
                .replace('（', '(')
                .replace('）', ')')
                .replace('［', '[')
                .replace('］', ']')
                .replace('【', '[')
                .replace('】', ']')
                .replace('《', '<')
                .replace('》', '>')
                .replace('「', '"')
                .replace('」', '"')
                .replace('『', '"')
                .replace('』', '"')
                .replaceAll("\\s+", " ")
                .trim();
    }

    public static String stripPunctuation(String s) {
        if (s == null) return "";
        return s.replaceAll("[.。、,!?:;~～〜*＊？！：；，．・…'\"`\\p{Punct}]+$", "")
                .replaceAll("^[.。、,!?:;~～〜*＊？！：；，．・…'\"`\\p{Punct}]+", "")
                .trim();
    }

    public static String stripAllPunctuation(String s) {
        if (s == null) return "";
        return s.replaceAll("[.。、,!?:;~～〜*＊？！：；，．・…'\"`\\^\\-_/\\\\|()\\[\\]{}（）［］【】《》「」『』\\p{Punct}]+", "")
                .replaceAll("\\s+", " ")
                .trim();
    }

    public static String stripSymbols(String s) {
        if (s == null) return "";
        return s.replace("~", "").replace("～", "").replace("〜", "")
                .replace("*", "").replace("＊", "")
                .replace("?", "").replace("？", "")
                .replace("!", "").replace("！", "")
                .replace(".", "").replace("。", "")
                .trim();
    }

    public static String stripKanji(String s) {
        if (s == null) return "";
        return s.replaceAll("[\\u4E00-\\u9FAF]", "");
    }

    public static String removeAllBracketsAndParens(String s) {
        if (s == null) return "";
        String prev = null;
        String curr = s;
        while (!curr.equals(prev)) {
            prev = curr;
            curr = curr.replaceAll("\\([^()]*\\)|（[^（）]*）|\\[[^\\[\\]]*\\]|［[^［］]*］|【[^【】]*】|《[^《》]*》", "");
        }
        return curr;
    }

    public static List<String> extractAllBracketContents(String s) {
        List<String> contents = new ArrayList<>();
        if (s == null) return contents;
        Pattern pattern = Pattern.compile("[\\(（\\[［【《]([^\\(（\\)）\\[\\]［］【】《》]+)[\\)）\\]］】》]");
        String working = s;
        while (true) {
            Matcher m = pattern.matcher(working);
            boolean found = false;
            while (m.find()) {
                found = true;
                contents.add(m.group(1).trim());
            }
            if (!found) break;
            working = pattern.matcher(working).replaceAll(" ");
        }
        return contents;
    }

    public static Set<String> getCandidates(String expected, String phonetic) {
        Set<String> candidates = new HashSet<>();
        String exp = normalizeText(expected);
        if (exp.isEmpty()) return candidates;

        candidates.add(exp);

        // 1. Completely stripped of all brackets & parentheses
        String noParensAll = removeAllBracketsAndParens(exp).replaceAll("\\s+", " ").trim();
        if (!noParensAll.isEmpty()) {
            candidates.add(noParensAll);
            // Strip na: 「な」, ［な］, [な]
            String noNa = noParensAll.replaceAll("[「［\\[]な[」］\\]]", "").trim();
            if (!noNa.isEmpty()) candidates.add(noNa);
        }

        // 2. Keep content inside brackets but remove bracket delimiters: [おねがいします] -> おねがいします
        String delimitersRemoved = exp.replaceAll("[\\(\\)（）\\[\\]［］【】《》「」『』]", "").replaceAll("\\s+", " ").trim();
        if (!delimitersRemoved.isEmpty()) {
            candidates.add(delimitersRemoved);
        }

        // 3. Without group indicators 【...】 and 《...》
        String noGroups = exp.replaceAll("【[^】]*】|《[^》]*》", "").trim();
        candidates.add(noGroups);
        String noGroupsNoParens = removeAllBracketsAndParens(noGroups).trim();
        if (!noGroupsNoParens.isEmpty()) {
            candidates.add(noGroupsNoParens);
            String noNa = noGroupsNoParens.replaceAll("[「［\\[]な[」］\\]]", "").trim();
            if (!noNa.isEmpty()) candidates.add(noNa);
        }

        // 4. Extract all inside brackets / parentheses
        List<String> contents = extractAllBracketContents(exp);
        for (String c : contents) {
            if (c.matches("^[ⅠⅡⅢIVX0-9]+$")) continue;
            candidates.add(c);
            String cClean = c.replaceAll("【[^】]*】|《[^》]*》", "").trim();
            if (!cClean.isEmpty()) candidates.add(cClean);
            for (String sub : c.split("[/,、/／]")) {
                sub = sub.trim();
                if (!sub.isEmpty() && !sub.matches("^[ⅠⅡⅢIVX0-9]+$")) {
                    candidates.add(sub);
                }
            }
        }

        // 5. Without Kanji
        String noKanji = stripKanji(exp);
        noKanji = removeAllBracketsAndParens(noKanji).replaceAll("\\s+", " ").trim();
        if (!noKanji.isEmpty()) {
            candidates.add(noKanji);
        }

        // 6. Phonetic (Romaji)
        if (phonetic != null && !phonetic.trim().isEmpty()) {
            String ph = normalizeText(phonetic);
            if (!ph.isEmpty()) {
                candidates.add(ph);
                candidates.add(ph.replace("-", ""));
                candidates.add(stripSymbols(ph));
                String phNoBrackets = removeAllBracketsAndParens(ph).trim();
                if (!phNoBrackets.isEmpty()) {
                    candidates.add(phNoBrackets);
                    candidates.add(stripSymbols(phNoBrackets));
                }
                String phDelimsRemoved = ph.replaceAll("[\\(\\)（）\\[\\]［］【】《》「」『』]", "").trim();
                if (!phDelimsRemoved.isEmpty()) {
                    candidates.add(phDelimsRemoved);
                    candidates.add(stripSymbols(phDelimsRemoved));
                }
            }
        }

        // Expand with Hiragana <-> Katakana equivalents
        for (String c : new HashSet<>(candidates)) {
            String kata = RomajiHelper.hiraganaToKatakana(c);
            if (!kata.equals(c)) candidates.add(kata);
            String hira = RomajiHelper.katakanaToHiragana(c);
            if (!hira.equals(c)) candidates.add(hira);
        }

        // Expand with punctuation/symbol stripped variants
        Set<String> allCandidates = new HashSet<>(candidates);
        for (String c : candidates) {
            allCandidates.add(stripPunctuation(c));
            allCandidates.add(stripSymbols(c));
            allCandidates.add(stripPunctuation(stripSymbols(c)));
            allCandidates.add(stripAllPunctuation(c));
        }

        return allCandidates;
    }

    public static boolean isAnswerMatching(String input, String expected, String phonetic) {
        if (input == null || expected == null) return false;
        boolean expectedIsJapanese = isJapaneseText(expected);
        if (!expectedIsJapanese && isJapaneseText(input)) {
            return false;
        }
        String cleanInput = normalizeText(input).toLowerCase();
        if (cleanInput.isEmpty()) return false;

        String uStrip = stripPunctuation(stripSymbols(cleanInput));
        String uNoSpace = cleanInput.replace(" ", "");
        String uStripNoSpace = uStrip.replace(" ", "");
        String uAllStrip = stripAllPunctuation(cleanInput);
        String uAllStripNoSpace = uAllStrip.replace(" ", "");

        String hiraInput = expectedIsJapanese ? RomajiHelper.toHiragana(cleanInput, true) : "";
        String hiraStrip = expectedIsJapanese ? stripPunctuation(stripSymbols(hiraInput)) : "";
        String hiraNoSpace = expectedIsJapanese ? hiraInput.replace(" ", "") : "";
        String hiraStripNoSpace = expectedIsJapanese ? hiraStrip.replace(" ", "") : "";
        String hiraAllStrip = expectedIsJapanese ? stripAllPunctuation(hiraInput) : "";
        String hiraAllStripNoSpace = expectedIsJapanese ? hiraAllStrip.replace(" ", "") : "";

        String kataInput = expectedIsJapanese ? RomajiHelper.hiraganaToKatakana(hiraInput) : "";
        String kataAllStrip = expectedIsJapanese ? stripAllPunctuation(kataInput) : "";
        String kataAllStripNoSpace = expectedIsJapanese ? kataAllStrip.replace(" ", "") : "";

        Set<String> candidates = getCandidates(expected, expectedIsJapanese ? phonetic : null);
        for (String candidate : candidates) {
            if (candidate == null || candidate.isEmpty()) continue;
            String cl = candidate.toLowerCase();
            if (cleanInput.equalsIgnoreCase(cl) || uStrip.equalsIgnoreCase(cl)) return true;

            String clStrip = stripPunctuation(stripSymbols(cl));
            if (cleanInput.equalsIgnoreCase(clStrip) || uStrip.equalsIgnoreCase(clStrip)) return true;

            String clAllStrip = stripAllPunctuation(cl);
            String clAllStripNoSpace = clAllStrip.replace(" ", "");

            if (uNoSpace.equalsIgnoreCase(cl.replace(" ", "")) || uStripNoSpace.equalsIgnoreCase(clStrip.replace(" ", ""))) {
                return true;
            }
            if (!uAllStrip.isEmpty() && uAllStrip.equalsIgnoreCase(clAllStrip)) return true;
            if (!uAllStripNoSpace.isEmpty() && uAllStripNoSpace.equalsIgnoreCase(clAllStripNoSpace)) return true;

            if (expectedIsJapanese) {
                if (hiraInput.equalsIgnoreCase(cl) || hiraStrip.equalsIgnoreCase(cl)) return true;
                if (hiraInput.equalsIgnoreCase(clStrip) || hiraStrip.equalsIgnoreCase(clStrip)) return true;
                if (hiraNoSpace.equalsIgnoreCase(cl.replace(" ", "")) || hiraStripNoSpace.equalsIgnoreCase(clStrip.replace(" ", ""))) {
                    return true;
                }
                if (!hiraAllStrip.isEmpty() && hiraAllStrip.equalsIgnoreCase(clAllStrip)) return true;
                if (!hiraAllStripNoSpace.isEmpty() && hiraAllStripNoSpace.equalsIgnoreCase(clAllStripNoSpace)) return true;
                if (!kataAllStrip.isEmpty() && kataAllStrip.equalsIgnoreCase(clAllStrip)) return true;
                if (!kataAllStripNoSpace.isEmpty() && kataAllStripNoSpace.equalsIgnoreCase(clAllStripNoSpace)) return true;

                // Particle wa (わ) <-> ha (は) tolerance
                if (matchWithParticleTolerance(uAllStripNoSpace, clAllStripNoSpace)) return true;
                if (matchWithParticleTolerance(hiraAllStripNoSpace, clAllStripNoSpace)) return true;
            }
        }

        return false;
    }

    private static boolean matchWithParticleTolerance(String a, String b) {
        if (a == null || b == null || a.isEmpty() || b.isEmpty()) return false;
        if (a.equalsIgnoreCase(b)) return true;
        if (a.endsWith("わ") && b.endsWith("は")) {
            if (a.substring(0, a.length() - 1).equalsIgnoreCase(b.substring(0, b.length() - 1))) return true;
        }
        if (a.endsWith("は") && b.endsWith("わ")) {
            if (a.substring(0, a.length() - 1).equalsIgnoreCase(b.substring(0, b.length() - 1))) return true;
        }
        return false;
    }
}
