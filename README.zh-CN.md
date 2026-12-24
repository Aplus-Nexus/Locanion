<div align="center">

<img src="docs/assets/logo.svg" width="96" alt="Locanion 图标">

# Locanion

**免 Root 的 Android 虚拟定位（模拟位置 / Fake GPS）：定点、路线、悬浮摇杆。**
基于 Android 官方模拟位置接口，熄屏不漂移。无广告、无追踪，安装包约 2 MB。

[![Release](https://img.shields.io/github/v/release/Aplus-Nexus/Locanion?sort=semver)](https://github.com/Aplus-Nexus/Locanion/releases/latest)
[![CI](https://github.com/Aplus-Nexus/Locanion/actions/workflows/ci.yml/badge.svg)](https://github.com/Aplus-Nexus/Locanion/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)
![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)
![免 Root](https://img.shields.io/badge/Root-不需要-success)

[English](README.md) · **简体中文** · [项目主页](https://aplus-nexus.github.io/Locanion/zh/)

<img src="docs/assets/screenshot-routes.png" width="300" alt="Locanion 路线编辑界面（红米 K70）">

</div>

---

## Locanion 是什么？

Locanion 是一款开源的 Android 虚拟定位应用，可以把手机位置设成任意坐标。**不需要 Root**，不用解锁 Bootloader，也不用刷 Magisk。它使用 Android 官方的测试位置提供者接口（`LocationManager.addTestProvider`），只需在开发者选项里开一个开关，或执行一条 `adb` 命令。

适合开发和测试 LBS 应用的工程师、QA，也适合想保护真实位置隐私的普通用户。

## 功能

| | |
|---|---|
| **定点模拟** | 长按地图、搜索地点或粘贴坐标即可。GPS、网络、融合三个定位源同时注入，字段齐全（海拔、精度、速度、方向、卫星数）。 |
| **路线模拟** | 点地图添加途经点，或用 OSRM 吸附道路（步行 / 骑行 / 驾车）。支持 GPX/KML 导入导出、速度调节、到终点后停留 / 往返 / 循环、拖动进度和实时 ETA。 |
| **悬浮摇杆** | 在任意应用上方拖动摇杆移动，带定速巡航、5 米微调和 走 / 跑 / 骑 / 车 速度档。 |
| **防漂移** | 前台服务配合 WakeLock，每 200–2000 ms 注入一次；定位源被系统收回会自动恢复。内置 HyperOS / MIUI 防漂移设置向导，逐项关掉会泄露真实位置的设置。 |
| **坐标精准对齐** | 只注入 WGS-84，WGS-84 / GCJ-02 / BD-09 离线互转，在高德、腾讯、天地图上的位置与选点完全一致。 |
| **收藏夹** | 支持分组、置顶、搜索，以及 JSON / CSV 导入导出。 |
| **系统集成** | 通知栏控制、快捷设置磁贴，以及 `geo:` 链接（在任意地图里分享位置，选“用 Locanion 打开”）。 |
| **诊断面板** | 实时显示各定位源读数、注入频率、漂移偏差和异常日志，用来确认没有真实位置泄露。 |

## 隐私

- 无广告、无统计、无崩溃上报，不依赖 Google Play 服务。
- 联网只有两类：**地图瓦片**，以及你主动使用时的**地点搜索与路线规划**。两者都可以换成自建服务。
- 数据只存在本机（Room + DataStore），并关闭了系统备份。

## 快速开始

1. 从 [Releases](https://github.com/Aplus-Nexus/Locanion/releases/latest) 下载 APK 并安装。
2. 授权 Locanion 模拟位置，**任选一种方式**：
   - **在手机上操作**：设置 → 我的设备 → 全部参数 → 连点 *OS 版本* 7 次，打开开发者选项；再进入 更多设置 → 开发者选项 → **选择模拟位置信息应用** → *Locanion*。
   - **用 ADB**：
     ```sh
     adb shell appops set io.locanion android:mock_location allow
     ```
3. 打开 Locanion，按“防漂移设置”清单逐项完成（见下文）。
4. 长按地图任意位置，点 **设为模拟点**。

### 防漂移清单（HyperOS / MIUI / 多数 Android 系统）

位置“跳回去”，通常是因为系统的真实定位来源还在工作。应用内的设置页会逐项引导并自动检测：

| 项目 | 位置 |
|---|---|
| **模拟时关闭 WLAN**（改用移动数据） | 控制中心；WLAN 开着时 Locanion 会提醒 |
| 关闭 WLAN 扫描 | 位置信息 → 位置信息服务 → WLAN 扫描 |
| 关闭蓝牙扫描 | 位置信息 → 位置信息服务 → 蓝牙扫描 |
| 关闭 Google 位置精确度 | 位置信息 → 位置信息服务 → Google 位置信息精确度（仅限装有谷歌服务的手机） |
| 省电策略：无限制 | 应用信息 → 省电策略 → **无限制** |
| 允许自启动 | 手机管家 → 应用管理 → 权限 → 自启动管理 → Locanion |
| 最近任务锁定 | 多任务界面 → 长按 Locanion 卡片 → 🔒 |

WLAN 和蓝牙扫描也可以用 ADB 关闭：

```sh
adb shell settings put global wifi_scan_always_enabled 0
adb shell settings put global ble_scan_always_enabled 0
```

## 工作原理

```
 界面 (Compose) ──► MockController ──► MockLocationService（前台服务 + WakeLock）
                                          │  每 200–2000 ms
                                          ▼
                  TestProviderInjector ──► gps / network / fused 测试定位源
                                          ▲
                LocationProbe（诊断）回读并检测漂移
```

- **运动模型**：定点、路线（折线 + 速度 + 终点行为）和摇杆共用同一个时钟，速度与方向都从实际位移算出。
- **自动恢复**：定位源被系统或其他模拟应用移除、禁用时，下一次心跳会重新添加。
- **干净退出**：停止模拟时移除所有测试定位源，真实 GNSS 立刻接管。

模块：`core:geo`（坐标系、坐标解析、GPX/KML）、`core:mock-engine`、`core:database`、`core:ui`，以及 `feature:{map,routes,favorites,joystick,diagnostics}`。

## 常见问题

<details><summary><b>需要 Root 吗？</b></summary>

不需要。Locanion 使用每台 Android 手机都自带的官方模拟位置接口，不会要求解锁 Bootloader 或刷 Magisk。
</details>

<details><summary><b>位置为什么会跳回真实位置？</b></summary>

WLAN / 蓝牙扫描、Google 位置精确度或省电限制会放进真实定位。请完成应用内的“防漂移设置”。在“诊断”页可以看到是哪个定位源发生了漂移。
</details>

<details><summary><b>微信 / 高德里还是显示真实位置？</b></summary>

这类 App 内置了自己的定位 SDK，会读取附近的 WLAN 热点（以及基站），发到自家服务器查出位置，绕开了 Android 的定位接口。不 Root 的话，任何应用都拦不住这一步。可以这样做：
1. **关闭 WLAN**，改用移动数据，同时保持 WLAN 扫描关闭。
2. **结束该应用**（应用信息 → 结束运行），清掉它缓存的旧位置，再重新打开。
3. 给它**精确位置**权限（仅在使用中允许）。如果只给了大致位置，它用不上 GPS 坐标。
4. 模拟点离真实所在城市太远时，仍可能被基站纠正回去；在本市范围内模拟最稳定。
</details>

<details><summary><b>在国内地图上偏了几百米？</b></summary>

国内地图使用 GCJ-02 坐标系。在 Locanion 地图上选点会自动换算；手动输入坐标时，请选择坐标的来源坐标系（WGS-84 / GCJ-02 / BD-09）。
</details>

<details><summary><b>会被应用检测到吗？</b></summary>

Android 会给模拟位置打上 `isMock` 标记，检查这个标记的应用能够识别出来。Locanion 不做隐藏，因为隐藏需要 Root 或 Hook 框架。
</details>

<details><summary><b>在哪些手机上测试过？</b></summary>

红米 K70（HyperOS）和三星 Galaxy Z Flip 6（One UI、Android 17）。理论上支持 Android 8.0 及以上版本，欢迎在 Issues 里反馈其他机型的情况。
</details>

## 从源码构建

需要 JDK 17 和 Android SDK Platform 37.2。

```sh
git clone https://github.com/Aplus-Nexus/Locanion.git
cd Locanion
./gradlew testDebugUnitTest :app:assembleRelease
```

没有 `keystore.properties` 时，release 包会用 debug 密钥签名。推送 `vX.Y.Z` 标签会触发[发布流水线](.github/workflows/release.yml)，自动构建、签名，并把 APK 和 SHA-256 校验值发布到 Releases。

## 参与贡献

欢迎提交 Bug、机型兼容性反馈和 Pull Request，详见 [CONTRIBUTING.md](CONTRIBUTING.md)。

如果 Locanion 对你有帮助，点个 ⭐ 能让更多人发现它。

## 免责声明

Locanion 用于开发、测试和隐私保护。请遵守当地法律法规及所用应用的服务条款，不要用于欺诈、规避考勤、安全或法律监管。

## 许可证

[MIT](LICENSE) © Locanion contributors。地图数据 © OpenStreetMap 贡献者。
