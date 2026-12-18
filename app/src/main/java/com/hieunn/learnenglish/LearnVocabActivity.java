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
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.cardview.widget.CardView;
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
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class LearnVocabActivity extends AppCompatActivity {

    // Word states
    private static final int STATE_NEW = 0;        // Chưa học
    private static final int STATE_LEARNING = 1;    // Đang học (đã sai hoặc chưa đủ 2 lần đúng)
    private static final int STATE_MASTERED = 2;    // Nắm vững (đúng liên tiếp 2 lần)

    private List<VocabItem> allVocab = new ArrayList<>();        // Toàn bộ từ vựng gốc
    private List<VocabItem> queue = new ArrayList<>();           // Hàng đợi câu hỏi
    private Map<VocabItem, Integer> wordState = new HashMap<>(); // Trạng thái từ
    private Map<VocabItem, Integer> correctStreak = new HashMap<>(); // Số lần đúng liên tiếp
    private Map<VocabItem, Boolean> answeredByMC = new HashMap<>();   // Đã đúng bằng trắc nghiệm?
    private Map<VocabItem, Boolean> answeredByWrite = new HashMap<>(); // Đã đúng bằng viết?
    private Set<VocabItem> starredWords = new HashSet<>();       // Từ đánh dấu sao

    private VocabItem currentWord;
    private int correctPosition = 0;
    private boolean answered = false;
    private boolean isWriteMode = false;
    private boolean starOnlyMode = false;  // Chỉ học từ gắn sao
    private TextToSpeech tts;
    private boolean ttsReady = false;
    private VocabItem pendingAutoSpeakWord;
    private int lessonId = -1;
    private int sessionCorrect = 0;
    private int sessionWrong = 0;

    // UI
    private CardView[] cards;
    private TextView[] titles;
    private TextView tvWord, tvCount, tvInstruction, tvQuestionLabel;
    private TextView tvNewCount, tvLearningCount, tvMasteredCount;
    private ProgressBar progressBar;
    private Button btnContinue;
    private ImageButton btnAudio, btnStarWord;
    private View layoutMultipleChoice, layoutWriteMode;
    private EditText etWriteAnswer;
    private TextView tvWriteFeedback;
    private Button btnSubmitWrite;
    private RomajiHelper.ImeController imeController;
    private boolean isJapaneseSession = false;
    private View layoutLearnExample;
    private TextView tvLearnExampleEn, tvLearnExampleVi, btnSpeakLearnSentence;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_learn_vocab);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        // Bind views
        tvWord = findViewById(R.id.tvQuestionWord);
        tvCount = findViewById(R.id.tvQuestionCount);
        tvInstruction = findViewById(R.id.tvInstruction);
        tvQuestionLabel = findViewById(R.id.tvQuestionLabel);
        progressBar = findViewById(R.id.progressBar);
        btnContinue = findViewById(R.id.btnContinue);

        tvNewCount = findViewById(R.id.tvNewCount);
        tvLearningCount = findViewById(R.id.tvLearningCount);
        tvMasteredCount = findViewById(R.id.tvMasteredCount);

        cards = new CardView[]{
                findViewById(R.id.cardOptionA),
                findViewById(R.id.cardOptionB),
                findViewById(R.id.cardOptionC),
                findViewById(R.id.cardOptionD)
        };
        titles = new TextView[]{
                findViewById(R.id.tvOptionA),
                findViewById(R.id.tvOptionB),
                findViewById(R.id.tvOptionC),
                findViewById(R.id.tvOptionD)
        };

        for (int i = 0; i < 4; i++) {
            int idx = i;
            cards[i].setOnClickListener(v -> onOptionClicked(idx));
        }

        layoutMultipleChoice = findViewById(R.id.layoutMultipleChoice);
        layoutWriteMode = findViewById(R.id.layoutWriteMode);
        etWriteAnswer = findViewById(R.id.etWriteAnswer);
        tvWriteFeedback = findViewById(R.id.tvWriteFeedback);
        btnSubmitWrite = findViewById(R.id.btnSubmitWrite);
        btnAudio = findViewById(R.id.btnAudio);
        btnStarWord = findViewById(R.id.btnStarWord);
        layoutLearnExample = findViewById(R.id.layoutLearnExample);
        tvLearnExampleEn = findViewById(R.id.tvLearnExampleEn);
        tvLearnExampleVi = findViewById(R.id.tvLearnExampleVi);
        btnSpeakLearnSentence = findViewById(R.id.btnSpeakLearnSentence);

        View layoutImeBar = findViewById(R.id.layoutImeBar);
        Button btnImeMode = findViewById(R.id.btnImeMode);
        LinearLayout layoutCandidates = findViewById(R.id.layoutCandidates);

        imeController = new RomajiHelper.ImeController(
                this,
                etWriteAnswer,
                layoutImeBar,
                btnImeMode,
                layoutCandidates,
                () -> isJapaneseSession && currentWord != null && VocabItem.isJapaneseText(currentWord.getEnglishWord())
        );
        VocabItem.attachEnglishOnlyFilter(etWriteAnswer, () -> !isJapaneseSession);

        // Listeners
        findViewById(R.id.btnBack).setOnClickListener(v -> finish());

        tts = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true;
                tts.setLanguage(Locale.US);
            }
        });

        if (btnAudio != null) {
            btnAudio.setOnClickListener(v -> {
                speakCurrentWord();
            });
        }

        btnStarWord.setOnClickListener(v -> toggleStar());
        btnSubmitWrite.setOnClickListener(v -> onWriteSubmit());
        btnContinue.setOnClickListener(v -> nextQuestion());
        etWriteAnswer.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE
                    || actionId == EditorInfo.IME_ACTION_GO
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER
                    && event.getAction() == KeyEvent.ACTION_DOWN)) {
                onWriteSubmit();
                return true;
            }
            return false;
        });

        // Settings button
        findViewById(R.id.btnSettings).setOnClickListener(v -> showSettingsDialog());

        // AI Tutor button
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

    // ======================== SETTINGS DIALOG ========================

    private void showSettingsDialog() {
        String themeLabel = "🎨 Giao diện (Hiện tại: " + ThemeManager.getModeLabel(ThemeManager.getThemeMode(this)) + ")";
        String[] items;
        if (starredWords.isEmpty()) {
            items = new String[]{"Học lại từ đầu", themeLabel};
        } else {
            items = new String[]{
                    "Học lại từ đầu",
                    starOnlyMode ? "Học tất cả từ" : "Chỉ học từ gắn ⭐",
                    themeLabel
            };
        }

        new AlertDialog.Builder(this)
                .setTitle("Cài đặt")
                .setItems(items, (dialog, which) -> {
                    if (which == 0) {
                        restartLearn();
                    } else if (!starredWords.isEmpty() && which == 1) {
                        starOnlyMode = !starOnlyMode;
                        restartLearn();
                    } else {
                        ThemeManager.showThemePickerDialog(this);
                    }
                })
                .setNegativeButton("Đóng", null)
                .show();
    }

    private void restartLearn() {
        if (lessonId > 0) {
            LearnVocabSessionManager.clearSession(this, lessonId);
        }
        queue.clear();
        wordState.clear();
        correctStreak.clear();
        answeredByMC.clear();
        answeredByWrite.clear();
        sessionCorrect = 0;
        sessionWrong = 0;

        List<VocabItem> source = starOnlyMode ? new ArrayList<>(starredWords) : allVocab;

        for (VocabItem item : source) {
            wordState.put(item, STATE_NEW);
            correctStreak.put(item, 0);
            answeredByMC.put(item, false);
            answeredByWrite.put(item, false);
        }
        queue.addAll(source);
        Collections.shuffle(queue);

        progressBar.setMax(source.size());
        updateStatusCounts();

        if (queue.isEmpty()) {
            Toast.makeText(this, starOnlyMode ? "Không có từ nào được gắn sao" : "Không có từ vựng", Toast.LENGTH_SHORT).show();
            if (starOnlyMode) {
                starOnlyMode = false;
                restartLearn();
            } else {
                finish();
            }
            return;
        }

        Toast.makeText(this, starOnlyMode ? "Chế độ: Chỉ từ gắn ⭐" : "Đã học lại từ đầu!", Toast.LENGTH_SHORT).show();
        nextQuestion();
    }

    // ======================== STAR ========================

    private void toggleStar() {
        if (currentWord == null) return;
        boolean nowStarred = StarredVocabManager.toggleStar(this, currentWord);
        if (nowStarred) {
            starredWords.add(currentWord);
            btnStarWord.setColorFilter(0xFFFBBF24); // Gold
            Toast.makeText(this, "⭐ Đã gắn sao & ghim lên màn hình khóa!", Toast.LENGTH_SHORT).show();
        } else {
            starredWords.remove(currentWord);
            btnStarWord.setColorFilter(0xFF9CA3AF);
            Toast.makeText(this, "Đã bỏ gắn sao", Toast.LENGTH_SHORT).show();
        }
        saveCurrentSession(false);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == LockScreenVocabHelper.REQ_POST_NOTIFICATIONS) {
            LockScreenVocabHelper.refreshLockScreenCard(this);
        }
    }

    // ======================== DATA ========================

    private void loadData() {
        lessonId = getIntent().getIntExtra("lessonId", -1);
        boolean learnAll = getIntent().getBooleanExtra("learnAll", false);
        ArrayList<Integer> selectedLessonIds = getIntent().getIntegerArrayListExtra("selectedLessonIds");
        
        AppDatabase db = AppDatabase.getInstance(this);
        List<VocabEntity> dbItems;
        
        if (learnAll || lessonId == 0) {
            dbItems = db.vocabDao().getAllVocab();
        } else if (selectedLessonIds != null && !selectedLessonIds.isEmpty()) {
            dbItems = db.vocabDao().getVocabByLessonIds(selectedLessonIds);
            for (Integer id : selectedLessonIds) {
                com.hieunn.learnenglish.db.LessonEntity l = db.lessonDao().getLessonById(id);
                if (MainActivity.isJapaneseLesson(l)) {
                    isJapaneseSession = true;
                    break;
                }
            }
        } else if (lessonId > 0) {
            com.hieunn.learnenglish.db.LessonEntity l = db.lessonDao().getLessonById(lessonId);
            isJapaneseSession = MainActivity.isJapaneseLesson(l);
            dbItems = db.vocabDao().getVocabByLessonId(lessonId);
        } else {
            dbItems = new ArrayList<>();
        }
        
        for (VocabEntity e : dbItems) {
            allVocab.add(new VocabItem(e.english, e.vietnamese, e.phonetic, e.wordType));
        }

        if (allVocab.isEmpty()) {
            Toast.makeText(this, "Không có từ vựng để học", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        // Kiểm tra xem có phiên học trước đó chưa hoàn thành không để tiếp tục đúng vị trí
        if (lessonId > 0 && LearnVocabSessionManager.hasSavedSession(this, lessonId)) {
            LearnVocabSessionManager.SessionData data = LearnVocabSessionManager.restoreSession(
                    this,
                    lessonId,
                    allVocab,
                    wordState,
                    correctStreak,
                    answeredByMC,
                    answeredByWrite,
                    starredWords,
                    queue
            );
            if (data != null) {
                sessionCorrect = data.sessionCorrect;
                sessionWrong = data.sessionWrong;
                starOnlyMode = data.starOnlyMode;
                progressBar.setMax(allVocab.size());
                updateStatusCounts();

                if (queue.isEmpty()) {
                    showCompletionDialog();
                } else {
                    Toast.makeText(this, "Tiếp tục bài học: Đã nắm vững " + data.masteredCount + "/" + allVocab.size() + " từ", Toast.LENGTH_SHORT).show();
                    nextQuestion();
                }
                return;
            }
        }

        // Initialize all words as NEW
        for (VocabItem item : allVocab) {
            wordState.put(item, STATE_NEW);
            correctStreak.put(item, 0);
            answeredByMC.put(item, false);
            answeredByWrite.put(item, false);
        }
        queue.addAll(allVocab);
        Collections.shuffle(queue);
        progressBar.setMax(allVocab.size());

        nextQuestion();
    }

    // ======================== STATUS COUNTS ========================

    private void updateStatusCounts() {
        int newCount = 0, learningCount = 0, masteredCount = 0;
        List<VocabItem> source = starOnlyMode ? new ArrayList<>(starredWords) : allVocab;
        for (VocabItem item : source) {
            Integer state = wordState.get(item);
            if (state == null || state == STATE_NEW) newCount++;
            else if (state == STATE_LEARNING) learningCount++;
            else if (state == STATE_MASTERED) masteredCount++;
        }
        tvNewCount.setText(String.valueOf(newCount));
        tvLearningCount.setText(String.valueOf(learningCount));
        tvMasteredCount.setText(String.valueOf(masteredCount));

        progressBar.setProgress(masteredCount);
        String countStr = "Nắm vững: " + masteredCount + " / " + source.size();
        if (sessionCorrect + sessionWrong > 0) {
            countStr += " • Đúng: " + sessionCorrect + " | Sai: " + sessionWrong;
        }
        tvCount.setText(countStr);
    }

    // ======================== PICK NEXT WORD ========================

    private VocabItem pickNextWord() {
        // Priority 1: NEW words (chưa học)
        for (VocabItem item : queue) {
            Integer state = wordState.get(item);
            if (state != null && state == STATE_NEW) {
                return item;
            }
        }
        // Priority 2: LEARNING words (đang học, đã sai)
        for (VocabItem item : queue) {
            Integer state = wordState.get(item);
            if (state != null && state == STATE_LEARNING) {
                return item;
            }
        }
        // Fallback: first in queue
        return queue.isEmpty() ? null : queue.get(0);
    }

    // ======================== NEXT QUESTION ========================

    private void nextQuestion() {
        // Remove mastered words from queue
        List<VocabItem> toRemove = new ArrayList<>();
        for (VocabItem item : queue) {
            Integer state = wordState.get(item);
            if (state != null && state == STATE_MASTERED) {
                toRemove.add(item);
            }
        }
        queue.removeAll(toRemove);

        updateStatusCounts();

        if (queue.isEmpty()) {
            showCompletionDialog();
            return;
        }

        answered = false;
        pendingAutoSpeakWord = null;
        btnContinue.setVisibility(View.GONE);

        currentWord = pickNextWord();

        // Update star icon (sync with global StarredVocabManager)
        boolean isGloballyStarred = StarredVocabManager.isStarred(this, currentWord.getEnglishWord());
        if (isGloballyStarred) {
            starredWords.add(currentWord);
        } else {
            starredWords.remove(currentWord);
        }
        if (isGloballyStarred) {
            btnStarWord.setColorFilter(0xFFFBBF24);
        } else {
            btnStarWord.setColorFilter(0xFF9CA3AF);
        }

        // Decide mode: 
        // - First encounter (NEW): always Multiple Choice
        // - LEARNING with MC done but not Write: force Write
        // - LEARNING with Write done but not MC: force MC
        // - Otherwise: random 40% Write / 60% MC
        Integer state = wordState.get(currentWord);
        Boolean mcDone = answeredByMC.get(currentWord);
        Boolean writeDone = answeredByWrite.get(currentWord);

        if (state != null && state == STATE_NEW) {
            isWriteMode = false; // First time: always MC
        } else if (mcDone != null && mcDone && (writeDone == null || !writeDone)) {
            isWriteMode = true; // Force write to get second correct
        } else if (writeDone != null && writeDone && (mcDone == null || !mcDone)) {
            isWriteMode = false; // Force MC to get second correct
        } else {
            isWriteMode = Math.random() < 0.4;
        }

        if (isWriteMode) {
            showWriteMode();
        } else {
            showMultipleChoiceMode();
        }
    }

    // ======================== SHOW MODES ========================

    private void speakCurrentWord() {
        if (currentWord == null) return;
        String word = currentWord.getEnglishWord();
        String lang = VocabItem.isJapaneseText(word) ? "ja" : "en";
        NaturalVoicePlayer.speak(this, word, lang);
    }

    private void showWriteMode() {
        layoutMultipleChoice.setVisibility(View.GONE);
        layoutWriteMode.setVisibility(View.VISIBLE);

        if (VocabItem.isJapaneseText(currentWord.getEnglishWord())) {
            tvQuestionLabel.setText("Ý nghĩa tiếng Việt");
            tvInstruction.setText("Gõ Romaji hoặc tiếng Nhật");
            etWriteAnswer.setHint("Gõ Romaji hoặc tiếng Nhật");
        } else {
            tvQuestionLabel.setText("Định nghĩa");
            tvInstruction.setText("Gõ thuật ngữ tiếng Anh tương ứng");
            etWriteAnswer.setHint("Nhập câu trả lời");
        }
        if (imeController != null) {
            imeController.refreshVisibility();
        }
        tvWord.setText(currentWord.getVietnameseMeaning());

        if (btnAudio != null) btnAudio.setVisibility(View.GONE);
        etWriteAnswer.setEnabled(true);
        etWriteAnswer.setText("");
        tvWriteFeedback.setVisibility(View.GONE);
        btnSubmitWrite.setVisibility(View.VISIBLE);
        if (layoutLearnExample != null) {
            layoutLearnExample.setVisibility(View.GONE);
        }
        etWriteAnswer.requestFocus();
        etWriteAnswer.post(this::showKeyboard);
    }

    private void showMultipleChoiceMode() {
        hideKeyboard();
        layoutMultipleChoice.setVisibility(View.VISIBLE);
        layoutWriteMode.setVisibility(View.GONE);

        if (VocabItem.isJapaneseText(currentWord.getEnglishWord())) {
            tvQuestionLabel.setText("Tiếng Nhật");
            tvInstruction.setText("Chọn định nghĩa tiếng Việt đúng");
            if (layoutLearnExample != null) layoutLearnExample.setVisibility(View.GONE);
        } else {
            tvQuestionLabel.setText("Thuật ngữ");
            tvInstruction.setText("Chọn định nghĩa đúng");
            showExampleSentence(false);
        }
        tvWord.setText(currentWord.getEnglishWord());

        if (btnAudio != null) btnAudio.setVisibility(View.VISIBLE);
        speakCurrentWord();

        for (int i = 0; i < 4; i++) {
            cards[i].setCardBackgroundColor(0xFFFFFFFF);
            titles[i].setTextColor(0xFF1F2937);
        }

        List<VocabItem> source = starOnlyMode ? new ArrayList<>(starredWords) : allVocab;
        List<VocabItem> wrongChoices = new ArrayList<>(source);
        wrongChoices.remove(currentWord);
        Collections.shuffle(wrongChoices);

        correctPosition = (int) (Math.random() * 4);
        int wrongIdx = 0;

        for (int i = 0; i < 4; i++) {
            if (i == correctPosition) {
                titles[i].setText(currentWord.getVietnameseMeaning());
            } else {
                if (wrongIdx < wrongChoices.size()) {
                    titles[i].setText(wrongChoices.get(wrongIdx).getVietnameseMeaning());
                    wrongIdx++;
                } else {
                    titles[i].setText("Lựa chọn khác " + i);
                }
            }
        }
    }

    // ======================== ANSWER HANDLERS ========================

    private void onOptionClicked(int idx) {
        if (answered) return;
        answered = true;

        // Mark word as at least LEARNING
        if (wordState.get(currentWord) != null && wordState.get(currentWord) == STATE_NEW) {
            wordState.put(currentWord, STATE_LEARNING);
        }

        if (idx == correctPosition) {
            sessionCorrect++;
            cards[idx].setCardBackgroundColor(0xFFD1FAE5);
            titles[idx].setTextColor(0xFF065F46);
            boolean hasExample = showExampleSentence(true);

            onCorrectAnswer(false);
            recordVocabAnswer(true);
            if (hasExample) {
                btnContinue.setText("Tiếp tục →");
                btnContinue.setVisibility(View.VISIBLE);
            } else {
                tvWord.postDelayed(this::nextQuestion, 800);
            }
        } else {
            sessionWrong++;
            cards[idx].setCardBackgroundColor(0xFFFEE2E2);
            titles[idx].setTextColor(0xFF991B1B);
            cards[correctPosition].setCardBackgroundColor(0xFFD1FAE5);
            titles[correctPosition].setTextColor(0xFF065F46);
            showExampleSentence(true);

            onWrongAnswer();
            recordVocabAnswer(false);
            btnContinue.setText("Tiếp tục →");
            btnContinue.setVisibility(View.VISIBLE);
        }
    }

    private boolean showExampleSentence(boolean showVietnamese) {
        if (layoutLearnExample == null || currentWord == null || isJapaneseSession || currentWord.isJapanese()) {
            if (layoutLearnExample != null) layoutLearnExample.setVisibility(View.GONE);
            return false;
        }
        EnglishExampleManager.ExampleSentence ex = EnglishExampleManager.getExample(this, currentWord.getEnglishWord());
        if (ex == null) {
            layoutLearnExample.setVisibility(View.GONE);
            return false;
        }
        layoutLearnExample.setVisibility(View.VISIBLE);
        tvLearnExampleEn.setText("💬 " + ex.english);
        tvLearnExampleVi.setText(ex.vietnamese);
        tvLearnExampleVi.setVisibility(showVietnamese && !ex.vietnamese.isEmpty() ? View.VISIBLE : View.GONE);
        NaturalVoicePlayer.prefetch(this, ex.english);
        btnSpeakLearnSentence.setOnClickListener(v -> NaturalVoicePlayer.speak(this, ex.english, "en"));
        return true;
    }

    private void onWriteSubmit() {
        if (answered) return;
        answered = true;

        String answer = (imeController != null) ? imeController.finalizeAnswer() : etWriteAnswer.getText().toString().trim();
        etWriteAnswer.setEnabled(false);
        hideKeyboard();

        // Mark word as at least LEARNING
        if (wordState.get(currentWord) != null && wordState.get(currentWord) == STATE_NEW) {
            wordState.put(currentWord, STATE_LEARNING);
        }

        tvWriteFeedback.setVisibility(View.VISIBLE);

        if (VocabItem.isAnswerMatching(answer, currentWord.getEnglishWord(), currentWord.getPhonetic())) {
            sessionCorrect++;
            tvWriteFeedback.setText("Chính xác!");
            tvWriteFeedback.setTextColor(ThemeManager.fg(tvWriteFeedback.getContext(), 0xFF065F46));
            boolean hasExample = showExampleSentence(true);
            speakCurrentWord();

            onCorrectAnswer(true);
            recordVocabAnswer(true);
            if (hasExample) {
                btnSubmitWrite.setVisibility(View.GONE);
                btnContinue.setText("Tiếp tục →");
                btnContinue.setVisibility(View.VISIBLE);
            } else {
                tvWord.postDelayed(this::nextQuestion, 800);
            }
        } else {
            sessionWrong++;
            String feedback = "Chưa đúng. Đáp án đúng là:\n" + currentWord.getEnglishWord();
            if (currentWord.getPhonetic() != null && !currentWord.getPhonetic().isEmpty()) {
                feedback += " [" + currentWord.getPhonetic() + "]";
            }
            tvWriteFeedback.setText(feedback);
            tvWriteFeedback.setTextColor(ThemeManager.fg(tvWriteFeedback.getContext(), 0xFF991B1B));
            showExampleSentence(true);
            speakCurrentWord();

            onWrongAnswer();
            recordVocabAnswer(false);
            btnSubmitWrite.setVisibility(View.GONE);
            btnContinue.setText("Tiếp tục →");
            btnContinue.setVisibility(View.VISIBLE);
        }
    }

    // ======================== CORE ALGORITHM ========================

    private void onCorrectAnswer(boolean wasWrite) {
        int streak = correctStreak.containsKey(currentWord) ? correctStreak.get(currentWord) : 0;
        streak++;
        correctStreak.put(currentWord, streak);

        if (wasWrite) {
            answeredByWrite.put(currentWord, true);
        } else {
            answeredByMC.put(currentWord, true);
        }

        Boolean mcDone = answeredByMC.get(currentWord);
        Boolean writeDone = answeredByWrite.get(currentWord);

        // Nắm vững khi đúng 2 lần (cả MC lẫn Write)
        if (streak >= 2 && (mcDone != null && mcDone) && (writeDone != null && writeDone)) {
            wordState.put(currentWord, STATE_MASTERED);
        } else {
            wordState.put(currentWord, STATE_LEARNING);
            // Move to later in queue so other words get a chance
            queue.remove(currentWord);
            // Insert at a random position in the second half of the queue
            int insertPos = Math.max(1, queue.size() / 2) + (int) (Math.random() * Math.max(1, queue.size() / 2));
            insertPos = Math.min(insertPos, queue.size());
            queue.add(insertPos, currentWord);
        }
    }

    private void onWrongAnswer() {
        // Reset streak
        correctStreak.put(currentWord, 0);
        wordState.put(currentWord, STATE_LEARNING);

        // Move to back of queue but will reappear soon (2-4 positions later)
        queue.remove(currentWord);
        int insertPos = Math.min(2 + (int) (Math.random() * 3), queue.size());
        queue.add(insertPos, currentWord);
    }

    private void recordVocabAnswer(boolean isCorrect) {
        if (lessonId > 0) {
            LessonProgressManager.recordVocabAnswer(this, lessonId, isCorrect, getMasteredCount(), getLearningCount());
            saveCurrentSession(false);
        }
    }

    private int getLearningCount() {
        int count = 0;
        for (VocabItem item : allVocab) {
            Integer state = wordState.get(item);
            if (state != null && state == STATE_LEARNING) count++;
        }
        return count;
    }

    private void saveCurrentSession(boolean isCompleted) {
        if (lessonId > 0 && !allVocab.isEmpty()) {
            LearnVocabSessionManager.saveSession(
                    this,
                    lessonId,
                    allVocab,
                    wordState,
                    correctStreak,
                    answeredByMC,
                    answeredByWrite,
                    starredWords,
                    queue,
                    sessionCorrect,
                    sessionWrong,
                    starOnlyMode,
                    isCompleted
            );
        }
    }

    private int getMasteredCount() {
        int count = 0;
        for (VocabItem item : allVocab) {
            Integer state = wordState.get(item);
            if (state != null && state == STATE_MASTERED) count++;
        }
        return count;
    }

    private void showKeyboard() {
        if (etWriteAnswer == null) return;
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.showSoftInput(etWriteAnswer, InputMethodManager.SHOW_IMPLICIT);
        }
    }

    private void hideKeyboard() {
        if (etWriteAnswer != null) {
            etWriteAnswer.clearFocus();
        }
        View target = getCurrentFocus();
        if (target == null) {
            target = etWriteAnswer != null ? etWriteAnswer : findViewById(R.id.main);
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

    // ======================== COMPLETION ========================

    private void showCompletionDialog() {
        hideKeyboard();
        saveCurrentSession(true);
        updateStatusCounts();
        int total = sessionCorrect + sessionWrong;
        int accuracy = total > 0 ? (sessionCorrect * 100) / total : 100;

        String msg = "Bạn đã nắm vững tất cả từ vựng trong bộ thẻ này!\n\n"
                + "✅ Số lần làm đúng: " + sessionCorrect + "\n"
                + "❌ Số lần làm sai: " + sessionWrong + "\n"
                + "🎯 Độ chính xác: " + accuracy + "%";

        new AlertDialog.Builder(this)
                .setTitle("🎉 Chúc mừng!")
                .setMessage(msg)
                .setPositiveButton("Học lại", (d, w) -> restartLearn())
                .setNegativeButton("Hoàn tất", (d, w) -> finish())
                .setCancelable(false)
                .show();
    }

    // ======================== LIFECYCLE ========================

    @Override
    protected void onPause() {
        super.onPause();
        NaturalVoicePlayer.stop();
        saveCurrentSession(false);
    }

    @Override
    protected void onDestroy() {
        if (tts != null) {
            ttsReady = false;
            pendingAutoSpeakWord = null;
            tts.stop();
            tts.shutdown();
        }
        super.onDestroy();
    }
}
