package com.hieunn.learnenglish;

import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.widget.ImageButton;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.yuyakaido.android.cardstackview.CardStackLayoutManager;
import com.yuyakaido.android.cardstackview.CardStackListener;
import com.yuyakaido.android.cardstackview.CardStackView;
import com.yuyakaido.android.cardstackview.Direction;
import com.yuyakaido.android.cardstackview.SwipeAnimationSetting;

import com.hieunn.learnenglish.ai.GeminiStudyAssistant;
import com.hieunn.learnenglish.db.AppDatabase;
import com.hieunn.learnenglish.db.VocabEntity;

import java.util.ArrayList;
import java.util.List;

public class VocabularyActivity extends AppCompatActivity {

    private int learned = 0;
    private int missed = 0;
    private int totalItems = 0;
    private CardStackLayoutManager layoutManager;

    private TextView tvProgress, tvRemaining, tvLearned, tvMissed;
    private ProgressBar progressBar;
    private ImageButton btnStarCard;
    private List<VocabItem> vocabItems = new ArrayList<>();
    private TextToSpeech tts;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_vocabulary);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        ImageButton btnBack = findViewById(R.id.btnBack);
        btnBack.setOnClickListener(v -> finish());

        tvProgress = findViewById(R.id.tvProgress);
        tvRemaining = findViewById(R.id.tvRemaining);
        tvLearned = findViewById(R.id.tvLearned);
        tvMissed = findViewById(R.id.tvMissed);
        progressBar = findViewById(R.id.progressBar);

        CardStackView cardStackView = findViewById(R.id.cardStackView);

        layoutManager = new CardStackLayoutManager(this, new CardStackListener() {
            @Override
            public void onCardDragging(Direction direction, float ratio) {
            }

            @Override
            public void onCardSwiped(Direction direction) {
                if (direction == Direction.Right)
                    learned++;
                else
                    missed++;
                updateStats();
            }

            @Override
            public void onCardRewound() {
            }

            @Override
            public void onCardCanceled() {
            }

            @Override
            public void onCardAppeared(android.view.View view, int position) {
                updateStarIcon(position);
            }

            @Override
            public void onCardDisappeared(android.view.View view, int position) {
            }
        });

        cardStackView.setLayoutManager(layoutManager);

        // Luôn load từ DB
        int lessonId = getIntent().getIntExtra("lessonId", -1);
        List<VocabItem> items = new ArrayList<>();

        if (lessonId > 0) {
            AppDatabase db = AppDatabase.getInstance(this);
            List<VocabEntity> dbItems = db.vocabDao().getVocabByLessonId(lessonId);
            for (VocabEntity e : dbItems) {
                items.add(new VocabItem(e.english, e.vietnamese, e.phonetic, e.wordType));
            }
        }

        if (items.isEmpty()) {
            Toast.makeText(this, "Chưa có từ vựng nào!", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        vocabItems = items;
        totalItems = items.size();
        updateStats();

        btnStarCard = findViewById(R.id.btnStarCard);
        if (btnStarCard != null) {
            updateStarIcon(0);
            btnStarCard.setOnClickListener(v -> {
                int pos = layoutManager.getTopPosition();
                if (pos >= 0 && pos < vocabItems.size()) {
                    VocabItem current = vocabItems.get(pos);
                    boolean nowStarred = StarredVocabManager.toggleStar(this, current);
                    updateStarIcon(pos);
                    Toast.makeText(this,
                            nowStarred ? "⭐ Đã gắn sao \"" + current.getEnglishWord() + "\" lên màn hình khóa!" : "Đã bỏ gắn sao",
                            Toast.LENGTH_SHORT).show();
                }
            });
        }

        VocabCardAdapter adapter = new VocabCardAdapter(items);
        cardStackView.setAdapter(adapter);
        tts = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS) {
                tts.setLanguage(java.util.Locale.US);
                adapter.setTts(tts);
            }
        });

        android.view.View btnAiHelper = findViewById(R.id.btnAiHelper);
        if (btnAiHelper != null) {
            btnAiHelper.setOnClickListener(v -> {
                int pos = layoutManager.getTopPosition();
                if (pos >= 0 && pos < items.size()) {
                    VocabItem current = items.get(pos);
                    GeminiStudyAssistant.explainVocab(
                            this,
                            current.getEnglishWord(),
                            current.getVietnameseMeaning(),
                            current.getPhonetic(),
                            current.getWordType(),
                            current.isJapanese()
                    );
                } else {
                    Toast.makeText(this, "Đã hết thẻ từ vựng!", Toast.LENGTH_SHORT).show();
                }
            });
        }

        ImageButton btnSkip = findViewById(R.id.btnSkip);
        btnSkip.setOnClickListener(v -> {
            SwipeAnimationSetting setting = new SwipeAnimationSetting.Builder()
                    .setDirection(Direction.Left).build();
            layoutManager.setSwipeAnimationSetting(setting);
            cardStackView.swipe();
        });

        ImageButton btnKnow = findViewById(R.id.btnKnow);
        btnKnow.setOnClickListener(v -> {
            SwipeAnimationSetting setting = new SwipeAnimationSetting.Builder()
                    .setDirection(Direction.Right).build();
            layoutManager.setSwipeAnimationSetting(setting);
            cardStackView.swipe();
        });

        ImageButton btnRefresh = findViewById(R.id.btnRefresh);
        btnRefresh.setOnClickListener(v -> cardStackView.rewind());
    }

    private void updateStats() {
        int swiped = learned + missed;
        int remaining = totalItems - swiped;
        if (remaining < 0)
            remaining = 0;
        tvProgress.setText(swiped + " of " + totalItems);
        tvRemaining.setText(String.valueOf(remaining));
        tvLearned.setText(String.valueOf(learned));
        tvMissed.setText(String.valueOf(missed));
        progressBar.setProgress(totalItems > 0 ? (swiped * 100 / totalItems) : 0);
    }

    private void updateStarIcon(int position) {
        if (btnStarCard == null || position < 0 || position >= vocabItems.size()) return;
        boolean starred = StarredVocabManager.isStarred(this, vocabItems.get(position).getEnglishWord());
        btnStarCard.setColorFilter(starred ? 0xFFFBBF24 : 0xFF9CA3AF);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == LockScreenVocabHelper.REQ_POST_NOTIFICATIONS) {
            LockScreenVocabHelper.refreshLockScreenCard(this);
        }
    }

    @Override
    protected void onDestroy() {
        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }
        super.onDestroy();
    }
}
