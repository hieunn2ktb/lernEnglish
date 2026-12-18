package com.hieunn.learnenglish.beginner;


import com.hieunn.learnenglish.ThemeManager;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.cardview.widget.CardView;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.hieunn.learnenglish.R;
import com.hieunn.learnenglish.StarredVocabManager;
import com.hieunn.learnenglish.VocabItem;
import com.hieunn.learnenglish.ai.GeminiStudyAssistant;
import com.hieunn.learnenglish.ai.NaturalVoicePlayer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 12 Familiar Beginner Topics (360 essential words — goal 300-500 words in 2 months)
 * with IPA, simple example sentences, natural human voice, Lock-Screen star pinning,
 * and built-in per-topic quick multiple-choice quiz.
 */
public class BeginnerTopicVocabActivity extends AppCompatActivity {

    private List<BeginnerDataRepository.VocabTopic> topics = new ArrayList<>();
    private int selectedTopicIdx = 0;
    private boolean isQuizMode = false;

    private TextView tvGoalBadge;
    private LinearLayout layoutTopicChips;
    private TextView btnModeList, btnModeQuiz;
    private LinearLayout layoutTopicContent;

    // Quick Quiz state
    private List<BeginnerDataRepository.BasicWord> quizWords = new ArrayList<>();
    private int quizIndex = 0;
    private int quizCorrect = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_beginner_topic_vocab);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        tvGoalBadge = findViewById(R.id.tvGoalBadge);
        layoutTopicChips = findViewById(R.id.layoutTopicChips);
        btnModeList = findViewById(R.id.btnModeList);
        btnModeQuiz = findViewById(R.id.btnModeQuiz);
        layoutTopicContent = findViewById(R.id.layoutTopicContent);

        topics = BeginnerDataRepository.getVocabTopics(this);

        btnModeList.setOnClickListener(v -> {
            isQuizMode = false;
            updateModeTabs();
            renderContent();
        });
        btnModeQuiz.setOnClickListener(v -> {
            isQuizMode = true;
            startTopicQuiz();
            updateModeTabs();
            renderContent();
        });

        renderTopicChips();
        updateModeTabs();
        renderContent();
    }

    private void updateModeTabs() {
        if (!isQuizMode) {
            btnModeList.setBackgroundResource(R.drawable.bg_tab_active_blue);
            btnModeList.setTextColor(0xFFFFFFFF);
            btnModeQuiz.setBackgroundResource(R.drawable.bg_card_rounded);
            btnModeQuiz.setTextColor(ThemeManager.fg(btnModeQuiz.getContext(), 0xFF4B5563));
        } else {
            btnModeQuiz.setBackgroundResource(R.drawable.bg_tab_active_blue);
            btnModeQuiz.setTextColor(0xFFFFFFFF);
            btnModeList.setBackgroundResource(R.drawable.bg_card_rounded);
            btnModeList.setTextColor(ThemeManager.fg(btnModeList.getContext(), 0xFF4B5563));
        }
    }

    private void renderTopicChips() {
        layoutTopicChips.removeAllViews();
        int totalLearned = BeginnerProgressManager.getBasicVocabLearnedCount(this);
        tvGoalBadge.setText(totalLearned + " / 360 từ");

        for (int i = 0; i < topics.size(); i++) {
            final int idx = i;
            BeginnerDataRepository.VocabTopic topic = topics.get(i);
            int topicLearned = countLearnedInTopic(topic);

            TextView chip = new TextView(this);
            chip.setText(topic.icon + " " + topic.title + " (" + topicLearned + "/" + topic.words.size() + ")");
            chip.setTextSize(12);
            chip.setTypeface(null, Typeface.BOLD);
            chip.setPadding(dp(12), dp(7), dp(12), dp(7));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = dp(6);
            chip.setLayoutParams(lp);

            if (i == selectedTopicIdx) {
                chip.setBackgroundResource(R.drawable.bg_tab_active_blue);
                chip.setTextColor(0xFFFFFFFF);
            } else {
                chip.setBackgroundResource(R.drawable.bg_card_rounded);
                chip.setTextColor(ThemeManager.fg(chip.getContext(), 0xFF374151));
            }

            chip.setOnClickListener(v -> {
                selectedTopicIdx = idx;
                if (isQuizMode) startTopicQuiz();
                renderTopicChips();
                renderContent();
            });
            layoutTopicChips.addView(chip);
        }
    }

    private int countLearnedInTopic(BeginnerDataRepository.VocabTopic topic) {
        int c = 0;
        for (BeginnerDataRepository.BasicWord w : topic.words) {
            if (BeginnerProgressManager.isBasicWordLearned(this, w.en)) c++;
        }
        return c;
    }

    private void renderContent() {
        layoutTopicContent.removeAllViews();
        if (topics.isEmpty()) return;
        BeginnerDataRepository.VocabTopic topic = topics.get(selectedTopicIdx);

        if (isQuizMode) {
            renderQuiz(topic);
            return;
        }

        // Goal & Topic Header Card
        int totalLearned = BeginnerProgressManager.getBasicVocabLearnedCount(this);
        int topicLearned = countLearnedInTopic(topic);

        CardView summary = makeCard(0xFFECFDF5);
        LinearLayout sumBox = new LinearLayout(this);
        sumBox.setOrientation(LinearLayout.VERTICAL);
        sumBox.setPadding(dp(14), dp(12), dp(14), dp(12));

        TextView tvT = new TextView(this);
        tvT.setText(topic.icon + " " + topic.title + " • Đã thuộc " + topicLearned + "/" + topic.words.size() + " từ");
        tvT.setTextColor(ThemeManager.fg(tvT.getContext(), 0xFF065F46));
        tvT.setTextSize(14);
        tvT.setTypeface(null, Typeface.BOLD);
        sumBox.addView(tvT);

        TextView tvGoal = new TextView(this);
        tvGoal.setText("🎯 Mục tiêu 2 tháng đầu (300–500 từ): " + totalLearned + " / 360 từ cốt lõi • Bấm ⭐ để ghim từ khó lên màn hình khóa!");
        tvGoal.setTextColor(ThemeManager.fg(tvGoal.getContext(), 0xFF047857));
        tvGoal.setTextSize(12);
        LinearLayout.LayoutParams lpG = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpG.topMargin = dp(3);
        tvGoal.setLayoutParams(lpG);
        sumBox.addView(tvGoal);

        ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        LinearLayout.LayoutParams lpPb = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(5));
        lpPb.topMargin = dp(8);
        pb.setLayoutParams(lpPb);
        pb.setMax(360);
        pb.setProgress(Math.min(360, totalLearned));
        pb.setProgressDrawable(ContextCompat.getDrawable(this, R.drawable.progress_bar_green));
        sumBox.addView(pb);

        TextView btnTopicStory = new TextView(this);
        btnTopicStory.setText("✨ AI tạo truyện ngắn siêu dễ để ôn chủ đề \"" + topic.title + "\" →");
        btnTopicStory.setTextColor(0xFFFFFFFF);
        btnTopicStory.setTextSize(12);
        btnTopicStory.setTypeface(null, Typeface.BOLD);
        btnTopicStory.setGravity(Gravity.CENTER);
        btnTopicStory.setBackgroundResource(R.drawable.bg_ai_banner_speaking);
        btnTopicStory.setPadding(dp(10), dp(7), dp(10), dp(7));
        LinearLayout.LayoutParams lpStory = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpStory.topMargin = dp(8);
        btnTopicStory.setLayoutParams(lpStory);
        btnTopicStory.setOnClickListener(v -> {
            StringBuilder sb = new StringBuilder();
            int limit = Math.min(12, topic.words.size());
            for (int i = 0; i < limit; i++) {
                BeginnerDataRepository.BasicWord w = topic.words.get(i);
                sb.append("- ").append(w.en).append(": ").append(w.vi).append("\n");
            }
            GeminiStudyAssistant.createVocabStory(this, topic.title + " (Trình độ người mới từ 0)", sb.toString(), false);
        });
        sumBox.addView(btnTopicStory);

        summary.addView(sumBox);
        layoutTopicContent.addView(summary);

        // Word cards
        for (BeginnerDataRepository.BasicWord w : topic.words) {
            layoutTopicContent.addView(buildWordCard(w));
        }
    }

    private CardView buildWordCard(BeginnerDataRepository.BasicWord w) {
        boolean learned = BeginnerProgressManager.isBasicWordLearned(this, w.en);
        boolean starred = StarredVocabManager.isStarred(this, w.en);

        CardView card = makeCard(learned ? 0xFFF0FDF4 : 0xFFFFFFFF);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(14), dp(12), dp(14), dp(12));

        // Top row: word + IPA + audio + star + learned check
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout wordCol = new LinearLayout(this);
        wordCol.setOrientation(LinearLayout.VERTICAL);
        wordCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvEn = new TextView(this);
        tvEn.setText(w.en + "  " + w.ipa);
        tvEn.setTextColor(ThemeManager.fg(tvEn.getContext(), 0xFF111827));
        tvEn.setTextSize(16);
        tvEn.setTypeface(null, Typeface.BOLD);
        wordCol.addView(tvEn);

        TextView tvVi = new TextView(this);
        tvVi.setText(w.vi);
        tvVi.setTextColor(ThemeManager.fg(tvVi.getContext(), 0xFF374151));
        tvVi.setTextSize(14);
        wordCol.addView(tvVi);
        top.addView(wordCol);

        TextView btnSpeak = new TextView(this);
        btnSpeak.setText("🔊");
        btnSpeak.setTextSize(18);
        btnSpeak.setPadding(dp(6), dp(4), dp(6), dp(4));
        btnSpeak.setOnClickListener(v -> NaturalVoicePlayer.speak(this, w.en, "en"));
        top.addView(btnSpeak);

        TextView btnAi = new TextView(this);
        btnAi.setText("✨");
        btnAi.setTextSize(17);
        btnAi.setPadding(dp(5), dp(4), dp(5), dp(4));
        btnAi.setOnClickListener(v -> GeminiStudyAssistant.explainVocab(
                this, w.en, w.vi, w.ipa, "từ vựng cơ bản cho người mới", false));
        top.addView(btnAi);

        TextView btnStar = new TextView(this);
        btnStar.setText(starred ? "⭐" : "☆");
        btnStar.setTextSize(19);
        btnStar.setTextColor(ThemeManager.fg(btnStar.getContext(), starred ? 0xFFF59E0B : 0xFF9CA3AF));
        btnStar.setPadding(dp(6), dp(4), dp(6), dp(4));
        btnStar.setOnClickListener(v -> {
            VocabItem viItem = new VocabItem(w.en, w.vi, w.ipa.replace("/", ""), "");
            boolean nowStar = StarredVocabManager.toggleStar(this, viItem);
            btnStar.setText(nowStar ? "⭐" : "☆");
            btnStar.setTextColor(ThemeManager.fg(btnStar.getContext(), nowStar ? 0xFFF59E0B : 0xFF9CA3AF));
            Toast.makeText(this, nowStar ? "⭐ Đã ghim \"" + w.en + "\" lên màn hình khóa!" : "Đã bỏ sao \"" + w.en + "\"",
                    Toast.LENGTH_SHORT).show();
        });
        top.addView(btnStar);

        TextView btnDone = new TextView(this);
        btnDone.setText(learned ? "✓ Thuộc" : "Chưa thuộc");
        btnDone.setTextSize(11);
        btnDone.setTypeface(null, Typeface.BOLD);
        btnDone.setTextColor(ThemeManager.fg(btnDone.getContext(), learned ? 0xFF059669 : 0xFF6B7280));
        btnDone.setBackgroundResource(learned ? R.drawable.bg_badge_green : R.drawable.bg_badge_gray);
        btnDone.setPadding(dp(8), dp(4), dp(8), dp(4));
        btnDone.setOnClickListener(v -> {
            BeginnerProgressManager.toggleBasicWordLearned(this, w.en);
            renderTopicChips();
            renderContent();
        });
        top.addView(btnDone);

        box.addView(top);

        // Simple example sentence box
        if (!w.exEn.isEmpty()) {
            TextView tvEx = new TextView(this);
            tvEx.setText("💬 " + w.exEn + "  🔊\n↳ " + w.exVi);
            tvEx.setTextColor(ThemeManager.fg(tvEx.getContext(), 0xFF1E3A8A));
            tvEx.setTextSize(12);
            tvEx.setBackgroundColor(ThemeManager.bg(tvEx.getContext(), 0xFFEEF2FF));
            tvEx.setPadding(dp(10), dp(7), dp(10), dp(7));
            LinearLayout.LayoutParams lpEx = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lpEx.topMargin = dp(8);
            tvEx.setLayoutParams(lpEx);
            tvEx.setOnClickListener(v -> NaturalVoicePlayer.speak(this, w.exEn, "en", 0.92f));
            box.addView(tvEx);
        }

        card.addView(box);
        return card;
    }

    // ==================== QUICK TOPIC QUIZ ====================

    private void startTopicQuiz() {
        if (topics.isEmpty()) return;
        BeginnerDataRepository.VocabTopic topic = topics.get(selectedTopicIdx);
        quizWords = new ArrayList<>(topic.words);
        Collections.shuffle(quizWords);
        if (quizWords.size() > 10) {
            quizWords = new ArrayList<>(quizWords.subList(0, 10));
        }
        quizIndex = 0;
        quizCorrect = 0;
    }

    private void renderQuiz(BeginnerDataRepository.VocabTopic topic) {
        if (quizIndex >= quizWords.size()) {
            CardView doneCard = makeCard(0xFFECFDF5);
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setGravity(Gravity.CENTER);
            box.setPadding(dp(20), dp(24), dp(20), dp(24));

            TextView tvTitle = new TextView(this);
            tvTitle.setText("🎉 Hoàn thành ôn tập " + topic.title + "!");
            tvTitle.setTextSize(18);
            tvTitle.setTypeface(null, Typeface.BOLD);
            tvTitle.setTextColor(ThemeManager.fg(tvTitle.getContext(), 0xFF065F46));
            box.addView(tvTitle);

            TextView tvScore = new TextView(this);
            tvScore.setText("Đúng " + quizCorrect + " / " + quizWords.size() + " câu • Các từ đúng đã được tự động đánh dấu Đã thuộc ✓");
            tvScore.setTextSize(13);
            tvScore.setTextColor(ThemeManager.fg(tvScore.getContext(), 0xFF047857));
            tvScore.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lpS = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lpS.topMargin = dp(8);
            tvScore.setLayoutParams(lpS);
            box.addView(tvScore);

            Button btnAgain = new Button(this);
            btnAgain.setText("🔄 Ôn thêm 10 từ khác");
            btnAgain.setAllCaps(false);
            LinearLayout.LayoutParams lpB = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lpB.topMargin = dp(14);
            btnAgain.setLayoutParams(lpB);
            btnAgain.setOnClickListener(v -> {
                startTopicQuiz();
                renderContent();
            });
            box.addView(btnAgain);

            doneCard.addView(box);
            layoutTopicContent.addView(doneCard);
            return;
        }

        BeginnerDataRepository.BasicWord current = quizWords.get(quizIndex);
        NaturalVoicePlayer.speak(this, current.en, "en");

        CardView qCard = makeCard(0xFFFFFFFF);
        LinearLayout qBox = new LinearLayout(this);
        qBox.setOrientation(LinearLayout.VERTICAL);
        qBox.setPadding(dp(18), dp(18), dp(18), dp(18));

        TextView tvStep = new TextView(this);
        tvStep.setText("Câu " + (quizIndex + 1) + " / " + quizWords.size() + " • " + topic.title);
        tvStep.setTextSize(12);
        tvStep.setTextColor(ThemeManager.fg(tvStep.getContext(), 0xFF6B7280));
        qBox.addView(tvStep);

        TextView tvWord = new TextView(this);
        tvWord.setText(current.en + "  🔊");
        tvWord.setTextSize(26);
        tvWord.setTypeface(null, Typeface.BOLD);
        tvWord.setTextColor(ThemeManager.fg(tvWord.getContext(), 0xFF111827));
        LinearLayout.LayoutParams lpW = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpW.topMargin = dp(8);
        tvWord.setLayoutParams(lpW);
        tvWord.setOnClickListener(v -> NaturalVoicePlayer.speak(this, current.en, "en"));
        qBox.addView(tvWord);

        TextView tvIpa = new TextView(this);
        tvIpa.setText(current.ipa);
        tvIpa.setTextSize(14);
        tvIpa.setTextColor(ThemeManager.fg(tvIpa.getContext(), 0xFF2563EB));
        qBox.addView(tvIpa);

        qCard.addView(qBox);
        layoutTopicContent.addView(qCard);

        // Build 4 choices
        List<BeginnerDataRepository.BasicWord> pool = new ArrayList<>(topic.words);
        pool.remove(current);
        Collections.shuffle(pool);
        List<BeginnerDataRepository.BasicWord> options = new ArrayList<>();
        options.add(current);
        for (int i = 0; i < 3 && i < pool.size(); i++) options.add(pool.get(i));
        Collections.shuffle(options);

        final boolean[] answered = {false};
        for (BeginnerDataRepository.BasicWord opt : options) {
            CardView optCard = makeCard(0xFFFFFFFF);
            TextView tvOpt = new TextView(this);
            tvOpt.setText(opt.vi);
            tvOpt.setTextSize(15);
            tvOpt.setTextColor(ThemeManager.fg(tvOpt.getContext(), 0xFF1F2937));
            tvOpt.setPadding(dp(16), dp(15), dp(16), dp(15));
            optCard.addView(tvOpt);

            optCard.setOnClickListener(v -> {
                if (answered[0]) return;
                answered[0] = true;
                if (opt.en.equals(current.en)) {
                    quizCorrect++;
                    optCard.setCardBackgroundColor(ThemeManager.bg(optCard.getContext(), 0xFFD1FAE5));
                    tvOpt.setTextColor(ThemeManager.fg(tvOpt.getContext(), 0xFF065F46));
                    BeginnerProgressManager.markBasicWordLearned(this, current.en, true);
                    renderTopicChips();
                } else {
                    optCard.setCardBackgroundColor(ThemeManager.bg(optCard.getContext(), 0xFFFEE2E2));
                    tvOpt.setTextColor(ThemeManager.fg(tvOpt.getContext(), 0xFF991B1B));
                    Toast.makeText(this, "Đáp án đúng: " + current.vi, Toast.LENGTH_SHORT).show();
                }
                optCard.postDelayed(() -> {
                    quizIndex++;
                    renderContent();
                }, 750);
            });
            layoutTopicContent.addView(optCard);
        }
    }

    private CardView makeCard(int bgColor) {
        CardView card = new CardView(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(10);
        card.setLayoutParams(lp);
        card.setRadius(dp(14));
        card.setCardElevation(dp(2));
        card.setCardBackgroundColor(ThemeManager.bg(this, bgColor));
        return card;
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
