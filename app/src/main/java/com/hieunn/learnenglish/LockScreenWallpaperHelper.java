package com.hieunn.learnenglish;

import android.app.WallpaperManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ImageDecoder;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.WindowManager;
import android.view.WindowMetrics;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Renders starred vocabulary words and today's daily conversational English sentence
 * directly onto a copy of the user's Lock Screen wallpaper (no notification needed!)
 * and applies it via WallpaperManager.FLAG_LOCK.
 */
public class LockScreenWallpaperHelper {

    private static final String PREF_NAME = "lockscreen_wallpaper_prefs";
    private static final String KEY_ENABLED = "wallpaper_enabled";
    private static final String KEY_HIDE_NOTIFICATION = "hide_notification_when_wallpaper";
    private static final String KEY_TOP_PERCENT = "card_top_percent_v2";
    private static final String KEY_STYLE = "card_style";
    private static final String KEY_FONT_SCALE = "card_font_scale";
    private static final String KEY_MAX_STARRED = "card_max_starred";
    private static final String KEY_LAST_FINGERPRINT = "last_applied_fingerprint";

    private static final String BASE_WALLPAPER_FILENAME = "lockscreen_base_wallpaper.jpg";

    public static final int STYLE_LIGHT_GLASS = 0;
    public static final int STYLE_DARK_GLASS = 1;
    public static final int STYLE_MINIMAL_SHADOW = 2;

    public static final int FONT_SMALL = 0;
    public static final int FONT_MEDIUM = 1;
    public static final int FONT_LARGE = 2;

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    public interface ApplyCallback {
        void onComplete(boolean success, String message);
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public static boolean isEnabled(Context context) {
        return prefs(context).getBoolean(KEY_ENABLED, false);
    }

    public static void setEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply();
    }

    public static boolean isHideNotificationWhenActive(Context context) {
        return prefs(context).getBoolean(KEY_HIDE_NOTIFICATION, true);
    }

    public static void setHideNotificationWhenActive(Context context, boolean hide) {
        prefs(context).edit().putBoolean(KEY_HIDE_NOTIFICATION, hide).apply();
    }

    public static int getTopPercent(Context context) {
        return prefs(context).getInt(KEY_TOP_PERCENT, 38);
    }

    public static void setTopPercent(Context context, int percent) {
        int clamped = Math.max(15, Math.min(74, percent));
        prefs(context).edit().putInt(KEY_TOP_PERCENT, clamped).apply();
    }

    public static int getStyle(Context context) {
        return prefs(context).getInt(KEY_STYLE, STYLE_LIGHT_GLASS);
    }

    public static void setStyle(Context context, int style) {
        prefs(context).edit().putInt(KEY_STYLE, style).apply();
    }

    public static int getFontScale(Context context) {
        return prefs(context).getInt(KEY_FONT_SCALE, FONT_MEDIUM);
    }

    public static void setFontScale(Context context, int fontScale) {
        prefs(context).edit().putInt(KEY_FONT_SCALE, fontScale).apply();
    }

    public static int getMaxStarred(Context context) {
        return prefs(context).getInt(KEY_MAX_STARRED, 2);
    }

    public static void setMaxStarred(Context context, int max) {
        int clamped = Math.max(1, Math.min(3, max));
        prefs(context).edit().putInt(KEY_MAX_STARRED, clamped).apply();
    }

    public static File getBaseWallpaperFile(Context context) {
        return new File(context.getApplicationContext().getFilesDir(), BASE_WALLPAPER_FILENAME);
    }

    public static boolean hasCustomPhoto(Context context) {
        File f = getBaseWallpaperFile(context);
        return f.exists() && f.length() > 1024;
    }

    public static int[] getScreenSize(Context context) {
        int width = 1080;
        int height = 2400;
        try {
            WindowManager wm = (WindowManager) context.getApplicationContext().getSystemService(Context.WINDOW_SERVICE);
            if (wm != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    WindowMetrics metrics = wm.getCurrentWindowMetrics();
                    Rect bounds = metrics.getBounds();
                    if (bounds.width() > 0 && bounds.height() > 0) {
                        width = bounds.width();
                        height = bounds.height();
                    }
                } else {
                    DisplayMetrics dm = new DisplayMetrics();
                    Display display = wm.getDefaultDisplay();
                    if (display != null) {
                        display.getRealMetrics(dm);
                        if (dm.widthPixels > 0 && dm.heightPixels > 0) {
                            width = dm.widthPixels;
                            height = dm.heightPixels;
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }

        // Always portrait lock screen dimensions
        if (width > height) {
            int tmp = width;
            width = height;
            height = tmp;
        }
        // Cap width at 1440px to keep memory & rendering snappy while staying razor-sharp
        if (width > 1440) {
            float ratio = 1440f / width;
            width = 1440;
            height = Math.round(height * ratio);
        }
        return new int[]{width, height};
    }

    /**
     * Imports a user-selected image URI, corrects EXIF orientation automatically on API 28+,
     * center-crops to exact lock screen aspect ratio, and saves a pristine original copy.
     */
    public static void saveBaseWallpaperFromUriAsync(Context context, Uri uri, ApplyCallback callback) {
        Context appCtx = context.getApplicationContext();
        EXECUTOR.execute(() -> {
            Bitmap decoded = null;
            Bitmap cropped = null;
            try {
                int[] size = getScreenSize(appCtx);
                int targetW = size[0];
                int targetH = size[1];

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    ImageDecoder.Source source = ImageDecoder.createSource(appCtx.getContentResolver(), uri);
                    decoded = ImageDecoder.decodeBitmap(source, (decoder, info, src) -> {
                        decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                        int srcW = info.getSize().getWidth();
                        int srcH = info.getSize().getHeight();
                        if (srcW > 0 && srcH > 0) {
                            float scale = Math.max((float) targetW / srcW, (float) targetH / srcH);
                            if (scale < 1f) {
                                decoder.setTargetSize(
                                        Math.max(1, Math.round(srcW * scale)),
                                        Math.max(1, Math.round(srcH * scale))
                                );
                            }
                        }
                    });
                } else {
                    BitmapFactory.Options opts = new BitmapFactory.Options();
                    opts.inJustDecodeBounds = true;
                    try (InputStream is = appCtx.getContentResolver().openInputStream(uri)) {
                        BitmapFactory.decodeStream(is, null, opts);
                    }
                    int sample = 1;
                    while (opts.outWidth / (sample * 2) >= targetW && opts.outHeight / (sample * 2) >= targetH) {
                        sample *= 2;
                    }
                    BitmapFactory.Options loadOpts = new BitmapFactory.Options();
                    loadOpts.inSampleSize = sample;
                    try (InputStream is = appCtx.getContentResolver().openInputStream(uri)) {
                        decoded = BitmapFactory.decodeStream(is, null, loadOpts);
                    }
                }

                if (decoded == null) {
                    postCallback(callback, false, "Không thể đọc ảnh này. Vui lòng chọn ảnh khác.");
                    return;
                }

                cropped = centerCropBitmap(decoded, targetW, targetH);
                File outFile = getBaseWallpaperFile(appCtx);
                try (FileOutputStream fos = new FileOutputStream(outFile)) {
                    cropped.compress(Bitmap.CompressFormat.JPEG, 92, fos);
                    fos.flush();
                }

                postCallback(callback, true, "Đã lưu ảnh nền màn hình khóa!");
            } catch (Exception e) {
                postCallback(callback, false, "Lỗi tải ảnh: " + e.getMessage());
            } finally {
                if (cropped != null && cropped != decoded && !cropped.isRecycled()) {
                    cropped.recycle();
                }
                if (decoded != null && !decoded.isRecycled()) {
                    decoded.recycle();
                }
            }
        });
    }

    /**
     * Renders the Lock Screen bitmap with the user's photo + frosted card containing
     * starred vocabulary words and today's daily conversational English sentence.
     */
    public static Bitmap renderWallpaperBitmap(Context context, int targetW, int targetH, boolean drawMockClock) {
        Context appCtx = context.getApplicationContext();
        Bitmap result = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(result);

        // 1. Draw base photo or clean default gradient
        File baseFile = getBaseWallpaperFile(appCtx);
        boolean drewPhoto = false;
        if (baseFile.exists() && baseFile.length() > 1024) {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(baseFile.getAbsolutePath(), opts);
            int sample = 1;
            while (opts.outWidth / (sample * 2) >= targetW && opts.outHeight / (sample * 2) >= targetH) {
                sample *= 2;
            }
            BitmapFactory.Options loadOpts = new BitmapFactory.Options();
            loadOpts.inSampleSize = sample;
            Bitmap base = BitmapFactory.decodeFile(baseFile.getAbsolutePath(), loadOpts);
            if (base != null) {
                Bitmap fitted = centerCropBitmap(base, targetW, targetH);
                canvas.drawBitmap(fitted, 0, 0, null);
                if (fitted != base && !fitted.isRecycled()) fitted.recycle();
                if (!base.isRecycled()) base.recycle();
                drewPhoto = true;
            }
        }

        if (!drewPhoto) {
            Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            bgPaint.setShader(new LinearGradient(
                    0, 0, targetW * 0.4f, targetH,
                    new int[]{0xFF1E293B, 0xFF334155, 0xFF0F172A},
                    new float[]{0f, 0.5f, 1f},
                    Shader.TileMode.CLAMP
            ));
            canvas.drawRect(0, 0, targetW, targetH, bgPaint);
        }

        float scale = targetW / 1080f;

        // Optional mock clock for in-app live preview so user can position card cleanly under clock
        if (drawMockClock) {
            drawPreviewClock(canvas, targetW, scale, drewPhoto);
        }

        // 2. Gather current starred words & today's daily conversational sentence
        List<StarredVocabManager.StarredWord> allStarred = StarredVocabManager.getAll(appCtx);
        boolean showStarred = StarredVocabManager.isLockScreenEnabled(appCtx) && !allStarred.isEmpty();

        boolean dailyEnabled = DailySentenceManager.isLockScreenEnabled(appCtx);
        DailySentenceManager.DailySentence daily = dailyEnabled
                ? DailySentenceManager.getOrCreateTodaySync(appCtx)
                : null;
        boolean showDaily = dailyEnabled && daily != null && !daily.english.isEmpty();

        List<StarredVocabManager.StarredWord> wordsToShow = new ArrayList<>();
        int startIdx = StarredVocabManager.getCurrentIndex(appCtx);
        if (showStarred) {
            if (startIdx < 0 || startIdx >= allStarred.size()) startIdx = 0;
            int count = Math.min(getMaxStarred(appCtx), allStarred.size());
            for (int i = 0; i < count; i++) {
                wordsToShow.add(allStarred.get((startIdx + i) % allStarred.size()));
            }
        }

        if (!showStarred && !showDaily && !drawMockClock) {
            return result;
        }

        // 3. Typography & colors by style
        int style = getStyle(appCtx);
        float fontMul = getFontMultiplier(getFontScale(appCtx));

        int colorPrimary;
        int colorSecondary;
        int colorMuted;
        int colorStarAccent;
        int colorDailyAccent;
        int colorDivider;
        int cardBgColor;
        int cardStrokeColor;
        boolean useTextShadow = false;

        if (style == STYLE_DARK_GLASS) {
            cardBgColor = 0xC20F172A;
            cardStrokeColor = 0x45FFFFFF;
            colorPrimary = 0xFFFFFFFF;
            colorSecondary = 0xFFE2E8F0;
            colorMuted = 0xFFCBD5E1;
            colorStarAccent = 0xFFFBBF24;
            colorDailyAccent = 0xFF60A5FA;
            colorDivider = 0x33FFFFFF;
        } else if (style == STYLE_MINIMAL_SHADOW) {
            cardBgColor = 0x45000000;
            cardStrokeColor = 0x00000000;
            colorPrimary = 0xFFFFFFFF;
            colorSecondary = 0xFFF1F5F9;
            colorMuted = 0xFFE2E8F0;
            colorStarAccent = 0xFFFDE047;
            colorDailyAccent = 0xFF93C5FD;
            colorDivider = 0x44FFFFFF;
            useTextShadow = true;
        } else {
            // STYLE_LIGHT_GLASS (default — super crisp on bright wallpapers!)
            cardBgColor = 0xDCFFFFFF;
            cardStrokeColor = 0xF5FFFFFF;
            colorPrimary = 0xFF111827;
            colorSecondary = 0xFF374151;
            colorMuted = 0xFF4B5563;
            colorStarAccent = 0xFFB45309;
            colorDailyAccent = 0xFF1D4ED8;
            colorDivider = 0x22111827;
        }

        float marginH = 54f * scale;
        float padH = 42f * scale;
        float padV = 34f * scale;
        float cardWidth = targetW - marginH * 2f;
        int textWidth = Math.max(100, Math.round(cardWidth - padH * 2f));

        TextPaint pHeaderStar = makeTextPaint(27f * scale * fontMul, colorStarAccent, true, useTextShadow, scale);
        TextPaint pHeaderDaily = makeTextPaint(27f * scale * fontMul, colorDailyAccent, true, useTextShadow, scale);
        TextPaint pWordMain = makeTextPaint(40f * scale * fontMul, colorPrimary, true, useTextShadow, scale);
        TextPaint pSentenceMain = makeTextPaint(42f * scale * fontMul, colorPrimary, true, useTextShadow, scale);
        TextPaint pBody = makeTextPaint(33f * scale * fontMul, colorSecondary, false, useTextShadow, scale);
        TextPaint pSub = makeTextPaint(29f * scale * fontMul, colorMuted, false, useTextShadow, scale);

        // 4. Build measurable blocks so we know exact card height before drawing
        List<DrawBlock> blocks = new ArrayList<>();
        float gapXs = 8f * scale;
        float gapSm = 14f * scale;
        float gapMd = 22f * scale;

        if (!showStarred && !showDaily) {
            blocks.add(DrawBlock.text(
                    buildLayout("Hãy bật Câu giao tiếp hôm nay hoặc gắn sao ⭐ từ mới để hiển thị trên màn hình khóa.", pBody, textWidth),
                    0
            ));
        }

        if (showStarred) {
            String headerText = allStarred.size() == 1
                    ? "⭐ TỪ MỚI CẦN NHỚ"
                    : "⭐ TỪ MỚI CẦN NHỚ (" + (startIdx + 1) + "/" + allStarred.size() + ")";
            blocks.add(DrawBlock.text(buildLayout(headerText, pHeaderStar, textWidth), gapSm));

            for (int i = 0; i < wordsToShow.size(); i++) {
                StarredVocabManager.StarredWord w = wordsToShow.get(i);
                StringBuilder wordLine = new StringBuilder();
                if (wordsToShow.size() > 1) wordLine.append("• ");
                wordLine.append(w.word);
                if (!w.phonetic.isEmpty()) {
                    wordLine.append("  [").append(w.phonetic).append("]");
                }
                if (!w.meaning.isEmpty()) {
                    wordLine.append(" — ").append(w.meaning);
                }

                float afterGap = (i == wordsToShow.size() - 1) ? gapXs : gapSm;
                blocks.add(DrawBlock.text(buildLayout(wordLine.toString(), pWordMain, textWidth), afterGap));

                // When showing 1 starred word, include its example sentence too!
                if (wordsToShow.size() == 1) {
                    EnglishExampleManager.ExampleSentence ex = EnglishExampleManager.getExample(appCtx, w.word);
                    if (ex != null && !ex.english.isEmpty()) {
                        blocks.add(DrawBlock.text(buildLayout("💬 " + ex.english, pBody, textWidth), gapXs));
                        if (!ex.vietnamese.isEmpty()) {
                            blocks.add(DrawBlock.text(buildLayout("↳ " + ex.vietnamese, pSub, textWidth), gapXs));
                        }
                    }
                }
            }
        }

        if (showStarred && showDaily) {
            blocks.add(DrawBlock.divider(gapMd));
        }

        if (showDaily) {
            String sit = daily.situation.isEmpty() ? "" : " • " + daily.situation;
            String dailyHeader = "🗣️ CÂU GIAO TIẾP HÔM NAY (" + DailySentenceManager.getTodayDisplayDate() + ")" + sit;
            blocks.add(DrawBlock.text(buildLayout(dailyHeader, pHeaderDaily, textWidth), gapSm));
            blocks.add(DrawBlock.text(buildLayout("\"" + daily.english + "\"", pSentenceMain, textWidth), gapXs));
            if (!daily.vietnamese.isEmpty()) {
                blocks.add(DrawBlock.text(buildLayout("↳ " + daily.vietnamese, pBody, textWidth), gapXs));
            }
            if (!daily.tip.isEmpty()) {
                blocks.add(DrawBlock.text(buildLayout("💡 " + daily.tip, pSub, textWidth), 0));
            }
        }

        float contentHeight = 0f;
        for (int i = 0; i < blocks.size(); i++) {
            DrawBlock b = blocks.get(i);
            contentHeight += b.height;
            if (i < blocks.size() - 1) {
                contentHeight += b.marginBottom;
            }
        }

        float cardHeight = contentHeight + padV * 2f;
        float desiredTop = targetH * (getTopPercent(appCtx) / 100f);
        // Reserve bottom ~16% for fingerprint icon & charging bar on lock screen
        float bottomSafeMargin = targetH * 0.16f;
        float maxTop = Math.max(40f * scale, targetH - cardHeight - bottomSafeMargin);
        float cardTop = Math.min(desiredTop, maxTop);
        cardTop = Math.max(40f * scale, cardTop);

        RectF cardRect = new RectF(marginH, cardTop, targetW - marginH, cardTop + cardHeight);
        float radius = 38f * scale;

        // 5. Draw card background & border
        Paint cardPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        cardPaint.setStyle(Paint.Style.FILL);
        cardPaint.setColor(cardBgColor);
        if (style != STYLE_MINIMAL_SHADOW) {
            cardPaint.setShadowLayer(20f * scale, 0f, 8f * scale, 0x29000000);
        }
        canvas.drawRoundRect(cardRect, radius, radius, cardPaint);

        if (cardStrokeColor != 0) {
            Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeWidth(2.2f * scale);
            strokePaint.setColor(cardStrokeColor);
            canvas.drawRoundRect(cardRect, radius, radius, strokePaint);
        }

        // 6. Draw text & divider blocks inside the card
        Paint dividerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        dividerPaint.setColor(colorDivider);
        dividerPaint.setStrokeWidth(2f * scale);

        float curY = cardTop + padV;
        float textLeft = marginH + padH;
        for (int i = 0; i < blocks.size(); i++) {
            DrawBlock b = blocks.get(i);
            if (b.isDivider) {
                float lineY = curY + b.height / 2f;
                canvas.drawLine(textLeft, lineY, targetW - marginH - padH, lineY, dividerPaint);
            } else if (b.layout != null) {
                canvas.save();
                canvas.translate(textLeft, curY);
                b.layout.draw(canvas);
                canvas.restore();
            }
            curY += b.height;
            if (i < blocks.size() - 1) {
                curY += b.marginBottom;
            }
        }

        return result;
    }

    /**
     * Computes a lightweight fingerprint of everything rendered on the Lock Screen wallpaper
     * so repeated onResume() calls never rewrite the wallpaper unnecessarily.
     */
    public static String computeContentFingerprint(Context context) {
        Context appCtx = context.getApplicationContext();
        StringBuilder sb = new StringBuilder();
        sb.append(getTopPercent(appCtx)).append('|')
                .append(getStyle(appCtx)).append('|')
                .append(getFontScale(appCtx)).append('|')
                .append(getMaxStarred(appCtx)).append('|')
                .append(getBaseWallpaperFile(appCtx).lastModified()).append('|')
                .append(StarredVocabManager.isLockScreenEnabled(appCtx)).append('|')
                .append(StarredVocabManager.getCurrentIndex(appCtx)).append('|');

        List<StarredVocabManager.StarredWord> starred = StarredVocabManager.getAll(appCtx);
        int idx = StarredVocabManager.getCurrentIndex(appCtx);
        if (!starred.isEmpty()) {
            if (idx < 0 || idx >= starred.size()) idx = 0;
            int count = Math.min(getMaxStarred(appCtx), starred.size());
            for (int i = 0; i < count; i++) {
                StarredVocabManager.StarredWord w = starred.get((idx + i) % starred.size());
                sb.append(w.word).append(':').append(w.meaning).append(';');
            }
        }
        sb.append('|').append(DailySentenceManager.isLockScreenEnabled(appCtx)).append('|');
        if (DailySentenceManager.isLockScreenEnabled(appCtx)) {
            DailySentenceManager.DailySentence d = DailySentenceManager.getOrCreateTodaySync(appCtx);
            if (d != null) {
                sb.append(d.date).append(':').append(d.english).append(':').append(d.vietnamese);
            }
        }
        return sb.toString();
    }

    /**
     * Re-renders and updates the Lock Screen wallpaper ONLY if enabled and content/settings changed.
     */
    public static void applyIfChangedAsync(Context context) {
        Context appCtx = context.getApplicationContext();
        if (!isEnabled(appCtx) || !hasCustomPhoto(appCtx)) return;
        String fp = computeContentFingerprint(appCtx);
        String prev = prefs(appCtx).getString(KEY_LAST_FINGERPRINT, "");
        if (fp.equals(prev)) {
            return;
        }
        applyToLockScreenAsync(appCtx, null);
    }

    /**
     * Asynchronously renders and applies the updated Lock Screen wallpaper using FLAG_LOCK.
     */
    public static void applyToLockScreenAsync(Context context, ApplyCallback callback) {
        Context appCtx = context.getApplicationContext();
        if (!hasCustomPhoto(appCtx)) {
            postCallback(callback, false, "Vui lòng bấm \"Chọn ảnh nền\" trước để không làm mất ảnh màn hình khóa của bạn!");
            return;
        }
        EXECUTOR.execute(() -> {
            Bitmap rendered = null;
            try {
                WallpaperManager wm = WallpaperManager.getInstance(appCtx);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && !wm.isSetWallpaperAllowed()) {
                    postCallback(callback, false, "Thiết bị đang chặn thay đổi hình nền.");
                    return;
                }

                String fp = computeContentFingerprint(appCtx);
                int[] size = getScreenSize(appCtx);
                rendered = renderWallpaperBitmap(appCtx, size[0], size[1], false);

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    wm.setBitmap(rendered, null, true, WallpaperManager.FLAG_LOCK);
                } else {
                    wm.setBitmap(rendered);
                }

                prefs(appCtx).edit().putString(KEY_LAST_FINGERPRINT, fp).apply();
                postCallback(callback, true, "Đã in trực tiếp lên màn hình khóa!");
            } catch (SecurityException se) {
                postCallback(callback, false, "Không có quyền đặt hình nền khóa: " + se.getMessage());
            } catch (Exception e) {
                postCallback(callback, false, "Không thể cập nhật hình nền khóa: " + e.getMessage());
            } finally {
                if (rendered != null && !rendered.isRecycled()) {
                    rendered.recycle();
                }
            }
        });
    }

    /**
     * Disables Lock Screen wallpaper rendering and restores the user's clean original photo.
     */
    public static void restoreOriginalWallpaperAsync(Context context, ApplyCallback callback) {
        Context appCtx = context.getApplicationContext();
        setEnabled(appCtx, false);
        EXECUTOR.execute(() -> {
            Bitmap base = null;
            try {
                File f = getBaseWallpaperFile(appCtx);
                if (!f.exists() || f.length() < 1024) {
                    postCallback(callback, true, "Đã tắt chế độ in lên hình nền khóa.");
                    return;
                }
                base = BitmapFactory.decodeFile(f.getAbsolutePath());
                if (base == null) {
                    postCallback(callback, false, "Không đọc được ảnh gốc đã lưu.");
                    return;
                }
                WallpaperManager wm = WallpaperManager.getInstance(appCtx);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    wm.setBitmap(base, null, true, WallpaperManager.FLAG_LOCK);
                } else {
                    wm.setBitmap(base);
                }
                postCallback(callback, true, "Đã khôi phục ảnh nền khóa gốc!");
            } catch (Exception e) {
                postCallback(callback, false, "Lỗi khôi phục ảnh gốc: " + e.getMessage());
            } finally {
                if (base != null && !base.isRecycled()) {
                    base.recycle();
                }
            }
        });
    }

    private static void drawPreviewClock(Canvas canvas, int targetW, float scale, boolean hasPhoto) {
        int targetH = canvas.getHeight();
        int clockColor = hasPhoto ? 0xE6FFFFFF : 0xEEFFFFFF;

        Paint clockPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        clockPaint.setColor(clockColor);
        clockPaint.setTextSize(150f * scale);
        clockPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL));
        clockPaint.setShadowLayer(8f * scale, 0, 2f * scale, 0x66000000);

        // Full 3-line lock screen clock (Time + Date + Weather) matching HyperOS / Android no-notification layout
        float left = 72f * scale;
        canvas.drawText("09:57", left, targetH * 0.19f, clockPaint);

        Paint datePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        datePaint.setColor(clockColor);
        datePaint.setTextSize(128f * scale);
        datePaint.setShadowLayer(8f * scale, 0, 2f * scale, 0x66000000);
        canvas.drawText(DailySentenceManager.getTodayDisplayDate(), left, targetH * 0.26f, datePaint);

        Paint dowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        dowPaint.setColor(0xCCFFFFFF);
        dowPaint.setTextSize(42f * scale);
        dowPaint.setShadowLayer(6f * scale, 0, 2f * scale, 0x66000000);
        canvas.drawText("TH 2", left + 350f * scale, targetH * 0.225f, dowPaint);

        Paint weatherPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        weatherPaint.setColor(clockColor);
        weatherPaint.setTextSize(112f * scale);
        weatherPaint.setShadowLayer(8f * scale, 0, 2f * scale, 0x66000000);
        canvas.drawText("22° ☁", left, targetH * 0.33f, weatherPaint);

        // Bottom fingerprint ring guide so user avoids covering it
        Paint fpPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        fpPaint.setStyle(Paint.Style.STROKE);
        fpPaint.setStrokeWidth(5f * scale);
        fpPaint.setColor(0x99FFFFFF);
        canvas.drawCircle(targetW / 2f, targetH * 0.89f, 52f * scale, fpPaint);
    }

    private static float getFontMultiplier(int fontScale) {
        if (fontScale == FONT_SMALL) return 0.85f;
        if (fontScale == FONT_LARGE) return 1.15f;
        return 1.0f;
    }

    private static TextPaint makeTextPaint(float textSize, int color, boolean bold, boolean shadow, float scale) {
        TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        tp.setTextSize(textSize);
        tp.setColor(color);
        tp.setTypeface(Typeface.create(Typeface.SANS_SERIF, bold ? Typeface.BOLD : Typeface.NORMAL));
        if (shadow) {
            tp.setShadowLayer(6f * scale, 0f, 2f * scale, 0xBB000000);
        }
        return tp;
    }

    private static StaticLayout buildLayout(String text, TextPaint paint, int width) {
        return StaticLayout.Builder.obtain(text, 0, text.length(), paint, width)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(4f, 1.12f)
                .setIncludePad(false)
                .build();
    }

    private static Bitmap centerCropBitmap(Bitmap src, int targetW, int targetH) {
        int srcW = src.getWidth();
        int srcH = src.getHeight();
        if (srcW == targetW && srcH == targetH) {
            return src.copy(Bitmap.Config.ARGB_8888, false);
        }

        float scale = Math.max((float) targetW / srcW, (float) targetH / srcH);
        float scaledW = srcW * scale;
        float scaledH = srcH * scale;
        float left = (targetW - scaledW) / 2f;
        float top = (targetH - scaledH) / 2f;

        Bitmap out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        c.drawBitmap(src, null, new RectF(left, top, left + scaledW, top + scaledH), p);
        return out;
    }

    private static void postCallback(ApplyCallback callback, boolean success, String msg) {
        if (callback == null) return;
        MAIN_HANDLER.post(() -> callback.onComplete(success, msg));
    }

    private static class DrawBlock {
        final StaticLayout layout;
        final boolean isDivider;
        final float height;
        final float marginBottom;

        private DrawBlock(StaticLayout layout, boolean isDivider, float height, float marginBottom) {
            this.layout = layout;
            this.isDivider = isDivider;
            this.height = height;
            this.marginBottom = marginBottom;
        }

        static DrawBlock text(StaticLayout layout, float marginBottom) {
            return new DrawBlock(layout, false, layout.getHeight(), marginBottom);
        }

        static DrawBlock divider(float marginBottom) {
            return new DrawBlock(null, true, 18f, marginBottom);
        }
    }
}
