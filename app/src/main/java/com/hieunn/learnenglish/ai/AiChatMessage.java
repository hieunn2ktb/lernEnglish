package com.hieunn.learnenglish.ai;

import java.util.ArrayList;
import java.util.List;

public class AiChatMessage {
    public final boolean isUser;
    public final String text;
    public final String translation;
    public final String feedback;
    public final String betterSentence;
    public final List<String> suggestions;
    public boolean showTranslation;
    public boolean showSuggestions;

    public AiChatMessage(boolean isUser, String text) {
        this(isUser, text, "", "", "", new ArrayList<>());
    }

    public AiChatMessage(
            boolean isUser,
            String text,
            String translation,
            String feedback,
            String betterSentence,
            List<String> suggestions
    ) {
        this.isUser = isUser;
        this.text = text == null ? "" : text;
        this.translation = translation == null ? "" : translation;
        this.feedback = feedback == null ? "" : feedback;
        this.betterSentence = betterSentence == null ? "" : betterSentence;
        this.suggestions = suggestions == null ? new ArrayList<>() : suggestions;
        this.showTranslation = false;
        this.showSuggestions = false;
    }
}
