package com.hieunn.learnenglish;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;

import com.hieunn.learnenglish.ai.GeminiConfig;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Handles Lock Screen card actions ("Next word", "Mastered / Unstar", "New daily sentence"),
 * periodic word rotation, daily sentence rollover, and restoring the card after device reboot.
 */
public class LockScreenVocabReceiver extends BroadcastReceiver {

    private static final long ASYNC_SAFETY_TIMEOUT_MS = 8000L;

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) return;
        String action = intent.getAction();

        if (LockScreenVocabHelper.ACTION_NEXT.equals(action)
                || LockScreenVocabHelper.ACTION_ROTATE.equals(action)) {
            StarredVocabManager.advanceToNextWord(context);
        } else if (LockScreenVocabHelper.ACTION_UNSTAR.equals(action)) {
            String word = intent.getStringExtra(LockScreenVocabHelper.EXTRA_WORD);
            StarredVocabManager.unstarByWord(context, word);
        } else if (LockScreenVocabHelper.ACTION_REFRESH_DAILY.equals(action)) {
            handleRefreshDailySentence(context);
        } else if (LockScreenVocabHelper.ACTION_DAILY_ROLLOVER.equals(action)
                || Intent.ACTION_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_DATE_CHANGED.equals(action)
                || Intent.ACTION_TIMEZONE_CHANGED.equals(action)) {
            handleDailyRolloverOrBoot(context);
        }
    }

    private void handleRefreshDailySentence(Context context) {
        Context appCtx = context.getApplicationContext();
        if (!GeminiConfig.hasApiKey(appCtx)) {
            DailySentenceManager.switchToNextOfflineNow(appCtx);
            return;
        }

        final PendingResult pendingResult = goAsync();
        final AtomicBoolean finished = new AtomicBoolean(false);
        final Handler mainHandler = new Handler(Looper.getMainLooper());

        Runnable timeoutFallback = () -> {
            if (finished.compareAndSet(false, true)) {
                DailySentenceManager.switchToNextOfflineNow(appCtx);
                pendingResult.finish();
            }
        };
        mainHandler.postDelayed(timeoutFallback, ASYNC_SAFETY_TIMEOUT_MS);

        DailySentenceManager.generateNewSentenceNow(appCtx, (sentence, byAi) -> {
            mainHandler.removeCallbacks(timeoutFallback);
            if (finished.compareAndSet(false, true)) {
                pendingResult.finish();
            }
        });
    }

    private void handleDailyRolloverOrBoot(Context context) {
        Context appCtx = context.getApplicationContext();
        // Immediately show offline sentence + starred word so lock screen updates with zero delay
        LockScreenVocabHelper.refreshLockScreenCard(appCtx);

        if (DailySentenceManager.isLockScreenEnabled(appCtx) && GeminiConfig.hasApiKey(appCtx)) {
            final PendingResult pendingResult = goAsync();
            final AtomicBoolean finished = new AtomicBoolean(false);
            final Handler mainHandler = new Handler(Looper.getMainLooper());

            Runnable timeoutFinish = () -> {
                if (finished.compareAndSet(false, true)) {
                    pendingResult.finish();
                }
            };
            mainHandler.postDelayed(timeoutFinish, ASYNC_SAFETY_TIMEOUT_MS);

            DailySentenceManager.upgradeTodayWithAiIfNeeded(appCtx, (sentence, byAi) -> {
                mainHandler.removeCallbacks(timeoutFinish);
                if (finished.compareAndSet(false, true)) {
                    pendingResult.finish();
                }
            });
        }
    }
}
