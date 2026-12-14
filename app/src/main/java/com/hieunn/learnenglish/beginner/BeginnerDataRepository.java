package com.hieunn.learnenglish.beginner;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Loads and caches offline JSON datasets for the Beginner English Ecosystem:
 * - 44 IPA sounds (beginner_ipa_44.json)
 * - 12 basic vocabulary topics / 360 words (beginner_basic_vocab.json)
 * - 12 simple sentence patterns, Stage 2 shadowing sets, and Stage 2/3 resources
 */
public class BeginnerDataRepository {

    public static class IpaExample {
        public final String word;
        public final String ipa;
        public final String vi;

        public IpaExample(String word, String ipa, String vi) {
            this.word = word;
            this.ipa = ipa;
            this.vi = vi;
        }
    }

    public static class IpaSound {
        public final String symbol;
        public final String group;
        public final String groupLabel;
        public final String nameVi;
        public final String lipShape;
        public final String mouthGuide;
        public final String commonMistake;
        public final List<IpaExample> examples;
        public final String practiceEn;
        public final String practiceVi;

        public IpaSound(String symbol, String group, String groupLabel, String nameVi,
                        String lipShape, String mouthGuide, String commonMistake,
                        List<IpaExample> examples, String practiceEn, String practiceVi) {
            this.symbol = symbol;
            this.group = group;
            this.groupLabel = groupLabel;
            this.nameVi = nameVi;
            this.lipShape = lipShape;
            this.mouthGuide = mouthGuide;
            this.commonMistake = commonMistake;
            this.examples = examples;
            this.practiceEn = practiceEn;
            this.practiceVi = practiceVi;
        }
    }

    public static class BasicWord {
        public final String en;
        public final String ipa;
        public final String vi;
        public final String exEn;
        public final String exVi;

        public BasicWord(String en, String ipa, String vi, String exEn, String exVi) {
            this.en = en;
            this.ipa = ipa;
            this.vi = vi;
            this.exEn = exEn;
            this.exVi = exVi;
        }
    }

    public static class VocabTopic {
        public final String id;
        public final String icon;
        public final String title;
        public final String subtitle;
        public final List<BasicWord> words;

        public VocabTopic(String id, String icon, String title, String subtitle, List<BasicWord> words) {
            this.id = id;
            this.icon = icon;
            this.title = title;
            this.subtitle = subtitle;
            this.words = words;
        }
    }

    public static class PatternExample {
        public final String en;
        public final String vi;

        public PatternExample(String en, String vi) {
            this.en = en;
            this.vi = vi;
        }
    }

    public static class PatternQuiz {
        public final String vi;
        public final String answer;
        public final List<String> tokens;

        public PatternQuiz(String vi, String answer, List<String> tokens) {
            this.vi = vi;
            this.answer = answer;
            this.tokens = tokens;
        }
    }

    public static class SimplePattern {
        public final String id;
        public final String pattern;
        public final String meaningVi;
        public final String formula;
        public final String tip;
        public final List<PatternExample> examples;
        public final List<PatternQuiz> quizzes;

        public SimplePattern(String id, String pattern, String meaningVi, String formula, String tip,
                             List<PatternExample> examples, List<PatternQuiz> quizzes) {
            this.id = id;
            this.pattern = pattern;
            this.meaningVi = meaningVi;
            this.formula = formula;
            this.tip = tip;
            this.examples = examples;
            this.quizzes = quizzes;
        }
    }

    public static class ShadowingSentence {
        public final String en;
        public final String vi;
        public final String rhythm;

        public ShadowingSentence(String en, String vi, String rhythm) {
            this.en = en;
            this.vi = vi;
            this.rhythm = rhythm;
        }
    }

    public static class ShadowingSet {
        public final String id;
        public final String icon;
        public final String title;
        public final List<ShadowingSentence> sentences;

        public ShadowingSet(String id, String icon, String title, List<ShadowingSentence> sentences) {
            this.id = id;
            this.icon = icon;
            this.title = title;
            this.sentences = sentences;
        }
    }

    public static class ResourceItem {
        public final String id;
        public final String icon;
        public final String title;
        public final String desc;
        public final String url;

        public ResourceItem(String id, String icon, String title, String desc, String url) {
            this.id = id;
            this.icon = icon;
            this.title = title;
            this.desc = desc;
            this.url = url;
        }
    }

    public static class PatternsAndStagesBundle {
        public final List<SimplePattern> patterns = new ArrayList<>();
        public final List<ShadowingSet> shadowingSets = new ArrayList<>();
        public final List<ResourceItem> stage2Resources = new ArrayList<>();
        public final List<ResourceItem> stage3Movies = new ArrayList<>();
        public final List<ResourceItem> freeTools = new ArrayList<>();
    }

    private static List<IpaSound> cachedIpa;
    private static List<VocabTopic> cachedTopics;
    private static PatternsAndStagesBundle cachedBundle;

    private static String readAsset(Context context, String fileName) {
        try (InputStream is = context.getApplicationContext().getAssets().open(fileName)) {
            byte[] buf = new byte[is.available()];
            int read = is.read(buf);
            return read > 0 ? new String(buf, 0, read, StandardCharsets.UTF_8) : "";
        } catch (Exception e) {
            return "";
        }
    }

    public static synchronized List<IpaSound> getIpaSounds(Context context) {
        if (cachedIpa != null && !cachedIpa.isEmpty()) return cachedIpa;
        List<IpaSound> list = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(readAsset(context, "beginner_ipa_44.json"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                List<IpaExample> examples = new ArrayList<>();
                JSONArray exArr = o.optJSONArray("examples");
                if (exArr != null) {
                    for (int j = 0; j < exArr.length(); j++) {
                        JSONObject ex = exArr.optJSONObject(j);
                        if (ex != null) {
                            examples.add(new IpaExample(
                                    ex.optString("word", ""),
                                    ex.optString("ipa", ""),
                                    ex.optString("vi", "")
                            ));
                        }
                    }
                }
                list.add(new IpaSound(
                        o.optString("symbol", ""),
                        o.optString("group", "monophthong"),
                        o.optString("groupLabel", ""),
                        o.optString("nameVi", ""),
                        o.optString("lipShape", ""),
                        o.optString("mouthGuide", ""),
                        o.optString("commonMistake", ""),
                        examples,
                        o.optString("practiceEn", ""),
                        o.optString("practiceVi", "")
                ));
            }
        } catch (Exception ignored) {
        }
        cachedIpa = list;
        return list;
    }

    public static synchronized List<VocabTopic> getVocabTopics(Context context) {
        if (cachedTopics != null && !cachedTopics.isEmpty()) return cachedTopics;
        List<VocabTopic> list = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(readAsset(context, "beginner_basic_vocab.json"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                List<BasicWord> words = new ArrayList<>();
                JSONArray wArr = o.optJSONArray("words");
                if (wArr != null) {
                    for (int j = 0; j < wArr.length(); j++) {
                        JSONObject w = wArr.optJSONObject(j);
                        if (w != null) {
                            words.add(new BasicWord(
                                    w.optString("en", ""),
                                    w.optString("ipa", ""),
                                    w.optString("vi", ""),
                                    w.optString("exEn", ""),
                                    w.optString("exVi", "")
                            ));
                        }
                    }
                }
                list.add(new VocabTopic(
                        o.optString("id", ""),
                        o.optString("icon", "📦"),
                        o.optString("title", ""),
                        o.optString("subtitle", ""),
                        words
                ));
            }
        } catch (Exception ignored) {
        }
        cachedTopics = list;
        return list;
    }

    public static synchronized PatternsAndStagesBundle getPatternsAndStages(Context context) {
        if (cachedBundle != null && !cachedBundle.patterns.isEmpty()) return cachedBundle;
        PatternsAndStagesBundle bundle = new PatternsAndStagesBundle();
        try {
            JSONObject root = new JSONObject(readAsset(context, "beginner_patterns_shadowing.json"));

            JSONArray pats = root.optJSONArray("patterns");
            if (pats != null) {
                for (int i = 0; i < pats.length(); i++) {
                    JSONObject o = pats.optJSONObject(i);
                    if (o == null) continue;
                    List<PatternExample> examples = new ArrayList<>();
                    JSONArray exArr = o.optJSONArray("examples");
                    if (exArr != null) {
                        for (int j = 0; j < exArr.length(); j++) {
                            JSONObject ex = exArr.optJSONObject(j);
                            if (ex != null) {
                                examples.add(new PatternExample(ex.optString("en", ""), ex.optString("vi", "")));
                            }
                        }
                    }
                    List<PatternQuiz> quizzes = new ArrayList<>();
                    JSONArray qArr = o.optJSONArray("quizzes");
                    if (qArr != null) {
                        for (int j = 0; j < qArr.length(); j++) {
                            JSONObject q = qArr.optJSONObject(j);
                            if (q == null) continue;
                            List<String> tokens = new ArrayList<>();
                            JSONArray tArr = q.optJSONArray("tokens");
                            if (tArr != null) {
                                for (int k = 0; k < tArr.length(); k++) {
                                    tokens.add(tArr.optString(k, ""));
                                }
                            }
                            quizzes.add(new PatternQuiz(q.optString("vi", ""), q.optString("answer", ""), tokens));
                        }
                    }
                    bundle.patterns.add(new SimplePattern(
                            o.optString("id", ""),
                            o.optString("pattern", ""),
                            o.optString("meaningVi", ""),
                            o.optString("formula", ""),
                            o.optString("tip", ""),
                            examples,
                            quizzes
                    ));
                }
            }

            JSONArray shSets = root.optJSONArray("shadowingSets");
            if (shSets != null) {
                for (int i = 0; i < shSets.length(); i++) {
                    JSONObject o = shSets.optJSONObject(i);
                    if (o == null) continue;
                    List<ShadowingSentence> sentences = new ArrayList<>();
                    JSONArray sArr = o.optJSONArray("sentences");
                    if (sArr != null) {
                        for (int j = 0; j < sArr.length(); j++) {
                            JSONObject s = sArr.optJSONObject(j);
                            if (s != null) {
                                sentences.add(new ShadowingSentence(
                                        s.optString("en", ""),
                                        s.optString("vi", ""),
                                        s.optString("rhythm", "")
                                ));
                            }
                        }
                    }
                    bundle.shadowingSets.add(new ShadowingSet(
                            o.optString("id", ""),
                            o.optString("icon", "🎙️"),
                            o.optString("title", ""),
                            sentences
                    ));
                }
            }

            parseResources(root.optJSONArray("stage2Resources"), bundle.stage2Resources);
            parseResources(root.optJSONArray("stage3Movies"), bundle.stage3Movies);
            parseResources(root.optJSONArray("freeTools"), bundle.freeTools);
        } catch (Exception ignored) {
        }
        cachedBundle = bundle;
        return bundle;
    }

    private static void parseResources(JSONArray arr, List<ResourceItem> out) {
        if (arr == null) return;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null) {
                out.add(new ResourceItem(
                        o.optString("id", ""),
                        o.optString("icon", "🔗"),
                        o.optString("title", ""),
                        o.optString("desc", ""),
                        o.optString("url", "")
                ));
            }
        }
    }
}
