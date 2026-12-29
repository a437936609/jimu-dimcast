# JimuOBD BLE OTA v2 协议与 820A 车机集成规范

面向领克 820A 车机（Android 9 / SDK 28，`uestcit-dimcast` 或独立 OBD 助手 App）与 ESP32-S3 OBD 硬件之间的**生产级纯蓝牙无线升级协议**。

---

## 1. 为什么专门设计 BLE OTA v2（针对 820A 实车场景）

| 实车痛点 | BLE OTA v2 解决方案 |
|---|---|
| 1.47 MB 原始固件走蓝牙太慢 | 利用 ESP32-S3 硅片 ROM 内置 `tinfl_decompress`（占 Flash 0 字节），打包为 **`.jota`（48B 头 + RFC 1950 zlib 流）**，体积缩小约 **35.6%**（~926 KB），820A 实车约 **25–45 秒** 完成 |
| 车机同时连手机听歌/通话（A2DP/HFP 共存）易偶发丢包 | 以 **4096B（对齐 Flash 扇区）** 为块单位先暂存 RAM；每包自带 `[blockIdx:2][offset:2]` 防乱序；块末做 ROM `mz_crc32` 校验，丢包秒回 `NAK` 只重传当前 4KB（~100ms），绝不从头来 |
| 升级中途蓝牙闪断 / 切歌抖动 | 固件在 RAM 中保留会话、解压器上下文与 Flash 写入进度 **120 秒**；车机重连发相同 `BEGIN2` 自动返回上次成功偏移，直接**断点续传** |
| ESP32-S3 单天线 Wi-Fi 干扰蓝牙 | 收到 `BEGIN2` 自动关闭 Wi-Fi 并请求高速 BLE 连接参数（`7.5–15ms` 间隔、`5s` 监控超时），支持动态 `MTU=517` |
| 车机用户升级刷坏变砖 | 双 3MB OTA 槽（`app0`/`app1`）+ 全量未压缩镜像 SHA-256 校验 + Bootloader 硬件级自动回滚（新固件须 15 秒通过自检才确认） |

---

## 2. `.jota` 自描述压缩包格式（`build.ps1` 自动生成）

```text
Offset  Size   Field
0x00    4      Magic = "JOT1" (0x4A 0x4F 0x54 0x31)
0x04    4      flags (uint32 LE: bit0 = 1 表示 RFC 1950 zlib 压缩)
0x08    4      rawSize (uint32 LE: 解压后原始 .bin 字节数)
0x0C    4      payloadSize (uint32 LE: 紧随其后的 zlib 字节数)
0x10    32     rawSha256 (32 字节二进制: 原始未压缩 .bin 的 SHA-256)
0x30    N      payload (RFC 1950 zlib 流: 0x78 0x9C + deflate + 4B Big-Endian Adler-32)
```

---

## 3. GATT 服务与指令流

- 服务 UUID：`a1b20003-4a49-4d55-4f42-443030310000`
- 控制特征 `OTA_CTRL`：`a1b23001-...`（`WRITE` + `NOTIFY`）
- 数据特征 `OTA_DATA`：`a1b23002-...`（`WRITE_NR` + `WRITE`）

```mermaid
sequenceDiagram
  participant Car as 820A车机App (Android 9)
  participant ESP as ESP32-S3 OBD (NimBLE)

  Car->>ESP: connectGatt(TRANSPORT_LE) + requestMtu(512) + PRIORITY_HIGH
  Car->>ESP: AUTH -> "PIN:753050"
  ESP-->>Car: "OK:AUTHED"
  Car->>ESP: OTA_CTRL -> "BEGIN2 <xferSz> <rawSz> <rawSha256> ZLIB"
  Note over ESP: 自动关Wi-Fi · 停CAN写入 · 设7.5-15ms连接间隔
  ESP-->>Car: "READY <chunkMax> 4096 <resumeOffset> <startBlockIdx>"

  loop 每个 4096B 块 (blockIdx)
    Car->>ESP: OTA_DATA (WriteNoRsp) [blkIdx:u16][off:u16][payload...]
    Car->>ESP: OTA_CTRL -> "COMMIT <blkIdx> <blkLen> <crc32Hex>"
    alt 位图完整 且 ROM CRC-32 匹配
      Note over ESP: ROM tinfl解压 -> SHA-256 -> 写入备用OTA槽
      ESP-->>Car: "ACK <blkIdx> <newTransferred>"
    else 丢包 或 CRC-32 不匹配
      ESP-->>Car: "NAK <blkIdx> MISSING|CRC"
      Note over Car: 仅重发当前 4KB 块 (~100ms)
    end
  end

  Car->>ESP: OTA_CTRL -> "END"
  Note over ESP: 校验 zlib EOF + rawSize + 全量 SHA-256 -> 切槽
  ESP-->>Car: "OK:REBOOTING"
```

---

## 4. 车机侧一键云端升级闭环（面向普通车主）

1. 在电脑执行 `.\hardware\jimu-obd\scripts\build.ps1 -WhatsNew "更新说明"`，生成 `.jota`（约 950 KB）、`.bin` 与 `manifest.json`；
2. 上传至固件分发后台（阿里云 OSS/CDN 短时预签名清单 `https://jimu.uestcit.com/api/ota/obd/latest.json`）或静态托管目录；
3. **车机零联网权限下的两条无损升级路径**：
   - **本地 `.jota` 纯蓝牙直刷**：在车机「积木仪表投屏 → OBD 蓝牙硬件」中选择本地/U 盘 `.jota`（或接收外部下载器通过 `ACTION_OBD_BLE_OTA` 授权传入的 `content://` URI），由内置纯 Java 引擎 [`JimuObdBleManager`](../../../app/src/main/java/com/uestcit/jimu/dimcast/ble/JimuObdBleManager.java) 经蓝牙静默刷入并重启验证；
   - **蓝牙指令触发 ESP32 云端自拉**：在车机端点击「蓝牙触发设备云端 OTA」，经 `CHR_WIFI_CTRL` 下发 `OTA_URL:...`，由 ESP32-S3 自身连接 STA 热点拉取阿里云 OSS 签名 `.jota` 完成升级。
4. 独立 Kotlin 社区参考客户端保留于 [JimuObdBleOtaClient.kt](../clients/android/JimuObdBleOtaClient.kt)。
