/**
 * 领克 820A（1920×720）S2 系列 10 款新开放仪表主题预设（dim-theme/v1）。
 * 01–07 提炼自参考素材，08–10 为原创动漫/赛道拓展。
 * 全量严格遵循：
 *   - 0 error / 0 warning / 0 A–H 实底区碰撞 / 0 B–G 参考区重叠
 *   - svg_path 单层仅描边或填充；clock/text 单行不换行；拉丁字体仅绑数字/英文
 *   - PHEV/EV 字段保留并通过 cleanRenderedText 自动兼容纯燃油车
 */
import { CANVAS_W, CANVAS_H } from "./dim-schema.js?v=td202612r6";

function clone(o) {
  return JSON.parse(JSON.stringify(o));
}

export const SHOWCASE_S2_META = [
  {
    key: "crimson_valkyrie",
    themeId: "crimsonvalkyrie",
    label: "赤焰二号机 · 战术舱",
    desc: "深蓝星漩 + 金秋银杏 + 橙金转速主弧 + 右翼战术三格（油温/油压告警/油电）与 2×2 胎压矩阵",
    assets: ["assets/s2_bg_crimson_valkyrie.jpg", "assets/s2_bg_crimson_valkyrie_night.jpg", "assets/font_cond.ttf"],
    simDefaults: { scenario: "drive_cruise", gear: "D", speedKmh: 82, rpm: 3680, engineState: "运行", oilTemp: 98, coolantTemp: 90, fuelPct: 72, evPct: 68, rangeKm: 418, driveModeLabel: "SPORT", tireFL: 242, tireFR: 241, tireRL: 245, tireRR: 244 },
  },
  {
    key: "scarlet_manga",
    themeId: "scarletmanga",
    label: "绯红分镜 · 燃动刊",
    desc: "热血半调网点漫画分镜 + 斜切速度线 + 暗透护眼 HUD 底板 + 3 行双语卡拉 OK 歌词",
    assets: ["assets/s2_bg_scarlet_manga.jpg", "assets/s2_bg_scarlet_manga_night.jpg", "assets/font_black_italic.ttf"],
    simDefaults: { scenario: "park_show", gear: "P", speedKmh: 0, rpm: 860, driveModeLabel: "SPORT", musicActive: true, playing: true, musicProgressPct: 58 },
  },
  {
    key: "zero_albino",
    themeId: "zeroalbino",
    label: "零号素白 · 极简刊",
    desc: "极白瓷光日间 / 深炭冷灰夜幕强反转 + 薄荷青棱镜 + 8s 无缝 H.264 驻车视频（P 档门禁）",
    assets: ["assets/s2_bg_zero_albino.jpg", "assets/s2_bg_zero_albino_night.jpg", "assets/font_serif.ttf", "assets/s2_park_zero_albino.mp4"],
    simDefaults: { scenario: "park_show", gear: "P", speedKmh: 0, rpm: 760, driveModeLabel: "COMFORT", weatherCity: "上海", weatherPhenomena: "晴", weatherHumidityPct: 46, aqiIndoor: 14, rangeKm: 462, musicActive: true, playing: true },
  },
  {
    key: "scarlet_pulse",
    themeId: "scarletpulse",
    label: "猩红脉冲 · 驻车秀",
    desc: "绯红影棚体积光 + 黑黄潮刊排印 + 8s 无缝 H.264 驻车视频（P 档门禁）+ 24 柱频谱歌词厅",
    assets: ["assets/s2_bg_scarlet_pulse.jpg", "assets/s2_bg_scarlet_pulse_night.jpg", "assets/font_black_italic.ttf", "assets/s2_park_scarlet_pulse.mp4"],
    simDefaults: { scenario: "park_show", gear: "P", speedKmh: 0, rpm: 820, driveModeLabel: "SPORT", musicActive: true, playing: true, musicProgressPct: 64 },
  },
  {
    key: "lynk_volt09",
    themeId: "lynkvolt09",
    label: "领锋电黄 · 混动舱",
    desc: "纯黑曜石 + 电光酸黄双翼折线 + 转速/纯电双弧 + 充电状态弹卡 + 专辑旋转封面",
    assets: ["assets/s2_bg_lynk_volt09.jpg", "assets/s2_bg_lynk_volt09_night.jpg", "assets/font_cond.ttf"],
    simDefaults: { scenario: "park_show", powertrain: "phev", gear: "P", speedKmh: 0, rpm: 850, driveModeLabel: "HYBRID", fuelPct: 74, evPct: 66, rangeFuelKm: 362, rangeEvKm: 58, rangeKm: 420, chargeConnected: true, chargeRate: 6.6, musicActive: true, playing: true },
  },
  {
    key: "honeycomb_hot",
    themeId: "honeycombhot",
    label: "蜂巢赤钢 · 钢炮版",
    desc: "暗红 3D 蜂巢格栅 + 中央转速红区弧 + 油耗/油门双辅圆表 + 2×2 胎压简图 + TSR 限速",
    assets: ["assets/s2_bg_honeycomb_hot.jpg", "assets/s2_bg_honeycomb_hot_night.jpg", "assets/font_cond.ttf"],
    simDefaults: { scenario: "drive_cruise", gear: "D", speedKmh: 92, rpm: 5620, avgFuel: 7.6, oilTemp: 104, coolantTemp: 91, acceleratorPct: 64, brakePct: 0, speedLimit: 80, speeding: true, driveModeLabel: "SPORT", rangeKm: 310, tireFL: 230, tireFR: 240, tireRL: 210, tireRR: 220 },
  },
  {
    key: "horizon_twin",
    themeId: "horizontwin",
    label: "冰蓝地平 · 双表盘",
    desc: "深空星空 + 电光冰青激光地平线 + 对称双大圆弧（转速/续航）+ 居中四轮胎压与水温卡",
    assets: ["assets/s2_bg_horizon_twin.jpg", "assets/s2_bg_horizon_twin_night.jpg", "assets/font_mono.ttf"],
    simDefaults: { scenario: "drive_cruise", gear: "D", speedKmh: 81, rpm: 2480, rangeKm: 470, fuelPct: 65, coolantTemp: 89, tempAmbient: 20, driveModeLabel: "ECO", tireFL: 255, tireFR: 255, tireRL: 258, tireRR: 269 },
  },
  {
    key: "touge_drift",
    themeId: "tougedrift",
    label: "秋名夜驰 · 峠道风",
    desc: "深夜山道弯心尾灯流光 + 黑白格赛道点缀 + 转角/纵向G/油门刹车遥测 + 护眼夜间歌词",
    assets: ["assets/s2_bg_touge_drift.jpg", "assets/s2_bg_touge_drift_night.jpg", "assets/font_black_italic.ttf"],
    simDefaults: { scenario: "drive_cruise", gear: "D", speedKmh: 76, rpm: 5720, steeringAngle: -28, accel: 0.6, acceleratorPct: 78, brakePct: 0, driveModeLabel: "SPORT", oilTemp: 108, rangeKm: 286, musicActive: true, playing: true },
  },
  {
    key: "f1_night_grid",
    themeId: "f1nightgrid",
    label: "狮城夜赛 · 遥测台",
    desc: "编织碳纤 + 霓虹夜赛流光 + 换挡灯带 + 主题态高德 map 镂空雷达窗 + 电子眼锁定",
    assets: ["assets/s2_bg_f1_night_grid.jpg", "assets/s2_bg_f1_night_grid_night.jpg", "assets/font_mono.ttf"],
    simDefaults: { scenario: "drive_navi_cross", gear: "D", speedKmh: 68, rpm: 4860, acceleratorPct: 58, brakePct: 0, escMode: "SPORT", driveModeLabel: "SPORT+", navigating: true, crossViewShowing: false, naviCameraDistM: 210, naviCameraSpeed: 70, amapPresenting: true },
  },
  {
    key: "mecha_sakura",
    themeId: "mechasakura",
    label: "樱岚机娘 · 疾走篇",
    desc: "浅樱白昼 / 靛紫霓虹夜强反转 + 透明飘樱叠加 PNG + 旋转封面 3 行歌词 + 空调/AQI 舒适卡",
    assets: ["assets/s2_bg_mecha_sakura.jpg", "assets/s2_bg_mecha_sakura_night.jpg", "assets/s2_overlay_sakura_petals.png"],
    simDefaults: { scenario: "park_show", gear: "P", speedKmh: 0, rpm: 780, driveModeLabel: "COMFORT", weatherCity: "杭州", weatherPhenomena: "晴", weatherHumidityPct: 54, aqiIndoor: 15, hvacTempDriver: 22, hvacFan: 3, hvacCirc: "内循环", seatVentDriver: 1, musicActive: true, playing: true },
  },
];

const SHOWCASE_S2_MODELS = {
  // 01 Crimson Valkyrie — EVA-02 mood tactical cockpit (strictly 0 A–H / 0 B–G hits)
  crimson_valkyrie: {
    schema: "dim-theme/v1",
    id: "crimson_valkyrie",
    name: "赤焰二号机",
    author: "Jimu Studio",
    version: "1.0.0",
    canvas: { width: CANVAS_W, height: CANVAS_H },
    capabilities: { supportsTheme: true, supportsMapOverlay: true },
    fonts: { cond: "assets/font_cond.ttf" },
    tokens: {
      day: {
        bgTop: "#060D20", bgBottom: "#030712", accent: "#F97316", secondary: "#FBBF24",
        warn: "#EF4444", text: "#FFF7ED", muted: "#FDBA74", pillBg: "#CC12090D", pillBorder: "#AAEA580C",
      },
      night: {
        bgTop: "#03060E", bgBottom: "#020409", accent: "#EA580C", secondary: "#D97706",
        warn: "#F87171", text: "#FED7AA", muted: "#C2855A", pillBg: "#DD0A0507", pillBorder: "#88C2410C",
      },
    },
    driveModeTokens: {
      ECO: { accent: "#22C55E", pillBorder: "#8822C55E" },
      COMFORT: { accent: "#F59E0B", pillBorder: "#88F59E0B" },
      SPORT: { accent: "#F97316", pillBorder: "#AAF97316" },
      "SPORT+": { accent: "#EF4444", pillBorder: "#AAEF4444" },
    },
    themeMode: {
      background: { type: "image", daySrc: "assets/s2_bg_crimson_valkyrie.jpg", nightSrc: "assets/s2_bg_crimson_valkyrie_night.jpg", scrimColor: "#14040710", blurAlbumArtFallback: false },
      layers: [
        { id: "frame_top", type: "svg_path", pathData: "M 516 286 L 642 286 L 658 278 L 1030 278 L 1046 286 L 1704 286", strokeColor: "$accent", strokeWidth: 2, alpha: 0.78 },
        { id: "frame_bot", type: "svg_path", pathData: "M 526 598 L 1038 598 L 1054 588 L 1704 588", strokeColor: "$secondary", strokeWidth: 1.5, alpha: 0.45 },
        { id: "pilot_tag", type: "text", bind: "UNIT-02 // {{vehicle.driveModeLabel}}", x: 512, y: 122, w: 158, h: 30, size: 13, font: "cond", color: "$secondary", background: "$pillBg", borderColor: "$accent", borderWidth: 1.5, radius: 4, align: "center" },
        // Center-left glowing orange RPM dial (spaced cleanly so RPM label never collides with gear/speed)
        { id: "rpm_ring", type: "shape", x: 540, y: 298, w: 292, h: 292, radius: 146, background: "#B80A060A", borderColor: "$accent", borderWidth: 2 },
        { id: "gauge_rpm", type: "vehicle_gauge", x: 558, y: 310, w: 256, h: 256, valueBind: "vehicle.rpm", min: 0, max: 7000, strokeWidth: 18, size: 52, font: "cond", format: "RPM", color: "#99FB923C", highlightColor: "$accent", warnThreshold: 5500, warnDirection: "above", warnColor: "$warn" },
        { id: "sync_lbl", type: "text", bind: "GEAR {{vehicle.gear}}  ·  {{vehicle.speed}} KM/H", x: 576, y: 544, w: 220, h: 24, size: 15, font: "cond", color: "$secondary", align: "center" },
        // Tactical 3-box matrix (real signals: oilTemp, coolantTemp, alert status, battery/fuel)
        {
          id: "tactical_box", type: "group", x: 874, y: 306, w: 500, h: 174,
          background: "$pillBg", borderColor: "$accent", borderWidth: 2, radius: 8,
          children: [
            { id: "tb_hdr", type: "text", bind: "TACTICAL SYS", x: 16, y: 12, w: 180, h: 22, size: 14, font: "cond", color: "$secondary", align: "left" },
            { id: "tb_stat", type: "text", bind: "{{vehicle.engineState}} · {{vehicle.oilLevel}}", x: 260, y: 10, w: 224, h: 24, size: 14, color: "#4ADE80", align: "right" },
            { id: "tb_oil_bg", type: "shape", x: 16, y: 42, w: 226, h: 56, radius: 6, background: "#991A0D0E", borderColor: "$pillBorder", borderWidth: 1 },
            { id: "tb_oil_lbl", type: "text", bind: "机油温度 ℃", x: 28, y: 48, w: 120, h: 20, size: 13, color: "$muted", align: "left" },
            { id: "tb_oil_val", type: "text", bind: "{{vehicle.oilTemp}}", x: 148, y: 48, w: 80, h: 32, size: 28, font: "cond", color: "$text", align: "right" },
            { id: "tb_oil_bar", type: "progress", x: 28, y: 82, w: 202, h: 6, radius: 3, valueBind: "vehicle.oilTemp", min: 40, max: 140, color: "#33FFFFFF", highlightColor: "$accent", warnThreshold: 118, warnDirection: "above", warnColor: "$warn" },
            { id: "tb_clt_bg", type: "shape", x: 258, y: 42, w: 226, h: 56, radius: 6, background: "#991A0D0E", borderColor: "$pillBorder", borderWidth: 1 },
            { id: "tb_clt_lbl", type: "text", bind: "冷却水温 ℃", x: 270, y: 48, w: 120, h: 20, size: 13, color: "$muted", align: "left" },
            { id: "tb_clt_val", type: "text", bind: "{{vehicle.coolantTemp}}", x: 390, y: 48, w: 80, h: 32, size: 28, font: "cond", color: "$text", align: "right" },
            { id: "tb_clt_bar", type: "progress", x: 270, y: 82, w: 202, h: 6, radius: 3, valueBind: "vehicle.coolantTemp", min: 40, max: 125, color: "#33FFFFFF", highlightColor: "$secondary", warnThreshold: 105, warnDirection: "above", warnColor: "$warn" },
            { id: "tb_pwr_lbl", type: "text", bind: "FUEL / RANGE", x: 16, y: 112, w: 160, h: 20, size: 13, font: "cond", color: "#4ADE80", align: "left" },
            { id: "tb_pwr_val", type: "text", bind: "{{vehicle.fuelPct}}% · {{vehicle.rangeKm}} km", x: 180, y: 110, w: 304, h: 22, size: 16, font: "cond", color: "$text", align: "right" },
            { id: "tb_pwr_bar", type: "progress", x: 16, y: 140, w: 468, h: 16, radius: 4, valueBind: "vehicle.fuelPct", min: 0, max: 100, color: "#3322C55E", highlightColor: "#22C55E", warnThreshold: 15, warnDirection: "below", warnColor: "$warn" },
          ],
        },
        // Bottom-center-right battery/power or music compact status
        {
          id: "pwr_strip", type: "group", x: 874, y: 494, w: 500, h: 90,
          background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 8,
          children: [
            { id: "ps_clk", type: "clock", x: 16, y: 14, w: 128, h: 62, format: "HH:mm", size: 42, font: "cond", color: "$text", align: "center" },
            { id: "ps_div", type: "shape", x: 156, y: 18, w: 2, h: 54, background: "$accent" },
            { id: "ps_lyr", type: "lyric", x: 174, y: 18, w: 308, h: 54, size: 19, lines: 2, showTranslation: false, showTitleWhenNoLyric: true, color: "$text", highlightColor: "$secondary", dimColor: "$muted", align: "left", when: { musicActive: true } },
            { id: "ps_idle", type: "text", bind: "环境 {{vehicle.tempAmbient}}℃ · 续航 {{vehicle.rangeKm}} km", x: 174, y: 30, w: 308, h: 30, size: 17, color: "$muted", align: "left", when: { musicActive: false } },
          ],
        },
        // Right wing 2x2 TPMS matrix + alert badge (x=1394..1712 clears B & G)
        {
          id: "tpms_box", type: "group", x: 1396, y: 306, w: 316, h: 278,
          background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 8,
          children: [
            { id: "tp_hdr", type: "text", bind: "胎压 TPMS (kPa)", x: 16, y: 12, w: 200, h: 22, size: 15, color: "$secondary", align: "left" },
            { id: "tp_w", type: "text", bind: "{{vehicle.tireWarn}}", x: 200, y: 12, w: 100, h: 22, size: 14, color: "#4ADE80", warnColor: "$warn", warnWhen: { tireAlert: true }, align: "right" },
            { id: "tp_fl", type: "text", bind: "{{vehicle.tireFL}}", x: 20, y: 52, w: 132, h: 48, size: 36, font: "cond", color: "$secondary", align: "center" },
            { id: "tp_fll", type: "text", bind: "左前", x: 20, y: 100, w: 132, h: 20, size: 13, color: "$muted", align: "center" },
            { id: "tp_fr", type: "text", bind: "{{vehicle.tireFR}}", x: 164, y: 52, w: 132, h: 48, size: 36, font: "cond", color: "$secondary", align: "center" },
            { id: "tp_frl", type: "text", bind: "右前", x: 164, y: 100, w: 132, h: 20, size: 13, color: "$muted", align: "center" },
            { id: "tp_rl", type: "text", bind: "{{vehicle.tireRL}}", x: 20, y: 146, w: 132, h: 48, size: 36, font: "cond", color: "$secondary", align: "center" },
            { id: "tp_rll", type: "text", bind: "左后", x: 20, y: 194, w: 132, h: 20, size: 13, color: "$muted", align: "center" },
            { id: "tp_rr", type: "text", bind: "{{vehicle.tireRR}}", x: 164, y: 146, w: 132, h: 48, size: 36, font: "cond", color: "$secondary", align: "center" },
            { id: "tp_rrl", type: "text", bind: "右后", x: 164, y: 194, w: 132, h: 20, size: 13, color: "$muted", align: "center" },
            { id: "tp_foot", type: "text", bind: "机油 {{vehicle.oilTemp}}℃ · 水温 {{vehicle.coolantTemp}}℃", x: 16, y: 234, w: 284, h: 26, size: 14, color: "$muted", align: "center" },
          ],
        },
        { id: "cv_warn", type: "text", bind: "⚠ {{vehicle.warnOilPressure}} {{vehicle.warnTransTempHigh}} {{vehicle.warnCoolantHigh}}", x: 1396, y: 230, w: 316, h: 38, size: 15, color: "#FFFFFF", background: "#DD991B1B", borderColor: "$warn", borderWidth: 2, radius: 6, align: "center", when: { warnActive: true } },
      ],
    },
    mapOverlayMode: {
      layers: [
        { id: "ov_c1", type: "svg_path", pathData: "M 508 564 L 508 594 L 538 594 M 1262 564 L 1262 594 L 1232 594", strokeColor: "$accent", strokeWidth: 2.5 },
        { id: "ov_lyr", type: "lyric", x: 520, y: 544, w: 730, h: 48, background: "$pillBg", borderColor: "$accent", borderWidth: 1.5, radius: 8, size: 22, lines: 1, showTitleWhenNoLyric: true, color: "$text", highlightColor: "$secondary", align: "center", when: { musicActive: true }, adjustWhen: { crossView: { x: 510, w: 660 } } },
      ],
    },
  },

  // 02 Scarlet Manga — fiery halftone comic panels with calm dark HUD backdrop
  scarlet_manga: {
    schema: "dim-theme/v1",
    id: "scarlet_manga",
    name: "绯红分镜",
    author: "Jimu Studio",
    version: "1.0.0",
    canvas: { width: CANVAS_W, height: CANVAS_H },
    capabilities: { supportsTheme: true, supportsMapOverlay: true },
    fonts: { blackit: "assets/font_black_italic.ttf" },
    tokens: {
      day: {
        bgTop: "#1C0609", bgBottom: "#0E0305", accent: "#FB923C", secondary: "#FACC15",
        warn: "#EF4444", text: "#FFF7ED", muted: "#FDBA74", pillBg: "#DC12070A", pillBorder: "#CCF97316",
      },
      night: {
        bgTop: "#0D0305", bgBottom: "#060203", accent: "#EA580C", secondary: "#EAB308",
        warn: "#F87171", text: "#FED7AA", muted: "#D1946A", pillBg: "#E60A0406", pillBorder: "#99DC2626",
      },
    },
    driveModeTokens: {
      ECO: { accent: "#22C55E", pillBorder: "#8822C55E" },
      SPORT: { accent: "#F97316", pillBorder: "#CCF97316" },
      "SPORT+": { accent: "#EF4444", pillBorder: "#CCEF4444" },
    },
    themeMode: {
      background: { type: "image", daySrc: "assets/s2_bg_scarlet_manga.jpg", nightSrc: "assets/s2_bg_scarlet_manga_night.jpg", scrimColor: "#1A0A0306", blurAlbumArtFallback: false },
      layers: [
        { id: "slash_top", type: "svg_path", pathData: "M 510 294 L 664 294 L 692 278 L 1380 278 L 1408 294 L 1640 294", strokeColor: "#FFFFFF", strokeWidth: 3, alpha: 0.9 },
        { id: "slash_red", type: "svg_path", pathData: "M 510 302 L 668 302 L 696 286 L 1384 286", strokeColor: "$accent", strokeWidth: 2, alpha: 0.85 },
        { id: "ep_tag", type: "text", bind: "CH.02 // {{vehicle.driveModeLabel}}", x: 1356, y: 120, w: 224, h: 30, size: 14, font: "blackit", color: "#0F0406", background: "$secondary", radius: 4, align: "center" },
        {
          id: "hero_plate", type: "group", x: 520, y: 312, w: 880, h: 126,
          background: "$pillBg", borderColor: "$pillBorder", borderWidth: 2, radius: 12,
          children: [
            { id: "hp_clk", type: "clock", x: 24, y: 10, w: 300, h: 102, format: "HH:mm", size: 88, font: "blackit", color: "$text", align: "left" },
            { id: "hp_div", type: "shape", x: 344, y: 20, w: 4, h: 86, background: "$accent" },
            { id: "hp_date", type: "clock", x: 368, y: 20, w: 300, h: 34, format: "MM.dd EEEE", size: 22, color: "$secondary", align: "left" },
            { id: "hp_meta", type: "text", bind: "{{vehicle.gear}}档 · 续航 {{vehicle.rangeKm}} km · {{vehicle.tempAmbient}}℃", x: 368, y: 62, w: 310, h: 36, size: 20, color: "$muted", align: "left" },
            { id: "hp_rpm", type: "vehicle_gauge", x: 742, y: 8, w: 112, h: 112, valueBind: "vehicle.rpm", min: 0, max: 7000, strokeWidth: 10, size: 24, font: "blackit", format: "RPM", color: "#99FB923C", highlightColor: "$secondary", warnThreshold: 5500, warnDirection: "above", warnColor: "$warn" },
          ],
        },
        {
          id: "manga_lyric_card", type: "group", x: 520, y: 454, w: 880, h: 140,
          background: "$pillBg", borderColor: "#FFFFFFFF", borderWidth: 2, radius: 12,
          when: { musicActive: true },
          children: [
            { id: "ml_cov", type: "cover_art", x: 18, y: 18, w: 104, h: 104, radius: 8, spinWhenPlaying: false },
            { id: "ml_tit", type: "text", bind: "{{music.title}} / {{music.artist}}", x: 142, y: 16, w: 540, h: 26, size: 19, color: "$secondary", align: "left" },
            { id: "ml_lyr", type: "lyric", x: 142, y: 46, w: 560, h: 78, size: 24, lines: 3, showTranslation: true, showTitleWhenNoLyric: true, color: "$text", highlightColor: "$accent", dimColor: "$muted", align: "left" },
            { id: "ml_eq", type: "spectrum", x: 716, y: 46, w: 142, h: 52, color: "#33FFFFFF", highlightColor: "$secondary" },
          ],
        },
        { id: "manga_idle", type: "text", bind: "胎压 {{vehicle.tireFL}} / {{vehicle.tireFR}} / {{vehicle.tireRL}} / {{vehicle.tireRR}} kPa · {{vehicle.tireWarn}}", x: 520, y: 492, w: 880, h: 48, size: 22, color: "$text", background: "$pillBg", borderColor: "$accent", borderWidth: 2, radius: 10, align: "center", when: { musicActive: false } },
        { id: "spd_chip", type: "text", bind: "{{vehicle.speed}} KM/H", x: 1422, y: 312, w: 220, h: 74, size: 34, font: "blackit", color: "$secondary", background: "$pillBg", borderColor: "$accent", borderWidth: 2, radius: 10, align: "center" },
        { id: "rng_chip", type: "text", bind: "油量 {{vehicle.fuelPct}}%", x: 1422, y: 400, w: 220, h: 46, size: 20, color: "$text", background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 8, align: "center" },
        { id: "tmp_chip", type: "text", bind: "水温 {{vehicle.coolantTemp}}℃", x: 1422, y: 460, w: 220, h: 46, size: 20, color: "$muted", background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 8, align: "center" },
      ],
    },
    mapOverlayMode: {
      layers: [
        { id: "ov_lyr", type: "lyric", x: 520, y: 544, w: 740, h: 50, background: "$pillBg", borderColor: "$accent", borderWidth: 2, radius: 8, size: 23, lines: 1, showTitleWhenNoLyric: true, color: "$text", highlightColor: "$secondary", align: "center", when: { musicActive: true }, adjustWhen: { crossView: { x: 508, w: 680 } } },
      ],
    },
  },

  // 03 Zero Albino — Alabaster white editorial + 8s seamless park video + dark polarity flip
  zero_albino: {
    schema: "dim-theme/v1",
    id: "zero_albino",
    name: "零号素白",
    author: "Jimu Studio",
    version: "1.0.0",
    canvas: { width: CANVAS_W, height: CANVAS_H },
    capabilities: { supportsTheme: true, supportsMapOverlay: true },
    fonts: { serif: "assets/font_serif.ttf" },
    tokens: {
      day: {
        bgTop: "#F1F5F9", bgBottom: "#DCE5EE", accent: "#0D9488", secondary: "#F43F5E",
        warn: "#BE123C", text: "#0F172A", muted: "#475569", pillBg: "#DCFFFFFF", pillBorder: "#660F172A",
      },
      night: {
        bgTop: "#060910", bgBottom: "#0D1522", accent: "#2DD4BF", secondary: "#FB7185",
        warn: "#F87171", text: "#F1F5F9", muted: "#94A3B8", pillBg: "#CC0F172A", pillBorder: "#662DD4BF",
      },
    },
    driveModeTokens: {
      ECO: { accent: "#0D9488", pillBorder: "#660D9488" },
      SPORT: { accent: "#F43F5E", pillBorder: "#88F43F5E" },
      SNOW: { accent: "#38BDF8", pillBorder: "#6638BDF8" },
    },
    themeMode: {
      background: {
        type: "image",
        daySrc: "assets/s2_bg_zero_albino.jpg",
        nightSrc: "assets/s2_bg_zero_albino_night.jpg",
        parkVideoSrc: "assets/s2_park_zero_albino.mp4",
        scrimColor: "#00000000",
        blurAlbumArtFallback: false,
      },
      layers: [
        { id: "ed_rule_top", type: "svg_path", pathData: "M 530 288 L 780 288 M 1140 288 L 1390 288", strokeColor: "$text", strokeWidth: 1.5, alpha: 0.35 },
        { id: "ed_rule_bot", type: "svg_path", pathData: "M 640 462 L 1280 462", strokeColor: "$accent", strokeWidth: 2, alpha: 0.65 },
        { id: "ed_kicker", type: "text", bind: "UNIT-00 // {{vehicle.driveModeLabel}}", x: 786, y: 274, w: 348, h: 24, size: 15, font: "serif", color: "$accent", align: "center" },
        { id: "ed_clk", type: "clock", x: 650, y: 302, w: 620, h: 112, format: "HH:mm", size: 108, font: "serif", color: "$text", align: "center" },
        { id: "ed_date", type: "clock", x: 680, y: 416, w: 560, h: 34, format: "yyyy.MM.dd · EEEE", size: 21, color: "$muted", align: "center" },
        { id: "ed_wth", type: "text", bind: "{{weather.city}} · {{weather.phenomena}} · 湿度 {{weather.humidity}}% · 车内AQI {{vehicle.aqiIndoor}}", x: 610, y: 472, w: 700, h: 28, size: 17, color: "$muted", align: "center" },
        {
          id: "ed_music", type: "group", x: 580, y: 510, w: 760, h: 86,
          background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 43,
          when: { musicActive: true },
          children: [
            { id: "em_cov", type: "cover_art", x: 11, y: 11, w: 64, h: 64, radius: 32, spinWhenPlaying: true },
            { id: "em_tit", type: "text", bind: "{{music.title}} — {{music.artist}}", x: 92, y: 14, w: 530, h: 22, size: 16, color: "$accent", align: "left" },
            { id: "em_lyr", type: "lyric", x: 92, y: 36, w: 540, h: 40, size: 21, lines: 1, showTranslation: true, showTitleWhenNoLyric: true, color: "$text", highlightColor: "$secondary", align: "left" },
            { id: "em_eq", type: "spectrum", x: 646, y: 26, w: 92, h: 34, color: "#330D9488", highlightColor: "$accent" },
          ],
        },
        { id: "ed_idle", type: "text", bind: "续航 {{vehicle.rangeKm}} km  ·  胎压 {{vehicle.tireFL}} / {{vehicle.tireFR}} / {{vehicle.tireRL}} / {{vehicle.tireRR}} kPa", x: 580, y: 532, w: 760, h: 34, size: 18, color: "$muted", align: "center", when: { musicActive: false } },
        { id: "ed_g_rng_bg", type: "shape", x: 1436, y: 290, w: 184, h: 184, radius: 92, background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5 },
        { id: "ed_g_rng", type: "vehicle_gauge", x: 1446, y: 300, w: 164, h: 164, valueBind: "vehicle.rangeKm", min: 0, max: 800, strokeWidth: 7, size: 30, font: "serif", format: "KM", color: "#9964748B", highlightColor: "$accent", warnThreshold: 80, warnDirection: "below", warnColor: "$warn" },
        { id: "ed_p_tag", type: "text", bind: "PARK FILM", x: 1456, y: 482, w: 144, h: 28, size: 12, font: "serif", color: "$secondary", background: "$pillBg", borderColor: "$secondary", borderWidth: 1, radius: 14, align: "center" },
      ],
    },
    mapOverlayMode: {
      layers: [
        { id: "ov_lyr", type: "lyric", x: 560, y: 550, w: 700, h: 48, background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 24, size: 22, lines: 1, showTitleWhenNoLyric: true, color: "$text", highlightColor: "$accent", align: "center", when: { musicActive: true }, adjustWhen: { crossView: { x: 510, w: 660 } } },
      ],
    },
  },

  // 04 Scarlet Pulse — Velvet crimson studio spotlight + 8s park video + spectrum hall
  scarlet_pulse: {
    schema: "dim-theme/v1",
    id: "scarlet_pulse",
    name: "猩红脉冲",
    author: "Jimu Studio",
    version: "1.0.0",
    canvas: { width: CANVAS_W, height: CANVAS_H },
    capabilities: { supportsTheme: true, supportsMapOverlay: true },
    fonts: { blackit: "assets/font_black_italic.ttf" },
    tokens: {
      day: {
        bgTop: "#2A040A", bgBottom: "#0E0205", accent: "#FACC15", secondary: "#FB7185",
        warn: "#EF4444", text: "#FFF1F2", muted: "#FDA4AF", pillBg: "#CC160408", pillBorder: "#AAFACC15",
      },
      night: {
        bgTop: "#140205", bgBottom: "#060103", accent: "#EAB308", secondary: "#F43F5E",
        warn: "#F87171", text: "#FFE4E6", muted: "#D48391", pillBg: "#DD0C0204", pillBorder: "#77EAB308",
      },
    },
    driveModeTokens: {
      ECO: { accent: "#34D399", pillBorder: "#7734D399" },
      SPORT: { accent: "#FACC15", pillBorder: "#AAFACC15" },
      "SPORT+": { accent: "#EF4444", pillBorder: "#AAEF4444" },
    },
    themeMode: {
      background: {
        type: "image",
        daySrc: "assets/s2_bg_scarlet_pulse.jpg",
        nightSrc: "assets/s2_bg_scarlet_pulse_night.jpg",
        parkVideoSrc: "assets/s2_park_scarlet_pulse.mp4",
        scrimColor: "#14060103",
        blurAlbumArtFallback: false,
      },
      layers: [
        { id: "sp_top_bar", type: "svg_path", pathData: "M 540 284 L 1380 284", strokeColor: "$accent", strokeWidth: 2, alpha: 0.72 },
        { id: "sp_badge", type: "text", bind: "STUDIO NO.04", x: 1380, y: 120, w: 184, h: 30, size: 13, font: "blackit", color: "#140205", background: "$accent", radius: 4, align: "center" },
        { id: "sp_clk", type: "clock", x: 560, y: 294, w: 380, h: 108, format: "HH:mm", size: 96, font: "blackit", color: "$text", align: "left" },
        { id: "sp_dt", type: "clock", x: 960, y: 316, w: 410, h: 34, format: "MM.dd · EEEE", size: 22, color: "$accent", align: "right" },
        { id: "sp_stat", type: "text", bind: "{{vehicle.driveModeLabel}} · {{vehicle.gear}}档 · 车外 {{vehicle.tempAmbient}}℃ · 续航 {{vehicle.rangeKm}} km", x: 940, y: 356, w: 430, h: 28, size: 18, color: "$muted", align: "right" },
        { id: "sp_eq", type: "spectrum", x: 560, y: 412, w: 810, h: 46, color: "#33FFFFFF", highlightColor: "$accent", when: { musicActive: true } },
        {
          id: "sp_music", type: "group", x: 540, y: 472, w: 840, h: 122,
          background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 18,
          when: { musicActive: true },
          children: [
            { id: "sm_cov", type: "cover_art", x: 18, y: 17, w: 88, h: 88, radius: 44, spinWhenPlaying: true },
            { id: "sm_tit", type: "text", bind: "{{music.title}} · {{music.artist}}", x: 126, y: 14, w: 688, h: 24, size: 18, color: "$accent", align: "left" },
            { id: "sm_lyr", type: "lyric", x: 126, y: 40, w: 688, h: 68, size: 23, lines: 3, showTranslation: true, showTitleWhenNoLyric: true, color: "$text", highlightColor: "$accent", dimColor: "$muted", align: "left" },
          ],
        },
        { id: "sp_idle", type: "text", bind: "RPM {{vehicle.rpm}} · 油量 {{vehicle.fuelPct}}% · 胎压 {{vehicle.tireWarn}}", x: 540, y: 500, w: 840, h: 52, size: 22, color: "$text", background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 26, align: "center", when: { musicActive: false } },
        { id: "sp_rpm", type: "vehicle_gauge", x: 1430, y: 318, w: 176, h: 176, valueBind: "vehicle.rpm", min: 0, max: 7000, strokeWidth: 10, size: 34, font: "blackit", format: "RPM", color: "#99FACC15", highlightColor: "$secondary", warnThreshold: 5500, warnDirection: "above", warnColor: "$warn" },
      ],
    },
    mapOverlayMode: {
      layers: [
        { id: "ov_lyr", type: "lyric", x: 540, y: 548, w: 720, h: 48, background: "$pillBg", borderColor: "$accent", borderWidth: 1.5, radius: 24, size: 22, lines: 1, showTitleWhenNoLyric: true, color: "$text", highlightColor: "$accent", align: "center", when: { musicActive: true }, adjustWhen: { crossView: { x: 510, w: 660 } } },
      ],
    },
  },

  // 05 Lynk Volt 09 — Obsidian + electric volt-yellow chevron hybrid cockpit
  lynk_volt09: {
    schema: "dim-theme/v1",
    id: "lynk_volt09",
    name: "领锋电黄",
    author: "Jimu Studio",
    version: "1.0.0",
    canvas: { width: CANVAS_W, height: CANVAS_H },
    capabilities: { supportsTheme: true, supportsMapOverlay: true },
    fonts: { cond: "assets/font_cond.ttf" },
    tokens: {
      day: {
        bgTop: "#050607", bgBottom: "#020304", accent: "#FACC15", secondary: "#10B981",
        warn: "#EF4444", text: "#FFFFFF", muted: "#CBD5E1", pillBg: "#CC090B0E", pillBorder: "#99FACC15",
      },
      night: {
        bgTop: "#030405", bgBottom: "#010203", accent: "#EAB308", secondary: "#059669",
        warn: "#F87171", text: "#E2E8F0", muted: "#94A3B8", pillBg: "#DD060709", pillBorder: "#66EAB308",
      },
    },
    driveModeTokens: {
      PURE: { accent: "#10B981", pillBorder: "#9910B981" },
      ECO: { accent: "#22C55E", pillBorder: "#9922C55E" },
      HYBRID: { accent: "#FACC15", pillBorder: "#99FACC15" },
      POWER: { accent: "#F97316", pillBorder: "#AAF97316" },
      SPORT: { accent: "#EF4444", pillBorder: "#AAEF4444" },
    },
    themeMode: {
      background: { type: "image", daySrc: "assets/s2_bg_lynk_volt09.jpg", nightSrc: "assets/s2_bg_lynk_volt09_night.jpg", scrimColor: "#00000000", blurAlbumArtFallback: false },
      layers: [
        { id: "lv_top_wing", type: "svg_path", pathData: "M 516 286 L 690 286 M 1230 286 L 1690 286", strokeColor: "$accent", strokeWidth: 2, alpha: 0.72 },
        { id: "lv_tag", type: "text", bind: "LYNK // {{vehicle.driveModeLabel}}", x: 1356, y: 120, w: 230, h: 30, size: 15, font: "cond", color: "$accent", align: "right" },
        // Central heroic volt-yellow RPM dial
        { id: "lv_dial_bg", type: "shape", x: 786, y: 288, w: 348, h: 316, radius: 158, background: "#CC040507", borderColor: "$accent", borderWidth: 2 },
        { id: "lv_rpm", type: "vehicle_gauge", x: 804, y: 298, w: 312, h: 312, valueBind: "vehicle.rpm", min: 0, max: 7000, strokeWidth: 22, size: 58, font: "cond", format: "RPM", color: "#99FACC15", highlightColor: "$accent", warnThreshold: 5500, warnDirection: "above", warnColor: "$warn" },
        { id: "lv_gear", type: "text", bind: "{{vehicle.gear}}  ·  {{vehicle.speed}} km/h", x: 860, y: 546, w: 200, h: 28, size: 16, font: "cond", color: "$accent", align: "center" },
        // Left side dual energy readout card (PHEV/ICE safe)
        {
          id: "lv_energy", type: "group", x: 512, y: 316, w: 248, h: 258,
          background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 14,
          children: [
            { id: "le_hdr", type: "text", bind: "ENERGY MIX", x: 18, y: 14, w: 212, h: 22, size: 14, font: "cond", color: "$accent", align: "left" },
            { id: "le_ev", type: "text", bind: "纯电 {{vehicle.evPct}}%", x: 18, y: 46, w: 120, h: 24, size: 16, color: "$secondary", align: "left" },
            { id: "le_evr", type: "text", bind: "{{vehicle.rangeEvKm}} km", x: 138, y: 46, w: 92, h: 24, size: 16, font: "cond", color: "$text", align: "right" },
            { id: "le_evb", type: "progress", x: 18, y: 76, w: 212, h: 10, radius: 5, valueBind: "vehicle.evPct", min: 0, max: 100, color: "#3310B981", highlightColor: "$secondary", warnThreshold: 15, warnDirection: "below", warnColor: "$warn" },
            { id: "le_fu", type: "text", bind: "燃油 {{vehicle.fuelPct}}%", x: 18, y: 106, w: 120, h: 24, size: 16, color: "$accent", align: "left" },
            { id: "le_fur", type: "text", bind: "{{vehicle.rangeFuelKm}} km", x: 138, y: 106, w: 92, h: 24, size: 16, font: "cond", color: "$text", align: "right" },
            { id: "le_fub", type: "progress", x: 18, y: 136, w: 212, h: 10, radius: 5, valueBind: "vehicle.fuelPct", min: 0, max: 100, color: "#33FACC15", highlightColor: "$accent", warnThreshold: 15, warnDirection: "below", warnColor: "$warn" },
            { id: "le_tot", type: "text", bind: "综合续航 {{vehicle.rangeKm}} km", x: 18, y: 168, w: 212, h: 28, size: 18, color: "$text", align: "center" },
            { id: "le_chg", type: "text", bind: "⚡ 充电中 {{vehicle.chargeRate}} kW", x: 18, y: 208, w: 212, h: 32, size: 15, color: "#FFFFFF", background: "#FF059669", radius: 16, align: "center", when: { charging: true } },
            { id: "le_odo", type: "text", bind: "水温 {{vehicle.coolantTemp}}℃ · {{vehicle.tempAmbient}}℃", x: 18, y: 210, w: 212, h: 26, size: 14, color: "$muted", align: "center", when: { charging: false } },
          ],
        },
        // Right side album cover & track card (homage to 51841E3D)
        {
          id: "lv_media", type: "group", x: 1164, y: 316, w: 500, h: 166,
          background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 16,
          when: { musicActive: true },
          children: [
            { id: "lm_cov", type: "cover_art", x: 20, y: 21, w: 124, h: 124, radius: 16, spinWhenPlaying: true },
            { id: "lm_tit", type: "text", bind: "{{music.title}}", x: 164, y: 24, w: 314, h: 32, size: 24, color: "$text", align: "left" },
            { id: "lm_art", type: "text", bind: "{{music.artist}}", x: 164, y: 58, w: 314, h: 24, size: 17, color: "$accent", align: "left" },
            { id: "lm_lyr", type: "lyric", x: 164, y: 92, w: 314, h: 52, size: 20, lines: 2, showTranslation: false, showTitleWhenNoLyric: true, color: "$text", highlightColor: "$accent", dimColor: "$muted", align: "left" },
          ],
        },
        { id: "lv_clock_r", type: "clock", x: 1164, y: 498, w: 240, h: 74, format: "HH:mm", size: 54, font: "cond", color: "$text", background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 14, align: "center" },
        { id: "lv_tire_r", type: "text", bind: "胎压 {{vehicle.tireFL}}/{{vehicle.tireFR}}/{{vehicle.tireRL}}/{{vehicle.tireRR}}", x: 1420, y: 498, w: 244, h: 74, size: 15, font: "cond", color: "$muted", background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 14, align: "center" },
      ],
    },
    mapOverlayMode: {
      layers: [
        { id: "ov_c", type: "svg_path", pathData: "M 510 562 L 510 594 L 542 594 M 1260 562 L 1260 594 L 1228 594", strokeColor: "$accent", strokeWidth: 2.5 },
        { id: "ov_lyr", type: "lyric", x: 524, y: 544, w: 722, h: 48, background: "$pillBg", borderColor: "$accent", borderWidth: 1.5, radius: 24, size: 22, lines: 1, showTitleWhenNoLyric: true, color: "$text", highlightColor: "$accent", align: "center", when: { musicActive: true }, adjustWhen: { crossView: { x: 510, w: 660 } } },
      ],
    },
  },

  // 06 Honeycomb Hot — Dark gunmetal + ruby honeycomb + twin fuel/throttle dials + TPMS + TSR
  honeycomb_hot: {
    schema: "dim-theme/v1",
    id: "honeycomb_hot",
    name: "蜂巢赤钢",
    author: "Jimu Studio",
    version: "1.0.0",
    canvas: { width: CANVAS_W, height: CANVAS_H },
    capabilities: { supportsTheme: true, supportsMapOverlay: true },
    fonts: { cond: "assets/font_cond.ttf" },
    tokens: {
      day: {
        bgTop: "#0B0F17", bgBottom: "#06080D", accent: "#EF4444", secondary: "#E2E8F0",
        warn: "#DC2626", text: "#F8FAFC", muted: "#94A3B8", pillBg: "#CC0F131A", pillBorder: "#AAEF4444",
      },
      night: {
        bgTop: "#05070B", bgBottom: "#030407", accent: "#DC2626", secondary: "#CBD5E1",
        warn: "#F87171", text: "#E2E8F0", muted: "#64748B", pillBg: "#DD0A0D12", pillBorder: "#77DC2626",
      },
    },
    driveModeTokens: {
      ECO: { accent: "#22C55E", pillBorder: "#8822C55E" },
      SPORT: { accent: "#EF4444", pillBorder: "#AAEF4444" },
      "SPORT+": { accent: "#F97316", pillBorder: "#AAF97316" },
    },
    themeMode: {
      background: { type: "image", daySrc: "assets/s2_bg_honeycomb_hot.jpg", nightSrc: "assets/s2_bg_honeycomb_hot_night.jpg", scrimColor: "#00000000", blurAlbumArtFallback: false },
      layers: [
        { id: "hh_line", type: "svg_path", pathData: "M 516 290 L 760 290 M 1160 290 L 1404 290", strokeColor: "$accent", strokeWidth: 2, alpha: 0.78 },
        // Left mini dial: Avg fuel L/100km
        { id: "hh_fuel_bg", type: "shape", x: 520, y: 318, w: 196, h: 196, radius: 98, background: "$pillBg", borderColor: "$pillBorder", borderWidth: 2 },
        { id: "hh_fuel_g", type: "vehicle_gauge", x: 530, y: 328, w: 176, h: 176, valueBind: "vehicle.avgFuel", min: 0, max: 20, strokeWidth: 11, size: 36, font: "cond", format: "L/100", color: "#99CBD5E1", highlightColor: "$accent", warnThreshold: 14, warnDirection: "above", warnColor: "$warn" },
        // Center hero RPM dial
        { id: "hh_rpm_bg", type: "shape", x: 786, y: 294, w: 348, h: 298, radius: 149, background: "#CC0B0D12", borderColor: "$secondary", borderWidth: 2 },
        { id: "hh_rpm_g", type: "vehicle_gauge", x: 814, y: 302, w: 292, h: 292, valueBind: "vehicle.rpm", min: 0, max: 7000, strokeWidth: 18, size: 54, font: "cond", format: "RPM", color: "#99F87171", highlightColor: "$accent", warnThreshold: 5500, warnDirection: "above", warnColor: "$warn" },
        { id: "hh_spd_l", type: "text", bind: "{{vehicle.speed}} km/h · {{vehicle.gear}}", x: 850, y: 536, w: 220, h: 26, size: 17, font: "cond", color: "$secondary", align: "center" },
        // Right mini dial: Throttle %
        { id: "hh_thr_bg", type: "shape", x: 1204, y: 318, w: 196, h: 196, radius: 98, background: "$pillBg", borderColor: "$pillBorder", borderWidth: 2 },
        { id: "hh_thr_g", type: "vehicle_gauge", x: 1214, y: 328, w: 176, h: 176, valueBind: "vehicle.acceleratorPct", min: 0, max: 100, strokeWidth: 11, size: 36, font: "cond", format: "THR%", color: "#99CBD5E1", highlightColor: "$accent", warnThreshold: 90, warnDirection: "above", warnColor: "$warn" },
        // Pedal bars under flank dials
        { id: "hh_thr_bar", type: "progress", x: 1204, y: 534, w: 196, h: 12, radius: 6, valueBind: "vehicle.acceleratorPct", min: 0, max: 100, color: "#33FFFFFF", highlightColor: "#22C55E", warnColor: "$warn" },
        { id: "hh_brk_bar", type: "progress", x: 1204, y: 556, w: 196, h: 12, radius: 6, valueBind: "vehicle.brakePct", min: 0, max: 100, color: "#33FFFFFF", highlightColor: "$accent", warnColor: "$warn" },
        { id: "hh_rng_pill", type: "text", bind: "续航 {{vehicle.rangeKm}} km · 油温 {{vehicle.oilTemp}}℃", x: 514, y: 534, w: 212, h: 36, size: 14, color: "$muted", background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1, radius: 18, align: "center" },
        // Right wing TPMS + TSR card
        {
          id: "hh_tpms", type: "group", x: 1428, y: 308, w: 266, h: 268,
          background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 12,
          children: [
            { id: "ht_h", type: "text", bind: "TIRE / TSR", x: 14, y: 12, w: 150, h: 22, size: 14, font: "cond", color: "$accent", align: "left" },
            { id: "ht_tsr", type: "text", bind: "{{vehicle.speedLimit}}", x: 194, y: 8, w: 56, h: 56, size: 22, font: "cond", color: "#0F172A", background: "#FFFFFF", borderColor: "#EF4444", borderWidth: 4, radius: 28, align: "center", warnWhen: { speeding: true }, warnColor: "#DC2626" },
            { id: "ht_fl", type: "text", bind: "FL {{vehicle.tireFL}}", x: 14, y: 78, w: 112, h: 36, size: 22, font: "cond", color: "$text", align: "center" },
            { id: "ht_fr", type: "text", bind: "FR {{vehicle.tireFR}}", x: 140, y: 78, w: 112, h: 36, size: 22, font: "cond", color: "$text", align: "center" },
            { id: "ht_rl", type: "text", bind: "RL {{vehicle.tireRL}}", x: 14, y: 124, w: 112, h: 36, size: 22, font: "cond", color: "$text", align: "center" },
            { id: "ht_rr", type: "text", bind: "RR {{vehicle.tireRR}}", x: 140, y: 124, w: 112, h: 36, size: 22, font: "cond", color: "$text", align: "center" },
            { id: "ht_car", type: "shape", x: 108, y: 168, w: 50, h: 56, radius: 14, background: "#44334155", borderColor: "$secondary", borderWidth: 1.5 },
            { id: "ht_clt", type: "text", bind: "水温 {{vehicle.coolantTemp}}℃ · {{vehicle.tireWarn}}", x: 12, y: 232, w: 242, h: 24, size: 14, color: "$muted", warnColor: "$warn", warnWhen: { tireAlert: true }, align: "center" },
          ],
        },
        { id: "hh_lyr", type: "lyric", x: 1358, y: 124, w: 336, h: 42, background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1, radius: 21, size: 17, lines: 1, showTitleWhenNoLyric: true, color: "$text", highlightColor: "$accent", align: "center", when: { musicActive: true } },
      ],
    },
    mapOverlayMode: {
      layers: [
        { id: "ov_c", type: "svg_path", pathData: "M 510 562 L 510 592 L 540 592 M 1260 562 L 1260 592 L 1230 592", strokeColor: "$accent", strokeWidth: 2.5 },
        { id: "ov_lyr", type: "lyric", x: 522, y: 544, w: 726, h: 46, background: "$pillBg", borderColor: "$accent", borderWidth: 1.5, radius: 23, size: 22, lines: 1, showTitleWhenNoLyric: true, color: "$text", highlightColor: "$accent", align: "center", when: { musicActive: true }, adjustWhen: { crossView: { x: 510, w: 660 } } },
      ],
    },
  },

  // 07 Horizon Twin — Deep starfield + ice-cyan laser horizon + twin giant dials + center TPMS card
  horizon_twin: {
    schema: "dim-theme/v1",
    id: "horizon_twin",
    name: "冰蓝地平",
    author: "Jimu Studio",
    version: "1.0.0",
    canvas: { width: CANVAS_W, height: CANVAS_H },
    capabilities: { supportsTheme: true, supportsMapOverlay: true },
    fonts: { mono: "assets/font_mono.ttf" },
    tokens: {
      day: {
        bgTop: "#02060D", bgBottom: "#061A33", accent: "#38BDF8", secondary: "#7DD3FC",
        warn: "#F87171", text: "#F0F9FF", muted: "#93C5FD", pillBg: "#A6071A33", pillBorder: "#6638BDF8",
      },
      night: {
        bgTop: "#010409", bgBottom: "#030E1D", accent: "#0EA5E9", secondary: "#38BDF8",
        warn: "#EF4444", text: "#E0F2FE", muted: "#60A5FA", pillBg: "#CC040D1C", pillBorder: "#550EA5E9",
      },
    },
    driveModeTokens: {
      ECO: { accent: "#22D3EE", pillBorder: "#6622D3EE" },
      SPORT: { accent: "#FB7185", pillBorder: "#88FB7185" },
      SNOW: { accent: "#BAE6FD", pillBorder: "#88BAE6FD" },
    },
    themeMode: {
      background: { type: "image", daySrc: "assets/s2_bg_horizon_twin.jpg", nightSrc: "assets/s2_bg_horizon_twin_night.jpg", scrimColor: "#00000000", blurAlbumArtFallback: false },
      layers: [
        // Left symmetric giant dial: RPM + fuel bar underneath
        { id: "hz_l_bg", type: "shape", x: 510, y: 288, w: 280, h: 280, radius: 140, background: "#8005162B", borderColor: "$secondary", borderWidth: 2 },
        { id: "hz_l_g", type: "vehicle_gauge", x: 526, y: 304, w: 248, h: 248, valueBind: "vehicle.rpm", min: 0, max: 7000, strokeWidth: 10, size: 44, font: "mono", format: "RPM", color: "#997DD3FC", highlightColor: "$accent", warnThreshold: 5500, warnDirection: "above", warnColor: "$warn" },
        { id: "hz_fuel_b", type: "progress", x: 550, y: 582, w: 200, h: 8, radius: 4, valueBind: "vehicle.fuelPct", min: 0, max: 100, color: "#33FFFFFF", highlightColor: "$secondary", warnThreshold: 15, warnDirection: "below", warnColor: "$warn" },
        // Center vehicle status card (homage to A293DD5E)
        {
          id: "hz_center", type: "group", x: 824, y: 294, w: 272, h: 296,
          background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 18,
          children: [
            { id: "hc_hdr", type: "text", bind: "车辆状态", x: 16, y: 14, w: 240, h: 26, size: 19, color: "$text", align: "center" },
            { id: "hc_car", type: "shape", x: 100, y: 66, w: 72, h: 128, radius: 22, background: "#4438BDF8", borderColor: "$secondary", borderWidth: 2 },
            { id: "hc_fl", type: "text", bind: "{{vehicle.tireFL}}", x: 10, y: 78, w: 82, h: 32, size: 22, font: "mono", color: "$text", align: "center" },
            { id: "hc_fll", type: "text", bind: "kPa", x: 10, y: 108, w: 82, h: 18, size: 12, font: "mono", color: "$muted", align: "center" },
            { id: "hc_fr", type: "text", bind: "{{vehicle.tireFR}}", x: 180, y: 78, w: 82, h: 32, size: 22, font: "mono", color: "$text", align: "center" },
            { id: "hc_frl", type: "text", bind: "kPa", x: 180, y: 108, w: 82, h: 18, size: 12, font: "mono", color: "$muted", align: "center" },
            { id: "hc_rl", type: "text", bind: "{{vehicle.tireRL}}", x: 10, y: 146, w: 82, h: 32, size: 22, font: "mono", color: "$text", align: "center" },
            { id: "hc_rll", type: "text", bind: "kPa", x: 10, y: 176, w: 82, h: 18, size: 12, font: "mono", color: "$muted", align: "center" },
            { id: "hc_rr", type: "text", bind: "{{vehicle.tireRR}}", x: 180, y: 146, w: 82, h: 32, size: 22, font: "mono", color: "$text", align: "center" },
            { id: "hc_rrl", type: "text", bind: "kPa", x: 180, y: 176, w: 82, h: 18, size: 12, font: "mono", color: "$muted", align: "center" },
            { id: "hc_st", type: "text", bind: "水温 {{vehicle.coolantTemp}}℃ · 外温 {{vehicle.tempAmbient}}℃", x: 12, y: 222, w: 248, h: 24, size: 14, color: "$secondary", align: "center" },
            { id: "hc_tw", type: "text", bind: "胎压：{{vehicle.tireWarn}}", x: 12, y: 252, w: 248, h: 24, size: 14, color: "#4ADE80", warnColor: "$warn", warnWhen: { tireAlert: true }, align: "center" },
          ],
        },
        // Right symmetric giant dial: Range km + coolant bar underneath
        { id: "hz_r_bg", type: "shape", x: 1130, y: 288, w: 280, h: 280, radius: 140, background: "#8005162B", borderColor: "$secondary", borderWidth: 2 },
        { id: "hz_r_g", type: "vehicle_gauge", x: 1146, y: 304, w: 248, h: 248, valueBind: "vehicle.rangeKm", min: 0, max: 800, strokeWidth: 10, size: 44, font: "mono", format: "KM", color: "#997DD3FC", highlightColor: "$secondary", warnThreshold: 80, warnDirection: "below", warnColor: "$warn" },
        { id: "hz_clt_b", type: "progress", x: 1170, y: 582, w: 200, h: 8, radius: 4, valueBind: "vehicle.coolantTemp", min: 40, max: 125, color: "#33FFFFFF", highlightColor: "$accent", warnThreshold: 105, warnDirection: "above", warnColor: "$warn" },
        // Right wing minimalist clock & music pill
        { id: "hz_clk", type: "clock", x: 1456, y: 312, w: 230, h: 72, format: "HH:mm", size: 54, font: "mono", color: "$text", align: "center" },
        { id: "hz_dm", type: "text", bind: "{{vehicle.driveModeLabel}} · {{vehicle.gear}}", x: 1456, y: 390, w: 230, h: 28, size: 16, font: "mono", color: "$secondary", align: "center" },
        { id: "hz_lyr", type: "lyric", x: 1446, y: 444, w: 250, h: 92, background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1, radius: 14, size: 18, lines: 2, showTranslation: false, showTitleWhenNoLyric: true, color: "$text", highlightColor: "$accent", dimColor: "$muted", align: "center", when: { musicActive: true } },
      ],
    },
    mapOverlayMode: {
      layers: [
        { id: "ov_lyr", type: "lyric", x: 540, y: 550, w: 720, h: 46, background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 23, size: 22, lines: 1, showTitleWhenNoLyric: true, color: "$text", highlightColor: "$accent", align: "center", when: { musicActive: true }, adjustWhen: { crossView: { x: 510, w: 660 } } },
      ],
    },
  },

  // 08 Touge Drift — Midnight mountain pass + steering angle / G-force / redline RPM
  touge_drift: {
    schema: "dim-theme/v1",
    id: "touge_drift",
    name: "秋名夜驰",
    author: "Jimu Studio",
    version: "1.0.0",
    canvas: { width: CANVAS_W, height: CANVAS_H },
    capabilities: { supportsTheme: true, supportsMapOverlay: true },
    fonts: { blackit: "assets/font_black_italic.ttf" },
    tokens: {
      day: {
        bgTop: "#060B18", bgBottom: "#04060D", accent: "#F8FAFC", secondary: "#EF4444",
        warn: "#EF4444", text: "#F8FAFC", muted: "#94A3B8", pillBg: "#CC090E1A", pillBorder: "#77E2E8F0",
      },
      night: {
        bgTop: "#03050A", bgBottom: "#020306", accent: "#CBD5E1", secondary: "#DC2626",
        warn: "#F87171", text: "#E2E8F0", muted: "#64748B", pillBg: "#DD05070D", pillBorder: "#55CBD5E1",
      },
    },
    driveModeTokens: {
      ECO: { accent: "#60A5FA", pillBorder: "#6660A5FA" },
      SPORT: { accent: "#F8FAFC", pillBorder: "#88F8FAFC" },
      "SPORT+": { accent: "#EF4444", pillBorder: "#AAEF4444" },
    },
    themeMode: {
      background: { type: "image", daySrc: "assets/s2_bg_touge_drift.jpg", nightSrc: "assets/s2_bg_touge_drift_night.jpg", scrimColor: "#00000000", blurAlbumArtFallback: false },
      layers: [
        { id: "tg_bar_top", type: "svg_path", pathData: "M 516 290 L 620 290 L 642 280 L 1280 280 L 1302 290 L 1406 290", strokeColor: "$accent", strokeWidth: 2.5, alpha: 0.8 },
        { id: "tg_rpm_p", type: "progress", x: 520, y: 298, w: 880, h: 16, radius: 4, valueBind: "vehicle.rpm", min: 0, max: 7000, color: "#33FFFFFF", highlightColor: "$accent", warnThreshold: 5500, warnDirection: "above", warnColor: "$warn" },
        { id: "tg_clk", type: "clock", x: 520, y: 332, w: 300, h: 98, format: "HH:mm", size: 84, font: "blackit", color: "$text", align: "left" },
        { id: "tg_mode", type: "text", bind: "TOUGE // {{vehicle.driveModeLabel}} · {{vehicle.gear}}", x: 524, y: 432, w: 300, h: 28, size: 17, font: "blackit", color: "$secondary", align: "left" },
        // Center-right telemetry block (steering / accel G / pedals)
        {
          id: "tg_tlm", type: "group", x: 846, y: 332, w: 554, h: 138,
          background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 12,
          children: [
            { id: "tt_s_lbl", type: "text", bind: "方向盘转角", x: 20, y: 14, w: 140, h: 22, size: 14, color: "$muted", align: "center" },
            { id: "tt_s_val", type: "text", bind: "{{vehicle.steeringAngle}}°", x: 20, y: 40, w: 140, h: 48, size: 36, font: "blackit", color: "$text", align: "center" },
            { id: "tt_g_lbl", type: "text", bind: "纵向加速度", x: 184, y: 14, w: 140, h: 22, size: 14, color: "$muted", align: "center" },
            { id: "tt_g_val", type: "text", bind: "{{vehicle.accel}}", x: 184, y: 40, w: 140, h: 48, size: 36, font: "blackit", color: "$secondary", align: "center" },
            { id: "tt_th_l", type: "text", bind: "油门 {{vehicle.acceleratorPct}}%", x: 356, y: 20, w: 176, h: 20, size: 14, color: "$text", align: "left" },
            { id: "tt_th_b", type: "progress", x: 356, y: 46, w: 176, h: 10, radius: 5, valueBind: "vehicle.acceleratorPct", min: 0, max: 100, color: "#33FFFFFF", highlightColor: "#22C55E", warnColor: "$warn" },
            { id: "tt_bk_l", type: "text", bind: "刹车 {{vehicle.brakePct}}%", x: 356, y: 68, w: 176, h: 20, size: 14, color: "$text", align: "left" },
            { id: "tt_bk_b", type: "progress", x: 356, y: 94, w: 176, h: 10, radius: 5, valueBind: "vehicle.brakePct", min: 0, max: 100, color: "#33FFFFFF", highlightColor: "$secondary", warnColor: "$warn" },
            { id: "tt_oil", type: "text", bind: "油温 {{vehicle.oilTemp}}℃ · 续航 {{vehicle.rangeKm}} km", x: 20, y: 102, w: 304, h: 24, size: 14, color: "$muted", align: "left" },
          ],
        },
        {
          id: "tg_music", type: "group", x: 520, y: 488, w: 880, h: 98,
          background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 22,
          when: { musicActive: true },
          children: [
            { id: "tmg_cov", type: "cover_art", x: 16, y: 15, w: 68, h: 68, radius: 34, spinWhenPlaying: true },
            { id: "tmg_tit", type: "text", bind: "{{music.title}} — {{music.artist}}", x: 104, y: 14, w: 560, h: 24, size: 18, color: "$muted", align: "left" },
            { id: "tmg_lyr", type: "lyric", x: 104, y: 42, w: 590, h: 44, size: 23, lines: 2, showTranslation: true, showTitleWhenNoLyric: true, color: "$text", highlightColor: "$secondary", dimColor: "$muted", align: "left" },
            { id: "tmg_eq", type: "spectrum", x: 716, y: 30, w: 140, h: 38, color: "#33FFFFFF", highlightColor: "$secondary" },
          ],
        },
        { id: "tg_g_rpm_bg", type: "shape", x: 1446, y: 310, w: 212, h: 212, radius: 106, background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5 },
        { id: "tg_g_rpm", type: "vehicle_gauge", x: 1456, y: 320, w: 192, h: 192, valueBind: "vehicle.rpm", min: 0, max: 7000, strokeWidth: 14, size: 38, font: "blackit", format: "RPM", color: "#99CBD5E1", highlightColor: "$accent", warnThreshold: 5500, warnDirection: "above", warnColor: "$warn" },
      ],
    },
    mapOverlayMode: {
      layers: [
        { id: "ov_lyr", type: "lyric", x: 520, y: 548, w: 740, h: 46, background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 23, size: 22, lines: 1, showTitleWhenNoLyric: true, color: "$text", highlightColor: "$secondary", align: "center", when: { musicActive: true }, adjustWhen: { crossView: { x: 510, w: 660 } } },
      ],
    },
  },

  // 09 F1 Night Grid — Carbon weave + night-race neon + shift lights + live map radar window
  f1_night_grid: {
    schema: "dim-theme/v1",
    id: "f1_night_grid",
    name: "狮城夜赛",
    author: "Jimu Studio",
    version: "1.0.0",
    canvas: { width: CANVAS_W, height: CANVAS_H },
    capabilities: { supportsTheme: true, supportsMapOverlay: true },
    fonts: { mono: "assets/font_mono.ttf" },
    tokens: {
      day: {
        bgTop: "#090B10", bgBottom: "#050609", accent: "#22D3EE", secondary: "#EC4899",
        warn: "#FACC15", text: "#F8FAFC", muted: "#94A3B8", pillBg: "#CC0B0E16", pillBorder: "#8822D3EE",
      },
      night: {
        bgTop: "#040508", bgBottom: "#020304", accent: "#06B6D4", secondary: "#DB2777",
        warn: "#EAB308", text: "#E2E8F0", muted: "#64748B", pillBg: "#DD06080E", pillBorder: "#6606B6D4",
      },
    },
    driveModeTokens: {
      ECO: { accent: "#34D399", pillBorder: "#7734D399" },
      SPORT: { accent: "#22D3EE", pillBorder: "#8822D3EE" },
      "SPORT+": { accent: "#EC4899", pillBorder: "#AAEC4899" },
    },
    themeMode: {
      background: { type: "image", daySrc: "assets/s2_bg_f1_night_grid.jpg", nightSrc: "assets/s2_bg_f1_night_grid_night.jpg", scrimColor: "#00000000", blurAlbumArtFallback: false },
      layers: [
        // Shift light frame decoration above center map window (below C!)
        { id: "f1_shift_l", type: "svg_path", pathData: "M 518 286 L 598 286 M 1322 286 L 1402 286", strokeColor: "$secondary", strokeWidth: 3 },
        { id: "f1_shift_bar", type: "progress", x: 604, y: 280, w: 712, h: 12, radius: 6, valueBind: "vehicle.rpm", min: 0, max: 7000, color: "#33FFFFFF", highlightColor: "$accent", warnThreshold: 5500, warnDirection: "above", warnColor: "$secondary" },
        // Live AMap cutout radar window in center golden zone
        { id: "f1_map", type: "map", x: 516, y: 304, w: 580, h: 274, radius: 14, borderColor: "$accent", borderWidth: 2 },
        { id: "f1_map_ret", type: "svg_path", pathData: "M 506 326 L 506 296 L 536 296 M 1106 326 L 1106 296 L 1076 296 M 506 556 L 506 586 L 536 586 M 1106 556 L 1106 586 L 1076 586", strokeColor: "$secondary", strokeWidth: 2.5 },
        // Right telemetry stack (clears G & H)
        {
          id: "f1_tlm", type: "group", x: 1122, y: 304, w: 284, h: 274,
          background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 14,
          children: [
            { id: "ft_tag", type: "text", bind: "LIVE TELEMETRY", x: 14, y: 12, w: 256, h: 20, size: 12, font: "mono", color: "$accent", align: "left" },
            { id: "ft_g", type: "text", bind: "{{vehicle.gear}}", x: 18, y: 36, w: 80, h: 72, size: 58, font: "mono", color: "$secondary", align: "center" },
            { id: "ft_s", type: "text", bind: "{{vehicle.speed}}", x: 108, y: 40, w: 158, h: 52, size: 46, font: "mono", color: "$text", align: "right" },
            { id: "ft_su", type: "text", bind: "KM/H · {{vehicle.escMode}}", x: 108, y: 92, w: 158, h: 20, size: 12, font: "mono", color: "$muted", align: "right" },
            { id: "ft_th_l", type: "text", bind: "THR {{vehicle.acceleratorPct}}%", x: 16, y: 124, w: 120, h: 18, size: 12, font: "mono", color: "#4ADE80", align: "left" },
            { id: "ft_th", type: "progress", x: 16, y: 146, w: 252, h: 12, radius: 6, valueBind: "vehicle.acceleratorPct", min: 0, max: 100, color: "#33FFFFFF", highlightColor: "#22C55E", warnColor: "$warn" },
            { id: "ft_bk_l", type: "text", bind: "BRK {{vehicle.brakePct}}%", x: 16, y: 168, w: 120, h: 18, size: 12, font: "mono", color: "$secondary", align: "left" },
            { id: "ft_bk", type: "progress", x: 16, y: 190, w: 252, h: 12, radius: 6, valueBind: "vehicle.brakePct", min: 0, max: 100, color: "#33FFFFFF", highlightColor: "$secondary", warnColor: "$warn" },
            { id: "ft_cam", type: "text", bind: "电子眼 {{navi.cameraDistM}}m · 限速{{navi.cameraSpeed}}", x: 16, y: 222, w: 252, h: 36, size: 14, color: "#111827", background: "$warn", radius: 8, align: "center", when: { hasCamera: true } },
            { id: "ft_rng", type: "text", bind: "续航 {{vehicle.rangeKm}} km · 油温 {{vehicle.oilTemp}}℃", x: 16, y: 226, w: 252, h: 28, size: 14, color: "$muted", align: "center", when: { hasCamera: false } },
          ],
        },
        // Far right wing RPM + clock stack
        { id: "f1_wing_g_bg", type: "shape", x: 1434, y: 302, w: 202, h: 202, radius: 101, background: "#D9080B12", borderColor: "$pillBorder", borderWidth: 1.5 },
        { id: "f1_wing_g", type: "vehicle_gauge", x: 1444, y: 312, w: 182, h: 182, valueBind: "vehicle.rpm", min: 0, max: 7000, strokeWidth: 12, size: 32, font: "mono", format: "RPM", color: "#9967E8F9", highlightColor: "$accent", warnThreshold: 5500, warnDirection: "above", warnColor: "$secondary" },
        { id: "f1_clk", type: "clock", x: 1430, y: 506, w: 210, h: 48, format: "HH:mm:ss", size: 28, font: "mono", color: "$text", background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1, radius: 10, align: "center" },
        { id: "f1_lyr", type: "lyric", x: 516, y: 584, w: 580, h: 28, size: 17, lines: 1, showTitleWhenNoLyric: true, color: "$text", highlightColor: "$accent", align: "center", when: { musicActive: true } },
      ],
    },
    mapOverlayMode: {
      viewport: { x: 260, y: 108, w: 1400, h: 506, borderRadius: 0, dimScrim: 0.18 },
      layers: [
        { id: "ov_c1", type: "svg_path", pathData: "M 278 140 L 278 120 L 320 120 M 1642 140 L 1642 120 L 1600 120", strokeColor: "$accent", strokeWidth: 2.5 },
        { id: "ov_cam", type: "text", bind: "CAM {{navi.cameraDistM}}m // {{navi.cameraSpeed}}", x: 1352, y: 126, w: 274, h: 36, size: 14, font: "mono", color: "#111827", background: "$warn", radius: 6, align: "center", when: { hasCamera: true } },
        { id: "ov_lyr", type: "lyric", x: 520, y: 550, w: 720, h: 46, background: "$pillBg", borderColor: "$accent", borderWidth: 1.5, radius: 23, size: 22, lines: 1, showTitleWhenNoLyric: true, color: "$text", highlightColor: "$secondary", align: "center", when: { musicActive: true }, adjustWhen: { crossView: { x: 504, w: 660 } } },
      ],
    },
  },

  // 10 Mecha Sakura — Day/Night strong polarity flip + transparent RGBA petal overlay PNG
  mecha_sakura: {
    schema: "dim-theme/v1",
    id: "mecha_sakura",
    name: "樱岚机娘",
    author: "Jimu Studio",
    version: "1.0.0",
    canvas: { width: CANVAS_W, height: CANVAS_H },
    capabilities: { supportsTheme: true, supportsMapOverlay: true },
    tokens: {
      day: {
        bgTop: "#FFF1F5", bgBottom: "#DCEAF8", accent: "#DB2777", secondary: "#0284C7",
        warn: "#BE123C", text: "#1E293B", muted: "#475569", pillBg: "#E6FFF8FB", pillBorder: "#66DB2777",
      },
      night: {
        bgTop: "#0D0822", bgBottom: "#1B1036", accent: "#F472B6", secondary: "#67E8F9",
        warn: "#FB7185", text: "#FDF2F8", muted: "#C4B5FD", pillBg: "#CC120B2A", pillBorder: "#77F472B6",
      },
    },
    driveModeTokens: {
      ECO: { accent: "#0EA5E9", pillBorder: "#660EA5E9" },
      COMFORT: { accent: "#EC4899", pillBorder: "#66EC4899" },
      SPORT: { accent: "#E11D48", pillBorder: "#88E11D48" },
    },
    themeMode: {
      background: { type: "image", daySrc: "assets/s2_bg_mecha_sakura.jpg", nightSrc: "assets/s2_bg_mecha_sakura_night.jpg", scrimColor: "#00000000", blurAlbumArtFallback: false },
      layers: [
        // Transparent RGBA falling sakura petal overlay inside safe right-upper wing (0 zone hits)
        { id: "sk_petals_ov", type: "image", src: "assets/s2_overlay_sakura_petals.png", x: 1456, y: 118, w: 260, h: 140, alpha: 0.92 },
        { id: "sk_line", type: "svg_path", pathData: "M 530 286 L 1390 286", strokeColor: "$accent", strokeWidth: 1.5, alpha: 0.55 },
        // Left-upper compact weather/comfort pill (clears A/B/C/D/E/F)
        { id: "sk_wth", type: "text", bind: "{{weather.city}} · {{weather.phenomena}} {{vehicle.tempAmbient}}℃", x: 504, y: 124, w: 162, h: 32, size: 13, color: "$text", background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1, radius: 16, align: "center" },
        // Center clock & date
        { id: "sk_clk", type: "clock", x: 640, y: 294, w: 640, h: 108, format: "HH:mm", size: 98, color: "$text", align: "center" },
        { id: "sk_date", type: "clock", x: 640, y: 404, w: 640, h: 32, format: "M月d日 EEEE", size: 22, color: "$muted", align: "center" },
        { id: "sk_hvac", type: "text", bind: "空调 {{vehicle.hvacTempDriver}}℃ · {{vehicle.hvacFan}}档 {{vehicle.hvacCirc}} · 车内AQI {{vehicle.aqiIndoor}} · 湿度 {{weather.humidity}}%", x: 560, y: 444, w: 800, h: 30, size: 17, color: "$secondary", align: "center" },
        // Vinyl-style music card with 3-line lyric
        {
          id: "sk_music", type: "group", x: 540, y: 486, w: 840, h: 108,
          background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 28,
          when: { musicActive: true },
          children: [
            { id: "skm_cov", type: "cover_art", x: 16, y: 14, w: 80, h: 80, radius: 40, spinWhenPlaying: true },
            { id: "skm_tit", type: "text", bind: "{{music.title}} · {{music.artist}}", x: 114, y: 12, w: 560, h: 24, size: 18, color: "$accent", align: "left" },
            { id: "skm_lyr", type: "lyric", x: 114, y: 38, w: 580, h: 58, size: 21, lines: 3, showTranslation: true, showTitleWhenNoLyric: true, color: "$text", highlightColor: "$accent", dimColor: "$muted", align: "left" },
            { id: "skm_eq", type: "spectrum", x: 706, y: 36, w: 112, h: 36, color: "#33DB2777", highlightColor: "$accent" },
          ],
        },
        { id: "sk_idle", type: "text", bind: "续航 {{vehicle.rangeKm}} km · 驾驶模式 {{vehicle.driveModeLabel}} · 主通{{vehicle.seatVentDriver}}档", x: 560, y: 516, w: 800, h: 42, size: 20, color: "$muted", background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1, radius: 21, align: "center", when: { musicActive: false } },
        // Right wing lightweight range arc with frosted backing
        { id: "sk_g_rng_bg", type: "shape", x: 1446, y: 324, w: 196, h: 196, radius: 98, background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5 },
        { id: "sk_g_rng", type: "vehicle_gauge", x: 1456, y: 334, w: 176, h: 176, valueBind: "vehicle.rangeKm", min: 0, max: 800, strokeWidth: 9, size: 32, format: "KM", color: "#99DB2777", highlightColor: "$accent", warnThreshold: 80, warnDirection: "below", warnColor: "$warn" },
        { id: "sk_dm_b", type: "text", bind: "{{vehicle.driveModeLabel}} · {{vehicle.gear}}", x: 1456, y: 526, w: 176, h: 32, size: 16, color: "$text", background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1, radius: 16, align: "center" },
      ],
    },
    mapOverlayMode: {
      layers: [
        { id: "ov_lyr", type: "lyric", x: 540, y: 550, w: 720, h: 48, background: "$pillBg", borderColor: "$pillBorder", borderWidth: 1.5, radius: 24, size: 22, lines: 1, showTitleWhenNoLyric: true, color: "$text", highlightColor: "$accent", align: "center", when: { musicActive: true }, adjustWhen: { crossView: { x: 508, w: 660 } } },
      ],
    },
  },
};

export function createS2PresetByKey(key) {
  const m = SHOWCASE_S2_MODELS[key];
  return m ? clone(m) : null;
}

export function getS2PresetMeta(key) {
  return SHOWCASE_S2_META.find((p) => p.key === key) || null;
}

export function getAllS2Models() {
  return SHOWCASE_S2_META.map((meta) => ({ meta, model: clone(SHOWCASE_S2_MODELS[meta.key]) }));
}
