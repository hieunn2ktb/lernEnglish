package com.hieunn.learnenglish.beginner;


import com.hieunn.learnenglish.ThemeManager;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.cardview.widget.CardView;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.hieunn.learnenglish.R;
import com.hieunn.learnenglish.ai.GeminiApiClient;
import com.hieunn.learnenglish.ai.GeminiConfig;
import com.hieunn.learnenglish.ai.NaturalVoicePlayer;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Step 3 of Stage 1: 12 Ultra-Simple Sentence Patterns (I am..., This is..., I have..., I like...)
 * with natural human voice examples, interactive word-building quizzes, and free sentence practice.
 */
public class BeginnerPatternsActivity extends AppCompatActivity {

    private List<BeginnerDataRepository.SimplePattern> patterns = new ArrayList<>();
    private TextView tvPatternProgress;
    private LinearLayout layoutPatternsList;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_beginner_patterns);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        tvPatternProgress = findViewById(R.id.tvPatternProgress);
        layoutPatternsList = findViewById(R.id.layoutPatternsList);

        patterns = BeginnerDataRepository.getPatternsAndStages(this).patterns;
        renderList();
    }

    private void renderList() {
        layoutPatternsList.removeAllViews();
        int doneCount = BeginnerProgressManager.getPatternsDoneCount(this);
        tvPatternProgress.setText(doneCount + " / " + patterns.size());

        TextView tvNote = new TextView(this);
        tvNote.setText("💡 Quy tắc vàng: Đừng học ngữ pháp phức tạp ngay từ đầu! Chỉ cần thuộc và ghép nhuần nhuyễn 12 mẫu câu siêu ngắn này là bạn đã nói được hầu hết tình huống cơ bản.");
        tvNote.setTextColor(ThemeManager.fg(tvNote.getContext(), 0xFF92400E));
        tvNote.setTextSize(12);
        tvNote.setBackgroundColor(ThemeManager.bg(tvNote.getContext(), 0xFFFEF3C7));
        tvNote.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams lpN = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpN.bottomMargin = dp(10);
        tvNote.setLayoutParams(lpN);
        layoutPatternsList.addView(tvNote);

        for (int i = 0; i < patterns.size(); i++) {
            BeginnerDataRepository.SimplePattern p = patterns.get(i);
            boolean done = BeginnerProgressManager.isPatternDone(this, p.id);

            CardView card = new CardView(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(10);
            card.setLayoutParams(lp);
            card.setRadius(dp(14));
            card.setCardElevation(dp(2));
            card.setCardBackgroundColor(ThemeManager.bg(card.getContext(), done ? 0xFFF0FDF4 : 0xFFFFFFFF));

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(14), dp(14), dp(14), dp(14));

            TextView badge = new TextView(this);
            badge.setText(done ? "✓" : String.valueOf(i + 1));
            badge.setTextSize(15);
            badge.setTypeface(null, Typeface.BOLD);
            badge.setGravity(Gravity.CENTER);
            badge.setTextColor(ThemeManager.fg(badge.getContext(), done ? 0xFF059669 : 0xFFD97706));
            badge.setBackgroundColor(ThemeManager.bg(badge.getContext(), done ? 0xFFD1FAE5 : 0xFFFEF3C7));
            badge.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(40)));
            row.addView(badge);

            LinearLayout info = new LinearLayout(this);
            info.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams lpI = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            lpI.leftMargin = dp(12);
            info.setLayoutParams(lpI);

            TextView tvPat = new TextView(this);
            tvPat.setText(p.pattern);
            tvPat.setTextSize(16);
            tvPat.setTypeface(null, Typeface.BOLD);
            tvPat.setTextColor(ThemeManager.fg(tvPat.getContext(), 0xFF111827));
            info.addView(tvPat);

            TextView tvMean = new TextView(this);
            tvMean.setText(p.meaningVi);
            tvMean.setTextSize(13);
            tvMean.setTextColor(ThemeManager.fg(tvMean.getContext(), 0xFF4B5563));
            info.addView(tvMean);

            if (!p.examples.isEmpty()) {
                TextView tvEx = new TextView(this);
                tvEx.setText("VD: \"" + p.examples.get(0).en + "\"");
                tvEx.setTextSize(12);
                tvEx.setTextColor(ThemeManager.fg(tvEx.getContext(), 0xFF2563EB));
                info.addView(tvEx);
            }
            row.addView(info);

            TextView tvArrow = new TextView(this);
            tvArrow.setText("Luyện →");
            tvArrow.setTextSize(12);
            tvArrow.setTypeface(null, Typeface.BOLD);
            tvArrow.setTextColor(ThemeManager.fg(tvArrow.getContext(), 0xFF2563EB));
            row.addView(tvArrow);

            card.addView(row);
            card.setOnClickListener(v -> showPatternDialog(p));
            layoutPatternsList.addView(card);
        }
    }

    private void showPatternDialog(BeginnerDataRepository.SimplePattern p) {
        int pad = dp(16);
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, dp(10), pad, dp(10));
        scroll.addView(root);

        // Formula box
        LinearLayout fBox = new LinearLayout(this);
        fBox.setOrientation(LinearLayout.VERTICAL);
        fBox.setBackgroundColor(ThemeManager.bg(fBox.getContext(), 0xFFEFF6FF));
        fBox.setPadding(dp(12), dp(12), dp(12), dp(12));

        TextView tvF = new TextView(this);
        tvF.setText("📐 Công thức: " + p.formula);
        tvF.setTextSize(14);
        tvF.setTypeface(null, Typeface.BOLD);
        tvF.setTextColor(ThemeManager.fg(tvF.getContext(), 0xFF1E3A8A));
        fBox.addView(tvF);

        TextView tvTip = new TextView(this);
        tvTip.setText("💡 " + p.tip);
        tvTip.setTextSize(12);
        tvTip.setTextColor(ThemeManager.fg(tvTip.getContext(), 0xFF374151));
        LinearLayout.LayoutParams lpT = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpT.topMargin = dp(4);
        tvTip.setLayoutParams(lpT);
        fBox.addView(tvTip);
        root.addView(fBox);

        // Spoken examples
        TextView tvExTitle = new TextView(this);
        tvExTitle.setText("🔊 Câu mẫu (chạm để nghe giọng người thật):");
        tvExTitle.setTextSize(13);
        tvExTitle.setTypeface(null, Typeface.BOLD);
        tvExTitle.setTextColor(ThemeManager.fg(tvExTitle.getContext(), 0xFF1F2937));
        LinearLayout.LayoutParams lpEh = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpEh.topMargin = dp(12);
        lpEh.bottomMargin = dp(6);
        tvExTitle.setLayoutParams(lpEh);
        root.addView(tvExTitle);

        for (BeginnerDataRepository.PatternExample ex : p.examples) {
            TextView tv = new TextView(this);
            tv.setText("🔊 " + ex.en + "\n     ↳ " + ex.vi);
            tv.setTextSize(13);
            tv.setTextColor(ThemeManager.fg(tv.getContext(), 0xFF111827));
            tv.setBackgroundResource(R.drawable.bg_card_rounded);
            tv.setPadding(dp(12), dp(8), dp(12), dp(8));
            LinearLayout.LayoutParams lpE = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lpE.bottomMargin = dp(6);
            tv.setLayoutParams(lpE);
            tv.setOnClickListener(v -> NaturalVoicePlayer.speak(this, ex.en, "en", 0.92f));
            root.addView(tv);
        }

        // Interactive Word-Building Practice
        if (!p.quizzes.isEmpty()) {
            TextView tvQuizHeader = new TextView(this);
            tvQuizHeader.setText("🧩 Thực hành ghép câu (bấm lần lượt các từ):");
            tvQuizHeader.setTextSize(13);
            tvQuizHeader.setTypeface(null, Typeface.BOLD);
            tvQuizHeader.setTextColor(ThemeManager.fg(tvQuizHeader.getContext(), 0xFF1F2937));
            LinearLayout.LayoutParams lpQh = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lpQh.topMargin = dp(12);
            lpQh.bottomMargin = dp(6);
            tvQuizHeader.setLayoutParams(lpQh);
            root.addView(tvQuizHeader);

            LinearLayout quizBox = new LinearLayout(this);
            quizBox.setOrientation(LinearLayout.VERTICAL);
            quizBox.setBackgroundColor(ThemeManager.bg(quizBox.getContext(), 0xFFF9FAFB));
            quizBox.setPadding(dp(12), dp(12), dp(12), dp(12));
            root.addView(quizBox);

            final int[] qIdx = {0};
            renderInteractiveQuiz(p, quizBox, qIdx);
        }

        // Make your own sentence + Gemini AI Grading
        TextView tvOwnHeader = new TextView(this);
        tvOwnHeader.setText("✍️ Tự gõ 1 câu của riêng bạn để AI chấm, sửa & đọc mẫu:");
        tvOwnHeader.setTextSize(12);
        tvOwnHeader.setTypeface(null, Typeface.BOLD);
        tvOwnHeader.setTextColor(ThemeManager.fg(tvOwnHeader.getContext(), 0xFF374151));
        LinearLayout.LayoutParams lpOh = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpOh.topMargin = dp(12);
        tvOwnHeader.setLayoutParams(lpOh);
        root.addView(tvOwnHeader);

        EditText etOwn = new EditText(this);
        etOwn.setHint("VD: " + (p.examples.isEmpty() ? p.pattern : p.examples.get(0).en));
        etOwn.setTextSize(14);
        etOwn.setSingleLine(true);
        root.addView(etOwn);

        LinearLayout ownBtns = new LinearLayout(this);
        ownBtns.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lpOb = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpOb.topMargin = dp(4);
        ownBtns.setLayoutParams(lpOb);

        Button btnAiGrade = new Button(this);
        btnAiGrade.setText("✨ AI chấm & sửa câu");
        btnAiGrade.setAllCaps(false);
        btnAiGrade.setTextSize(12);
        LinearLayout.LayoutParams lpG1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.2f);
        lpG1.rightMargin = dp(6);
        btnAiGrade.setLayoutParams(lpG1);

        Button btnSpeakOwn = new Button(this);
        btnSpeakOwn.setText("🔊 Đọc câu");
        btnSpeakOwn.setAllCaps(false);
        btnSpeakOwn.setTextSize(12);
        btnSpeakOwn.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.8f));

        ownBtns.addView(btnAiGrade);
        ownBtns.addView(btnSpeakOwn);
        root.addView(ownBtns);

        TextView tvAiGradeResult = new TextView(this);
        tvAiGradeResult.setTextSize(12);
        tvAiGradeResult.setPadding(dp(10), dp(8), dp(10), dp(8));
        tvAiGradeResult.setVisibility(View.GONE);
        LinearLayout.LayoutParams lpAgr = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpAgr.topMargin = dp(6);
        tvAiGradeResult.setLayoutParams(lpAgr);
        root.addView(tvAiGradeResult);

        btnSpeakOwn.setOnClickListener(v -> {
            String txt = etOwn.getText().toString().trim();
            if (txt.isEmpty()) {
                Toast.makeText(this, "Hãy gõ 1 câu tiếng Anh ngắn nhé!", Toast.LENGTH_SHORT).show();
            } else {
                NaturalVoicePlayer.speak(this, txt, "en", 0.92f);
                BeginnerProgressManager.markPatternDone(this, p.id);
                renderList();
            }
        });

        btnAiGrade.setOnClickListener(v -> {
            String txt = etOwn.getText().toString().trim();
            if (txt.isEmpty()) {
                Toast.makeText(this, "Hãy gõ 1 câu tiếng Anh trước để AI chấm nhé!", Toast.LENGTH_SHORT).show();
                return;
            }
            if (!GeminiConfig.hasApiKey(this)) {
                GeminiConfig.showSettingsDialog(this, null);
                return;
            }
            btnAiGrade.setEnabled(false);
            btnAiGrade.setText("✨ Đang chấm...");
            tvAiGradeResult.setVisibility(View.VISIBLE);
            tvAiGradeResult.setBackgroundColor(ThemeManager.bg(tvAiGradeResult.getContext(), 0xFFEEF2FF));
            tvAiGradeResult.setTextColor(ThemeManager.fg(tvAiGradeResult.getContext(), 0xFF1E3A8A));
            tvAiGradeResult.setText("✨ Gia sư AI đang kiểm tra câu của bạn...");

            String prompt = "Người mới học tiếng Anh từ số 0 đang luyện mẫu câu \"" + p.pattern + "\" (" + p.meaningVi + ").\n"
                    + "Họ tự viết câu: \"" + txt + "\"\n"
                    + "Hãy chấm thật thân thiện (KHÔNG dùng thuật ngữ ngữ pháp phức tạp!), trả về JSON hợp lệ:\n"
                    + "{\n"
                    + "  \"isCorrect\": true hoặc false,\n"
                    + "  \"corrected\": \"Câu tiếng Anh đúng và tự nhiên nhất\",\n"
                    + "  \"vietnamese\": \"Nghĩa tiếng Việt của câu đúng\",\n"
                    + "  \"explanation\": \"1-2 câu giải thích siêu dễ hiểu bằng tiếng Việt\"\n"
                    + "}";

            GeminiApiClient.generateContent(
                    this,
                    "You are a warm beginner English tutor for Vietnamese learners. Return strictly valid JSON.",
                    prompt,
                    true,
                    new GeminiApiClient.Callback() {
                        @Override
                        public void onSuccess(String responseText) {
                            if (isFinishing()) return;
                            btnAiGrade.setEnabled(true);
                            btnAiGrade.setText("✨ AI chấm & sửa câu");
                            JSONObject obj = GeminiApiClient.extractJsonObject(responseText);
                            if (obj != null) {
                                boolean ok = obj.optBoolean("isCorrect", false);
                                String corrected = obj.optString("corrected", txt).trim();
                                String vi = obj.optString("vietnamese", "").trim();
                                String exp = obj.optString("explanation", "").trim();

                                tvAiGradeResult.setBackgroundColor(ThemeManager.bg(tvAiGradeResult.getContext(), ok ? 0xFFECFDF5 : 0xFFFFFBEB));
                                tvAiGradeResult.setTextColor(ThemeManager.fg(tvAiGradeResult.getContext(), ok ? 0xFF065F46 : 0xFF92400E));
                                tvAiGradeResult.setText((ok ? "🎉 Chuẩn rồi!\n" : "✏️ Sửa nhẹ cho tự nhiên hơn:\n")
                                        + "🔊 \"" + corrected + "\""
                                        + (vi.isEmpty() ? "" : "\n↳ " + vi)
                                        + (exp.isEmpty() ? "" : "\n💡 " + exp)
                                        + "\n(Chạm vào khung này để nghe lại câu chuẩn)");
                                tvAiGradeResult.setOnClickListener(v2 ->
                                        NaturalVoicePlayer.speak(BeginnerPatternsActivity.this, corrected, "en", 0.92f));
                                NaturalVoicePlayer.speak(BeginnerPatternsActivity.this, corrected, "en", 0.92f);
                                BeginnerProgressManager.markPatternDone(BeginnerPatternsActivity.this, p.id);
                                renderList();
                            } else {
                                tvAiGradeResult.setText("✨ Gia sư AI:\n" + responseText.replace("**", ""));
                            }
                        }

                        @Override
                        public void onError(String errorMessage) {
                            if (isFinishing()) return;
                            btnAiGrade.setEnabled(true);
                            btnAiGrade.setText("✨ AI chấm & sửa câu");
                            tvAiGradeResult.setBackgroundColor(ThemeManager.bg(tvAiGradeResult.getContext(), 0xFFFEF2F2));
                            tvAiGradeResult.setTextColor(ThemeManager.fg(tvAiGradeResult.getContext(), 0xFF991B1B));
                            tvAiGradeResult.setText("⚠️ " + errorMessage);
                        }
                    }
            );
        });

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Mẫu câu: " + p.pattern)
                .setView(scroll)
                .setPositiveButton("✓ Hoàn thành mẫu này", (d, w) -> {
                    BeginnerProgressManager.markPatternDone(this, p.id);
                    renderList();
                    Toast.makeText(this, "🎉 Đã hoàn thành mẫu \"" + p.pattern + "\"!", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Đóng", null)
                .create();

        dialog.setOnDismissListener(d -> NaturalVoicePlayer.stop());
        dialog.show();
    }

    private void renderInteractiveQuiz(BeginnerDataRepository.SimplePattern p, LinearLayout quizBox, int[] qIdx) {
        quizBox.removeAllViews();
        if (qIdx[0] >= p.quizzes.size()) {
            BeginnerProgressManager.markPatternDone(this, p.id);
            renderList();
            TextView tvDone = new TextView(this);
            tvDone.setText("🎉 Tuyệt vời! Bạn đã ghép đúng tất cả " + p.quizzes.size() + " câu mẫu này!");
            tvDone.setTextColor(ThemeManager.fg(tvDone.getContext(), 0xFF059669));
            tvDone.setTextSize(13);
            tvDone.setTypeface(null, Typeface.BOLD);
            quizBox.addView(tvDone);
            return;
        }

        BeginnerDataRepository.PatternQuiz q = p.quizzes.get(qIdx[0]);
        TextView tvPrompt = new TextView(this);
        tvPrompt.setText("Câu " + (qIdx[0] + 1) + "/" + p.quizzes.size() + ": \"" + q.vi + "\"");
        tvPrompt.setTextSize(13);
        tvPrompt.setTypeface(null, Typeface.BOLD);
        tvPrompt.setTextColor(ThemeManager.fg(tvPrompt.getContext(), 0xFF111827));
        quizBox.addView(tvPrompt);

        TextView tvBuilt = new TextView(this);
        tvBuilt.setText("(Chạm các từ bên dưới để ghép câu...)");
        tvBuilt.setTextSize(15);
        tvBuilt.setTypeface(null, Typeface.BOLD);
        tvBuilt.setTextColor(ThemeManager.fg(tvBuilt.getContext(), 0xFF2563EB));
        tvBuilt.setBackgroundColor(ThemeManager.bg(tvBuilt.getContext(), 0xFFFFFFFF));
        tvBuilt.setPadding(dp(10), dp(10), dp(10), dp(10));
        LinearLayout.LayoutParams lpB = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpB.topMargin = dp(6);
        lpB.bottomMargin = dp(8);
        tvBuilt.setLayoutParams(lpB);
        quizBox.addView(tvBuilt);

        List<String> shuffled = new ArrayList<>(q.tokens);
        Collections.shuffle(shuffled);
        List<String> picked = new ArrayList<>();

        LinearLayout chipRows = new LinearLayout(this);
        chipRows.setOrientation(LinearLayout.VERTICAL);
        quizBox.addView(chipRows);

        TextView tvFeedback = new TextView(this);
        tvFeedback.setTextSize(12);
        LinearLayout.LayoutParams lpF = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpF.topMargin = dp(6);
        tvFeedback.setLayoutParams(lpF);
        quizBox.addView(tvFeedback);

        Runnable rebuildChips = new Runnable() {
            @Override
            public void run() {
                chipRows.removeAllViews();
                LinearLayout curRow = null;
                int rowCount = 0;
                for (int i = 0; i < shuffled.size(); i++) {
                    if (curRow == null || rowCount >= 3) {
                        curRow = new LinearLayout(BeginnerPatternsActivity.this);
                        curRow.setOrientation(LinearLayout.HORIZONTAL);
                        LinearLayout.LayoutParams lpR = new LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                        lpR.bottomMargin = dp(6);
                        curRow.setLayoutParams(lpR);
                        chipRows.addView(curRow);
                        rowCount = 0;
                    }
                    final String token = shuffled.get(i);
                    TextView chip = new TextView(BeginnerPatternsActivity.this);
                    chip.setText(token);
                    chip.setTextSize(13);
                    chip.setTypeface(null, Typeface.BOLD);
                    chip.setGravity(Gravity.CENTER);
                    chip.setTextColor(ThemeManager.fg(chip.getContext(), 0xFF1F2937));
                    chip.setBackgroundResource(R.drawable.bg_card_rounded);
                    chip.setPadding(dp(10), dp(8), dp(10), dp(8));
                    LinearLayout.LayoutParams lpC = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                    lpC.leftMargin = dp(3);
                    lpC.rightMargin = dp(3);
                    chip.setLayoutParams(lpC);
                    chip.setOnClickListener(v -> {
                        picked.add(token);
                        shuffled.remove(token);
                        String joined = android.text.TextUtils.join(" ", picked);
                        tvBuilt.setText(joined);
                        if (shuffled.isEmpty()) {
                            if (joined.equalsIgnoreCase(q.answer)) {
                                tvFeedback.setTextColor(ThemeManager.fg(tvFeedback.getContext(), 0xFF059669));
                                tvFeedback.setText("✓ Chính xác! " + q.answer);
                                NaturalVoicePlayer.speak(BeginnerPatternsActivity.this, q.answer, "en", 0.92f);
                                quizBox.postDelayed(() -> {
                                    qIdx[0]++;
                                    renderInteractiveQuiz(p, quizBox, qIdx);
                                }, 1000);
                            } else {
                                tvFeedback.setTextColor(ThemeManager.fg(tvFeedback.getContext(), 0xFFDC2626));
                                tvFeedback.setText("✗ Chưa đúng thứ tự! Đáp án: \"" + q.answer + "\". Bấm Đặt lại để thử lại nhé.");
                            }
                        }
                        this.run();
                    });
                    curRow.addView(chip);
                    rowCount++;
                }
            }
        };
        rebuildChips.run();

        Button btnReset = new Button(this);
        btnReset.setText("↺ Ghép lại");
        btnReset.setAllCaps(false);
        btnReset.setTextSize(11);
        btnReset.setOnClickListener(v -> renderInteractiveQuiz(p, quizBox, qIdx));
        quizBox.addView(btnReset);
    }

    @Override
    protected void onDestroy() {
        NaturalVoicePlayer.stop();
        super.onDestroy();
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}
