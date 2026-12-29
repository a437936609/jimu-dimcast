package com.uestcit.jimu.dimcast.ble;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanFilter;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelUuid;
import android.os.SystemClock;
import com.ecarx.log.LogUtils;
import com.uestcit.jimu.dimcast.bridge.DimVehicleObserver;
import com.uestcit.jimu.dimcast.data.DimPreferences;
import com.uestcit.jimu.dimcast.signal.SignalSource;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Pure-Java BLE GATT controller and production BLE OTA v2 engine for {@code JimuOBD}
 * tuned for Lynk & Co 820A (Android 9 / SDK 28).
 * <p>
 * Architecture guarantees:
 * <ul>
 *   <li>Zero {@code INTERNET} permission — strictly local BLE communication.</li>
 *   <li>Single serialized background worker ({@code JimuObdBle}) owns all GATT calls to avoid
 *       Android 9 Fluoride stack concurrent-write drops and {@code GATT 133} races.</li>
 *   <li>Feeds decoded OBD telemetry into {@link DimVehicleObserver#ingestExternalSamples} and
 *       immediately invalidates {@link SignalSource#BLE_GATT} (fail-closed) on any disconnect.</li>
 *   <li>Implements BLE OTA v2 ({@code .jota} Zlib / raw {@code .bin}, 4KB CRC-32 block NAK
 *       retransmit, hardware-paced {@code WRITE_TYPE_NO_RESPONSE}, and 120s disconnect resume).</li>
 * </ul>
 */
@SuppressWarnings({"MissingPermission", "deprecation"})
public final class JimuObdBleManager {
    private static final String TAG = "JimuObdBle";
    private static final int MAX_LOG_LINES = 120;
    private static final long SCAN_TIMEOUT_MS = 12_000L;
    private static final long[] RECONNECT_BACKOFF_MS = {3_000L, 6_000L, 12_000L, 30_000L};

    public enum ConnState {
        DISCONNECTED,
        SCANNING,
        CONNECTING,
        AUTHENTICATING,
        READY,
        OTA_RUNNING
    }

    public static final class ScannedDevice {
        public final String mac;
        public final String name;
        public final int rssi;

        public ScannedDevice(String mac, String name, int rssi) {
            this.mac = mac;
            this.name = (name == null || name.isEmpty()) ? mac : name;
            this.rssi = rssi;
        }
    }

    public static final class OtaProgress {
        public final boolean running;
        public final int percent;
        public final int bytesSent;
        public final int totalBytes;
        public final float speedKBps;
        public final int retries;
        public final String stage;
        public final boolean finished;
        public final boolean ok;
        public final String error;

        public OtaProgress(boolean running, int percent, int bytesSent, int totalBytes,
                           float speedKBps, int retries, String stage,
                           boolean finished, boolean ok, String error) {
            this.running = running;
            this.percent = percent;
            this.bytesSent = bytesSent;
            this.totalBytes = totalBytes;
            this.speedKBps = speedKBps;
            this.retries = retries;
            this.stage = stage == null ? "" : stage;
            this.finished = finished;
            this.ok = ok;
            this.error = error == null ? "" : error;
        }
    }

    public interface Listener {
        void onStateChanged(ConnState state, String detail);
        default void onStatusUpdated(JimuObdProtocol.SysStatus sys, JimuObdProtocol.WifiStatus wifi) {}
        default void onTelemetryUpdated(JimuObdProtocol.TelemetryReading reading) {}
        default void onLogAppended(String line) {}
        default void onOtaProgress(OtaProgress progress) {}
        default void onScanResults(List<ScannedDevice> devices, boolean scanning) {}
    }

    private static volatile JimuObdBleManager sInstance;

    public static JimuObdBleManager get(Context context) {
        if (sInstance == null) {
            synchronized (JimuObdBleManager.class) {
                if (sInstance == null) {
                    sInstance = new JimuObdBleManager(context.getApplicationContext());
                }
            }
        }
        return sInstance;
    }

    private final Context appContext;
    private final DimPreferences prefs;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService gattExec = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "JimuObdBle");
        t.setDaemon(true);
        return t;
    });
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();

    private final Object logLock = new Object();
    private final ArrayDeque<String> logLines = new ArrayDeque<>(MAX_LOG_LINES + 4);
    private final SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm:ss", Locale.ROOT);

    private volatile ConnState state = ConnState.DISCONNECTED;
    private volatile String stateDetail = "未连接";
    private volatile String activeMac = "";
    private volatile String activeName = "";
    private volatile String activePin = "";
    private volatile boolean sessionAuthed = false;
    private volatile boolean manualDisconnect = false;
    private volatile boolean otaInProgress = false;
    private volatile int negotiatedMtu = 23;
    private volatile int reconnectAttempts = 0;

    private volatile JimuObdProtocol.SysStatus lastSysStatus;
    private volatile JimuObdProtocol.WifiStatus lastWifiStatus;
    private volatile JimuObdProtocol.TelemetryReading lastTelemetry;
    private volatile OtaProgress lastOtaProgress = new OtaProgress(false, 0, 0, 0, 0f, 0, "", false, false, "");

    // Active GATT handles (accessed strictly under gattExec + callback latches)
    private volatile BluetoothGatt gatt;
    private volatile BluetoothGattCharacteristic chrAuth;
    private volatile BluetoothGattCharacteristic chrWifiCtrl;
    private volatile BluetoothGattCharacteristic chrSysStatus;
    private volatile BluetoothGattCharacteristic chrFeatCtrl;
    private volatile BluetoothGattCharacteristic chrCanRx;
    private volatile BluetoothGattCharacteristic chrCanTx;
    private volatile BluetoothGattCharacteristic chrTelemetry;
    private volatile BluetoothGattCharacteristic chrOtaCtrl;
    private volatile BluetoothGattCharacteristic chrOtaData;

    private final AtomicBoolean gattConnected = new AtomicBoolean(false);
    private final AtomicBoolean otaCancelFlag = new AtomicBoolean(false);

    private volatile CountDownLatch connectLatch;
    private volatile CountDownLatch mtuLatch;
    private volatile CountDownLatch discoverLatch;
    private volatile int discoverStatus = BluetoothGatt.GATT_FAILURE;
    private volatile CountDownLatch descLatch;
    private volatile int descStatus = BluetoothGatt.GATT_FAILURE;
    private volatile CountDownLatch writeLatch;
    private volatile int writeStatus = BluetoothGatt.GATT_FAILURE;
    private volatile CountDownLatch readLatch;
    private volatile byte[] readValue;
    private volatile int readStatus = BluetoothGatt.GATT_FAILURE;

    private final ArrayBlockingQueue<String> authReplies = new ArrayBlockingQueue<>(8);
    private final ArrayBlockingQueue<String> otaReplies = new ArrayBlockingQueue<>(16);

    // Scanner state
    private volatile boolean scanning = false;
    private final Map<String, ScannedDevice> scanMap = new LinkedHashMap<>();
    private final Runnable stopScanTimeout = this::stopScan;
    private final Runnable reconnectTask = this::attemptAutoReconnect;

    private JimuObdBleManager(Context appContext) {
        this.appContext = appContext;
        this.prefs = new DimPreferences(appContext);
    }

    public void addListener(Listener l) {
        if (l != null && !listeners.contains(l)) {
            listeners.add(l);
        }
    }

    public void removeListener(Listener l) {
        if (l != null) listeners.remove(l);
    }

    public ConnState getState() { return state; }
    public String getStateDetail() { return stateDetail; }
    public String getActiveMac() { return activeMac; }
    public String getActiveName() { return activeName; }
    public boolean isSessionAuthed() { return sessionAuthed; }
    public boolean isScanning() { return scanning; }
    public int getNegotiatedMtu() { return negotiatedMtu; }
    public JimuObdProtocol.SysStatus getLastSysStatus() { return lastSysStatus; }
    public JimuObdProtocol.WifiStatus getLastWifiStatus() { return lastWifiStatus; }
    public JimuObdProtocol.TelemetryReading getLastTelemetry() { return lastTelemetry; }
    public OtaProgress getLastOtaProgress() { return lastOtaProgress; }

    public List<String> getLogsSnapshot() {
        synchronized (logLock) {
            return new ArrayList<>(logLines);
        }
    }

    public void clearLogs() {
        synchronized (logLock) {
            logLines.clear();
        }
    }

    /** Called by DimCastService on boot/start when paired device has auto-connect enabled. */
    public void ensureAutoConnect() {
        if (otaInProgress || gattConnected.get()) return;
        if (!prefs.isObdAutoConnect()) return;
        String mac = prefs.getObdBleMac();
        if (!JimuObdProtocol.isValidMac(mac)) return;
        String name = prefs.getObdBleName();
        String pin = prefs.getObdBlePin();
        if (pin.isEmpty()) {
            appendLog("自动连接已跳过：尚未保存 8 位设备密码，请先配对输入");
            return;
        }
        manualDisconnect = false;
        connect(mac, name, pin, false);
    }

    public void startScan() {
        BluetoothAdapter adapter = getAdapter();
        if (adapter == null || !adapter.isEnabled()) {
            appendLog("扫描失败：车机蓝牙未开启或不支持 BLE");
            notifyScanResults();
            return;
        }
        BluetoothLeScanner scanner = adapter.getBluetoothLeScanner();
        if (scanner == null) {
            appendLog("扫描失败：系统未提供 BluetoothLeScanner");
            notifyScanResults();
            return;
        }
        stopScan();
        synchronized (scanMap) {
            scanMap.clear();
        }
        scanning = true;
        if (!gattConnected.get() && !otaInProgress) {
            updateState(ConnState.SCANNING, "正在扫描 JimuOBD...");
        }
        appendLog("开始扫描附近 JimuOBD 蓝牙设备（12 秒）...");
        try {
            // Do not rely solely on hardware UUID scan filter (some 820A builds drop 128-bit filters)
            ScanSettings settings = new ScanSettings.Builder()
                    .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                    .build();
            scanner.startScan(Collections.<ScanFilter>emptyList(), settings, scanCallback);
            mainHandler.removeCallbacks(stopScanTimeout);
            mainHandler.postDelayed(stopScanTimeout, SCAN_TIMEOUT_MS);
            notifyScanResults();
        } catch (Throwable t) {
            scanning = false;
            appendLog("启动 BLE 扫描异常: " + t.getMessage());
            if (!gattConnected.get() && !otaInProgress) {
                updateState(ConnState.DISCONNECTED, "扫描权限不足或蓝牙不可用");
            }
            notifyScanResults();
        }
    }

    public void stopScan() {
        mainHandler.removeCallbacks(stopScanTimeout);
        if (!scanning) return;
        scanning = false;
        BluetoothAdapter adapter = getAdapter();
        if (adapter != null && adapter.isEnabled()) {
            try {
                BluetoothLeScanner scanner = adapter.getBluetoothLeScanner();
                if (scanner != null) scanner.stopScan(scanCallback);
            } catch (Throwable ignored) {
            }
        }
        if (state == ConnState.SCANNING) {
            updateState(ConnState.DISCONNECTED, "扫描已结束");
        }
        notifyScanResults();
    }

    private final ScanCallback scanCallback = new ScanCallback() {
        @Override
        public void onScanResult(int callbackType, ScanResult result) {
            if (result == null || result.getDevice() == null) return;
            BluetoothDevice dev = result.getDevice();
            String mac = dev.getAddress();
            if (mac == null || mac.isEmpty()) return;
            String name = dev.getName();
            if ((name == null || name.isEmpty()) && result.getScanRecord() != null) {
                name = result.getScanRecord().getDeviceName();
            }
            boolean matchedUuid = false;
            if (result.getScanRecord() != null && result.getScanRecord().getServiceUuids() != null) {
                ParcelUuid want = new ParcelUuid(JimuObdProtocol.SVC_CTRL);
                for (ParcelUuid u : result.getScanRecord().getServiceUuids()) {
                    if (want.equals(u)) {
                        matchedUuid = true;
                        break;
                    }
                }
            }
            boolean matchedName = name != null && name.toLowerCase(Locale.ROOT).contains("jimuobd");
            if (!matchedUuid && !matchedName) return;

            synchronized (scanMap) {
                scanMap.put(mac, new ScannedDevice(mac, name, result.getRssi()));
            }
            notifyScanResults();
        }

        @Override
        public void onScanFailed(int errorCode) {
            scanning = false;
            appendLog("BLE 扫描失败 (code=" + errorCode + ")，请确认系统定位与蓝牙已开启或手动输入 MAC");
            if (state == ConnState.SCANNING) {
                updateState(ConnState.DISCONNECTED, "扫描失败 code=" + errorCode);
            }
            notifyScanResults();
        }
    };

    public void connect(String rawMac, String name, String pin, boolean savePairing) {
        final String mac = JimuObdProtocol.normalizeMac(rawMac);
        if (mac.isEmpty()) {
            appendLog("无效的蓝牙 MAC 地址: " + rawMac);
            return;
        }
        stopScan();
        mainHandler.removeCallbacks(reconnectTask);
        manualDisconnect = false;
        reconnectAttempts = 0;

        final String safeName = (name == null || name.trim().isEmpty()) ? ("JimuOBD (" + mac + ")") : name.trim();
        final String safePin = (pin == null) ? "" : pin.trim();
        if (safePin.isEmpty()) {
            appendLog("连接已取消：请输入 8 位设备密码");
            return;
        }

        activeMac = mac;
        activeName = safeName;
        activePin = safePin;
        if (savePairing) {
            prefs.setObdBleMac(mac);
            prefs.setObdBleName(safeName);
            prefs.setObdBlePin(safePin);
            prefs.setObdAutoConnect(true);
        }

        gattExec.execute(() -> connectAndInitBlocking(mac, safeName, safePin, false));
    }

    public void disconnect(boolean userInitiated) {
        mainHandler.removeCallbacks(reconnectTask);
        if (userInitiated) {
            manualDisconnect = true;
            otaCancelFlag.set(true);
        }
        gattExec.execute(() -> {
            closeGattQuietly();
            onLinkDropped("已断开连接", false);
        });
    }

    public void unpair() {
        prefs.clearObdPairing();
        activeMac = "";
        activeName = "";
        activePin = "";
        lastSysStatus = null;
        lastWifiStatus = null;
        lastTelemetry = null;
        disconnect(true);
        appendLog("已解除 JimuOBD 配对信息");
    }

    public void sendWifiCommand(String cmd) {
        if (cmd == null || cmd.trim().isEmpty()) return;
        final String trimmed = cmd.trim();
        gattExec.execute(() -> {
            if (!ensureReadyForCmd("Wi-Fi 指令")) return;
            if (chrWifiCtrl == null) {
                appendLog("设备缺少 WIFI_CTRL 特征");
                return;
            }
            try {
                writeCharSync(chrWifiCtrl, trimmed.getBytes(StandardCharsets.UTF_8),
                        BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);
                appendLog("WIFI -> " + trimmed);
            } catch (Throwable t) {
                appendLog("发送 Wi-Fi 指令失败: " + t.getMessage());
            }
        });
    }

    public void sendFeatureCommand(String cmd) {
        if (cmd == null || cmd.trim().isEmpty()) return;
        final String trimmed = cmd.trim();
        gattExec.execute(() -> {
            if (!ensureReadyForCmd("控制指令")) return;
            if (chrFeatCtrl == null) {
                appendLog("设备缺少 FEAT_CTRL 特征");
                return;
            }
            try {
                writeCharSync(chrFeatCtrl, trimmed.getBytes(StandardCharsets.UTF_8),
                        BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);
                appendLog("FEAT -> " + trimmed);
                if ("TELE:0".equalsIgnoreCase(trimmed)) {
                    DimVehicleObserver.invalidateExternalSource(SignalSource.BLE_GATT);
                    lastTelemetry = null;
                    notifyTelemetry(null);
                }
                Thread.sleep(150L);
                readStatusInternal();
            } catch (Throwable t) {
                appendLog("发送控制指令失败: " + t.getMessage());
            }
        });
    }

    public void sendCanTx(String asciiFrame) {
        if (asciiFrame == null || asciiFrame.trim().isEmpty()) return;
        final String trimmed = asciiFrame.trim();
        gattExec.execute(() -> {
            if (!ensureReadyForCmd("CAN 发送")) return;
            if (chrCanTx == null) {
                appendLog("设备缺少 CAN_TX 特征");
                return;
            }
            try {
                writeCharSync(chrCanTx, trimmed.getBytes(StandardCharsets.UTF_8),
                        BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);
                appendLog("CAN_TX -> " + trimmed);
            } catch (Throwable t) {
                appendLog("发送 CAN 帧失败: " + t.getMessage());
            }
        });
    }

    public void refreshStatus() {
        gattExec.execute(() -> {
            if (!gattConnected.get() || otaInProgress) return;
            readStatusInternal();
        });
    }

    public void reAuthenticate(String newPin) {
        if (newPin == null || newPin.trim().isEmpty()) return;
        final String pin = newPin.trim();
        activePin = pin;
        if (!prefs.getObdBleMac().isEmpty()) {
            prefs.setObdBlePin(pin);
        }
        gattExec.execute(() -> {
            if (!gattConnected.get() || otaInProgress) {
                String mac = activeMac.isEmpty() ? prefs.getObdBleMac() : activeMac;
                if (!mac.isEmpty()) {
                    connectAndInitBlocking(mac, activeName.isEmpty() ? prefs.getObdBleName() : activeName, pin, false);
                }
                return;
            }
            authenticateInternal(pin);
            readStatusInternal();
        });
    }

    public void abortBleOta() {
        otaCancelFlag.set(true);
        appendLog("已请求中止 BLE OTA v2...");
    }

    /**
     * Executes production BLE OTA v2 (.jota Zlib or raw .bin) on the serialized GATT executor
     * with per-4KB CRC-32 retransmit and up to 3 automatic disconnect-resume attempts (120s hold).
     */
    public void startBleOta(byte[] packageBytes, String displayName) {
        final JimuObdProtocol.OtaPackage pkg;
        try {
            pkg = JimuObdProtocol.OtaPackage.parse(packageBytes);
        } catch (Throwable t) {
            OtaProgress err = new OtaProgress(false, 0, 0, 0, 0f, 0, "包校验失败", true, false, t.getMessage());
            emitOtaProgress(err);
            appendLog("OTA 包校验失败: " + t.getMessage());
            return;
        }
        final String targetMac = !activeMac.isEmpty() ? activeMac : prefs.getObdBleMac();
        final String targetName = !activeName.isEmpty() ? activeName : prefs.getObdBleName();
        final String targetPin = !activePin.isEmpty() ? activePin : prefs.getObdBlePin();
        if (!JimuObdProtocol.isValidMac(targetMac)) {
            OtaProgress err = new OtaProgress(false, 0, 0, 0, 0f, 0, "未配对设备", true, false, "请先扫描配对 JimuOBD");
            emitOtaProgress(err);
            return;
        }
        if (targetPin.isEmpty()) {
            OtaProgress err = new OtaProgress(false, 0, 0, 0, 0f, 0, "缺少密码", true, false, "请先重新配对并输入 8 位设备密码");
            emitOtaProgress(err);
            return;
        }
        if (otaInProgress) {
            appendLog("已有 BLE OTA 正在进行中");
            return;
        }

        otaCancelFlag.set(false);
        mainHandler.removeCallbacks(reconnectTask);
        gattExec.execute(() -> runBleOtaBlocking(
                targetMac, targetName,
                targetPin,
                pkg, displayName == null ? "firmware" : displayName));
    }

    public void shutdown() {
        stopScan();
        mainHandler.removeCallbacks(reconnectTask);
        manualDisconnect = true;
        otaCancelFlag.set(true);
        gattExec.execute(() -> {
            closeGattQuietly();
            DimVehicleObserver.invalidateExternalSource(SignalSource.BLE_GATT);
        });
    }

    // -------- Internal GATT Implementation (strictly on gattExec) --------

    private boolean ensureReadyForCmd(String label) {
        if (otaInProgress) {
            appendLog(label + " 已拒绝：BLE OTA 进行中");
            return false;
        }
        if (!gattConnected.get()) {
            appendLog(label + " 失败：蓝牙未连接");
            return false;
        }
        if (!sessionAuthed) {
            appendLog(label + " 失败：尚未通过 PIN 鉴权");
            return false;
        }
        return true;
    }

    private boolean connectAndInitBlocking(String mac, String name, String pin, boolean forOta) {
        BluetoothAdapter adapter = getAdapter();
        if (adapter == null || !adapter.isEnabled()) {
            onLinkDropped("车机蓝牙未开启", false);
            return false;
        }
        BluetoothDevice device;
        try {
            device = adapter.getRemoteDevice(mac);
        } catch (Throwable t) {
            onLinkDropped("蓝牙设备地址无效: " + mac, false);
            return false;
        }

        closeGattQuietly();
        sessionAuthed = false;
        negotiatedMtu = 23;
        updateState(forOta ? ConnState.OTA_RUNNING : ConnState.CONNECTING,
                (forOta ? "OTA 重连 " : "连接 ") + name + "...");
        appendLog("连接 " + name + " [" + mac + "] (TRANSPORT_LE)...");

        connectLatch = new CountDownLatch(1);
        mtuLatch = new CountDownLatch(1);
        discoverLatch = new CountDownLatch(1);
        discoverStatus = BluetoothGatt.GATT_FAILURE;

        BluetoothGatt nextGatt = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
                ? device.connectGatt(appContext, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
                : device.connectGatt(appContext, false, gattCallback);
        if (nextGatt == null) {
            onLinkDropped("connectGatt 返回空", !forOta);
            return false;
        }
        gatt = nextGatt;

        try {
            if (!connectLatch.await(12, TimeUnit.SECONDS) || !gattConnected.get()) {
                closeGattQuietly();
                onLinkDropped("连接超时", !forOta);
                return false;
            }
            // Qualcomm 820A Android 9 proven sequence: 200ms settle -> requestMtu(512) -> discoverServices
            Thread.sleep(200L);
            if (nextGatt.requestMtu(512)) {
                mtuLatch.await(4, TimeUnit.SECONDS);
            }
            if (!nextGatt.discoverServices()
                    || !discoverLatch.await(10, TimeUnit.SECONDS)
                    || discoverStatus != BluetoothGatt.GATT_SUCCESS) {
                closeGattQuietly();
                onLinkDropped("GATT 服务发现失败 (" + discoverStatus + ")", !forOta);
                return false;
            }

            nextGatt.requestConnectionPriority(forOta
                    ? BluetoothGatt.CONNECTION_PRIORITY_HIGH
                    : BluetoothGatt.CONNECTION_PRIORITY_BALANCED);

            android.bluetooth.BluetoothGattService svcCtrl = nextGatt.getService(JimuObdProtocol.SVC_CTRL);
            android.bluetooth.BluetoothGattService svcCan = nextGatt.getService(JimuObdProtocol.SVC_CAN);
            android.bluetooth.BluetoothGattService svcOta = nextGatt.getService(JimuObdProtocol.SVC_OTA);
            if (svcCtrl == null) {
                closeGattQuietly();
                onLinkDropped("未发现 JimuOBD 控制服务 (a1b20001)", false);
                return false;
            }

            chrAuth = svcCtrl.getCharacteristic(JimuObdProtocol.CHR_AUTH);
            chrWifiCtrl = svcCtrl.getCharacteristic(JimuObdProtocol.CHR_WIFI_CTRL);
            chrSysStatus = svcCtrl.getCharacteristic(JimuObdProtocol.CHR_SYS_STATUS);
            chrFeatCtrl = svcCtrl.getCharacteristic(JimuObdProtocol.CHR_FEAT_CTRL);
            if (svcCan != null) {
                chrCanRx = svcCan.getCharacteristic(JimuObdProtocol.CHR_CAN_RX);
                chrCanTx = svcCan.getCharacteristic(JimuObdProtocol.CHR_CAN_TX);
                chrTelemetry = svcCan.getCharacteristic(JimuObdProtocol.CHR_TELEMETRY);
            }
            if (svcOta != null) {
                chrOtaCtrl = svcOta.getCharacteristic(JimuObdProtocol.CHR_OTA_CTRL);
                chrOtaData = svcOta.getCharacteristic(JimuObdProtocol.CHR_OTA_DATA);
            }

            // Enable notifications strictly sequentially (Android 9 drops parallel CCCD writes)
            enableNotifyQuiet(chrAuth);
            enableNotifyQuiet(chrOtaCtrl);
            if (!forOta) {
                enableNotifyQuiet(chrWifiCtrl);
                enableNotifyQuiet(chrFeatCtrl);
                enableNotifyQuiet(chrTelemetry);
                enableNotifyQuiet(chrCanRx);
                enableNotifyQuiet(chrCanTx);
            }

            if (!forOta) {
                updateState(ConnState.AUTHENTICATING, "正在校验 PIN...");
            }
            boolean authed = authenticateInternal(pin);
            if (!forOta) {
                readStatusInternal();
                if (authed) {
                    reconnectAttempts = 0;
                    updateState(ConnState.READY, "已连接并鉴权 (" + name + ", MTU=" + negotiatedMtu + ")");
                    if (prefs.isObdAutoTelemetry() && chrFeatCtrl != null) {
                        writeCharSync(chrFeatCtrl, "TELE:1".getBytes(StandardCharsets.UTF_8),
                                BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);
                        appendLog("已自动开启仪表遥测 (TELE:1)");
                    }
                } else {
                    updateState(ConnState.READY, "已连接（PIN 未通过，请核对管理密码）");
                }
            }
            return authed;
        } catch (Throwable t) {
            closeGattQuietly();
            onLinkDropped("初始化异常: " + t.getMessage(), !forOta);
            return false;
        }
    }

    private boolean authenticateInternal(String pin) {
        if (chrAuth == null) {
            appendLog("缺少 AUTH 特征");
            return false;
        }
        try {
            authReplies.clear();
            writeCharSync(chrAuth, ("PIN:" + pin).getBytes(StandardCharsets.UTF_8),
                    BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);
            String reply = authReplies.poll(6, TimeUnit.SECONDS);
            if (reply != null && reply.startsWith("OK:")) {
                sessionAuthed = true;
                appendLog("PIN 鉴权通过 (" + reply + ")");
                return true;
            }
            sessionAuthed = false;
            appendLog("PIN 鉴权未通过: " + (reply == null ? "超时" : reply));
            return false;
        } catch (Throwable t) {
            sessionAuthed = false;
            appendLog("PIN 鉴权异常: " + t.getMessage());
            return false;
        }
    }

    private void readStatusInternal() {
        try {
            if (chrSysStatus != null) {
                byte[] v = readCharSync(chrSysStatus);
                if (v != null) {
                    JimuObdProtocol.SysStatus st = JimuObdProtocol.SysStatus.fromJson(
                            new String(v, StandardCharsets.UTF_8));
                    if (st != null) lastSysStatus = st;
                }
            }
            if (chrWifiCtrl != null) {
                byte[] w = readCharSync(chrWifiCtrl);
                if (w != null) {
                    JimuObdProtocol.WifiStatus ws = JimuObdProtocol.WifiStatus.fromJson(
                            new String(w, StandardCharsets.UTF_8));
                    if (ws != null) lastWifiStatus = ws;
                }
            }
            notifyStatusUpdated();
        } catch (Throwable t) {
            appendLog("读取设备状态失败: " + t.getMessage());
        }
    }

    private void runBleOtaBlocking(String mac, String name, String pin,
                                   JimuObdProtocol.OtaPackage pkg, String displayName) {
        otaInProgress = true;
        DimVehicleObserver.invalidateExternalSource(SignalSource.BLE_GATT);
        updateState(ConnState.OTA_RUNNING, "BLE OTA v2: " + displayName);
        appendLog("开始纯蓝牙 BLE OTA v2 (" + pkg.mode + "): " + displayName
                + " 传输=" + (pkg.payload.length / 1024) + "KB, 原始=" + (pkg.rawSize / 1024) + "KB");

        int totalRetries = 0;
        String lastErr = "BLE OTA 失败";
        final int maxReconnects = 3;

        try {
            for (int attempt = 0; attempt <= maxReconnects && !otaCancelFlag.get(); attempt++) {
                try {
                    if (attempt > 0 || !gattConnected.get() || !sessionAuthed || chrOtaCtrl == null || chrOtaData == null) {
                        emitOtaProgress(new OtaProgress(true, 0, 0, pkg.payload.length, 0f, totalRetries,
                                attempt == 0 ? "连接蓝牙..." : ("断线重连断点续传 (" + attempt + "/" + maxReconnects + ")..."),
                                false, false, ""));
                        if (!connectAndInitBlocking(mac, name, pin, true)) {
                            throw new IllegalStateException("蓝牙连接或 PIN 鉴权失败");
                        }
                    } else {
                        BluetoothGatt g = gatt;
                        if (g != null) g.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH);
                    }

                    if (chrOtaCtrl == null || chrOtaData == null) {
                        throw new IllegalStateException("设备缺少 BLE OTA v2 服务 (a1b20003)");
                    }

                    String beginCmd = "BEGIN2 " + pkg.payload.length + " " + pkg.rawSize
                            + " " + pkg.rawSha256 + " " + pkg.mode;
                    String ready = sendOtaCtrlAndWait(beginCmd, 15_000L);
                    if (!ready.startsWith("READY ")) {
                        throw new IllegalStateException("设备拒绝 BEGIN2: " + ready);
                    }
                    String[] parts = ready.split(" ");
                    int chunkMax = Math.max(16, Math.min(492, parseIntOr(parts, 1, 240)));
                    int blockSize = Math.max(256, parseIntOr(parts, 2, 4096));
                    int offset = Math.max(0, parseIntOr(parts, 3, 0));
                    int blockIdx = Math.max(0, parseIntOr(parts, 4, 0));

                    if (offset > 0) {
                        appendLog("触发 120s 断点续传：block #" + blockIdx + " (offset=" + offset + "/" + pkg.payload.length + ")");
                    } else {
                        appendLog("握手成功：chunk=" + chunkMax + "B, block=" + blockSize + "B, MTU=" + negotiatedMtu);
                    }

                    long startMs = SystemClock.elapsedRealtime();
                    int startOffset = offset;

                    while (offset < pkg.payload.length) {
                        if (otaCancelFlag.get()) {
                            try {
                                writeCharSync(chrOtaCtrl, "ABORT".getBytes(StandardCharsets.UTF_8),
                                        BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);
                            } catch (Throwable ignored) {
                            }
                            throw new IllegalStateException("用户已中止升级");
                        }

                        int blockEnd = Math.min(offset + blockSize, pkg.payload.length);
                        int blockLen = blockEnd - offset;
                        String crcHex = JimuObdProtocol.crc32Hex(pkg.payload, offset, blockLen);

                        boolean acked = false;
                        for (int retry = 1; retry <= 6; retry++) {
                            if (otaCancelFlag.get()) break;
                            int bo = 0;
                            while (bo < blockLen) {
                                int sliceLen = Math.min(chunkMax, blockLen - bo);
                                byte[] pkt = JimuObdProtocol.buildOtaV2Packet(
                                        blockIdx, bo, pkg.payload, offset + bo, sliceLen);
                                writeCharSync(chrOtaData, pkt, BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE);
                                bo += sliceLen;
                            }

                            String reply = sendOtaCtrlAndWait(
                                    "COMMIT " + blockIdx + " " + blockLen + " " + crcHex, 10_000L);
                            if (reply.startsWith("ACK ")) {
                                acked = true;
                                break;
                            } else if (reply.startsWith("NAK ")) {
                                totalRetries++;
                                appendLog("Block #" + blockIdx + " 校验重传 (" + reply + "), 第 " + retry + "/6 次");
                                Thread.sleep(40L);
                            } else {
                                throw new IllegalStateException("COMMIT 回复异常: " + reply);
                            }
                        }
                        if (!acked) {
                            throw new IllegalStateException("Block #" + blockIdx + " 连续 6 次重传失败");
                        }

                        offset = blockEnd;
                        blockIdx++;
                        float elapsedSec = Math.max(0.1f, (SystemClock.elapsedRealtime() - startMs) / 1000f);
                        float kbps = (offset - startOffset) / 1024f / elapsedSec;
                        int pct = Math.min(99, (int) ((offset * 100L) / pkg.payload.length));
                        emitOtaProgress(new OtaProgress(true, pct, offset, pkg.payload.length,
                                kbps, totalRetries, "传输写入中 (" + pkg.mode + ")", false, false, ""));
                    }

                    emitOtaProgress(new OtaProgress(true, 99, pkg.payload.length, pkg.payload.length,
                            0f, totalRetries, "SHA-256 全量校验中...", false, false, ""));
                    String fin = sendOtaCtrlAndWait("END", 20_000L);
                    if (!fin.startsWith("OK")) {
                        throw new IllegalStateException("最终校验失败: " + fin);
                    }

                    appendLog("✅ BLE OTA v2 刷入成功 (" + fin + ")，设备重启切槽中");
                    emitOtaProgress(new OtaProgress(false, 100, pkg.payload.length, pkg.payload.length,
                            0f, totalRetries, "升级成功，设备正在重启切槽", true, true, ""));
                    closeGattQuietly();
                    otaInProgress = false;
                    updateState(ConnState.DISCONNECTED, "OTA 成功，等待设备重启重连...");
                    scheduleReconnectIfAllowed();
                    return;
                } catch (Throwable e) {
                    lastErr = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
                    appendLog("BLE OTA 会话中断: " + lastErr);
                    closeGattQuietly();
                    if (otaCancelFlag.get()) break;
                    if (attempt < maxReconnects) {
                        try { Thread.sleep(1500L); } catch (InterruptedException ignored) {}
                    }
                }
            }

            emitOtaProgress(new OtaProgress(false, 0, 0, pkg.payload.length,
                    0f, totalRetries, "升级失败", true, false, lastErr));
        } finally {
            otaInProgress = false;
            if (!gattConnected.get()) {
                updateState(ConnState.DISCONNECTED, "OTA 结束: " + lastErr);
            }
        }
    }

    private String sendOtaCtrlAndWait(String cmd, long timeoutMs) throws Exception {
        otaReplies.clear();
        writeCharSync(chrOtaCtrl, cmd.getBytes(StandardCharsets.UTF_8),
                BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);
        String reply = otaReplies.poll(timeoutMs, TimeUnit.MILLISECONDS);
        if (reply == null) throw new IllegalStateException("等待 OTA 回复超时: " + cmd);
        if (reply.startsWith("ERR:DISCONNECTED")) throw new IllegalStateException("蓝牙链路断开 (" + reply + ")");
        return reply;
    }

    private void enableNotifyQuiet(BluetoothGattCharacteristic c) {
        BluetoothGatt g = gatt;
        if (g == null || c == null) return;
        try {
            g.setCharacteristicNotification(c, true);
            BluetoothGattDescriptor cccd = c.getDescriptor(JimuObdProtocol.CCCD_UUID);
            if (cccd == null) return;
            descLatch = new CountDownLatch(1);
            descStatus = BluetoothGatt.GATT_FAILURE;
            cccd.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
            if (g.writeDescriptor(cccd)) {
                descLatch.await(4, TimeUnit.SECONDS);
            }
        } catch (Throwable ignored) {
        }
    }

    private void writeCharSync(BluetoothGattCharacteristic c, byte[] data, int writeType) throws Exception {
        BluetoothGatt g = gatt;
        if (g == null || !gattConnected.get()) throw new IllegalStateException("BLE 未连接");
        if (c == null) throw new IllegalStateException("GATT 特征缺失");
        CountDownLatch latch = new CountDownLatch(1);
        writeLatch = latch;
        writeStatus = BluetoothGatt.GATT_FAILURE;
        c.setWriteType(writeType);
        c.setValue(data);
        if (!g.writeCharacteristic(c)) {
            throw new IllegalStateException("writeCharacteristic 返回 false");
        }
        if (!latch.await(5, TimeUnit.SECONDS)) {
            throw new IllegalStateException("GATT 写入回调超时");
        }
        if (writeStatus != BluetoothGatt.GATT_SUCCESS) {
            throw new IllegalStateException("GATT 写入失败 (status=" + writeStatus + ")");
        }
    }

    private byte[] readCharSync(BluetoothGattCharacteristic c) throws Exception {
        BluetoothGatt g = gatt;
        if (g == null || !gattConnected.get()) throw new IllegalStateException("BLE 未连接");
        if (c == null) return null;
        CountDownLatch latch = new CountDownLatch(1);
        readLatch = latch;
        readValue = null;
        readStatus = BluetoothGatt.GATT_FAILURE;
        if (!g.readCharacteristic(c)) {
            throw new IllegalStateException("readCharacteristic 返回 false");
        }
        if (!latch.await(5, TimeUnit.SECONDS)) {
            throw new IllegalStateException("GATT 读取超时");
        }
        return readStatus == BluetoothGatt.GATT_SUCCESS ? readValue : null;
    }

    private void closeGattQuietly() {
        BluetoothGatt g = gatt;
        gatt = null;
        gattConnected.set(false);
        sessionAuthed = false;
        chrAuth = null;
        chrWifiCtrl = null;
        chrSysStatus = null;
        chrFeatCtrl = null;
        chrCanRx = null;
        chrCanTx = null;
        chrTelemetry = null;
        chrOtaCtrl = null;
        chrOtaData = null;
        if (g != null) {
            try { g.disconnect(); } catch (Throwable ignored) {}
            try { g.close(); } catch (Throwable ignored) {}
        }
    }

    private void onLinkDropped(String reason, boolean allowReconnect) {
        gattConnected.set(false);
        sessionAuthed = false;
        DimVehicleObserver.invalidateExternalSource(SignalSource.BLE_GATT);
        lastTelemetry = null;
        notifyTelemetry(null);
        if (!otaInProgress) {
            updateState(ConnState.DISCONNECTED, reason);
            if (allowReconnect) {
                scheduleReconnectIfAllowed();
            }
        }
    }

    private void scheduleReconnectIfAllowed() {
        if (manualDisconnect || otaInProgress || !prefs.isObdAutoConnect()) return;
        String mac = prefs.getObdBleMac();
        if (!JimuObdProtocol.isValidMac(mac)) return;
        int idx = Math.min(reconnectAttempts, RECONNECT_BACKOFF_MS.length - 1);
        long delayMs = RECONNECT_BACKOFF_MS[idx];
        reconnectAttempts++;
        appendLog("将于 " + (delayMs / 1000L) + " 秒后自动重连 " + mac);
        mainHandler.removeCallbacks(reconnectTask);
        mainHandler.postDelayed(reconnectTask, delayMs);
    }

    private void attemptAutoReconnect() {
        if (manualDisconnect || otaInProgress || gattConnected.get()) return;
        if (!prefs.isObdAutoConnect()) return;
        String mac = prefs.getObdBleMac();
        if (!JimuObdProtocol.isValidMac(mac)) return;
        final String name = prefs.getObdBleName();
        final String pin = prefs.getObdBlePin().trim();
        if (pin.isEmpty()) return;
        activeMac = mac;
        activeName = name;
        activePin = pin;
        gattExec.execute(() -> {
            if (!gattConnected.get() && !manualDisconnect && !otaInProgress) {
                connectAndInitBlocking(mac, name.isEmpty() ? mac : name, pin, false);
            }
        });
    }

    private final BluetoothGattCallback gattCallback = new BluetoothGattCallback() {
        @Override
        public void onConnectionStateChange(BluetoothGatt g, int status, int newState) {
            if (status == BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_CONNECTED) {
                gattConnected.set(true);
                CountDownLatch l = connectLatch;
                if (l != null) l.countDown();
            } else {
                boolean wasConnected = gattConnected.getAndSet(false);
                sessionAuthed = false;
                CountDownLatch l1 = connectLatch; if (l1 != null) l1.countDown();
                CountDownLatch l2 = mtuLatch; if (l2 != null) l2.countDown();
                CountDownLatch l3 = discoverLatch; if (l3 != null) l3.countDown();
                CountDownLatch l4 = descLatch; if (l4 != null) l4.countDown();
                CountDownLatch l5 = writeLatch; if (l5 != null) l5.countDown();
                CountDownLatch l6 = readLatch; if (l6 != null) l6.countDown();
                authReplies.offer("ERR:DISCONNECTED_" + status);
                otaReplies.offer("ERR:DISCONNECTED_" + status);
                if (wasConnected && !otaInProgress) {
                    appendLog("蓝牙连接已断开 (status=" + status + ")");
                    gattExec.execute(() -> {
                        if (gatt == g) closeGattQuietly();
                        onLinkDropped("连接已断开 (" + status + ")", true);
                    });
                }
            }
        }

        @Override
        public void onMtuChanged(BluetoothGatt g, int mtu, int status) {
            if (status == BluetoothGatt.GATT_SUCCESS && mtu >= 23) {
                negotiatedMtu = mtu;
            }
            appendLog("协商 MTU=" + negotiatedMtu + " (status=" + status + ")");
            CountDownLatch l = mtuLatch;
            if (l != null) l.countDown();
        }

        @Override
        public void onServicesDiscovered(BluetoothGatt g, int status) {
            discoverStatus = status;
            CountDownLatch l = discoverLatch;
            if (l != null) l.countDown();
        }

        @Override
        public void onDescriptorWrite(BluetoothGatt g, BluetoothGattDescriptor d, int status) {
            descStatus = status;
            CountDownLatch l = descLatch;
            if (l != null) l.countDown();
        }

        @Override
        public void onCharacteristicRead(BluetoothGatt g, BluetoothGattCharacteristic c, int status) {
            readStatus = status;
            if (status == BluetoothGatt.GATT_SUCCESS) {
                byte[] val = c.getValue();
                readValue = val != null ? val.clone() : null;
            }
            CountDownLatch l = readLatch;
            if (l != null) l.countDown();
        }

        @Override
        public void onCharacteristicWrite(BluetoothGatt g, BluetoothGattCharacteristic c, int status) {
            writeStatus = status;
            CountDownLatch l = writeLatch;
            if (l != null) l.countDown();
        }

        @Override
        public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c) {
            byte[] val = c.getValue();
            if (val == null || val.length == 0) return;
            UUID u = c.getUuid();
            if (JimuObdProtocol.CHR_AUTH.equals(u)) {
                String txt = new String(val, StandardCharsets.UTF_8);
                authReplies.offer(txt);
                appendLog("AUTH <- " + txt);
            } else if (JimuObdProtocol.CHR_OTA_CTRL.equals(u)) {
                String txt = new String(val, StandardCharsets.UTF_8);
                otaReplies.offer(txt);
                if (!txt.startsWith("ACK ")) {
                    appendLog("OTA <- " + txt);
                }
            } else if (JimuObdProtocol.CHR_WIFI_CTRL.equals(u)) {
                String txt = new String(val, StandardCharsets.UTF_8);
                JimuObdProtocol.WifiStatus ws = JimuObdProtocol.WifiStatus.fromJson(txt);
                if (ws != null) {
                    lastWifiStatus = ws;
                    notifyStatusUpdated();
                }
                appendLog("WIFI <- " + txt);
            } else if (JimuObdProtocol.CHR_FEAT_CTRL.equals(u)) {
                String txt = new String(val, StandardCharsets.UTF_8);
                appendLog("FEAT <- " + txt);
            } else if (JimuObdProtocol.CHR_CAN_TX.equals(u)) {
                String txt = new String(val, StandardCharsets.UTF_8);
                appendLog("CAN_TX <- " + txt);
            } else if (JimuObdProtocol.CHR_TELEMETRY.equals(u)) {
                long nowElapsed = SystemClock.elapsedRealtime();
                JimuObdProtocol.TelemetryDecodeResult decoded =
                        JimuObdProtocol.decodeTelemetry(val, sessionAuthed, nowElapsed);
                if (decoded != null) {
                    lastTelemetry = decoded.reading;
                    if (!decoded.samples.isEmpty()) {
                        DimVehicleObserver.ingestExternalSamples(decoded.samples);
                    }
                    notifyTelemetry(decoded.reading);
                }
            } else if (JimuObdProtocol.CHR_CAN_RX.equals(u)) {
                List<JimuObdProtocol.CanFrame> frames = JimuObdProtocol.decodeCanRxBatch(val);
                for (JimuObdProtocol.CanFrame f : frames) {
                    appendLog(f.formatLine());
                }
            }
        }
    };

    private BluetoothAdapter getAdapter() {
        try {
            BluetoothManager bm = (BluetoothManager) appContext.getSystemService(Context.BLUETOOTH_SERVICE);
            return bm != null ? bm.getAdapter() : BluetoothAdapter.getDefaultAdapter();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private void updateState(ConnState next, String detail) {
        state = next;
        stateDetail = detail == null ? "" : detail;
        mainHandler.post(() -> {
            for (Listener l : listeners) {
                try { l.onStateChanged(next, stateDetail); } catch (Throwable ignored) {}
            }
        });
    }

    private void notifyStatusUpdated() {
        final JimuObdProtocol.SysStatus s = lastSysStatus;
        final JimuObdProtocol.WifiStatus w = lastWifiStatus;
        mainHandler.post(() -> {
            for (Listener l : listeners) {
                try { l.onStatusUpdated(s, w); } catch (Throwable ignored) {}
            }
        });
    }

    private void notifyTelemetry(JimuObdProtocol.TelemetryReading r) {
        mainHandler.post(() -> {
            for (Listener l : listeners) {
                try { l.onTelemetryUpdated(r); } catch (Throwable ignored) {}
            }
        });
    }

    private void emitOtaProgress(OtaProgress p) {
        lastOtaProgress = p;
        mainHandler.post(() -> {
            for (Listener l : listeners) {
                try { l.onOtaProgress(p); } catch (Throwable ignored) {}
            }
        });
    }

    private void notifyScanResults() {
        final List<ScannedDevice> copy;
        synchronized (scanMap) {
            copy = new ArrayList<>(scanMap.values());
        }
        final boolean isScan = scanning;
        mainHandler.post(() -> {
            for (Listener l : listeners) {
                try { l.onScanResults(copy, isScan); } catch (Throwable ignored) {}
            }
        });
    }

    private void appendLog(String msg) {
        String ts;
        synchronized (timeFmt) {
            ts = timeFmt.format(new Date());
        }
        String line = "[" + ts + "] " + msg;
        LogUtils.i(TAG, msg);
        synchronized (logLock) {
            logLines.addFirst(line);
            while (logLines.size() > MAX_LOG_LINES) {
                logLines.removeLast();
            }
        }
        mainHandler.post(() -> {
            for (Listener l : listeners) {
                try { l.onLogAppended(line); } catch (Throwable ignored) {}
            }
        });
    }

    private static int parseIntOr(String[] arr, int idx, int def) {
        if (arr == null || idx < 0 || idx >= arr.length) return def;
        try { return Integer.parseInt(arr[idx].trim()); } catch (Throwable ignored) { return def; }
    }
}
