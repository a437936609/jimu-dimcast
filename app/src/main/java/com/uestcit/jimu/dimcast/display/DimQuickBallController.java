package com.uestcit.jimu.dimcast.display;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;
import com.uestcit.jimu.dimcast.mode.DimMode;

/**
 * Optional floating quick-toggle pill on Display 0 allowing 1-tap switching between THEME and MAP_OVERLAY.
 */
public final class DimQuickBallController {
    public interface ToggleCallback {
        void onToggleRequested();
    }

    private final Context appContext;
    private final WindowManager wm;
    private final ToggleCallback callback;
    private TextView pill;
    private WindowManager.LayoutParams lp;
    private boolean showing;
    private float downRawX, downRawY;
    private int startX, startY;
    private boolean dragged;

    public DimQuickBallController(Context context, ToggleCallback callback) {
        this.appContext = context.getApplicationContext();
        this.wm = (WindowManager) appContext.getSystemService(Context.WINDOW_SERVICE);
        this.callback = callback;
    }

    public void setVisible(boolean visible, DimMode currentUserMode) {
        if (!visible || !Settings.canDrawOverlays(appContext) || wm == null) {
            hide();
            return;
        }
        if (pill == null) {
            buildPill();
        }
        updateLabel(currentUserMode);
        if (!showing) {
            try {
                wm.addView(pill, lp);
                showing = true;
            } catch (Throwable ignored) {
            }
        }
    }

    public void updateLabel(DimMode userMode) {
        if (pill == null) return;
        String text = userMode == DimMode.THEME ? "仪表: 主题" : (userMode == DimMode.MAP_OVERLAY ? "仪表: 地图+词" : (userMode == DimMode.MAP_ONLY ? "仪表: 地图" : "仪表: 关"));
        pill.setText(text);
    }

    public void hide() {
        if (showing && wm != null && pill != null) {
            try {
                wm.removeViewImmediate(pill);
            } catch (Throwable ignored) {
            }
        }
        showing = false;
    }

    private void buildPill() {
        pill = new TextView(appContext);
        pill.setTextColor(Color.WHITE);
        pill.setTextSize(15f);
        pill.setPadding(24, 12, 24, 12);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xD90F172A);
        bg.setStroke(2, 0xAA38BDF8);
        bg.setCornerRadius(28f);
        pill.setBackground(bg);

        lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.LEFT;
        lp.x = 1660;
        lp.y = 140;
        lp.setTitle("JimuDimQuickBall");

        pill.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downRawX = event.getRawX();
                    downRawY = event.getRawY();
                    startX = lp.x;
                    startY = lp.y;
                    dragged = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    int dx = Math.round(event.getRawX() - downRawX);
                    int dy = Math.round(event.getRawY() - downRawY);
                    if (Math.abs(dx) > 8 || Math.abs(dy) > 8) {
                        dragged = true;
                        lp.x = startX + dx;
                        lp.y = startY + dy;
                        try {
                            wm.updateViewLayout(pill, lp);
                        } catch (Throwable ignored) {
                        }
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    if (!dragged && callback != null) {
                        callback.onToggleRequested();
                    }
                    return true;
                default:
                    return false;
            }
        });
    }
}
