package com.hieunn.learnenglish;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.hieunn.learnenglish.ai.AiChatAdapter;
import com.hieunn.learnenglish.ai.AiChatMessage;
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

public class AiSpeakingActivity extends AppCompatActivity {

    public static final String EXTRA_LESSON_ID = "extra_lesson_id";
    public static final String EXTRA_LANGUAGE = "extra_language"; // "en" or "ja"
    public static final String EXTRA_LESSON_TOPIC = "extra_lesson_topic";
    public static final String EXTRA_LESSON_VOCAB = "extra_lesson_vocab";

    private static final String[] LEVELS_EN = {"Cơ bản (A1-A2)", "Trung cấp (B1-B2)", "Nâng cao (C1)"};
    private static final String[] LEVELS_JA = {"Cơ bản (N5)", "Trung cấp (N4-N3)", "Nâng cao (N2)"};

    private int lessonId = -1;
    private String currentSessionId = "";
    private String currentLang = "en";
    private int currentLevelIndex = 0;
    private String currentTopic = "Giao tiếp tự do";
    private String lessonTopic = "";
    private String lessonVocab = "";

    private static class LessonVocabTarget {
        final String word;
        final String meaning;
        final int learnedState; // 2=mastered, 1=learning, 0=new

        LessonVocabTarget(String word, String meaning, int learnedState) {
            this.word = word;
            this.meaning = meaning;
            this.learnedState = learnedState;
        }
    }

    private final List<LessonVocabTarget> lessonVocabTargets = new ArrayList<>();
    private final Set<String> usedVocabKeys = new HashSet<>();
    private final List<String> topics = new ArrayList<>();
    private final List<AiChatMessage> messages = new ArrayList<>();
    private final List<GeminiApiClient.ChatTurn> apiHistory = new ArrayList<>();

    private AiChatAdapter adapter;
    private RecyclerView rvChat;
    private EditText etMessage;
    private ImageButton btnMic;
    private ImageButton btnSend;
    private TextView tvSubtitle;
    private TextView btnLangEn;
    private TextView btnLangJa;
    private TextView btnAutoSpeak;
    private Spinner spLevel;
    private LinearLayout layoutTopics;
    private View layoutLessonVocabBar;
    private TextView tvLessonVocabProgress;
    private LinearLayout layoutLessonVocabChips;
    private View bannerApiKey;
    private View layoutStatus;
    private TextView tvStatus;
    private View pbStatus;

    private TextToSpeech tts;
    private boolean isTtsReady = false;
    private SpeechRecognizer speechRecognizer;
    private boolean isListening = false;
    private boolean isRequestInFlight = false;
    private boolean isSpinnerInitialized = false;

    private ActivityResultLauncher<String> micPermissionLauncher;
    private ActivityResultLauncher<Intent> speechIntentLauncher;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_ai_speaking);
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
        registerLaunchers();
        initViews();
        initTts();
        initSpeechRecognizer();
        setupTopics();
        setupLevelSpinner();
        updateLanguageUI();
        updateAutoSpeakUI();
        updateApiKeyBanner();
        renderLessonVocabChips();

        if (!restoreLatestConversationIfAvailable()) {
            if (GeminiConfig.hasApiKey(this)) {
                startNewConversation(false);
            } else {
                addWelcomeNoKeyMessage();
            }
        }
    }

    private void registerLaunchers() {
        micPermissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                granted -> {
                    if (granted) {
                        startListening();
                    } else {
                        Toast.makeText(this, "Cần quyền Micro để luyện nói bằng giọng nói. Bạn vẫn có thể gõ tin nhắn bên dưới.", Toast.LENGTH_LONG).show();
                    }
                }
        );

        speechIntentLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                        ArrayList<String> matches = result.getData().getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
                        if (matches != null && !matches.isEmpty()) {
                            String spoken = matches.get(0);
                            if (spoken != null && !spoken.trim().isEmpty()) {
                                sendUserMessage(spoken.trim());
                            }
                        }
                    }
                }
        );
    }

    private void initViews() {
        ImageButton btnBack = findViewById(R.id.btnBack);
        btnBack.setOnClickListener(v -> finish());

        ImageButton btnSettings = findViewById(R.id.btnSettings);
        btnSettings.setOnClickListener(v -> openSettings());

        TextView btnNewChat = findViewById(R.id.btnNewChat);
        if (btnNewChat != null) {
            btnNewChat.setOnClickListener(v -> confirmAndStartNewConversation());
        }

        TextView btnHistory = findViewById(R.id.btnHistory);
        if (btnHistory != null) {
            btnHistory.setOnClickListener(v -> showConversationHistoryDialog());
        }

        TextView btnEvaluate = findViewById(R.id.btnEvaluate);
        btnEvaluate.setOnClickListener(v -> evaluateSession());

        tvSubtitle = findViewById(R.id.tvSubtitle);
        if (tvSubtitle != null && !lessonTopic.isEmpty()) {
            tvSubtitle.setText("📚 " + lessonTopic);
        }

        btnLangEn = findViewById(R.id.btnLangEn);
        btnLangJa = findViewById(R.id.btnLangJa);
        btnAutoSpeak = findViewById(R.id.btnAutoSpeak);
        spLevel = findViewById(R.id.spLevel);
        layoutTopics = findViewById(R.id.layoutTopics);
        layoutLessonVocabBar = findViewById(R.id.layoutLessonVocabBar);
        tvLessonVocabProgress = findViewById(R.id.tvLessonVocabProgress);
        layoutLessonVocabChips = findViewById(R.id.layoutLessonVocabChips);
        bannerApiKey = findViewById(R.id.bannerApiKey);
        layoutStatus = findViewById(R.id.layoutStatus);
        tvStatus = findViewById(R.id.tvStatus);
        pbStatus = findViewById(R.id.pbStatus);
        rvChat = findViewById(R.id.rvChat);
        etMessage = findViewById(R.id.etMessage);
        btnSend = findViewById(R.id.btnSend);
        btnMic = findViewById(R.id.btnMic);

        bannerApiKey.setOnClickListener(v -> openSettings());

        // Khóa ngôn ngữ theo đúng phần Tiếng Anh / Tiếng Nhật đã mở từ app
        boolean isEnMode = "en".equals(currentLang);
        btnLangEn.setVisibility(isEnMode ? View.VISIBLE : View.GONE);
        btnLangJa.setVisibility(isEnMode ? View.GONE : View.VISIBLE);
        btnLangEn.setText("🇬🇧 Tiếng Anh");
        btnLangJa.setText("🇯🇵 Tiếng Nhật");

        // Phần Tiếng Anh không cho phép nhập tiếng Nhật
        VocabItem.attachEnglishOnlyFilter(etMessage, () -> "en".equals(currentLang));

        btnAutoSpeak.setOnClickListener(v -> {
            boolean next = !GeminiConfig.isAutoSpeakEnabled(this);
            GeminiConfig.setAutoSpeakEnabled(this, next);
            updateAutoSpeakUI();
        });

        adapter = new AiChatAdapter(messages, new AiChatAdapter.OnChatActionListener() {
            @Override
            public void onSpeakRequested(String text, float rate) {
                speakText(text, rate);
            }

            @Override
            public void onSuggestionClicked(String suggestion) {
                etMessage.setText(suggestion);
                etMessage.setSelection(suggestion.length());
                speakText(suggestion, 0.9f);
                Toast.makeText(AiSpeakingActivity.this, "Đã điền gợi ý & đọc mẫu — bạn có thể nói theo hoặc bấm Gửi!", Toast.LENGTH_SHORT).show();
            }
        });

        LinearLayoutManager lm = new LinearLayoutManager(this);
        lm.setStackFromEnd(true);
        rvChat.setLayoutManager(lm);
        rvChat.setAdapter(adapter);

        btnSend.setOnClickListener(v -> {
            String text = etMessage.getText().toString().trim();
            if (!text.isEmpty()) {
                etMessage.setText("");
                sendUserMessage(text);
            }
        });

        btnMic.setOnClickListener(v -> {
            if (isListening) {
                stopListening();
            } else {
                requestMicAndListen();
            }
        });
    }

    private void openSettings() {
        boolean hadKeyBefore = GeminiConfig.hasApiKey(this);
        GeminiConfig.showSettingsDialog(this, () -> {
            updateApiKeyBanner();
            if (!hadKeyBefore && GeminiConfig.hasApiKey(this) && messages.size() <= 1) {
                startNewConversation(false);
            }
        });
    }

    private void updateApiKeyBanner() {
        bannerApiKey.setVisibility(GeminiConfig.hasApiKey(this) ? View.GONE : View.VISIBLE);
    }

    private void updateAutoSpeakUI() {
        boolean enabled = GeminiConfig.isAutoSpeakEnabled(this);
        btnAutoSpeak.setText(enabled ? "🔊 Tự đọc: Bật" : "🔇 Tự đọc: Tắt");
        btnAutoSpeak.setBackgroundResource(enabled ? R.drawable.bg_badge_blue : R.drawable.bg_badge_gray);
        btnAutoSpeak.setTextColor(ThemeManager.fg(btnAutoSpeak.getContext(), enabled ? 0xFF2563EB : 0xFF6B7280));
    }

    private void setupTopics() {
        topics.clear();
        if (!lessonTopic.isEmpty()) {
            topics.add("📚 " + lessonTopic);
            currentTopic = "📚 " + lessonTopic;
        }
        topics.add("Giao tiếp tự do");
        topics.add("Quán cà phê & Nhà hàng");
        topics.add("Du lịch & Khách sạn");
        topics.add("Phỏng vấn xin việc");
        topics.add("Cuộc sống hằng ngày");
        topics.add("Mua sắm");
        if (lessonTopic.isEmpty()) {
            currentTopic = topics.get(0);
        }
        renderTopicChips();
    }

    private void renderTopicChips() {
        layoutTopics.removeAllViews();
        float density = getResources().getDisplayMetrics().density;
        for (String topic : topics) {
            TextView chip = new TextView(this);
            chip.setText(topic);
            chip.setTextSize(12);
            chip.setTypeface(null, android.graphics.Typeface.BOLD);
            boolean selected = topic.equals(currentTopic);
            chip.setBackgroundResource(selected ? R.drawable.bg_chip_selected : R.drawable.bg_chip_unselected);
            chip.setTextColor(ThemeManager.fg(chip.getContext(), selected ? 0xFFFFFFFF : 0xFF4B5563));
            int pH = (int) (12 * density);
            int pV = (int) (6 * density);
            chip.setPadding(pH, pV, pH, pV);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = (int) (8 * density);
            chip.setLayoutParams(lp);
            chip.setOnClickListener(v -> {
                if (!topic.equals(currentTopic)) {
                    persistCurrentSession();
                    currentTopic = topic;
                    renderTopicChips();
                    if (GeminiConfig.hasApiKey(this)) {
                        startNewConversation(true);
                    }
                }
            });
            layoutTopics.addView(chip);
        }
    }

    private void setupLevelSpinner() {
        isSpinnerInitialized = false;
        String[] labels = "ja".equals(currentLang) ? LEVELS_JA : LEVELS_EN;
        ArrayAdapter<String> levelAdapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_dropdown_item, labels);
        spLevel.setAdapter(levelAdapter);
        spLevel.setSelection(Math.min(currentLevelIndex, labels.length - 1));
        spLevel.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (!isSpinnerInitialized) {
                    isSpinnerInitialized = true;
                    return;
                }
                if (currentLevelIndex != position) {
                    persistCurrentSession();
                    currentLevelIndex = position;
                    if (GeminiConfig.hasApiKey(AiSpeakingActivity.this)) {
                        startNewConversation(true);
                    }
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
    }

    private void switchLanguage(String lang) {
        if (currentLang.equals(lang)) return;
        currentLang = lang;
        stopTts();
        applyTtsLanguage();
        updateLanguageUI();
        setupLevelSpinner();
        if (GeminiConfig.hasApiKey(this)) {
            startNewConversation(true);
        }
    }

    private void updateLanguageUI() {
        boolean isEn = "en".equals(currentLang);
        btnLangEn.setBackgroundResource(isEn ? R.drawable.bg_chip_selected : R.drawable.bg_chip_unselected);
        btnLangEn.setTextColor(ThemeManager.fg(btnLangEn.getContext(), isEn ? 0xFFFFFFFF : 0xFF4B5563));
        btnLangJa.setBackgroundResource(!isEn ? R.drawable.bg_chip_selected : R.drawable.bg_chip_unselected);
        btnLangJa.setTextColor(ThemeManager.fg(btnLangJa.getContext(), !isEn ? 0xFFFFFFFF : 0xFF4B5563));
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

    private void speakText(String text, float rate) {
        if (text == null || text.trim().isEmpty()) return;
        NaturalVoicePlayer.speak(this, text, currentLang, rate);
    }

    private void stopTts() {
        NaturalVoicePlayer.stop();
        if (tts != null) {
            try {
                tts.stop();
            } catch (Exception ignored) {
            }
        }
    }

    private void initSpeechRecognizer() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            return;
        }
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this);
        speechRecognizer.setRecognitionListener(new RecognitionListener() {
            @Override
            public void onReadyForSpeech(Bundle params) {
                setListeningState(true, "🎙️ Đang nghe (" + ("ja".equals(currentLang) ? "Tiếng Nhật" : "Tiếng Anh") + ")... Hãy nói!");
            }

            @Override
            public void onBeginningOfSpeech() {
            }

            @Override
            public void onRmsChanged(float rmsdB) {
            }

            @Override
            public void onBufferReceived(byte[] buffer) {
            }

            @Override
            public void onEndOfSpeech() {
                setListeningState(false, "Đang xử lý giọng nói...");
            }

            @Override
            public void onError(int error) {
                setListeningState(false, null);
                if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                    Toast.makeText(AiSpeakingActivity.this, "Không nghe rõ giọng nói. Hãy bấm micro và thử nói lại!", Toast.LENGTH_SHORT).show();
                } else if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                    Toast.makeText(AiSpeakingActivity.this, "Chưa cấp quyền Micro.", Toast.LENGTH_SHORT).show();
                } else if (error != SpeechRecognizer.ERROR_CLIENT) {
                    // Fallback to system Speech Intent dialog if direct recognizer fails
                    launchSpeechIntentFallback();
                }
            }

            @Override
            public void onResults(Bundle results) {
                setListeningState(false, null);
                ArrayList<String> matches = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (matches != null && !matches.isEmpty()) {
                    String spoken = matches.get(0);
                    if (spoken != null && !spoken.trim().isEmpty()) {
                        sendUserMessage(spoken.trim());
                    }
                }
            }

            @Override
            public void onPartialResults(Bundle partialResults) {
                ArrayList<String> partial = partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (partial != null && !partial.isEmpty()) {
                    String text = partial.get(0);
                    if (text != null && !text.trim().isEmpty()) {
                        showStatus("🎙️ " + text, true);
                    }
                }
            }

            @Override
            public void onEvent(int eventType, Bundle params) {
            }
        });
    }

    private void requestMicAndListen() {
        if (!GeminiConfig.hasApiKey(this)) {
            openSettings();
            return;
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED) {
            startListening();
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO);
        }
    }

    private void startListening() {
        stopTts();
        if (speechRecognizer == null) {
            launchSpeechIntentFallback();
            return;
        }
        Intent intent = buildSpeechIntent();
        try {
            speechRecognizer.startListening(intent);
            setListeningState(true, "🎙️ Đang mở micro...");
        } catch (Exception e) {
            setListeningState(false, null);
            launchSpeechIntentFallback();
        }
    }

    private void stopListening() {
        if (speechRecognizer != null) {
            try {
                speechRecognizer.stopListening();
            } catch (Exception ignored) {
            }
        }
        setListeningState(false, null);
    }

    private Intent buildSpeechIntent() {
        String langTag = "ja".equals(currentLang) ? "ja-JP" : "en-US";
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, langTag);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, langTag);
        intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        intent.putExtra(RecognizerIntent.EXTRA_PROMPT,
                "ja".equals(currentLang) ? "Hãy nói tiếng Nhật..." : "Hãy nói tiếng Anh...");
        return intent;
    }

    private void launchSpeechIntentFallback() {
        try {
            speechIntentLauncher.launch(buildSpeechIntent());
        } catch (Exception e) {
            Toast.makeText(this, "Thiết bị không hỗ trợ nhận diện giọng nói. Bạn có thể gõ câu trả lời ở ô nhập bên trái!", Toast.LENGTH_LONG).show();
        }
    }

    private void setListeningState(boolean listening, String statusText) {
        isListening = listening;
        btnMic.setBackgroundResource(listening ? R.drawable.bg_mic_listening : R.drawable.bg_mic_idle);
        if (statusText != null) {
            showStatus(statusText, true);
        } else if (!isRequestInFlight) {
            hideStatus();
        }
    }

    private void showStatus(String text, boolean showSpinner) {
        layoutStatus.setVisibility(View.VISIBLE);
        tvStatus.setText(text);
        pbStatus.setVisibility(showSpinner ? View.VISIBLE : View.GONE);
    }

    private void hideStatus() {
        layoutStatus.setVisibility(View.GONE);
    }

    private void addWelcomeNoKeyMessage() {
        messages.clear();
        apiHistory.clear();
        List<String> tips = new ArrayList<>();
        tips.add("Hello! I want to practice speaking English.");
        messages.add(new AiChatMessage(
                false,
                "Xin chào! Hãy cài đặt Gemini API Key miễn phí (bấm biểu tượng ⚙️ ở góc phải) để bắt đầu trò chuyện luyện nói cùng AI Gemini nhé!",
                "Sau khi lưu API Key, AI sẽ bắt đầu hội thoại, đọc giọng chuẩn và góp ý ngữ pháp cho từng câu bạn nói.",
                "",
                "",
                tips
        ));
        adapter.notifyDataSetChanged();
    }

    private String buildSystemPrompt() {
        String langName = "ja".equals(currentLang) ? "Japanese (Tiếng Nhật)" : "English (Tiếng Anh)";
        String levelLabel = ("ja".equals(currentLang) ? LEVELS_JA : LEVELS_EN)[currentLevelIndex];
        StringBuilder sb = new StringBuilder();
        sb.append("You are a friendly, encouraging ").append(langName)
                .append(" speaking tutor for a Vietnamese learner.\n");
        sb.append("Learner level: ").append(levelLabel).append(".\n");
        sb.append("Conversation scenario/topic: ").append(currentTopic).append(".\n");
        if (!lessonVocabTargets.isEmpty()) {
            StringBuilder allTargetStr = new StringBuilder();
            StringBuilder remainingStr = new StringBuilder();
            int remCount = 0;
            for (LessonVocabTarget t : lessonVocabTargets) {
                if (allTargetStr.length() > 0) allTargetStr.append(", ");
                allTargetStr.append(t.word);
                if (!t.meaning.isEmpty()) allTargetStr.append(" (").append(t.meaning).append(")");
                if (!usedVocabKeys.contains(t.word.toLowerCase(Locale.US)) && remCount < 8) {
                    if (remainingStr.length() > 0) remainingStr.append(", ");
                    remainingStr.append(t.word);
                    remCount++;
                }
            }
            sb.append("Target lesson vocabulary learned by the user: ").append(allTargetStr).append(".\n");
            if (remainingStr.length() > 0) {
                sb.append("PRIORITY: Actively steer your next question so the learner naturally uses 1-2 of these unused lesson words: ")
                        .append(remainingStr).append(".\n");
                sb.append("Also include at least one of these lesson words inside your 2 suggested replies in 'suggestions'!\n");
            }
        } else if (!lessonVocab.isEmpty()) {
            sb.append("Try to naturally weave in and encourage using these lesson words: ")
                    .append(lessonVocab).append(".\n");
        }
        sb.append("Rules:\n");
        sb.append("1. Keep your conversational reply short (1-3 natural sentences) and end with an engaging follow-up question so the learner keeps speaking.\n");
        sb.append("2. For Japanese, use natural Japanese matching the level (polite desu/masu for N5-N4), and put plain natural Japanese in 'reply' without romaji clutter.\n");
        sb.append("3. Evaluate the user's latest utterance gently in Vietnamese in 'feedback' (grammar, word choice, naturalness, and praise when they use lesson vocabulary). Leave 'feedback' and 'better_sentence' empty on the very first greeting.\n");
        sb.append("4. Provide 2 short, practical suggested responses in the target language in 'suggestions'.\n");
        sb.append("5. ALWAYS respond strictly as a valid JSON object with keys:\n");
        sb.append("{\n");
        sb.append("  \"reply\": \"string (in target language)\",\n");
        sb.append("  \"translation\": \"string (Vietnamese translation of reply)\",\n");
        sb.append("  \"feedback\": \"string (short Vietnamese feedback on user's previous sentence, or empty string)\",\n");
        sb.append("  \"better_sentence\": \"string (more natural phrasing in target language, or empty string)\",\n");
        sb.append("  \"suggestions\": [\"string\", \"string\"]\n");
        sb.append("}");
        return sb.toString();
    }

    private void confirmAndStartNewConversation() {
        boolean hasUserMsgs = false;
        for (AiChatMessage m : messages) {
            if (m.isUser) {
                hasUserMsgs = true;
                break;
            }
        }
        if (hasUserMsgs) {
            persistCurrentSession();
            new AlertDialog.Builder(this)
                    .setTitle("💬 Cuộc trò chuyện mới")
                    .setMessage("Cuộc trò chuyện hiện tại đã được lưu vào Lịch sử của bài này.\nBạn muốn bắt đầu cuộc trò chuyện mới ngay bây giờ?")
                    .setPositiveButton("Tạo mới", (d, w) -> startNewConversation(true))
                    .setNegativeButton("Hủy", null)
                    .show();
        } else {
            startNewConversation(true);
        }
    }

    private void startNewConversation(boolean forceFreshSessionId) {
        stopTts();
        if (forceFreshSessionId || currentSessionId.isEmpty()) {
            currentSessionId = AiConversationHistoryManager.newSessionId();
        }
        messages.clear();
        apiHistory.clear();
        usedVocabKeys.clear();
        renderLessonVocabChips();
        adapter.notifyDataSetChanged();

        if (!GeminiConfig.hasApiKey(this)) {
            addWelcomeNoKeyMessage();
            return;
        }

        StringBuilder kickOff = new StringBuilder();
        kickOff.append("Start a brand-new conversation now with a warm greeting and an opening question about: ")
                .append(currentTopic).append(".");
        if (!lessonVocabTargets.isEmpty()) {
            kickOff.append(" Invite the learner to use 1-2 of the target lesson words in their answer.");
        }
        apiHistory.add(new GeminiApiClient.ChatTurn("user", kickOff.toString()));
        callGeminiChat(true);
    }

    private void sendUserMessage(String userText) {
        if (!GeminiConfig.hasApiKey(this)) {
            openSettings();
            return;
        }
        if (isRequestInFlight) {
            Toast.makeText(this, "Gemini đang phản hồi, vui lòng chờ giây lát...", Toast.LENGTH_SHORT).show();
            return;
        }
        if ("en".equals(currentLang) && VocabItem.isJapaneseText(userText)) {
            Toast.makeText(this, "Phần Tiếng Anh không hỗ trợ nhập tiếng Nhật!", Toast.LENGTH_SHORT).show();
            return;
        }

        if (currentSessionId.isEmpty()) {
            currentSessionId = AiConversationHistoryManager.newSessionId();
        }

        stopTts();
        messages.add(new AiChatMessage(true, userText));
        adapter.notifyItemInserted(messages.size() - 1);
        rvChat.scrollToPosition(messages.size() - 1);

        detectUsedVocabFromText(userText);
        renderLessonVocabChips();

        apiHistory.add(new GeminiApiClient.ChatTurn("user", userText));
        persistCurrentSession();
        callGeminiChat(false);
    }

    private void callGeminiChat(boolean isInitialGreeting) {
        isRequestInFlight = true;
        btnSend.setEnabled(false);
        showStatus("✨ Gemini đang suy nghĩ câu trả lời...", true);

        GeminiApiClient.sendChat(this, buildSystemPrompt(), new ArrayList<>(apiHistory), true, new GeminiApiClient.Callback() {
            @Override
            public void onSuccess(String responseText) {
                isRequestInFlight = false;
                btnSend.setEnabled(true);
                hideStatus();

                AiChatMessage aiMsg = parseAiSpeakingResponse(responseText, isInitialGreeting);
                apiHistory.add(new GeminiApiClient.ChatTurn("model", aiMsg.text));

                int prevLast = messages.size() - 1;
                messages.add(aiMsg);
                if (prevLast >= 0) {
                    adapter.notifyItemChanged(prevLast);
                }
                adapter.notifyItemInserted(messages.size() - 1);
                rvChat.scrollToPosition(messages.size() - 1);

                persistCurrentSession();

                if (GeminiConfig.isAutoSpeakEnabled(AiSpeakingActivity.this)) {
                    speakText(aiMsg.text, GeminiConfig.getSpeechRate(AiSpeakingActivity.this));
                }
            }

            @Override
            public void onError(String errorMessage) {
                isRequestInFlight = false;
                btnSend.setEnabled(true);
                hideStatus();
                // Roll back last user turn from apiHistory if needed so retry works cleanly
                if (!apiHistory.isEmpty() && "user".equals(apiHistory.get(apiHistory.size() - 1).role)) {
                    apiHistory.remove(apiHistory.size() - 1);
                }
                Toast.makeText(AiSpeakingActivity.this, errorMessage, Toast.LENGTH_LONG).show();
            }
        });
    }

    // ==================== LESSON VOCAB TRACKER & PER-LESSON HISTORY ====================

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
                // Prioritize words the learner has already learned/mastered (state 2 -> 1 -> 0)
                all.sort((a, b) -> Integer.compare(b.learnedState, a.learnedState));
                int max = Math.min(all.size(), 16);
                for (int i = 0; i < max; i++) {
                    lessonVocabTargets.add(all.get(i));
                }
                return;
            }
        }
        if (!lessonVocab.isEmpty()) {
            String[] parts = lessonVocab.split(",");
            for (String p : parts) {
                String w = p.trim();
                if (!w.isEmpty()) {
                    lessonVocabTargets.add(new LessonVocabTarget(w, "", 1));
                }
            }
        }
    }

    private void recomputeUsedVocabFromMessages() {
        usedVocabKeys.clear();
        for (AiChatMessage m : messages) {
            if (m.isUser) {
                detectUsedVocabFromText(m.text);
            }
        }
    }

    private void detectUsedVocabFromText(String text) {
        if (text == null || text.trim().isEmpty() || lessonVocabTargets.isEmpty()) return;
        String lowerText = text.toLowerCase(Locale.US);
        for (LessonVocabTarget t : lessonVocabTargets) {
            String key = t.word.toLowerCase(Locale.US);
            if (usedVocabKeys.contains(key)) continue;
            if (matchesVocabWord(lowerText, key)) {
                usedVocabKeys.add(key);
            }
        }
    }

    private boolean matchesVocabWord(String lowerText, String lowerTarget) {
        if (lowerTarget.isEmpty()) return false;
        String cleanTarget = lowerTarget.replaceAll("\\([^)]*\\)", "").trim();
        if (cleanTarget.isEmpty()) return false;
        if (VocabItem.isJapaneseText(cleanTarget)) {
            String speech = VocabItem.getCleanSpeechText(cleanTarget);
            return lowerText.contains(cleanTarget) || (!speech.isEmpty() && lowerText.contains(speech));
        }
        String[] variants = cleanTarget.split("/");
        for (String v : variants) {
            String tok = v.trim();
            if (tok.isEmpty()) continue;
            if (tok.startsWith("to ")) tok = tok.substring(3).trim();
            if (tok.length() <= 2) {
                if (Pattern.compile("\\b" + Pattern.quote(tok) + "\\b").matcher(lowerText).find()) {
                    return true;
                }
            } else {
                // Match base form or simple inflections (s, es, ed, ing)
                if (Pattern.compile("\\b" + Pattern.quote(tok) + "(s|es|ed|d|ing)?\\b").matcher(lowerText).find()) {
                    return true;
                }
            }
        }
        return false;
    }

    private void renderLessonVocabChips() {
        if (layoutLessonVocabBar == null || layoutLessonVocabChips == null) return;
        if (lessonVocabTargets.isEmpty()) {
            layoutLessonVocabBar.setVisibility(View.GONE);
            return;
        }
        layoutLessonVocabBar.setVisibility(View.VISIBLE);
        tvLessonVocabProgress.setText("📚 Từ mới bài học đã dùng: " + usedVocabKeys.size() + "/" + lessonVocabTargets.size() + " (chạm từ để nghe & xem nghĩa)");
        layoutLessonVocabChips.removeAllViews();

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
            chip.setTextColor(ThemeManager.fg(chip.getContext(), used ? 0xFF065F46 : 0xFF3730A3));
            chip.setPadding(pH, pV, pH, pV);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = (int) (6 * density);
            chip.setLayoutParams(lp);
            chip.setOnClickListener(v -> {
                speakText(t.word, 0.9f);
                String hint = t.meaning.isEmpty() ? t.word : (t.word + " = " + t.meaning);
                Toast.makeText(this, "💡 " + hint, Toast.LENGTH_SHORT).show();
            });
            layoutLessonVocabChips.addView(chip);
        }
    }

    private String getScopeKey() {
        return AiConversationHistoryManager.speakingScopeKey(lessonId, currentLang);
    }

    private boolean restoreLatestConversationIfAvailable() {
        AiConversationHistoryManager.SpeakingSession latest =
                AiConversationHistoryManager.getLatestSpeakingSession(this, getScopeKey());
        if (latest == null || latest.messages.isEmpty()) return false;
        applyLoadedSession(latest);
        return true;
    }

    private void applyLoadedSession(AiConversationHistoryManager.SpeakingSession session) {
        stopTts();
        currentSessionId = session.sessionId;
        if (session.topic != null && !session.topic.isEmpty() && topics.contains(session.topic)) {
            currentTopic = session.topic;
            renderTopicChips();
        }
        currentLevelIndex = Math.max(0, Math.min(session.levelIndex, 2));
        if (spLevel != null) {
            isSpinnerInitialized = false;
            spLevel.setSelection(currentLevelIndex);
        }
        messages.clear();
        messages.addAll(session.messages);
        apiHistory.clear();
        apiHistory.addAll(session.apiHistory);
        recomputeUsedVocabFromMessages();
        renderLessonVocabChips();
        adapter.notifyDataSetChanged();
        if (!messages.isEmpty()) {
            rvChat.scrollToPosition(messages.size() - 1);
        }
    }

    private void persistCurrentSession() {
        if (messages.isEmpty()) return;
        // Don't persist the placeholder "no API key" welcome message
        if (apiHistory.isEmpty()) return;
        if (currentSessionId.isEmpty()) {
            currentSessionId = AiConversationHistoryManager.newSessionId();
        }

        AiConversationHistoryManager.SpeakingSession s = new AiConversationHistoryManager.SpeakingSession();
        s.sessionId = currentSessionId;
        s.updatedAt = AiConversationHistoryManager.formatNow();
        s.topic = currentTopic;
        s.levelIndex = currentLevelIndex;
        s.usedVocabCount = usedVocabKeys.size();
        s.totalVocabCount = lessonVocabTargets.size();
        s.messages = new ArrayList<>(messages);
        s.apiHistory = new ArrayList<>(apiHistory);

        // Build readable preview title from first user message or topic
        String preview = currentTopic;
        for (AiChatMessage m : messages) {
            if (m.isUser && m.text != null && !m.text.trim().isEmpty()) {
                preview = m.text.trim().replace('\n', ' ');
                if (preview.length() > 42) preview = preview.substring(0, 42) + "...";
                break;
            }
        }
        s.title = preview;

        AiConversationHistoryManager.saveOrUpdateSpeakingSession(this, getScopeKey(), s);
    }

    private void showConversationHistoryDialog() {
        persistCurrentSession();
        List<AiConversationHistoryManager.SpeakingSession> sessions =
                AiConversationHistoryManager.getSpeakingSessions(this, getScopeKey());

        String dialogTitle = lessonTopic.isEmpty()
                ? "🕘 Lịch sử trò chuyện"
                : "🕘 Lịch sử: " + lessonTopic;

        if (sessions.isEmpty()) {
            new AlertDialog.Builder(this)
                    .setTitle(dialogTitle)
                    .setMessage("Chưa có cuộc trò chuyện nào được lưu cho phần này.")
                    .setPositiveButton("+ Cuộc trò chuyện mới", (d, w) -> startNewConversation(true))
                    .setNegativeButton("Đóng", null)
                    .show();
            return;
        }

        String[] labels = new String[sessions.size()];
        for (int i = 0; i < sessions.size(); i++) {
            AiConversationHistoryManager.SpeakingSession s = sessions.get(i);
            String currentMark = s.sessionId.equals(currentSessionId) ? "🟢 " : "💬 ";
            String vocabInfo = s.totalVocabCount > 0
                    ? (" • " + s.usedVocabCount + "/" + s.totalVocabCount + " từ")
                    : "";
            labels[i] = currentMark + s.updatedAt + " (" + s.messages.size() + " tin" + vocabInfo + ")\n" + s.title;
        }

        new AlertDialog.Builder(this)
                .setTitle(dialogTitle)
                .setItems(labels, (dialog, which) -> {
                    AiConversationHistoryManager.SpeakingSession picked = sessions.get(which);
                    applyLoadedSession(picked);
                    Toast.makeText(this, "Đã mở lại cuộc trò chuyện (" + picked.updatedAt + ")", Toast.LENGTH_SHORT).show();
                })
                .setPositiveButton("+ Cuộc trò chuyện mới", (d, w) -> startNewConversation(true))
                .setNeutralButton("Xóa lịch sử", (d, w) -> {
                    new AlertDialog.Builder(this)
                            .setTitle("Xóa toàn bộ lịch sử?")
                            .setMessage("Xóa tất cả cuộc trò chuyện đã lưu của bài này?")
                            .setPositiveButton("Xóa", (d2, w2) -> {
                                AiConversationHistoryManager.clearSpeakingSessions(this, getScopeKey());
                                Toast.makeText(this, "Đã xóa lịch sử trò chuyện", Toast.LENGTH_SHORT).show();
                                startNewConversation(true);
                            })
                            .setNegativeButton("Hủy", null)
                            .show();
                })
                .setNegativeButton("Đóng", null)
                .show();
    }

    private AiChatMessage parseAiSpeakingResponse(String raw, boolean isInitialGreeting) {
        JSONObject obj = GeminiApiClient.extractJsonObject(raw);
        if (obj != null) {
            String reply = obj.optString("reply", "").trim();
            String translation = obj.optString("translation", "").trim();
            String feedback = isInitialGreeting ? "" : obj.optString("feedback", "").trim();
            String better = isInitialGreeting ? "" : obj.optString("better_sentence", "").trim();
            List<String> suggestions = new ArrayList<>();
            JSONArray sugArr = obj.optJSONArray("suggestions");
            if (sugArr != null) {
                for (int i = 0; i < sugArr.length(); i++) {
                    String s = sugArr.optString(i, "").trim();
                    if (!s.isEmpty()) suggestions.add(s);
                }
            }
            if (!reply.isEmpty()) {
                return new AiChatMessage(false, reply, translation, feedback, better, suggestions);
            }
        }
        return new AiChatMessage(false, raw, "", "", "", new ArrayList<>());
    }

    private void evaluateSession() {
        if (!GeminiConfig.hasApiKey(this)) {
            openSettings();
            return;
        }
        StringBuilder transcript = new StringBuilder();
        int userTurns = 0;
        for (AiChatMessage m : messages) {
            if (m.isUser) {
                userTurns++;
                transcript.append("Learner: ").append(m.text).append("\n");
            } else {
                transcript.append("Tutor: ").append(m.text).append("\n");
            }
        }
        if (userTurns == 0) {
            Toast.makeText(this, "Hãy nói ít nhất 1 câu trước khi chấm điểm phiên nói nhé!", Toast.LENGTH_SHORT).show();
            return;
        }

        showStatus("✨ Gemini đang tổng kết & chấm điểm buổi nói...", true);
        String langName = "ja".equals(currentLang) ? "Japanese" : "English";
        String evalPrompt = "Here is a " + langName + " speaking practice transcript:\n\n"
                + transcript
                + "\nEvaluate the learner's speaking performance in Vietnamese. Return JSON:\n"
                + "{\n"
                + "  \"overall_score\": 8,\n"
                + "  \"fluency_score\": 8,\n"
                + "  \"grammar_score\": 7,\n"
                + "  \"vocab_score\": 8,\n"
                + "  \"strengths\": \"Điểm mạnh (tiếng Việt)\",\n"
                + "  \"improvements\": \"Điểm cần cải thiện & mẹo luyện tập (tiếng Việt)\"\n"
                + "}";

        GeminiApiClient.generateContent(this, "You are an expert language speaking examiner. Reply in Vietnamese inside JSON.", evalPrompt, true, new GeminiApiClient.Callback() {
            @Override
            public void onSuccess(String responseText) {
                hideStatus();
                JSONObject obj = GeminiApiClient.extractJsonObject(responseText);
                String summary;
                if (obj != null) {
                    int overall = obj.optInt("overall_score", 0);
                    int fluency = obj.optInt("fluency_score", 0);
                    int grammar = obj.optInt("grammar_score", 0);
                    int vocab = obj.optInt("vocab_score", 0);
                    String strengths = obj.optString("strengths", "");
                    String improvements = obj.optString("improvements", "");
                    summary = "🏆 Điểm tổng: " + overall + "/10\n"
                            + "• Độ trôi chảy: " + fluency + "/10\n"
                            + "• Ngữ pháp: " + grammar + "/10\n"
                            + "• Từ vựng: " + vocab + "/10\n\n"
                            + "✅ Điểm mạnh:\n" + strengths + "\n\n"
                            + "🎯 Cần cải thiện:\n" + improvements;
                } else {
                    summary = responseText;
                }

                new AlertDialog.Builder(AiSpeakingActivity.this)
                        .setTitle("📊 Đánh giá phiên luyện nói")
                        .setMessage(summary)
                        .setPositiveButton("Tiếp tục luyện", null)
                        .setNeutralButton("Cuộc trò chuyện mới", (d, w) -> startNewConversation(true))
                        .show();
            }

            @Override
            public void onError(String errorMessage) {
                hideStatus();
                Toast.makeText(AiSpeakingActivity.this, errorMessage, Toast.LENGTH_LONG).show();
            }
        });
    }

    @Override
    protected void onPause() {
        persistCurrentSession();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        stopTts();
        if (tts != null) {
            tts.shutdown();
            tts = null;
        }
        if (speechRecognizer != null) {
            try {
                speechRecognizer.destroy();
            } catch (Exception ignored) {
            }
            speechRecognizer = null;
        }
        super.onDestroy();
    }
}
