# Lenovo Legion Y900 11 (TB711FU / beryl) — LineageOS 24.0 device tree

社区移植的 Lenovo Legion Y900 11（TB711FU，代号 beryl）LineageOS 24.0（Android 17）设备树：含内核预编译仓库引用、设置拓展应用（LED 灯效 / 杜比音效 / 屏幕刷新率 / 平行视窗）、自动亮度与屏幕圆角 RRO 覆盖层，以及 bring-up 工具。

> 非官方、非 Lenovo / LineageOS 官方项目；第三方社区移植。刷机有风险，请自行评估并自担。系统 SELinux 为 Enforcing（强制模式，详见下方「SELinux 状态」）。

---

## 设备规格

| 项目 | 规格 |
|---|---|
| 型号 | Lenovo Legion Y900 11（TB711FU，代号 beryl，Wi-Fi 版） |
| 屏幕 | 11.1" 3:2 IPS，3840×2560（自然竖屏 2560×3840），144Hz，400dpi |
| SoC | MediaTek Dimensity 9500s（MT6991） |
| GPU | Mali（vulkan.mali） |
| 内存 / 存储 | 8/12GB RAM；128/256/512GB UFS + microSD |
| 电池 / 音频 | 11000mAh、68W；USB-C 3.2；4 扬声器；Dolby Atmos；后置 RGB 灯带（aw22xxx_led） |
| 内核 | 6.6.118-android15-8 GKI（boot v4 / vendor_boot v4，4K page） |
| 原厂系统 | ZUXOS 2.5.11.118（Android 17 / SDK 37，user 构建）；Virtual A/B（super 23GiB、7 个逻辑分区）、erofs |

## 当前状态（2026-12-25）

**可开机运行**（当前版本 24.0-20261223；整包发布 `TB711FU-LineageOS-24.0-20261223.7z`，构建 2026-12-23 21:03:00），采用 T4 组合（原生 vendor 侧 + 本树 system 侧）：

- bootloader 阶段：原厂 `boot` / `init_boot` / `vendor_boot` / `dtbo` + 本树生成的 `vbmeta` / `vbmeta_system` / `vbmeta_vendor`（flags=3）
- fastbootd 阶段：本树 `system` / `system_ext` / `product` + 原厂 `vendor` / `vendor_dlkm` / `system_dlkm` / `odm_dlkm`

已工作：进入 LineageOS 24.0 桌面；ADB（普通 + userdebug 的 `adb root`）；Wi-Fi / 蓝牙 / 144Hz 显示 / 触摸 / 音频 / 相机（厂商 HAL）/ 传感器 / 电池充电 / 存储 / USB / 手势导航；以及本树的设置拓展：

| 扩展 | 位置 | 说明（详见各自 README） |
|---|---|---|
| LED 灯效 | `ledcontrol/`、`sepolicy_ext/` | `com.lenovo.ledcontrol` 设置应用 + system_server 桥（ILedEffect）：6 类触发器（手动 / 音乐律动 / 应用状态 / 通知 / 充电 / 常亮）、14 种样式、颜色/亮度/方向/速度；原生 Settings 风格页面（设置 → 系统 → LED 灯效）；常驻引擎服务、无桌面图标/通知 |
| 杜比音效 | `dolby/`、`sepolicy_ext/` | `com.lenovo.dolbysettings` 设置应用（设置 → 提示音和振动 → 杜比音效）+ system_server 桥：总开关、5 场景模式、GEQ 5 段 / 智能均衡 / 音效强度 / 对白增强、扬声器/耳机分组、游戏 tuning；开机 early-boot 由 init 将 stereo 音频策略 bind-mount 到 `/vendor/etc`（无自建 SELinux 域） |
| 屏幕刷新率 | `refreshcontrol/` | `com.lenovo.refreshcontrol` 设置页（设置 → 显示 → 屏幕刷新率）：自动 / 144Hz / 120Hz / 60Hz（写 `Settings.System` 的 `min_refresh_rate`+`peak_refresh_rate`；“锁死”语义；自动=删除两键=原厂行为） |
| 平行视窗 / 强制横屏 | `parallelview/`、`frameworks-base-parallel-view.patch` | `com.lenovo.parallelview` 设置页（设置 → 显示 → 其他显示控件 → 平行视窗）：逐应用三模式——**应用原生**（默认）/ **强制横屏**（仅设备横屏时强制横屏）/ **平行视窗**（同应用双栏：竖屏保持原生、首次进入先全宽再拆两栏、右栏内继续导航留在右栏；等分、左→右、`FINISH_NEVER`）；数据 `Settings.Secure.parallel_view_modes`。基于 Activity Embedding 引擎（app 进程 Jetpack `SplitController`）+ `parallelview/frameworks-base-parallel-view.patch` 框架补丁 |
| 应用商店（AppMarket） | `appmarket/` | `top.nkbe.appmarket` v2.6.1（305）系统特权应用（`/system_ext/priv-app/AppMarket`，`appmarket/README.md`）：系统特权静默安装（`USER_ACTION_NOT_REQUIRED`）、统一发布签名（与 GitHub Release 同密钥 `1446d153…`，可覆盖安装/应用内更新） |
| 人脸解锁（系统） | `faceunlock/`、`packages/apps/Settings` 补丁 | 设置 → 安全与隐私 → 设备解锁 → 人脸解锁（录入 + 锁屏人脸解锁）；修复录入时 Settings 预览相机与 MTK/ArcSoft face HAL 抢相机的冲突（`config_face_enroll_hal_owns_camera=false→true`，HAL 自管相机预览，`enrollWithOptions` 传 Surface）；需先设锁屏密码；实测录入 10.1s、锁屏解锁 1.4–2.0s（2026-12-18）。补丁 `faceunlock/settings-face-enroll-hal-owns-camera.patch` |
| 双击亮屏 / 皮套休眠 | `dt2w-lid/`、`rro/TB711FULidOverlay/` | 「双击亮屏」`Settings.System double_tap_enable`（默认 1；`PhoneWindowManager` 写 `/proc/gesture_control` 武装 Novatek 手势模式，双击 `KEY_WAKEUP` 亮屏；SELinux 新类型 `proc_gesture_control`）；「皮套模式」静态 RRO 使 `config_lidControlsSleep=true` → 原生 `lid_behavior`（新库默认 1：合盖休眠/开盖亮屏；老库需设置一次）；设置 → 显示 两个开关；补丁 `dt2w-lid/*.patch` |
| 自动亮度曲线 | `rro/TB711FUBrightnessOverlay/` | 设置风格 RRO：补回 18 档 lux / 19 值、去抖 600/1000ms、采样 100ms、ramp 120、Dim 0.10 |
| 圆角覆盖层 | `rro/TB711FUCornerOverlay/`、`cornertest/` | 14dp（35px @400dpi）屏幕圆角 overlay；`cornertest` 可调半径圆角测试应用 |
| 144Hz SF 调参 | （frameworks/native 补丁，不在本树） | `debug.sf.high_refresh_sf_vsyncs` 旋钮（默认 0=原厂行为；144Hz 下 SF work duration 调参，缓解开关应用动画掉的帧） |
| 最近任务隐藏规则 | 三个拓展 manifest | 拓展 Activity 带 `android:excludeFromRecents="true"`；从设置入口打开时属于 Settings 任务（最近任务卡片=“设置”），独立启动不出现于最近任务 |
| GApps 集成钩子 | `gapps.mk`、`device.mk` | 默认不含 GApps；放入 `gapps/` 载荷（MindTheGapps 17.0.0-arm64）后自动编入 |

**已知限制**

- SELinux：Enforcing（强制模式；详见下方「SELinux 状态」）。
- 本树内 `prebuilt/`、`modules/`、`ramdisk-root/` 等为原厂/构建快照；**vendor 分区不在本树**（自建 vendor 是骨架，仅作占位；正常启动使用原厂 vendor / vendor_dlkm / system_dlkm / odm_dlkm）。
- 原厂固件本身无 GNSS 用户态、无 NFC / 指纹 / 蜂窝；KernelSU 为可选（发布包内提供修补镜像，刷机脚本可选方案 1/2；默认不启用）。
- 构建默认为 `test-keys`：首次开机 Lineage Trust 会提示“此版本已使用公钥签名”；可 `adb shell settings --lineage put secure trust_warnings 1` 清除（或 设置 → 安全与隐私 → 信任 → 关闭“编译签名”）。
- 24.2（LineageOS 24.2）迁移未做：上游 `lineage-24.2` 分支尚在 rebase 阶段，本树基于 24.0。
- 开启“保持数据”刷机（不 `fastboot -w`）仅在 UI/应用层验证；换系统建议格式化数据。
- 平行视窗 / 强制横屏基于 Activity Embedding（`SplitController` + 框架补丁）：覆盖以“单 Activity 应用 + 双栏内启动同包新 Activity”为主，单 Activity 应用、WebView 内跳转、跨包跳转不覆盖（用户已接受非 100% 覆盖）；须先合入 `parallelview/frameworks-base-parallel-view.patch` 到 `frameworks/base` 再构建；修改模式后重开应用生效。

## 2026-12-25 发布（20261223 包）

- 整包：`release\TB711FU-LineageOS-24.0-20261223.7z` — **2,433,913,654 B**，sha256 `49993246e12154b9cb241d74c55d5ce697350b4b8cf23531a1830268ebe87e2e`（+ `.sha256`；`7zr t` 校验 OK：3 文件夹 / 25 文件 / 3,884,445,508 B）。
- 解压目录 `release\TB711FU-LineageOS-24.0-20261223\`：`images\`（16 镜像 + `KernelSU_v3.3.1.apk`，含 `init_boot_ksu.img` / `boot_ksu.img`）、`platform-tools\`、`flash.ps1`（`PkgVersion=24.0-20261223`、`ExpectRom=24.0-20261223-UNOFFICIAL-TB711FU`、KSU 方案选择 [3b/5]、APK 留存 `/data/local/tmp/apks/`）、`一键刷入.bat`、`使用说明.txt`（18,873 B，含双击亮屏/皮套说明）、`SHA256SUMS.txt`（16 项）。
- 自 20261222 包以来的变更：**双击亮屏（DT2W）** + **皮套合盖休眠 / 开盖亮屏**（详见下节 2026-12-23）；其余沿用 20261222 包（蓝牙修复、开机方向、AppMarket 2.6.1、身份属性、KernelSU 可选镜像）。
- 报告：`flash\tmp\reports\release-20261223.md`（工作区）。
- 附注：夸克网盘上传未自动完成（客户端登录凭据被独占锁定）；包需手动上传/拖入「Lineage OS for Legion Y900 11」文件夹。

## 2026-12-23（双击亮屏 + 皮套休眠；源码构建 24.0-20261223）

- **双击亮屏（DT2W）**：根因 = Lineage 缺 ZUI 用户态链（`double_tap_enable` → touch HAL 写 `/proc/gesture_control`，Novatek 手势模式）；实现：`PhoneWindowManager.updateGestureWakeMode()` 在亮屏/灭屏/开机按 `Settings.System double_tap_enable`（默认 1）写 `/proc/gesture_control`（1=武装手势模式、灭屏保活，双击驱动上报 `KEY_WAKEUP` → `WAKE_REASON_WAKE_KEY` 亮屏；0=解除）；`DatabaseHelper` 新库默认 `double_tap_enable=1`；SELinux 新类型 `proc_gesture_control`（`file.te`/`genfs_contexts`/`system_server.te`/`init.te`）；设置 → 显示 → 「双击亮屏」开关。开启时灭屏触摸 IC 保持供电（原厂同），待机功耗略增。
- **皮套模式（最简）**：静态 RRO `rro/TB711FULidOverlay/`（`config_lidControlsSleep=true`）→ 新库 `lid_behavior` 默认 1（`LID_BEHAVIOR_SLEEP`）；原生 `PhoneWindowManager`：合盖 `goToSleep(GO_TO_SLEEP_REASON_LID_SWITCH, NO_DOZE)`、开盖 `wakeUpFromLid()`；设置 → 显示 → 「皮套模式」开关（已有设置库升级后需打开一次，或 `settings put global lid_behavior 1`）。未移植 ZUI 皮套增强（键盘延迟、光感防误触、AOD 抑制、小窗/时钟等）。
- 补丁与说明：`dt2w-lid/`（`frameworks-base-dt2w.patch`、`sepolicy-dt2w.patch`、`settings-display-dt2w-lid.patch`、`README.md`）。构建号 `LINEAGE_BUILD_DATE := 20261223`。
- **皮套 hall 事件接入 + 状态持久化（二轮修复，12-23 晚）**：本机 hall 驱动只报 `EV_KEY 252/253`（无 `SW_LID`）→ `PhoneWindowManager.interceptKeyBeforeQueueing` 按 scanCode 调 `notifyLidSwitchChanged`；且 `adjustConfigurationLw→readLidState` 会用 `SW_LID` 把状态重置为 `LID_OPEN`（开盖唤醒被去重丢弃）→ 以 `mHallLidState` 持久化（收到 lid 通知后 `readLidState` 以其为准）。真机验证：合盖灭屏、开盖 `Waking up ... WAKE_REASON_LID` ✓；双击亮屏（`KEY_WAKEUP` → `WAKE_REASON_WAKE_KEY`）✓（2026-12-23 21:10 用户实物确认）。
- 20261223 最终在机镜像：system `b4875905…`、system_ext `0d7b2fed…`、product `13371ad0…`、vbmeta `9b7bab31…`/`8e21bfe4…`/`e68ce9c6…`（build date Dec 23 21:03:00 CST 2026、inc 1798030980；product 的 build.prop 为 21:03:00 / utc 1798030980，system 自面为 20:58:43 / utc 1798030723，设备 `getprop ro.build.date` 显示以 product 为准）。

## 2026-12-22 发布（相对 2026-12-19 的变化）

- **蓝牙 / AirPods**：`product.prop` 补 13 个 `bluetooth.profile.*`（经典蓝牙 A2DP/AVRCP/HFP/GATT 等启用）与 `persist.bluetooth.a2dp_offload.disabled=true`（本机 MTK A2DP offload 路径无声，改走软件 AAC）；修复 AirPods 连不上、连上无声。
- **游戏音频（A2DP 低延迟重配）**：`packages/modules/Bluetooth` 的 `bluetooth_audio_port_impl.cc audioUsageToAudioContext()`：`AUDIO_USAGE_GAME` → `BTAV_A2DP_CODEC_AUDIO_CONTEXT_MEDIA`（原映射 GAME context → `is_low_latency=true` → codec 重配 → 软件 AAC 路径静音/underflow/断连）；重建 `system`（`com.android.bt` APEX）。详见 `a2dpfix/README.md`。
- **开机动画 / 首屏方向**：`ro.bootanim.set_orientation_logical_0=ORIENTATION_90` → 开机动画、开机首屏（锁屏）跟随当前横屏方向。
- **AppMarket**：v2.6.1（305，`4df99e9e…`，统一发布签名）。
- **KernelSU（可选）**：发布包新增 `init_boot_ksu.img`（推荐：原版 boot + `ksud boot-patch` 修补 init_boot，KernelSU v3.3.1 LKM）与 `boot_ksu.img`（`boot-patch-v2` 注入内核 boot）；刷机脚本 `flash.ps1` 新增 `[3b/5]` 方案选择（1/2/0）、16 镜像校验、`/proc/modules` 校验与管理器自动安装；每次刷机另将包内 APK 与系统 AppMarket.apk 留存到 `/data/local/tmp/apks/`。构建号 `LINEAGE_BUILD_DATE := 20261222`。

## 设备身份 / 平板判定属性（2026-12-19）

为让依赖设备类型判断的国产 App 正确识别本机为平板（对齐原厂 `TB711FU` 的 `ro.build.characteristics=tablet` 等，而非 Lineage 默认的营销名 `Legion Y900 11`/`default`）：

| 属性 | 值 | 来源 | 用途 |
|---|---|---|---|
| `ro.product.model`（及 `.system/.product/.vendor.model`） | `TB711FU` | `lineage_TB711FU.mk` 的 `PRODUCT_MODEL` + `product.prop` | 微信登录「aspad」实验按 `Build.BRAND`+`Build.MODEL`（+ABI）判定；`Build.MODEL` |
| `ro.build.characteristics` | `tablet` | `lineage_TB711FU.mk` 的 `PRODUCT_CHARACTERISTICS` | 通用平板判定（三星/华为/小米/OPPO 等分支及多数 App 读它或 `contains("tablet")`） |
| `ro.config.zui.devicetype` | `PAD` | `product.prop` | QQ `PadUtil` 在 `Build.BRAND=Lenovo` 时只认此值（`PAD`/`PAD_WITH_SIM` → 平板），决定 `isPadForMultiDeviceLogin()` 与会话 `KPAD/KPHONE` |
| `ro.qq.istablet` | `true` | `product.prop` | QQ 音视频/设备工具链辅助判定 |

- 保持 Lineage 干净身份：`ro.build.fingerprint`/`ro.build.description` 仍为 `lineage_TB711FU` userdebug/test-keys，**不**伪造成原厂 release-keys。
- 上机验证（2026-12-19）：`getprop` 上述值生效；微信登录方式选择页由隐藏变为显示「同时在手机和平板上使用 / 仅在平板上使用」（`LoginSelectUI`，服务端 `checkloginaspad` 返回 true）；QQ 判定链见 `PadUtil`（需登录后验证 `KPAD`/手机平板同时在线）。
- 说明：小红书本地无「平板+手机同时登录」选项（仅云控开关 DET 功能）；酷安同类本地无该选项——改属性不新增其选项。
- 代价/影响：`ro.product.model` 改变后「关于本机」型号显示 `TB711FU`（原 `Legion Y900 11`）、蓝牙/网络设备名称可能随之为 `TB711FU`；部分 App 会按平板版展示（布局/推送/多端登录策略）；需回退时还原上述属性并重建即可。

## SELinux 状态（2026-12-17 审计）

- **运行模式：Enforcing**。stock `boot` / `init_boot` 为 user 构建（`ALLOW_PERMISSIVE_SELINUX=0`），permissive 无法启用；bootloader 锁定时也无法注入 `androidboot.selinux=permissive`。
- **策略来源**：未用 stock 预编译策略。init 在开机时用分片 CIL **回退拼接编译**（plat 202604 + 本树 `system_ext` / `product` + stock `vendor` 202404；`secilc -c 30`）。
- **neverallow 合规**：本树 `sepolicy_ext/` 自定义规则 **0 违规**（旧 `dolby_policy_setup` 自建 helper 域已于 2026-12-17 移除；bind-mount 改由 init 内置 `mount none <src> <dst> bind` 执行）。`SELINUX_IGNORE_NEVERALLOWS=true` 仅用于跨越 stock vendor(202404) 与 plat(202604) 的 26 条既定差异（stock 同组合亦然，与本树规则无关）。
- **avc**：Enforcing 运行下本树组件（LED / Dolby / 刷新率 / 亮度）0 条拒绝；第三方 app 读 `/proc`、`/sys` 及 `system_suspend` 读 MTK 平台 wakeup sysfs 的拒绝（225 次，良性，仅影响唤醒统计）不影响功能。
- 完整审计（32→26 条 neverallow 全表、avc 分类、复现方法、修法）：见 `sepolicy/README.txt`。

## 仓库结构

```
device/lenovo/TB711FU/          # 本仓库根 = 此目录
kernel/lenovo/mt6991-prebuilt/  # 独立仓库：Image.lz4 / dtbo.img / dtb.img（仅预编译，见其 README.txt）
tools/                          # 辅助脚本：dump-device-info.bat、parse-images.js（在本仓库 tools/）
```

本仓库按设备树发布（根目录 = `device/lenovo/TB711FU`）；内核预编译见独立仓库 `android_kernel_lenovo_mt6991-prebuilt`（MTK 无公开内核源码，预编译提取方法见其 `README.txt`）。

### local_manifest 片段

```xml
<project path="device/lenovo/TB711FU" name="HyperPlusQ/android_device_lenovo_TB711FU" revision="lineage-24.0" />
<project path="kernel/lenovo/mt6991-prebuilt" name="HyperPlusQ/android_kernel_lenovo_mt6991-prebuilt" revision="lineage-24.0" />
```

## 构建

环境：Linux 文件系统上的 LineageOS 24.0（Android 17）源码树（勿在 `/mnt/*` 等 Windows 挂载盘构建）；JDK/工具链随 AOSP。

```bash
repo init -u https://github.com/LineageOS/android.git -b lineage-24.0
# 按上方 local_manifest 配置并 repo sync
source build/envsetup.sh
breakfast TB711FU          # = lunch lineage_TB711FU-userdebug（见 AndroidProducts.mk）
m systemimage systemextimage productimage
```

- 产物：`out/target/product/TB711FU/{system,system_ext,product}.img`、`vbmeta*.img`（AVB：`BOARD_AVB_ENABLE=true`、`--flags 3`；vbmeta 会按本次镜像生成）。
- 改动镜像后务必让 vbmeta 与镜像配套：完整 `m`，或目标 `m out/target/product/TB711FU/vbmeta.img out/target/product/TB711FU/vbmeta_system.img out/target/product/TB711FU/vbmeta_vendor.img`（会连带重建各镜像）。
- soong 构建内存较大：可用 `GOMEMLIMIT=22GiB`（或依据机器内存调整）限制 Go 运行时内存；构建耗时长（全量 clean 约 1 小时+；增量单模块数分钟）。
- **GApps（可选）**：本仓库不含 GApps 载荷。将 MindTheGapps 17.0.0-arm64 解包后按 `gapps.mk` 期望的 `gapps/` 结构放入（`gapps/Android.bp` + `gapps/files/{product,system_ext}/...`）即自动编入（`device.mk` 以 wildcard 判断）；不放则跳过、构建不含 GApps。
- 签名：默认 test-keys；如需 release-keys 自行配置 `vendor/lineage-priv` 私钥（不随本仓库提供）。

## 刷机（简述）

本设备为 Virtual A/B + erofs；刷入需保持原厂镜像的 vendor 侧与 bootloader 阶段项：

1. **bootloader 阶段**（`fastboot`）：`init_boot`（原厂）、`dtbo`（原厂）、`vbmeta`、`vbmeta_system`、`vbmeta_vendor`（本树生成，flags=3）
2. **fastbootd 阶段**（`fastboot reboot fastboot` → `is-userspace:yes`）：`boot`（原厂）、`vendor_boot`（原厂）、`vendor`（原厂）、`vendor_dlkm`（原厂）、`system_dlkm`（原厂）、`odm_dlkm`（原厂）、`system`、`system_ext`、`product`（本树）
3. 首次安装建议 `fastboot -w`；重启后首次开机约 1–3 分钟。
4. 使用发布包内 `flash.ps1` 交互刷机：校验 16 个镜像、可选 KernelSU 方案（`[1]` init_boot_ksu / `[2]` boot_ksu / `[0]` 不启用）并自动校验/安装/留存 APK；手动 fastboot 时按所选方案替换 `init_boot` 或 `boot`。

> - `fastboot reboot fastboot` 报 “Failed to boot into userspace fastboot”、刷 vbmeta 时 “Fetching super … unknown command” 均为无害噪声（随后会进入 fastbootd）。
> - 刷 vendor 等大镜像（约 50 秒）时勿按电源键/音量键（fastbootd 下电源键会重启导致中断）；中断后重跑即可（幂等）。
> - `vendor` 等原厂镜像来自官方 ZUXOS 2.5.11.118 固件（本仓库不分发镜像）。

## 扩展模块 / 编译开关

| 模块 | 目录 | 说明 |
|---|---|---|
| LedControl | `ledcontrol/` | LED 灯效设置应用；`device.mk` 的 wildcard 守卫 + privapp allowlist；`ledcontrol/README.md` |
| DolbySettings | `dolby/` | 杜比音效设置应用（立体声音频策略由 init 在 early-boot bind-mount）；`dolby/README.md` |
| RefreshControl | `refreshcontrol/` | 屏幕刷新率设置页；`refreshcontrol/README.md` |
| ParallelView | `parallelview/` | 平行视窗 / 强制横屏设置应用（`com.lenovo.parallelview`，system_ext/priv-app）；框架补丁 `parallelview/frameworks-base-parallel-view.patch`（`frameworks/base`：ActivityThread / SplitController / ActivityRecord / DisplayRotation + 2 新文件，+56 行）；`parallelview/README.md` |
| ParallelTest | `paralleltest/` | 验收用测试应用（不进镜像，`adb install -r`；含固定竖屏页 `PortraitLockActivity` 与多级子页 Second/Third/Detail）；`paralleltest/README.md` |
| AppMarket | `appmarket/` | 应用商店 v2.6.1（305）预编译 APK；`android_app_import`（privileged / system_ext_specific / 预签名）；privapp allowlist 授 `INSTALL_PACKAGES`（`UPDATE_PACKAGES_WITHOUT_USER_ACTION` 为 normal 自动授予）；`appmarket/README.md` |
| 人脸解锁补丁 | `faceunlock/` | Settings 1 行补丁（`config_face_enroll_hal_owns_camera` false→true，HAL 自管相机预览）+ 说明；`faceunlock/README.md` |
| CornerTest | `cornertest/` | 圆角测量应用（辅助，可移除） |
| 亮度 RRO | `rro/TB711FUBrightnessOverlay/` | 自动亮度曲线 overlay |
| 圆角 overlay | `rro/TB711FUCornerOverlay/` | 14dp 屏幕圆角 overlay |
| KernelSU（可选） | `kernelsu.mk` + 发布包修补镜像 | 发布包提供 LKM 修补镜像（`init_boot_ksu.img` / `boot_ksu.img`，KernelSU v3.3.1，刷机脚本选方案 1/2，详见上「2026-12-22 发布」）；`kernelsu.mk`（`TARGET_KERNELSU=true`，默认关）为构建期内置 manager APK 的可选开关（KMI 须 android15-8；当前 Enforcing 下如需内核侧 sepolicy 规则自行补） |

## 致谢 / 许可

- 基于 AOSP 与 LineageOS（Apache-2.0）构建系统、模板与外壳。
- 原厂/第三方预编译物（kernel `Image.lz4`、`dtb.img`、`dtbo.img`、`modules/`、`prebuilt/`、`ramdisk-root/` 快照等）版权归 Lenovo、MediaTek、Dolby 等原厂/第三方所有，取自官方 ZUXOS 固件，仅供互操作与个人移植使用；内核源码依 GPL 可向 Lenovo 索取。
- MindTheGapps 不随本仓库分发（见其官方仓库 MindTheGapps/17.0.0-arm64）。
- 本设备树（配置、makefile、Java/C 源码与文档）采用 Apache-2.0 许可，见 `LICENSE`。
- 刷机、解锁 bootloader、AVB（verified boot orange）等风险与后果自负。
