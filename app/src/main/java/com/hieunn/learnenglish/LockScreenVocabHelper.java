package com.hieunn.learnenglish;

import android.Manifest;
import android.app.Activity;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.core.app.ActivityCompat;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import java.util.Calendar;
import java.util.List;

/**
 * Displays a silent, public Lock Screen card notification combining:
 * 1. Starred vocabulary words (with "Next" and "Mastered / Unstar" actions)
 * 2. Today's daily common conversational English sentence (auto-generated every day,
 *    with instant "New Sentence" action right on the lock screen).
 */
public class LockScreenVocabHelper {

    public static final String CHANNEL_ID = "lockscreen_starred_vocab_v1";
    public static final int NOTIFICATION_ID = 7701;
    public static final int REQ_POST_NOTIFICATIONS = 7702;

    public static final String ACTION_NEXT = "com.hieunn.learnenglish.ACTION_LOCKSCREEN_NEXT";
    public static final String ACTION_UNSTAR = "com.hieunn.learnenglish.ACTION_LOCKSCREEN_UNSTAR";
    public static final String ACTION_ROTATE = "com.hieunn.learnenglish.ACTION_LOCKSCREEN_ROTATE";
    public static final String ACTION_REFRESH_DAILY = "com.hieunn.learnenglish.ACTION_LOCKSCREEN_REFRESH_DAILY";
    public static final String ACTION_DAILY_ROLLOVER = "com.hieunn.learnenglish.ACTION_LOCKSCREEN_DAILY_ROLLOVER";

    public static final String EXTRA_WORD = "extra_starred_word";
    public static final String EXTRA_OPEN_DAILY_SENTENCE = "extra_open_daily_sentence";

    public static void requestPermissionIfNeeded(Activity activity) {
        if (activity == null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(activity, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(
                        activity,
                        new String[]{Manifest.permission.POST_NOTIFICATIONS},
                        REQ_POST_NOTIFICATIONS
                );
            }
        }
    }

    public static boolean hasNotificationPermission(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                    == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    private static void ensureChannel(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                // IMPORTANCE_DEFAULT with sound=null & vibration=false guarantees visibility on
                // Lock Screens (including Xiaomi HyperOS / MIUI & Pixel) while staying 100% silent.
                NotificationChannel channel = new NotificationChannel(
                        CHANNEL_ID,
                        "Từ vựng & Câu giao tiếp (Màn hình khóa)",
                        NotificationManager.IMPORTANCE_DEFAULT
                );
                channel.setDescription("Hiển thị từ vựng gắn sao và câu tiếng Anh giao tiếp hằng ngày ngay trên màn hình khóa để ôn tập mỗi khi bật máy.");
                channel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
                channel.setSound(null, null);
                channel.enableVibration(false);
                channel.setShowBadge(false);
                nm.createNotificationChannel(channel);
            }
        }
    }

    public static void refreshLockScreenCard(Context context) {
        Context appCtx = context.getApplicationContext();

        List<StarredVocabManager.StarredWord> list = StarredVocabManager.getAll(appCtx);
        boolean showStarred = StarredVocabManager.isLockScreenEnabled(appCtx) && !list.isEmpty();

        boolean dailyEnabled = DailySentenceManager.isLockScreenEnabled(appCtx);
        DailySentenceManager.DailySentence daily = dailyEnabled
                ? DailySentenceManager.getOrCreateTodaySync(appCtx)
                : null;
        boolean showDaily = dailyEnabled && daily != null && !daily.english.isEmpty();

        scheduleDailyRollover(appCtx, dailyEnabled);

        if (!showStarred && !showDaily) {
            cancelLockScreenCard(appCtx);
            return;
        }

        // Kick off once-per-day Gemini AI upgrade for today's sentence if configured
        if (showDaily) {
            DailySentenceManager.upgradeTodayWithAiIfNeeded(appCtx, null);
        }

        // Keep 30-min rotation active for both Lock Screen Wallpaper and Notification modes
        scheduleAutoRotate(appCtx, showStarred && list.size() > 1);

        // If direct Lock Screen Wallpaper mode is enabled, re-render wallpaper whenever content changes
        boolean wallpaperEnabled = LockScreenWallpaperHelper.isEnabled(appCtx);
        if (wallpaperEnabled) {
            LockScreenWallpaperHelper.applyIfChangedAsync(appCtx);
            if (LockScreenWallpaperHelper.isHideNotificationWhenActive(appCtx)) {
                try {
                    NotificationManagerCompat.from(appCtx).cancel(NOTIFICATION_ID);
                } catch (Exception ignored) {
                }
                return;
            }
        }

        if (!hasNotificationPermission(appCtx)) {
            return;
        }

        ensureChannel(appCtx);

        // Tap card -> open app
        Intent openAppIntent = new Intent(appCtx, MainActivity.class);
        openAppIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        if (!showStarred && showDaily) {
            openAppIntent.putExtra(EXTRA_OPEN_DAILY_SENTENCE, true);
        }
        PendingIntent openPi = PendingIntent.getActivity(
                appCtx, 100, openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        // Action: Refresh / generate another daily conversational sentence
        Intent refreshDailyIntent = new Intent(appCtx, LockScreenVocabReceiver.class);
        refreshDailyIntent.setAction(ACTION_REFRESH_DAILY);
        PendingIntent refreshDailyPi = PendingIntent.getBroadcast(
                appCtx, 104, refreshDailyIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(appCtx, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_star_outline)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setSilent(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(openPi);

        if (showStarred) {
            int idx = StarredVocabManager.getCurrentIndex(appCtx);
            if (idx < 0 || idx >= list.size()) {
                idx = 0;
                StarredVocabManager.setCurrentIndex(appCtx, 0);
            }
            StarredVocabManager.StarredWord item = list.get(idx);

            String title = "⭐ " + item.word
                    + (item.meaning.isEmpty() ? "" : " — " + item.meaning)
                    + (showDaily ? " (" + (idx + 1) + "/" + list.size() + ")" : "");

            StringBuilder expanded = new StringBuilder();
            if (!item.phonetic.isEmpty()) {
                expanded.append("[").append(item.phonetic).append("]");
                if (!item.wordType.isEmpty()) {
                    expanded.append(" • ").append(item.wordType);
                }
                expanded.append("\n");
            }
            EnglishExampleManager.ExampleSentence ex = EnglishExampleManager.getExample(appCtx, item.word);
            if (ex != null && !ex.english.isEmpty()) {
                expanded.append("💬 ").append(ex.english);
                if (!ex.vietnamese.isEmpty()) {
                    expanded.append("\n↳ ").append(ex.vietnamese);
                }
            } else if (!showDaily) {
                expanded.append("Nghĩa: ").append(item.meaning);
            }

            String shortPreview;
            if (showDaily) {
                if (expanded.length() > 0) {
                    expanded.append("\n────────────\n");
                }
                expanded.append("🗣️ Câu giao tiếp hôm nay:\n");
                expanded.append("\"").append(daily.english).append("\"");
                if (!daily.vietnamese.isEmpty()) {
                    expanded.append("\n↳ ").append(daily.vietnamese);
                }
                if (!daily.tip.isEmpty()) {
                    expanded.append("\n💡 ").append(daily.tip);
                }
                // Collapsed preview shows the daily sentence while title shows the starred word,
                // so even unexpanded you see BOTH in a single glance!
                shortPreview = "🗣️ " + daily.english
                        + (daily.vietnamese.isEmpty() ? "" : " — " + daily.vietnamese);
            } else {
                expanded.append("\n\n(Từ gắn sao ").append(idx + 1).append("/").append(list.size()).append(")");
                shortPreview = (ex != null && !ex.english.isEmpty())
                        ? "💬 " + ex.english
                        : "Nghĩa: " + item.meaning + " (" + (idx + 1) + "/" + list.size() + ")";
            }

            // Action 1: Next starred word directly from Lock Screen
            Intent nextIntent = new Intent(appCtx, LockScreenVocabReceiver.class);
            nextIntent.setAction(ACTION_NEXT);
            PendingIntent nextPi = PendingIntent.getBroadcast(
                    appCtx, 101, nextIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

            // Action 2: Mark mastered (unstar) directly from Lock Screen
            Intent unstarIntent = new Intent(appCtx, LockScreenVocabReceiver.class);
            unstarIntent.setAction(ACTION_UNSTAR);
            unstarIntent.putExtra(EXTRA_WORD, item.word);
            PendingIntent unstarPi = PendingIntent.getBroadcast(
                    appCtx, 102, unstarIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

            builder.setContentTitle(title)
                    .setContentText(shortPreview)
                    .setStyle(new NotificationCompat.BigTextStyle()
                            .setBigContentTitle(title)
                            .bigText(expanded.toString()))
                    .addAction(0, showDaily ? "➡️ Từ tiếp" : "➡️ Từ tiếp theo", nextPi)
                    .addAction(0, "✓ Đã thuộc", unstarPi);

            if (showDaily) {
                builder.addAction(0, "🔄 Đổi câu", refreshDailyPi);
            }
        } else {
            // Only Daily Conversational Sentence is active (no starred words right now)
            String title = "🗣️ Câu giao tiếp hôm nay (" + DailySentenceManager.getTodayDisplayDate() + ")";
            String shortPreview = daily.english
                    + (daily.vietnamese.isEmpty() ? "" : " — " + daily.vietnamese);

            StringBuilder expanded = new StringBuilder();
            expanded.append("\"").append(daily.english).append("\"");
            if (!daily.vietnamese.isEmpty()) {
                expanded.append("\n↳ ").append(daily.vietnamese);
            }
            if (!daily.tip.isEmpty()) {
                expanded.append("\n💡 ").append(daily.tip);
            }
            if (!daily.situation.isEmpty()) {
                expanded.append("\n📌 Chủ đề: ").append(daily.situation);
            }

            builder.setContentTitle(title)
                    .setContentText(shortPreview)
                    .setStyle(new NotificationCompat.BigTextStyle()
                            .setBigContentTitle(title)
                            .bigText(expanded.toString()))
                    .addAction(0, "🔄 Gen câu mới", refreshDailyPi);
        }

        try {
            NotificationManagerCompat.from(appCtx).notify(NOTIFICATION_ID, builder.build());
        } catch (SecurityException ignored) {
        }
    }

    public static void cancelLockScreenCard(Context context) {
        Context appCtx = context.getApplicationContext();
        try {
            NotificationManagerCompat.from(appCtx).cancel(NOTIFICATION_ID);
        } catch (Exception ignored) {
        }
        scheduleAutoRotate(appCtx, false);
        if (!DailySentenceManager.isLockScreenEnabled(appCtx)) {
            scheduleDailyRollover(appCtx, false);
        }
    }

    private static void scheduleAutoRotate(Context context, boolean enable) {
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        Intent intent = new Intent(context, LockScreenVocabReceiver.class);
        intent.setAction(ACTION_ROTATE);
        PendingIntent pi = PendingIntent.getBroadcast(
                context, 103, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        am.cancel(pi);
        if (enable) {
            long interval = AlarmManager.INTERVAL_HALF_HOUR; // Rotate every 30 minutes
            am.setInexactRepeating(
                    AlarmManager.RTC,
                    System.currentTimeMillis() + interval,
                    interval,
                    pi
            );
        }
    }

    private static void scheduleDailyRollover(Context context, boolean enable) {
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        Intent intent = new Intent(context, LockScreenVocabReceiver.class);
        intent.setAction(ACTION_DAILY_ROLLOVER);
        PendingIntent pi = PendingIntent.getBroadcast(
                context, 105, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        am.cancel(pi);
        if (enable) {
            Calendar nextDay = Calendar.getInstance();
            nextDay.add(Calendar.DAY_OF_YEAR, 1);
            nextDay.set(Calendar.HOUR_OF_DAY, 0);
            nextDay.set(Calendar.MINUTE, 5);
            nextDay.set(Calendar.SECOND, 0);
            nextDay.set(Calendar.MILLISECOND, 0);
            am.setInexactRepeating(
                    AlarmManager.RTC,
                    nextDay.getTimeInMillis(),
                    AlarmManager.INTERVAL_DAY,
                    pi
            );
        }
    }
}
