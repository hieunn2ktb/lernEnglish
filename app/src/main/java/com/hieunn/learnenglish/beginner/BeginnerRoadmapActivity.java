package com.hieunn.learnenglish.beginner;


import com.hieunn.learnenglish.ThemeManager;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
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

import java.util.List;

/**
 * 3-Stage Beginner English Learning Ecosystem Hub (from 0 to basic communication):
 * Stage 1 (Months 1-2): 44 IPA sounds + 360 basic topic words + 12 ultra-simple patterns
 * Stage 2 (After 2 months): Ultra-short shadowing + kids videos & simple songs
 * Stage 3 (After 4-6 months): English-subtitled cartoons/short movies + free beginner tools
 */
public class BeginnerRoadmapActivity extends AppCompatActivity {

    private LinearLayout container;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_beginner_roadmap);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        container = findViewById(R.id.layoutRoadmapContainer);
        renderHub();
    }

    @Override
    protected void onResume() {
        super.onResume();
        renderHub();
    }

    private void renderHub() {
        container.removeAllViews();

        int ipaCount = BeginnerProgressManager.getIpaMasteredCount(this);
        int vocabCount = BeginnerProgressManager.getBasicVocabLearnedCount(this);
        int patCount = BeginnerProgressManager.getPatternsDoneCount(this);
        int shadowCount = BeginnerProgressManager.getShadowingDoneCount(this);
        int overall = BeginnerProgressManager.getOverallPercent(this);

        // 1. Overall Hero Progress Card
        CardView hero = makeCard(0xFF1E3A8A);
        LinearLayout heroBox = new LinearLayout(this);
        heroBox.setOrientation(LinearLayout.VERTICAL);
        heroBox.setPadding(dp(16), dp(16), dp(16), dp(16));

        TextView tvHeroTitle = new TextView(this);
        tvHeroTitle.setText("Hệ Sinh Thái Học Từ Số 0 • " + overall + "%");
        tvHeroTitle.setTextColor(0xFFFFFFFF);
        tvHeroTitle.setTextSize(16);
        tvHeroTitle.setTypeface(null, Typeface.BOLD);
        heroBox.addView(tvHeroTitle);

        TextView tvHeroSub = new TextView(this);
        tvHeroSub.setText("Đi đúng thứ tự: 44 âm IPA → 360 từ cơ bản → Câu siêu đơn giản → Shadowing → Xem phim phụ đề Anh.");
        tvHeroSub.setTextColor(0xFFDBEAFE);
        tvHeroSub.setTextSize(12);
        LinearLayout.LayoutParams lpSub = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpSub.topMargin = dp(4);
        tvHeroSub.setLayoutParams(lpSub);
        heroBox.addView(tvHeroSub);

        ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        LinearLayout.LayoutParams lpPb = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(6));
        lpPb.topMargin = dp(10);
        pb.setLayoutParams(lpPb);
        pb.setMax(100);
        pb.setProgress(overall);
        pb.setProgressDrawable(ContextCompat.getDrawable(this, R.drawable.progress_bar_green));
        heroBox.addView(pb);

        // 4 Mini stats row
        LinearLayout statRow = new LinearLayout(this);
        statRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lpStats = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpStats.topMargin = dp(12);
        statRow.setLayoutParams(lpStats);

        statRow.addView(makeStatPill("IPA", ipaCount + "/44"));
        statRow.addView(makeStatPill("Từ cơ bản", vocabCount + "/360"));
        statRow.addView(makeStatPill("Mẫu câu", patCount + "/12"));
        statRow.addView(makeStatPill("Shadowing", shadowCount + "/36"));
        heroBox.addView(statRow);

        hero.addView(heroBox);
        container.addView(hero);

        // ================= STAGE 1 =================
        addStageHeader("📌 Giai đoạn 1 (Tháng 1–2): Nền tảng từ con số 0",
                "Đừng vội nghe phim hay học ngữ pháp khó! Hãy làm chắc 3 bước này trước.", 0xFF1D4ED8);

        addModuleCard(
                "1", 0xFF2563EB, 0xFFDBEAFE,
                "🔤 Học phát âm — 44 âm IPA",
                "Xem khẩu hình miệng, luyện trước gương, ghi âm lại giọng mình để so sánh & chấm phát âm.",
                ipaCount + " / 44 âm",
                ipaCount * 100 / 44,
                () -> startActivity(new Intent(this, BeginnerIpaActivity.class))
        );

        addModuleCard(
                "2", 0xFF059669, 0xFFD1FAE5,
                "📦 Từ vựng theo 12 chủ đề cơ bản",
                "Màu sắc, số đếm, gia đình, đồ vật, thức ăn, nghề nghiệp… Mục tiêu 300–500 từ trong 2 tháng đầu.",
                vocabCount + " / 360 từ",
                vocabCount * 100 / 360,
                () -> startActivity(new Intent(this, BeginnerTopicVocabActivity.class))
        );

        addModuleCard(
                "3", 0xFFD97706, 0xFFFEF3C7,
                "🧩 Cấu trúc câu cực kỳ đơn giản",
                "Chỉ tập trung I am…, This is…, I have…, I like…, Can I…? + bài tập ghép câu tương tác.",
                patCount + " / 12 mẫu",
                patCount * 100 / 12,
                () -> startActivity(new Intent(this, BeginnerPatternsActivity.class))
        );

        // ================= STAGE 2 =================
        addStageHeader("📌 Giai đoạn 2 (Sau 2 tháng): Nghe & Nói đơn giản",
                "Lúc này bạn mới bắt đầu nghe câu ngắn, nhại lại (Shadowing) và tự nói những câu vừa học!", 0xFF7C3AED);

        addModuleCard(
                "🎙️", 0xFF7C3AED, 0xFFEDE9FE,
                "Shadowing câu cực ngắn (3–6 từ)",
                "Nghe giọng chậm/chuẩn → Ghi âm nhại lại theo nhịp → So sánh giọng & chấm độ khớp.",
                shadowCount + " / 36 câu",
                shadowCount * 100 / 36,
                () -> startActivity(new Intent(this, BeginnerShadowingActivity.class))
        );

        BeginnerDataRepository.PatternsAndStagesBundle bundle = BeginnerDataRepository.getPatternsAndStages(this);
        addResourceSection("🎵 Video trẻ em & Bài hát đơn giản", bundle.stage2Resources, true);

        // ================= STAGE 3 =================
        addStageHeader("📌 Giai đoạn 3 (Sau 4–6 tháng): Xem phim phụ đề tiếng Anh",
                "Bắt đầu từ phim hoạt hình & phim ngắn 5–10 phút có phụ đề tiếng Anh (không phải phim dài 2 tiếng).", 0xFFDB2777);

        addTipCard("🎬 Cách xem phim hiệu quả trong 3 bước:\n"
                + "• Lần 1: Xem không phụ đề (hoặc lướt qua) để đoán bối cảnh.\n"
                + "• Lần 2: Bật phụ đề tiếng Anh, dừng lại ở câu hay.\n"
                + "• Lần 3: Nhại lại 3–5 câu ngắn của nhân vật cho giống ngữ điệu.");

        addResourceSection("🎬 Phim hoạt hình & Phim ngắn gợi ý", bundle.stage3Movies, true);

        // ================= FREE TOOLS =================
        addStageHeader("🛠️ Công cụ miễn phí phù hợp cho người từ 0",
                "Kết hợp dùng 5–10 phút mỗi ngày cùng app để duy trì thói quen đều đặn.", 0xFF0F766E);

        addResourceSection("✨ Mở nhanh công cụ miễn phí", bundle.freeTools, false);
    }

    private LinearLayout makeStatPill(String label, String value) {
        LinearLayout pill = new LinearLayout(this);
        pill.setOrientation(LinearLayout.VERTICAL);
        pill.setGravity(Gravity.CENTER);
        pill.setBackgroundColor(0x28FFFFFF);
        pill.setPadding(dp(6), dp(6), dp(6), dp(6));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.leftMargin = dp(3);
        lp.rightMargin = dp(3);
        pill.setLayoutParams(lp);

        TextView tvVal = new TextView(this);
        tvVal.setText(value);
        tvVal.setTextColor(0xFFFFFFFF);
        tvVal.setTextSize(13);
        tvVal.setTypeface(null, Typeface.BOLD);
        pill.addView(tvVal);

        TextView tvLbl = new TextView(this);
        tvLbl.setText(label);
        tvLbl.setTextColor(0xFFDBEAFE);
        tvLbl.setTextSize(10);
        pill.addView(tvLbl);
        return pill;
    }

    private void addStageHeader(String title, String desc, int accentColor) {
        TextView tvTitle = new TextView(this);
        tvTitle.setText(title);
        tvTitle.setTextColor(accentColor);
        tvTitle.setTextSize(15);
        tvTitle.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        tvTitle.setLayoutParams(lp);
        container.addView(tvTitle);

        TextView tvDesc = new TextView(this);
        tvDesc.setText(desc);
        tvDesc.setTextColor(ThemeManager.fg(tvDesc.getContext(), 0xFF4B5563));
        tvDesc.setTextSize(12);
        LinearLayout.LayoutParams lpD = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpD.topMargin = dp(2);
        lpD.bottomMargin = dp(8);
        tvDesc.setLayoutParams(lpD);
        container.addView(tvDesc);
    }

    private void addModuleCard(String badgeText, int accentColor, int badgeBgColor,
                               String title, String subtitle, String countText, int percent,
                               Runnable onClick) {
        CardView card = makeCard(0xFFFFFFFF);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(14), dp(14), dp(14));

        TextView badge = new TextView(this);
        LinearLayout.LayoutParams lpB = new LinearLayout.LayoutParams(dp(44), dp(44));
        badge.setLayoutParams(lpB);
        badge.setGravity(Gravity.CENTER);
        badge.setText(badgeText);
        badge.setTextSize(16);
        badge.setTypeface(null, Typeface.BOLD);
        badge.setTextColor(accentColor);
        badge.setBackgroundColor(badgeBgColor);
        row.addView(badge);

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lpInfo = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lpInfo.leftMargin = dp(12);
        info.setLayoutParams(lpInfo);

        TextView tvTitle = new TextView(this);
        tvTitle.setText(title);
        tvTitle.setTextColor(ThemeManager.fg(tvTitle.getContext(), 0xFF111827));
        tvTitle.setTextSize(15);
        tvTitle.setTypeface(null, Typeface.BOLD);
        info.addView(tvTitle);

        TextView tvSub = new TextView(this);
        tvSub.setText(subtitle);
        tvSub.setTextColor(ThemeManager.fg(tvSub.getContext(), 0xFF6B7280));
        tvSub.setTextSize(12);
        LinearLayout.LayoutParams lpSub = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpSub.topMargin = dp(3);
        tvSub.setLayoutParams(lpSub);
        info.addView(tvSub);

        LinearLayout metaRow = new LinearLayout(this);
        metaRow.setOrientation(LinearLayout.HORIZONTAL);
        metaRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lpMeta = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpMeta.topMargin = dp(6);
        metaRow.setLayoutParams(lpMeta);

        TextView tvCount = new TextView(this);
        tvCount.setText(countText + " (" + percent + "%)");
        tvCount.setTextColor(ThemeManager.fg(tvCount.getContext(), percent >= 100 ? 0xFF059669 : accentColor));
        tvCount.setTextSize(12);
        tvCount.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams lpC = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tvCount.setLayoutParams(lpC);
        metaRow.addView(tvCount);

        TextView tvGo = new TextView(this);
        tvGo.setText("Vào học →");
        tvGo.setTextColor(accentColor);
        tvGo.setTextSize(12);
        tvGo.setTypeface(null, Typeface.BOLD);
        metaRow.addView(tvGo);

        info.addView(metaRow);

        ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        LinearLayout.LayoutParams lpPb = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(4));
        lpPb.topMargin = dp(5);
        pb.setLayoutParams(lpPb);
        pb.setMax(100);
        pb.setProgress(percent);
        pb.setProgressDrawable(ContextCompat.getDrawable(this,
                percent >= 100 ? R.drawable.progress_bar_green : R.drawable.progress_bar_blue));
        info.addView(pb);

        row.addView(info);
        card.addView(row);
        card.setOnClickListener(v -> onClick.run());
        container.addView(card);
    }

    private void addTipCard(String text) {
        CardView card = makeCard(0xFFFDF2F8);
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(0xFF9D174D);
        tv.setTextSize(12);
        tv.setPadding(dp(14), dp(12), dp(14), dp(12));
        card.addView(tv);
        container.addView(card);
    }

    private void addResourceSection(String header, List<BeginnerDataRepository.ResourceItem> items, boolean withCheck) {
        if (items == null || items.isEmpty()) return;
        CardView card = makeCard(0xFFFFFFFF);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(14), dp(12), dp(14), dp(8));

        TextView tvH = new TextView(this);
        tvH.setText(header);
        tvH.setTextColor(ThemeManager.fg(tvH.getContext(), 0xFF1F2937));
        tvH.setTextSize(14);
        tvH.setTypeface(null, Typeface.BOLD);
        box.addView(tvH);

        for (BeginnerDataRepository.ResourceItem item : items) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(10), 0, dp(10));

            TextView tvIcon = new TextView(this);
            tvIcon.setText(item.icon);
            tvIcon.setTextSize(22);
            row.addView(tvIcon);

            LinearLayout txt = new LinearLayout(this);
            txt.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams lpT = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            lpT.leftMargin = dp(10);
            lpT.rightMargin = dp(8);
            txt.setLayoutParams(lpT);

            TextView tvTitle = new TextView(this);
            tvTitle.setText(item.title);
            tvTitle.setTextColor(ThemeManager.fg(tvTitle.getContext(), 0xFF111827));
            tvTitle.setTextSize(14);
            tvTitle.setTypeface(null, Typeface.BOLD);
            txt.addView(tvTitle);

            TextView tvDesc = new TextView(this);
            tvDesc.setText(item.desc);
            tvDesc.setTextColor(ThemeManager.fg(tvDesc.getContext(), 0xFF6B7280));
            tvDesc.setTextSize(12);
            txt.addView(tvDesc);
            row.addView(txt);

            if (withCheck) {
                boolean done = BeginnerProgressManager.isMilestoneDone(this, item.id);
                TextView btnCheck = new TextView(this);
                btnCheck.setText(done ? "✓ Đã xem" : "Đánh dấu");
                btnCheck.setTextSize(11);
                btnCheck.setTypeface(null, Typeface.BOLD);
                btnCheck.setTextColor(ThemeManager.fg(btnCheck.getContext(), done ? 0xFF059669 : 0xFF6B7280));
                btnCheck.setBackgroundResource(done ? R.drawable.bg_badge_green : R.drawable.bg_badge_gray);
                btnCheck.setPadding(dp(8), dp(5), dp(8), dp(5));
                btnCheck.setOnClickListener(v -> {
                    BeginnerProgressManager.toggleMilestoneDone(this, item.id);
                    renderHub();
                });
                row.addView(btnCheck);
            } else {
                TextView tvOpen = new TextView(this);
                tvOpen.setText("Mở ↗");
                tvOpen.setTextSize(12);
                tvOpen.setTypeface(null, Typeface.BOLD);
                tvOpen.setTextColor(ThemeManager.fg(tvOpen.getContext(), 0xFF2563EB));
                row.addView(tvOpen);
            }

            row.setOnClickListener(v -> openUrl(item.url));
            box.addView(row);
        }

        card.addView(box);
        container.addView(card);
    }

    private void openUrl(String url) {
        if (url == null || url.trim().isEmpty()) return;
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            Toast.makeText(this, "Không thể mở liên kết: " + url, Toast.LENGTH_SHORT).show();
        }
    }

    private CardView makeCard(int bgColor) {
        CardView card = new CardView(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(10);
        card.setLayoutParams(lp);
        card.setRadius(dp(16));
        card.setCardElevation(dp(2));
        card.setCardBackgroundColor(ThemeManager.bg(this, bgColor));
        return card;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}
