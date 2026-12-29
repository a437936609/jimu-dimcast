# 积木仪表投屏引擎与开放设计器 (Jimu DIMCast & Designer)

[![License: GPL-3.0 with Linking Exception](https://img.shields.io/badge/License-GPL--3.0%20with%20Linking%20Exception-blue.svg)](./LICENSE)
[![Online Designer](https://img.shields.io/badge/Designer-Online%20Workbench-brightgreen.svg)](https://a437936609.github.io/jimu-dimcast/)
[![Web BLE Console](https://img.shields.io/badge/JimuOBD-Web%20BLE%20Console-0ea5e9.svg)](https://a437936609.github.io/jimu-dimcast/obd-console.html)
[![Platform](https://img.shields.io/badge/Platform-Lynkco%20820A%20(dcy11__a1)-orange.svg)](https://github.com/a437936609/jimu-dimcast)
[![Display](https://img.shields.io/badge/Display-1920%C3%97720%20(8:3%20HDMI)-green.svg)](https://github.com/a437936609/jimu-dimcast)
[![Schema](https://img.shields.io/badge/Schema-dim--theme%2Fv1-purple.svg)](./docs/DIM_THEME_V1_SPEC.md)

领克 820A 车机平台（`dcy11_a1`，Android 9 / SDK 28）**12.3 英寸液晶仪表（1920×720 超宽屏，HDMI Display 1）开放式投屏渲染引擎**、纯前端**积木仪表可视化设计器**，以及配套开源的 **ESP32-S3 蓝牙 OBD 硬件固件与车机配对控制软件 (`JimuOBD`)**。

---

## 目录

- [一、项目架构与工作原理](#一项目架构与工作原理)
- [二、模块构成与代码目录](#二模块构成与代码目录)
- [三、积木仪表设计器 (designer/)](#三积木仪表设计器-designer)
- [四、开源蓝牙 OBD 硬件与车机配对控制 (hardware/jimu-obd/)](#四开源蓝牙-obd-硬件与车机配对控制-hardwarejimu-obd)
- [五、dim-theme/v1 开放主题规范与示例](#五dim-themev1-开放主题规范与示例)
- [六、安全门禁机制 (Safety Gate)](#六安全门禁机制-safety-gate)
- [七、编译构建与运行验证](#七编译构建与运行验证)
- [八、车机部署与调试](#八车机部署与调试)
- [九、开源许可协议与链接例外条款](#九开源许可协议与链接例外条款)

---

## 一、项目架构与工作原理

领克 820A 座舱中控硬件配备独立第二显示通道（`Display 1`），通过车载专线直连仪表液晶屏硬件。本项目利用 Android `Presentation API` 接管仪表渲染，实现了**双屏异显、高德地图开窗穿透、全量车况总线联动、多媒体实时歌词与动态音频频谱**：

```
+-----------------------------------------------------------------------------------+
| 中控主机 (Android 9 · 1920x1080)                                                  |
|                                                                                   |
|  [ Ecarx AdapterAPI / CAN Bus ] ---> 车速 / 转速 / 挡位 / 胎压 / 驾驶模式          |
|  [ MediaSession & 广播总线 ]   ---> 实时歌词 / 专辑封面 / 音频频谱数据             |
|  [ 高德地图 车机定制版 ]       ---> 导航巡航 / 开窗引导卡片 (MapOverlay)           |
+-----------------------------------------------------------------------------------+
                                         │
                                         ▼ (Presentation API 渲染流)
+-----------------------------------------------------------------------------------+
| 仪表液晶屏 (Display 1 · 1920x720 超宽 8:3)                                        |
|                                                                                   |
|  ┌──────────────────┐    ┌───────────────────────────┐    ┌───────────────────┐   |
|  │ 左侧行车功能区   │    │ 中央主视区 / 高德开窗视口 │    │ 右侧车况信息区    │   |
|  │ 车速 / ADAS 限速 │    │ 动态歌词 / 专辑 / 地图视口│    │ 挡位/转速/电量油量│   |
|  └──────────────────┘    └───────────────────────────┘    └───────────────────┘   |
|  └─── 原车 MCU 物理边缘参考与 A–H 分级叠加安全区 (A-H Safety Masks) ──────────────┘   |
+-----------------------------------------------------------------------------------+
```

---

## 二、模块构成与代码目录

```
jimu-dimcast/
├── app/                  # 仪表投屏与内置 JimuOBD 蓝牙控制引擎 (com.uestcit.jimu.dimcast)
│   └── src/
│       ├── main/java/    # 渲染管道、Presentation、信号仲裁器、BLE OBD 配对与 OTA v2 引擎
│       └── test/java/    # 完整单元测试套件 (ThemeReader/SafetyGate/SignalArbiter/JimuObdProtocol 等)
├── designer/             # 纯前端积木仪表设计器 (零外链，支持离线与 GitHub Pages)
│   ├── css/              # 设计器主题与编辑器自包含样式
│   ├── data/             # 实车 1920x720 物理几何定义 (dim-geometry.json)
│   ├── js/               # 编辑器核心、预设库、预览渲染器、草稿存储与打包器
│   └── vendor/           # 本地字体库与 JSZip 离线依赖
├── hardware/
│   └── jimu-obd/         # 开源 ESP32-S3 + SN65HVD230 蓝牙/Wi-Fi 双通道 OBD 硬件与固件
│       ├── firmware/     # Arduino-ESP32 固件 (16MB 三槽防变砖 + NimBLE + PSRAM 黑匣子)
│       ├── webui/        # 嵌入式 Wi-Fi 抓包/差分/OTA 管理后台 (192.168.4.1)
│       ├── tools/        # 零安装 Web Bluetooth 控制台 (web-ble-console.html)
│       ├── clients/      # 独立 Kotlin Android BLE OTA v2 参考客户端
│       ├── scripts/      # 固件一键编译、首次 USB 打底与局域网推包脚本
│       └── docs/         # 硬件 BOM 组装安全指南、固件架构与 BLE OTA v2 协议规范
├── docs/                 # 核心规范文档
│   ├── DIM_THEME_V1_SPEC.md       # dim-theme/v1 格式与图层完整规范
│   ├── DESIGNER_GUIDE.md          # 网页设计器操作指引
│   ├── VEHICLE_SIGNALS_REFERENCE.md # 领克 820A 车况信号字典
│   └── AUTOTASK_INTEGRATION.md    # 自动任务联动与广播交互文档
├── tools/                # 跨平台离线校验与构建工具 (Python 3)
│   ├── verify-dim-theme.py        # 主题包规范、安全门禁与显存离线校验
│   └── build-samples.py           # 示例包一键打包生成工具
└── libs/                 # 领克/亿咖通 AdapterAPI 编译依赖桩
```

---

## 三、积木仪表设计器 (designer/)

> **🌐 在线直接体验**：无需任何安装，通过 GitHub Pages 即可直接打开设计器：  
> 👉 [**https://a437936609.github.io/jimu-dimcast/**](https://a437936609.github.io/jimu-dimcast/)

位于 `designer/` 目录的仪表设计器是一款完全在浏览器端运行的轻量化工作台：

- **自包含离线运行**：所有字体（DM Sans、Noto Sans SC）、JSZip 核心库、CSS 样式全部采用本地相对路径，**绝无任何外部 CDN 依赖**，双击或部署后即使断网亦能完美工作；
- **双格式一键导出**：
  - `.dimtheme`：标准独立仪表主题 ZIP 包，直接丢入车机目录即可渲染；
  - 独立仪表 `.xtz`：遵循领克车机换肤规范组装，免打包中控 APK，直接通过桌面主题中心应用；
- **高德投屏视口调校**：自由微调地图开窗矩形坐标（`x`, `y`, `width`, `height`），实时预览地图穿透与主题图层避让；
- **内置 AI 提示词引擎**：包含 Midjourney（8:3 超宽生成）、ChatGPT 与 Claude 的全套 HMI 提示词模板。

### 快速启动设计器
```bash
cd designer
python -m http.server 8080
# 浏览器访问 http://localhost:8080
```

---

## 四、开源蓝牙 OBD 硬件与车机配对控制 (hardware/jimu-obd/)

为补齐 820A 原厂 AdaptAPI / VHAL 缺失或假桩的底层车况信号（如真实转速 `RPM`、冷却水温、机油温度、节气门开度、12V 电压等），本仓库同时开源了基于 **`ESP32-S3-DevKitC-1 N16R8` + `SN65HVD230DR`** 的低成本蓝牙/Wi-Fi 双通道 OBD 硬件方案，并在 `com.uestcit.jimu.dimcast` 设置页内置了原生配对控制软件（「OBD 蓝牙硬件」Tab）：

- **纯本地零联网控制**：车机端 APK 保持**零 `INTERNET` 权限**，纯 Java 8 原生直连 `JimuOBD-*` BLE 5.0 节点，支持扫描配对、按 MAC 推导默认 PIN 认证、开机自动重连与断连 fail-closed 清理；
- **仪表遥测融合**：支持双格式遥测解码（JimuOBD JSON + `BleTelemetryFrameCodec` `"JM"` 二进制帧），自动汇入 `SignalArbiter` 信号仲裁器驱动副屏主题渲染；
- **全功能无线控制与纯蓝牙 BLE OTA v2**：车机屏一键唤起/关闭 ESP32 Wi-Fi 后台（`AP`/`STA`/`APSTA`/`OFF`）、实车 CAN 抓包录盘/黑匣子存 60 秒/一键打标、BLE CAN 帧实时侦测、本地 `.jota` 压缩包纯蓝牙无线升级（4KB CRC-32 单块重传 + 120s 断点续传）及 4 级救砖维护；
- **跨端在线 Web BLE 控制台**：无需安装软件，安卓平板/电脑 Chrome 或 iOS Bluefy 可直接打开 [**在线 Web BLE 控制台**](https://a437936609.github.io/jimu-dimcast/obd-console.html) 管理硬件。

> **安全边界**：硬件固件冷启动默认锁定 `TWAI_MODE_LISTEN_ONLY`（只听不发），本开源仓库**不包含**任何车型私有解锁/控车 CAN 帧库。详细制作与协议见：
> - [硬件选型与安全组装指南](./hardware/jimu-obd/docs/HARDWARE_ASSEMBLY.md)
> - [JimuOBD 固件架构与防变砖手册](./hardware/jimu-obd/docs/FIRMWARE_DESIGN.md)
> - [BLE OTA v2 协议规范](./hardware/jimu-obd/docs/BLE_OTA_PROTOCOL.md)

---

## 五、dim-theme/v1 开放主题规范与示例

### 1. 规范特征
- **固定逻辑画布**：1920 × 720 像素；
- **13 种丰富图层**：`lyric`（多行动态歌词）、`clock`（时钟）、`text`（车况绑定文本）、`cover_art`（多媒体封面柔焦）、`progress`（进度条）、`vehicle_gauge`（电量/转速弧度表）、`spectrum`（频谱律动）、`navi_arrow`（导航引导）、`map`（导航地图开窗）、`svg_path`（矢量图形）、`shape`（圆角面板）、`image`（贴图）、`group`（图层容器）；
- **驾驶模式色彩联动**：支持 `SPORT`（赛博红）、`ECO`（青草绿）、`COMFORT`（极光蓝）动态色盘秒级响应。

### 2. 主题校验与工程直出
使用 `tools/verify-dim-theme.py` 可离线严格验证主题包的合规性（支持 `.dimtheme` 与 `.xtz`）：

```bash
# 离线自检任意主题包合规性与显存预算
python tools/verify-dim-theme.py path/to/your_theme.dimtheme
```

---

## 六、安全门禁机制 (Safety Gate)

为了保障车载环境下的行驶绝对安全与仪表系统稳定性，引擎及离线工具实现了三级安全控制：

1. **行车驻车视频安全切断**：
   - 动态背景视频（`parkVideoSrc`）仅允许在车辆处于 **P 挡（gear == 'P'）且车速 ≤ 0.5 km/h** 时激活；
   - 挂入 D/R/N 挡或车速大于 0.5 km/h 瞬间，硬件级强制切换为静态兜底壁纸，彻底杜绝行车视线干扰；
2. **紧包络显存防 OOM 预算 (Tight Bounds Calculation)**：
   - 严苛限制未压缩纹理占用显存 ≤ **48 MB**，确保在 820A 车机（3GB RAM 紧缩环境）持久稳定运行；
3. **Zip Slip 与沙箱防护**：
   - 禁止任何带 `..`、根路径或越界路径的资源解压。

---

## 七、编译构建与运行验证

### 编译要求
- **JDK**：11 或 17
- **Android SDK**：API 28 (Android 9.0 Pie)
- **构建工具**：Gradle Wrapper（自带）

### 构建命令
```bash
# 运行全部 7 组核心单元测试（包解析、安全门禁、紧包络、几何算子）
./gradlew testDebugUnitTest

# 编译生成 Debug 版本 APK
./gradlew assembleDebug
```
构建产物输出于：`app/build/outputs/apk/debug/app-debug.apk`。

---

## 八、车机部署与调试

1. **系统签名要求**：
   领克 820A 投屏服务需要系统平台权限，请使用 AOSP Test Platform 签名证书（`platform.pk8` / `platform.x509.pem`）对生成的 APK 进行签名。

2. **ADB 安装**：
   ```bash
   adb connect 192.168.43.1:5555   # 连接车机热点
   adb install -r -d app-debug.apk
   ```

3. **投屏启动与广播调试**：
   ```bash
   # 启动投屏引擎
   adb shell am start -n com.uestcit.jimu.dimcast/.MainActivity

   # 发送模拟车速广播
   adb shell am broadcast -a com.uestcit.jimu.dimcast.ACTION_SIM_UPDATE --ef speed 88.5 --es gear "D"
   ```

---

## 九、开源许可协议与链接例外条款

本项目（含 Android 投屏引擎与配对控制软件、纯前端设计器及 `hardware/jimu-obd/` 开源硬件固件与控制台）基于 **GNU General Public License v3.0 (GPL-3.0) with Linking Exception** 协议开源：

1. **核心开源约束**：
   本项目应用层业务逻辑源码遵循 [GNU General Public License v3.0 (GPL-3.0)](./LICENSE)。任何包含、修改或派生本软件的代码在分发二进制时，**必须依法向接收者提供完整对应的源代码**，严禁改装店或商贩闭源重封装转售牟利。

2. **专有车载接口链接例外条款 (In-Vehicle Proprietary API Linking Exception)**：
   依据 GPLv3 第 7 条额外权限授权，本项目特别授予专有硬件桩库的链接例外：
   > **Linking Exception:**
   > 允许开发者与使用者将本项目与车载专有闭源平台库（明确包含 `libs/ecarx.adapterapi.jar`、亿咖通车机服务接口、以及吉利/领克底层车身 HAL 运行时接口）共同编译、链接并分发最终二进制可执行文件，而**无需**反向提供这些特定厂商专有闭源库的源代码；但本项目自身源码以及任何针对本项目的派生修改，必须继续严格受 GPLv3 全部开源条款约束。

