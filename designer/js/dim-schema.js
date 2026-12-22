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
  { type: "text", label: "动态文本", desc: "绑定 48+ 车机变量，缺信号自动清洗", supportsDimcast13: true },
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
  "XC",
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
  { key: "vehicle.gear", label: "档位", group: "动力车况", sample: "P", numeric: false, powertrain: "all" },
  { key: "vehicle.driveMode", label: "驾驶模式码", group: "动力车况", sample: "SPORT", numeric: false, powertrain: "all" },
  { key: "vehicle.driveModeLabel", label: "驾驶模式名", group: "动力车况", sample: "SPORT", numeric: false, powertrain: "all" },
  { key: "vehicle.rpm", label: "发动机转速", group: "动力车况", sample: "850", numeric: true, min: 0, max: 7000, unit: "RPM", powertrain: "all" },
  { key: "vehicle.fuelPct", label: "燃油百分比", group: "动力车况", sample: "72", numeric: true, min: 0, max: 100, unit: "%", powertrain: "all" },
  { key: "vehicle.evPct", label: "动力电池%", group: "动力车况", sample: "84", numeric: true, min: 0, max: 100, unit: "%", powertrain: "phev" },
  { key: "vehicle.rangeKm", label: "综合续航 km", group: "动力车况", sample: "418", numeric: true, min: 0, max: 800, unit: "KM", powertrain: "all" },
  { key: "vehicle.odometerKm", label: "总里程 km", group: "动力车况", sample: "18240", numeric: true, min: 0, max: 200000, unit: "KM", powertrain: "all" },
  { key: "vehicle.tempAmbient", label: "车外温度 ℃", group: "动力车况", sample: "18.5", numeric: true, min: -40, max: 60, unit: "℃", powertrain: "all" },
  { key: "vehicle.tempIndoor", label: "车内温度 ℃", group: "动力车况", sample: "22", numeric: true, min: -20, max: 60, unit: "℃", powertrain: "all" },
  { key: "vehicle.coolantTemp", label: "冷却液温 ℃", group: "动力车况", sample: "89", numeric: true, min: 0, max: 130, unit: "℃", powertrain: "all" },
  { key: "vehicle.handbrake", label: "电子手刹", group: "动力车况", sample: "拉起", numeric: false, powertrain: "all" },
  // 胎压 / 车身 / 车窗门锁
  { key: "vehicle.tireFL", label: "左前胎压 kPa", group: "胎压车身", sample: "242", numeric: true, min: 150, max: 350, unit: "kPa", powertrain: "all" },
  { key: "vehicle.tireFR", label: "右前胎压 kPa", group: "胎压车身", sample: "241", numeric: true, min: 150, max: 350, unit: "kPa", powertrain: "all" },
  { key: "vehicle.tireRL", label: "左后胎压 kPa", group: "胎压车身", sample: "245", numeric: true, min: 150, max: 350, unit: "kPa", powertrain: "all" },
  { key: "vehicle.tireRR", label: "右后胎压 kPa", group: "胎压车身", sample: "244", numeric: true, min: 150, max: 350, unit: "kPa", powertrain: "all" },
  { key: "vehicle.tireWarn", label: "胎压告警", group: "胎压车身", sample: "正常", numeric: false, powertrain: "all" },
  { key: "vehicle.doorOpen", label: "门是否打开", group: "胎压车身", sample: "false", numeric: false, powertrain: "all" },
  { key: "vehicle.doorLabel", label: "车门状态文案", group: "胎压车身", sample: "", numeric: false, powertrain: "all" },
  { key: "vehicle.allLocked", label: "是否全锁", group: "胎压车身", sample: "true", numeric: false, powertrain: "all" },
  { key: "vehicle.lockLabel", label: "门锁状态文案", group: "胎压车身", sample: "已落锁", numeric: false, powertrain: "all" },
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
  { key: "vehicle.hvacFan", label: "空调风量", group: "空调 AQI", sample: "3", numeric: true, min: 0, max: 7, unit: "档", powertrain: "all" },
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
  { key: "vehicle.tripFuel", label: "行程油耗", group: "能耗行程", sample: "7.2", numeric: true, min: 0, max: 30, unit: "L/100km", powertrain: "all" },
  { key: "vehicle.tripEle", label: "行程电耗", group: "能耗行程", sample: "12.8", numeric: true, min: 0, max: 50, unit: "kWh/100km", powertrain: "phev" },
  { key: "vehicle.tripDistKm", label: "本次里程", group: "能耗行程", sample: "34", numeric: true, min: 0, max: 1000, unit: "KM", powertrain: "all" },
  { key: "vehicle.tripDistDayKm", label: "今日里程", group: "能耗行程", sample: "52", numeric: true, min: 0, max: 1000, unit: "KM", powertrain: "all" },
  { key: "vehicle.tripElePct", label: "纯电占比%", group: "能耗行程", sample: "62", numeric: true, min: 0, max: 100, unit: "%", powertrain: "phev" },
  { key: "vehicle.oilTemp", label: "机油温度 ℃ (VHAL)", group: "能耗行程", sample: "98", numeric: true, min: 0, max: 160, unit: "℃", powertrain: "all" },
  { key: "vehicle.chargeRate", label: "充放电率 (VHAL)", group: "能耗行程", sample: "0.0", numeric: true, min: -150, max: 150, unit: "kW", powertrain: "phev" },
  { key: "vehicle.chargeConnected", label: "充电枪连接", group: "能耗行程", sample: "未连接", numeric: false, powertrain: "phev" },
  // 动态 / 安全警示（autotask ISensor 全量）
  { key: "vehicle.acceleratorPct", label: "油门深度%", group: "动态警示", sample: "18", numeric: true, min: 0, max: 100, unit: "%", powertrain: "all" },
  { key: "vehicle.brakePct", label: "刹车深度%", group: "动态警示", sample: "0", numeric: true, min: 0, max: 100, unit: "%", powertrain: "all" },
  { key: "vehicle.steeringAngle", label: "方向盘转角°", group: "动态警示", sample: "0", numeric: true, min: -540, max: 540, unit: "°", powertrain: "all" },
  { key: "vehicle.accel", label: "纵向加速度", group: "动态警示", sample: "0.0", numeric: true, min: -10, max: 10, unit: "m/s²", powertrain: "all" },
  { key: "vehicle.engineState", label: "发动机状态", group: "动态警示", sample: "待机", numeric: false, powertrain: "all" },
  { key: "vehicle.ignitionState", label: "点火状态", group: "动态警示", sample: "ON", numeric: false, powertrain: "all" },
  { key: "vehicle.oilLevel", label: "机油液位", group: "动态警示", sample: "正常", numeric: false, powertrain: "all" },
  { key: "vehicle.beltDriver", label: "主驾安全带", group: "动态警示", sample: "已系", numeric: false, powertrain: "all" },
  { key: "vehicle.beltPassenger", label: "副驾安全带", group: "动态警示", sample: "未系", numeric: false, powertrain: "all" },
  { key: "vehicle.beltUnbuckled", label: "主驾未系安全带", group: "动态警示", sample: "false", numeric: false, powertrain: "all" },
  { key: "vehicle.warnFuelLow", label: "低油报警", group: "动态警示", sample: "", numeric: false, powertrain: "all" },
  { key: "vehicle.warnEvLow", label: "低电报警", group: "动态警示", sample: "", numeric: false, powertrain: "phev" },
  { key: "vehicle.warnOilPressure", label: "机油压力报警", group: "动态警示", sample: "", numeric: false, powertrain: "all" },
  { key: "vehicle.warnCoolantHigh", label: "水温过高报警", group: "动态警示", sample: "", numeric: false, powertrain: "all" },
  { key: "vehicle.warnTransTempHigh", label: "变速箱高温报警", group: "动态警示", sample: "", numeric: false, powertrain: "all" },
  { key: "vehicle.warnActive", label: "任意告警激活", group: "动态警示", sample: "false", numeric: false, powertrain: "all" },
];

export const VALUE_BIND_OPTIONS = DIM_TOKENS.filter((t) => t.numeric);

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
  { key: "beltUnbuckled", label: "主驾未系安全带" },
  { key: "charging", label: "充电枪已连接" },
  { key: "warnActive", label: "仪表告警激活" },
];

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
    gear: "P",
    speedKmh: 0,
    rpm: 820,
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
    handbrake: "拉起",
    tireWarnLevel: 0,
    doorOpen: false,
    doorLabel: "",
    windowOpen: false,
    windowLabel: "",
    allLocked: false,
    lockLabel: "未锁",
    nightMode: false,
  },
  drive_cruise: {
    label: "D 档巡航通勤",
    gear: "D",
    speedKmh: 62,
    rpm: 2450,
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
    handbrake: "松开",
    tireWarnLevel: 0,
    doorOpen: false,
    doorLabel: "",
    windowOpen: false,
    windowLabel: "",
    allLocked: true,
    lockLabel: "已落锁",
    nightMode: false,
  },
  drive_navi_cross: {
    label: "导航 + 路口放大",
    gear: "D",
    speedKmh: 48,
    rpm: 2050,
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
    handbrake: "松开",
    tireWarnLevel: 0,
    doorOpen: false,
    doorLabel: "",
    windowOpen: false,
    windowLabel: "",
    allLocked: true,
    lockLabel: "已落锁",
    nightMode: false,
  },
  night_dim: {
    label: "夜间低眩光",
    gear: "D",
    speedKmh: 76,
    rpm: 2150,
    driveModeLabel: "COMFORT",
    musicActive: true,
    playing: true,
    lyricSample: "zh",
    navigating: false,
    cruising: true,
    crossViewShowing: false,
    handbrake: "松开",
    tireWarnLevel: 0,
    doorOpen: false,
    doorLabel: "",
    windowOpen: false,
    windowLabel: "",
    allLocked: true,
    lockLabel: "已落锁",
    nightMode: true,
  },
  silent: {
    label: "无音乐静默",
    gear: "P",
    speedKmh: 0,
    rpm: 780,
    driveModeLabel: "COMFORT",
    musicActive: false,
    playing: false,
    lyricSample: "empty",
    navigating: false,
    cruising: false,
    crossViewShowing: false,
    handbrake: "拉起",
    tireWarnLevel: 0,
    doorOpen: false,
    doorLabel: "",
    windowOpen: false,
    windowLabel: "",
    allLocked: true,
    lockLabel: "已落锁",
    nightMode: false,
  },
  alert_demo: {
    label: "车门/胎压告警",
    gear: "P",
    speedKmh: 0,
    rpm: 850,
    driveModeLabel: "SPORT",
    musicActive: true,
    playing: false,
    lyricSample: "empty",
    navigating: false,
    cruising: false,
    crossViewShowing: false,
    handbrake: "拉起",
    tireWarnLevel: 2,
    tireFL: 192,
    doorOpen: true,
    doorLabel: "主驾门/尾门",
    windowOpen: true,
    windowLabel: "左前窗",
    winFL: 35,
    allLocked: false,
    lockLabel: "未锁",
    nightMode: false,
  },
};

/** 创建一致性车况快照（彻底杜绝 P 档 + 2850 RPM 自相矛盾）。 */
export function createDefaultSimState() {
  return {
    scenario: "park_show",
    powertrain: "phev", // "ice" | "phev"
    gear: "P",
    speedKmh: 0,
    rpm: 820,
    driveModeLabel: "COMFORT",
    fuelPct: 72,
    evPct: 84,
    rangeKm: 418,
    odometerKm: 18240,
    tempAmbient: 18.5,
    tempIndoor: 22,
    coolantTemp: 89,
    handbrake: "拉起",
    tireFL: 242,
    tireFR: 241,
    tireRL: 245,
    tireRR: 244,
    tireWarnLevel: 0,
    doorOpen: false,
    doorLabel: "",
    allLocked: true,
    lockLabel: "已落锁",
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
    tripDistDayKm: 52,
    tripElePct: 62,
    oilTemp: 98,
    chargeRate: 0,
    chargeConnected: false,
    pm25Ambient: 28,
    pm25Indoor: 6,
    co2Indoor: 620,
    rain: 0,
    acceleratorPct: 0,
    brakePct: 0,
    steeringAngle: 0,
    accel: 0,
    engineState: "熄火",
    ignitionState: "ON",
    oilLevel: "正常",
    beltDriver: "已系",
    beltPassenger: "未系",
    beltUnbuckled: false,
    warnFuelLow: false,
    warnEvLow: false,
    warnOilPressure: false,
    warnCoolantHigh: false,
    warnTransTempHigh: false,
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
    beltUnbuckled: Boolean(sim.beltUnbuckled),
    warnFuelLow: Boolean(sim.warnFuelLow),
    warnEvLow: Boolean(sim.warnEvLow),
    warnOilPressure: Boolean(sim.warnOilPressure),
    warnCoolantHigh: Boolean(sim.warnCoolantHigh),
    warnTransTempHigh: Boolean(sim.warnTransTempHigh),
    warnActive: Boolean(sim.warnFuelLow || sim.warnEvLow || sim.warnOilPressure || sim.warnCoolantHigh || sim.warnTransTempHigh),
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
  if (when.driveMode && !matchesTokenList(when.driveMode, snap.driveModeLabel) && !matchesTokenList(when.driveMode, snap.driveMode)) {
    return false;
  }
  if (typeof when.beltUnbuckled === "boolean" && when.beltUnbuckled !== snap.beltUnbuckled) return false;
  if (typeof when.charging === "boolean" && when.charging !== snap.chargeConnected) return false;
  if (typeof when.warnActive === "boolean" && when.warnActive !== snap.warnActive) return false;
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
    case "vehicle.tireFL": return fmtInt(snap.tireFL);
    case "vehicle.tireFR": return fmtInt(snap.tireFR);
    case "vehicle.tireRL": return fmtInt(snap.tireRL);
    case "vehicle.tireRR": return fmtInt(snap.tireRR);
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
    case "vehicle.hvacFan": return snap.hvacFan >= 0 ? String(snap.hvacFan) : "";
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
    case "vehicle.tripDistKm": return fmtInt(snap.tripDistKm);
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
    case "time.hhmm": return formatClockPattern("HH:mm", now);
    case "time.date": return formatClockPattern("M月d日 EEEE", now);
    default: return "";
  }
}

export function bindNumeric(key, snap, fallback = NaN) {
  const k = String(key || "").trim().replace(/^\{\{|\}\}$/g, "").trim();
  switch (k) {
    case "music.progressPct": return snap.musicProgressPct;
    case "lyric.progressPct": return (snap.lyricLineProgress || 0) * 100;
    case "vehicle.speed": return snap.speedKmh;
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
    case "navi.nextTurnDistM": return snap.naviNextTurnDistM;
    case "navi.remainDistM": return snap.naviRemainDistM;
    case "navi.remainTimeSec": return snap.naviRemainTimeSec;
    case "navi.cameraDistM": return snap.naviCameraDistM;
    case "navi.cameraSpeed": return snap.naviCameraSpeed;
    case "navi.sapaDistM": return snap.naviSapaDistM;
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
  s = s.replace(/续航\s*km/gi, "");
  s = s.replace(/\s*\/\/\s*(?=\/\/)/g, " ");
  s = s.replace(/([·\-|]\s*){2,}/g, "$1");
  s = s.trim();
  let changed = true;
  while (changed && s.length > 0) {
    changed = false;
    for (const tok of ["//", "·", "-", "|", ","]) {
      if (s.startsWith(tok)) {
        s = s.slice(tok.length).trim();
        changed = true;
      }
      if (s.endsWith(tok)) {
        s = s.slice(0, s.length - tok.length).trim();
        changed = true;
      }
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
    const map =
      model.driveModeTokens[dmKey] ||
      (dmKey.endsWith("+") ? model.driveModeTokens[dmKey.slice(0, -1)] : null);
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

/** 镜像 TightBoundsCalculator.compute() */
export function computeTightBounds(layers, snap, canvasW = CANVAS_W, canvasH = CANVAS_H, padPx = 4) {
  if (!Array.isArray(layers) || !layers.length || !snap) {
    return { x: 0, y: 0, w: 0, h: 0, empty: true, memMb: 0 };
  }
  let minL = Infinity, minT = Infinity, maxR = -Infinity, maxB = -Infinity;
  let any = false;
  for (const layer of layers) {
    if (!matchesCondition(layer.when, snap)) continue;
    if (layer.type === "lyric") {
      const hasLyric = Boolean(snap.lyricCurr);
      const hasFallback = layer.showTitleWhenNoLyric !== false && Boolean(snap.title);
      if (!hasLyric && !hasFallback) continue;
    }
    let lx = Number(layer.x || 0);
    let ly = Number(layer.y || 0);
    let lw = Number(layer.w || 0);
    let lh = Number(layer.h || 0);
    const cv = snap.crossViewShowing ? layer.adjustWhen?.crossView : null;
    if (cv) {
      if (cv.x !== undefined) lx = Number(cv.x);
      if (cv.y !== undefined) ly = Number(cv.y);
      if (cv.w !== undefined) lw = Number(cv.w);
      if (cv.h !== undefined) lh = Number(cv.h);
    }
    if (lw <= 0 || lh <= 0) continue;
    const pad = Math.max(0, padPx) + Math.ceil(Number(layer.borderWidth || 0));
    minL = Math.min(minL, lx + (snap.offsetX || 0) - pad);
    minT = Math.min(minT, ly + (snap.offsetY || 0) - pad);
    maxR = Math.max(maxR, lx + lw + (snap.offsetX || 0) + pad);
    maxB = Math.max(maxB, ly + lh + (snap.offsetY || 0) + pad);
    any = true;
  }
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

function isSafeRelPath(p) {
  if (!p) return true;
  const s = String(p).replace(/\\/g, "/");
  return !s.startsWith("/") && !s.includes(":") && !s.includes("..");
}

/** 1:1 镜像 verify-dim-theme.py + A–H 分级告警（区分 A/H 实底 vs B–G 半透/字形） */
export function validateDimTheme(model, assetsMap, geometry) {
  const errors = [];
  const warnings = [];
  const zoneHits = []; // { layerId, zoneId, zoneName, severity: "opaque"|"translucent"|"glyph", mode }

  if (!model || typeof model !== "object") {
    return { ok: false, errors: ["模型对象为空"], warnings, zoneHits };
  }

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
    return assetsMap instanceof Map ? assetsMap.has(rel) : Boolean(assetsMap[rel]);
  };
  const assetSize = (rel) => {
    const v = assetsMap instanceof Map ? assetsMap.get(rel) : assetsMap?.[rel];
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

  const checkLayers = (layers, modeName, depth = 0) => {
    if (depth > DIM_LIMITS.maxGroupDepth) {
      errors.push(`${modeName}: group 嵌套超过上限 ${DIM_LIMITS.maxGroupDepth} 层`);
      return;
    }
    if (!Array.isArray(layers)) {
      errors.push(`${modeName}.layers 必须是数组`);
      return;
    }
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
      if (l.type === "image") {
        if (!l.src) warnings.push(`${modeName}/${lid}: 贴图未上传 src（导出后不会显示）`);
        else if (!isSafeRelPath(l.src)) errors.push(`${modeName}/${lid}: 贴图路径不安全 "${l.src}"`);
        else if (!hasAsset(l.src)) errors.push(`${modeName}/${lid}: 缺少引用的贴图资源 "${l.src}"`);
      }
      if (depth === 0 && l.type !== "svg_path") {
        const lx = Number(l.x || 0), ly = Number(l.y || 0), lw = Number(l.w || 0), lh = Number(l.h || 0);
        if (lx < 0 || ly < 0 || lx + lw > CANVAS_W || ly + lh > CANVAS_H) {
          warnings.push(`${modeName}/${lid}: 超出 1920×720 逻辑画布 (${lx},${ly},${lw}×${lh})`);
        }
        for (const z of zones) {
          const [bx, by, bw, bh] = z.bbox || [0, 0, 0, 0];
          if (rectsOverlap(lx, ly, lw, lh, bx, by, bw, bh)) {
            const sev = zoneSeverity(z);
            zoneHits.push({ mode: modeName, layerId: lid, zoneId: z.id, zoneName: z.name, severity: sev });
            if (sev === "opaque") {
              warnings.push(`${modeName}/${lid}: 重叠原车实底遮挡区 ${z.id}(${z.name})，实车上会被遮住`);
            }
          }
        }
      }
      if (l.type === "group") {
        checkLayers(l.children || [], `${modeName}/${lid}`, depth + 1);
      }
    });
  };

  checkLayers(model.themeMode?.layers || [], "themeMode");
  checkLayers(model.mapOverlayMode?.layers || [], "mapOverlayMode");

  const vp = model.mapOverlayMode?.viewport;
  if (vp && typeof vp === "object") {
    const vx = Number(vp.x ?? 0), vy = Number(vp.y ?? 0), vw = Number(vp.w ?? 0), vh = Number(vp.h ?? 0);
    if (vx < 0 || vy < 0 || vx + vw > CANVAS_W || vy + vh > CANVAS_H) {
      warnings.push(`mapOverlayMode.viewport 超出 1920×720 画布范围 (${vx},${vy},${vw}×${vh})`);
    }
    if (vw <= 0 || vh <= 0) {
      errors.push(`mapOverlayMode.viewport 宽高必须大于 0 (${vw}×${vh})`);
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

