# JimuOBD v1.1.0 固件架构设计、协议细节与验收手册

> **工程目录**：`uestcit-dimcast/hardware/jimu-obd/`（开源并入 `jimu-dimcast` 仓库，配套车机内置控制端位于 `app/src/main/java/com/uestcit/jimu/dimcast/ble/`）  
> **适配硬件**：`ESP32-S3-DevKitC-1 N16R8`（16MB Flash + 8MB OPI PSRAM）+ `SN65HVD230DR` CAN 收发器  
> **工具链**：零第三方库依赖 · `esp32:esp32@3.3.10-cn`（ESP-IDF 5.x + 内置 NimBLE + Bootloader App Rollback）  
> **核心理念**：**首次 USB 烧录打底（含只读黄金 `factory` 分区），此后全程车上通过车机「积木仪表投屏 → OBD 蓝牙硬件」或手机/平板无线管理、抓包、拉取数据与 Wi-Fi / BLE 双通道 OTA 升级，永不拆回家烧固件。**

---

## 1. 硬件接线与实测基准

### 1.1 实测 OBD 公头开口线线色（2026-12-26 万用表通断档实测）
> **切勿凭经验按红正黑负接线！** 其余 11 根未用线头须逐根单独热缩管/电工胶带绝缘后再捆扎。

| OBD 引脚 | 实测线色 | 功能 | 接入目标 |
|---|---|---|---|
| **Pin 16** | **绿白** | `+12V` 常电 | `2A 保险丝` → `1N5822`（无环进/银环出）→ `P6KE18CA` 对地并联 → `AJ41 IN+` |
| **Pin 4** | **橙色** | 车体地 `GND` | `AJ41 IN-` / `P6KE18CA` / `ESP32 GND` / `SN65HVD230 GND` 全共地 |
| **Pin 5** | **黄色** | 信号地 `GND` | 与 Pin 4 共地 |
| **Pin 6** | **绿色** | `CAN-H` | `SN65HVD230 CANH` |
| **Pin 14** | **棕白** | `CAN-L` | `SN65HVD230 CANL` |

### 1.2 ESP32-S3 GPIO 分配
| 功能 | GPIO | 说明 |
|---|---|---|
| `TWAI TX` | `GPIO4` | 接 `SN65HVD230 CTX/TX` |
| `TWAI RX` | `GPIO5` | 接 `SN65HVD230 CRX/RX`（同时支持 Deep Sleep `EXT0` 下降沿唤醒） |
| `CAN RS/STB` | 默认 `-1`（可配置为 `GPIO6`） | 调试期直接接 `GND`；配置为 `GPIO6` 时活跃拉低、深睡拉高省电 |
| `BOOT 按键` | `GPIO0`（低有效） | 短按=打事件标签 · 长按 3s=切换救援 Wi-Fi · 长按 10s=终极出厂恢复 |
| `板载 RGB LED` | 默认 `GPIO48`（可配置 `38` / `-1`） | WS2812 状态灯语，带变化缓存防 RMT 冗余阻塞 |

---

## 2. 双核 FreeRTOS 架构

```mermaid
flowchart LR
    subgraph HW["硬件外设层 (ESP32-S3 N16R8)"]
        TWAI["TWAI CAN 500kbps\nGPIO4(TX) / GPIO5(RX)"]
        PSRAM["8MB OPI PSRAM\n4MB CAN黑匣子(131,072帧)\n+ 64KB系统日志 + 32KB BLE缓冲"]
        FLASH["16MB Flash\napp0(3M) / app1(3M) / factory(2.5M)\nLittleFS(7.38M) / NVS / CoreDump"]
        IO["RGB LED (GPIO48)\nBOOT Key (GPIO0)"]
    end

    subgraph Core1["Core 1 实时采集域 (can_rx_core1, 8KB栈)"]
        CanTask["TWAI FIFO 排空 -> PSRAM环形缓冲\nDelta差分 / OBD Mode01解码\nLittleFS流式写盘(预留256KB防满盘)"]
    end

    subgraph Core0["Core 0 无线与服务域 (Arduino loop + NimBLE + URL Task)"]
        BleSvc["NimBLE GATT Server (MTU=517)\nPIN鉴权 / 唤起Wi-Fi / BLE OTA v2\nCore0队列安全发送CAN Notify"]
        WifiMgr["按需 Wi-Fi 管理器 (默认OFF)\nAP / STA / AP+STA / 15分钟自动关"]
        HttpSrv["WebServer + Captive DNS + mDNS\n内置Gzip管理后台(13.4KB) + REST API"]
        OtaMgr["统一流式 OTA 引擎\nROM tinfl实时解压 + SHA-256 + 自动回滚"]
    end

    TWAI <--> CanTask
    CanTask <--> PSRAM
    CanTask -- "FreeRTOS队列(无跨核竞态)" --> BleSvc
    BleSvc <--> WifiMgr
    BleSvc <--> OtaMgr
    WifiMgr <--> HttpSrv
    HttpSrv <--> PSRAM
    HttpSrv <--> FLASH
    OtaMgr --> FLASH
    IO <--> Core0
```

---

## 3. 16MB 标准对齐三槽 Flash 分区表（`firmware/jimu_obd/partitions.csv`）

> **关键底层约束**：Arduino-ESP32 工具链（`platform.txt`）硬编码将 `boot_app0.bin` 烧录到 `0xE000`、主程序烧录到 `0x10000`。本分区表严格对齐这两处硬偏移，并划出永不被 OTA 覆写的只读 `factory` 黄金分区。

| 分区名 | Type / SubType | 起始偏移 | 大小 | 用途与保护属性 |
|---|---|---|---|---|
| `nvs` | `data / nvs` | `0x00009000` | `20 KB` (`0x5000`) | PIN SHA-256 哈希、Wi-Fi AP/STA、默认开关、重启计数、抓包递增序号 |
| `otadata` | `data / ota` | **`0x0000E000`** | `8 KB` (`0x2000`) | 启动槽指针与 Bootloader Rollback 验证态（对齐 `boot_app0.bin`） |
| `app0` | `app / ota_0` | **`0x00010000`** | `3072 KB` (`0x300000`) | OTA 主槽 A（当前镜像约 `1456 KB`，占比 `47.4%`） |
| `app1` | `app / ota_1` | `0x00310000` | `3072 KB` (`0x300000`) | OTA 备用槽 B（升级时 A/B 交替写入） |
| **`factory`** | `app / factory` | **`0x00610000`** | `2560 KB` (`0x280000`) | **只读黄金出厂初始固件**：OTA 永不擦写；`build.ps1` 直接写入 `.merged.bin`，若裸烧缺失则开机自检自动克隆备份并做 `esp_image_verify` 校验 |
| `spiffs` | `data / spiffs` | `0x00890000` | `7552 KB` (`0x760000`) | LittleFS 数据区：`/rules.json`、`/cap_*.csv`、`/bb_*.csv`、`.marks.json`、`/tx_audit.log` |
| `coredump` | `data / coredump` | `0x00FF0000` | `64 KB` (`0x10000`) | 异常崩溃转储区，网页后台可直接读取摘要 |

---

## 4. 4 级终极防变砖与恢复默认体系

| 层级 | 触发方式 | 行为说明（全部保留 `/cap_*`、`/bb_*` 历史抓包） |
|---|---|---|
| **Level 1 · 自动/一键回滚 OTA** | 新固件 15 秒内崩溃（Bootloader `CONFIG_BOOTLOADER_APP_ROLLBACK_ENABLE=1` 自动回退） / 网页「回滚上一版 OTA」 / BLE `ROLLBACK` | 在 `app0 ↔ app1` 间回退到升级前的稳定固件 |
| **Level 2 · 临时救援热点** | **拔插 OBD 供电 3 次** / 长按 `BOOT` 键 **3 秒** | 强制 `LISTEN_ONLY` 锁死发送，拉起 `JimuOBD-RESCUE`（密码 `75305088` / `192.168.4.1`），保留全部配置；稳定运行 30 秒后自动清零启动计数，下次重启回正常模式 |
| **Level 3 · 仅恢复默认配置** | 网页「仅恢复默认配置」 / BLE `FACTORY_CFG` | 重置 PIN 为 `753050`、默认 AP、清空 STA 与 `/rules.json`、所有敏感开关归 OFF，保留当前固件版本与抓包文件 |
| **Level 4 · 还原初始出厂固件（终极救砖）** | **拔插 OBD 供电 5 次**（盒子装壳摸不到按键时的盲操逃生） / 长按 `BOOT` 键 **10 秒**（5 秒起红紫急闪预警） / 网页「还原出厂固件」 / BLE `FACTORY_FW`·`FACTORY_ALL` | **即使 `app0` 与 `app1` 双槽都被刷坏或忘记 PIN 码**：清空坏配置恢复默认 PIN `753050` + 将启动槽强切回只读 `factory` 黄金初始固件 + 自动重启并拉起 `JimuOBD-RESCUE` 救援热点 |

---

## 5. BLE GATT 服务规范（NimBLE · `MTU=517`）

UUID 基址：`a1b2XXXX-4a49-4d55-4f42-443030310000`（ASCII `JIMUOBD001`）。总 Notify CCCD 严格控制在 7 个（低于 NimBLE `MAX_CCCDS=8` 上限）。

### Service 1：系统控制与按需 Wi-Fi 唤起（`a1b20001-...`）
| 特征 | UUID | 属性 | 说明 |
|---|---|---|---|
| `CHAR_AUTH` | `a1b21001` | Write / Notify | 写 `PIN:753050` 解锁本次连接会话；连错 5 次锁定 30 秒；断连自动重锁 |
| `CHAR_WIFI_CTRL` | `a1b21002` | Read / Write / Notify | 鉴权后写：`AP`、`STA`（15s 失败回落 AP）、`APSTA`、`OFF`、`OTA_URL:<url>[\|<sha256>]`（也兼容单字节 `0x00..0x03`） |
| `CHAR_SYS_STATUS` | `a1b21003` | Read | 返回紧凑 JSON（版本/槽位/鉴权/模式/RX·TX 计数/功能开关/RSSI/复位原因） |
| `CHAR_FEAT_CTRL` | `a1b21004` | Read / Write / Notify | 控制命令：`SNIFF:0/1`、`RSSI_DET:0/1`、`TELE:0/1`、`WRITE_CFG:0/1`、`WRITE_GATE:0/1`、`CAP:START[:tag]`、`CAP:STOP`、`CAP:SAVE60`、`MARK:<文本>`、`CONFIRM_OTA`、`ROLLBACK`、`FACTORY_FW`、`FACTORY_ALL`、`FACTORY_CFG`、`REBOOT` |

### Service 2：CAN 侦测、双锁写帧与 `dimcast` 遥测（`a1b20002-...` · 全部默认 OFF）
| 特征 | UUID | 属性 | 说明 |
|---|---|---|---|
| `CHAR_CAN_RX` | `a1b22001` | Notify | 仅 `SNIFF:1` 且已鉴权时推送；二进制批包 `[0xCA][count] + count*17B`（`tsMs:4, id:4, dlcFlags:1, data:8`），Core 1→Core 0 队列安全转发 |
| `CHAR_CAN_TX` | `a1b22002` | Write / Notify | 需满足「已鉴权 + `WRITE_CFG=1` + `WRITE_GATE=1` + 非救援态」四重门禁；支持文本 `7DF#02010C0000000000` 或二进制 `[id:4][flags:1][dlc:1][data]`；限速 + 黑白名单 + `/tx_audit.log` 审计 |
| `CHAR_TELEMETRY` | `a1b22003` | Read / Notify | 面向 `uestcit-dimcast` 的标准化遥测 JSON（`rpm`/`speed`/`coolant`/`throttle`/`intake`/`oilTemp`/`voltage`），最高 5Hz |

### Service 3：生产级 BLE OTA v2（`a1b20003-...`）
完整协议、`.jota` 48B 自描述压缩包格式（ROM `tinfl` 实时流式解压，缩小 35.5%）、4KB ROM `CRC-32` 单块重传、120 秒断连断点续传及 820A 车机 Android 9 Kotlin 集成见专门文档：[BLE_OTA_PROTOCOL.md](BLE_OTA_PROTOCOL.md) 与 [JimuObdBleOtaClient.kt](../clients/android/JimuObdBleOtaClient.kt)。

---

## 6. Wi-Fi 后端 REST API 清单（默认 OFF，按需开启，15 分钟空闲自动关闭）

除 `/`, `/api/ping`, `/api/auth/verify` 外，所有接口须带请求头 `X-Pin: <PIN>`（或查询参数 `pin=`），连续错 5 次锁定 30 秒。

| 分类 | 方法与路径 | 说明 |
|---|---|---|
| 基础/鉴权 | `GET /api/ping` · `POST /api/auth/verify` | 设备名/版本/救援态探测；PIN 验证 |
| 状态/日志 | `GET /api/status` · `GET /api/logs[?clear=1]` | 全量运行状态快照；PSRAM 64KB 环形系统日志 |
| 配置/规则 | `GET/POST /api/config` · `GET/POST /api/rules` | NVS 持久化配置；`/rules.json` 热加载（0 编译 0 重启生效） |
| 开关控制 | `POST /api/features` · `POST /api/wifi/control` | 实时切换侦测/遥测/写锁开关；Wi-Fi 续时或切 `AP`/`STA`/`APSTA`/`OFF` |
| CAN 监控 | `GET /api/can/delta[?reset=1]` · `GET /api/can/frames?since=<seq>` | Delta 字节跳变热力差分表；增量原始帧流 |
| 受控发送 | `POST /api/can/tx` · `POST /api/can/obd-probe` | 单帧受控发送；标准 OBD-II Mode 01 探测（`0x7DF → 0x7E8`） |
| 抓包/导出 | `POST /api/capture/start\|stop\|blackbox\|marker` · `GET /api/capture/markers` | 实时录制、回溯存最近 60 秒 PSRAM 黑匣子、打事件标签 |
| 文件管理 | `GET /api/files` · `GET /api/files/download?name=...` · `POST /api/files/delete` | 列出 LittleFS、下载原生 `SavvyCAN CSV`、安全删除（禁删录制中文件与 `/rules.json`） |
| OTA/救砖 | `GET /api/ota/status` · `POST /api/ota/upload` · `POST /api/ota/url` · `POST /api/ota/abort` · `POST /api/ota/confirm` · `POST /api/ota/rollback` · `POST /api/ota/factory` · `POST /api/system/factory-reset` · `POST /api/system/reboot` | 统一支持 `.jota` 压缩包与 `.bin`（含本地上传与远程 URL 拉取）、中止、确认、回滚、还原 `factory` 初始固件与恢复默认配置 |

### 热加载规则 `/rules.json` 默认结构
```json
{
  "filterMode": 0,
  "filterIds": [],
  "txWhitelistEnabled": false,
  "txWhitelistIds": [],
  "txBlacklistIds": [],
  "obdPollPids": ["0x0C", "0x0D", "0x05", "0x11", "0x0F", "0x42"],
  "obdPollIntervalMs": 250
}
```
- `filterMode`：`0`=全部接收、`1`=仅接收 `filterIds` 白名单、`2`=屏蔽 `filterIds` 黑名单。

---

## 7. 构建、首次 USB 打底与桌面/实车验收清单

### 7.1 产物与脚本（`hardware/jimu-obd/scripts/`）
- `.\scripts\setup-toolchain.ps1`：自动下载便携 `arduino-cli` 并经国内镜像安装 `esp32:esp32@3.3.10-cn`；
- `.\scripts\build.ps1`：自动 Gzip 压缩 `webui/index.html` → `web_ui_gz.h` → 编译 → 导出四件套：
  - `dist/jimu-obd-vX.Y.Z.merged.bin`（**5 段首次 USB 黄金全量包**：同时写入 `app0@0x10000` 与只读 `factory@0x610000`）
  - `dist/jimu-obd-vX.Y.Z.jota`（**通用无线压缩包**，`-35.5%`，BLE / Wi-Fi / URL / 脚本通用）
  - `dist/jimu-obd-vX.Y.Z.bin`（原始固件镜像）
  - `dist/manifest.json`（含版本号、大小与 SHA-256）
- `.\scripts\flash-usb.ps1 -Port COM5 [-MergedBin .\dist\jimu-obd-v1.0.0.merged.bin]`：首次 USB 烧录（支持单文件直刷免编译）；
- `.\scripts\ota-push.ps1 -Target 192.168.4.1 -Pin 753050`：局域网一键无线推包（自动优先选 `.jota`）。

### 7.2 桌面全链路 7 步验收（先不拆 `SN65HVD230` 的 `120Ω` 电阻，配 `MKS CANable`）
1. **首次 USB 打底**：刷入 `jimu-obd-v1.0.0.merged.bin`，确认开机蓝灯慢呼吸（`LISTEN_ONLY`、`Wi-Fi=OFF`、`SNIFF=OFF`、`WRITE=LOCKED`）。
2. **BLE 唤起 Wi-Fi**：iPhone `nRF Connect` 连 `JimuOBD-XXXX` → 未输 PIN 写 `AP` 被拒 → 向 `a1b21001` 写 `PIN:753050` → 向 `a1b21002` 写 `AP` → 青灯常亮 → 连热点（密码 `75305088`）打开 `http://192.168.4.1`，检查「黄金出厂槽：就绪(只读)」。
3. **CAN 监听、Delta 差分与 CSV 导出**：`SavvyCAN` 经 `CANable` 500kbps 发测试帧，验证网页 Delta 跳变高亮、录制/打标/回溯存 60 秒、下载 CSV 拖回 `SavvyCAN` 完整还原。
4. **BLE 侦测与双锁写入**：确认默认写被拒；解锁写锁后验证 `SavvyCAN` 收到测试帧且 `/tx_audit.log` 有记录；断电重启后自动重锁回 `LISTEN_ONLY`。
5. **Wi-Fi OTA（`.jota` 上传 + URL 拉取）与回滚**：上传 `.jota` 验证切槽 `app0 → app1` 且历史抓包保留；点击「回滚上一版 OTA」验证切回 `app0`。
6. **纯蓝牙 BLE OTA v2**：关 Wi-Fi，用安卓平板/电脑 Chrome 打开 [tools/web-ble-console.html](../tools/web-ble-console.html) 选 `.jota` 刷入，中途故意断开测试 120 秒断点续传。
7. **4 级救砖验证**：验证长按 `BOOT` 3 秒开关救援热点、网页「还原初始出厂固件（Factory）」切到 `factory` 槽、再验证 5 次快速通断电自动恢复默认 PIN `753050` 与 `factory` 黄金固件。

### 7.3 上车前硬件终检
1. 用烙铁 + 吸锡带**拆除 `SN65HVD230` 上丝印 `121`（`120Ω`）贴片电阻**；
2. OBD 开口线其余 11 根未用线头逐根单独热缩管/胶带绝缘；
3. 实车熄火状态下万用表量 OBD `Pin 6`（绿）与 `Pin 14`（棕白）间阻值确认约 `60Ω`；
4. 确认保险片为 `2A`、二极管与 TVS 裸脚已套热缩管并用 `PETG`/`ABS`/`ASA` 外壳与绒布胶带固定（禁 `PLA`）。

---

## 8. 四轮工程复审修复备忘（关键避坑记录）

为防后续二次开发踩回旧坑，记录 v1.0.0 封板前四轮全栈复审消除的核心风险：
1. **分区偏移对齐**：严格遵守 Arduino-ESP32 的 `0xE000 (otadata)` / `0x10000 (app0)` 硬偏移，并新增只读 `factory@0x610000` 黄金槽。
2. **双核并发隔离**：Core 1 `canTask` 绝不直接调用 Core 0 NimBLE `notify()`，改经 FreeRTOS 队列交由 Core 0 发送；NimBLE 回调栈（5KB）内绝不直接写 Flash/NVS，统一入队处理。
3. **OTA 完整性与防死锁**：暂停 CAN 前先同步落盘闭文件；URL 下载使用 `(http.connected() || stream->available() > 0)` 防 TCP FIN 丢尾包；`otaBegin()` 提前失败必须 `otaAbort()` 清理 `otaInProgress`；Wi-Fi OTA 发起前清理驻留 BLE 断点且暂停前端 900ms 轮询。
4. **LittleFS 耐久性与防误操作**：跳过周期性 `POLL` 审计写盘 + `256KB` 自动轮转；录制预留 `256KB` 满盘余量；用 NVS 单调递增序号命名抓包文件防跨重启覆写；批量删文件先收集列表关闭目录迭代器再删，且保护正在录制的文件。
5. **硬件细节与 820A 蓝牙兼容**：`BOOT` 键上电按住时须松手一次再启用长按检测；RGB LED 缓存颜色变化防 RMT 阻塞；820A Android 9 遵循 `connect → 200ms → requestMtu(512) → discoverServices → PRIORITY_HIGH` 时序防 `GATT 133`。
