# 积木仪表投屏与主题融合四件套发布前核对与回滚清单

> **当前状态**：已同步到本地暂存目录 `jimu-desktop-website/public/ihu-ota/`（`latest.json`）及 `jimu-desktop-website/public/download/`（积木音乐 `3.8.2` 已 Ed25519 重签 `jimu-music-latest.json`），`validate-official-skills.mjs` 离线校验 **32/32 通过**。**生产权威仍为 MySQL + OSS（`https://jimu.uestcit.com/admin/`），待实车复测完第 3 节清单后再上传生产并上架技能模板。** 所有 APK 均使用 AOSP `platform.jks` 签名（SHA-256 `C8A2E9BCCF597C2FB6DC66BEE293FC13F2FC47EC77BC6B2B0D52C11F51192AB8`）。

## 1. 待发布产物一览

| 组件 | 包名 | 版本 | versionCode | UID / 权限边界 | 实车验证状态 |
|---|---|---|---|---|---|
| 仪表投屏引擎 | `com.uestcit.jimu.dimcast` | `1.2.6` | `126` | 普通 UID；无桌面 `LAUNCHER` 图标、无 `system`、无 `INTERNET`、无 `INSTALL_PACKAGES` | `1.0.6` 已实车全链路验证；`1.2.6`（命名空间防撞名 `sourceKey` + 独立 `overlayThemeId` 叠层混搭 + 精简设置页 + 实时状态同步）已通过单测与模拟器验证，**待重连车机补测** |
| 主题商店（统一入口 + 薄钩子） | `com.ecarx.thememanager` | `V2026-12-20_dimhub7` | `619` | `android.uid.system`（3.40 MB，原厂 5.28 MB 的 64.3%） | 已模拟器验证第 5 个「仪表」Tab、**详情页 3 视角预览 + A–H 弧形安全区**、**双主题命名空间混搭 / 叠层混搭 / 全局锁定 / 级联删除**及冷唤醒 `dimcast`，**待重连车机补测** |
| 积木音乐（通用歌词发现） | `com.uestcit.jimu.music` | `3.8.2` | `382` | 普通 UID；无 `system`、无 `INSTALL_PACKAGES` | 已实车验证动态发现与卡拉 OK 歌词推送 |
| 导航服务（租约薄钩子） | `ecarx.naviservice` | `V2026-12-20_e2c135c` | `1146` | 系统组件（2.35 MB，原厂 18.66 MB 的 12.6%） | 已实车验证 `dim.STATE` 广播与 6s `dim.OWNERSHIP` 租约 |

## 2. 依赖与兼容关系

- `com.uestcit.jimu.dimcast` 独立运行于普通应用 UID，不修改高德 APK 或 `libInstrumentPannelLarge.so`，亦不与 `thememanager` 合并进程。
- `com.ecarx.thememanager` 通过 `DimThemeHelper` 薄钩子按命名空间解包 `.xtz` 内的 `dim/` 到 `/storage/emulated/0/jimu-dim/themes/xtz_<tag8>_<dimId>.dimtheme`（附 `.meta` 记录来源），避免覆盖或撞名遮蔽内置主题，并发送含 `FLAG_INCLUDE_STOPPED_PACKAGES` 的显式 `ACTION_SYNC_XTZ_DIM`（冷装无桌面图标亦可直接唤醒 `dimcast`）。应用不含 `dim/dim-theme.json` 的普通 `.xtz` 时保留当前仪表主题不变；删除来源 `.xtz` 时自动级联清理派生包并安全回退。
- 未升级 `jimu-music-only` 时，`dimcast` 仍可通过标准 `MediaSession`/`NotificationListenerService` 读取任意播放器元数据。
- 未升级 `ecarx.naviservice` 时，`dimcast` 仍可在 `THEME`/`MAP_OVERLAY` 手动工作；但缺少自动导航让位（`autoYieldOnNavi`）与多主租约保护。
- 推荐 `jimu.autotask` 官方模板：`com.jimu.dim-park-theme`、`com.jimu.dim-drive-overlay`、`com.jimu.dim-night-theme`（需 `dimcast` 已装且显式指定 `intentPackage=com.uestcit.jimu.dimcast`）。

## 3. 下次上车必测清单（`dimcast 1.2.6` + `thememanager V2026-12-20_dimhub7`）

1. 覆盖安装 `com.uestcit.jimu.dimcast-1.2.6.apk` 与 `com.ecarx.thememanager-V2026-12-20_dimhub7.apk`（`/sdcard/` 中转路径，`grant_permissions=true`）。
2. 确认车机应用桌面不再显示独立 `dimcast` 图标；不手动打开设置页，直接进入主题商店左侧第 5 个「仪表」Tab，确认可冷唤醒 `dimcast` 并显示「● 引擎已就绪」。
3. 点击仪表卡片海报进入详情页（`DimThemeDetailFragment`），切换「日间全屏 / 夜间全屏 / 地图叠层」与「A–H 弧形安全区」开关，对比实车仪表弧形物理边框是否吻合。
4. 在主题商店实测中控主题详情页（`ThemeDetailFragment`）对本地含 `dim/` 的 `.xtz` 露出「内嵌仪表主题」卡片与 **`同时应用内置仪表主题`** 复选框（模拟器无本地 OEM DB `.xtz` 记录，需实车补测 UI 点击态与纵向间距），分别验证勾选与取消勾选后的应用结果。
5. 连续应用两套含不同 `dim/` 的 `.xtz` 及一套普通 `.xtz`：确认两套派生包共存互不覆盖、普通 `.xtz` 保留原仪表；开启顶栏 **`锁定仪表`** 开关后切换中控主题，确认仪表不跟随覆盖。
6. 测试二级混搭：在详情页将 `极简歌词与时钟` 设为「仅设为导航歌词叠层」、主主题保持 `明日香 HUD`，实车切 `THEME` 与 `MAP_OVERLAY` 核对双包渲染切换。
7. 删除某套已提取 `dim/` 的来源 `.xtz`，确认对应 `xtz_<tag>_<id>.dimtheme`（及 `.meta`）自动级联删除，且若正使用中则干净回退至 `builtin:default_minimal`。
8. 核对 `DimCastSettingsActivity` 顶部状态芯片与 8 个实车车况卡片（对比 `logcat -s DimVehicleObs`）、挂 P/D 档视频门禁、「恢复默认参数 / 恢复初始设置」弹窗、以及 `jimu.autotask` `send_intent` 广播。
9. 检查 `dumpsys meminfo com.uestcit.jimu.dimcast`（目标：背景纯 `MAP_OVERLAY` ≤ 30 MB PSS，零崩溃/泄漏）并清理所有 `/sdcard/*.png` 临时文件。

## 4. 回滚方案

- **`dimcast`**：`am force-stop com.uestcit.jimu.dimcast` 或切回 `OFF` 模式立即交还原车仪表；如需卸载直接 `pm uninstall com.uestcit.jimu.dimcast`。
- **`thememanager`**：覆盖安装上一稳定版 `com.ecarx.thememanager-V2026-12-16_689260b.apk`（需 `pm install -r -d`）。
- **`jimu-music-only`**：覆盖安装上一已发布稳定版（注意 `versionCode` 回退需 `pm install -r -d`）。
- **`ecarx.naviservice`**：如出现导航投影异常，卸载更新回到系统分区原厂版 `pm uninstall ecarx.naviservice`（系统内置 `/system/priv-app` 原厂 APK 仍完好未改）。
- **用户主题数据**：恢复初始设置不会删除 `/sdcard/jimu-dim/themes/`，清空该目录即可彻底移除外部主题包。

## 5. 发布前硬门禁（用户明确批准后方可执行）

- [x] 四件套均通过 `apksigner verify -v --print-certs --min-sdk-version 19` 校验 SHA-256（`v1=true`、`v2=true`）。
- [x] `dimcast`（无 `LAUNCHER`、无 `system`、无 `INTERNET`、无 `INSTALL_PACKAGES`）与 `jimu-music-only`（无 `system`、无 `INSTALL_PACKAGES`）通过 `aapt dump badging` / `xmltree` 检查。
- [x] `thememanager` 通过体积门禁（3,560,211 B = 原厂 `XCThemeManager.apk` 的 64.3%）。
- [x] 已通过 `ota-apks/scripts/sync-ihu-ota.ps1` 同步至本地暂存 `jimu-desktop-website/public/ihu-ota/` 并核对 MD5/SHA-256；积木音乐 `3.8.2` 已同步 `public/download/` 并重签 `jimu-music-latest.json`。
- [x] `validate-official-skills.mjs` 离线校验通过（32/32，含 3 个仪表场景模板）。
- [ ] 登录 `https://jimu.uestcit.com/admin/` 上传 4 个 APK 至生产 OSS/MySQL（勿仅依赖静态 `public/ihu-ota/latest.json`）；按需部署 `public/theme-designer/` 及 `public/download/`，并执行 `publish-official-skills.mjs` + 后台 `#/skills` approve。

## 6. 已知既有问题（非本次引入）

- `com.ecarx.thememanager` 的 `ThemeMainFragment.onDestroy()` 调用了共享单例 `ThemeIo.io().shutdownNow()`，导致同进程内重建 `MainActivity` 时触发 `RejectedExecutionException`（建议后续单独修复为不销毁共享线程池）。
