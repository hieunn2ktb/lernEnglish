package com.hieunn.learnenglish.ai;


import com.hieunn.learnenglish.ThemeManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.StyleSpan;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.widget.NestedScrollView;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.hieunn.learnenglish.R;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Reusable interactive Gemini AI Study Assistant bottom sheet that plugs into
 * any learning screen (Vocab, English Grammar, Japanese Grammar, Kanji, Listening).
 */
public class GeminiStudyAssistant {

    public static void explainVocab(
            Context context,
            String word,
            String meaning,
            String phonetic,
            String wordType,
            boolean isJapanese
    ) {
        String langName = isJapanese ? "Tiếng Nhật" : "Tiếng Anh";
        String title = "✨ AI Giải thích từ vựng";
        String subtitle = word + (meaning != null && !meaning.isEmpty() ? " — " + meaning : "");

        String systemPrompt = "Bạn là gia sư " + langName + " thân thiện cho người Việt. "
                + "Trả lời ngắn gọn, rõ ràng, trình bày dễ đọc bằng tiếng Việt (không dùng bảng markdown phức tạp).";

        StringBuilder initialPrompt = new StringBuilder();
        initialPrompt.append("Hãy giúp tôi học kỹ từ vựng ").append(langName).append(" sau:\n")
                .append("- Từ: ").append(word).append("\n");
        if (phonetic != null && !phonetic.trim().isEmpty()) {
            initialPrompt.append("- Phiên âm/Cách đọc: ").append(phonetic).append("\n");
        }
        if (wordType != null && !wordType.trim().isEmpty()) {
            initialPrompt.append("- Từ loại: ").append(wordType).append("\n");
        }
        if (meaning != null && !meaning.trim().isEmpty()) {
            initialPrompt.append("- Nghĩa: ").append(meaning).append("\n");
        }
        initialPrompt.append("\nHãy cung cấp:\n")
                .append("1. Cách dùng & sắc thái nghĩa thực tế\n")
                .append("2. 2 câu ví dụ giao tiếp kèm dịch tiếng Việt\n")
                .append("3. Cụm từ đi kèm thường gặp hoặc mẹo nhớ nhanh");

        List<String> quickChips = Arrays.asList(
                "📖 Thêm 3 ví dụ giao tiếp",
                "🧠 Mẹo nhớ nhanh",
                "⚖️ Phân biệt từ dễ nhầm",
                "❓ Ra 1 câu đố điền từ"
        );

        show(context, title, subtitle, systemPrompt, initialPrompt.toString(), quickChips);
    }

    public static void createVocabStory(
            Context context,
            String lessonTitle,
            String vocabList,
            boolean isJapanese
    ) {
        String langName = isJapanese ? "Tiếng Nhật" : "Tiếng Anh";
        String title = "✨ AI Truyện ngắn ôn từ vựng";
        String subtitle = lessonTitle != null ? lessonTitle : "Ôn từ trong ngữ cảnh";

        String systemPrompt = "Bạn là giáo viên " + langName + " sáng tạo cho người Việt. "
                + "Hãy viết truyện ngắn sinh động, dễ hiểu, trình bày rõ ràng.";

        String prompt = "Dựa trên danh sách từ vựng sau của bài \"" + subtitle + "\":\n"
                + vocabList + "\n\n"
                + "Hãy viết một câu chuyện ngắn (5-7 câu) bằng " + langName
                + " lồng ghép tự nhiên nhiều từ trong danh sách trên (đặt các từ vựng bài học trong ngoặc 【...】 để dễ nhận diện).\n"
                + "Sau đó kèm bản dịch tiếng Việt mượt mà bên dưới.";

        List<String> quickChips = Arrays.asList(
                "🔄 Tạo câu chuyện khác",
                "❓ Hỏi 2 câu đọc hiểu",
                "📝 Cho bài tập điền từ"
        );

        show(context, title, subtitle, systemPrompt, prompt, quickChips);
    }

    public static void explainEnglishGrammarQuiz(
            Context context,
            String question,
            String[] options,
            String correctAnswer,
            boolean alreadyAnswered
    ) {
        String title = "✨ AI Gia sư Ngữ pháp";
        String subtitle = question != null && question.length() > 60
                ? question.substring(0, 60) + "..."
                : (question == null ? "" : question);

        String systemPrompt = "Bạn là giáo viên ngữ pháp Tiếng Anh cho người Việt. "
                + "Giải thích ngắn gọn, dễ hiểu, chỉ ra dấu hiệu nhận biết và công thức cốt lõi.";

        StringBuilder prompt = new StringBuilder();
        prompt.append("Câu hỏi ngữ pháp Tiếng Anh:\n\"").append(question).append("\"\n");
        if (options != null && options.length > 0) {
            prompt.append("Các lựa chọn: ");
            for (int i = 0; i < options.length; i++) {
                if (options[i] != null && !options[i].trim().isEmpty()) {
                    if (i > 0) prompt.append(" | ");
                    prompt.append((char) ('A' + i)).append(". ").append(options[i]);
                }
            }
            prompt.append("\n");
        }
        prompt.append("Đáp án đúng: ").append(correctAnswer).append("\n\n");

        if (alreadyAnswered) {
            prompt.append("Hãy giải thích chi tiết bằng tiếng Việt:\n")
                    .append("1. Vì sao đáp án \"").append(correctAnswer).append("\" là đúng (công thức & dấu hiệu nhận biết)\n")
                    .append("2. Dịch nghĩa câu hoàn chỉnh\n")
                    .append("3. Cho 1 câu ví dụ tương tự để ghi nhớ.");
        } else {
            prompt.append("Người học CHƯA chọn đáp án. Hãy đưa ra GỢI Ý thông minh bằng tiếng Việt "
                    + "(chỉ ra dấu hiệu nhận biết thì/cấu trúc và công thức gợi mở) để người học tự suy luận, "
                    + "NHƯNG CHƯA tiết lộ thẳng đáp án đúng trừ khi người học hỏi tiếp.");
        }

        List<String> quickChips = Arrays.asList(
                "✅ Giải thích đáp án đúng",
                "📌 Tóm tắt công thức",
                "❓ Cho 1 câu tương tự",
                "⚠️ Lỗi sai hay gặp"
        );

        show(context, title, subtitle, systemPrompt, prompt.toString(), quickChips);
    }

    public static void explainJapaneseGrammarPoint(
            Context context,
            String lessonTitle,
            String pointTitle,
            String meaning,
            String structure,
            String explanation
    ) {
        String title = "✨ AI Gia sư Ngữ pháp Nhật";
        String subtitle = pointTitle + " (" + meaning + ")";

        String systemPrompt = "Bạn là giáo viên tiếng Nhật JLPT giàu kinh nghiệm dạy người Việt. "
                + "Giải thích dễ hiểu, có kèm Hiragana/Furigana khi có Kanji khó, tránh dài dòng.";

        String prompt = "Tôi đang học mẫu ngữ pháp Minna no Nihongo (" + lessonTitle + "):\n"
                + "- Mẫu câu: " + pointTitle + "\n"
                + "- Nghĩa: " + meaning + "\n"
                + "- Cấu trúc: " + structure + "\n"
                + "- Giải thích sách: " + explanation + "\n\n"
                + "Hãy giúp tôi hiểu sâu hơn:\n"
                + "1. Bản chất & tình huống dùng trong đời sống thực tế\n"
                + "2. Lỗi sai hoặc hiểu nhầm người Việt hay gặp với mẫu này\n"
                + "3. 2 ví dụ hội thoại ngắn tự nhiên (kèm dịch tiếng Việt)\n"
                + "4. Gợi ý 1 câu tiếng Việt để tôi tự đặt câu rồi gửi lại nhờ bạn sửa!";

        List<String> quickChips = Arrays.asList(
                "⚖️ So sánh mẫu dễ nhầm",
                "💬 Thêm hội thoại mẫu",
                "❓ Cho 2 câu trắc nghiệm",
                "✍️ Chấm câu tôi đặt"
        );

        show(context, title, subtitle, systemPrompt, prompt, quickChips);
    }

    public static void explainJapaneseGrammarQuiz(
            Context context,
            String sentence,
            String meaning,
            List<String> options,
            String correctAnswer,
            String baseExplanation,
            boolean alreadyAnswered
    ) {
        String title = "✨ AI Giải thích câu tiếng Nhật";
        String subtitle = sentence;

        String systemPrompt = "Bạn là giáo viên tiếng Nhật giải thích ngữ pháp cực kỳ dễ hiểu cho người Việt.";

        StringBuilder prompt = new StringBuilder();
        prompt.append("Câu bài tập tiếng Nhật:\n- Câu: ").append(sentence).append("\n");
        if (meaning != null && !meaning.trim().isEmpty()) {
            prompt.append("- Nghĩa: ").append(meaning).append("\n");
        }
        if (options != null && !options.isEmpty()) {
            prompt.append("- Lựa chọn: ").append(String.join(" | ", options)).append("\n");
        }
        prompt.append("- Đáp án đúng: ").append(correctAnswer).append("\n");
        if (baseExplanation != null && !baseExplanation.trim().isEmpty()) {
            prompt.append("- Ghi chú sẵn có: ").append(baseExplanation).append("\n");
        }
        prompt.append("\n");
        if (alreadyAnswered) {
            prompt.append("Hãy phân tích chi tiết:\n")
                    .append("1. Giải thích vì sao chọn \"").append(correctAnswer).append("\" và vì sao các đáp án khác sai\n")
                    .append("2. Tách nghĩa từng từ vựng & trợ từ quan trọng trong câu\n")
                    .append("3. Cho 1 câu ví dụ mở rộng tương tự.");
        } else {
            prompt.append("Người học chưa chọn đáp án. Hãy giải thích từ vựng trong câu và gợi ý điểm ngữ pháp cần chú ý "
                    + "mà chưa nói thẳng đáp án đúng.");
        }

        List<String> quickChips = Arrays.asList(
                "✅ Giải thích đáp án đúng",
                "🔤 Tách từ & trợ từ",
                "❓ Cho 1 câu luyện thêm"
        );

        show(context, title, subtitle, systemPrompt, prompt.toString(), quickChips);
    }

    public static void explainKanji(
            Context context,
            String kanji,
            String hanViet,
            String onyomi,
            String kunyomi,
            String examples
    ) {
        String title = "✨ AI Mẹo nhớ Kanji: " + kanji;
        String subtitle = "Âm Hán Việt: " + hanViet;

        String systemPrompt = "Bạn là chuyên gia dạy Kanji cho người Việt bằng phương pháp chiết tự bộ thủ và âm Hán Việt sinh động.";

        String prompt = "Hãy giúp tôi nhớ sâu chữ Kanji sau:\n"
                + "- Chữ Kanji: " + kanji + "\n"
                + "- Âm Hán Việt: " + hanViet + "\n"
                + "- Onyomi: " + (onyomi == null ? "" : onyomi) + "\n"
                + "- Kunyomi: " + (kunyomi == null ? "" : kunyomi) + "\n"
                + "- Ví dụ sẵn có: " + (examples == null ? "" : examples) + "\n\n"
                + "Hãy trình bày ngắn gọn:\n"
                + "1. Chiết tự bộ thủ cấu thành chữ " + kanji + "\n"
                + "2. Câu chuyện mẹo nhớ siêu dễ thuộc gắn với âm Hán Việt (" + hanViet + ")\n"
                + "3. 3 từ ghép thông dụng nhất (kèm cách đọc Hiragana và nghĩa)\n"
                + "4. Chữ Kanji nào gần giống dễ nhầm với chữ này (nếu có).";

        List<String> quickChips = Arrays.asList(
                "🧩 Phân tích bộ thủ kỹ hơn",
                "👀 Chữ Kanji dễ nhầm",
                "📖 Đặt 2 câu chứa chữ này",
                "❓ Ra câu đố đọc chữ"
        );

        show(context, title, subtitle, systemPrompt, prompt, quickChips);
    }

    public static void analyzeListeningTask(
            Context context,
            String lessonTitle,
            String taskTitle,
            String scriptJa,
            String scriptVi
    ) {
        String title = "✨ AI Phân tích bài nghe";
        String subtitle = lessonTitle + " • " + taskTitle;

        String systemPrompt = "Bạn là giáo viên luyện nghe tiếng Nhật (Choukai) cho người Việt. Phân tích súc tích, dễ áp dụng.";

        String prompt = "Hãy phân tích đoạn hội thoại luyện nghe tiếng Nhật sau:\n"
                + "Chủ đề: " + taskTitle + "\n\n"
                + "Script tiếng Nhật:\n" + scriptJa + "\n\n"
                + "Bản dịch tham khảo:\n" + (scriptVi == null ? "" : scriptVi) + "\n\n"
                + "Hãy giúp tôi:\n"
                + "1. Tóm tắt nhanh nội dung chính và các từ khóa (keywords) quan trọng cần bắt khi nghe\n"
                + "2. Giải thích 3-4 từ vựng / mẫu câu khẩu ngữ đáng chú ý trong bài\n"
                + "3. Mẹo luyện nghe Shadowing cho đoạn này.";

        List<String> quickChips = Arrays.asList(
                "🔑 Từ khóa cần nghe",
                "🗣️ Giải thích văn nói",
                "❓ Ra 2 câu hỏi kiểm tra hiểu bài"
        );

        show(context, title, subtitle, systemPrompt, prompt, quickChips);
    }

    public static void show(
            Context context,
            String title,
            String subtitle,
            String systemPrompt,
            String initialUserPrompt,
            List<String> quickChips
    ) {
        BottomSheetDialog dialog = new BottomSheetDialog(context);
        View view = LayoutInflater.from(context).inflate(R.layout.bottom_sheet_ai_assistant, null);
        dialog.setContentView(view);

        dialog.setCanceledOnTouchOutside(true);
        dialog.setOnShowListener(d -> {
            View bottomSheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (bottomSheet != null) {
                bottomSheet.setBackgroundColor(android.graphics.Color.TRANSPARENT);
                BottomSheetBehavior<View> behavior = BottomSheetBehavior.from(bottomSheet);
                behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
                behavior.setSkipCollapsed(true);
                behavior.setDraggable(false);
            }
        });

        TextView tvTitle = view.findViewById(R.id.tvAiSheetTitle);
        TextView tvSubtitle = view.findViewById(R.id.tvAiSheetSubtitle);
        ImageButton btnRefresh = view.findViewById(R.id.btnAiSheetRefresh);
        ImageButton btnSettings = view.findViewById(R.id.btnAiSheetSettings);
        ImageButton btnClose = view.findViewById(R.id.btnAiSheetClose);
        LinearLayout layoutQuickPrompts = view.findViewById(R.id.layoutQuickPrompts);
        LinearLayout layoutMessages = view.findViewById(R.id.layoutAiMessages);
        View layoutLoading = view.findViewById(R.id.layoutAiSheetLoading);
        NestedScrollView scrollView = view.findViewById(R.id.scrollAiSheet);
        EditText etFollowUp = view.findViewById(R.id.etAiFollowUp);
        ImageButton btnSend = view.findViewById(R.id.btnAiFollowUpSend);

        // Prevent parent BottomSheet from intercepting scroll gestures inside the answer box
        scrollView.setOnTouchListener((v, event) -> {
            if (event.getAction() == MotionEvent.ACTION_DOWN || event.getAction() == MotionEvent.ACTION_MOVE) {
                v.getParent().requestDisallowInterceptTouchEvent(true);
            } else if (event.getAction() == MotionEvent.ACTION_UP || event.getAction() == MotionEvent.ACTION_CANCEL) {
                v.getParent().requestDisallowInterceptTouchEvent(false);
            }
            return false;
        });

        tvTitle.setText(title);
        tvSubtitle.setText(subtitle);
        btnClose.setOnClickListener(v -> dialog.dismiss());

        final List<GeminiApiClient.ChatTurn> history = new ArrayList<>();
        final boolean[] inFlight = {false};

        Runnable scrollToBottom = () -> scrollView.post(() -> scrollView.fullScroll(View.FOCUS_DOWN));

        final java.util.function.BiConsumer<Boolean, String> addBubble = (isUser, text) -> {
            float density = context.getResources().getDisplayMetrics().density;
            TextView tv = new TextView(context);
            tv.setText(isUser ? ("🧑‍🎓 Bạn: " + text) : formatMarkdown(text));
            tv.setTextSize(14);
            tv.setLineSpacing(5f, 1.0f);
            int pH = (int) (12 * density);
            int pV = (int) (9 * density);
            tv.setPadding(pH, pV, pH, pV);

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            if (layoutMessages.getChildCount() > 0) {
                lp.topMargin = (int) (8 * density);
            }
            tv.setLayoutParams(lp);

            if (isUser) {
                tv.setBackgroundResource(R.drawable.bg_badge_blue);
                tv.setTextColor(ThemeManager.fg(tv.getContext(), 0xFF1E3A8A));
                tv.setTypeface(null, Typeface.BOLD);
            } else {
                tv.setBackgroundColor(ThemeManager.bg(tv.getContext(), 0xFFFFFFFF));
                tv.setTextColor(ThemeManager.fg(tv.getContext(), 0xFF1F2937));
                tv.setOnLongClickListener(v -> {
                    ClipboardManager cm = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) {
                        cm.setPrimaryClip(ClipData.newPlainText("Gemini AI", text));
                        Toast.makeText(context, "Đã sao chép câu trả lời AI!", Toast.LENGTH_SHORT).show();
                    }
                    return true;
                });
            }
            layoutMessages.addView(tv);
            // Keep first explanation scrolled at the top so user starts reading from section 1;
            // scroll to bottom on follow-up Q&A turns.
            if (!isUser && layoutMessages.getChildCount() == 1) {
                scrollView.post(() -> scrollView.scrollTo(0, 0));
            } else {
                scrollToBottom.run();
            }
        };

        final java.util.function.BiConsumer<String, Boolean> sendPrompt = (userPrompt, showUserBubble) -> {
            if (!GeminiConfig.hasApiKey(context)) {
                addBubble.accept(false, "⚠️ Chưa có Gemini API Key.\nHãy bấm biểu tượng cài đặt (⚙️) ở góc trên phải để nhập API Key miễn phí từ Google AI Studio, sau đó bấm tải lại (🔄).");
                return;
            }
            if (inFlight[0]) return;
            inFlight[0] = true;
            btnSend.setEnabled(false);
            layoutLoading.setVisibility(View.VISIBLE);
            if (showUserBubble) {
                addBubble.accept(true, userPrompt);
            }
            history.add(new GeminiApiClient.ChatTurn("user", userPrompt));
            scrollToBottom.run();

            GeminiApiClient.sendChat(context, systemPrompt, new ArrayList<>(history), false, new GeminiApiClient.Callback() {
                @Override
                public void onSuccess(String responseText) {
                    inFlight[0] = false;
                    btnSend.setEnabled(true);
                    layoutLoading.setVisibility(View.GONE);
                    history.add(new GeminiApiClient.ChatTurn("model", responseText));
                    addBubble.accept(false, responseText);
                }

                @Override
                public void onError(String errorMessage) {
                    inFlight[0] = false;
                    btnSend.setEnabled(true);
                    layoutLoading.setVisibility(View.GONE);
                    if (!history.isEmpty() && "user".equals(history.get(history.size() - 1).role)) {
                        history.remove(history.size() - 1);
                    }
                    addBubble.accept(false, "❌ " + errorMessage);
                }
            });
        };

        // Render quick prompt chips
        if (quickChips != null) {
            float density = context.getResources().getDisplayMetrics().density;
            for (String chipText : quickChips) {
                TextView chip = new TextView(context);
                chip.setText(chipText);
                chip.setTextSize(12);
                chip.setTextColor(0xFF4338CA);
                chip.setTypeface(null, android.graphics.Typeface.BOLD);
                chip.setBackgroundResource(R.drawable.bg_badge_blue);
                int pH = (int) (10 * density);
                int pV = (int) (6 * density);
                chip.setPadding(pH, pV, pH, pV);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                lp.rightMargin = (int) (8 * density);
                chip.setLayoutParams(lp);
                chip.setOnClickListener(v -> sendPrompt.accept(chipText, true));
                layoutQuickPrompts.addView(chip);
            }
        }

        btnSend.setOnClickListener(v -> {
            String q = etFollowUp.getText().toString().trim();
            if (!q.isEmpty()) {
                etFollowUp.setText("");
                sendPrompt.accept(q, true);
            }
        });

        btnRefresh.setOnClickListener(v -> {
            if (inFlight[0]) return;
            history.clear();
            layoutMessages.removeAllViews();
            sendPrompt.accept(initialUserPrompt, false);
        });

        btnSettings.setOnClickListener(v -> GeminiConfig.showSettingsDialog(context, () -> {
            if (history.isEmpty() && GeminiConfig.hasApiKey(context)) {
                layoutMessages.removeAllViews();
                sendPrompt.accept(initialUserPrompt, false);
            }
        }));

        dialog.show();

        // Trigger initial contextual explanation automatically
        sendPrompt.accept(initialUserPrompt, false);
    }

    /**
     * Converts basic Gemini Markdown (**bold**, *italic*, ### heading, * / - bullets)
     * into cleanly styled Android Spannable text.
     */
    private static CharSequence formatMarkdown(String raw) {
        if (raw == null) return "";
        String[] lines = raw.replace("\r\n", "\n").split("\n", -1);
        SpannableStringBuilder out = new SpannableStringBuilder();

        for (int lineIdx = 0; lineIdx < lines.length; lineIdx++) {
            if (lineIdx > 0) out.append('\n');
            String line = lines[lineIdx];

            boolean isHeading = false;
            String trimmedStart = line.replaceFirst("^\\s+", "");
            int leadingSpaces = line.length() - trimmedStart.length();

            if (trimmedStart.startsWith("### ") || trimmedStart.startsWith("## ") || trimmedStart.startsWith("# ")) {
                isHeading = true;
                line = trimmedStart.replaceFirst("^#{1,3}\\s+", "");
            } else if (trimmedStart.startsWith("* ") || trimmedStart.startsWith("- ")) {
                String indent = leadingSpaces >= 2 ? "   " : "";
                line = indent + "• " + trimmedStart.substring(2);
            }

            int lineStart = out.length();
            appendInlineFormatted(out, line);
            if (isHeading && out.length() > lineStart) {
                out.setSpan(new StyleSpan(Typeface.BOLD), lineStart, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        return out;
    }

    private static void appendInlineFormatted(SpannableStringBuilder out, String text) {
        int i = 0;
        int n = text.length();
        while (i < n) {
            if (i + 1 < n && text.charAt(i) == '*' && text.charAt(i + 1) == '*') {
                int end = text.indexOf("**", i + 2);
                if (end > i + 2) {
                    int startSpan = out.length();
                    out.append(text, i + 2, end);
                    out.setSpan(new StyleSpan(Typeface.BOLD), startSpan, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = end + 2;
                    continue;
                }
            }
            if (text.charAt(i) == '*' && (i + 1 < n && text.charAt(i + 1) != ' ')) {
                int end = text.indexOf('*', i + 1);
                if (end > i + 1) {
                    int startSpan = out.length();
                    out.append(text, i + 1, end);
                    out.setSpan(new StyleSpan(Typeface.ITALIC), startSpan, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = end + 1;
                    continue;
                }
            }
            out.append(text.charAt(i));
            i++;
        }
    }
}
