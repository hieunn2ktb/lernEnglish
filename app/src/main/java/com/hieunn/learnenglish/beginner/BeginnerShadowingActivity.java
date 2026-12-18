package com.hieunn.learnenglish.beginner;


import com.hieunn.learnenglish.ThemeManager;
import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.media.MediaPlayer;
import android.media.MediaRecorder;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.cardview.widget.CardView;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.hieunn.learnenglish.R;
import com.hieunn.learnenglish.ai.GeminiApiClient;
import com.hieunn.learnenglish.ai.GeminiConfig;
import com.hieunn.learnenglish.ai.NaturalVoicePlayer;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Stage 2 (After 2 months): Ultra-short sentence Shadowing trainer (3-6 words).
 * Listen slow/normal with human voice -> Record your own voice & replay to compare ->
 * Live mic scoring showing word-match accuracy!
 */
public class BeginnerShadowingActivity extends AppCompatActivity {

    private static final int REQ_RECORD_AUDIO = 8802;

    private List<BeginnerDataRepository.ShadowingSet> sets = new ArrayList<>();
    private int selectedSetIdx = 0;
    private int sentenceIdx = 0;

    private TextView tvShadowProgress;
    private LinearLayout layoutShadowTabs;
    private LinearLayout layoutShadowBody;

    private MediaRecorder mediaRecorder;
    private MediaPlayer selfPlayer;
    private SpeechRecognizer speechRecognizer;
    private boolean isRecording = false;
    private File lastRecFile;
    private String lastHeardShadowing = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_beginner_shadowing);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        tvShadowProgress = findViewById(R.id.tvShadowProgress);
        layoutShadowTabs = findViewById(R.id.layoutShadowTabs);
        layoutShadowBody = findViewById(R.id.layoutShadowBody);

        sets = BeginnerDataRepository.getPatternsAndStages(this).shadowingSets;
        renderTabs();
        renderCurrentSentence();
    }

    private void renderTabs() {
        layoutShadowTabs.removeAllViews();
        int doneTotal = BeginnerProgressManager.getShadowingDoneCount(this);
        tvShadowProgress.setText(doneTotal + " / 36");

        for (int i = 0; i < sets.size(); i++) {
            final int idx = i;
            BeginnerDataRepository.ShadowingSet s = sets.get(i);
            TextView chip = new TextView(this);
            chip.setText(s.icon + " " + s.title);
            chip.setTextSize(12);
            chip.setTypeface(null, Typeface.BOLD);
            chip.setPadding(dp(12), dp(7), dp(12), dp(7));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = dp(6);
            chip.setLayoutParams(lp);
            if (i == selectedSetIdx) {
                chip.setBackgroundResource(R.drawable.bg_tab_active_blue);
                chip.setTextColor(0xFFFFFFFF);
            } else {
                chip.setBackgroundResource(R.drawable.bg_card_rounded);
                chip.setTextColor(ThemeManager.fg(chip.getContext(), 0xFF4B5563));
            }
            chip.setOnClickListener(v -> {
                stopAllAudio();
                selectedSetIdx = idx;
                sentenceIdx = 0;
                lastRecFile = null;
                renderTabs();
                renderCurrentSentence();
            });
            layoutShadowTabs.addView(chip);
        }
    }

    private void renderCurrentSentence() {
        layoutShadowBody.removeAllViews();
        if (sets.isEmpty()) return;
        BeginnerDataRepository.ShadowingSet set = sets.get(selectedSetIdx);
        if (set.sentences.isEmpty()) return;
        if (sentenceIdx < 0 || sentenceIdx >= set.sentences.size()) sentenceIdx = 0;

        BeginnerDataRepository.ShadowingSentence cur = set.sentences.get(sentenceIdx);
        boolean done = BeginnerProgressManager.isShadowingDone(this, cur.en);

        // Guide note
        TextView tvGuide = new TextView(this);
        tvGuide.setText("🎧 Cách luyện Shadowing: Nghe chậm 2 lần → Nghe chuẩn 2 lần → Đọc nhại theo đúng nhịp chữ IN HOA → Ghi âm nghe lại so sánh!");
        tvGuide.setTextColor(0xFF5B21B6);
        tvGuide.setTextSize(12);
        tvGuide.setBackgroundColor(ThemeManager.bg(tvGuide.getContext(), 0xFFF5F3FF));
        tvGuide.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams lpG = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpG.bottomMargin = dp(12);
        tvGuide.setLayoutParams(lpG);
        layoutShadowBody.addView(tvGuide);

        // Main Sentence Card
        CardView card = new CardView(this);
        LinearLayout.LayoutParams lpC = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpC.bottomMargin = dp(12);
        card.setLayoutParams(lpC);
        card.setRadius(dp(16));
        card.setCardElevation(dp(3));
        card.setCardBackgroundColor(ThemeManager.bg(card.getContext(), done ? 0xFFF0FDF4 : 0xFFFFFFFF));

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(18), dp(22), dp(18), dp(20));

        TextView tvCount = new TextView(this);
        tvCount.setText("Câu " + (sentenceIdx + 1) + " / " + set.sentences.size() + (done ? "  •  ✓ Đã đạt" : ""));
        tvCount.setTextSize(12);
        tvCount.setTypeface(null, Typeface.BOLD);
        tvCount.setTextColor(ThemeManager.fg(tvCount.getContext(), done ? 0xFF059669 : 0xFF6B7280));
        box.addView(tvCount);

        TextView tvEn = new TextView(this);
        tvEn.setText("\"" + cur.en + "\"");
        tvEn.setTextSize(24);
        tvEn.setTypeface(null, Typeface.BOLD);
        tvEn.setTextColor(ThemeManager.fg(tvEn.getContext(), 0xFF111827));
        tvEn.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lpEn = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpEn.topMargin = dp(12);
        tvEn.setLayoutParams(lpEn);
        box.addView(tvEn);

        if (!cur.rhythm.isEmpty()) {
            TextView tvRhythm = new TextView(this);
            tvRhythm.setText("Nhịp nhấn: " + cur.rhythm);
            tvRhythm.setTextSize(13);
            tvRhythm.setTypeface(null, Typeface.BOLD);
            tvRhythm.setTextColor(ThemeManager.fg(tvRhythm.getContext(), 0xFF7C3AED));
            tvRhythm.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lpR = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lpR.topMargin = dp(6);
            tvRhythm.setLayoutParams(lpR);
            box.addView(tvRhythm);
        }

        TextView tvVi = new TextView(this);
        tvVi.setText("↳ " + cur.vi);
        tvVi.setTextSize(15);
        tvVi.setTextColor(ThemeManager.fg(tvVi.getContext(), 0xFF4B5563));
        tvVi.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lpV = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpV.topMargin = dp(8);
        tvVi.setLayoutParams(lpV);
        box.addView(tvVi);

        // Listen Slow / Normal row
        LinearLayout listenRow = new LinearLayout(this);
        listenRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lpLr = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpLr.topMargin = dp(16);
        listenRow.setLayoutParams(lpLr);

        Button btnSlow = new Button(this);
        btnSlow.setText("🐢 Nghe chậm");
        btnSlow.setAllCaps(false);
        btnSlow.setTextSize(13);
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp1.rightMargin = dp(6);
        btnSlow.setLayoutParams(lp1);
        btnSlow.setOnClickListener(v -> NaturalVoicePlayer.speak(this, cur.en, "en", 0.72f));

        Button btnNormal = new Button(this);
        btnNormal.setText("🔊 Nghe chuẩn");
        btnNormal.setAllCaps(false);
        btnNormal.setTextSize(13);
        btnNormal.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        btnNormal.setOnClickListener(v -> NaturalVoicePlayer.speak(this, cur.en, "en", 1.0f));

        listenRow.addView(btnSlow);
        listenRow.addView(btnNormal);
        box.addView(listenRow);

        card.addView(box);
        layoutShadowBody.addView(card);

        // Recording & Comparison Card
        CardView recCard = new CardView(this);
        LinearLayout.LayoutParams lpRc = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpRc.bottomMargin = dp(12);
        recCard.setLayoutParams(lpRc);
        recCard.setRadius(dp(16));
        recCard.setCardElevation(dp(2));
        recCard.setCardBackgroundColor(ThemeManager.bg(recCard.getContext(), 0xFFFFFFFF));

        LinearLayout recBox = new LinearLayout(this);
        recBox.setOrientation(LinearLayout.VERTICAL);
        recBox.setPadding(dp(14), dp(14), dp(14), dp(14));

        TextView tvRecTitle = new TextView(this);
        tvRecTitle.setText("🎙️ Bước 2: Nhại lại & kiểm tra giọng của bạn");
        tvRecTitle.setTextSize(14);
        tvRecTitle.setTypeface(null, Typeface.BOLD);
        tvRecTitle.setTextColor(ThemeManager.fg(tvRecTitle.getContext(), 0xFF1F2937));
        recBox.addView(tvRecTitle);

        LinearLayout recBtns = new LinearLayout(this);
        recBtns.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lpRb = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpRb.topMargin = dp(8);
        recBtns.setLayoutParams(lpRb);

        Button btnRec = new Button(this);
        btnRec.setText("🎙️ Ghi âm nhại lại");
        btnRec.setAllCaps(false);
        btnRec.setTextSize(12);
        LinearLayout.LayoutParams lpB1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lpB1.rightMargin = dp(6);
        btnRec.setLayoutParams(lpB1);

        Button btnReplay = new Button(this);
        btnReplay.setText("▶️ Nghe lại giọng tôi");
        btnReplay.setAllCaps(false);
        btnReplay.setTextSize(12);
        btnReplay.setEnabled(lastRecFile != null && lastRecFile.exists());
        btnReplay.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        recBtns.addView(btnRec);
        recBtns.addView(btnReplay);
        recBox.addView(recBtns);

        Button btnScore = new Button(this);
        btnScore.setText("🎯 Bấm nói để chấm độ khớp câu");
        btnScore.setAllCaps(false);
        btnScore.setTextSize(13);
        LinearLayout.LayoutParams lpSc = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpSc.topMargin = dp(8);
        btnScore.setLayoutParams(lpSc);
        recBox.addView(btnScore);

        TextView tvScoreResult = new TextView(this);
        tvScoreResult.setTextSize(13);
        tvScoreResult.setTextColor(ThemeManager.fg(tvScoreResult.getContext(), 0xFF4B5563));
        LinearLayout.LayoutParams lpSr = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpSr.topMargin = dp(8);
        tvScoreResult.setLayoutParams(lpSr);
        tvScoreResult.setText("Mẹo: Sau khi chấm khớp ≥ 70%, câu này sẽ tự động được đánh dấu Hoàn thành ✓");
        recBox.addView(tvScoreResult);

        // AI Coaching & Generate Custom Shadowing Row
        LinearLayout aiRow = new LinearLayout(this);
        aiRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lpAir = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpAir.topMargin = dp(8);
        aiRow.setLayoutParams(lpAir);

        Button btnAiCoach = new Button(this);
        btnAiCoach.setText("✨ AI sửa phát âm");
        btnAiCoach.setAllCaps(false);
        btnAiCoach.setTextSize(12);
        LinearLayout.LayoutParams lpA1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lpA1.rightMargin = dp(6);
        btnAiCoach.setLayoutParams(lpA1);

        Button btnAiMore = new Button(this);
        btnAiMore.setText("✨ AI tạo thêm câu");
        btnAiMore.setAllCaps(false);
        btnAiMore.setTextSize(12);
        btnAiMore.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        aiRow.addView(btnAiCoach);
        aiRow.addView(btnAiMore);
        recBox.addView(aiRow);

        TextView tvAiBox = new TextView(this);
        tvAiBox.setTextSize(12);
        tvAiBox.setTextColor(ThemeManager.fg(tvAiBox.getContext(), 0xFF1E3A8A));
        tvAiBox.setBackgroundColor(ThemeManager.bg(tvAiBox.getContext(), 0xFFEEF2FF));
        tvAiBox.setPadding(dp(10), dp(8), dp(10), dp(8));
        tvAiBox.setVisibility(View.GONE);
        LinearLayout.LayoutParams lpAb = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpAb.topMargin = dp(8);
        tvAiBox.setLayoutParams(lpAb);
        recBox.addView(tvAiBox);

        btnAiCoach.setOnClickListener(v -> {
            if (!GeminiConfig.hasApiKey(this)) {
                GeminiConfig.showSettingsDialog(this, null);
                return;
            }
            btnAiCoach.setEnabled(false);
            tvAiBox.setVisibility(View.VISIBLE);
            tvAiBox.setText("✨ Gia sư AI đang phân tích câu Shadowing...");

            String prompt = "Người mới học tiếng Anh đang luyện Shadowing câu cực ngắn: \"" + cur.en + "\" (Nghĩa: " + cur.vi + ").\n"
                    + (!lastHeardShadowing.isEmpty()
                    ? "Họ vừa đọc vào micro và máy nghe được: \"" + lastHeardShadowing + "\".\n"
                    + "Hãy chỉ rõ từ nào họ phát âm bị thiếu/lệch và hướng dẫn mẹo nhấn nhịp + nối âm cực ngắn gọn để đọc tự nhiên hơn.\n"
                    : "Hãy hướng dẫn cách nhấn trọng âm, nối âm và lên xuống giọng tự nhiên cho câu này.\n")
                    + "Trả lời ngắn gọn dưới 85 từ bằng tiếng Việt, không dùng bảng markdown.";

            GeminiApiClient.generateContent(
                    this,
                    "Bạn là gia sư luyện phát âm & Shadowing thân thiện cho người Việt mới bắt đầu.",
                    prompt,
                    false,
                    new GeminiApiClient.Callback() {
                        @Override
                        public void onSuccess(String responseText) {
                            if (isFinishing()) return;
                            btnAiCoach.setEnabled(true);
                            tvAiBox.setText("✨ Gia sư AI:\n" + responseText.replace("**", ""));
                        }

                        @Override
                        public void onError(String errorMessage) {
                            if (isFinishing()) return;
                            btnAiCoach.setEnabled(true);
                            tvAiBox.setText("⚠️ " + errorMessage);
                        }
                    }
            );
        });

        btnAiMore.setOnClickListener(v -> showGenerateShadowingDialog(set));

        btnRec.setOnClickListener(v -> {
            if (!ensureMicPermission()) return;
            if (!isRecording) {
                if (startRecording()) {
                    btnRec.setText("⏹️ Dừng ghi");
                    btnReplay.setEnabled(false);
                    tvScoreResult.setTextColor(ThemeManager.fg(tvScoreResult.getContext(), 0xFFDC2626));
                    tvScoreResult.setText("● Đang ghi âm... Hãy đọc nhại lại câu trên rồi bấm Dừng.");
                }
            } else {
                stopRecording();
                btnRec.setText("🎙️ Ghi âm lại");
                btnReplay.setEnabled(lastRecFile != null && lastRecFile.exists());
                tvScoreResult.setTextColor(ThemeManager.fg(tvScoreResult.getContext(), 0xFF059669));
                tvScoreResult.setText("✓ Đã ghi xong! Bấm 'Nghe lại giọng tôi' rồi bấm 'Nghe chuẩn' để so sánh nhịp nhấn.");
            }
        });

        btnReplay.setOnClickListener(v -> playSelfRecording());

        btnScore.setOnClickListener(v -> {
            if (!ensureMicPermission()) return;
            stopAllAudio();
            startShadowingScore(cur.en, tvScoreResult, btnScore);
        });

        recCard.addView(recBox);
        layoutShadowBody.addView(recCard);

        // Prev / Next navigation row
        LinearLayout navRow = new LinearLayout(this);
        navRow.setOrientation(LinearLayout.HORIZONTAL);

        Button btnPrev = new Button(this);
        btnPrev.setText("← Câu trước");
        btnPrev.setAllCaps(false);
        btnPrev.setEnabled(sentenceIdx > 0);
        LinearLayout.LayoutParams lpP = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lpP.rightMargin = dp(6);
        btnPrev.setLayoutParams(lpP);
        btnPrev.setOnClickListener(v -> {
            stopAllAudio();
            sentenceIdx--;
            lastRecFile = null;
            lastHeardShadowing = "";
            renderCurrentSentence();
        });

        Button btnNext = new Button(this);
        btnNext.setText(sentenceIdx < set.sentences.size() - 1 ? "Câu tiếp theo →" : "Hoàn thành chủ đề ✓");
        btnNext.setAllCaps(false);
        btnNext.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        btnNext.setOnClickListener(v -> {
            stopAllAudio();
            lastRecFile = null;
            lastHeardShadowing = "";
            if (sentenceIdx < set.sentences.size() - 1) {
                sentenceIdx++;
            } else {
                selectedSetIdx = (selectedSetIdx + 1) % sets.size();
                sentenceIdx = 0;
                renderTabs();
            }
            renderCurrentSentence();
        });

        navRow.addView(btnPrev);
        navRow.addView(btnNext);
        layoutShadowBody.addView(navRow);
    }

    private boolean ensureMicPermission() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.RECORD_AUDIO}, REQ_RECORD_AUDIO);
            Toast.makeText(this, "Vui lòng cấp quyền Micro để luyện Shadowing", Toast.LENGTH_SHORT).show();
            return false;
        }
        return true;
    }

    private boolean startRecording() {
        stopAllAudio();
        try {
            File out = new File(getCacheDir(), "shadowing_rec.m4a");
            if (out.exists()) out.delete();
            mediaRecorder = new MediaRecorder();
            mediaRecorder.setAudioSource(MediaRecorder.AudioSource.MIC);
            mediaRecorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            mediaRecorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            mediaRecorder.setAudioEncodingBitRate(96000);
            mediaRecorder.setAudioSamplingRate(44100);
            mediaRecorder.setOutputFile(out.getAbsolutePath());
            mediaRecorder.prepare();
            mediaRecorder.start();
            lastRecFile = out;
            isRecording = true;
            return true;
        } catch (Exception e) {
            Toast.makeText(this, "Không thể ghi âm: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            stopRecording();
            return false;
        }
    }

    private void stopRecording() {
        isRecording = false;
        if (mediaRecorder != null) {
            try { mediaRecorder.stop(); } catch (Exception ignored) {}
            try { mediaRecorder.release(); } catch (Exception ignored) {}
            mediaRecorder = null;
        }
    }

    private void playSelfRecording() {
        if (lastRecFile == null || !lastRecFile.exists()) return;
        NaturalVoicePlayer.stop();
        if (selfPlayer != null) {
            try { selfPlayer.release(); } catch (Exception ignored) {}
            selfPlayer = null;
        }
        try {
            selfPlayer = new MediaPlayer();
            selfPlayer.setDataSource(lastRecFile.getAbsolutePath());
            selfPlayer.setOnCompletionListener(mp -> {
                try { mp.release(); } catch (Exception ignored) {}
                if (selfPlayer == mp) selfPlayer = null;
            });
            selfPlayer.prepare();
            selfPlayer.start();
        } catch (Exception e) {
            Toast.makeText(this, "Không phát lại được bản ghi âm.", Toast.LENGTH_SHORT).show();
        }
    }

    private void startShadowingScore(String targetSentence, TextView tvResult, Button btnScore) {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            Toast.makeText(this, "Thiết bị không hỗ trợ nhận diện giọng nói.", Toast.LENGTH_SHORT).show();
            return;
        }
        destroyRecognizer();
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this);
        tvResult.setTextColor(ThemeManager.fg(tvResult.getContext(), 0xFF2563EB));
        tvResult.setText("🎙️ Đang nghe... Hãy đọc to: \"" + targetSentence + "\"");
        btnScore.setEnabled(false);

        speechRecognizer.setRecognitionListener(new RecognitionListener() {
            @Override public void onReadyForSpeech(Bundle params) {}
            @Override public void onBeginningOfSpeech() {}
            @Override public void onRmsChanged(float rmsdB) {}
            @Override public void onBufferReceived(byte[] buffer) {}
            @Override public void onEndOfSpeech() {}
            @Override public void onPartialResults(Bundle partialResults) {}
            @Override public void onEvent(int eventType, Bundle params) {}

            @Override
            public void onError(int error) {
                btnScore.setEnabled(true);
                tvResult.setTextColor(ThemeManager.fg(tvResult.getContext(), 0xFFDC2626));
                tvResult.setText("Chưa nghe rõ. Hãy bấm thử lại và đọc rõ từng từ nhé!");
            }

            @Override
            public void onResults(Bundle results) {
                btnScore.setEnabled(true);
                ArrayList<String> matches = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (matches == null || matches.isEmpty()) {
                    tvResult.setTextColor(ThemeManager.fg(tvResult.getContext(), 0xFFDC2626));
                    tvResult.setText("Không nhận diện được câu nói. Hãy thử lại!");
                    return;
                }
                String bestHeard = matches.get(0);
                int bestPercent = 0;
                for (String m : matches) {
                    int pct = computeWordMatchPercent(targetSentence, m);
                    if (pct > bestPercent) {
                        bestPercent = pct;
                        bestHeard = m;
                    }
                }
                lastHeardShadowing = bestHeard;
                if (bestPercent >= 70) {
                    BeginnerProgressManager.markShadowingDone(BeginnerShadowingActivity.this, targetSentence);
                    renderTabs();
                    tvResult.setTextColor(ThemeManager.fg(tvResult.getContext(), 0xFF059669));
                    tvResult.setText("🎉 Tuyệt vời (" + bestPercent + "% khớp)! Máy nghe: \"" + bestHeard + "\" — Đã đánh dấu Hoàn thành ✓");
                } else {
                    tvResult.setTextColor(ThemeManager.fg(tvResult.getContext(), 0xFFD97706));
                    tvResult.setText("💡 Khớp " + bestPercent + "%. Máy nghe: \"" + bestHeard + "\". Hãy bấm Nghe chậm rồi thử lại nhé!");
                }
            }
        });

        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US");
        intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5);
        speechRecognizer.startListening(intent);
    }

    private void showGenerateShadowingDialog(BeginnerDataRepository.ShadowingSet currentSet) {
        if (!GeminiConfig.hasApiKey(this)) {
            GeminiConfig.showSettingsDialog(this, null);
            return;
        }
        EditText etTopic = new EditText(this);
        etTopic.setHint("VD: gọi trà sữa, nói chuyện với bạn mới, đi siêu thị...");
        etTopic.setText(currentSet.title);
        int p = dp(16);
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(p, dp(8), p, dp(4));
        wrap.addView(etTopic);

        new AlertDialog.Builder(this)
                .setTitle("✨ AI tạo 3 câu Shadowing cực ngắn")
                .setMessage("Nhập chủ đề bạn muốn luyện nhại theo (3–6 từ mỗi câu):")
                .setView(wrap)
                .setPositiveButton("Tạo ngay", (d, w) -> {
                    String topic = etTopic.getText().toString().trim();
                    if (topic.isEmpty()) topic = currentSet.title;
                    generateAiShadowingSentences(currentSet, topic);
                })
                .setNegativeButton("Hủy", null)
                .show();
    }

    private void generateAiShadowingSentences(BeginnerDataRepository.ShadowingSet currentSet, String topic) {
        Toast.makeText(this, "✨ AI đang tạo 3 câu Shadowing mới...", Toast.LENGTH_SHORT).show();
        String prompt = "Hãy tạo ĐÚNG 3 câu tiếng Anh giao tiếp CỰC NGẮN (chỉ 3 đến 6 từ mỗi câu, siêu dễ cho người mới học sau 2 tháng) về chủ đề: \"" + topic + "\".\n"
                + "Trả về JSON hợp lệ theo cấu trúc:\n"
                + "{\"sentences\": [{\"en\": \"Short English sentence.\", \"vi\": \"Nghĩa tiếng Việt\", \"rhythm\": \"Short ENG-lish SEN-tence.\"}]}";

        GeminiApiClient.generateContent(
                this,
                "You create ultra-short 3-6 word beginner English shadowing sentences for Vietnamese learners. Respond strictly in valid JSON.",
                prompt,
                true,
                new GeminiApiClient.Callback() {
                    @Override
                    public void onSuccess(String responseText) {
                        if (isFinishing()) return;
                        JSONObject obj = GeminiApiClient.extractJsonObject(responseText);
                        JSONArray arr = obj != null ? obj.optJSONArray("sentences") : null;
                        if (arr == null || arr.length() == 0) {
                            Toast.makeText(BeginnerShadowingActivity.this, "AI không tạo được câu hợp lệ, vui lòng thử lại.", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        int firstNewIdx = currentSet.sentences.size();
                        int added = 0;
                        for (int i = 0; i < arr.length(); i++) {
                            JSONObject s = arr.optJSONObject(i);
                            if (s == null) continue;
                            String en = s.optString("en", "").trim();
                            String vi = s.optString("vi", "").trim();
                            String rhythm = s.optString("rhythm", "").trim();
                            if (!en.isEmpty()) {
                                currentSet.sentences.add(new BeginnerDataRepository.ShadowingSentence(en, vi, rhythm));
                                added++;
                            }
                        }
                        if (added > 0) {
                            sentenceIdx = firstNewIdx;
                            lastRecFile = null;
                            lastHeardShadowing = "";
                            renderCurrentSentence();
                            Toast.makeText(BeginnerShadowingActivity.this, "✨ Đã thêm " + added + " câu Shadowing mới!", Toast.LENGTH_SHORT).show();
                        }
                    }

                    @Override
                    public void onError(String errorMessage) {
                        if (isFinishing()) return;
                        Toast.makeText(BeginnerShadowingActivity.this, errorMessage, Toast.LENGTH_LONG).show();
                    }
                }
        );
    }

    private int computeWordMatchPercent(String expected, String heard) {
        String[] expWords = expected.toLowerCase(Locale.US).replaceAll("[^a-z0-9'\\s]", "").trim().split("\\s+");
        String[] heardWords = heard.toLowerCase(Locale.US).replaceAll("[^a-z0-9'\\s]", "").trim().split("\\s+");
        if (expWords.length == 0) return 0;
        Set<String> heardSet = new HashSet<>();
        for (String w : heardWords) {
            if (!w.isEmpty()) heardSet.add(w);
        }
        int matched = 0;
        for (String w : expWords) {
            if (!w.isEmpty() && heardSet.contains(w)) matched++;
        }
        return Math.round((matched * 100f) / expWords.length);
    }

    private void destroyRecognizer() {
        if (speechRecognizer != null) {
            try { speechRecognizer.destroy(); } catch (Exception ignored) {}
            speechRecognizer = null;
        }
    }

    private void stopAllAudio() {
        stopRecording();
        destroyRecognizer();
        NaturalVoicePlayer.stop();
        if (selfPlayer != null) {
            try { selfPlayer.release(); } catch (Exception ignored) {}
            selfPlayer = null;
        }
    }

    @Override
    protected void onDestroy() {
        stopAllAudio();
        super.onDestroy();
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}
