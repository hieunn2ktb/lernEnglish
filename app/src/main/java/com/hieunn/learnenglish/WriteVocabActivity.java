package com.hieunn.learnenglish;

import android.content.Context;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.hieunn.learnenglish.ai.GeminiStudyAssistant;
import com.hieunn.learnenglish.ai.NaturalVoicePlayer;
import com.hieunn.learnenglish.db.AppDatabase;
import com.hieunn.learnenglish.db.VocabEntity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class WriteVocabActivity extends AppCompatActivity {
    private List<VocabItem> learningList = new ArrayList<>();
    private List<VocabItem> originalVocab = new ArrayList<>();
    private int totalMastered = 0;
    private int lessonId = -1;
    
    private VocabItem currentWord;
    private boolean isShowingCorrection = false;
    private boolean isWaitingNextAfterCorrect = false;
    private TextToSpeech tts;

    private TextView tvVietnameseMeaning;
    private EditText etAnswer;
    private TextView tvQuestionCount;
    private ProgressBar progressBar;
    private Button btnSubmit;
    private LinearLayout llFeedback;
    private TextView tvFeedbackHeader;
    private TextView tvCorrectAnswer;
    private TextView tvWriteExample;
    private TextView tvCorrectionHint;
    private TextView btnSkipQuestion;
    private int correctionAttempts = 0;
    private RomajiHelper.ImeController imeController;
    private boolean isJapaneseSession = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_write_vocab);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        tvVietnameseMeaning = findViewById(R.id.tvVietnameseMeaning);
        etAnswer = findViewById(R.id.etAnswer);
        tvQuestionCount = findViewById(R.id.tvQuestionCount);
        progressBar = findViewById(R.id.progressBar);
        btnSubmit = findViewById(R.id.btnSubmit);
        llFeedback = findViewById(R.id.llFeedback);
        tvFeedbackHeader = findViewById(R.id.tvFeedbackHeader);
        tvCorrectAnswer = findViewById(R.id.tvCorrectAnswer);
        tvWriteExample = findViewById(R.id.tvWriteExample);
        tvCorrectionHint = findViewById(R.id.tvCorrectionHint);
        btnSkipQuestion = findViewById(R.id.btnSkipQuestion);

        if (btnSkipQuestion != null) {
            btnSkipQuestion.setOnClickListener(v -> skipCurrentQuestion());
        }

        View layoutImeBar = findViewById(R.id.layoutImeBar);
        Button btnImeMode = findViewById(R.id.btnImeMode);
        LinearLayout layoutCandidates = findViewById(R.id.layoutCandidates);

        imeController = new RomajiHelper.ImeController(
                this,
                etAnswer,
                layoutImeBar,
                btnImeMode,
                layoutCandidates,
                () -> isJapaneseSession && currentWord != null && VocabItem.isJapaneseText(currentWord.getEnglishWord())
        );
        VocabItem.attachEnglishOnlyFilter(etAnswer, () -> !isJapaneseSession);

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        btnSubmit.setOnClickListener(v -> onSubmitClicked());
        etAnswer.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE
                    || actionId == EditorInfo.IME_ACTION_GO
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER
                    && event.getAction() == KeyEvent.ACTION_DOWN)) {
                onSubmitClicked();
                return true;
            }
            return false;
        });

        tts = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS) {
                tts.setLanguage(java.util.Locale.US);
            }
        });

        View btnAiHelper = findViewById(R.id.btnAiHelper);
        if (btnAiHelper != null) {
            btnAiHelper.setOnClickListener(v -> {
                if (currentWord == null) return;
                GeminiStudyAssistant.explainVocab(
                        this,
                        currentWord.getEnglishWord(),
                        currentWord.getVietnameseMeaning(),
                        currentWord.getPhonetic(),
                        currentWord.getWordType(),
                        currentWord.isJapanese()
                );
            });
        }

        loadData();
    }

    private void loadData() {
        lessonId = getIntent().getIntExtra("lessonId", -1);
        if (lessonId > 0) {
            AppDatabase db = AppDatabase.getInstance(this);
            com.hieunn.learnenglish.db.LessonEntity lesson = db.lessonDao().getLessonById(lessonId);
            isJapaneseSession = MainActivity.isJapaneseLesson(lesson);
            List<VocabEntity> dbItems = db.vocabDao().getVocabByLessonId(lessonId);
            for (VocabEntity e : dbItems) {
                originalVocab.add(new VocabItem(e.english, e.vietnamese, e.phonetic, e.wordType));
            }
            learningList.addAll(originalVocab);
            Collections.shuffle(learningList);
        }

        if (learningList.isEmpty()) {
            Toast.makeText(this, "Không có từ vựng để học", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        progressBar.setMax(originalVocab.size());
        nextQuestion();
    }

    private void nextQuestion() {
        if (learningList.isEmpty()) {
            hideKeyboard();
            Toast.makeText(this, "Chúc mừng! Bạn đã hoàn thành phần Viết.", Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        isShowingCorrection = false;
        isWaitingNextAfterCorrect = false;
        correctionAttempts = 0;
        etAnswer.setEnabled(true);
        etAnswer.setText("");
        currentWord = learningList.get(0);
        if (VocabItem.isJapaneseText(currentWord.getEnglishWord())) {
            etAnswer.setHint("Gõ Romaji hoặc tiếng Nhật");
        } else {
            etAnswer.setHint("Gõ tiếng Anh");
        }
        if (imeController != null) {
            imeController.refreshVisibility();
        }
        etAnswer.setBackgroundResource(R.drawable.bg_card_rounded_quizlet);
        llFeedback.setVisibility(View.GONE);
        if (btnSkipQuestion != null) {
            btnSkipQuestion.setVisibility(View.GONE);
        }
        if (tvCorrectionHint != null) {
            tvCorrectionHint.setText("Hãy gõ lại để tiếp tục!");
            tvCorrectionHint.setTextColor(ThemeManager.fg(tvCorrectionHint.getContext(), 0xFF4B5563));
        }
        btnSubmit.setText("Kiểm tra");

        tvVietnameseMeaning.setText(currentWord.getVietnameseMeaning());

        tvQuestionCount.setText(totalMastered + " / " + originalVocab.size());
        progressBar.setProgress(totalMastered);
        
        etAnswer.requestFocus();
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        imm.showSoftInput(etAnswer, InputMethodManager.SHOW_IMPLICIT);
    }

    private void skipCurrentQuestion() {
        if (!learningList.isEmpty()) {
            VocabItem skipped = learningList.remove(0);
            learningList.add(skipped);
        }
        nextQuestion();
    }

    private void onSubmitClicked() {
        if (isWaitingNextAfterCorrect) {
            nextQuestion();
            return;
        }
        String answer = (imeController != null) ? imeController.finalizeAnswer() : etAnswer.getText().toString().trim();
        String expected = currentWord.getEnglishWord().trim();

        if (isShowingCorrection) {
            if (VocabItem.isAnswerMatching(answer, expected, currentWord.getPhonetic())) {
                learningList.remove(0);
                learningList.add(currentWord);
                etAnswer.setBackgroundColor(ThemeManager.bg(etAnswer.getContext(), 0xFFD1FAE5));
                etAnswer.postDelayed(this::nextQuestion, 300);
            } else {
                correctionAttempts++;
                if (answer.isEmpty() || correctionAttempts >= 2) {
                    skipCurrentQuestion();
                } else {
                    String hint = "Hãy gõ đúng: " + expected;
                    if (currentWord.getPhonetic() != null && !currentWord.getPhonetic().isEmpty()) {
                        hint += currentWord.isJapanese()
                                ? " (Romaji: " + currentWord.getPhonetic() + ")"
                                : " (" + currentWord.getPhonetic() + ")";
                    }
                    if (tvCorrectionHint != null) {
                        tvCorrectionHint.setText(hint + "\n(Hoặc bấm \"Bỏ qua\" bên dưới để tiếp tục)");
                        tvCorrectionHint.setTextColor(ThemeManager.fg(tvCorrectionHint.getContext(), 0xFFDC2626));
                    }
                    if (btnSkipQuestion != null) {
                        btnSkipQuestion.setVisibility(View.VISIBLE);
                    }
                    Toast.makeText(this, hint, Toast.LENGTH_SHORT).show();
                }
            }
            return;
        }

        if (VocabItem.isAnswerMatching(answer, expected, currentWord.getPhonetic())) {
            learningList.remove(0);
            totalMastered++;
            LessonProgressManager.recordVocabAnswer(this, lessonId, true, totalMastered);
            etAnswer.setBackgroundColor(ThemeManager.bg(etAnswer.getContext(), 0xFFD1FAE5));

            EnglishExampleManager.ExampleSentence ex = (!isJapaneseSession && !currentWord.isJapanese())
                    ? EnglishExampleManager.getExample(this, expected)
                    : null;
            if (ex != null && tvWriteExample != null) {
                isWaitingNextAfterCorrect = true;
                etAnswer.setEnabled(false);
                hideKeyboard();
                llFeedback.setVisibility(View.VISIBLE);
                if (tvFeedbackHeader != null) {
                    tvFeedbackHeader.setText("✓ Chính xác!");
                    tvFeedbackHeader.setTextColor(ThemeManager.fg(tvFeedbackHeader.getContext(), 0xFF059669));
                }
                tvCorrectAnswer.setText(expected);
                tvWriteExample.setVisibility(View.VISIBLE);
                tvWriteExample.setText("💬 " + ex.english
                        + (ex.vietnamese.isEmpty() ? "" : "\n↳ " + ex.vietnamese)
                        + "\n🔊 Chạm vào đây để nghe cả câu");
                tvWriteExample.setOnClickListener(v -> NaturalVoicePlayer.speak(this, ex.english, "en"));
                NaturalVoicePlayer.prefetch(this, ex.english);
                if (tvCorrectionHint != null) tvCorrectionHint.setVisibility(View.GONE);
                if (btnSkipQuestion != null) btnSkipQuestion.setVisibility(View.GONE);
                btnSubmit.setText("Tiếp tục →");
            } else {
                etAnswer.postDelayed(this::nextQuestion, 300);
            }
        } else {
            LessonProgressManager.recordVocabAnswer(this, lessonId, false, totalMastered);
            isShowingCorrection = true;
            correctionAttempts = 0;
            llFeedback.setVisibility(View.VISIBLE);
            if (tvFeedbackHeader != null) {
                tvFeedbackHeader.setText("Sai rồi. Đáp án đúng là:");
                tvFeedbackHeader.setTextColor(ThemeManager.fg(tvFeedbackHeader.getContext(), 0xFFDC2626));
            }

            String displayExpected = expected;
            if (currentWord.getPhonetic() != null && !currentWord.getPhonetic().isEmpty()) {
                displayExpected += "  [" + currentWord.getPhonetic() + "]";
            }
            tvCorrectAnswer.setText(displayExpected);
            if (tvWriteExample != null) {
                EnglishExampleManager.ExampleSentence ex = (!isJapaneseSession && !currentWord.isJapanese())
                        ? EnglishExampleManager.getExample(this, expected)
                        : null;
                if (ex != null) {
                    tvWriteExample.setVisibility(View.VISIBLE);
                    tvWriteExample.setText("💬 " + ex.english
                            + (ex.vietnamese.isEmpty() ? "" : "\n↳ " + ex.vietnamese)
                            + "\n🔊 Chạm vào đây để nghe cả câu");
                    tvWriteExample.setOnClickListener(v -> NaturalVoicePlayer.speak(this, ex.english, "en"));
                    NaturalVoicePlayer.prefetch(this, ex.english);
                } else {
                    tvWriteExample.setVisibility(View.GONE);
                }
            }

            if (tvCorrectionHint != null) {
                tvCorrectionHint.setVisibility(View.VISIBLE);
                tvCorrectionHint.setText("Hãy gõ lại từ trên để tiếp tục!");
                tvCorrectionHint.setTextColor(ThemeManager.fg(tvCorrectionHint.getContext(), 0xFF4B5563));
            }
            if (btnSkipQuestion != null) {
                btnSkipQuestion.setVisibility(View.VISIBLE);
            }

            btnSubmit.setText("Tiếp tục (Chép lại từ)");
            etAnswer.setText("");
            etAnswer.setHint("Hãy chép lại từ trên");
            etAnswer.setBackgroundColor(ThemeManager.bg(etAnswer.getContext(), 0xFFFEE2E2));
        }
    }

    private void hideKeyboard() {
        if (etAnswer != null) {
            etAnswer.clearFocus();
        }
        View target = getCurrentFocus();
        if (target == null) {
            target = etAnswer != null ? etAnswer : findViewById(R.id.main);
        }
        if (target != null) {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.hideSoftInputFromWindow(target.getWindowToken(), 0);
            }
            WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(getWindow(), target);
            if (controller != null) {
                controller.hide(WindowInsetsCompat.Type.ime());
            }
        }
    }

    @Override
    protected void onDestroy() {
        NaturalVoicePlayer.stop();
        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }
        super.onDestroy();
    }
}
