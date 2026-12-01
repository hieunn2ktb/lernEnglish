package com.hieunn.learnenglish;

import android.content.Context;
import android.speech.tts.TextToSpeech;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.List;
import java.util.Locale;

public class VocabCardAdapter extends RecyclerView.Adapter<VocabCardAdapter.ViewHolder> {

    private final List<VocabItem> items;
    private TextToSpeech tts;

    public VocabCardAdapter(List<VocabItem> items) {
        this(items, null);
    }

    public VocabCardAdapter(List<VocabItem> items, TextToSpeech tts) {
        this.items = items;
        this.tts = tts;
    }

    public void setTts(TextToSpeech tts) {
        this.tts = tts;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_vocab_card, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        VocabItem item = items.get(position);
        Context ctx = holder.itemView.getContext();
        holder.tvEnglishWord.setText(item.getEnglishWord());
        holder.tvVietnameseMeaning.setText(item.getVietnameseMeaning());
        holder.tvPhonetic.setText(item.getPhonetic());
        holder.tvWordType.setText(item.getWordType());

        // Reset
        holder.tvVietnameseMeaning.setVisibility(View.INVISIBLE);
        holder.tvTapHint.setVisibility(View.VISIBLE);

        EnglishExampleManager.ExampleSentence ex = item.isJapanese()
                ? null
                : EnglishExampleManager.getExample(ctx, item.getEnglishWord());
        if (ex != null) {
            holder.layoutCardExample.setVisibility(View.VISIBLE);
            holder.tvCardExampleEn.setText("💬 " + ex.english);
            holder.tvCardExampleVi.setText(ex.vietnamese);
            holder.tvCardExampleVi.setVisibility(View.GONE);
            holder.btnSpeakCardSentence.setOnClickListener(v -> {
                if (tts != null) {
                    tts.setLanguage(Locale.US);
                    tts.speak(ex.english, TextToSpeech.QUEUE_FLUSH, null, null);
                }
            });
        } else {
            holder.layoutCardExample.setVisibility(View.GONE);
        }

        holder.itemView.setOnClickListener(v -> {
            boolean isVisible = holder.tvVietnameseMeaning.getVisibility() == View.VISIBLE;
            holder.tvVietnameseMeaning.setVisibility(isVisible ? View.INVISIBLE : View.VISIBLE);
            holder.tvTapHint.setVisibility(isVisible ? View.VISIBLE : View.INVISIBLE);
            if (ex != null && !ex.vietnamese.isEmpty()) {
                holder.tvCardExampleVi.setVisibility(isVisible ? View.GONE : View.VISIBLE);
            }
        });
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        TextView tvEnglishWord, tvVietnameseMeaning, tvPhonetic, tvWordType, tvTapHint;
        View layoutCardExample;
        TextView tvCardExampleEn, tvCardExampleVi, btnSpeakCardSentence;

        public ViewHolder(@NonNull View itemView) {
            super(itemView);
            tvEnglishWord = itemView.findViewById(R.id.tvEnglishWord);
            tvVietnameseMeaning = itemView.findViewById(R.id.tvVietnameseMeaning);
            tvPhonetic = itemView.findViewById(R.id.tvPhonetic);
            tvWordType = itemView.findViewById(R.id.tvWordType);
            tvTapHint = itemView.findViewById(R.id.tvTapHint);
            layoutCardExample = itemView.findViewById(R.id.layoutCardExample);
            tvCardExampleEn = itemView.findViewById(R.id.tvCardExampleEn);
            tvCardExampleVi = itemView.findViewById(R.id.tvCardExampleVi);
            btnSpeakCardSentence = itemView.findViewById(R.id.btnSpeakCardSentence);
        }
    }
}
