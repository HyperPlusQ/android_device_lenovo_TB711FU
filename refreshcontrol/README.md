# RefreshControl — 屏幕刷新率设置（设置 → 显示 → 屏幕刷新率）

Lenovo Legion Y900 11 (TB711FU / MT6991) LineageOS 24.0 的「屏幕刷新率」开关页：在「设置 → 显示 → 其他显示控件」中新增「屏幕刷新率」菜单行，进入独立页面选择 全局 144Hz / 120Hz / 60Hz 或「自动」。

- 包名：`com.lenovo.refreshcontrol`，入口 Activity：`com.lenovo.refreshcontrol.RefreshSettingsActivity`
- 安装位置：`system_ext/priv-app/RefreshControl/RefreshControl.apk`（特权应用，platform 签名，**非** persistent）
- 代码位置：`device/lenovo/TB711FU/refreshcontrol/`（draft 设备树）
- 设置入口改动在 `packages/apps/Settings`（见下「Settings 入口改动」）

## 功能与语义

页面为单选卡片（4 项）：

| 选项 | 写入 Settings.System | 语义 |
| --- | --- | --- |
| 自动（默认） | 删除 `min_refresh_rate` 与 `peak_refresh_rate` | 恢复系统默认行为：动态刷新率（默认 render 0–144Hz，空闲可降到 30Hz；低电模式另有 60Hz 上限投票） |
| 144Hz | `min_refresh_rate=144`, `peak_refresh_rate=144`（putFloat，存为 `144.0`） | 锁定 144Hz：min==peak 使 DisplayModeDirector 期望帧率区间收缩为单点，SurfaceFlinger 选 144Hz 显示模式；空闲不降档（除非有应用显式 `setFrameRate` 投票） |
| 120Hz | `min_refresh_rate=120`, `peak_refresh_rate=120` | 锁定 120Hz（本设备 120Hz 模式峰值 120.00001Hz） |
| 60Hz | `min_refresh_rate=60`, `peak_refresh_rate=60` | 锁定 60Hz（本设备 60Hz 模式峰值 60.000004Hz） |

要点：

- **锁死而非上限**：min == peak == 值，期望 render 区间为单点。SurfaceFlinger 的 `RefreshRateSelector` 只能在对应的显示模式里选；空闲（`!touch && idle`）分支仅在「primary 区间含多个帧率」或「有应用显式投票的层」时才可能离开区间，所以单点区间下空闲仍保持锁定帧率（实测 144/120/60 锁定静置 8–10s 均保持，见 `dev-notes/audit-refresh.md`）。
- **自动 = 原厂默认**：两键都删除。unset 时 `DisplayModeDirector.updateRefreshRateSettingLocked` 取 `min=0`、`peak=config_defaultPeakRefreshRate`（本设备未配置 → 0 → 取最高 144），并追加默认 `[0, defaultRefreshRate]` 投票 → 与原厂一致（默认空闲 30Hz；低电模式 `LOW_POWER_MODE` 会再加 60Hz 上限投票）。实测见 audit-refresh.md。
- **即时生效**：DisplayModeDirector 的 `SettingsObserver` 监听两键，写入后重新投票并向 SF 下发新的 `DesiredDisplayModeSpecs`，无需重启。
- **持久化**：值存在 SettingsProvider 的 system settings 数据库；重启后仍生效；页面每次 `onResume` 读回 Settings.System 决定选中项。
- **还原**：选「自动」即删除两键；也可 `adb shell settings delete system min_refresh_rate; adb shell settings delete system peak_refresh_rate`。

### 读回与选中规则（`RefreshSettingsFragment.readMode`）

- 两键任一未设置（`null` / 空 / 非数字 / 非有限值）→ 选中「自动」；
- 两键都设置，且 `|min − peak| ≤ 0.5`，且与 144 / 120 / 60 之一相差 ≤ 0.5 → 选中对应档位；
  - 容差 ±0.5Hz 用于兼容外部工具/系统直接写入的显示模式精确峰值（144.00002 / 120.00001 / 60.000004），以及 "144" / "144.0" 等字符串格式；
- 其余情况（两键不匹配，或锁定在其它值如 90Hz）→ 显示为「自动」；点「自动」会删除两键并恢复系统默认（文档化行为）。
- 页面不存 SharedPreferences（`persistent=false`），以 Settings.System 为唯一状态源。

### 交互

- 点未选中项 → 写 Settings.System → 成功后以读回值刷新选中；写入失败（`SecurityException`/`IllegalArgumentException`/`putFloat` 返回 false）则保持原选中项并返回 false（界面不切到未生效的档位），logcat tag `RefreshSettings`。
- 点当前已选中项 → `newValue=false` → 直接返回 false，保持选中。
- 不做防御性 confirm 对话框，无版本号/状态文字。

## 架构与 UI（对齐 DolbySettings / LedControl）

- `RefreshSettingsActivity extends CollapsingToolbarBaseActivity`：`setContentView(R.layout.refresh_activity)`；`setTitle(getString(R.string.app_name))`；`getSupportFragmentManager().beginTransaction().add(R.id.content_frame, new RefreshSettingsFragment()).commit()`；`setDefaultTheme(R.style.Theme_SubSettingsBase_Expressive)`（`onCreate` 前调用，见 activity 源码）。
- `RefreshSettingsFragment extends SettingsBasePreferenceFragment`：`setPreferencesFromResource(R.xml.refresh_settings, null)`；仅 1 个 `PreferenceCategory`（「刷新率」）+ 4 个 `CheckBoxPreference`，由 SettingsLib Expressive 主题渲染（动态取色 Material You、浅/深色、中/英自动）。
- 顶部为系统 `CollapsingToolbarBaseActivity` 的圆形返回钮 + 大标题（「屏幕刷新率」/ "Refresh rate"）。无图标行内装饰；页面无状态区/版本号/防御性文字。
- 中英文：`res/values/` 默认英文、`res/values-zh-rCN/` 简体中文（跟随系统语言）；入口行文案在 Settings 的 `res/values*/strings.xml`。

## 文件清单

```
refreshcontrol/
├── Android.bp
├── AndroidManifest.xml
├── privapp-permissions-refreshcontrol.xml     # WRITE_SECURE_SETTINGS + WRITE_SETTINGS 白名单
├── res/
│   ├── drawable/ic_refresh_rate.xml           # 应用图标（108dp，同 ledcontrol/dolby 风格）
│   ├── layout/refresh_activity.xml            # CollapsingToolbarBaseActivity 内容容器
│   ├── values/strings.xml                     # 英文
│   ├── values-zh-rCN/strings.xml              # 简体中文
│   └── xml/refresh_settings.xml               # PreferenceCategory + 4 × CheckBoxPreference
└── src/com/lenovo/refreshcontrol/
    ├── RefreshSettingsActivity.java
    └── RefreshSettingsFragment.java
```

设备树其他改动：

- `device.mk`：`PRODUCT_PACKAGES += RefreshControl`；`PRODUCT_COPY_FILES` 把 `privapp-permissions-refreshcontrol.xml` 装到 `$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/permissions/privapp-permissions-refreshcontrol.xml`（与 LedControl/Dolby 同模式）。
- `packages/apps/Settings`（WSL 树，未提交）：
  - `res/xml/display_settings.xml`：在 `category_other`（「其他显示控件」）里、`screen_resolution`（屏幕分辨率）之后、`display_white_balance`（显示白平衡）之前插入无图标 `Preference`，key `refresh_rate`，title `@string/refresh_rate_settings_title`，summary `@string/refresh_rate_settings_summary`；
  - `src/com/android/settings/DisplaySettings.java`：`onCreatePreferences` 里 `findPreference("refresh_rate")` 设置点击 → 显式 `Intent.setComponent(com.lenovo.refreshcontrol / com.lenovo.refreshcontrol.RefreshSettingsActivity)` → `startActivity`；`ActivityNotFoundException | SecurityException` 时 Toast `refresh_rate_settings_unavailable`（同 LED/Dolby 模式）；
  - `res/values/strings.xml` 末尾追加：`refresh_rate_settings_title` "Refresh rate"、`refresh_rate_settings_summary` "Choose 144 Hz, 120 Hz, 60 Hz, or let the system decide"、`refresh_rate_settings_unavailable` "Refresh rate settings app is not available"；
  - `res/values-zh-rCN/strings.xml` 末尾追加对应中文：「屏幕刷新率」/「选择 144Hz、120Hz、60Hz，或由系统自动调节」/「屏幕刷新率设置应用不可用」。
  - 注：Settings 树中 LED/Dolby 入口（system_dashboard_fragment*.xml / strings 等其他改动）未触碰。

## 权限

- Manifest：`android.permission.WRITE_SECURE_SETTINGS`、`android.permission.WRITE_SETTINGS`。
- `privapp-permissions-refreshcontrol.xml`（system_ext/etc/permissions）：
  - `com.lenovo.refreshcontrol` → `android.permission.WRITE_SECURE_SETTINGS`、`android.permission.WRITE_SETTINGS`。
- 依据（AOSP 源码，WSL `frameworks/base`）：
  - `SettingsProvider.mutateSystemSetting`：持有 `WRITE_SECURE_SETTINGS` 时跳过 `Settings.checkAndNoteWriteSettingsOperation` 的 appops 校验；
  - `SettingsProvider.enforceRestrictedSystemSettingsMutationForCallingPackage`：特权应用（`PRIVATE_FLAG_PRIVILEGED`，system_ext/priv-app + allowlist 授予权限后满足）可插入/更新/删除 system settings；`min_refresh_rate`/`peak_refresh_rate` 不在 `Settings.System.PUBLIC_SETTINGS`/`PRIVATE_SETTINGS`（删除不会触发 `IllegalArgumentException`）；
  - 非特权包（如 `adb install -r` 预览版未在 privapp 白名单）会因缺少 `WRITE_SECURE_SETTINGS` 写入失败——预览 UI 可看，写入不可用。
- 低电模式（`LOW_POWER_MODE`，真键 `low_power`）：DisplayModeDirector 追加 60Hz 上限投票，会覆盖 144/120 锁定；属于系统省电策略，UI 不额外提示。**未实测**（源码 + 现场 `lowPowerSupportedModes=[]` 预期 SF `60.00`/id=3；见 audit-refresh.md §7.10）。

## 构建

WSL（`/path/to/lineage`，勿在 /mnt/d 构建）：

```bash
source build/envsetup.sh
lunch lineage_TB711FU-cp2a-userdebug
export SOONG_BUILD_GOMEMLIMIT=22GiB
m RefreshControl -j16
```

完整镜像（含 Settings 入口 + LedControl 文案修）：

```bash
m LedControl RefreshControl Settings -j16
m systemimage systemextimage -j16
```

APK 产物：`out/target/product/TB711FU/system_ext/priv-app/RefreshControl/RefreshControl.apk`（并拷到 `dev-notes/apk/RefreshControl.apk`）；Settings 为 `out/target/product/TB711FU/system_ext/priv-app/Settings/Settings.apk`。构建脚本与日志：`dev-scripts/refresh_build_apk.sh`、`dev-scripts/refresh_build_img.sh`、`dev-notes/build_refresh.log`。

## 安装与验证

镜像方式（正常路径）：把 `out/system.img`、`out/system_ext.img` flash 到设备（由 lead stage + flash）后：

```bash
adb shell pm path com.lenovo.refreshcontrol
adb shell dumpsys package com.lenovo.refreshcontrol | grep -E "versionName|WRITE_SECURE_SETTINGS|WRITE_SETTINGS|privileged"
adb shell settings get system min_refresh_rate; adb shell settings get system peak_refresh_rate
# 设置 → 显示 → 其他显示控件 → 屏幕刷新率 → 点 144Hz / 120Hz / 60Hz / 自动
```

每档验证：

```bash
adb shell settings get system min_refresh_rate; adb shell settings get system peak_refresh_rate   # 144.0/144.0 等；自动后为 null
adb shell dumpsys SurfaceFlinger | grep -E "renderRate=|activeMode"
adb shell dumpsys display | grep -E "mActiveSfDisplayMode|mActiveRenderFrameRate|mDesiredDisplayModeSpecs|mDefaultRefreshRate|mDefaultPeakRefreshRate"
# 亮屏静置 5s 后（无触摸）再 dump：144 档应保持 144Hz（idle 不降 30Hz）；自动档 idle 应回到 30Hz
adb reboot; 等待开机后重查 settings get / 页面选中项（持久化）
```

验收清单见 `dev-notes/audit-refresh.md`。

## 验证状态（2026-12-16 定稿；设备 (serial)，host 时间）

> 详细数据/命令输出见 `dev-notes/audit-refresh.md` §7；截图 `dev-notes/shots/refresh_*.png`；脚本/日志 `dev-notes/refresh/{ui.ps1,dump_state.ps1,direct_verify.ps1,postboot_check.ps1,final_verify.ps1}`（`direct_verify.log`、`postboot_check.log`）。

**已上机验证（全部通过；audit §7）**

- 入口：设置 → 显示 → 其他显示控件 →「屏幕刷新率」（旋转设置之后、屏保之前；本设备「屏幕分辨率」「显示白平衡」由 controller 隐藏），无 icon，summary 正确；点击进入 `RefreshSettingsActivity`（同一任务内嵌右栏）。截图 `refresh_entry_display_zh_light.png`、`refresh_entry_display_zh_dark.png`（Display 深色页，入口在折叠下方）。
- 页面：LED/Dolby 同款（圆形返回钮 + 大标题「屏幕刷新率」+ teal 分组「刷新率」+ 4 张单选卡片），中文浅色 4 档选中态截图 `refresh_page_zh_light_{auto,144,120,60}.png`；英文浅/深色截图 `refresh_page_en_{light,dark}_120.png`（标题 "Refresh rate"，四卡英文标题+简述，120 Hz 选中）。
- 四档切换 + 即时生效（1–2s 内 SF/display 已变）+ 读回选中（uiautomator 校验 + 截图）+ 写入值：自动→两键 `null`、SF 144.00 默认；144Hz→`144.0`/`144.0`、SF 144.00（id=0）锁定；120Hz→`120.0`/`120.0`、SF 120.00（id=1）锁定；60Hz→`60.0`/`60.0`、SF 60.00（id=3）锁定；锁定档静置 8–10s 不降档。
- 自动档 idle：页面无输入静置 42s 仍 144Hz；按 HOME 后 ≤4s 降至 30Hz（id=6），8s/12s 仍 30Hz；第 2 次重启测试复验（点自动 → SF 144.00/id=0 → HOME 7s → 30.00/id=6）；机制未完全定位（legacy idleTimer 未启用，audit §7.4）。
- 外部值/容差/单键/异常值（`direct_verify.log`）：`144.00002` → SF 144/id=0、页面 144Hz（±0.5Hz 容差）；外部整数 `120`/`144` 与 `120.0`/`144.0` 等效；`delete peak` 留 min=120 → `min=120/peak=null`、SF 144/id=0、页面自动；`90/90` → SF 90/id=2、页面自动；`min=120&peak=144` → SF 144/id=0、页面自动；两键删除 → 自动。未设置/不匹配 → 自动；点自动 = 删两键（不保留 90）。
- **重启持久化（2 次重启）**：① 外部写 `120`/`120` → `adb reboot` → 仍 `120/120`、SF 120/id=1；②（`postboot_check.log` **PASS=14 FAIL=0**）页面点 120Hz（UI 写 `120.0`/`120.0`）→ `adb reboot`（15:47:13→15:47:56）→ 直接启动页面：`min=120.0 peak=120.0`、SF 120.00/id=1、`120Hz` 选中 → 截图 `refresh_page_zh_light_120_after_reboot.png`；点自动 → `null/null`、SF 144/id=0、`自动` 选中 → 截图 `refresh_page_zh_light_auto_after_reboot.png`；HOME 7s → 30.00/id=6。
- 英文 + 深色（per-app live）：`cmd locale set-app-locales com.lenovo.refreshcontrol --user 0 --locales en-US` + force-stop + 直接启动 → 页面英文（无需改 `system_locales`/重启）；`cmd uimode night yes` → 深色；清 per-app 后回中文；中文深色页截图未拍（audit §7.9）。
- 用户实机点击（15:32，logcat 证据）：用户从 Settings 打开页面（`START ... from uid 1000 (com.android.settings)`，`Displayed +149ms`），点 144Hz → settings `144.0`/`144.0`、SF 144.00/id=0；返回手势回 Settings 正常。见 audit §7.8。
- 还原/收尾：15:48:21 自动（两键 `null`）、`stay_on_while_plugged_in=0`、`screen_off_timeout=60000`、`low_power=0`、`night auto`、`system_locales=zh-Hans-CN`、per-app `[]`、HOME 7s→30Hz、息屏；15:50:13 最后状态干净。设备 15:50:16–50:59 被拔线/拿走（非本报告操作，audit §7.10）；残留假键 `global low_power_mode=0` 无害待清（`settings delete global low_power_mode`）。

**未实测 / 剩余项（不阻塞交付；设备回连后可 1–2 分钟补，audit §8.1）**

> 15:26–15:33 曾用 `final_verify.ps1` 经 Settings 导航式自动化补测，因脚本 bug 失败、未产生结论（已修，详见 audit §7.7）；剩余项随后全部改用**直接启动** `am start -n com.lenovo.refreshcontrol/.RefreshSettingsActivity` 完成（`direct_verify.ps1`/`postboot_check.ps1`）。设备 15:50:16 起离线，按 lead 指示不等设备收尾。

- **低电模式 60Hz 上限**（唯一功能未验项）：15:42/15:49 两次测试**无效**——写错键名（`low_power_mode`；真键 `Settings.Global.LOW_POWER_MODE="low_power"`，`Settings.java:18211`），`dumpsys power` `mSettingBatterySaverEnabled=false`、DMD 无 `PRIORITY_LOW_POWER_MODE_*` 票、SF 保持 120/id=1。**源码 + 现场 `lowPowerSupportedModes=[]` 预期**：`put global low_power 1` → DMD 加 `forRenderFrameRates(0,60)`@20 + `forSupportedRefreshRates([])`@19 → SF 被压到 `60.00`/id=3（页面仍按 settings 显示 120Hz 选中）。复测 25s：`put global low_power 1`（验 `dumpsys power`/DMD votes/SF）→ `put global low_power 0` 回 120/id=1；详见 audit §7.10。
- 清理残留：`settings delete global low_power_mode`（假键 0，无害）。
- 可选：中文深色页截图 `refresh_page_zh_dark_auto.png`（`cmd uimode night yes` → 直接启动页面 → 截图 → `cmd uimode night auto`）；`refresh_page_zh_light_external.png` 重拍。
- **draft 15:58 新增 `excludeFromRecents`（未编入当前镜像）**：lead 在 `refreshcontrol`/`ledcontrol`/`dolby` 三个 draft `AndroidManifest.xml` 的 Activity 加 `android:excludeFromRecents="true"`（避免独立任务在最近任务出卡片）；WSL 树未同步；需下次构建 `m DolbySettings LedControl RefreshControl -j16` + `m systemimage systemextimage -j16` 并刷入后生效。当前镜像从 Settings 入口进入正常（在 Settings 任务内）；`am start -n` 直接启动会另建任务（最近任务可见）。

## 未验项 / 已知限制

- 实测结论以 `dev-notes/audit-refresh.md` 为准（含设备端结果与未验项）。
- **低电模式**：`low_power`（真键）开启时 144/120 锁定会被系统 60Hz 上限覆盖（**未实测**；源码+现场数据预期 SF 60/id=3；audit §7.10），UI 不提示，属系统省电策略。
- 若外部把两键设成非 144/120/60 的其它锁定值（如 90/90），页面显示为「自动」，点「自动」会清除为系统默认（文档化行为，不保留 90）；自动档 idle 30Hz 与页面的差异机制未完全定位（audit §1/§7.4）。
- 应用显式 `setFrameRate` 投票（如视频播放器）在空闲时可能离开锁定档位（系统层行为）。
- 中文深色页截图未拍（深色覆盖=入口深色 + 英文深色页）；`DisplayScreen.kt` 未加行（当前走 legacy `DisplaySettings`，入口已验可用）。
- 设备 15:50:16–50:59 被拔线/拿走（非本报告操作）；lead 指示不等设备收尾，回连后可补低电 25s 实测。
