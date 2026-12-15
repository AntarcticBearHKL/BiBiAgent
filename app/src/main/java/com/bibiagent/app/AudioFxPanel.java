package com.bibiagent.app;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/* JADX INFO: UniWave-style audio panel: DynamicsProcessing EQ, presets and loudness levelling. */
final class AudioFxPanel {
    private static final int BG = 0xFFF3F6F5;
    private static final int CARD = 0xFFFFFFFF;
    private static final int STROKE = 0x14000000;
    private static final int ACCENT = 0xFF0F766E;
    private static final int TEXT = 0xFF1A1C1E;
    private static final int MUTED = 0xFF6B7280;
    private static final int CHIP = 0xFFE8ECEB;
    private static final int ORANGE = 0xFFD97706;

    private AudioFxPanel() {
    }

    static void show(final Context context, final Runnable onDismiss) {
        final SideLyingDialog dialog = new SideLyingDialog(context, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        FrameLayout root = new FrameLayout(context);
        root.setBackgroundColor(BG);
        final AudioFxController fx = AudioFxController.get(context);
        final EqCurveView curve = new EqCurveView(context);
        final LinearLayout chips = new LinearLayout(context);
        final SettingsToggle master = new SettingsToggle(context);
        final SettingsToggle unify = new SettingsToggle(context);
        final SettingsBarSlider strength = new SettingsBarSlider(context);
        final SettingsBarSlider gain = new SettingsBarSlider(context);
        final LinearLayout eqCard = card(context);
        final LinearLayout unifyCard = card(context);

        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(context, 18.0f), dp(context, 18.0f), dp(context, 18.0f), dp(context, 24.0f));

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titles = new LinearLayout(context);
        titles.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(context);
        title.setText("前置均衡器");
        title.setTextSize(2, 25.0f);
        title.setTypeface(NativeTheme.bodyTypeface());
        title.setTextColor(TEXT);
        TextView subtitle = new TextView(context);
        subtitle.setText("DynamicsProcessing 10 段管线");
        subtitle.setTextSize(2, 11.0f);
        subtitle.setTypeface(NativeTheme.bodyTypeface());
        subtitle.setTextColor(MUTED);
        titles.addView(title);
        titles.addView(subtitle);
        header.addView(titles, new LinearLayout.LayoutParams(0, -2, 1.0f));
        TextView close = new TextView(context);
        close.setText("×");
        close.setTextSize(2, 28.0f);
        close.setGravity(Gravity.CENTER);
        close.setTextColor(MUTED);
        close.setContentDescription("关闭");
        close.setOnClickListener(new View.OnClickListener() {
            @Override // android.view.View.OnClickListener
            public final void onClick(View view) {
                Haptics.tap(view);
                dialog.dismiss();
            }
        });
        header.addView(close, new LinearLayout.LayoutParams(dp(context, 44.0f), dp(context, 44.0f)));
        content.addView(header, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout masterRow = row(context);
        TextView masterTitle = label(context, "启用音效", 15.0f, TEXT);
        masterRow.addView(masterTitle, new LinearLayout.LayoutParams(0, -2, 1.0f));
        master.setChecked(fx.isEnabled());
        master.setAccentColor(ACCENT);
        masterRow.addView(master, new LinearLayout.LayoutParams(dp(context, 48.0f), dp(context, 40.0f)));
        masterRow.setOnClickListener(new View.OnClickListener() {
            @Override // android.view.View.OnClickListener
            public final void onClick(View view) {
                master.toggle();
            }
        });
        content.addView(masterRow, new LinearLayout.LayoutParams(-1, dp(context, 48.0f)));

        final LinearLayout statusCard = card(context);
        LinearLayout statusRow = row(context);
        final View dot = new View(context);
        dot.setBackground(NativeTheme.rounded(fx.isEnabled() ? ACCENT : ORANGE, dp(context, 4.0f)));
        statusRow.addView(dot, new LinearLayout.LayoutParams(dp(context, 8.0f), dp(context, 8.0f)));
        LinearLayout statusTexts = new LinearLayout(context);
        statusTexts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams statusTextParams = new LinearLayout.LayoutParams(0, -2, 1.0f);
        statusTextParams.leftMargin = dp(context, 10.0f);
        TextView statusTitle = label(context, "DynamicsProcessing 10 段管线", 14.0f, TEXT);
        statusTitle.setTypeface(NativeTheme.bodyTypeface(), Typeface.BOLD);
        final TextView statusSub = label(context, fx.isEnabled() ? "音效已开启（音频管线运行）" : "音效已关闭（音频管线休眠）", 11.0f, MUTED);
        statusTexts.addView(statusTitle);
        statusTexts.addView(statusSub);
        statusRow.addView(statusTexts, statusTextParams);
        statusCard.addView(statusRow, new LinearLayout.LayoutParams(-1, -2));
        content.addView(statusCard, cardParams(context));

        master.setOnCheckedChangeListener(new SettingsToggle.OnCheckedChangeListener() {
            @Override // com.bibiagent.app.SettingsToggle.OnCheckedChangeListener
            public final void onCheckedChanged(SettingsToggle settingsToggle, boolean value) {
                fx.setEnabled(value);
                eqCard.setAlpha(value ? 1.0f : 0.45f);
                unifyCard.setAlpha(value ? 1.0f : 0.45f);
                statusSub.setText(value ? "音效已开启（音频管线运行）" : "音效已关闭（音频管线休眠）");
                dot.setBackground(NativeTheme.rounded(value ? ACCENT : ORANGE, dp(context, 4.0f)));
            }
        });

        TextView curveHint = label(context, "拖动节点调节频段", 10.0f, MUTED);
        curve.setGains(fx.gains());
        curve.setOnGainChanged(new EqCurveView.OnGainChanged() {
            @Override // com.bibiagent.app.EqCurveView.OnGainChanged
            public final void onGainChanged(int index, float value) {
                fx.setGain(index, value);
                updateChips(context, chips, fx, curve);
            }
        });
        eqCard.addView(curve, new LinearLayout.LayoutParams(-1, dp(context, 226.0f)));
        eqCard.addView(curveHint, new LinearLayout.LayoutParams(-1, -2));
        HorizontalScrollView scroller = new HorizontalScrollView(context);
        scroller.setHorizontalScrollBarEnabled(false);
        scroller.setOverScrollMode(2);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.setPadding(0, dp(context, 6.0f), 0, 0);
        scroller.addView(chips, new FrameLayout.LayoutParams(-2, -2));
        eqCard.addView(scroller, new LinearLayout.LayoutParams(-1, -2));
        content.addView(eqCard, cardParams(context));

        LinearLayout unifyRow = row(context);
        LinearLayout unifyText = new LinearLayout(context);
        unifyText.setOrientation(LinearLayout.VERTICAL);
        TextView unifyTitle = label(context, "音量统一", 15.0f, TEXT);
        TextView unifyHint = label(context, "压缩动态，让不同视频的响度更接近", 10.0f, MUTED);
        unifyText.addView(unifyTitle);
        unifyText.addView(unifyHint);
        unifyRow.addView(unifyText, new LinearLayout.LayoutParams(0, -2, 1.0f));
        unify.setChecked(fx.isUnify());
        unify.setAccentColor(ACCENT);
        unifyRow.addView(unify, new LinearLayout.LayoutParams(dp(context, 48.0f), dp(context, 40.0f)));
        unifyRow.setOnClickListener(new View.OnClickListener() {
            @Override // android.view.View.OnClickListener
            public final void onClick(View view) {
                unify.toggle();
            }
        });
        unifyCard.addView(unifyRow, new LinearLayout.LayoutParams(-1, -2));
        strength.configure("强度", percent(fx.unifyStrength()), fx.unifyStrength());
        strength.setPalette(0x3360A5FA, ACCENT, MUTED);
        strength.setEnabled(fx.isUnify());
        strength.setAlpha(fx.isUnify() ? 1.0f : 0.4f);
        strength.setOnValueChangedListener(new SettingsBarSlider.OnValueChanged() {
            @Override // com.bibiagent.app.SettingsBarSlider.OnValueChanged
            public final void onChanged(float value) {
                fx.setUnifyStrength(value);
                strength.setValueText(percent(value));
            }
        });
        LinearLayout.LayoutParams strengthParams = new LinearLayout.LayoutParams(-1, dp(context, 44.0f));
        strengthParams.topMargin = dp(context, 8.0f);
        unifyCard.addView(strength, strengthParams);
        content.addView(unifyCard, cardParams(context));

        unify.setOnCheckedChangeListener(new SettingsToggle.OnCheckedChangeListener() {
            @Override // com.bibiagent.app.SettingsToggle.OnCheckedChangeListener
            public final void onCheckedChanged(SettingsToggle settingsToggle, boolean value) {
                fx.setUnify(value);
                strength.setEnabled(value);
                strength.setAlpha(value ? 1.0f : 0.4f);
            }
        });

        LinearLayout gainCard = card(context);
        gain.configure("输出增益", db(fx.preamp()), (fx.preamp() + 6.0f) / 12.0f);
        gain.setPalette(0x3360A5FA, ACCENT, MUTED);
        gain.setOnValueChangedListener(new SettingsBarSlider.OnValueChanged() {
            @Override // com.bibiagent.app.SettingsBarSlider.OnValueChanged
            public final void onChanged(float value) {
                float db = (value * 12.0f) - 6.0f;
                fx.setPreamp(db);
                gain.setValueText(db(db));
            }
        });
        gainCard.addView(gain, new LinearLayout.LayoutParams(-1, dp(context, 44.0f)));
        content.addView(gainCard, cardParams(context));

        TextView reset = new TextView(context);
        reset.setText("恢复默认");
        reset.setTextSize(2, 13.0f);
        reset.setTypeface(NativeTheme.bodyTypeface());
        reset.setTextColor(ACCENT);
        reset.setGravity(Gravity.CENTER);
        reset.setPadding(0, dp(context, 14.0f), 0, dp(context, 14.0f));
        reset.setOnClickListener(new View.OnClickListener() {
            @Override // android.view.View.OnClickListener
            public final void onClick(View view) {
                Haptics.tap(view);
                fx.reset();
                curve.setGains(fx.gains());
                master.setChecked(fx.isEnabled());
                unify.setChecked(fx.isUnify());
                strength.configure("强度", percent(fx.unifyStrength()), fx.unifyStrength());
                gain.configure("输出增益", db(fx.preamp()), (fx.preamp() + 6.0f) / 12.0f);
                updateChips(context, chips, fx, curve);
            }
        });
        content.addView(reset, new LinearLayout.LayoutParams(-1, -2));

        ScrollView scroll = new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        scroll.addView(content, new FrameLayout.LayoutParams(-1, -2));
        root.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        dialog.setContentView(root);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setLayout(-1, -1);
            dialog.getWindow().setStatusBarColor(0);
            dialog.getWindow().setNavigationBarColor(0);
        }
        dialog.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
            @Override // android.content.DialogInterface.OnDismissListener
            public final void onDismiss(android.content.DialogInterface dialogInterface) {
                if (onDismiss != null) {
                    onDismiss.run();
                }
            }
        });
        updateChips(context, chips, fx, curve);
        dialog.show();
    }

    private static void updateChips(Context context, LinearLayout chips, AudioFxController fx, EqCurveView curve) {
        chips.removeAllViews();
        int selected = fx.preset();
        for (int i = 0; i < AudioFxController.PRESET_NAMES.length; i++) {
            final int index = i;
            final EqCurveView target = curve;
            final AudioFxController controller = fx;
            TextView chip = new TextView(context);
            chip.setText(AudioFxController.PRESET_NAMES[i]);
            chip.setTextSize(2, 11.0f);
            chip.setTypeface(NativeTheme.bodyTypeface());
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(context, 12.0f), dp(context, 7.0f), dp(context, 12.0f), dp(context, 7.0f));
            GradientDrawable background = NativeTheme.rounded(i == selected ? ACCENT : CHIP, dp(context, 14.0f));
            background.setStroke(Math.max(1, dp(context, 0.5f)), i == selected ? 0x00000000 : STROKE);
            chip.setBackground(background);
            chip.setTextColor(i == selected ? 0xFFFFFFFF : TEXT);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override // android.view.View.OnClickListener
                public final void onClick(View view) {
                    Haptics.tap(view);
                    controller.setPreset(index);
                    target.setGains(controller.gains());
                    updateChips(view.getContext(), chips, controller, target);
                }
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
            params.rightMargin = dp(context, 7.0f);
            chips.addView(chip, params);
        }
    }

    private static LinearLayout card(Context context) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(context, 12.0f), dp(context, 10.0f), dp(context, 12.0f), dp(context, 12.0f));
        GradientDrawable background = NativeTheme.rounded(CARD, dp(context, 18.0f));
        background.setStroke(Math.max(1, dp(context, 0.5f)), STROKE);
        card.setBackground(background);
        return card;
    }

    private static LinearLayout.LayoutParams cardParams(Context context) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(context, 12.0f);
        return params;
    }

    private static LinearLayout row(Context context) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    private static TextView label(Context context, String value, float size, int color) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextSize(2, size);
        view.setTypeface(NativeTheme.bodyTypeface());
        view.setTextColor(color);
        return view;
    }

    private static String percent(float value) {
        return Math.round(value * 100.0f) + "%";
    }

    private static String db(float value) {
        return (value > 0.0f ? "+" : "") + String.format(java.util.Locale.CHINA, "%.1f", value) + " dB";
    }

    private static int dp(Context context, float value) {
        return NativeTheme.dp(context, value);
    }
}
