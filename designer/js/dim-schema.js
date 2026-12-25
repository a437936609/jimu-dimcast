/**
 * dim-theme/v1 单一权威契约与纯函数内核（纯前端零外部依赖）。
 * 供 dim-editor.js、dim-preview-renderer.js、dim-presets.js、ai-prompt.js 共用，
 * 避免网页编辑器、提示词文档与车机引擎（com.uestcit.jimu.dimcast）再次漂移。
 */

export const CANVAS_W = 1920;
export const CANVAS_H = 720;

export const DIM_LIMITS = {
  maxJsonBytes: 256 * 1024,
  maxImageBytes: 8 * 1024 * 1024,
  maxFontBytes: 4 * 1024 * 1024,
  maxVideoBytes: 24 * 1024 * 1024,
  maxLayers: 128,
  maxGroupDepth: 4,
  maxParkSpeedKmh: 0.5,
};

export const DIM_ALLOWED_EXTS = [".png", ".jpg", ".jpeg", ".webp", ".ttf", ".otf", ".mp4"];
export const DIM_ID_RE = /^[A-Za-z0-9_-]{1,48}$/;

export const DIM_LAYER_TYPES = [
  { type: "lyric", label: "歌词组件", desc: "支持 1–3 行、译文与卡拉 OK 进度", supportsDimcast13: true },
  { type: "clock", label: "时钟 / 日期", desc: "支持 SimpleDateFormat 与自定义字体", supportsDimcast13: true },
  { type: "text", label: "动态文本", desc: "绑定 135 个车机变量，缺信号自动清洗", supportsDimcast13: true },
  { type: "cover_art", label: "专辑封面", desc: "可设驻车旋转（行车安全停转）", supportsDimcast13: true },
  { type: "progress", label: "进度条", desc: "支持播放进度/油电量与阈值告警色", supportsDimcast13: true },
  { type: "vehicle_gauge", label: "车况弧表", desc: "270° 弧形仪表，支持阈值/条件变色", supportsDimcast13: true },
  { type: "spectrum", label: "音频频谱", desc: "驻车律动、行车自动静帧", supportsDimcast13: true },
  { type: "navi_arrow", label: "导航转向箭头", desc: "对接 naviservice ≥ vc1147 arrowSvg", supportsDimcast13: true },
  { type: "map", label: "导航地图", desc: "投屏时镂空透出高德地图，未投屏时展示占位/背景", supportsDimcast13: true },
  { type: "svg_path", label: "矢量路径", desc: "HUD 折线/装饰框，支持 M/L/H/V/C/Q/Z", supportsDimcast13: true },
  { type: "shape", label: "圆角底框", desc: "分组背景板、徽章底托与告警框", supportsDimcast13: true },
  { type: "image", label: "贴图图层", desc: "PNG/JPG/WEBP ≤8MB，支持透明通道", supportsDimcast13: true },
  { type: "group", label: "组合容器", desc: "相对坐标，最多嵌套 4 层", supportsDimcast13: true },
];

export const DIM_LAYER_TYPE_SET = new Set(DIM_LAYER_TYPES.map((t) => t.type));

export const DRIVE_MODES = [
  "ECO",
  "COMFORT",
  "SPORT",
  "SPORT+",
  "SNOW",
  "OFFROAD",
  "PURE",
  "HYBRID",
  "POWER",
  "SAVE",
  "PHEV",
  "AWD",
  "eAWD",
  "MUD",
  "ROCK",
  "SAND",
  "HDC",
  "ECO-HEV",
  "ECO+",
  "NORMAL",
  "CUSTOM",
];

export const GEAR_OPTIONS = [
  { value: "", label: "任意档位" },
  { value: "P", label: "仅 P 档（驻车）" },
  { value: "R", label: "仅 R 档（倒车）" },
  { value: "N", label: "仅 N 档（空档）" },
  { value: "D", label: "仅 D 档（前进）" },
  { value: "D,1,2,3,4,5,6,7,8", label: "行驶档（D / M1–M8）" },
];

/**
 * 全量模板变量（100% 镜像 DimTemplateBinder.java）。
 * powertrain: "all" | "ice" | "phev"
 */
export const DIM_TOKENS = [
  // 音乐 / 歌词
  { key: "music.title", label: "歌名", group: "音乐歌词", sample: "FANCY", numeric: false, powertrain: "all" },
  { key: "music.artist", label: "歌手", group: "音乐歌词", sample: "TWICE", numeric: false, powertrain: "all" },
  { key: "music.album", label: "专辑", group: "音乐歌词", sample: "FANCY YOU", numeric: false, powertrain: "all" },
  { key: "music.sourcePkg", label: "音源包名", group: "音乐歌词", sample: "com.uestcit.jimu.music", numeric: false, powertrain: "all" },
  { key: "music.progressPct", label: "播放进度%", group: "音乐歌词", sample: "45", numeric: true, min: 0, max: 100, unit: "%", powertrain: "all" },
  { key: "lyric.curr", label: "当前歌词", group: "音乐歌词", sample: "晚风穿过城市霓虹", numeric: false, powertrain: "all" },
  { key: "lyric.prev", label: "上一句歌词", group: "音乐歌词", sample: "夜色慢慢落下来", numeric: false, powertrain: "all" },
  { key: "lyric.next", label: "下一句歌词", group: "音乐歌词", sample: "我们沿着海岸线前行", numeric: false, powertrain: "all" },
  { key: "lyric.trans", label: "歌词译文", group: "音乐歌词", sample: "Evening breeze through neon lights", numeric: false, powertrain: "all" },
  { key: "lyric.progressPct", label: "本句进度%", group: "音乐歌词", sample: "58", numeric: true, min: 0, max: 100, unit: "%", powertrain: "all" },
  // 时间
  { key: "time.hhmm", label: "时间 HH:mm", group: "时间", sample: "19:14", numeric: false, powertrain: "all" },
  { key: "time.date", label: "日期与星期", group: "时间", sample: "12月20日 星期日", numeric: false, powertrain: "all" },
  // 导航 TBT（naviservice >= vc1147）
  { key: "navi.roadName", label: "下一路口/路名", group: "导航 TBT", sample: "滨海大道", numeric: false, powertrain: "all" },
  { key: "navi.curRoadName", label: "当前道路", group: "导航 TBT", sample: "天府大道中段", numeric: false, powertrain: "all" },
  { key: "navi.nextTurnDistM", label: "下个转向(m)", group: "导航 TBT", sample: "350", numeric: true, min: 0, max: 5000, unit: "m", powertrain: "all" },
  { key: "navi.nextTurnDistLabel", label: "转向距离文案", group: "导航 TBT", sample: "350 m", numeric: false, powertrain: "all" },
  { key: "navi.remainDistM", label: "剩余里程(m)", group: "导航 TBT", sample: "12400", numeric: true, min: 0, max: 100000, unit: "m", powertrain: "all" },
  { key: "navi.remainDistLabel", label: "剩余里程文案", group: "导航 TBT", sample: "12.4 km", numeric: false, powertrain: "all" },
  { key: "navi.remainTimeSec", label: "剩余时间(s)", group: "导航 TBT", sample: "1080", numeric: true, min: 0, max: 14400, unit: "s", powertrain: "all" },
  { key: "navi.etaLabel", label: "ETA 文案", group: "导航 TBT", sample: "18 分钟", numeric: false, powertrain: "all" },
  { key: "navi.turnId", label: "转向 ID", group: "导航 TBT", sample: "2", numeric: false, powertrain: "all" },
  { key: "navi.cameraDistM", label: "电子眼距离(m)", group: "导航 TBT", sample: "280", numeric: true, min: 0, max: 1000, unit: "m", powertrain: "all" },
  { key: "navi.cameraSpeed", label: "限速值", group: "导航 TBT", sample: "80", numeric: true, min: 20, max: 130, unit: "km/h", powertrain: "all" },
  { key: "navi.sapaName", label: "前方服务区", group: "导航 TBT", sample: "永兴服务区", numeric: false, powertrain: "all" },
  { key: "navi.sapaDistM", label: "服务区距离(m)", group: "导航 TBT", sample: "6800", numeric: true, min: 0, max: 50000, unit: "m", powertrain: "all" },
  { key: "navi.laneCount", label: "推荐车道数", group: "导航 TBT", sample: "4", numeric: false, powertrain: "all" },
  // 动力 / 车况
  { key: "vehicle.speed", label: "车速 km/h", group: "动力车况", sample: "0", numeric: true, min: 0, max: 240, unit: "km/h", powertrain: "all" },
  { key: "vehicle.gear", label: "档位 [820A无源]", group: "动力车况", sample: "P", numeric: false, powertrain: "all", dcy11Supported: false },
  { key: "vehicle.driveMode", label: "驾驶模式码", group: "动力车况", sample: "SPORT", numeric: false, powertrain: "all" },
  { key: "vehicle.driveModeLabel", label: "驾驶模式名", group: "动力车况", sample: "SPORT", numeric: false, powertrain: "all" },
  { key: "vehicle.rpm", label: "发动机转速 [820A无源]", group: "动力车况", sample: "850", numeric: true, min: 0, max: 7000, unit: "RPM", powertrain: "all", dcy11Supported: false },
  { key: "vehicle.fuelPct", label: "燃油百分比", group: "动力车况", sample: "72", numeric: true, min: 0, max: 100, unit: "%", powertrain: "all" },
  { key: "vehicle.evPct", label: "动力电池%", group: "动力车况", sample: "84", numeric: true, min: 0, max: 100, unit: "%", powertrain: "phev" },
  { key: "vehicle.rangeKm", label: "综合续航 km", group: "动力车况", sample: "418", numeric: true, min: 0, max: 800, unit: "KM", powertrain: "all" },
  { key: "vehicle.odometerKm", label: "总里程 km", group: "动力车况", sample: "18240", numeric: true, min: 0, max: 200000, unit: "KM", powertrain: "all" },
  { key: "vehicle.tempAmbient", label: "车外温度 ℃", group: "动力车况", sample: "18.5", numeric: true, min: -40, max: 60, unit: "℃", powertrain: "all" },
  { key: "vehicle.tempIndoor", label: "车内温度 ℃", group: "动力车况", sample: "22", numeric: true, min: -20, max: 60, unit: "℃", powertrain: "all" },
  { key: "vehicle.coolantTemp", label: "冷却液温 ℃ [820A无源]", group: "动力车况", sample: "89", numeric: true, min: 0, max: 130, unit: "℃", powertrain: "all", dcy11Supported: false },
  { key: "vehicle.handbrake", label: "电子手刹 [820A无源]", group: "动力车况", sample: "拉起", numeric: false, powertrain: "all", dcy11Supported: false },
  // 胎压 / 车身 / 车窗门锁
  { key: "vehicle.tireFL", label: "左前胎压 kPa", group: "胎压车身", sample: "242", numeric: true, min: 150, max: 350, unit: "kPa", powertrain: "all" },
  { key: "vehicle.tireFR", label: "右前胎压 kPa", group: "胎压车身", sample: "241", numeric: true, min: 150, max: 350, unit: "kPa", powertrain: "all" },
  { key: "vehicle.tireRL", label: "左后胎压 kPa", group: "胎压车身", sample: "245", numeric: true, min: 150, max: 350, unit: "kPa", powertrain: "all" },
  { key: "vehicle.tireRR", label: "右后胎压 kPa", group: "胎压车身", sample: "244", numeric: true, min: 150, max: 350, unit: "kPa", powertrain: "all" },
  { key: "vehicle.tireWarn", label: "胎压告警", group: "胎压车身", sample: "正常", numeric: false, powertrain: "all" },
  { key: "vehicle.doorOpen", label: "门是否打开", group: "胎压车身", sample: "false", numeric: false, powertrain: "all" },
  { key: "vehicle.doorLabel", label: "车门状态文案", group: "胎压车身", sample: "", numeric: false, powertrain: "all" },
  { key: "vehicle.allLocked", label: "是否全锁 [820A无源]", group: "胎压车身", sample: "true", numeric: false, powertrain: "all", dcy11Supported: false },
  { key: "vehicle.lockLabel", label: "门锁状态文案 [820A无源]", group: "胎压车身", sample: "已落锁", numeric: false, powertrain: "all", dcy11Supported: false },
  { key: "vehicle.winFL", label: "左前窗%", group: "胎压车身", sample: "0", numeric: true, min: 0, max: 100, unit: "%", powertrain: "all" },
  { key: "vehicle.winFR", label: "右前窗%", group: "胎压车身", sample: "0", numeric: true, min: 0, max: 100, unit: "%", powertrain: "all" },
  { key: "vehicle.winRL", label: "左后窗%", group: "胎压车身", sample: "0", numeric: true, min: 0, max: 100, unit: "%", powertrain: "all" },
  { key: "vehicle.winRR", label: "右后窗%", group: "胎压车身", sample: "0", numeric: true, min: 0, max: 100, unit: "%", powertrain: "all" },
  { key: "vehicle.windowOpen", label: "窗是否打开", group: "胎压车身", sample: "false", numeric: false, powertrain: "all" },
  { key: "vehicle.windowLabel", label: "车窗状态文案", group: "胎压车身", sample: "", numeric: false, powertrain: "all" },
  // 空调 / AQI
  { key: "vehicle.aqiAmbient", label: "车外 AQI", group: "空调 AQI", sample: "58", numeric: true, min: 0, max: 300, unit: "AQI", powertrain: "all" },
  { key: "vehicle.aqiIndoor", label: "车内 AQI", group: "空调 AQI", sample: "16", numeric: true, min: 0, max: 300, unit: "AQI", powertrain: "all" },
  { key: "vehicle.aqiAmbientLevel", label: "车外空气等级", group: "空调 AQI", sample: "良", numeric: false, powertrain: "all" },
  { key: "vehicle.aqiIndoorLevel", label: "车内空气等级", group: "空调 AQI", sample: "优", numeric: false, powertrain: "all" },
  { key: "vehicle.hvacPower", label: "空调电源", group: "空调 AQI", sample: "开", numeric: false, powertrain: "all" },
  { key: "vehicle.hvacAuto", label: "空调 AUTO", group: "空调 AQI", sample: "AUTO", numeric: false, powertrain: "all" },
  { key: "vehicle.hvacFan", label: "空调风量", group: "空调 AQI", sample: "3", numeric: true, min: 0, max: 10, unit: "档", powertrain: "all" },
  { key: "vehicle.hvacCirc", label: "内外循环", group: "空调 AQI", sample: "内循环", numeric: false, powertrain: "all" },
  { key: "vehicle.hvacTempDriver", label: "主驾设定温", group: "空调 AQI", sample: "22", numeric: true, min: 15, max: 30, unit: "℃", powertrain: "all" },
  { key: "vehicle.hvacTempPass", label: "副驾设定温", group: "空调 AQI", sample: "23", numeric: true, min: 15, max: 30, unit: "℃", powertrain: "all" },
  { key: "vehicle.pm25Ambient", label: "车外 PM2.5", group: "空调 AQI", sample: "28", numeric: true, min: 0, max: 500, unit: "μg/m³", powertrain: "all" },
  { key: "vehicle.pm25Indoor", label: "车内 PM2.5", group: "空调 AQI", sample: "6", numeric: true, min: 0, max: 500, unit: "μg/m³", powertrain: "all" },
  { key: "vehicle.co2Indoor", label: "车内 CO₂", group: "空调 AQI", sample: "620", numeric: true, min: 300, max: 5000, unit: "ppm", powertrain: "all" },
  { key: "vehicle.rain", label: "雨量", group: "空调 AQI", sample: "0", numeric: true, min: 0, max: 100, unit: "", powertrain: "all" },
  // 能耗 / 行程 / 油温（ITripData + VHAL）
  { key: "vehicle.rangeFuelKm", label: "燃油续航 km", group: "能耗行程", sample: "351", numeric: true, min: 0, max: 1200, unit: "KM", powertrain: "all" },
  { key: "vehicle.rangeEvKm", label: "纯电续航 km", group: "能耗行程", sample: "67", numeric: true, min: 0, max: 300, unit: "KM", powertrain: "phev" },
  { key: "vehicle.avgFuel", label: "平均油耗", group: "能耗行程", sample: "6.8", numeric: true, min: 0, max: 30, unit: "L/100km", powertrain: "all" },
  { key: "vehicle.avgEle", label: "平均电耗", group: "能耗行程", sample: "14.2", numeric: true, min: 0, max: 50, unit: "kWh/100km", powertrain: "phev" },
  { key: "vehicle.avgFeedback", label: "平均能量回收", group: "能耗行程", sample: "2.4", numeric: true, min: 0, max: 30, unit: "kWh", powertrain: "phev" },
  { key: "vehicle.tripFuel", label: "本次总油耗 L", group: "能耗行程", sample: "0.3", numeric: true, min: 0, max: 200, unit: "L", powertrain: "all" },
  { key: "vehicle.tripEle", label: "本次总电耗 kWh", group: "能耗行程", sample: "0.0", numeric: true, min: 0, max: 200, unit: "kWh", powertrain: "phev" },
  { key: "vehicle.tripDistKm", label: "本次里程 km（由m换算）", group: "能耗行程", sample: "2.3", numeric: true, min: 0, max: 1000, unit: "KM", powertrain: "all" },
  { key: "vehicle.tripDistDayKm", label: "今日里程 km [820A恒0]", group: "能耗行程", sample: "0", numeric: true, min: 0, max: 1000, unit: "KM", powertrain: "all", dcy11Supported: false },
  { key: "vehicle.tripElePct", label: "纯电占比%", group: "能耗行程", sample: "62", numeric: true, min: 0, max: 100, unit: "%", powertrain: "phev" },
  { key: "vehicle.oilTemp", label: "机油温度 ℃ (VHAL) [820A无源]", group: "能耗行程", sample: "98", numeric: true, min: 0, max: 160, unit: "℃", powertrain: "all", dcy11Supported: false },
  { key: "vehicle.chargeRate", label: "充放电率 (VHAL)", group: "能耗行程", sample: "0.0", numeric: true, min: -150, max: 150, unit: "kW", powertrain: "phev" },
  { key: "vehicle.chargeConnected", label: "充电枪连接", group: "能耗行程", sample: "未连接", numeric: false, powertrain: "phev" },
  // 动态 / 安全警示（autotask ISensor 全量）
  { key: "vehicle.acceleratorPct", label: "油门深度% [820A无源]", group: "动态警示", sample: "18", numeric: true, min: 0, max: 100, unit: "%", powertrain: "all", dcy11Supported: false },
  { key: "vehicle.brakePct", label: "刹车深度% [820A无源]", group: "动态警示", sample: "0", numeric: true, min: 0, max: 100, unit: "%", powertrain: "all", dcy11Supported: false },
  { key: "vehicle.steeringAngle", label: "方向盘转角° [820A无源]", group: "动态警示", sample: "0", numeric: true, min: -540, max: 540, unit: "°", powertrain: "all", dcy11Supported: false },
  { key: "vehicle.accel", label: "纵向加速度 [820A无源]", group: "动态警示", sample: "0.0", numeric: true, min: -10, max: 10, unit: "m/s²", powertrain: "all", dcy11Supported: false },
  { key: "vehicle.engineState", label: "发动机状态 [820A无源]", group: "动态警示", sample: "待机", numeric: false, powertrain: "all", dcy11Supported: false },
  { key: "vehicle.ignitionState", label: "电源/点火态（静止就绪亦为行驶）", group: "动态警示", sample: "行驶", numeric: false, powertrain: "all" },
  { key: "vehicle.oilLevel", label: "机油液位", group: "动态警示", sample: "正常", numeric: false, powertrain: "all" },
  { key: "vehicle.beltDriver", label: "主驾安全带 [820A无源]", group: "动态警示", sample: "已系", numeric: false, powertrain: "all", dcy11Supported: false },
  { key: "vehicle.beltPassenger", label: "副驾安全带 [820A无源]", group: "动态警示", sample: "未系", numeric: false, powertrain: "all", dcy11Supported: false },
  { key: "vehicle.beltUnbuckled", label: "主驾未系安全带 [820A无源]", group: "动态警示", sample: "false", numeric: false, powertrain: "all", dcy11Supported: false },
  { key: "vehicle.warnFuelLow", label: "低油报警", group: "动态警示", sample: "", numeric: false, powertrain: "all" },
  { key: "vehicle.warnEvLow", label: "低电报警", group: "动态警示", sample: "", numeric: false, powertrain: "phev" },
  { key: "vehicle.warnOilPressure", label: "机油压力报警", group: "动态警示", sample: "", numeric: false, powertrain: "all" },
  { key: "vehicle.warnCoolantHigh", label: "水温过高报警", group: "动态警示", sample: "", numeric: false, powertrain: "all" },
  { key: "vehicle.warnTransTempHigh", label: "变速箱高温报警", group: "动态警示", sample: "", numeric: false, powertrain: "all" },
  { key: "vehicle.warnActive", label: "任意告警激活", group: "动态警示", sample: "false", numeric: false, powertrain: "all" },
  // Phase 6 车灯 / 底盘 / 舒适 / TSR / 网联
  { key: "vehicle.lightLeftTurn", label: "左转向灯 [820A无源]", group: "车灯指示", sample: "false", numeric: false, powertrain: "all", dcy11Supported: false },
  { key: "vehicle.lightRightTurn", label: "右转向灯 [820A无源]", group: "车灯指示", sample: "false", numeric: false, powertrain: "all", dcy11Supported: false },
  { key: "vehicle.hazard", label: "双闪报警灯 [820A无源]", group: "车灯指示", sample: "false", numeric: false, powertrain: "all", dcy11Supported: false },
  { key: "vehicle.lightHighBeam", label: "远光灯 [820A无源]", group: "车灯指示", sample: "false", numeric: false, powertrain: "all", dcy11Supported: false },
  { key: "vehicle.lightLowBeam", label: "近光灯 [820A无源]", group: "车灯指示", sample: "false", numeric: false, powertrain: "all", dcy11Supported: false },
  { key: "vehicle.lightPosition", label: "示廓灯/位置灯 [820A无源]", group: "车灯指示", sample: "false", numeric: false, powertrain: "all", dcy11Supported: false },
  { key: "vehicle.lightFogFront", label: "前雾灯 [820A无源]", group: "车灯指示", sample: "false", numeric: false, powertrain: "all", dcy11Supported: false },
  { key: "vehicle.lightFogRear", label: "后雾灯 [820A无源]", group: "车灯指示", sample: "false", numeric: false, powertrain: "all", dcy11Supported: false },
  { key: "vehicle.autoHold", label: "AutoHold状态 [820A无源]", group: "底盘辅助", sample: "关", numeric: false, powertrain: "all", dcy11Supported: false },
  { key: "vehicle.escMode", label: "ESC车身稳定模式", group: "底盘辅助", sample: "正常", numeric: false, powertrain: "all" },
  { key: "vehicle.hdc", label: "HDC陡坡缓降", group: "底盘辅助", sample: "false", numeric: false, powertrain: "all" },
  { key: "vehicle.speedLimit", label: "TSR限速值", group: "底盘辅助", sample: "60", numeric: true, min: 0, max: 150, unit: "km/h", powertrain: "all" },
  { key: "vehicle.speeding", label: "超速状态", group: "底盘辅助", sample: "false", numeric: false, powertrain: "all" },
  { key: "vehicle.seatHeatDriver", label: "主驾座椅加热(4=AUTO)", group: "舒适网联", sample: "0", numeric: true, min: 0, max: 4, unit: "档", powertrain: "all" },
  { key: "vehicle.seatHeatPass", label: "副驾座椅加热(4=AUTO)", group: "舒适网联", sample: "0", numeric: true, min: 0, max: 4, unit: "档", powertrain: "all" },
  { key: "vehicle.seatVentDriver", label: "主驾座椅通风(4=AUTO)", group: "舒适网联", sample: "0", numeric: true, min: 0, max: 4, unit: "档", powertrain: "all" },
  { key: "vehicle.seatVentPass", label: "副驾座椅通风(4=AUTO)", group: "舒适网联", sample: "0", numeric: true, min: 0, max: 4, unit: "档", powertrain: "all" },
  { key: "vehicle.steeringHeat", label: "方向盘加热", group: "舒适网联", sample: "false", numeric: false, powertrain: "all" },
  { key: "vehicle.steeringHeatLevel", label: "方向盘加热档位(4=AUTO)", group: "舒适网联", sample: "0", numeric: true, min: 0, max: 4, unit: "档", powertrain: "all" },
  { key: "vehicle.tripDistEleKm", label: "本次纯电里程 km [820A恒0]", group: "能耗行程", sample: "0", numeric: true, min: 0, max: 500, unit: "KM", powertrain: "phev", dcy11Supported: false },
  { key: "vehicle.tripDistFuelKm", label: "本次燃油里程 km [820A恒0]", group: "能耗行程", sample: "0", numeric: true, min: 0, max: 1000, unit: "KM", powertrain: "all", dcy11Supported: false },
  { key: "vehicle.tripDurationSec", label: "本次行程时长(s)（由ms换算）", group: "能耗行程", sample: "2040", numeric: true, min: 0, max: 86400, unit: "s", powertrain: "all" },
  { key: "vehicle.passengerOccupied", label: "副驾有人乘员 [820A无源]", group: "动态警示", sample: "false", numeric: false, powertrain: "all", dcy11Supported: false },
  { key: "vehicle.beltRow2Left", label: "后左安全带 [820A无源]", group: "动态警示", sample: "", numeric: false, powertrain: "all", dcy11Supported: false },
  { key: "vehicle.beltRow2Center", label: "后中安全带 [820A无源]", group: "动态警示", sample: "", numeric: false, powertrain: "all", dcy11Supported: false },
  { key: "vehicle.beltRow2Right", label: "后右安全带 [820A无源]", group: "动态警示", sample: "", numeric: false, powertrain: "all", dcy11Supported: false },
  { key: "vehicle.warnSteeringFault", label: "转向助力故障报警 [820A无源]", group: "动态警示", sample: "", numeric: false, powertrain: "all", dcy11Supported: false },
  { key: "vehicle.warnTransmissionFault", label: "变速箱故障报警 [820A无源]", group: "动态警示", sample: "", numeric: false, powertrain: "all", dcy11Supported: false },
  { key: "weather.phenomena", label: "天气现象", group: "环境天气", sample: "晴", numeric: false, powertrain: "all" },
  { key: "weather.humidity", label: "空气湿度%", group: "环境天气", sample: "52", numeric: true, min: 0, max: 100, unit: "%", powertrain: "all" },
  { key: "weather.code", label: "天气代码", group: "环境天气", sample: "100", numeric: false, powertrain: "all" },
  { key: "weather.city", label: "定位城市", group: "环境天气", sample: "成都", numeric: false, powertrain: "all" },
  { key: "vehicle.sunroofPos", label: "天窗开启比例%", group: "舒适网联", sample: "0", numeric: true, min: 0, max: 100, unit: "%", powertrain: "all" },
  { key: "vehicle.sunroofOpen", label: "天窗开启状态", group: "舒适网联", sample: "false", numeric: false, powertrain: "all" },
  { key: "vehicle.wpcState", label: "无线充电状态", group: "舒适网联", sample: "未探测", numeric: false, powertrain: "all" },
  { key: "vehicle.cellularSignal", label: "车机蜂窝信号", group: "舒适网联", sample: "4", numeric: true, min: 0, max: 4, unit: "格", powertrain: "all" },
  { key: "vehicle.phoneConnected", label: "手机蓝牙连接", group: "舒适网联", sample: "未连接", numeric: false, powertrain: "all" },
  { key: "vehicle.phoneBatteryPct", label: "手机电池电量%", group: "舒适网联", sample: "85", numeric: true, min: 0, max: 100, unit: "%", powertrain: "all" },
];

export const VALUE_BIND_OPTIONS = DIM_TOKENS.filter((t) => t.numeric);
export const DCY11_UNSUPPORTED_KEYS = new Set(
  DIM_TOKENS.filter((t) => t.dcy11Supported === false).map((t) => t.key),
);

export const WHEN_BOOL_FIELDS = [
  { key: "musicActive", label: "有音乐会话" },
  { key: "playing", label: "正在播放" },
  { key: "navigating", label: "导航中" },
  { key: "cruising", label: "巡航中" },
  { key: "crossView", label: "路口放大图" },
  { key: "nightMode", label: "夜间模式" },
  { key: "doorOpen", label: "车门/盖打开" },
  { key: "windowOpen", label: "车窗未全关" },
  { key: "tireAlert", label: "胎压告警" },
  { key: "hasCamera", label: "前方电子眼" },
  { key: "beltUnbuckled", label: "主驾未系安全带 [820A无源]", dcy11Supported: false },
  { key: "charging", label: "充电枪已连接" },
  { key: "warnActive", label: "仪表告警激活" },
  { key: "lightLeftTurn", label: "左转向灯开启 [820A无源]", dcy11Supported: false },
  { key: "lightRightTurn", label: "右转向灯开启 [820A无源]", dcy11Supported: false },
  { key: "hazard", label: "双闪报警开启 [820A无源]", dcy11Supported: false },
  { key: "lightHighBeam", label: "远光灯开启 [820A无源]", dcy11Supported: false },
  { key: "lightLowBeam", label: "近光灯开启 [820A无源]", dcy11Supported: false },
  { key: "lightPosition", label: "示廓灯开启 [820A无源]", dcy11Supported: false },
  { key: "lightFogFront", label: "前雾灯开启 [820A无源]", dcy11Supported: false },
  { key: "lightFogRear", label: "后雾灯开启 [820A无源]", dcy11Supported: false },
  { key: "autoHold", label: "AutoHold保持中 [820A无源]", dcy11Supported: false },
  { key: "escSport", label: "ESC运动/关闭模式" },
  { key: "hdc", label: "HDC陡坡缓降开启" },
  { key: "seatHeatActive", label: "座椅加热开启" },
  { key: "seatVentActive", label: "座椅通风开启" },
  { key: "steeringHeat", label: "方向盘加热开启" },
  { key: "sunroofOpen", label: "天窗开启" },
  { key: "speeding", label: "车辆超速" },
  { key: "wpcCharging", label: "无线充电中" },
  { key: "handbrake", label: "电子手刹拉起 [820A无源]", dcy11Supported: false },
  { key: "allLocked", label: "全车已落锁 [820A无源]", dcy11Supported: false },
  { key: "engineRunning", label: "发动机运行中 [820A无源]", dcy11Supported: false },
  { key: "phoneConnected", label: "手机蓝牙已连接" },
];
export const DCY11_UNSUPPORTED_WHEN_KEYS = new Set([
  ...WHEN_BOOL_FIELDS.filter((f) => f.dcy11Supported === false).map((f) => f.key),
  "turnLeft",
  "turnRight",
  "gear",
]);

export const TOKEN_PALETTE_KEYS = [
  { key: "bgTop", label: "渐变顶色" },
  { key: "bgBottom", label: "渐变底色" },
  { key: "accent", label: "主强调色" },
  { key: "secondary", label: "辅强调色" },
  { key: "warn", label: "告警高亮色" },
  { key: "text", label: "主文字色" },
  { key: "muted", label: "次文字色" },
  { key: "pillBg", label: "胶囊底色" },
  { key: "pillBorder", label: "胶囊边框" },
];

export const LYRIC_SAMPLES = {
  zh: {
    label: "中文双行",
    prev: "夜色慢慢沉入城市尽头",
    curr: "晚风穿过霓虹照亮归途",
    trans: "",
    next: "车轮滚过灯影轻轻摇晃",
    progress: 0.58,
  },
  bilingual: {
    label: "韩/英双语",
    prev: "지금 하늘 구름 색은 tropical yeah",
    curr: "Fancy you 누가 먼저 좋아하면 어때",
    trans: "谁先喜欢上对方又有什么关系",
    next: "지금 너에게로 갈래",
    progress: 0.46,
  },
  empty: {
    label: "无歌词（歌名兜底）",
    prev: "",
    curr: "",
    trans: "",
    next: "",
    progress: 0,
  },
};

export const SCENARIO_PRESETS = {
  park_show: {
    label: "P 档驻车赏屏",
    gear: "",
    speedKmh: 0,
    rpm: NaN,
    driveModeLabel: "COMFORT",
    musicActive: true,
    playing: true,
    lyricSample: "bilingual",
    navigating: false,
    cruising: false,
    crossViewShowing: false,
    naviRoadName: "",
    naviCurRoadName: "",
    naviNextTurnDistM: 0,
    naviRemainDistM: 0,
    naviRemainTimeSec: 0,
    naviCameraDistM: 0,
    naviCameraSpeed: 0,
    handbrake: "",
    tireWarnLevel: 0,
    doorOpen: false,
    doorLabel: "",
    windowOpen: false,
    windowLabel: "",
    allLocked: false,
    lockLabel: "",
    lightsAvailable: false,
    nightMode: false,
  },
  drive_cruise: {
    label: "D 档巡航通勤",
    gear: "",
    speedKmh: 62,
    rpm: NaN,
    driveModeLabel: "ECO",
    musicActive: true,
    playing: true,
    lyricSample: "zh",
    navigating: false,
    cruising: true,
    crossViewShowing: false,
    naviRoadName: "",
    naviCurRoadName: "滨海大道",
    naviNextTurnDistM: 0,
    naviRemainDistM: 0,
    naviRemainTimeSec: 0,
    naviCameraDistM: 280,
    naviCameraSpeed: 80,
    handbrake: "",
    tireWarnLevel: 0,
    doorOpen: false,
    doorLabel: "",
    windowOpen: false,
    windowLabel: "",
    allLocked: false,
    lockLabel: "",
    lightsAvailable: false,
    nightMode: false,
  },
  drive_navi_cross: {
    label: "导航 + 路口放大",
    gear: "",
    speedKmh: 48,
    rpm: NaN,
    driveModeLabel: "SPORT",
    musicActive: true,
    playing: true,
    lyricSample: "zh",
    navigating: true,
    cruising: false,
    crossViewShowing: true,
    naviRoadName: "天府大道中段",
    naviCurRoadName: "世纪城路",
    naviNextTurnDistM: 350,
    naviRemainDistM: 12400,
    naviRemainTimeSec: 1080,
    naviCameraDistM: 180,
    naviCameraSpeed: 60,
    handbrake: "",
    tireWarnLevel: 0,
    doorOpen: false,
    doorLabel: "",
    windowOpen: false,
    windowLabel: "",
    allLocked: false,
    lockLabel: "",
    lightsAvailable: false,
    nightMode: false,
  },
  night_dim: {
    label: "夜间低眩光",
    gear: "",
    speedKmh: 76,
    rpm: NaN,
    driveModeLabel: "COMFORT",
    musicActive: true,
    playing: true,
    lyricSample: "zh",
    navigating: false,
    cruising: true,
    crossViewShowing: false,
    handbrake: "",
    tireWarnLevel: 0,
    doorOpen: false,
    doorLabel: "",
    windowOpen: false,
    windowLabel: "",
    allLocked: false,
    lockLabel: "",
    lightsAvailable: false,
    nightMode: true,
  },
  silent: {
    label: "无音乐静默",
    gear: "",
    speedKmh: 0,
    rpm: NaN,
    driveModeLabel: "COMFORT",
    musicActive: false,
    playing: false,
    lyricSample: "empty",
    navigating: false,
    cruising: false,
    crossViewShowing: false,
    handbrake: "",
    tireWarnLevel: 0,
    doorOpen: false,
    doorLabel: "",
    windowOpen: false,
    windowLabel: "",
    allLocked: false,
    lockLabel: "",
    lightsAvailable: false,
    nightMode: false,
  },
  alert_demo: {
    label: "车门/胎压告警",
    gear: "",
    speedKmh: 0,
    rpm: NaN,
    driveModeLabel: "SPORT",
    musicActive: true,
    playing: false,
    lyricSample: "empty",
    navigating: false,
    cruising: false,
    crossViewShowing: false,
    handbrake: "",
    tireWarnLevel: 2,
    tireFL: 192,
    doorOpen: true,
    doorLabel: "主驾门/尾门",
    windowOpen: true,
    windowLabel: "左前窗",
    winFL: 35,
    allLocked: false,
    lockLabel: "",
    lightsAvailable: false,
    nightMode: false,
  },
  dcy11_real: {
    label: "820A 实车缺省态",
    powertrain: "ice",
    gear: "",
    speedKmh: 0,
    rpm: NaN,
    driveModeLabel: "舒适",
    fuelPct: 71,
    evPct: NaN,
    rangeKm: 430,
    tempAmbient: 8,
    tempIndoor: NaN,
    coolantTemp: NaN,
    oilTemp: NaN,
    handbrake: "",
    tireFL: 240,
    tireFR: 242.5,
    tireRL: 242.5,
    tireRR: 240,
    tireWarnLevel: 0,
    doorOpen: false,
    doorLabel: "",
    windowOpen: false,
    windowLabel: "",
    allLocked: false,
    lockLabel: "",
    autoHold: -1,
    escMode: "正常",
    engineState: "",
    ignitionState: "行驶",
    oilLevel: "正常",
    acceleratorPct: NaN,
    brakePct: NaN,
    steeringAngle: NaN,
    accel: NaN,
    beltDriver: "",
    beltPassenger: "",
    beltRow2Left: "",
    beltRow2Center: "",
    beltRow2Right: "",
    beltUnbuckled: false,
    lightLeftTurn: false,
    lightRightTurn: false,
    hazard: false,
    lightHighBeam: false,
    lightLowBeam: false,
    lightPosition: false,
    lightFogFront: false,
    lightFogRear: false,
    lightsAvailable: false,
    avgFuel: 11.0,
    tripFuel: 0.3,
    tripDistKm: 2.3,
    tripDistDayKm: 0,
    tripDistEleKm: 0,
    tripDistFuelKm: 0,
    tripDurationSec: 2040,
    musicActive: false,
    playing: false,
    lyricSample: "empty",
    navigating: false,
    cruising: false,
    crossViewShowing: false,
    nightMode: true,
  },
};

/** 创建一致性车况快照（彻底杜绝 P 档 + 2850 RPM 自相矛盾）。 */
export function createDefaultSimState() {
  return {
    scenario: "park_show",
    powertrain: "phev", // "ice" | "phev"
    gear: "",
    speedKmh: 0,
    rpm: NaN,
    driveModeLabel: "COMFORT",
    fuelPct: 72,
    evPct: 84,
    rangeKm: 418,
    odometerKm: 18240,
    tempAmbient: 18.5,
    tempIndoor: 22,
    coolantTemp: NaN,
    handbrake: "",
    tireFL: 242,
    tireFR: 241,
    tireRL: 245,
    tireRR: 244,
    tireWarnLevel: 0,
    doorOpen: false,
    doorLabel: "",
    allLocked: false,
    lockLabel: "",
    winFL: 0,
    winFR: 0,
    winRL: 0,
    winRR: 0,
    windowOpen: false,
    windowLabel: "",
    aqiAmbient: 58,
    aqiIndoor: 16,
    aqiAmbientLevel: 2,
    aqiIndoorLevel: 1,
    hvacPower: "开",
    hvacAuto: "AUTO",
    hvacFan: 3,
    hvacCirc: "内循环",
    hvacTempDriver: 22,
    hvacTempPass: 23,
    rangeFuelKm: 351,
    rangeEvKm: 67,
    avgFuel: 6.8,
    avgEle: 14.2,
    avgFeedback: 2.4,
    tripFuel: 7.2,
    tripEle: 12.8,
    tripDistKm: 34,
    tripDistDayKm: 0,
    tripElePct: 62,
    tripDistEleKm: 0,
    tripDistFuelKm: 0,
    tripDurationSec: 1860,
    oilTemp: NaN,
    chargeRate: 0,
    chargeConnected: false,
    pm25Ambient: 28,
    pm25Indoor: 6,
    co2Indoor: 620,
    rain: 0,
    acceleratorPct: NaN,
    brakePct: NaN,
    steeringAngle: NaN,
    accel: NaN,
    engineState: "",
    ignitionState: "行驶",
    oilLevel: "正常",
    beltDriver: "",
    beltPassenger: "",
    passengerOccupied: false,
    beltRow2Left: "",
    beltRow2Center: "",
    beltRow2Right: "",
    beltUnbuckled: false,
    lightsAvailable: false,
    autoHold: -1,
    warnFuelLow: false,
    warnEvLow: false,
    warnOilPressure: false,
    warnCoolantHigh: false,
    warnTransTempHigh: false,
    warnSteeringFault: false,
    warnTransmissionFault: false,
    steeringHeatLevel: 0,
    weatherPhenomena: "晴",
    weatherHumidityPct: 52,
    weatherCode: "100",
    weatherCity: "成都",
    musicActive: true,
    playing: true,
    title: "FANCY",
    artist: "TWICE",
    album: "FANCY YOU",
    sourcePkg: "com.uestcit.jimu.music",
    musicProgressPct: 45,
    lyricSample: "bilingual",
    navigating: false,
    cruising: false,
    crossViewShowing: false,
    naviRoadName: "天府大道中段",
    naviCurRoadName: "世纪城路",
    naviNextTurnDistM: 350,
    naviRemainDistM: 12400,
    naviRemainTimeSec: 1080,
    naviTurnId: 2,
    naviArrowSvg: "",
    naviCameraDistM: 0,
    naviCameraSpeed: 0,
    naviSapaName: "永兴服务区",
    naviSapaDistM: 6800,
    naviLaneCount: 4,
    // DimPreferences 实车微调参数模拟
    nightMode: false,
    nightDimFactor: 0.58,
    pillAlpha: 0.90,
    fontScale: 1.0,
    offsetX: 0,
    offsetY: 0,
    // 辅助参考层
    showMask: true,
    showDetailRegions: true,
    showTightBounds: true,
    showGrid: false,
    showEngineOverlay: true,
  };
}

export function buildSimSnapshot(sim) {
  const isIce = sim.powertrain === "ice";
  const lyr = LYRIC_SAMPLES[sim.lyricSample] || LYRIC_SAMPLES.zh;
  return {
    title: sim.musicActive ? sim.title : "",
    artist: sim.musicActive ? sim.artist : "",
    album: sim.musicActive ? sim.album : "",
    sourcePkg: sim.musicActive ? sim.sourcePkg : "",
    musicActive: Boolean(sim.musicActive),
    playing: Boolean(sim.musicActive && sim.playing),
    musicProgressPct: sim.musicActive ? Number(sim.musicProgressPct || 0) : 0,
    lyricPrev: sim.musicActive ? lyr.prev : "",
    lyricCurr: sim.musicActive ? lyr.curr : "",
    lyricTrans: sim.musicActive ? lyr.trans : "",
    lyricNext: sim.musicActive ? lyr.next : "",
    lyricLineProgress: sim.musicActive ? lyr.progress : 0,
    navigating: Boolean(sim.navigating),
    cruising: Boolean(sim.cruising),
    crossViewShowing: Boolean(sim.crossViewShowing),
    naviRoadName: sim.navigating ? sim.naviRoadName : "",
    naviCurRoadName: sim.navigating || sim.cruising ? sim.naviCurRoadName : "",
    naviNextTurnDistM: sim.navigating ? Number(sim.naviNextTurnDistM || 0) : 0,
    naviRemainDistM: sim.navigating ? Number(sim.naviRemainDistM || 0) : 0,
    naviRemainTimeSec: sim.navigating ? Number(sim.naviRemainTimeSec || 0) : 0,
    naviTurnId: sim.navigating ? Number(sim.naviTurnId || 0) : 0,
    naviArrowSvg: sim.naviArrowSvg || "",
    naviCameraDistM: Number(sim.naviCameraDistM || 0),
    naviCameraSpeed: Number(sim.naviCameraSpeed || 0),
    naviSapaName: sim.navigating ? sim.naviSapaName : "",
    naviSapaDistM: sim.navigating ? Number(sim.naviSapaDistM || 0) : 0,
    naviLaneCount: sim.navigating ? Number(sim.naviLaneCount || 0) : 0,
    nightMode: Boolean(sim.nightMode),
    speedKmh: Math.max(0, Number(sim.speedKmh || 0)),
    gear: String(sim.gear || ""),
    driveMode: String(sim.driveModeLabel || ""),
    driveModeLabel: String(sim.driveModeLabel || ""),
    rpm: Number(sim.rpm),
    fuelPct: Number(sim.fuelPct),
    evPct: isIce ? NaN : Number(sim.evPct),
    rangeKm: Number(sim.rangeKm),
    odometerKm: Number(sim.odometerKm),
    tempAmbient: Number(sim.tempAmbient),
    tempIndoor: Number(sim.tempIndoor),
    coolantTemp: Number(sim.coolantTemp),
    handbrake: String(sim.handbrake || ""),
    tireFL: Number(sim.tireFL),
    tireFR: Number(sim.tireFR),
    tireRL: Number(sim.tireRL),
    tireRR: Number(sim.tireRR),
    tireWarnLevel: Number(sim.tireWarnLevel ?? -1),
    doorOpen: Boolean(sim.doorOpen),
    doorLabel: sim.doorOpen ? String(sim.doorLabel || "主驾门") : "",
    allLocked: Boolean(sim.allLocked),
    lockLabel: String(sim.lockLabel || ""),
    winFL: Number(sim.winFL || 0),
    winFR: Number(sim.winFR || 0),
    winRL: Number(sim.winRL || 0),
    winRR: Number(sim.winRR || 0),
    windowOpen: Boolean(sim.windowOpen),
    windowLabel: sim.windowOpen ? String(sim.windowLabel || "左前窗") : "",
    aqiAmbient: Number(sim.aqiAmbient),
    aqiIndoor: Number(sim.aqiIndoor),
    aqiAmbientLevel: Number(sim.aqiAmbientLevel ?? -1),
    aqiIndoorLevel: Number(sim.aqiIndoorLevel ?? -1),
    hvacPower: String(sim.hvacPower || ""),
    hvacAuto: String(sim.hvacAuto || ""),
    hvacFan: Number(sim.hvacFan ?? -1),
    hvacCirc: String(sim.hvacCirc || ""),
    hvacTempDriver: Number(sim.hvacTempDriver),
    hvacTempPass: Number(sim.hvacTempPass),
    rangeFuelKm: Number(sim.rangeFuelKm),
    rangeEvKm: isIce ? NaN : Number(sim.rangeEvKm),
    avgFuel: Number(sim.avgFuel),
    avgEle: isIce ? NaN : Number(sim.avgEle),
    avgFeedback: isIce ? NaN : Number(sim.avgFeedback),
    tripFuel: Number(sim.tripFuel),
    tripEle: isIce ? NaN : Number(sim.tripEle),
    tripDistKm: Number(sim.tripDistKm),
    tripDistDayKm: Number(sim.tripDistDayKm),
    tripElePct: isIce ? NaN : Number(sim.tripElePct),
    tripDistEleKm: isIce ? NaN : Number(sim.tripDistEleKm ?? NaN),
    tripDistFuelKm: Number(sim.tripDistFuelKm ?? NaN),
    tripDurationSec: Number(sim.tripDurationSec ?? 0),
    oilTemp: Number(sim.oilTemp),
    chargeRate: isIce ? NaN : Number(sim.chargeRate),
    chargeConnected: Boolean(sim.chargeConnected),
    pm25Ambient: Number(sim.pm25Ambient),
    pm25Indoor: Number(sim.pm25Indoor),
    co2Indoor: Number(sim.co2Indoor),
    rain: Number(sim.rain),
    acceleratorPct: Number(sim.acceleratorPct),
    brakePct: Number(sim.brakePct),
    steeringAngle: Number(sim.steeringAngle),
    accel: Number(sim.accel),
    engineState: String(sim.engineState || ""),
    ignitionState: String(sim.ignitionState || ""),
    oilLevel: String(sim.oilLevel || ""),
    beltDriver: String(sim.beltDriver || ""),
    beltPassenger: String(sim.beltPassenger || ""),
    passengerOccupied: Boolean(sim.passengerOccupied),
    beltRow2Left: String(sim.beltRow2Left || ""),
    beltRow2Center: String(sim.beltRow2Center || ""),
    beltRow2Right: String(sim.beltRow2Right || ""),
    beltUnbuckled: Boolean(sim.beltUnbuckled),
    warnFuelLow: Boolean(sim.warnFuelLow),
    warnEvLow: Boolean(sim.warnEvLow),
    warnOilPressure: Boolean(sim.warnOilPressure),
    warnCoolantHigh: Boolean(sim.warnCoolantHigh),
    warnTransTempHigh: Boolean(sim.warnTransTempHigh),
    warnSteeringFault: Boolean(sim.warnSteeringFault),
    warnTransmissionFault: Boolean(sim.warnTransmissionFault),
    warnActive: Boolean(sim.warnFuelLow || sim.warnEvLow || sim.warnOilPressure || sim.warnCoolantHigh || sim.warnTransTempHigh || sim.warnSteeringFault || sim.warnTransmissionFault),
    lightLeftTurn: Boolean(sim.lightLeftTurn),
    lightRightTurn: Boolean(sim.lightRightTurn),
    hazard: Boolean(sim.hazard),
    lightHighBeam: Boolean(sim.lightHighBeam),
    lightLowBeam: Boolean(sim.lightLowBeam),
    lightPosition: Boolean(sim.lightPosition),
    lightFogFront: Boolean(sim.lightFogFront),
    lightFogRear: Boolean(sim.lightFogRear),
    lightsAvailable: sim.lightsAvailable !== false,
    autoHold: Number(sim.autoHold ?? -1),
    escMode: String(sim.escMode || ""),
    hdc: Boolean(sim.hdc),
    seatHeatDriver: Number(sim.seatHeatDriver ?? 0),
    seatHeatPass: Number(sim.seatHeatPass ?? 0),
    seatVentDriver: Number(sim.seatVentDriver ?? 0),
    seatVentPass: Number(sim.seatVentPass ?? 0),
    steeringHeat: Boolean(sim.steeringHeat || Number(sim.steeringHeatLevel || 0) > 0),
    steeringHeatLevel: Number(sim.steeringHeatLevel || (sim.steeringHeat ? 1 : 0)),
    weatherPhenomena: String(sim.weatherPhenomena || ""),
    weatherHumidityPct: sim.weatherHumidityPct === undefined || sim.weatherHumidityPct === null ? NaN : Number(sim.weatherHumidityPct),
    weatherCode: String(sim.weatherCode || ""),
    weatherCity: String(sim.weatherCity || ""),
    sunroofPos: Number(sim.sunroofPos),
    sunroofOpen: Boolean(sim.sunroofOpen),
    wpcState: Number(sim.wpcState ?? -1),
    speedLimit: Number(sim.speedLimit ?? 0),
    speeding: Boolean(
      Number(sim.speedLimit ?? 0) > 0 &&
        (sim.speeding ||
          (Number.isFinite(Number(sim.speedKmh)) &&
            Number(sim.speedKmh) > Number(sim.speedLimit ?? 0) + 2))
    ),
    cellularSignal: Number(sim.cellularSignal ?? -1),
    phoneConnected: Boolean(sim.phoneConnected),
    phoneBatteryPct: Number(sim.phoneBatteryPct ?? -1),
    offsetX: Number(sim.offsetX || 0),
    offsetY: Number(sim.offsetY || 0),
    fontScale: Number(sim.fontScale || 1),
    nightDimFactor: Number(sim.nightDimFactor ?? 0.58),
    pillAlpha: Number(sim.pillAlpha ?? 0.9),
    amapPresenting: Boolean(sim.amapPresenting ?? true),
  };
}

/** 镜像 DimSafetyGate.java（fail-closed） */
export function isParkVideoAllowed(mode, snap) {
  if (mode !== "theme" || !snap) return false;
  return Number(snap.speedKmh) <= DIM_LIMITS.maxParkSpeedKmh && String(snap.gear).toUpperCase() === "P";
}

export function isAmbientAnimationAllowed(snap) {
  if (!snap) return false;
  if (Number(snap.speedKmh) > DIM_LIMITS.maxParkSpeedKmh) return false;
  const g = String(snap.gear || "").toUpperCase();
  return !g || g === "P";
}

function matchesTokenList(csv, actual) {
  if (!csv || !actual) return false;
  const normActual = String(actual).trim().toLowerCase();
  return String(csv)
    .split(",")
    .some((p) => p.trim().toLowerCase() === normActual);
}

export function toEnglishDriveMode(mode) {
  if (!mode) return "";
  const m = String(mode).trim();
  const map = {
    "经济": "ECO",
    "舒适": "COMFORT",
    "运动": "SPORT",
    "越野": "OFFROAD",
    "陡坡缓降": "HDC",
    "纯电": "PURE",
    "混动": "HYBRID",
    "性能": "POWER",
    "雪地": "SNOW",
    "泥地": "MUD",
    "岩石": "ROCK",
    "插混": "PHEV",
    "沙地": "SAND",
    "四驱": "AWD",
    "电量保持": "SAVE",
    "节能混动": "ECO-HEV",
    "标准": "NORMAL",
    "智能四驱": "EAWD",
    "极致节能": "ECO+",
    "赛道": "SPORT+",
    "自定义": "CUSTOM",
  };
  return map[m] || "";
}

function isEscSportOrOff(escMode) {
  const s = String(escMode || "").toLowerCase();
  return s.includes("运动") || s.includes("关") || s.includes("sport") || s.includes("off");
}

function isHandbrakeEngaged(handbrake) {
  const s = String(handbrake || "").trim().toLowerCase();
  return s === "拉起" || s === "开启" || s === "on" || s === "true" || s === "engaged";
}

function isEngineRunning(engineState) {
  const s = String(engineState || "").trim().toLowerCase();
  return s.includes("运行") || s.includes("启动") || s === "running" || s === "on";
}

/** 镜像 DimTemplateBinder.matches() */
export function matchesCondition(when, snap) {
  if (!when || !snap) return true;
  if (typeof when.musicActive === "boolean" && when.musicActive !== snap.musicActive) return false;
  if (typeof when.playing === "boolean" && when.playing !== snap.playing) return false;
  if (typeof when.navigating === "boolean" && when.navigating !== snap.navigating) return false;
  if (typeof when.cruising === "boolean" && when.cruising !== snap.cruising) return false;
  if (typeof when.crossView === "boolean" && when.crossView !== snap.crossViewShowing) return false;
  if (typeof when.nightMode === "boolean" && when.nightMode !== snap.nightMode) return false;
  if (when.gear && !matchesTokenList(when.gear, snap.gear)) return false;
  if (typeof when.doorOpen === "boolean" && when.doorOpen !== snap.doorOpen) return false;
  if (typeof when.windowOpen === "boolean" && when.windowOpen !== snap.windowOpen) return false;
  if (typeof when.tireAlert === "boolean" && when.tireAlert !== (snap.tireWarnLevel >= 1)) return false;
  if (typeof when.hasCamera === "boolean" && when.hasCamera !== (snap.naviCameraDistM > 0)) return false;
  if (
    when.driveMode &&
    !matchesTokenList(when.driveMode, snap.driveModeLabel) &&
    !matchesTokenList(when.driveMode, snap.driveMode) &&
    !matchesTokenList(when.driveMode, toEnglishDriveMode(snap.driveModeLabel))
  ) {
    return false;
  }
  if (typeof when.beltUnbuckled === "boolean" && when.beltUnbuckled !== snap.beltUnbuckled) return false;
  if (typeof when.charging === "boolean" && when.charging !== snap.chargeConnected) return false;
  if (typeof when.warnActive === "boolean" && when.warnActive !== snap.warnActive) return false;
  const turnLeft = typeof when.lightLeftTurn === "boolean" ? when.lightLeftTurn : when.turnLeft;
  const turnRight = typeof when.lightRightTurn === "boolean" ? when.lightRightTurn : when.turnRight;
  if (typeof turnLeft === "boolean" && turnLeft !== snap.lightLeftTurn) return false;
  if (typeof turnRight === "boolean" && turnRight !== snap.lightRightTurn) return false;
  if (typeof when.hazard === "boolean" && when.hazard !== snap.hazard) return false;
  if (typeof when.lightHighBeam === "boolean" && when.lightHighBeam !== snap.lightHighBeam) return false;
  if (typeof when.lightLowBeam === "boolean" && when.lightLowBeam !== snap.lightLowBeam) return false;
  if (typeof when.lightPosition === "boolean" && when.lightPosition !== snap.lightPosition) return false;
  if (typeof when.lightFogFront === "boolean" && when.lightFogFront !== snap.lightFogFront) return false;
  if (typeof when.lightFogRear === "boolean" && when.lightFogRear !== snap.lightFogRear) return false;
  if (typeof when.autoHold === "boolean" && when.autoHold !== (snap.autoHold === 2)) return false;
  if (typeof when.escSport === "boolean" && when.escSport !== isEscSportOrOff(snap.escMode)) return false;
  if (typeof when.hdc === "boolean" && when.hdc !== snap.hdc) return false;
  if (typeof when.seatHeatActive === "boolean" && when.seatHeatActive !== ((snap.seatHeatDriver || 0) > 0 || (snap.seatHeatPass || 0) > 0)) return false;
  if (typeof when.seatVentActive === "boolean" && when.seatVentActive !== ((snap.seatVentDriver || 0) > 0 || (snap.seatVentPass || 0) > 0)) return false;
  if (typeof when.steeringHeat === "boolean" && when.steeringHeat !== snap.steeringHeat) return false;
  if (typeof when.sunroofOpen === "boolean" && when.sunroofOpen !== snap.sunroofOpen) return false;
  if (typeof when.speeding === "boolean" && when.speeding !== snap.speeding) return false;
  if (typeof when.wpcCharging === "boolean" && when.wpcCharging !== (snap.wpcState === 1)) return false;
  if (typeof when.handbrake === "boolean" && when.handbrake !== isHandbrakeEngaged(snap.handbrake)) return false;
  if (typeof when.allLocked === "boolean" && when.allLocked !== Boolean(snap.allLocked)) return false;
  if (typeof when.engineRunning === "boolean" && when.engineRunning !== isEngineRunning(snap.engineState)) return false;
  if (typeof when.phoneConnected === "boolean" && when.phoneConnected !== snap.phoneConnected) return false;
  return true;
}

function fmtInt(v) {
  return Number.isFinite(v) ? String(Math.round(v)) : "";
}

function fmtTemp(v) {
  if (!Number.isFinite(v)) return "";
  return Math.abs(v - Math.round(v)) < 0.05 ? String(Math.round(v)) : v.toFixed(1);
}

function fmtDist(m) {
  if (!Number.isFinite(m) || m <= 0) return "";
  return m < 1000 ? `${Math.round(m)} m` : `${(m / 1000).toFixed(1)} km`;
}

function fmtEta(sec) {
  if (!Number.isFinite(sec) || sec <= 0) return "";
  const mins = Math.max(1, Math.round(sec / 60));
  return mins < 60 ? `${mins} 分钟` : `${Math.floor(mins / 60)} 小时 ${mins % 60} 分`;
}

function fmtTireWarn(lvl) {
  switch (lvl) {
    case 0: return "正常";
    case 1: return "轻警示";
    case 2: return "重警示";
    case 3: return "传感器故障";
    default: return "";
  }
}

function fmtAqiLevel(lvl) {
  switch (lvl) {
    case 1: return "优";
    case 2: return "良";
    case 3: return "轻度";
    case 4: return "中度";
    case 5: return "重度";
    case 6: return "严重";
    default: return "";
  }
}

/** 镜像 DimTemplateBinder.formatTime()（覆盖常见 SimpleDateFormat 占位符） */
export function formatClockPattern(pattern, now = new Date()) {
  const pat = String(pattern || "HH:mm").trim() || "HH:mm";
  const wd = ["星期日", "星期一", "星期二", "星期三", "星期四", "星期五", "星期六"][now.getDay()];
  const wdShort = ["周日", "周一", "周二", "周三", "周四", "周五", "周六"][now.getDay()];
  const pad2 = (n) => String(n).padStart(2, "0");
  return pat
    .replace(/yyyy/g, String(now.getFullYear()))
    .replace(/yy/g, String(now.getFullYear()).slice(-2))
    .replace(/MM/g, pad2(now.getMonth() + 1))
    .replace(/M/g, String(now.getMonth() + 1))
    .replace(/dd/g, pad2(now.getDate()))
    .replace(/d/g, String(now.getDate()))
    .replace(/HH/g, pad2(now.getHours()))
    .replace(/H/g, String(now.getHours()))
    .replace(/mm/g, pad2(now.getMinutes()))
    .replace(/ss/g, pad2(now.getSeconds()))
    .replace(/EEEE/g, wd)
    .replace(/EEE|EE|E/g, wdShort);
}

export function lookupToken(key, snap, now = new Date()) {
  switch (key) {
    case "music.title": return snap.title || "";
    case "music.artist": return snap.artist || "";
    case "music.album": return snap.album || "";
    case "music.sourcePkg": return snap.sourcePkg || "";
    case "music.progressPct": return String(Math.round(snap.musicProgressPct || 0));
    case "lyric.curr": return snap.lyricCurr || "";
    case "lyric.prev": return snap.lyricPrev || "";
    case "lyric.next": return snap.lyricNext || "";
    case "lyric.trans": return snap.lyricTrans || "";
    case "lyric.progressPct": return String(Math.round((snap.lyricLineProgress || 0) * 100));
    case "navi.roadName": return snap.naviRoadName || "";
    case "navi.curRoadName": return snap.naviCurRoadName || "";
    case "navi.nextTurnDistM": return snap.naviNextTurnDistM > 0 ? String(Math.round(snap.naviNextTurnDistM)) : "";
    case "navi.nextTurnDistLabel": return fmtDist(snap.naviNextTurnDistM);
    case "navi.remainDistM": return snap.naviRemainDistM > 0 ? String(Math.round(snap.naviRemainDistM)) : "";
    case "navi.remainDistLabel": return fmtDist(snap.naviRemainDistM);
    case "navi.remainTimeSec": return snap.naviRemainTimeSec > 0 ? String(Math.round(snap.naviRemainTimeSec)) : "";
    case "navi.etaLabel": return fmtEta(snap.naviRemainTimeSec);
    case "navi.turnId": return snap.naviTurnId > 0 ? String(snap.naviTurnId) : "";
    case "navi.cameraDistM": return snap.naviCameraDistM > 0 ? String(Math.round(snap.naviCameraDistM)) : "";
    case "navi.cameraSpeed": return snap.naviCameraSpeed > 0 ? String(Math.round(snap.naviCameraSpeed)) : "";
    case "navi.sapaName": return snap.naviSapaName || "";
    case "navi.sapaDistM": return snap.naviSapaDistM > 0 ? String(Math.round(snap.naviSapaDistM)) : "";
    case "navi.laneCount": return snap.naviLaneCount > 0 ? String(snap.naviLaneCount) : "";
    case "vehicle.speed": return fmtInt(snap.speedKmh);
    case "vehicle.gear": return snap.gear || "";
    case "vehicle.driveMode": return snap.driveMode || "";
    case "vehicle.driveModeLabel": return snap.driveModeLabel || snap.driveMode || "";
    case "vehicle.rpm": return fmtInt(snap.rpm);
    case "vehicle.fuelPct": return fmtInt(snap.fuelPct);
    case "vehicle.evPct": return fmtInt(snap.evPct);
    case "vehicle.rangeKm": return fmtInt(snap.rangeKm);
    case "vehicle.odometerKm": return fmtInt(snap.odometerKm);
    case "vehicle.tempAmbient": return fmtTemp(snap.tempAmbient);
    case "vehicle.tempIndoor": return fmtTemp(snap.tempIndoor);
    case "vehicle.coolantTemp": return fmtInt(snap.coolantTemp);
    case "vehicle.handbrake": return snap.handbrake || "";
    case "vehicle.tireFL": return Number.isFinite(snap.tireFL) ? fmtInt(snap.tireFL) : "--";
    case "vehicle.tireFR": return Number.isFinite(snap.tireFR) ? fmtInt(snap.tireFR) : "--";
    case "vehicle.tireRL": return Number.isFinite(snap.tireRL) ? fmtInt(snap.tireRL) : "--";
    case "vehicle.tireRR": return Number.isFinite(snap.tireRR) ? fmtInt(snap.tireRR) : "--";
    case "vehicle.tireWarn": return fmtTireWarn(snap.tireWarnLevel);
    case "vehicle.doorOpen": return snap.doorOpen ? "true" : "false";
    case "vehicle.doorLabel": return snap.doorLabel || "";
    case "vehicle.allLocked": return snap.lockLabel ? (snap.allLocked ? "true" : "false") : "";
    case "vehicle.lockLabel": return snap.lockLabel || "";
    case "vehicle.winFL": return fmtInt(snap.winFL);
    case "vehicle.winFR": return fmtInt(snap.winFR);
    case "vehicle.winRL": return fmtInt(snap.winRL);
    case "vehicle.winRR": return fmtInt(snap.winRR);
    case "vehicle.windowOpen": return snap.windowOpen ? "true" : "false";
    case "vehicle.windowLabel": return snap.windowLabel || "";
    case "vehicle.aqiAmbient": return fmtInt(snap.aqiAmbient);
    case "vehicle.aqiIndoor": return fmtInt(snap.aqiIndoor);
    case "vehicle.aqiAmbientLevel": return fmtAqiLevel(snap.aqiAmbientLevel);
    case "vehicle.aqiIndoorLevel": return fmtAqiLevel(snap.aqiIndoorLevel);
    case "vehicle.hvacPower": return snap.hvacPower || "";
    case "vehicle.hvacAuto": return snap.hvacAuto || "";
    case "vehicle.hvacFan": return snap.hvacFan === 10 ? "AUTO" : (snap.hvacFan >= 0 ? String(snap.hvacFan) : "");
    case "vehicle.hvacCirc": return snap.hvacCirc || "";
    case "vehicle.hvacTempDriver": return fmtTemp(snap.hvacTempDriver);
    case "vehicle.hvacTempPass": return fmtTemp(snap.hvacTempPass);
    case "vehicle.rangeFuelKm": return fmtInt(snap.rangeFuelKm);
    case "vehicle.rangeEvKm": return fmtInt(snap.rangeEvKm);
    case "vehicle.avgFuel": return Number.isFinite(snap.avgFuel) ? snap.avgFuel.toFixed(1) : "";
    case "vehicle.avgEle": return Number.isFinite(snap.avgEle) ? snap.avgEle.toFixed(1) : "";
    case "vehicle.avgFeedback": return Number.isFinite(snap.avgFeedback) ? snap.avgFeedback.toFixed(1) : "";
    case "vehicle.tripFuel": return Number.isFinite(snap.tripFuel) ? snap.tripFuel.toFixed(1) : "";
    case "vehicle.tripEle": return Number.isFinite(snap.tripEle) ? snap.tripEle.toFixed(1) : "";
    case "vehicle.tripDistKm": return fmtTemp(snap.tripDistKm);
    case "vehicle.tripDistDayKm": return fmtInt(snap.tripDistDayKm);
    case "vehicle.tripElePct": return fmtInt(snap.tripElePct);
    case "vehicle.oilTemp": return fmtTemp(snap.oilTemp);
    case "vehicle.chargeRate": return Number.isFinite(snap.chargeRate) ? snap.chargeRate.toFixed(1) : "";
    case "vehicle.chargeConnected": return snap.chargeConnected ? "已连接" : "未连接";
    case "vehicle.pm25Ambient": return fmtInt(snap.pm25Ambient);
    case "vehicle.pm25Indoor": return fmtInt(snap.pm25Indoor);
    case "vehicle.co2Indoor": return fmtInt(snap.co2Indoor);
    case "vehicle.rain": return fmtInt(snap.rain);
    case "vehicle.acceleratorPct": return fmtInt(snap.acceleratorPct);
    case "vehicle.brakePct": return fmtInt(snap.brakePct);
    case "vehicle.steeringAngle": return fmtInt(snap.steeringAngle);
    case "vehicle.accel": return Number.isFinite(snap.accel) ? snap.accel.toFixed(1) : "";
    case "vehicle.engineState": return snap.engineState || "";
    case "vehicle.ignitionState": return snap.ignitionState || "";
    case "vehicle.oilLevel": return snap.oilLevel || "";
    case "vehicle.beltDriver": return snap.beltDriver || "";
    case "vehicle.beltPassenger": return snap.beltPassenger || "";
    case "vehicle.beltUnbuckled": return snap.beltUnbuckled ? "true" : "false";
    case "vehicle.warnFuelLow": return snap.warnFuelLow ? "报警" : "";
    case "vehicle.warnEvLow": return snap.warnEvLow ? "报警" : "";
    case "vehicle.warnOilPressure": return snap.warnOilPressure ? "报警" : "";
    case "vehicle.warnCoolantHigh": return snap.warnCoolantHigh ? "报警" : "";
    case "vehicle.warnTransTempHigh": return snap.warnTransTempHigh ? "报警" : "";
    case "vehicle.warnActive": return snap.warnActive ? "true" : "false";
    case "vehicle.lightLeftTurn": return snap.lightLeftTurn ? "true" : "false";
    case "vehicle.lightRightTurn": return snap.lightRightTurn ? "true" : "false";
    case "vehicle.hazard": return snap.hazard ? "true" : "false";
    case "vehicle.lightHighBeam": return snap.lightHighBeam ? "true" : "false";
    case "vehicle.lightLowBeam": return snap.lightLowBeam ? "true" : "false";
    case "vehicle.lightPosition": return snap.lightPosition ? "true" : "false";
    case "vehicle.lightFogFront": return snap.lightFogFront ? "true" : "false";
    case "vehicle.lightFogRear": return snap.lightFogRear ? "true" : "false";
    case "vehicle.autoHold": return snap.autoHold === 2 ? "保持" : (snap.autoHold === 1 ? "待命" : (snap.autoHold === 0 ? "关" : ""));
    case "vehicle.escMode": return snap.escMode || "";
    case "vehicle.hdc": return snap.hdc ? "true" : "false";
    case "vehicle.seatHeatDriver": return Number(snap.seatHeatDriver) === 4 ? "AUTO" : (Number(snap.seatHeatDriver) > 0 ? String(snap.seatHeatDriver) : "0");
    case "vehicle.seatHeatPass": return Number(snap.seatHeatPass) === 4 ? "AUTO" : (Number(snap.seatHeatPass) > 0 ? String(snap.seatHeatPass) : "0");
    case "vehicle.seatVentDriver": return Number(snap.seatVentDriver) === 4 ? "AUTO" : (Number(snap.seatVentDriver) > 0 ? String(snap.seatVentDriver) : "0");
    case "vehicle.seatVentPass": return Number(snap.seatVentPass) === 4 ? "AUTO" : (Number(snap.seatVentPass) > 0 ? String(snap.seatVentPass) : "0");
    case "vehicle.steeringHeat": return snap.steeringHeat ? "true" : "false";
    case "vehicle.steeringHeatLevel": return Number(snap.steeringHeatLevel) === 4 ? "AUTO" : String(Number.isFinite(Number(snap.steeringHeatLevel)) ? snap.steeringHeatLevel : 0);
    case "vehicle.tripDistEleKm": return fmtInt(snap.tripDistEleKm);
    case "vehicle.tripDistFuelKm": return fmtInt(snap.tripDistFuelKm);
    case "vehicle.tripDurationSec": return snap.tripDurationSec > 0 ? String(Math.round(snap.tripDurationSec)) : "";
    case "vehicle.passengerOccupied": return snap.passengerOccupied ? "true" : "false";
    case "vehicle.beltRow2Left": return snap.beltRow2Left || "";
    case "vehicle.beltRow2Center": return snap.beltRow2Center || "";
    case "vehicle.beltRow2Right": return snap.beltRow2Right || "";
    case "vehicle.warnSteeringFault": return snap.warnSteeringFault ? "报警" : "";
    case "vehicle.warnTransmissionFault": return snap.warnTransmissionFault ? "报警" : "";
    case "weather.phenomena": return snap.weatherPhenomena || "";
    case "weather.humidity": return fmtInt(snap.weatherHumidityPct);
    case "weather.code": return snap.weatherCode || "";
    case "weather.city": return snap.weatherCity || "";
    case "vehicle.sunroof":
    case "vehicle.sunroofPos": return fmtInt(snap.sunroofPos);
    case "vehicle.sunroofOpen": return snap.sunroofOpen ? "true" : "false";
    case "vehicle.wpcState": return snap.wpcState === 1 ? "充电中" : (snap.wpcState === 2 ? "已充满" : (snap.wpcState === 0 ? "待机" : (snap.wpcState === 3 ? "异物报警" : "")));
    case "vehicle.speedLimit": return snap.speedLimit > 0 ? String(snap.speedLimit) : "";
    case "vehicle.speeding": return snap.speeding ? "true" : "false";
    case "vehicle.cellularSignal":
    case "system.cellularSignal": return snap.cellularSignal >= 0 ? String(snap.cellularSignal) : "";
    case "vehicle.phoneConnected":
    case "system.phoneConnected": return snap.phoneConnected ? "已连接" : "未连接";
    case "vehicle.phoneBatteryPct":
    case "system.phoneBatteryPct": return snap.phoneBatteryPct >= 0 ? String(snap.phoneBatteryPct) : "";
    case "time.hhmm": return formatClockPattern("HH:mm", now);
    case "time.date": return formatClockPattern("M月d日 EEEE", now);
    default: return "";
  }
}

export function bindNumeric(key, snap, fallback = NaN) {
  const k = String(key || "").trim().replace(/^\{\{|\}\}$/g, "").trim();
  switch (k) {
    case "music.progressPct": return Number.isFinite(snap.musicProgressPct) ? snap.musicProgressPct : fallback;
    case "lyric.progressPct": return Number.isFinite(snap.lyricLineProgress) ? snap.lyricLineProgress * 100 : fallback;
    case "vehicle.speed": return Number.isFinite(snap.speedKmh) ? snap.speedKmh : fallback;
    case "vehicle.rpm": return Number.isFinite(snap.rpm) ? snap.rpm : fallback;
    case "vehicle.fuelPct": return Number.isFinite(snap.fuelPct) ? snap.fuelPct : fallback;
    case "vehicle.evPct": return Number.isFinite(snap.evPct) ? snap.evPct : fallback;
    case "vehicle.rangeKm": return Number.isFinite(snap.rangeKm) ? snap.rangeKm : fallback;
    case "vehicle.odometerKm": return Number.isFinite(snap.odometerKm) ? snap.odometerKm : fallback;
    case "vehicle.tempAmbient": return Number.isFinite(snap.tempAmbient) ? snap.tempAmbient : fallback;
    case "vehicle.tempIndoor": return Number.isFinite(snap.tempIndoor) ? snap.tempIndoor : fallback;
    case "vehicle.coolantTemp": return Number.isFinite(snap.coolantTemp) ? snap.coolantTemp : fallback;
    case "vehicle.tireFL": return Number.isFinite(snap.tireFL) ? snap.tireFL : fallback;
    case "vehicle.tireFR": return Number.isFinite(snap.tireFR) ? snap.tireFR : fallback;
    case "vehicle.tireRL": return Number.isFinite(snap.tireRL) ? snap.tireRL : fallback;
    case "vehicle.tireRR": return Number.isFinite(snap.tireRR) ? snap.tireRR : fallback;
    case "vehicle.aqiAmbient": return Number.isFinite(snap.aqiAmbient) ? snap.aqiAmbient : fallback;
    case "vehicle.aqiIndoor": return Number.isFinite(snap.aqiIndoor) ? snap.aqiIndoor : fallback;
    case "vehicle.hvacFan": return snap.hvacFan >= 0 ? snap.hvacFan : fallback;
    case "vehicle.hvacTempDriver": return Number.isFinite(snap.hvacTempDriver) ? snap.hvacTempDriver : fallback;
    case "vehicle.hvacTempPass": return Number.isFinite(snap.hvacTempPass) ? snap.hvacTempPass : fallback;
    case "vehicle.winFL": return Number.isFinite(snap.winFL) ? snap.winFL : fallback;
    case "vehicle.winFR": return Number.isFinite(snap.winFR) ? snap.winFR : fallback;
    case "vehicle.winRL": return Number.isFinite(snap.winRL) ? snap.winRL : fallback;
    case "vehicle.winRR": return Number.isFinite(snap.winRR) ? snap.winRR : fallback;
    case "vehicle.rangeFuelKm": return Number.isFinite(snap.rangeFuelKm) ? snap.rangeFuelKm : fallback;
    case "vehicle.rangeEvKm": return Number.isFinite(snap.rangeEvKm) ? snap.rangeEvKm : fallback;
    case "vehicle.avgFuel": return Number.isFinite(snap.avgFuel) ? snap.avgFuel : fallback;
    case "vehicle.avgEle": return Number.isFinite(snap.avgEle) ? snap.avgEle : fallback;
    case "vehicle.avgFeedback": return Number.isFinite(snap.avgFeedback) ? snap.avgFeedback : fallback;
    case "vehicle.tripFuel": return Number.isFinite(snap.tripFuel) ? snap.tripFuel : fallback;
    case "vehicle.tripEle": return Number.isFinite(snap.tripEle) ? snap.tripEle : fallback;
    case "vehicle.tripDistKm": return Number.isFinite(snap.tripDistKm) ? snap.tripDistKm : fallback;
    case "vehicle.tripDistDayKm": return Number.isFinite(snap.tripDistDayKm) ? snap.tripDistDayKm : fallback;
    case "vehicle.tripElePct": return Number.isFinite(snap.tripElePct) ? snap.tripElePct : fallback;
    case "vehicle.oilTemp": return Number.isFinite(snap.oilTemp) ? snap.oilTemp : fallback;
    case "vehicle.chargeRate": return Number.isFinite(snap.chargeRate) ? snap.chargeRate : fallback;
    case "vehicle.pm25Ambient": return Number.isFinite(snap.pm25Ambient) ? snap.pm25Ambient : fallback;
    case "vehicle.pm25Indoor": return Number.isFinite(snap.pm25Indoor) ? snap.pm25Indoor : fallback;
    case "vehicle.co2Indoor": return Number.isFinite(snap.co2Indoor) ? snap.co2Indoor : fallback;
    case "vehicle.rain": return Number.isFinite(snap.rain) ? snap.rain : fallback;
    case "vehicle.acceleratorPct": return Number.isFinite(snap.acceleratorPct) ? snap.acceleratorPct : fallback;
    case "vehicle.brakePct": return Number.isFinite(snap.brakePct) ? snap.brakePct : fallback;
    case "vehicle.steeringAngle": return Number.isFinite(snap.steeringAngle) ? snap.steeringAngle : fallback;
    case "vehicle.accel": return Number.isFinite(snap.accel) ? snap.accel : fallback;
    case "vehicle.seatHeatDriver": return Number.isFinite(snap.seatHeatDriver) ? snap.seatHeatDriver : fallback;
    case "vehicle.seatHeatPass": return Number.isFinite(snap.seatHeatPass) ? snap.seatHeatPass : fallback;
    case "vehicle.seatVentDriver": return Number.isFinite(snap.seatVentDriver) ? snap.seatVentDriver : fallback;
    case "vehicle.seatVentPass": return Number.isFinite(snap.seatVentPass) ? snap.seatVentPass : fallback;
    case "vehicle.steeringHeatLevel": return Number.isFinite(snap.steeringHeatLevel) ? snap.steeringHeatLevel : fallback;
    case "vehicle.tripDistEleKm": return Number.isFinite(snap.tripDistEleKm) ? snap.tripDistEleKm : fallback;
    case "vehicle.tripDistFuelKm": return Number.isFinite(snap.tripDistFuelKm) ? snap.tripDistFuelKm : fallback;
    case "vehicle.tripDurationSec": return snap.tripDurationSec > 0 ? snap.tripDurationSec : fallback;
    case "weather.humidity": return Number.isFinite(snap.weatherHumidityPct) ? snap.weatherHumidityPct : fallback;
    case "vehicle.sunroof":
    case "vehicle.sunroofPos": return Number.isFinite(snap.sunroofPos) ? snap.sunroofPos : fallback;
    case "vehicle.speedLimit": return snap.speedLimit > 0 ? snap.speedLimit : fallback;
    case "vehicle.cellularSignal":
    case "system.cellularSignal": return snap.cellularSignal >= 0 ? snap.cellularSignal : fallback;
    case "vehicle.phoneBatteryPct":
    case "system.phoneBatteryPct": return snap.phoneBatteryPct >= 0 ? snap.phoneBatteryPct : fallback;
    case "navi.nextTurnDistM": return Number.isFinite(snap.naviNextTurnDistM) ? snap.naviNextTurnDistM : fallback;
    case "navi.remainDistM": return Number.isFinite(snap.naviRemainDistM) ? snap.naviRemainDistM : fallback;
    case "navi.remainTimeSec": return Number.isFinite(snap.naviRemainTimeSec) ? snap.naviRemainTimeSec : fallback;
    case "navi.cameraDistM": return Number.isFinite(snap.naviCameraDistM) ? snap.naviCameraDistM : fallback;
    case "navi.cameraSpeed": return Number.isFinite(snap.naviCameraSpeed) ? snap.naviCameraSpeed : fallback;
    case "navi.sapaDistM": return Number.isFinite(snap.naviSapaDistM) ? snap.naviSapaDistM : fallback;
    default: {
      const n = parseFloat(lookupToken(k, snap));
      return Number.isFinite(n) ? n : fallback;
    }
  }
}

/** 镜像 DimTemplateBinder.cleanRenderedText() */
export function cleanRenderedText(raw) {
  let s = String(raw || "").trim();
  s = s.replace(/(^|[·\-/|]\s*)档(\s*($|[·\-/|]))/g, "$1$3");
  s = s.replace(/车外\s*℃/g, "");
  s = s.replace(/车内\s*℃/g, "");
  s = s.replace(/(?:机油|油温|水温)\s*℃/g, "");
  s = s.replace(/(^|[·\-/|]\s*)(?:HOLD|HB):\s*(?=$|[·\-/|])/gi, "$1");
  s = s.replace(/续航\s*km/gi, "");
  s = s.replace(/\s*\/\/\s*(?=\/\/)/g, " ");
  s = s.replace(/([·|]\s*){2,}/g, "$1");
  s = s.replace(/(\s-\s*){2,}/g, " - ");
  s = s.trim();
  let changed = true;
  while (changed && s.length > 0) {
    changed = false;
    for (const tok of ["//", "·", "|", ","]) {
      if (s.startsWith(tok)) {
        s = s.slice(tok.length).trim();
        changed = true;
      }
      if (s.endsWith(tok)) {
        s = s.slice(0, s.length - tok.length).trim();
        changed = true;
      }
    }
    // Preserve leading "-" for negative numbers ("-5℃") and missing marker ("--")
    if (s.startsWith("-") && !s.startsWith("--") && (s.length === 1 || !/\d/.test(s[1]))) {
      s = s.slice(1).trim();
      changed = true;
    }
    if (s.endsWith("-") && !s.endsWith("--")) {
      s = s.slice(0, s.length - 1).trim();
      changed = true;
    }
  }
  return s.replace(/\s{2,}/g, " ").trim();
}

export function bindTemplate(tpl, snap, now = new Date()) {
  const s = String(tpl || "");
  if (!s.includes("{{")) return s;
  const replaced = s.replace(/\{\{\s*([a-zA-Z0-9_.]+)\s*\}\}/g, (_, key) => lookupToken(key, snap, now));
  return cleanRenderedText(replaced);
}

/** 解析 $token（支持 driveModeTokens 优先覆盖） */
export function resolveThemeColor(model, raw, nightMode, driveModeLabel = "") {
  if (!raw) return "";
  const str = String(raw).trim();
  if (!str.startsWith("$")) return str;
  const key = str.slice(1);
  if (driveModeLabel && model?.driveModeTokens) {
    const dmKey = String(driveModeLabel).trim().toUpperCase();
    const enKey = toEnglishDriveMode(dmKey).toUpperCase();
    const lookupDm = (target) => {
      if (!target) return null;
      if (model.driveModeTokens[target]) return model.driveModeTokens[target];
      for (const [mk, mv] of Object.entries(model.driveModeTokens)) {
        if (String(mk).trim().toUpperCase() === target) return mv;
      }
      return null;
    };
    const map =
      lookupDm(dmKey) ||
      lookupDm(enKey) ||
      (dmKey.endsWith("+") ? lookupDm(dmKey.slice(0, -1)) : null);
    if (map && map[key]) return map[key];
  }
  const primary = nightMode ? model?.tokens?.night : model?.tokens?.day;
  const fallback = nightMode ? model?.tokens?.day : model?.tokens?.night;
  return (primary && primary[key]) || (fallback && fallback[key]) || "";
}

export function isWarnActive(layer, numericVal, snap) {
  if (!layer || !layer.warnColor) return false;
  if (layer.warnWhen && Object.keys(layer.warnWhen).length > 0 && matchesCondition(layer.warnWhen, snap)) {
    return true;
  }
  if (layer.warnThreshold !== undefined && layer.warnThreshold !== null && layer.warnThreshold !== "" && Number.isFinite(numericVal)) {
    const th = Number(layer.warnThreshold);
    return layer.warnDirection === "below" ? numericVal <= th : numericVal >= th;
  }
  return false;
}

/** 镜像 TightBoundsCalculator.compute()（递归展开 group 并跳过 hidden） */
export function computeTightBounds(layers, snap, canvasW = CANVAS_W, canvasH = CANVAS_H, padPx = 4) {
  if (!Array.isArray(layers) || !layers.length || !snap) {
    return { x: 0, y: 0, w: 0, h: 0, empty: true, memMb: 0 };
  }
  let minL = Infinity, minT = Infinity, maxR = -Infinity, maxB = -Infinity;
  let any = false;
  const walk = (list, originX, originY) => {
    for (const layer of list) {
      if (!layer || layer.hidden) continue;
      if (!matchesCondition(layer.when, snap)) continue;
      if (layer.type === "lyric") {
        const hasLyric = Boolean(snap.lyricCurr);
        const hasFallback = layer.showTitleWhenNoLyric !== false && Boolean(snap.title);
        if (!hasLyric && !hasFallback) continue;
      }
      let lx = originX + Number(layer.x || 0);
      let ly = originY + Number(layer.y || 0);
      let lw = Number(layer.w || 0);
      let lh = Number(layer.h || 0);
      const cv = snap.crossViewShowing ? layer.adjustWhen?.crossView : null;
      if (cv) {
        if (cv.x !== undefined) lx = originX + Number(cv.x);
        if (cv.y !== undefined) ly = originY + Number(cv.y);
        if (cv.w !== undefined) lw = Number(cv.w);
        if (cv.h !== undefined) lh = Number(cv.h);
      }
      if (layer.type === "group") {
        if (Array.isArray(layer.children) && layer.children.length > 0) {
          walk(layer.children, lx, ly);
        }
        continue;
      }
      if (lw <= 0 || lh <= 0) continue;
      const pad = Math.max(0, padPx) + Math.ceil(Number(layer.borderWidth || 0));
      minL = Math.min(minL, lx + (snap.offsetX || 0) - pad);
      minT = Math.min(minT, ly + (snap.offsetY || 0) - pad);
      maxR = Math.max(maxR, lx + lw + (snap.offsetX || 0) + pad);
      maxB = Math.max(maxB, ly + lh + (snap.offsetY || 0) + pad);
      any = true;
    }
  };
  walk(layers, 0, 0);
  if (!any) return { x: 0, y: 0, w: 0, h: 0, empty: true, memMb: 0 };
  const x = Math.max(0, Math.min(canvasW, Math.round(minL)));
  const y = Math.max(0, Math.min(canvasH, Math.round(minT)));
  const r = Math.max(0, Math.min(canvasW, Math.round(maxR)));
  const b = Math.max(0, Math.min(canvasH, Math.round(maxB)));
  const w = r - x;
  const h = b - y;
  if (w <= 0 || h <= 0) return { x: 0, y: 0, w: 0, h: 0, empty: true, memMb: 0 };
  // Triple-buffered ARGB_8888 gralloc estimate (12 bytes/pixel)
  const memMb = (w * h * 12) / (1024 * 1024);
  return { x, y, w, h, empty: false, memMb };
}

function rectsOverlap(ax, ay, aw, ah, bx, by, bw, bh) {
  return aw > 0 && ah > 0 && bw > 0 && bh > 0 && ax < bx + bw && ax + aw > bx && ay < by + bh && ay + ah > by;
}

export function normalizeRelAssetPath(p) {
  if (!p) return "";
  return String(p).replace(/\\/g, "/").replace(/^(\.\/)+/, "");
}

function isSafeRelPath(p) {
  if (!p) return true;
  const s = normalizeRelAssetPath(p);
  return !s.startsWith("/") && !s.includes(":") && !s.includes("..");
}

const VALID_TOKEN_KEYS = new Set([
  ...DIM_TOKENS.map((t) => t.key),
  "vehicle.sunroof",
  "system.cellularSignal",
  "system.phoneConnected",
  "system.phoneBatteryPct",
]);
const VALID_NUMERIC_TOKEN_KEYS = new Set([
  ...VALUE_BIND_OPTIONS.map((t) => t.key),
  "vehicle.sunroof",
  "system.cellularSignal",
  "system.phoneBatteryPct",
]);
const VALID_WHEN_KEYS = new Set([
  ...WHEN_BOOL_FIELDS.map((f) => f.key),
  "turnLeft",
  "turnRight",
  "gear",
  "driveMode",
]);
const COLOR_HEX_RE = /^#([0-9a-fA-F]{3}|[0-9a-fA-F]{6}|[0-9a-fA-F]{8})$/;

function isValidColorOrToken(val, definedTokens) {
  if (!val) return true;
  const s = String(val).trim();
  if (!s) return true;
  if (s.startsWith("$")) return definedTokens.has(s.slice(1));
  return COLOR_HEX_RE.test(s);
}

function collectDefinedTokens(model) {
  const out = new Set(TOKEN_PALETTE_KEYS.map((t) => t.key));
  for (const k of Object.keys(model?.tokens?.day || {})) out.add(k);
  for (const k of Object.keys(model?.tokens?.night || {})) out.add(k);
  if (model?.driveModeTokens && typeof model.driveModeTokens === "object") {
    for (const dm of Object.values(model.driveModeTokens)) {
      if (dm && typeof dm === "object") {
        for (const k of Object.keys(dm)) out.add(k);
      }
    }
  }
  return out;
}

/** 1:1 镜像 verify-dim-theme.py + A–H 分级告警（区分 A/H 实底 vs B–G 半透/字形） */
export function validateDimTheme(model, assetsMap, geometry) {
  const errors = [];
  const warnings = [];
  const zoneHits = []; // { layerId, zoneId, zoneName, severity: "opaque"|"translucent"|"glyph", mode }

  if (!model || typeof model !== "object") {
    return { ok: false, errors: ["模型对象为空"], warnings, zoneHits };
  }

  const definedTokens = collectDefinedTokens(model);
  const rawTokenKeys = new Set([
    ...Object.keys(model?.tokens?.day || {}),
    ...Object.keys(model?.tokens?.night || {}),
  ]);
  const tplRe = /\{\{\s*([a-zA-Z0-9_.]+)\s*\}\}/g;

  const jsonBytes = new TextEncoder().encode(JSON.stringify(model)).byteLength;
  if (jsonBytes > DIM_LIMITS.maxJsonBytes) {
    errors.push(`dim-theme.json 超过 256 KB（当前 ${(jsonBytes / 1024).toFixed(1)} KB）`);
  }
  if (model.schema !== "dim-theme/v1") {
    errors.push(`不支持的 schema: ${model.schema}`);
  }
  const tid = String(model.id || "");
  if (!DIM_ID_RE.test(tid)) {
    errors.push(`主题 ID 无效：${JSON.stringify(tid)}（需匹配 ^[A-Za-z0-9_-]{1,48}$）`);
  }

  const hasAsset = (rel) => {
    if (!assetsMap) return false;
    const norm = normalizeRelAssetPath(rel);
    return assetsMap instanceof Map
      ? assetsMap.has(rel) || assetsMap.has(norm)
      : Boolean(assetsMap[rel] || assetsMap[norm]);
  };
  const assetSize = (rel) => {
    const norm = normalizeRelAssetPath(rel);
    const v = assetsMap instanceof Map
      ? assetsMap.get(rel) ?? assetsMap.get(norm)
      : assetsMap?.[rel] ?? assetsMap?.[norm];
    return v ? (v.byteLength ?? v.length ?? 0) : 0;
  };
  const assetKeys = assetsMap instanceof Map ? [...assetsMap.keys()] : Object.keys(assetsMap || {});
  for (const rel of assetKeys) {
    const dot = rel.lastIndexOf(".");
    const ext = dot >= 0 ? rel.slice(dot).toLowerCase() : "";
    if (!DIM_ALLOWED_EXTS.includes(ext)) {
      warnings.push(`不支持的资源扩展名（引擎会忽略）：${rel}`);
      continue;
    }
    const sz = assetSize(rel);
    const cap = ext === ".mp4" ? DIM_LIMITS.maxVideoBytes : (ext === ".ttf" || ext === ".otf" ? DIM_LIMITS.maxFontBytes : DIM_LIMITS.maxImageBytes);
    if (sz > cap) {
      errors.push(`资源 ${rel} 超过上限（${(sz / 1048576).toFixed(2)} MB > ${(cap / 1048576).toFixed(0)} MB）`);
    }
  }

  const bg = model.themeMode?.background || {};
  for (const k of ["color", "topColor", "bottomColor", "accentGlow", "scrimColor"]) {
    const cv = bg[k];
    if (cv && !isValidColorOrToken(cv, definedTokens)) {
      warnings.push(`background.${k} 色值或变量无效（车机端仅支持 #RGB/#RRGGBB/#AARRGGBB 与 $token）："${cv}"`);
    }
  }
  for (const k of ["daySrc", "nightSrc", "parkVideoSrc"]) {
    const val = bg[k];
    if (!val) continue;
    if (!isSafeRelPath(val)) errors.push(`background.${k} 路径不安全：${val}`);
    else if (!hasAsset(val)) errors.push(`background.${k} 引用了不存在的资源：${val}`);
    else if (k === "parkVideoSrc" && !val.toLowerCase().endsWith(".mp4")) {
      errors.push(`background.parkVideoSrc 必须为 .mp4：${val}`);
    }
  }

  if (model.fonts && typeof model.fonts === "object") {
    for (const [fk, fp] of Object.entries(model.fonts)) {
      if (!fp) continue;
      if (!isSafeRelPath(fp)) errors.push(`fonts.${fk} 路径不安全：${fp}`);
      else if (!hasAsset(fp)) errors.push(`fonts.${fk} 引用了不存在的字体：${fp}`);
      else if (!/\.(ttf|otf)$/i.test(fp)) errors.push(`fonts.${fk} 必须为 .ttf 或 .otf：${fp}`);
    }
  }

  const zones = geometry?.components || [];
  const zoneSeverity = (z) => {
    if (z.layer_class === "opaque_background_estimate") return "opaque";
    if (z.layer_class === "glyph_overlay_envelope") return "glyph";
    return "translucent";
  };

  let totalThemeLayers = 0;
  let totalOverlayLayers = 0;
  const checkLayers = (layers, modeName, depth = 0, originX = 0, originY = 0) => {
    if (depth > DIM_LIMITS.maxGroupDepth) {
      errors.push(`${modeName}: group 嵌套超过上限 ${DIM_LIMITS.maxGroupDepth} 层`);
      return;
    }
    if (!Array.isArray(layers)) {
      errors.push(`${modeName}.layers 必须是数组`);
      return;
    }
    if (modeName.startsWith("themeMode")) totalThemeLayers += layers.length;
    else totalOverlayLayers += layers.length;
    if (layers.length > DIM_LIMITS.maxLayers) {
      warnings.push(`${modeName}.layers 数量 ${layers.length} 超过引擎上限 ${DIM_LIMITS.maxLayers}`);
    }
    layers.forEach((l, idx) => {
      if (!l || typeof l !== "object") {
        errors.push(`${modeName}.layers[${idx}] 不是对象`);
        return;
      }
      const lid = l.id || `layer_${idx}`;
      if (!DIM_LAYER_TYPE_SET.has(l.type)) {
        errors.push(`${modeName}/${lid}: 未知图层类型 "${l.type}"`);
      }
      if (l.hidden) {
        warnings.push(`${modeName}/${lid}: 已设置 hidden=true（dimcast ≥1.5.8 生效，旧版引擎仍会绘制）`);
      }
      if (l.type === "image" || (l.type === "map" && l.src)) {
        if (!l.src) warnings.push(`${modeName}/${lid}: 贴图未上传 src（导出后不会显示）`);
        else if (!isSafeRelPath(l.src)) errors.push(`${modeName}/${lid}: 资源路径不安全 "${l.src}"`);
        else if (!hasAsset(l.src)) errors.push(`${modeName}/${lid}: 缺少引用的资源 "${l.src}"`);
      }
      if (typeof l.bind === "string" && l.bind.includes("{{")) {
        tplRe.lastIndex = 0;
        let m;
        while ((m = tplRe.exec(l.bind)) !== null) {
          if (!VALID_TOKEN_KEYS.has(m[1])) {
            warnings.push(`${modeName}/${lid}: bind 含未知变量 {{${m[1]}}}`);
          } else if (DCY11_UNSUPPORTED_KEYS.has(m[1])) {
            warnings.push(`${modeName}/${lid}: {{${m[1]}}} 在 820A(DCY11-753) 实车上无源或恒0，建议改用实车可用信号`);
          }
        }
      }
      if (l.valueBind) {
        const vb = String(l.valueBind).trim().replace(/^\{\{|\}\}$/g, "").trim();
        if (vb && !VALID_NUMERIC_TOKEN_KEYS.has(vb)) {
          warnings.push(`${modeName}/${lid}: valueBind "${vb}" 不是已登记的数值信号`);
        } else if (vb && DCY11_UNSUPPORTED_KEYS.has(vb)) {
          warnings.push(`${modeName}/${lid}: valueBind "${vb}" 在 820A(DCY11-753) 实车上无源或恒0，建议改用实车可用信号`);
        }
      }
      for (const [condLabel, condObj] of [["when", l.when], ["warnWhen", l.warnWhen]]) {
        if (condObj && typeof condObj === "object") {
          for (const wk of Object.keys(condObj)) {
            if (!VALID_WHEN_KEYS.has(wk)) {
              warnings.push(`${modeName}/${lid}: ${condLabel} 含未知条件键 "${wk}"`);
            } else if (DCY11_UNSUPPORTED_WHEN_KEYS.has(wk)) {
              warnings.push(`${modeName}/${lid}: ${condLabel}.${wk} 在 820A(DCY11-753) 实车上无源或恒空`);
            }
          }
        }
      }
      for (const ck of ["color", "highlightColor", "background", "borderColor", "strokeColor", "dimColor", "warnColor"]) {
        const cv = l[ck];
        if (!cv) continue;
        if (String(cv).trim().startsWith("$")) {
          const tName = String(cv).trim().slice(1);
          if (!rawTokenKeys.has(tName) && !definedTokens.has(tName)) {
            warnings.push(`${modeName}/${lid}: ${ck} 引用了未定义的色板变量 "${cv}"`);
          }
        } else if (!isValidColorOrToken(cv, definedTokens)) {
          warnings.push(`${modeName}/${lid}: ${ck} 色值格式无效 "${cv}"`);
        }
      }
      const absX = originX + Number(l.x || 0);
      const absY = originY + Number(l.y || 0);
      const lw = Number(l.w || 0), lh = Number(l.h || 0);
      const isPaintedGroup = l.type === "group" && (Boolean(l.background) || (Boolean(l.borderColor) && Number(l.borderWidth || 0) > 0));
      if (!l.hidden && l.type !== "svg_path" && (l.type !== "group" || isPaintedGroup)) {
        if (absX < 0 || absY < 0 || absX + lw > CANVAS_W || absY + lh > CANVAS_H) {
          warnings.push(`${modeName}/${lid}: 超出 1920×720 逻辑画布 (${absX},${absY},${lw}×${lh})`);
        }
        for (const z of zones) {
          const [bx, by, bw, bh] = z.bbox || [0, 0, 0, 0];
          if (rectsOverlap(absX, absY, lw, lh, bx, by, bw, bh)) {
            const sev = zoneSeverity(z);
            zoneHits.push({ mode: modeName, layerId: lid, zoneId: z.id, zoneName: z.name, severity: sev });
            if (sev === "opaque") {
              warnings.push(`${modeName}/${lid}: 重叠原车实底遮挡区 ${z.id}(${z.name})，实车上会被遮住`);
            }
          }
        }
      }
      if (l.type === "group") {
        checkLayers(l.children || [], `${modeName}/${lid}`, depth + 1, absX, absY);
      }
    });
  };

  checkLayers(model.themeMode?.layers || [], "themeMode");
  checkLayers(model.mapOverlayMode?.layers || [], "mapOverlayMode");
  if (totalThemeLayers > DIM_LIMITS.maxLayers) {
    warnings.push(`themeMode 递归图层总数 ${totalThemeLayers} 超过单层上限 ${DIM_LIMITS.maxLayers}`);
  }
  if (totalOverlayLayers > DIM_LIMITS.maxLayers) {
    warnings.push(`mapOverlayMode 递归图层总数 ${totalOverlayLayers} 超过单层上限 ${DIM_LIMITS.maxLayers}`);
  }

  const vp = model.mapOverlayMode?.viewport;
  if (vp && typeof vp === "object") {
    const vx = Number(vp.x ?? 0), vy = Number(vp.y ?? 0), vw = Number(vp.w ?? 0), vh = Number(vp.h ?? 0);
    if (![vx, vy, vw, vh].every(Number.isFinite)) {
      errors.push(`mapOverlayMode.viewport 坐标或宽高包含非数值`);
    } else {
      if (vx < 0 || vy < 0 || vx + vw > CANVAS_W || vy + vh > CANVAS_H) {
        warnings.push(`mapOverlayMode.viewport 超出 1920×720 画布范围 (${vx},${vy},${vw}×${vh})`);
      }
      if (vw <= 0 || vh <= 0) {
        errors.push(`mapOverlayMode.viewport 宽高必须大于 0 (${vw}×${vh})`);
      }
    }
  }

  return { ok: errors.length === 0, jsonBytes, errors, warnings, zoneHits };
}

/** 构造可复制到 jimu.autotask 的自动化联动 JSON 示例 */
export function buildAutoTaskSnippets(model) {
  const id = String(model?.id || "custom_dim");
  const name = String(model?.name || id);
  return {
    parkTitle: `挂 P 档切换仪表主题「${name}」`,
    parkAction: {
      type: "send_intent",
      intentType: "broadcast",
      intentAction: "com.uestcit.jimu.dimcast.ACTION_SET_MODE",
      intentPackage: "com.uestcit.jimu.dimcast",
      intentExtras: ["mode=THEME"],
      thenThemeAction: {
        type: "send_intent",
        intentType: "broadcast",
        intentAction: "com.uestcit.jimu.dimcast.ACTION_SET_THEME",
        intentPackage: "com.uestcit.jimu.dimcast",
        intentExtras: [`themeId=${id}`],
      },
    },
    driveAction: {
      type: "send_intent",
      intentType: "broadcast",
      intentAction: "com.uestcit.jimu.dimcast.ACTION_SET_MODE",
      intentPackage: "com.uestcit.jimu.dimcast",
      intentExtras: ["mode=MAP_OVERLAY"],
    },
    note: "需确保 Android 9 显式设置 intentPackage=com.uestcit.jimu.dimcast；若主题含驻车 MP4，挂 D 档或车速 > 0.5 km/h 引擎会自动释放解码器。",
  };
}

