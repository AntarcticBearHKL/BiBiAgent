package com.bibiagent.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.media3.extractor.ts.TsExtractor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;

/* Small OpenAI-compatible Agent console. */
final class FishView extends FrameLayout {
    private final EditText apiKey;
    private final Context context;
    private final EditText endpoint;
    private final BiliExtras extras;
    private final Handler main;
    private final EditText model;
    private final TextView output;
    private final ExecutorService pool;
    private final SharedPreferences prefs;
    private final EditText prompt;
    private final Button run;

    FishView(Context context, BiliExtras extras) {
        super(context);
        this.pool = Executors.newSingleThreadExecutor();
        this.main = new Handler(Looper.getMainLooper());
        this.context = context;
        this.extras = extras;
        this.prefs = context.getSharedPreferences("bibiagent_native_ui", 0);
        setBackgroundColor(NativeTheme.background(context));
        ScrollView scrollView = new ScrollView(context);
        addView(scrollView, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(1);
        root.setPadding(NativeTheme.dp(context, 22.0f), statusBar() + NativeTheme.dp(context, 18.0f), NativeTheme.dp(context, 22.0f), NativeTheme.dp(context, 30.0f));
        scrollView.addView(root, new FrameLayout.LayoutParams(-1, -2));

        TextView title = new TextView(context);
        title.setText("Agent");
        title.setTextColor(NativeTheme.foreground(context));
        title.setTextSize(2, 20.0f);
        title.setTypeface(NativeTheme.titleTypeface());
        root.addView(title);

        TextView hint = new TextView(context);
        hint.setText("OpenAI 兼容接口 · 真实请求 · 结果只在本机显示\n没有 API Key 时不会伪造结果");
        hint.setTextColor(NativeTheme.secondary(context));
        hint.setTextSize(2, 13.0f);
        hint.setTypeface(NativeTheme.bodyTypeface());
        NativeTheme.applyIosLineHeight(hint, 16.0f);
        hint.setPadding(0, NativeTheme.dp(context, 6.0f), 0, NativeTheme.dp(context, 16.0f));
        root.addView(hint);

        this.endpoint = field(root, "API 地址", "https://api.deepseek.com/chat/completions", false);
        this.apiKey = field(root, "API Key", "sk-...", true);
        this.model = field(root, "模型", "deepseek-chat", false);
        this.prompt = field(root, "指令 / 提示词", "用三句话点评今天 B 站最热的一条视频，并给出一个有趣的比喻", false);
        this.prompt.setSingleLine(false);
        this.prompt.setInputType(131073);
        this.prompt.setMinLines(4);
        this.prompt.setGravity(48);

        this.run = new Button(context);
        this.run.setText("开始");
        this.run.setAllCaps(false);
        this.run.setTextColor(-1);
        this.run.setTypeface(NativeTheme.titleTypeface());
        this.run.setBackground(NativeTheme.rounded(-41867, NativeTheme.dp(context, 18.0f)));
        this.run.setOnClickListener(new View.OnClickListener() {
            @Override // android.view.View.OnClickListener
            public void onClick(View view) {
                FishView.this.generate();
            }
        });
        LinearLayout.LayoutParams runParams = new LinearLayout.LayoutParams(-1, NativeTheme.dp(context, 48.0f));
        runParams.topMargin = NativeTheme.dp(context, 8.0f);
        root.addView(this.run, runParams);

        this.output = new TextView(context);
        this.output.setTextColor(NativeTheme.foreground(context));
        this.output.setTextSize(2, 14.0f);
        NativeTheme.applyIosLineHeight(this.output, 17.0f);
        this.output.setTextIsSelectable(true);
        this.output.setPadding(NativeTheme.dp(context, 14.0f), NativeTheme.dp(context, 14.0f), NativeTheme.dp(context, 14.0f), NativeTheme.dp(context, 14.0f));
        this.output.setBackground(NativeTheme.glassPanel(context, NativeTheme.dp(context, 18.0f)));
        this.output.setText("等待指令…");
        LinearLayout.LayoutParams outputParams = new LinearLayout.LayoutParams(-1, -2);
        outputParams.topMargin = NativeTheme.dp(context, 16.0f);
        root.addView(this.output, outputParams);

        this.endpoint.setText(this.prefs.getString("ai_endpoint", this.endpoint.getHint().toString()));
        this.apiKey.setText(this.prefs.getString("ai_key", ""));
        this.model.setText(this.prefs.getString("ai_model", this.model.getHint().toString()));
        this.prompt.setText(this.prefs.getString("ai_prompt", this.prompt.getHint().toString()));
    }

    private EditText field(LinearLayout parent, String label, String hint, boolean secret) {
        TextView title = new TextView(this.context);
        title.setText(label);
        title.setTextColor(NativeTheme.secondary(this.context));
        title.setTextSize(2, 11.0f);
        title.setTypeface(NativeTheme.bodyTypeface());
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(-2, -2);
        titleParams.topMargin = NativeTheme.dp(this.context, 10.0f);
        parent.addView(title, titleParams);
        EditText edit = new EditText(this.context);
        edit.setHint(hint);
        edit.setTextColor(NativeTheme.foreground(this.context));
        edit.setHintTextColor(NativeTheme.tertiary(this.context));
        edit.setTextSize(2, 14.0f);
        edit.setTypeface(NativeTheme.bodyTypeface());
        edit.setSingleLine(true);
        if (secret) {
            edit.setInputType(TsExtractor.TS_STREAM_TYPE_AC3);
        }
        edit.setPadding(NativeTheme.dp(this.context, 12.0f), NativeTheme.dp(this.context, 8.0f), NativeTheme.dp(this.context, 12.0f), NativeTheme.dp(this.context, 8.0f));
        edit.setBackground(NativeTheme.rounded(NativeTheme.isDark(this.context) ? 587202559 : 218103808, NativeTheme.dp(this.context, 18.0f)));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = NativeTheme.dp(this.context, 4.0f);
        parent.addView(edit, params);
        return edit;
    }

    private int statusBar() {
        int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : NativeTheme.dp(this.context, 24.0f);
    }

    private void generate() {
        final String endpointValue = this.endpoint.getText().toString().trim();
        final String keyValue = this.apiKey.getText().toString().trim();
        final String modelValue = this.model.getText().toString().trim();
        final String promptValue = this.prompt.getText().toString().trim();
        this.prefs.edit().putString("ai_endpoint", endpointValue).putString("ai_key", keyValue).putString("ai_model", modelValue).putString("ai_prompt", promptValue).apply();
        if (keyValue.isEmpty()) {
            this.output.setText("需要先填写 API Key。\n这里不会在没 Key 时伪造结果。");
            return;
        }
        if (promptValue.isEmpty()) {
            this.output.setText("先写点指令 / 提示词。");
            return;
        }
        this.run.setEnabled(false);
        this.run.setText("生成中…");
        this.output.setText("正在请求 Agent…");
        this.pool.execute(new Runnable() {
            @Override // java.lang.Runnable
            public void run() {
                final JSONObject result = FishView.this.extras.aiChat(endpointValue, keyValue, modelValue, promptValue);
                FishView.this.main.post(new Runnable() {
                    @Override // java.lang.Runnable
                    public void run() {
                        FishView.this.run.setEnabled(true);
                        FishView.this.run.setText("开始");
                        if (result == null || !result.optBoolean("ok", false)) {
                            FishView.this.output.setText("请求失败：\n" + (result == null ? "接口无响应" : result.optString("error", "未知错误")));
                        } else {
                            String text = result.optString("text", "");
                            FishView.this.output.setText(text.isEmpty() ? "Agent 返回了空内容。" : text);
                        }
                    }
                });
            }
        });
    }

    void destroy() {
        this.pool.shutdownNow();
        this.main.removeCallbacksAndMessages(null);
    }
}
