package com.hieunn.learnenglish.ai;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.hieunn.learnenglish.R;

import java.util.List;

public class AiChatAdapter extends RecyclerView.Adapter<AiChatAdapter.ChatViewHolder> {

    public interface OnChatActionListener {
        void onSpeakRequested(String text, float rate);
        void onSuggestionClicked(String suggestion);
    }

    private final List<AiChatMessage> messages;
    private final OnChatActionListener listener;

    public AiChatAdapter(List<AiChatMessage> messages, OnChatActionListener listener) {
        this.messages = messages;
        this.listener = listener;
    }

    @NonNull
    @Override
    public ChatViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_ai_chat_message, parent, false);
        return new ChatViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ChatViewHolder holder, int position) {
        AiChatMessage msg = messages.get(position);
        if (msg.isUser) {
            holder.layoutUserBubble.setVisibility(View.VISIBLE);
            holder.layoutAiBubble.setVisibility(View.GONE);
            holder.tvUserText.setText(msg.text);
        } else {
            holder.layoutUserBubble.setVisibility(View.GONE);
            holder.layoutAiBubble.setVisibility(View.VISIBLE);
            holder.tvAiText.setText(msg.text);

            // Audio controls
            holder.btnSpeakNormal.setOnClickListener(v -> {
                if (listener != null) listener.onSpeakRequested(msg.text, 0.95f);
            });
            holder.btnSpeakSlow.setOnClickListener(v -> {
                if (listener != null) listener.onSpeakRequested(msg.text, 0.7f);
            });

            // Translation toggle
            boolean hasTranslation = !msg.translation.trim().isEmpty();
            holder.btnToggleTranslation.setVisibility(hasTranslation ? View.VISIBLE : View.GONE);
            if (hasTranslation && msg.showTranslation) {
                holder.tvAiTranslation.setVisibility(View.VISIBLE);
                holder.tvAiTranslation.setText("🇻🇳 " + msg.translation);
                holder.btnToggleTranslation.setText("Ẩn dịch");
            } else {
                holder.tvAiTranslation.setVisibility(View.GONE);
                holder.btnToggleTranslation.setText("Dịch");
            }
            holder.btnToggleTranslation.setOnClickListener(v -> {
                msg.showTranslation = !msg.showTranslation;
                notifyItemChanged(holder.getAdapterPosition());
            });

            // Feedback box
            boolean hasFeedback = !msg.feedback.trim().isEmpty();
            boolean hasBetter = !msg.betterSentence.trim().isEmpty();
            if (hasFeedback || hasBetter) {
                holder.layoutFeedbackBox.setVisibility(View.VISIBLE);
                if (hasFeedback) {
                    holder.tvFeedback.setVisibility(View.VISIBLE);
                    holder.tvFeedback.setText("✏️ Góp ý: " + msg.feedback);
                } else {
                    holder.tvFeedback.setVisibility(View.GONE);
                }
                if (hasBetter) {
                    holder.tvBetterSentence.setVisibility(View.VISIBLE);
                    holder.tvBetterSentence.setText("✅ Tự nhiên hơn: " + msg.betterSentence);
                } else {
                    holder.tvBetterSentence.setVisibility(View.GONE);
                }
            } else {
                holder.layoutFeedbackBox.setVisibility(View.GONE);
            }

            // Suggestions toggle button (hidden by default; user taps "💡 Gợi ý" to reveal)
            boolean hasSuggestions = msg.suggestions != null && !msg.suggestions.isEmpty();
            holder.btnToggleSuggestions.setVisibility(hasSuggestions ? View.VISIBLE : View.GONE);
            holder.btnToggleSuggestions.setText(msg.showSuggestions ? "Ẩn gợi ý" : "💡 Gợi ý");
            holder.btnToggleSuggestions.setOnClickListener(v -> {
                msg.showSuggestions = !msg.showSuggestions;
                notifyItemChanged(holder.getAdapterPosition());
            });

            if (hasSuggestions && msg.showSuggestions) {
                holder.layoutSuggestions.setVisibility(View.VISIBLE);
                holder.layoutSuggestionChips.removeAllViews();
                float density = holder.itemView.getResources().getDisplayMetrics().density;
                for (String suggestion : msg.suggestions) {
                    if (suggestion == null || suggestion.trim().isEmpty()) continue;
                    TextView chip = new TextView(holder.itemView.getContext());
                    chip.setText("💬 " + suggestion.trim());
                    chip.setTextSize(13);
                    chip.setTextColor(0xFF3730A3);
                    chip.setBackgroundResource(R.drawable.bg_badge_blue);
                    int pH = (int) (10 * density);
                    int pV = (int) (6 * density);
                    chip.setPadding(pH, pV, pH, pV);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT);
                    lp.topMargin = (int) (5 * density);
                    chip.setLayoutParams(lp);
                    chip.setOnClickListener(v -> {
                        if (listener != null) listener.onSuggestionClicked(suggestion.trim());
                    });
                    holder.layoutSuggestionChips.addView(chip);
                }
            } else {
                holder.layoutSuggestions.setVisibility(View.GONE);
            }
        }
    }

    @Override
    public int getItemCount() {
        return messages.size();
    }

    static class ChatViewHolder extends RecyclerView.ViewHolder {
        final View layoutUserBubble;
        final TextView tvUserText;
        final View layoutAiBubble;
        final TextView tvAiText;
        final TextView tvAiTranslation;
        final TextView btnSpeakNormal;
        final TextView btnSpeakSlow;
        final TextView btnToggleTranslation;
        final TextView btnToggleSuggestions;
        final View layoutFeedbackBox;
        final TextView tvFeedback;
        final TextView tvBetterSentence;
        final View layoutSuggestions;
        final LinearLayout layoutSuggestionChips;

        ChatViewHolder(@NonNull View itemView) {
            super(itemView);
            layoutUserBubble = itemView.findViewById(R.id.layoutUserBubble);
            tvUserText = itemView.findViewById(R.id.tvUserText);
            layoutAiBubble = itemView.findViewById(R.id.layoutAiBubble);
            tvAiText = itemView.findViewById(R.id.tvAiText);
            tvAiTranslation = itemView.findViewById(R.id.tvAiTranslation);
            btnSpeakNormal = itemView.findViewById(R.id.btnSpeakNormal);
            btnSpeakSlow = itemView.findViewById(R.id.btnSpeakSlow);
            btnToggleTranslation = itemView.findViewById(R.id.btnToggleTranslation);
            btnToggleSuggestions = itemView.findViewById(R.id.btnToggleSuggestions);
            layoutFeedbackBox = itemView.findViewById(R.id.layoutFeedbackBox);
            tvFeedback = itemView.findViewById(R.id.tvFeedback);
            tvBetterSentence = itemView.findViewById(R.id.tvBetterSentence);
            layoutSuggestions = itemView.findViewById(R.id.layoutSuggestions);
            layoutSuggestionChips = itemView.findViewById(R.id.layoutSuggestionChips);
        }
    }
}
