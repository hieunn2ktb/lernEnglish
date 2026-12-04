package com.hieunn.learnenglish;

import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.View;
import android.view.inputmethod.EditorInfo;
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
import com.hieunn.learnenglish.db.AppDatabase;
import com.hieunn.learnenglish.db.VocabEntity;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class AiListeningActivity extends AppCompatActivity {

    public static final String EXTRA_LESSON_ID = "extra_lesson_id";
    public static final String EXTRA_LANGUAGE = "extra_language"; // "en" or "ja"
    public static final String EXTRA_LESSON_TOPIC = "extra_lesson_topic";
    public static final String EXTRA_LESSON_VOCAB = "extra_lesson_vocab";

    private static final int MODE_COMPREHENSION = 0;
    private static final int MODE_DICTATION = 1;
    private static final int MODE_FILL_BLANK = 2;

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

    private static class DialogueLine {
        final String speaker;
        final String text;
        final String translation;

        DialogueLine(String speaker, String text, String translation) {
            this.speaker = speaker == null ? "" : speaker.trim();
            this.text = text == null ? "" : text.trim();
            this.translation = translation == null ? "" : translation.trim();
        }
    }

    private static class CompQuestion {
        final String question;
        final List<String> options;
        final int correctIndex;
        final String explanation;
        int selectedIndex = -1;

        CompQuestion(String question, List<String> options, int correctIndex, String explanation) {
            this.question = question == null ? "" : question.trim();
            this.options = options;
            this.correctIndex = correctIndex;
            this.explanation = explanation == null ? "" : explanation.trim();
        }
    }

    private static class DictationItem {
        final String text;
        final String translation;
        final String focusWord;
        final String hint;
        String userAnswer = "";
        boolean graded = false;
        boolean passed = false;

        DictationItem(String text, String translation, String focusWord, String hint) {
            this.text = text == null ? "" : text.trim();
            this.translation = translation == null ? "" : translation.trim();
            this.focusWord = focusWord == null ? "" : focusWord.trim();
            this.hint = hint == null ? "" : hint.trim();
        }
    }

    private static class FillBlankItem {
        final String fullText;
        final String maskedText;
        final String missingWord;
        final String translation;
        final String hint;
        String userAnswer = "";
        boolean graded = false;
        boolean passed = false;

        FillBlankItem(String fullText, String maskedText, String missingWord, String translation, String hint) {
            this.fullText = fullText == null ? "" : fullText.trim();
            this.maskedText = maskedText == null ? "" : maskedText.trim();
            this.missingWord = missingWord == null ? "" : missingWord.trim();
            this.translation = translation == null ? "" : translation.trim();
            this.hint = hint == null ? "" : hint.trim();
        }
    }

    private int lessonId = -1;
    private String currentSessionId = "";
    private String currentLang = "en";
    private int currentLevelIndex = 0;
    private int currentMode = MODE_COMPREHENSION;
    private String lessonTopic = "";
    private String lessonVocab = "";

    private final List<LessonVocabTarget> lessonVocabTargets = new ArrayList<>();
    private final Set<String> featuredVocabKeys = new HashSet<>();

    // Current exercise state
    private String currentExerciseTitle = "";
    private String currentExerciseJson = "";

    // Comprehension state
    private final List<DialogueLine> compLines = new ArrayList<>();
    private final List<CompQuestion> compQuestions = new ArrayList<>();
    private boolean compShowTranscript = false;
    private boolean compShowTranslation = false;
    private boolean compGraded = false;

    // Dictation state
    private final List<DictationItem> dictationItems = new ArrayList<>();
    private int dictIndex = 0;
    private boolean dictShowHint = false;
    private boolean dictShowAnswer = false;

    // Fill-blank state
    private final List<FillBlankItem> fillItems = new ArrayList<>();
    private int fillIndex = 0;
    private boolean fillShowHint = false;

    // Audio / TTS state
    private TextToSpeech tts;
    private boolean isTtsReady = false;
    private float speechRate = 0.95f;
    private boolean isPlayingSequence = false;
    private int playingLineIndex = -1;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private boolean isSpinnerInitialized = false;

    // Views
    private TextView tvSubtitle;
    private TextView btnLangEn, btnLangJa;
    private Spinner spLevel;
    private TextView chipModeComprehension, chipModeDictation, chipModeFillBlank;
    private View layoutListeningVocabBar;
    private TextView tvListeningVocabProgress;
    private LinearLayout layoutListeningVocabChips;
    private View bannerApiKey;
    private ScrollView scrollListening;
    private TextView tvExerciseTitle, tvExerciseMeta, btnGenerateExercise, btnOfflineExercise;
    private View layoutLoading;
    private TextView tvLoadingText;

    // Comprehension Views
    private View layoutComprehension;
    private Button btnCompPlayStop, btnCheckCompAnswers;
    private TextView tvCompPlayStatus, btnSpeedSlow, btnSpeedNormal, btnSpeedFast;
    private TextView btnToggleTranscript, btnToggleCompTranslation, tvCompScoreBanner;
    private LinearLayout layoutTranscriptContainer, layoutCompQuestions;

    // Dictation Views
    private View layoutDictation;
    private TextView btnDictPrev, tvDictProgress, btnDictNext;
    private Button btnDictPlayNormal, btnDictPlaySlow, btnDictClear, btnDictCheck, btnDictNextAfterCheck;
    private TextView btnDictToggleHint, btnDictToggleAnswer, tvDictHintBox, tvDictAnswerBox;
    private EditText etDictInput;
    private View layoutDictResult;
    private TextView tvDictAccuracy, tvDictDiff, tvDictTranslation;

    // Fill-blank Views
    private View layoutFillBlank;
    private TextView btnFillPrev, tvFillProgress, btnFillNext;
    private Button btnFillPlayNormal, btnFillPlaySlow, btnFillCheck, btnFillNextAfterCheck;
    private TextView tvFillSentence, btnFillToggleHint, btnFillToggleAnswer, tvFillHintBox;
    private EditText etFillInput;
    private View layoutFillResult;
    private TextView tvFillStatus, tvFillFullSentence, tvFillTranslation;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_ai_listening);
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
        updateSpeedUI();
        updateApiKeyBanner();
        renderLessonVocabChips();

        if (!restoreLatestSessionIfAvailable()) {
            currentSessionId = AiConversationHistoryManager.newSessionId();
            if (GeminiConfig.hasApiKey(this)) {
                generateAiExercise();
            } else if (canGenerateOfflineFallback()) {
                // Nếu chưa có API key mà là bài tiếng Anh có câu ví dụ -> tạo ngay bài nghe điền từ offline
                currentMode = MODE_FILL_BLANK;
                updateModeUI();
                generateOfflineExercise();
            } else {
                renderEmptyPromptState();
            }
        }
    }

    private void initViews() {
        ImageButton btnBack = findViewById(R.id.btnBack);
        btnBack.setOnClickListener(v -> finish());

        ImageButton btnSettings = findViewById(R.id.btnSettings);
        btnSettings.setOnClickListener(v -> openSettings());

        TextView btnNewListening = findViewById(R.id.btnNewListening);
        btnNewListening.setOnClickListener(v -> startNewListeningSession());

        TextView btnHistory = findViewById(R.id.btnHistory);
        btnHistory.setOnClickListener(v -> showHistoryDialog());

        tvSubtitle = findViewById(R.id.tvSubtitle);
        if (!lessonTopic.isEmpty()) {
            tvSubtitle.setText("📚 " + lessonTopic);
        }

        btnLangEn = findViewById(R.id.btnLangEn);
        btnLangJa = findViewById(R.id.btnLangJa);
        spLevel = findViewById(R.id.spLevel);

        chipModeComprehension = findViewById(R.id.chipModeComprehension);
        chipModeDictation = findViewById(R.id.chipModeDictation);
        chipModeFillBlank = findViewById(R.id.chipModeFillBlank);

        layoutListeningVocabBar = findViewById(R.id.layoutListeningVocabBar);
        tvListeningVocabProgress = findViewById(R.id.tvListeningVocabProgress);
        layoutListeningVocabChips = findViewById(R.id.layoutListeningVocabChips);
        bannerApiKey = findViewById(R.id.bannerApiKey);
        scrollListening = findViewById(R.id.scrollListening);

        tvExerciseTitle = findViewById(R.id.tvExerciseTitle);
        tvExerciseMeta = findViewById(R.id.tvExerciseMeta);
        btnGenerateExercise = findViewById(R.id.btnGenerateExercise);
        btnOfflineExercise = findViewById(R.id.btnOfflineExercise);
        layoutLoading = findViewById(R.id.layoutLoading);
        tvLoadingText = findViewById(R.id.tvLoadingText);

        // Comprehension
        layoutComprehension = findViewById(R.id.layoutComprehension);
        btnCompPlayStop = findViewById(R.id.btnCompPlayStop);
        tvCompPlayStatus = findViewById(R.id.tvCompPlayStatus);
        btnSpeedSlow = findViewById(R.id.btnSpeedSlow);
        btnSpeedNormal = findViewById(R.id.btnSpeedNormal);
        btnSpeedFast = findViewById(R.id.btnSpeedFast);
        btnToggleTranscript = findViewById(R.id.btnToggleTranscript);
        btnToggleCompTranslation = findViewById(R.id.btnToggleCompTranslation);
        layoutTranscriptContainer = findViewById(R.id.layoutTranscriptContainer);
        layoutCompQuestions = findViewById(R.id.layoutCompQuestions);
        tvCompScoreBanner = findViewById(R.id.tvCompScoreBanner);
        btnCheckCompAnswers = findViewById(R.id.btnCheckCompAnswers);

        // Dictation
        layoutDictation = findViewById(R.id.layoutDictation);
        btnDictPrev = findViewById(R.id.btnDictPrev);
        tvDictProgress = findViewById(R.id.tvDictProgress);
        btnDictNext = findViewById(R.id.btnDictNext);
        btnDictPlayNormal = findViewById(R.id.btnDictPlayNormal);
        btnDictPlaySlow = findViewById(R.id.btnDictPlaySlow);
        btnDictToggleHint = findViewById(R.id.btnDictToggleHint);
        btnDictToggleAnswer = findViewById(R.id.btnDictToggleAnswer);
        tvDictHintBox = findViewById(R.id.tvDictHintBox);
        tvDictAnswerBox = findViewById(R.id.tvDictAnswerBox);
        etDictInput = findViewById(R.id.etDictInput);
        btnDictClear = findViewById(R.id.btnDictClear);
        btnDictCheck = findViewById(R.id.btnDictCheck);
        layoutDictResult = findViewById(R.id.layoutDictResult);
        tvDictAccuracy = findViewById(R.id.tvDictAccuracy);
        tvDictDiff = findViewById(R.id.tvDictDiff);
        tvDictTranslation = findViewById(R.id.tvDictTranslation);
        btnDictNextAfterCheck = findViewById(R.id.btnDictNextAfterCheck);

        // Fill-blank
        layoutFillBlank = findViewById(R.id.layoutFillBlank);
        btnFillPrev = findViewById(R.id.btnFillPrev);
        tvFillProgress = findViewById(R.id.tvFillProgress);
        btnFillNext = findViewById(R.id.btnFillNext);
        btnFillPlayNormal = findViewById(R.id.btnFillPlayNormal);
        btnFillPlaySlow = findViewById(R.id.btnFillPlaySlow);
        tvFillSentence = findViewById(R.id.tvFillSentence);
        btnFillToggleHint = findViewById(R.id.btnFillToggleHint);
        btnFillToggleAnswer = findViewById(R.id.btnFillToggleAnswer);
        tvFillHintBox = findViewById(R.id.tvFillHintBox);
        etFillInput = findViewById(R.id.etFillInput);
        btnFillCheck = findViewById(R.id.btnFillCheck);
        layoutFillResult = findViewById(R.id.layoutFillResult);
        tvFillStatus = findViewById(R.id.tvFillStatus);
        tvFillFullSentence = findViewById(R.id.tvFillFullSentence);
        tvFillTranslation = findViewById(R.id.tvFillTranslation);
        btnFillNextAfterCheck = findViewById(R.id.btnFillNextAfterCheck);

        // Strict EN / JA lock
        boolean isEnMode = "en".equals(currentLang);
        btnLangEn.setVisibility(isEnMode ? View.VISIBLE : View.GONE);
        btnLangJa.setVisibility(isEnMode ? View.GONE : View.VISIBLE);
        if (isEnMode) {
            VocabItem.attachEnglishOnlyFilter(etDictInput, () -> "en".equals(currentLang));
            VocabItem.attachEnglishOnlyFilter(etFillInput, () -> "en".equals(currentLang));
        }

        bannerApiKey.setOnClickListener(v -> openSettings());

        // Mode switches
        chipModeComprehension.setOnClickListener(v -> switchMode(MODE_COMPREHENSION));
        chipModeDictation.setOnClickListener(v -> switchMode(MODE_DICTATION));
        chipModeFillBlank.setOnClickListener(v -> switchMode(MODE_FILL_BLANK));

        btnGenerateExercise.setOnClickListener(v -> {
            currentSessionId = AiConversationHistoryManager.newSessionId();
            generateAiExercise();
        });
        btnOfflineExercise.setOnClickListener(v -> {
            currentSessionId = AiConversationHistoryManager.newSessionId();
            generateOfflineExercise();
        });

        // Comprehension listeners
        btnCompPlayStop.setOnClickListener(v -> {
            if (isPlayingSequence) {
                stopAudioPlayback();
            } else {
                startComprehensionPlayback(0);
            }
        });
        btnSpeedSlow.setOnClickListener(v -> setPlaybackSpeed(0.7f));
        btnSpeedNormal.setOnClickListener(v -> setPlaybackSpeed(0.95f));
        btnSpeedFast.setOnClickListener(v -> setPlaybackSpeed(1.15f));

        btnToggleTranscript.setOnClickListener(v -> {
            compShowTranscript = !compShowTranscript;
            renderTranscriptView();
        });
        btnToggleCompTranslation.setOnClickListener(v -> {
            compShowTranslation = !compShowTranslation;
            if (compShowTranslation && !compShowTranscript) {
                compShowTranscript = true;
            }
            renderTranscriptView();
        });
        btnCheckCompAnswers.setOnClickListener(v -> gradeComprehension());

        // Dictation listeners
        btnDictPrev.setOnClickListener(v -> moveDictation(-1));
        btnDictNext.setOnClickListener(v -> moveDictation(1));
        btnDictPlayNormal.setOnClickListener(v -> speakCurrentDictation(0.95f));
        btnDictPlaySlow.setOnClickListener(v -> speakCurrentDictation(0.68f));
        btnDictToggleHint.setOnClickListener(v -> {
            dictShowHint = !dictShowHint;
            renderDictationItem();
        });
        btnDictToggleAnswer.setOnClickListener(v -> {
            dictShowAnswer = !dictShowAnswer;
            renderDictationItem();
        });
        btnDictClear.setOnClickListener(v -> etDictInput.setText(""));
        btnDictCheck.setOnClickListener(v -> checkCurrentDictation());
        btnDictNextAfterCheck.setOnClickListener(v -> {
            if (dictIndex < dictationItems.size() - 1) {
                moveDictation(1);
            } else {
                Toast.makeText(this, "🎉 Đã hoàn thành toàn bộ bài chép chính tả!", Toast.LENGTH_SHORT).show();
            }
        });

        // Fill-blank listeners
        btnFillPrev.setOnClickListener(v -> moveFillBlank(-1));
        btnFillNext.setOnClickListener(v -> moveFillBlank(1));
        btnFillPlayNormal.setOnClickListener(v -> speakCurrentFillBlank(0.95f));
        btnFillPlaySlow.setOnClickListener(v -> speakCurrentFillBlank(0.68f));
        btnFillToggleHint.setOnClickListener(v -> {
            fillShowHint = !fillShowHint;
            renderFillBlankItem();
        });
        btnFillToggleAnswer.setOnClickListener(v -> revealCurrentFillBlankAnswer());
        btnFillCheck.setOnClickListener(v -> checkCurrentFillBlank());
        etFillInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                checkCurrentFillBlank();
                return true;
            }
            return false;
        });
        tvFillFullSentence.setOnClickListener(v -> speakCurrentFillBlank(0.92f));
        btnFillNextAfterCheck.setOnClickListener(v -> {
            if (fillIndex < fillItems.size() - 1) {
                moveFillBlank(1);
            } else {
                Toast.makeText(this, "🎉 Đã hoàn thành toàn bộ bài nghe điền từ!", Toast.LENGTH_SHORT).show();
            }
        });
    }

    // ==================== TTS ENGINE ====================

    private void initTts() {
        tts = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS) {
                isTtsReady = true;
                applyTtsLanguage();
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override
                    public void onStart(String utteranceId) {
                    }

                    @Override
                    public void onDone(String utteranceId) {
                        if (utteranceId != null && utteranceId.startsWith("comp_seq_")) {
                            mainHandler.post(() -> onSequenceLineFinished());
                        }
                    }

                    @Override
                    public void onError(String utteranceId) {
                        if (utteranceId != null && utteranceId.startsWith("comp_seq_")) {
                            mainHandler.post(() -> stopAudioPlayback());
                        }
                    }
                });
            }
        });
    }

    private void applyTtsLanguage() {
        if (!isTtsReady || tts == null) return;
        Locale locale = "ja".equals(currentLang) ? Locale.JAPANESE : Locale.US;
        tts.setLanguage(locale);
    }

    private void speakSingleText(String text, float rate, float pitch) {
        if (!isTtsReady || tts == null || text == null || text.trim().isEmpty()) {
            Toast.makeText(this, "Đang khởi tạo giọng đọc, vui lòng thử lại...", Toast.LENGTH_SHORT).show();
            return;
        }
        stopAudioPlayback();
        applyTtsLanguage();
        tts.setSpeechRate(rate);
        tts.setPitch(pitch);
        String clean = "ja".equals(currentLang) ? VocabItem.getCleanSpeechText(text) : text.trim();
        tts.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "listen_single_" + System.currentTimeMillis());
    }

    private void startComprehensionPlayback(int startIndex) {
        if (!isTtsReady || tts == null) {
            Toast.makeText(this, "Giọng đọc chưa sẵn sàng, vui lòng chờ 1 giây...", Toast.LENGTH_SHORT).show();
            return;
        }
        if (compLines.isEmpty()) return;
        stopAudioPlayback();
        isPlayingSequence = true;
        playingLineIndex = Math.max(0, startIndex);
        speakCurrentSequenceLine();
    }

    private void speakCurrentSequenceLine() {
        if (!isPlayingSequence || playingLineIndex < 0 || playingLineIndex >= compLines.size()) {
            stopAudioPlayback();
            return;
        }
        DialogueLine line = compLines.get(playingLineIndex);
        btnCompPlayStop.setText("⏹ Dừng đọc");
        String speakerPrefix = line.speaker.isEmpty() ? "" : (line.speaker + ": ");
        tvCompPlayStatus.setText("🔊 Đang đọc câu " + (playingLineIndex + 1) + "/" + compLines.size()
                + (speakerPrefix.isEmpty() ? "" : " (" + line.speaker + ")"));
        if (compShowTranscript) {
            renderTranscriptView();
        }

        applyTtsLanguage();
        tts.setSpeechRate(speechRate);
        // Subtle pitch distinction for multi-speaker dialogues
        float pitch = (playingLineIndex % 2 == 1) ? 1.12f : 0.98f;
        tts.setPitch(pitch);
        String clean = "ja".equals(currentLang) ? VocabItem.getCleanSpeechText(line.text) : line.text;
        tts.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "comp_seq_" + playingLineIndex + "_" + System.currentTimeMillis());
    }

    private void onSequenceLineFinished() {
        if (!isPlayingSequence) return;
        playingLineIndex++;
        if (playingLineIndex < compLines.size()) {
            mainHandler.postDelayed(this::speakCurrentSequenceLine, 350);
        } else {
            isPlayingSequence = false;
            playingLineIndex = -1;
            btnCompPlayStop.setText("▶ Nghe lại toàn bài");
            tvCompPlayStatus.setText("✅ Đã phát xong (" + compLines.size() + " câu)");
            if (compShowTranscript) {
                renderTranscriptView();
            }
        }
    }

    private void stopAudioPlayback() {
        mainHandler.removeCallbacksAndMessages(null);
        isPlayingSequence = false;
        playingLineIndex = -1;
        if (tts != null) {
            tts.stop();
        }
        if (btnCompPlayStop != null) {
            btnCompPlayStop.setText("▶ Nghe toàn bài");
        }
        if (tvCompPlayStatus != null && !compLines.isEmpty()) {
            tvCompPlayStatus.setText("Sẵn sàng • " + compLines.size() + " câu");
        }
        if (compShowTranscript) {
            renderTranscriptView();
        }
    }

    private void setPlaybackSpeed(float rate) {
        speechRate = rate;
        updateSpeedUI();
        if (isPlayingSequence && playingLineIndex >= 0) {
            speakCurrentSequenceLine();
        }
    }

    private void updateSpeedUI() {
        styleSmallChip(btnSpeedSlow, speechRate <= 0.75f);
        styleSmallChip(btnSpeedNormal, speechRate > 0.75f && speechRate <= 1.05f);
        styleSmallChip(btnSpeedFast, speechRate > 1.05f);
    }

    private void styleSmallChip(TextView chip, boolean selected) {
        if (chip == null) return;
        chip.setBackgroundResource(selected ? R.drawable.bg_chip_selected : R.drawable.bg_chip_unselected);
        chip.setTextColor(selected ? 0xFFFFFFFF : 0xFF4B5563);
    }

    // ==================== CONTROLS & MODE SWITCHING ====================

    private void setupLevelSpinner() {
        String[] levels = "ja".equals(currentLang) ? LEVELS_JA : LEVELS_EN;
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, levels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        isSpinnerInitialized = false;
        spLevel.setAdapter(adapter);
        if (currentLevelIndex >= levels.length) currentLevelIndex = 0;
        spLevel.setSelection(currentLevelIndex);
        spLevel.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (!isSpinnerInitialized) {
                    isSpinnerInitialized = true;
                    return;
                }
                currentLevelIndex = position;
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
    }

    private void updateLanguageUI() {
        boolean isEn = "en".equals(currentLang);
        btnLangEn.setBackgroundResource(isEn ? R.drawable.bg_chip_selected : R.drawable.bg_chip_unselected);
        btnLangEn.setTextColor(isEn ? 0xFFFFFFFF : 0xFF4B5563);
        btnLangJa.setBackgroundResource(!isEn ? R.drawable.bg_chip_selected : R.drawable.bg_chip_unselected);
        btnLangJa.setTextColor(!isEn ? 0xFFFFFFFF : 0xFF4B5563);

        etDictInput.setHint(isEn
                ? "Nhập câu tiếng Anh bạn nghe được..."
                : "Nhập câu tiếng Nhật bạn nghe được (Hiragana/Kanji)...");
        etFillInput.setHint(isEn
                ? "Nhập từ tiếng Anh còn thiếu..."
                : "Nhập từ tiếng Nhật còn thiếu...");
    }

    private void switchMode(int mode) {
        if (currentMode == mode) return;
        stopAudioPlayback();
        currentMode = mode;
        updateModeUI();
        boolean hasDataForMode = (mode == MODE_COMPREHENSION && !compLines.isEmpty())
                || (mode == MODE_DICTATION && !dictationItems.isEmpty())
                || (mode == MODE_FILL_BLANK && !fillItems.isEmpty());
        if (!hasDataForMode) {
            currentSessionId = AiConversationHistoryManager.newSessionId();
            if (GeminiConfig.hasApiKey(this)) {
                generateAiExercise();
            } else if (canGenerateOfflineFallback() && mode != MODE_COMPREHENSION) {
                generateOfflineExercise();
            } else {
                renderEmptyPromptState();
            }
        }
    }

    private void updateModeUI() {
        styleSmallChip(chipModeComprehension, currentMode == MODE_COMPREHENSION);
        styleSmallChip(chipModeDictation, currentMode == MODE_DICTATION);
        styleSmallChip(chipModeFillBlank, currentMode == MODE_FILL_BLANK);

        layoutComprehension.setVisibility(currentMode == MODE_COMPREHENSION && !compLines.isEmpty() ? View.VISIBLE : View.GONE);
        layoutDictation.setVisibility(currentMode == MODE_DICTATION && !dictationItems.isEmpty() ? View.VISIBLE : View.GONE);
        layoutFillBlank.setVisibility(currentMode == MODE_FILL_BLANK && !fillItems.isEmpty() ? View.VISIBLE : View.GONE);

        btnOfflineExercise.setVisibility(canGenerateOfflineFallback() && currentMode != MODE_COMPREHENSION
                ? View.VISIBLE : View.GONE);
    }

    private void updateApiKeyBanner() {
        bannerApiKey.setVisibility(GeminiConfig.hasApiKey(this) ? View.GONE : View.VISIBLE);
    }

    private void openSettings() {
        GeminiConfig.showSettingsDialog(this, () -> {
            updateApiKeyBanner();
            Toast.makeText(this, "Đã lưu cấu hình Gemini AI!", Toast.LENGTH_SHORT).show();
        });
    }

    private void startNewListeningSession() {
        stopAudioPlayback();
        currentSessionId = AiConversationHistoryManager.newSessionId();
        if (GeminiConfig.hasApiKey(this)) {
            generateAiExercise();
        } else if (canGenerateOfflineFallback() && currentMode != MODE_COMPREHENSION) {
            generateOfflineExercise();
        } else {
            openSettings();
        }
    }

    private void renderEmptyPromptState() {
        layoutComprehension.setVisibility(View.GONE);
        layoutDictation.setVisibility(View.GONE);
        layoutFillBlank.setVisibility(View.GONE);
        tvExerciseTitle.setText("Chưa có bài nghe cho chế độ này");
        tvExerciseMeta.setText(GeminiConfig.hasApiKey(this)
                ? "Bấm \"✨ Tạo đề AI\" để tạo bài nghe từ từ vựng bài học"
                : "Nhập Gemini API Key hoặc dùng \"⚡ Đề nhanh\" (Chép chính tả / Điền từ)");
    }

    // ==================== AI EXERCISE GENERATION ====================

    private void generateAiExercise() {
        if (!GeminiConfig.hasApiKey(this)) {
            Toast.makeText(this, "Vui lòng nhập Gemini API Key để AI tạo đề nghe.", Toast.LENGTH_SHORT).show();
            openSettings();
            return;
        }
        stopAudioPlayback();
        setLoading(true, "✨ Gemini đang soạn bài luyện nghe...");

        boolean isJa = "ja".equals(currentLang);
        String langName = isJa ? "Japanese" : "English";
        String level = (isJa ? LEVELS_JA : LEVELS_EN)[currentLevelIndex];
        String vocabList = buildTargetVocabListForPrompt(12);
        String topicCtx = lessonTopic.isEmpty()
                ? "Everyday practical conversation"
                : ("Lesson topic: " + lessonTopic);

        String systemPrompt;
        String userPrompt;

        if (currentMode == MODE_COMPREHENSION) {
            systemPrompt = "You are a professional " + langName + " listening exam designer for Vietnamese learners.\n"
                    + "Respond ONLY with a valid JSON object matching this exact schema:\n"
                    + "{\n"
                    + "  \"title\": \"Short Vietnamese title for this listening passage\",\n"
                    + "  \"lines\": [\n"
                    + "    {\"speaker\": \"A\", \"text\": \"Natural sentence in " + langName + "\", \"translation\": \"Vietnamese translation\"}\n"
                    + "  ],\n"
                    + "  \"questions\": [\n"
                    + "    {\"question\": \"Question in Vietnamese (or simple " + langName + ")\", \"options\": [\"Option 1\", \"Option 2\", \"Option 3\", \"Option 4\"], \"correctIndex\": 0, \"explanation\": \"Short explanation in Vietnamese\"}\n"
                    + "  ]\n"
                    + "}\n"
                    + "STRICT RULES:\n"
                    + "- Create 5 to 6 natural spoken lines (short everyday dialogue between two speakers like Anna/Ben or A/B).\n"
                    + "- Create exactly 3 or 4 multiple-choice questions with 4 distinct options each (do NOT prefix A/B/C/D inside option text).\n"
                    + "- correctIndex must be 0, 1, 2, or 3.\n"
                    + "- " + (isJa ? "Write Japanese lines naturally using level-appropriate Hiragana/Katakana/Kanji (no romaji)."
                    : "Write strictly natural English ONLY (no Japanese characters).");

            userPrompt = "Create a fresh listening comprehension dialogue.\n"
                    + "Level: " + level + "\n"
                    + topicCtx + "\n"
                    + (vocabList.isEmpty() ? "" : "MUST naturally weave in several of these lesson vocabulary words: " + vocabList + "\n")
                    + "Variation seed: " + System.currentTimeMillis();
        } else if (currentMode == MODE_DICTATION) {
            systemPrompt = "You are a " + langName + " dictation listening coach for Vietnamese learners.\n"
                    + "Respond ONLY with a valid JSON object matching this exact schema:\n"
                    + "{\n"
                    + "  \"title\": \"Short Vietnamese title\",\n"
                    + "  \"sentences\": [\n"
                    + "    {\"text\": \"Clear natural sentence in " + langName + " (6-12 words)\", \"translation\": \"Vietnamese translation\", \"focusWord\": \"key lesson word used\", \"hint\": \"Short Vietnamese hint\"}\n"
                    + "  ]\n"
                    + "}\n"
                    + "STRICT RULES:\n"
                    + "- Create exactly 5 everyday spoken sentences suitable for dictation.\n"
                    + "- Avoid obscure proper nouns or tricky punctuation.\n"
                    + "- " + (isJa ? "Write Japanese cleanly in level-appropriate Kana/Kanji."
                    : "Write strictly natural English ONLY.");

            userPrompt = "Create 5 dictation listening sentences.\n"
                    + "Level: " + level + "\n"
                    + topicCtx + "\n"
                    + (vocabList.isEmpty() ? "" : "Use these lesson vocabulary words across the 5 sentences: " + vocabList + "\n")
                    + "Variation seed: " + System.currentTimeMillis();
        } else {
            systemPrompt = "You are a " + langName + " listening cloze (fill-in-the-blank) teacher for Vietnamese learners.\n"
                    + "Respond ONLY with a valid JSON object matching this exact schema:\n"
                    + "{\n"
                    + "  \"title\": \"Short Vietnamese title\",\n"
                    + "  \"sentences\": [\n"
                    + "    {\"fullText\": \"Complete natural sentence in " + langName + "\", \"maskedText\": \"Same sentence with the target word replaced by ______\", \"missingWord\": \"exact single word or short phrase removed\", \"translation\": \"Vietnamese translation\", \"hint\": \"Vietnamese meaning of the missing word\"}\n"
                    + "  ]\n"
                    + "}\n"
                    + "STRICT RULES:\n"
                    + "- Create exactly 5 sentences.\n"
                    + "- missingWord MUST appear verbatim in fullText, and maskedText MUST replace missingWord with ______.\n"
                    + "- Prefer missingWord from the lesson vocabulary list.\n"
                    + "- " + (isJa ? "Write Japanese cleanly." : "Write strictly natural English ONLY.");

            userPrompt = "Create 5 fill-in-the-blank listening sentences.\n"
                    + "Level: " + level + "\n"
                    + topicCtx + "\n"
                    + (vocabList.isEmpty() ? "" : "Prioritize blanking out these lesson vocabulary words: " + vocabList + "\n")
                    + "Variation seed: " + System.currentTimeMillis();
        }

        final int requestedMode = currentMode;
        GeminiApiClient.generateContent(this, systemPrompt, userPrompt, true, new GeminiApiClient.Callback() {
            @Override
            public void onSuccess(String responseText) {
                setLoading(false, null);
                if (requestedMode != currentMode) return;
                JSONObject json = GeminiApiClient.extractJsonObject(responseText);
                if (json == null || !applyExerciseJson(requestedMode, json, true)) {
                    Toast.makeText(AiListeningActivity.this, "Không đọc được đề AI trả về. Vui lòng thử lại!", Toast.LENGTH_LONG).show();
                }
            }

            @Override
            public void onError(String errorMessage) {
                setLoading(false, null);
                Toast.makeText(AiListeningActivity.this, "Lỗi AI: " + errorMessage, Toast.LENGTH_LONG).show();
            }
        });
    }

    // ==================== OFFLINE FALLBACK FOR ENGLISH LESSONS ====================

    private boolean canGenerateOfflineFallback() {
        return "en".equals(currentLang) && !lessonVocabTargets.isEmpty();
    }

    private void generateOfflineExercise() {
        if (!canGenerateOfflineFallback()) {
            Toast.makeText(this, "Không có từ vựng bài học để tạo đề nhanh offline.", Toast.LENGTH_SHORT).show();
            return;
        }
        stopAudioPlayback();
        List<LessonVocabTarget> pool = new ArrayList<>(lessonVocabTargets);
        Collections.shuffle(pool);

        JSONArray sentencesArr = new JSONArray();
        for (LessonVocabTarget target : pool) {
            if (sentencesArr.length() >= 5) break;
            EnglishExampleManager.ExampleSentence ex = EnglishExampleManager.getExample(this, target.word);
            if (ex == null || ex.english.isEmpty()) continue;

            try {
                if (currentMode == MODE_DICTATION) {
                    JSONObject item = new JSONObject();
                    item.put("text", ex.english);
                    item.put("translation", ex.vietnamese);
                    item.put("focusWord", target.word);
                    item.put("hint", "Từ trọng tâm: " + target.word + (target.meaning.isEmpty() ? "" : " (" + target.meaning + ")"));
                    sentencesArr.put(item);
                } else {
                    String cleanWord = target.word.trim();
                    if (cleanWord.toLowerCase(Locale.US).startsWith("to ")) {
                        cleanWord = cleanWord.substring(3).trim();
                    }
                    Pattern p = Pattern.compile("\\b" + Pattern.quote(cleanWord) + "\\w*\\b", Pattern.CASE_INSENSITIVE);
                    Matcher m = p.matcher(ex.english);
                    String matchedForm;
                    String masked;
                    if (m.find()) {
                        matchedForm = m.group();
                        masked = ex.english.substring(0, m.start()) + "______" + ex.english.substring(m.end());
                    } else {
                        continue;
                    }
                    JSONObject item = new JSONObject();
                    item.put("fullText", ex.english);
                    item.put("maskedText", masked);
                    item.put("missingWord", matchedForm);
                    item.put("translation", ex.vietnamese);
                    item.put("hint", target.meaning.isEmpty() ? ("Gồm " + matchedForm.length() + " chữ cái") : target.meaning);
                    sentencesArr.put(item);
                }
            } catch (Exception ignored) {
            }
        }

        if (sentencesArr.length() == 0) {
            Toast.makeText(this, "Chưa có sẵn câu ví dụ offline cho bài này. Hãy dùng Tạo đề AI!", Toast.LENGTH_SHORT).show();
            return;
        }

        try {
            JSONObject root = new JSONObject();
            String prefix = currentMode == MODE_DICTATION ? "Chép chính tả nhanh: " : "Nghe điền từ nhanh: ";
            root.put("title", prefix + (lessonTopic.isEmpty() ? "Từ vựng bài học" : lessonTopic));
            root.put("sentences", sentencesArr);
            applyExerciseJson(currentMode, root, true);
        } catch (Exception e) {
            Toast.makeText(this, "Không thể tạo đề nhanh.", Toast.LENGTH_SHORT).show();
        }
    }

    // ==================== PARSING & RENDERING ====================

    private boolean applyExerciseJson(int mode, JSONObject json, boolean persist) {
        if (json == null) return false;
        currentExerciseTitle = json.optString("title", "Bài luyện nghe");
        currentExerciseJson = json.toString();

        if (mode == MODE_COMPREHENSION) {
            compLines.clear();
            compQuestions.clear();
            compShowTranscript = false;
            compShowTranslation = false;
            compGraded = false;

            JSONArray linesArr = json.optJSONArray("lines");
            if (linesArr != null) {
                for (int i = 0; i < linesArr.length(); i++) {
                    JSONObject lo = linesArr.optJSONObject(i);
                    if (lo == null) continue;
                    String t = lo.optString("text", "").trim();
                    if (!t.isEmpty()) {
                        compLines.add(new DialogueLine(
                                lo.optString("speaker", ""),
                                t,
                                lo.optString("translation", "")
                        ));
                    }
                }
            }

            JSONArray qArr = json.optJSONArray("questions");
            if (qArr != null) {
                for (int i = 0; i < qArr.length(); i++) {
                    JSONObject qo = qArr.optJSONObject(i);
                    if (qo == null) continue;
                    String qText = qo.optString("question", "").trim();
                    JSONArray optsArr = qo.optJSONArray("options");
                    List<String> opts = new ArrayList<>();
                    if (optsArr != null) {
                        for (int j = 0; j < optsArr.length(); j++) {
                            String ov = optsArr.optString(j, "").trim();
                            if (!ov.isEmpty()) opts.add(ov);
                        }
                    }
                    int correctIdx = qo.optInt("correctIndex", 0);
                    if (correctIdx < 0 || correctIdx >= opts.size()) correctIdx = 0;
                    if (!qText.isEmpty() && opts.size() >= 2) {
                        compQuestions.add(new CompQuestion(qText, opts, correctIdx, qo.optString("explanation", "")));
                    }
                }
            }

            if (compLines.isEmpty()) return false;

            tvExerciseTitle.setText("🎧 " + currentExerciseTitle);
            tvExerciseMeta.setText(compLines.size() + " câu hội thoại • " + compQuestions.size() + " câu hỏi trắc nghiệm");
            tvCompPlayStatus.setText("Sẵn sàng • " + compLines.size() + " câu");
            tvCompScoreBanner.setVisibility(View.GONE);
            btnCheckCompAnswers.setEnabled(true);
            btnCheckCompAnswers.setText("✅ Kiểm tra đáp án");
            updateModeUI();
            renderTranscriptView();
            renderComprehensionQuestions();
            updateFeaturedVocabFromCurrentExercise();
            if (persist) persistCurrentSession("", 0, compQuestions.size());
            return true;

        } else if (mode == MODE_DICTATION) {
            dictationItems.clear();
            dictIndex = 0;
            dictShowHint = false;
            dictShowAnswer = false;

            JSONArray arr = json.optJSONArray("sentences");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    String t = o.optString("text", "").trim();
                    if (!t.isEmpty()) {
                        dictationItems.add(new DictationItem(
                                t,
                                o.optString("translation", ""),
                                o.optString("focusWord", ""),
                                o.optString("hint", "")
                        ));
                    }
                }
            }
            if (dictationItems.isEmpty()) return false;

            tvExerciseTitle.setText("⌨️ " + currentExerciseTitle);
            tvExerciseMeta.setText("Chép chính tả • " + dictationItems.size() + " câu");
            updateModeUI();
            renderDictationItem();
            updateFeaturedVocabFromCurrentExercise();
            if (persist) persistCurrentSession("", 0, dictationItems.size());
            return true;

        } else {
            fillItems.clear();
            fillIndex = 0;
            fillShowHint = false;

            JSONArray arr = json.optJSONArray("sentences");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    String full = o.optString("fullText", "").trim();
                    String masked = o.optString("maskedText", "").trim();
                    String missing = o.optString("missingWord", "").trim();
                    if (full.isEmpty() || missing.isEmpty()) continue;
                    if (masked.isEmpty() || !masked.contains("_")) {
                        masked = full.replaceFirst("(?i)" + Pattern.quote(missing), "______");
                    }
                    fillItems.add(new FillBlankItem(
                            full,
                            masked,
                            missing,
                            o.optString("translation", ""),
                            o.optString("hint", "")
                    ));
                }
            }
            if (fillItems.isEmpty()) return false;

            tvExerciseTitle.setText("🧩 " + currentExerciseTitle);
            tvExerciseMeta.setText("Nghe điền từ • " + fillItems.size() + " câu");
            updateModeUI();
            renderFillBlankItem();
            updateFeaturedVocabFromCurrentExercise();
            if (persist) persistCurrentSession("", 0, fillItems.size());
            return true;
        }
    }

    // ==================== MODE 0: COMPREHENSION UI & GRADING ====================

    private void renderTranscriptView() {
        btnToggleTranscript.setText(compShowTranscript ? "Ẩn lời thoại" : "📄 Xem lời thoại");
        btnToggleCompTranslation.setText(compShowTranslation ? "Ẩn dịch" : "🇻🇳 Xem dịch");

        if (!compShowTranscript || compLines.isEmpty()) {
            layoutTranscriptContainer.setVisibility(View.GONE);
            return;
        }

        layoutTranscriptContainer.setVisibility(View.VISIBLE);
        layoutTranscriptContainer.removeAllViews();

        float density = getResources().getDisplayMetrics().density;
        int pad = (int) (8 * density);

        TextView tip = new TextView(this);
        tip.setText("💡 Chạm vào từng câu bên dưới để nghe lại riêng câu đó:");
        tip.setTextSize(11);
        tip.setTextColor(0xFF6B7280);
        tip.setPadding(0, 0, 0, (int) (6 * density));
        layoutTranscriptContainer.addView(tip);

        for (int i = 0; i < compLines.size(); i++) {
            final int idx = i;
            DialogueLine line = compLines.get(i);

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(pad, pad, pad, pad);
            boolean isActive = (isPlayingSequence && playingLineIndex == i);
            row.setBackgroundColor(isActive ? 0xFFE0F2FE : 0xFFFFFFFF);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = (int) (6 * density);
            row.setLayoutParams(lp);

            TextView tvLine = new TextView(this);
            String label = line.speaker.isEmpty() ? ("🔊 " + line.text) : ("🔊 " + line.speaker + ": " + line.text);
            tvLine.setText(label);
            tvLine.setTextSize(14);
            tvLine.setTextColor(isActive ? 0xFF0369A1 : 0xFF1F2937);
            if (isActive) tvLine.setTypeface(null, Typeface.BOLD);
            row.addView(tvLine);

            if (compShowTranslation && !line.translation.isEmpty()) {
                TextView tvTr = new TextView(this);
                tvTr.setText("🇻🇳 " + line.translation);
                tvTr.setTextSize(12);
                tvTr.setTextColor(0xFF4B5563);
                tvTr.setPadding(0, (int) (3 * density), 0, 0);
                row.addView(tvTr);
            }

            row.setOnClickListener(v -> {
                float pitch = (idx % 2 == 1) ? 1.12f : 0.98f;
                speakSingleText(line.text, speechRate, pitch);
            });
            layoutTranscriptContainer.addView(row);
        }
    }

    private void renderComprehensionQuestions() {
        layoutCompQuestions.removeAllViews();
        float density = getResources().getDisplayMetrics().density;
        String[] letters = {"A", "B", "C", "D"};

        for (int qIdx = 0; qIdx < compQuestions.size(); qIdx++) {
            final CompQuestion q = compQuestions.get(qIdx);

            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackgroundResource(R.drawable.bg_card_rounded);
            int cardPad = (int) (14 * density);
            card.setPadding(cardPad, cardPad, cardPad, cardPad);
            LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            cardLp.bottomMargin = (int) (10 * density);
            card.setLayoutParams(cardLp);

            TextView tvQ = new TextView(this);
            tvQ.setText("Câu " + (qIdx + 1) + ": " + q.question);
            tvQ.setTextColor(0xFF1F2937);
            tvQ.setTextSize(14);
            tvQ.setTypeface(null, Typeface.BOLD);
            tvQ.setPadding(0, 0, 0, (int) (8 * density));
            card.addView(tvQ);

            for (int oIdx = 0; oIdx < q.options.size(); oIdx++) {
                final int optIdx = oIdx;
                String prefix = oIdx < letters.length ? (letters[oIdx] + ". ") : ((oIdx + 1) + ". ");
                TextView tvOpt = new TextView(this);
                tvOpt.setText(prefix + q.options.get(oIdx));
                tvOpt.setTextSize(13);
                int pH = (int) (12 * density);
                int pV = (int) (10 * density);
                tvOpt.setPadding(pH, pV, pH, pV);
                LinearLayout.LayoutParams optLp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                optLp.bottomMargin = (int) (6 * density);
                tvOpt.setLayoutParams(optLp);

                if (compGraded) {
                    if (oIdx == q.correctIndex) {
                        tvOpt.setBackgroundResource(R.drawable.bg_badge_green);
                        tvOpt.setTextColor(0xFF065F46);
                        tvOpt.setTypeface(null, Typeface.BOLD);
                    } else if (oIdx == q.selectedIndex) {
                        tvOpt.setBackgroundResource(R.drawable.bg_badge_red);
                        tvOpt.setTextColor(0xFF991B1B);
                    } else {
                        tvOpt.setBackgroundResource(R.drawable.bg_option_outline);
                        tvOpt.setTextColor(0xFF6B7280);
                    }
                } else {
                    if (oIdx == q.selectedIndex) {
                        tvOpt.setBackgroundResource(R.drawable.bg_badge_blue);
                        tvOpt.setTextColor(0xFF1D4ED8);
                        tvOpt.setTypeface(null, Typeface.BOLD);
                    } else {
                        tvOpt.setBackgroundResource(R.drawable.bg_option_outline);
                        tvOpt.setTextColor(0xFF374151);
                    }
                    tvOpt.setOnClickListener(v -> {
                        q.selectedIndex = optIdx;
                        renderComprehensionQuestions();
                    });
                }
                card.addView(tvOpt);
            }

            if (compGraded && !q.explanation.isEmpty()) {
                TextView tvExp = new TextView(this);
                tvExp.setText("💡 Giải thích: " + q.explanation);
                tvExp.setTextSize(12);
                tvExp.setTextColor(0xFF92400E);
                tvExp.setBackgroundResource(R.drawable.bg_feedback_box);
                tvExp.setPadding((int) (10 * density), (int) (8 * density), (int) (10 * density), (int) (8 * density));
                LinearLayout.LayoutParams expLp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                expLp.topMargin = (int) (4 * density);
                tvExp.setLayoutParams(expLp);
                card.addView(tvExp);
            }

            layoutCompQuestions.addView(card);
        }
    }

    private void gradeComprehension() {
        if (compQuestions.isEmpty()) return;
        for (int i = 0; i < compQuestions.size(); i++) {
            if (compQuestions.get(i).selectedIndex == -1) {
                Toast.makeText(this, "Bạn chưa chọn đáp án cho Câu " + (i + 1) + "!", Toast.LENGTH_SHORT).show();
                return;
            }
        }
        compGraded = true;
        int correct = 0;
        for (CompQuestion q : compQuestions) {
            if (q.selectedIndex == q.correctIndex) correct++;
        }
        int total = compQuestions.size();
        int percent = total > 0 ? Math.round(correct * 100f / total) : 0;
        String scoreLabel = correct + "/" + total + " (" + percent + "%)";

        tvCompScoreBanner.setVisibility(View.VISIBLE);
        tvCompScoreBanner.setText("🎉 Kết quả nghe hiểu: " + scoreLabel);
        tvCompScoreBanner.setBackgroundResource(percent >= 70 ? R.drawable.bg_badge_green : R.drawable.bg_feedback_box);
        tvCompScoreBanner.setTextColor(percent >= 70 ? 0xFF065F46 : 0xFF92400E);

        btnCheckCompAnswers.setEnabled(false);
        btnCheckCompAnswers.setText("Đã chấm • " + scoreLabel);
        renderComprehensionQuestions();
        persistCurrentSession(scoreLabel, correct, total);
    }

    // ==================== MODE 1: DICTATION UI & GRADING ====================

    private void moveDictation(int delta) {
        if (dictationItems.isEmpty()) return;
        int next = dictIndex + delta;
        if (next < 0 || next >= dictationItems.size()) return;
        dictIndex = next;
        dictShowHint = false;
        dictShowAnswer = false;
        renderDictationItem();
        speakCurrentDictation(0.95f);
    }

    private void speakCurrentDictation(float rate) {
        if (dictIndex < 0 || dictIndex >= dictationItems.size()) return;
        speakSingleText(dictationItems.get(dictIndex).text, rate, 1.0f);
    }

    private void renderDictationItem() {
        if (dictationItems.isEmpty() || dictIndex < 0 || dictIndex >= dictationItems.size()) return;
        DictationItem item = dictationItems.get(dictIndex);

        int passed = 0;
        for (DictationItem d : dictationItems) {
            if (d.passed) passed++;
        }
        tvDictProgress.setText("Câu " + (dictIndex + 1) + " / " + dictationItems.size() + " • Đạt: " + passed + "/" + dictationItems.size());
        btnDictPrev.setAlpha(dictIndex > 0 ? 1f : 0.4f);
        btnDictNext.setAlpha(dictIndex < dictationItems.size() - 1 ? 1f : 0.4f);

        btnDictToggleHint.setText(dictShowHint ? "Ẩn gợi ý" : "💡 Gợi ý");
        if (dictShowHint) {
            tvDictHintBox.setVisibility(View.VISIBLE);
            StringBuilder hint = new StringBuilder();
            if (!item.hint.isEmpty()) hint.append("💡 ").append(item.hint);
            if (!item.focusWord.isEmpty()) {
                if (hint.length() > 0) hint.append("\n");
                hint.append("📌 Từ trọng tâm: ").append(item.focusWord);
            }
            if (!item.translation.isEmpty()) {
                if (hint.length() > 0) hint.append("\n");
                hint.append("🇻🇳 Nghĩa: ").append(item.translation);
            }
            tvDictHintBox.setText(hint.length() > 0 ? hint.toString() : "Nghe kỹ từng cụm từ và thử lại!");
        } else {
            tvDictHintBox.setVisibility(View.GONE);
        }

        btnDictToggleAnswer.setText(dictShowAnswer ? "Ẩn đáp án" : "📄 Xem đáp án");
        if (dictShowAnswer) {
            tvDictAnswerBox.setVisibility(View.VISIBLE);
            tvDictAnswerBox.setText("📝 " + item.text
                    + (item.translation.isEmpty() ? "" : ("\n🇻🇳 " + item.translation)));
        } else {
            tvDictAnswerBox.setVisibility(View.GONE);
        }

        etDictInput.setText(item.userAnswer);
        etDictInput.setSelection(etDictInput.getText().length());

        if (item.graded) {
            showDictationGrading(item, false);
        } else {
            layoutDictResult.setVisibility(View.GONE);
        }
    }

    private void checkCurrentDictation() {
        if (dictIndex < 0 || dictIndex >= dictationItems.size()) return;
        String typed = etDictInput.getText().toString().trim();
        if (typed.isEmpty()) {
            Toast.makeText(this, "Hãy nhập câu bạn nghe được trước khi kiểm tra!", Toast.LENGTH_SHORT).show();
            return;
        }
        DictationItem item = dictationItems.get(dictIndex);
        item.userAnswer = typed;
        item.graded = true;
        showDictationGrading(item, true);
    }

    private void showDictationGrading(DictationItem item, boolean persist) {
        layoutDictResult.setVisibility(View.VISIBLE);
        boolean isJa = "ja".equals(currentLang);

        int accuracy;
        SpannableStringBuilder diffBuilder = new SpannableStringBuilder();

        if (isJa) {
            boolean exact = VocabItem.isAnswerMatching(item.userAnswer, item.text, null);
            if (exact) {
                accuracy = 100;
                appendColored(diffBuilder, "✅ " + item.text, 0xFF047857, true);
            } else {
                String cleanTarget = VocabItem.stripAllPunctuation(VocabItem.normalizeText(item.text)).replace(" ", "");
                String cleanUser = VocabItem.stripAllPunctuation(VocabItem.normalizeText(item.userAnswer)).replace(" ", "");
                String hiraUser = RomajiHelper.toHiragana(cleanUser, true);
                int matched = countCommonChars(cleanTarget, hiraUser.isEmpty() ? cleanUser : hiraUser);
                accuracy = cleanTarget.isEmpty() ? 0 : Math.min(99, Math.round(matched * 100f / cleanTarget.length()));
                appendColored(diffBuilder, "Bạn gõ: " + item.userAnswer + "\n", 0xFFB91C1C, false);
                appendColored(diffBuilder, "Đáp án: " + item.text, 0xFF047857, true);
            }
        } else {
            String[] expectedWords = splitWords(item.text);
            String[] userWords = splitWords(item.userAnswer);
            Set<String> userBag = new HashSet<>();
            for (String uw : userWords) userBag.add(uw.toLowerCase(Locale.US));

            int matched = 0;
            for (int i = 0; i < expectedWords.length; i++) {
                String ew = expectedWords[i];
                String ewLow = ew.toLowerCase(Locale.US);
                boolean hit = (i < userWords.length && userWords[i].equalsIgnoreCase(ew)) || userBag.contains(ewLow);
                if (hit) {
                    matched++;
                    appendColored(diffBuilder, ew + " ", 0xFF047857, true);
                } else {
                    appendColored(diffBuilder, "[" + ew + "] ", 0xFFDC2626, true);
                }
            }
            accuracy = expectedWords.length == 0 ? 100 : Math.round(matched * 100f / expectedWords.length);
            if (userWords.length > expectedWords.length + 2) {
                accuracy = Math.max(0, accuracy - 10);
            }
        }

        item.passed = accuracy >= 85;
        tvDictAccuracy.setText((item.passed ? "🎉 Chính xác: " : "📝 Độ khớp: ") + accuracy + "%");
        tvDictAccuracy.setTextColor(item.passed ? 0xFF047857 : 0xFFB45309);
        tvDictDiff.setText(diffBuilder);
        tvDictTranslation.setText(item.translation.isEmpty() ? "" : ("🇻🇳 " + item.translation));
        btnDictNextAfterCheck.setText(dictIndex < dictationItems.size() - 1 ? "Câu tiếp theo →" : "✅ Hoàn thành bài chép");

        int passedCount = 0;
        for (DictationItem d : dictationItems) {
            if (d.passed) passedCount++;
        }
        tvDictProgress.setText("Câu " + (dictIndex + 1) + " / " + dictationItems.size() + " • Đạt: " + passedCount + "/" + dictationItems.size());

        if (persist) {
            persistCurrentSession(passedCount + "/" + dictationItems.size() + " câu đạt", passedCount, dictationItems.size());
        }
    }

    private String[] splitWords(String text) {
        String clean = VocabItem.normalizeText(text)
                .replaceAll("[^\\p{L}\\p{N}'\\s]", " ")
                .replaceAll("\\s+", " ")
                .trim();
        if (clean.isEmpty()) return new String[0];
        return clean.split(" ");
    }

    private int countCommonChars(String target, String user) {
        int count = 0;
        StringBuilder remaining = new StringBuilder(user);
        for (int i = 0; i < target.length(); i++) {
            int idx = remaining.indexOf(String.valueOf(target.charAt(i)));
            if (idx >= 0) {
                count++;
                remaining.deleteCharAt(idx);
            }
        }
        return count;
    }

    private void appendColored(SpannableStringBuilder sb, String text, int color, boolean bold) {
        int start = sb.length();
        sb.append(text);
        sb.setSpan(new ForegroundColorSpan(color), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if (bold) {
            sb.setSpan(new StyleSpan(Typeface.BOLD), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }

    // ==================== MODE 2: FILL-IN-THE-BLANK UI & GRADING ====================

    private void moveFillBlank(int delta) {
        if (fillItems.isEmpty()) return;
        int next = fillIndex + delta;
        if (next < 0 || next >= fillItems.size()) return;
        fillIndex = next;
        fillShowHint = false;
        renderFillBlankItem();
        speakCurrentFillBlank(0.95f);
    }

    private void speakCurrentFillBlank(float rate) {
        if (fillIndex < 0 || fillIndex >= fillItems.size()) return;
        speakSingleText(fillItems.get(fillIndex).fullText, rate, 1.0f);
    }

    private void renderFillBlankItem() {
        if (fillItems.isEmpty() || fillIndex < 0 || fillIndex >= fillItems.size()) return;
        FillBlankItem item = fillItems.get(fillIndex);

        int passed = 0;
        for (FillBlankItem f : fillItems) {
            if (f.passed) passed++;
        }
        tvFillProgress.setText("Câu " + (fillIndex + 1) + " / " + fillItems.size() + " • Đúng: " + passed + "/" + fillItems.size());
        btnFillPrev.setAlpha(fillIndex > 0 ? 1f : 0.4f);
        btnFillNext.setAlpha(fillIndex < fillItems.size() - 1 ? 1f : 0.4f);

        tvFillSentence.setText(item.graded ? item.fullText : item.maskedText);

        btnFillToggleHint.setText(fillShowHint ? "Ẩn gợi ý" : "💡 Gợi ý");
        if (fillShowHint) {
            tvFillHintBox.setVisibility(View.VISIBLE);
            String firstChar = item.missingWord.isEmpty() ? "" : item.missingWord.substring(0, 1);
            String hintText = "💡 Gợi ý: " + (item.hint.isEmpty() ? "Nghe kỹ từ còn thiếu" : item.hint)
                    + "\n🔤 Bắt đầu bằng \"" + firstChar + "...\" (" + item.missingWord.length() + " ký tự)";
            if (!item.translation.isEmpty()) {
                hintText += "\n🇻🇳 " + item.translation;
            }
            tvFillHintBox.setText(hintText);
        } else {
            tvFillHintBox.setVisibility(View.GONE);
        }

        etFillInput.setText(item.userAnswer);
        etFillInput.setSelection(etFillInput.getText().length());

        if (item.graded) {
            showFillResult(item, false);
        } else {
            layoutFillResult.setVisibility(View.GONE);
        }
    }

    private void revealCurrentFillBlankAnswer() {
        if (fillIndex < 0 || fillIndex >= fillItems.size()) return;
        FillBlankItem item = fillItems.get(fillIndex);
        Toast.makeText(this, "📄 Đáp án: " + item.missingWord, Toast.LENGTH_LONG).show();
    }

    private void checkCurrentFillBlank() {
        if (fillIndex < 0 || fillIndex >= fillItems.size()) return;
        String typed = etFillInput.getText().toString().trim();
        if (typed.isEmpty()) {
            Toast.makeText(this, "Hãy nhập từ còn thiếu trước khi kiểm tra!", Toast.LENGTH_SHORT).show();
            return;
        }
        FillBlankItem item = fillItems.get(fillIndex);
        item.userAnswer = typed;
        item.graded = true;
        item.passed = VocabItem.isAnswerMatching(typed, item.missingWord, null);
        showFillResult(item, true);
    }

    private void showFillResult(FillBlankItem item, boolean persist) {
        layoutFillResult.setVisibility(View.VISIBLE);
        tvFillSentence.setText(item.fullText);

        if (item.passed) {
            tvFillStatus.setText("✅ Chính xác! Từ cần điền: " + item.missingWord);
            tvFillStatus.setTextColor(0xFF047857);
        } else {
            tvFillStatus.setText("❌ Chưa khớp • Đáp án đúng: " + item.missingWord);
            tvFillStatus.setTextColor(0xFFDC2626);
        }
        tvFillFullSentence.setText("🔊 " + item.fullText);
        tvFillTranslation.setText(item.translation.isEmpty() ? "" : ("🇻🇳 " + item.translation));
        btnFillNextAfterCheck.setText(fillIndex < fillItems.size() - 1 ? "Câu tiếp theo →" : "✅ Hoàn thành bài điền từ");

        int passedCount = 0;
        for (FillBlankItem f : fillItems) {
            if (f.passed) passedCount++;
        }
        tvFillProgress.setText("Câu " + (fillIndex + 1) + " / " + fillItems.size() + " • Đúng: " + passedCount + "/" + fillItems.size());

        if (persist) {
            persistCurrentSession(passedCount + "/" + fillItems.size() + " câu đúng", passedCount, fillItems.size());
        }
    }

    // ==================== LESSON VOCAB TRACKER ====================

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

    private String buildTargetVocabListForPrompt(int maxItems) {
        if (lessonVocabTargets.isEmpty()) return lessonVocab;
        StringBuilder sb = new StringBuilder();
        int limit = Math.min(lessonVocabTargets.size(), maxItems);
        for (int i = 0; i < limit; i++) {
            LessonVocabTarget t = lessonVocabTargets.get(i);
            if (sb.length() > 0) sb.append(", ");
            sb.append(t.word);
            if (!t.meaning.isEmpty()) sb.append(" (").append(t.meaning).append(")");
        }
        return sb.toString();
    }

    private void updateFeaturedVocabFromCurrentExercise() {
        featuredVocabKeys.clear();
        StringBuilder corpus = new StringBuilder();
        if (currentMode == MODE_COMPREHENSION) {
            for (DialogueLine l : compLines) corpus.append(" ").append(l.text);
        } else if (currentMode == MODE_DICTATION) {
            for (DictationItem d : dictationItems) corpus.append(" ").append(d.text);
        } else {
            for (FillBlankItem f : fillItems) corpus.append(" ").append(f.fullText);
        }
        String lowerCorpus = corpus.toString().toLowerCase(Locale.US);
        boolean isJa = "ja".equals(currentLang);
        for (LessonVocabTarget t : lessonVocabTargets) {
            String key = t.word.toLowerCase(Locale.US);
            if (isJa) {
                String clean = VocabItem.getCleanSpeechText(t.word).toLowerCase(Locale.US);
                if (!clean.isEmpty() && lowerCorpus.contains(clean)) featuredVocabKeys.add(key);
            } else {
                String tok = key.startsWith("to ") ? key.substring(3).trim() : key;
                if (!tok.isEmpty() && lowerCorpus.contains(tok)) featuredVocabKeys.add(key);
            }
        }
        renderLessonVocabChips();
    }

    private void renderLessonVocabChips() {
        if (layoutListeningVocabBar == null || layoutListeningVocabChips == null) return;
        if (lessonVocabTargets.isEmpty()) {
            layoutListeningVocabBar.setVisibility(View.GONE);
            return;
        }
        layoutListeningVocabBar.setVisibility(View.VISIBLE);
        tvListeningVocabProgress.setText("📚 Từ vựng bài học trong bài nghe: " + featuredVocabKeys.size() + "/" + lessonVocabTargets.size() + " (chạm để nghe phát âm)");
        layoutListeningVocabChips.removeAllViews();

        float density = getResources().getDisplayMetrics().density;
        int pH = (int) (10 * density);
        int pV = (int) (5 * density);

        for (LessonVocabTarget t : lessonVocabTargets) {
            boolean inExercise = featuredVocabKeys.contains(t.word.toLowerCase(Locale.US));
            TextView chip = new TextView(this);
            chip.setText(inExercise ? ("✓ " + t.word) : t.word);
            chip.setTextSize(12);
            chip.setTypeface(null, Typeface.BOLD);
            chip.setBackgroundResource(inExercise ? R.drawable.bg_badge_green : R.drawable.bg_badge_blue);
            chip.setTextColor(inExercise ? 0xFF065F46 : 0xFF0369A1);
            chip.setPadding(pH, pV, pH, pV);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = (int) (6 * density);
            chip.setLayoutParams(lp);
            chip.setOnClickListener(v -> {
                speakSingleText(t.word, 0.9f, 1.0f);
                if (!t.meaning.isEmpty()) {
                    Toast.makeText(this, "💡 " + t.word + " = " + t.meaning, Toast.LENGTH_SHORT).show();
                }
            });
            layoutListeningVocabChips.addView(chip);
        }
    }

    // ==================== PER-LESSON LISTENING HISTORY ====================

    private String getScopeKey() {
        return AiConversationHistoryManager.listeningScopeKey(lessonId, currentLang);
    }

    private void persistCurrentSession(String scoreLabel, int correct, int total) {
        if (currentExerciseJson == null || currentExerciseJson.isEmpty()) return;
        if (currentSessionId == null || currentSessionId.isEmpty()) {
            currentSessionId = AiConversationHistoryManager.newSessionId();
        }
        AiConversationHistoryManager.ListeningSession s = new AiConversationHistoryManager.ListeningSession();
        s.sessionId = currentSessionId;
        s.updatedAt = AiConversationHistoryManager.formatNow();
        s.lang = currentLang;
        s.mode = currentMode;
        s.levelIndex = currentLevelIndex;
        s.title = currentExerciseTitle;
        s.exerciseJson = currentExerciseJson;
        s.scoreLabel = scoreLabel;
        s.correctCount = correct;
        s.totalCount = total;
        AiConversationHistoryManager.saveOrUpdateListeningSession(this, getScopeKey(), s);
    }

    private boolean restoreLatestSessionIfAvailable() {
        AiConversationHistoryManager.ListeningSession latest =
                AiConversationHistoryManager.getLatestListeningSession(this, getScopeKey());
        if (latest == null) return false;
        return loadSession(latest);
    }

    private boolean loadSession(AiConversationHistoryManager.ListeningSession s) {
        if (s == null || s.exerciseJson == null || s.exerciseJson.isEmpty()) return false;
        stopAudioPlayback();
        try {
            JSONObject json = new JSONObject(s.exerciseJson);
            currentSessionId = s.sessionId;
            currentMode = s.mode;
            currentLevelIndex = s.levelIndex;
            setupLevelSpinner();
            updateModeUI();
            return applyExerciseJson(s.mode, json, false);
        } catch (Exception e) {
            return false;
        }
    }

    private void showHistoryDialog() {
        List<AiConversationHistoryManager.ListeningSession> sessions =
                AiConversationHistoryManager.getListeningSessions(this, getScopeKey());
        if (sessions.isEmpty()) {
            Toast.makeText(this, "Chưa có lịch sử luyện nghe cho bài này.", Toast.LENGTH_SHORT).show();
            return;
        }

        String[] items = new String[sessions.size()];
        for (int i = 0; i < sessions.size(); i++) {
            AiConversationHistoryManager.ListeningSession s = sessions.get(i);
            String modeTag = s.mode == MODE_COMPREHENSION ? "🎧 Nghe hiểu"
                    : (s.mode == MODE_DICTATION ? "⌨️ Chép chính tả" : "🧩 Điền từ");
            String score = (s.scoreLabel == null || s.scoreLabel.isEmpty()) ? "Chưa chấm" : ("Điểm: " + s.scoreLabel);
            items[i] = modeTag + " • " + s.updatedAt + "\n" + s.title + " (" + score + ")";
        }

        new AlertDialog.Builder(this)
                .setTitle("📚 Lịch sử luyện nghe (" + sessions.size() + ")")
                .setItems(items, (dialog, which) -> loadSession(sessions.get(which)))
                .setNeutralButton("Xóa tất cả", (d, w) -> {
                    AiConversationHistoryManager.clearListeningSessions(this, getScopeKey());
                    Toast.makeText(this, "Đã xóa lịch sử bài nghe này.", Toast.LENGTH_SHORT).show();
                })
                .setPositiveButton("Đóng", null)
                .show();
    }

    private void setLoading(boolean loading, String text) {
        layoutLoading.setVisibility(loading ? View.VISIBLE : View.GONE);
        if (text != null) tvLoadingText.setText(text);
        btnGenerateExercise.setEnabled(!loading);
        btnOfflineExercise.setEnabled(!loading);
    }

    @Override
    protected void onPause() {
        super.onPause();
        stopAudioPlayback();
    }

    @Override
    protected void onDestroy() {
        stopAudioPlayback();
        if (tts != null) {
            tts.shutdown();
        }
        super.onDestroy();
    }
}
