package com.hieunn.learnenglish.ai;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import com.hieunn.learnenglish.BuildConfig;
import com.hieunn.learnenglish.R;
import com.hieunn.learnenglish.ThemeManager;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Manages Gemini API key, dynamic model list, and speaking preferences.
 */
public class GeminiConfig {

    private static final String PREFS_NAME = "gemini_ai_prefs";
    private static final String KEY_API_KEY = "gemini_api_key";
    private static final String KEY_MODEL = "gemini_model";
    private static final String KEY_DISCOVERED_MODELS = "gemini_discovered_models";
    private static final String KEY_AUTO_SPEAK = "gemini_auto_speak";
    private static final String KEY_SPEECH_RATE = "gemini_speech_rate";
    private static final String KEY_TTS_VOICE = "gemini_tts_voice";

    public static final String DEFAULT_MODEL = "gemini-flash-latest";
    public static final String DEFAULT_TTS_VOICE = "Kore";

    public static final String[] TTS_VOICE_IDS = {
            "Kore",
            "Zephyr",
            "Puck",
            "Charon",
            "Aoede"
    };

    public static final String[] TTS_VOICE_LABELS = {
            "Kore — Nữ Mỹ trầm ấm, rõ ràng (Khuyên dùng)",
            "Zephyr — Nữ Mỹ sáng, tự nhiên",
            "Puck — Nam Mỹ trẻ trung, nhấn nhá",
            "Charon — Nam trầm ấm, chững chạc",
            "Aoede — Nữ dịu dàng, dễ nghe"
    };

    private static final List<String> FALLBACK_MODEL_IDS = Arrays.asList(
            "gemini-flash-latest",
            "gemini-2.5-flash",
            "gemini-2.5-flash-lite",
            "gemini-2.0-flash"
    );

    public static String getApiKey(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String saved = GeminiApiClient.sanitizeApiKey(prefs.getString(KEY_API_KEY, ""));
        if (!saved.isEmpty()) {
            return saved;
        }
        return GeminiApiClient.sanitizeApiKey(BuildConfig.GEMINI_API_KEY);
    }

    public static void setApiKey(Context context, String apiKey) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putString(KEY_API_KEY, GeminiApiClient.sanitizeApiKey(apiKey)).apply();
    }

    public static boolean hasApiKey(Context context) {
        return !getApiKey(context).isEmpty();
    }

    public static String getModel(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String model = prefs.getString(KEY_MODEL, DEFAULT_MODEL);
        return (model == null || model.trim().isEmpty()) ? DEFAULT_MODEL : model.trim();
    }

    public static void setModel(Context context, String model) {
        if (model == null || model.trim().isEmpty()) return;
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putString(KEY_MODEL, model.trim()).apply();
    }

    public static void saveDiscoveredModels(Context context, List<String> models) {
        if (models == null || models.isEmpty()) return;
        JSONArray arr = new JSONArray();
        for (String m : models) {
            if (m != null && !m.trim().isEmpty()) arr.put(m.trim());
        }
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putString(KEY_DISCOVERED_MODELS, arr.toString()).apply();
    }

    public static List<String> getSelectableModels(Context context) {
        List<String> list = new ArrayList<>();
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String savedJson = prefs.getString(KEY_DISCOVERED_MODELS, "");
        if (savedJson != null && !savedJson.trim().isEmpty()) {
            try {
                JSONArray arr = new JSONArray(savedJson);
                for (int i = 0; i < arr.length(); i++) {
                    String m = arr.optString(i, "").trim();
                    if (!m.isEmpty() && !list.contains(m)) {
                        list.add(m);
                    }
                }
            } catch (Exception ignored) {
            }
        }
        if (list.isEmpty()) {
            list.addAll(FALLBACK_MODEL_IDS);
        }
        String current = getModel(context);
        if (!current.isEmpty() && !list.contains(current)) {
            list.add(0, current);
        }
        return list;
    }

    public static boolean isAutoSpeakEnabled(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getBoolean(KEY_AUTO_SPEAK, true);
    }

    public static void setAutoSpeakEnabled(Context context, boolean enabled) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putBoolean(KEY_AUTO_SPEAK, enabled).apply();
    }

    public static float getSpeechRate(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getFloat(KEY_SPEECH_RATE, 0.95f);
    }

    public static void setSpeechRate(Context context, float rate) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putFloat(KEY_SPEECH_RATE, rate).apply();
    }

    public static String getTtsVoice(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String voice = prefs.getString(KEY_TTS_VOICE, DEFAULT_TTS_VOICE);
        return (voice == null || voice.trim().isEmpty()) ? DEFAULT_TTS_VOICE : voice.trim();
    }

    public static void setTtsVoice(Context context, String voiceId) {
        if (voiceId == null || voiceId.trim().isEmpty()) return;
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putString(KEY_TTS_VOICE, voiceId.trim()).apply();
    }

    public static void showSettingsDialog(Context context, Runnable onSaved) {
        int pad = dpToPx(context, 20);
        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(pad, dpToPx(context, 12), pad, dpToPx(context, 8));

        final AlertDialog[] dialogRef = new AlertDialog[1];

        // ---- 1. Giao diện Sáng / Tối / Theo máy ----
        TextView tvThemeTitle = new TextView(context);
        tvThemeTitle.setText("🎨 Giao diện ứng dụng");
        tvThemeTitle.setTextSize(14);
        tvThemeTitle.setTypeface(null, android.graphics.Typeface.BOLD);
        tvThemeTitle.setTextColor(ThemeManager.fg(context, 0xFF1F2937));
        container.addView(tvThemeTitle);

        TextView tvThemeSub = new TextView(context);
        tvThemeSub.setText("Chuyển nhanh giữa giao diện Sáng, Tối hoặc tự động theo cài đặt điện thoại:");
        tvThemeSub.setTextSize(12);
        tvThemeSub.setTextColor(ThemeManager.fg(context, 0xFF6B7280));
        LinearLayout.LayoutParams lpThemeSub = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpThemeSub.topMargin = dpToPx(context, 3);
        tvThemeSub.setLayoutParams(lpThemeSub);
        container.addView(tvThemeSub);

        LinearLayout themeRow = new LinearLayout(context);
        themeRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lpThemeRow = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpThemeRow.topMargin = dpToPx(context, 8);
        themeRow.setLayoutParams(lpThemeRow);

        int currentThemeMode = ThemeManager.getThemeMode(context);
        int[] themeModes = {ThemeManager.MODE_LIGHT, ThemeManager.MODE_DARK, ThemeManager.MODE_SYSTEM};
        String[] themeLabels = {"☀️ Sáng", "🌙 Tối", "📱 Theo máy"};

        for (int i = 0; i < themeModes.length; i++) {
            final int mode = themeModes[i];
            boolean selected = (mode == currentThemeMode);

            TextView btnTheme = new TextView(context);
            btnTheme.setText(themeLabels[i]);
            btnTheme.setTextSize(13);
            btnTheme.setTypeface(null, android.graphics.Typeface.BOLD);
            btnTheme.setGravity(Gravity.CENTER);
            btnTheme.setPadding(dpToPx(context, 8), dpToPx(context, 10), dpToPx(context, 8), dpToPx(context, 10));
            btnTheme.setBackgroundResource(selected ? R.drawable.bg_chip_selected : R.drawable.bg_chip_unselected);
            btnTheme.setTextColor(selected ? 0xFFFFFFFF : ThemeManager.fg(context, 0xFF4B5563));

            LinearLayout.LayoutParams lpBtn = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            if (i < themeModes.length - 1) lpBtn.rightMargin = dpToPx(context, 6);
            btnTheme.setLayoutParams(lpBtn);

            btnTheme.setOnClickListener(v -> {
                if (ThemeManager.getThemeMode(context) == mode) return;
                if (dialogRef[0] != null && dialogRef[0].isShowing()) {
                    dialogRef[0].dismiss();
                }
                String msg = mode == ThemeManager.MODE_DARK
                        ? "Đã chuyển sang giao diện Tối 🌙"
                        : mode == ThemeManager.MODE_SYSTEM
                            ? "Giao diện tự động theo điện thoại 📱"
                            : "Đã chuyển sang giao diện Sáng ☀️";
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show();
                ThemeManager.setThemeMode(context, mode);
            });
            themeRow.addView(btnTheme);
        }
        container.addView(themeRow);

        View divider = new View(context);
        divider.setBackgroundColor(ThemeManager.color(context, R.color.border_subtle));
        LinearLayout.LayoutParams lpDiv = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dpToPx(context, 1));
        lpDiv.topMargin = dpToPx(context, 14);
        lpDiv.bottomMargin = dpToPx(context, 12);
        divider.setLayoutParams(lpDiv);
        container.addView(divider);

        // ---- 2. Cài đặt Gemini AI ----
        TextView tvAiHeader = new TextView(context);
        tvAiHeader.setText("✨ Cài đặt Gemini AI & Giọng đọc");
        tvAiHeader.setTextSize(14);
        tvAiHeader.setTypeface(null, android.graphics.Typeface.BOLD);
        tvAiHeader.setTextColor(ThemeManager.fg(context, 0xFF1F2937));
        container.addView(tvAiHeader);

        TextView tvGuide = new TextView(context);
        tvGuide.setText("Nhập Gemini API Key miễn phí từ Google AI Studio (aistudio.google.com). Bấm \"Kiểm tra kết nối\" để app tự động tìm model khả dụng nhất cho key của bạn.");
        tvGuide.setTextSize(13);
        tvGuide.setTextColor(ThemeManager.fg(tvGuide.getContext(), 0xFF4B5563));
        LinearLayout.LayoutParams lpGuide = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpGuide.topMargin = dpToPx(context, 4);
        tvGuide.setLayoutParams(lpGuide);
        container.addView(tvGuide);

        TextView tvKeyLabel = new TextView(context);
        tvKeyLabel.setText("Gemini API Key:");
        tvKeyLabel.setTextSize(13);
        tvKeyLabel.setTextColor(ThemeManager.fg(tvKeyLabel.getContext(), 0xFF1F2937));
        tvKeyLabel.setTypeface(null, android.graphics.Typeface.BOLD);
        LinearLayout.LayoutParams lpTop = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpTop.topMargin = dpToPx(context, 14);
        tvKeyLabel.setLayoutParams(lpTop);
        container.addView(tvKeyLabel);

        EditText etApiKey = new EditText(context);
        etApiKey.setHint("AIzaSy...");
        etApiKey.setText(getApiKey(context));
        etApiKey.setSingleLine(true);
        etApiKey.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        container.addView(etApiKey);

        CheckBox cbShowKey = new CheckBox(context);
        cbShowKey.setText("Hiện API Key");
        cbShowKey.setTextSize(13);
        cbShowKey.setOnCheckedChangeListener((btn, isChecked) -> {
            int sel = etApiKey.getSelectionEnd();
            if (isChecked) {
                etApiKey.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
            } else {
                etApiKey.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            }
            if (sel >= 0 && sel <= etApiKey.getText().length()) {
                etApiKey.setSelection(sel);
            }
        });
        container.addView(cbShowKey);

        TextView tvModelLabel = new TextView(context);
        tvModelLabel.setText("Model Gemini:");
        tvModelLabel.setTextSize(13);
        tvModelLabel.setTextColor(ThemeManager.fg(tvModelLabel.getContext(), 0xFF1F2937));
        tvModelLabel.setTypeface(null, android.graphics.Typeface.BOLD);
        LinearLayout.LayoutParams lpModel = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpModel.topMargin = dpToPx(context, 10);
        tvModelLabel.setLayoutParams(lpModel);
        container.addView(tvModelLabel);

        final List<String> spinnerModels = new ArrayList<>(getSelectableModels(context));
        Spinner spModel = new Spinner(context);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                context, android.R.layout.simple_spinner_dropdown_item, spinnerModels);
        spModel.setAdapter(adapter);
        String currentModel = getModel(context);
        int initIdx = spinnerModels.indexOf(currentModel);
        if (initIdx >= 0) {
            spModel.setSelection(initIdx);
        }
        container.addView(spModel);

        TextView tvVoiceLabel = new TextView(context);
        tvVoiceLabel.setText("Giọng đọc AI tự nhiên (giống người thật):");
        tvVoiceLabel.setTextSize(13);
        tvVoiceLabel.setTextColor(ThemeManager.fg(tvVoiceLabel.getContext(), 0xFF1F2937));
        tvVoiceLabel.setTypeface(null, android.graphics.Typeface.BOLD);
        LinearLayout.LayoutParams lpVoice = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpVoice.topMargin = dpToPx(context, 10);
        tvVoiceLabel.setLayoutParams(lpVoice);
        container.addView(tvVoiceLabel);

        Spinner spVoice = new Spinner(context);
        ArrayAdapter<String> voiceAdapter = new ArrayAdapter<>(
                context, android.R.layout.simple_spinner_dropdown_item, TTS_VOICE_LABELS);
        spVoice.setAdapter(voiceAdapter);
        String curVoice = getTtsVoice(context);
        for (int i = 0; i < TTS_VOICE_IDS.length; i++) {
            if (TTS_VOICE_IDS[i].equalsIgnoreCase(curVoice)) {
                spVoice.setSelection(i);
                break;
            }
        }
        container.addView(spVoice);

        TextView tvStatus = new TextView(context);
        tvStatus.setTextSize(12);
        tvStatus.setVisibility(View.GONE);
        LinearLayout.LayoutParams lpStatus = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpStatus.topMargin = dpToPx(context, 10);
        tvStatus.setLayoutParams(lpStatus);
        container.addView(tvStatus);

        LinearLayout actionRow = new LinearLayout(context);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lpActions = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpActions.topMargin = dpToPx(context, 12);
        actionRow.setLayoutParams(lpActions);

        Button btnGetKey = new Button(context);
        btnGetKey.setText("Lấy Key miễn phí");
        btnGetKey.setAllCaps(false);
        btnGetKey.setTextSize(12);
        LinearLayout.LayoutParams lpBtn1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lpBtn1.rightMargin = dpToPx(context, 6);
        btnGetKey.setLayoutParams(lpBtn1);
        btnGetKey.setOnClickListener(v -> {
            try {
                Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey"));
                context.startActivity(intent);
            } catch (Exception e) {
                Toast.makeText(context, "Mở trình duyệt truy cập: https://aistudio.google.com/apikey", Toast.LENGTH_LONG).show();
            }
        });

        Button btnTest = new Button(context);
        btnTest.setText("Kiểm tra kết nối");
        btnTest.setAllCaps(false);
        btnTest.setTextSize(12);
        LinearLayout.LayoutParams lpBtn2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        btnTest.setLayoutParams(lpBtn2);
        btnTest.setOnClickListener(v -> {
            String keyToTest = GeminiApiClient.sanitizeApiKey(etApiKey.getText().toString());
            etApiKey.setText(keyToTest);
            String selectedModel = spinnerModels.isEmpty()
                    ? DEFAULT_MODEL
                    : spinnerModels.get(Math.max(0, spModel.getSelectedItemPosition()));

            if (keyToTest.isEmpty()) {
                tvStatus.setVisibility(View.VISIBLE);
                tvStatus.setTextColor(ThemeManager.fg(tvStatus.getContext(), 0xFFDC2626));
                tvStatus.setText("Vui lòng nhập API Key trước khi kiểm tra.");
                return;
            }
            tvStatus.setVisibility(View.VISIBLE);
            tvStatus.setTextColor(ThemeManager.fg(tvStatus.getContext(), 0xFF2563EB));
            tvStatus.setText("Đang kiểm tra API Key & tìm model khả dụng...");
            btnTest.setEnabled(false);

            GeminiApiClient.testConnection(keyToTest, selectedModel, new GeminiApiClient.TestCallback() {
                @Override
                public void onSuccess(String resolvedModel, List<String> availableModels) {
                    btnTest.setEnabled(true);
                    if (availableModels != null && !availableModels.isEmpty()) {
                        saveDiscoveredModels(context, availableModels);
                        spinnerModels.clear();
                        spinnerModels.addAll(availableModels);
                        adapter.notifyDataSetChanged();
                        int newIdx = spinnerModels.indexOf(resolvedModel);
                        if (newIdx >= 0) {
                            spModel.setSelection(newIdx);
                        }
                    }
                    tvStatus.setTextColor(ThemeManager.fg(tvStatus.getContext(), 0xFF059669));
                    tvStatus.setText("✓ Kết nối thành công với model: " + resolvedModel
                            + " (Tìm thấy " + spinnerModels.size() + " model khả dụng). Hãy bấm Lưu!");
                }

                @Override
                public void onError(String errorMessage) {
                    btnTest.setEnabled(true);
                    tvStatus.setTextColor(ThemeManager.fg(tvStatus.getContext(), 0xFFDC2626));
                    tvStatus.setText("✗ " + errorMessage);
                }
            });
        });

        actionRow.addView(btnGetKey);
        actionRow.addView(btnTest);
        container.addView(actionRow);

        TextView tvQuotaSummary = new TextView(context);
        tvQuotaSummary.setText(GeminiQuotaTracker.getCompactSummary(context));
        tvQuotaSummary.setTextSize(12);
        tvQuotaSummary.setTextColor(ThemeManager.fg(tvQuotaSummary.getContext(), 0xFF4B5563));
        LinearLayout.LayoutParams lpQs = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpQs.topMargin = dpToPx(context, 12);
        tvQuotaSummary.setLayoutParams(lpQs);
        container.addView(tvQuotaSummary);

        Button btnCheckQuota = new Button(context);
        btnCheckQuota.setText("📊 Kiểm tra giới hạn lượt gọi (RPM / Ngày)");
        btnCheckQuota.setAllCaps(false);
        btnCheckQuota.setTextSize(12);
        LinearLayout.LayoutParams lpQuota = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpQuota.topMargin = dpToPx(context, 4);
        btnCheckQuota.setLayoutParams(lpQuota);
        btnCheckQuota.setOnClickListener(v -> GeminiQuotaTracker.showQuotaDialog(context));
        container.addView(btnCheckQuota);

        ScrollView scrollView = new ScrollView(context);
        scrollView.addView(container);

        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle("⚙️ Cài đặt Ứng dụng & AI")
                .setView(scrollView)
                .setPositiveButton("Lưu", (d, which) -> {
                    String key = GeminiApiClient.sanitizeApiKey(etApiKey.getText().toString());
                    String selectedModel = spinnerModels.isEmpty()
                            ? DEFAULT_MODEL
                            : spinnerModels.get(Math.max(0, spModel.getSelectedItemPosition()));
                    setApiKey(context, key);
                    setModel(context, selectedModel);
                    int voiceIdx = Math.max(0, Math.min(TTS_VOICE_IDS.length - 1, spVoice.getSelectedItemPosition()));
                    setTtsVoice(context, TTS_VOICE_IDS[voiceIdx]);
                    Toast.makeText(context, "Đã lưu Gemini AI (" + selectedModel + " • Giọng " + TTS_VOICE_IDS[voiceIdx] + ")", Toast.LENGTH_SHORT).show();
                    if (onSaved != null) onSaved.run();
                })
                .setNegativeButton("Đóng", null)
                .create();
        dialogRef[0] = dialog;
        dialog.show();
    }

    private static int dpToPx(Context context, int dp) {
        return (int) (dp * context.getResources().getDisplayMetrics().density);
    }
}
