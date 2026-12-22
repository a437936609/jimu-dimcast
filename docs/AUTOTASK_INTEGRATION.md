# 积木仪表投屏（`com.uestcit.jimu.dimcast`）× 积木快捷助手（`com.uestcit.jimu.autotask`）联动规范

`DimControlReceiver` 已在 `AndroidManifest.xml` 中导出（受平台签权限 `ecarx.oem.permission.OPENAPI_MEDIACENTER_PERMISSION` 保护；`jimu.autotask` 以 `android.uid.system` 运行且同为平台签，可直接通过 `send_intent` 广播动作联动）。

> Android 9 限制隐式广播抵达 manifest Receiver，因此**必须填写 `intentPackage = com.uestcit.jimu.dimcast`**。

## 1. 切换四态显示模式

- **动作类型**：`send_intent`（广播 `broadcast`）
- **Action**：`com.uestcit.jimu.dimcast.ACTION_SET_MODE`
- **Package**：`com.uestcit.jimu.dimcast`
- **Extras**（每行一个）：
  - `mode=THEME`（全屏我的主题）
  - `mode=MAP_OVERLAY`（高德地图 + 歌词胶囊叠层）
  - `mode=MAP_ONLY`（纯净高德地图，零叠层）
  - `mode=OFF`（完全关闭，交回原车仪表）

## 2. 切换指定主题

- **Action**：`com.uestcit.jimu.dimcast.ACTION_SET_THEME`
- **Package**：`com.uestcit.jimu.dimcast`
- **Extras**：
  - `themeId=cyber_hud`（也支持 `evaasuka02`、`default_minimal` 或任意已导入 `.dimtheme` / `.xtz` 内 `dim-theme.json` 的 `id`）

## 3. 切换「导航自动让位」

- **Action**：`com.uestcit.jimu.dimcast.ACTION_TOGGLE_YIELD`
- **Package**：`com.uestcit.jimu.dimcast`
- **Extras**（可选，不填则取反）：
  - `enabled=true` 或 `enabled=false`

## 4. 重新扫描外部主题目录

- **Action**：`com.uestcit.jimu.dimcast.ACTION_RELOAD_THEMES`
- **Package**：`com.uestcit.jimu.dimcast`
- 扫描范围：内置主题 + 应用私有目录 `files/themes` + `/sdcard/jimu-dim/themes/`（`.dimtheme` 与含 `dim/` 的 `.xtz`）。

## 5. 推荐自动化场景示例

- **上电/挂 P 档**：触发 `car.gear == P` → `ACTION_SET_MODE`（`mode=THEME`）+ `ACTION_SET_THEME`（`themeId=cyber_hud`）
- **挂 D 档开始通勤**：触发 `car.gear == D` → `ACTION_SET_MODE`（`mode=MAP_OVERLAY`）
- **夜间切换低亮度主题**：触发 `device.daynight == 2` → `ACTION_SET_THEME`（`themeId=default_minimal`）

> 引擎侧安全硬门禁：即使通过自动化强切到 `THEME`，只要 `speed > 0.5 km/h` 或 `gear != P`（含档位未知 fail-closed），`parkVideoSrc` 驻车 MP4 背景与旋转/频谱动画也会自动暂停并释放解码器。
