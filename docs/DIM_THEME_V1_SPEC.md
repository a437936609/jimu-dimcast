# `dim-theme/v1` 开放式仪表主题开发者规范

适用于领克 820A（`dcy11_a1`，Android 9 SDK 28，`Display 1` HDMI `1920×720`）积木仪表投屏引擎（`com.uestcit.jimu.dimcast ≥ 1.5.9`，向后兼容 `1.3.0+`）。

## 1. 双格式封装结构

| 格式 | 后缀 | 清单位置 | 资源目录 |
|---|---|---|---|
| 独立仪表包 | `.dimtheme`（ZIP） | `dim-theme.json` | `assets/*` |
| 中控主题内嵌 | `.xtz`（ZIP） | `dim/dim-theme.json` | `dim/assets/*` |
| 目录调试态 | 文件夹 | `dim-theme.json` 或 `dim/dim-theme.json` | 同级 `assets/*` |

**安全与体积上限**（由引擎 `DimThemePackageReader` 与离线校验脚本 `scripts/verify-dim-theme.py`、以及网页主题设计器 `dim-schema.js` 共同强制执行）：
- 禁止绝对路径、盘符、以及任何包含 `..` 的路径（防 Zip Slip）。
- `dim-theme.json` ≤ **256 KB**
- 单张图片（`.png` / `.jpg` / `.jpeg` / `.webp`）≤ **8 MB**（背景建议 `1920×720` JPEG）
- 单个字体（`.ttf` / `.otf`）≤ **4 MB**（通过顶层 `fonts` 映射声明并引用）
- 驻车循环视频（`.mp4`）≤ **24 MB**（引擎流式解压至 `cacheDir/dim_video/`，不入 Java 堆）

## 2. 弧形画布与原车 MCU 安全区（A–H）

画布固定逻辑尺寸 `1920×720`。实车弧形可见外框、A–H 分级叠加层与 **8 个细节子区** 统一记录在 `dim-geometry.json`。
- **实底遮挡估计（A 顶部状态区 / H 底部状态栏）**：建议完全避开主信息。
- **半透/文字叠加参考（B–G）**：底图可连续绘制，关键文字酌情避让。
- 中央推荐主视区：约 `x: 480..1440, y: 290..595`。
- 离线校验：
  ```bash
  python scripts/verify-dim-theme.py path/to/theme.dimtheme
  ```

## 3. 顶层 Schema（含 `1.3.0` 可选增强字段）

```json
{
  "schema": "dim-theme/v1",
  "id": "telemetry_sport",
  "name": "性能车况 HUD",
  "author": "Jimu",
  "version": "1.0.0",
  "canvas": { "width": 1920, "height": 720 },
  "capabilities": { "supportsTheme": true, "supportsMapOverlay": true },
  "tokens": {
    "day": { "bgTop": "#09111C", "bgBottom": "#060A12", "accent": "#38BDF8", "text": "#F8FAFC", "muted": "#94A3B8", "pillBg": "#CC0B1320", "pillBorder": "#6638BDF8" },
    "night": { "bgTop": "#04080F", "bgBottom": "#020409", "accent": "#22D3EE", "text": "#CBD5E1", "muted": "#64748B", "pillBg": "#DD060B14", "pillBorder": "#5522D3EE" }
  },
  "driveModeTokens": {
    "ECO": { "accent": "#22C55E", "pillBorder": "#6622C55E" },
    "SPORT": { "accent": "#FF3B30", "pillBorder": "#AAFF3B30" },
    "SNOW": { "accent": "#60A5FA", "pillBorder": "#6660A5FA" }
  },
  "fonts": {
    "display": "assets/hud.ttf"
  },
  "themeMode": {
    "background": {
      "type": "gradient",
      "topColor": "$bgTop",
      "bottomColor": "$bgBottom",
      "accentGlow": "$accent",
      "blurAlbumArtFallback": false,
      "scrimColor": "#26000000"
    },
    "layers": []
  },
  "mapOverlayMode": {
    "viewport": { "x": 360, "y": 0, "w": 1200, "h": 720, "borderRadius": 24, "dimScrim": 0.1 },
    "layers": []
  }
}
```

- 颜色支持 `#RGB`、`#RRGGBB`、`#AARRGGBB` 与 `$tokenName` 引用；解析优先级：`driveModeTokens[当前驾驶模式]` → `tokens.night/day` → 默认色。
- `themeMode.background.type` 支持 `"gradient"` | `"color"` | `"image"`；`blurAlbumArtFallback: true` 时在播放音乐且无实图（或渐变/纯色底）时自动绘制专辑封面柔焦暗底。
- 可选 `parkVideoSrc`（如 `"assets/park_loop.mp4"`）：**仅在满足引擎安全硬门禁时静音循环播放**，否则自动回退静态底图/渐变。

## 4. 支持的图层类型（`layer.type`）

| 类型 | 用途 | 关键字段 |
|---|---|---|
| `clock` | 时钟 / 日期 | `format`（Java `SimpleDateFormat`）, `font`, `size`, `color`, `align` |
| `text` | 动态绑定文本 | `bind`（`{{token}}` 模板，自动裁剪悬空分隔符）, `font`, `warnWhen`, `warnColor` |
| `lyric` | 卡拉 OK 歌词（1–3 行） | `lines` (`1|2|3`), `showTranslation`, `showTitleWhenNoLyric`, `dimColor`, `highlightColor`, `background`, `borderColor`, `radius`, `font` |
| `cover_art` | 专辑封面 | `radius`, `spinWhenPlaying`（行车自动停转） |
| `progress` | 线性进度条 | `valueBind`, `min`, `max`, `color`, `highlightColor`, `radius`, `warnThreshold`, `warnDirection`, `warnColor`, `warnWhen` |
| `vehicle_gauge` | 270° 弧形仪表 | `valueBind`, `min`, `max`, `strokeWidth`, `size`, `format`, `font`, `color`, `highlightColor`, `warnThreshold`, `warnDirection`, `warnColor`, `warnWhen` |
| `spectrum` | 音频频谱条 | `color`, `highlightColor`（行车/非 P 档自动静帧） |
| `navi_arrow` | 导航转向箭头 | 自动解析 `ecarx.naviservice` 下发的 `arrowSvg`（无 SVG 时回退矢量箭头）, `highlightColor` |
| `map` | 导航地图镂空开窗 | 投屏时在全屏主题态镂空透出高德地图，`radius`, `borderColor`, `borderWidth`, `src`（占位图） |
| `svg_path` | 矢量线/图形 | `pathData`, `strokeColor`, `strokeWidth`, `color`, `alpha` |
| `image` | 静态贴图 | `src`（如 `assets/badge.png`）, `alpha` |
| `shape` | 圆角矩形/底框 | `background`, `borderColor`, `borderWidth`, `radius`, `warnWhen`, `warnColor` |
| `group` | 容器（最大嵌套 4 层） | `children[]`（子坐标相对于组左上角） |

> 所有图层均支持可选 `"hidden": true` 在预览与车机渲染中临时隐藏（同时跳过 `TightBounds` 计算）。

## 5. 可用模板变量（`{{token}}`）与数值绑定（`valueBind`）

> [!TIP]
> 完整信号量纲、底层 VHAL / AdaptAPI 属性映射、采样模式与实车避坑细节请参阅 **[领克 820A 车载全量信号字典与读取规范](VEHICLE_SIGNALS_REFERENCE.md)**。

- **音乐 / 歌词**：`music.title`、`music.artist`、`music.album`、`music.sourcePkg`、`music.progressPct`*、`lyric.curr`、`lyric.prev`、`lyric.next`、`lyric.trans`、`lyric.progressPct`*
- **时间**：`time.hhmm`、`time.date`
- **导航 TBT（`ecarx.naviservice ≥ vc1147`）**：`navi.roadName`、`navi.curRoadName`、`navi.nextTurnDistM`*、`navi.nextTurnDistLabel`、`navi.remainDistM`*、`navi.remainDistLabel`、`navi.remainTimeSec`*、`navi.etaLabel`、`navi.turnId`、`navi.cameraDistM`*、`navi.cameraSpeed`*、`navi.sapaName`、`navi.sapaDistM`*、`navi.laneCount`
- **动力 / 车况（820A 推荐可用）**：`vehicle.speed`*、`vehicle.driveMode`、`vehicle.driveModeLabel`、`vehicle.odometerKm`*、`vehicle.tempAmbient`*、`vehicle.tempIndoor`*、`vehicle.ignitionState`、`vehicle.oilLevel`
- **胎压 / 车身 / 车窗（820A 推荐可用）**：`vehicle.tireFL`*、`vehicle.tireFR`*、`vehicle.tireRL`*、`vehicle.tireRR`*（缺失/超期统一输出 `"--"`）、`vehicle.tireWarn`、`vehicle.doorOpen`、`vehicle.doorLabel`、`vehicle.winFL`*、`vehicle.winFR`*、`vehicle.winRL`*、`vehicle.winRR`*、`vehicle.windowOpen`、`vehicle.windowLabel`
- **空调 / 空气质量（AQI / PM2.5 / CO₂）**：`vehicle.aqiAmbient`*、`vehicle.aqiIndoor`*、`vehicle.aqiAmbientLevel`、`vehicle.aqiIndoorLevel`、`vehicle.pm25Ambient`*、`vehicle.pm25Indoor`*、`vehicle.co2Indoor`*、`vehicle.rain`*、`vehicle.hvacPower`、`vehicle.hvacAuto`、`vehicle.hvacFan`*（`0..9`，`10=AUTO`）、`vehicle.hvacCirc`、`vehicle.hvacTempDriver`*、`vehicle.hvacTempPass`*
- **能耗 / 行程（燃油 & PHEV/EV 保留）**：`vehicle.fuelPct`*、`vehicle.rangeKm`*、`vehicle.rangeFuelKm`*、`vehicle.avgFuel`*、`vehicle.tripFuel`*、`vehicle.tripDistKm`*、`vehicle.tripDurationSec`*、`vehicle.evPct`*（PHEV）、`vehicle.rangeEvKm`*（PHEV）、`vehicle.avgEle`*（PHEV）、`vehicle.avgFeedback`*（PHEV）、`vehicle.tripEle`*（PHEV）、`vehicle.tripElePct`*（PHEV）、`vehicle.chargeRate`*（PHEV）、`vehicle.chargeConnected`（PHEV）
- **警示 / 底盘控制 / 舒适 / 网联 / 天气（820A 推荐可用）**：
  - **主动报警**：`vehicle.warnFuelLow`、`vehicle.warnEvLow`（PHEV）、`vehicle.warnOilPressure`、`vehicle.warnCoolantHigh`、`vehicle.warnTransTempHigh`、`vehicle.warnSteeringFault`、`vehicle.warnTransmissionFault`、`vehicle.warnActive`
  - **底盘与限速**：`vehicle.escMode`、`vehicle.hdc`、`vehicle.speedLimit`*（`0` 视作无信号输出 `""` / fallback）、`vehicle.speeding`
  - **舒适与车身电气**：`vehicle.seatHeatDriver`*、`vehicle.seatHeatPass`*、`vehicle.seatVentDriver`*、`vehicle.seatVentPass`*、`vehicle.steeringHeat`、`vehicle.steeringHeatLevel`*（`0..3`，`4=AUTO`）、`vehicle.sunroofPos`*（兼容别名 `vehicle.sunroof`）、`vehicle.sunroofOpen`、`vehicle.wpcState`
  - **网联与手机互联**：`vehicle.cellularSignal`*、`vehicle.phoneConnected`、`vehicle.phoneBatteryPct`*（兼容别名 `system.cellularSignal`、`system.phoneConnected`、`system.phoneBatteryPct`）
  - **原车天气（`com.ecarx.smartcloud`）**：`weather.phenomena`、`weather.humidity`*、`weather.code`、`weather.city`
- **820A DCY11-753 不可用兼容字段（31 项 `dcy11Supported: false`，设计器默认隐藏，校验器输出 warning，保留跨固件扩展能力）**：
  - `vehicle.gear`、`vehicle.rpm`*、`vehicle.coolantTemp`*、`vehicle.handbrake`、`vehicle.allLocked`、`vehicle.lockLabel`、`vehicle.engineState`、`vehicle.tripDistDayKm`*、`vehicle.tripDistEleKm`*、`vehicle.tripDistFuelKm`*、`vehicle.oilTemp`*、`vehicle.acceleratorPct`*、`vehicle.brakePct`*、`vehicle.steeringAngle`*、`vehicle.accel`*、`vehicle.beltDriver`、`vehicle.beltPassenger`、`vehicle.beltUnbuckled`、`vehicle.passengerOccupied`、`vehicle.beltRow2Left`、`vehicle.beltRow2Center`、`vehicle.beltRow2Right`、`vehicle.lightLeftTurn`、`vehicle.lightRightTurn`、`vehicle.hazard`、`vehicle.lightHighBeam`、`vehicle.lightLowBeam`、`vehicle.lightPosition`、`vehicle.lightFogFront`、`vehicle.lightFogRear`、`vehicle.autoHold`
- 带 `*` 号的字段同时支持作为 `progress` / `vehicle_gauge` 的 `valueBind`。

## 6. 条件渲染（`when` / `warnWhen`）与路口放大图避让（`adjustWhen`）

```json
"when": {
  "musicActive": true,
  "playing": true,
  "navigating": false,
  "cruising": false,
  "crossView": false,
  "nightMode": false,
  "gear": "P",
  "doorOpen": false,
  "windowOpen": false,
  "tireAlert": false,
  "hasCamera": false,
  "driveMode": "SPORT,POWER",
  "beltUnbuckled": false,
  "charging": false,
  "warnActive": false,
  "lightLeftTurn": false,
  "lightRightTurn": false,
  "hazard": false,
  "lightHighBeam": false,
  "lightLowBeam": false,
  "lightPosition": false,
  "lightFogFront": false,
  "lightFogRear": false,
  "autoHold": false,
  "escSport": false,
  "hdc": false,
  "seatHeatActive": false,
  "seatVentActive": false,
  "steeringHeat": false,
  "sunroofOpen": false,
  "speeding": false,
  "wpcCharging": false,
  "handbrake": false,
  "allLocked": false,
  "engineRunning": false,
  "phoneConnected": false
},
"adjustWhen": { "crossView": { "x": 510, "w": 750, "alpha": 0.9 } }
```

- `gear` 与 `driveMode` 支持逗号分隔多选（如 `"D,1,2,3"` / `"SPORT,SPORT+,POWER"`）；`turnLeft`/`turnRight` 为 `lightLeftTurn`/`lightRightTurn` 兼容别名。
- 820A DCY11-753 上以下 `when` 条件默认隐藏并触发校验 warning（仅在跨车型兼容开关打开后展示）：`gear`、`beltUnbuckled`、`lightLeftTurn`、`lightRightTurn`、`turnLeft`、`turnRight`、`hazard`、`lightHighBeam`、`lightLowBeam`、`lightPosition`、`lightFogFront`、`lightFogRear`、`autoHold`、`handbrake`、`allLocked`、`engineRunning`。

## 7. 安全硬门禁（主题 JSON 不可绕过）

- `parkVideoSrc` 静音循环视频采用 **fail-closed** 策略：仅在 `effectiveMode == THEME && gear == "P" && 0 <= speed <= 0.5 km/h` 且速度与档位时间戳新鲜（≤ `3.5s`）时允许运行；速度未知（`NaN`）、信号陈旧、档位未知/离 P 或车速 > 0.5 km/h 立即停止并释放 `MediaPlayer`。
- `cover_art` 旋转与 `spectrum` 频谱动画同样在行车/非 P 档下自动停转或静帧。
- 夜间模式下自动叠加系统亮度系数（`nightDimFactor`，默认 `0.58`，用户可在设置端 `0%..100%` 微调，其中 `100%` 为不压暗、`0%` 为最大压暗）。
