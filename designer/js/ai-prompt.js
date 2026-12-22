/**
 * 领克 820A 仪表 DIM 开放主题（dim-theme/v1）AI 设计提示词与规范速查。
 * 纯本机运行，不上传任何数据。
 */

export const AI_PROMPTS = {
  midjourney: `=== ① 领克 820A 仪表盘背景（1920×720 · 超宽 8:3）===
Futuristic digital car instrument cluster dashboard background, 1920x720 ultrawide, cyberpunk HUD dark theme, deep obsidian and midnight blue background with subtle neon cyan and amber glowing telemetry accents, center 50% open negative space for navigation map overlay and lyrics, crisp geometric grid lines on left and right gauges, high contrast, clean automotive UI design, ultra sharp, cinematic lighting, no text, no watermark, 8k resolution --ar 8:3

=== ② 竞技赛道模式仪表底图（SPORT / SPORT+）===
High performance automotive digital cockpit instrument cluster panel, carbon fiber texture backdrop, aggressive glowing crimson red accents, tachometer arcs on right side, speedometer layout on left side, center clear zone for head-up road view, dynamic motion styling, photorealistic in-car display UI, dark matte finish, no typography --ar 8:3

=== ③ 极简纯电 / 混动轻奢底图（ECO / PURE）===
Minimalist luxury electric vehicle digital dashboard interface, subtle emerald green and frosted silver glowing contours, clean dark metallic brushed background, spacious center viewport for ADAS and lane projection, calm ambient mood, vector HUD aesthetic, no text, no icons --ar 8:3`,

  chatgpt: `请按照领克 820A 仪表「dim-theme/v1」规范，帮我编写一个主题配置文件 dim-theme.json。

### 要求如下：
1. 基础规范：
   - 画布尺寸固定为 1920 × 720；
   - schema 版本为 "dim-theme/v1"；
   - 包含 id、title、author、description 等元信息。
2. 颜色 Tokens：
   - 配置 day（白天）与 night（夜晚）两套 tokens：accent, text, muted, pillBg, pillBorder；
   - 配置 driveModeTokens，支持 SPORT（红色系）、ECO（绿色系）、COMFORT（青色系）。
3. 高德投屏视口设置：
   - 开启 mapOverlayMode: { enabled: true, viewport: { x: 480, y: 180, width: 960, height: 480 }, overlayOpacity: 0.85 }。
4. 图层编排（至少包含以下图层）：
   - lyric（歌词组件）：居中，1~3 行排版；
   - clock（时钟）：显示 HH:mm；
   - vehicle_gauge（电量/燃油表弧形指示器）：带有 warnThreshold 和 warnColor；
   - text（车速/挡位动态文本）：绑定 \${speed} 和 \${gear} 变量。

请直接输出符合 RFC8259 规范的完整合法 JSON 代码块。`,

  claude: `你现在是领克汽车数字座舱 HMI 资深架构师。请为领克 05 / 01 / 02 等搭载 820A 车机平台的 12.3 英寸液晶仪表（1920×720，超宽比），设计一套完整的「dim-theme/v1」仪表主题全案：

## 1. 视觉设计与信息架构（1920×720）
- **左侧功能区（0..480px）**：车速（\${speed}）、限速、ADAS 巡航指示；
- **中央开窗区（480..1440px，高德投屏与主视区）**：
  - 未投屏时：展示多行动态歌词组件、专辑封面（柔焦暗底）、全屏多媒体视觉；
  - 高德投屏激活时（amapPresenting: true）：高德地图在此视口（如 x:480, y:180, w:960, h:480）内渲染，主题图层自动降低底图透明度或让位，保证导航路线高对比度；
- **右侧功能区（1440..1920px）**：挡位（\${gear}）、转速、电量/油量、行车电脑里程与能耗。

## 2. 安全门禁与动态响应
- **驻车视频安全门禁**：背景视频（parkVideoSrc）仅在 P 挡（gear == 'P'）且车速 ≤ 0.5 km/h 时播放，行车时自动切换为静态兜底壁纸；
- **告警阈值联动**：胎压低或电量低于 15% 时触发 warnThreshold，自动变更为安全警示色。

请详细输出：
1. 整体色盘规划（日/夜模式与驾驶模式联动）；
2. 图层树分层规划及坐标清单；
3. 对应的完整 dim-theme.json 配置示例。`,

  spec: `【领克 820A 仪表开放主题（dim-theme/v1）设计规范速查】

1. 画布与分辨率：
   - 画布尺寸：固定 1920 × 720 px（8:3 比例超宽屏）
   - 原车物理遮挡：四角与上边缘存在弧形塑料框遮挡，建议所有关键信息置于安全区内：x: 120 ~ 1800, y: 60 ~ 660。

2. 高德投屏视口（Map Viewport）：
   - 推荐开窗坐标：x: 480, y: 180, w: 960, h: 480（居中微调）
   - 状态机机制：投屏时（amapPresenting=true）展示地图并叠加主题遮罩；未投屏时完整展示主题壁纸。

3. 资源上限与限制（单包）：
   - dim-theme.json：≤ 256 KB
   - 单张贴图（PNG/JPG/WEBP）：≤ 8 MB
   - 自定义字体（TTF/OTF）：≤ 4 MB
   - 驻车循环视频（H.264 MP4）：≤ 24 MB
   - 最大图层数：128 层；最大容器（group）嵌套：4 层

4. 支持图层类型（12 种）：
   - lyric（歌词组件）、clock（时钟）、text（动态文本）、cover_art（专辑封面）
   - progress（进度条）、vehicle_gauge（车况弧表）、spectrum（音频频谱）
   - navi_arrow（导航箭头）、svg_path（矢量路径）、shape（圆角底框）、image（贴图）、group（容器）

5. 打包格式：
   - 独立仪表包：扩展名为 .xtz，内含 dim/dim-theme.json 与 dim/assets/
   - 车机引擎：com.uestcit.jimu.dimcast ≥ 1.3.0`
};

