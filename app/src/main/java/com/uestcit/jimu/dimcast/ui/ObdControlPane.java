package com.uestcit.jimu.dimcast.ui;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import com.uestcit.jimu.dimcast.ble.JimuObdBleManager;
import com.uestcit.jimu.dimcast.ble.JimuObdProtocol;
import com.uestcit.jimu.dimcast.data.DimPreferences;
import com.uestcit.jimu.oemui.OemDialog;
import com.uestcit.jimu.oemui.OemPalette;
import com.uestcit.jimu.oemui.OemToast;
import com.uestcit.jimu.oemui.OemUiFactory;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * 领克原车风格 {@code JimuOBD} 开源蓝牙硬件控制台（Tab 4）。
 *
 * <p>全部 9 处弹窗统一走 {@link OemDialog}，轻提示走 {@link OemToast}，支持昼夜热切换不中断 BLE 会话。
 */
final class ObdControlPane implements JimuObdBleManager.Listener {
    static final int REQ_CODE_PICK_OTA = 7532;
    static final int REQ_CODE_BLE_PERMS = 7533;
    private static final int MAX_OTA_FILE_BYTES = 4 * 1024 * 1024;

    private final Activity activity;
    private final DimPreferences prefs;
    private final JimuObdBleManager bleMgr;

    private OemPalette palette;
    private LinearLayout rootView;

    private OemDialog activeDialog;
    private LinearLayout scanListContainer;
    private TextView scanHeaderText;
    private boolean suppressSwitch;

    // Header & status views
    private TextView tvConnBadge;
    private TextView tvPairedInfo;
    private TextView chipFw;
    private TextView chipCanMode;
    private TextView chipCounters;
    private TextView chipRssi;
    private TextView chipWifi;
    private Button btnConnectToggle;
    private Switch swAutoConn;
    private Switch swAutoTele;

    // Left column: Wi-Fi, Capture/Marks, Live Telemetry
    private TextView tvWifiDetail;
    private TextView tvTeleRpm;
    private TextView tvTeleSpeed;
    private TextView tvTeleCoolant;
    private TextView tvTeleThrottle;
    private TextView tvTeleOil;
    private TextView tvTeleVolt;

    // Right column: BLE OTA v2, Sniff/TX/Rescue, Logs
    private ProgressBar otaProgressBar;
    private TextView tvOtaStatus;
    private Button btnAbortOta;
    private TextView tvLogBox;

    ObdControlPane(Activity activity, DimPreferences prefs) {
        this.activity = activity;
        this.prefs = prefs;
        this.bleMgr = JimuObdBleManager.get(activity);
        rebuildView();
    }

    /** 昼夜切换时热重建视图树，不断开 {@link JimuObdBleManager} 连接与日志缓存。 */
    void rebuildView() {
        palette = OemPalette.of(activity);
        rootView = buildView();
        syncAllFromManager();
    }

    View getView() {
        return rootView;
    }

    void onResume() {
        bleMgr.addListener(this);
        syncAllFromManager();
    }

    void onPause() {
        bleMgr.removeListener(this);
        bleMgr.stopScan();
    }

    void onDestroy() {
        bleMgr.removeListener(this);
        bleMgr.stopScan();
        dismissDialog();
    }

    boolean handleActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode != REQ_CODE_PICK_OTA) return false;
        if (resultCode != Activity.RESULT_OK || data == null || data.getData() == null) return true;
        Uri uri = data.getData();
        String name = uri.getLastPathSegment() != null ? uri.getLastPathSegment() : "selected_firmware.jota";
        readUriAndConfirmOta(uri, name);
        return true;
    }

    boolean handlePermissionsResult(int requestCode, int[] grantResults) {
        if (requestCode != REQ_CODE_BLE_PERMS) return false;
        boolean ok = grantResults != null && grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED;
        if (!ok) {
            toast("未授予定位权限，Android 9 扫描可能受限；可使用「手动输入 MAC」直连");
        }
        openScanDialog();
        return true;
    }

    // -------- Listener callbacks --------

    @Override
    public void onStateChanged(JimuObdBleManager.ConnState state, String detail) {
        renderState(state, detail);
    }

    @Override
    public void onStatusUpdated(JimuObdProtocol.SysStatus sys, JimuObdProtocol.WifiStatus wifi) {
        renderStatus(sys, wifi);
    }

    @Override
    public void onTelemetryUpdated(JimuObdProtocol.TelemetryReading reading) {
        renderTelemetry(reading);
    }

    @Override
    public void onLogAppended(String line) {
        renderLogs();
    }

    @Override
    public void onOtaProgress(JimuObdBleManager.OtaProgress progress) {
        renderOta(progress);
    }

    @Override
    public void onScanResults(List<JimuObdBleManager.ScannedDevice> devices, boolean scanning) {
        renderScanDialogList(devices, scanning);
    }

    // -------- View construction --------

    private LinearLayout buildView() {
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);

        // 1. Top Pairing & Status Card
        LinearLayout topCard = OemUiFactory.createCard(activity, palette, dp(28), dp(24));

        LinearLayout head = new LinearLayout(activity);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout titleCol = new LinearLayout(activity);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.addView(OemUiFactory.createText(activity, "设备配对与蓝牙连接", 32, palette.textPrimary, true));
        tvPairedInfo = OemUiFactory.createText(activity,
                "尚未配对设备 · 纯本地 BLE 5.0 直连（零联网权限）", 22, palette.textSecondary, false);
        tvPairedInfo.setPadding(0, dp(6), 0, 0);
        titleCol.addView(tvPairedInfo);
        LinearLayout.LayoutParams tcLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tcLp.rightMargin = dp(16);
        head.addView(titleCol, tcLp);

        tvConnBadge = OemUiFactory.createStatusChip(activity, "未连接", palette);
        head.addView(tvConnBadge);
        topCard.addView(head);

        // Status chips row (single horizontal row on 1920px wide screen)
        LinearLayout chipsRow = new LinearLayout(activity);
        chipsRow.setOrientation(LinearLayout.HORIZONTAL);
        addTopMargin(chipsRow, dp(16));
        chipFw = addChip(chipsRow, "固件: --", false);
        chipCanMode = addChip(chipsRow, "CAN: --", false);
        chipCounters = addChip(chipsRow, "RX/TX: --", false);
        chipRssi = addChip(chipsRow, "RSSI: --", false);
        chipWifi = addChip(chipsRow, "Wi-Fi: --", true);
        topCard.addView(chipsRow);

        // Connection actions: 2 balanced rows of 3 large 64dp buttons
        LinearLayout btnRow1 = new LinearLayout(activity);
        btnRow1.setOrientation(LinearLayout.HORIZONTAL);
        addTopMargin(btnRow1, dp(18));

        Button btnScan = OemUiFactory.createAccentButton(activity, "扫描配对 JimuOBD");
        btnScan.setOnClickListener(v -> startScanWithPermCheck());
        addWeightBtn(btnRow1, btnScan, false);

        btnConnectToggle = OemUiFactory.createPrimaryButton(activity, "连接已配对设备");
        btnConnectToggle.setOnClickListener(v -> toggleConnect());
        addWeightBtn(btnRow1, btnConnectToggle, false);

        Button btnManual = OemUiFactory.createSecondaryButton(activity, "手动输入 MAC");
        btnManual.setOnClickListener(v -> openManualMacDialog());
        addWeightBtn(btnRow1, btnManual, true);
        topCard.addView(btnRow1);

        LinearLayout btnRow2 = new LinearLayout(activity);
        btnRow2.setOrientation(LinearLayout.HORIZONTAL);
        addTopMargin(btnRow2, dp(12));

        Button btnPin = OemUiFactory.createSecondaryButton(activity, "修改 PIN");
        btnPin.setOnClickListener(v -> openChangePinDialog());
        addWeightBtn(btnRow2, btnPin, false);

        Button btnRefresh = OemUiFactory.createSecondaryButton(activity, "刷新状态");
        btnRefresh.setOnClickListener(v -> bleMgr.refreshStatus());
        addWeightBtn(btnRow2, btnRefresh, false);

        Button btnUnpair = OemUiFactory.createOutlineButton(
                activity, "解除配对", palette.dangerText, palette.dangerSoft, palette);
        btnUnpair.setOnClickListener(v -> confirmAction("解除 JimuOBD 配对？",
                "将清除已保存的蓝牙 MAC 与 PIN 并断开连接。", true, () -> {
                    bleMgr.unpair();
                    syncAllFromManager();
                    toast("已解除配对");
                }));
        addWeightBtn(btnRow2, btnUnpair, true);
        topCard.addView(btnRow2);

        // Auto-connect & Auto-telemetry switches row
        LinearLayout swRow = OemUiFactory.createSubPanel(activity, palette, dp(20), dp(10));
        swRow.setOrientation(LinearLayout.HORIZONTAL);
        swRow.setGravity(Gravity.CENTER_VERTICAL);
        addTopMargin(swRow, dp(18));

        swAutoConn = addInlineSwitch(swRow, "启动自动重连", false, checked -> {
            prefs.setObdAutoConnect(checked);
            if (checked) bleMgr.ensureAutoConnect();
        });
        swAutoTele = addInlineSwitch(swRow, "连上自动开仪表遥测 (TELE:1)", true, checked -> {
            prefs.setObdAutoTelemetry(checked);
            if (bleMgr.isSessionAuthed()) {
                bleMgr.sendFeatureCommand(checked ? "TELE:1" : "TELE:0");
            }
        });
        topCard.addView(swRow);
        root.addView(topCard);

        // 2. Two-column main workspace
        LinearLayout cols = new LinearLayout(activity);
        cols.setOrientation(LinearLayout.HORIZONTAL);
        addTopMargin(cols, dp(22));

        LinearLayout leftCol = new LinearLayout(activity);
        leftCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        leftLp.rightMargin = dp(22);
        cols.addView(leftCol, leftLp);

        LinearLayout rightCol = new LinearLayout(activity);
        rightCol.setOrientation(LinearLayout.VERTICAL);
        cols.addView(rightCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        leftCol.addView(buildWifiCard());
        leftCol.addView(buildCaptureCard());
        leftCol.addView(buildTelemetryCard());

        rightCol.addView(buildOtaCard());
        rightCol.addView(buildSniffAndMaintenanceCard());

        root.addView(cols);
        return root;
    }

    private LinearLayout buildWifiCard() {
        LinearLayout card = OemUiFactory.createCard(activity, palette, dp(26), dp(22));
        card.addView(OemUiFactory.createText(activity, "1. 按需唤起 Wi-Fi 后台（192.168.4.1）", 28, palette.textPrimary, true));
        tvWifiDetail = OemUiFactory.createText(activity,
                "Wi-Fi 当前关闭（待机省电）；唤起后手机/平板可连热点抓包拉取 CSV", 22, palette.textSecondary, false);
        tvWifiDetail.setPadding(0, dp(8), 0, dp(16));
        card.addView(tvWifiDetail);

        LinearLayout r1 = new LinearLayout(activity);
        r1.setOrientation(LinearLayout.HORIZONTAL);
        Button bAp = OemUiFactory.createAccentButton(activity, "开启 AP 热点");
        bAp.setOnClickListener(v -> bleMgr.sendWifiCommand("AP"));
        addWeightBtn(r1, bAp, false);

        Button bSta = OemUiFactory.createSecondaryButton(activity, "连接预设 STA");
        bSta.setOnClickListener(v -> bleMgr.sendWifiCommand("STA"));
        addWeightBtn(r1, bSta, true);
        card.addView(r1);

        LinearLayout r2 = new LinearLayout(activity);
        r2.setOrientation(LinearLayout.HORIZONTAL);
        addTopMargin(r2, dp(12));
        Button bDual = OemUiFactory.createSecondaryButton(activity, "AP+STA 双模");
        bDual.setOnClickListener(v -> bleMgr.sendWifiCommand("APSTA"));
        addWeightBtn(r2, bDual, false);

        Button bOff = OemUiFactory.createOutlineButton(
                activity, "关闭 Wi-Fi", palette.dangerText, palette.dangerSoft, palette);
        bOff.setOnClickListener(v -> bleMgr.sendWifiCommand("OFF"));
        addWeightBtn(r2, bOff, true);
        card.addView(r2);

        return card;
    }

    private LinearLayout buildCaptureCard() {
        LinearLayout card = OemUiFactory.createCard(activity, palette, dp(26), dp(22));
        addTopMargin(card, dp(22));
        card.addView(OemUiFactory.createText(activity, "2. 实车抓包录盘与快捷打标", 28, palette.textPrimary, true));
        TextView sub = OemUiFactory.createText(activity,
                "通过蓝牙直接控制 ESP32 PSRAM 黑匣子与事件标签，免切热点", 22, palette.textSecondary, false);
        sub.setPadding(0, dp(6), 0, 0);
        card.addView(sub);

        LinearLayout recRow = new LinearLayout(activity);
        recRow.setOrientation(LinearLayout.HORIZONTAL);
        addTopMargin(recRow, dp(16));

        Button bStart = OemUiFactory.createAccentButton(activity, "开始录制");
        bStart.setOnClickListener(v -> bleMgr.sendFeatureCommand("CAP:START:ihu"));
        addWeightBtn(recRow, bStart, false);

        Button bStop = OemUiFactory.createDangerButton(activity, "停止录制");
        bStop.setOnClickListener(v -> bleMgr.sendFeatureCommand("CAP:STOP"));
        addWeightBtn(recRow, bStop, false);

        Button bBb = OemUiFactory.createPrimaryButton(activity, "黑匣子存 60 秒");
        bBb.setOnClickListener(v -> bleMgr.sendFeatureCommand("CAP:SAVE60"));
        addWeightBtn(recRow, bBb, true);
        card.addView(recRow);

        LinearLayout markRow1 = new LinearLayout(activity);
        markRow1.setOrientation(LinearLayout.HORIZONTAL);
        addTopMargin(markRow1, dp(14));
        String[] preset1 = {"锁车", "开锁", "升窗", "降窗"};
        for (int i = 0; i < preset1.length; i++) {
            final String tag = preset1[i];
            Button b = OemUiFactory.createSecondaryButton(activity, "+" + tag);
            b.setTextSize(24);
            b.setOnClickListener(v -> bleMgr.sendFeatureCommand("MARK:" + tag));
            addWeightBtn(markRow1, b, i == preset1.length - 1);
        }
        card.addView(markRow1);

        LinearLayout markRow2 = new LinearLayout(activity);
        markRow2.setOrientation(LinearLayout.HORIZONTAL);
        addTopMargin(markRow2, dp(12));
        String[] preset2 = {"点火", "切档", "车门"};
        for (String tag : preset2) {
            Button b = OemUiFactory.createSecondaryButton(activity, "+" + tag);
            b.setTextSize(24);
            b.setOnClickListener(v -> bleMgr.sendFeatureCommand("MARK:" + tag));
            addWeightBtn(markRow2, b, false);
        }
        Button bCustom = OemUiFactory.createOutlineButton(
                activity, "+自定义", palette.accent, palette.accentSoft, palette);
        bCustom.setOnClickListener(v -> openCustomMarkDialog());
        addWeightBtn(markRow2, bCustom, true);
        card.addView(markRow2);
        return card;
    }

    private LinearLayout buildTelemetryCard() {
        LinearLayout card = OemUiFactory.createCard(activity, palette, dp(26), dp(22));
        addTopMargin(card, dp(22));

        LinearLayout head = new LinearLayout(activity);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout tCol = new LinearLayout(activity);
        tCol.setOrientation(LinearLayout.VERTICAL);
        tCol.addView(OemUiFactory.createText(activity, "3. OBD 实时遥测", 28, palette.textPrimary, true));
        TextView tSub = OemUiFactory.createText(activity, "自动汇入仪表仲裁器，断连 0 延迟清空", 22, palette.textSecondary, false);
        tSub.setPadding(0, dp(4), 0, 0);
        tCol.addView(tSub);
        head.addView(tCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button bTeleOn = OemUiFactory.createOutlineButton(activity, "开遥测", palette.ok, palette.okSoft, palette);
        bTeleOn.setOnClickListener(v -> bleMgr.sendFeatureCommand("TELE:1"));
        LinearLayout.LayoutParams onLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(60));
        onLp.rightMargin = dp(10);
        head.addView(bTeleOn, onLp);

        Button bTeleOff = OemUiFactory.createSecondaryButton(activity, "关遥测");
        bTeleOff.setOnClickListener(v -> bleMgr.sendFeatureCommand("TELE:0"));
        head.addView(bTeleOff, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(60)));
        card.addView(head);

        LinearLayout r1 = new LinearLayout(activity);
        r1.setOrientation(LinearLayout.HORIZONTAL);
        addTopMargin(r1, dp(16));
        tvTeleRpm = OemUiFactory.createTelemetryTile(activity, r1, "转速 RPM", "--", 1f, false, palette);
        tvTeleSpeed = OemUiFactory.createTelemetryTile(activity, r1, "OBD 车速", "--", 1f, false, palette);
        tvTeleCoolant = OemUiFactory.createTelemetryTile(activity, r1, "冷却水温", "--", 1f, true, palette);
        card.addView(r1);

        LinearLayout r2 = new LinearLayout(activity);
        r2.setOrientation(LinearLayout.HORIZONTAL);
        addTopMargin(r2, dp(12));
        tvTeleThrottle = OemUiFactory.createTelemetryTile(activity, r2, "节气门 %", "--", 1f, false, palette);
        tvTeleOil = OemUiFactory.createTelemetryTile(activity, r2, "机油温度", "--", 1f, false, palette);
        tvTeleVolt = OemUiFactory.createTelemetryTile(activity, r2, "12V 电压", "--", 1f, true, palette);
        card.addView(r2);
        return card;
    }

    private LinearLayout buildOtaCard() {
        LinearLayout card = OemUiFactory.createCard(activity, palette, dp(26), dp(22));
        card.addView(OemUiFactory.createText(activity, "4. 纯蓝牙 BLE OTA v2 & 云端触发", 28, palette.textPrimary, true));
        TextView sub = OemUiFactory.createText(activity,
                "支持本地/U盘 .jota 纯蓝牙刷机，或蓝牙唤醒 ESP32 端 STA 拉取云端固件", 22, palette.textSecondary, false);
        sub.setPadding(0, dp(6), 0, 0);
        card.addView(sub);

        LinearLayout r1 = new LinearLayout(activity);
        r1.setOrientation(LinearLayout.HORIZONTAL);
        addTopMargin(r1, dp(16));

        Button bLocal = OemUiFactory.createAccentButton(activity, "本地 .jota/.bin 升级");
        bLocal.setOnClickListener(v -> openLocalOtaPickerDialog());
        addWeightBtn(r1, bLocal, false);

        Button bCloud = OemUiFactory.createSecondaryButton(activity, "触发云端 OSS OTA");
        bCloud.setOnClickListener(v -> openCloudOtaTriggerDialog());
        addWeightBtn(r1, bCloud, false);

        btnAbortOta = OemUiFactory.createDangerButton(activity, "中止");
        btnAbortOta.setEnabled(false);
        btnAbortOta.setOnClickListener(v -> bleMgr.abortBleOta());
        LinearLayout.LayoutParams abLp = new LinearLayout.LayoutParams(dp(120), dp(64));
        r1.addView(btnAbortOta, abLp);
        card.addView(r1);

        otaProgressBar = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        otaProgressBar.setMax(100);
        otaProgressBar.setProgress(0);
        otaProgressBar.setProgressTintList(ColorStateList.valueOf(palette.accent));
        otaProgressBar.setProgressBackgroundTintList(ColorStateList.valueOf(palette.seekbarTrack));
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(12));
        pLp.topMargin = dp(16);
        card.addView(otaProgressBar, pLp);

        tvOtaStatus = OemUiFactory.createText(activity,
                "就绪 · 推荐 .jota 压缩包（4KB CRC-32 单块重传 + 120s 断连续传）", 22, palette.textSecondary, false);
        tvOtaStatus.setPadding(0, dp(10), 0, 0);
        card.addView(tvOtaStatus);
        return card;
    }

    private LinearLayout buildSniffAndMaintenanceCard() {
        LinearLayout card = OemUiFactory.createCard(activity, palette, dp(26), dp(22));
        addTopMargin(card, dp(22));
        card.addView(OemUiFactory.createText(activity, "5. 蓝牙侦测、双锁发帧与 4 级救砖维护", 28, palette.textPrimary, true));

        LinearLayout sniffRow1 = new LinearLayout(activity);
        sniffRow1.setOrientation(LinearLayout.HORIZONTAL);
        addTopMargin(sniffRow1, dp(16));

        Button bSniffOn = OemUiFactory.createSecondaryButton(activity, "开 CAN 侦测");
        bSniffOn.setOnClickListener(v -> bleMgr.sendFeatureCommand("SNIFF:1"));
        addWeightBtn(sniffRow1, bSniffOn, false);

        Button bSniffOff = OemUiFactory.createSecondaryButton(activity, "关 CAN 侦测");
        bSniffOff.setOnClickListener(v -> bleMgr.sendFeatureCommand("SNIFF:0"));
        addWeightBtn(sniffRow1, bSniffOff, true);
        card.addView(sniffRow1);

        LinearLayout sniffRow2 = new LinearLayout(activity);
        sniffRow2.setOrientation(LinearLayout.HORIZONTAL);
        addTopMargin(sniffRow2, dp(12));

        Button bRssi = OemUiFactory.createSecondaryButton(activity, "开 RSSI 侦测");
        bRssi.setOnClickListener(v -> bleMgr.sendFeatureCommand("RSSI_DET:1"));
        addWeightBtn(sniffRow2, bRssi, false);

        Button bTx = OemUiFactory.createOutlineButton(
                activity, "受控发帧 / 写锁", palette.warnText, palette.warnSoft, palette);
        bTx.setOnClickListener(v -> openControlledTxDialog());
        addWeightBtn(sniffRow2, bTx, true);
        card.addView(sniffRow2);

        // Maintenance & Rescue (2 clean rows)
        LinearLayout rescRow1 = new LinearLayout(activity);
        rescRow1.setOrientation(LinearLayout.HORIZONTAL);
        addTopMargin(rescRow1, dp(14));

        Button bConfirm = OemUiFactory.createOutlineButton(activity, "确认 OTA", palette.ok, palette.okSoft, palette);
        bConfirm.setOnClickListener(v -> bleMgr.sendFeatureCommand("CONFIRM_OTA"));
        addWeightBtn(rescRow1, bConfirm, false);

        Button bRollback = OemUiFactory.createOutlineButton(
                activity, "回滚上一版", palette.warnText, palette.warnSoft, palette);
        bRollback.setOnClickListener(v -> confirmAction("回滚到上一版 OTA 固件？",
                "设备将在 app0/app1 间切回上一稳定槽位并自动重启。", true,
                () -> bleMgr.sendFeatureCommand("ROLLBACK")));
        addWeightBtn(rescRow1, bRollback, false);

        Button bReboot = OemUiFactory.createSecondaryButton(activity, "重启设备");
        bReboot.setOnClickListener(v -> confirmAction("重启 JimuOBD 设备？",
                "重启后恢复默认 LISTEN_ONLY 安全态。", false,
                () -> bleMgr.sendFeatureCommand("REBOOT")));
        addWeightBtn(rescRow1, bReboot, true);
        card.addView(rescRow1);

        LinearLayout rescRow2 = new LinearLayout(activity);
        rescRow2.setOrientation(LinearLayout.HORIZONTAL);
        addTopMargin(rescRow2, dp(12));

        Button bFacCfg = OemUiFactory.createOutlineButton(
                activity, "重置出厂配置", palette.warnText, palette.warnSoft, palette);
        bFacCfg.setOnClickListener(v -> confirmAction("仅恢复出厂默认配置？",
                "将重置为出厂默认密码（见发货标签/卡片）与全关安全开关，保留固件与抓包文件。", true,
                () -> bleMgr.sendFeatureCommand("FACTORY_CFG")));
        addWeightBtn(rescRow2, bFacCfg, false);

        Button bFacFw = OemUiFactory.createOutlineButton(
                activity, "切回出厂黄金固件", palette.dangerText, palette.dangerSoft, palette);
        bFacFw.setOnClickListener(v -> confirmAction("切回只读 Factory 黄金固件？",
                "将强切回只读 factory 初始固件并拉起救援热点（保留抓包文件）。", true,
                () -> bleMgr.sendFeatureCommand("FACTORY_FW")));
        addWeightBtn(rescRow2, bFacFw, true);
        card.addView(rescRow2);

        // Live event / CAN log box
        LinearLayout logHead = new LinearLayout(activity);
        logHead.setOrientation(LinearLayout.HORIZONTAL);
        logHead.setGravity(Gravity.CENTER_VERTICAL);
        addTopMargin(logHead, dp(18));
        logHead.addView(OemUiFactory.createText(activity, "实时回执与 CAN 报文日志", 24, palette.textPrimary, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button bClr = OemUiFactory.createSecondaryButton(activity, "清空日志");
        bClr.setOnClickListener(v -> { bleMgr.clearLogs(); renderLogs(); });
        logHead.addView(bClr, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(58)));
        card.addView(logHead);

        ScrollView logScroll = new ScrollView(activity);
        logScroll.setBackground(palette.roundRect(palette.logBg, palette.border, dp(1), palette.radiusCommon));
        logScroll.setScrollbarFadingEnabled(false);
        LinearLayout.LayoutParams lsLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(220));
        lsLp.topMargin = dp(10);
        tvLogBox = OemUiFactory.createText(activity, "等待蓝牙事件...", 22, palette.textSecondary, false);
        tvLogBox.setTypeface(Typeface.MONOSPACE);
        tvLogBox.setPadding(dp(16), dp(14), dp(16), dp(14));
        tvLogBox.setLineSpacing(0f, 1.18f);
        logScroll.addView(tvLogBox);
        card.addView(logScroll, lsLp);
        return card;
    }

    // -------- State rendering --------

    private void syncAllFromManager() {
        suppressSwitch = true;
        try {
            if (swAutoConn != null) swAutoConn.setChecked(prefs.isObdAutoConnect());
            if (swAutoTele != null) swAutoTele.setChecked(prefs.isObdAutoTelemetry());
        } finally {
            suppressSwitch = false;
        }
        renderState(bleMgr.getState(), bleMgr.getStateDetail());
        renderStatus(bleMgr.getLastSysStatus(), bleMgr.getLastWifiStatus());
        renderTelemetry(bleMgr.getLastTelemetry());
        renderOta(bleMgr.getLastOtaProgress());
        renderLogs();
    }

    private void renderState(JimuObdBleManager.ConnState st, String detail) {
        String savedMac = prefs.getObdBleMac();
        String savedName = prefs.getObdBleName();
        if (tvPairedInfo != null) {
            if (savedMac.isEmpty()) {
                tvPairedInfo.setText("尚未配对设备 · 纯本地 BLE 5.0 直连（零联网权限）");
            } else {
                tvPairedInfo.setText("已配对：" + (savedName.isEmpty() ? savedMac : savedName)
                        + " [" + savedMac + "] · 纯本地 BLE 5.0 直连");
            }
        }

        int dotColor = palette.textMuted;
        String label = "未连接";
        boolean connected = false;
        if (st == JimuObdBleManager.ConnState.SCANNING) {
            dotColor = palette.accent;
            label = "扫描中";
        } else if (st == JimuObdBleManager.ConnState.CONNECTING || st == JimuObdBleManager.ConnState.AUTHENTICATING) {
            dotColor = palette.warn;
            label = detail.isEmpty() ? "连接中" : detail;
        } else if (st == JimuObdBleManager.ConnState.READY) {
            connected = true;
            dotColor = bleMgr.isSessionAuthed() ? palette.ok : palette.warn;
            label = bleMgr.isSessionAuthed() ? ("已就绪 · MTU " + bleMgr.getNegotiatedMtu()) : "已连(未鉴权)";
        } else if (st == JimuObdBleManager.ConnState.OTA_RUNNING) {
            connected = true;
            dotColor = palette.accent;
            label = "BLE OTA 写入中";
        }
        OemUiFactory.styleStatusChip(tvConnBadge, label, dotColor, palette);

        if (btnConnectToggle != null) {
            if (connected || st == JimuObdBleManager.ConnState.CONNECTING
                    || st == JimuObdBleManager.ConnState.AUTHENTICATING) {
                btnConnectToggle.setText("断开连接");
                btnConnectToggle.setTextColor(Color.WHITE);
                btnConnectToggle.setBackgroundResource(com.uestcit.jimu.oemui.R.drawable.oem_bg_btn_danger);
            } else {
                btnConnectToggle.setText(savedMac.isEmpty() ? "连接设备" : "一键重连");
                btnConnectToggle.setTextColor(palette.btnPrimaryText);
                btnConnectToggle.setBackgroundResource(com.uestcit.jimu.oemui.R.drawable.oem_bg_btn_primary);
            }
        }
    }

    private void renderStatus(JimuObdProtocol.SysStatus sys, JimuObdProtocol.WifiStatus wifi) {
        if (sys != null) {
            OemUiFactory.styleStatusChip(chipFw, "固件 v" + sys.version + " (" + sys.slot + ")",
                    sys.rescueMode ? palette.danger : palette.ok, palette);
            boolean norm = "NORMAL".equalsIgnoreCase(sys.canMode);
            OemUiFactory.styleStatusChip(chipCanMode, "CAN: " + (norm ? "NORMAL(可发)" : "LISTEN_ONLY"),
                    norm ? palette.warn : palette.ok, palette);
            OemUiFactory.styleStatusChip(chipCounters, "RX:" + sys.rxTotal + " TX:" + sys.txTotal
                    + (sys.capturing ? " ●录盘" : ""), sys.capturing ? palette.ok : palette.accent, palette);
            OemUiFactory.styleStatusChip(chipRssi, "RSSI: " + (sys.rssi != 0 ? (sys.rssi + " dBm") : "--"),
                    palette.textMuted, palette);
        } else {
            OemUiFactory.styleStatusChip(chipFw, "固件: --", palette.textMuted, palette);
            OemUiFactory.styleStatusChip(chipCanMode, "CAN: --", palette.textMuted, palette);
            OemUiFactory.styleStatusChip(chipCounters, "RX/TX: --", palette.textMuted, palette);
            OemUiFactory.styleStatusChip(chipRssi, "RSSI: --", palette.textMuted, palette);
        }

        if (wifi != null && wifi.isActive()) {
            String ipShow = !wifi.ip.isEmpty() ? wifi.ip : (!wifi.apIp.isEmpty() ? wifi.apIp : wifi.staIp);
            OemUiFactory.styleStatusChip(chipWifi, "Wi-Fi: " + wifi.mode + " " + ipShow, palette.accent, palette);
            if (tvWifiDetail != null) {
                tvWifiDetail.setText("模式=" + wifi.mode
                        + " · SSID=" + wifi.ssid
                        + " · IP=http://" + (ipShow.isEmpty() ? "192.168.4.1" : ipShow)
                        + (wifi.apAuthMode.isEmpty() ? "" : (" · " + wifi.apAuthMode))
                        + " · 空闲剩余 " + wifi.ttlSec + "s");
            }
        } else {
            OemUiFactory.styleStatusChip(chipWifi, "Wi-Fi: OFF", palette.textMuted, palette);
            if (tvWifiDetail != null) {
                tvWifiDetail.setText("Wi-Fi 当前关闭（待机省电）；点下方按钮通过蓝牙瞬时唤起 192.168.4.1 后台");
            }
        }
    }

    private void renderTelemetry(JimuObdProtocol.TelemetryReading r) {
        if (tvTeleRpm == null) return;
        tvTeleRpm.setText(r != null && Float.isFinite(r.rpm) ? String.valueOf(Math.round(r.rpm)) : "--");
        tvTeleSpeed.setText(r != null && Float.isFinite(r.speedKmh) ? (Math.round(r.speedKmh) + " km/h") : "--");
        tvTeleCoolant.setText(r != null && Float.isFinite(r.coolantC) ? (Math.round(r.coolantC) + " ℃") : "--");
        tvTeleThrottle.setText(r != null && Float.isFinite(r.throttlePct) ? (Math.round(r.throttlePct) + " %") : "--");
        tvTeleOil.setText(r != null && Float.isFinite(r.oilTempC) ? (Math.round(r.oilTempC) + " ℃") : "--");
        tvTeleVolt.setText(r != null && Float.isFinite(r.voltageV)
                ? String.format(Locale.ROOT, "%.2f V", r.voltageV) : "--");
    }

    private void renderOta(JimuObdBleManager.OtaProgress p) {
        if (p == null || otaProgressBar == null || tvOtaStatus == null) return;
        otaProgressBar.setProgress(Math.max(0, Math.min(100, p.percent)));
        if (btnAbortOta != null) btnAbortOta.setEnabled(p.running);
        if (p.running) {
            String spd = p.speedKBps > 0.05f ? String.format(Locale.ROOT, " · %.1f KB/s", p.speedKBps) : "";
            tvOtaStatus.setTextColor(palette.accent);
            tvOtaStatus.setText(p.stage + " · " + p.percent + "%" + spd + " · 重传:" + p.retries);
        } else if (p.finished) {
            tvOtaStatus.setTextColor(p.ok ? palette.ok : palette.danger);
            tvOtaStatus.setText(p.ok ? ("✅ " + p.stage) : ("❌ " + p.stage + ": " + p.error));
        }
    }

    private void renderLogs() {
        if (tvLogBox == null) return;
        List<String> lines = bleMgr.getLogsSnapshot();
        if (lines.isEmpty()) {
            tvLogBox.setText("等待蓝牙事件...");
            return;
        }
        StringBuilder sb = new StringBuilder();
        int lim = Math.min(lines.size(), 80);
        for (int i = 0; i < lim; i++) {
            if (i > 0) sb.append('\n');
            sb.append(lines.get(i));
        }
        tvLogBox.setText(sb.toString());
    }

    // -------- OEM Dialog flows (9 dialogs via OemDialog) --------

    private void startScanWithPermCheck() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            boolean fine = activity.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                    == PackageManager.PERMISSION_GRANTED;
            boolean coarse = activity.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                    == PackageManager.PERMISSION_GRANTED;
            if (!fine && !coarse) {
                activity.requestPermissions(new String[]{
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                }, REQ_CODE_BLE_PERMS);
                return;
            }
        }
        openScanDialog();
    }

    private void openScanDialog() {
        dismissDialog();
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);

        scanHeaderText = OemUiFactory.createText(activity,
                "正在搜索附近的 JimuOBD 设备（请确认硬件已通电蓝灯呼吸）...", 24, palette.textSecondary, false);
        box.addView(scanHeaderText);

        ScrollView sv = new ScrollView(activity);
        sv.setScrollbarFadingEnabled(false);
        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(320));
        svLp.topMargin = dp(16);
        scanListContainer = new LinearLayout(activity);
        scanListContainer.setOrientation(LinearLayout.VERTICAL);
        sv.addView(scanListContainer);
        box.addView(sv, svLp);

        activeDialog = OemDialog.builder(activity)
                .wide()
                .title("扫描配对 JimuOBD")
                .content(box)
                .neutral("重新扫描", true, d -> bleMgr.startScan())
                .negative("关闭", d -> bleMgr.stopScan())
                .onDismiss(d -> {
                    bleMgr.stopScan();
                    scanListContainer = null;
                    scanHeaderText = null;
                    if (activeDialog == d) activeDialog = null;
                })
                .show();

        bleMgr.startScan();
    }

    private void renderScanDialogList(List<JimuObdBleManager.ScannedDevice> devices, boolean scanning) {
        if (scanListContainer == null || scanHeaderText == null) return;
        scanHeaderText.setText(scanning
                ? ("扫描中… 已发现 " + devices.size() + " 台 JimuOBD（点击设备输入 8 位 PIN 配对）")
                : ("扫描完成，共发现 " + devices.size() + " 台设备（若未搜到请检查定位开关或手动输入 MAC）"));
        scanListContainer.removeAllViews();
        if (devices.isEmpty()) {
            TextView empty = OemUiFactory.createText(activity,
                    scanning ? "等待广播..." : "暂未发现 JimuOBD 广播", 24, palette.textMuted, false);
            empty.setPadding(dp(8), dp(36), dp(8), dp(36));
            empty.setGravity(Gravity.CENTER);
            scanListContainer.addView(empty, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return;
        }
        for (JimuObdBleManager.ScannedDevice d : devices) {
            LinearLayout item = OemDialog.createDialogRow(
                    activity, d.name, d.mac + "  ·  点击输入 8 位设备密码配对",
                    d.rssi + " dBm", palette.accent);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(12);
            item.setOnClickListener(v -> {
                bleMgr.stopScan();
                openPairPinDialog(d.mac, d.name);
            });
            scanListContainer.addView(item, lp);
        }
    }

    private void openPairPinDialog(String mac, String name) {
        dismissDialog();
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(OemUiFactory.createText(activity, "设备：" + name + " (" + mac + ")", 26, palette.textPrimary, true));
        TextView tip = OemUiFactory.createText(activity,
                "请输入随设备发货附带的 8 位纯数字密码（Wi-Fi 热点 / 后台 / BLE 共用）。",
                22, palette.textSecondary, false);
        tip.setPadding(0, dp(8), 0, dp(16));
        box.addView(tip);

        EditText etPin = OemDialog.createEditText(activity, "输入 8 位纯数字密码", "", InputType.TYPE_CLASS_NUMBER);
        box.addView(etPin, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        activeDialog = OemDialog.builder(activity)
                .title("确认配对并鉴权")
                .content(box)
                .negative("取消", null)
                .positive("配对并连接", true, d -> {
                    String pin = etPin.getText().toString().trim();
                    if (pin.isEmpty()) {
                        toast("请输入 8 位设备密码");
                        return;
                    }
                    d.dismiss();
                    bleMgr.connect(mac, name, pin, true);
                    syncAllFromManager();
                })
                .onDismiss(d -> { if (activeDialog == d) activeDialog = null; })
                .show();
    }

    private void openManualMacDialog() {
        dismissDialog();
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);

        box.addView(OemDialog.createFieldLabel(activity, "蓝牙 MAC 地址"));
        EditText etMac = OemDialog.createEditText(activity, "例如 1C:29:04:2B:B8:B6",
                prefs.getObdBleMac(), InputType.TYPE_CLASS_TEXT);
        box.addView(etMac);

        box.addView(OemDialog.createFieldLabel(activity, "设备名称（可选）"));
        EditText etName = OemDialog.createEditText(activity, "如 JimuOBD-B8B5",
                prefs.getObdBleName(), InputType.TYPE_CLASS_TEXT);
        box.addView(etName);

        box.addView(OemDialog.createFieldLabel(activity, "8 位纯数字设备密码"));
        EditText etPin = OemDialog.createEditText(activity, "见发货标签/卡片",
                prefs.getObdBlePin(), InputType.TYPE_CLASS_NUMBER);
        box.addView(etPin);

        activeDialog = OemDialog.builder(activity)
                .wide()
                .title("手动输入 JimuOBD MAC 直连")
                .content(box)
                .negative("取消", null)
                .positive("保存并连接", true, d -> {
                    String mac = JimuObdProtocol.normalizeMac(etMac.getText().toString());
                    if (mac.isEmpty()) {
                        toast("MAC 地址格式无效");
                        return;
                    }
                    String name = etName.getText().toString().trim();
                    String pin = etPin.getText().toString().trim();
                    if (pin.isEmpty()) {
                        toast("请输入 8 位设备密码");
                        return;
                    }
                    d.dismiss();
                    bleMgr.connect(mac, name, pin, true);
                    syncAllFromManager();
                })
                .onDismiss(d -> { if (activeDialog == d) activeDialog = null; })
                .show();
    }

    private void toggleConnect() {
        JimuObdBleManager.ConnState st = bleMgr.getState();
        if (st == JimuObdBleManager.ConnState.READY
                || st == JimuObdBleManager.ConnState.CONNECTING
                || st == JimuObdBleManager.ConnState.AUTHENTICATING) {
            bleMgr.disconnect(true);
            return;
        }
        String mac = prefs.getObdBleMac();
        if (!JimuObdProtocol.isValidMac(mac)) {
            startScanWithPermCheck();
            return;
        }
        bleMgr.connect(mac, prefs.getObdBleName(), prefs.getObdBlePin(), false);
    }

    private void openChangePinDialog() {
        dismissDialog();
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(OemDialog.createFieldLabel(activity, "8 位纯数字连接密码（与热点密码一致）"));
        EditText et = OemDialog.createEditText(activity, "输入 8 位纯数字密码",
                prefs.getObdBlePin(), InputType.TYPE_CLASS_NUMBER);
        box.addView(et);

        activeDialog = OemDialog.builder(activity)
                .title("更新连接 PIN 并重新鉴权")
                .content(box)
                .negative("取消", null)
                .positive("确认并鉴权", true, d -> {
                    String pin = et.getText().toString().trim();
                    if (pin.isEmpty()) {
                        toast("请输入 8 位设备密码");
                        return;
                    }
                    d.dismiss();
                    bleMgr.reAuthenticate(pin);
                })
                .onDismiss(d -> { if (activeDialog == d) activeDialog = null; })
                .show();
    }

    private void openCustomMarkDialog() {
        dismissDialog();
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(OemDialog.createFieldLabel(activity, "事件标签名称"));
        EditText et = OemDialog.createEditText(activity, "如 急加速 / 挂R档 / 关天窗",
                "", InputType.TYPE_CLASS_TEXT);
        box.addView(et);

        activeDialog = OemDialog.builder(activity)
                .title("写入自定义抓包事件标签")
                .content(box)
                .negative("取消", null)
                .positive("立即打标", true, d -> {
                    String txt = et.getText().toString().trim();
                    if (txt.isEmpty()) {
                        toast("请输入事件标签");
                        return;
                    }
                    d.dismiss();
                    bleMgr.sendFeatureCommand("MARK:" + txt);
                })
                .onDismiss(d -> { if (activeDialog == d) activeDialog = null; })
                .show();
    }

    private void openLocalOtaPickerDialog() {
        dismissDialog();
        List<File> found = scanLocalFirmwareFiles();
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(OemUiFactory.createText(activity,
                "已扫描 /sdcard/Download 与 /sdcard/JimuOBD 下的 .jota / .bin 固件：",
                24, palette.textSecondary, false));

        if (found.isEmpty()) {
            TextView empty = OemUiFactory.createText(activity,
                    "暂未发现本地固件文件；可将 jimu-obd-vX.Y.Z.jota 拷贝到车机 Download 目录或点击下方浏览文件。",
                    24, palette.warnText, false);
            empty.setPadding(0, dp(24), 0, dp(12));
            box.addView(empty);
        } else {
            ScrollView sv = new ScrollView(activity);
            sv.setScrollbarFadingEnabled(false);
            LinearLayout list = new LinearLayout(activity);
            list.setOrientation(LinearLayout.VERTICAL);
            for (File f : found) {
                LinearLayout row = OemDialog.createDialogRow(
                        activity, f.getName(), f.getParent(), (f.length() / 1024L) + " KB", palette.accent);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.bottomMargin = dp(12);
                row.setOnClickListener(v -> readFileAndConfirmOta(f));
                list.addView(row, lp);
            }
            sv.addView(list);
            LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(300));
            svLp.topMargin = dp(14);
            box.addView(sv, svLp);
        }

        activeDialog = OemDialog.builder(activity)
                .wide()
                .title("选择本地固件执行 BLE OTA v2")
                .content(box)
                .neutral("浏览系统文件...", d -> launchSystemFilePicker())
                .negative("取消", null)
                .onDismiss(d -> { if (activeDialog == d) activeDialog = null; })
                .show();
    }

    private void launchSystemFilePicker() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            activity.startActivityForResult(i, REQ_CODE_PICK_OTA);
        } catch (Throwable t) {
            toast("车机系统未提供文件选择器，请把 .jota 放到 /sdcard/Download/");
        }
    }

    private void readFileAndConfirmOta(File file) {
        try {
            if (file.length() <= 32 || file.length() > MAX_OTA_FILE_BYTES) {
                toast("文件大小异常（须 32B ~ 4MB）");
                return;
            }
            byte[] data = readAllBytes(new FileInputStream(file));
            confirmAndStartBleOta(data, file.getName());
        } catch (Throwable t) {
            toast("读取固件失败: " + t.getMessage());
        }
    }

    private void readUriAndConfirmOta(Uri uri, String name) {
        try {
            InputStream is = activity.getContentResolver().openInputStream(uri);
            if (is == null) {
                toast("无法打开所选文件");
                return;
            }
            byte[] data = readAllBytes(is);
            confirmAndStartBleOta(data, name);
        } catch (Throwable t) {
            toast("读取文件失败: " + t.getMessage());
        }
    }

    private void confirmAndStartBleOta(byte[] bytes, String name) {
        JimuObdProtocol.OtaPackage pkg;
        try {
            pkg = JimuObdProtocol.OtaPackage.parse(bytes);
        } catch (Throwable t) {
            toast("固件包校验失败: " + t.getMessage());
            return;
        }
        confirmAction("确认纯蓝牙 BLE OTA v2 刷机？",
                "文件：" + name
                        + "\n格式：" + pkg.mode
                        + "（传输 " + (pkg.payload.length / 1024) + " KB / 原始 " + (pkg.rawSize / 1024) + " KB）"
                        + "\nSHA-256：" + pkg.rawSha256.substring(0, 16) + "..."
                        + "\n升级期间设备将自动关闭 Wi-Fi 并在校验通过后重启切槽。",
                true,
                () -> bleMgr.startBleOta(bytes, name));
    }

    private void openCloudOtaTriggerDialog() {
        dismissDialog();
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(OemUiFactory.createText(activity,
                "通过蓝牙发送 OTA_URL 指令，由 ESP32-S3 连接已预设的 STA Wi-Fi 自行拉取阿里云 OSS 签名固件（车机本身不联网）：",
                24, palette.textSecondary, false));

        box.addView(OemDialog.createFieldLabel(activity, "固件清单或签名直链 URL"));
        EditText etUrl = OemDialog.createEditText(activity, "https://...",
                prefs.getObdOtaUrl(), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        box.addView(etUrl);

        activeDialog = OemDialog.builder(activity)
                .wide()
                .title("蓝牙触发设备云端 OTA")
                .content(box)
                .negative("取消", null)
                .positive("下发 OTA_URL", true, d -> {
                    String u = etUrl.getText().toString().trim();
                    if (!u.startsWith("http://") && !u.startsWith("https://")) {
                        toast("请输入有效的 http/https 地址");
                        return;
                    }
                    d.dismiss();
                    prefs.setObdOtaUrl(u);
                    bleMgr.sendWifiCommand("OTA_URL:" + u);
                    toast("已通过蓝牙通知 ESP32 拉取云端更新");
                })
                .onDismiss(d -> { if (activeDialog == d) activeDialog = null; })
                .show();
    }

    private void openControlledTxDialog() {
        dismissDialog();
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(OemDialog.createWarnBanner(activity,
                "⚠ 安全警告：冷启动默认锁定 LISTEN_ONLY。仅建议在停车安全场地做标准 OBD-II 探测（如 7DF#02010C0000000000 查转速）；写锁 5 分钟后自动重锁。"));

        LinearLayout gateRow = new LinearLayout(activity);
        gateRow.setOrientation(LinearLayout.HORIZONTAL);
        addTopMargin(gateRow, dp(16));

        Button bUnlock = OemUiFactory.createOutlineButton(
                activity, "解锁写锁 (切 NORMAL)", palette.warnText, palette.warnSoft, palette);
        bUnlock.setOnClickListener(v -> {
            bleMgr.sendFeatureCommand("WRITE_CFG:1");
            bleMgr.sendFeatureCommand("WRITE_GATE:1");
            toast("已下发解锁写锁指令（5 分钟自动重锁）");
        });
        addWeightBtn(gateRow, bUnlock, false);

        Button bLock = OemUiFactory.createOutlineButton(
                activity, "立即锁定只听", palette.ok, palette.okSoft, palette);
        bLock.setOnClickListener(v -> {
            bleMgr.sendFeatureCommand("WRITE_GATE:0");
            toast("已锁定回 LISTEN_ONLY");
        });
        addWeightBtn(gateRow, bLock, true);
        box.addView(gateRow);

        box.addView(OemDialog.createFieldLabel(activity, "CAN 探测帧（格式 ID#HEXDATA）"));
        EditText etFrame = OemDialog.createEditText(activity, "例如 7DF#02010C0000000000",
                "7DF#02010C0000000000", InputType.TYPE_CLASS_TEXT);
        box.addView(etFrame);

        activeDialog = OemDialog.builder(activity)
                .wide()
                .title("受控 CAN 写锁与单帧探测")
                .content(box)
                .negative("关闭", null)
                .positiveDanger("发送单帧 CAN", true, d -> {
                    String f = etFrame.getText().toString().trim();
                    if (f.isEmpty()) {
                        toast("请输入有效的 CAN 帧");
                        return;
                    }
                    bleMgr.sendCanTx(f);
                    toast("已发送单帧：" + f);
                })
                .onDismiss(d -> { if (activeDialog == d) activeDialog = null; })
                .show();
    }

    private List<File> scanLocalFirmwareFiles() {
        List<File> out = new ArrayList<>();
        File ext = Environment.getExternalStorageDirectory();
        File[] dirs = {
                new File(ext, "Download"),
                new File(ext, "JimuOBD"),
                ext
        };
        for (File d : dirs) {
            if (d == null || !d.isDirectory()) continue;
            File[] files = d.listFiles();
            if (files == null) continue;
            for (File f : files) {
                if (!f.isFile()) continue;
                String lower = f.getName().toLowerCase(Locale.ROOT);
                if ((lower.endsWith(".jota") || lower.endsWith(".bin"))
                        && !lower.endsWith(".merged.bin")
                        && f.length() > 32 && f.length() <= MAX_OTA_FILE_BYTES) {
                    if (!out.contains(f)) out.add(f);
                }
            }
        }
        Collections.sort(out, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        return out;
    }

    private static byte[] readAllBytes(InputStream is) throws Exception {
        try (InputStream in = is) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            int total = 0;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > MAX_OTA_FILE_BYTES) {
                    throw new IllegalArgumentException("文件超过 4MB 上限");
                }
                bos.write(buf, 0, n);
            }
            return bos.toByteArray();
        }
    }

    // -------- UI helper methods --------

    private void confirmAction(String title, String message, boolean danger, Runnable onConfirm) {
        dismissDialog();
        OemDialog.Builder b = OemDialog.builder(activity)
                .title(title)
                .message(message)
                .negative("取消", null)
                .onDismiss(d -> { if (activeDialog == d) activeDialog = null; });
        if (danger) {
            b.positiveDanger("确认执行", d -> onConfirm.run());
        } else {
            b.positive("确认执行", d -> onConfirm.run());
        }
        activeDialog = b.show();
    }

    void dismissDialog() {
        if (activeDialog != null) {
            try { activeDialog.dismiss(); } catch (Throwable ignored) {}
            activeDialog = null;
        }
    }

    private TextView addChip(LinearLayout parent, String text, boolean last) {
        TextView tv = OemUiFactory.createStatusChip(activity, text, palette);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (!last) lp.rightMargin = dp(12);
        parent.addView(tv, lp);
        return tv;
    }

    private interface BoolCb { void onChange(boolean checked); }

    private Switch addInlineSwitch(LinearLayout parent, String label, boolean last, BoolCb cb) {
        LinearLayout cell = new LinearLayout(activity);
        cell.setOrientation(LinearLayout.HORIZONTAL);
        cell.setGravity(Gravity.CENTER_VERTICAL);
        cell.setMinimumHeight(dp(72));
        cell.setPadding(dp(8), dp(8), dp(8), dp(8));

        TextView lbl = OemUiFactory.createText(activity, label, 24, palette.textPrimary, false);
        LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lLp.rightMargin = dp(14);
        cell.addView(lbl, lLp);

        Switch sw = OemUiFactory.createSwitch(activity);
        sw.setOnCheckedChangeListener((b, c) -> {
            if (!suppressSwitch) cb.onChange(c);
        });
        cell.addView(sw);
        cell.setClickable(true);
        cell.setOnClickListener(v -> sw.toggle());

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (!last) lp.rightMargin = dp(24);
        parent.addView(cell, lp);
        return sw;
    }

    private void addWeightBtn(LinearLayout row, Button b, boolean last) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(64), 1f);
        if (!last) lp.rightMargin = dp(12);
        row.addView(b, lp);
    }

    private void addTopMargin(View v, int topPx) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = topPx;
        v.setLayoutParams(lp);
    }

    private int dp(int v) {
        return palette.dp(v);
    }

    private void toast(String msg) {
        OemToast.showShort(activity, msg);
    }
}
