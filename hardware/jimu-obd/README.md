# JimuOBD — ESP32-S3 蓝牙/Wi-Fi 双通道 OBD 开源固件工程

> 本工程已并入 **`jimu-dimcast` (`uestcit-dimcast/hardware/jimu-obd/`)** 作为开源生态硬件部分，与 `com.uestcit.jimu.dimcast` 车机内置「OBD 蓝牙硬件」控制中心深度配对。

适配硬件：**`ESP32-S3-DevKitC-1 N16R8`**（16MB Flash + 8MB OPI PSRAM）+ **`SN65HVD230DR`**（`GPIO4=TX`, `GPIO5=RX`, 可选 `GPIO6=RS`）。  
设计目标：**首次 USB 烧录打底，此后全程在车上通过车机「积木仪表投屏 → OBD 蓝牙硬件」或手机/平板无线管理、抓包、拉取数据与双通道 OTA 升级，永不拆回家烧固件。**

## 核心特性

1. **蓝牙按需唤起 Wi-Fi 后端服务**：冷启动默认关闭 Wi-Fi 省电；通过 BLE（`nRF Connect` 或 `tools/web-ble-console.html`）鉴权后一键开启 **AP 热点**（`JimuOBD-XXXX` / `192.168.4.1`）或 **STA 模式**（连手机热点/家用 Wi-Fi，15 秒失败自动回落 AP），默认无操作 15 分钟自动关闭 Wi-Fi。
2. **蓝牙侦测与写数据（默认全关，安全双锁）**：
   - 冷启动强制 `TWAI_MODE_LISTEN_ONLY`（只听不发），`BLE CAN 侦测流`、`BLE RSSI/周边侦测`、`CAN 写权限锁` 均默认关闭；
   - 写 CAN 须同时满足「PIN 鉴权 + 解锁写权限（默认 5 分钟自动重锁）+ 切 `NORMAL` 模式」，带发送限速与 LittleFS 审计日志。
3. **Wi-Fi / 生产级 BLE OTA v2 四路升级 + 只读 `factory` 黄金分区（4 级永不变砖）**：
   - 16MB 标准对齐三槽分区：`nvs (20KB)` + `otadata (8KB)` + `app0 (3MB)` + `app1 (3MB)` + **`factory (2.5MB 只读出厂黄金固件，永不被 OTA 覆写)`** + `LittleFS (7.44MB)` + `coredump (64KB)`；
   - 支持 **网页离线传 `.jota`/`.bin`**、**STA 远程 URL 拉取 `.jota`/`.bin`（SHA-256 校验）**、**局域网脚本一键推包**、**车机/手机纯蓝牙 BLE OTA v2**（`.jota` zlib 压缩包缩小 **35.5%**，ESP32-S3 ROM `tinfl` 实时流式解压 + 4KB 块 ROM `CRC-32` 校验与单块重传 + 120 秒断连断点续传 + 动态 `MTU=517` + 升级前自动静音 Wi-Fi）；
   - 已附带面向领克 820A（Android 9 / SDK 28）车机 APK 的开箱即用 Kotlin 客户端 [clients/android/JimuObdBleOtaClient.kt](clients/android/JimuObdBleOtaClient.kt) 与协议文档 [docs/BLE_OTA_PROTOCOL.md](docs/BLE_OTA_PROTOCOL.md)；
   - **4 级救砖逃生**：① 15 秒自检未过硬件自动回滚上一槽；② 拔插 OBD **3 次**或长按 `BOOT` **3 秒**进临时救援热点 `JimuOBD-RESCUE`（保留配置）；③ 网页/BLE 一键恢复默认配置（`PIN=753050`）；④ 拔插 OBD **5 次**或长按 `BOOT` **10 秒**或网页/BLE `FACTORY_ALL` → 强切回永不被 OTA 覆写的 **`factory` 黄金初始固件** + 重置默认 PIN/热点并拉起救援页面！
4. **8MB PSRAM 黑匣子 & 热加载规则引擎**：
   - Core 1 独立实时 CAN 任务写入 4MB PSRAM 环形缓存（约 13 万帧零丢帧），支持**回溯保存最近 60 秒**；
   - 网页内置 **Delta 实时差分视图**（按 ID 折叠并高亮跳变字节）、一键打标签、导出原生 **`SavvyCAN CSV`**；
   - 过滤 ID、OBD-II Mode 01 自动探测列表支持网页 JSON 热更新（免编译免烧录）。

## 项目文档与配套入口
- **硬件选型、保护供电链与上车前安全组装指南**：[docs/HARDWARE_ASSEMBLY.md](docs/HARDWARE_ASSEMBLY.md)
- **完整固件方案、架构、API、4 级防变砖与验收手册**：[docs/FIRMWARE_DESIGN.md](docs/FIRMWARE_DESIGN.md)
- **820A 车机纯蓝牙 BLE OTA v2 与 `.jota` 协议规范**：[docs/BLE_OTA_PROTOCOL.md](docs/BLE_OTA_PROTOCOL.md)
- **820A 车机内置原生配对控制端（纯 Java 8）**：[`app/src/main/java/com/uestcit/jimu/dimcast/ble/`](../../app/src/main/java/com/uestcit/jimu/dimcast/ble/)
- **独立 Android Kotlin BLE OTA v2 参考客户端**：[clients/android/JimuObdBleOtaClient.kt](clients/android/JimuObdBleOtaClient.kt)
- **零安装 Web BLE 控制台（含纯蓝牙 OTA）**：[tools/web-ble-console.html](tools/web-ble-console.html)（在线 HTTPS 版：`https://a437936609.github.io/jimu-dimcast/obd-console.html`）

## 快速上手

### 1. 首次编译与 USB 打底（只需做这一次）
```powershell
# 在已安装 Arduino IDE / esp32:esp32@3.3.10-cn 的电脑上（或先运行 scripts\setup-toolchain.ps1）
cd hardware\jimu-obd
.\scripts\build.ps1
.\scripts\flash-usb.ps1
```

### 2. 日常车上无线使用
- **领克 820A 车机原生直连（推荐）**：打开「积木仪表投屏 → OBD 蓝牙硬件」Tab → 扫描配对 `JimuOBD-XXXX`（默认按 MAC 末 4 位生成管理/BLE 密码 `obd<尾4位>`，热点 WPA2 密码 `jimu<尾4位>`）→ 一键开启仪表遥测、唤起 Wi-Fi AP、抓包打标或本地 `.jota` 纯蓝牙升级。
- **iPhone（零安装）**：打开 `nRF Connect` → 连 `JimuOBD-XXXX` → 向 `0x1001` 写入 `PIN:obd<尾4位>`（旧版 `v1.0.0` 默认 `PIN:753050`）→ 向 `0x1002` 写入 `AP`（或 `STA`）→ 输入热点密码 `jimu<尾4位>` 连接热点并打开 `http://192.168.4.1`。
- **安卓平板 / 电脑 Chrome / iOS Bluefy**：直接打开 [tools/web-ble-console.html](tools/web-ble-console.html)（或 GitHub Pages 在线版），一键连蓝牙、开关 Wi-Fi、实时查看 BLE 侦测帧、执行纯蓝牙 OTA 升级。
- **局域网一键无线刷固件**：
```powershell
.\scripts\ota-push.ps1 -Target "192.168.4.1" -Pin "obd<尾4位>"
```

## RGB 灯语速查（GPIO48 / RGB_BUILTIN）
- **蓝灯慢呼吸**：正常待机（`LISTEN_ONLY` 只听安全态，Wi-Fi 关闭）
- **青灯常亮**：Wi-Fi 后台已开启（`LISTEN_ONLY` 安全态）
- **绿灯闪烁**：CAN 正在录制落盘
- **橙灯闪烁**：⚠️ CAN 写权限已解锁（`NORMAL` 可发帧态）
- **紫灯快闪**：OTA 固件写入中（请勿断电）
- **红灯快闪**：救援模式 / 总线异常

## 物理 `BOOT` 键（GPIO0）与拔插逃生
- **短按 1 下**：在抓包流中立即打入一个事件时间标签（`BTN_MARK`）
- **长按 3 秒**：立即切换/强开救援 Wi-Fi AP（`JimuOBD-RESCUE` / `192.168.4.1`，保留配置）
- **长按 10 秒**（5 秒起红紫急闪预警）：**终极恢复出厂**——强切回只读 `factory` 黄金初始固件 + 重置 PIN=`753050` / 默认热点并重启进救援页（保留抓包文件）
- **盒内装死摸不到键时**：拔插 OBD **3 次**进临时救援热点；拔插 OBD **5 次**直接触发**终极恢复出厂**！
