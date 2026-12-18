package com.hieunn.learnenglish;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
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
import androidx.core.view.WindowInsetsCompat;

import com.hieunn.learnenglish.ai.GeminiConfig;
import com.hieunn.learnenglish.ai.GeminiQuotaTracker;
import com.hieunn.learnenglish.ai.NaturalVoicePlayer;
import com.hieunn.learnenglish.beginner.BeginnerIpaActivity;
import com.hieunn.learnenglish.beginner.BeginnerPatternsActivity;
import com.hieunn.learnenglish.beginner.BeginnerProgressManager;
import com.hieunn.learnenglish.beginner.BeginnerRoadmapActivity;
import com.hieunn.learnenglish.beginner.BeginnerTopicVocabActivity;
import com.hieunn.learnenglish.db.AppDatabase;
import com.hieunn.learnenglish.db.DatabaseSeeder;
import com.hieunn.learnenglish.db.LessonEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class MainActivity extends AppCompatActivity {

    public static final int SUBTAB_VOCAB = 0;
    public static final int SUBTAB_GRAMMAR = 1;
    public static final int SUBTAB_KANJI = 2;

    private boolean isJapaneseTab = false;
    private int japaneseSubTab = SUBTAB_VOCAB;
    private TextView tvHeaderTitle;
    private TextView tabEnglish;
    private TextView tabJapanese;
    private View layoutJapaneseSubTabs;
    private TextView subTabVocab;
    private TextView subTabGrammar;
    private TextView subTabKanji;
    private Button btnCreateLesson;
    private Button btnLearnAll;
    private TextView btnStarredLockScreen;
    private TextView btnDailySentenceLockScreen;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {
            isJapaneseTab = savedInstanceState.getBoolean("is_japanese_tab", false);
            japaneseSubTab = savedInstanceState.getInt("japanese_sub_tab", SUBTAB_VOCAB);
        }
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_main);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        // Chèn dữ liệu mẫu tiếng Anh và 50 bài tiếng Nhật từ PDF khi app chạy lần đầu
        DatabaseSeeder.seedIfNeeded(this);

        tvHeaderTitle = findViewById(R.id.tvHeaderTitle);
        tabEnglish = findViewById(R.id.tabEnglish);
        tabJapanese = findViewById(R.id.tabJapanese);
        layoutJapaneseSubTabs = findViewById(R.id.layoutJapaneseSubTabs);
        subTabVocab = findViewById(R.id.subTabVocab);
        subTabGrammar = findViewById(R.id.subTabGrammar);
        subTabKanji = findViewById(R.id.subTabKanji);
        btnCreateLesson = findViewById(R.id.btnCreateLesson);
        btnLearnAll = findViewById(R.id.btnLearnAll);

        tabEnglish.setOnClickListener(v -> switchTab(false));
        tabJapanese.setOnClickListener(v -> switchTab(true));

        if (subTabVocab != null) subTabVocab.setOnClickListener(v -> switchJapaneseSubTab(SUBTAB_VOCAB));
        if (subTabGrammar != null) subTabGrammar.setOnClickListener(v -> switchJapaneseSubTab(SUBTAB_GRAMMAR));
        if (subTabKanji != null) subTabKanji.setOnClickListener(v -> switchJapaneseSubTab(SUBTAB_KANJI));

        // Nút tạo bài học mới
        btnCreateLesson.setOnClickListener(v -> {
            startActivity(new Intent(this, CreateLessonActivity.class));
        });

        if (btnLearnAll != null) {
            btnLearnAll.setOnClickListener(v -> {
                showSelectLessonsDialog();
            });
        }

        // Luyện Nói & Luyện Viết với AI Gemini
        View btnAiSpeaking = findViewById(R.id.btnAiSpeaking);
        if (btnAiSpeaking != null) {
            btnAiSpeaking.setOnClickListener(v -> {
                Intent intent = new Intent(this, AiSpeakingActivity.class);
                intent.putExtra(AiSpeakingActivity.EXTRA_LANGUAGE, isJapaneseTab ? "ja" : "en");
                startActivity(intent);
            });
        }

        View btnAiWriting = findViewById(R.id.btnAiWriting);
        if (btnAiWriting != null) {
            btnAiWriting.setOnClickListener(v -> {
                Intent intent = new Intent(this, AiWritingActivity.class);
                intent.putExtra(AiWritingActivity.EXTRA_LANGUAGE, isJapaneseTab ? "ja" : "en");
                startActivity(intent);
            });
        }

        View btnAiListening = findViewById(R.id.btnAiListening);
        if (btnAiListening != null) {
            btnAiListening.setOnClickListener(v -> {
                Intent intent = new Intent(this, AiListeningActivity.class);
                intent.putExtra(AiListeningActivity.EXTRA_LANGUAGE, isJapaneseTab ? "ja" : "en");
                startActivity(intent);
            });
        }

        View btnAiSettings = findViewById(R.id.btnAiSettings);
        if (btnAiSettings != null) {
            btnAiSettings.setOnClickListener(v -> GeminiConfig.showSettingsDialog(this, null));
            btnAiSettings.setOnLongClickListener(v -> {
                GeminiQuotaTracker.showQuotaDialog(this);
                return true;
            });
        }

        btnStarredLockScreen = findViewById(R.id.btnStarredLockScreen);
        if (btnStarredLockScreen != null) {
            btnStarredLockScreen.setOnClickListener(v ->
                    StarredVocabManager.showManagerDialog(this, () -> {
                        updateStarredBadge();
                        refreshDailySentenceUi();
                    }));
        }

        btnDailySentenceLockScreen = findViewById(R.id.btnDailySentenceLockScreen);
        if (btnDailySentenceLockScreen != null) {
            btnDailySentenceLockScreen.setOnClickListener(v ->
                    DailySentenceManager.showDialog(this, this::refreshDailySentenceUi));
        }

        updateStarredBadge();
        if (DailySentenceManager.isLockScreenEnabled(this)
                && !LockScreenVocabHelper.hasNotificationPermission(this)
                && DailySentenceManager.shouldAskPermissionOnLaunch(this)) {
            LockScreenVocabHelper.requestPermissionIfNeeded(this);
        }
        LockScreenVocabHelper.refreshLockScreenCard(this);
        DailySentenceManager.upgradeTodayWithAiIfNeeded(this, (sentence, byAi) -> {
            if (byAi && !isFinishing()) {
                refreshDailySentenceUi();
            }
        });

        updateTabUI();
        loadLessons();

        if (getIntent() != null && getIntent().getBooleanExtra(LockScreenVocabHelper.EXTRA_OPEN_DAILY_SENTENCE, false)) {
            getIntent().removeExtra(LockScreenVocabHelper.EXTRA_OPEN_DAILY_SENTENCE);
            DailySentenceManager.showDialog(this, this::refreshDailySentenceUi);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && intent.getBooleanExtra(LockScreenVocabHelper.EXTRA_OPEN_DAILY_SENTENCE, false)) {
            intent.removeExtra(LockScreenVocabHelper.EXTRA_OPEN_DAILY_SENTENCE);
            DailySentenceManager.showDialog(this, this::refreshDailySentenceUi);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean("is_japanese_tab", isJapaneseTab);
        outState.putInt("japanese_sub_tab", japaneseSubTab);
    }

    @Override
    protected void onDestroy() {
        NaturalVoicePlayer.stop();
        super.onDestroy();
    }

    private void switchTab(boolean toJapanese) {
        if (isJapaneseTab == toJapanese) return;
        isJapaneseTab = toJapanese;
        updateTabUI();
        loadLessons();
    }

    private void switchJapaneseSubTab(int subTab) {
        if (japaneseSubTab == subTab) return;
        japaneseSubTab = subTab;
        updateSubTabUI();
        loadLessons();
    }

    private void updateSubTabUI() {
        if (subTabVocab == null || subTabGrammar == null || subTabKanji == null) return;

        int activeBg = R.drawable.bg_tab_active_red;
        int activeText = 0xFFFFFFFF;
        int inactiveText = ThemeManager.fg(this, 0xFF4B5563);

        subTabVocab.setBackgroundColor(0);
        subTabVocab.setTextColor(inactiveText);
        subTabGrammar.setBackgroundColor(0);
        subTabGrammar.setTextColor(inactiveText);
        subTabKanji.setBackgroundColor(0);
        subTabKanji.setTextColor(inactiveText);

        if (japaneseSubTab == SUBTAB_VOCAB) {
            subTabVocab.setBackgroundResource(activeBg);
            subTabVocab.setTextColor(activeText);

            if (tvHeaderTitle != null) tvHeaderTitle.setText("Tiếng Nhật Minna (Từ vựng)");
            if (btnLearnAll != null) {
                btnLearnAll.setVisibility(View.VISIBLE);
                btnLearnAll.setText("Ôn tập từ");
            }
        } else if (japaneseSubTab == SUBTAB_GRAMMAR) {
            subTabGrammar.setBackgroundResource(activeBg);
            subTabGrammar.setTextColor(activeText);

            if (tvHeaderTitle != null) tvHeaderTitle.setText("Ngữ pháp Minna (50 bài)");
            if (btnLearnAll != null) {
                btnLearnAll.setVisibility(View.GONE);
            }
        } else {
            subTabKanji.setBackgroundResource(activeBg);
            subTabKanji.setTextColor(activeText);

            if (tvHeaderTitle != null) tvHeaderTitle.setText("Chữ Hán Kanji (20 bài)");
            if (btnLearnAll != null) {
                btnLearnAll.setVisibility(View.GONE);
            }
        }
    }

    private void updateTabUI() {
        if (!isJapaneseTab) {
            tabEnglish.setBackgroundResource(R.drawable.bg_tab_active_blue);
            tabEnglish.setTextColor(0xFFFFFFFF);
            tabJapanese.setBackgroundColor(0x00000000);
            tabJapanese.setTextColor(ThemeManager.fg(tabJapanese.getContext(), 0xFF4B5563));

            if (layoutJapaneseSubTabs != null) layoutJapaneseSubTabs.setVisibility(View.GONE);
            if (tvHeaderTitle != null) tvHeaderTitle.setText("Lộ Trình Tiếng Anh");
            if (btnCreateLesson != null) btnCreateLesson.setVisibility(View.VISIBLE);
            if (btnLearnAll != null) {
                btnLearnAll.setVisibility(View.VISIBLE);
                btnLearnAll.setText("Học tất cả");
            }
        } else {
            tabJapanese.setBackgroundResource(R.drawable.bg_tab_active_red);
            tabJapanese.setTextColor(0xFFFFFFFF);
            tabEnglish.setBackgroundColor(0x00000000);
            tabEnglish.setTextColor(ThemeManager.fg(tabEnglish.getContext(), 0xFF4B5563));

            if (layoutJapaneseSubTabs != null) layoutJapaneseSubTabs.setVisibility(View.VISIBLE);
            if (btnCreateLesson != null) btnCreateLesson.setVisibility(View.GONE);

            updateSubTabUI();
        }
    }

    private void showSelectLessonsDialog() {
        AppDatabase db = AppDatabase.getInstance(this);
        List<LessonEntity> allLessons = db.lessonDao().getAllLessons();
        List<LessonEntity> lessons = new ArrayList<>();
        for (LessonEntity l : allLessons) {
            if (isJapaneseTab == isJapaneseLesson(l)) {
                lessons.add(l);
            }
        }

        if (lessons.isEmpty()) {
            android.widget.Toast.makeText(this, "Chưa có bài học nào", android.widget.Toast.LENGTH_SHORT).show();
            return;
        }

        if (isJapaneseTab) {
            lessons.sort((l1, l2) -> {
                int n1 = extractLessonNumber(l1.title);
                int n2 = extractLessonNumber(l2.title);
                if (n1 > 0 && n2 > 0) return Integer.compare(n1, n2);
                if (n1 > 0) return -1;
                if (n2 > 0) return 1;
                return Integer.compare(l1.id, l2.id);
            });
        } else {
            lessons.sort((l1, l2) -> {
                int d1 = extractDayNumber(l1.title);
                int d2 = extractDayNumber(l2.title);
                if (d1 > 0 && d2 > 0) return Integer.compare(d1, d2);
                if (d1 > 0) return -1;
                if (d2 > 0) return 1;
                if (l1.title != null && l2.title != null) return l1.title.compareTo(l2.title);
                return 0;
            });
        }

        String[] lessonTitles = new String[lessons.size()];
        boolean[] checkedItems = new boolean[lessons.size()];

        for (int i = 0; i < lessons.size(); i++) {
            lessonTitles[i] = lessons.get(i).title;
            checkedItems[i] = true; // Mặc định chọn tất cả
        }

        String dialogTitle = isJapaneseTab ? "Chọn các bài tiếng Nhật muốn học" : "Chọn các bài muốn học";

        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle(dialogTitle)
                .setMultiChoiceItems(lessonTitles, checkedItems, (dialogInterface, which, isChecked) -> {
                    checkedItems[which] = isChecked;
                })
                .setPositiveButton("Bắt đầu", (dialogInterface, which) -> {
                    java.util.ArrayList<Integer> selectedIds = new java.util.ArrayList<>();
                    for (int i = 0; i < checkedItems.length; i++) {
                        if (checkedItems[i]) {
                            selectedIds.add(lessons.get(i).id);
                        }
                    }
                    if (!selectedIds.isEmpty()) {
                        Intent intent = new Intent(this, LearnVocabActivity.class);
                        intent.putIntegerArrayListExtra("selectedLessonIds", selectedIds);
                        startActivity(intent);
                    } else {
                        android.widget.Toast.makeText(this, "Vui lòng chọn ít nhất 1 bài", android.widget.Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Hủy", null)
                .setNeutralButton("Chọn/Bỏ tất cả", null);

        AlertDialog dialog = builder.create();
        dialog.setOnShowListener(dialogInterface -> {
            Button neutralBtn = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
            neutralBtn.setOnClickListener(v -> {
                boolean isAllChecked = true;
                for (boolean b : checkedItems) {
                    if (!b) {
                        isAllChecked = false;
                        break;
                    }
                }

                boolean newState = !isAllChecked;
                for (int i = 0; i < checkedItems.length; i++) {
                    checkedItems[i] = newState;
                    dialog.getListView().setItemChecked(i, newState);
                }
            });
        });

        dialog.show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadLessons();
        updateStarredBadge();
        LockScreenVocabHelper.refreshLockScreenCard(this);
        DailySentenceManager.upgradeTodayWithAiIfNeeded(this, (sentence, byAi) -> {
            if (byAi && !isFinishing()) {
                refreshDailySentenceUi();
            }
        });
    }

    private void refreshDailySentenceUi() {
        updateStarredBadge();
        if (!isJapaneseTab) {
            loadLessons();
        }
    }

    private void updateStarredBadge() {
        if (btnStarredLockScreen != null) {
            int count = StarredVocabManager.getAll(this).size();
            btnStarredLockScreen.setText("⭐ Từ gắn sao (" + count + ")");
        }
        if (btnDailySentenceLockScreen != null) {
            boolean enabled = DailySentenceManager.isLockScreenEnabled(this);
            btnDailySentenceLockScreen.setText(enabled ? "🗣️ Câu hôm nay" : "🗣️ Câu hôm nay (Tắt)");
            btnDailySentenceLockScreen.setTextColor(ThemeManager.fg(btnDailySentenceLockScreen.getContext(), enabled ? 0xFF2563EB : 0xFF6B7280));
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == LockScreenVocabHelper.REQ_POST_NOTIFICATIONS) {
            LockScreenVocabHelper.refreshLockScreenCard(this);
        }
    }

    private void loadLessons() {
        LinearLayout layoutLessons = findViewById(R.id.layoutLessons);
        layoutLessons.removeAllViews();

        if (isJapaneseTab) {
            if (japaneseSubTab == SUBTAB_GRAMMAR) {
                loadJapaneseGrammarLessons(layoutLessons);
                return;
            } else if (japaneseSubTab == SUBTAB_KANJI) {
                loadKanjiLessons(layoutLessons);
                return;
            }
        } else {
            addDailySentenceCard(layoutLessons);
            addBeginnerEcosystemCard(layoutLessons);
        }

        AppDatabase db = AppDatabase.getInstance(this);
        List<LessonEntity> allLessons = db.lessonDao().getAllLessons();
        List<LessonEntity> lessons = new ArrayList<>();
        for (LessonEntity l : allLessons) {
            if (isJapaneseTab == isJapaneseLesson(l)) {
                lessons.add(l);
            }
        }

        if (isJapaneseTab) {
            lessons.sort((l1, l2) -> {
                int n1 = extractLessonNumber(l1.title);
                int n2 = extractLessonNumber(l2.title);
                if (n1 > 0 && n2 > 0) return Integer.compare(n1, n2);
                if (n1 > 0) return -1;
                if (n2 > 0) return 1;
                return Integer.compare(l1.id, l2.id);
            });
        } else {
            lessons.sort((l1, l2) -> {
                int d1 = extractDayNumber(l1.title);
                int d2 = extractDayNumber(l2.title);
                if (d1 > 0 && d2 > 0) return Integer.compare(d1, d2);
                if (d1 > 0) return -1;
                if (d2 > 0) return 1;
                if (l1.title != null && l2.title != null) return l1.title.compareTo(l2.title);
                return 0;
            });
        }

        for (int i = 0; i < lessons.size(); i++) {
            LessonEntity lesson = lessons.get(i);

            CardView card = new CardView(this);
            LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            cardParams.bottomMargin = dpToPx(12);
            card.setLayoutParams(cardParams);
            card.setRadius(dpToPx(16));
            card.setCardElevation(dpToPx(3));
            card.setCardBackgroundColor(ThemeManager.bg(card.getContext(), 0xFFFFFFFF));

            LinearLayout innerLayout = new LinearLayout(this);
            innerLayout.setOrientation(LinearLayout.HORIZONTAL);
            innerLayout.setGravity(Gravity.CENTER_VERTICAL);
            innerLayout.setPadding(dpToPx(16), dpToPx(16), dpToPx(16), dpToPx(16));

            // Badge số thứ tự
            TextView badge = new TextView(this);
            LinearLayout.LayoutParams badgeParams = new LinearLayout.LayoutParams(dpToPx(44), dpToPx(44));
            badge.setLayoutParams(badgeParams);
            if (isJapaneseTab) {
                badge.setBackgroundResource(R.drawable.bg_badge_red);
                int lNum = extractLessonNumber(lesson.title);
                badge.setText(String.valueOf(lNum > 0 ? lNum : (i + 1)));
                badge.setTextColor(ThemeManager.fg(badge.getContext(), 0xFFDC2626));
            } else {
                badge.setBackgroundResource(R.drawable.bg_badge_blue);
                badge.setText(String.valueOf(i + 1));
                badge.setTextColor(ThemeManager.fg(badge.getContext(), 0xFF3B82F6));
            }
            badge.setGravity(Gravity.CENTER);
            badge.setTextSize(17);
            badge.setTypeface(null, android.graphics.Typeface.BOLD);

            // Nội dung
            LinearLayout textLayout = new LinearLayout(this);
            textLayout.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1);
            textParams.leftMargin = dpToPx(12);
            textLayout.setLayoutParams(textParams);

            TextView tvTitle = new TextView(this);
            tvTitle.setText(lesson.title);
            tvTitle.setTextColor(ThemeManager.fg(tvTitle.getContext(), 0xFF1F2937));
            tvTitle.setTextSize(16);
            tvTitle.setTypeface(null, android.graphics.Typeface.BOLD);

            TextView tvDesc = new TextView(this);
            String descText = (lesson.description != null && !lesson.description.isEmpty())
                    ? lesson.description
                    : "Bài học từ vựng";
            tvDesc.setText(descText);
            tvDesc.setTextColor(ThemeManager.fg(tvDesc.getContext(), 0xFF6B7280));
            tvDesc.setTextSize(13);

            textLayout.addView(tvTitle);
            textLayout.addView(tvDesc);

            // Tiến độ và thống kê
            int percent = LessonProgressManager.getDayProgressPercent(this, lesson.id);
            int correct = LessonProgressManager.getTotalCorrect(this, lesson.id);
            int wrong = LessonProgressManager.getTotalWrong(this, lesson.id);

            TextView tvProgress = new TextView(this);
            String progressStr = "Tiến độ: " + percent + "%";
            if (correct + wrong > 0) {
                progressStr += " • Đúng: " + correct + " | Sai: " + wrong;
            }
            tvProgress.setText(progressStr);
            tvProgress.setTextSize(12);
            tvProgress.setTextColor(ThemeManager.fg(tvProgress.getContext(),
                    percent >= 100 ? 0xFF059669 : (percent > 0 ? (isJapaneseTab ? 0xFFDC2626 : 0xFF2563EB) : 0xFF9CA3AF)));
            LinearLayout.LayoutParams progressParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            progressParams.topMargin = dpToPx(4);
            tvProgress.setLayoutParams(progressParams);
            textLayout.addView(tvProgress);

            ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            LinearLayout.LayoutParams pbParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dpToPx(4));
            pbParams.topMargin = dpToPx(6);
            pb.setLayoutParams(pbParams);
            pb.setMax(100);
            pb.setProgress(percent);
            pb.setProgressDrawable(androidx.core.content.ContextCompat.getDrawable(
                    this, percent >= 100 ? R.drawable.progress_bar_green : (isJapaneseTab ? R.drawable.progress_bar_pink : R.drawable.progress_bar_blue)));
            textLayout.addView(pb);

            // Badge phần trăm bên phải
            TextView tvRightBadge = new TextView(this);
            LinearLayout.LayoutParams rightBadgeParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            rightBadgeParams.leftMargin = dpToPx(8);
            tvRightBadge.setLayoutParams(rightBadgeParams);
            tvRightBadge.setPadding(dpToPx(8), dpToPx(4), dpToPx(8), dpToPx(4));
            tvRightBadge.setTextSize(12);
            tvRightBadge.setTypeface(null, android.graphics.Typeface.BOLD);
            if (percent >= 100) {
                tvRightBadge.setText("100% ✓");
                tvRightBadge.setBackgroundResource(R.drawable.bg_badge_green);
                tvRightBadge.setTextColor(ThemeManager.fg(tvRightBadge.getContext(), 0xFF065F46));
            } else if (percent > 0) {
                tvRightBadge.setText(percent + "%");
                if (isJapaneseTab) {
                    tvRightBadge.setBackgroundResource(R.drawable.bg_badge_red);
                    tvRightBadge.setTextColor(ThemeManager.fg(tvRightBadge.getContext(), 0xFFDC2626));
                } else {
                    tvRightBadge.setBackgroundResource(R.drawable.bg_badge_blue);
                    tvRightBadge.setTextColor(ThemeManager.fg(tvRightBadge.getContext(), 0xFF2563EB));
                }
            } else {
                tvRightBadge.setText("0%");
                tvRightBadge.setBackgroundResource(R.drawable.bg_badge_gray);
                tvRightBadge.setTextColor(ThemeManager.fg(tvRightBadge.getContext(), 0xFF6B7280));
            }

            innerLayout.addView(badge);
            innerLayout.addView(textLayout);
            innerLayout.addView(tvRightBadge);
            card.addView(innerLayout);

            // Bấm để vào học
            card.setOnClickListener(v -> {
                if (isJapaneseTab) {
                    // Tiếng Nhật: Mở trung tâm học từ vựng bài học
                    Intent intent = new Intent(this, UnitDetailActivity.class);
                    intent.putExtra("lessonId", lesson.id);
                    startActivity(intent);
                } else {
                    // Tiếng Anh: Mở lộ trình 4 bước DayActivity
                    Intent intent = new Intent(this, DayActivity.class);
                    intent.putExtra("lessonId", lesson.id);
                    startActivity(intent);
                }
            });

            // Nhấn giữ để xóa / đặt lại
            card.setOnLongClickListener(v -> {
                new AlertDialog.Builder(this)
                        .setTitle(isJapaneseTab ? "Tùy chọn bài học" : "Xóa bài học")
                        .setMessage(isJapaneseTab
                                ? "Bạn muốn đặt lại tiến độ học cho \"" + lesson.title + "\"?"
                                : "Bạn có chắc muốn xóa \"" + lesson.title + "\"?\nTất cả từ vựng và câu hỏi sẽ bị xóa theo.")
                        .setPositiveButton(isJapaneseTab ? "Đặt lại tiến độ" : "Xóa", (dialog, which) -> {
                            if (isJapaneseTab) {
                                LessonProgressManager.resetProgress(this, lesson.id);
                                loadLessons();
                            } else {
                                LessonProgressManager.resetProgress(this, lesson.id);
                                db.vocabDao().deleteByLessonId(lesson.id);
                                db.grammarQuizDao().deleteByLessonId(lesson.id);
                                db.vocabQuizDao().deleteByLessonId(lesson.id);
                                db.lessonDao().deleteLessonById(lesson.id);
                                loadLessons();
                            }
                        })
                        .setNegativeButton("Hủy", null)
                        .show();
                return true;
            });

            layoutLessons.addView(card);
        }
    }

    public static boolean isJapaneseLesson(LessonEntity lesson) {
        if (lesson == null) return false;
        if ("ja".equalsIgnoreCase(lesson.videoUrl)) return true;
        if (lesson.title != null) {
            String lower = lesson.title.toLowerCase();
            if (lower.startsWith("bài ") || lower.contains("nihongo") || lower.contains("tiếng nhật")) {
                return true;
            }
        }
        return false;
    }

    private int dpToPx(int dp) {
        return (int) (dp * getResources().getDisplayMetrics().density);
    }

    private int extractDayNumber(String title) {
        if (title != null && title.toLowerCase().startsWith("ngày ")) {
            try {
                String numStr = title.substring(5).split(":")[0].trim();
                return Integer.parseInt(numStr);
            } catch (Exception e) {
                // Return -1 if parse fails
            }
        }
        return -1;
    }

    private int extractLessonNumber(String title) {
        if (title != null) {
            String lower = title.toLowerCase().trim();
            if (lower.startsWith("bài ")) {
                try {
                    String numStr = lower.substring(4).split("[:\\s]")[0].trim();
                    return Integer.parseInt(numStr);
                } catch (Exception e) {
                    // Return -1 if parse fails
                }
            }
        }
        return -1;
    }

    private void loadKanjiLessons(LinearLayout layoutLessons) {
        layoutLessons.removeAllViews();
        List<KanjiLesson> kanjiLessons = KanjiDataManager.getAllLessons(this);

        LayoutInflater inflater = LayoutInflater.from(this);
        for (KanjiLesson lesson : kanjiLessons) {
            View itemView = inflater.inflate(R.layout.item_kanji_lesson, layoutLessons, false);

            TextView tvBadge = itemView.findViewById(R.id.tvLessonBadge);
            TextView tvTitle = itemView.findViewById(R.id.tvLessonTitle);
            TextView tvDesc = itemView.findViewById(R.id.tvLessonDesc);
            TextView tvCountBadge = itemView.findViewById(R.id.tvCountBadge);
            LinearLayout layoutChips = itemView.findViewById(R.id.layoutKanjiChips);
            View scrollChips = itemView.findViewById(R.id.scrollKanjiChips);

            tvTitle.setText(lesson.getTitle());

            if (lesson.isTest()) {
                tvBadge.setText("TEST");
                tvBadge.setTextSize(10);
                tvDesc.setText("Kiểm tra 30 câu ôn tập tổng hợp (Bài 1 - 10)");
                tvCountBadge.setText("30 câu hỏi");
                if (scrollChips != null) scrollChips.setVisibility(View.GONE);
            } else {
                tvBadge.setText(String.valueOf(lesson.getLessonNumber()));
                tvBadge.setTextSize(17);
                tvDesc.setText(lesson.getDescription());
                tvCountBadge.setText(lesson.getTotalKanji() + " chữ");

                // Preview chips for Kanji
                if (layoutChips != null) {
                    layoutChips.removeAllViews();
                    for (KanjiItem k : lesson.getKanjis()) {
                        TextView chip = new TextView(this);
                        chip.setText(k.getKanji() + "\n" + k.getHanViet());
                        chip.setTextSize(11);
                        chip.setTypeface(null, android.graphics.Typeface.BOLD);
                        chip.setGravity(Gravity.CENTER);
                        chip.setTextColor(ThemeManager.fg(chip.getContext(), 0xFF1E293B));
                        chip.setBackgroundResource(R.drawable.bg_ime_candidate);
                        chip.setPadding(dpToPx(10), dpToPx(5), dpToPx(10), dpToPx(5));
                        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.WRAP_CONTENT,
                                LinearLayout.LayoutParams.WRAP_CONTENT);
                        lp.rightMargin = dpToPx(8);
                        chip.setLayoutParams(lp);
                        layoutChips.addView(chip);
                    }
                }
            }

            itemView.setOnClickListener(v -> {
                Intent intent = new Intent(this, KanjiDetailActivity.class);
                intent.putExtra("lessonId", lesson.getId());
                startActivity(intent);
            });

            layoutLessons.addView(itemView);
        }
    }

    private void loadJapaneseGrammarLessons(LinearLayout layoutLessons) {
        layoutLessons.removeAllViews();
        List<JapaneseGrammarLesson> grammarLessons = JapaneseGrammarDataManager.getAllLessons(this);

        LayoutInflater inflater = LayoutInflater.from(this);
        for (JapaneseGrammarLesson lesson : grammarLessons) {
            View itemView = inflater.inflate(R.layout.item_japanese_grammar_lesson, layoutLessons, false);

            TextView tvBadge = itemView.findViewById(R.id.tvGrammarBadge);
            TextView tvTitle = itemView.findViewById(R.id.tvGrammarTitle);
            TextView tvSummary = itemView.findViewById(R.id.tvGrammarSummary);

            tvBadge.setText(String.valueOf(lesson.getLessonNumber()));
            tvTitle.setText(lesson.getTitle());
            tvSummary.setText(lesson.getSummary());

            itemView.setOnClickListener(v -> {
                Intent intent = new Intent(this, JapaneseGrammarDetailActivity.class);
                intent.putExtra("lessonNumber", lesson.getLessonNumber());
                startActivity(intent);
            });

            layoutLessons.addView(itemView);
        }
    }

    private void addDailySentenceCard(LinearLayout layoutLessons) {
        DailySentenceManager.DailySentence daily = DailySentenceManager.getOrCreateTodaySync(this);
        if (daily == null || daily.english.isEmpty()) return;

        CardView card = new CardView(this);
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        cardParams.bottomMargin = dpToPx(12);
        card.setLayoutParams(cardParams);
        card.setRadius(dpToPx(16));
        card.setCardElevation(dpToPx(3));
        card.setCardBackgroundColor(ThemeManager.bg(card.getContext(), 0xFFEFF6FF));

        LinearLayout inner = new LinearLayout(this);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setPadding(dpToPx(14), dpToPx(12), dpToPx(14), dpToPx(12));

        // Header row: title + lockscreen status + speak + refresh
        LinearLayout headerRow = new LinearLayout(this);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvLabel = new TextView(this);
        String sourceTag = daily.fromAi ? " • ✨ AI" : "";
        tvLabel.setText("🗣️ Câu giao tiếp hôm nay (" + DailySentenceManager.getTodayDisplayDate() + ")" + sourceTag);
        tvLabel.setTextColor(ThemeManager.fg(tvLabel.getContext(), 0xFF1D4ED8));
        tvLabel.setTextSize(12);
        tvLabel.setTypeface(null, android.graphics.Typeface.BOLD);
        LinearLayout.LayoutParams lpLabel = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tvLabel.setLayoutParams(lpLabel);
        headerRow.addView(tvLabel);

        TextView btnSpeak = new TextView(this);
        btnSpeak.setText("🔊");
        btnSpeak.setTextSize(15);
        btnSpeak.setPadding(dpToPx(8), dpToPx(2), dpToPx(8), dpToPx(2));
        btnSpeak.setOnClickListener(v -> NaturalVoicePlayer.speak(this, daily.english, "en"));
        headerRow.addView(btnSpeak);

        // Pre-warm natural human AI voice for today's sentence so tapping speaker is instant
        NaturalVoicePlayer.prefetch(this, daily.english);

        TextView btnRefresh = new TextView(this);
        btnRefresh.setText("🔄");
        btnRefresh.setTextSize(15);
        btnRefresh.setPadding(dpToPx(6), dpToPx(2), dpToPx(4), dpToPx(2));
        btnRefresh.setOnClickListener(v -> {
            btnRefresh.setEnabled(false);
            Toast.makeText(this, "Đang tạo câu giao tiếp mới...", Toast.LENGTH_SHORT).show();
            DailySentenceManager.generateNewSentenceNow(this, (newSentence, byAi) -> {
                if (isFinishing()) return;
                btnRefresh.setEnabled(true);
                refreshDailySentenceUi();
                Toast.makeText(this,
                        byAi ? "✨ Đã tạo câu giao tiếp mới trên màn hình khóa!"
                                : "🔄 Đã đổi câu giao tiếp mới trên màn hình khóa!",
                        Toast.LENGTH_SHORT).show();
            });
        });
        headerRow.addView(btnRefresh);

        inner.addView(headerRow);

        TextView tvEnglish = new TextView(this);
        tvEnglish.setText("\"" + daily.english + "\"");
        tvEnglish.setTextColor(ThemeManager.fg(tvEnglish.getContext(), 0xFF111827));
        tvEnglish.setTextSize(16);
        tvEnglish.setTypeface(null, android.graphics.Typeface.BOLD);
        LinearLayout.LayoutParams lpEn = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpEn.topMargin = dpToPx(6);
        tvEnglish.setLayoutParams(lpEn);
        inner.addView(tvEnglish);

        TextView tvVietnamese = new TextView(this);
        tvVietnamese.setText("↳ " + daily.vietnamese);
        tvVietnamese.setTextColor(ThemeManager.fg(tvVietnamese.getContext(), 0xFF374151));
        tvVietnamese.setTextSize(13);
        LinearLayout.LayoutParams lpVi = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpVi.topMargin = dpToPx(3);
        tvVietnamese.setLayoutParams(lpVi);
        inner.addView(tvVietnamese);

        TextView tvFooter = new TextView(this);
        boolean lockOn = DailySentenceManager.isLockScreenEnabled(this);
        boolean wallpaperOn = LockScreenWallpaperHelper.isEnabled(this);
        String tipPart = !daily.tip.isEmpty() ? "💡 " + daily.tip + "\n" : "";
        String statusLine;
        if (wallpaperOn) {
            statusLine = "🖼️ Đang in thẳng lên hình nền khóa (không cần mở thông báo)";
        } else if (lockOn) {
            statusLine = "📌 Đang ghim thông báo màn hình khóa • Bấm nút bên dưới để in thẳng lên ảnh nền";
        } else {
            statusLine = "⏸ Đang tắt hiển thị màn hình khóa • Chạm để bật lại";
        }
        tvFooter.setText(tipPart + statusLine);
        tvFooter.setTextColor(ThemeManager.fg(tvFooter.getContext(), wallpaperOn ? 0xFF059669 : (lockOn ? 0xFF2563EB : 0xFF6B7280)));
        tvFooter.setTextSize(11);
        LinearLayout.LayoutParams lpFoot = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpFoot.topMargin = dpToPx(5);
        tvFooter.setLayoutParams(lpFoot);
        inner.addView(tvFooter);

        TextView btnWallpaperBanner = new TextView(this);
        btnWallpaperBanner.setText(wallpaperOn
                ? "🖼️ Tùy chỉnh chữ in trên màn hình khóa →"
                : "🖼️ In thẳng lên màn hình khóa (như xem giờ, không cần thông báo) →");
        btnWallpaperBanner.setTextColor(0xFFFFFFFF);
        btnWallpaperBanner.setTextSize(12);
        btnWallpaperBanner.setTypeface(null, android.graphics.Typeface.BOLD);
        btnWallpaperBanner.setGravity(Gravity.CENTER);
        btnWallpaperBanner.setBackgroundResource(R.drawable.bg_tab_active_blue);
        btnWallpaperBanner.setPadding(dpToPx(12), dpToPx(8), dpToPx(12), dpToPx(8));
        LinearLayout.LayoutParams lpWall = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpWall.topMargin = dpToPx(8);
        btnWallpaperBanner.setLayoutParams(lpWall);
        btnWallpaperBanner.setOnClickListener(v ->
                startActivity(new Intent(this, LockScreenWallpaperActivity.class)));
        inner.addView(btnWallpaperBanner);

        card.addView(inner);
        card.setOnClickListener(v -> DailySentenceManager.showDialog(this, this::refreshDailySentenceUi));
        layoutLessons.addView(card);
    }

    private void addBeginnerEcosystemCard(LinearLayout layoutLessons) {
        int ipa = BeginnerProgressManager.getIpaMasteredCount(this);
        int vocab = BeginnerProgressManager.getBasicVocabLearnedCount(this);
        int pat = BeginnerProgressManager.getPatternsDoneCount(this);
        int overall = BeginnerProgressManager.getOverallPercent(this);

        CardView card = new CardView(this);
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        cardParams.bottomMargin = dpToPx(12);
        card.setLayoutParams(cardParams);
        card.setRadius(dpToPx(16));
        card.setCardElevation(dpToPx(3));
        card.setCardBackgroundColor(ThemeManager.bg(card.getContext(), 0xFFECFDF5));

        LinearLayout inner = new LinearLayout(this);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setPadding(dpToPx(14), dpToPx(12), dpToPx(14), dpToPx(12));

        LinearLayout headRow = new LinearLayout(this);
        headRow.setOrientation(LinearLayout.HORIZONTAL);
        headRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvTitle = new TextView(this);
        tvTitle.setText("🌱 Hệ sinh thái Tiếng Anh từ số 0");
        tvTitle.setTextColor(ThemeManager.fg(tvTitle.getContext(), 0xFF065F46));
        tvTitle.setTextSize(15);
        tvTitle.setTypeface(null, android.graphics.Typeface.BOLD);
        tvTitle.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        headRow.addView(tvTitle);

        TextView tvPct = new TextView(this);
        tvPct.setText(overall + "% →");
        tvPct.setTextColor(ThemeManager.fg(tvPct.getContext(), 0xFF059669));
        tvPct.setTextSize(12);
        tvPct.setTypeface(null, android.graphics.Typeface.BOLD);
        tvPct.setBackgroundResource(R.drawable.bg_badge_green);
        tvPct.setPadding(dpToPx(8), dpToPx(3), dpToPx(8), dpToPx(3));
        headRow.addView(tvPct);
        inner.addView(headRow);

        TextView tvSub = new TextView(this);
        tvSub.setText("3 Giai đoạn: 44 âm IPA (ghi âm so sánh) • 360 từ cơ bản • 12 mẫu câu • Shadowing ngắn • Phim phụ đề Anh");
        tvSub.setTextColor(ThemeManager.fg(tvSub.getContext(), 0xFF047857));
        tvSub.setTextSize(12);
        LinearLayout.LayoutParams lpSub = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpSub.topMargin = dpToPx(4);
        tvSub.setLayoutParams(lpSub);
        inner.addView(tvSub);

        // 3 quick-jump shortcut pills
        LinearLayout pillRow = new LinearLayout(this);
        pillRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lpPills = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpPills.topMargin = dpToPx(8);
        pillRow.setLayoutParams(lpPills);

        pillRow.addView(makeBeginnerQuickPill("🔤 IPA " + ipa + "/44",
                () -> startActivity(new Intent(this, BeginnerIpaActivity.class))));
        pillRow.addView(makeBeginnerQuickPill("📦 Từ " + vocab + "/360",
                () -> startActivity(new Intent(this, BeginnerTopicVocabActivity.class))));
        pillRow.addView(makeBeginnerQuickPill("🧩 Câu " + pat + "/12",
                () -> startActivity(new Intent(this, BeginnerPatternsActivity.class))));
        inner.addView(pillRow);

        card.addView(inner);
        card.setOnClickListener(v -> startActivity(new Intent(this, BeginnerRoadmapActivity.class)));
        layoutLessons.addView(card);
    }

    private TextView makeBeginnerQuickPill(String text, Runnable onClick) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(11);
        tv.setTypeface(null, android.graphics.Typeface.BOLD);
        tv.setTextColor(ThemeManager.fg(tv.getContext(), 0xFF065F46));
        tv.setBackgroundColor(ThemeManager.bg(tv.getContext(), 0xFFFFFFFF));
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dpToPx(6), dpToPx(6), dpToPx(6), dpToPx(6));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.leftMargin = dpToPx(3);
        lp.rightMargin = dpToPx(3);
        tv.setLayoutParams(lp);
        tv.setOnClickListener(v -> onClick.run());
        return tv;
    }
}
