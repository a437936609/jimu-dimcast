package com.uestcit.jimu.dimcast.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import com.uestcit.jimu.dimcast.R;
import com.uestcit.jimu.dimcast.bridge.DimDataHub;
import com.uestcit.jimu.dimcast.bridge.DimMediaListenerService;
import com.uestcit.jimu.dimcast.bridge.DimVehicleObserver;
import com.uestcit.jimu.dimcast.data.DimDataSnapshot;
import com.uestcit.jimu.dimcast.data.DimPreferences;
import com.uestcit.jimu.dimcast.mode.DimMode;
import com.uestcit.jimu.dimcast.mode.DimSafetyGate;
import com.uestcit.jimu.dimcast.mode.DimVisualState;
import com.uestcit.jimu.dimcast.service.DimCastService;
import com.uestcit.jimu.dimcast.signal.SignalKey;
import java.util.EnumMap;
import java.util.Map;

/**
 * Landscape cockpit parameter & diagnostic console for {@code com.uestcit.jimu.dimcast}:
 * - Obsidian glass cards, readiness dot chips, live 820A telemetry tiles
 * - 4-mode card selector, policy switches & permissions
 * - Fine-tune sliders with +/- step controls
 * - Two-level reset: per-section "恢复默认参数" and full "恢复初始设置" with confirmation
 * <p>
 * Note: The open theme library (import / scan / preview / apply / delete) is unified in
 * {@code com.ecarx.thememanager}'s "仪表" tab.
 */
public class DimCastSettingsActivity extends Activity implements DimDataHub.Listener {
    private static final String THEME_MANAGER_PKG = "com.ecarx.thememanager";
    private static final String THEME_MANAGER_MAIN = "com.ecarx.thememanager.main.MainActivity";

    // Cockpit palette
    private static final int BG_ROOT = 0xFF070B12;
    private static final int BG_CARD = 0xFF101724;
    private static final int BORDER_CARD = 0xFF1E2D43;
    private static final int BG_SURFACE = 0xFF141E30;
    private static final int BORDER_SURFACE = 0xFF24344C;
    private static final int ACCENT = 0xFF38BDF8;
    private static final int ACCENT_DARK = 0xFF0B2F4A;
    private static final int TEXT_PRI = 0xFFF8FAFC;
    private static final int TEXT_SEC = 0xFF94A3B8;
    private static final int OK_GREEN = 0xFF22C55E;
    private static final int WARN_AMBER = 0xFFF59E0B;
    private static final int DANGER_RED = 0xFFEF4444;

    private interface BoolCallback { void onChanged(boolean value); }
    private interface IntCallback { void onChanged(int value); }

    private static final class SliderHandle {
        final SeekBar seekBar;
        final TextView valueView;
        final int min;
        final int max;
        final String unit;

        SliderHandle(SeekBar seekBar, TextView valueView, int min, int max, String unit) {
            this.seekBar = seekBar;
            this.valueView = valueView;
            this.min = min;
            this.max = max;
            this.unit = unit;
        }

        void setValueSilently(int value) {
            int clamped = Math.max(min, Math.min(max, value));
            seekBar.setProgress(clamped - min);
            valueView.setText(clamped + unit);
        }
    }

    private DimPreferences prefs;
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private int statusRetryCount;
    private boolean suppressUiCallbacks;
    private final java.util.concurrent.atomic.AtomicBoolean refreshScheduled = new java.util.concurrent.atomic.AtomicBoolean(false);
    private volatile boolean activityActive;
    private android.app.AlertDialog activeDialog;
    private DimMode lastHighlightedMode;
    private long lastRenderedCoverVer = -1L;
    private final java.util.Map<TextView, String> chipStateCache = new java.util.HashMap<>();

    private View tabOverviewPane;
    private View tabDiagPane;
    private View tabTunePane;
    private TextView[] tabButtons = new TextView[3];
    private final Runnable throttledRefresh = () -> {
        refreshScheduled.set(false);
        if (!activityActive) return;
        refreshStatusAndTelemetry();
    };

    private final Map<DimMode, LinearLayout> modeCards = new EnumMap<>(DimMode.class);
    private final Map<DimMode, TextView> modeTags = new EnumMap<>(DimMode.class);

    // Header & status widgets
    private TextView headerModeBadge;
    private TextView chipDisplay;
    private TextView chipOverlay;
    private TextView chipMedia;
    private TextView chipNavi;
    private TextView chipParkVideo;

    // Telemetry tile value views
    private TextView tileSpeed;
    private TextView tileGear;
    private TextView tileDriveMode;
    private TextView tileTemp;
    private TextView tileRange;
    private TextView tileTires;
    private TextView tileDoor;
    private TextView tileRpm;
    private TextView tileAqi;
    private TextView tileHvac;
    private TextView tileLock;
    private TextView tileWindow;
    private TextView tileNaviNext;
    private TextView tileNaviEta;

    // Phase 6 expanded diagnostics
    private TextView tilePower;
    private TextView tileTsr;
    private TextView tileLights;
    private TextView tileChassis;
    private TextView tileComfort;
    private TextView tileNet;
    private TextView tileWpc;
    private TextView tileBus;
    private TextView tileDigest;

    // Extended diagnostics tab tiles (30+ signals previously hidden)
    private TextView diagFuelEv;
    private TextView diagTemps;
    private TextView diagEnergyAvg;
    private TextView diagTripBreakdown;
    private TextView diagCharge;
    private TextView diagAirQuality;
    private TextView diagRain;
    private TextView diagDynamics;
    private TextView diagBelts;
    private TextView diagWarnings;
    private TextView diagHvacDetail;
    private TextView diagNaviDetail;
    private TextView diagWeather;
    private TextView diagLyrics;

    // Live media preview
    private ImageView ivMediaCover;
    private TextView tvMediaTitle;
    private TextView tvMediaArtist;
    private TextView tvMediaLyric;
    private TextView tvMediaStatus;

    // Interactive controls
    private Switch swIdleFallbackTheme;
    private TextView overlayLyricWarn;
    private Switch swQuickBall;
    private Switch swCalibrator;
    private Switch swDebugHud;
    private SliderHandle slOffsetX;
    private SliderHandle slOffsetY;
    private SliderHandle slFontScale;
    private SliderHandle slPillAlpha;
    private SliderHandle slNightDim;

    private final Runnable statusRefreshTask = new Runnable() {
        @Override
        public void run() {
            refreshStatusAndTelemetry();
            DimCastService svc = DimCastService.getInstance();
            if ((svc == null || !svc.hasDimDisplay()) && statusRetryCount < 10) {
                statusRetryCount++;
                uiHandler.postDelayed(this, 400L);
            } else {
                uiHandler.postDelayed(this, 2000L);
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new DimPreferences(this);
        DimCastService.ensureStarted(this);
        setContentView(buildRootView());
        DimMediaListenerService.ensureEnabled(this);
        syncControlsFromPrefs();
    }

    @Override
    protected void onResume() {
        super.onResume();
        activityActive = true;
        DimDataHub.get().addListener(this);
        DimCastService svc = DimCastService.getInstance();
        if (svc != null) {
            svc.setSettingsActive(true);
        }
        syncControlsFromPrefs();
        refreshStatusAndTelemetry();
        statusRetryCount = 0;
        uiHandler.removeCallbacks(statusRefreshTask);
        long delay = (svc == null || !svc.hasDimDisplay()) ? 350L : 2000L;
        uiHandler.postDelayed(statusRefreshTask, delay);
    }

    @Override
    protected void onPause() {
        activityActive = false;
        uiHandler.removeCallbacks(statusRefreshTask);
        uiHandler.removeCallbacks(throttledRefresh);
        refreshScheduled.set(false);
        DimDataHub.get().removeListener(this);
        DimCastService svc = DimCastService.getInstance();
        if (svc != null) {
            svc.setSettingsActive(false);
        }
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        activityActive = false;
        uiHandler.removeCallbacksAndMessages(null);
        refreshScheduled.set(false);
        DimDataHub.get().removeListener(this);
        if (activeDialog != null) {
            try { activeDialog.dismiss(); } catch (Throwable ignored) {}
            activeDialog = null;
        }
        super.onDestroy();
    }

    @Override
    public void onDataChanged(boolean naviChanged) {
        if (!activityActive) return;
        if (refreshScheduled.compareAndSet(false, true)) {
            uiHandler.postDelayed(throttledRefresh, 200L);
        }
    }

    private View buildRootView() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG_ROOT);
        scroll.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(28), dp(20), dp(28), dp(28));
        scroll.addView(root);

        root.addView(buildHeaderBar());
        root.addView(buildTabBar());

        // Tab 0: Overview & mode switch
        LinearLayout overviewPane = new LinearLayout(this);
        overviewPane.setOrientation(LinearLayout.VERTICAL);
        tabOverviewPane = overviewPane;

        LinearLayout statusCard = makeCard(dp(16), dp(14));
        addTopMargin(statusCard, dp(12));
        statusCard.addView(buildReadinessChipRow());
        View divider = new View(this);
        divider.setBackgroundColor(0xFF1A2639);
        LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        divLp.topMargin = dp(12);
        divLp.bottomMargin = dp(10);
        statusCard.addView(divider, divLp);
        statusCard.addView(buildTelemetryTileRow());

        View div2 = new View(this);
        div2.setBackgroundColor(0xFF1A2639);
        LinearLayout.LayoutParams div2Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        div2Lp.topMargin = dp(10);
        div2Lp.bottomMargin = dp(8);
        statusCard.addView(div2, div2Lp);
        statusCard.addView(buildMediaPreviewRow());
        overviewPane.addView(statusCard);

        LinearLayout modeCard = makeCard(dp(18), dp(16));
        addTopMargin(modeCard, dp(14));
        modeCard.addView(makeSectionHeader("显示模式切换", "随时在原车仪表、纯净地图与开放主题间切换"));
        LinearLayout modeRow = new LinearLayout(this);
        modeRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams mrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mrLp.topMargin = dp(12);
        modeCard.addView(modeRow, mrLp);

        addModeCard(modeRow, DimMode.OFF, "原车仪表", "强行关闭投屏与叠层", "OFF", false);
        addModeCard(modeRow, DimMode.MAP_ONLY, "纯净高德", "仅投屏时显示纯高德", "MAP", false);
        addModeCard(modeRow, DimMode.MAP_OVERLAY, "地图+歌词", "仅投屏时叠加歌词", "LYRIC", false);
        addModeCard(modeRow, DimMode.THEME, "我的主题", "仅投 1920×720 主题", "THEME", true);
        overviewPane.addView(modeCard);
        root.addView(overviewPane);

        // Tab 1: Full signal diagnostics (30+ signals)
        View diagPane = buildFullDiagnosticsPane();
        tabDiagPane = diagPane;
        root.addView(diagPane);

        // Tab 2: Tuning, policies & permissions
        LinearLayout cols = new LinearLayout(this);
        cols.setOrientation(LinearLayout.HORIZONTAL);
        addTopMargin(cols, dp(12));
        tabTunePane = cols;
        root.addView(cols);

        // Left column: Display policy, permissions & pointer to Theme Store library
        LinearLayout policyCard = makeCard(dp(18), dp(16));
        LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
        leftLp.rightMargin = dp(12);
        cols.addView(policyCard, leftLp);

        policyCard.addView(makeSectionHeader("显示策略与权限", "导航避让、安全校准与系统授权"));

        LinearLayout switchBox = new LinearLayout(this);
        switchBox.setOrientation(LinearLayout.VERTICAL);
        switchBox.setPadding(dp(14), dp(8), dp(14), dp(8));
        switchBox.setBackground(roundRect(BG_SURFACE, BORDER_SURFACE, dp(1), dp(12)));
        addTopMargin(switchBox, dp(12));

        swIdleFallbackTheme = addSwitchRow(switchBox, "未投屏时显示我的主题",
                "关闭保持原车界面，开启则回退当前选中的「我的主题」", checked -> {
                    prefs.setIdleFallbackToTheme(checked);
                    DimCastService svc = DimCastService.getInstance();
                    if (svc != null) {
                        svc.setIdleFallbackToTheme(checked);
                    } else {
                        notifyServiceApply();
                    }
                    refreshStatusAndTelemetry();
                });
        overlayLyricWarn = makeText("⚠ 当前「我的主题」未包含歌词图层（lyric），「地图+歌词」模式下将按该主题原样显示", 11, WARN_AMBER, false);
        overlayLyricWarn.setPadding(0, 0, 0, dp(6));
        overlayLyricWarn.setVisibility(View.GONE);
        switchBox.addView(overlayLyricWarn);
        swQuickBall = addSwitchRow(switchBox, "中控屏快捷切换浮球", "一键在主题与地图+歌词间切换", checked -> {
            prefs.setShowQuickBall(checked);
            notifyServiceApply();
        });
        swCalibrator = addSwitchRow(switchBox, "弧形 A–H 安全区校准线", "仅在主题全屏态叠加参考框", checked -> {
            prefs.setShowCalibrator(checked);
            notifyServiceApply();
        });
        swDebugHud = addSwitchRow(switchBox, "仪表副屏叠加信号调试 HUD", "实车路测直接在仪表屏顶部叠加动力/灯光/底盘/门窗实时数据", checked -> {
            prefs.setShowDebugHud(checked);
            notifyServiceApply();
        });
        policyCard.addView(switchBox);

        // Permissions row
        LinearLayout permRow = new LinearLayout(this);
        permRow.setOrientation(LinearLayout.HORIZONTAL);
        addTopMargin(permRow, dp(12));

        Button overlayBtn = makeButton("悬浮窗权限", 0xFF1E293B, TEXT_PRI, false);
        overlayBtn.setOnClickListener(v -> openSettings(
                new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()))));
        permRow.addView(overlayBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button mediaBtn = makeButton("媒体读取授权", 0xFF1E293B, TEXT_PRI, false);
        LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        mLp.leftMargin = dp(8);
        mediaBtn.setOnClickListener(v -> {
            boolean ok = DimMediaListenerService.ensureEnabled(this);
            refreshStatusAndTelemetry();
            toast(ok ? "已自动授权通知与媒体监听" : "授权失败，请检查系统权限");
        });
        permRow.addView(mediaBtn, mLp);
        policyCard.addView(permRow);

        // Unified theme library notice pointing back to Theme Store
        LinearLayout storeHint = new LinearLayout(this);
        storeHint.setOrientation(LinearLayout.HORIZONTAL);
        storeHint.setGravity(Gravity.CENTER_VERTICAL);
        storeHint.setPadding(dp(14), dp(10), dp(14), dp(10));
        storeHint.setBackground(roundRect(0xFF0C2235, 0x6638BDF8, dp(1), dp(12)));
        addTopMargin(storeHint, dp(12));

        LinearLayout shText = new LinearLayout(this);
        shText.setOrientation(LinearLayout.VERTICAL);
        shText.addView(makeText("开放主题库已移至「主题商店 → 仪表」", 13, TEXT_PRI, true));
        shText.addView(makeText("导入、扫描、预览、切换与删除均在主题商店统一管理", 11, TEXT_SEC, false));
        storeHint.addView(shText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button openStoreBtn = makeButton("去主题商店", 0xFF0284C7, TEXT_PRI, true);
        openStoreBtn.setOnClickListener(v -> {
            Intent i = new Intent();
            i.setComponent(new ComponentName(THEME_MANAGER_PKG, THEME_MANAGER_MAIN));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            openSettings(i);
        });
        storeHint.addView(openStoreBtn);
        policyCard.addView(storeHint);

        // Right column: Fine-tuning sliders & reset
        LinearLayout tuneCard = makeCard(dp(18), dp(16));
        LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
        cols.addView(tuneCard, rightLp);

        LinearLayout tuneHead = new LinearLayout(this);
        tuneHead.setOrientation(LinearLayout.HORIZONTAL);
        tuneHead.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout tuneTitleBox = new LinearLayout(this);
        tuneTitleBox.setOrientation(LinearLayout.VERTICAL);
        tuneTitleBox.addView(makeText("画面微调参数", 17, TEXT_PRI, true));
        tuneTitleBox.addView(makeText("松开滑块或点击 ± 后同步至仪表副屏", 12, TEXT_SEC, false));
        tuneHead.addView(tuneTitleBox, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button resetTuneBtn = makeOutlineButton("恢复默认参数", ACCENT, 0x1A38BDF8);
        resetTuneBtn.setOnClickListener(v -> confirmResetTuning());
        tuneHead.addView(resetTuneBtn);
        tuneCard.addView(tuneHead);

        LinearLayout sliderBox = new LinearLayout(this);
        sliderBox.setOrientation(LinearLayout.VERTICAL);
        addTopMargin(sliderBox, dp(10));

        slOffsetX = addSliderRow(sliderBox, "全局水平偏移 X", -160, 160, 2, "px", v -> {
            prefs.setOffsetX(v);
            notifyServiceApply();
        });
        slOffsetY = addSliderRow(sliderBox, "全局垂直偏移 Y", -120, 120, 2, "px", v -> {
            prefs.setOffsetY(v);
            notifyServiceApply();
        });
        slFontScale = addSliderRow(sliderBox, "字号缩放",
                Math.round(DimPreferences.MIN_FONT_SCALE * 100f),
                Math.round(DimPreferences.MAX_FONT_SCALE * 100f),
                5, "%", v -> {
            prefs.setFontScale(v / 100f);
            notifyServiceApply();
        });
        slPillAlpha = addSliderRow(sliderBox, "歌词胶囊底透明度",
                Math.round(DimPreferences.MIN_PILL_ALPHA * 100f),
                Math.round(DimPreferences.MAX_PILL_ALPHA * 100f),
                5, "%", v -> {
            prefs.setPillAlpha(v / 100f);
            notifyServiceApply();
        });
        slNightDim = addSliderRow(sliderBox, "夜间亮度（100%=不压暗）",
                Math.round(DimPreferences.MIN_NIGHT_DIM * 100f),
                Math.round(DimPreferences.MAX_NIGHT_DIM * 100f),
                5, "%", v -> {
            prefs.setNightDimFactor(v / 100f);
            notifyServiceApply();
        });
        tuneCard.addView(sliderBox);
        switchTab(0);
        return scroll;
    }

    private View buildTabBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        addTopMargin(bar, dp(14));
        String[] labels = {"概览与控制", "全量信号诊断", "微调与权限"};
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            TextView tv = makeText(labels[i], 14, TEXT_PRI, true);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(dp(18), dp(9), dp(18), dp(9));
            tv.setClickable(true);
            tv.setOnClickListener(v -> switchTab(idx));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = dp(8);
            bar.addView(tv, lp);
            tabButtons[i] = tv;
        }
        return bar;
    }

    private void switchTab(int idx) {
        if (tabOverviewPane != null) tabOverviewPane.setVisibility(idx == 0 ? View.VISIBLE : View.GONE);
        if (tabDiagPane != null) tabDiagPane.setVisibility(idx == 1 ? View.VISIBLE : View.GONE);
        if (tabTunePane != null) tabTunePane.setVisibility(idx == 2 ? View.VISIBLE : View.GONE);
        for (int i = 0; i < tabButtons.length; i++) {
            TextView b = tabButtons[i];
            if (b == null) continue;
            boolean on = (i == idx);
            b.setTextColor(on ? ACCENT : TEXT_SEC);
            b.setBackground(roundRect(on ? ACCENT_DARK : BG_SURFACE, on ? ACCENT : BORDER_SURFACE, dp(1), dp(999)));
        }
    }

    private View buildFullDiagnosticsPane() {
        LinearLayout card = makeCard(dp(18), dp(16));
        addTopMargin(card, dp(12));
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(makeSectionHeader("全量车况与传感器诊断", "覆盖油电/能耗/行程/空气/警示灯/空调/导航/天气/多行歌词（当前车型无源项自动隐藏）"),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button copyBtn = makeOutlineButton("复制诊断 JSON", ACCENT, 0x1A38BDF8);
        copyBtn.setOnClickListener(v -> {
            android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(android.content.ClipData.newPlainText("dimcast-diag", DimDataHub.get().dumpDiagnosticsJson()));
                toast("已复制完整诊断 JSON");
            }
        });
        head.addView(copyBtn);
        card.addView(head);

        LinearLayout r1 = new LinearLayout(this); r1.setOrientation(LinearLayout.HORIZONTAL); addTopMargin(r1, dp(12));
        diagFuelEv = addTelemetryTile(r1, "油量% / 电量%", "--", 1f);
        diagTemps = addTelemetryTile(r1, "水温 / 机油温 / 车内温", "--", 1.2f);
        diagEnergyAvg = addTelemetryTile(r1, "平均油耗 / 电耗 / 回收", "--", 1.2f);
        diagTripBreakdown = addTelemetryTile(r1, "行程总/纯电/燃油/时长", "--", 1.4f);
        card.addView(r1);

        LinearLayout r2 = new LinearLayout(this); r2.setOrientation(LinearLayout.HORIZONTAL); addTopMargin(r2, dp(8));
        diagCharge = addTelemetryTile(r2, "充电枪 / 功率", "--", 1f);
        diagAirQuality = addTelemetryTile(r2, "PM2.5 外/内 · CO2", "--", 1.3f);
        diagRain = addTelemetryTile(r2, "雨量 / 机油液位", "--", 1f);
        // AdaptAPI pedal/steering/accel sources removed (743/744-ALL missing, 751/753 unimplemented); auto-restores when wired.
        diagDynamics = addTelemetryTile(r2, "油门 / 刹车 / 转角 / 加速度", "--", 1.5f);
        card.addView(r2);

        LinearLayout r3 = new LinearLayout(this); r3.setOrientation(LinearLayout.HORIZONTAL); addTopMargin(r3, dp(8));
        diagBelts = addTelemetryTile(r3, "安全带(主/副)", "--", 1.5f);
        diagWarnings = addTelemetryTile(r3, "主动告警灯", "--", 1.3f);
        diagHvacDetail = addTelemetryTile(r3, "空调 主/副/循环/AUTO", "--", 1.3f);
        card.addView(r3);

        LinearLayout r4 = new LinearLayout(this); r4.setOrientation(LinearLayout.HORIZONTAL); addTopMargin(r4, dp(8));
        diagNaviDetail = addTelemetryTile(r4, "导航电子眼 / 车道 / 服务区", "--", 1.5f);
        diagWeather = addTelemetryTile(r4, "天气服务(现象/湿度/城市)", "--", 1.3f);
        diagLyrics = addTelemetryTile(r4, "多行歌词(上/中/下)", "--", 1.5f);
        card.addView(r4);
        return card;
    }

    private View buildHeaderBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);

        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.ic_dimcast);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(dp(48), dp(48));
        iLp.rightMargin = dp(14);
        bar.addView(icon, iLp);

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        LinearLayout tRow = new LinearLayout(this);
        tRow.setOrientation(LinearLayout.HORIZONTAL);
        tRow.setGravity(Gravity.CENTER_VERTICAL);
        tRow.addView(makeText("积木仪表投屏", 23, TEXT_PRI, true));

        String verName = "1.5.7";
        try {
            String vn = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            if (vn != null && !vn.isEmpty()) verName = vn;
        } catch (Throwable ignored) {
        }
        TextView verChip = makeText("v" + verName, 12, ACCENT, true);
        verChip.setPadding(dp(8), dp(2), dp(8), dp(2));
        verChip.setBackground(roundRect(0x1F38BDF8, 0x5538BDF8, dp(1), dp(8)));
        LinearLayout.LayoutParams vLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vLp.leftMargin = dp(10);
        tRow.addView(verChip, vLp);

        titles.addView(tRow);
        titles.addView(makeText("领克 820A · 参数微调、车况与安全门禁诊断（主题库见主题商店）", 13, TEXT_SEC, false));
        bar.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        headerModeBadge = makeText("MAP_OVERLAY", 13, ACCENT, true);
        headerModeBadge.setPadding(dp(12), dp(6), dp(12), dp(6));
        headerModeBadge.setBackground(roundRect(ACCENT_DARK, ACCENT, dp(1), dp(999)));
        bar.addView(headerModeBadge);

        Button resetAllBtn = makeOutlineButton("恢复初始设置", 0xFFFCA5A5, 0x22EF4444);
        LinearLayout.LayoutParams raLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        raLp.leftMargin = dp(12);
        resetAllBtn.setOnClickListener(v -> confirmResetAll());
        bar.addView(resetAllBtn, raLp);

        return bar;
    }

    private View buildReadinessChipRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        chipDisplay = addStatusChip(row, "副屏 Display 1", false);
        chipOverlay = addStatusChip(row, "悬浮窗", false);
        chipMedia = addStatusChip(row, "通用媒体读取", false);
        chipNavi = addStatusChip(row, "导航状态", false);
        chipParkVideo = addStatusChip(row, "P档视频", true);
        return row;
    }

    private TextView addStatusChip(LinearLayout parent, String text, boolean last) {
        TextView tv = makeText("● " + text, 13, TEXT_PRI, true);
        tv.setPadding(dp(12), dp(5), dp(12), dp(5));
        tv.setBackground(roundRect(BG_SURFACE, BORDER_SURFACE, dp(1), dp(999)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (!last) lp.rightMargin = dp(8);
        parent.addView(tv, lp);
        return tv;
    }

    private View buildTelemetryTileRow() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);

        // Row 1: Powertrain & Driving
        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        tileSpeed = addTelemetryTile(row1, "车速", "--", 1f);
        tileGear = addTelemetryTile(row1, "档位", "--", 1f);
        tileRpm = addTelemetryTile(row1, "转速", "--", 1f);
        tilePower = addTelemetryTile(row1, "点火/动力", "--", 1.2f);
        tileDriveMode = addTelemetryTile(row1, "驾驶模式", "--", 1f);
        tileRange = addTelemetryTile(row1, "续航", "--", 1f);
        tileTires = addTelemetryTile(row1, "四轮胎压 kPa", "-/-/-/-", 1.3f);
        tileTsr = addTelemetryTile(row1, "限速指示", "--", 1f);
        wrap.addView(row1);

        // Row 2: Body & Lighting
        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams r2Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r2Lp.topMargin = dp(8);
        tileDoor = addTelemetryTile(row2, "车门", "--", 1f);
        tileLock = addTelemetryTile(row2, "门锁", "--", 1f);
        tileWindow = addTelemetryTile(row2, "车窗/天窗", "--", 1.2f);
        tileLights = addTelemetryTile(row2, "车灯指示", "--", 1.4f);
        tileChassis = addTelemetryTile(row2, "底盘功能", "--", 1.2f);
        tileComfort = addTelemetryTile(row2, "舒适系统", "--", 1.2f);
        tileHvac = addTelemetryTile(row2, "空调", "--", 1.1f);
        tileTemp = addTelemetryTile(row2, "环境温度", "--", 1f);
        wrap.addView(row2, r2Lp);

        // Row 3: Navigation, Network & Health
        LinearLayout row3 = new LinearLayout(this);
        row3.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams r3Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r3Lp.topMargin = dp(8);
        tileNaviNext = addTelemetryTile(row3, "下一路口", "--", 1.2f);
        tileNaviEta = addTelemetryTile(row3, "剩余 / ETA", "--", 1.1f);
        tileAqi = addTelemetryTile(row3, "车内/外 AQI", "--/--", 1f);
        tileNet = addTelemetryTile(row3, "蜂窝/手机", "--", 1.1f);
        tileWpc = addTelemetryTile(row3, "无线充", "--", 0.9f);
        tileBus = addTelemetryTile(row3, "总线 / 画像", "--", 1.5f);
        tileDigest = addTelemetryTile(row3, "最新诊断快照", "--", 1.4f);
        wrap.addView(row3, r3Lp);

        return wrap;
    }

    private TextView addTelemetryTile(LinearLayout parent, String label, String initial) {
        return addTelemetryTile(parent, label, initial, 1f);
    }

    private TextView addTelemetryTile(LinearLayout parent, String label, String initial, float weight) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setPadding(dp(10), dp(8), dp(10), dp(8));
        tile.setBackground(roundRect(BG_SURFACE, 0xFF1D2C42, dp(1), dp(10)));
        tile.addView(makeText(label, 11, TEXT_SEC, false));
        TextView val = makeText(initial, 15, TEXT_PRI, true);
        val.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        val.setPadding(0, dp(2), 0, 0);
        val.setSingleLine(true);
        tile.addView(val);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight);
        lp.rightMargin = dp(8);
        parent.addView(tile, lp);
        return val;
    }

    private static String withSourceBadge(String value, SignalKey key) {
        String badge = DimDataHub.get().getSignalBadge(key);
        return badge.isEmpty() ? value : (value + " [" + badge + "]");
    }

    private void setTileVisible(TextView valView, boolean visible) {
        if (valView == null) return;
        ViewGroup parent = (ViewGroup) valView.getParent();
        if (parent != null) {
            parent.setVisibility(visible ? View.VISIBLE : View.GONE);
        }
    }

    private void addModeCard(LinearLayout parent, DimMode mode, String title, String sub, String tag, boolean last) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        card.setClickable(true);
        card.setFocusable(true);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(makeText(title, 17, TEXT_PRI, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView badge = makeText(tag, 10, TEXT_SEC, true);
        badge.setPadding(dp(6), dp(2), dp(6), dp(2));
        badge.setBackground(roundRect(0xFF0F172A, BORDER_SURFACE, dp(1), dp(6)));
        top.addView(badge);
        card.addView(top);

        TextView desc = makeText(sub, 12, TEXT_SEC, false);
        desc.setPadding(0, dp(6), 0, 0);
        card.addView(desc);

        card.setOnClickListener(v -> {
            prefs.setUserMode(mode);
            DimCastService svc = DimCastService.getInstance();
            if (svc != null) {
                svc.setUserMode(mode);
            } else {
                startForegroundService(new Intent(this, DimCastService.class)
                        .setAction(DimCastService.ACTION_SET_MODE)
                        .putExtra("mode", mode.name()));
            }
            highlightSelectedMode();
            refreshStatusAndTelemetry();
        });

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (!last) lp.rightMargin = dp(10);
        parent.addView(card, lp);
        modeCards.put(mode, card);
        modeTags.put(mode, badge);
    }

    private void highlightSelectedMode() {
        DimMode selected = prefs.getUserMode();
        if (selected == lastHighlightedMode) return;
        lastHighlightedMode = selected;
        for (Map.Entry<DimMode, LinearLayout> e : modeCards.entrySet()) {
            boolean active = e.getKey() == selected;
            e.getValue().setBackground(roundRect(
                    active ? ACCENT_DARK : BG_SURFACE,
                    active ? ACCENT : BORDER_SURFACE,
                    active ? dp(2) : dp(1),
                    dp(14)));
            TextView tag = modeTags.get(e.getKey());
            if (tag != null) {
                tag.setTextColor(active ? ACCENT : TEXT_SEC);
                tag.setBackground(roundRect(active ? 0x2238BDF8 : 0xFF0F172A,
                        active ? ACCENT : BORDER_SURFACE, dp(1), dp(6)));
            }
        }
    }

    private void syncControlsFromPrefs() {
        suppressUiCallbacks = true;
        try {
            highlightSelectedMode();
            refreshPolicyLabels();
            if (swIdleFallbackTheme != null) swIdleFallbackTheme.setChecked(prefs.isIdleFallbackToTheme());
            if (swQuickBall != null) swQuickBall.setChecked(prefs.isShowQuickBall());
            if (swCalibrator != null) swCalibrator.setChecked(prefs.isShowCalibrator());
            if (swDebugHud != null) swDebugHud.setChecked(prefs.isShowDebugHud());
            if (slOffsetX != null) slOffsetX.setValueSilently(prefs.getOffsetX());
            if (slOffsetY != null) slOffsetY.setValueSilently(prefs.getOffsetY());
            if (slFontScale != null) slFontScale.setValueSilently(Math.round(prefs.getFontScale() * 100f));
            if (slPillAlpha != null) slPillAlpha.setValueSilently(Math.round(prefs.getPillAlpha() * 100f));
            if (slNightDim != null) slNightDim.setValueSilently(Math.round(prefs.getNightDimFactor() * 100f));
        } finally {
            suppressUiCallbacks = false;
        }
    }

    private void refreshStatusAndTelemetry() {
        boolean overlayOk = Settings.canDrawOverlays(this);
        boolean mediaOk = DimMediaListenerService.isEnabled(this);
        DimCastService svc = DimCastService.getInstance();
        boolean hasDim = svc != null && svc.hasDimDisplay();
        DimVisualState vs = svc != null ? svc.getVisualState() : DimVisualState.OFF;
        DimMode eff = vs.toLegacyEffectiveMode();
        DimDataSnapshot s = DimDataHub.get().snapshot();
        boolean amapCasting = DimDataHub.get().isAmapPresenting();
        boolean parkVid = DimSafetyGate.isParkVideoAllowed(
                vs, s,
                DimDataHub.get().getSignalTrust(SignalKey.SPEED_KMH),
                DimDataHub.get().getSignalTrust(SignalKey.GEAR));

        if (headerModeBadge != null) {
            headerModeBadge.setText("视觉态：" + vs.name());
        }
        // Keep mode cards synced after external broadcasts (e.g. Theme Store / autotask)
        highlightSelectedMode();
        refreshPolicyLabels();
        styleChip(chipDisplay, "副屏 Display 1: " + (hasDim ? "就绪" : "未探测"), hasDim ? OK_GREEN : WARN_AMBER);
        styleChip(chipOverlay, "悬浮窗: " + (overlayOk ? "已授权" : "未授权"), overlayOk ? OK_GREEN : DANGER_RED);
        styleChip(chipMedia, "媒体读取: " + (mediaOk ? "已开启" : "仅 lrc.*"), mediaOk ? OK_GREEN : WARN_AMBER);
        styleChip(chipNavi, "高德投屏: " + (amapCasting ? (s.navigating ? "导航中" : "投屏中") : "未投屏"),
                amapCasting ? ACCENT : TEXT_SEC);
        styleChip(chipParkVideo, "P档视频: " + (parkVid ? "允许" : "锁止"), parkVid ? OK_GREEN : TEXT_SEC);

        if (tileSpeed != null) {
            String sp = Float.isFinite(s.speedKmh) ? Math.round(s.speedKmh) + " km/h" : "--";
            tileSpeed.setText(withSourceBadge(sp, SignalKey.SPEED_KMH));
        }
        if (tileGear != null) {
            boolean hasGear = !s.gear.isEmpty();
            setTileVisible(tileGear, hasGear);
            if (hasGear) tileGear.setText(withSourceBadge(s.gear, SignalKey.GEAR));
        }
        if (tileDriveMode != null) tileDriveMode.setText(s.driveModeLabel.isEmpty() ? "--" : s.driveModeLabel);
        if (tileTemp != null) tileTemp.setText(Float.isFinite(s.tempAmbientC) ? Math.round(s.tempAmbientC) + " ℃" : "--");
        if (tileRange != null) {
            String rng = Float.isFinite(s.rangeKm) ? Math.round(s.rangeKm) + " km" : "--";
            tileRange.setText(withSourceBadge(rng, SignalKey.RANGE_KM));
        }
        if (tileRpm != null) {
            boolean hasRpm = Float.isFinite(s.rpm);
            setTileVisible(tileRpm, hasRpm);
            if (hasRpm) tileRpm.setText(withSourceBadge(String.valueOf(Math.round(s.rpm)), SignalKey.RPM));
        }
        if (tileTires != null) {
            String t = (Float.isFinite(s.tireFLKpa) ? Math.round(s.tireFLKpa) : "-") + "/"
                    + (Float.isFinite(s.tireFRKpa) ? Math.round(s.tireFRKpa) : "-") + "/"
                    + (Float.isFinite(s.tireRLKpa) ? Math.round(s.tireRLKpa) : "-") + "/"
                    + (Float.isFinite(s.tireRRKpa) ? Math.round(s.tireRRKpa) : "-");
            tileTires.setText(t);
        }
        if (tileDoor != null) {
            String dr = s.doorOpen ? s.doorLabel : "全关";
            tileDoor.setText(withSourceBadge(dr, SignalKey.DOOR_LABEL));
        }
        if (tileAqi != null) {
            String ind = Float.isFinite(s.aqiIndoor) ? String.valueOf(Math.round(s.aqiIndoor)) : "-";
            String amb = Float.isFinite(s.aqiAmbient) ? String.valueOf(Math.round(s.aqiAmbient)) : "-";
            String indB = DimDataHub.get().getSignalBadge(SignalKey.AQI_INDOOR);
            String ambB = DimDataHub.get().getSignalBadge(SignalKey.AQI_AMBIENT);
            String suffix = (indB.isEmpty() && ambB.isEmpty())
                    ? ""
                    : " [" + (indB.isEmpty() ? "-" : indB) + "/" + (ambB.isEmpty() ? "-" : ambB) + "]";
            tileAqi.setText(ind + " / " + amb + suffix);
        }
        if (tileHvac != null) {
            if (!s.hvacPower.isEmpty()) {
                String t = Float.isFinite(s.hvacTempDriver) ? (Math.round(s.hvacTempDriver * 10f) / 10f) + "℃" : "";
                String f = s.hvacFan == 10 ? " AUTO" : (s.hvacFan >= 0 ? " F" + s.hvacFan : "");
                tileHvac.setText(s.hvacPower + (t.isEmpty() ? "" : " " + t) + f);
            } else {
                tileHvac.setText("--");
            }
        }
        if (tileLock != null) {
            boolean hasLock = !s.lockLabel.isEmpty();
            setTileVisible(tileLock, hasLock);
            if (hasLock) tileLock.setText(s.lockLabel);
        }
        if (tileWindow != null) {
            String win = s.windowOpen ? s.windowLabel : "全关";
            String sun = s.sunroofOpen ? (" · 天窗" + (Float.isFinite(s.sunroofPos) ? Math.round(s.sunroofPos) + "%" : "开")) : "";
            tileWindow.setText(win + sun);
        }
        if (tilePower != null) {
            String ign = s.ignitionState.isEmpty() ? "--" : s.ignitionState;
            String eng = s.engineState.isEmpty() ? "" : ("/" + s.engineState);
            tilePower.setText(ign + eng);
        }
        if (tileTsr != null) {
            if (s.speedLimit > 0) {
                tileTsr.setText(s.speedLimit + " km/h" + (s.speeding ? " (超速!)" : ""));
                tileTsr.setTextColor(s.speeding ? DANGER_RED : TEXT_PRI);
            } else {
                tileTsr.setText("--");
                tileTsr.setTextColor(TEXT_PRI);
            }
        }
        if (tileLights != null) {
            StringBuilder sb = new StringBuilder();
            if (s.lightLeftTurn) sb.append("左转 ");
            if (s.lightRightTurn) sb.append("右转 ");
            if (s.hazard) sb.append("双闪 ");
            if (s.lightHighBeam) sb.append("远光 ");
            if (s.lightLowBeam) sb.append("近光 ");
            if (s.lightPosition) sb.append("示廓 ");
            if (s.lightFogFront) sb.append("前雾 ");
            if (s.lightFogRear) sb.append("后雾 ");
            String str = sb.toString().trim();
            boolean showLights = !str.isEmpty() || s.lightsAvailable;
            setTileVisible(tileLights, showLights);
            if (showLights) tileLights.setText(!str.isEmpty() ? str : "全部关闭");
        }
        if (tileChassis != null) {
            String hold = s.autoHold == 2 ? "HOLD保持" : (s.autoHold == 1 ? "待命" : (s.autoHold == 0 ? "关" : "--"));
            String esc = s.escMode.isEmpty() ? "" : (" · " + s.escMode);
            String hdc = s.hdc ? " · 缓降开" : "";
            tileChassis.setText(hold + esc + hdc);
        }
        if (tileComfort != null) {
            String shD = s.seatHeatDriver == 4 ? "A" : String.valueOf(s.seatHeatDriver);
            String shP = s.seatHeatPass == 4 ? "A" : String.valueOf(s.seatHeatPass);
            String svD = s.seatVentDriver == 4 ? "A" : String.valueOf(s.seatVentDriver);
            String svP = s.seatVentPass == 4 ? "A" : String.valueOf(s.seatVentPass);
            String h = (s.seatHeatDriver > 0 || s.seatHeatPass > 0) ? ("热" + shD + "/" + shP + " ") : "";
            String v = (s.seatVentDriver > 0 || s.seatVentPass > 0) ? ("风" + svD + "/" + svP + " ") : "";
            String st = s.steeringHeatLevel == 4 ? "盘热A " : (s.steeringHeat ? ("盘热" + s.steeringHeatLevel + " ") : "");
            String str = (h + v + st).trim();
            tileComfort.setText(str.isEmpty() ? "舒适关闭" : str);
        }
        if (tileNet != null) {
            String cell = s.cellularSignal >= 0 ? (s.cellularSignal + "格") : "--";
            String bt = s.phoneConnected ? (" · 蓝牙" + (s.phoneBatteryPct >= 0 ? (" " + s.phoneBatteryPct + "%") : "")) : " · 未连手机";
            tileNet.setText(cell + bt);
        }
        if (tileWpc != null) {
            String w = s.wpcState == 1 ? "充电中" : (s.wpcState == 2 ? "已充满" : (s.wpcState == 0 ? "待机" : (s.wpcState == 3 ? "异物报警" : "--")));
            tileWpc.setText(w);
        }
        if (tileBus != null) {
            boolean vhal = DimVehicleObserver.isVhalConnected();
            boolean adapt = DimVehicleObserver.isAdaptApiConnected();
            boolean ble = DimVehicleObserver.isBleConnected();
            String vp = DimDataHub.get().getVehicleProfile().shortLabel();
            ViewGroup busParent = (ViewGroup) tileBus.getParent();
            if (busParent != null && busParent.getChildCount() > 0 && busParent.getChildAt(0) instanceof TextView) {
                ((TextView) busParent.getChildAt(0)).setText("总线 · " + vp);
            }
            tileBus.setText("V:" + (vhal ? "通" : "-")
                    + "  A:" + (adapt ? "通" : "-")
                    + "  B:" + (ble ? "通" : "-"));
            tileBus.setTextColor((vhal || adapt || ble) ? OK_GREEN : DANGER_RED);
        }
        if (tileDigest != null) {
            String digest = DimVehicleObserver.getLastLoggedDigest();
            tileDigest.setText(digest.isEmpty() ? "监听中..." : digest);
        }
        if (tileNaviNext != null) {
            if (s.navigating && !s.naviRoadName.isEmpty()) {
                String dist = s.naviNextTurnDistM > 0 ? " " + s.naviNextTurnDistM + "m" : "";
                tileNaviNext.setText(s.naviRoadName + dist);
            } else {
                tileNaviNext.setText("--");
            }
        }
        if (tileNaviEta != null) {
            if (s.navigating && (s.naviRemainDistM > 0 || s.naviRemainTimeSec > 0)) {
                String km = s.naviRemainDistM >= 1000 ? String.format(java.util.Locale.CHINA, "%.1fkm", s.naviRemainDistM / 1000f) : s.naviRemainDistM + "m";
                int mins = s.naviRemainTimeSec > 0 ? Math.max(1, Math.round(s.naviRemainTimeSec / 60f)) : 0;
                tileNaviEta.setText(km + (mins > 0 ? " · " + mins + "分" : ""));
            } else {
                tileNaviEta.setText("--");
            }
        }

        if (diagFuelEv != null) {
            diagFuelEv.setText((Float.isFinite(s.fuelPct) ? Math.round(s.fuelPct) + "%" : "--")
                    + " / " + (Float.isFinite(s.evPct) ? Math.round(s.evPct) + "%" : "--"));
        }
        if (diagTemps != null) {
            diagTemps.setText((Float.isFinite(s.coolantTempC) ? Math.round(s.coolantTempC) + "℃" : "--")
                    + " / " + (Float.isFinite(s.oilTempC) ? Math.round(s.oilTempC) + "℃" : "--")
                    + " / " + (Float.isFinite(s.tempIndoorC) ? Math.round(s.tempIndoorC) + "℃" : "--"));
        }
        if (diagEnergyAvg != null) {
            diagEnergyAvg.setText((Float.isFinite(s.avgFuel) ? String.format(java.util.Locale.CHINA, "%.1f", s.avgFuel) : "-")
                    + "L / " + (Float.isFinite(s.avgEle) ? String.format(java.util.Locale.CHINA, "%.1f", s.avgEle) : "-")
                    + "kWh / " + (Float.isFinite(s.avgFeedback) ? String.format(java.util.Locale.CHINA, "%.1f", s.avgFeedback) : "-"));
        }
        if (diagTripBreakdown != null) {
            String distStr = Float.isFinite(s.tripDistKm) ? String.format(java.util.Locale.CHINA, "%.1f", s.tripDistKm) : "-";
            String durStr = s.tripDurationSec >= 60 ? (s.tripDurationSec / 60) + "分"
                    : (s.tripDurationSec > 0 ? "<1分" : "-");
            diagTripBreakdown.setText(distStr
                    + "/" + (Float.isFinite(s.tripDistEleKm) ? Math.round(s.tripDistEleKm) : "-")
                    + "/" + (Float.isFinite(s.tripDistFuelKm) ? Math.round(s.tripDistFuelKm) : "-") + "km · "
                    + durStr);
        }
        if (diagCharge != null) {
            diagCharge.setText((s.chargeConnected ? "已连接" : "未连")
                    + " · " + (Float.isFinite(s.chargeRate) ? String.format(java.util.Locale.CHINA, "%.1fkW", s.chargeRate) : "--"));
        }
        if (diagAirQuality != null) {
            diagAirQuality.setText((Float.isFinite(s.pm25Ambient) ? Math.round(s.pm25Ambient) : "-")
                    + "/" + (Float.isFinite(s.pm25Indoor) ? Math.round(s.pm25Indoor) : "-")
                    + " · " + (Float.isFinite(s.co2Indoor) ? Math.round(s.co2Indoor) + "ppm" : "-"));
        }
        if (diagRain != null) {
            diagRain.setText((Float.isFinite(s.rain) ? Math.round(s.rain) : "-")
                    + " / " + (s.oilLevel.isEmpty() ? "--" : s.oilLevel));
        }
        if (diagDynamics != null) {
            boolean hasDyn = Float.isFinite(s.acceleratorPct)
                    || Float.isFinite(s.brakePct)
                    || Float.isFinite(s.steeringAngle)
                    || Float.isFinite(s.accelMps2);
            setTileVisible(diagDynamics, hasDyn);
            if (hasDyn) {
                diagDynamics.setText((Float.isFinite(s.acceleratorPct) ? Math.round(s.acceleratorPct) + "%" : "-")
                        + "/" + (Float.isFinite(s.brakePct) ? Math.round(s.brakePct) + "%" : "-")
                        + "/" + (Float.isFinite(s.steeringAngle) ? Math.round(s.steeringAngle) + "°" : "-")
                        + "/" + (Float.isFinite(s.accelMps2) ? String.format(java.util.Locale.CHINA, "%.1f", s.accelMps2) : "-"));
            }
        }
        if (diagBelts != null) {
            boolean hasExtraBelt = s.passengerOccupied
                    || !s.beltRow2Left.isEmpty()
                    || !s.beltRow2Center.isEmpty()
                    || !s.beltRow2Right.isEmpty();
            boolean hasBelts = !s.beltDriver.isEmpty() || !s.beltPassenger.isEmpty() || hasExtraBelt;
            setTileVisible(diagBelts, hasBelts);
            if (hasBelts) {
                StringBuilder bb = new StringBuilder();
                bb.append(s.beltDriver.isEmpty() ? "-" : s.beltDriver)
                        .append("/").append(s.beltPassenger.isEmpty() ? "-" : s.beltPassenger);
                if (hasExtraBelt) {
                    bb.append("(占:").append(s.passengerOccupied ? "有" : "无").append(") ")
                            .append(s.beltRow2Left.isEmpty() ? "-" : s.beltRow2Left).append("/")
                            .append(s.beltRow2Center.isEmpty() ? "-" : s.beltRow2Center).append("/")
                            .append(s.beltRow2Right.isEmpty() ? "-" : s.beltRow2Right);
                }
                diagBelts.setText(bb.toString());
            }
        }
        if (diagWarnings != null) {
            StringBuilder wb = new StringBuilder();
            if (s.warnFuelLow) wb.append("低油 ");
            if (s.warnEvLow) wb.append("低电 ");
            if (s.warnOilPressure) wb.append("油压 ");
            if (s.warnCoolantHigh) wb.append("水温 ");
            if (s.warnTransTempHigh) wb.append("箱温 ");
            if (s.warnSteeringFault) wb.append("转向 ");
            if (s.warnTransmissionFault) wb.append("变速箱 ");
            String ws = wb.toString().trim();
            diagWarnings.setText(ws.isEmpty() ? "无告警" : ws);
            diagWarnings.setTextColor(ws.isEmpty() ? OK_GREEN : DANGER_RED);
        }
        if (diagHvacDetail != null) {
            diagHvacDetail.setText((Float.isFinite(s.hvacTempDriver) ? s.hvacTempDriver + "℃" : "-")
                    + "/" + (Float.isFinite(s.hvacTempPass) ? s.hvacTempPass + "℃" : "-")
                    + " " + (s.hvacCirc.isEmpty() ? "-" : s.hvacCirc)
                    + " " + (s.hvacAuto.isEmpty() ? "" : s.hvacAuto));
        }
        if (diagNaviDetail != null) {
            diagNaviDetail.setText((s.naviCameraDistM > 0 ? s.naviCameraDistM + "m/" + s.naviCameraSpeed : "-")
                    + " · 车道:" + (s.naviLaneEnabled ? s.naviLaneCount : 0)
                    + " · " + (s.naviSapaName.isEmpty() ? "-" : (s.naviSapaName + s.naviSapaDistM + "m")));
        }
        if (diagWeather != null) {
            diagWeather.setText((s.weatherPhenomena.isEmpty() ? "--" : s.weatherPhenomena)
                    + " " + (Float.isFinite(s.weatherHumidityPct) ? Math.round(s.weatherHumidityPct) + "%" : "")
                    + " " + s.weatherCity);
        }
        if (diagLyrics != null) {
            diagLyrics.setText((s.lyricPrev.isEmpty() ? "" : s.lyricPrev + " / ")
                    + (s.lyricCurr.isEmpty() ? "--" : s.lyricCurr)
                    + (s.lyricNext.isEmpty() ? "" : " / " + s.lyricNext));
        }

        Bitmap art = DimDataHub.get().getCoverArt();
        long covVer = DimDataHub.get().getCoverVersion();
        if (ivMediaCover != null && covVer != lastRenderedCoverVer) {
            lastRenderedCoverVer = covVer;
            if (art != null && !art.isRecycled()) {
                ivMediaCover.setImageBitmap(art);
            } else {
                ivMediaCover.setImageBitmap(null);
            }
        }
        if (tvMediaTitle != null) {
            String playPrefix = s.playing ? "▶ " : "⏸ ";
            tvMediaTitle.setText(s.title.isEmpty() ? "未播放音乐" : (playPrefix + s.title));
        }
        if (tvMediaArtist != null) {
            tvMediaArtist.setText(s.artist.isEmpty() ? "" : (" · " + s.artist));
        }
        if (tvMediaLyric != null) {
            String lrc = s.lyricCurr.isEmpty() ? "（暂无歌词）" : s.lyricCurr;
            tvMediaLyric.setText("歌词: " + lrc);
        }
        if (tvMediaStatus != null) {
            String pkg = s.sourcePkg.isEmpty() ? "--" : s.sourcePkg;
            String artInfo = (art != null && !art.isRecycled()) ? ("已获取 (" + art.getWidth() + "x" + art.getHeight() + ")") : "未获取";
            tvMediaStatus.setText("播放源: " + pkg + " | 专辑封面: " + artInfo);
        }
    }

    private View buildMediaPreviewRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        ivMediaCover = new ImageView(this);
        ivMediaCover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        ivMediaCover.setBackground(roundRect(BG_SURFACE, BORDER_SURFACE, dp(1), dp(8)));
        LinearLayout.LayoutParams ivLp = new LinearLayout.LayoutParams(dp(44), dp(44));
        ivLp.rightMargin = dp(12);
        row.addView(ivMediaCover, ivLp);

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        tvMediaTitle = makeText("未播放音乐", 14, TEXT_PRI, true);
        topRow.addView(tvMediaTitle);

        tvMediaArtist = makeText("", 13, TEXT_SEC, false);
        topRow.addView(tvMediaArtist);

        info.addView(topRow);

        LinearLayout botRow = new LinearLayout(this);
        botRow.setOrientation(LinearLayout.HORIZONTAL);
        botRow.setGravity(Gravity.CENTER_VERTICAL);
        botRow.setPadding(0, dp(2), 0, 0);

        tvMediaLyric = makeText("歌词: --", 12, ACCENT, false);
        tvMediaLyric.setSingleLine(true);
        LinearLayout.LayoutParams lrcLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        botRow.addView(tvMediaLyric, lrcLp);

        tvMediaStatus = makeText("播放源: -- | 封面: 未获取", 11, TEXT_SEC, false);
        botRow.addView(tvMediaStatus);

        info.addView(botRow);

        row.addView(info, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return row;
    }

    private void styleChip(TextView tv, String text, int dotColor) {
        if (tv == null) return;
        String sig = text + "|" + dotColor;
        if (sig.equals(chipStateCache.get(tv))) return;
        chipStateCache.put(tv, sig);
        SpannableString ss = new SpannableString("● " + text);
        ss.setSpan(new ForegroundColorSpan(dotColor), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        ss.setSpan(new ForegroundColorSpan(TEXT_PRI), 1, ss.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        tv.setText(ss);
        tv.setBackground(roundRect(BG_SURFACE, applyAlpha(dotColor, 0x66), dp(1), dp(999)));
    }

    private void confirmResetTuning() {
        if (activeDialog != null) {
            try { activeDialog.dismiss(); } catch (Throwable ignored) {}
        }
        activeDialog = new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("恢复默认参数？")
                .setMessage("将重置 X/Y 偏移为 0、字号缩放 100%、胶囊透明度 90%、夜间亮度 58%，并关闭校准线；保留当前模式与主题。")
                .setNegativeButton("取消", null)
                .setPositiveButton("恢复", (d, w) -> {
                    prefs.resetTuning();
                    syncControlsFromPrefs();
                    notifyServiceApply();
                    refreshStatusAndTelemetry();
                    toast("已恢复默认微调参数");
                })
                .setOnDismissListener(d -> {
                    if (activeDialog == d) activeDialog = null;
                })
                .show();
    }

    private void confirmResetAll() {
        if (activeDialog != null) {
            try { activeDialog.dismiss(); } catch (Throwable ignored) {}
        }
        activeDialog = new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("恢复全部初始设置？")
                .setMessage("将恢复显示模式为「地图+歌词」、主题为「极简歌词与时钟」、未投屏画面为「原车界面」，重置所有微调滑块；不会删除已导入的 .dimtheme/.xtz 文件。")
                .setNegativeButton("取消", null)
                .setPositiveButton("确认恢复", (d, w) -> {
                    prefs.resetAll();
                    syncControlsFromPrefs();
                    notifyServiceApply();
                    refreshStatusAndTelemetry();
                    toast("已恢复初始设置");
                })
                .setOnDismissListener(d -> {
                    if (activeDialog == d) activeDialog = null;
                })
                .show();
    }

    private void refreshPolicyLabels() {
        DimCastService svc = DimCastService.getInstance();
        if (swIdleFallbackTheme != null && !suppressUiCallbacks) {
            suppressUiCallbacks = true;
            try {
                swIdleFallbackTheme.setChecked(prefs.isIdleFallbackToTheme());
            } finally {
                suppressUiCallbacks = false;
            }
        }
        if (overlayLyricWarn != null) {
            boolean showWarn = svc != null && svc.isOverlayThemeMissingLyric();
            overlayLyricWarn.setVisibility(showWarn ? View.VISIBLE : View.GONE);
        }
    }

    private Switch addSwitchRow(LinearLayout parent, String title, String hint, BoolCallback cb) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(6), 0, dp(6));

        LinearLayout textBox = new LinearLayout(this);
        textBox.setOrientation(LinearLayout.VERTICAL);
        textBox.addView(makeText(title, 14, TEXT_PRI, false));
        textBox.addView(makeText(hint, 11, TEXT_SEC, false));
        row.addView(textBox, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Switch sw = new Switch(this);
        sw.setOnCheckedChangeListener((b, checked) -> {
            if (!suppressUiCallbacks) cb.onChanged(checked);
        });
        row.addView(sw);
        parent.addView(row);
        return sw;
    }

    private SliderHandle addSliderRow(
            LinearLayout parent, String label, int min, int max, int step, String unit, IntCallback cb) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(6), 0, dp(2));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(makeText(label, 13, TEXT_SEC, false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView valTv = makeText(min + unit, 13, ACCENT, true);
        valTv.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        header.addView(valTv);
        box.addView(header);

        LinearLayout ctrl = new LinearLayout(this);
        ctrl.setOrientation(LinearLayout.HORIZONTAL);
        ctrl.setGravity(Gravity.CENTER_VERTICAL);

        Button minusBtn = makeStepButton("−");
        SeekBar sb = new SeekBar(this);
        sb.setMax(max - min);
        Button plusBtn = makeStepButton("+");

        SliderHandle handle = new SliderHandle(sb, valTv, min, max, unit);

        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int v = min + progress;
                valTv.setText(v + unit);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                if (!suppressUiCallbacks) {
                    cb.onChanged(min + seekBar.getProgress());
                }
            }
        });

        minusBtn.setOnClickListener(v -> {
            int next = Math.max(min, (min + sb.getProgress()) - step);
            handle.setValueSilently(next);
            cb.onChanged(next);
        });
        plusBtn.setOnClickListener(v -> {
            int next = Math.min(max, (min + sb.getProgress()) + step);
            handle.setValueSilently(next);
            cb.onChanged(next);
        });

        ctrl.addView(minusBtn, new LinearLayout.LayoutParams(dp(34), dp(30)));
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        sbLp.leftMargin = dp(6);
        sbLp.rightMargin = dp(6);
        ctrl.addView(sb, sbLp);
        ctrl.addView(plusBtn, new LinearLayout.LayoutParams(dp(34), dp(30)));
        box.addView(ctrl);

        parent.addView(box);
        return handle;
    }

    private LinearLayout makeSectionHeader(String title, String sub) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(makeText(title, 17, TEXT_PRI, true));
        box.addView(makeText(sub, 12, TEXT_SEC, false));
        return box;
    }

    private LinearLayout makeCard(int padH, int padV) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(padH, padV, padH, padV);
        card.setBackground(roundRect(BG_CARD, BORDER_CARD, dp(1), dp(16)));
        return card;
    }

    private TextView makeText(String text, float sp, int color, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        tv.setTextColor(color);
        if (bold) tv.getPaint().setFakeBoldText(true);
        return tv;
    }

    private Button makeButton(String text, int bgColor, int fgColor, boolean bold) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(fgColor);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        if (bold) b.getPaint().setFakeBoldText(true);
        b.setPadding(dp(16), dp(8), dp(16), dp(8));
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setBackground(roundRect(bgColor, 0, 0, dp(10)));
        return b;
    }

    private Button makeOutlineButton(String text, int strokeAndText, int bgFill) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(strokeAndText);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        b.getPaint().setFakeBoldText(true);
        b.setPadding(dp(12), dp(6), dp(12), dp(6));
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setBackground(roundRect(bgFill, applyAlpha(strokeAndText, 0x88), dp(1), dp(999)));
        return b;
    }

    private Button makeStepButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(TEXT_PRI);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        b.setPadding(0, 0, 0, 0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setBackground(roundRect(BG_SURFACE, BORDER_SURFACE, dp(1), dp(8)));
        return b;
    }

    private GradientDrawable roundRect(int fill, int stroke, int strokeW, int radiusPx) {
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(radiusPx);
        gd.setColor(fill);
        if (strokeW > 0 && stroke != 0) {
            gd.setStroke(strokeW, stroke);
        }
        return gd;
    }

    private int applyAlpha(int rgbColor, int alpha) {
        return Color.argb(alpha, Color.red(rgbColor), Color.green(rgbColor), Color.blue(rgbColor));
    }

    private void addTopMargin(View v, int topPx) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = topPx;
        v.setLayoutParams(lp);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void notifyServiceApply() {
        try {
            Intent intent = new Intent(this, DimCastService.class).setAction(DimCastService.ACTION_APPLY_PREFS);
            if (DimCastService.getInstance() != null) {
                startService(intent);
            } else {
                startForegroundService(intent);
            }
        } catch (Throwable ignored) {
        }
    }

    private void openSettings(Intent i) {
        try {
            startActivity(i);
        } catch (Throwable t) {
            toast("系统未提供该设置页");
        }
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}
