package com.hieunn.learnenglish;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Handles Lock Screen card actions ("Next word", "Mastered / Unstar"),
 * periodic word rotation, and restoring the card after device reboot.
 */
public class LockScreenVocabReceiver extends BroadcastReceiver {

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
        } else if (Intent.ACTION_BOOT_COMPLETED.equals(action)) {
            LockScreenVocabHelper.refreshLockScreenCard(context);
        }
    }
}
