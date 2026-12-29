package com.uestcit.jimu.oemui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

/**
 * 领克 820A（753）原车功能页标准控件工厂。
 *
 * <p>统一提供 192dp 左侧导航栏项、6dp 锐利微圆角卡片、92dp 开关行、领克定制开关（100×46dp）、
 * 滑块 + 56dp 步进按钮、64dp 原车按钮、分段选择器与遥测数据卡片，全部基于 {@link OemPalette} 昼夜自适应。
 */
public final class OemUiFactory {

    public interface OnBoolChanged {
        void onChanged(boolean checked);
    }

    private OemUiFactory() {
    }

    public static TextView createText(Context ctx, CharSequence text, float sp, int color, boolean bold) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        tv.setTextColor(color);
        if (bold) tv.getPaint().setFakeBoldText(true);
        return tv;
    }

    public static LinearLayout createCard(Context ctx, OemPalette p, int padH, int padV) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(padH, padV, padH, padV);
        card.setBackground(p.roundRect(p.surface, p.divider, p.dp(1), p.radiusCommon));
        return card;
    }

    public static LinearLayout createSubPanel(Context ctx, OemPalette p, int padH, int padV) {
        LinearLayout panel = new LinearLayout(ctx);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(padH, padV, padH, padV);
        panel.setBackground(p.roundRect(p.surfaceSub, p.divider, p.dp(1), p.radiusCommon));
        return panel;
    }

    public static View createDivider(Context ctx, OemPalette p) {
        View v = new View(ctx);
        v.setBackgroundColor(p.divider);
        return v;
    }

    public static LinearLayout createSectionHeader(Context ctx, String title, String sub, OemPalette p) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(createText(ctx, title, 32, p.textPrimary, true));
        if (!TextUtils.isEmpty(sub)) {
            TextView subTv = createText(ctx, sub, 22, p.textSecondary, false);
            subTv.setPadding(0, p.dp(6), 0, 0);
            box.addView(subTv);
        }
        return box;
    }

    /**
     * 原车左侧 192dp 垂直主导航项（图标 44dp + 28sp 短标题）。
     */
    public static LinearLayout createNavRailItem(Context ctx, int iconRes, String label, OemPalette p) {
        LinearLayout item = new LinearLayout(ctx);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER);
        item.setClickable(true);
        item.setFocusable(true);
        item.setPadding(p.dp(12), p.dp(20), p.dp(12), p.dp(20));

        ImageView iv = new ImageView(ctx);
        iv.setId(android.R.id.icon);
        iv.setImageResource(iconRes);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams ivLp = new LinearLayout.LayoutParams(p.dp(44), p.dp(44));
        item.addView(iv, ivLp);

        TextView tv = createText(ctx, label, 28, p.textSecondary, false);
        tv.setId(android.R.id.title);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        LinearLayout.LayoutParams tvLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tvLp.topMargin = p.dp(12);
        item.addView(tv, tvLp);
        return item;
    }

    public static void styleNavRailItem(LinearLayout item, boolean selected, OemPalette p) {
        if (item == null) return;
        ImageView iv = item.findViewById(android.R.id.icon);
        TextView tv = item.findViewById(android.R.id.title);
        if (selected) {
            // 左侧 5dp 领克青绿指示条 + 高对比底块
            Drawable bg = p.roundRect(p.navItemSelected, 0, 0, 0);
            Drawable bar = p.roundRect(p.accent, 0, 0, 0);
            LayerDrawable ld = new LayerDrawable(new Drawable[]{bg, bar});
            ld.setLayerWidth(1, p.dp(5));
            ld.setLayerGravity(1, Gravity.START | Gravity.FILL_VERTICAL);
            item.setBackground(ld);
            if (iv != null) iv.setColorFilter(p.textPrimary);
            if (tv != null) {
                tv.setTextColor(p.textPrimary);
                tv.getPaint().setFakeBoldText(true);
                tv.invalidate();
            }
        } else {
            item.setBackground(p.stateRect(Color.TRANSPARENT, p.navItemPressed, 0, 0, 0));
            if (iv != null) iv.setColorFilter(p.textMuted);
            if (tv != null) {
                tv.setTextColor(p.textMuted);
                tv.getPaint().setFakeBoldText(false);
                tv.invalidate();
            }
        }
    }

    public static Button createPrimaryButton(Context ctx, String text) {
        return createStyledButton(ctx, text, R.drawable.oem_bg_btn_primary,
                ctx.getColor(R.color.oem_btn_primary_text), 26, true);
    }

    public static Button createSecondaryButton(Context ctx, String text) {
        return createStyledButton(ctx, text, R.drawable.oem_bg_btn_secondary,
                ctx.getColor(R.color.oem_btn_secondary_text), 26, false);
    }

    public static Button createAccentButton(Context ctx, String text) {
        return createStyledButton(ctx, text, R.drawable.oem_bg_btn_accent,
                ctx.getColor(R.color.oem_on_accent), 26, true);
    }

    public static Button createDangerButton(Context ctx, String text) {
        return createStyledButton(ctx, text, R.drawable.oem_bg_btn_danger,
                Color.WHITE, 26, true);
    }

    public static Button createOutlineButton(Context ctx, String text, int strokeAndTextColor,
                                             int softFillColor, OemPalette p) {
        Button b = new Button(ctx);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(strokeAndTextColor);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        b.getPaint().setFakeBoldText(true);
        b.setMinHeight(p.dp(64));
        b.setMinimumHeight(p.dp(64));
        b.setPadding(p.dp(24), p.dp(10), p.dp(24), p.dp(10));
        b.setStateListAnimator(null);
        b.setBackground(p.stateRect(softFillColor, OemPalette.applyAlpha(strokeAndTextColor, 0x33),
                OemPalette.applyAlpha(strokeAndTextColor, 0x99), p.dp(2), p.radiusCommon));
        return b;
    }

    private static Button createStyledButton(Context ctx, String text, int bgRes, int fgColor,
                                             float sp, boolean bold) {
        OemPalette p = OemPalette.of(ctx);
        Button b = new Button(ctx);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(fgColor);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        if (bold) b.getPaint().setFakeBoldText(true);
        b.setMinHeight(p.dp(64));
        b.setMinimumHeight(p.dp(64));
        b.setPadding(p.dp(24), p.dp(10), p.dp(24), p.dp(10));
        b.setSingleLine(true);
        b.setEllipsize(TextUtils.TruncateAt.END);
        b.setStateListAnimator(null);
        b.setBackgroundResource(bgRes);
        return b;
    }

    /** 滑块步进按钮（56×56dp 原车热区，6dp 圆角）。 */
    public static ImageButton createStepButton(Context ctx, boolean plus, OemPalette p) {
        ImageButton b = new ImageButton(ctx);
        b.setImageResource(plus ? R.drawable.oem_ic_plus : R.drawable.oem_ic_minus);
        b.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        b.setBackground(p.stateRect(p.surfaceSub, p.surfacePressed, p.border, p.dp(1), p.radiusCommon));
        b.setContentDescription(plus ? "增加" : "减少");
        return b;
    }

    /** 领克原车定制胶囊开关（88×46dp 视觉轨道，无多余文字）。 */
    public static Switch createSwitch(Context ctx) {
        OemPalette p = OemPalette.of(ctx);
        Switch sw = new Switch(ctx);
        sw.setShowText(false);
        sw.setText("");
        sw.setTextOn("");
        sw.setTextOff("");
        sw.setTrackResource(R.drawable.oem_switch_track);
        sw.setThumbResource(R.drawable.oem_switch_thumb);
        sw.setSwitchMinWidth(p.dp(88));
        sw.setMinHeight(p.dp(46));
        sw.setMinWidth(p.dp(88));
        return sw;
    }

    /**
     * 原车设置开关行（最小高 92dp，标题 28sp + 说明 22sp + 右侧领克定制开关；整行可点击切换）。
     */
    public static Switch createSwitchRow(Context ctx, LinearLayout parent, String title, String hint,
                                         OemPalette p, boolean addBottomDivider, OnBoolChanged cb) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(p.dp(92));
        row.setPadding(p.dp(4), p.dp(14), p.dp(4), p.dp(14));

        LinearLayout textBox = new LinearLayout(ctx);
        textBox.setOrientation(LinearLayout.VERTICAL);
        textBox.addView(createText(ctx, title, 28, p.textPrimary, false));
        if (!TextUtils.isEmpty(hint)) {
            TextView h = createText(ctx, hint, 22, p.textSecondary, false);
            h.setPadding(0, p.dp(4), 0, 0);
            textBox.addView(h);
        }
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tLp.rightMargin = p.dp(20);
        row.addView(textBox, tLp);

        Switch sw = createSwitch(ctx);
        sw.setOnCheckedChangeListener((btn, checked) -> {
            if (cb != null) cb.onChanged(checked);
        });
        row.addView(sw);
        row.setClickable(true);
        row.setOnClickListener(v -> sw.toggle());
        parent.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        if (addBottomDivider) {
            View div = createDivider(ctx, p);
            parent.addView(div, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, p.dp(1)));
        }
        return sw;
    }

    /** 原车定制滑块（6dp 轨道 + 30dp 拇指，无截断缝隙）。 */
    public static SeekBar createSeekBar(Context ctx) {
        OemPalette p = OemPalette.of(ctx);
        SeekBar sb = new SeekBar(ctx);
        sb.setProgressDrawable(ctx.getDrawable(R.drawable.oem_seekbar_progress));
        sb.setThumb(ctx.getDrawable(R.drawable.oem_seekbar_thumb));
        sb.setSplitTrack(false);
        sb.setMinimumHeight(p.dp(48));
        sb.setPadding(p.dp(18), p.dp(8), p.dp(18), p.dp(8));
        return sb;
    }

    /** 原车分段单选芯片（高 60dp，圆角 6dp，24sp）。 */
    public static TextView createSegmentChip(Context ctx, String label, OemPalette p) {
        TextView tv = createText(ctx, label, 24, p.textSecondary, false);
        tv.setGravity(Gravity.CENTER);
        tv.setMinHeight(p.dp(60));
        tv.setPadding(p.dp(16), p.dp(12), p.dp(16), p.dp(12));
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setClickable(true);
        return tv;
    }

    public static void styleSegmentChip(TextView tv, boolean selected, int activeFill,
                                        int activeStroke, int activeText, OemPalette p) {
        if (tv == null) return;
        if (selected) {
            tv.setTextColor(activeText);
            tv.getPaint().setFakeBoldText(true);
            tv.setBackground(p.roundRect(activeFill, activeStroke, p.dp(2), p.radiusCommon));
        } else {
            tv.setTextColor(p.textSecondary);
            tv.getPaint().setFakeBoldText(false);
            tv.setBackground(p.stateRect(p.surface, p.surfacePressed, p.border, p.dp(1), p.radiusCommon));
        }
        tv.invalidate();
    }

    /** 状态指示圆点徽标（22sp）。 */
    public static TextView createStatusChip(Context ctx, String text, OemPalette p) {
        TextView tv = createText(ctx, "● " + text, 22, p.textPrimary, false);
        tv.setPadding(p.dp(18), p.dp(10), p.dp(18), p.dp(10));
        tv.setSingleLine(true);
        tv.setBackground(p.roundRect(p.surfaceSub, p.border, p.dp(1), p.radiusCommon));
        return tv;
    }

    public static void styleStatusChip(TextView tv, String text, int dotColor, OemPalette p) {
        if (tv == null) return;
        SpannableString ss = new SpannableString("● " + text);
        ss.setSpan(new ForegroundColorSpan(dotColor), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        ss.setSpan(new ForegroundColorSpan(p.textPrimary), 1, ss.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        tv.setText(ss);
        tv.setBackground(p.roundRect(p.surfaceSub, OemPalette.applyAlpha(dotColor, 0x88), p.dp(1), p.radiusCommon));
    }

    /** 遥测/诊断读数瓦片（项名 22sp，数值 28sp 等宽粗体，圆角 6dp）。 */
    public static TextView createTelemetryTile(Context ctx, LinearLayout rowParent, String label,
                                               String initialValue, float weight, boolean isLast, OemPalette p) {
        LinearLayout tile = new LinearLayout(ctx);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setPadding(p.dp(18), p.dp(14), p.dp(18), p.dp(14));
        tile.setBackground(p.roundRect(p.surfaceSub, p.divider, p.dp(1), p.radiusCommon));

        TextView lbl = createText(ctx, label, 22, p.textSecondary, false);
        lbl.setSingleLine(true);
        lbl.setEllipsize(TextUtils.TruncateAt.END);
        tile.addView(lbl);

        TextView val = createText(ctx, initialValue, 26, p.textPrimary, true);
        val.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        val.setPadding(0, p.dp(8), 0, 0);
        val.setSingleLine(true);
        val.setEllipsize(TextUtils.TruncateAt.END);
        tile.addView(val);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight);
        if (!isLast) lp.rightMargin = p.dp(14);
        rowParent.addView(tile, lp);
        return val;
    }
}
