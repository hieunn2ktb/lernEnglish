package com.hieunn.learnenglish;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.hieunn.learnenglish.ai.AiConversationHistoryManager;
import com.hieunn.learnenglish.ai.GeminiApiClient;
import com.hieunn.learnenglish.ai.GeminiConfig;
import com.hieunn.learnenglish.ai.NaturalVoicePlayer;
import com.hieunn.learnenglish.db.AppDatabase;
import com.hieunn.learnenglish.db.VocabEntity;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

public class AiWritingActivity extends AppCompatActivity {

    public static final String EXTRA_LESSON_ID = "extra_lesson_id";
    public static final String EXTRA_LANGUAGE = "extra_language"; // "en" or "ja"
    public static final String EXTRA_LESSON_TOPIC = "extra_lesson_topic";
    public static final String EXTRA_LESSON_VOCAB = "extra_lesson_vocab";

    private static final int MODE_TOPIC = 0;
    private static final int MODE_TRANSLATE = 1;
    private static final int MODE_FREE = 2;

    private static final String[] LEVELS_EN = {"Cơ bản (A1-A2)", "Trung cấp (B1-B2)", "Nâng cao (C1)"};
    private static final String[] LEVELS_JA = {"Cơ bản (N5)", "Trung cấp (N4-N3)", "Nâng cao (N2)"};

    private static class LessonVocabTarget {
        final String word;
        final String meaning;
        final int learnedState;

        LessonVocabTarget(String word, String meaning, int learnedState) {
            this.word = word;
            this.meaning = meaning;
            this.learnedState = learnedState;
        }
    }

    private int lessonId = -1;
    private String currentSessionId = "";
    private String currentLang = "en";
    private int currentLevelIndex = 0;
    private int currentMode = MODE_TOPIC;
    private String lessonTopic = "";
    private String lessonVocab = "";

    private final List<LessonVocabTarget> lessonVocabTargets = new ArrayList<>();
    private final Set<String> usedVocabKeys = new HashSet<>();

    private String currentPromptText = "";
    private String currentPromptHints = "";
    private String lastImprovedVersion = "";
    private String lastRawResultJson = "";
    private String lastScoreLabel = "";
    private String lastSummaryText = "";

    private TextView tvSubtitle;
    private TextView btnLangEn, btnLangJa;
    private Spinner spLevel;
    private TextView chipModeTopic, chipModeTranslate, chipModeFree;
    private View layoutWritingVocabBar;
    private TextView tvWritingVocabProgress;
    private LinearLayout layoutWritingVocabChips;
    private View bannerApiKey;
    private View cardPrompt;
    private TextView tvPromptBadge, tvPromptText, tvPromptHints, btnGeneratePrompt;
    private EditText etWriting;
    private TextView tvWordCount;
    private Button btnCheckWriting;
    private View layoutLoading;
    private TextView tvLoadingText;
    private ScrollView scrollWriting;

    private View cardResult;
    private TextView tvOverallScore, tvScoreGrammar, tvScoreVocab, tvScoreNatural;
    private TextView tvSummaryFeedback, tvImprovedVersion, tvVocabTipsTitle, tvVocabTips;
    private LinearLayout layoutCorrections;

    private TextToSpeech tts;
    private boolean isTtsReady = false;
    private boolean isSpinnerInitialized = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_ai_writing);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        lessonId = getIntent().getIntExtra(EXTRA_LESSON_ID, -1);
        String langExtra = getIntent().getStringExtra(EXTRA_LANGUAGE);
        if ("ja".equalsIgnoreCase(langExtra)) {
            currentLang = "ja";
        }
        String extraTopic = getIntent().getStringExtra(EXTRA_LESSON_TOPIC);
        if (extraTopic != null && !extraTopic.trim().isEmpty()) {
            lessonTopic = extraTopic.trim();
        }
        String extraVocab = getIntent().getStringExtra(EXTRA_LESSON_VOCAB);
        if (extraVocab != null && !extraVocab.trim().isEmpty()) {
            lessonVocab = extraVocab.trim();
        }

        loadLessonVocabTargets();
        initViews();
        initTts();
        setupLevelSpinner();
        updateLanguageUI();
        updateModeUI();
        updateApiKeyBanner();
        if (!restoreLatestSessionIfAvailable()) {
            currentSessionId = AiConversationHistoryManager.newSessionId();
            loadDefaultPrompt();
        }
        updateUsedVocabFromEditor(etWriting.getText().toString());
    }

    private void initViews() {
        ImageButton btnBack = findViewById(R.id.btnBack);
        btnBack.setOnClickListener(v -> finish());

        ImageButton btnSettings = findViewById(R.id.btnSettings);
        btnSettings.setOnClickListener(v -> openSettings());

        TextView btnNewWriting = findViewById(R.id.btnNewWriting);
        if (btnNewWriting != null) {
            btnNewWriting.setOnClickListener(v -> confirmAndStartNewWritingSession());
        }

        TextView btnHistory = findViewById(R.id.btnHistory);
        btnHistory.setOnClickListener(v -> showHistoryDialog());

        tvSubtitle = findViewById(R.id.tvSubtitle);
        if (tvSubtitle != null && !lessonTopic.isEmpty()) {
            tvSubtitle.setText("📚 " + lessonTopic);
        }

        btnLangEn = findViewById(R.id.btnLangEn);
        btnLangJa = findViewById(R.id.btnLangJa);
        spLevel = findViewById(R.id.spLevel);

        chipModeTopic = findViewById(R.id.chipModeTopic);
        chipModeTranslate = findViewById(R.id.chipModeTranslate);
        chipModeFree = findViewById(R.id.chipModeFree);

        layoutWritingVocabBar = findViewById(R.id.layoutWritingVocabBar);
        tvWritingVocabProgress = findViewById(R.id.tvWritingVocabProgress);
        layoutWritingVocabChips = findViewById(R.id.layoutWritingVocabChips);
        bannerApiKey = findViewById(R.id.bannerApiKey);
        cardPrompt = findViewById(R.id.cardPrompt);
        tvPromptBadge = findViewById(R.id.tvPromptBadge);
        tvPromptText = findViewById(R.id.tvPromptText);
        tvPromptHints = findViewById(R.id.tvPromptHints);
        btnGeneratePrompt = findViewById(R.id.btnGeneratePrompt);

        etWriting = findViewById(R.id.etWriting);
        tvWordCount = findViewById(R.id.tvWordCount);
        TextView btnClearText = findViewById(R.id.btnClearText);
        btnCheckWriting = findViewById(R.id.btnCheckWriting);
        layoutLoading = findViewById(R.id.layoutLoading);
        tvLoadingText = findViewById(R.id.tvLoadingText);
        scrollWriting = findViewById(R.id.scrollWriting);

        cardResult = findViewById(R.id.cardResult);
        tvOverallScore = findViewById(R.id.tvOverallScore);
        tvScoreGrammar = findViewById(R.id.tvScoreGrammar);
        tvScoreVocab = findViewById(R.id.tvScoreVocab);
        tvScoreNatural = findViewById(R.id.tvScoreNatural);
        tvSummaryFeedback = findViewById(R.id.tvSummaryFeedback);
        layoutCorrections = findViewById(R.id.layoutCorrections);
        tvImprovedVersion = findViewById(R.id.tvImprovedVersion);
        tvVocabTipsTitle = findViewById(R.id.tvVocabTipsTitle);
        tvVocabTips = findViewById(R.id.tvVocabTips);

        TextView btnSpeakImproved = findViewById(R.id.btnSpeakImproved);
        TextView btnCopyImproved = findViewById(R.id.btnCopyImproved);

        bannerApiKey.setOnClickListener(v -> openSettings());

        // Khóa ngôn ngữ theo đúng phần Tiếng Anh / Tiếng Nhật đã mở từ app
        boolean isEnMode = "en".equals(currentLang);
        btnLangEn.setVisibility(isEnMode ? View.VISIBLE : View.GONE);
        btnLangJa.setVisibility(isEnMode ? View.GONE : View.VISIBLE);
        btnLangEn.setText("🇬🇧 Tiếng Anh");
        btnLangJa.setText("🇯🇵 Tiếng Nhật");

        // Phần Tiếng Anh không cho phép nhập tiếng Nhật
        VocabItem.attachEnglishOnlyFilter(etWriting, () -> "en".equals(currentLang));

        chipModeTopic.setOnClickListener(v -> switchMode(MODE_TOPIC));
        chipModeTranslate.setOnClickListener(v -> switchMode(MODE_TRANSLATE));
        chipModeFree.setOnClickListener(v -> switchMode(MODE_FREE));

        btnGeneratePrompt.setOnClickListener(v -> generatePromptWithGemini());
        btnCheckWriting.setOnClickListener(v -> gradeWritingWithGemini());

        btnClearText.setOnClickListener(v -> {
            etWriting.setText("");
            cardResult.setVisibility(View.GONE);
        });

        btnSpeakImproved.setOnClickListener(v -> speakImprovedText());
        btnCopyImproved.setOnClickListener(v -> {
            if (!lastImprovedVersion.isEmpty()) {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText("Gemini Improved Writing", lastImprovedVersion));
                    Toast.makeText(this, "Đã sao chép bản viết lại!", Toast.LENGTH_SHORT).show();
                }
            }
        });

        etWriting.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                String val = s == null ? "" : s.toString();
                updateWordCount(val);
                updateUsedVocabFromEditor(val);
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
    }

    private void updateWordCount(String text) {
        String trimmed = text.trim();
        if ("ja".equals(currentLang)) {
            int chars = trimmed.replaceAll("\\s+", "").length();
            tvWordCount.setText(chars + " ký tự");
        } else {
            int words = trimmed.isEmpty() ? 0 : trimmed.split("\\s+").length;
            tvWordCount.setText(words + " từ");
        }
    }

    private void openSettings() {
        GeminiConfig.showSettingsDialog(this, this::updateApiKeyBanner);
    }

    private void updateApiKeyBanner() {
        bannerApiKey.setVisibility(GeminiConfig.hasApiKey(this) ? View.GONE : View.VISIBLE);
    }

    private void setupLevelSpinner() {
        isSpinnerInitialized = false;
        String[] labels = "ja".equals(currentLang) ? LEVELS_JA : LEVELS_EN;
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_dropdown_item, labels);
        spLevel.setAdapter(adapter);
        spLevel.setSelection(Math.min(currentLevelIndex, labels.length - 1));
        spLevel.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (!isSpinnerInitialized) {
                    isSpinnerInitialized = true;
                    return;
                }
                currentLevelIndex = position;
                loadDefaultPrompt();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
    }

    private void switchLanguage(String lang) {
        if (currentLang.equals(lang)) return;
        currentLang = lang;
        applyTtsLanguage();
        updateLanguageUI();
        setupLevelSpinner();
        updateWordCount(etWriting.getText().toString());
        loadDefaultPrompt();
    }

    private void updateLanguageUI() {
        boolean isEn = "en".equals(currentLang);
        btnLangEn.setBackgroundResource(isEn ? R.drawable.bg_chip_selected : R.drawable.bg_chip_unselected);
        btnLangEn.setTextColor(ThemeManager.fg(btnLangEn.getContext(), isEn ? 0xFFFFFFFF : 0xFF4B5563));
        btnLangJa.setBackgroundResource(!isEn ? R.drawable.bg_chip_selected : R.drawable.bg_chip_unselected);
        btnLangJa.setTextColor(ThemeManager.fg(btnLangJa.getContext(), !isEn ? 0xFFFFFFFF : 0xFF4B5563));

        etWriting.setHint(isEn
                ? "Nhập bài viết tiếng Anh của bạn tại đây..."
                : "Nhập bài viết tiếng Nhật (Hiragana/Kanji) tại đây...");
    }

    private void switchMode(int mode) {
        if (currentMode == mode) return;
        currentMode = mode;
        updateModeUI();
        loadDefaultPrompt();
        cardResult.setVisibility(View.GONE);
    }

    private void updateModeUI() {
        styleModeChip(chipModeTopic, currentMode == MODE_TOPIC);
        styleModeChip(chipModeTranslate, currentMode == MODE_TRANSLATE);
        styleModeChip(chipModeFree, currentMode == MODE_FREE);

        if (currentMode == MODE_FREE) {
            cardPrompt.setVisibility(View.GONE);
        } else {
            cardPrompt.setVisibility(View.VISIBLE);
            tvPromptBadge.setText(currentMode == MODE_TOPIC
                    ? "🎯 ĐỀ BÀI LUYỆN VIẾT"
                    : "🔄 BÀI TẬP DỊCH CÂU");
        }
    }

    private void styleModeChip(TextView chip, boolean selected) {
        chip.setBackgroundResource(selected ? R.drawable.bg_chip_selected : R.drawable.bg_chip_unselected);
        chip.setTextColor(ThemeManager.fg(chip.getContext(), selected ? 0xFFFFFFFF : 0xFF4B5563));
    }

    private void loadDefaultPrompt() {
        boolean isJa = "ja".equals(currentLang);
        String targetVocabText = buildTargetVocabListForPrompt(10);
        if (currentMode == MODE_FREE) {
            currentPromptText = "";
            currentPromptHints = "";
            return;
        }
        if (currentMode == MODE_TOPIC) {
            if (!lessonTopic.isEmpty()) {
                currentPromptText = isJa
                        ? "Viết đoạn văn ngắn (3-5 câu tiếng Nhật) vận dụng từ vựng bài học \"" + lessonTopic + "\"."
                        : "Viết một đoạn văn ngắn (4-6 câu tiếng Anh) về chủ đề bài học: \"" + lessonTopic + "\".";
                tvPromptText.setText(currentPromptText);
                if (!targetVocabText.isEmpty()) {
                    currentPromptHints = "Gợi ý từ mới bài học nên dùng: " + targetVocabText;
                    tvPromptHints.setVisibility(View.VISIBLE);
                    tvPromptHints.setText("💡 " + currentPromptHints);
                } else {
                    currentPromptHints = "";
                    tvPromptHints.setVisibility(View.GONE);
                }
            } else if (isJa) {
                currentPromptText = "Hãy viết một đoạn văn ngắn (3-5 câu tiếng Nhật) giới thiệu về bản thân và sở thích cuối tuần của bạn.";
                currentPromptHints = "Gợi ý từ vựng: しゅみ (sở thích), しゅうまつ (cuối tuần), ～が好きです (thích...), ～をします (làm...)";
                tvPromptText.setText(currentPromptText);
                tvPromptHints.setVisibility(View.VISIBLE);
                tvPromptHints.setText("💡 " + currentPromptHints);
            } else {
                currentPromptText = "Write a short paragraph (4-6 sentences) about your daily routine and what you enjoy doing in the evening.";
                currentPromptHints = "Gợi ý từ vựng: wake up, commute, relax, spend time with, look forward to";
                tvPromptText.setText(currentPromptText);
                tvPromptHints.setVisibility(View.VISIBLE);
                tvPromptHints.setText("💡 " + currentPromptHints);
            }
        } else {
            if (isJa) {
                currentPromptText = "Dịch sang tiếng Nhật:\n\"Hôm nay trời đẹp nên tôi đã đi quán cà phê cùng bạn. Chúng tôi đã uống cà phê và nói chuyện rất vui.\"";
                currentPromptHints = !targetVocabText.isEmpty()
                        ? "Từ bài học có thể dùng: " + targetVocabText
                        : "Gợi ý: いい天気 (trời đẹp), 友達と (cùng bạn), コーヒーを飲みました";
                tvPromptText.setText(currentPromptText);
                tvPromptHints.setVisibility(View.VISIBLE);
                tvPromptHints.setText("💡 " + currentPromptHints);
            } else {
                currentPromptText = "Dịch sang tiếng Anh:\n\"Tôi đang học tiếng Anh mỗi ngày vì tôi muốn giao tiếp tự tin hơn trong công việc và khi đi du lịch.\"";
                currentPromptHints = !targetVocabText.isEmpty()
                        ? "Từ bài học có thể dùng: " + targetVocabText
                        : "Gợi ý: practice every day, communicate confidently, at work, travel abroad";
                tvPromptText.setText(currentPromptText);
                tvPromptHints.setVisibility(View.VISIBLE);
                tvPromptHints.setText("💡 " + currentPromptHints);
            }
        }
    }

    private void generatePromptWithGemini() {
        if (!GeminiConfig.hasApiKey(this)) {
            openSettings();
            return;
        }
        setLoading(true, "✨ Gemini đang tạo đề bài mới phù hợp từ vựng bài học...");

        String langName = "ja".equals(currentLang) ? "Japanese (Tiếng Nhật)" : "English (Tiếng Anh)";
        String levelLabel = ("ja".equals(currentLang) ? LEVELS_JA : LEVELS_EN)[currentLevelIndex];
        String targetVocabList = buildTargetVocabListForPrompt(12);
        StringBuilder userPrompt = new StringBuilder();
        if (currentMode == MODE_TOPIC) {
            userPrompt.append("Create ONE fresh, practical writing prompt for a Vietnamese learner practicing ")
                    .append(langName).append(" at level ").append(levelLabel).append(".\n");
            if (!lessonTopic.isEmpty()) {
                userPrompt.append("Lesson topic: ").append(lessonTopic).append(".\n");
            }
            if (!targetVocabList.isEmpty()) {
                userPrompt.append("IMPORTANT: Design the prompt specifically so the learner practices using these learned lesson vocabulary words: ")
                        .append(targetVocabList).append(".\n");
            }
            userPrompt.append("Return JSON:\n")
                    .append("{\n")
                    .append("  \"prompt\": \"Đề bài rõ ràng bằng tiếng Việt (kèm độ dài gợi ý)\",\n")
                    .append("  \"hints\": \"4-6 từ vựng/cấu trúc gợi ý từ bài học kèm nghĩa ngắn gọn\"\n")
                    .append("}");
        } else {
            userPrompt.append("Create ONE practical Vietnamese mini-paragraph (2-3 sentences) for a learner to translate into ")
                    .append(langName).append(" at level ").append(levelLabel).append(".\n");
            if (!targetVocabList.isEmpty()) {
                userPrompt.append("IMPORTANT: Naturally require translating ideas that use these learned lesson vocabulary words: ")
                        .append(targetVocabList).append(".\n");
            }
            userPrompt.append("Return JSON:\n")
                    .append("{\n")
                    .append("  \"prompt\": \"Dịch sang ").append("ja".equals(currentLang) ? "tiếng Nhật" : "tiếng Anh")
                    .append(": \\\"...\\\"\",\n")
                    .append("  \"hints\": \"3-5 từ vựng bài học gợi ý quan trọng\"\n")
                    .append("}");
        }

        GeminiApiClient.generateContent(
                this,
                "You are a creative language teacher designing concise, realistic writing exercises for Vietnamese learners. Respond strictly in JSON.",
                userPrompt.toString(),
                true,
                new GeminiApiClient.Callback() {
                    @Override
                    public void onSuccess(String responseText) {
                        setLoading(false, null);
                        JSONObject obj = GeminiApiClient.extractJsonObject(responseText);
                        if (obj != null) {
                            String p = obj.optString("prompt", "").trim();
                            String h = obj.optString("hints", "").trim();
                            if (!p.isEmpty()) {
                                currentPromptText = p;
                                currentPromptHints = h;
                                tvPromptText.setText(p);
                                if (!h.isEmpty()) {
                                    tvPromptHints.setVisibility(View.VISIBLE);
                                    tvPromptHints.setText("💡 Gợi ý: " + h);
                                } else {
                                    tvPromptHints.setVisibility(View.GONE);
                                }
                                cardResult.setVisibility(View.GONE);
                                persistCurrentWritingSession();
                                return;
                            }
                        }
                        currentPromptText = responseText;
                        currentPromptHints = "";
                        tvPromptText.setText(responseText);
                        tvPromptHints.setVisibility(View.GONE);
                    }

                    @Override
                    public void onError(String errorMessage) {
                        setLoading(false, null);
                        Toast.makeText(AiWritingActivity.this, errorMessage, Toast.LENGTH_LONG).show();
                    }
                }
        );
    }

    private void gradeWritingWithGemini() {
        if (!GeminiConfig.hasApiKey(this)) {
            openSettings();
            return;
        }
        String userText = etWriting.getText().toString().trim();
        if (userText.isEmpty()) {
            Toast.makeText(this, "Vui lòng nhập nội dung bài viết trước khi chấm điểm!", Toast.LENGTH_SHORT).show();
            return;
        }
        if ("en".equals(currentLang) && VocabItem.isJapaneseText(userText)) {
            Toast.makeText(this, "Phần Tiếng Anh không hỗ trợ viết tiếng Nhật!", Toast.LENGTH_SHORT).show();
            return;
        }

        setLoading(true, "✨ Gemini đang chấm điểm & sửa lỗi chi tiết...");
        cardResult.setVisibility(View.GONE);

        String langName = "ja".equals(currentLang) ? "Japanese (Tiếng Nhật)" : "English (Tiếng Anh)";
        String levelLabel = ("ja".equals(currentLang) ? LEVELS_JA : LEVELS_EN)[currentLevelIndex];
        String modeLabel = currentMode == MODE_TOPIC
                ? "Topic paragraph writing"
                : (currentMode == MODE_TRANSLATE ? "Vietnamese to " + langName + " translation" : "Free writing & correction");

        String systemPrompt = "You are an expert, supportive " + langName + " writing teacher for Vietnamese learners. "
                + "All explanations and feedback MUST be written in clear Vietnamese. "
                + "The 'improved_version' MUST be written in natural " + langName + ". "
                + "Respond strictly as valid JSON.";

        StringBuilder prompt = new StringBuilder();
        prompt.append("Mode: ").append(modeLabel).append("\n");
        prompt.append("Target language: ").append(langName).append("\n");
        prompt.append("Learner level: ").append(levelLabel).append("\n");
        if (!currentPromptText.isEmpty() && currentMode != MODE_FREE) {
            prompt.append("Task prompt: ").append(currentPromptText).append("\n");
        }
        String targetVocabList = buildTargetVocabListForPrompt(14);
        if (!targetVocabList.isEmpty()) {
            prompt.append("Lesson vocabulary learned by the user: ").append(targetVocabList)
                    .append(". In 'summary_vi', briefly praise which lesson words were used well and suggest how to naturally use 1-2 unused ones.\n");
        }
        prompt.append("Learner's writing:\n\"\"\"\n").append(userText).append("\n\"\"\"\n\n");
        prompt.append("Evaluate and return strictly valid JSON with this schema:\n");
        prompt.append("{\n");
        prompt.append("  \"overall_score\": 8.0,\n");
        prompt.append("  \"grammar_score\": 8,\n");
        prompt.append("  \"vocab_score\": 8,\n");
        prompt.append("  \"naturalness_score\": 7,\n");
        prompt.append("  \"summary_vi\": \"Nhận xét tổng quan ngắn gọn, khích lệ và chỉ ra điểm cần chú ý (bằng tiếng Việt)\",\n");
        prompt.append("  \"corrections\": [\n");
        prompt.append("    {\n");
        prompt.append("      \"original\": \"đoạn sai trong bài viết gốc\",\n");
        prompt.append("      \"corrected\": \"đoạn đã sửa đúng\",\n");
        prompt.append("      \"explanation_vi\": \"Giải thích ngắn gọn lý do sửa bằng tiếng Việt\"\n");
        prompt.append("    }\n");
        prompt.append("  ],\n");
        prompt.append("  \"improved_version\": \"Toàn bộ bài viết được viết lại tự nhiên, đúng ngữ pháp bằng ngôn ngữ đích\",\n");
        prompt.append("  \"vocab_tips\": [\"từ/cấu trúc hay 1: nghĩa tiếng Việt\", \"từ/cấu trúc hay 2: nghĩa tiếng Việt\"]\n");
        prompt.append("}");

        GeminiApiClient.generateContent(this, systemPrompt, prompt.toString(), true, new GeminiApiClient.Callback() {
            @Override
            public void onSuccess(String responseText) {
                setLoading(false, null);
                displayGradingResult(userText, responseText);
            }

            @Override
            public void onError(String errorMessage) {
                setLoading(false, null);
                Toast.makeText(AiWritingActivity.this, errorMessage, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void displayGradingResult(String userText, String rawResponse) {
        displayGradingResultInternal(userText, rawResponse, true);
    }

    private void displayGradingResultInternal(String userText, String rawResponse, boolean persistAndScroll) {
        JSONObject obj = GeminiApiClient.extractJsonObject(rawResponse);
        cardResult.setVisibility(View.VISIBLE);
        layoutCorrections.removeAllViews();

        if (obj == null) {
            tvOverallScore.setText("AI");
            tvScoreGrammar.setText("Ngữ pháp\n-");
            tvScoreVocab.setText("Từ vựng\n-");
            tvScoreNatural.setText("Tự nhiên\n-");
            tvSummaryFeedback.setText(rawResponse);
            tvImprovedVersion.setText("");
            lastImprovedVersion = "";
            tvVocabTipsTitle.setVisibility(View.GONE);
            tvVocabTips.setVisibility(View.GONE);
            scrollToResult();
            return;
        }

        double overall = obj.optDouble("overall_score", 0);
        int grammar = obj.optInt("grammar_score", 0);
        int vocab = obj.optInt("vocab_score", 0);
        int natural = obj.optInt("naturalness_score", 0);
        String summary = obj.optString("summary_vi", "").trim();
        String improved = obj.optString("improved_version", "").trim();
        lastImprovedVersion = improved;

        String scoreText = (overall == Math.floor(overall))
                ? ((int) overall) + " / 10"
                : String.format(Locale.US, "%.1f / 10", overall);
        tvOverallScore.setText(scoreText);
        if (overall >= 8.0) {
            tvOverallScore.setBackgroundResource(R.drawable.bg_badge_green);
            tvOverallScore.setTextColor(ThemeManager.fg(tvOverallScore.getContext(), 0xFF065F46));
        } else if (overall >= 6.0) {
            tvOverallScore.setBackgroundResource(R.drawable.bg_badge_blue);
            tvOverallScore.setTextColor(ThemeManager.fg(tvOverallScore.getContext(), 0xFF1D4ED8));
        } else {
            tvOverallScore.setBackgroundResource(R.drawable.bg_badge_red);
            tvOverallScore.setTextColor(ThemeManager.fg(tvOverallScore.getContext(), 0xFFDC2626));
        }

        tvScoreGrammar.setText("Ngữ pháp\n" + grammar + "/10");
        tvScoreVocab.setText("Từ vựng\n" + vocab + "/10");
        tvScoreNatural.setText("Tự nhiên\n" + natural + "/10");
        tvSummaryFeedback.setText(summary.isEmpty() ? "Bài viết đã được chấm xong." : summary);
        tvImprovedVersion.setText(improved.isEmpty() ? userText : improved);

        // Render corrections list
        JSONArray corrections = obj.optJSONArray("corrections");
        float density = getResources().getDisplayMetrics().density;
        if (corrections == null || corrections.length() == 0) {
            TextView tvPerfect = new TextView(this);
            tvPerfect.setText("✅ Tuyệt vời! Không phát hiện lỗi ngữ pháp nghiêm trọng nào.");
            tvPerfect.setTextColor(ThemeManager.fg(tvPerfect.getContext(), 0xFF065F46));
            tvPerfect.setTextSize(13);
            tvPerfect.setBackgroundResource(R.drawable.bg_badge_mint);
            int pad = (int) (10 * density);
            tvPerfect.setPadding(pad, pad, pad, pad);
            layoutCorrections.addView(tvPerfect);
        } else {
            for (int i = 0; i < corrections.length(); i++) {
                JSONObject c = corrections.optJSONObject(i);
                if (c == null) continue;
                String orig = c.optString("original", "").trim();
                String corr = c.optString("corrected", "").trim();
                String exp = c.optString("explanation_vi", "").trim();

                LinearLayout box = new LinearLayout(this);
                box.setOrientation(LinearLayout.VERTICAL);
                box.setBackgroundResource(R.drawable.bg_feedback_box);
                int pad = (int) (10 * density);
                box.setPadding(pad, pad, pad, pad);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                if (i > 0) lp.topMargin = (int) (8 * density);
                box.setLayoutParams(lp);

                if (!orig.isEmpty()) {
                    TextView tvOrig = new TextView(this);
                    tvOrig.setText("❌ " + orig);
                    tvOrig.setTextColor(ThemeManager.fg(tvOrig.getContext(), 0xFFB91C1C));
                    tvOrig.setTextSize(13);
                    box.addView(tvOrig);
                }
                if (!corr.isEmpty()) {
                    TextView tvCorr = new TextView(this);
                    tvCorr.setText("✅ " + corr);
                    tvCorr.setTextColor(ThemeManager.fg(tvCorr.getContext(), 0xFF047857));
                    tvCorr.setTextSize(13);
                    tvCorr.setTypeface(null, android.graphics.Typeface.BOLD);
                    box.addView(tvCorr);
                }
                if (!exp.isEmpty()) {
                    TextView tvExp = new TextView(this);
                    tvExp.setText("💡 " + exp);
                    tvExp.setTextColor(0xFF78350F);
                    tvExp.setTextSize(12);
                    LinearLayout.LayoutParams lpExp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                    lpExp.topMargin = (int) (3 * density);
                    tvExp.setLayoutParams(lpExp);
                    box.addView(tvExp);
                }
                layoutCorrections.addView(box);
            }
        }

        // Vocab tips
        JSONArray tips = obj.optJSONArray("vocab_tips");
        if (tips != null && tips.length() > 0) {
            StringBuilder tipsSb = new StringBuilder();
            for (int i = 0; i < tips.length(); i++) {
                String t = tips.optString(i, "").trim();
                if (!t.isEmpty()) {
                    if (tipsSb.length() > 0) tipsSb.append("\n");
                    tipsSb.append("• ").append(t);
                }
            }
            if (tipsSb.length() > 0) {
                tvVocabTipsTitle.setVisibility(View.VISIBLE);
                tvVocabTips.setVisibility(View.VISIBLE);
                tvVocabTips.setText(tipsSb.toString());
            } else {
                tvVocabTipsTitle.setVisibility(View.GONE);
                tvVocabTips.setVisibility(View.GONE);
            }
        } else {
            tvVocabTipsTitle.setVisibility(View.GONE);
            tvVocabTips.setVisibility(View.GONE);
        }

        lastRawResultJson = rawResponse;
        lastScoreLabel = scoreText;
        lastSummaryText = summary;
        if (persistAndScroll) {
            persistCurrentWritingSession();
            scrollToResult();
        }
    }

    private void scrollToResult() {
        scrollWriting.post(() -> scrollWriting.smoothScrollTo(0, cardResult.getTop()));
    }

    private void setLoading(boolean loading, String text) {
        layoutLoading.setVisibility(loading ? View.VISIBLE : View.GONE);
        if (text != null) tvLoadingText.setText(text);
        btnCheckWriting.setEnabled(!loading);
        btnGeneratePrompt.setEnabled(!loading);
    }

    // ==================== LESSON VOCAB TRACKER & PER-LESSON WRITING HISTORY ====================

    private void loadLessonVocabTargets() {
        lessonVocabTargets.clear();
        if (lessonId > 0) {
            AppDatabase db = AppDatabase.getInstance(this);
            List<VocabEntity> dbVocabs = db.vocabDao().getVocabByLessonId(lessonId);
            Map<String, Integer> learnedStates = LearnVocabSessionManager.getWordStatesForLesson(this, lessonId);
            if (dbVocabs != null && !dbVocabs.isEmpty()) {
                List<LessonVocabTarget> all = new ArrayList<>();
                for (VocabEntity v : dbVocabs) {
                    if (v.english == null || v.english.trim().isEmpty()) continue;
                    String w = v.english.trim();
                    Integer st = learnedStates.get(w.toLowerCase(Locale.US));
                    all.add(new LessonVocabTarget(w, v.vietnamese == null ? "" : v.vietnamese.trim(), st == null ? 0 : st));
                }
                all.sort((a, b) -> Integer.compare(b.learnedState, a.learnedState));
                int max = Math.min(all.size(), 16);
                for (int i = 0; i < max; i++) {
                    lessonVocabTargets.add(all.get(i));
                }
                return;
            }
        }
        if (!lessonVocab.isEmpty()) {
            for (String p : lessonVocab.split(",")) {
                String w = p.trim();
                if (!w.isEmpty()) lessonVocabTargets.add(new LessonVocabTarget(w, "", 1));
            }
        }
    }

    private String buildTargetVocabListForPrompt(int max) {
        StringBuilder sb = new StringBuilder();
        int limit = Math.min(lessonVocabTargets.size(), max);
        for (int i = 0; i < limit; i++) {
            LessonVocabTarget t = lessonVocabTargets.get(i);
            if (sb.length() > 0) sb.append(", ");
            sb.append(t.word);
            if (!t.meaning.isEmpty()) sb.append(" (").append(t.meaning).append(")");
        }
        return sb.toString();
    }

    private void updateUsedVocabFromEditor(String text) {
        usedVocabKeys.clear();
        String lowerText = text == null ? "" : text.toLowerCase(Locale.US);
        for (LessonVocabTarget t : lessonVocabTargets) {
            String key = t.word.toLowerCase(Locale.US);
            if (matchesVocabWord(lowerText, key)) {
                usedVocabKeys.add(key);
            }
        }
        renderLessonVocabChips();
    }

    private boolean matchesVocabWord(String lowerText, String lowerTarget) {
        if (lowerText.isEmpty() || lowerTarget.isEmpty()) return false;
        String cleanTarget = lowerTarget.replaceAll("\\([^)]*\\)", "").trim();
        if (cleanTarget.isEmpty()) return false;
        if (VocabItem.isJapaneseText(cleanTarget)) {
            String speech = VocabItem.getCleanSpeechText(cleanTarget);
            return lowerText.contains(cleanTarget) || (!speech.isEmpty() && lowerText.contains(speech));
        }
        for (String v : cleanTarget.split("/")) {
            String tok = v.trim();
            if (tok.isEmpty()) continue;
            if (tok.startsWith("to ")) tok = tok.substring(3).trim();
            if (tok.length() <= 2) {
                if (Pattern.compile("\\b" + Pattern.quote(tok) + "\\b").matcher(lowerText).find()) return true;
            } else {
                if (Pattern.compile("\\b" + Pattern.quote(tok) + "(s|es|ed|d|ing)?\\b").matcher(lowerText).find()) return true;
            }
        }
        return false;
    }

    private void renderLessonVocabChips() {
        if (layoutWritingVocabBar == null || layoutWritingVocabChips == null) return;
        if (lessonVocabTargets.isEmpty()) {
            layoutWritingVocabBar.setVisibility(View.GONE);
            return;
        }
        layoutWritingVocabBar.setVisibility(View.VISIBLE);
        tvWritingVocabProgress.setText("📚 Từ mới bài học đã dùng: " + usedVocabKeys.size() + "/" + lessonVocabTargets.size() + " (chạm từ để chèn & nghe)");
        layoutWritingVocabChips.removeAllViews();

        float density = getResources().getDisplayMetrics().density;
        int pH = (int) (10 * density);
        int pV = (int) (5 * density);

        for (LessonVocabTarget t : lessonVocabTargets) {
            boolean used = usedVocabKeys.contains(t.word.toLowerCase(Locale.US));
            TextView chip = new TextView(this);
            chip.setText(used ? ("✓ " + t.word) : t.word);
            chip.setTextSize(12);
            chip.setTypeface(null, android.graphics.Typeface.BOLD);
            chip.setBackgroundResource(used ? R.drawable.bg_badge_green : R.drawable.bg_badge_blue);
            chip.setTextColor(ThemeManager.fg(chip.getContext(), used ? 0xFF065F46 : 0xFF1D4ED8));
            chip.setPadding(pH, pV, pH, pV);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = (int) (6 * density);
            chip.setLayoutParams(lp);
            chip.setOnClickListener(v -> {
                insertWordIntoEditor(t.word);
                speakSingleWord(t.word);
                if (!t.meaning.isEmpty()) {
                    Toast.makeText(this, "💡 " + t.word + " = " + t.meaning, Toast.LENGTH_SHORT).show();
                }
            });
            layoutWritingVocabChips.addView(chip);
        }
    }

    private void insertWordIntoEditor(String word) {
        if (etWriting == null || word == null) return;
        int start = Math.max(etWriting.getSelectionStart(), 0);
        int end = Math.max(etWriting.getSelectionEnd(), 0);
        Editable editable = etWriting.getText();
        String prefix = (start > 0 && editable.charAt(start - 1) != ' ' && editable.charAt(start - 1) != '\n' && !"ja".equals(currentLang))
                ? " " : "";
        String suffix = "ja".equals(currentLang) ? "" : " ";
        editable.replace(Math.min(start, end), Math.max(start, end), prefix + word + suffix);
    }

    private void speakSingleWord(String word) {
        if (word == null || word.trim().isEmpty()) return;
        NaturalVoicePlayer.speak(this, word, currentLang, 0.95f);
    }

    private String getScopeKey() {
        return AiConversationHistoryManager.writingScopeKey(lessonId, currentLang);
    }

    private void confirmAndStartNewWritingSession() {
        String text = etWriting.getText().toString().trim();
        if (!text.isEmpty() || !lastRawResultJson.isEmpty()) {
            persistCurrentWritingSession();
            new AlertDialog.Builder(this)
                    .setTitle("✍️ Bài viết mới")
                    .setMessage("Bài viết hiện tại đã được lưu vào Lịch sử của bài này.\nBạn muốn tạo bài viết mới không?")
                    .setPositiveButton("Tạo bài mới", (d, w) -> startFreshWritingSession())
                    .setNegativeButton("Hủy", null)
                    .show();
        } else {
            startFreshWritingSession();
        }
    }

    private void startFreshWritingSession() {
        currentSessionId = AiConversationHistoryManager.newSessionId();
        lastRawResultJson = "";
        lastScoreLabel = "";
        lastSummaryText = "";
        lastImprovedVersion = "";
        etWriting.setText("");
        cardResult.setVisibility(View.GONE);
        loadDefaultPrompt();
        updateUsedVocabFromEditor("");
        Toast.makeText(this, "Đã tạo bài luyện viết mới!", Toast.LENGTH_SHORT).show();
    }

    private boolean restoreLatestSessionIfAvailable() {
        AiConversationHistoryManager.WritingSession latest =
                AiConversationHistoryManager.getLatestWritingSession(this, getScopeKey());
        if (latest == null) return false;
        applyWritingSession(latest);
        return true;
    }

    private void applyWritingSession(AiConversationHistoryManager.WritingSession s) {
        currentSessionId = s.sessionId;
        currentMode = s.mode;
        currentLevelIndex = Math.max(0, Math.min(s.levelIndex, 2));
        updateModeUI();
        if (spLevel != null) {
            isSpinnerInitialized = false;
            spLevel.setSelection(currentLevelIndex);
        }

        if (s.promptText != null && !s.promptText.isEmpty()) {
            currentPromptText = s.promptText;
            tvPromptText.setText(currentPromptText);
        } else {
            loadDefaultPrompt();
        }
        currentPromptHints = s.promptHints == null ? "" : s.promptHints;
        if (!currentPromptHints.isEmpty() && currentMode != MODE_FREE) {
            tvPromptHints.setVisibility(View.VISIBLE);
            tvPromptHints.setText(currentPromptHints.startsWith("💡") ? currentPromptHints : ("💡 " + currentPromptHints));
        } else if (currentMode != MODE_FREE && tvPromptHints.getText().length() == 0) {
            tvPromptHints.setVisibility(View.GONE);
        }

        etWriting.setText(s.userWriting == null ? "" : s.userWriting);
        updateWordCount(etWriting.getText().toString());
        updateUsedVocabFromEditor(etWriting.getText().toString());

        lastRawResultJson = s.rawResultJson == null ? "" : s.rawResultJson;
        lastScoreLabel = s.scoreLabel == null ? "" : s.scoreLabel;
        lastSummaryText = s.summary == null ? "" : s.summary;
        lastImprovedVersion = s.improved == null ? "" : s.improved;

        if (!lastRawResultJson.isEmpty()) {
            renderGradingCardWithoutSaving(s.userWriting == null ? "" : s.userWriting, lastRawResultJson);
        } else {
            cardResult.setVisibility(View.GONE);
        }
    }

    private void renderGradingCardWithoutSaving(String userText, String rawResponse) {
        // Re-uses the exact grading renderer without re-saving or auto-scrolling away from top
        String prevRaw = lastRawResultJson;
        displayGradingResultInternal(userText, rawResponse, false);
        lastRawResultJson = prevRaw;
    }

    private void persistCurrentWritingSession() {
        String text = etWriting == null ? "" : etWriting.getText().toString().trim();
        if (text.isEmpty() && lastRawResultJson.isEmpty()) return;
        if (currentSessionId.isEmpty()) {
            currentSessionId = AiConversationHistoryManager.newSessionId();
        }
        AiConversationHistoryManager.WritingSession s = new AiConversationHistoryManager.WritingSession();
        s.sessionId = currentSessionId;
        s.updatedAt = AiConversationHistoryManager.formatNow();
        s.lang = currentLang;
        s.mode = currentMode;
        s.levelIndex = currentLevelIndex;
        s.promptText = currentPromptText;
        s.promptHints = currentPromptHints;
        s.userWriting = text;
        s.scoreLabel = lastScoreLabel;
        s.summary = lastSummaryText;
        s.improved = lastImprovedVersion;
        s.rawResultJson = lastRawResultJson;
        s.usedVocabCount = usedVocabKeys.size();
        s.totalVocabCount = lessonVocabTargets.size();
        AiConversationHistoryManager.saveOrUpdateWritingSession(this, getScopeKey(), s);
    }

    private void showHistoryDialog() {
        persistCurrentWritingSession();
        List<AiConversationHistoryManager.WritingSession> sessions =
                AiConversationHistoryManager.getWritingSessions(this, getScopeKey());

        String dialogTitle = lessonTopic.isEmpty()
                ? "🕘 Lịch sử luyện viết"
                : "🕘 Lịch sử viết: " + lessonTopic;

        if (sessions.isEmpty()) {
            new AlertDialog.Builder(this)
                    .setTitle(dialogTitle)
                    .setMessage("Chưa có bài viết nào được lưu cho phần này.")
                    .setPositiveButton("+ Bài viết mới", (d, w) -> startFreshWritingSession())
                    .setNegativeButton("Đóng", null)
                    .show();
            return;
        }

        String[] labels = new String[sessions.size()];
        for (int i = 0; i < sessions.size(); i++) {
            AiConversationHistoryManager.WritingSession s = sessions.get(i);
            String mark = s.sessionId.equals(currentSessionId) ? "🟢 " : "✍️ ";
            String score = (s.scoreLabel != null && !s.scoreLabel.isEmpty()) ? ("[" + s.scoreLabel + "] ") : "[Nháp] ";
            String vocabInfo = s.totalVocabCount > 0 ? (" • " + s.usedVocabCount + "/" + s.totalVocabCount + " từ") : "";
            String snippet = s.userWriting == null ? "" : s.userWriting.replace('\n', ' ').trim();
            if (snippet.length() > 40) snippet = snippet.substring(0, 40) + "...";
            labels[i] = mark + score + s.updatedAt + vocabInfo + "\n" + snippet;
        }

        new AlertDialog.Builder(this)
                .setTitle(dialogTitle)
                .setItems(labels, (dialog, which) -> {
                    AiConversationHistoryManager.WritingSession picked = sessions.get(which);
                    applyWritingSession(picked);
                    Toast.makeText(this, "Đã mở lại bài viết (" + picked.updatedAt + ")", Toast.LENGTH_SHORT).show();
                })
                .setPositiveButton("+ Bài viết mới", (d, w) -> startFreshWritingSession())
                .setNeutralButton("Xóa lịch sử", (d, w) -> {
                    new AlertDialog.Builder(this)
                            .setTitle("Xóa toàn bộ lịch sử viết?")
                            .setMessage("Xóa tất cả bài viết đã lưu của bài này?")
                            .setPositiveButton("Xóa", (d2, w2) -> {
                                AiConversationHistoryManager.clearWritingSessions(this, getScopeKey());
                                Toast.makeText(this, "Đã xóa lịch sử luyện viết", Toast.LENGTH_SHORT).show();
                                startFreshWritingSession();
                            })
                            .setNegativeButton("Hủy", null)
                            .show();
                })
                .setNegativeButton("Đóng", null)
                .show();
    }

    @Override
    protected void onPause() {
        persistCurrentWritingSession();
        super.onPause();
    }

    private void initTts() {
        tts = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS) {
                isTtsReady = true;
                applyTtsLanguage();
            }
        });
    }

    private void applyTtsLanguage() {
        if (!isTtsReady || tts == null) return;
        Locale locale = "ja".equals(currentLang) ? Locale.JAPAN : Locale.US;
        int res = tts.setLanguage(locale);
        if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
            tts.setLanguage("ja".equals(currentLang) ? Locale.JAPANESE : Locale.ENGLISH);
        }
    }

    private void speakImprovedText() {
        if (lastImprovedVersion.isEmpty()) return;
        NaturalVoicePlayer.speak(this, lastImprovedVersion, currentLang, 0.95f);
    }

    @Override
    protected void onDestroy() {
        NaturalVoicePlayer.stop();
        if (tts != null) {
            try {
                tts.stop();
                tts.shutdown();
            } catch (Exception ignored) {
            }
            tts = null;
        }
        super.onDestroy();
    }
}
