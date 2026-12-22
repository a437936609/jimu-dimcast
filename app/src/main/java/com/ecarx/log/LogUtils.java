package com.ecarx.log;

import android.text.TextUtils;
import android.util.Log;

/**
 * ota-apks 统一日志工具（共享工程 {@code ecarx.log} / Gradle {@code :ecarx-log}）。
 * 仅走 {@link Log}；不做文件落盘 / Toast。各业务旧 {@code LogUtils} 应转发到本类。
 */
public final class LogUtils {
    /** 未指定 tag 时的默认值；可用 {@link #setDefaultTag(String)} 按应用覆盖 */
    public static final String DEFAULT_TAG = "Lynkco";

    private static volatile String sDefaultTag = DEFAULT_TAG;
    private static volatile boolean sEnabled = true;
    /** 最低输出级别，默认 INFO（屏蔽 Release 高频 V/D 写入 logd；调试后门可动态调低至 DEBUG/VERBOSE） */
    private static volatile int sMinPriority = Log.INFO;

    private LogUtils() {}

    /** 总开关：关则全部 println 直接返回 */
    public static void setEnabled(boolean enabled) {
        sEnabled = enabled;
    }

    public static boolean isEnabled() {
        return sEnabled;
    }

    /** 设置最低输出日志级别（如 {@link Log#VERBOSE} / {@link Log#DEBUG} / {@link Log#INFO}） */
    public static void setMinPriority(int minPriority) {
        sMinPriority = minPriority;
    }

    public static int getMinPriority() {
        return sMinPriority;
    }

    /** 供调用侧快速判断是否需要构造复杂日志字符串 */
    public static boolean isLoggable(int priority) {
        return sEnabled && priority >= sMinPriority;
    }

    /** 覆盖无 tag 重载使用的默认 tag（如 SYSTEMUI_LOG_815 / XCSettings） */
    public static void setDefaultTag(String tag) {
        if (!TextUtils.isEmpty(tag)) {
            sDefaultTag = tag;
        }
    }

    public static String getDefaultTag() {
        return sDefaultTag;
    }

    private static String join(Object... args) {
        if (args == null || args.length == 0) {
            return "";
        }
        if (args.length == 1) {
            return args[0] == null ? "null" : String.valueOf(args[0]);
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < args.length; i++) {
            if (i > 0) {
                sb.append(' ');
            }
            sb.append(args[i] == null ? "null" : String.valueOf(args[i]));
        }
        return sb.toString();
    }

    private static void println(int priority, String tag, String msg) {
        if (!sEnabled || priority < sMinPriority) {
            return;
        }
        String t = TextUtils.isEmpty(tag) ? sDefaultTag : tag;
        String m = msg == null ? "" : msg;
        // logcat 单条约 4k；超长分段避免截断
        int len = m.length();
        if (len <= 3500) {
            Log.println(priority, t, m);
            return;
        }
        for (int start = 0; start < len; start += 3500) {
            int end = Math.min(start + 3500, len);
            Log.println(priority, t, m.substring(start, end));
        }
    }

    public static void v(String msg) {
        println(Log.VERBOSE, sDefaultTag, msg);
    }

    public static void v(String tag, String msg) {
        println(Log.VERBOSE, tag, msg);
    }

    public static void v(String tag, String msg, Throwable tr) {
        logWithThrowable(Log.VERBOSE, tag, msg, tr);
    }

    public static void d(String msg) {
        println(Log.DEBUG, sDefaultTag, msg);
    }

    public static void d(String tag, String msg) {
        println(Log.DEBUG, tag, msg);
    }

    public static void d(String tag, String msg, Throwable tr) {
        logWithThrowable(Log.DEBUG, tag, msg, tr);
    }

    public static void i(String msg) {
        println(Log.INFO, sDefaultTag, msg);
    }

    public static void i(String tag, String msg) {
        println(Log.INFO, tag, msg);
    }

    public static void i(String tag, String msg, Throwable tr) {
        logWithThrowable(Log.INFO, tag, msg, tr);
    }

    public static void w(String msg) {
        println(Log.WARN, sDefaultTag, msg);
    }

    public static void w(String tag, String msg) {
        println(Log.WARN, tag, msg);
    }

    public static void w(String tag, String msg, Throwable tr) {
        logWithThrowable(Log.WARN, tag, msg, tr);
    }

    /** 对齐 {@link Log#w(String, Throwable)} */
    public static void w(String tag, Throwable tr) {
        logWithThrowable(Log.WARN, tag, "", tr);
    }

    public static void e(String msg) {
        println(Log.ERROR, sDefaultTag, msg);
    }

    public static void e(String tag, String msg) {
        println(Log.ERROR, tag, msg);
    }

    public static void e(String tag, String msg, Throwable tr) {
        logWithThrowable(Log.ERROR, tag, msg, tr);
    }

    /** 对齐 {@link Log#e(String, Throwable)} */
    public static void e(String tag, Throwable tr) {
        logWithThrowable(Log.ERROR, tag, "", tr);
    }

    private static void logWithThrowable(int priority, String tag, String msg, Throwable tr) {
        if (!sEnabled || priority < sMinPriority) {
            return;
        }
        String t = TextUtils.isEmpty(tag) ? sDefaultTag : tag;
        String m = msg == null ? "" : msg;
        // 分段正文后附 stack（与 android.util.Log 三参语义一致）
        if (tr == null) {
            println(priority, t, m);
            return;
        }
        if (priority == Log.VERBOSE) {
            Log.v(t, m, tr);
        } else if (priority == Log.DEBUG) {
            Log.d(t, m, tr);
        } else if (priority == Log.INFO) {
            Log.i(t, m, tr);
        } else if (priority == Log.WARN) {
            Log.w(t, m, tr);
        } else {
            Log.e(t, m, tr);
        }
    }

    /** 多参数拼接后打 DEBUG（兼容 OEM 短名门面）；先判开关与级别避免无效 StringBuilder 拼串 */
    public static void dArgs(String tag, Object... args) {
        if (!sEnabled || Log.DEBUG < sMinPriority) {
            return;
        }
        println(Log.DEBUG, tag, join(args));
    }

    public static void iArgs(String tag, Object... args) {
        if (!sEnabled || Log.INFO < sMinPriority) {
            return;
        }
        println(Log.INFO, tag, join(args));
    }

    public static void eArgs(String tag, Object... args) {
        if (!sEnabled || Log.ERROR < sMinPriority) {
            return;
        }
        println(Log.ERROR, tag, join(args));
    }

    public static void vArgs(String tag, Object... args) {
        if (!sEnabled || Log.VERBOSE < sMinPriority) {
            return;
        }
        println(Log.VERBOSE, tag, join(args));
    }

    public static void wArgs(String tag, Object... args) {
        if (!sEnabled || Log.WARN < sMinPriority) {
            return;
        }
        println(Log.WARN, tag, join(args));
    }
}
