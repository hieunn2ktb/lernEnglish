package com.hieunn.learnenglish.beginner;


import com.hieunn.learnenglish.ThemeManager;
import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.media.MediaPlayer;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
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

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Interactive 44 IPA Sounds Trainer with Vietnamese mouth-shape guides,
 * mirror-practice tips, human AI voice examples, self-recording & playback comparison,
 * and live SpeechRecognizer pronunciation checking.
 */
public class BeginnerIpaActivity extends AppCompatActivity {

    private static final int REQ_RECORD_AUDIO = 8801;

    private List<BeginnerDataRepository.IpaSound> allSounds = new ArrayList<>();
    private String currentFilter = "all";

    private TextView tvIpaProgress;
    private TextView tabAll, tabMono, tabDiph, tabCons;
    private LinearLayout layoutIpaGrid;

    private MediaRecorder mediaRecorder;
    private MediaPlayer selfPlayer;
    private SpeechRecognizer speechRecognizer;
    private boolean isRecording = false;
    private File lastRecordingFile;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_beginner_ipa);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        tvIpaProgress = findViewById(R.id.tvIpaProgress);
        tabAll = findViewById(R.id.tabIpaAll);
        tabMono = findViewById(R.id.tabIpaMono);
        tabDiph = findViewById(R.id.tabIpaDiph);
        tabCons = findViewById(R.id.tabIpaCons);
        layoutIpaGrid = findViewById(R.id.layoutIpaGrid);

        allSounds = BeginnerDataRepository.getIpaSounds(this);

        tabAll.setOnClickListener(v -> setFilter("all"));
        tabMono.setOnClickListener(v -> setFilter("monophthong"));
        tabDiph.setOnClickListener(v -> setFilter("diphthong"));
        tabCons.setOnClickListener(v -> setFilter("consonant"));

        renderGrid();
    }

    private void setFilter(String filter) {
        currentFilter = filter;
        applyTabStyle(tabAll, "all".equals(filter));
        applyTabStyle(tabMono, "monophthong".equals(filter));
        applyTabStyle(tabDiph, "diphthong".equals(filter));
        applyTabStyle(tabCons, "consonant".equals(filter));
        renderGrid();
    }

    private void applyTabStyle(TextView tv, boolean active) {
        if (active) {
            tv.setBackgroundResource(R.drawable.bg_tab_active_blue);
            tv.setTextColor(0xFFFFFFFF);
        } else {
            tv.setBackgroundResource(R.drawable.bg_card_rounded);
            tv.setTextColor(ThemeManager.fg(tv.getContext(), 0xFF4B5563));
        }
    }

    private void renderGrid() {
        layoutIpaGrid.removeAllViews();
        int mastered = BeginnerProgressManager.getIpaMasteredCount(this);
        tvIpaProgress.setText(mastered + " / " + allSounds.size());

        // Mirror-practice tip card
        TextView tvTip = new TextView(this);
        tvTip.setText("🪞 Mẹo luyện IPA: Bấm vào từng âm để xem khẩu hình miệng, nghe mẫu rồi soi gương đọc & ghi âm lại giọng mình để so sánh!");
        tvTip.setTextColor(0xFF1E40AF);
        tvTip.setTextSize(12);
        tvTip.setBackgroundColor(ThemeManager.bg(tvTip.getContext(), 0xFFEFF6FF));
        tvTip.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams lpTip = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpTip.bottomMargin = dp(10);
        tvTip.setLayoutParams(lpTip);
        layoutIpaGrid.addView(tvTip);

        List<BeginnerDataRepository.IpaSound> filtered = new ArrayList<>();
        for (BeginnerDataRepository.IpaSound s : allSounds) {
            if ("all".equals(currentFilter) || currentFilter.equals(s.group)) {
                filtered.add(s);
            }
        }

        // 4-column grid rows
        int cols = 4;
        for (int i = 0; i < filtered.size(); i += cols) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams lpRow = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lpRow.bottomMargin = dp(8);
            row.setLayoutParams(lpRow);

            for (int c = 0; c < cols; c++) {
                int idx = i + c;
                if (idx < filtered.size()) {
                    row.addView(buildSoundTile(filtered.get(idx)));
                } else {
                    View spacer = new View(this);
                    spacer.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
                    row.addView(spacer);
                }
            }
            layoutIpaGrid.addView(row);
        }
    }

    private View buildSoundTile(BeginnerDataRepository.IpaSound sound) {
        boolean mastered = BeginnerProgressManager.isIpaMastered(this, sound.symbol);

        CardView card = new CardView(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.leftMargin = dp(3);
        lp.rightMargin = dp(3);
        card.setLayoutParams(lp);
        card.setRadius(dp(12));
        card.setCardElevation(dp(2));
        card.setCardBackgroundColor(ThemeManager.bg(card.getContext(), mastered ? 0xFFECFDF5 : 0xFFFFFFFF));

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(4), dp(10), dp(4), dp(10));

        int accent = "monophthong".equals(sound.group) ? 0xFF2563EB
                : ("diphthong".equals(sound.group) ? 0xFF7C3AED : 0xFFD97706);

        TextView tvSym = new TextView(this);
        tvSym.setText(sound.symbol);
        tvSym.setTextSize(18);
        tvSym.setTypeface(null, Typeface.BOLD);
        tvSym.setTextColor(ThemeManager.fg(tvSym.getContext(), mastered ? 0xFF059669 : accent));
        box.addView(tvSym);

        String sampleWord = sound.examples.isEmpty() ? "" : sound.examples.get(0).word;
        TextView tvEx = new TextView(this);
        tvEx.setText(sampleWord + (mastered ? " ✓" : ""));
        tvEx.setTextSize(11);
        tvEx.setTextColor(ThemeManager.fg(tvEx.getContext(), mastered ? 0xFF065F46 : 0xFF4B5563));
        tvEx.setSingleLine(true);
        box.addView(tvEx);

        card.addView(box);
        card.setOnClickListener(v -> showIpaPracticeDialog(sound));
        return card;
    }

    private void showIpaPracticeDialog(BeginnerDataRepository.IpaSound sound) {
        stopRecordingAndPlayback();
        lastRecordingFile = null;

        int pad = dp(18);
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, dp(10), pad, dp(10));
        scroll.addView(root);

        // Header symbol box
        LinearLayout topBox = new LinearLayout(this);
        topBox.setOrientation(LinearLayout.VERTICAL);
        topBox.setGravity(Gravity.CENTER);
        topBox.setBackgroundColor(ThemeManager.bg(topBox.getContext(), 0xFFEFF6FF));
        topBox.setPadding(dp(14), dp(14), dp(14), dp(14));

        TextView tvBigSym = new TextView(this);
        tvBigSym.setText(sound.symbol);
        tvBigSym.setTextSize(36);
        tvBigSym.setTypeface(null, Typeface.BOLD);
        tvBigSym.setTextColor(ThemeManager.fg(tvBigSym.getContext(), 0xFF1D4ED8));
        topBox.addView(tvBigSym);

        TextView tvName = new TextView(this);
        tvName.setText(sound.nameVi + "  •  " + sound.groupLabel);
        tvName.setTextSize(13);
        tvName.setTypeface(null, Typeface.BOLD);
        tvName.setTextColor(ThemeManager.fg(tvName.getContext(), 0xFF1E3A8A));
        topBox.addView(tvName);

        String anchorWord = sound.examples.isEmpty() ? "" : sound.examples.get(0).word;

        // Dedicated buttons right inside the symbol box to hear the ISOLATED IPA phoneme itself!
        LinearLayout phonemeBtnRow = new LinearLayout(this);
        phonemeBtnRow.setOrientation(LinearLayout.HORIZONTAL);
        phonemeBtnRow.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lpPbr = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpPbr.topMargin = dp(10);
        phonemeBtnRow.setLayoutParams(lpPbr);

        TextView btnHearSound = new TextView(this);
        btnHearSound.setText("🔊 Nghe âm " + sound.symbol);
        btnHearSound.setTextColor(0xFFFFFFFF);
        btnHearSound.setTextSize(12);
        btnHearSound.setTypeface(null, Typeface.BOLD);
        btnHearSound.setBackgroundResource(R.drawable.bg_tab_active_blue);
        btnHearSound.setGravity(Gravity.CENTER);
        btnHearSound.setPadding(dp(12), dp(8), dp(12), dp(8));
        LinearLayout.LayoutParams lpHs = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.15f);
        lpHs.rightMargin = dp(6);
        btnHearSound.setLayoutParams(lpHs);
        TextView tvAudioStatus = new TextView(this);
        tvAudioStatus.setTextSize(11);
        tvAudioStatus.setTextColor(ThemeManager.fg(tvAudioStatus.getContext(), 0xFF1D4ED8));
        tvAudioStatus.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lpAs = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpAs.topMargin = dp(6);
        tvAudioStatus.setLayoutParams(lpAs);

        NaturalVoicePlayer.StatusCallback statusCb = (statusText, finished) -> {
            if (!isFinishing()) {
                tvAudioStatus.setText(statusText);
            }
        };

        btnHearSound.setOnClickListener(v ->
                NaturalVoicePlayer.speakIpaPhoneme(this, sound.symbol, anchorWord, false, statusCb));

        TextView btnHearSoundSlow = new TextView(this);
        btnHearSoundSlow.setText("🐢 Nghe chậm");
        btnHearSoundSlow.setTextColor(ThemeManager.fg(btnHearSoundSlow.getContext(), 0xFF1D4ED8));
        btnHearSoundSlow.setTextSize(12);
        btnHearSoundSlow.setTypeface(null, Typeface.BOLD);
        btnHearSoundSlow.setBackgroundResource(R.drawable.bg_card_rounded);
        btnHearSoundSlow.setGravity(Gravity.CENTER);
        btnHearSoundSlow.setPadding(dp(10), dp(8), dp(10), dp(8));
        btnHearSoundSlow.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.85f));
        btnHearSoundSlow.setOnClickListener(v ->
                NaturalVoicePlayer.speakIpaPhoneme(this, sound.symbol, anchorWord, true, statusCb));

        phonemeBtnRow.addView(btnHearSound);
        phonemeBtnRow.addView(btnHearSoundSlow);
        topBox.addView(phonemeBtnRow);
        topBox.addView(tvAudioStatus);

        // Minimal-pair contrast button (e.g. sit /ɪ/ ↔ seat /iː/) + BBC mouth video button
        String[] pair = getMinimalPair(sound.symbol);
        if (pair != null) {
            TextView btnContrast = new TextView(this);
            btnContrast.setText("⚖️ Nghe phân biệt: " + pair[0] + " ↔ " + pair[1] + "  🔊");
            btnContrast.setTextColor(ThemeManager.fg(btnContrast.getContext(), 0xFF065F46));
            btnContrast.setTextSize(12);
            btnContrast.setTypeface(null, Typeface.BOLD);
            btnContrast.setBackgroundColor(ThemeManager.bg(btnContrast.getContext(), 0xFFD1FAE5));
            btnContrast.setGravity(Gravity.CENTER);
            btnContrast.setPadding(dp(10), dp(7), dp(10), dp(7));
            LinearLayout.LayoutParams lpCon = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lpCon.topMargin = dp(8);
            btnContrast.setLayoutParams(lpCon);
            btnContrast.setOnClickListener(v ->
                    NaturalVoicePlayer.speak(this, pair[0] + ", " + pair[1], "en", 0.85f));
            topBox.addView(btnContrast);
        }

        TextView btnVideoMouth = new TextView(this);
        btnVideoMouth.setText("🎥 Xem video khẩu hình miệng âm " + sound.symbol + " (BBC / YouTube) ↗");
        btnVideoMouth.setTextColor(ThemeManager.fg(btnVideoMouth.getContext(), 0xFF7C3AED));
        btnVideoMouth.setTextSize(11);
        btnVideoMouth.setTypeface(null, Typeface.BOLD);
        btnVideoMouth.setGravity(Gravity.CENTER);
        btnVideoMouth.setPadding(dp(8), dp(7), dp(8), dp(2));
        btnVideoMouth.setOnClickListener(v -> {
            String query = Uri.encode("BBC Learning English pronunciation " + sound.symbol + " " + anchorWord);
            try {
                startActivity(new Intent(Intent.ACTION_VIEW,
                        Uri.parse("https://www.youtube.com/results?search_query=" + query)));
            } catch (Exception e) {
                Toast.makeText(this, "Không thể mở YouTube.", Toast.LENGTH_SHORT).show();
            }
        });
        topBox.addView(btnVideoMouth);

        topBox.setOnClickListener(v ->
                NaturalVoicePlayer.speakIpaPhoneme(this, sound.symbol, anchorWord, false, statusCb));
        root.addView(topBox);

        // Mouth shape & guide
        TextView tvLip = new TextView(this);
        tvLip.setText(sound.lipShape);
        tvLip.setTextSize(13);
        tvLip.setTypeface(null, Typeface.BOLD);
        tvLip.setTextColor(ThemeManager.fg(tvLip.getContext(), 0xFF111827));
        LinearLayout.LayoutParams lpLip = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpLip.topMargin = dp(12);
        tvLip.setLayoutParams(lpLip);
        root.addView(tvLip);

        TextView tvGuide = new TextView(this);
        tvGuide.setText("📖 Cách đặt lưỡi & khẩu hình:\n" + sound.mouthGuide);
        tvGuide.setTextSize(13);
        tvGuide.setTextColor(ThemeManager.fg(tvGuide.getContext(), 0xFF374151));
        LinearLayout.LayoutParams lpG = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpG.topMargin = dp(6);
        tvGuide.setLayoutParams(lpG);
        root.addView(tvGuide);

        TextView tvMistake = new TextView(this);
        tvMistake.setText("⚠️ Lỗi người Việt hay gặp: " + sound.commonMistake);
        tvMistake.setTextSize(12);
        tvMistake.setTextColor(ThemeManager.fg(tvMistake.getContext(), 0xFFB45309));
        tvMistake.setBackgroundColor(ThemeManager.bg(tvMistake.getContext(), 0xFFFFFBEB));
        tvMistake.setPadding(dp(10), dp(8), dp(10), dp(8));
        LinearLayout.LayoutParams lpM = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpM.topMargin = dp(8);
        tvMistake.setLayoutParams(lpM);
        root.addView(tvMistake);

        // Example words (tap to listen!)
        TextView tvExHeader = new TextView(this);
        tvExHeader.setText("🔊 Từ mẫu (chạm để nghe giọng người thật):");
        tvExHeader.setTextSize(13);
        tvExHeader.setTypeface(null, Typeface.BOLD);
        tvExHeader.setTextColor(ThemeManager.fg(tvExHeader.getContext(), 0xFF1F2937));
        LinearLayout.LayoutParams lpEh = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpEh.topMargin = dp(12);
        lpEh.bottomMargin = dp(6);
        tvExHeader.setLayoutParams(lpEh);
        root.addView(tvExHeader);

        for (BeginnerDataRepository.IpaExample ex : sound.examples) {
            LinearLayout exRow = new LinearLayout(this);
            exRow.setOrientation(LinearLayout.HORIZONTAL);
            exRow.setGravity(Gravity.CENTER_VERTICAL);
            exRow.setBackgroundResource(R.drawable.bg_card_rounded);
            exRow.setPadding(dp(12), dp(8), dp(12), dp(8));
            LinearLayout.LayoutParams lpEr = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lpEr.bottomMargin = dp(6);
            exRow.setLayoutParams(lpEr);

            TextView tvW = new TextView(this);
            tvW.setText(ex.word + "  " + ex.ipa + "  —  " + ex.vi);
            tvW.setTextSize(13);
            tvW.setTextColor(ThemeManager.fg(tvW.getContext(), 0xFF111827));
            LinearLayout.LayoutParams lpW = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            tvW.setLayoutParams(lpW);
            exRow.addView(tvW);

            TextView tvSlow = new TextView(this);
            tvSlow.setText("🐢");
            tvSlow.setTextSize(15);
            tvSlow.setPadding(dp(6), 0, dp(6), 0);
            tvSlow.setOnClickListener(v -> NaturalVoicePlayer.speak(this, ex.word, "en", 0.72f));
            exRow.addView(tvSlow);

            TextView tvSpk = new TextView(this);
            tvSpk.setText("🔊");
            tvSpk.setTextSize(15);
            exRow.addView(tvSpk);

            exRow.setOnClickListener(v -> NaturalVoicePlayer.speak(this, ex.word, "en", 1.0f));
            root.addView(exRow);
        }

        // Practice sentence
        if (!sound.practiceEn.isEmpty()) {
            LinearLayout sentBox = new LinearLayout(this);
            sentBox.setOrientation(LinearLayout.VERTICAL);
            sentBox.setBackgroundColor(ThemeManager.bg(sentBox.getContext(), 0xFFEEF2FF));
            sentBox.setPadding(dp(12), dp(10), dp(12), dp(10));
            LinearLayout.LayoutParams lpSb = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lpSb.topMargin = dp(6);
            sentBox.setLayoutParams(lpSb);

            TextView tvSe = new TextView(this);
            tvSe.setText("💬 Câu luyện âm: \"" + sound.practiceEn + "\"  🔊");
            tvSe.setTextSize(13);
            tvSe.setTypeface(null, Typeface.BOLD);
            tvSe.setTextColor(ThemeManager.fg(tvSe.getContext(), 0xFF1E3A8A));
            sentBox.addView(tvSe);

            TextView tvSv = new TextView(this);
            tvSv.setText("↳ " + sound.practiceVi);
            tvSv.setTextSize(12);
            tvSv.setTextColor(ThemeManager.fg(tvSv.getContext(), 0xFF4B5563));
            sentBox.addView(tvSv);

            sentBox.setOnClickListener(v -> NaturalVoicePlayer.speak(this, sound.practiceEn, "en", 0.90f));
            root.addView(sentBox);
        }

        // Self-recording & comparison controls
        TextView tvRecHeader = new TextView(this);
        tvRecHeader.setText("🎙️ Ghi âm giọng mình & so sánh với giọng mẫu:");
        tvRecHeader.setTextSize(13);
        tvRecHeader.setTypeface(null, Typeface.BOLD);
        tvRecHeader.setTextColor(ThemeManager.fg(tvRecHeader.getContext(), 0xFF1F2937));
        LinearLayout.LayoutParams lpRh = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpRh.topMargin = dp(12);
        tvRecHeader.setLayoutParams(lpRh);
        root.addView(tvRecHeader);

        LinearLayout recRow = new LinearLayout(this);
        recRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lpRr = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpRr.topMargin = dp(6);
        recRow.setLayoutParams(lpRr);

        Button btnRecord = new Button(this);
        btnRecord.setText("🎙️ Ghi âm");
        btnRecord.setAllCaps(false);
        btnRecord.setTextSize(12);
        LinearLayout.LayoutParams lpB1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lpB1.rightMargin = dp(6);
        btnRecord.setLayoutParams(lpB1);

        Button btnPlaySelf = new Button(this);
        btnPlaySelf.setText("▶️ Nghe lại giọng tôi");
        btnPlaySelf.setAllCaps(false);
        btnPlaySelf.setTextSize(12);
        btnPlaySelf.setEnabled(false);
        btnPlaySelf.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        recRow.addView(btnRecord);
        recRow.addView(btnPlaySelf);
        root.addView(recRow);

        // Live pronunciation check button
        String targetWord = sound.examples.isEmpty() ? sound.practiceEn : sound.examples.get(0).word;
        final String[] lastHeardHolder = new String[]{""};
        Button btnCheckMic = new Button(this);
        btnCheckMic.setText("🎯 Đọc thử từ \"" + targetWord + "\" để máy chấm");
        btnCheckMic.setAllCaps(false);
        btnCheckMic.setTextSize(12);
        LinearLayout.LayoutParams lpMic = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpMic.topMargin = dp(6);
        btnCheckMic.setLayoutParams(lpMic);
        root.addView(btnCheckMic);

        TextView tvCheckResult = new TextView(this);
        tvCheckResult.setTextSize(12);
        tvCheckResult.setVisibility(View.GONE);
        LinearLayout.LayoutParams lpRes = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpRes.topMargin = dp(6);
        tvCheckResult.setLayoutParams(lpRes);
        root.addView(tvCheckResult);

        // Gemini AI Pronunciation & Mouth-Shape Coach
        Button btnAiCoach = new Button(this);
        btnAiCoach.setText("✨ Gia sư AI sửa khẩu hình & mẹo đọc âm " + sound.symbol);
        btnAiCoach.setAllCaps(false);
        btnAiCoach.setTextSize(12);
        LinearLayout.LayoutParams lpAi = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpAi.topMargin = dp(6);
        btnAiCoach.setLayoutParams(lpAi);
        root.addView(btnAiCoach);

        TextView tvAiCoachBox = new TextView(this);
        tvAiCoachBox.setTextSize(12);
        tvAiCoachBox.setTextColor(ThemeManager.fg(tvAiCoachBox.getContext(), 0xFF1E3A8A));
        tvAiCoachBox.setBackgroundColor(ThemeManager.bg(tvAiCoachBox.getContext(), 0xFFEEF2FF));
        tvAiCoachBox.setPadding(dp(12), dp(10), dp(12), dp(10));
        tvAiCoachBox.setVisibility(View.GONE);
        LinearLayout.LayoutParams lpAiBox = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpAiBox.topMargin = dp(6);
        tvAiCoachBox.setLayoutParams(lpAiBox);
        root.addView(tvAiCoachBox);

        btnRecord.setOnClickListener(v -> {
            if (!ensureMicPermission()) return;
            if (!isRecording) {
                if (startSelfRecording()) {
                    btnRecord.setText("⏹️ Dừng ghi âm");
                    btnPlaySelf.setEnabled(false);
                    tvCheckResult.setVisibility(View.VISIBLE);
                    tvCheckResult.setTextColor(ThemeManager.fg(tvCheckResult.getContext(), 0xFFDC2626));
                    tvCheckResult.setText("● Đang ghi âm... Hãy đọc rõ từ mẫu và bấm Dừng.");
                }
            } else {
                stopSelfRecording();
                btnRecord.setText("🎙️ Ghi âm lại");
                btnPlaySelf.setEnabled(lastRecordingFile != null && lastRecordingFile.exists());
                tvCheckResult.setVisibility(View.VISIBLE);
                tvCheckResult.setTextColor(ThemeManager.fg(tvCheckResult.getContext(), 0xFF059669));
                tvCheckResult.setText("✓ Đã ghi xong! Bấm 'Nghe lại giọng tôi' rồi bấm từ mẫu phía trên để so sánh.");
            }
        });

        btnPlaySelf.setOnClickListener(v -> playSelfRecording());

        btnCheckMic.setOnClickListener(v -> {
            if (!ensureMicPermission()) return;
            stopRecordingAndPlayback();
            startPronunciationCheck(targetWord, sound.examples, tvCheckResult, btnCheckMic, lastHeardHolder);
        });

        btnAiCoach.setOnClickListener(v -> {
            if (!GeminiConfig.hasApiKey(this)) {
                GeminiConfig.showSettingsDialog(this, null);
                return;
            }
            btnAiCoach.setEnabled(false);
            tvAiCoachBox.setVisibility(View.VISIBLE);
            tvAiCoachBox.setText("✨ Gia sư AI đang phân tích khẩu hình cho âm " + sound.symbol + "...");

            String heard = lastHeardHolder[0];
            String prompt = "Tôi là người Việt mới học tiếng Anh từ con số 0, đang luyện âm IPA " + sound.symbol
                    + " (" + sound.nameVi + ") với từ mẫu \"" + targetWord + "\".\n"
                    + (!heard.isEmpty()
                    ? "Khi tôi đọc từ \"" + targetWord + "\" vào micro, máy nhận diện thành: \"" + heard + "\".\n"
                    + "Hãy phân tích ngắn gọn xem tôi đang sai vị trí môi/lưỡi/hơi ở đâu và chỉ 1 mẹo sửa ngay trước gương.\n"
                    : "Hãy chỉ cho tôi mẹo đặt môi/lưỡi cực dễ hiểu cho người Việt để phát âm chuẩn âm " + sound.symbol + ".\n")
                    + "Kèm theo 2 cặp từ dễ nhầm (minimal pairs) có âm này và nghĩa tiếng Việt. Trả lời ngắn gọn dưới 100 từ, không dùng bảng markdown.";

            GeminiApiClient.generateContent(
                    this,
                    "Bạn là huấn luyện viên phát âm IPA thân thiện dành cho người Việt mới bắt đầu. Giải thích cực kỳ dễ hiểu, thực tế, ngắn gọn.",
                    prompt,
                    false,
                    new GeminiApiClient.Callback() {
                        @Override
                        public void onSuccess(String responseText) {
                            if (isFinishing()) return;
                            btnAiCoach.setEnabled(true);
                            tvAiCoachBox.setText("✨ Gia sư AI:\n" + responseText.replace("**", ""));
                        }

                        @Override
                        public void onError(String errorMessage) {
                            if (isFinishing()) return;
                            btnAiCoach.setEnabled(true);
                            tvAiCoachBox.setText("⚠️ " + errorMessage);
                        }
                    }
            );
        });

        // Auto-speak the IPA phonics demo when opening the tile!
        NaturalVoicePlayer.speakIpaPhoneme(this, sound.symbol, anchorWord, false, statusCb);

        boolean masteredNow = BeginnerProgressManager.isIpaMastered(this, sound.symbol);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Luyện âm " + sound.symbol)
                .setView(scroll)
                .setPositiveButton(masteredNow ? "Bỏ đánh dấu đã thuộc" : "✓ Đánh dấu đã nắm vững", (d, w) -> {
                    BeginnerProgressManager.toggleIpaMastered(this, sound.symbol);
                    renderGrid();
                })
                .setNegativeButton("Đóng", null)
                .create();

        dialog.setOnDismissListener(d -> {
            stopRecordingAndPlayback();
            NaturalVoicePlayer.stop();
        });
        dialog.show();
    }

    private boolean ensureMicPermission() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.RECORD_AUDIO}, REQ_RECORD_AUDIO);
            Toast.makeText(this, "Vui lòng cấp quyền Micro để ghi âm và luyện phát âm", Toast.LENGTH_SHORT).show();
            return false;
        }
        return true;
    }

    private boolean startSelfRecording() {
        stopRecordingAndPlayback();
        try {
            File out = new File(getCacheDir(), "ipa_self_rec.m4a");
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
            lastRecordingFile = out;
            isRecording = true;
            return true;
        } catch (Exception e) {
            Toast.makeText(this, "Không thể ghi âm: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            stopSelfRecording();
            return false;
        }
    }

    private void stopSelfRecording() {
        isRecording = false;
        if (mediaRecorder != null) {
            try {
                mediaRecorder.stop();
            } catch (Exception ignored) {
            }
            try {
                mediaRecorder.release();
            } catch (Exception ignored) {
            }
            mediaRecorder = null;
        }
    }

    private void playSelfRecording() {
        if (lastRecordingFile == null || !lastRecordingFile.exists()) return;
        NaturalVoicePlayer.stop();
        if (selfPlayer != null) {
            try { selfPlayer.release(); } catch (Exception ignored) {}
            selfPlayer = null;
        }
        try {
            selfPlayer = new MediaPlayer();
            selfPlayer.setDataSource(lastRecordingFile.getAbsolutePath());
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

    private void startPronunciationCheck(String targetWord, List<BeginnerDataRepository.IpaExample> examples,
                                         TextView tvResult, Button btnMic, String[] lastHeardHolder) {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            Toast.makeText(this, "Thiết bị không hỗ trợ nhận diện giọng nói.", Toast.LENGTH_SHORT).show();
            return;
        }
        destroyRecognizer();
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this);
        tvResult.setVisibility(View.VISIBLE);
        tvResult.setTextColor(ThemeManager.fg(tvResult.getContext(), 0xFF2563EB));
        tvResult.setText("🎙️ Đang nghe... Hãy đọc to từ \"" + targetWord + "\"!");
        btnMic.setEnabled(false);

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
                btnMic.setEnabled(true);
                tvResult.setTextColor(ThemeManager.fg(tvResult.getContext(), 0xFFDC2626));
                tvResult.setText("Chưa nghe rõ giọng bạn. Hãy đưa máy gần miệng và thử đọc lại nhé!");
            }

            @Override
            public void onResults(Bundle results) {
                btnMic.setEnabled(true);
                ArrayList<String> matches = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (matches == null || matches.isEmpty()) {
                    tvResult.setTextColor(ThemeManager.fg(tvResult.getContext(), 0xFFDC2626));
                    tvResult.setText("Chưa nhận diện được từ. Hãy thử lại nhé!");
                    return;
                }
                String heard = matches.get(0);
                if (lastHeardHolder != null && lastHeardHolder.length > 0) {
                    lastHeardHolder[0] = heard;
                }
                boolean matched = false;
                for (String m : matches) {
                    String low = m.toLowerCase(Locale.US);
                    if (low.contains(targetWord.toLowerCase(Locale.US))) {
                        matched = true;
                        break;
                    }
                    for (BeginnerDataRepository.IpaExample ex : examples) {
                        if (low.contains(ex.word.toLowerCase(Locale.US))) {
                            matched = true;
                            break;
                        }
                    }
                    if (matched) break;
                }
                if (matched) {
                    tvResult.setTextColor(ThemeManager.fg(tvResult.getContext(), 0xFF059669));
                    tvResult.setText("🎉 Chuẩn rồi! Máy nghe rõ bạn đọc: \"" + heard + "\"");
                } else {
                    tvResult.setTextColor(ThemeManager.fg(tvResult.getContext(), 0xFFD97706));
                    tvResult.setText("💡 Máy nghe thành: \"" + heard + "\". Hãy xem lại khẩu hình miệng, nghe mẫu rồi thử lại nhé!");
                }
            }
        });

        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US");
        intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5);
        speechRecognizer.startListening(intent);
    }

    private void destroyRecognizer() {
        if (speechRecognizer != null) {
            try { speechRecognizer.destroy(); } catch (Exception ignored) {}
            speechRecognizer = null;
        }
    }

    private void stopRecordingAndPlayback() {
        stopSelfRecording();
        destroyRecognizer();
        if (selfPlayer != null) {
            try { selfPlayer.release(); } catch (Exception ignored) {}
            selfPlayer = null;
        }
    }

    @Override
    protected void onDestroy() {
        stopRecordingAndPlayback();
        NaturalVoicePlayer.stop();
        super.onDestroy();
    }

    private String[] getMinimalPair(String sym) {
        switch (sym) {
            case "/iː/": return new String[]{"seat", "sit"};
            case "/ɪ/": return new String[]{"sit", "seat"};
            case "/ʊ/": return new String[]{"full", "fool"};
            case "/uː/": return new String[]{"fool", "full"};
            case "/e/": return new String[]{"bed", "bad"};
            case "/æ/": return new String[]{"bad", "bed"};
            case "/ʌ/": return new String[]{"cup", "cap"};
            case "/ɑː/": return new String[]{"heart", "hot"};
            case "/ɒ/": return new String[]{"hot", "hat"};
            case "/ɔː/": return new String[]{"walk", "work"};
            case "/ɜː/": return new String[]{"work", "walk"};
            case "/p/": return new String[]{"pen", "Ben"};
            case "/b/": return new String[]{"big", "pig"};
            case "/t/": return new String[]{"ten", "den"};
            case "/d/": return new String[]{"day", "they"};
            case "/θ/": return new String[]{"think", "sink"};
            case "/ð/": return new String[]{"they", "day"};
            case "/ʃ/": return new String[]{"she", "see"};
            case "/s/": return new String[]{"see", "she"};
            case "/tʃ/": return new String[]{"chair", "share"};
            case "/l/": return new String[]{"light", "right"};
            case "/r/": return new String[]{"right", "light"};
            default: return null;
        }
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}
