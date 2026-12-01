package com.hieunn.learnenglish;

import android.content.Context;
import android.speech.tts.TextToSpeech;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.List;
import java.util.Locale;

public class FlashcardQuizletAdapter extends RecyclerView.Adapter<FlashcardQuizletAdapter.ViewHolder> {
    private final List<VocabItem> items;
    private final TextToSpeech tts;

    public FlashcardQuizletAdapter(List<VocabItem> items, TextToSpeech tts) {
        this.items = items;
        this.tts = tts;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_flashcard_quizlet, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        VocabItem item = items.get(position);
        Context ctx = holder.itemView.getContext();
        final boolean[] showingMeaning = {false};

        holder.tvWord.setText(item.getEnglishWord());
        holder.tvWord.setTextColor(0xFF1F2937);

        if (item.isJapanese()) {
            holder.layoutExampleBox.setVisibility(View.GONE);
            holder.btnGenExampleAi.setVisibility(View.GONE);
        } else {
            bindEnglishExample(holder, ctx, item, false);
        }

        holder.itemView.setOnClickListener(v -> {
            showingMeaning[0] = !showingMeaning[0];
            if (showingMeaning[0]) {
                holder.tvWord.setText(item.getVietnameseMeaning());
                holder.tvWord.setTextColor(0xFF374151);
                if (!item.isJapanese()) {
                    EnglishExampleManager.ExampleSentence ex = EnglishExampleManager.getExample(ctx, item.getEnglishWord());
                    if (ex != null && !ex.vietnamese.isEmpty()) {
                        holder.tvExampleVi.setVisibility(View.VISIBLE);
                    }
                }
            } else {
                holder.tvWord.setText(item.getEnglishWord());
                holder.tvWord.setTextColor(0xFF1F2937);
                if (!item.isJapanese()) {
                    holder.tvExampleVi.setVisibility(View.GONE);
                }
                speakText(item.getEnglishWord(), item.isJapanese());
            }
        });
    }

    private void bindEnglishExample(ViewHolder holder, Context ctx, VocabItem item, boolean showVi) {
        EnglishExampleManager.ExampleSentence ex = EnglishExampleManager.getExample(ctx, item.getEnglishWord());
        if (ex != null) {
            holder.layoutExampleBox.setVisibility(View.VISIBLE);
            holder.btnGenExampleAi.setVisibility(View.GONE);
            holder.tvExampleEn.setText("💬 " + ex.english);
            holder.tvExampleVi.setText(ex.vietnamese);
            holder.tvExampleVi.setVisibility(showVi && !ex.vietnamese.isEmpty() ? View.VISIBLE : View.GONE);
            holder.btnSpeakSentence.setOnClickListener(v -> speakText(ex.english, false));
        } else {
            holder.layoutExampleBox.setVisibility(View.GONE);
            holder.btnGenExampleAi.setVisibility(View.VISIBLE);
            holder.btnGenExampleAi.setText("✨ Tạo câu giao tiếp bằng AI");
            holder.btnGenExampleAi.setEnabled(true);
            holder.btnGenExampleAi.setOnClickListener(v -> {
                holder.btnGenExampleAi.setEnabled(false);
                holder.btnGenExampleAi.setText("✨ Đang tạo câu...");
                EnglishExampleManager.generateWithAi(ctx, item.getEnglishWord(), item.getVietnameseMeaning(),
                        new EnglishExampleManager.GenerateCallback() {
                            @Override
                            public void onGenerated(EnglishExampleManager.ExampleSentence example) {
                                bindEnglishExample(holder, ctx, item, true);
                            }

                            @Override
                            public void onError(String message) {
                                holder.btnGenExampleAi.setEnabled(true);
                                holder.btnGenExampleAi.setText("✨ Tạo câu giao tiếp bằng AI");
                                Toast.makeText(ctx, message, Toast.LENGTH_SHORT).show();
                            }
                        });
            });
        }
    }

    private void speakText(String text, boolean isJapanese) {
        if (tts == null || text == null || text.trim().isEmpty()) return;
        String clean = text;
        if (isJapanese) {
            tts.setLanguage(Locale.JAPANESE);
            clean = VocabItem.getCleanSpeechText(text);
        } else {
            tts.setLanguage(Locale.US);
        }
        tts.speak(clean, TextToSpeech.QUEUE_FLUSH, null, null);
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        TextView tvWord;
        View layoutExampleBox;
        TextView tvExampleEn;
        TextView tvExampleVi;
        TextView btnSpeakSentence;
        TextView btnGenExampleAi;

        public ViewHolder(@NonNull View itemView) {
            super(itemView);
            tvWord = itemView.findViewById(R.id.tvWord);
            layoutExampleBox = itemView.findViewById(R.id.layoutExampleBox);
            tvExampleEn = itemView.findViewById(R.id.tvExampleEn);
            tvExampleVi = itemView.findViewById(R.id.tvExampleVi);
            btnSpeakSentence = itemView.findViewById(R.id.btnSpeakSentence);
            btnGenExampleAi = itemView.findViewById(R.id.btnGenExampleAi);
        }
    }
}
