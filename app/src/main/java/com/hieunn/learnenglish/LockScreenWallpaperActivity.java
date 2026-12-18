package com.hieunn.learnenglish;

import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Visual configurator with live Lock Screen preview allowing users to print
 * starred vocabulary words + today's daily conversational sentence directly onto
 * their Lock Screen wallpaper (no notification needed!).
 */
public class LockScreenWallpaperActivity extends AppCompatActivity {

    private static final int MIN_TOP_PERCENT = 15;

    private TextView tvNoPhotoWarning;
    private ImageView ivLockPreview;
    private TextView tvTopPercent;
    private SeekBar seekTopPosition;
    private Switch swAutoUpdateWallpaper;
    private Switch swHideNotification;
    private Button btnPickPhoto;
    private Button btnApplyWallpaper;
    private Button btnChangeSentence;
    private Button btnRestoreOriginal;

    private TextView btnPosUnderClock, btnPosMiddle, btnPosLower;
    private TextView btnStyleLight, btnStyleDark, btnStyleMinimal;
    private TextView btnFontSmall, btnFontMedium, btnFontLarge;
    private TextView btnStar1, btnStar2, btnStar3;

    private final ExecutorService previewExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private Bitmap currentPreviewBitmap;

    private final ActivityResultLauncher<String[]> pickPhotoLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null) {
                    onPhotoPicked(uri);
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_lock_screen_wallpaper);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());

        tvNoPhotoWarning = findViewById(R.id.tvNoPhotoWarning);
        ivLockPreview = findViewById(R.id.ivLockPreview);
        tvTopPercent = findViewById(R.id.tvTopPercent);
        seekTopPosition = findViewById(R.id.seekTopPosition);
        swAutoUpdateWallpaper = findViewById(R.id.swAutoUpdateWallpaper);
        swHideNotification = findViewById(R.id.swHideNotification);
        btnPickPhoto = findViewById(R.id.btnPickPhoto);
        btnApplyWallpaper = findViewById(R.id.btnApplyWallpaper);
        btnChangeSentence = findViewById(R.id.btnChangeSentence);
        btnRestoreOriginal = findViewById(R.id.btnRestoreOriginal);

        btnPosUnderClock = findViewById(R.id.btnPosUnderClock);
        btnPosMiddle = findViewById(R.id.btnPosMiddle);
        btnPosLower = findViewById(R.id.btnPosLower);

        btnStyleLight = findViewById(R.id.btnStyleLight);
        btnStyleDark = findViewById(R.id.btnStyleDark);
        btnStyleMinimal = findViewById(R.id.btnStyleMinimal);

        btnFontSmall = findViewById(R.id.btnFontSmall);
        btnFontMedium = findViewById(R.id.btnFontMedium);
        btnFontLarge = findViewById(R.id.btnFontLarge);

        btnStar1 = findViewById(R.id.btnStar1);
        btnStar2 = findViewById(R.id.btnStar2);
        btnStar3 = findViewById(R.id.btnStar3);

        bindInitialState();
        bindListeners();
        renderPreviewAsync();
    }

    private void bindInitialState() {
        swAutoUpdateWallpaper.setChecked(LockScreenWallpaperHelper.isEnabled(this));
        swHideNotification.setChecked(LockScreenWallpaperHelper.isHideNotificationWhenActive(this));

        int topPct = LockScreenWallpaperHelper.getTopPercent(this);
        seekTopPosition.setProgress(Math.max(0, topPct - MIN_TOP_PERCENT));
        tvTopPercent.setText(topPct + "%");

        updatePhotoWarning();
        updateSelectorStyles();
    }

    private void updatePhotoWarning() {
        boolean hasPhoto = LockScreenWallpaperHelper.hasCustomPhoto(this);
        if (tvNoPhotoWarning != null) {
            tvNoPhotoWarning.setVisibility(hasPhoto ? View.GONE : View.VISIBLE);
        }
        btnPickPhoto.setText(hasPhoto ? "🖼️ Đổi ảnh nền" : "🖼️ Chọn ảnh nền");
    }

    private void promptPickPhotoFirst() {
        new AlertDialog.Builder(this)
                .setTitle("Chọn ảnh nền màn hình khóa trước")
                .setMessage("Android không cho ứng dụng tự đọc ảnh nền khóa hiện tại của máy.\n\nHãy chọn ảnh nền của bạn từ thư viện (app sẽ giữ bản gốc an toàn và chỉ in chữ học tiếng Anh đè lên ảnh đó, không làm mất ảnh của bạn).")
                .setPositiveButton("🖼️ Chọn ảnh ngay", (d, w) -> pickPhotoLauncher.launch(new String[]{"image/*"}))
                .setNegativeButton("Để sau", null)
                .show();
    }

    private void setPositionPreset(int pct) {
        LockScreenWallpaperHelper.setTopPercent(this, pct);
        seekTopPosition.setProgress(Math.max(0, pct - MIN_TOP_PERCENT));
        tvTopPercent.setText(pct + "%");
        renderPreviewAsync();
    }

    private void bindListeners() {
        btnPickPhoto.setOnClickListener(v -> pickPhotoLauncher.launch(new String[]{"image/*"}));

        btnApplyWallpaper.setOnClickListener(v -> {
            if (!LockScreenWallpaperHelper.hasCustomPhoto(this)) {
                promptPickPhotoFirst();
                return;
            }
            btnApplyWallpaper.setEnabled(false);
            btnApplyWallpaper.setText("Đang in...");
            LockScreenWallpaperHelper.setEnabled(this, true);
            swAutoUpdateWallpaper.setChecked(true);
            LockScreenWallpaperHelper.applyToLockScreenAsync(this, (success, message) -> {
                if (isFinishing()) return;
                btnApplyWallpaper.setEnabled(true);
                btnApplyWallpaper.setText("✨ In lên màn hình khóa");
                Toast.makeText(this, message, Toast.LENGTH_LONG).show();
                if (success) {
                    LockScreenVocabHelper.refreshLockScreenCard(this);
                }
            });
        });

        swAutoUpdateWallpaper.setOnCheckedChangeListener((btn, checked) -> {
            if (checked && !LockScreenWallpaperHelper.hasCustomPhoto(this)) {
                swAutoUpdateWallpaper.setChecked(false);
                promptPickPhotoFirst();
                return;
            }
            LockScreenWallpaperHelper.setEnabled(this, checked);
            LockScreenVocabHelper.refreshLockScreenCard(this);
            Toast.makeText(this,
                    checked ? "Đã bật tự động in lên màn hình khóa!" : "Đã tắt tự động in lên hình nền khóa",
                    Toast.LENGTH_SHORT).show();
        });

        btnPosUnderClock.setOnClickListener(v -> setPositionPreset(38));
        btnPosMiddle.setOnClickListener(v -> setPositionPreset(50));
        btnPosLower.setOnClickListener(v -> setPositionPreset(64));

        swHideNotification.setOnCheckedChangeListener((btn, checked) -> {
            LockScreenWallpaperHelper.setHideNotificationWhenActive(this, checked);
            LockScreenVocabHelper.refreshLockScreenCard(this);
        });

        seekTopPosition.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int pct = MIN_TOP_PERCENT + progress;
                tvTopPercent.setText(pct + "%");
                if (fromUser) {
                    LockScreenWallpaperHelper.setTopPercent(LockScreenWallpaperActivity.this, pct);
                    renderPreviewAsync();
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });

        btnStyleLight.setOnClickListener(v -> {
            LockScreenWallpaperHelper.setStyle(this, LockScreenWallpaperHelper.STYLE_LIGHT_GLASS);
            updateSelectorStyles();
            renderPreviewAsync();
        });
        btnStyleDark.setOnClickListener(v -> {
            LockScreenWallpaperHelper.setStyle(this, LockScreenWallpaperHelper.STYLE_DARK_GLASS);
            updateSelectorStyles();
            renderPreviewAsync();
        });
        btnStyleMinimal.setOnClickListener(v -> {
            LockScreenWallpaperHelper.setStyle(this, LockScreenWallpaperHelper.STYLE_MINIMAL_SHADOW);
            updateSelectorStyles();
            renderPreviewAsync();
        });

        btnFontSmall.setOnClickListener(v -> {
            LockScreenWallpaperHelper.setFontScale(this, LockScreenWallpaperHelper.FONT_SMALL);
            updateSelectorStyles();
            renderPreviewAsync();
        });
        btnFontMedium.setOnClickListener(v -> {
            LockScreenWallpaperHelper.setFontScale(this, LockScreenWallpaperHelper.FONT_MEDIUM);
            updateSelectorStyles();
            renderPreviewAsync();
        });
        btnFontLarge.setOnClickListener(v -> {
            LockScreenWallpaperHelper.setFontScale(this, LockScreenWallpaperHelper.FONT_LARGE);
            updateSelectorStyles();
            renderPreviewAsync();
        });

        btnStar1.setOnClickListener(v -> {
            LockScreenWallpaperHelper.setMaxStarred(this, 1);
            updateSelectorStyles();
            renderPreviewAsync();
        });
        btnStar2.setOnClickListener(v -> {
            LockScreenWallpaperHelper.setMaxStarred(this, 2);
            updateSelectorStyles();
            renderPreviewAsync();
        });
        btnStar3.setOnClickListener(v -> {
            LockScreenWallpaperHelper.setMaxStarred(this, 3);
            updateSelectorStyles();
            renderPreviewAsync();
        });

        btnChangeSentence.setOnClickListener(v -> {
            btnChangeSentence.setEnabled(false);
            btnChangeSentence.setText("Đang tạo câu...");
            DailySentenceManager.generateNewSentenceNow(this, (sentence, byAi) -> {
                if (isFinishing()) return;
                btnChangeSentence.setEnabled(true);
                btnChangeSentence.setText("🔄 Đổi câu hôm nay");
                renderPreviewAsync();
                Toast.makeText(this,
                        byAi ? "✨ Đã tạo câu giao tiếp mới!" : "🔄 Đã đổi câu giao tiếp mới!",
                        Toast.LENGTH_SHORT).show();
            });
        });

        btnRestoreOriginal.setOnClickListener(v -> {
            btnRestoreOriginal.setEnabled(false);
            LockScreenWallpaperHelper.restoreOriginalWallpaperAsync(this, (success, msg) -> {
                if (isFinishing()) return;
                btnRestoreOriginal.setEnabled(true);
                swAutoUpdateWallpaper.setChecked(false);
                LockScreenVocabHelper.refreshLockScreenCard(this);
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
            });
        });
    }

    private void onPhotoPicked(Uri uri) {
        btnPickPhoto.setEnabled(false);
        btnPickPhoto.setText("Đang tải ảnh...");
        LockScreenWallpaperHelper.saveBaseWallpaperFromUriAsync(this, uri, (success, msg) -> {
            if (isFinishing()) return;
            btnPickPhoto.setEnabled(true);
            updatePhotoWarning();
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
            if (success) {
                renderPreviewAsync();
            }
        });
    }

    private void updateSelectorStyles() {
        int style = LockScreenWallpaperHelper.getStyle(this);
        applyChipState(btnStyleLight, style == LockScreenWallpaperHelper.STYLE_LIGHT_GLASS);
        applyChipState(btnStyleDark, style == LockScreenWallpaperHelper.STYLE_DARK_GLASS);
        applyChipState(btnStyleMinimal, style == LockScreenWallpaperHelper.STYLE_MINIMAL_SHADOW);

        int font = LockScreenWallpaperHelper.getFontScale(this);
        applyChipState(btnFontSmall, font == LockScreenWallpaperHelper.FONT_SMALL);
        applyChipState(btnFontMedium, font == LockScreenWallpaperHelper.FONT_MEDIUM);
        applyChipState(btnFontLarge, font == LockScreenWallpaperHelper.FONT_LARGE);

        int stars = LockScreenWallpaperHelper.getMaxStarred(this);
        applyChipState(btnStar1, stars == 1);
        applyChipState(btnStar2, stars == 2);
        applyChipState(btnStar3, stars == 3);
    }

    private void applyChipState(TextView tv, boolean active) {
        if (tv == null) return;
        if (active) {
            tv.setBackgroundResource(R.drawable.bg_tab_active_blue);
            tv.setTextColor(0xFFFFFFFF);
        } else {
            tv.setBackgroundResource(R.drawable.bg_card_rounded);
            tv.setTextColor(ThemeManager.fg(tv.getContext(), 0xFF4B5563));
        }
    }

    private void renderPreviewAsync() {
        previewExecutor.execute(() -> {
            int[] screen = LockScreenWallpaperHelper.getScreenSize(this);
            int previewW = 540;
            int previewH = Math.max(900, Math.round(540f * screen[1] / Math.max(1, screen[0])));
            Bitmap bmp = LockScreenWallpaperHelper.renderWallpaperBitmap(this, previewW, previewH, true);
            mainHandler.post(() -> {
                if (isFinishing()) {
                    if (bmp != null && !bmp.isRecycled()) bmp.recycle();
                    return;
                }
                Bitmap old = currentPreviewBitmap;
                currentPreviewBitmap = bmp;
                ivLockPreview.setImageBitmap(bmp);
                if (old != null && old != bmp && !old.isRecycled()) {
                    old.recycle();
                }
            });
        });
    }

    @Override
    protected void onDestroy() {
        previewExecutor.shutdownNow();
        if (currentPreviewBitmap != null && !currentPreviewBitmap.isRecycled()) {
            currentPreviewBitmap.recycle();
            currentPreviewBitmap = null;
        }
        super.onDestroy();
    }
}
