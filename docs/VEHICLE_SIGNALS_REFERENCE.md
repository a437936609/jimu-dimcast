# 领克 820A 车载全量信号字典与读取规范 · 积木仪表投屏引擎

> **工程定位**：`com.uestcit.jimu.dimcast`（版本号 ≥ `1.5.8`，`versionCode ≥ 158`）  
> **适用平台**：领克 05 / 01 / 02 / 03 等高通骁龙 820A 平台车机（`dcy11_a1`，Android 9 SDK 28）  
> **更新时间**：2026-12-25（已完成 743/744-ALL 缺失 17 个 AdaptAPI 常量专项清理，保留 `dim-theme/v1` 契约并将 AQI 分级改为国标 HJ 633-2012 分档派生）

> [!WARNING]
> **820A DCY11-753 不可用信号（33 项 `dcy11Supported: false`）**：
> 以下信号在实车字节码与 VHAL 核验中已确认无源、为 `mTimestamp=0` 假桩值或 OEM 构造函数写死 `0`，网页设计器默认隐藏并输出 warning；其中 **17 项**在 `743`/`744-ALL` `ecarx.adapterapi.jar` 常量表中缺失且在 `743`/`744-ALL`/`751`/`753` 字节码中均为 0 实现，`DimVehicleObserver` 已移除对应 AdaptAPI 采集（保留 `dim-theme/v1` token 供后续替代源接入）：
> - **动力与车身（7 项）**：`vehicle.gear`、`vehicle.rpm`、`vehicle.coolantTemp`、`vehicle.handbrake`、`vehicle.allLocked`、`vehicle.lockLabel`、`vehicle.engineState`
> - **行程与油温（4 项）**：`vehicle.tripDistDayKm`（恒 0）、`vehicle.tripDistEleKm`（恒 0）、`vehicle.tripDistFuelKm`（恒 0）、`vehicle.oilTemp`（假桩 101℃）
> - **踏板与动态（4 项）**：`vehicle.acceleratorPct`、`vehicle.brakePct`、`vehicle.steeringAngle`、`vehicle.accel`
> - **安全带与占位（7 项）**：`vehicle.beltDriver`、`vehicle.beltPassenger`、`vehicle.beltUnbuckled`、`vehicle.passengerOccupied`、`vehicle.beltRow2Left`、`vehicle.beltRow2Center`、`vehicle.beltRow2Right`
> - **故障报警（2 项，2026-12-25 新增标注）**：`vehicle.warnSteeringFault`、`vehicle.warnTransmissionFault`
> - **车灯与 AutoHold（9 项）**：`vehicle.lightLeftTurn`、`vehicle.lightRightTurn`、`vehicle.hazard`、`vehicle.lightHighBeam`、`vehicle.lightLowBeam`、`vehicle.lightPosition`、`vehicle.lightFogFront`、`vehicle.lightFogRear`、`vehicle.autoHold`
>
> **跨代说明**：`743` 与 `744-ALL` 的 `ecarx.adapterapi.jar` 字节一致（`SHA-256: 73abd29da53ed4f1…`）；`744-ALL` `AdaptapiService.apk` 另缺 `PA_CP_Door*` / `PA_CP_TrSts`（2,006 vs `753` 2,131 条 PA 信号），经 `getPropertyList()` 自动回落 `BCM_FUNC_DOOR`，详见后续跨代专项。
>
> **PHEV/EV 保留信号（正常暴露，不受上述清单影响）**：`vehicle.evPct`、`vehicle.rangeEvKm`（待 `TS_DTEHVBattIndicated` 接入）、`vehicle.avgEle`、`vehicle.avgFeedback`、`vehicle.tripEle`、`vehicle.tripElePct`、`vehicle.chargeRate`、`vehicle.chargeConnected`、`vehicle.warnEvLow`。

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
| **档位** | `{{vehicle.gear}}` | - | VHAL `GEAR_SELECTION (0x11400400)`<br>VHAL `CURRENT_GEAR (0x11400401)`<br>兜底: AdaptAPI `SENSOR_GEAR (0x200200)` | **On-Change** + 250ms 兜底 | VHAL 须同时满足 `status == 0` 且 `timestamp > 0`（DCY11-753 上为 `mTimestamp=0` 假桩值 `4=P`，已过滤显示 `--`；`SensorImpl` 无实现） |
| **发动机转速** | `{{vehicle.rpm}}` | `vehicle.rpm` | AdaptAPI `SENSOR_RPM (0x100900)`<br>兜底: VHAL `ENGINE_RPM (0x11600305)` | `ISensor` `RATE_NORMAL` + VHAL 10Hz + 250ms/1000ms 兜底 | VHAL 须 `timestamp > 0`（DCY11-753 上为 `mTimestamp=0` 假桩值 `0.0`，已过滤显示 `--`；`SensorImpl` 无实现） |
| **驾驶模式** | `{{vehicle.driveMode}}` | - | AdaptAPI `ICarFunction` 功能号 `0x22010100` | `IFunctionValueWatcher` + 250ms/1000ms 兜底 | 归一化英文模式码（如 `OFFROAD`/`SPORT`/`ECO`/`eAWD`；未知值回退原始十进制字符串） |
| **驾驶模式名称** | `{{vehicle.driveModeLabel}}` | - | 同上 | 同上 | `0x22010101→经济`, `..02→舒适`, `..03→运动`, `..04/13→越野 (OFFROAD)`, `..06→纯电`, `..07→混动`, `..08→性能`, `..09→雪地`, `..12→智能四驱 (eAWD)` 等 |
| **总里程** | `{{vehicle.odometerKm}}` | `vehicle.odometerKm` | AdaptAPI `SENSOR_ODOMETER (0x100700)`<br>兜底: VHAL `PERF_ODOMETER (0x11600204)` | 慢周期兜底 (5000ms) | 单位 `km`，范围 `0 ~ 2,000,000` |
| **电子手刹** | `{{vehicle.handbrake}}` | - | AdaptAPI `SENSOR_HANDBRAKE (0x200300)`<br>兜底: VHAL `PARKING_BRAKE_ON (0x11200402)` | VHAL **On-Change** + 5000ms 兜底 | VHAL 须 `timestamp > 0`（DCY11-753 上 `0x11200402` 为 `mTimestamp=0` 假桩值 `true`，已过滤防假 `HB:拉起`） |

### 2.2 能源与能耗（Fuel, EV, Battery & Trip）

| 信号名称 | 模板 Token / 绑定 Key | 数值 Bind | 底层来源与常量定义 | 采样模式与频率 | 单位换算 / 映射逻辑 |
|---|---|---|---|---|---|
| **油量百分比** | `{{vehicle.fuelPct}}` | `vehicle.fuelPct` | AdaptAPI `SENSOR_FUEL_LEVEL (0x100600)`<br>兜底: VHAL `FUEL_LEVEL (0x11600307)` | 慢周期 (5000ms) | 底层返回剩余油量 `mL`。读取 `FLT_INFO_FUEL_CAPACITY` 或默认 `55000 mL` 计算 |
| **电量百分比** | `{{vehicle.evPct}}` | `vehicle.evPct` | AdaptAPI `SENSOR_EV_BATTERY_LEVEL (0x100A00)`<br>兜底: VHAL `EV_BATTERY_LEVEL (0x11600309)` | 慢周期 (5000ms) | 纯油车返回 `-1`，跳过 VHAL（防假100%）；PHEV/HEV 计算 `0 ~ 100%` |
| **综合续航** | `{{vehicle.rangeKm}}` | `vehicle.rangeKm` | AdaptAPI `SENSOR_ENDURANCE_MILEAGE (0x100800)`<br>兜底: VHAL `RANGE_REMAINING (291504904)` | 慢周期 (5000ms) | 单位 `km`；失效时回落 `fuelR + evR` |
| **燃油续航** | `{{vehicle.rangeFuelKm}}` | `vehicle.rangeFuelKm` | 已移除 `SENSOR_ENDURANCE_FUEL (0x101800)`；当前由 `rangeKm` 兜底（候选 `TS_DTEIndicated`） | 慢周期 (5000ms) | 非 EV 时回落 `rangeKm`，单位 `km` |
| **纯电续航** | `{{vehicle.rangeEvKm}}` | `vehicle.rangeEvKm` | 已移除 `SENSOR_ENDURANCE_EV (0x101900)`（743/744 缺失且 751/753 0 实现；候选 `TS_DTEHVBattIndicated`） | 保留 token | 当前输出 `NaN`（待 PHEV 私有 VHAL 接入） |
| **平均油耗** | `{{vehicle.avgFuel}}` | `vehicle.avgFuel` | `ITripData.IAvgEnergyInfo.getAvgFuelConsumption()` | `ITripListener` + 5000ms 兜底 | 单位 `L/100km` |
| **平均电耗** | `{{vehicle.avgEle}}` | `vehicle.avgEle` | `ITripData.IAvgEnergyInfo.getAvgEleConsumption()` | `ITripListener` + 5000ms 兜底 | 单位 `kWh/100km` |
| **能量回收** | `{{vehicle.avgFeedback}}` | `vehicle.avgFeedback` | `ITripData.IAvgEnergyInfo.getAvgEnergyFeedback()` | `ITripListener` + 5000ms 兜底 | 单位 `kWh` |
| **小计油耗** | `{{vehicle.tripFuel}}` | `vehicle.tripFuel` | `ITripData.IDrivingInfo.getTripFuelConsumption()` | `ITripListener` + 5000ms 兜底 | **已核验**：单位为本次**总升数 `L`**（`avg * km / 100`），非 `L/100km` |
| **小计电耗** | `{{vehicle.tripEle}}` | `vehicle.tripEle` | `ITripData.IDrivingInfo.getTripEleConsumption()` | `ITripListener` + 5000ms 兜底 | **已核验**：单位为本次**总 `kWh`**（`avg * km / 100`），非 `kWh/100km` |
| **小计里程** | `{{vehicle.tripDistKm}}` | `vehicle.tripDistKm` | `ITripData.IDrivingInfo.getTripDistance()` | `ITripListener` + 5000ms 兜底 | **已核验**：底层返回**米**（`TsOdometerTripMeter2 * 1000`），引擎 `/ 1000f` 转为 `km` |
| **当日里程** | `{{vehicle.tripDistDayKm}}` | `vehicle.tripDistDayKm` | `ITripData.IDrivingInfo.getTripDistanceInCurrentDay()` | `ITripListener` + 5000ms 兜底 | 单位 `km`（DCY11-753 OEM 构造函数写死 `0`） |
| **纯电比例** | `{{vehicle.tripElePct}}` | `vehicle.tripElePct` | `ITripData.IDrivingInfo.getEleDrivingPercentage()` | `ITripListener` + 5000ms 兜底 | 单位 `%` |
| **纯电/燃油行程** | `{{vehicle.tripDistEleKm}}` / `{{vehicle.tripDistFuelKm}}` | 同左 | `getTripDistanceByEle()` / `getTripDistanceByFuel()` | `ITripListener` + 5000ms 兜底 | 单位 `km`（DCY11-753 OEM 构造函数写死 `0, 0`） |
| **本次行驶时长** | `{{vehicle.tripDurationSec}}` | `vehicle.tripDurationSec` | `ITripData.IDrivingInfo.getTripDuration()` | `ITripListener` + 5000ms 兜底 | **已核验**：底层返回**毫秒**（`((h*60+m)*60)*1000L`），引擎 `/ 1000L` 转为秒 `s` |
| **机油温度** | `{{vehicle.oilTemp}}` | `vehicle.oilTemp` | VHAL `ENGINE_OIL_TEMP (0x11600304)` | 慢周期 (5000ms) | 单位 `°C`；须 `timestamp > 0`（DCY11-753 上为 `mTimestamp=0` 假桩值 `101.0`，已过滤显示 `--`） |
| **充电功率** | `{{vehicle.chargeRate}}` | `vehicle.chargeRate` | VHAL `EV_BATTERY_INSTANTANEOUS_CHARGE_RATE`（动态探测） | 慢周期 (5000ms) | 单位 `kW` |
| **充电枪状态** | `{{vehicle.chargeConnected}}` | - | VHAL `EV_CHARGE_PORT_CONNECTED`（动态探测） | 慢周期 (5000ms) | `true→已连接`, `false→未连接` |

### 2.3 底盘、安全与胎压（Chassis, Safety & TPMS）

| 信号名称 | 模板 Token / 绑定 Key | 数值 Bind | 底层来源与常量定义 | 采样模式与频率 | 单位换算 / 映射逻辑 |
|---|---|---|---|---|---|
| **左前胎压** | `{{vehicle.tireFL}}` | `vehicle.tireFL` | AdaptAPI `TPMS.getTireState(1).getPressure()` | `ITireStateMonitor` + 2s 兜底 | 单位 `kPa`。过滤 `1.4E-45`；独立 30s TTL（**禁止跨轴复制**） |
| **右前胎压** | `{{vehicle.tireFR}}` | `vehicle.tireFR` | AdaptAPI `TPMS.getTireState(3).getPressure()` | `ITireStateMonitor` + 2s 兜底 | 同上，超期显示 `--` |
| **左后胎压** | `{{vehicle.tireRL}}` | `vehicle.tireRL` | AdaptAPI `TPMS.getTireState(2).getPressure()` | `ITireStateMonitor` + 2s 兜底 | 同上 |
| **右后胎压** | `{{vehicle.tireRR}}` | `vehicle.tireRR` | AdaptAPI `TPMS.getTireState(4).getPressure()` | `ITireStateMonitor` + 2s 兜底 | 独立 30s TTL（已移除 `readTire(0)` 与跨轴复制）；超期显示 `--` |
| **胎压报警** | `{{vehicle.tireWarn}}` | - | AdaptAPI `TPMS.getTireState(i).getTireWarning()` | `ITireStateMonitor` + 2s 兜底 | `0→正常, 1→轻警示, 2→重警示, 3→传感器故障` |
| **冷却水温** | `{{vehicle.coolantTemp}}` | `vehicle.coolantTemp` | AdaptAPI `SENSOR_COOLANT_TEMP (0x100F00)` | 慢周期 (5000ms) | 底层半度单位，`raw / 2.0`，单位 `°C` |
| **方向盘转角** | `{{vehicle.steeringAngle}}` | `vehicle.steeringAngle` | 已移除 AdaptAPI `SENSOR_STEERING_ANGLE (0x101000)`（743/744 缺失、撞 `ISystemMode` 且 751/753 0 实现） | 保留 token | 当前输出 `NaN`（待私有 VHAL / OBD） |
| **纵向加速度** | `{{vehicle.accel}}` | `vehicle.accel` | 已移除 AdaptAPI `SENSOR_CAR_ACCEL (0x101700)`（743/744 缺失且 751/753 0 实现） | 保留 token | 当前输出 `NaN`（后续可由 `Δspeed/Δt` 或 IMU/OBD 派生） |
| **油门开度** | `{{vehicle.acceleratorPct}}` | `vehicle.acceleratorPct` | 已移除 AdaptAPI `SENSOR_ACCELERATOR_DEPTH (0x101400)`（743/744 缺失且 751/753 0 实现） | 保留 token | 当前输出 `NaN`（待私有 VHAL / OBD） |
| **刹车行程** | `{{vehicle.brakePct}}` | `vehicle.brakePct` | 已移除 AdaptAPI `SENSOR_BRAKE_DEPTH (0x101300)`（743/744 缺失且 751/753 0 实现） | 保留 token | 当前输出 `NaN`（待私有 VHAL / OBD） |

### 2.4 车身门窗、门锁与微环境（Body, Doors, Locks & Cabin）

| 信号名称 | 模板 Token / 绑定 Key | 数值 Bind | 底层来源与常量定义 | 采样模式与频率 | 单位换算 / 映射逻辑 |
|---|---|---|---|---|---|
| **车门开启布尔** | `{{vehicle.doorOpen}}` | - | VHAL: FL(`0x21701414`), RL(`0x21701415`), FR(`0x21701416`), RR(`0x21701417`), 尾门(`0x21701418` `PA_CP_TrSts`)；非 DCY11 回落 AdaptAPI `BCM_FUNC_DOOR (0x21020100)` | **On-Change** + 2000ms 兜底 | Protobuf Tag 20 解码：`tag20 == 2` 开、`4` 关（严格 `st == 0`）；DCY11 无 `PA_CP_Hood*`，且 `0x2170106A` 实为 `TS_EDT_time2` |
| **车门开启标签** | `{{vehicle.doorLabel}}` | - | 同上 | **On-Change** + 2000ms 兜底 | 多门开启以 `/` 拼接，如 `"主驾门/左后门"`；全关时为空串 |
| **全车落锁布尔** | `{{vehicle.allLocked}}` | - | 仅跨机型兜底: AdaptAPI `BCM_FUNC_DOOR_LOCK (0x21020200)`（DCY11 整车锁 VHAL 待上车核验 `0x16200B02` / `0x21400308`） | `IFunctionValueWatcher` + 2000ms 兜底 | **已纠错**：原 `0x21701332` 实为 `PA_PSET_ActiveProfile`（用户档案），已撤回 |
| **门锁状态标签** | `{{vehicle.lockLabel}}` | - | 同上 | 同上 | `"已落锁"` / `"未锁"`（无有效值时输出 `""`） |
| **四车窗开度** | `{{vehicle.winFL/FR/RL/RR}}` | 同左 | AdaptAPI `BCM_FUNC_WINDOW_POS (0x21030300)` **`getCustomizeFunctionValue(float, zone)`** | `IFunctionValueWatcher` + 2000ms 兜底 | **已纠错**：禁用 `int getFunctionValue`（误读天窗 `PaSpeechRoofCtrl`）；DCY11 上限 127（待上车 U5 标定与 VHAL `200` 的比例关系） |
| **车窗开启布尔** | `{{vehicle.windowOpen}}` | - | 同上 | 同上 | 任一车窗开度 `> 5%` 为 `true` |
| **车窗开启标签** | `{{vehicle.windowLabel}}` | - | 同上 | 同上 | `"左前窗/右前窗/左后窗/右后窗"`，全关时为空串 |
| **室外温度** | `{{vehicle.tempAmbient}}` | `vehicle.tempAmbient` | AdaptAPI `SENSOR_TEMP_AMBIENT (0x100B00)`<br>兜底: VHAL `ENV_OUTSIDE_TEMPERATURE (0x11600703)`<br>兜底: `com.ecarx.smartcloud` 天气服务 | 慢周期 (5000ms) + 天气 10min | 传感器为半度 `raw / 2.0`；保留负号（如 `"-5℃"`） |
| **车内温度** | `{{vehicle.tempIndoor}}` | `vehicle.tempIndoor` | AdaptAPI `SENSOR_TEMP_INDOOR (0x100C00)` | 慢周期 (5000ms) | 公式 `raw / 2.0`，单位 `°C` |
| **室外 AQI** | `{{vehicle.aqiAmbient}}` | `vehicle.aqiAmbient` | AdaptAPI `SENSOR_AQI_AMBIENT (0x100400)`<br>兜底: `com.ecarx.smartcloud` 天气服务 | 慢周期 (5000ms) | 空气质量指数数值（如 `38`） |
| **车内 AQI** | `{{vehicle.aqiIndoor}}` | `vehicle.aqiIndoor` | AdaptAPI `SENSOR_AQI_INDOOR (0x100500)` | 慢周期 (5000ms) | 空气质量指数数值 |
| **AQI 分级** | `{{vehicle.aqiAmbientLevel}}`<br>`{{vehicle.aqiIndoorLevel}}` | - | 已移除 `SENSOR_AQI_LEVEL_* (0x202300/2400)`；改由 `aqiAmbient`（天气兜底）与 `SENSOR_AQI_INDOOR (0x100500)` **按国标 HJ 633-2012 分档派生** | 慢周期 (5000ms) | `0–50→1 优`, `51–100→2 良`, `101–150→3 轻度`, `151–200→4 中度`, `201–300→5 重度`, `>300→6 严重`；*`PaClAqInsideIndex` 量纲待上车复核* |
| **PM2.5 浓度** | `{{vehicle.pm25Ambient}}`<br>`{{vehicle.pm25Indoor}}` | 同左 | AdaptAPI `SENSOR_PM25_AMBIENT (0x100200)`<br>AdaptAPI `SENSOR_PM25_INDOOR (0x100300)` | 慢周期 (5000ms) | 单位 `μg/m³` |
| **车内 CO₂** | `{{vehicle.co2Indoor}}` | `vehicle.co2Indoor` | AdaptAPI `SENSOR_CO2_INDOOR (0x100D00)` | 慢周期 (5000ms) | 单位 `ppm` |
| **雨量感应** | `{{vehicle.rain}}` | `vehicle.rain` | AdaptAPI `SENSOR_RAIN (0x100E00)` | 慢周期 (5000ms) | 感应等级 |
| **空调电源** | `{{vehicle.hvacPower}}` | - | AdaptAPI `HVAC_FUNC_POWER (0x10010100)` | `IFunctionValueWatcher` + 2000ms 兜底 | `"开"` / `"关"` |
| **自动空调** | `{{vehicle.hvacAuto}}` | - | AdaptAPI `HVAC_FUNC_AUTO (0x10010200)` | `IFunctionValueWatcher` + 2000ms 兜底 | `"AUTO"` / `"手动"` |
| **空调风量** | `{{vehicle.hvacFan}}` | `vehicle.hvacFan` | AdaptAPI `HVAC_FUNC_FAN (0x10020100)` | `IFunctionValueWatcher` + 2000ms 兜底 | 档位 `0 ~ 9`；`10=AUTO`（`FAN_SPEED_LEVEL_AUTO`） |
| **空调内外循环** | `{{vehicle.hvacCirc}}` | - | AdaptAPI `HVAC_FUNC_CIRC (0x10030100)` | `IFunctionValueWatcher` + 2000ms 兜底 | `"内循环"` / `"外循环"` / `"自动循环"` |
| **主副驾温控** | `{{vehicle.hvacTempDriver}}`<br>`{{vehicle.hvacTempPass}}` | 同左 | AdaptAPI `HVAC_FUNC_TEMP (0x10060100)` **`getCustomizeFunctionValue(float, Zone 1/4)`** | `IFunctionValueWatcher` + 2000ms 兜底 | 仅 float 方法实现（`PaClTempLeft/Right`）；设定温度 `10 ~ 40°C`（待 U7 复核 `isFunctionSupported(zone)`） |
| **原车天气扩展** | `{{weather.phenomena/humidity/code/city}}` | `weather.humidity` | `com.ecarx.smartcloud` `IWeather` AIDL | 10min（失败 60s 重试） | 现象/湿度(%)/图标码/城市名 |

### 2.5 动力状态与故障报警（Powertrain State & Alerts）

| 信号名称 | 模板 Token / 绑定 Key | 数值 Bind | 底层来源与常量定义 | 采样模式与频率 | 单位换算 / 映射逻辑 |
|---|---|---|---|---|---|
| **发动机状态** | `{{vehicle.engineState}}` | - | 已移除 AdaptAPI `SENSOR_ENGINE_STATE (0x201600)`（743/744 缺失且 751/753 0 实现） | 保留 token | 当前输出 `""`（待真实 RPM / 点火态 / OBD 推导） |
| **点火状态** | `{{vehicle.ignitionState}}` | - | AdaptAPI `SENSOR_IGNITION_STATE (0x200100)` | 慢周期 (5000ms) | `"锁车"` / `"OFF"` / `"ACC"` / `"ON"` / `"START"` / `"行驶"`（DCY11 实测：`USAGE_MODE_STATUS=13 DRIVING` 在车辆就绪静止挂 P 时亦为 `13`） |
| **机油油位** | `{{vehicle.oilLevel}}` | - | AdaptAPI `SENSOR_ENGINE_OIL_LEVEL (0x200400)` | 慢周期 (5000ms) | `"正常"` / `"偏低"` / `"过低"` / `"过高"` |
| **安全带状态** | `{{vehicle.beltDriver}}`<br>`{{vehicle.beltPassenger}}`<br>`{{vehicle.beltRow2Left/Right/Center}}` | - | 主/副驾保留 AdaptAPI `0x201200/201300`；**二排 `0x201800/1900/1A00` 已移除**（743/744 缺失且 751/753 0 实现） | 慢周期 (5000ms) | `"已系"` / `"未系"`；二排当前输出 `""`（待 U16 私有 VHAL / OBD） |
| **副驾乘员占位** | `{{vehicle.passengerOccupied}}` | - | 已移除 AdaptAPI `SENSOR_SEAT_OCC_PASSENGER (0x203400)`（743/744 缺失且 751/753 0 实现） | 保留 token | 当前输出 `false`（待 U16 私有 VHAL / OBD） |
| **未系安全带** | `{{vehicle.beltUnbuckled}}` | - | 同上 | 慢周期 (5000ms) | 当前仅依据主驾未系判定 |
| **低燃油报警** | `{{vehicle.warnFuelLow}}` | - | AdaptAPI `SENSOR_WARN_FUEL_RED (0x300100)` | 慢周期 (5000ms) | 有警示返回 `"报警"`，否则为空串 |
| **动力低电报警** | `{{vehicle.warnEvLow}}` | - | AdaptAPI `SENSOR_WARN_EV_BATTERY_LOW (0x300200)` | 慢周期 (5000ms) | 有警示返回 `"报警"`，否则为空串 |
| **机油压力报警** | `{{vehicle.warnOilPressure}}` | - | AdaptAPI `SENSOR_WARN_ENGINE_OIL_PRESSURE (0x300300)` | 慢周期 (5000ms) | 有警示返回 `"报警"`，否则为空串 |
| **水温过高报警** | `{{vehicle.warnCoolantHigh}}` | - | AdaptAPI `SENSOR_WARN_ENGINE_COOLANT_TEMP_HIGH (0x300400)` | 慢周期 (5000ms) | 有警示返回 `"报警"`，否则为空串 |
| **变速箱温报警** | `{{vehicle.warnTransTempHigh}}`| - | AdaptAPI `SENSOR_WARN_TRANSMISSION_TEMP_HIGH (0x300500)` | 慢周期 (5000ms) | 有警示返回 `"报警"`，否则为空串 |
| **变速箱/转向故障** | `{{vehicle.warnTransmissionFault}}` / `{{vehicle.warnSteeringFault}}` | - | 已移除 AdaptAPI `0x300600` / `0x300700`（743/744 缺失且 751/753 0 实现；已标 `dcy11Supported: false`） | 保留 token | 当前输出 `""`（待 DTC / UDS / 私有 VHAL） |
| **活动报警总开关**| `{{vehicle.warnActive}}` | - | 上述 7 项报警综合判定 | 慢周期 (5000ms) | 任一报警活动时为 `true` |

### 2.6 车灯与信号指示（Lighting & Indicators，Phase 6 实车拓展）

| 信号名称 | 模板 Token / 绑定 Key | 数值 Bind | 底层来源与常量定义 | 采样模式与频率 | 单位换算 / 映射逻辑 |
|---|---|---|---|---|---|
| **左转向灯** | `{{vehicle.lightLeftTurn}}` | - | 仅 VHAL `TURN_SIGNAL_STATE (0x11400408)` 动态门控（已移除 AdaptAPI `BCM_FUNC_LIGHT_LEFT_TRUN_SIGNAL`） | **On-Change** + 2000ms 兜底 | `true` 为闪烁激活，`false` 为关闭（5s TTL 防粘连） |
| **右转向灯** | `{{vehicle.lightRightTurn}}` | - | 仅 VHAL `TURN_SIGNAL_STATE (0x11400408)` 动态门控（已移除 AdaptAPI `BCM_FUNC_LIGHT_RIGHT_TRUN_SIGNAL`） | **On-Change** + 2000ms 兜底 | 同上 |
| **危险双闪报警灯** | `{{vehicle.hazard}}` | - | VHAL `HAZARD_LIGHTS_STATE (0x11400403)`<br>AdaptAPI `BCM_FUNC_LIGHT_HAZARD_FLASHERS (553979648)` | **On-Change** + 2000ms 兜底 | 同上 |
| **远光灯** | `{{vehicle.lightHighBeam}}` | - | VHAL `HIGH_BEAM_LIGHTS_STATE (0x1140040B)`<br>AdaptAPI `BCM_FUNC_LIGHT_MAIN_BEAM (553976320)` | **On-Change** + 2000ms 兜底 | 同上 |
| **近光灯** | `{{vehicle.lightLowBeam}}` | - | VHAL `HEADLIGHTS_STATE (0x1140040A)`<br>AdaptAPI `BCM_FUNC_LIGHT_DIPPED_BEAM (553976064)` | **On-Change** + 2000ms 兜底 | 同上 |
| **示廓灯/位置灯** | `{{vehicle.lightPosition}}` | - | AdaptAPI `BCM_FUNC_LIGHT_FRONT_POSITION_LAMPS (553977856)` | `IFunctionValueWatcher` + 2000ms 兜底 | `true` 为位置灯亮起 |
| **前雾灯** | `{{vehicle.lightFogFront}}` | - | AdaptAPI `BCM_FUNC_LIGHT_FRONT_FOG_LAMPS (553976832)` | `IFunctionValueWatcher` + 2000ms 兜底 | `true` 为前雾灯开启 |
| **后雾灯** | `{{vehicle.lightFogRear}}` | - | AdaptAPI `BCM_FUNC_LIGHT_REAR_FOG_LAMPS (553977088)` | `IFunctionValueWatcher` + 2000ms 兜底 | `true` 为后雾灯开启 |

### 2.7 底盘控制与限速（Chassis Control & TSR，Phase 6 实车拓展）

| 信号名称 | 模板 Token / 绑定 Key | 数值 Bind | 底层来源与常量定义 | 采样模式与频率 | 单位换算 / 映射逻辑 |
|---|---|---|---|---|---|
| **自动驻车 AutoHold** | `{{vehicle.autoHold}}` | - | AdaptAPI `SETTING_FUNC_AUTO_HOLD (537265152)` | `IFunctionValueWatcher` + 2000ms 兜底 | 仅接受 `0..2`；无源/哨兵值返回 `-1`（`""` / UI 显示 `--`），有效值返回 `"保持"` / `"待命"` / `"关"` |
| **ESC 运动模式** | `{{vehicle.escMode}}` | - | AdaptAPI `SETTING_FUNC_ESC_SPORT_MODE (537002752)` | `IFunctionValueWatcher` + 2000ms 兜底 | 过滤哨兵值 `253/254/255`；返回 `"正常"` / `"运动"` / `"关闭"` |
| **陡坡缓降 HDC** | `{{vehicle.hdc}}` | - | AdaptAPI `SETTING_FUNC_HDC_SWITCH (537265408)` | `IFunctionValueWatcher` + 2000ms 兜底 | `true` 为陡坡缓降开启 |
| **限速标志 TSR** | `{{vehicle.speedLimit}}` | `vehicle.speedLimit` | AdaptAPI `SETTING_FUNC_SPEED_LIMITATION (537067776)` (`getCustomizeFunctionValue` / `[20..200]`)<br>兜底: 高德电子眼限速 `naviCameraSpeed` | 中周期 (2000ms) | `0` 视作无信号（输出 `""` / fallback）；过滤开关值 `1` |
| **超速告警状态** | `{{vehicle.speeding}}` | - | `speedLimit > 0 && (speedKmh > speedLimit + 2.0f \|\| (prev && speedKmh > speedLimit))` | 计算属性 | `+2.0 km/h` 滞回死区 |

### 2.8 舒适系统与智能网联（Comfort & Connectivity，Phase 6 实车拓展）

| 信号名称 | 模板 Token / 绑定 Key | 数值 Bind | 底层来源与常量定义 | 采样模式与频率 | 单位换算 / 映射逻辑 |
|---|---|---|---|---|---|
| **座椅加热（主/副）** | `{{vehicle.seatHeatDriver}}`<br>`{{vehicle.seatHeatPass}}` | `vehicle.seatHeatDriver`<br>`vehicle.seatHeatPass` | AdaptAPI `HVAC_FUNC_SEAT_HEATING (268763648)` (Zone 1/4) | `IFunctionValueWatcher` + 2s 兜底 | `0=关, 1=低, 2=中, 3=高, 4=AUTO` |
| **座椅通风（主/副）** | `{{vehicle.seatVentDriver}}`<br>`{{vehicle.seatVentPass}}` | `vehicle.seatVentDriver`<br>`vehicle.seatVentPass` | AdaptAPI `HVAC_FUNC_SEAT_VENTILATION (268763392)` (Zone 1/4) | `IFunctionValueWatcher` + 2s 兜底 | `0=关, 1=低, 2=中, 3=高, 4=AUTO` |
| **方向盘加热** | `{{vehicle.steeringHeat}}` / `{{vehicle.steeringHeatLevel}}` | `vehicle.steeringHeatLevel` | AdaptAPI `HVAC_FUNC_STEERING_WHEEL_HEAT (269025536)` | `IFunctionValueWatcher` + 2s 兜底 | `0=关, 1=低, 2=中, 3=高, 4=AUTO`；非 0 时 `steeringHeat=true` |
| **全景天窗开度/开启** | `{{vehicle.sunroofPos}}`<br>`{{vehicle.sunroofOpen}}` | `vehicle.sunroofPos` | AdaptAPI `BCM_FUNC_SUNROOF_TILT (553845760)`（试探 `ZONE_ROOF_TOP=0x10000000`，回落 `0`） | `IFunctionValueWatcher` + 2s 兜底 | 开度 `0 ~ 100%`（zone 与语义待 820A 实车确认） |
| **车载无线充电 WPC** | `{{vehicle.wpcState}}` | - | `IWpc.CHARGE_STATE_* = 0x26020101..0x26020109`（`0x26010101` 实为 `WORK_MODE_AUTO`）；代码保留 `WPC_FUNC_CHARGE_STATES (0x26020100)` 作兼容 | 待迁 `WPC.create()` | `0x26020101..02→0`、`03→1`、`04→2`、`05..09→3`；DCY11 待核对 `WPCImp.getWpcState()` 枚举 |
| **车机蜂窝网络信号** | `{{vehicle.cellularSignal}}` | `vehicle.cellularSignal` | `TelephonyManager` + `PhoneStateListener.LISTEN_SIGNAL_STRENGTHS` | 事件监听 | 信号格数 `0 ~ 4`，未知 `-1` |
| **手机蓝牙互联与电量** | `{{vehicle.phoneConnected}}`<br>`{{vehicle.phoneBatteryPct}}` | `vehicle.phoneBatteryPct` | Android `BluetoothAdapter`（代码使用 `BluetoothProfile.HEADSET` / `A2DP`） | 轮询 (2000ms) | 连接状态 `"已连接"`/`"未连接"`；手机剩余电量百分比 `0 ~ 100%` |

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

### 3.3 胎压 IEEE 754 极小浮点数 `1.4E-45` 过滤与独立 30s TTL
- **踩坑现象**：偶发单轮休眠或掉线时，`getPressure()` 返回 `Float.MIN_VALUE`（`1.4E-45`）或无效值。
- **解决方案**：
  1. 引入有效胎压门禁区间 `50 kPa <= p < 1000 kPa`；
  2. 每轮独立缓存上次有效压力与告警及各自时间戳（30s TTL，**严禁跨轴复制或用 `readTire(0)` 覆盖单轮**），超期统一输出 `"--"`，确保不掩盖缺气或传感器故障。

### 3.4 领克 OEM 车门与门锁 Protobuf Tag 20 编码
- **协议结构**：领克 DCY11 820A 的 VHAL 车门与门锁属性为私有二进制字节流（`byte[]`），必须按 wire type 逐字段解析。
- **解码规则**：
  - 仅匹配真正的 field 4 varint（tag 字节 `0x20`），后接 Varint 整数：
- **四门开关（`0x21701414~1417`）与尾门（`0x21701418` = `PA_CP_TrSts`）**：`tag20 == 2` 表示门开启；`tag20 == 4` 表示门关闭（尾门具体 tag20 待 U4 上车复核）。DCY11 VHAL 无机盖属性（仅非 DCY11 回落 `BCM_FUNC_DOOR` 时含机盖）。
- **已撤回误认**：`0x2170106A` 实为 `TS_EDT_time2`（tag 6 ASCII `"04:07"`）；`0x21701332` 实为 `PA_PSET_ActiveProfile`（用户档案 ID，已从 `DimVehicleObserver` 移除）。整车锁候选 `0x16200B02`（`DOOR_LOCK`）/ `0x21400308`（`LockgPrsnlSts`）待 U3 上车确认。

### 3.5 2026-12-23 字节码核验与 ICE / PHEV 跨车型兼容规范
- **完整总账**：参见 [车机可读数据能力全量汇总-820A-DCY11-753.md](../../docs/车机可读数据能力全量汇总-820A-DCY11-753.md)（含清单 A 已确定可用、清单 B 空桩/误用、清单 C 待上车确认 U1–U20 与一次排查 `adb` 命令）。
- **动态能力门控（保留 PHEV 混动兼容）**：
  - `DimVehicleObserver` 启动时通过 `CarPropertyManager.getPropertyList()` 建立 `supportedVhalProps` 集合：在 820A DCY11-753 燃油车上跳过未注册的 6 个 AOSP 默认属性与缺失的 EV 属性（零 WARN 刷屏、零无效 IPC）；在 PHEV 或其他固件上若已注册则自动启用。
  - `ISensor` 通过 `isSensorSupported(int)` 缓存明确返回 `notavailable` 的空桩传感器（60s 自动重探，收到 `onSensorSupportChanged` 立即解除），兼容 PHEV 车型和更高版本 `adapterapi.jar`。
  - **严禁删除** `EV_BATTERY_LEVEL` / `EV_BATTERY_INSTANTANEOUS_CHARGE_RATE` / `EV_CHARGE_PORT_CONNECTED` / `SENSOR_EV_BATTERY_LEVEL` / `SENSOR_ENDURANCE_EV` / `SENSOR_WARN_EV_BATTERY_LOW` / `0x24*` 域等 PHEV 信号定义。

---

## 4. 主题设计器（Designer）与自动化（Autotask）对接

### 4.1 在 `dim-theme.json` 中使用车况数据

```json
{
  "id": "speed_status",
  "type": "text",
  "x": 760,
  "y": 280,
  "w": 400,
  "h": 56,
  "bind": "{{vehicle.driveModeLabel}} · {{vehicle.speed}} km/h",
  "color": "$accent",
  "size": 36,
  "align": "center"
},
{
  "id": "speed_gauge",
  "type": "vehicle_gauge",
  "x": 260,
  "y": 220,
  "w": 280,
  "h": 280,
  "valueBind": "vehicle.speed",
  "min": 0,
  "max": 220,
  "format": "KM/H",
  "strokeWidth": 16,
  "color": "$muted",
  "highlightColor": "$accent",
  "warnThreshold": 120,
  "warnDirection": "above",
  "warnColor": "#FF3B30"
}
```

### 4.2 自动裁剪悬空分隔符机制
当某项车况为空（例如停车熄火时 `vehicle.tempAmbient` 未就绪），`DimTemplateBinder` 具有自动语义修剪机制：
- 模板：`"{{vehicle.driveModeLabel}} · 车外 {{vehicle.tempAmbient}}℃"`
- 若两项全空，输出为空字符串 `""`，**不会残留多余圆点 `·` 或孤立单位 `℃`**；
- 若仅驾驶模式存在，智能修剪输出 `"SPORT"`。
