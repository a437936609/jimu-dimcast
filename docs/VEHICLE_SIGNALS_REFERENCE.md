# 领克 820A 车载全量信号字典与读取规范 · 积木仪表投屏引擎

> **工程定位**：`com.uestcit.jimu.dimcast`（版本号 ≥ `1.5.6`，`versionCode ≥ 156`）  
> **适用平台**：领克 05 / 01 / 02 / 03 等高通骁龙 820A 平台车机（`dcy11_a1`，Android 9 SDK 28）  
> **更新时间**：2026-12-23（已对照 `ecarx.adapterapi.jar` 与 `DimVehicleObserver` `HandlerThread` 事件驱动重构版同步校对）

---

## 1. 信号读取总架构与优先级

在 820A 车机系统上，单个车况信号存在多套数据通道。积木仪表投屏引擎设计了**响应式事件监听 + 高频平滑轮询 + 多级冗余兜底**架构：

```mermaid
flowchart TD
    subgraph 底层硬件与服务通道
        VHAL["AOSP VHAL / CarPropertyManager\n(android.car)"]
        ADAPT["AdaptAPI\n(com.ecarx.xui.adaptapi)"]
        WEATHER["原车天气服务 AIDL\n(com.ecarx.smartcloud)"]
    end

    subgraph 引擎采集层 [DimVehicleObserver]
        EVT_LISTENER["VHAL 属性监听代理\n(safeRegisterListener - 独立异常隔离)"]
        POLL_TASK["定时轮询任务\n(FAST: 250ms / IDLE: 1000ms)"]
        PARSER["OEM 协议解析器\n(Protobuf Tag20 / 单位转换 / 阈值滤波)"]
    end

    subgraph 内存与分发 [DimDataHub]
        HUB["DimDataHub (响应式状态快照)"]
    end

    subgraph UI 渲染层 [DimPresentation]
        RENDER["DimPresentation / Canvas\n(DimTemplateBinder 模板引擎)"]
    end

    VHAL -- "属性变更回调 (档位/转速/门锁/车门)" --> EVT_LISTENER
    EVT_LISTENER -- "毫秒级响应" --> HUB
    ADAPT -- "ISensor / ICarFunction / TPMS / ITripData" --> POLL_TASK
    VHAL -- "静态兜底读取" --> POLL_TASK
    WEATHER -- "AIDL 异步查询" --> POLL_TASK
    POLL_TASK --> PARSER --> HUB
    HUB -- "notifyListeners" --> RENDER
```

### 核心读取优先级规则
1. **转速 / 档位 / 车门 / 门锁**：**首选 VHAL 实时事件监听**。820A 的 AdaptAPI 传感器对部分关键信号返回 `-1`（不支持）或存在轮询延迟；走 VHAL 监听可达到零延迟响应。
2. **车速 / 胎压 / 空调 / 行程能耗**：**首选 AdaptAPI**（`ISensor`、`TPMS`、`ITripData`、`ICarFunction`），在实例初始化失败时自动回退至 AOSP `CarPropertyManager`。
3. **环境温度 / 空气质量 AQI / 天气现象**：**优先 AdaptAPI 传感器**，失效时回退至 VHAL，再失效时通过 AIDL 绑定原车 `com.ecarx.smartcloud` 服务异步查询（回调完成后解绑，默认 10 分钟刷新）。

---

## 2. 全量车况信号对照表

### 2.1 动力总成与行车基础（Power & Driving）

| 信号名称 | 模板 Token / 绑定 Key | 数值 Bind | 底层来源与常量定义 | 采样模式与频率 | 单位换算 / 映射逻辑 |
|---|---|---|---|---|---|
| **车速** | `{{vehicle.speed}}` | `vehicle.speed` | AdaptAPI `SENSOR_CAR_SPEED (0x100100)`<br>兜底: VHAL `PERF_VEHICLE_SPEED (0x11600207)` | `ISensor` `RATE_UI` + VHAL 10Hz + 250ms 兜底 | 底层均为 `m/s`，**乘以 3.6** 转为 `km/h`；无信号为 `NaN`（驻车视频 fail-closed） |
| **档位** | `{{vehicle.gear}}` | - | VHAL `GEAR_SELECTION (0x11400400)`<br>VHAL `CURRENT_GEAR (0x11400401)`<br>兜底: AdaptAPI `SENSOR_GEAR (0x200200)` | **On-Change** + 250ms 兜底 | VHAL 码值映射：`1→N, 2→R, 4→P, 8→D, 16→1, 32→2, 64→3` 等；超过 3.5s 未更新视作陈旧 |
| **发动机转速** | `{{vehicle.rpm}}` | `vehicle.rpm` | VHAL `ENGINE_RPM (0x11600305)`<br>兜底: AdaptAPI `SENSOR_RPM (0x100900)` | **Continuous 10Hz** + `ISensor` `RATE_NORMAL` | 范围 `0 ~ 15000` RPM，缓存 2s TTL |
| **驾驶模式** | `{{vehicle.driveMode}}` | - | AdaptAPI `ICarFunction` 功能号 `0x22010100` | `IFunctionValueWatcher` + 250ms 兜底 | 原始整数编码字符串 |
| **驾驶模式名称** | `{{vehicle.driveModeLabel}}` | - | 同上 | 同上 | `0x22010101→经济`, `0x22010102→舒适`, `0x22010103→运动`, `0x22010106→纯电`, `0x22010107→混动`, `0x22010108→性能`, `0x22010109→雪地` 等 |
| **总里程** | `{{vehicle.odometerKm}}` | `vehicle.odometerKm` | AdaptAPI `SENSOR_ODOMETER (0x100700)`<br>兜底: VHAL `PERF_ODOMETER (0x11600204)` | 慢周期兜底 (5000ms) | 单位 `km`，范围 `0 ~ 2,000,000` |
| **电子手刹** | `{{vehicle.handbrake}}` | - | AdaptAPI `SENSOR_HANDBRAKE (0x200300)`<br>兜底: VHAL `PARKING_BRAKE_ON (0x11200402)` | VHAL **On-Change** + 5000ms 兜底 | `1→拉起`, `0→松开` |

### 2.2 能源与能耗（Fuel, EV, Battery & Trip）

| 信号名称 | 模板 Token / 绑定 Key | 数值 Bind | 底层来源与常量定义 | 采样模式与频率 | 单位换算 / 映射逻辑 |
|---|---|---|---|---|---|
| **油量百分比** | `{{vehicle.fuelPct}}` | `vehicle.fuelPct` | AdaptAPI `SENSOR_FUEL_LEVEL (0x100600)`<br>兜底: VHAL `FUEL_LEVEL (0x11600307)` | 慢周期 (5000ms) | 底层返回剩余油量 `mL`。读取 `FLT_INFO_FUEL_CAPACITY` 或默认 `55000 mL` 计算 |
| **电量百分比** | `{{vehicle.evPct}}` | `vehicle.evPct` | AdaptAPI `SENSOR_EV_BATTERY_LEVEL (0x100A00)`<br>兜底: VHAL `EV_BATTERY_LEVEL (0x11600309)` | 慢周期 (5000ms) | 纯油车返回 `-1`，跳过 VHAL（防假100%）；PHEV/HEV 计算 `0 ~ 100%` |
| **综合续航** | `{{vehicle.rangeKm}}` | `vehicle.rangeKm` | AdaptAPI `SENSOR_ENDURANCE_MILEAGE (0x100800)`<br>兜底: VHAL `RANGE_REMAINING (291504904)` | 慢周期 (5000ms) | 单位 `km`；失效时回落 `fuelR + evR` |
| **燃油续航** | `{{vehicle.rangeFuelKm}}` | `vehicle.rangeFuelKm` | AdaptAPI `SENSOR_ENDURANCE_FUEL (0x101800)` | 慢周期 (5000ms) | 单位 `km` |
| **纯电续航** | `{{vehicle.rangeEvKm}}` | `vehicle.rangeEvKm` | AdaptAPI `SENSOR_ENDURANCE_EV (0x101900)` | 慢周期 (5000ms) | 单位 `km` |
| **平均油耗** | `{{vehicle.avgFuel}}` | `vehicle.avgFuel` | `ITripData.IAvgEnergyInfo.getAvgFuelConsumption()` | `ITripListener` + 5000ms 兜底 | 单位 `L/100km` |
| **平均电耗** | `{{vehicle.avgEle}}` | `vehicle.avgEle` | `ITripData.IAvgEnergyInfo.getAvgEleConsumption()` | `ITripListener` + 5000ms 兜底 | 单位 `kWh/100km` |
| **能量回收** | `{{vehicle.avgFeedback}}` | `vehicle.avgFeedback` | `ITripData.IAvgEnergyInfo.getAvgEnergyFeedback()` | `ITripListener` + 5000ms 兜底 | 单位 `kWh` |
| **小计油耗** | `{{vehicle.tripFuel}}` | `vehicle.tripFuel` | `ITripData.IDrivingInfo.getTripFuelConsumption()` | `ITripListener` + 5000ms 兜底 | 单位 `L/100km` |
| **小计电耗** | `{{vehicle.tripEle}}` | `vehicle.tripEle` | `ITripData.IDrivingInfo.getTripEleConsumption()` | `ITripListener` + 5000ms 兜底 | 单位 `kWh/100km` |
| **小计里程** | `{{vehicle.tripDistKm}}` | `vehicle.tripDistKm` | `ITripData.IDrivingInfo.getTripDistance()` | `ITripListener` + 5000ms 兜底 | 单位 `km` |
| **当日里程** | `{{vehicle.tripDistDayKm}}` | `vehicle.tripDistDayKm` | `ITripData.IDrivingInfo.getTripDistanceInCurrentDay()` | `ITripListener` + 5000ms 兜底 | 单位 `km` |
| **纯电比例** | `{{vehicle.tripElePct}}` | `vehicle.tripElePct` | `ITripData.IDrivingInfo.getEleDrivingPercentage()` | `ITripListener` + 5000ms 兜底 | 单位 `%` |
| **纯电/燃油行程** | `{{vehicle.tripDistEleKm}}` / `{{vehicle.tripDistFuelKm}}` | 同左 | `getTripDistanceByEle()` / `getTripDistanceByFuel()` | `ITripListener` + 5000ms 兜底 | 单位 `km` |
| **本次行驶时长** | `{{vehicle.tripDurationSec}}` | `vehicle.tripDurationSec` | `ITripData.IDrivingInfo.getTripDuration()` | `ITripListener` + 5000ms 兜底 | 单位 `s` |
| **机油温度** | `{{vehicle.oilTemp}}` | `vehicle.oilTemp` | VHAL `ENGINE_OIL_TEMP (0x11600304)` | 轮询 (1000ms) | 单位 `°C`。**独立于水温**的纯正机油温度 |
| **充电功率** | `{{vehicle.chargeRate}}` | `vehicle.chargeRate` | VHAL `EV_BATTERY_INSTANTANEOUS_CHARGE_RATE (0x1160030C)` | 轮询 (1000ms) | 单位 `kW` |
| **充电枪状态** | `{{vehicle.chargeConnected}}` | - | VHAL `EV_CHARGE_PORT_CONNECTED (0x1120030B)` | 轮询 (1000ms) | `true→已连接`, `false→未连接` |

### 2.3 底盘、安全与胎压（Chassis, Safety & TPMS）

| 信号名称 | 模板 Token / 绑定 Key | 数值 Bind | 底层来源与常量定义 | 采样模式与频率 | 单位换算 / 映射逻辑 |
|---|---|---|---|---|---|
| **左前胎压** | `{{vehicle.tireFL}}` | `vehicle.tireFL` | AdaptAPI `TPMS.getTireState(1).getPressure()` | `ITireStateMonitor` + 2s 兜底 | 单位 `kPa`。过滤 `1.4E-45`；独立 30s TTL（**禁止跨轴复制**） |
| **右前胎压** | `{{vehicle.tireFR}}` | `vehicle.tireFR` | AdaptAPI `TPMS.getTireState(3).getPressure()` | `ITireStateMonitor` + 2s 兜底 | 同上，超期显示 `--` |
| **左后胎压** | `{{vehicle.tireRL}}` | `vehicle.tireRL` | AdaptAPI `TPMS.getTireState(2).getPressure()` | `ITireStateMonitor` + 2s 兜底 | 同上 |
| **右后胎压** | `{{vehicle.tireRR}}` | `vehicle.tireRR` | AdaptAPI `TPMS.getTireState(4).getPressure()` | `ITireStateMonitor` + 2s 兜底 | 独立 30s TTL；允许 `readTire(0)` 仅作同轮兜底 |
| **胎压报警** | `{{vehicle.tireWarn}}` | - | AdaptAPI `TPMS.getTireState(i).getTireWarning()` | `ITireStateMonitor` + 2s 兜底 | `0→正常, 1→轻警示, 2→重警示, 3→传感器故障` |
| **冷却水温** | `{{vehicle.coolantTemp}}` | `vehicle.coolantTemp` | AdaptAPI `SENSOR_COOLANT_TEMP (0x100F00)` | 慢周期 (5000ms) | 底层半度单位，`raw / 2.0`，单位 `°C` |
| **方向盘转角** | `{{vehicle.steeringAngle}}` | `vehicle.steeringAngle` | AdaptAPI `SENSOR_STEERING_ANGLE (1052672)` | 快周期 (250ms) | 单位 `deg` |
| **纵向加速度** | `{{vehicle.accel}}` | `vehicle.accel` | AdaptAPI `SENSOR_CAR_ACCEL (1054464)` | 快周期 (250ms) | 单位 `m/s²` |
| **油门开度** | `{{vehicle.acceleratorPct}}` | `vehicle.acceleratorPct` | AdaptAPI `SENSOR_ACCELERATOR_DEPTH (1053696)` | 快周期 (250ms) | 范围 `0 ~ 100%` |
| **刹车行程** | `{{vehicle.brakePct}}` | `vehicle.brakePct` | AdaptAPI `SENSOR_BRAKE_DEPTH (1053440)` | 快周期 (250ms) | 范围 `0 ~ 100%` |

### 2.4 车身门窗、门锁与微环境（Body, Doors, Locks & Cabin）

| 信号名称 | 模板 Token / 绑定 Key | 数值 Bind | 底层来源与常量定义 | 采样模式与频率 | 单位换算 / 映射逻辑 |
|---|---|---|---|---|---|
| **车门开启布尔** | `{{vehicle.doorOpen}}` | - | VHAL: FL(`0x21701414`), RL(`0x21701415`), FR(`0x21701416`), RR(`0x21701417`), 尾门(`0x2170106A`), 机盖(`BCM 0x10000000`) | **On-Change** + 2s 兜底 | Protobuf Tag 20 解码：`tag20 == 2` 开、`4` 关 |
| **车门开启标签** | `{{vehicle.doorLabel}}` | - | 同上 | **On-Change (实时事件)**<br>+ 轮询兜底 | 多门开启以 `/` 拼接，如 `"主驾门/左后门"`；全关时为空串 |
| **全车落锁布尔** | `{{vehicle.allLocked}}` | - | VHAL `VHAL_DOOR_LOCK (0x21701332)`<br>兜底: AdaptAPI `BCM_FUNC_DOOR_LOCK` | **On-Change (实时事件)**<br>+ 轮询兜底 | Protobuf Tag 20 解码：`tag20 == 0` 为已锁，`tag20 == 2` 为未锁 |
| **门锁状态标签** | `{{vehicle.lockLabel}}` | - | 同上 | **On-Change (实时事件)**<br>+ 轮询兜底 | `"已落锁"` / `"未锁"` |
| **四车窗开度** | `{{vehicle.winFL}}` 等 | `vehicle.winFL` 等 | AdaptAPI `BCM_FUNC_WINDOW_POS (0x21020300)` 分区读取 | 轮询 (500ms) | 范围 `0 ~ 100%`（0 全关，100 全开） |
| **车窗开启布尔** | `{{vehicle.windowOpen}}` | - | 同上 | 轮询 (500ms) | 任一车窗开度 `> 5%` 为 `true` |
| **车窗开启标签** | `{{vehicle.windowLabel}}` | - | 同上 | 轮询 (500ms) | 如 `"主驾窗/副驾窗"`，全关时为空串 |
| **室外温度** | `{{vehicle.tempAmbient}}` | `vehicle.tempAmbient` | AdaptAPI `SENSOR_TEMP_AMBIENT (0x201300)`<br>兜底: VHAL `ENV_OUTSIDE_TEMPERATURE (0x11600703)`<br>兜底: 原车天气 AIDL 服务 | 轮询 (1000ms) | 传感器为半度，计算 `raw / 2.0`；AIDL 文本去 `"°C"`；单位 `°C` |
| **车内温度** | `{{vehicle.tempIndoor}}` | `vehicle.tempIndoor` | AdaptAPI `SENSOR_TEMP_INDOOR (0x201400)` | 轮询 (1000ms) | 公式 `raw / 2.0`，单位 `°C` |
| **室外 AQI** | `{{vehicle.aqiAmbient}}` | `vehicle.aqiAmbient` | AdaptAPI `SENSOR_AQI_AMBIENT (0x202B00)`<br>兜底: 原车天气 AIDL 服务 | 轮询 (1000ms) | 空气质量指数数值（如 `38`） |
| **车内 AQI** | `{{vehicle.aqiIndoor}}` | `vehicle.aqiIndoor` | AdaptAPI `SENSOR_AQI_INDOOR (0x202C00)` | 轮询 (1000ms) | 空气质量指数数值 |
| **AQI 分级** | `{{vehicle.aqiAmbientLevel}}`<br>`{{vehicle.aqiIndoorLevel}}` | - | AdaptAPI `SENSOR_AQI_LEVEL_AMBIENT`<br>AdaptAPI `SENSOR_AQI_LEVEL_INDOOR` | 轮询 (1000ms) | `1→优, 2→良, 3→轻度污染, 4→中度污染, 5→重度污染, 6→严重污染` |
| **PM2.5 浓度** | `{{vehicle.pm25Ambient}}`<br>`{{vehicle.pm25Indoor}}` | `vehicle.pm25Ambient`<br>`vehicle.pm25Indoor` | AdaptAPI `SENSOR_PM25_AMBIENT (0x202900)`<br>AdaptAPI `SENSOR_PM25_INDOOR (0x202A00)` | 轮询 (1000ms) | 单位 `μg/m³` |
| **车内 CO₂** | `{{vehicle.co2Indoor}}` | `vehicle.co2Indoor` | AdaptAPI `SENSOR_CO2_INDOOR (0x202D00)` | 轮询 (1000ms) | 单位 `ppm` |
| **雨量感应** | `{{vehicle.rain}}` | `vehicle.rain` | AdaptAPI `SENSOR_RAIN (0x201200)` | 轮询 (1000ms) | 感应等级 |
| **空调电源** | `{{vehicle.hvacPower}}` | - | AdaptAPI `HVAC_FUNC_POWER (0x10010100)` | 轮询 (500ms) | `"开"` / `"关"` |
| **自动空调** | `{{vehicle.hvacAuto}}` | - | AdaptAPI `HVAC_FUNC_AUTO (0x10010200)` | 轮询 (500ms) | `"AUTO"` / `"手动"` |
| **空调风量** | `{{vehicle.hvacFan}}` | `vehicle.hvacFan` | AdaptAPI `HVAC_FUNC_FAN (0x10020100)` | 轮询 (500ms) | 档位 `0 ~ 7` |
| **空调内外循环** | `{{vehicle.hvacCirc}}` | - | AdaptAPI `HVAC_FUNC_CIRC (0x10030100)` | 轮询 (500ms) | `"内循环"` / `"外循环"` |
| **主副驾温控** | `{{vehicle.hvacTempDriver}}`<br>`{{vehicle.hvacTempPass}}` | `vehicle.hvacTempDriver`<br>`vehicle.hvacTempPass` | AdaptAPI `HVAC_FUNC_TEMP (0x10060100)` (Zone 1/4) | 轮询 (500ms) | 设定温度 `°C`（如 `22.5`） |

### 2.5 动力状态与故障报警（Powertrain State & Alerts）

| 信号名称 | 模板 Token / 绑定 Key | 数值 Bind | 底层来源与常量定义 | 采样模式与频率 | 单位换算 / 映射逻辑 |
|---|---|---|---|---|---|
| **发动机状态** | `{{vehicle.engineState}}` | - | AdaptAPI `SENSOR_ENGINE_STATE (0x200700)` | 轮询 (500ms) | `"熄火"` / `"起动中"` / `"停机中"` / `"运行"` / `"故障"` |
| **点火状态** | `{{vehicle.ignitionState}}` | - | AdaptAPI `SENSOR_IGNITION_STATE (0x200800)` | 轮询 (500ms) | `"锁车"` / `"OFF"` / `"ACC"` / `"ON"` / `"START"` / `"行驶"` |
| **机油油位** | `{{vehicle.oilLevel}}` | - | AdaptAPI `SENSOR_OIL_LEVEL (0x201600)` | 轮询 (1000ms) | `"正常"` / `"偏低"` / `"过低"` / `"过高"` |
| **安全带状态** | `{{vehicle.beltDriver}}`<br>`{{vehicle.beltPassenger}}` | - | AdaptAPI `SENSOR_SEAT_BELT_DRIVER (0x200D00)`<br>AdaptAPI `SENSOR_SEAT_BELT_PASSENGER (0x200E00)` | 轮询 (500ms) | `"已系"` / `"未系"` |
| **未系安全带** | `{{vehicle.beltUnbuckled}}` | - | 同上 | 轮询 (500ms) | 主驾或有乘员副驾未系时为 `true` |
| **低燃油报警** | `{{vehicle.warnFuelLow}}` | - | AdaptAPI `SENSOR_WARN_FUEL_LOW (0x202000)` | 轮询 (1000ms) | 有警示返回 `"报警"`，否则为空串 |
| **动力低电报警** | `{{vehicle.warnEvLow}}` | - | AdaptAPI `SENSOR_WARN_EV_LOW (0x202100)` | 轮询 (1000ms) | 有警示返回 `"报警"`，否则为空串 |
| **机油压力报警** | `{{vehicle.warnOilPressure}}` | - | AdaptAPI `SENSOR_WARN_OIL_PRESSURE (0x202200)` | 轮询 (1000ms) | 有警示返回 `"报警"`，否则为空串 |
| **水温过高报警** | `{{vehicle.warnCoolantHigh}}` | - | AdaptAPI `SENSOR_WARN_COOLANT_TEMP (0x202300)` | 轮询 (1000ms) | 有警示返回 `"报警"`，否则为空串 |
| **变速箱温报警** | `{{vehicle.warnTransTempHigh}}`| - | AdaptAPI `SENSOR_WARN_TRANS_TEMP (0x202400)` | 轮询 (1000ms) | 有警示返回 `"报警"`，否则为空串 |
| **活动报警总开关**| `{{vehicle.warnActive}}` | - | 上述报警综合判定 | 轮询 (500ms) | 任一报警活动时为 `true`，驱动红光脉冲 |

### 2.6 车灯与信号指示（Lighting & Indicators，Phase 6 实车拓展）

| 信号名称 | 模板 Token / 绑定 Key | 数值 Bind | 底层来源与常量定义 | 采样模式与频率 | 单位换算 / 映射逻辑 |
|---|---|---|---|---|---|
| **左转向灯** | `{{vehicle.lightLeftTurn}}` | - | VHAL `TURN_SIGNAL_STATE (0x11400408)`<br>AdaptAPI `BCM_FUNC_LIGHT_LEFT_TRUN_SIGNAL (553980160)` | **On-Change (实时事件)**<br>+ 轮询 (250ms) | `true` 为闪烁激活，`false` 为关闭 |
| **右转向灯** | `{{vehicle.lightRightTurn}}` | - | VHAL `TURN_SIGNAL_STATE (0x11400408)`<br>AdaptAPI `BCM_FUNC_LIGHT_RIGHT_TRUN_SIGNAL (553980416)` | **On-Change (实时事件)**<br>+ 轮询 (250ms) | `true` 为闪烁激活，`false` 为关闭 |
| **危险双闪报警灯** | `{{vehicle.hazard}}` | - | VHAL `HAZARD_LIGHTS_STATE (0x11400403)`<br>AdaptAPI `BCM_FUNC_LIGHT_HAZARD_FLASHERS (553979648)` | **On-Change (实时事件)**<br>+ 轮询 (250ms) | `true` 为双闪开启 |
| **远光灯** | `{{vehicle.lightHighBeam}}` | - | VHAL `HIGH_BEAM_LIGHTS_STATE (0x1140040B)`<br>AdaptAPI `BCM_FUNC_LIGHT_MAIN_BEAM (553976320)` | **On-Change (实时事件)**<br>+ 轮询 (250ms) | `true` 为远光灯亮起 |
| **近光灯** | `{{vehicle.lightLowBeam}}` | - | VHAL `HEADLIGHTS_STATE (0x1140040A)`<br>AdaptAPI `BCM_FUNC_LIGHT_DIPPED_BEAM (553976064)` | **On-Change (实时事件)**<br>+ 轮询 (250ms) | `true` 为近光灯亮起 |
| **示廓灯/位置灯** | `{{vehicle.lightPosition}}` | - | AdaptAPI `BCM_FUNC_LIGHT_FRONT_POSITION_LAMPS (553977856)` | 轮询 (250ms) | `true` 为位置灯/示宽灯亮起 |
| **前雾灯** | `{{vehicle.lightFogFront}}` | - | AdaptAPI `BCM_FUNC_LIGHT_FRONT_FOG_LAMPS (553976832)` | 轮询 (500ms) | `true` 为前雾灯开启 |
| **后雾灯** | `{{vehicle.lightFogRear}}` | - | AdaptAPI `BCM_FUNC_LIGHT_REAR_FOG_LAMPS (553977088)` | 轮询 (500ms) | `true` 为后雾灯开启 |

### 2.7 底盘控制与限速（Chassis Control & TSR，Phase 6 实车拓展）

| 信号名称 | 模板 Token / 绑定 Key | 数值 Bind | 底层来源与常量定义 | 采样模式与频率 | 单位换算 / 映射逻辑 |
|---|---|---|---|---|---|
| **自动驻车 AutoHold** | `{{vehicle.autoHold}}` | - | AdaptAPI `SETTING_FUNC_AUTO_HOLD (537265152)` | 轮询 (250ms) | 返回 `"保持"` (保持制动) / `"待命"` / `"关"`；条件 `when.autoHold` 仅在保持制动时为 `true` |
| **ESC 运动模式** | `{{vehicle.escMode}}` | - | AdaptAPI `SETTING_FUNC_ESC_SPORT_MODE (537002752)` | 轮询 (500ms) | 返回 `"正常"` / `"运动"` / `"关闭"`；条件 `when.escSport` 在运动或关闭时为 `true` |
| **陡坡缓降 HDC** | `{{vehicle.hdc}}` | - | AdaptAPI `SETTING_FUNC_HDC_SWITCH (537265408)` | 轮询 (500ms) | `true` 为陡坡缓降开启 |
| **限速标志 TSR** | `{{vehicle.speedLimit}}` | `vehicle.speedLimit` | AdaptAPI `SETTING_FUNC_SPEED_LIMITATION (537067776)` (`getCustomizeFunctionValue` / `[20..200]`)<br>兜底: 高德电子眼限速 `naviCameraSpeed` | 中周期 (2000ms) | 过滤开关值 `1`，仅接受 `20..200 km/h` |
| **超速告警状态** | `{{vehicle.speeding}}` | - | `speedLimit > 0 && speedKmh > speedLimit + 2.0f` | 计算属性 | 带 `+2.0 km/h` 滞回死区 |

### 2.8 舒适系统与智能网联（Comfort & Connectivity，Phase 6 实车拓展）

| 信号名称 | 模板 Token / 绑定 Key | 数值 Bind | 底层来源与常量定义 | 采样模式与频率 | 单位换算 / 映射逻辑 |
|---|---|---|---|---|---|
| **座椅加热（主/副）** | `{{vehicle.seatHeatDriver}}`<br>`{{vehicle.seatHeatPass}}` | `vehicle.seatHeatDriver`<br>`vehicle.seatHeatPass` | AdaptAPI `HVAC_FUNC_SEAT_HEATING (268763648)` (Zone 1/4) | `IFunctionValueWatcher` + 2s 兜底 | `0=关, 1=低, 2=中, 3=高, 4=AUTO` |
| **座椅通风（主/副）** | `{{vehicle.seatVentDriver}}`<br>`{{vehicle.seatVentPass}}` | `vehicle.seatVentDriver`<br>`vehicle.seatVentPass` | AdaptAPI `HVAC_FUNC_SEAT_VENTILATION (268763392)` (Zone 1/4) | `IFunctionValueWatcher` + 2s 兜底 | `0=关, 1=低, 2=中, 3=高, 4=AUTO` |
| **方向盘加热** | `{{vehicle.steeringHeat}}` / `{{vehicle.steeringHeatLevel}}` | - | AdaptAPI `HVAC_FUNC_STEERING_WHEEL_HEAT (269025536)` | `IFunctionValueWatcher` + 2s 兜底 | `0=关, 1=低, 2=中, 3=高, 4=AUTO`；非 0 时 `steeringHeat=true` |
| **全景天窗开度/开启** | `{{vehicle.sunroofPos}}`<br>`{{vehicle.sunroofOpen}}` | `vehicle.sunroofPos` | AdaptAPI `BCM_FUNC_SUNROOF_TILT (553845760)` | `IFunctionValueWatcher` + 2s 兜底 | 开度 `0 ~ 100%` |
| **车载无线充电 WPC** | `{{vehicle.wpcState}}` | - | AdaptAPI `WPC_FUNC_CHARGE_STATES (637665536)` (`IWpc` 枚举) | `IFunctionValueWatcher` + 2s 兜底 | `0x26010101/2→待机(0)`, `..03→充电中(1)`, `..04→已充满(2)`, `..05~09→异物/异常(3)`, `0/255→未探测(-1)` |
| **车机蜂窝网络信号** | `{{vehicle.cellularSignal}}` | `vehicle.cellularSignal` | `TelephonyManager` + `PhoneStateListener.LISTEN_SIGNAL_STRENGTHS` | 事件监听 | 信号格数 `0 ~ 4`，未知 `-1` |
| **手机蓝牙互联与电量** | `{{vehicle.phoneConnected}}`<br>`{{vehicle.phoneBatteryPct}}` | `vehicle.phoneBatteryPct` | Android `BluetoothAdapter` HFP/A2DP Headset Client | 轮询 (2000ms) | 连接状态 `"已连接"`/`"未连接"`；手机剩余电量百分比 `0 ~ 100%` |

---

## 3. 实车避坑与工程实现关键细节

### 3.1 VHAL 连续型属性（Continuous Property）注册崩溃与隔离
- **踩坑现象**：`CarPropertyManager.registerListener(proxy, propId, rate)` 注册 `ENGINE_RPM` 时传 `0.0f`，Android 底层校验连续型属性直接抛出：
  ```
  java.lang.IllegalArgumentException: rate must be > 0 for continuous property: 0x11600305
  ```
- **解决方案**：
  1. 必须在注册转速属性时显式传入合规采样率（如 `10.0f`）；
  2. 实现 `safeRegisterListener` 针对每个属性独立 `try-catch` 隔离，防止单一属性失败导致后续门锁、车门属性全部注册失败。

### 3.2 车速单位 m/s 转换
- **踩坑现象**：车速行驶在 40~65 km/h 时，仪表盘仅显示 11~18 km/h。
- **根本原因**：DCY11 820A 上 AdaptAPI `SENSOR_CAR_SPEED` 与 VHAL `PERF_VEHICLE_SPEED` 底层均使用国际标准单位 `米/秒 (m/s)`，必须执行 `speedKmh = sp * 3.6f` 才能换算为车辆仪表标准公里时速。

### 3.3 胎压 IEEE 754 极小浮点数 `1.4E-45` 过滤与跨轴兜底
- **踩坑现象**：偶发右后轮显示 `--`（破面）。
- **根本原因**：OEM TPMS 传感器在休眠或通信未就绪时，`getPressure()` 会返回 `Float.MIN_VALUE`（即 `1.4E-45`），若直接判定为无效值会导致无读数。
- **解决方案**：
  1. 引入有效胎压门禁区间 `50 kPa <= p < 1000 kPa`；
  2. 缓存上次有效历史读数（`lastTireFL..RR`）；
  3. 引入同轴对侧轮位（cross-axle）平滑兜底（如右后读不到时临时以左后平滑显示，直至收到新帧）。

### 3.4 领克 OEM 车门与门锁 Protobuf Tag 20 编码
- **协议结构**：领克 DCY11 820A 的 VHAL 车门与门锁属性为私有二进制字节流（`byte[]`）。
- **解码规则**：
  - 寻找 Tag 20 字段（十六进制 `0x20`），后接 Varint 整数：
  - **车身门锁（`0x21701332`）**：`tag20 == 0` 表示已落锁；`tag20 == 2` 表示未锁。
  - **车门开关（`0x21701414~1417`, `0x2170106A`）**：`tag20 == 2` 表示门开启；`tag20 == 4` 表示门关闭。

---

## 4. 主题设计器（Designer）与自动化（Autotask）对接

### 4.1 在 `dim-theme.json` 中使用车况数据

```json
{
  "type": "text",
  "name": "gear_status",
  "x": 960,
  "y": 280,
  "bind": "{{vehicle.gear}}档 · {{vehicle.driveModeLabel}}",
  "color": "$accent",
  "size": 36,
  "align": "center"
},
{
  "type": "vehicle_gauge",
  "name": "rpm_gauge",
  "x": 260,
  "y": 220,
  "size": 280,
  "valueBind": "vehicle.rpm",
  "min": 0,
  "max": 8000,
  "strokeWidth": 16,
  "color": "$muted",
  "highlightColor": "$accent",
  "warnThreshold": 6500,
  "warnDirection": "above",
  "warnColor": "#FF3B30"
}
```

### 4.2 自动裁剪悬空分隔符机制
当某项车况为空（例如停车熄火时 `vehicle.tempAmbient` 未就绪或机油温度未报），`DimTemplateBinder` 具有自动语义修剪机制：
- 模板：`"{{vehicle.driveModeLabel}} · {{vehicle.gear}}档 · 车外 {{vehicle.tempAmbient}}℃"`
- 若三项全空，输出为空字符串 `""`，**不会残留多余圆点 `·` 或孤立单位 `℃`**；
- 若仅档位存在，智能修剪输出 `"P档"`。
