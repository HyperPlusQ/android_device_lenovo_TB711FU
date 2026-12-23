# 双击亮屏（DT2W）与皮套休眠（lid_behavior）— 2026-12-23

用户实测「双击亮屏」在 Lineage 上无效；同时要求把「合盖休眠 / 开盖亮屏」按最简方式做出来。
本目录是这两项改动的补丁与说明（应用在 `~/lineage` 源码树，20261223 构建验证）。

## 1. 双击亮屏

**根因**：底层链路是 ZUI 用户态 `double_tap_enable` → `ZuiDoubleWakeUpScreenManager` →
`TouchscreenServiceManager.setDoubleGesture()` → Lenovo touch HAL 写 `/proc/gesture_control`
（Novatek `nvt_gesture_mode_store`；非零置 `tp_doubleclick_wakeup_flag=1`，灭屏时触摸 IC 保活，
双击由驱动上报 `KEY_WAKEUP`，`PhoneWindowManager` 收到 `KEYCODE_WAKEUP` → `WAKE_REASON_WAKE_KEY` 亮屏）。
Lineage 缺这一整条用户态链：`double_tap_enable` 不存在、无人写 `/proc/gesture_control`
（`Gesture mode 0`，灭屏即断电）→ 双击无效。原厂 HAL 服务在 Lineage 仍在运行，故只需按设置写节点。

**改动**：
- `frameworks/base/services/core/java/com/android/server/policy/PhoneWindowManager.java`
  新增 `DT2W_ENABLE_KEY="double_tap_enable"`、`DT2W_ENABLE_DEFAULT=1`、`updateGestureWakeMode(reason)`：
  读 `Settings.System.getIntForUser(double_tap_enable, 1, USER_CURRENT)`，向 `/proc/gesture_control`
  写 `"1\n"`/`"0\n"`（失败仅 `Slog.w`，不抛出）；在 `screenTurnedOff`、`screenTurnedOn`、`systemReady`
  调用（灭屏重新武装；亮屏/开机按开关值）。`PhoneWindowManager` 在 system_server，写节点需 SELinux 放行。
- `frameworks/base/packages/SettingsProvider/src/com/android/providers/settings/DatabaseHelper.java`
  新库默认值 `loadSetting(stmt, "double_tap_enable", 1)`（默认开箱可用；老库缺键时 WPM/UI 默认 1 兜底）。
- `system/sepolicy/private/`：`file.te` 新增 `proc_gesture_control`（`fs_type, proc_type`）；
  `genfs_contexts` 为 `/proc/gesture_control` 标注；`system_server.te` 允许 `getattr open read write`；
  `init.te` 把该类型加入 `/proc` chmod/chown setattr 白名单（vendor init rc 的 `chown/chmod /proc/gesture_control`
  否则被拒，节点属主不是 system 会写失败）。
- `packages/apps/Settings`：设置 → 显示 → 「双击亮屏」开关（`SwitchPreferenceCompat key=double_tap_enable`，
  读写 `Settings.System`，默认 1；字符串 en/zh-CN）。
- **注意**：开启时灭屏期间触摸 IC 保持供电（原厂同），待机功耗略增；可在设置里关闭（下次亮/灭屏写 0）。

## 2. 皮套（合盖休眠 / 开盖亮屏）

**根因/差距**：原厂「皮套模式」由 ZUI 用户态实现（`ZuiPhoneWindowManager` 等，含键盘连接延迟、光感防误触、
AOD 抑制、自定义 hall key 等）。AOSP 原生 `PhoneWindowManager` 已有 `lid_behavior`（Global）路径：
`1` = 合盖 `goToSleep(GO_TO_SLEEP_REASON_LID_SWITCH, NO_DOZE)`、开盖 `wakeUpFromLid()`；但默认值由
framework-res `bool/config_lidControlsSleep`（默认 false）+ `DatabaseHelper.defaultLidBehavior()` 决定为 0（NONE）。

**改动（最简：只启用原生语义）**：
- 新增静态 RRO `rro/TB711FULidOverlay/`（target `android`、`isStatic=true`、`priority=9000`、`product_specific`）
  → `config_lidControlsSleep=true`；`device.mk` 加 `PRODUCT_PACKAGES += TB711FULidOverlay`
  （安装为 `/product/overlay/TB711FULidOverlay.apk`）。新设置库由此默认 `lid_behavior=1`。
- `packages/apps/Settings`：设置 → 显示 → 「皮套模式」开关（`SwitchPreferenceCompat key=lid_behavior`，
  读写 `Settings.Global lid_behavior`，`persistent=false`；字符串 en/zh-CN）。
- **已有设置库不会被 RRO 改写**：老设备升级后需在设置里打开一次，或 `settings put global lid_behavior 1`。
- **hall 事件接入（本机特殊性，2026-12-23 二轮修复）**：本机 hall 驱动（`hall_detect.ko`）只上报
  `EV_KEY 252 (HALL_NEAR=合盖) / 253 (HALL_FAR=开盖)`，**不产生 `SW_LID` 事件**（`dumpsys input` SwitchValues 恒 0）；
  原生 `notifyLidSwitchChanged` 由 `SW_LID` 触发，故不被调用 → `PhoneWindowManager.interceptKeyBeforeQueueing`
  顶部按 scanCode 处理：`down && (252|253)` → `notifyLidSwitchChanged(uptimeMillis(), scanCode==253); return 0;`
  （消费事件；无需 keylayout / framework 改动）。
- **lid 状态持久化（2026-12-23 二轮修复）**：`adjustConfigurationLw() → readLidState()` 在每次配置变化时
  用 `SW_LID`（恒 0=LID_OPEN）覆盖 lid 状态，把 `LID_CLOSED` 重置回 `LID_OPEN` → 开盖时
  `notifyLidSwitchChanged` 新旧状态相同直接 return → 不唤醒。改为：`notifyLidSwitchChanged` 记录
  `mHallLidState = newLidState`；`readLidState()` 在收到过 lid 通知后以 `mHallLidState` 为准
  （初始 `HALL_LID_UNKNOWN=-1`，此时用硬件 `SW_LID` 值）。**注**：`LID_ABSENT` 在 PWM 不可见，首次构建报
  `cannot find symbol` 后改用自有常量。
- 未实现：`zui_lid_enable` 开关 UI、`zui_lid_state`、AOD 门控、键盘连接延迟、光感防误触、自定义 hall key（252/253）、
  ZUI 小窗/时钟等原厂增强。**只做原生 `lid_behavior=1` 的合盖灭屏/开盖亮屏**。

## 3. 补丁 / 文件
- `frameworks-base-dt2w.patch`：`PhoneWindowManager.java`（DT2W 写节点 + hall scanCode 接入 + `mHallLidState` 持久化）+ `DatabaseHelper.java`（`double_tap_enable` 默认 1）
- `sepolicy-dt2w.patch`：`system/sepolicy/private/{file.te,genfs_contexts,init.te,system_server.te}`
- `settings-display-dt2w-lid.patch`：`packages/apps/Settings` 4 文件
- 设备树：`rro/TB711FULidOverlay/`、`device.mk`、`lineage_TB711FU.mk`（`LINEAGE_BUILD_DATE := 20261223`）

## 4. 验证（20261223 构建 + 真机，2026-12-23 21:10 完成）
详见 `flash/tmp/reports/impl-dt2w-lid.md`（构建哈希/刷机/日志）。结论：
- **双击亮屏**：物理双击 → 驱动 `tp_doubleclick_wakeup_flag:1`、`Enabled touch wakeup gesture`、上报 `KEY_WAKEUP` → `Waking up ... WAKE_REASON_WAKE_KEY` 亮屏 ✓（用户确认）。
- **皮套**：合成 hall 事件（`sendevent` EV_KEY 252/253）：合盖 `Asleep`、开盖 `Waking up ... WAKE_REASON_LID` ✓；**用户实物验证：合盖灭屏、开盖亮屏均正常** ✓。
- 最终在机镜像：system `b4875905…`、system_ext `0d7b2fed…`、product `13371ad0…`、vbmeta `9b7bab31…`/`8e21bfe4…`/`e68ce9c6…`（build date Dec 23 21:03:00、inc 1798030980）。

## 5. 风险 / 回退
- HAL 兼容：`vendor_sepolicy.cil` 原本只给 `hal_lenovotouchscreen_default` 对通用 `proc` 的写权限；
  重标后该 HAL 再写 `/proc/gesture_control` 需另行 allow（当前 Lineage 无客户端调用 HAL 的 `setDoubleGesture`，
  WPM 直写不受影响）。
- 回退：删除补丁文件 + `rro/TB711FULidOverlay` + device.mk 的 `TB711FULidOverlay`，
  并还原 `PhoneWindowManager`/`DatabaseHelper`/Settings/sepolicy。
