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
import com.hieunn.learnenglish.ai.GeminiApiClient;
import com.hieunn.learnenglish.ai.GeminiConfig;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class AiSpeakingActivity extends AppCompatActivity {

    public static final String EXTRA_LANGUAGE = "extra_language"; // "en" or "ja"
    public static final String EXTRA_LESSON_TOPIC = "extra_lesson_topic";
    public static final String EXTRA_LESSON_VOCAB = "extra_lesson_vocab";

    private static final String[] LEVELS_EN = {"Cơ bản (A1-A2)", "Trung cấp (B1-B2)", "Nâng cao (C1)"};
    private static final String[] LEVELS_JA = {"Cơ bản (N5)", "Trung cấp (N4-N3)", "Nâng cao (N2)"};

    private String currentLang = "en";
    private int currentLevelIndex = 0;
    private String currentTopic = "Giao tiếp tự do";
    private String lessonTopic = "";
    private String lessonVocab = "";

    private final List<String> topics = new ArrayList<>();
    private final List<AiChatMessage> messages = new ArrayList<>();
    private final List<GeminiApiClient.ChatTurn> apiHistory = new ArrayList<>();

    private AiChatAdapter adapter;
    private RecyclerView rvChat;
    private EditText etMessage;
    private ImageButton btnMic;
    private ImageButton btnSend;
    private TextView btnLangEn;
    private TextView btnLangJa;
    private TextView btnAutoSpeak;
    private Spinner spLevel;
    private LinearLayout layoutTopics;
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

        registerLaunchers();
        initViews();
        initTts();
        initSpeechRecognizer();
        setupTopics();
        setupLevelSpinner();
        updateLanguageUI();
        updateAutoSpeakUI();
        updateApiKeyBanner();

        if (GeminiConfig.hasApiKey(this)) {
            startNewConversation();
        } else {
            addWelcomeNoKeyMessage();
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

        ImageButton btnReset = findViewById(R.id.btnReset);
        btnReset.setOnClickListener(v -> startNewConversation());

        TextView btnEvaluate = findViewById(R.id.btnEvaluate);
        btnEvaluate.setOnClickListener(v -> evaluateSession());

        btnLangEn = findViewById(R.id.btnLangEn);
        btnLangJa = findViewById(R.id.btnLangJa);
        btnAutoSpeak = findViewById(R.id.btnAutoSpeak);
        spLevel = findViewById(R.id.spLevel);
        layoutTopics = findViewById(R.id.layoutTopics);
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
            if (!hadKeyBefore && GeminiConfig.hasApiKey(this)) {
                startNewConversation();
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
        btnAutoSpeak.setTextColor(enabled ? 0xFF2563EB : 0xFF6B7280);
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
            chip.setTextColor(selected ? 0xFFFFFFFF : 0xFF4B5563);
            int pH = (int) (12 * density);
            int pV = (int) (6 * density);
            chip.setPadding(pH, pV, pH, pV);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = (int) (8 * density);
            chip.setLayoutParams(lp);
            chip.setOnClickListener(v -> {
                if (!topic.equals(currentTopic)) {
                    currentTopic = topic;
                    renderTopicChips();
                    if (GeminiConfig.hasApiKey(this)) {
                        startNewConversation();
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
                    currentLevelIndex = position;
                    if (GeminiConfig.hasApiKey(AiSpeakingActivity.this)) {
                        startNewConversation();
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
            startNewConversation();
        }
    }

    private void updateLanguageUI() {
        boolean isEn = "en".equals(currentLang);
        btnLangEn.setBackgroundResource(isEn ? R.drawable.bg_chip_selected : R.drawable.bg_chip_unselected);
        btnLangEn.setTextColor(isEn ? 0xFFFFFFFF : 0xFF4B5563);
        btnLangJa.setBackgroundResource(!isEn ? R.drawable.bg_chip_selected : R.drawable.bg_chip_unselected);
        btnLangJa.setTextColor(!isEn ? 0xFFFFFFFF : 0xFF4B5563);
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
        if (!isTtsReady || tts == null || text == null || text.trim().isEmpty()) return;
        applyTtsLanguage();
        tts.setSpeechRate(rate);
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "gemini_speaking_" + System.currentTimeMillis());
    }

    private void stopTts() {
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
        if (!lessonVocab.isEmpty() && currentTopic.startsWith("📚")) {
            sb.append("Try to naturally weave in or encourage using these lesson words: ")
                    .append(lessonVocab).append(".\n");
        }
        sb.append("Rules:\n");
        sb.append("1. Keep your conversational reply short (1-3 natural sentences) and end with an engaging follow-up question so the learner keeps speaking.\n");
        sb.append("2. For Japanese, use natural Japanese matching the level (polite desu/masu for N5-N4), and put plain natural Japanese in 'reply' without romaji clutter.\n");
        sb.append("3. Evaluate the user's latest utterance gently in Vietnamese in 'feedback' (grammar, word choice, naturalness). Leave 'feedback' and 'better_sentence' empty on the very first greeting.\n");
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

    private void startNewConversation() {
        stopTts();
        messages.clear();
        apiHistory.clear();
        adapter.notifyDataSetChanged();

        if (!GeminiConfig.hasApiKey(this)) {
            addWelcomeNoKeyMessage();
            return;
        }

        String kickOffPrompt = "Start the roleplay/conversation now with a warm greeting and an opening question about the topic: " + currentTopic + ".";
        apiHistory.add(new GeminiApiClient.ChatTurn("user", kickOffPrompt));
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

        stopTts();
        messages.add(new AiChatMessage(true, userText));
        adapter.notifyItemInserted(messages.size() - 1);
        rvChat.scrollToPosition(messages.size() - 1);

        apiHistory.add(new GeminiApiClient.ChatTurn("user", userText));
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
                        .setNeutralButton("Chủ đề mới", (d, w) -> startNewConversation())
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
