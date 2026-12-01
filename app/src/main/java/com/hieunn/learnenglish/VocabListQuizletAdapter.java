package com.hieunn.learnenglish;

import android.content.Context;
import android.speech.tts.TextToSpeech;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.List;
import java.util.Locale;

public class VocabListQuizletAdapter extends RecyclerView.Adapter<VocabListQuizletAdapter.ViewHolder> {
    private final List<VocabItem> items;
    private final TextToSpeech tts;

    public VocabListQuizletAdapter(List<VocabItem> items, TextToSpeech tts) {
        this.items = items;
        this.tts = tts;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_vocab_list_quizlet, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        VocabItem item = items.get(position);
        Context ctx = holder.itemView.getContext();
        holder.tvEnglish.setText(item.getEnglishWord());
        holder.tvVietnamese.setText(item.getVietnameseMeaning());

        holder.btnPronounce.setOnClickListener(v -> speakText(ctx, item.getEnglishWord(), item.isJapanese()));

        boolean isStarredNow = StarredVocabManager.isStarred(ctx, item.getEnglishWord());
        if (isStarredNow) {
            holder.btnStar.setColorFilter(0xFFFBBF24);
        } else {
            holder.btnStar.clearColorFilter();
        }
        holder.btnStar.setOnClickListener(v -> {
            boolean nowStarred = StarredVocabManager.toggleStar(ctx, item);
            if (nowStarred) {
                holder.btnStar.setColorFilter(0xFFFBBF24);
                Toast.makeText(ctx, "⭐ Đã gắn sao & ghim lên màn hình khóa!", Toast.LENGTH_SHORT).show();
            } else {
                holder.btnStar.clearColorFilter();
                Toast.makeText(ctx, "Đã bỏ gắn sao", Toast.LENGTH_SHORT).show();
            }
        });

        // Show everyday communicative sentence for English words only
        if (item.isJapanese()) {
            holder.layoutListExample.setVisibility(View.GONE);
            holder.btnGenListExampleAi.setVisibility(View.GONE);
        } else {
            bindExample(holder, ctx, item);
        }
    }

    private void bindExample(ViewHolder holder, Context ctx, VocabItem item) {
        EnglishExampleManager.ExampleSentence ex = EnglishExampleManager.getExample(ctx, item.getEnglishWord());
        if (ex != null) {
            holder.layoutListExample.setVisibility(View.VISIBLE);
            holder.btnGenListExampleAi.setVisibility(View.GONE);
            holder.tvListExampleEn.setText("💬 " + ex.english);
            holder.tvListExampleVi.setText(ex.vietnamese);
            holder.tvListExampleVi.setVisibility(ex.vietnamese.isEmpty() ? View.GONE : View.VISIBLE);
            View.OnClickListener speakSentence = v -> speakText(ctx, ex.english, false);
            holder.btnSpeakListSentence.setOnClickListener(speakSentence);
            holder.layoutListExample.setOnClickListener(speakSentence);
        } else {
            holder.layoutListExample.setVisibility(View.GONE);
            holder.btnGenListExampleAi.setVisibility(View.VISIBLE);
            holder.btnGenListExampleAi.setEnabled(true);
            holder.btnGenListExampleAi.setText("✨ Tạo câu giao tiếp bằng AI");
            holder.btnGenListExampleAi.setOnClickListener(v -> {
                holder.btnGenListExampleAi.setEnabled(false);
                holder.btnGenListExampleAi.setText("✨ Đang tạo câu...");
                EnglishExampleManager.generateWithAi(ctx, item.getEnglishWord(), item.getVietnameseMeaning(),
                        new EnglishExampleManager.GenerateCallback() {
                            @Override
                            public void onGenerated(EnglishExampleManager.ExampleSentence example) {
                                bindExample(holder, ctx, item);
                            }

                            @Override
                            public void onError(String message) {
                                holder.btnGenListExampleAi.setEnabled(true);
                                holder.btnGenListExampleAi.setText("✨ Tạo câu giao tiếp bằng AI");
                                Toast.makeText(ctx, message, Toast.LENGTH_SHORT).show();
                            }
                        });
            });
        }
    }

    private void speakText(Context ctx, String text, boolean isJapanese) {
        if (tts != null) {
            String clean = text;
            if (isJapanese) {
                tts.setLanguage(Locale.JAPANESE);
                clean = VocabItem.getCleanSpeechText(text);
            } else {
                tts.setLanguage(Locale.US);
            }
            tts.speak(clean, TextToSpeech.QUEUE_FLUSH, null, null);
        } else {
            Toast.makeText(ctx, "TextToSpeech chưa sẵn sàng", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        TextView tvEnglish;
        TextView tvVietnamese;
        ImageButton btnPronounce;
        ImageButton btnStar;
        View layoutListExample;
        TextView tvListExampleEn;
        TextView tvListExampleVi;
        TextView btnSpeakListSentence;
        TextView btnGenListExampleAi;

        public ViewHolder(@NonNull View itemView) {
            super(itemView);
            tvEnglish = itemView.findViewById(R.id.tvEnglish);
            tvVietnamese = itemView.findViewById(R.id.tvVietnamese);
            btnPronounce = itemView.findViewById(R.id.btnPronounce);
            btnStar = itemView.findViewById(R.id.btnStar);
            layoutListExample = itemView.findViewById(R.id.layoutListExample);
            tvListExampleEn = itemView.findViewById(R.id.tvListExampleEn);
            tvListExampleVi = itemView.findViewById(R.id.tvListExampleVi);
            btnSpeakListSentence = itemView.findViewById(R.id.btnSpeakListSentence);
            btnGenListExampleAi = itemView.findViewById(R.id.btnGenListExampleAi);
        }
    }
}
