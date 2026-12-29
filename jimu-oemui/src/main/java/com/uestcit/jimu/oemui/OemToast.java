package com.uestcit.jimu.oemui;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.widget.TextView;
import android.widget.Toast;

/**
 * 领克 820A（753）原厂反色高对比 Toast（对齐 {@code ecarx.tip} {@code XCToast} / {@code tip2_toast}）。
 *
 * <p>夜间纯白底黑字、日间深黑底白字，圆角 9dp、字号 35sp，距底 76dp 避让底部 136dp 空调 Dock。
 */
public final class OemToast {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static Toast activeToast;

    private OemToast() {
    }

    public static void showShort(Context context, CharSequence message) {
        show(context, message, Toast.LENGTH_SHORT);
    }

    public static void showLong(Context context, CharSequence message) {
        show(context, message, Toast.LENGTH_LONG);
    }

    public static void cancel() {
        MAIN.post(() -> {
            if (activeToast != null) {
                try {
                    activeToast.cancel();
                } catch (Throwable ignored) {
                }
                activeToast = null;
            }
        });
    }

    private static void show(Context context, CharSequence message, int duration) {
        if (context == null || TextUtils.isEmpty(message)) return;
        final Context ctx = context;
        final CharSequence msg = message;
        MAIN.post(() -> {
            if (activeToast != null) {
                try {
                    activeToast.cancel();
                } catch (Throwable ignored) {
                }
                activeToast = null;
            }
            try {
                TextView tv = (TextView) LayoutInflater.from(ctx).inflate(R.layout.oem_toast, null);
                tv.setText(msg);
                Toast toast = new Toast(ctx.getApplicationContext());
                toast.setDuration(duration);
                toast.setView(tv);
                int yOffset = ctx.getResources().getDimensionPixelSize(R.dimen.oem_toast_y_offset);
                toast.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, 0, yOffset);
                activeToast = toast;
                toast.show();
            } catch (Throwable ignored) {
            }
        });
    }
}
