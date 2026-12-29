package com.uestcit.jimu.oemui;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;

/**
 * 领克 820A（753）原厂昼夜色彩与形状 Token 解析器。
 *
 * <p>严格遵循原厂资源限定符机制：{@code values/} 为夜间默认，{@code values-notnight/} 为日间覆盖。
 */
public final class OemPalette {
    public final boolean night;
    public final float density;

    public final int canvas;
    public final int navBg;
    public final int navItemSelected;
    public final int navItemPressed;
    public final int surface;
    public final int surfaceSub;
    public final int surfacePressed;

    public final int dialogBg;
    public final int dialogDivider;
    public final int inputBg;
    public final int inputStroke;

    public final int textPrimary;
    public final int textSecondary;
    public final int textMuted;
    public final int textHint;

    public final int divider;
    public final int border;

    public final int btnPrimaryBg;
    public final int btnPrimaryBgPressed;
    public final int btnPrimaryStroke;
    public final int btnPrimaryText;
    public final int btnSecondaryBg;
    public final int btnSecondaryBgPressed;
    public final int btnSecondaryStroke;
    public final int btnSecondaryText;

    public final int accent;
    public final int accentPressed;
    public final int accentSoft;
    public final int accentStroke;
    public final int onAccent;

    public final int ok;
    public final int okSoft;
    public final int warn;
    public final int warnSoft;
    public final int warnText;
    public final int danger;
    public final int dangerPressed;
    public final int dangerSoft;
    public final int dangerStroke;
    public final int dangerText;

    public final int switchTrackOff;
    public final int seekbarTrack;
    public final int logBg;

    public final int toastBg;
    public final int toastText;

    public final int radiusCommon;
    public final int radiusToast;

    private OemPalette(Context ctx) {
        this.night = isNight(ctx);
        this.density = ctx.getResources().getDisplayMetrics().density;

        this.canvas = ctx.getColor(R.color.oem_canvas);
        this.navBg = ctx.getColor(R.color.oem_nav_bg);
        this.navItemSelected = ctx.getColor(R.color.oem_nav_item_selected);
        this.navItemPressed = ctx.getColor(R.color.oem_nav_item_pressed);
        this.surface = ctx.getColor(R.color.oem_surface);
        this.surfaceSub = ctx.getColor(R.color.oem_surface_sub);
        this.surfacePressed = ctx.getColor(R.color.oem_surface_pressed);

        this.dialogBg = ctx.getColor(R.color.oem_dialog_bg);
        this.dialogDivider = ctx.getColor(R.color.oem_dialog_divider);
        this.inputBg = ctx.getColor(R.color.oem_input_bg);
        this.inputStroke = ctx.getColor(R.color.oem_input_stroke);

        this.textPrimary = ctx.getColor(R.color.oem_text_primary);
        this.textSecondary = ctx.getColor(R.color.oem_text_secondary);
        this.textMuted = ctx.getColor(R.color.oem_text_muted);
        this.textHint = ctx.getColor(R.color.oem_text_hint);

        this.divider = ctx.getColor(R.color.oem_divider);
        this.border = ctx.getColor(R.color.oem_border);

        this.btnPrimaryBg = ctx.getColor(R.color.oem_btn_primary_bg);
        this.btnPrimaryBgPressed = ctx.getColor(R.color.oem_btn_primary_bg_pressed);
        this.btnPrimaryStroke = ctx.getColor(R.color.oem_btn_primary_stroke);
        this.btnPrimaryText = ctx.getColor(R.color.oem_btn_primary_text);
        this.btnSecondaryBg = ctx.getColor(R.color.oem_btn_secondary_bg);
        this.btnSecondaryBgPressed = ctx.getColor(R.color.oem_btn_secondary_bg_pressed);
        this.btnSecondaryStroke = ctx.getColor(R.color.oem_btn_secondary_stroke);
        this.btnSecondaryText = ctx.getColor(R.color.oem_btn_secondary_text);

        this.accent = ctx.getColor(R.color.oem_accent);
        this.accentPressed = ctx.getColor(R.color.oem_accent_pressed);
        this.accentSoft = ctx.getColor(R.color.oem_accent_soft);
        this.accentStroke = ctx.getColor(R.color.oem_accent_stroke);
        this.onAccent = ctx.getColor(R.color.oem_on_accent);

        this.ok = ctx.getColor(R.color.oem_ok);
        this.okSoft = ctx.getColor(R.color.oem_ok_soft);
        this.warn = ctx.getColor(R.color.oem_warn);
        this.warnSoft = ctx.getColor(R.color.oem_warn_soft);
        this.warnText = ctx.getColor(R.color.oem_warn_text);
        this.danger = ctx.getColor(R.color.oem_danger);
        this.dangerPressed = ctx.getColor(R.color.oem_danger_pressed);
        this.dangerSoft = ctx.getColor(R.color.oem_danger_soft);
        this.dangerStroke = ctx.getColor(R.color.oem_danger_stroke);
        this.dangerText = ctx.getColor(R.color.oem_danger_text);

        this.switchTrackOff = ctx.getColor(R.color.oem_switch_track_off);
        this.seekbarTrack = ctx.getColor(R.color.oem_seekbar_track);
        this.logBg = ctx.getColor(R.color.oem_log_bg);

        this.toastBg = ctx.getColor(R.color.oem_toast_bg);
        this.toastText = ctx.getColor(R.color.oem_toast_text);

        this.radiusCommon = ctx.getResources().getDimensionPixelSize(R.dimen.oem_radius_common);
        this.radiusToast = ctx.getResources().getDimensionPixelSize(R.dimen.oem_radius_toast);
    }

    public static OemPalette of(Context context) {
        return new OemPalette(context);
    }

    /**
     * 遵循原厂默认夜间原则：仅当显式为 {@link Configuration#UI_MODE_NIGHT_NO} 时判定为日间。
     */
    public static boolean isNight(Context context) {
        int mask = context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return mask != Configuration.UI_MODE_NIGHT_NO;
    }

    public int dp(int value) {
        return Math.round(value * density);
    }

    public static int applyAlpha(int color, int alpha) {
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color));
    }

    public GradientDrawable roundRect(int fill, int stroke, int strokeW, int radiusPx) {
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.RECTANGLE);
        gd.setCornerRadius(radiusPx);
        gd.setColor(fill);
        if (strokeW > 0 && stroke != 0) {
            gd.setStroke(strokeW, stroke);
        }
        return gd;
    }

    public Drawable stateRect(int normalFill, int pressedFill, int stroke, int strokeW, int radiusPx) {
        StateListDrawable sld = new StateListDrawable();
        sld.addState(new int[]{android.R.attr.state_pressed}, roundRect(pressedFill, stroke, strokeW, radiusPx));
        sld.addState(new int[]{-android.R.attr.state_enabled}, roundRect(applyAlpha(normalFill, 0x66), stroke, strokeW, radiusPx));
        sld.addState(new int[]{}, roundRect(normalFill, stroke, strokeW, radiusPx));
        return sld;
    }
}
