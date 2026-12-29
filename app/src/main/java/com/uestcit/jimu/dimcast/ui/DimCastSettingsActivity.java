package com.uestcit.jimu.dimcast.ui;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import com.uestcit.jimu.dimcast.R;
import com.uestcit.jimu.dimcast.bridge.DimDataHub;
import com.uestcit.jimu.dimcast.bridge.DimMediaListenerService;
import com.uestcit.jimu.dimcast.bridge.DimVehicleObserver;
import com.uestcit.jimu.dimcast.data.DimDataSnapshot;
import com.uestcit.jimu.dimcast.data.DimPreferences;
import com.uestcit.jimu.dimcast.mode.DimMode;
import com.uestcit.jimu.dimcast.mode.DimModeController;
import com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator;
import com.uestcit.jimu.dimcast.mode.DimSafetyGate;
import com.uestcit.jimu.dimcast.mode.DimVisualState;
import com.uestcit.jimu.dimcast.service.DimCastService;
import com.uestcit.jimu.dimcast.signal.SignalKey;
import com.uestcit.jimu.oemui.OemDialog;
import com.uestcit.jimu.oemui.OemPalette;
import com.uestcit.jimu.oemui.OemToast;
import com.uestcit.jimu.oemui.OemUiFactory;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;

/**
 * 领克 820A（753）原厂风格参数与车况诊断控制台（{@code com.uestcit.jimu.dimcast}）。
 *
 * <p>严格遵循 {@code docs/LYNKCO_OEM_UI_DESIGN_SPEC.md}：
 * <ul>
 *     <li>左侧 192dp 原车垂直主导航栏 + 右侧 96dp 页头与滚动工作区；</li>
 *     <li>极简黑白灰（夜 #000/#161616/#272727、日 #F2F2F2/#FFF）+ 领克青绿 #00BB9E；</li>
 *     <li>全站 6dp 锐利微圆角、22–44sp 车规大字号与 ≥56–72dp 车规触控热区；</li>
 *     <li>全部弹窗统一走 {@link OemDialog}，轻提示走 {@link OemToast}，支持日/夜热切换不中断 BLE。</li>
 * </ul>
 */
public class DimCastSettingsActivity extends Activity implements DimDataHub.Listener {
    private static final String THEME_MANAGER_PKG = "com.ecarx.thememanager";
    private static final String THEME_MANAGER_MAIN = "com.ecarx.thememanager.main.MainActivity";

    private static final String[] TAB_TITLES = {
            "积木仪表投屏 · 概览与控制",
            "全量车况与传感器诊断",
            "显示策略、画面微调与超速告警",
            "JimuOBD 开源蓝牙硬件控制台"
    };
    private static final String[] TAB_SUBTITLES = {
            "领克 820A 仪表投屏与核心实时状态（主题库统一在「主题商店 → 仪表」管理）",
            "覆盖油电、能耗、行程、空气、警示灯、空调、导航、天气与多行歌词（无源项自动隐藏）",
            "导航避让、系统授权、画面偏移缩放与领克 12.3 寸弧形边缘超速爆红告警",
            "纯本地 BLE 5.0 硬件控制、抓包打标、遥测汇入与纯蓝牙 OTA 维护（零联网权限）"
    };

    private interface BoolCallback { void onChanged(boolean value); }
    private interface IntCallback { void onChanged(int value); }
    private interface IntFormatter { String format(int value); }

    private static final int[] OVERSPEED_PULSE_SPEED_STEPS = {
            0, 50, 60, 70, 80, 90, 100, 110, 120, 130, 140, 150, 160, 170, 180
    };

    private static final class SliderHandle {
        final SeekBar seekBar;
        final TextView valueView;
        final int min;
        final int max;
        final int[] discreteValues;
        final IntFormatter formatter;

        SliderHandle(SeekBar seekBar, TextView valueView, int min, int max,
                     int[] discreteValues, IntFormatter formatter) {
            this.seekBar = seekBar;
            this.valueView = valueView;
            this.min = min;
            this.max = max;
            this.discreteValues = discreteValues;
            this.formatter = formatter != null ? formatter : String::valueOf;
        }

        int valueForProgress(int progress) {
            if (discreteValues != null && discreteValues.length > 0) {
                int idx = Math.max(0, Math.min(discreteValues.length - 1, progress));
                return discreteValues[idx];
            }
            return Math.max(min, Math.min(max, min + progress));
        }

        int currentValue() {
            return valueForProgress(seekBar.getProgress());
        }

        void setValueSilently(int value) {
            if (discreteValues != null && discreteValues.length > 0) {
                int bestIdx = 0;
                int bestDist = Integer.MAX_VALUE;
                for (int i = 0; i < discreteValues.length; i++) {
                    int d = Math.abs(discreteValues[i] - value);
                    if (d < bestDist) {
                        bestDist = d;
                        bestIdx = i;
                    }
                }
                seekBar.setProgress(bestIdx);
                valueView.setText(formatter.format(discreteValues[bestIdx]));
            } else {
                int clamped = Math.max(min, Math.min(max, value));
                seekBar.setProgress(clamped - min);
                valueView.setText(formatter.format(clamped));
            }
        }
    }

    private DimPreferences prefs;
    private OemPalette palette;
    private int lastNightMask;
    private int currentTabIndex = 0;

    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private int statusRetryCount;
    private boolean suppressUiCallbacks;
    private final java.util.concurrent.atomic.AtomicBoolean refreshScheduled =
            new java.util.concurrent.atomic.AtomicBoolean(false);
    private volatile boolean activityActive;
    private OemDialog activeDialog;
    private DimMode lastHighlightedMode;
    private long lastRenderedCoverVer = -1L;
    private final Map<TextView, String> chipStateCache = new HashMap<>();

    private ScrollView contentScroll;
    private View tabOverviewPane;
    private View tabDiagPane;
    private View tabTunePane;
    private View tabObdPane;
    private ObdControlPane obdControlPane;
    private final LinearLayout[] navItems = new LinearLayout[4];
    private TextView pageTitleView;
    private TextView pageSubtitleView;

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
    private TextView oemModeHintOverview;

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
    private TextView tilePower;
    private TextView tileTsr;
    private TextView tileLights;
    private TextView tileChassis;
    private TextView tileComfort;
    private TextView tileNet;
    private TextView tileWpc;
    private TextView tileBus;
    private TextView tileDigest;

    // Extended diagnostics tab tiles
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
    private TextView oemModeHintPolicy;
    private Switch swQuickBall;
    private Switch swCalibrator;
    private Switch swDebugHud;
    private Switch swOverspeedAllowInTheme;
    private final Map<DimOverspeedEvaluator.AlertPolicy, TextView> overspeedPolicyBtns =
            new EnumMap<>(DimOverspeedEvaluator.AlertPolicy.class);
    private final Map<DimOverspeedEvaluator.ColorStyle, TextView> overspeedColorBtns =
            new EnumMap<>(DimOverspeedEvaluator.ColorStyle.class);
    private final Map<DimOverspeedEvaluator.EdgeScope, TextView> overspeedScopeBtns =
            new EnumMap<>(DimOverspeedEvaluator.EdgeScope.class);
    private TextView tvOverspeedBadge;
    private TextView tvOverspeedStatus;
    private TextView btnOsPreviewMild;
    private TextView btnOsPreviewSevere;
    private TextView btnOsPreviewNight;
    private Button btnOsContinuous;
    private int osPreviewLevel = DimOverspeedEvaluator.LEVEL_SEVERE;
    private boolean osPreviewNightSim;
    private boolean osContinuousRequestedByUi;
    private SliderHandle slOsIntensity;
    private SliderHandle slOsWidth;
    private SliderHandle slOsPulseSpeed;
    private SliderHandle slOsNightIntensity;
    private SliderHandle slOsCanOffset;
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
        lastNightMask = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        obdControlPane = new ObdControlPane(this, prefs);
        rebuildFullUi();
        DimMediaListenerService.ensureEnabled(this);
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        int nightMask = newConfig.uiMode & Configuration.UI_MODE_NIGHT_MASK;
        if (nightMask != lastNightMask) {
            lastNightMask = nightMask;
            dismissActiveDialog();
            if (obdControlPane != null) {
                obdControlPane.dismissDialog();
            }
            rebuildFullUi();
            if (activityActive) {
                refreshStatusAndTelemetry();
            }
        }
    }

    private void rebuildFullUi() {
        palette = OemPalette.of(this);
        applySystemBarAppearance();
        chipStateCache.clear();
        modeCards.clear();
        modeTags.clear();
        overspeedPolicyBtns.clear();
        overspeedColorBtns.clear();
        overspeedScopeBtns.clear();
        lastHighlightedMode = null;
        lastRenderedCoverVer = -1L;

        if (obdControlPane != null) {
            obdControlPane.rebuildView();
        }
        setContentView(buildRootView());
        switchTab(currentTabIndex);
        syncControlsFromPrefs();
    }

    private void applySystemBarAppearance() {
        if (getWindow() == null) return;
        getWindow().setStatusBarColor(palette.canvas);
        getWindow().setNavigationBarColor(palette.canvas);
        View decor = getWindow().getDecorView();
        if (decor != null) {
            int flags = decor.getSystemUiVisibility();
            if (palette.night) {
                flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            } else {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            }
            decor.setSystemUiVisibility(flags);
        }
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
        if (obdControlPane != null) {
            obdControlPane.onResume();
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
        if (osContinuousRequestedByUi || DimDataHub.get().isOverspeedContinuousPreviewActive()) {
            osContinuousRequestedByUi = false;
            stopOverspeedPreviewFromUi(false);
        }
        DimCastService svc = DimCastService.getInstance();
        if (svc != null) {
            svc.setSettingsActive(false);
        }
        if (obdControlPane != null) {
            obdControlPane.onPause();
        }
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        activityActive = false;
        uiHandler.removeCallbacksAndMessages(null);
        refreshScheduled.set(false);
        DimDataHub.get().removeListener(this);
        dismissActiveDialog();
        if (obdControlPane != null) {
            obdControlPane.onDestroy();
            obdControlPane = null;
        }
        super.onDestroy();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (obdControlPane != null && obdControlPane.handleActivityResult(requestCode, resultCode, data)) {
            return;
        }
        super.onActivityResult(requestCode, resultCode, data);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        if (obdControlPane != null && obdControlPane.handlePermissionsResult(requestCode, grantResults)) {
            return;
        }
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
    }

    @Override
    public void onDataChanged(boolean naviChanged) {
        if (!activityActive) return;
        if (refreshScheduled.compareAndSet(false, true)) {
            uiHandler.postDelayed(throttledRefresh, 200L);
        }
    }

    // -------------------------------------------------------------------------
    // Root OEM Shell: Left 192dp Vertical Navigation Rail + Right Workspace
    // -------------------------------------------------------------------------

    private View buildRootView() {
        LinearLayout shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.HORIZONTAL);
        shell.setFitsSystemWindows(true);
        shell.setBackgroundColor(palette.canvas);

        // 1. Left 192dp OEM vertical navigation rail
        LinearLayout navRail = buildLeftNavRail();
        int navW = getResources().getDimensionPixelSize(com.uestcit.jimu.oemui.R.dimen.oem_nav_rail_width);
        shell.addView(navRail, new LinearLayout.LayoutParams(navW, ViewGroup.LayoutParams.MATCH_PARENT));

        // Vertical hairline divider
        View navDiv = OemUiFactory.createDivider(this, palette);
        shell.addView(navDiv, new LinearLayout.LayoutParams(dp(1), ViewGroup.LayoutParams.MATCH_PARENT));

        // 2. Right workspace: unified 96dp header + scrolling pane stack
        LinearLayout rightWorkspace = new LinearLayout(this);
        rightWorkspace.setOrientation(LinearLayout.VERTICAL);
        rightWorkspace.setBackgroundColor(palette.canvas);

        rightWorkspace.addView(buildPageHeaderBar(), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                getResources().getDimensionPixelSize(com.uestcit.jimu.oemui.R.dimen.oem_page_header_height)));

        View headDiv = OemUiFactory.createDivider(this, palette);
        rightWorkspace.addView(headDiv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));

        contentScroll = new ScrollView(this);
        contentScroll.setFillViewport(true);
        contentScroll.setScrollbarFadingEnabled(false);

        LinearLayout paneHost = new LinearLayout(this);
        paneHost.setOrientation(LinearLayout.VERTICAL);
        paneHost.setPadding(dp(40), dp(24), dp(40), dp(36));

        tabOverviewPane = buildOverviewPane();
        paneHost.addView(tabOverviewPane, matchWrap());

        tabDiagPane = buildFullDiagnosticsPane();
        paneHost.addView(tabDiagPane, matchWrap());

        tabTunePane = buildTunePane();
        paneHost.addView(tabTunePane, matchWrap());

        tabObdPane = obdControlPane.getView();
        if (tabObdPane.getParent() instanceof ViewGroup) {
            ((ViewGroup) tabObdPane.getParent()).removeView(tabObdPane);
        }
        paneHost.addView(tabObdPane, matchWrap());

        contentScroll.addView(paneHost, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        rightWorkspace.addView(contentScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        shell.addView(rightWorkspace, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        return shell;
    }

    private LinearLayout buildLeftNavRail() {
        LinearLayout rail = new LinearLayout(this);
        rail.setOrientation(LinearLayout.VERTICAL);
        rail.setBackgroundColor(palette.navBg);
        rail.setGravity(Gravity.CENTER_HORIZONTAL);
        rail.setPadding(0, dp(16), 0, dp(20));

        int[] icons = {
                R.drawable.ic_nav_overview,
                R.drawable.ic_nav_diag,
                R.drawable.ic_nav_tune,
                R.drawable.ic_nav_obd
        };
        String[] labels = {"概览控制", "信号诊断", "微调权限", "OBD 硬件"};

        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            LinearLayout item = OemUiFactory.createNavRailItem(this, icons[i], labels[i], palette);
            item.setOnClickListener(v -> switchTab(idx));
            rail.addView(item, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(156)));
            navItems[i] = item;
        }

        // Bottom app version footer
        View spacer = new View(this);
        rail.addView(spacer, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.VERTICAL);
        footer.setGravity(Gravity.CENTER_HORIZONTAL);
        footer.setPadding(dp(12), dp(12), dp(12), dp(4));

        ImageView appIcon = new ImageView(this);
        appIcon.setImageResource(R.drawable.ic_dimcast);
        appIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        footer.addView(appIcon, new LinearLayout.LayoutParams(dp(44), dp(44)));

        String verName = "1.7.1";
        try {
            String vn = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            if (!TextUtils.isEmpty(vn)) verName = vn;
        } catch (Throwable ignored) {
        }
        TextView verTv = OemUiFactory.createText(this, "v" + verName, 22, palette.textMuted, false);
        verTv.setGravity(Gravity.CENTER);
        verTv.setPadding(0, dp(8), 0, 0);
        footer.addView(verTv);
        rail.addView(footer, matchWrap());
        return rail;
    }

    private View buildPageHeaderBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(palette.surface);
        bar.setPadding(dp(40), 0, dp(40), 0);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        pageTitleView = OemUiFactory.createText(this, TAB_TITLES[0], 34, palette.textPrimary, true);
        pageTitleView.setSingleLine(true);
        pageTitleView.setEllipsize(TextUtils.TruncateAt.END);
        titleCol.addView(pageTitleView);

        pageSubtitleView = OemUiFactory.createText(this, TAB_SUBTITLES[0], 22, palette.textSecondary, false);
        pageSubtitleView.setSingleLine(true);
        pageSubtitleView.setEllipsize(TextUtils.TruncateAt.END);
        pageSubtitleView.setPadding(0, dp(4), 0, 0);
        titleCol.addView(pageSubtitleView);

        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tLp.rightMargin = dp(20);
        bar.addView(titleCol, tLp);

        headerModeBadge = OemUiFactory.createStatusChip(this, "视觉态：--", palette);
        bar.addView(headerModeBadge);

        Button resetAllBtn = OemUiFactory.createOutlineButton(
                this, "恢复初始设置", palette.dangerText, palette.dangerSoft, palette);
        LinearLayout.LayoutParams raLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(64));
        raLp.leftMargin = dp(16);
        resetAllBtn.setOnClickListener(v -> confirmResetAll());
        bar.addView(resetAllBtn, raLp);

        return bar;
    }

    private void switchTab(int idx) {
        currentTabIndex = Math.max(0, Math.min(3, idx));
        if (tabOverviewPane != null) tabOverviewPane.setVisibility(currentTabIndex == 0 ? View.VISIBLE : View.GONE);
        if (tabDiagPane != null) tabDiagPane.setVisibility(currentTabIndex == 1 ? View.VISIBLE : View.GONE);
        if (tabTunePane != null) tabTunePane.setVisibility(currentTabIndex == 2 ? View.VISIBLE : View.GONE);
        if (tabObdPane != null) tabObdPane.setVisibility(currentTabIndex == 3 ? View.VISIBLE : View.GONE);
        if (pageTitleView != null) pageTitleView.setText(TAB_TITLES[currentTabIndex]);
        if (pageSubtitleView != null) pageSubtitleView.setText(TAB_SUBTITLES[currentTabIndex]);
        for (int i = 0; i < navItems.length; i++) {
            OemUiFactory.styleNavRailItem(navItems[i], i == currentTabIndex, palette);
        }
        if (contentScroll != null) {
            contentScroll.scrollTo(0, 0);
        }
    }

    // -------------------------------------------------------------------------
    // Tab 0: Overview & Mode Switch
    // -------------------------------------------------------------------------

    private View buildOverviewPane() {
        LinearLayout pane = new LinearLayout(this);
        pane.setOrientation(LinearLayout.VERTICAL);

        // 1. Mode Switch Card (primary cockpit action at top)
        LinearLayout modeCard = OemUiFactory.createCard(this, palette, dp(28), dp(24));
        modeCard.addView(OemUiFactory.createSectionHeader(
                this, "显示模式切换",
                "高德地图遵循原车「始终显示 / 引导+地图 / 仅引导」；选择「我的主题 / 回我的主题」始终开启", palette));

        LinearLayout modeRow = new LinearLayout(this);
        modeRow.setOrientation(LinearLayout.HORIZONTAL);
        addTopMargin(modeRow, dp(20));
        addModeCard(modeRow, DimMode.OFF, "原车仪表", "关闭主题与叠层，保留高德飞屏", "OFF", false);
        addModeCard(modeRow, DimMode.MAP_ONLY, "纯净高德", "仅投屏时显示纯高德", "MAP", false);
        addModeCard(modeRow, DimMode.MAP_OVERLAY, "地图+歌词", "仅投屏时叠加实时歌词", "LYRIC", false);
        addModeCard(modeRow, DimMode.THEME, "我的主题", "投射 1920×720 仪表主题", "THEME", true);
        modeCard.addView(modeRow);

        oemModeHintOverview = buildOemModeHintBanner(dp(16), 0);
        modeCard.addView(oemModeHintOverview);
        pane.addView(modeCard, matchWrap());

        // 2. Readiness & Media Preview Card
        LinearLayout statusCard = OemUiFactory.createCard(this, palette, dp(28), dp(24));
        addTopMargin(statusCard, dp(22));
        statusCard.addView(buildReadinessChipRow());
        addCardDivider(statusCard, dp(18), dp(18));
        statusCard.addView(buildMediaPreviewRow());
        pane.addView(statusCard);

        // 3. Core Live Telemetry Card (4-column automotive grid)
        LinearLayout teleCard = OemUiFactory.createCard(this, palette, dp(28), dp(24));
        addTopMargin(teleCard, dp(22));
        teleCard.addView(OemUiFactory.createSectionHeader(
                this, "核心车况实时遥测", "820A 实车信号仲裁读数（无源项自动隐藏）", palette));
        View teleGrid = buildTelemetryTileGrid();
        addTopMargin(teleGrid, dp(18));
        teleCard.addView(teleGrid);
        pane.addView(teleCard);

        return pane;
    }

    private View buildReadinessChipRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        chipDisplay = addStatusChip(row, "副屏 Display 1", false);
        chipOverlay = addStatusChip(row, "悬浮窗", false);
        chipMedia = addStatusChip(row, "媒体读取", false);
        chipNavi = addStatusChip(row, "高德投屏", false);
        chipParkVideo = addStatusChip(row, "P档视频", true);
        return row;
    }

    private TextView addStatusChip(LinearLayout parent, String text, boolean last) {
        TextView tv = OemUiFactory.createStatusChip(this, text, palette);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (!last) lp.rightMargin = dp(14);
        parent.addView(tv, lp);
        return tv;
    }

    private View buildMediaPreviewRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        ivMediaCover = new ImageView(this);
        ivMediaCover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        ivMediaCover.setBackground(palette.roundRect(palette.surfaceSub, palette.border, dp(1), palette.radiusCommon));
        LinearLayout.LayoutParams ivLp = new LinearLayout.LayoutParams(dp(72), dp(72));
        ivLp.rightMargin = dp(20);
        row.addView(ivMediaCover, ivLp);

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        tvMediaTitle = OemUiFactory.createText(this, "未播放音乐", 28, palette.textPrimary, true);
        tvMediaTitle.setSingleLine(true);
        tvMediaTitle.setEllipsize(TextUtils.TruncateAt.END);
        topRow.addView(tvMediaTitle);

        tvMediaArtist = OemUiFactory.createText(this, "", 24, palette.textSecondary, false);
        tvMediaArtist.setSingleLine(true);
        tvMediaArtist.setEllipsize(TextUtils.TruncateAt.END);
        topRow.addView(tvMediaArtist);
        info.addView(topRow);

        LinearLayout botRow = new LinearLayout(this);
        botRow.setOrientation(LinearLayout.HORIZONTAL);
        botRow.setGravity(Gravity.CENTER_VERTICAL);
        botRow.setPadding(0, dp(6), 0, 0);

        tvMediaLyric = OemUiFactory.createText(this, "歌词: --", 22, palette.accent, false);
        tvMediaLyric.setSingleLine(true);
        tvMediaLyric.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams lrcLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lrcLp.rightMargin = dp(16);
        botRow.addView(tvMediaLyric, lrcLp);

        tvMediaStatus = OemUiFactory.createText(this, "播放源: -- | 封面: 未获取", 22, palette.textSecondary, false);
        tvMediaStatus.setSingleLine(true);
        botRow.addView(tvMediaStatus);
        info.addView(botRow);

        row.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return row;
    }

    private View buildTelemetryTileGrid() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);

        LinearLayout r1 = makeGridRow(0);
        tileSpeed = addTile(r1, "车速", "--", 1f, false);
        tileGear = addTile(r1, "档位", "--", 1f, false);
        tileRpm = addTile(r1, "转速", "--", 1f, false);
        tilePower = addTile(r1, "点火 / 动力", "--", 1f, true);
        wrap.addView(r1);

        LinearLayout r2 = makeGridRow(dp(14));
        tileDriveMode = addTile(r2, "驾驶模式", "--", 1f, false);
        tileRange = addTile(r2, "续航", "--", 1f, false);
        tileTires = addTile(r2, "四轮胎压 kPa", "-/-/-/-", 1f, false);
        tileTsr = addTile(r2, "限速指示", "--", 1f, true);
        wrap.addView(r2);

        LinearLayout r3 = makeGridRow(dp(14));
        tileDoor = addTile(r3, "车门", "--", 1f, false);
        tileLock = addTile(r3, "门锁", "--", 1f, false);
        tileWindow = addTile(r3, "车窗 / 天窗", "--", 1f, false);
        tileLights = addTile(r3, "车灯指示", "--", 1f, true);
        wrap.addView(r3);

        LinearLayout r4 = makeGridRow(dp(14));
        tileChassis = addTile(r4, "底盘功能", "--", 1f, false);
        tileComfort = addTile(r4, "舒适系统", "--", 1f, false);
        tileHvac = addTile(r4, "空调", "--", 1f, false);
        tileTemp = addTile(r4, "环境温度", "--", 1f, true);
        wrap.addView(r4);

        LinearLayout r5 = makeGridRow(dp(14));
        tileNaviNext = addTile(r5, "下一路口", "--", 1f, false);
        tileNaviEta = addTile(r5, "剩余 / ETA", "--", 1f, false);
        tileAqi = addTile(r5, "车内 / 外 AQI", "--/--", 1f, false);
        tileNet = addTile(r5, "蜂窝 / 手机", "--", 1f, true);
        wrap.addView(r5);

        LinearLayout r6 = makeGridRow(dp(14));
        tileWpc = addTile(r6, "无线充", "--", 1f, false);
        tileBus = addTile(r6, "总线 / 画像", "--", 1f, false);
        tileDigest = addTile(r6, "最新诊断快照", "--", 2f, true);
        wrap.addView(r6);

        return wrap;
    }

    private void addModeCard(LinearLayout parent, DimMode mode, String title, String sub, String tag, boolean last) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setMinimumHeight(dp(152));
        card.setPadding(dp(22), dp(20), dp(22), dp(20));
        card.setClickable(true);
        card.setFocusable(true);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(OemUiFactory.createText(this, title, 30, palette.textPrimary, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView badge = OemUiFactory.createText(this, tag, 22, palette.textSecondary, true);
        badge.setPadding(dp(12), dp(4), dp(12), dp(4));
        top.addView(badge);
        card.addView(top);

        TextView desc = OemUiFactory.createText(this, sub, 22, palette.textSecondary, false);
        desc.setPadding(0, dp(14), 0, 0);
        desc.setLineSpacing(0f, 1.15f);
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
        if (!last) lp.rightMargin = dp(16);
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
            e.getValue().setBackground(palette.stateRect(
                    active ? palette.accentSoft : palette.surfaceSub,
                    palette.surfacePressed,
                    active ? palette.accent : palette.border,
                    active ? dp(2) : dp(1),
                    palette.radiusCommon));
            TextView tag = modeTags.get(e.getKey());
            if (tag != null) {
                tag.setTextColor(active ? palette.accent : palette.textSecondary);
                tag.setBackground(palette.roundRect(
                        active ? palette.accentSoft : palette.surface,
                        active ? palette.accentStroke : palette.border,
                        dp(1), palette.radiusCommon));
            }
        }
    }

    // -------------------------------------------------------------------------
    // Tab 1: Full Diagnostics (3-Column Grid)
    // -------------------------------------------------------------------------

    private View buildFullDiagnosticsPane() {
        LinearLayout card = OemUiFactory.createCard(this, palette, dp(28), dp(24));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(OemUiFactory.createSectionHeader(
                this, "全量车况与传感器诊断", "实时读取 VHAL / AdaptAPI / BLE 仲裁快照，支持一键导出 JSON", palette),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button copyBtn = OemUiFactory.createSecondaryButton(this, "复制诊断 JSON");
        copyBtn.setOnClickListener(v -> {
            android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(android.content.ClipData.newPlainText(
                        "dimcast-diag", DimDataHub.get().dumpDiagnosticsJson()));
                toast("已复制完整诊断 JSON");
            }
        });
        head.addView(copyBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(64)));
        card.addView(head);

        LinearLayout r1 = makeGridRow(dp(20));
        diagFuelEv = addTile(r1, "油量% / 电量%", "--", 1f, false);
        diagTemps = addTile(r1, "水温 / 机油温 / 车内温", "--", 1f, false);
        diagEnergyAvg = addTile(r1, "平均油耗 / 电耗 / 回收", "--", 1f, true);
        card.addView(r1);

        LinearLayout r2 = makeGridRow(dp(14));
        diagTripBreakdown = addTile(r2, "行程总 / 纯电 / 燃油 / 时长", "--", 1f, false);
        diagCharge = addTile(r2, "充电枪 / 功率", "--", 1f, false);
        diagAirQuality = addTile(r2, "PM2.5 外/内 · CO2", "--", 1f, true);
        card.addView(r2);

        LinearLayout r3 = makeGridRow(dp(14));
        diagRain = addTile(r3, "雨量 / 机油液位", "--", 1f, false);
        diagDynamics = addTile(r3, "油门 / 刹车 / 转角 / 加速度", "--", 1f, false);
        diagBelts = addTile(r3, "安全带（主 / 副）", "--", 1f, true);
        card.addView(r3);

        LinearLayout r4 = makeGridRow(dp(14));
        diagWarnings = addTile(r4, "主动告警灯", "--", 1f, false);
        diagHvacDetail = addTile(r4, "空调 主/副/循环/AUTO", "--", 1f, false);
        diagWeather = addTile(r4, "天气服务（现象/湿度/城市）", "--", 1f, true);
        card.addView(r4);

        LinearLayout r5 = makeGridRow(dp(14));
        diagNaviDetail = addTile(r5, "导航电子眼 / 车道 / 服务区", "--", 1f, false);
        diagLyrics = addTile(r5, "多行歌词（上 / 中 / 下）", "--", 1f, true);
        card.addView(r5);

        return card;
    }

    // -------------------------------------------------------------------------
    // Tab 2: Tuning, Policies, Permissions & Overspeed Workbench
    // -------------------------------------------------------------------------

    private View buildTunePane() {
        LinearLayout tuneRoot = new LinearLayout(this);
        tuneRoot.setOrientation(LinearLayout.VERTICAL);

        LinearLayout cols = new LinearLayout(this);
        cols.setOrientation(LinearLayout.HORIZONTAL);
        tuneRoot.addView(cols, matchWrap());

        // Left column: Display policy & permissions
        LinearLayout policyCard = OemUiFactory.createCard(this, palette, dp(28), dp(24));
        LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        leftLp.rightMargin = dp(22);
        cols.addView(policyCard, leftLp);

        policyCard.addView(OemUiFactory.createSectionHeader(
                this, "显示策略与权限", "导航避让、安全校准与系统授权", palette));

        LinearLayout switchBox = OemUiFactory.createSubPanel(this, palette, dp(20), dp(8));
        addTopMargin(switchBox, dp(18));

        swIdleFallbackTheme = addSwitchRow(switchBox, "未投屏时显示我的主题",
                "高德未显示地图时（含原车引导+地图巡航 / 仅引导）：关闭保持原车界面，开启始终显示「我的主题」", true, checked -> {
                    prefs.setIdleFallbackToTheme(checked);
                    DimCastService svc = DimCastService.getInstance();
                    if (svc != null) {
                        svc.setIdleFallbackToTheme(checked);
                    } else {
                        notifyServiceApply();
                    }
                    refreshStatusAndTelemetry();
                });

        overlayLyricWarn = OemUiFactory.createText(this,
                "⚠ 当前「我的主题」未包含歌词图层（lyric），「地图+歌词」模式下将按该主题原样显示",
                22, palette.warnText, false);
        overlayLyricWarn.setPadding(dp(14), dp(10), dp(14), dp(10));
        overlayLyricWarn.setBackground(palette.roundRect(palette.warnSoft,
                OemPalette.applyAlpha(palette.warn, 0x88), dp(1), palette.radiusCommon));
        LinearLayout.LayoutParams warnLp = matchWrap();
        warnLp.topMargin = dp(8);
        warnLp.bottomMargin = dp(8);
        overlayLyricWarn.setLayoutParams(warnLp);
        overlayLyricWarn.setVisibility(View.GONE);
        switchBox.addView(overlayLyricWarn);

        oemModeHintPolicy = buildOemModeHintBanner(dp(8), dp(8));
        switchBox.addView(oemModeHintPolicy);

        swQuickBall = addSwitchRow(switchBox, "中控屏快捷切换浮球",
                "一键在主题与地图+歌词间切换", true, checked -> {
                    prefs.setShowQuickBall(checked);
                    notifyServiceApply();
                });
        swCalibrator = addSwitchRow(switchBox, "弧形 A–H 安全区校准线",
                "仅在主题全屏态叠加参考框", true, checked -> {
                    prefs.setShowCalibrator(checked);
                    notifyServiceApply();
                });
        swDebugHud = addSwitchRow(switchBox, "仪表副屏叠加信号调试 HUD",
                "实车路测在仪表屏顶部叠加动力/灯光/底盘/门窗实时数据", false, checked -> {
                    prefs.setShowDebugHud(checked);
                    notifyServiceApply();
                });
        policyCard.addView(switchBox);

        // Permissions row
        LinearLayout permRow = new LinearLayout(this);
        permRow.setOrientation(LinearLayout.HORIZONTAL);
        addTopMargin(permRow, dp(18));

        Button overlayBtn = OemUiFactory.createSecondaryButton(this, "悬浮窗权限");
        overlayBtn.setOnClickListener(v -> openSettings(
                new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()))));
        LinearLayout.LayoutParams oLp = new LinearLayout.LayoutParams(0, dp(64), 1f);
        oLp.rightMargin = dp(14);
        permRow.addView(overlayBtn, oLp);

        Button mediaBtn = OemUiFactory.createSecondaryButton(this, "媒体读取授权");
        mediaBtn.setOnClickListener(v -> {
            boolean ok = DimMediaListenerService.ensureEnabled(this);
            refreshStatusAndTelemetry();
            toast(ok ? "已自动授权通知与媒体监听" : "授权失败，请检查系统权限");
        });
        permRow.addView(mediaBtn, new LinearLayout.LayoutParams(0, dp(64), 1f));
        policyCard.addView(permRow);

        // Theme store redirect card
        LinearLayout storeHint = OemUiFactory.createSubPanel(this, palette, dp(22), dp(18));
        storeHint.setOrientation(LinearLayout.HORIZONTAL);
        storeHint.setGravity(Gravity.CENTER_VERTICAL);
        storeHint.setBackground(palette.roundRect(palette.accentSoft, palette.accentStroke, dp(1), palette.radiusCommon));
        addTopMargin(storeHint, dp(18));

        LinearLayout shText = new LinearLayout(this);
        shText.setOrientation(LinearLayout.VERTICAL);
        shText.addView(OemUiFactory.createText(this, "开放主题库已移至「主题商店 → 仪表」", 24, palette.textPrimary, true));
        TextView shSub = OemUiFactory.createText(this, "导入、扫描、预览、切换与删除均在主题商店管理", 22, palette.textSecondary, false);
        shSub.setPadding(0, dp(4), 0, 0);
        shText.addView(shSub);
        LinearLayout.LayoutParams shLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        shLp.rightMargin = dp(16);
        storeHint.addView(shText, shLp);

        Button openStoreBtn = OemUiFactory.createAccentButton(this, "去主题商店");
        openStoreBtn.setOnClickListener(v -> {
            Intent i = new Intent();
            i.setComponent(new ComponentName(THEME_MANAGER_PKG, THEME_MANAGER_MAIN));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            openSettings(i);
        });
        storeHint.addView(openStoreBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(64)));
        policyCard.addView(storeHint);

        // Right column: Fine-tuning sliders
        LinearLayout tuneCard = OemUiFactory.createCard(this, palette, dp(28), dp(24));
        cols.addView(tuneCard, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout tuneHead = new LinearLayout(this);
        tuneHead.setOrientation(LinearLayout.HORIZONTAL);
        tuneHead.setGravity(Gravity.CENTER_VERTICAL);
        tuneHead.addView(OemUiFactory.createSectionHeader(
                this, "画面微调参数", "松开滑块或点击 ± 后即时同步至仪表副屏", palette),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button resetTuneBtn = OemUiFactory.createSecondaryButton(this, "恢复默认参数");
        resetTuneBtn.setOnClickListener(v -> confirmResetTuning());
        tuneHead.addView(resetTuneBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(64)));
        tuneCard.addView(tuneHead);

        LinearLayout sliderBox = OemUiFactory.createSubPanel(this, palette, dp(20), dp(14));
        addTopMargin(sliderBox, dp(18));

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
        slNightDim = addSliderRow(sliderBox, "夜间亮度（100% = 不压暗）",
                Math.round(DimPreferences.MIN_NIGHT_DIM * 100f),
                Math.round(DimPreferences.MAX_NIGHT_DIM * 100f),
                5, "%", v -> {
                    prefs.setNightDimFactor(v / 100f);
                    notifyServiceApply();
                });
        tuneCard.addView(sliderBox);

        // Full-width bottom card: Overspeed curved edge red-glow workbench
        View overspeedCard = buildOverspeedTuningCard();
        addTopMargin(overspeedCard, dp(22));
        tuneRoot.addView(overspeedCard);

        return tuneRoot;
    }

    private View buildOverspeedTuningCard() {
        LinearLayout card = OemUiFactory.createCard(this, palette, dp(28), dp(24));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(OemUiFactory.createSectionHeader(
                this, "超速边缘爆红告警", "默认即用 · 沿领克 12.3 寸弧形外框发光，调节视觉滑块实时同步副屏预览", palette),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        tvOverspeedBadge = OemUiFactory.createStatusChip(this, "待命", palette);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bLp.rightMargin = dp(14);
        head.addView(tvOverspeedBadge, bLp);

        Button resetOsBtn = OemUiFactory.createSecondaryButton(this, "恢复推荐默认");
        resetOsBtn.setOnClickListener(v -> confirmResetOverspeed());
        head.addView(resetOsBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(64)));
        card.addView(head);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.HORIZONTAL);
        addTopMargin(body, dp(20));
        card.addView(body);

        // Left half: policy / style / scope / switch + live preview workbench
        LinearLayout leftCol = new LinearLayout(this);
        leftCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lLp.rightMargin = dp(22);
        body.addView(leftCol, lLp);

        LinearLayout policyBox = OemUiFactory.createSubPanel(this, palette, dp(20), dp(18));
        leftCol.addView(policyBox);

        policyBox.addView(OemUiFactory.createText(this, "触发策略（单点与区间测速同步套用 · 推荐默认：防罚单 ≥9%）", 22, palette.textSecondary, false));
        LinearLayout osPolicyRow1 = new LinearLayout(this);
        osPolicyRow1.setOrientation(LinearLayout.HORIZONTAL);
        addTopMargin(osPolicyRow1, dp(10));
        addOverspeedPolicyChip(osPolicyRow1, DimOverspeedEvaluator.AlertPolicy.CAMERA_OVER_9_PCT, "防罚单 (≥9%)", false);
        addOverspeedPolicyChip(osPolicyRow1, DimOverspeedEvaluator.AlertPolicy.CAMERA_ANY, "超速即闪 (>0%)", true);
        policyBox.addView(osPolicyRow1);

        LinearLayout osPolicyRow2 = new LinearLayout(this);
        osPolicyRow2.setOrientation(LinearLayout.HORIZONTAL);
        addTopMargin(osPolicyRow2, dp(10));
        addOverspeedPolicyChip(osPolicyRow2, DimOverspeedEvaluator.AlertPolicy.AMAP_STRICT, "仅严重 (≥20%)", false);
        addOverspeedPolicyChip(osPolicyRow2, DimOverspeedEvaluator.AlertPolicy.OFF, "关闭", true);
        policyBox.addView(osPolicyRow2);

        TextView colorLbl = OemUiFactory.createText(this, "配色风格", 22, palette.textSecondary, false);
        colorLbl.setPadding(0, dp(16), 0, dp(8));
        policyBox.addView(colorLbl);
        LinearLayout colorRow = new LinearLayout(this);
        colorRow.setOrientation(LinearLayout.HORIZONTAL);
        addOverspeedColorChip(colorRow, DimOverspeedEvaluator.ColorStyle.CRIMSON, "经典纯绯红", false);
        addOverspeedColorChip(colorRow, DimOverspeedEvaluator.ColorStyle.AMBER_RED, "轻橙重红分级", true);
        policyBox.addView(colorRow);

        TextView scopeLbl = OemUiFactory.createText(this, "弧形发光范围", 22, palette.textSecondary, false);
        scopeLbl.setPadding(0, dp(16), 0, dp(8));
        policyBox.addView(scopeLbl);
        LinearLayout scopeRow = new LinearLayout(this);
        scopeRow.setOrientation(LinearLayout.HORIZONTAL);
        addOverspeedScopeChip(scopeRow, DimOverspeedEvaluator.EdgeScope.FULL_CURVE, "全周弧形", false);
        addOverspeedScopeChip(scopeRow, DimOverspeedEvaluator.EdgeScope.SIDES_ONLY, "仅左右弧翼", true);
        policyBox.addView(scopeRow);

        addCardDivider(policyBox, dp(16), dp(4));

        swOverspeedAllowInTheme = addSwitchRow(policyBox, "全屏主题模式同步叠加",
                "开启则在「我的主题」也叠加爆红；关闭仅在地图模式生效", false, checked -> {
                    prefs.setOverspeedAllowInTheme(checked);
                    notifyServiceApply();
                    refreshStatusAndTelemetry();
                });

        // Box 2: Interactive Live Preview Workbench
        LinearLayout previewBox = OemUiFactory.createSubPanel(this, palette, dp(20), dp(18));
        addTopMargin(previewBox, dp(16));
        leftCol.addView(previewBox);

        previewBox.addView(OemUiFactory.createText(this, "原地调试预览", 24, palette.textPrimary, true));

        LinearLayout lvlRow = new LinearLayout(this);
        lvlRow.setOrientation(LinearLayout.HORIZONTAL);
        addTopMargin(lvlRow, dp(12));

        btnOsPreviewMild = makePreviewToggleChip("轻度 L1", false, v -> {
            osPreviewLevel = DimOverspeedEvaluator.LEVEL_MILD;
            refreshOverspeedPreviewButtons();
            refreshActivePreviewIfRunning();
        });
        btnOsPreviewSevere = makePreviewToggleChip("严重 L2", false, v -> {
            osPreviewLevel = DimOverspeedEvaluator.LEVEL_SEVERE;
            refreshOverspeedPreviewButtons();
            refreshActivePreviewIfRunning();
        });
        btnOsPreviewNight = makePreviewToggleChip("模拟夜间", true, v -> {
            osPreviewNightSim = !osPreviewNightSim;
            refreshOverspeedPreviewButtons();
            refreshActivePreviewIfRunning();
        });
        lvlRow.addView(btnOsPreviewMild);
        lvlRow.addView(btnOsPreviewSevere);
        lvlRow.addView(btnOsPreviewNight);
        previewBox.addView(lvlRow);

        LinearLayout actionRow = new LinearLayout(this);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);
        addTopMargin(actionRow, dp(14));

        Button btnTest5s = OemUiFactory.createOutlineButton(
                this, "预览 5s", palette.dangerText, palette.dangerSoft, palette);
        btnTest5s.setOnClickListener(v -> triggerOverspeedPreviewFromUi(5_000L, false, true));
        LinearLayout.LayoutParams a1Lp = new LinearLayout.LayoutParams(0, dp(64), 1f);
        a1Lp.rightMargin = dp(12);
        actionRow.addView(btnTest5s, a1Lp);

        btnOsContinuous = OemUiFactory.createAccentButton(this, "持续预览");
        btnOsContinuous.setOnClickListener(v -> {
            if (osContinuousRequestedByUi || DimDataHub.get().isOverspeedContinuousPreviewActive()) {
                osContinuousRequestedByUi = false;
                stopOverspeedPreviewFromUi(true);
            } else {
                triggerOverspeedPreviewFromUi(DimOverspeedEvaluator.MAX_CONTINUOUS_PREVIEW_MS, true, true);
            }
        });
        LinearLayout.LayoutParams a2Lp = new LinearLayout.LayoutParams(0, dp(64), 1.35f);
        a2Lp.rightMargin = dp(12);
        actionRow.addView(btnOsContinuous, a2Lp);

        Button btnStop = OemUiFactory.createSecondaryButton(this, "停止");
        btnStop.setOnClickListener(v -> {
            osContinuousRequestedByUi = false;
            stopOverspeedPreviewFromUi(true);
        });
        actionRow.addView(btnStop, new LinearLayout.LayoutParams(0, dp(64), 0.75f));
        previewBox.addView(actionRow);

        tvOverspeedStatus = OemUiFactory.createText(
                this, "状态: 待命（优先高德 60074 原生信号，旧补丁自动 10001 兜底）", 22, palette.textSecondary, false);
        tvOverspeedStatus.setPadding(0, dp(14), 0, 0);
        previewBox.addView(tvOverspeedStatus);

        // Right half: 5 tunable sliders
        LinearLayout rightCol = OemUiFactory.createSubPanel(this, palette, dp(20), dp(14));
        body.addView(rightCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.05f));

        slOsIntensity = addSliderRow(rightCol,
                "红晕亮度 / 浓度（推荐默认 " + DimOverspeedEvaluator.DEFAULT_OVERSPEED_INTENSITY_PCT + "%）",
                DimOverspeedEvaluator.MIN_OVERSPEED_INTENSITY_PCT,
                DimOverspeedEvaluator.MAX_OVERSPEED_INTENSITY_PCT,
                5, "%", v -> {
                    prefs.setOverspeedIntensityPct(v);
                    onOverspeedVisualParamChanged();
                });
        slOsWidth = addSliderRow(rightCol,
                "红晕覆盖宽度（推荐默认 " + DimOverspeedEvaluator.DEFAULT_OVERSPEED_WIDTH_PCT + "%）",
                DimOverspeedEvaluator.MIN_OVERSPEED_WIDTH_PCT,
                DimOverspeedEvaluator.MAX_OVERSPEED_WIDTH_PCT,
                5, "%", v -> {
                    prefs.setOverspeedWidthPct(v);
                    onOverspeedVisualParamChanged();
                });
        slOsPulseSpeed = addDiscreteSliderRow(rightCol,
                "呼吸闪烁速度（推荐默认 " + DimOverspeedEvaluator.DEFAULT_OVERSPEED_PULSE_SPEED_PCT + "% · 最左常亮）",
                OVERSPEED_PULSE_SPEED_STEPS,
                v -> v == 0 ? "常亮 (不闪)" : (v + "%"),
                v -> {
                    prefs.setOverspeedPulseSpeedPct(v);
                    onOverspeedVisualParamChanged();
                });
        slOsNightIntensity = addSliderRow(rightCol,
                "夜间红晕强度（推荐默认 " + DimOverspeedEvaluator.DEFAULT_OVERSPEED_NIGHT_INTENSITY_PCT + "%）",
                DimOverspeedEvaluator.MIN_OVERSPEED_NIGHT_INTENSITY_PCT,
                DimOverspeedEvaluator.MAX_OVERSPEED_NIGHT_INTENSITY_PCT,
                5, "%", v -> {
                    prefs.setOverspeedNightIntensityPct(v);
                    onOverspeedVisualParamChanged();
                });
        slOsCanOffset = addSliderRowFormatted(rightCol,
                "无 r32 兜底补偿（推荐默认 +" + DimOverspeedEvaluator.DEFAULT_OVERSPEED_CAN_OFFSET_KMH + " km/h）",
                DimOverspeedEvaluator.MIN_OVERSPEED_CAN_OFFSET_KMH,
                DimOverspeedEvaluator.MAX_OVERSPEED_CAN_OFFSET_KMH,
                1, v -> v == 0 ? "0 km/h" : ("+" + v + " km/h"),
                v -> {
                    prefs.setOverspeedCanOffsetKmh(v);
                    notifyServiceApply();
                    refreshStatusAndTelemetry();
                });

        return card;
    }

    // -------------------------------------------------------------------------
    // State Sync & Telemetry Refresh
    // -------------------------------------------------------------------------

    private void syncControlsFromPrefs() {
        suppressUiCallbacks = true;
        try {
            highlightSelectedMode();
            refreshPolicyLabels();
            if (swIdleFallbackTheme != null) swIdleFallbackTheme.setChecked(prefs.isIdleFallbackToTheme());
            if (swQuickBall != null) swQuickBall.setChecked(prefs.isShowQuickBall());
            if (swCalibrator != null) swCalibrator.setChecked(prefs.isShowCalibrator());
            if (swDebugHud != null) swDebugHud.setChecked(prefs.isShowDebugHud());
            if (swOverspeedAllowInTheme != null) swOverspeedAllowInTheme.setChecked(prefs.isOverspeedAllowInTheme());
            if (slOsIntensity != null) slOsIntensity.setValueSilently(prefs.getOverspeedIntensityPct());
            if (slOsWidth != null) slOsWidth.setValueSilently(prefs.getOverspeedWidthPct());
            if (slOsPulseSpeed != null) slOsPulseSpeed.setValueSilently(prefs.getOverspeedPulseSpeedPct());
            if (slOsNightIntensity != null) slOsNightIntensity.setValueSilently(prefs.getOverspeedNightIntensityPct());
            if (slOsCanOffset != null) slOsCanOffset.setValueSilently(prefs.getOverspeedCanOffsetKmh());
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
        DimDataSnapshot s = DimDataHub.get().snapshot();
        boolean amapCasting = DimDataHub.get().isAmapPresenting();
        int showOpt = DimDataHub.get().getShowPresentationOption();
        boolean amapVisible = DimModeController.isAmapPhysicallyVisible(amapCasting, s.navigating, showOpt);
        boolean parkVid = DimSafetyGate.isParkVideoAllowed(
                vs, s,
                DimDataHub.get().getSignalTrust(SignalKey.SPEED_KMH),
                DimDataHub.get().getSignalTrust(SignalKey.GEAR));

        if (headerModeBadge != null) {
            styleChip(headerModeBadge, "视觉态：" + vs.name(),
                    vs == DimVisualState.OFF ? palette.textMuted : palette.accent);
        }
        highlightSelectedMode();
        refreshPolicyLabels();
        styleChip(chipDisplay, "副屏 Display 1: " + (hasDim ? "就绪" : "未探测"), hasDim ? palette.ok : palette.warn);
        styleChip(chipOverlay, "悬浮窗: " + (overlayOk ? "已授权" : "未授权"), overlayOk ? palette.ok : palette.danger);
        styleChip(chipMedia, "媒体读取: " + (mediaOk ? "已开启" : "仅 lrc.*"), mediaOk ? palette.ok : palette.warn);
        String oemOptTag = (showOpt == DimModeController.SHOW_OPT_ROUTE_SET
                || showOpt == DimModeController.SHOW_OPT_ALWAYS
                || showOpt == DimModeController.SHOW_OPT_NEVER)
                ? (" · 原车:" + DimModeController.oemShowOptionLabel(showOpt))
                : "";
        String naviStateText;
        int naviDotColor;
        if (showOpt == DimModeController.SHOW_OPT_NEVER) {
            naviStateText = s.navigating ? "仅引导 (原车TBT)" : "未投屏 · 原车:仅引导";
            naviDotColor = palette.textMuted;
        } else if (amapVisible) {
            naviStateText = (s.navigating ? "导航中" : "巡航中") + oemOptTag;
            naviDotColor = palette.accent;
        } else if (amapCasting && showOpt == DimModeController.SHOW_OPT_ROUTE_SET) {
            naviStateText = "巡航待机" + oemOptTag;
            naviDotColor = palette.warn;
        } else {
            naviStateText = "未投屏" + oemOptTag;
            naviDotColor = palette.textMuted;
        }
        styleChip(chipNavi, "高德投屏: " + naviStateText, naviDotColor);
        styleChip(chipParkVideo, "P档视频: " + (parkVid ? "允许" : "锁止"), parkVid ? palette.ok : palette.textMuted);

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
                tileTsr.setTextColor(s.speeding ? palette.danger : palette.textPrimary);
            } else {
                tileTsr.setText("--");
                tileTsr.setTextColor(palette.textPrimary);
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
            tileBus.setTextColor((vhal || adapt || ble) ? palette.ok : palette.danger);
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
                String km = s.naviRemainDistM >= 1000
                        ? String.format(java.util.Locale.CHINA, "%.1fkm", s.naviRemainDistM / 1000f)
                        : s.naviRemainDistM + "m";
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
            diagWarnings.setTextColor(ws.isEmpty() ? palette.ok : palette.danger);
        }
        if (diagHvacDetail != null) {
            diagHvacDetail.setText((Float.isFinite(s.hvacTempDriver) ? s.hvacTempDriver + "℃" : "-")
                    + "/" + (Float.isFinite(s.hvacTempPass) ? s.hvacTempPass + "℃" : "-")
                    + " " + (s.hvacCirc.isEmpty() ? "-" : s.hvacCirc)
                    + " " + (s.hvacAuto.isEmpty() ? "" : s.hvacAuto));
        }
        if (diagNaviDetail != null) {
            String osTag = s.overspeedAlertLevel >= 2 ? "爆红(重)"
                    : (s.overspeedAlertLevel == 1 ? "爆红(轻)" : (s.overspeedNativeFresh ? "60074就绪" : "待命"));
            diagNaviDetail.setText((s.naviCameraDistM > 0 ? s.naviCameraDistM + "m/" + s.naviCameraSpeed : "-")
                    + " · 告警:" + osTag
                    + " · 车道:" + (s.naviLaneEnabled ? s.naviLaneCount : 0)
                    + " · " + (s.naviSapaName.isEmpty() ? "-" : (s.naviSapaName + s.naviSapaDistM + "m")));
        }
        if (tvOverspeedStatus != null) {
            String srcLabel = "AMAP_NATIVE".equals(s.overspeedAlertSource) ? "高德原生60074"
                    : ("FALLBACK_10001".equals(s.overspeedAlertSource) ? "10001兜底"
                    : ("PREVIEW".equals(s.overspeedAlertSource) ? (s.overspeedPreviewNightSim ? "本地预览·夜间" : "本地预览") : "待命"));
            String pulseStr = s.overspeedPulseSpeedPct == 0 ? "常亮" : (s.overspeedPulseSpeedPct + "%");
            String cfgSummary = "亮度" + s.overspeedIntensityPct + "% · 宽度" + s.overspeedWidthPct
                    + "% · 节奏" + pulseStr + " · 夜间" + s.overspeedNightIntensityPct + "%";
            if (s.overspeedAlertLevel > 0) {
                String lvl = s.overspeedAlertLevel >= 2 ? "严重/区间爆红" : "轻度超速呼吸";
                String lim = s.overspeedAlertLimitKmh > 0 ? (" · 限速 " + s.overspeedAlertLimitKmh) : "";
                tvOverspeedStatus.setText("当前告警: " + lvl + lim + " [" + srcLabel + "] · " + cfgSummary);
                tvOverspeedStatus.setTextColor(palette.dangerText);
                if (tvOverspeedBadge != null) {
                    styleChip(tvOverspeedBadge, s.overspeedAlertLevel >= 2 ? "L2 爆红中" : "L1 呼吸中", palette.danger);
                }
            } else {
                String link = s.overspeedNativeFresh ? "60074 原生就绪" : "等待 60074（未装 r32 自动走 10001 兜底）";
                tvOverspeedStatus.setText("状态: " + link + " · " + cfgSummary);
                tvOverspeedStatus.setTextColor(s.overspeedNativeFresh ? palette.ok : palette.textSecondary);
                if (tvOverspeedBadge != null) {
                    boolean isOff = "OFF".equalsIgnoreCase(s.overspeedAlertPolicy);
                    styleChip(tvOverspeedBadge,
                            isOff ? "已关闭" : (s.overspeedNativeFresh ? "60074 就绪" : "待命"),
                            isOff ? palette.textMuted : (s.overspeedNativeFresh ? palette.ok : palette.accent));
                }
            }
        }
        refreshOverspeedPreviewButtons();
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
            ivMediaCover.setImageBitmap((art != null && !art.isRecycled()) ? art : null);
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
            String artInfo = (art != null && !art.isRecycled())
                    ? ("已获取 (" + art.getWidth() + "x" + art.getHeight() + ")") : "未获取";
            tvMediaStatus.setText("播放源: " + pkg + " | 专辑封面: " + artInfo);
        }
    }

    // -------------------------------------------------------------------------
    // OEM Dialog Confirmations (Unified via OemDialog)
    // -------------------------------------------------------------------------

    private void confirmResetTuning() {
        dismissActiveDialog();
        activeDialog = OemDialog.builder(this)
                .title("恢复默认参数？")
                .message("将重置 X/Y 偏移为 0、字号缩放 100%、胶囊透明度 90%、夜间亮度 58%，并关闭校准线；保留当前模式与主题。")
                .negative("取消", null)
                .positive("恢复默认", d -> {
                    prefs.resetTuning();
                    syncControlsFromPrefs();
                    notifyServiceApply();
                    refreshStatusAndTelemetry();
                    toast("已恢复默认微调参数");
                })
                .onDismiss(d -> { if (activeDialog == d) activeDialog = null; })
                .show();
    }

    private void confirmResetAll() {
        dismissActiveDialog();
        activeDialog = OemDialog.builder(this)
                .title("恢复全部初始设置？")
                .message("将恢复显示模式为「地图+歌词」、主题为「极简歌词与时钟」、未投屏画面为「原车界面」，重置所有微调滑块；不会删除已导入的 .dimtheme/.xtz 文件。")
                .negative("取消", null)
                .positiveDanger("确认恢复", d -> {
                    prefs.resetAll();
                    syncControlsFromPrefs();
                    notifyServiceApply();
                    refreshStatusAndTelemetry();
                    toast("已恢复初始设置");
                })
                .onDismiss(d -> { if (activeDialog == d) activeDialog = null; })
                .show();
    }

    private void confirmResetOverspeed() {
        dismissActiveDialog();
        String msg = "将恢复推荐默认参数：策略「防罚单 (≥9%)」（单点与区间测速同步套用）、经典纯绯红、全周弧形、全屏主题同步叠加=开、"
                + "亮度 " + DimOverspeedEvaluator.DEFAULT_OVERSPEED_INTENSITY_PCT + "%、"
                + "宽度 " + DimOverspeedEvaluator.DEFAULT_OVERSPEED_WIDTH_PCT + "%、"
                + "节奏 " + DimOverspeedEvaluator.DEFAULT_OVERSPEED_PULSE_SPEED_PCT + "%、"
                + "夜间强度 " + DimOverspeedEvaluator.DEFAULT_OVERSPEED_NIGHT_INTENSITY_PCT + "%、"
                + "兜底补偿 +" + DimOverspeedEvaluator.DEFAULT_OVERSPEED_CAN_OFFSET_KMH + " km/h；不影响画面 X/Y 偏移与主题。";
        activeDialog = OemDialog.builder(this)
                .title("恢复超速爆红推荐默认？")
                .message(msg)
                .negative("取消", null)
                .positive("恢复默认", d -> {
                    prefs.resetOverspeedConfig();
                    syncControlsFromPrefs();
                    notifyServiceApply();
                    refreshStatusAndTelemetry();
                    toast("已恢复超速爆红推荐默认参数");
                })
                .onDismiss(d -> { if (activeDialog == d) activeDialog = null; })
                .show();
    }

    private void dismissActiveDialog() {
        if (activeDialog != null) {
            try { activeDialog.dismiss(); } catch (Throwable ignored) {}
            activeDialog = null;
        }
    }

    // -------------------------------------------------------------------------
    // Overspeed Controls & Preview
    // -------------------------------------------------------------------------

    private void refreshPolicyLabels() {
        DimCastService svc = DimCastService.getInstance();
        if (swIdleFallbackTheme != null && !suppressUiCallbacks) {
            suppressUiCallbacks = true;
            try {
                swIdleFallbackTheme.setChecked(prefs.isIdleFallbackToTheme());
                if (swOverspeedAllowInTheme != null) {
                    swOverspeedAllowInTheme.setChecked(prefs.isOverspeedAllowInTheme());
                }
            } finally {
                suppressUiCallbacks = false;
            }
        }
        if (overlayLyricWarn != null) {
            boolean showWarn = svc != null && svc.isOverlayThemeMissingLyric();
            overlayLyricWarn.setVisibility(showWarn ? View.VISIBLE : View.GONE);
        }
        DimVisualState vs = svc != null ? svc.getVisualState() : DimVisualState.OFF;
        int showOpt = DimDataHub.get().getShowPresentationOption();
        boolean navigating = DimDataHub.get().isNavigating();
        boolean showOemHint = DimModeController.isOemModeHintForTheme(vs, showOpt, navigating);
        String oemHintText = showOemHint ? formatOemModeHintText(showOpt) : "";
        if (oemModeHintOverview != null) {
            oemModeHintOverview.setVisibility(showOemHint ? View.VISIBLE : View.GONE);
            if (showOemHint) oemModeHintOverview.setText(oemHintText);
        }
        if (oemModeHintPolicy != null) {
            oemModeHintPolicy.setVisibility(showOemHint ? View.VISIBLE : View.GONE);
            if (showOemHint) oemModeHintPolicy.setText(oemHintText);
        }
        highlightOverspeedPolicy(prefs.getOverspeedAlertPolicy());
        highlightOverspeedColorStyle(prefs.getOverspeedColorStyle());
        highlightOverspeedEdgeScope(prefs.getOverspeedEdgeScope());
        refreshOverspeedPreviewButtons();
    }

    private TextView makePreviewToggleChip(String label, boolean isLast, View.OnClickListener onClick) {
        TextView tv = OemUiFactory.createSegmentChip(this, label, palette);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        tv.setOnClickListener(onClick);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(60), 1f);
        if (!isLast) lp.rightMargin = dp(10);
        tv.setLayoutParams(lp);
        return tv;
    }

    private boolean canPreviewOverspeedNow(boolean showToast) {
        if (prefs.getUserMode() == DimMode.OFF) {
            if (showToast) {
                toast("当前为「原车仪表」模式，请先切换为纯净高德 / 地图+歌词 / 我的主题后再预览");
            }
            return false;
        }
        DimCastService svc = DimCastService.getInstance();
        DimVisualState vs = svc != null ? svc.getVisualState() : null;
        boolean inTheme = (vs != null && vs.isFullscreenTheme()) || prefs.getUserMode() == DimMode.THEME;
        if (inTheme && !prefs.isOverspeedAllowInTheme()) {
            if (showToast) {
                toast("已关闭「全屏主题模式同步叠加」，请先开启该开关或切至地图模式后再预览");
            }
            return false;
        }
        return true;
    }

    private void onOverspeedVisualParamChanged() {
        notifyServiceApply();
        if (osContinuousRequestedByUi && DimDataHub.get().isOverspeedContinuousPreviewActive()) {
            triggerOverspeedPreviewFromUi(DimOverspeedEvaluator.MAX_CONTINUOUS_PREVIEW_MS, true, false);
        } else if (prefs.getOverspeedAlertPolicy() != DimOverspeedEvaluator.AlertPolicy.OFF
                && canPreviewOverspeedNow(false)) {
            triggerOverspeedPreviewFromUi(4_000L, false, false);
        }
        refreshStatusAndTelemetry();
    }

    private void refreshActivePreviewIfRunning() {
        if (osContinuousRequestedByUi && DimDataHub.get().isOverspeedContinuousPreviewActive()) {
            triggerOverspeedPreviewFromUi(DimOverspeedEvaluator.MAX_CONTINUOUS_PREVIEW_MS, true, false);
        } else if (DimDataHub.get().snapshot().overspeedPreviewActive) {
            triggerOverspeedPreviewFromUi(5_000L, false, false);
        }
    }

    private void triggerOverspeedPreviewFromUi(long durationMs, boolean continuous, boolean showToast) {
        if (!canPreviewOverspeedNow(showToast)) return;
        DimCastService svc = DimCastService.getInstance();
        boolean started;
        if (svc != null) {
            started = svc.triggerOverspeedPreview(durationMs, osPreviewLevel, osPreviewNightSim, continuous);
        } else {
            started = true;
            try {
                Intent ti = new Intent(this, DimCastService.class)
                        .setAction(DimCastService.ACTION_TEST_OVERSPEED)
                        .putExtra("durationMs", durationMs)
                        .putExtra("level", osPreviewLevel)
                        .putExtra("nightSim", osPreviewNightSim)
                        .putExtra("continuous", continuous);
                startForegroundService(ti);
            } catch (Throwable ignored) {
                started = false;
            }
        }
        if (continuous) {
            osContinuousRequestedByUi = started;
            if (showToast) {
                toast(started
                        ? "已开启持续预览（离开页面或开始行车将自动关闭）"
                        : "行车中禁止持续预览，请挂 P 档驻车后再试");
            }
        } else if (showToast && started) {
            String tag = osPreviewLevel == DimOverspeedEvaluator.LEVEL_MILD ? "L1 轻度" : "L2 严重";
            toast("已触发 " + tag + (osPreviewNightSim ? " · 模拟夜间" : "") + " 爆红预览（5 秒）");
        }
        refreshStatusAndTelemetry();
    }

    private void stopOverspeedPreviewFromUi(boolean showToast) {
        DimCastService svc = DimCastService.getInstance();
        if (svc != null) {
            svc.stopOverspeedPreview();
        } else {
            DimDataHub.get().clearOverspeedPreview();
            try {
                startService(new Intent(this, DimCastService.class)
                        .setAction(DimCastService.ACTION_TEST_OVERSPEED)
                        .putExtra("stop", true));
            } catch (Throwable ignored) {
            }
        }
        if (showToast) toast("已停止爆红预览");
        if (activityActive) refreshStatusAndTelemetry();
    }

    private void refreshOverspeedPreviewButtons() {
        boolean isMild = osPreviewLevel == DimOverspeedEvaluator.LEVEL_MILD;
        OemUiFactory.styleSegmentChip(btnOsPreviewMild, isMild,
                palette.warnSoft, palette.warn, palette.warnText, palette);
        OemUiFactory.styleSegmentChip(btnOsPreviewSevere, !isMild,
                palette.dangerSoft, palette.dangerStroke, palette.dangerText, palette);
        OemUiFactory.styleSegmentChip(btnOsPreviewNight, osPreviewNightSim,
                palette.accentSoft, palette.accent, palette.accent, palette);

        boolean contActive = DimDataHub.get().isOverspeedContinuousPreviewActive();
        if (!contActive) osContinuousRequestedByUi = false;
        if (btnOsContinuous != null) {
            if (contActive) {
                btnOsContinuous.setText("持续预览中 · 点击停止");
                btnOsContinuous.setTextColor(Color.WHITE);
                btnOsContinuous.setBackgroundResource(com.uestcit.jimu.oemui.R.drawable.oem_bg_btn_danger);
            } else {
                btnOsContinuous.setText("持续预览");
                btnOsContinuous.setTextColor(palette.onAccent);
                btnOsContinuous.setBackgroundResource(com.uestcit.jimu.oemui.R.drawable.oem_bg_btn_accent);
            }
        }
    }

    private void addOverspeedPolicyChip(LinearLayout parent, DimOverspeedEvaluator.AlertPolicy policy,
                                        String label, boolean isLast) {
        TextView tv = OemUiFactory.createSegmentChip(this, label, palette);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        tv.setOnClickListener(v -> {
            prefs.setOverspeedAlertPolicy(policy);
            DimCastService svc = DimCastService.getInstance();
            if (svc != null) {
                svc.setOverspeedAlertPolicy(policy);
            } else {
                notifyServiceApply();
            }
            highlightOverspeedPolicy(policy);
            refreshStatusAndTelemetry();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(60), 1f);
        if (!isLast) lp.rightMargin = dp(10);
        parent.addView(tv, lp);
        overspeedPolicyBtns.put(policy, tv);
    }

    private void highlightOverspeedPolicy(DimOverspeedEvaluator.AlertPolicy active) {
        for (Map.Entry<DimOverspeedEvaluator.AlertPolicy, TextView> e : overspeedPolicyBtns.entrySet()) {
            boolean sel = e.getKey() == active;
            boolean isOff = e.getKey() == DimOverspeedEvaluator.AlertPolicy.OFF;
            OemUiFactory.styleSegmentChip(e.getValue(), sel,
                    isOff ? palette.surfacePressed : palette.dangerSoft,
                    isOff ? palette.textSecondary : palette.dangerStroke,
                    isOff ? palette.textPrimary : palette.dangerText,
                    palette);
        }
    }

    private void addOverspeedColorChip(LinearLayout parent, DimOverspeedEvaluator.ColorStyle style,
                                       String label, boolean isLast) {
        TextView tv = OemUiFactory.createSegmentChip(this, label, palette);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        tv.setOnClickListener(v -> {
            prefs.setOverspeedColorStyle(style);
            highlightOverspeedColorStyle(style);
            onOverspeedVisualParamChanged();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(60), 1f);
        if (!isLast) lp.rightMargin = dp(10);
        parent.addView(tv, lp);
        overspeedColorBtns.put(style, tv);
    }

    private void highlightOverspeedColorStyle(DimOverspeedEvaluator.ColorStyle active) {
        for (Map.Entry<DimOverspeedEvaluator.ColorStyle, TextView> e : overspeedColorBtns.entrySet()) {
            boolean sel = e.getKey() == active;
            boolean isAmber = e.getKey() == DimOverspeedEvaluator.ColorStyle.AMBER_RED;
            OemUiFactory.styleSegmentChip(e.getValue(), sel,
                    isAmber ? palette.warnSoft : palette.dangerSoft,
                    isAmber ? palette.warn : palette.dangerStroke,
                    isAmber ? palette.warnText : palette.dangerText,
                    palette);
        }
    }

    private void addOverspeedScopeChip(LinearLayout parent, DimOverspeedEvaluator.EdgeScope scope,
                                       String label, boolean isLast) {
        TextView tv = OemUiFactory.createSegmentChip(this, label, palette);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        tv.setOnClickListener(v -> {
            prefs.setOverspeedEdgeScope(scope);
            highlightOverspeedEdgeScope(scope);
            onOverspeedVisualParamChanged();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(60), 1f);
        if (!isLast) lp.rightMargin = dp(10);
        parent.addView(tv, lp);
        overspeedScopeBtns.put(scope, tv);
    }

    private void highlightOverspeedEdgeScope(DimOverspeedEvaluator.EdgeScope active) {
        for (Map.Entry<DimOverspeedEvaluator.EdgeScope, TextView> e : overspeedScopeBtns.entrySet()) {
            boolean sel = e.getKey() == active;
            OemUiFactory.styleSegmentChip(e.getValue(), sel,
                    palette.accentSoft, palette.accent, palette.accent, palette);
        }
    }

    // -------------------------------------------------------------------------
    // Shared Helper Builders
    // -------------------------------------------------------------------------

    private TextView buildOemModeHintBanner(int topMarginPx, int bottomMarginPx) {
        TextView tv = OemUiFactory.createText(this, "", 22, palette.warnText, false);
        tv.setPadding(dp(14), dp(10), dp(14), dp(10));
        tv.setBackground(palette.roundRect(palette.warnSoft,
                OemPalette.applyAlpha(palette.warn, 0x88), dp(1), palette.radiusCommon));
        LinearLayout.LayoutParams lp = matchWrap();
        lp.topMargin = topMarginPx;
        lp.bottomMargin = bottomMarginPx;
        tv.setLayoutParams(lp);
        tv.setVisibility(View.GONE);
        return tv;
    }

    private static String formatOemModeHintText(int showOpt) {
        if (showOpt == DimModeController.SHOW_OPT_NEVER) {
            return "提示：原车仪表当前为「仅引导」，已按你的选择保持主题开启；若仪表未显示主题画面，请在原车仪表菜单将地图设为「始终显示」";
        }
        return "提示：原车仪表当前为「引导+地图」（巡航不显地图），已按你的选择保持主题开启；若仪表未显示主题画面，可在原车仪表菜单设为「始终显示」";
    }

    private Switch addSwitchRow(LinearLayout parent, String title, String hint,
                                boolean bottomDivider, BoolCallback cb) {
        return OemUiFactory.createSwitchRow(this, parent, title, hint, palette, bottomDivider, checked -> {
            if (!suppressUiCallbacks) cb.onChanged(checked);
        });
    }

    private SliderHandle addSliderRow(LinearLayout parent, String label, int min, int max,
                                      int step, String unit, IntCallback cb) {
        return buildSliderRowInternal(parent, label, min, max, step, null, v -> v + unit, cb);
    }

    private SliderHandle addSliderRowFormatted(LinearLayout parent, String label, int min, int max,
                                               int step, IntFormatter formatter, IntCallback cb) {
        return buildSliderRowInternal(parent, label, min, max, step, null, formatter, cb);
    }

    private SliderHandle addDiscreteSliderRow(LinearLayout parent, String label, int[] values,
                                              IntFormatter formatter, IntCallback cb) {
        return buildSliderRowInternal(parent, label, 0, values.length - 1, 1, values, formatter, cb);
    }

    private SliderHandle buildSliderRowInternal(LinearLayout parent, String label, int min, int max, int step,
                                                int[] discreteValues, IntFormatter formatter, IntCallback cb) {
        IntFormatter fmt = formatter != null ? formatter : String::valueOf;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(10), 0, dp(10));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(OemUiFactory.createText(this, label, 24, palette.textPrimary, false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        int initVal = (discreteValues != null && discreteValues.length > 0) ? discreteValues[0] : min;
        TextView valTv = OemUiFactory.createText(this, fmt.format(initVal), 26, palette.accent, true);
        valTv.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        header.addView(valTv);
        box.addView(header);

        LinearLayout ctrl = new LinearLayout(this);
        ctrl.setOrientation(LinearLayout.HORIZONTAL);
        ctrl.setGravity(Gravity.CENTER_VERTICAL);
        addTopMargin(ctrl, dp(10));

        ImageButton minusBtn = OemUiFactory.createStepButton(this, false, palette);
        SeekBar sb = OemUiFactory.createSeekBar(this);
        sb.setMax((discreteValues != null && discreteValues.length > 0) ? (discreteValues.length - 1) : (max - min));
        ImageButton plusBtn = OemUiFactory.createStepButton(this, true, palette);

        SliderHandle handle = new SliderHandle(sb, valTv, min, max, discreteValues, fmt);

        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                valTv.setText(fmt.format(handle.valueForProgress(progress)));
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                if (!suppressUiCallbacks) {
                    cb.onChanged(handle.currentValue());
                }
            }
        });

        minusBtn.setOnClickListener(v -> {
            if (discreteValues != null && discreteValues.length > 0) {
                int nextIdx = Math.max(0, sb.getProgress() - 1);
                int next = discreteValues[nextIdx];
                handle.setValueSilently(next);
                cb.onChanged(next);
            } else {
                int next = Math.max(min, handle.currentValue() - step);
                handle.setValueSilently(next);
                cb.onChanged(next);
            }
        });
        plusBtn.setOnClickListener(v -> {
            if (discreteValues != null && discreteValues.length > 0) {
                int nextIdx = Math.min(discreteValues.length - 1, sb.getProgress() + 1);
                int next = discreteValues[nextIdx];
                handle.setValueSilently(next);
                cb.onChanged(next);
            } else {
                int next = Math.min(max, handle.currentValue() + step);
                handle.setValueSilently(next);
                cb.onChanged(next);
            }
        });

        int stepSize = dp(56);
        ctrl.addView(minusBtn, new LinearLayout.LayoutParams(stepSize, stepSize));
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        sbLp.leftMargin = dp(12);
        sbLp.rightMargin = dp(12);
        ctrl.addView(sb, sbLp);
        ctrl.addView(plusBtn, new LinearLayout.LayoutParams(stepSize, stepSize));
        box.addView(ctrl);

        parent.addView(box);
        return handle;
    }

    private LinearLayout makeGridRow(int topMarginPx) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        if (topMarginPx > 0) {
            addTopMargin(row, topMarginPx);
        }
        return row;
    }

    private TextView addTile(LinearLayout row, String label, String initial, float weight, boolean isLast) {
        return OemUiFactory.createTelemetryTile(this, row, label, initial, weight, isLast, palette);
    }

    private void styleChip(TextView tv, String text, int dotColor) {
        if (tv == null) return;
        String sig = text + "|" + dotColor + "|" + palette.night;
        if (sig.equals(chipStateCache.get(tv))) return;
        chipStateCache.put(tv, sig);
        OemUiFactory.styleStatusChip(tv, text, dotColor, palette);
    }

    private static String withSourceBadge(String value, SignalKey key) {
        String badge = DimDataHub.get().getSignalBadge(key);
        return badge.isEmpty() ? value : (value + " [" + badge + "]");
    }

    private void setTileVisible(TextView valView, boolean visible) {
        if (valView == null) return;
        ViewGroup tile = (ViewGroup) valView.getParent();
        if (tile != null) {
            tile.setVisibility(visible ? View.VISIBLE : View.GONE);
            if (tile.getParent() instanceof LinearLayout) {
                LinearLayout row = (LinearLayout) tile.getParent();
                int lastVis = -1;
                for (int i = 0; i < row.getChildCount(); i++) {
                    if (row.getChildAt(i).getVisibility() == View.VISIBLE) {
                        lastVis = i;
                    }
                }
                for (int i = 0; i < row.getChildCount(); i++) {
                    View child = row.getChildAt(i);
                    ViewGroup.LayoutParams lp = child.getLayoutParams();
                    if (lp instanceof LinearLayout.LayoutParams) {
                        int want = (i == lastVis) ? 0 : dp(14);
                        if (((LinearLayout.LayoutParams) lp).rightMargin != want) {
                            ((LinearLayout.LayoutParams) lp).rightMargin = want;
                            child.setLayoutParams(lp);
                        }
                    }
                }
            }
        }
    }

    private void addCardDivider(LinearLayout parent, int topPx, int bottomPx) {
        View div = OemUiFactory.createDivider(this, palette);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        lp.topMargin = topPx;
        lp.bottomMargin = bottomPx;
        parent.addView(div, lp);
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private void addTopMargin(View v, int topPx) {
        LinearLayout.LayoutParams lp = matchWrap();
        lp.topMargin = topPx;
        v.setLayoutParams(lp);
    }

    private int dp(int v) {
        return palette.dp(v);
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
        OemToast.showShort(this, msg);
    }
}
