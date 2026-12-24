/**
 * AI 主题设计提示词与规范文件生成器（纯本机运行，不上传任何数据）。
 * 动态读取 slots.json / app-labels.json / pro-catalog.json，输出：
 * - 3 套可直接复制的 AI Prompt（全套策划 / 生图模板 / AI 编程助手）
 * - 可下载的 lynkco-theme-ai-guide.md 与 lynkco-theme-slots.json
 */
import { listProApps, buildLogicalSlots } from "./pro-rro.js?v=td202612r7";
import { DIM_LAYER_TYPES, DIM_LIMITS, DIM_TOKENS } from "./dim-schema.js?v=td202612r7";

export const AI_PROMPTS = {
  midjourney: `=== ① 领克 820A 仪表盘背景（1920×720 · 超宽 8:3）===
Futuristic digital car instrument cluster dashboard background, 1920x720 ultrawide, cyberpunk HUD dark theme, deep obsidian and midnight blue background with subtle neon cyan and amber glowing telemetry accents, center 50% open negative space for navigation map overlay and lyrics, crisp geometric grid lines on left and right gauges, high contrast, clean automotive UI design, ultra sharp, cinematic lighting, no text, no watermark, 8k resolution --ar 8:3

=== ② 竞技赛道模式仪表底图（SPORT / SPORT+）===
High performance automotive digital cockpit instrument cluster panel, carbon fiber texture backdrop, aggressive glowing crimson red accents, tachometer arcs on right side, speedometer layout on left side, center clear zone for head-up road view, dynamic motion styling, photorealistic in-car display UI, dark matte finish, no typography --ar 8:3

=== ③ 极简纯电 / 混动轻奢底图（ECO / PURE）===
Minimalist luxury electric vehicle digital dashboard interface, subtle emerald green and frosted silver glowing contours, clean dark metallic brushed background, spacious center viewport for ADAS and lane projection, calm ambient mood, vector HUD aesthetic, no text, no icons --ar 8:3`,

  chatgpt: `请按照领克 820A 仪表「dim-theme/v1」规范，帮我编写一个主题配置文件 dim-theme.json。

### 要求如下（字段必须严格匹配引擎）：
1. 基础元信息：
   - "schema": "dim-theme/v1"
   - "id": 仅限字母/数字/下划线/短横线（1–48 位）
   - "name": 主题显示名称，"author": 作者，"version": "1.0.0"
   - "canvas": { "width": 1920, "height": 720 }
2. 颜色 Tokens：
   - "tokens": { "day": { bgTop, bgBottom, accent, secondary, warn, text, muted, pillBg, pillBorder }, "night": { ... } }
   - "driveModeTokens": 支持 SPORT（红）、ECO（绿）、COMFORT（青）等覆盖 $accent / $secondary。
3. 模式结构：
   - "themeMode": { "background": { type, topColor, bottomColor, accentGlow, daySrc, nightSrc, parkVideoSrc, scrimColor, blurAlbumArtFallback }, "layers": [...] }
   - "mapOverlayMode": { "viewport": { x: 360, y: 0, w: 1200, h: 720, borderRadius: 24, dimScrim: 0.1 }, "layers": [...] }（默认全屏可省略 viewport）
4. 图层编排（图层统一使用 {{token}} 双花括号绑定，禁止 \${var} 语法）：
   - lyric（歌词组件）：居中，lines: 1..3，showTranslation: true/false
   - clock（时钟）：format: "HH:mm" 或 "M月d日 EEEE"
   - vehicle_gauge（车况弧表）：valueBind: "vehicle.fuelPct" / "vehicle.speed"，支持 warnThreshold / warnDirection / warnColor / warnWhen
   - text（动态文本）：bind: "{{vehicle.speed}} km/h · {{vehicle.gear}}档"
   - map（全屏主题态镂空透出高德导航窗口）

请直接输出符合 RFC8259 规范的完整合法 JSON 代码块。`,

  claude: `你现在是领克汽车数字座舱 HMI 资深架构师。请为领克 05 / 01 / 02 等搭载 820A 车机平台的 12.3 英寸液晶仪表（1920×720），设计一套完整的「dim-theme/v1」仪表主题全案：

## 1. 视觉设计与信息架构（1920×720）
- **左侧功能区（0..480px）**：车速（{{vehicle.speed}}）、限速（{{vehicle.speedLimit}}）、ADAS 状态；
- **中央开窗区（480..1440px，高德投屏与主视区）**：
  - 未投屏时：展示多行动态歌词（lyric）、专辑封面（cover_art）；
  - 全屏主题态需要透出地图时使用 "type": "map" 图层；叠层态可通过 mapOverlayMode.viewport ({ x, y, w, h, borderRadius, dimScrim }) 控制开窗裁剪与暗角遮罩；
- **右侧功能区（1440..1920px）**：挡位（{{vehicle.gear}}）、转速（{{vehicle.rpm}}）、油/电量（{{vehicle.fuelPct}}/{{vehicle.evPct}}）、行程能耗与天气（{{weather.phenomena}}）。

## 2. 安全门禁与动态响应
- **驻车视频安全门禁**：parkVideoSrc 仅在 THEME 模式、P 档且车速 ≤ 0.5 km/h（且信号新鲜）时播放，行车自动切回静态背景；
- **告警阈值联动**：支持 warnThreshold + warnDirection ("above"|"below") + warnColor 或 warnWhen 条件对象，已兼容 gauge / progress / text / borderColor。

请详细输出：
1. 整体色盘规划（tokens.day / tokens.night / driveModeTokens）；
2. 图层树分层规划及坐标清单（避开 A/H 实底区）；
3. 对应的完整 dim-theme.json 配置示例。`,

  spec: `【领克 820A 仪表开放主题（dim-theme/v1）设计规范速查】

1. 画布与分辨率：
   - 画布尺寸：固定 1920 × 720 px（8:3 比例超宽屏）
   - 原车物理遮挡：四角与上边缘存在弧形塑料框遮挡，建议关键信息置于安全区内：x: 120 ~ 1800, y: 60 ~ 660。

2. 高德投屏视口（mapOverlayMode.viewport）：
   - 可选对象：{ "x": 360, "y": 0, "w": 1200, "h": 720, "borderRadius": 24, "dimScrim": 0.1 }
   - 缺省/全屏时引擎自动使用最小包围盒（TightBounds）节省显存；设置裁剪或暗角后全窗绘制遮罩。

3. 资源上限与限制（单包）：
   - dim-theme.json：≤ 256 KB
   - 单张贴图（PNG/JPG/WEBP）：≤ 8 MB
   - 自定义字体（TTF/OTF）：≤ 4 MB
   - 驻车循环视频（H.264 MP4）：≤ 24 MB
   - 最大图层数：128 层；最大容器（group）嵌套：4 层

4. 支持图层类型（13 种）：
   - lyric（歌词）、clock（时钟）、text（动态文本）、cover_art（专辑封面）
   - progress（进度条）、vehicle_gauge（车况弧表）、spectrum（音频频谱）
   - navi_arrow（导航箭头）、map（导航地图镂空开窗）、svg_path（矢量路径）
   - shape（圆角底框）、image（贴图）、group（容器）

5. 打包格式与引擎版本：
   - 独立仪表包：扩展名为 .dimtheme（根 dim-theme.json）或 .xtz（dim/dim-theme.json）
   - 车机引擎：com.uestcit.jimu.dimcast ≥ 1.5.9（兼容 1.3.0+ 旧主题）`
};

/**
 * 收集 29 个桌面图标清单（包名 + 中文名）。
 * @param {object|null} slots
 * @param {Record<string,string>} appLabels
 */
function collectIconList(slots, appLabels) {
  const items = (slots && slots.iconSlots) || [];
  return items.map((entry) => {
    const file =
      typeof entry === "string"
        ? entry
        : String((entry && entry.file) || "");
    const pkg = file.replace(/\.png$/i, "");
    const zh =
      (entry && typeof entry === "object" && entry.titleZh) ||
      (appLabels && appLabels[pkg]) ||
      pkg;
    return {
      file,
      package: pkg,
      label: zh,
    };
  });
}

/**
 * 收集换皮 Pro 核心视觉槽位清单。
 * @param {object|null} slots
 * @param {Record<string,string>} appLabels
 * @param {object|null} proCatalog
 */
function collectProCoreSlots(slots, appLabels, proCatalog) {
  const apps = listProApps(slots, appLabels, {}, proCatalog);
  const out = [];
  for (const a of apps) {
    const rro = ((slots && slots.rro) || []).find(
      (r) => r.targetPackage === a.targetPackage
    );
    if (!rro) continue;
    const logical = buildLogicalSlots(rro, proCatalog);
    const core = logical.filter((d) => d.tier === "core");
    if (!core.length) continue;
    out.push({
      targetPackage: a.targetPackage,
      label: a.label,
      slots: core.map((d) => ({
        name: d.name,
        zh: d.zh || d.name,
        width: d.width || 0,
        height: d.height || 0,
        format: (d.format || "png").toUpperCase(),
        uiMode: d.uiMode || "default",
      })),
    });
  }
  return out;
}

/**
 * 生成 3 套 AI 提示词。
 * @param {{ title?:string, author?:string, slots?:object|null, appLabels?:Record<string,string>, proCatalog?:object|null }} ctx
 */
export function buildAiPrompts(ctx) {
  const themeName = String(ctx.title || "我的自定义主题").trim() || "我的自定义主题";
  const icons = collectIconList(ctx.slots, ctx.appLabels || {});
  const iconLines = icons
    .map((x, i) => `${i + 1}. \`${x.file}\`（${x.label}）`)
    .join("\n");

  const full = `你现在是领克车机（1920×1080 横屏 · 积木主题设计器）主题视觉总监。
请围绕主题「${themeName}」（风格关键词：请在此补充你的风格，例如：赛博朋克 / 二次元清新 / 极简机甲 / 复古胶片）输出一整套可直接落地到「积木主题设计器」的视觉方案与素材规划：

## 1. 桌面壁纸规范（1920×1080，16:9）
- 输出 1 组详细的壁纸构图方案与中英文生图提示词。
- **构图避让原则（非常重要）**：首页第 1 页有 3 列大卡片，底部有 136px 固定 Dock 空调条；视觉主体请放在画面**右侧 1/3 区域**，底部 12% 保持干净留白，方便第 2 页空桌面完整展示。
- 给出推荐的「日间白蒙版强度（0–100）」建议值（深色高对比或极简浅色建议 0–5，高饱和画面建议 10–20）。

## 2. Dock 底栏日/夜配色（Android #AARRGGBB 格式）
请分别给出「白天（notnight）」与「夜晚（night）」两组配色（可直接粘贴进设计器第 4 步）：
- \`navibar_bg\`（底栏背景，例如夜晚常用半透黑 \`#80000000\` 或主题深色半透）
- \`color_panel_bg\`（更换面板主体背景）
- \`color_panel_dim\`（顶部半透压暗条）

## 3. 桌面图标风格与 29 个图标清单（144×144 PNG，日/夜双套）
请定义一套统一的图标底板、边框质感与图形语言，并覆盖以下全部 ${icons.length} 个应用图标：
${iconLines}

## 4. 换皮 Pro 卡片底图规范（PNG，必须保留文字可读性内衬）
- **1×2 大卡片底图（610×830）**：为多媒体、导航、天气、日程、爱车、AQI、会员、车辆的 1×2 卡片分别或按统一风格设计底图，要求顶部与底部留出柔和深/浅内衬保证文字清晰可读。
- **1×1 小卡片底图（610×415）**：设计对应横版小卡底图。
- **多媒体默认封面（610×610）**：1 张正方形主题专辑封面图（\`dcy_cover_image\`）。

## 5. 仪表 DIM 开放主题规范（1920×720 · \`dim-theme/v1\`）
- 如需同步配套仪表主题，可设计 **1920×720** 日/夜背景图（避开弧形 A–H 原车遮挡区，主视区居中偏下 \`x:480..1440, y:290..595\`），并给出 \`tokens.day\` / \`tokens.night\`（\`accent\` / \`text\` / \`muted\` / \`pillBg\` / \`pillBorder\`）配色。
- 支持独立导出 \`.dimtheme\` 或内嵌到 \`.xtz\` 的 \`dim/\` 目录（由「仪表 DIM 编辑器」可视化微调并导出）。`;

  const image = `=== ① 车机壁纸（16:9 · 1920×1080）===
Automotive infotainment wallpaper for "${themeName}", 16:9 widescreen 1920x1080, main focal subject positioned on the right third of the frame, clean calm negative space on the left two-thirds for dashboard widget cards, bottom 12% clean dark/soft gradient for dock bar readability, ultra crisp, cohesive lighting, no text, no watermark --ar 16:9

=== ② 1×2 竖版卡片底图（610×830）===
Car UI widget card background in "${themeName}" style, vertical portrait 610x830, subtle decorative illustration near the middle-right edge, soft dark translucent inner scrim at top and bottom for high white text legibility, clean glassmorphism / matte border, minimal noise, no text, no icons --ar 61:83

=== ③ 1×1 横版卡片底图（610×415）===
Car UI compact widget card background in "${themeName}" style, horizontal 610x415, matching the 1x2 card aesthetic, subtle accent graphic on the right side, clean readable space on the left for temperature and date text, no text, no numbers --ar 61:41

=== ④ 144×144 车机桌面图标 ===
Single flat-modern automotive app icon for [应用名称], "${themeName}" theme style, centered clean glyph inside rounded-square icon tile, consistent lighting and stroke weight, high contrast for in-car glancing, 144x144 PNG, clean edges, no text --ar 1:1`;

  const agent = `请在当前工作区帮我制作一套领克车机主题「${themeName}」，并遵守以下工程与打包规范（适用于积木主题设计器 jimu.uestcit.com/theme-designer）：

1. **壁纸**：生成精确 \`1920×1080\` 的 \`default_wallpaper.jpg\`（JPEG 质量 95），主体偏右 1/3、底部 12% 留净；如需视频壁纸则用 H.264 MP4（≤1080p、≤15MB、≤30s、建议 30fps）+ 同步海报图。
2. **桌面图标（${icons.length} 个，144×144 PNG，日/夜双套）**：
   - 白天（车机 \`is_night=2\`）写入 \`icons_light\`；夜晚（\`is_night=1\`）写入 \`icons\`，**切勿写反**。
   - **高发防漏坑**：原厂 \`icons_nobackground\` 中 \`com.ecarx.hmi.png\`（HiCar 蓝底）、\`com.ecarx.qq.tool.png\`（QQ音乐助手蓝底）、\`com.ecarx.multimedia.png\`（多媒体黑底）自带不透明纯色方形底。套统一底板前必须按四角像素做 RGB 色距抠图去底，生成后抽检这 3 张确认无残留方框。
3. **Dock 底栏配色**：配置日/夜两套 Android \`#AARRGGBB\`（\`navibar_bg\` / \`color_panel_bg\` / \`color_panel_dim\`），写入 \`com.ecarx.systemui.plugin\` 旁包。
4. **换皮 Pro 卡片底图**：
   - 1×2 大卡片底图：精确 \`610×830\` PNG；
   - 1×1 小卡片底图：精确 \`610×415\` PNG；
   - 多媒体封面：\`dcy_cover_image.png\`（\`610×610\`）、\`music1x1_cover.png\`（\`280×280\`）；
   - 同名多语言路径（默认 / \`zh-rCN\` / \`en\`）必须同步写入，避免中文车机命中未替换路径。
5. **输出方式**：可直接把生成的壁纸、图标、卡片底图导入积木主题设计器组包，或使用设计器同源 \`xtz-export.js\` + \`rro-resign.js\`（AOSP 平台签名）直接打出 \`{themeCode}.xtz\`。
6. **仪表 DIM 开放主题（可选 · \`dim-theme/v1\` · \`dimcast ≥1.5.9\`）**：
   - 双格式：独立 \`.dimtheme\`（根 \`dim-theme.json\` + \`assets/*\`）或内嵌 \`.xtz\` 的 \`dim/\` 目录（\`dim/dim-theme.json\` + \`dim/assets/*\`）。
   - 画布固定 \`1920×720\`，避开弧形 A–H 实底区（参考 \`data/dim-geometry.json\`）；支持 ${DIM_LAYER_TYPES.length} 类图层：${DIM_LAYER_TYPES.map((t) => `\`${t.type}\``).join("/") }。
   - 支持 \`driveModeTokens\`（驾驶模式联动色）、\`fonts\`（\`.ttf/.otf\` ≤4MB）、\`blurAlbumArtFallback\`（封面柔焦暗底）、多行/译文歌词（\`lines: 1..3\`）、阈值/条件告警色（\`warnThreshold/warnWhen/warnColor\`）。
   - 驻车循环视频 \`background.parkVideoSrc\`（\`.mp4\` ≤24 MB）受引擎安全门禁强制保护，仅 \`THEME && gear=="P" && speed<=0.5\` 播放。
   - 打包后可用 \`uestcit-dimcast/scripts/verify-dim-theme.py\` 或设计器内置「3 视角预览 & 自检」校验。`;

  return { full, image, agent };
}

/**
 * 生成可下载的 Markdown 完整规范文档（lynkco-theme-ai-guide.md）。
 */
export function buildAiGuideMarkdown(ctx) {
  const themeName = String(ctx.title || "我的自定义主题").trim() || "我的自定义主题";
  const icons = collectIconList(ctx.slots, ctx.appLabels || {});
  const proApps = collectProCoreSlots(
    ctx.slots,
    ctx.appLabels || {},
    ctx.proCatalog
  );

  const iconTable = [
    "| 序号 | 文件名（包名） | 应用中文名 | 规格 | 注意事项 |",
    "|---:|---|---|---|---|",
    ...icons.map((x, idx) => {
      const warn =
        x.file === "com.ecarx.hmi.png" ||
        x.file === "com.ecarx.qq.tool.png" ||
        x.file === "com.ecarx.multimedia.png"
          ? "原厂自带不透明纯色方底，套底板前须先抠图去底"
          : "透明前景";
      return `| ${idx + 1} | \`${x.file}\` | ${x.label} | 144×144 PNG | ${warn} |`;
    }),
  ].join("\n");

  const proSections = proApps
    .map((app) => {
      const rows = app.slots
        .map(
          (s) =>
            `| \`${s.name}\` | ${s.zh} | ${s.width && s.height ? `${s.width}×${s.height}` : "自适应"} | ${s.format} | ${s.uiMode === "night" ? "仅夜晚" : "日夜共用"} |`
        )
        .join("\n");
      return `### ${app.label}（\`${app.targetPackage}\`）\n\n| 资源名 | 中文说明 | 精确尺寸 | 格式 | 日夜 |\n|---|---|---|---|---|\n${rows}`;
    })
    .join("\n\n");

  return `# 领克车机主题 AI 设计规范（${themeName}）

> 适用工具：积木主题设计器（1920×1080 领克车机 \`.xtz\` 主题包）  
> 用法：直接把本文件作为附件/上下文发给 ChatGPT、Gemini、Claude、Cursor 等 AI 工具，即可让 AI 严格按车机规格生成整套素材或配色。

---

## 1. 桌面壁纸（1920×1080）

- **静态壁纸**：\`1920×1080\`（16:9），推荐 JPG/PNG。
- **视频壁纸（可选）**：MP4（H.264、≤1920×1080、≤15MB、≤30s、建议 30fps）。
- **构图避让**：首页第 1 页有 3 列大卡片，底部有 **136px 固定 Dock 空调条**；主体建议放**右侧 1/3**，底部 12% 留净。
- **日间白蒙版**：滑杆 0–100（默认 0 关；高饱和图可设 10–20）。

---

## 2. Dock 底栏配色（Android \`#AARRGGBB\`）

| 字段 | 含义 | 经典白天参考 | 经典夜晚参考 |
|---|---|---|---|
| \`navibar_bg\` | 底栏背景 | \`#fff8f8f8\` | \`#80000000\` |
| \`color_panel_bg\` | 更换面板主体背景 | \`#ffe8e8e8\` | \`#ff0e0e0e\` |
| \`color_panel_dim\` | 顶部半透压暗条 | \`#99bbbbbb\` | \`#99bbbbbb\` |

---

## 3. 桌面图标清单（共 ${icons.length} 个 · 144×144 PNG · 日/夜双套）

- 白天（\`is_night=2\`）对应 \`icons_light\`；夜晚（\`is_night=1\`）对应 \`icons\`。

${iconTable}

---

## 4. 换皮 Pro 核心卡片资源精确尺寸

> 出图建议：大卡底图统一为 \`610×830\` PNG，小卡底图统一为 \`610×415\` PNG，多媒体默认封面为 \`610×610\` PNG；选择器预览图按各应用对应尺寸出图即可。

${proSections}

---

## 5. 仪表 DIM 开放主题（\`dim-theme/v1\` · 1920×720 · \`dimcast ≥1.6.0\`）

- **双格式**：独立 \`.dimtheme\`（根 \`dim-theme.json\` + \`assets/*\`）或内嵌 \`.xtz\` 的 \`dim/\` 目录（\`dim/dim-theme.json\` + \`dim/assets/*\`）。
- **体积与安全上限**：\`dim-theme.json\` ≤ ${DIM_LIMITS.maxJsonBytes / 1024} KB；图片 ≤ ${DIM_LIMITS.maxImageBytes / 1048576} MB；字体（TTF/OTF）≤ ${DIM_LIMITS.maxFontBytes / 1048576} MB；驻车循环视频（MP4）≤ ${DIM_LIMITS.maxVideoBytes / 1048576} MB；严禁 \`..\` 与绝对路径。
- **弧形安全区**：主视区建议 \`x: 480..1440, y: 290..595\`（A/H 为实底遮挡，B–G 为半透/文字参考，具体路径与 8 细节子区见 \`data/dim-geometry.json\`）。
- **支持图层（${DIM_LAYER_TYPES.length} 类）**：${DIM_LAYER_TYPES.map((t) => `\`${t.type}\`（${t.label}）`).join(" / ")}。
- **推荐可用变量（共 ${DIM_TOKENS.filter((t) => t.dcy11Supported !== false).length} 个 \`{{token}}\`，820A 实车核实或 PHEV 兼容）**：${DIM_TOKENS.filter((t) => t.dcy11Supported !== false).map((t) => `\`${t.key}\`${t.numeric ? "*" : ""}`).join("、")}（带 \`*\` 可作 \`valueBind\`）。
- **禁止默认绑定 · 820A（DCY11-753）无源/假桩/恒0 变量（共 ${DIM_TOKENS.filter((t) => t.dcy11Supported === false).length} 个）**：${DIM_TOKENS.filter((t) => t.dcy11Supported === false).map((t) => `\`${t.key}\``).join("、")}——实车上已过滤为空/\`NaN\` 或恒 \`0\`，**切勿作为核心表盘、进度条或封面主打数据**。
- **820A（DCY11-753）实车单位与可用性**：\`tripDistKm\` 已由米换算为 km，\`tripDurationSec\` 已由毫秒换算为秒，\`tripFuel\`/\`tripEle\` 为本次总升数 \`L\`/总 \`kWh\`（非百公里均耗）；设计主题须确保缺省时不留悬空分隔符；\`ignitionState\` 的 \`行驶\` 来自 \`USAGE_MODE_STATUS=13\`，静止挂 P 就绪态亦如此。
- **安全硬门禁**：\`parkVideoSrc\` 与旋转/频谱动画仅在 P 档静止（\`speed ≤ 0.5 km/h\`）下运行。
`;
}

/**
 * 生成可下载的机器可读 JSON 清单（lynkco-theme-slots.json）。
 */
export function buildAiSlotsManifest(ctx) {
  return JSON.stringify(
    {
      schema: "lynkco-theme-ai-manifest/v1",
      themeTitle: String(ctx.title || "我的自定义主题").trim(),
      canvas: { width: 1920, height: 1080, dockHeight: 136 },
      wallpaper: {
        width: 1920,
        height: 1080,
        safeSubjectRegion: "right 1/3, bottom 12% clear",
        videoLimits: { codec: "H.264", maxWidth: 1920, maxHeight: 1080, maxMB: 15, maxSec: 30 },
      },
      dockColors: {
        format: "#AARRGGBB",
        keys: ["navibar_bg", "color_panel_bg", "color_panel_dim"],
      },
      icons: {
        size: 144,
        format: "PNG",
        modes: ["day -> icons_light", "night -> icons"],
        opaqueBgFixRequired: [
          "com.ecarx.hmi.png",
          "com.ecarx.qq.tool.png",
          "com.ecarx.multimedia.png",
        ],
        slots: collectIconList(ctx.slots, ctx.appLabels || {}),
      },
      proBulkPresets: (ctx.proCatalog && ctx.proCatalog.bulkTargets) || {},
      proCoreApps: collectProCoreSlots(
        ctx.slots,
        ctx.appLabels || {},
        ctx.proCatalog
      ),
      dimCluster: {
        schema: "dim-theme/v1",
        minEngine: "com.uestcit.jimu.dimcast >= 1.6.0 (backward compat 1.3.0+)",
        canvas: { width: 1920, height: 720, recommendedCenter: [480, 290, 960, 305] },
        formats: [".dimtheme (root dim-theme.json)", ".xtz (dim/dim-theme.json)"],
        limits: {
          jsonKB: DIM_LIMITS.maxJsonBytes / 1024,
          imageMB: DIM_LIMITS.maxImageBytes / 1048576,
          fontMB: DIM_LIMITS.maxFontBytes / 1048576,
          parkVideoMB: DIM_LIMITS.maxVideoBytes / 1048576,
          maxGroupDepth: DIM_LIMITS.maxGroupDepth,
        },
        layerTypes: DIM_LAYER_TYPES.map((t) => t.type),
        tripUnits: {
          tripDistKm: "km (converted from meters)",
          tripDurationSec: "s (converted from ms)",
          tripFuel: "L (total trip liters, not L/100km)",
          tripEle: "kWh (total trip kWh, not kWh/100km)",
        },
        tokens: DIM_TOKENS.map((t) => ({
          key: t.key,
          group: t.group,
          numeric: t.numeric,
          powertrain: t.powertrain,
          dcy11Supported: t.dcy11Supported !== false,
        })),
        parkVideoSafetyGate: "THEME && gear == 'P' && speed <= 0.5 km/h",
        validator: "uestcit-dimcast/scripts/verify-dim-theme.py",
      },
    },
    null,
    2
  );
}
