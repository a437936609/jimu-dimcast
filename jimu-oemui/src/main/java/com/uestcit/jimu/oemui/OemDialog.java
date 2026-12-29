package com.uestcit.jimu.oemui;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * 领克 820A（753）原厂 TipC2（{@code tip2_base_content}）风格弹窗。
 *
 * <p>规格严格对齐原厂实测值（1920×1080 @ 160dpi，1dp=1px）：
 * <ul>
 *     <li>标准宽度 750dp、宽版表单/列表 940dp，最小高度 450dp，通用圆角 6dp；</li>
 *     <li>夜间容器 {@code #272727}（遮罩 dim 0.85），日间容器 {@code #FFFFFF}（遮罩 dim 0.70）；</li>
 *     <li>标题 44sp、正文 34sp、底部按钮 264×72dp（间距 32dp、距底 48dp、32sp）；</li>
 *     <li>自动保护生命周期与动态钳制内容区最大高度，杜绝按钮裁切或 WindowLeaked。</li>
 * </ul>
 */
public final class OemDialog extends Dialog {

    public interface OnAction {
        void onAction(OemDialog dialog);
    }

    public interface OnChoice {
        void onSelect(OemDialog dialog, int index);
    }

    private final LinearLayout root;
    private final TextView titleView;
    private final TextView subtitleView;
    private final ScrollView msgScroll;
    private final TextView messageView;
    private final FrameLayout customContainer;
    private final LinearLayout btnRow;
    private final Button btnNeutral;
    private final Button btnNegative;
    private final Button btnPositive;

    private boolean wideMode;

    private OemDialog(Context context) {
        super(context, R.style.OemDialogTheme);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        setCanceledOnTouchOutside(true);
        setContentView(R.layout.oem_dialog_base);

        root = findViewById(R.id.oem_dlg_root);
        titleView = findViewById(R.id.oem_dlg_title);
        subtitleView = findViewById(R.id.oem_dlg_subtitle);
        msgScroll = findViewById(R.id.oem_dlg_msg_scroll);
        messageView = findViewById(R.id.oem_dlg_message);
        customContainer = findViewById(R.id.oem_dlg_custom_container);
        btnRow = findViewById(R.id.oem_dlg_btn_row);
        btnNeutral = findViewById(R.id.oem_dlg_btn_neutral);
        btnNegative = findViewById(R.id.oem_dlg_btn_negative);
        btnPositive = findViewById(R.id.oem_dlg_btn_positive);
    }

    public static Builder builder(Context context) {
        return new Builder(context);
    }

    public static OemDialog alert(Context context, CharSequence title, CharSequence message,
                                  CharSequence okText, Runnable onOk) {
        return builder(context)
                .title(title)
                .message(message)
                .positive(TextUtils.isEmpty(okText) ? "知道了" : okText, d -> {
                    if (onOk != null) onOk.run();
                })
                .show();
    }

    public static OemDialog confirm(Context context, CharSequence title, CharSequence message,
                                    CharSequence okText, Runnable onConfirm) {
        return builder(context)
                .title(title)
                .message(message)
                .negative("取消", null)
                .positive(TextUtils.isEmpty(okText) ? "确定" : okText, d -> {
                    if (onConfirm != null) onConfirm.run();
                })
                .show();
    }

    public static OemDialog confirmDanger(Context context, CharSequence title, CharSequence message,
                                          CharSequence okText, Runnable onConfirm) {
        return builder(context)
                .title(title)
                .message(message)
                .negative("取消", null)
                .positiveDanger(TextUtils.isEmpty(okText) ? "确认执行" : okText, d -> {
                    if (onConfirm != null) onConfirm.run();
                })
                .show();
    }

    public static OemDialog singleChoice(Context context, CharSequence title, String[] items,
                                         int selectedIndex, OnChoice onChoice) {
        OemPalette p = OemPalette.of(context);
        LinearLayout list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);

        final OemDialog[] ref = new OemDialog[1];
        for (int i = 0; i < items.length; i++) {
            final int idx = i;
            boolean sel = idx == selectedIndex;
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(p.dp(88));
            row.setPadding(p.dp(28), p.dp(16), p.dp(28), p.dp(16));
            row.setBackground(p.stateRect(
                    sel ? p.accentSoft : Color.TRANSPARENT,
                    p.surfacePressed, 0, 0, p.radiusCommon));
            row.setClickable(true);

            TextView tv = new TextView(context);
            tv.setText(items[i]);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 32);
            tv.setTextColor(sel ? p.accent : p.textPrimary);
            if (sel) tv.getPaint().setFakeBoldText(true);
            row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            if (sel) {
                TextView mark = new TextView(context);
                mark.setText("✓");
                mark.setTextSize(TypedValue.COMPLEX_UNIT_SP, 32);
                mark.setTextColor(p.accent);
                mark.getPaint().setFakeBoldText(true);
                row.addView(mark);
            }

            row.setOnClickListener(v -> {
                if (ref[0] != null) ref[0].dismiss();
                if (onChoice != null) onChoice.onSelect(ref[0], idx);
            });
            list.addView(row, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            if (i < items.length - 1) {
                View div = new View(context);
                div.setBackgroundColor(p.dialogDivider);
                list.addView(div, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, p.dp(1)));
            }
        }

        ScrollView scroll = new ScrollView(context);
        scroll.setScrollbarFadingEnabled(false);
        scroll.addView(list, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        OemDialog dlg = builder(context)
                .title(title)
                .content(scroll)
                .negative("取消", null)
                .create();
        ref[0] = dlg;
        dlg.show();
        return dlg;
    }

    public static Dialog showLoading(Context context, CharSequence message) {
        Activity act = findActivity(context);
        if (act != null && (act.isFinishing() || act.isDestroyed())) {
            return null;
        }
        Dialog d = new Dialog(context, R.style.OemDialogTheme);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        d.setCancelable(false);
        d.setCanceledOnTouchOutside(false);
        d.setContentView(R.layout.oem_dialog_loading);
        TextView tv = d.findViewById(R.id.oem_loading_text);
        if (tv != null) {
            tv.setText(TextUtils.isEmpty(message) ? "处理中..." : message);
        }
        d.show();
        Window win = d.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            WindowManager.LayoutParams lp = win.getAttributes();
            lp.dimAmount = OemPalette.isNight(context) ? 0.85f : 0.70f;
            lp.gravity = Gravity.CENTER;
            win.setAttributes(lp);
            win.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        }
        return d;
    }

    /** 弹窗内原车车规输入框（76dp 高、30sp、6dp 圆角、聚焦青绿描边）。 */
    public static EditText createEditText(Context context, CharSequence hint, String initialValue, int inputType) {
        OemPalette p = OemPalette.of(context);
        EditText et = new EditText(context);
        et.setBackgroundResource(R.drawable.oem_bg_input);
        et.setHint(hint);
        et.setTextColor(p.textPrimary);
        et.setHintTextColor(p.textHint);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
        et.setMinHeight(context.getResources().getDimensionPixelSize(R.dimen.oem_input_height));
        et.setPadding(p.dp(24), p.dp(16), p.dp(24), p.dp(16));
        et.setSingleLine((inputType & InputType.TYPE_TEXT_FLAG_MULTI_LINE) == 0);
        et.setInputType(inputType);
        if (!TextUtils.isEmpty(initialValue)) {
            et.setText(initialValue);
            et.setSelection(initialValue.length());
        }
        return et;
    }

    /** 弹窗内字段标签（24sp）。 */
    public static TextView createFieldLabel(Context context, CharSequence text) {
        OemPalette p = OemPalette.of(context);
        TextView tv = new TextView(context);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        tv.setTextColor(p.textSecondary);
        tv.setPadding(0, p.dp(14), 0, p.dp(8));
        return tv;
    }

    /** 弹窗内安全/警告横幅（24sp 高对比）。 */
    public static TextView createWarnBanner(Context context, CharSequence text) {
        OemPalette p = OemPalette.of(context);
        TextView tv = new TextView(context);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        tv.setTextColor(p.warnText);
        tv.setLineSpacing(0f, 1.2f);
        tv.setPadding(p.dp(20), p.dp(16), p.dp(20), p.dp(16));
        tv.setBackground(p.roundRect(p.warnSoft, OemPalette.applyAlpha(p.warn, 0x99), p.dp(1), p.radiusCommon));
        return tv;
    }

    /** 弹窗内列表可选行（88dp 高、6dp 圆角、原车按压态）。 */
    public static LinearLayout createDialogRow(Context context, String title, String sub, String rightBadge, int badgeColor) {
        OemPalette p = OemPalette.of(context);
        LinearLayout item = new LinearLayout(context);
        item.setOrientation(LinearLayout.HORIZONTAL);
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setMinimumHeight(p.dp(88));
        item.setPadding(p.dp(24), p.dp(14), p.dp(24), p.dp(14));
        item.setBackground(p.stateRect(p.surfaceSub, p.surfacePressed, p.border, p.dp(1), p.radiusCommon));
        item.setClickable(true);

        LinearLayout info = new LinearLayout(context);
        info.setOrientation(LinearLayout.VERTICAL);
        TextView tvTitle = new TextView(context);
        tvTitle.setText(title);
        tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
        tvTitle.setTextColor(p.textPrimary);
        tvTitle.getPaint().setFakeBoldText(true);
        info.addView(tvTitle);

        if (!TextUtils.isEmpty(sub)) {
            TextView tvSub = new TextView(context);
            tvSub.setText(sub);
            tvSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
            tvSub.setTextColor(p.textSecondary);
            tvSub.setPadding(0, p.dp(4), 0, 0);
            info.addView(tvSub);
        }
        item.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (!TextUtils.isEmpty(rightBadge)) {
            TextView badge = new TextView(context);
            badge.setText(rightBadge);
            badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
            badge.setTextColor(badgeColor);
            badge.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            badge.setPadding(p.dp(16), 0, 0, 0);
            item.addView(badge);
        }
        return item;
    }

    public Button getNeutralButton() {
        return btnNeutral;
    }

    public Button getNegativeButton() {
        return btnNegative;
    }

    public Button getPositiveButton() {
        return btnPositive;
    }

    @Override
    public void show() {
        Activity act = findActivity(getContext());
        if (act != null && (act.isFinishing() || act.isDestroyed())) {
            return;
        }
        super.show();
        Window win = getWindow();
        if (win == null) return;

        Context ctx = getContext();
        OemPalette p = OemPalette.of(ctx);
        int screenW = ctx.getResources().getDisplayMetrics().widthPixels;
        int screenH = ctx.getResources().getDisplayMetrics().heightPixels;
        int targetW = ctx.getResources().getDimensionPixelSize(
                wideMode ? R.dimen.oem_dialog_wide_width : R.dimen.oem_dialog_width);
        int clampedW = Math.min(targetW, Math.max(p.dp(600), screenW - p.dp(96)));

        win.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
        WindowManager.LayoutParams lp = win.getAttributes();
        lp.width = clampedW;
        lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
        lp.gravity = Gravity.CENTER;
        lp.dimAmount = p.night ? 0.85f : 0.70f;
        win.setAttributes(lp);
        win.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);

        layoutButtons(ctx, p);

        final int maxMsgH = Math.round(screenH * 0.42f);
        final int maxCustomH = Math.round(screenH * (wideMode ? 0.56f : 0.48f));
        root.post(() -> {
            if (!isShowing()) return;
            if (msgScroll.getVisibility() == View.VISIBLE && msgScroll.getHeight() > maxMsgH) {
                ViewGroup.LayoutParams mlp = msgScroll.getLayoutParams();
                if (mlp != null) {
                    mlp.height = maxMsgH;
                    msgScroll.setLayoutParams(mlp);
                }
            }
            if (customContainer.getVisibility() == View.VISIBLE && customContainer.getHeight() > maxCustomH) {
                ViewGroup.LayoutParams clp = customContainer.getLayoutParams();
                if (clp != null) {
                    clp.height = maxCustomH;
                    customContainer.setLayoutParams(clp);
                }
            }
        });
    }

    private void layoutButtons(Context ctx, OemPalette p) {
        Button[] all = {btnNeutral, btnNegative, btnPositive};
        int visibleCount = 0;
        for (Button b : all) {
            if (b.getVisibility() == View.VISIBLE) visibleCount++;
        }
        if (visibleCount == 0) {
            btnRow.setVisibility(View.GONE);
            return;
        }
        btnRow.setVisibility(View.VISIBLE);
        int stdW = ctx.getResources().getDimensionPixelSize(R.dimen.oem_dialog_btn_width);
        int stdH = ctx.getResources().getDimensionPixelSize(R.dimen.oem_dialog_btn_height);
        int gap = visibleCount >= 3 ? p.dp(24) : ctx.getResources().getDimensionPixelSize(R.dimen.oem_dialog_btn_gap);

        boolean first = true;
        for (Button b : all) {
            if (b.getVisibility() != View.VISIBLE) continue;
            LinearLayout.LayoutParams blp;
            if (visibleCount >= 3) {
                blp = new LinearLayout.LayoutParams(0, stdH, 1f);
            } else {
                blp = new LinearLayout.LayoutParams(stdW, stdH);
            }
            blp.setMarginStart(first ? 0 : gap);
            b.setLayoutParams(blp);
            first = false;
        }
    }

    private static Activity findActivity(Context context) {
        Context c = context;
        while (c instanceof ContextWrapper) {
            if (c instanceof Activity) {
                return (Activity) c;
            }
            c = ((ContextWrapper) c).getBaseContext();
        }
        return null;
    }

    public static final class Builder {
        private final OemDialog dialog;

        private Builder(Context context) {
            this.dialog = new OemDialog(context);
        }

        public Builder wide() {
            dialog.wideMode = true;
            return this;
        }

        public Builder cancelable(boolean cancelable) {
            dialog.setCancelable(cancelable);
            dialog.setCanceledOnTouchOutside(cancelable);
            return this;
        }

        public Builder title(CharSequence title) {
            if (!TextUtils.isEmpty(title)) {
                dialog.titleView.setText(title);
                dialog.titleView.setVisibility(View.VISIBLE);
            }
            return this;
        }

        public Builder subtitle(CharSequence subtitle) {
            if (!TextUtils.isEmpty(subtitle)) {
                dialog.subtitleView.setText(subtitle);
                dialog.subtitleView.setVisibility(View.VISIBLE);
            }
            return this;
        }

        public Builder message(CharSequence message) {
            if (!TextUtils.isEmpty(message)) {
                dialog.messageView.setGravity(Gravity.CENTER);
                dialog.messageView.setText(message);
                dialog.msgScroll.setVisibility(View.VISIBLE);
            }
            return this;
        }

        public Builder messageLeft(CharSequence message) {
            if (!TextUtils.isEmpty(message)) {
                dialog.messageView.setGravity(Gravity.START);
                dialog.messageView.setText(message);
                dialog.msgScroll.setVisibility(View.VISIBLE);
            }
            return this;
        }

        public Builder content(View view) {
            dialog.customContainer.removeAllViews();
            if (view != null) {
                int h = ViewGroup.LayoutParams.WRAP_CONTENT;
                if (view.getLayoutParams() != null) {
                    h = view.getLayoutParams().height;
                }
                dialog.customContainer.addView(view, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, h));
                dialog.customContainer.setVisibility(View.VISIBLE);
            }
            return this;
        }

        public Builder neutral(CharSequence text, OnAction action) {
            return neutral(text, false, action);
        }

        public Builder neutral(CharSequence text, boolean keepOpen, OnAction action) {
            dialog.btnNeutral.setText(text);
            dialog.btnNeutral.setVisibility(View.VISIBLE);
            dialog.btnNeutral.setOnClickListener(v -> {
                if (action != null) action.onAction(dialog);
                if (!keepOpen) dialog.dismiss();
            });
            return this;
        }

        public Builder negative(CharSequence text, OnAction action) {
            return negative(text, false, action);
        }

        public Builder negative(CharSequence text, boolean keepOpen, OnAction action) {
            dialog.btnNegative.setText(text);
            dialog.btnNegative.setVisibility(View.VISIBLE);
            dialog.btnNegative.setOnClickListener(v -> {
                if (action != null) action.onAction(dialog);
                if (!keepOpen) dialog.dismiss();
            });
            return this;
        }

        public Builder positive(CharSequence text, OnAction action) {
            return positive(text, false, action);
        }

        public Builder positive(CharSequence text, boolean keepOpen, OnAction action) {
            dialog.btnPositive.setBackgroundResource(R.drawable.oem_bg_btn_primary);
            dialog.btnPositive.setTextColor(dialog.getContext().getColorStateList(R.color.oem_btn_primary_text_sel));
            dialog.btnPositive.setText(text);
            dialog.btnPositive.setVisibility(View.VISIBLE);
            dialog.btnPositive.setOnClickListener(v -> {
                if (action != null) action.onAction(dialog);
                if (!keepOpen) dialog.dismiss();
            });
            return this;
        }

        public Builder positiveDanger(CharSequence text, OnAction action) {
            return positiveDanger(text, false, action);
        }

        public Builder positiveDanger(CharSequence text, boolean keepOpen, OnAction action) {
            dialog.btnPositive.setBackgroundResource(R.drawable.oem_bg_btn_danger);
            dialog.btnPositive.setTextColor(Color.WHITE);
            dialog.btnPositive.getPaint().setFakeBoldText(true);
            dialog.btnPositive.setText(text);
            dialog.btnPositive.setVisibility(View.VISIBLE);
            dialog.btnPositive.setOnClickListener(v -> {
                if (action != null) action.onAction(dialog);
                if (!keepOpen) dialog.dismiss();
            });
            return this;
        }

        public Builder onDismiss(OnDismissListener listener) {
            dialog.setOnDismissListener(listener);
            return this;
        }

        public OemDialog create() {
            return dialog;
        }

        public OemDialog show() {
            dialog.show();
            return dialog;
        }
    }
}
