# 杜比音效（com.lenovo.dolbysettings）

LineageOS 24.2 / Android 17（Lenovo Legion Y900 11，TB711FU）的 system_ext 特权应用 + 开机音频策略 bind-mount（由 init 内置 mount 执行）：
**杜比音效** 控制界面（开关 / 5 种场景模式 / 自定义：输出设备分组 + 均衡器 + 智能均衡 + 音效强度 + 对白增强），
直接驱动 stock vendor 的杜比 DAP 效果（`libswdapaidl.so`，type `fa81dbde-588b-11ed-9b6a-0242ac120002` /
uuid `9d4921da-8225-4f29-aefa-39537a04bcaa`）；入口在系统设置 →「提示音和振动 → 杜比音效」
（`SoundSettings`，显式 `ComponentName` Intent 启动）。

用户需求（m07352）：设备硬件支持杜比音效，在设置 →「提示音与振动」菜单中添加杜比音效设置菜单。
m08245 用户反馈：杜比设置页对齐原生 Settings 参考截图；「扬声器/耳机分开设置、游戏模式接 gamedap、对白增强独立滑杆」
能做就做。最终方案：对白增强独立滑杆（v3）；扬声器/耳机分组 + 游戏调音改走 tuning（v4，task-26，取代 gamedap）。

> 调研与验证全过程记录：`dev-notes/audit-dolby.md`（§10 = v4 / task-26）。本 README 是交付/维护文档。

## 版本

| 版本 | 内容 |
|---|---|
| v1（初版） | 独立 `DolbySettingsActivity`（M3 自绘卡片）；总开关 + 5 模式 + 自定义；stereo 策略 bind-mount；刷后验收 |
| v3（11:30） | 页面改用 **SettingsLib 原生 Expressive 偏好控件**（对齐原生「旋转设置」参考页：`CollapsingToolbarBaseActivity` + `SettingsBasePreferenceFragment` + `MainSwitchPreference` + `CheckBoxPreference` + `SliderPreference`）；新增「对白增强」独立滑杆；修复动态模式高级区误显示；versionCode 2 / 2.0 |
| v4（task-26，12:20–） | **A. 游戏调音（tuning）**：游戏模式/游戏音频 → `speaker_game` / `headphone_game`，离开/关杜比/回其它场景恢复默认；**B. 扬声器/耳机分组**：自定义下 智能均衡 / 音效强度 / 对白增强按输出设备分别保存（GEQ 共享）；AudioManager 路由监听自动应用；UI 加「输出设备」编辑组分段；旧 prefs 自动迁移；versionCode 3 / 2.1 |

## 实现要点（为什么是这个方案）

1. **控制面**：stock vendor 的 DAP 是 AudioFlinger 全局效果（session 0，`AudioEffect` 类型 `EFFECT_TYPE_NULL` + 指定
   type/uuid 创建）。本设备 `MODIFY_AUDIO_SETTINGS` 是 **normal** 权限，`AudioFlinger::createEffect` 对
   `AUDIO_SESSION_OUTPUT_MIX` 只检查该权限；`platform_app` 域 SELinux 允许 find `audioserver`。
   因此 **无需 frameworks/base 桥接/system_server 服务**（与 LED 不同）——特权 app 自己创建并持有 `AudioEffect` 即可。
   实测（shell 与 platform_app）`new AudioEffect(type, uuid, -1, 0)` → `hasControl()` 为 true，`setParameter/getParameter`
   可直接控制 DAP；ZUI 的 `DolbyEffectController` 也是同样直接建临时 `DolbyAudioEffect(0,0)` 客户端。
   DMS（`vendor.dolby.dms.IDms`）随 stock vendor 自动运行，但**不是**控制必需；DaxService（stock system_ext
   `com.dolby.daxservice`）不包含/不依赖。
2. **DAP 初始化**：stock MTK 音频策略把 `primary` / `deep_buffer` 输出声明为 4 声道（`AUDIO_CHANNEL_OUT_QUAD`，0x33），
   而 vendor DAP 只接受 stereo 输入 → 4 声道下 `EffectConversionHelperAidl` 调 HAL `open()` 失败
   （`Input channel configuration 0x33 is not supported`，-22）。stock ZUXOS 能跑是因为其 audioserver/audioflinger 带
   Lenovo/MTK 的 `EffectDapController` 补丁，我们的 Lineage audioserver 没有。
   落地方案：**开机 early-boot 把 stereo 版音频策略 bind-mount 覆盖到 `/vendor/etc` 同名文件**（不改 `/vendor` 分区；
   重启即恢复原样）。源文件在 `/system_ext/etc/dolby/`，由 `/system_ext/etc/init/dolby_policy.rc` 在 `on early-boot`
   用 init 内置 `mount none <src> <dst> bind` 完成（早于 `on boot` 的 `class_start hal/core`）。
   2026-12-17 SELinux 审计修订：不再使用独立 helper 服务/域 `dolby_policy_setup`（其规则会违反 6 条 AOSP neverallow），
   改由 init 执行（init 在 domain.te:2287 的 mounton neverallow 中豁免）；规则只需 `allow init vendor_configs_file:file mounton;`。
   详见 `dev-notes/audit-selinux.md`。
3. **持久化/恢复**：`android:persistent="true"` 常驻进程 `DolbyApplication.onCreate` 先 `registerEnv()` 再
   `restoreAsync()`（audioserver 未就绪时每秒重试、最多 20 次）；另有 `DolbyBootReceiver`
   （BOOT_COMPLETED / MY_PACKAGE_REPLACED / USER_UNLOCKED）兜底；设置页 onResume 也调 `ensure()`。
   设置存 SharedPreferences `dolby_settings`，并把「开关 + 模式」镜像到 `Settings.Secure`
   （`dolby_effect_enabled` / `dolby_effect_mode`）供 Settings 入口摘要动态显示。
4. **游戏调音（v4-A）**：DAP 的 tuning 是 per-port 的设备调音（`dax-default.xml`：`speaker_game` / `headphone_game`），
   通过 `setSelectedTuningDevice` 协议 `setParameter(4, LE[port]+name)` 切换；真机日志验证（`DlbDatabaseProvider:
   Found existing tuning[...]`、`DsContext: Complete setting port[...] use tuning device[...]`、`DlbDapEndpointParamCache:
   doCommit() Committed N parameters out of 68`）；无效名 vendor 拒绝并打错误日志；tuning 切换不重置 104/105/107/108/110；
   `dsOn=0` 时切换也生效。恢复默认用稳定名 `default_internal_speaker`（→`speaker_landscape`）与
   `default_headphone`（→`headphone`，port3 联动 4/5）。游戏触发：场景模式「游戏」**或**检测到游戏类应用
   （`ApplicationInfo.CATEGORY_GAME`）正在播放音频（`AudioManager.registerAudioPlaybackCallback` +
   `getActivePlaybackConfigurations`，隐藏 API `getClientUid()/getPlayerState()` 可用，因平台签名
   `isAllowedToUseHiddenApis()==true`）；离开游戏/关杜比/回其它场景 → 恢复默认 tuning。profile 8 只随场景模式「游戏」
   切换（自动游戏音频只切 tuning，不改 profile、不清理；不叠加）。
5. **扬声器/耳机分组（v4-B）**：真机验证 port 分组：`0` 扬声器独立；`3/4/5`（耳机/蓝牙/USB）联动；`1/2`（HDMI/Miracast）
   联动。自定义参数按组写：扬声器组 → port0；耳机组 → port3 + port1；GEQ（110）port 版写入被忽略、只有 generic
   2 参数路径生效 → **两组共享**；104/105/107/108 按组独立（读回验证）。应用时两组始终一起写（DAP 按当前输出端口取
   对应组），路由变化由 `AudioManager` 设备回调监听刷新「当前输出」并重新 `ensure`；UI「输出设备」分段只切换正在编辑
   的组（默认跟随当前路由，可显式选另一组），不影响输出。
6. **绝不改 `/vendor`**；只刷 `system_ext`（`/system` 由 lead 的 144Hz 补丁镜像负责，与本功能无关）。

## 功能总览（v4）

| 项 | 说明 | DAP 映射（实测） |
|---|---|---|
| 主开关 `enabled`（默认开） | 关：`dsOn=0` + `setEnabled(false)`（并恢复默认 tuning）；开：`dsOn=1` + `setEnabled(true)` | 标量 `dsOn`（`0x00000000`） |
| 动态（默认） | 自动适配、均衡增强；切回时恢复 profile 0 默认（含 GEQ 归零、三组端口 104=0/105=1/107=5/108=5） | profile 0 |
| 电影 | 突出环绕感与对白 | profile 1 |
| 音乐 | 增强低频与解析力 | profile 2 |
| 游戏 | 强化定位感与冲击力；**游戏调音 tuning**（port0=`speaker_game`、port3=`headphone_game`） | profile 8 + tuning |
| 自定义 | 手动调节；写 profile 0；GEQ 共享 + 两组 104/105/107/108 | profile 0 + 参数 |
| 输出设备（仅自定义） | 编辑组：扬声器（内置）/ 耳机（耳机、蓝牙、USB 与 HDMI 输出）；默认跟随当前输出路由；点与当前路由同组→恢复跟随；「当前输出」标记见行摘要 | 只影响 UI 编辑目标；应用时两组都写 |
| 均衡器（仅自定义） | 5 段 60Hz/250Hz/1kHz/4kHz/12kHz，±6 dB 步进 1；**扬声器与耳机共享** | DAP 参数 110（generic，20 段=5 段×4） |
| 智能均衡（仅自定义，按组） | 无 / 明亮 / 均衡 / 温和 | DAP 参数 104（0/1/2/3）：扬声器→port0，耳机→port3+port1 |
| 音效强度（仅自定义，按组） | 0–100%（步进 5）；映射 IEQ amount（0..16） | DAP 参数 107（`round(strength*16/100)`） |
| 对白增强（仅自定义，按组） | 0–10 档（步进 1；显示「关闭」/10%..100%）；>0 时使能 DE | DAP 参数 108（=deLevel）与 105（`deLevel>0?1:0`） |
| 恢复默认（仅自定义） | 两组 + 共享 GEQ 全部还原默认 | — |

- 切换模式/开关立即生效；调节 GEQ/IEQ/强度/对白增强实时写 DAP。
- 游戏调音触发：`enabled && (mode==游戏 || 游戏音频活跃)` → `speaker_game`/`headphone_game`；否则
  `default_internal_speaker`/`default_headphone`。关杜比时也先恢复默认 tuning 再 `dsOn=0`。顺序：tuning → 参数 →
  profile → dsOn/setEnabled。
- 默认态：开 / 动态 / GEQ 全 0 / 两组 IEQ 0 / 两组 DE 5 / 两组强度 50 / editGroup 跟随路由。
- **prefs 迁移（v3→v4）**：旧 `ieq`/`de_level`/`de`/`strength` → 扬声器组；耳机组用默认（0/5/50）；保存时清理旧键。
  新键：`geq_0..4`（共享不变）、`ieq_0/1`、`de_level_0/1`、`strength_0/1`、`edit_group`（-1 跟随路由）。
- 可用性：DAP 拿不到控制权（音频服务未就绪/被占）时主开关摘要「不可用」，控件置灰；onResume 每 1.5s 重试约 10 次。
- 调试 dump：`am start -n com.lenovo.dolbysettings/.DolbySettingsActivity --ez dump true --activity-clear-task`
  → 800ms 后 logcat tag `DolbyKeeper`：`state: enabled=.. mode=.. editGroup=.. route=.. gameAudio=.. geq=.. ieq=[spk,hp]
  deLevel=[spk,hp] strength=[spk,hp]`；`dump:` 第一行（dsOn/profile/generic 参数）；`dump:` 第二行（game/gameAudio/route/
  tuning 期望名 + p0/p1/p3 的 104/105/107/108 读回）。

## 文件清单

应用（`device/lenovo/TB711FU/dolby/`）：

| 文件 | 作用 |
|---|---|
| `Android.bp` | `android_app { name: "DolbySettings", platform_apis: true, system_ext_specific: true, certificate: "platform", privileged: true, static_libs: [SettingsLib*, material, androidx.*] }`（原 `cc_binary dolby_policy_setup` 已于 2026-12-17 审计移除） |
| `AndroidManifest.xml` | 包 `com.lenovo.dolbysettings`，**versionCode 3 / versionName 2.1**；`android:persistent="true"`，`DolbyApplication`；无 LAUNCHER 入口；`DolbySettingsActivity`（exported，`Theme.SubSettingsBase.Expressive`）；`DolbyBootReceiver`（BOOT_COMPLETED / MY_PACKAGE_REPLACED / USER_UNLOCKED）；权限 `MODIFY_AUDIO_SETTINGS`、`RECEIVE_BOOT_COMPLETED`、`WRITE_SECURE_SETTINGS` |
| `privapp-permissions-dolbysettings.xml` | allowlist：`WRITE_SECURE_SETTINGS`、`MODIFY_AUDIO_SETTINGS`（安装到 `/system_ext/etc/permissions/`） |
| `src/.../DolbyState.java` | 持久化模型（`dolby_settings`）：enabled/mode/geq/两组 ieq,deLevel,strength/editGroup；profile 映射；`expandGeq`；`resetCustom`；旧键迁移 |
| `src/.../DolbyEffectClient.java` | DAP 控制客户端：创建/持有 `AudioEffect`、标量、generic DAP 参数（`getDap2/getDap2Array/setDap2`）、带端口参数（`getDap3/setDap3`）、调音（`setTuning(port,name)`） |
| `src/.../DolbyKeeper.java` | 进程内单例：`ensure/applyState/restoreAsync`；tuning 切换；按组写 port0/port3/port1；`registerEnv/refreshEnv`（AudioManager 设备回调 + 播放状态回调）；`detectRouteGroup`（外接输出→耳机组）；`detectGameAudio`（CATEGORY_GAME 活跃播放）；`EnvListener`；`mirrorToSettings`；`dump` |
| `src/.../DolbyApplication.java` | persistent 进程入口：`registerEnv` + `restoreAsync` |
| `src/.../DolbyBootReceiver.java` | 开机/重装/解锁后 `restoreAsync` |
| `src/.../DolbySettingsActivity.java` | `CollapsingToolbarBaseActivity` + `ExpressiveDesignEnabledProvider`；`setContentView(R.layout.dolby_activity)` → `DolbySettingsFragment`；`EXTRA_DUMP` |
| `src/.../DolbySettingsFragment.java` | `SettingsBasePreferenceFragment`：总开关、5 模式单选、输出设备编辑组、GEQ 5 滑杆、IEQ 4 选 1、音效强度/对白增强滑杆、恢复默认；`refreshUi` / `applyAdvancedVisibility`（仅自定义显示高级区）/ `commit`（save→apply→refresh）/ 路由监听刷新 / 重试 / dump |
| `res/xml/dolby_settings.xml` | 偏好树：`dolby_switch`；`cat_modes`（mode_dynamic/movie/music/game/custom）；`cat_output`（out_speaker/out_headphone）；`cat_eq`（geq_0..4）；`cat_ieq`（ieq_0..3）；`cat_effects`（strength、de_level、reset_custom） |
| `res/values/strings.xml`、`res/values-zh-rCN/strings.xml` | 默认英文 + 简体中文（key 对齐）：`app_name/page_title/master_*/section_modes/mode_*_title/mode_*_summary/cat_output_*/out_*_title/out_*_summary/out_*_summary_current/cat_eq_*/eq_band_*/cat_ieq_title/ieq_*/cat_effects_title/strength_title/de_title/de_off/reset_*/value_*` |
| `res/layout/dolby_activity.xml` | `FragmentContainerView`（`@id/main_content`，`android:name` 由 Activity 动态替换） |
| `res/drawable/ic_dolby.xml` | 应用图标（杜比双 D 造型 vector；Settings 入口另用 `ic_settings_dolby_effect`） |
| ~~`helper/dolby_policy_setup.c`~~ | 已于 2026-12-17 SELinux 审计移除（独立 helper 域触发 mounton/dac_override/dac_read_search/entrypoint/execute/system_file 全权限 6 条 neverallow；改由 init 内置 mount） |
| `policy/dolby_policy.rc` | `on early-boot: mount none /system_ext/etc/dolby/audio_policy_configuration_a2dp_offload_enable_cg_enable.xml /vendor/etc/audio_policy_configuration_a2dp_offload_enable_cg_enable.xml bind`（init 内置 mount 命令；安装到 `/system_ext/etc/init/`） |
| `policy/audio_policy_configuration_a2dp_offload_enable_cg_enable.xml` | stereo 版策略（stock 原文件仅 6 处 `AUDIO_CHANNEL_OUT_QUAD`→`AUDIO_CHANNEL_OUT_STEREO`；安装到 `/system_ext/etc/dolby/`） |

sepolicy（`device/lenovo/TB711FU/sepolicy_ext/`，随 `SYSTEM_EXT_PRIVATE_SEPOLICY_DIRS` 编译进 `system_ext_sepolicy.cil`）：
`dolby_policy.te`（`allow init vendor_configs_file:file mounton;`；init 在 domain.te:2287 的 mounton neverallow 中豁免，
源/目标路径的 dir search + file getattr/open/read 由 domain.te:193-194 对所有域放行，/vendor 路径查找由 init.te:788 的
`r_dir_file(init, vendor_file_type)` 覆盖）+ `file_contexts`（`/system_ext/etc/dolby(/.*)? → vendor_configs_file`）。
**不再有 `dolby_policy_setup` 域/exec 类型**（2026-12-17 SELinux 审计：原 `dolby_policy_setup.te` 已删除；规则/证据见
`dev-notes/audit-selinux.md`；历史版本见 `audit-dolby.md` §4/§5.2）。

集成（`device/lenovo/TB711FU/device.mk`，`ifneq ($(wildcard $(LOCAL_PATH)/dolby/Android.bp),)` 守卫）：
`PRODUCT_PACKAGES += DolbySettings`（`dolby_policy_setup` 已移除）；`PRODUCT_COPY_FILES`：privapp 权限、`dolby_policy.rc`、stereo 策略 xml。

Settings 入口（`packages/apps/Settings`，与 LED 入口并列、互不冲突）：
`res/xml/sound_settings.xml`（`UntitledPreferenceCategory` order -200 → `dolby_effect_settings`）；
`src/com/android/settings/notification/SoundSettings.java`（点击 → 显式 `ComponentName` 启动 `DolbySettingsActivity`；
`onResume` 读 `Settings.Secure` 更新摘要「已开启 · <模式>」/「已关闭」/「不可用」）；
`res/values*/strings.xml`（`dolby_effect_settings_*`、`dolby_effect_mode_*`）；`res/drawable/ic_settings_dolby_effect.xml`。
原文件备份 `*.dolby.bak`。

## 控制面协议（v4 增补）

既有协议见 `audit-dolby.md` §3.2（标量、generic DAP 参数；GEQ 为 110 的 20 个值）。v4 新增（全部真机验证）：

- **调音**：`setParameter(4, LE32(port) + UTF8(name))`。port：`0` internal_speaker、`1` hdmi、`2` miracast、`3` headphone、
  `4` bluetooth、`5` usb。name 为 `dax-default.xml` 的 `device_id`/tuning 名；本应用使用：默认 `default_internal_speaker`
  （→tuning `speaker_landscape`）、`default_headphone`（→`headphone`）；游戏 `speaker_game`、`headphone_game`。
  无 getter；返回值只表示入队；无效名 vendor 日志 `DsContext: <name> is not a valid tuning device for port <port>...`。
- **带端口参数**：读 `key = (param<<16) + (((profile&0xFF)<<12) | ((port&0xFF)<<8)) + 0x02000005`（buf 12B，值=i32）；
  写 `setParameter(5, LE[0x02000000, 2, profile, port, param, value])`（24B）。仅对 104/105/107/108 有效；110（GEQ）
  的端口写入被忽略（只有 generic 生效）。端口分组：`0` 独立；`3→4,5` 联动；`1→2` 联动。
- 应用顺序（`applyLocked`）：tuning → 参数（自定义：GEQ generic + 两组 104/105/107/108）→ profile → dsOn/setEnabled。
  离开自定义进「动态」时先重置 GEQ + port0/3/1 默认值再设 profile。
- 游戏/路由检测：`AudioManager.getDevices(GET_DEVICES_OUTPUTS)` 出现任一外接输出类型（有线耳机/蓝牙/BLE/USB/HDMI/
  LINE/AUX/DOCK）→ 耳机组；`registerAudioPlaybackCallback` 中 `PLAYER_STATE_STARTED` 的 `getClientUid()` → 包 →
  `ApplicationInfo.category == CATEGORY_GAME` → 游戏音频活跃。无游戏音频自动检测权限时静默降级为仅场景模式触发。

## 界面说明（v4）

- 入口：**设置 → 提示音和振动 → 杜比音效**；摘要「已开启 · 动态」等；点开嵌入 Settings 右栏（两栏）；`am start`
  独立启动时全屏。风格 = 原生 Settings Expressive（`CollapsingToolbarBaseActivity` 标题栏 + 圆角卡片偏好行），
  与原生「旋转设置」参考页一致。
- 页面自上而下：`MainSwitchPreference` 总开关高亮卡（「启用杜比音效」+「已开启 · 动态」/「已关闭」/「不可用」）→
  「场景模式」5 行单选（动态/电影/音乐/游戏/自定义，带摘要；再点已选项无效）→ **仅自定义时显示**「高级调节」：
  - 「输出设备」：扬声器 / 耳机 两行单选（编辑组；默认跟随当前路由；行摘要带「· 当前输出」标记当前实际路由）；
    分类摘要一行小字说明「均衡器由扬声器和耳机共用；智能均衡、音效强度和对白增强按输出设备分别保存」。
  - 「均衡器」：5 段 `SliderPreference`（-6..+6 dB；`+x dB`/`x dB`；共享）。摘要「5 段 · ±6 dB · 扬声器与耳机共享」。
  - 「智能均衡」：无/明亮/均衡/温和（按当前编辑组显示与保存）。
  - 「音效增强」：音效强度 Slider（0–100%，步进 5）、对白增强 Slider（0–10，显示「关闭」或 10%..100%）、
    「恢复默认」（两组+GEQ 全部还原）。
- 关闭主开关时其余控件置灰不可点；重新打开恢复原模式。深/浅色 + 中/英均验证（见 audit §10 截图）。
- 切换「输出设备」编辑组只改 `editGroup`（并刷新界面所显分组的值），不改变实际输出，也不清空另一组；
  路由变化（设备回调）时若 `editGroup=-1` 自动切到新路由组，并重新 `ensure` 应用。

## 构建

```bash
# WSL: /path/to/lineage
source build/envsetup.sh
lunch lineage_TB711FU-cp2a-userdebug
export SOONG_BUILD_GOMEMLIMIT=22GiB
m DolbySettings -j16          # APK-only（v4，约 2–3 分钟；若 soong glob 变更需先重跑分析）
# 整镜像：m systemextimage -j16   # 产出 system_ext.img（由 lead 刷机；APK-first 时直接 remount+push 即可）
```

- 产物：`out/target/product/TB711FU/system_ext/priv-app/DolbySettings/DolbySettings.apk`（v4：versionCode 3/2.1）、
  `system_ext/etc/init/dolby_policy.rc`、`system_ext/etc/dolby/…stereo.xml`、
  `system_ext/etc/permissions/privapp-permissions-dolbysettings.xml`；sepolicy 编进 `system_ext_sepolicy.cil`。
  （`system_ext/bin/dolby_policy_setup` 自 2026-12-17 审计后不再生成。）
- 只涉及 `system_ext`；`/vendor`、`/system` 不变。APK-only 验证：`adb root; adb remount;` push 到
  `/system_ext/priv-app/DolbySettings/DolbySettings.apk` → `kill -9 <pid>`（persistent 自动重启）或重启；
  验证后 `adb unroot`/清 overlay（`adb remount` 的 overlay 在重启后自动清除）。
- 完整调研/实验/验证记录见 `audit-dolby.md`（§6 = v3 及以前，§10 = v4 / task-26）；截图 `dev-notes/shots/dolby_v4_*.png`。

### 验证状态（v4，2026-12-16 13:04–13:25 真机验收通过；详见 `audit-dolby.md` §10.5）

- 通过：游戏 tuning 进入/离开/关杜比/重开/恢复（`speaker_game`/`headphone_game` ↔ `default_internal_speaker`/`default_headphone`）；扬声器/耳机分组独立值（IEQ/强度/对白增强）+ 切组编辑 + `p1/p3` 联动 + 旧 prefs 迁移；GEQ 20 段（5 段滑杆）；自定义关/开保留；`kill -9` 自愈与重启持久化；深色/英文；`恢复默认`→`动态` 默认态；Settings 入口摘要 + 右栏两栏嵌入 + 返回。
- 未验证/降级：自动游戏音频检测真机触发（仅代码审查 + 编译；失效时用「游戏」场景手动触发）；真实耳机/蓝牙/USB 路由切换与听感（无外接设备；按端口值已就位，`AudioDeviceCallback` 仅代码审查）；GEQ 非零值跨重启；开机首条 `applied` 日志（adb root 重连窗口未捕获，重启持久化由自启 pid + DAP 提交日志 + dump 读回佐证）。
- 默认态（交还时）：`enabled=true mode=0 editGroup=-1`、两组 `geq 0 / ieq 0 / deLevel 5 / strength 50`；`secure 1/0`；DAP `p0/p1/p3[ieq=0,deEn=1,ieqAmt=5,deAmt=5]`、`tuning=default_internal_speaker/default_headphone`；无 overlay。
