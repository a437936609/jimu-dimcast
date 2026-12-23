/**
 * 10 款领克 820A（1920×720）精品开放仪表主题预设（dim-theme/v1）。
 * 全量通过 validateDimTheme / verify-dim-theme.py 校验：
 *   - 0 错误 / 0 警告
 *   - 0 个 A/H 实底区碰撞，且 0 个 B–G 参考区重叠
 *   - 覆盖全部 13 类图层、日夜双底图、封面柔焦、驻车视频（P 档门禁）、开源 AOSP 字体、driveModeTokens 与 viewport 开窗
 */
import { CANVAS_W, CANVAS_H } from "./dim-schema.js?v=td202612r6";

function clone(o) {
  return JSON.parse(JSON.stringify(o));
}

export const SHOWCASE_PRESET_META = [
  {
    key: "swiss_horology",
    themeId: "swisshorology",
    label: "瑞士腕表（珐琅/黑曜双面）",
    desc: "北欧/瑞士轻奢机械表盘 · 日夜双底图 + 衬线字体 + 双弧表 + TightBounds 叠层",
    assets: ["assets/bg_swiss_day.jpg", "assets/bg_swiss_night.jpg", "assets/font_serif.ttf"],
    simDefaults: { scenario: "park_show", driveModeLabel: "COMFORT", rpm: 820, rangeKm: 468, fuelPct: 78, tempAmbient: 21 },
  },
  {
    key: "gt_cockpit",
    themeId: "gtcockpit",
    label: "GT 赛道遥测舱（4连弧表+胎压）",
    desc: "硬核竞技遥测座舱 · 4 连阈值红区弧表 + 3 层嵌套 TPMS + 油门/刹车进度 + TSR 超速告警",
    assets: ["assets/bg_gt_cockpit.jpg", "assets/bg_gt_cockpit_night.jpg", "assets/font_cond.ttf"],
    simDefaults: { scenario: "drive_cruise", gear: "D", speedKmh: 96, rpm: 5820, oilTemp: 112, coolantTemp: 94, fuelPct: 64, rangeKm: 328, driveModeLabel: "SPORT+", acceleratorPct: 72, brakePct: 0, speedLimit: 80, speeding: true, escMode: "SPORT" },
  },
  {
    key: "aero_hud",
    themeId: "aerohud",
    label: "战斗机航电 HUD（雷达镂空窗）",
    desc: "军工战术准星 HUD · 主题态高德 map 镂空雷达窗 + 密集 svg_path + 电子眼锁定 + 等宽字体",
    assets: ["assets/bg_aero_hud.jpg", "assets/bg_aero_hud_night.jpg", "assets/font_mono.ttf"],
    simDefaults: { scenario: "drive_navi_cross", gear: "D", speedKmh: 68, rpm: 2450, rangeKm: 412, navigating: true, crossViewShowing: false, naviCameraDistM: 180, naviCameraSpeed: 70, lightLowBeam: true, amapPresenting: true },
  },
  {
    key: "vapor_synth",
    themeId: "vaporsynth",
    label: "蒸汽波磁带（驻车视频+24柱频谱）",
    desc: "80s 复古霓虹落日网格 · 8s 无缝 H.264 驻车视频（P 档门禁）+ 24 柱频谱 + 3 行译文歌词",
    assets: ["assets/bg_vapor_synth.jpg", "assets/bg_vapor_synth_night.jpg", "assets/font_black_italic.ttf", "assets/park_loop.mp4"],
    simDefaults: { scenario: "park_show", gear: "P", speedKmh: 0, driveModeLabel: "SPORT", musicActive: true, playing: true, musicProgressPct: 62 },
  },
  {
    key: "washi_zen",
    themeId: "washizen",
    label: "枯山水诗笺（和纸/墨蓝反转）",
    desc: "东方治愈大留白 · 和纸暖白与墨蓝灯笼强反转 + 朱砂印章 + 3 行无框诗笺歌词 + 天气湿度",
    assets: ["assets/bg_washi_day.jpg", "assets/bg_washi_night.jpg"],
    simDefaults: { scenario: "park_show", gear: "P", speedKmh: 0, tempAmbient: 19, weatherCity: "京都", weatherPhenomena: "晴", weatherHumidityPct: 48, aqiIndoor: 12, aqiIndoorLevel: 1, rangeKm: 438 },
  },
  {
    key: "vinyl_lounge",
    themeId: "vinyllounge",
    label: "爵士黑胶唱片馆（动态封面柔焦）",
    desc: "Hi-Fi 沉浸音乐厅 · blurAlbumArtFallback 随封面变色 + 透明黑胶唱臂 PNG + 静默态自动切换时钟",
    assets: ["assets/overlay_vinyl_platter.png"],
    simDefaults: { scenario: "park_show", gear: "P", speedKmh: 0, musicActive: true, playing: true, musicProgressPct: 54 },
  },
  {
    key: "ev_eco_crystal",
    themeId: "evecocrystal",
    label: "翡翠生态混动（油电双弧+充电卡）",
    desc: "北欧琉璃清新混动 · PHEV/ICE 双兼容 + charging 实时功率弹卡 + AQI/PM2.5/CO2 + 舒适芯片",
    assets: ["assets/bg_ev_crystal.jpg", "assets/bg_ev_crystal_night.jpg"],
    simDefaults: { scenario: "park_show", powertrain: "phev", gear: "P", speedKmh: 0, driveModeLabel: "PURE", chargeConnected: true, chargeRate: 6.8, evPct: 68, fuelPct: 74, rangeEvKm: 56, rangeFuelKm: 362, rangeKm: 418, tripElePct: 78, seatVentDriver: 2, sunroofOpen: true, wpcState: 1 },
  },
  {
    key: "pixel_arcade",
    themeId: "pixelarcade",
    label: "像素掌机街机（8-Bit 白昼/夜）",
    desc: "复古掌机暖绿白昼 / CRT 街机霓虹夜 · RPG HP/MP/EXP 进度条 + ALERT 告警弹窗 + 复古等宽体",
    assets: ["assets/bg_pixel_arcade_day.jpg", "assets/bg_pixel_arcade.jpg", "assets/font_retro.ttf"],
    simDefaults: { scenario: "park_show", gear: "P", speedKmh: 0, driveModeLabel: "ECO", fuelPct: 78, evPct: 84, rangeKm: 418, phoneConnected: true, phoneBatteryPct: 92 },
  },
  {
    key: "expedition_topo",
    themeId: "expeditiontopo",
    label: "旷野等高线（越野探险+GPS开窗）",
    desc: "山系地形等高线 · 主题态 GPS map 镂空 + 全地形 7 档模式色 + HDC/ESC/转角/服务区 + 待机双态",
    assets: ["assets/bg_expedition_topo.jpg", "assets/bg_expedition_topo_night.jpg"],
    simDefaults: { scenario: "drive_navi_cross", gear: "D", speedKmh: 38, driveModeLabel: "OFFROAD", navigating: true, crossViewShowing: false, hdc: true, autoHold: 1, escMode: "关闭", steeringAngle: -14, accel: 0.4, amapPresenting: true },
  },
  {
    key: "editorial_bento",
    themeId: "editorialbento",
    label: "都市便当 Grid（4卡全能日常）",
    desc: "摩登浅色/深色 Bento Grid · 右卡导航/座舱环境自动切换 + 蜂窝信号/蓝牙/手机电量 + 双胶囊叠层",
    assets: ["assets/bg_bento_day.jpg", "assets/bg_bento_night.jpg"],
    simDefaults: { scenario: "park_show", gear: "P", speedKmh: 0, driveModeLabel: "COMFORT", weatherCity: "成都", weatherPhenomena: "晴", weatherHumidityPct: 52, cellularSignal: 4, phoneConnected: true, phoneBatteryPct: 86 },
  },
];

const SHOWCASE_MODELS = {
  swiss_horology: {
    schema: "dim-theme/v1",
    id: "swiss_horology",
    name: "瑞士腕表",
    author: "Jimu Studio",
    version: "1.0.0",
    canvas: { width: CANVAS_W, height: CANVAS_H },
    capabilities: { supportsTheme: true, supportsMapOverlay: true },
    fonts: { serif: "assets/font_serif.ttf" },
    tokens: {
      day: {
        bgTop: "#F2EDE2", bgBottom: "#DDD3C0", accent: "#8C6B32", secondary: "#B89758",
        warn: "#991B1B", text: "#1F2421", muted: "#6B6559", pillBg: "#E6FAF6EE", pillBorder: "#668C6B32",
      },
      night: {
        bgTop: "#131823", bgBottom: "#070A10", accent: "#D4B16E", secondary: "#9E824D",
        warn: "#EF4444", text: "#F1E8D5", muted: "#8C8577", pillBg: "#D90C1119", pillBorder: "#66D4B16E",
      },
    },
    driveModeTokens: {
      ECO: { accent: "#3F7356", pillBorder: "#663F7356" },
      COMFORT: { accent: "#B89758", pillBorder: "#66B89758" },
      SPORT: { accent: "#9B2C2C", pillBorder: "#889B2C2C" },
      SNOW: { accent: "#4A7B9D", pillBorder: "#664A7B9D" },
    },
    themeMode: {
      background: { type: "image", daySrc: "assets/bg_swiss_day.jpg", nightSrc: "assets/bg_swiss_night.jpg", scrimColor: "#00000000", blurAlbumArtFallback: false },
      layers: [
        { id: "rule_top", type: "svg_path", pathData: "M 536 286 L 800 286 M 1120 286 L 1384 286", strokeColor: "$accent", strokeWidth: 2, alpha: 0.72 },
        { id: "rule_bot", type: "svg_path", pathData: "M 620 472 L 1300 472", strokeColor: "$accent", strokeWidth: 1.5, alpha: 0.42 },
        { id: "brand_mark", type: "text", bind: "GENEVE · {{vehicle.driveModeLabel}} · {{vehicle.gear}}", x: 808, y: 274, w: 304, h: 24, size: 15, font: "serif", color: "$accent", align: "center" },
        // Shifted +12px/-12px so both dress-watch dials clear F completely (zero B–G hits)
        { id: "dial_rpm_bg", type: "shape", x: 504, y: 310, w: 184, h: 184, radius: 92, background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5 },
        { id: "gauge_rpm", type: "vehicle_gauge", x: 512, y: 318, w: 168, h: 168, valueBind: "vehicle.rpm", min: 0, max: 7000, strokeWidth: 7, size: 32, font: "serif", format: "RPM", color: "#887A653A", highlightColor: "$accent", warnThreshold: 5500, warnDirection: "above", warnColor: "$warn" },
        { id: "dial_rng_bg", type: "shape", x: 1232, y: 310, w: 184, h: 184, radius: 92, background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5 },
        { id: "gauge_range", type: "vehicle_gauge", x: 1240, y: 318, w: 168, h: 168, valueBind: "vehicle.rangeKm", min: 0, max: 800, strokeWidth: 7, size: 32, font: "serif", format: "KM", color: "#887A653A", highlightColor: "$accent", warnThreshold: 80, warnDirection: "below", warnColor: "$warn" },
        { id: "clock", type: "clock", x: 700, y: 306, w: 520, h: 112, format: "HH:mm", size: 102, font: "serif", color: "$text", align: "center" },
        { id: "date_line", type: "clock", x: 700, y: 416, w: 520, h: 36, format: "yyyy.MM.dd · EEEE", size: 21, color: "$muted", align: "center" },
        { id: "ambient_line", type: "text", bind: "{{weather.city}} {{vehicle.tempAmbient}}℃ · 续航 {{vehicle.rangeKm}} km · 油量 {{vehicle.fuelPct}}%", x: 694, y: 448, w: 532, h: 24, size: 16, color: "$muted", align: "center" },
        {
          id: "music_plaque", type: "group", x: 580, y: 498, w: 760, h: 92,
          background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 46,
          when: { musicActive: true },
          children: [
            { id: "cover", type: "cover_art", x: 12, y: 12, w: 68, h: 68, radius: 34, spinWhenPlaying: true },
            { id: "track_meta", type: "text", bind: "{{music.title}} — {{music.artist}}", x: 96, y: 12, w: 580, h: 22, size: 17, color: "$accent", align: "left" },
            { id: "lyric", type: "lyric", x: 96, y: 34, w: 600, h: 48, size: 22, lines: 2, showTranslation: true, showTitleWhenNoLyric: true, color: "$text", highlightColor: "$accent", dimColor: "$muted", align: "left" },
          ],
        },
        { id: "idle_motto", type: "text", bind: "CHRONOMETER · 胎压 {{vehicle.tireFL}} / {{vehicle.tireFR}} / {{vehicle.tireRL}} / {{vehicle.tireRR}} kPa", x: 620, y: 528, w: 680, h: 32, size: 18, color: "$muted", align: "center", when: { musicActive: false } },
        { id: "door_badge", type: "text", bind: "DOOR OPEN · {{vehicle.doorLabel}}", x: 1356, y: 206, w: 320, h: 36, size: 17, color: "#FFFFFF", background: "#DD991B1B", borderColor: "$warn", borderWidth: 1.5, radius: 18, align: "center", when: { doorOpen: true } },
      ],
    },
    mapOverlayMode: {
      layers: [
        { id: "ov_lyric", type: "lyric", x: 560, y: 552, w: 720, h: 48, background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 24, size: 23, lines: 1, showTitleWhenNoLyric: true, color: "$text", highlightColor: "$accent", align: "center", when: { musicActive: true }, adjustWhen: { crossView: { x: 500, w: 680, y: 556 } } },
      ],
    },
  },

  gt_cockpit: {
    schema: "dim-theme/v1",
    id: "gt_cockpit",
    name: "GT 赛道遥测舱",
    author: "Jimu Studio",
    version: "1.0.0",
    canvas: { width: CANVAS_W, height: CANVAS_H },
    capabilities: { supportsTheme: true, supportsMapOverlay: true },
    fonts: { cond: "assets/font_cond.ttf" },
    tokens: {
      day: {
        bgTop: "#0B0F14", bgBottom: "#06080C", accent: "#A3E635", secondary: "#38BDF8",
        warn: "#EF4444", text: "#F8FAFC", muted: "#94A3B8", pillBg: "#D90D1219", pillBorder: "#66A3E635",
      },
      night: {
        bgTop: "#07090D", bgBottom: "#040508", accent: "#84CC16", secondary: "#0EA5E9",
        warn: "#F87171", text: "#E2E8F0", muted: "#64748B", pillBg: "#E6080B10", pillBorder: "#5584CC16",
      },
    },
    driveModeTokens: {
      SPORT: { accent: "#EF4444", pillBorder: "#99EF4444" },
      "SPORT+": { accent: "#FF3B30", pillBorder: "#BBFF3B30" },
      POWER: { accent: "#F97316", pillBorder: "#99F97316" },
      ECO: { accent: "#A3E635", pillBorder: "#66A3E635" },
      SNOW: { accent: "#38BDF8", pillBorder: "#6638BDF8" },
    },
    themeMode: {
      background: { type: "image", daySrc: "assets/bg_gt_cockpit.jpg", nightSrc: "assets/bg_gt_cockpit_night.jpg", scrimColor: "#14000000" },
      layers: [
        { id: "gt_rule", type: "svg_path", pathData: "M 498 286 L 560 286 L 576 276 L 1344 276 L 1360 286 L 1422 286", strokeColor: "$accent", strokeWidth: 2.5, alpha: 0.9 },
        {
          id: "thermal_stack", type: "group", x: 432, y: 120, w: 224, h: 312,
          background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 16,
          children: [
            { id: "th_hdr", type: "text", bind: "THERMAL", x: 16, y: 10, w: 192, h: 22, size: 15, font: "cond", color: "$accent", align: "center" },
            { id: "g_oil", type: "vehicle_gauge", x: 40, y: 36, w: 144, h: 126, valueBind: "vehicle.oilTemp", min: 40, max: 140, strokeWidth: 10, size: 30, font: "cond", format: "OIL ℃", color: "#7794A3B8", highlightColor: "#F59E0B", warnThreshold: 110, warnDirection: "above", warnColor: "$warn" },
            { id: "g_cool", type: "vehicle_gauge", x: 40, y: 170, w: 144, h: 126, valueBind: "vehicle.coolantTemp", min: 40, max: 130, strokeWidth: 10, size: 30, font: "cond", format: "H2O ℃", color: "#7794A3B8", highlightColor: "$secondary", warnThreshold: 105, warnDirection: "above", warnColor: "$warn" },
          ],
        },
        {
          id: "power_stack", type: "group", x: 1356, y: 120, w: 344, h: 204,
          background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 16,
          children: [
            { id: "pw_hdr", type: "text", bind: "POWERTRAIN · {{vehicle.driveModeLabel}}", x: 16, y: 10, w: 312, h: 22, size: 15, font: "cond", color: "$accent", align: "center" },
            { id: "g_rpm", type: "vehicle_gauge", x: 12, y: 36, w: 156, h: 156, valueBind: "vehicle.rpm", min: 0, max: 7000, strokeWidth: 13, size: 34, font: "cond", format: "RPM", color: "#7794A3B8", highlightColor: "$accent", warnThreshold: 5500, warnDirection: "above", warnColor: "$warn" },
            { id: "g_fuel", type: "vehicle_gauge", x: 176, y: 36, w: 156, h: 156, valueBind: "vehicle.fuelPct", min: 0, max: 100, strokeWidth: 13, size: 34, font: "cond", format: "FUEL %", color: "#7794A3B8", highlightColor: "#22C55E", warnThreshold: 15, warnDirection: "below", warnColor: "$warn" },
          ],
        },
        {
          id: "tpms_outer", type: "group", x: 1356, y: 340, w: 344, h: 164,
          background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 16,
          children: [
            { id: "tpms_hdr", type: "text", bind: "TPMS CHASSIS · {{vehicle.tireWarn}}", x: 14, y: 8, w: 316, h: 24, size: 16, font: "cond", color: "$accent", warnColor: "$warn", warnWhen: { tireAlert: true }, align: "center" },
            {
              id: "tpms_row_f", type: "group", x: 16, y: 40, w: 312, h: 52,
              children: [
                { id: "fl", type: "text", bind: "FL  {{vehicle.tireFL}} kPa", x: 0, y: 0, w: 148, h: 50, size: 19, font: "cond", color: "$text", background: "#661E293B", borderColor: "$pillBorder", borderWidth: 1, radius: 10, warnWhen: { tireAlert: true }, warnColor: "$warn", align: "center" },
                { id: "fr", type: "text", bind: "FR  {{vehicle.tireFR}} kPa", x: 164, y: 0, w: 148, h: 50, size: 19, font: "cond", color: "$text", background: "#661E293B", borderColor: "$pillBorder", borderWidth: 1, radius: 10, warnWhen: { tireAlert: true }, warnColor: "$warn", align: "center" },
              ],
            },
            {
              id: "tpms_row_r", type: "group", x: 16, y: 100, w: 312, h: 52,
              children: [
                { id: "rl", type: "text", bind: "RL  {{vehicle.tireRL}} kPa", x: 0, y: 0, w: 148, h: 50, size: 19, font: "cond", color: "$text", background: "#661E293B", borderColor: "$pillBorder", borderWidth: 1, radius: 10, warnWhen: { tireAlert: true }, warnColor: "$warn", align: "center" },
                { id: "rr", type: "text", bind: "RR  {{vehicle.tireRR}} kPa", x: 164, y: 0, w: 148, h: 50, size: 19, font: "cond", color: "$text", background: "#661E293B", borderColor: "$pillBorder", borderWidth: 1, radius: 10, warnWhen: { tireAlert: true }, warnColor: "$warn", align: "center" },
              ],
            },
          ],
        },
        {
          id: "gt_center", type: "group", x: 676, y: 296, w: 660, h: 208,
          background: "$pillBg", borderColor: "$pillBorder", borderWidth: 2, radius: 18,
          children: [
            { id: "clock", type: "clock", x: 24, y: 14, w: 280, h: 86, format: "HH:mm", size: 84, font: "cond", color: "$text", align: "left" },
            { id: "dm_chip", type: "text", bind: "{{vehicle.driveModeLabel}} // {{vehicle.gear}}", x: 310, y: 20, w: 224, h: 38, size: 22, font: "cond", color: "$accent", background: "#44000000", borderColor: "$accent", borderWidth: 1.5, radius: 10, align: "center" },
            { id: "esc_chip", type: "text", bind: "ESC {{vehicle.escMode}} · {{vehicle.tripDistKm}} km", x: 310, y: 66, w: 224, h: 28, size: 16, color: "$muted", align: "center" },
            { id: "tsr", type: "text", bind: "{{vehicle.speedLimit}}", valueBind: "vehicle.speedLimit", x: 552, y: 18, w: 86, h: 86, size: 36, font: "cond", color: "#0F172A", background: "#FFFFFF", borderColor: "#EF4444", borderWidth: 7, radius: 43, align: "center", warnWhen: { speeding: true }, warnColor: "#DC2626" },
            { id: "thr_lbl", type: "text", bind: "THR {{vehicle.acceleratorPct}}%", x: 24, y: 120, w: 120, h: 24, size: 16, font: "cond", color: "#A3E635", align: "left" },
            { id: "thr_bar", type: "progress", x: 148, y: 124, w: 490, h: 16, radius: 4, valueBind: "vehicle.acceleratorPct", min: 0, max: 100, color: "#28FFFFFF", highlightColor: "#A3E635", warnThreshold: 90, warnDirection: "above", warnColor: "$warn" },
            { id: "brk_lbl", type: "text", bind: "BRK {{vehicle.brakePct}}%", x: 24, y: 154, w: 120, h: 24, size: 16, font: "cond", color: "#F87171", align: "left" },
            { id: "brk_bar", type: "progress", x: 148, y: 158, w: 490, h: 16, radius: 4, valueBind: "vehicle.brakePct", min: 0, max: 100, color: "#28FFFFFF", highlightColor: "#EF4444" },
            { id: "trip_stat", type: "text", bind: "AVG {{vehicle.avgFuel}} L/100km · 续航 {{vehicle.rangeKm}} km · 车外 {{vehicle.tempAmbient}}℃", x: 24, y: 182, w: 614, h: 20, size: 15, color: "$muted", align: "center" },
          ],
        },
        {
          id: "gt_music", type: "group", x: 520, y: 522, w: 816, h: 78,
          background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 14,
          when: { musicActive: true },
          children: [
            { id: "cover", type: "cover_art", x: 12, y: 11, w: 56, h: 56, radius: 8, spinWhenPlaying: false },
            { id: "meta", type: "text", bind: "{{music.title}} — {{music.artist}}", x: 84, y: 10, w: 360, h: 22, size: 16, color: "$accent", align: "left" },
            { id: "lyric", type: "lyric", x: 84, y: 34, w: 540, h: 34, size: 21, lines: 1, showTitleWhenNoLyric: true, color: "$text", highlightColor: "$accent", align: "left" },
            { id: "eq", type: "spectrum", x: 642, y: 20, w: 154, h: 38, color: "#3394A3B8", highlightColor: "$accent" },
          ],
        },
        { id: "safe_spd", type: "text", bind: "LIMIT {{vehicle.speedLimit}} · OK", x: 1356, y: 522, w: 344, h: 78, size: 21, font: "cond", color: "$muted", background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 14, align: "center", when: { speeding: false } },
        { id: "warn_spd", type: "text", bind: "OVERSPEED LIMIT {{vehicle.speedLimit}}", x: 1356, y: 522, w: 344, h: 78, size: 22, font: "cond", color: "#FFFFFF", background: "#E6991B1B", borderColor: "$warn", borderWidth: 2, radius: 14, align: "center", when: { speeding: true } },
      ],
    },
    mapOverlayMode: {
      viewport: { x: 340, y: 108, w: 1240, h: 506, borderRadius: 20, dimScrim: 0.10 },
      layers: [
        { id: "ov_tsr", type: "text", bind: "{{vehicle.speedLimit}}", valueBind: "vehicle.speedLimit", x: 1476, y: 126, w: 84, h: 84, size: 34, font: "cond", color: "#0F172A", background: "#FFFFFF", borderColor: "#EF4444", borderWidth: 6, radius: 42, align: "center", when: { hasCamera: true }, warnWhen: { speeding: true }, warnColor: "#DC2626" },
        { id: "ov_lyric", type: "lyric", x: 520, y: 548, w: 720, h: 50, background: "$pillBg", borderColor: "$pillBorder", borderWidth: 2, radius: 12, size: 23, lines: 1, showTitleWhenNoLyric: true, color: "$text", highlightColor: "$accent", align: "center", when: { musicActive: true }, adjustWhen: { crossView: { x: 380, w: 660, y: 548 } } },
      ],
    },
  },

  aero_hud: {
    schema: "dim-theme/v1",
    id: "aero_hud",
    name: "战斗机航电 HUD",
    author: "Jimu Studio",
    version: "1.0.0",
    canvas: { width: CANVAS_W, height: CANVAS_H },
    capabilities: { supportsTheme: true, supportsMapOverlay: true },
    fonts: { mono: "assets/font_mono.ttf" },
    tokens: {
      day: {
        bgTop: "#061510", bgBottom: "#020907", accent: "#10B981", secondary: "#34D399",
        warn: "#F59E0B", text: "#D1FAE5", muted: "#6EE7B7", pillBg: "#CC04140F", pillBorder: "#AA10B981",
      },
      night: {
        bgTop: "#070B04", bgBottom: "#030401", accent: "#A3E635", secondary: "#84CC16",
        warn: "#F97316", text: "#ECFCCB", muted: "#84CC16", pillBg: "#DD060A03", pillBorder: "#8884CC16",
      },
    },
    driveModeTokens: {
      SPORT: { accent: "#F59E0B", pillBorder: "#AAF59E0B" },
      "SPORT+": { accent: "#EF4444", pillBorder: "#AAEF4444" },
      ECO: { accent: "#10B981", pillBorder: "#AA10B981" },
      SNOW: { accent: "#22D3EE", pillBorder: "#AA22D3EE" },
    },
    themeMode: {
      background: { type: "image", daySrc: "assets/bg_aero_hud.jpg", nightSrc: "assets/bg_aero_hud_night.jpg", scrimColor: "#14000000" },
      layers: [
        { id: "ret_tl", type: "svg_path", pathData: "M 516 286 L 516 266 L 542 266", strokeColor: "$accent", strokeWidth: 3 },
        { id: "ret_tr", type: "svg_path", pathData: "M 1378 266 L 1404 266 L 1404 286", strokeColor: "$accent", strokeWidth: 3 },
        { id: "ret_bl", type: "svg_path", pathData: "M 516 572 L 516 592 L 542 592", strokeColor: "$accent", strokeWidth: 3 },
        { id: "ret_br", type: "svg_path", pathData: "M 1378 592 L 1404 592 L 1404 572", strokeColor: "$accent", strokeWidth: 3 },
        { id: "ladder_l", type: "svg_path", pathData: "M 454 200 L 486 200 M 462 240 L 486 240 M 446 280 L 486 280 M 462 320 L 486 320 M 454 360 L 486 360 M 462 400 L 486 400", strokeColor: "$accent", strokeWidth: 2, alpha: 0.72 },
        { id: "ladder_r", type: "svg_path", pathData: "M 1434 200 L 1466 200 M 1434 240 L 1458 240 M 1434 280 L 1474 280 M 1434 320 L 1458 320 M 1434 360 L 1466 360 M 1434 400 L 1458 400", strokeColor: "$accent", strokeWidth: 2, alpha: 0.72 },
        { id: "wing_l", type: "svg_path", pathData: "M 120 350 L 200 350 L 220 370 M 120 400 L 160 400", strokeColor: "$accent", strokeWidth: 2, alpha: 0.45 },
        { id: "wing_r", type: "svg_path", pathData: "M 1712 180 L 1820 180 M 1700 212 L 1700 570", strokeColor: "$accent", strokeWidth: 2, alpha: 0.45 },
        { id: "horizon_bar", type: "svg_path", pathData: "M 516 254 L 660 254 M 1260 254 L 1404 254", strokeColor: "$accent", strokeWidth: 1.5, alpha: 0.55 },
        { id: "map_radar", type: "map", x: 540, y: 288, w: 620, h: 286, radius: 14, borderColor: "$accent", borderWidth: 2 },
        {
          id: "tbt_panel", type: "group", x: 1178, y: 288, w: 210, h: 204,
          background: "$pillBg", borderColor: "$accent", borderWidth: 2, radius: 12,
          when: { navigating: true },
          children: [
            { id: "tbt_tag", type: "text", bind: "NAV // LOCK", x: 12, y: 8, w: 186, h: 20, size: 12, font: "mono", color: "$accent", align: "left" },
            { id: "arrow", type: "navi_arrow", x: 69, y: 30, w: 72, h: 72, highlightColor: "$accent" },
            { id: "dist", type: "text", bind: "{{navi.nextTurnDistLabel}}", x: 12, y: 106, w: 186, h: 34, size: 25, font: "mono", color: "$text", align: "center" },
            { id: "road", type: "text", bind: "{{navi.roadName}}", x: 12, y: 142, w: 186, h: 26, size: 17, color: "$muted", align: "center" },
            { id: "eta", type: "text", bind: "{{navi.remainDistLabel}} · {{navi.etaLabel}}", x: 12, y: 170, w: 186, h: 24, size: 14, color: "$muted", align: "center" },
          ],
        },
        {
          id: "nav_idle_box", type: "group", x: 1178, y: 288, w: 210, h: 204,
          background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 12,
          when: { navigating: false },
          children: [
            { id: "id_tag", type: "text", bind: "STANDBY", x: 12, y: 14, w: 186, h: 22, size: 13, font: "mono", color: "$accent", align: "center" },
            { id: "id_clk", type: "clock", x: 12, y: 52, w: 186, h: 64, format: "HH:mm", size: 46, font: "mono", color: "$text", align: "center" },
            { id: "id_rng", type: "text", bind: "RNG {{vehicle.rangeKm}} KM", x: 12, y: 132, w: 186, h: 28, size: 16, font: "mono", color: "$muted", align: "center" },
            { id: "id_tmp", type: "text", bind: "OAT {{vehicle.tempAmbient}}℃", x: 12, y: 164, w: 186, h: 24, size: 15, font: "mono", color: "$muted", align: "center" },
          ],
        },
        { id: "cam_lock", type: "text", bind: "CAM {{navi.cameraDistM}}m · LIM {{navi.cameraSpeed}}", x: 1178, y: 504, w: 210, h: 70, size: 14, font: "mono", color: "#FFFFFF", background: "#DD78350F", borderColor: "$warn", borderWidth: 2, radius: 10, align: "center", when: { hasCamera: true } },
        {
          id: "wing_tlm", type: "group", x: 1480, y: 120, w: 220, h: 460,
          background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 12,
          children: [
            { id: "wt_clk", type: "clock", x: 12, y: 14, w: 196, h: 48, format: "HH:mm:ss", size: 30, font: "mono", color: "$text", align: "center" },
            { id: "wt_g1", type: "vehicle_gauge", x: 36, y: 74, w: 148, h: 148, valueBind: "vehicle.rpm", min: 0, max: 7000, strokeWidth: 9, size: 26, font: "mono", format: "RPM", color: "#776EE7B7", highlightColor: "$accent", warnThreshold: 5500, warnDirection: "above", warnColor: "$warn" },
            { id: "wt_g2", type: "vehicle_gauge", x: 36, y: 232, w: 148, h: 148, valueBind: "vehicle.rangeKm", min: 0, max: 800, strokeWidth: 9, size: 26, font: "mono", format: "RANGE KM", color: "#776EE7B7", highlightColor: "$secondary", warnThreshold: 80, warnDirection: "below", warnColor: "$warn" },
            { id: "wt_ch", type: "text", bind: "HOLD:{{vehicle.autoHold}} · {{vehicle.escMode}}", x: 10, y: 392, w: 200, h: 26, size: 15, color: "$muted", align: "center" },
            { id: "wt_tp", type: "text", bind: "HB:{{vehicle.handbrake}} · {{vehicle.driveModeLabel}}", x: 10, y: 422, w: 200, h: 26, size: 14, color: "$accent", align: "center" },
          ],
        },
        {
          id: "lights_col", type: "group", x: 492, y: 118, w: 168, h: 132,
          background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 10,
          children: [
            { id: "lc_t", type: "text", bind: "SYS // LAMPS", x: 8, y: 6, w: 152, h: 20, size: 12, font: "mono", color: "$accent", align: "center" },
            { id: "lb", type: "text", bind: "LO-BEAM ON", x: 10, y: 30, w: 148, h: 22, size: 13, font: "mono", color: "$secondary", align: "center", when: { lightLowBeam: true } },
            { id: "hb", type: "text", bind: "HI-BEAM ON", x: 10, y: 54, w: 148, h: 22, size: 13, font: "mono", color: "#60A5FA", align: "center", when: { lightHighBeam: true } },
            { id: "ff", type: "text", bind: "FOG-F / R", x: 10, y: 78, w: 148, h: 22, size: 13, font: "mono", color: "$warn", align: "center", when: { lightFogFront: true } },
            { id: "blt", type: "text", bind: "BELT WARN", x: 10, y: 102, w: 148, h: 22, size: 13, font: "mono", color: "#EF4444", align: "center", when: { beltUnbuckled: true } },
          ],
        },
        { id: "comms_lyric", type: "lyric", x: 540, y: 584, w: 620, h: 28, size: 18, lines: 1, showTitleWhenNoLyric: true, color: "$text", highlightColor: "$accent", align: "center", when: { musicActive: true } },
      ],
    },
    mapOverlayMode: {
      viewport: { x: 260, y: 108, w: 1400, h: 506, borderRadius: 0, dimScrim: 0.22 },
      layers: [
        { id: "ov_ret_l", type: "svg_path", pathData: "M 276 140 L 276 120 L 320 120 M 276 580 L 276 600 L 320 600", strokeColor: "$accent", strokeWidth: 3 },
        { id: "ov_ret_r", type: "svg_path", pathData: "M 1644 140 L 1644 120 L 1600 120 M 1644 580 L 1644 600 L 1600 600", strokeColor: "$accent", strokeWidth: 3 },
        // Shifted right to x=1352 so it completely clears zone B (675..1340)
        { id: "ov_cam", type: "text", bind: "RADAR {{navi.cameraDistM}}m // {{navi.cameraSpeed}}", x: 1352, y: 126, w: 280, h: 38, size: 14, font: "mono", color: "$warn", background: "$pillBg", borderColor: "$warn", borderWidth: 1.5, radius: 4, align: "center", when: { hasCamera: true } },
        { id: "ov_lyric", type: "lyric", x: 520, y: 554, w: 720, h: 46, background: "$pillBg", borderColor: "$accent", borderWidth: 1.5, radius: 4, size: 22, lines: 1, showTitleWhenNoLyric: true, color: "$text", highlightColor: "$accent", align: "center", when: { musicActive: true }, adjustWhen: { crossView: { x: 320, w: 680 } } },
      ],
    },
  },

  vapor_synth: {
    schema: "dim-theme/v1",
    id: "vapor_synth",
    name: "蒸汽波磁带",
    author: "Jimu Studio",
    version: "1.0.0",
    canvas: { width: CANVAS_W, height: CANVAS_H },
    capabilities: { supportsTheme: true, supportsMapOverlay: true },
    fonts: { display: "assets/font_black_italic.ttf" },
    tokens: {
      day: {
        bgTop: "#14062E", bgBottom: "#090315", accent: "#00F0FF", secondary: "#FF2E97",
        warn: "#FFE066", text: "#FFF1F8", muted: "#E8A4CE", pillBg: "#C814062A", pillBorder: "#AAFF2E97",
      },
      night: {
        bgTop: "#090316", bgBottom: "#04010A", accent: "#22D3EE", secondary: "#DB2777",
        warn: "#F59E0B", text: "#E2E8F0", muted: "#9D7AA0", pillBg: "#DC090316", pillBorder: "#77DB2777",
      },
    },
    driveModeTokens: {
      ECO: { accent: "#2EF2B8", pillBorder: "#882EF2B8" },
      COMFORT: { accent: "#00F0FF", pillBorder: "#8800F0FF" },
      SPORT: { accent: "#FF2E97", pillBorder: "#BBFF2E97" },
      SNOW: { accent: "#A78BFA", pillBorder: "#88A78BFA" },
    },
    themeMode: {
      background: {
        type: "image",
        daySrc: "assets/bg_vapor_synth.jpg",
        nightSrc: "assets/bg_vapor_synth_night.jpg",
        parkVideoSrc: "assets/park_loop.mp4",
        scrimColor: "#24090218",
        blurAlbumArtFallback: false,
      },
      layers: [
        { id: "vhs_frame", type: "svg_path", pathData: "M 510 290 L 538 274 L 1382 274 L 1410 290", strokeColor: "$accent", strokeWidth: 3, alpha: 0.9 },
        { id: "vhs_bot", type: "svg_path", pathData: "M 510 592 L 538 604 L 1382 604 L 1410 592", strokeColor: "$secondary", strokeWidth: 2.5, alpha: 0.85 },
        { id: "clock", type: "clock", x: 1090, y: 288, w: 300, h: 74, format: "HH:mm", size: 70, font: "display", color: "$accent", align: "right" },
        { id: "tape_tag", type: "text", bind: "SIDE A · STEREO · {{vehicle.driveModeLabel}}", x: 528, y: 296, w: 520, h: 28, size: 19, font: "display", color: "$secondary", align: "left" },
        { id: "env_sub", type: "text", bind: "RANGE {{vehicle.rangeKm}} KM · {{vehicle.tempAmbient}}℃ · {{vehicle.gear}} GEAR", x: 528, y: 326, w: 520, h: 26, size: 17, color: "$muted", align: "left" },
        {
          id: "deck_card", type: "group", x: 516, y: 368, w: 888, h: 170,
          background: "$pillBg", borderColor: "$pillBorder", borderWidth: 2.5, radius: 22,
          when: { musicActive: true },
          children: [
            { id: "cover", type: "cover_art", x: 20, y: 18, w: 134, h: 134, radius: 67, spinWhenPlaying: true },
            { id: "trk", type: "text", bind: "♫ {{music.title}} — {{music.artist}}", x: 176, y: 16, w: 690, h: 26, size: 20, color: "$accent", align: "left" },
            { id: "lyric", type: "lyric", x: 176, y: 44, w: 690, h: 90, size: 27, lines: 3, showTranslation: true, showTitleWhenNoLyric: true, color: "$text", highlightColor: "$secondary", dimColor: "$muted", align: "left" },
            { id: "prog", type: "progress", x: 176, y: 142, w: 690, h: 10, radius: 5, valueBind: "music.progressPct", min: 0, max: 100, color: "#33FFFFFF", highlightColor: "$accent" },
          ],
        },
        { id: "eq_wide", type: "spectrum", x: 580, y: 548, w: 760, h: 46, color: "#33FF2E97", highlightColor: "$accent", when: { musicActive: true } },
        { id: "idle_deck", type: "text", bind: "INSERT TAPE · NO SIGNAL · 续航 {{vehicle.rangeKm}} KM", x: 560, y: 424, w: 800, h: 52, size: 24, color: "$accent", background: "$pillBg", borderColor: "$pillBorder", borderWidth: 2, radius: 14, align: "center", when: { musicActive: false } },
        { id: "park_chip", type: "text", bind: "PARK LOOP READY", x: 1430, y: 180, w: 240, h: 36, size: 15, font: "display", color: "$accent", background: "$pillBg", borderColor: "$accent", borderWidth: 1.5, radius: 18, align: "center", when: { gear: "P" } },
      ],
    },
    mapOverlayMode: {
      layers: [
        { id: "ov_lyric", type: "lyric", x: 520, y: 550, w: 760, h: 50, background: "$pillBg", borderColor: "$pillBorder", borderWidth: 2, radius: 25, size: 24, lines: 1, showTitleWhenNoLyric: true, color: "$text", highlightColor: "$accent", align: "center", when: { musicActive: true }, adjustWhen: { crossView: { x: 480, w: 700 } } },
      ],
    },
  },

  washi_zen: {
    schema: "dim-theme/v1",
    id: "washi_zen",
    name: "枯山水诗笺",
    author: "Jimu Studio",
    version: "1.0.0",
    canvas: { width: CANVAS_W, height: CANVAS_H },
    capabilities: { supportsTheme: true, supportsMapOverlay: true },
    tokens: {
      day: {
        bgTop: "#F6F0E6", bgBottom: "#E9DFCF", accent: "#C84B31", secondary: "#4E6E5D",
        warn: "#B91C1C", text: "#232924", muted: "#6D6A60", pillBg: "#DDFBF7F0", pillBorder: "#44C84B31",
      },
      night: {
        bgTop: "#111722", bgBottom: "#0A0F17", accent: "#E5B872", secondary: "#8B9E8A",
        warn: "#F87171", text: "#EFE8D8", muted: "#948F84", pillBg: "#D9101622", pillBorder: "#55E5B872",
      },
    },
    driveModeTokens: {
      ECO: { accent: "#4E6E5D", pillBorder: "#554E6E5D" },
      COMFORT: { accent: "#C84B31", pillBorder: "#44C84B31" },
      SPORT: { accent: "#A32A29", pillBorder: "#77A32A29" },
      SNOW: { accent: "#5C7E91", pillBorder: "#555C7E91" },
    },
    themeMode: {
      background: { type: "image", daySrc: "assets/bg_washi_day.jpg", nightSrc: "assets/bg_washi_night.jpg", scrimColor: "#00000000" },
      layers: [
        { id: "hanko_box", type: "shape", x: 1124, y: 314, w: 38, h: 38, radius: 6, background: "$accent" },
        { id: "hanko_ch", type: "text", bind: "行", x: 1124, y: 314, w: 38, h: 38, size: 22, color: "#FAF5EC", align: "center" },
        { id: "clock", type: "clock", x: 660, y: 292, w: 600, h: 108, format: "HH:mm", size: 96, color: "$text", align: "center" },
        { id: "date_wx", type: "text", bind: "{{time.date}} · {{weather.city}} {{weather.phenomena}} {{vehicle.tempAmbient}}℃ · 湿度 {{weather.humidity}}%", x: 560, y: 400, w: 800, h: 32, size: 20, color: "$muted", align: "center" },
        { id: "zen_rule", type: "svg_path", pathData: "M 740 442 L 1180 442", strokeColor: "$accent", strokeWidth: 1.5, alpha: 0.55 },
        { id: "lyric", type: "lyric", x: 520, y: 454, w: 880, h: 104, size: 28, lines: 3, showTranslation: true, showTitleWhenNoLyric: true, color: "$text", highlightColor: "$accent", dimColor: "$muted", align: "center", when: { musicActive: true } },
        { id: "song_prog", type: "progress", x: 700, y: 568, w: 520, h: 4, radius: 2, valueBind: "music.progressPct", min: 0, max: 100, color: "#33807A6E", highlightColor: "$accent", when: { musicActive: true } },
        { id: "zen_foot", type: "text", bind: "续航 {{vehicle.rangeKm}} km · 车内空气 {{vehicle.aqiIndoorLevel}} ({{vehicle.aqiIndoor}}) · {{vehicle.driveModeLabel}}", x: 620, y: 580, w: 680, h: 24, size: 15, color: "$muted", align: "center" },
      ],
    },
    mapOverlayMode: {
      viewport: { x: 360, y: 112, w: 1200, h: 496, borderRadius: 28, dimScrim: 0.04 },
      layers: [
        { id: "ov_lyric", type: "lyric", x: 580, y: 548, w: 720, h: 48, background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 24, size: 22, lines: 1, showTitleWhenNoLyric: true, color: "$text", highlightColor: "$accent", align: "center", when: { musicActive: true }, adjustWhen: { crossView: { x: 420, w: 680 } } },
      ],
    },
  },

  vinyl_lounge: {
    schema: "dim-theme/v1",
    id: "vinyl_lounge",
    name: "爵士黑胶唱片馆",
    author: "Jimu Studio",
    version: "1.0.0",
    canvas: { width: CANVAS_W, height: CANVAS_H },
    capabilities: { supportsTheme: true, supportsMapOverlay: true },
    tokens: {
      day: {
        bgTop: "#1F141A", bgBottom: "#0C090E", accent: "#E0B462", secondary: "#C27D48",
        warn: "#EF4444", text: "#FFF8EC", muted: "#C4B49C", pillBg: "#C4120D11", pillBorder: "#55E0B462",
      },
      night: {
        bgTop: "#110B0E", bgBottom: "#070508", accent: "#C99E4E", secondary: "#9E6236",
        warn: "#F87171", text: "#EAE0CF", muted: "#938673", pillBg: "#D80A0709", pillBorder: "#44C99E4E",
      },
    },
    driveModeTokens: {
      ECO: { accent: "#6EE7B7", pillBorder: "#556EE7B7" },
      COMFORT: { accent: "#E0B462", pillBorder: "#55E0B462" },
      SPORT: { accent: "#FB7185", pillBorder: "#77FB7185" },
    },
    themeMode: {
      background: { type: "gradient", topColor: "$bgTop", bottomColor: "$bgBottom", accentGlow: "$accent", scrimColor: "#880A0709", blurAlbumArtFallback: true },
      layers: [
        // Shifted right to x=506, w=946 so it completely clears F (right edge 494) -> zero B–G hits!
        {
          id: "vinyl_stage", type: "group", x: 506, y: 288, w: 946, h: 312,
          background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 28,
          when: { musicActive: true },
          children: [
            { id: "cover", type: "cover_art", x: 70, y: 92, w: 124, h: 124, radius: 62, spinWhenPlaying: true },
            { id: "platter_png", type: "image", x: 2, y: 14, w: 280, h: 280, src: "assets/overlay_vinyl_platter.png", alpha: 0.96 },
            { id: "hi_fi_tag", type: "text", bind: "HI-FI LOUNGE · 33⅓ RPM · {{music.album}}", x: 294, y: 28, w: 470, h: 24, size: 15, color: "$accent", align: "left" },
            { id: "clk_small", type: "clock", x: 774, y: 20, w: 148, h: 36, format: "HH:mm", size: 30, color: "$muted", align: "right" },
            { id: "song_title", type: "text", bind: "{{music.title}}", x: 294, y: 58, w: 626, h: 42, size: 34, color: "$text", align: "left" },
            { id: "song_artist", type: "text", bind: "{{music.artist}}", x: 294, y: 100, w: 626, h: 28, size: 20, color: "$muted", align: "left" },
            { id: "lyric", type: "lyric", x: 294, y: 136, w: 626, h: 98, size: 25, lines: 3, showTranslation: true, showTitleWhenNoLyric: true, color: "$text", highlightColor: "$accent", dimColor: "$muted", align: "left" },
            { id: "prog", type: "progress", x: 294, y: 248, w: 438, h: 6, radius: 3, valueBind: "music.progressPct", min: 0, max: 100, color: "#33FFFFFF", highlightColor: "$accent" },
            { id: "vu_eq", type: "spectrum", x: 754, y: 234, w: 164, h: 34, color: "#33E0B462", highlightColor: "$accent" },
            { id: "foot_car", type: "text", bind: "续航 {{vehicle.rangeKm}} km · 车外 {{vehicle.tempAmbient}}℃ · {{vehicle.driveModeLabel}}", x: 294, y: 268, w: 626, h: 24, size: 15, color: "$muted", align: "left" },
          ],
        },
        {
          id: "silent_lounge", type: "group", x: 640, y: 318, w: 640, h: 240,
          background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 28,
          when: { musicActive: false },
          children: [
            { id: "sl_clk", type: "clock", x: 40, y: 38, w: 560, h: 106, format: "HH:mm", size: 96, color: "$text", align: "center" },
            { id: "sl_dt", type: "clock", x: 40, y: 146, w: 560, h: 34, format: "M月d日 EEEE", size: 22, color: "$accent", align: "center" },
            { id: "sl_tip", type: "text", bind: "PLAY VINYL TO ILLUMINATE · 续航 {{vehicle.rangeKm}} km", x: 40, y: 188, w: 560, h: 28, size: 17, color: "$muted", align: "center" },
          ],
        },
      ],
    },
    mapOverlayMode: {
      layers: [
        {
          id: "ov_mini_player", type: "group", x: 520, y: 526, w: 780, h: 74,
          background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 37,
          when: { musicActive: true },
          adjustWhen: { crossView: { x: 420, w: 740 } },
          children: [
            { id: "ov_cov", type: "cover_art", x: 11, y: 11, w: 52, h: 52, radius: 26, spinWhenPlaying: true },
            { id: "ov_lyr", type: "lyric", x: 76, y: 10, w: 560, h: 38, size: 21, lines: 1, showTitleWhenNoLyric: true, color: "$text", highlightColor: "$accent", align: "left" },
            { id: "ov_prg", type: "progress", x: 76, y: 52, w: 560, h: 5, radius: 3, valueBind: "music.progressPct", min: 0, max: 100, color: "#33FFFFFF", highlightColor: "$accent" },
            { id: "ov_eq", type: "spectrum", x: 656, y: 20, w: 96, h: 34, color: "#33E0B462", highlightColor: "$accent" },
          ],
        },
      ],
    },
  },

  ev_eco_crystal: {
    schema: "dim-theme/v1",
    id: "ev_eco_crystal",
    name: "翡翠生态混动",
    author: "Jimu Studio",
    version: "1.0.0",
    canvas: { width: CANVAS_W, height: CANVAS_H },
    capabilities: { supportsTheme: true, supportsMapOverlay: true },
    tokens: {
      day: {
        bgTop: "#08262B", bgBottom: "#0E3F3E", accent: "#34D399", secondary: "#38BDF8",
        warn: "#F59E0B", text: "#ECFDF5", muted: "#99F6E4", pillBg: "#990A2E33", pillBorder: "#6634D399",
      },
      night: {
        bgTop: "#041114", bgBottom: "#061E20", accent: "#10B981", secondary: "#0EA5E9",
        warn: "#D97706", text: "#D1FAE5", muted: "#5EEAD4", pillBg: "#BF05161A", pillBorder: "#4410B981",
      },
    },
    driveModeTokens: {
      PURE: { accent: "#38BDF8", pillBorder: "#7738BDF8" },
      ECO: { accent: "#34D399", pillBorder: "#7734D399" },
      HYBRID: { accent: "#2DD4BF", pillBorder: "#772DD4BF" },
      SAVE: { accent: "#F59E0B", pillBorder: "#77F59E0B" },
      POWER: { accent: "#FB7185", pillBorder: "#88FB7185" },
    },
    themeMode: {
      background: { type: "image", daySrc: "assets/bg_ev_crystal.jpg", nightSrc: "assets/bg_ev_crystal_night.jpg", scrimColor: "#14041A1E" },
      layers: [
        { id: "cry_rule", type: "svg_path", pathData: "M 516 286 Q 960 264 1404 286", strokeColor: "$accent", strokeWidth: 2, alpha: 0.72 },
        {
          id: "ev_card", type: "group", x: 516, y: 300, w: 400, h: 194,
          background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 24,
          children: [
            { id: "ec_lbl", type: "text", bind: "ENERGY SPLIT · {{vehicle.driveModeLabel}}", x: 18, y: 12, w: 364, h: 22, size: 14, color: "$accent", align: "left" },
            { id: "g_ev", type: "vehicle_gauge", x: 18, y: 36, w: 144, h: 144, valueBind: "vehicle.evPct", min: 0, max: 100, strokeWidth: 11, size: 30, format: "EV %", color: "#7799F6E4", highlightColor: "$secondary", warnThreshold: 15, warnDirection: "below", warnColor: "$warn" },
            { id: "g_fu", type: "vehicle_gauge", x: 176, y: 36, w: 144, h: 144, valueBind: "vehicle.fuelPct", min: 0, max: 100, strokeWidth: 11, size: 30, format: "FUEL %", color: "#7799F6E4", highlightColor: "$accent", warnThreshold: 15, warnDirection: "below", warnColor: "$warn" },
            { id: "e_side", type: "text", bind: "EV", x: 320, y: 46, w: 72, h: 20, size: 13, color: "$secondary", align: "center" },
            { id: "e_km", type: "text", bind: "{{vehicle.rangeEvKm}}k", x: 320, y: 66, w: 72, h: 26, size: 18, color: "$text", align: "center" },
            { id: "f_side", type: "text", bind: "FUEL", x: 320, y: 98, w: 72, h: 20, size: 13, color: "$accent", align: "center" },
            { id: "f_km", type: "text", bind: "{{vehicle.rangeFuelKm}}k", x: 320, y: 118, w: 72, h: 26, size: 18, color: "$text", align: "center" },
            { id: "ev_pct_b", type: "progress", x: 326, y: 152, w: 58, h: 8, radius: 4, valueBind: "vehicle.tripElePct", min: 0, max: 100, color: "#33FFFFFF", highlightColor: "$secondary" },
          ],
        },
        { id: "clock", type: "clock", x: 932, y: 298, w: 300, h: 90, format: "HH:mm", size: 80, color: "$text", align: "center" },
        { id: "rng_total", type: "text", bind: "综合续航 {{vehicle.rangeKm}} km · 纯电占比 {{vehicle.tripElePct}}%", x: 924, y: 388, w: 316, h: 26, size: 16, color: "$muted", align: "center" },
        { id: "chg_idle", type: "text", bind: "⚡ 待机 / 能量回收就绪", x: 930, y: 422, w: 304, h: 72, size: 17, color: "$muted", background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 18, align: "center", when: { charging: false } },
        {
          id: "charging_card", type: "group", x: 930, y: 422, w: 304, h: 72,
          background: "#DD064E3B", borderColor: "#FF34D399", borderWidth: 2, radius: 18,
          when: { charging: true },
          children: [
            { id: "chg_txt", type: "text", bind: "⚡ CHARGING · {{vehicle.chargeRate}} kW", x: 14, y: 8, w: 276, h: 28, size: 19, color: "#ECFDF5", align: "center" },
            { id: "chg_bar", type: "progress", x: 20, y: 44, w: 264, h: 12, radius: 6, valueBind: "vehicle.evPct", min: 0, max: 100, color: "#44FFFFFF", highlightColor: "#34D399" },
          ],
        },
        {
          id: "air_card", type: "group", x: 1252, y: 300, w: 452, h: 194,
          background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 24,
          children: [
            { id: "air_hdr", type: "text", bind: "CABIN AIR PURITY · {{vehicle.aqiIndoorLevel}}", x: 20, y: 14, w: 412, h: 24, size: 15, color: "$accent", align: "left" },
            { id: "aqi_big", type: "text", bind: "AQI {{vehicle.aqiIndoor}}", x: 20, y: 44, w: 190, h: 46, size: 36, color: "$text", align: "left" },
            { id: "pm_co2", type: "text", bind: "PM2.5 {{vehicle.pm25Indoor}} μg · CO₂ {{vehicle.co2Indoor}} ppm", x: 20, y: 94, w: 412, h: 26, size: 17, color: "$muted", align: "left" },
            { id: "hvac_ln", type: "text", bind: "空调 {{vehicle.hvacTempDriver}}°/{{vehicle.hvacTempPass}}° · {{vehicle.hvacFan}}档 · {{vehicle.hvacCirc}}", x: 20, y: 124, w: 412, h: 26, size: 17, color: "$text", align: "left" },
            { id: "cmf_sv", type: "text", bind: "通风·{{vehicle.seatVentDriver}}档", x: 20, y: 156, w: 118, h: 26, size: 14, color: "$secondary", background: "#550B3B46", borderColor: "$secondary", borderWidth: 1, radius: 13, align: "center", when: { seatVentActive: true } },
            { id: "cmf_sh", type: "text", bind: "加热·{{vehicle.seatHeatDriver}}档", x: 20, y: 156, w: 118, h: 26, size: 14, color: "#FDBA74", background: "#557C2D12", borderColor: "#F97316", borderWidth: 1, radius: 13, align: "center", when: { seatHeatActive: true } },
            { id: "cmf_sr", type: "text", bind: "天窗已开", x: 148, y: 156, w: 108, h: 26, size: 14, color: "$accent", background: "#55064E3B", borderColor: "$accent", borderWidth: 1, radius: 13, align: "center", when: { sunroofOpen: true } },
            { id: "cmf_wp", type: "text", bind: "无线快充中", x: 266, y: 156, w: 124, h: 26, size: 14, color: "#A7F3D0", background: "#55065F46", borderColor: "#34D399", borderWidth: 1, radius: 13, align: "center", when: { wpcCharging: true } },
          ],
        },
        {
          id: "cry_music", type: "group", x: 516, y: 512, w: 1188, h: 86,
          background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 24,
          when: { musicActive: true },
          children: [
            { id: "cov", type: "cover_art", x: 14, y: 13, w: 60, h: 60, radius: 30, spinWhenPlaying: true },
            { id: "trk", type: "text", bind: "{{music.title}} · {{music.artist}}", x: 92, y: 12, w: 360, h: 22, size: 16, color: "$accent", align: "left" },
            { id: "lyr", type: "lyric", x: 92, y: 36, w: 860, h: 36, size: 23, lines: 1, showTitleWhenNoLyric: true, color: "$text", highlightColor: "$accent", align: "left" },
            { id: "eq", type: "spectrum", x: 984, y: 24, w: 180, h: 38, color: "#33FFFFFF", highlightColor: "$accent" },
          ],
        },
      ],
    },
    mapOverlayMode: {
      layers: [
        { id: "ov_lyric", type: "lyric", x: 540, y: 550, w: 740, h: 48, background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 24, size: 22, lines: 1, showTitleWhenNoLyric: true, color: "$text", highlightColor: "$accent", align: "center", when: { musicActive: true }, adjustWhen: { crossView: { x: 460, w: 700 } } },
      ],
    },
  },

  pixel_arcade: {
    schema: "dim-theme/v1",
    id: "pixel_arcade",
    name: "像素掌机街机",
    author: "Jimu Studio",
    version: "1.0.0",
    canvas: { width: CANVAS_W, height: CANVAS_H },
    capabilities: { supportsTheme: true, supportsMapOverlay: true },
    fonts: { retro: "assets/font_retro.ttf" },
    tokens: {
      day: {
        bgTop: "#D2DEC2", bgBottom: "#98AA88", accent: "#284B32", secondary: "#4D7C0F",
        warn: "#B91C1C", text: "#1B2E1E", muted: "#445E40", pillBg: "#E6DDE7CE", pillBorder: "#FF284B32",
      },
      night: {
        bgTop: "#0C0D1E", bgBottom: "#141028", accent: "#34D399", secondary: "#FBBF24",
        warn: "#FF4757", text: "#FEF3C7", muted: "#93C5FD", pillBg: "#E612142B", pillBorder: "#FF34D399",
      },
    },
    driveModeTokens: {
      ECO: { accent: "#34D399", pillBorder: "#FF34D399" },
      COMFORT: { accent: "#38BDF8", pillBorder: "#FF38BDF8" },
      SPORT: { accent: "#FF4757", pillBorder: "#FFFF4757" },
      SNOW: { accent: "#C084FC", pillBorder: "#FFC084FC" },
    },
    themeMode: {
      background: { type: "image", daySrc: "assets/bg_pixel_arcade_day.jpg", nightSrc: "assets/bg_pixel_arcade.jpg", scrimColor: "#00000000" },
      layers: [
        { id: "px_tl", type: "svg_path", pathData: "M 512 316 L 512 288 L 540 288", strokeColor: "$accent", strokeWidth: 6 },
        { id: "px_tr", type: "svg_path", pathData: "M 1380 288 L 1408 288 L 1408 316", strokeColor: "$accent", strokeWidth: 6 },
        { id: "px_bl", type: "svg_path", pathData: "M 512 568 L 512 596 L 540 596", strokeColor: "$accent", strokeWidth: 6 },
        { id: "px_br", type: "svg_path", pathData: "M 1380 596 L 1408 596 L 1408 568", strokeColor: "$accent", strokeWidth: 6 },
        {
          id: "arcade_box", type: "group", x: 528, y: 300, w: 864, h: 204,
          background: "$pillBg", borderColor: "$pillBorder", borderWidth: 4, radius: 6,
          children: [
            { id: "p1_tag", type: "text", bind: "1P // {{vehicle.driveModeLabel}} · GEAR {{vehicle.gear}}", x: 24, y: 14, w: 460, h: 26, size: 17, font: "retro", color: "$accent", align: "left" },
            { id: "lnk_ok", type: "text", bind: "LINK OK · BT {{vehicle.phoneBatteryPct}}%", x: 550, y: 14, w: 290, h: 26, size: 15, font: "retro", color: "$secondary", align: "right", when: { phoneConnected: true } },
            { id: "clock", type: "clock", x: 24, y: 48, w: 300, h: 84, format: "HH:mm", size: 78, font: "retro", color: "$text", align: "left" },
            { id: "score_km", type: "text", bind: "RNG {{vehicle.rangeKm}}KM", x: 24, y: 136, w: 300, h: 30, size: 22, font: "retro", color: "$secondary", align: "left" },
            { id: "hp_lbl", type: "text", bind: "HP FUEL {{vehicle.fuelPct}}%", x: 356, y: 54, w: 184, h: 24, size: 15, font: "retro", color: "$text", align: "left" },
            { id: "hp_bar", type: "progress", x: 544, y: 56, w: 292, h: 20, radius: 2, valueBind: "vehicle.fuelPct", min: 0, max: 100, color: "#44000000", highlightColor: "#22C55E", warnThreshold: 20, warnDirection: "below", warnColor: "$warn" },
            { id: "mp_lbl", type: "text", bind: "MP BATT {{vehicle.evPct}}%", x: 356, y: 92, w: 184, h: 24, size: 15, font: "retro", color: "$text", align: "left" },
            { id: "mp_bar", type: "progress", x: 544, y: 94, w: 292, h: 20, radius: 2, valueBind: "vehicle.evPct", min: 0, max: 100, color: "#44000000", highlightColor: "#38BDF8", warnThreshold: 20, warnDirection: "below", warnColor: "$warn" },
            { id: "xp_lbl", type: "text", bind: "EXP TRK {{music.progressPct}}%", x: 356, y: 130, w: 184, h: 24, size: 15, font: "retro", color: "$text", align: "left" },
            { id: "xp_bar", type: "progress", x: 544, y: 132, w: 292, h: 20, radius: 2, valueBind: "music.progressPct", min: 0, max: 100, color: "#44000000", highlightColor: "$secondary" },
            { id: "temp_row", type: "text", bind: "TEMP {{vehicle.tempAmbient}}℃ · ODO {{vehicle.odometerKm}}KM · TIRE {{vehicle.tireFL}}/{{vehicle.tireFR}}", x: 24, y: 170, w: 816, h: 24, size: 15, color: "$muted", align: "left" },
          ],
        },
        {
          id: "dlg_lyric", type: "group", x: 528, y: 516, w: 864, h: 68,
          background: "$pillBg", borderColor: "$pillBorder", borderWidth: 4, radius: 6,
          when: { musicActive: true },
          children: [
            { id: "sp_tag", type: "text", bind: "♫", x: 18, y: 14, w: 36, h: 38, size: 28, color: "$secondary", align: "center" },
            { id: "lyric", type: "lyric", x: 60, y: 10, w: 620, h: 48, size: 23, lines: 1, showTitleWhenNoLyric: true, color: "$text", highlightColor: "$accent", align: "left" },
            { id: "eq", type: "spectrum", x: 696, y: 16, w: 148, h: 34, color: "#44FFFFFF", highlightColor: "$secondary" },
          ],
        },
        { id: "al_door", type: "text", bind: "! ALERT: DOOR {{vehicle.doorLabel}} !", x: 1356, y: 180, w: 344, h: 52, size: 17, font: "retro", color: "#FFFFFF", background: "#EEB91C1C", borderColor: "#FEF08A", borderWidth: 3, radius: 4, align: "center", when: { doorOpen: true } },
        { id: "al_tire", type: "text", bind: "! ALERT: TIRE {{vehicle.tireFL}} kPa !", x: 1356, y: 242, w: 344, h: 52, size: 17, font: "retro", color: "#FFFFFF", background: "#EE9A3412", borderColor: "#FEF08A", borderWidth: 3, radius: 4, align: "center", when: { tireAlert: true } },
      ],
    },
    mapOverlayMode: {
      viewport: { x: 280, y: 108, w: 1360, h: 504, borderRadius: 10, dimScrim: 0.08 },
      layers: [
        // Crisp 4-corner pixel brackets instead of full-rect shape (zero B–G overlap!)
        { id: "ov_tl", type: "svg_path", pathData: "M 284 152 L 284 112 L 324 112", strokeColor: "$accent", strokeWidth: 6 },
        { id: "ov_tr", type: "svg_path", pathData: "M 1596 112 L 1636 112 L 1636 152", strokeColor: "$accent", strokeWidth: 6 },
        { id: "ov_bl", type: "svg_path", pathData: "M 284 568 L 284 608 L 324 608", strokeColor: "$accent", strokeWidth: 6 },
        { id: "ov_br", type: "svg_path", pathData: "M 1596 608 L 1636 608 L 1636 568", strokeColor: "$accent", strokeWidth: 6 },
        { id: "ov_lyric", type: "lyric", x: 560, y: 546, w: 720, h: 48, background: "$pillBg", borderColor: "$pillBorder", borderWidth: 3, radius: 4, size: 22, lines: 1, showTitleWhenNoLyric: true, color: "$text", highlightColor: "$accent", align: "center", when: { musicActive: true }, adjustWhen: { crossView: { x: 340, w: 680 } } },
      ],
    },
  },

  expedition_topo: {
    schema: "dim-theme/v1",
    id: "expedition_topo",
    name: "旷野等高线",
    author: "Jimu Studio",
    version: "1.0.0",
    canvas: { width: CANVAS_W, height: CANVAS_H },
    capabilities: { supportsTheme: true, supportsMapOverlay: true },
    tokens: {
      day: {
        bgTop: "#1D2520", bgBottom: "#141A17", accent: "#FF6B2B", secondary: "#C8B89A",
        warn: "#EF4444", text: "#F5F2EB", muted: "#A9B0A6", pillBg: "#CC181E1B", pillBorder: "#77FF6B2B",
      },
      night: {
        bgTop: "#0E1311", bgBottom: "#080B0A", accent: "#EA580C", secondary: "#8C806B",
        warn: "#F87171", text: "#E2DFD7", muted: "#798076", pillBg: "#DC0E1210", pillBorder: "#55EA580C",
      },
    },
    driveModeTokens: {
      OFFROAD: { accent: "#FF6B2B", pillBorder: "#99FF6B2B" },
      MUD: { accent: "#D97706", pillBorder: "#88D97706" },
      ROCK: { accent: "#EAB308", pillBorder: "#88EAB308" },
      SAND: { accent: "#F59E0B", pillBorder: "#88F59E0B" },
      AWD: { accent: "#C8B89A", pillBorder: "#77C8B89A" },
      SNOW: { accent: "#60A5FA", pillBorder: "#7760A5FA" },
      ECO: { accent: "#4ADE80", pillBorder: "#664ADE80" },
    },
    themeMode: {
      background: { type: "image", daySrc: "assets/bg_expedition_topo.jpg", nightSrc: "assets/bg_expedition_topo_night.jpg", scrimColor: "#14000000" },
      layers: [
        { id: "exp_map", type: "map", x: 516, y: 292, w: 624, h: 298, radius: 18, borderColor: "$accent", borderWidth: 2.5 },
        { id: "mk_tl", type: "svg_path", pathData: "M 510 318 L 510 286 L 542 286", strokeColor: "$accent", strokeWidth: 4 },
        { id: "mk_br", type: "svg_path", pathData: "M 1114 596 L 1146 596 L 1146 564", strokeColor: "$accent", strokeWidth: 4 },
        {
          id: "exp_nav_card", type: "group", x: 1164, y: 292, w: 536, h: 146,
          background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 16,
          when: { navigating: true },
          children: [
            { id: "arr", type: "navi_arrow", x: 18, y: 26, w: 72, h: 72, highlightColor: "$accent" },
            { id: "nxt", type: "text", bind: "{{navi.nextTurnDistLabel}} → {{navi.roadName}}", x: 106, y: 18, w: 410, h: 36, size: 25, color: "$text", align: "left" },
            { id: "rem", type: "text", bind: "剩余 {{navi.remainDistLabel}} · 预计 {{navi.etaLabel}}", x: 106, y: 58, w: 410, h: 28, size: 19, color: "$secondary", align: "left" },
            { id: "sapa", type: "text", bind: "补给点：{{navi.sapaName}} · {{navi.sapaDistM}} m", x: 106, y: 92, w: 410, h: 26, size: 17, color: "$muted", align: "left" },
          ],
        },
        // Standby expedition cruising / music card when NOT navigating
        {
          id: "exp_idle_card", type: "group", x: 1164, y: 292, w: 536, h: 146,
          background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 16,
          when: { navigating: false },
          children: [
            { id: "ei_tag", type: "text", bind: "OVERLAND // FREE CRUISE", x: 20, y: 14, w: 496, h: 24, size: 15, color: "$accent", align: "left" },
            { id: "ei_stat", type: "text", bind: "车速 {{vehicle.speed}} km/h · 总里程 {{vehicle.odometerKm}} km", x: 20, y: 46, w: 496, h: 34, size: 22, color: "$text", align: "left" },
            { id: "ei_lyr", type: "lyric", x: 20, y: 88, w: 496, h: 38, size: 20, lines: 1, showTitleWhenNoLyric: true, color: "$secondary", highlightColor: "$accent", align: "left", when: { musicActive: true } },
            { id: "ei_none", type: "text", bind: "未开启导航 · 前方自由探索模式", x: 20, y: 92, w: 496, h: 28, size: 17, color: "$muted", align: "left", when: { musicActive: false } },
          ],
        },
        {
          id: "exp_chassis", type: "group", x: 1164, y: 452, w: 536, h: 138,
          background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 16,
          children: [
            { id: "dm_b", type: "text", bind: "TERRAIN // {{vehicle.driveModeLabel}}", x: 18, y: 12, w: 250, h: 26, size: 17, color: "$accent", align: "left" },
            { id: "hdc_b", type: "text", bind: "HDC ACTIVE", x: 358, y: 10, w: 158, h: 28, size: 15, color: "#0F172A", background: "$accent", radius: 14, align: "center", when: { hdc: true } },
            { id: "dyn_ln", type: "text", bind: "转角 {{vehicle.steeringAngle}}° · 加速度 {{vehicle.accel}} m/s² · ESC {{vehicle.escMode}}", x: 18, y: 46, w: 500, h: 26, size: 17, color: "$text", align: "left" },
            { id: "tp_ln", type: "text", bind: "胎压 FL {{vehicle.tireFL}} · FR {{vehicle.tireFR}} · RL {{vehicle.tireRL}} · RR {{vehicle.tireRR}}", x: 18, y: 76, w: 500, h: 26, size: 17, color: "$secondary", warnWhen: { tireAlert: true }, warnColor: "$warn", align: "left" },
            { id: "wx_ln", type: "text", bind: "{{weather.city}} {{weather.phenomena}} · 车外 {{vehicle.tempAmbient}}℃ · 湿度 {{weather.humidity}}% · 续航 {{vehicle.rangeKm}} km", x: 18, y: 104, w: 500, h: 24, size: 15, color: "$muted", align: "left" },
          ],
        },
        {
          id: "exp_top_r", type: "group", x: 1356, y: 118, w: 344, h: 158,
          background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 16,
          children: [
            { id: "clk", type: "clock", x: 18, y: 12, w: 176, h: 66, format: "HH:mm", size: 58, color: "$text", align: "left" },
            { id: "dt", type: "clock", x: 18, y: 80, w: 176, h: 26, format: "M月d日 EEEE", size: 16, color: "$muted", align: "left" },
            { id: "g_rng", type: "vehicle_gauge", x: 204, y: 12, w: 128, h: 128, valueBind: "vehicle.fuelPct", min: 0, max: 100, strokeWidth: 10, size: 28, format: "FUEL %", color: "#88C8B89A", highlightColor: "$accent", warnThreshold: 15, warnDirection: "below", warnColor: "$warn" },
            { id: "bar_f", type: "text", bind: "HOLD:{{vehicle.autoHold}} · {{vehicle.gear}}", x: 18, y: 114, w: 176, h: 26, size: 16, color: "$secondary", align: "left" },
          ],
        },
      ],
    },
    mapOverlayMode: {
      viewport: { x: 240, y: 112, w: 1440, h: 496, borderRadius: 16, dimScrim: 0.08 },
      layers: [
        { id: "ov_lyric", type: "lyric", x: 520, y: 548, w: 720, h: 48, background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 10, size: 22, lines: 1, showTitleWhenNoLyric: true, color: "$text", highlightColor: "$accent", align: "center", when: { musicActive: true }, adjustWhen: { crossView: { x: 300, w: 680 } } },
      ],
    },
  },

  editorial_bento: {
    schema: "dim-theme/v1",
    id: "editorial_bento",
    name: "都市便当 Grid",
    author: "Jimu Studio",
    version: "1.0.0",
    canvas: { width: CANVAS_W, height: CANVAS_H },
    capabilities: { supportsTheme: true, supportsMapOverlay: true },
    tokens: {
      day: {
        bgTop: "#E6ECF3", bgBottom: "#D8E1EC", accent: "#2563EB", secondary: "#0D9488",
        warn: "#DC2626", text: "#0F172A", muted: "#475569", pillBg: "#E8FFFFFF", pillBorder: "#260F172A",
      },
      night: {
        bgTop: "#0B101A", bgBottom: "#0F172A", accent: "#60A5FA", secondary: "#2DD4BF",
        warn: "#F87171", text: "#F1F5F9", muted: "#94A3B8", pillBg: "#D6162032", pillBorder: "#33FFFFFF",
      },
    },
    driveModeTokens: {
      ECO: { accent: "#059669", pillBorder: "#55059669" },
      COMFORT: { accent: "#2563EB", pillBorder: "#332563EB" },
      SPORT: { accent: "#E11D48", pillBorder: "#66E11D48" },
      SNOW: { accent: "#0284C7", pillBorder: "#550284C7" },
    },
    themeMode: {
      background: { type: "image", daySrc: "assets/bg_bento_day.jpg", nightSrc: "assets/bg_bento_night.jpg", scrimColor: "#00000000" },
      layers: [
        {
          id: "bento_time", type: "group", x: 516, y: 288, w: 344, h: 148,
          background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 24,
          children: [
            { id: "bt_clk", type: "clock", x: 22, y: 18, w: 200, h: 68, format: "HH:mm", size: 60, color: "$text", align: "left" },
            { id: "bt_wx", type: "text", bind: "{{vehicle.tempAmbient}}°", x: 224, y: 20, w: 98, h: 52, size: 40, color: "$accent", align: "right" },
            { id: "bt_dt", type: "clock", x: 22, y: 88, w: 210, h: 24, format: "M月d日 EEEE", size: 17, color: "$muted", align: "left" },
            { id: "bt_city", type: "text", bind: "{{weather.city}} · {{weather.phenomena}} · 湿 {{weather.humidity}}%", x: 22, y: 114, w: 300, h: 22, size: 15, color: "$muted", align: "left" },
          ],
        },
        {
          id: "bento_car", type: "group", x: 876, y: 288, w: 416, h: 148,
          background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 24,
          children: [
            { id: "bc_g", type: "vehicle_gauge", x: 16, y: 14, w: 120, h: 120, valueBind: "vehicle.rangeKm", min: 0, max: 800, strokeWidth: 10, size: 28, format: "KM", color: "#7764748B", highlightColor: "$secondary", warnThreshold: 80, warnDirection: "below", warnColor: "$warn" },
            { id: "bc_dm", type: "text", bind: "{{vehicle.driveModeLabel}} · {{vehicle.gear}}档", x: 150, y: 18, w: 246, h: 28, size: 20, color: "$text", align: "left" },
            { id: "bc_f", type: "text", bind: "油量 {{vehicle.fuelPct}}% · 油耗 {{vehicle.avgFuel}}L", x: 150, y: 50, w: 246, h: 24, size: 16, color: "$muted", align: "left" },
            { id: "bc_tr", type: "text", bind: "行程 {{vehicle.tripDistKm}}km · 总计 {{vehicle.odometerKm}}km", x: 150, y: 78, w: 246, h: 24, size: 15, color: "$muted", align: "left" },
            { id: "bc_tp", type: "text", bind: "胎压 {{vehicle.tireFL}}/{{vehicle.tireFR}}/{{vehicle.tireRL}}/{{vehicle.tireRR}}", x: 150, y: 106, w: 246, h: 24, size: 15, color: "$secondary", warnWhen: { tireAlert: true }, warnColor: "$warn", align: "left" },
          ],
        },
        {
          id: "bento_music", type: "group", x: 516, y: 452, w: 776, h: 144,
          background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 24,
          when: { musicActive: true },
          children: [
            { id: "bm_cov", type: "cover_art", x: 18, y: 18, w: 108, h: 108, radius: 18, spinWhenPlaying: false },
            { id: "bm_trk", type: "text", bind: "{{music.title}} — {{music.artist}}", x: 146, y: 18, w: 460, h: 24, size: 18, color: "$accent", align: "left" },
            { id: "bm_eq", type: "spectrum", x: 636, y: 16, w: 118, h: 30, color: "#3364748B", highlightColor: "$accent" },
            { id: "bm_lyr", type: "lyric", x: 146, y: 46, w: 608, h: 66, size: 24, lines: 2, showTranslation: true, showTitleWhenNoLyric: true, color: "$text", highlightColor: "$accent", dimColor: "$muted", align: "left" },
            { id: "bm_prg", type: "progress", x: 146, y: 118, w: 608, h: 7, radius: 4, valueBind: "music.progressPct", min: 0, max: 100, color: "#2864748B", highlightColor: "$accent" },
          ],
        },
        {
          id: "bento_cabin", type: "group", x: 1308, y: 288, w: 396, h: 308,
          background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 24,
          when: { navigating: false },
          children: [
            { id: "cb_hdr", type: "text", bind: "座舱环境与互联", x: 24, y: 20, w: 348, h: 28, size: 19, color: "$accent", align: "left" },
            { id: "cb_aqi", type: "text", bind: "AQI {{vehicle.aqiIndoor}} {{vehicle.aqiIndoorLevel}}", x: 24, y: 60, w: 348, h: 48, size: 38, color: "$text", align: "left" },
            { id: "cb_pm", type: "text", bind: "PM2.5 {{vehicle.pm25Indoor}} μg/m³ · CO₂ {{vehicle.co2Indoor}} ppm", x: 24, y: 116, w: 348, h: 26, size: 16, color: "$muted", align: "left" },
            { id: "cb_ac", type: "text", bind: "空调 {{vehicle.hvacTempDriver}}℃ · 风量 {{vehicle.hvacFan}}档", x: 24, y: 148, w: 348, h: 26, size: 17, color: "$text", align: "left" },
            { id: "cb_div", type: "shape", x: 24, y: 186, w: 348, h: 1.5, background: "$pillBorder" },
            { id: "cb_sig", type: "text", bind: "蜂窝信号 {{vehicle.cellularSignal}}/4 · 蓝牙 {{vehicle.phoneConnected}}", x: 24, y: 202, w: 348, h: 26, size: 16, color: "$muted", align: "left" },
            { id: "cb_bat", type: "text", bind: "手机电量 {{vehicle.phoneBatteryPct}}%", x: 24, y: 234, w: 200, h: 24, size: 16, color: "$text", align: "left" },
            { id: "cb_bp", type: "progress", x: 24, y: 264, w: 348, h: 10, radius: 5, valueBind: "vehicle.phoneBatteryPct", min: 0, max: 100, color: "#2864748B", highlightColor: "$secondary" },
          ],
        },
        {
          id: "bento_navi", type: "group", x: 1308, y: 288, w: 396, h: 308,
          background: "$pillBg", borderColor: "$accent", borderWidth: 2, radius: 24,
          when: { navigating: true },
          children: [
            { id: "bn_hdr", type: "text", bind: "正在导航 · TBT", x: 24, y: 20, w: 348, h: 26, size: 18, color: "$accent", align: "left" },
            { id: "bn_arr", type: "navi_arrow", x: 24, y: 66, w: 84, h: 84, highlightColor: "$accent" },
            { id: "bn_dst", type: "text", bind: "{{navi.nextTurnDistLabel}}", x: 126, y: 68, w: 246, h: 48, size: 42, color: "$text", align: "left" },
            { id: "bn_rd", type: "text", bind: "{{navi.roadName}}", x: 126, y: 120, w: 246, h: 30, size: 22, color: "$secondary", align: "left" },
            { id: "bn_div", type: "shape", x: 24, y: 176, w: 348, h: 1.5, background: "$pillBorder" },
            { id: "bn_rem", type: "text", bind: "剩余里程 {{navi.remainDistLabel}}", x: 24, y: 198, w: 348, h: 32, size: 22, color: "$text", align: "left" },
            { id: "bn_eta", type: "text", bind: "预计耗时 {{navi.etaLabel}}", x: 24, y: 236, w: 348, h: 28, size: 20, color: "$muted", align: "left" },
          ],
        },
      ],
    },
    mapOverlayMode: {
      layers: [
        { id: "ov_eta", type: "text", bind: "{{navi.remainDistLabel}} · {{navi.etaLabel}}", x: 520, y: 550, w: 260, h: 48, size: 20, color: "$text", background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 24, align: "center", when: { navigating: true } },
        { id: "ov_lyric", type: "lyric", x: 794, y: 550, w: 580, h: 48, background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 24, size: 21, lines: 1, showTitleWhenNoLyric: true, color: "$text", highlightColor: "$accent", align: "center", when: { musicActive: true }, adjustWhen: { crossView: { x: 480, w: 620 } } },
      ],
    },
  },
};

export function createShowcasePresetByKey(key) {
  const m = SHOWCASE_MODELS[key];
  return m ? clone(m) : null;
}

export function getShowcasePresetMeta(key) {
  return SHOWCASE_PRESET_META.find((p) => p.key === key) || null;
}

export function getAllShowcaseModels() {
  return SHOWCASE_PRESET_META.map((meta) => ({ meta, model: clone(SHOWCASE_MODELS[meta.key]) }));
}
