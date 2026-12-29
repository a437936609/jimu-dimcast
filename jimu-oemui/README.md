# jimu.oemui（零依赖领克原车 UI 与弹窗共享库）

跨自研车机工程复用的 **纯 Android Framework** Library（模块名 `:jimu-oemui`，包名 `com.uestcit.jimu.oemui`）：

- **零外部依赖**（不依赖 AndroidX / support-v4 / Material），适配 `minSdk 26 / targetSdk 28`，包体增量极小；
- **原厂昼夜机制**：`values/` 默认夜间（防冷启刺眼白闪）+ `values-notnight/` 日间覆盖；
- **1:1 对齐领克 820A（753）原厂规范**（详见 `docs/LYNKCO_OEM_UI_DESIGN_SPEC.md`）：
  - `OemDialog`：复刻 `ecarx.tip` TipC2（`750dp` 标准 / `940dp` 宽版、`6dp` 圆角、夜 `#272727` / 日 `#FFFFFF`、`264×72dp` 按钮）；
  - `OemToast`：原车反色大字 Toast（`35sp`、圆角 `9dp`、距底 `76dp` 避让空调 Dock）；
  - `OemPalette`：按 `Context` 动态解析日夜色板与尺寸；
  - `OemUiFactory`：`192dp` 左侧导航栏项、原车卡片、领克开关（`100×46dp`）、原车滑块 + 步进按钮、分段选择器与遥测瓦片。
