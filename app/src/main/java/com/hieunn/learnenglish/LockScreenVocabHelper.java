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

import java.util.List;

/**
 * Displays starred vocabulary words as a silent, public Lock Screen card notification
 * with instant "Next Word" and "Mastered (Unstar)" buttons right on the lock screen.
 */
public class LockScreenVocabHelper {

    public static final String CHANNEL_ID = "lockscreen_starred_vocab_v1";
    public static final int NOTIFICATION_ID = 7701;
    public static final int REQ_POST_NOTIFICATIONS = 7702;

    public static final String ACTION_NEXT = "com.hieunn.learnenglish.ACTION_LOCKSCREEN_NEXT";
    public static final String ACTION_UNSTAR = "com.hieunn.learnenglish.ACTION_LOCKSCREEN_UNSTAR";
    public static final String ACTION_ROTATE = "com.hieunn.learnenglish.ACTION_LOCKSCREEN_ROTATE";
    public static final String EXTRA_WORD = "extra_starred_word";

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
                        "Từ vựng gắn sao (Màn hình khóa)",
                        NotificationManager.IMPORTANCE_DEFAULT
                );
                channel.setDescription("Hiển thị các từ vựng bạn gắn dấu sao ngay trên màn hình khóa để ôn tập mỗi khi bật máy.");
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
        if (!StarredVocabManager.isLockScreenEnabled(appCtx)) {
            cancelLockScreenCard(appCtx);
            return;
        }

        List<StarredVocabManager.StarredWord> list = StarredVocabManager.getAll(appCtx);
        if (list.isEmpty()) {
            cancelLockScreenCard(appCtx);
            return;
        }

        if (!hasNotificationPermission(appCtx)) {
            return;
        }

        ensureChannel(appCtx);

        int idx = StarredVocabManager.getCurrentIndex(appCtx);
        if (idx < 0 || idx >= list.size()) {
            idx = 0;
            StarredVocabManager.setCurrentIndex(appCtx, 0);
        }
        StarredVocabManager.StarredWord item = list.get(idx);

        String title = "⭐ " + item.word + (item.meaning.isEmpty() ? "" : "  —  " + item.meaning);

        StringBuilder expanded = new StringBuilder();
        if (!item.phonetic.isEmpty()) {
            expanded.append("[").append(item.phonetic).append("]");
            if (!item.wordType.isEmpty()) {
                expanded.append("  •  ").append(item.wordType);
            }
            expanded.append("\n");
        }
        EnglishExampleManager.ExampleSentence ex = EnglishExampleManager.getExample(appCtx, item.word);
        if (ex != null && !ex.english.isEmpty()) {
            expanded.append("💬 ").append(ex.english);
            if (!ex.vietnamese.isEmpty()) {
                expanded.append("\n↳ ").append(ex.vietnamese);
            }
        } else {
            expanded.append("Nghĩa: ").append(item.meaning);
        }
        expanded.append("\n\n(Từ gắn sao ").append(idx + 1).append("/").append(list.size()).append(")");

        String shortPreview = (ex != null && !ex.english.isEmpty())
                ? "💬 " + ex.english
                : "Nghĩa: " + item.meaning + " (" + (idx + 1) + "/" + list.size() + ")";

        // Open app when tapping the card
        Intent openAppIntent = new Intent(appCtx, MainActivity.class);
        openAppIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openPi = PendingIntent.getActivity(
                appCtx, 100, openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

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

        NotificationCompat.Builder builder = new NotificationCompat.Builder(appCtx, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_star_outline)
                .setContentTitle(title)
                .setContentText(shortPreview)
                .setStyle(new NotificationCompat.BigTextStyle()
                        .setBigContentTitle(title)
                        .bigText(expanded.toString()))
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setSilent(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(openPi)
                .addAction(0, "➡️ Từ tiếp theo", nextPi)
                .addAction(0, "✓ Đã thuộc", unstarPi);

        try {
            NotificationManagerCompat.from(appCtx).notify(NOTIFICATION_ID, builder.build());
        } catch (SecurityException ignored) {
        }

        scheduleAutoRotate(appCtx, list.size() > 1);
    }

    public static void cancelLockScreenCard(Context context) {
        Context appCtx = context.getApplicationContext();
        try {
            NotificationManagerCompat.from(appCtx).cancel(NOTIFICATION_ID);
        } catch (Exception ignored) {
        }
        scheduleAutoRotate(appCtx, false);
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
}
