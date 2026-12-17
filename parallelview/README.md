# ParallelView（平行视窗设置）

`com.lenovo.parallelview` —— system_ext 特权应用，为每个可启动应用选择显示模式。
入口：系统设置 → 显示 → 其他显示控件 →「平行视窗」（`DisplaySettings` 的 `parallel_view` 项）。
无常驻组件（无 Service / Receiver / 通知），不提供 LAUNCHER 入口。

## 数据存储（与 framework 约定，勿改）

- 键：`Settings.Secure.parallel_view_modes`（字符串）
- 格式：`pkg=mode;pkg=mode;`（分号分隔、无空格；没有记录的包视为 `1`）
- mode：`1` = 应用原生（native，默认）、`2` = 强制横屏（force-landscape）、`3` = 平行视窗（parallel-view）
- 示例：`com.foo.bar=3;com.baz.qux=2;`
- 语义（framework 侧实现）：
  - 应用原生：不做任何改变；
  - 强制横屏：仅当设备处于横屏时强制应用横屏显示；
  - 平行视窗：应用内新页面与上一页左右分栏（需 app 支持多页面；竖屏时保持原生）。
- 修改后重新打开应用生效。
- 读取容错：坏 token、未知 mode 忽略；写回时按包名排序、只输出 2/3 档，全部默认时写空串。
- 读取：`Settings.Secure.getString(cr, "parallel_view_modes")`；写入：`Settings.Secure.putString(...)`
  （SettingsProvider 对 Secure 写入只校验 `WRITE_SECURE_SETTINGS`，见
  `SettingsProvider.mutateSecureSetting`）。

## 文件

- `Android.bp`：`android_app`（`system_ext_specific: true`、`privileged: true`、`certificate: "platform"`、
  `platform_apis: true`、`optimize.enabled: false`）。
- `AndroidManifest.xml`：仅声明 `WRITE_SECURE_SETTINGS`；带 `<queries>` 兜底 launcher 意图可见性
  （不用 `QUERY_ALL_PACKAGES`）。
- `privapp-permissions-parallelview.xml`：特权白名单（`WRITE_SECURE_SETTINGS`）。
  需由 device.mk 拷贝到 `/system_ext/etc/permissions/` 并加入 `PRODUCT_PACKAGES`（lead 负责）。
- `src/com/lenovo/parallelview/ParallelViewSettingsActivity.java`：CollapsingToolbarBaseActivity +
  ExpressiveDesignEnabledProvider（与 RefreshControl / LedControl 同一套）。
- `src/com/lenovo/parallelview/ParallelViewSettingsFragment.java`：SettingsBasePreferenceFragment，
  说明卡片 + 应用列表（后台查询 `queryIntentActivities(MAIN/LAUNCHER)`，按名称排序）+ 三选一
  Material 3 单选对话框 + 全部恢复原生。
- `src/com/lenovo/parallelview/ParallelViewStore.java`：`parallel_view_modes` 解析/序列化/读写。
- `res/xml/parallel_view_settings.xml`：偏好树（说明、显示模式说明、应用列表占位、全部恢复原生）。
- `res/values/strings.xml`、`res/values-zh-rCN/strings.xml`：英文 / 简体中文。
- `res/values/themes.xml`：`ParallelViewDialogTheme`（Material 3 Expressive + 动态取色，仅对话框用）。
- `res/drawable/ic_parallel_view.xml`：应用图标（圆角底板 + 左右分栏）。
- `res/layout/parallel_view_activity.xml`：内容容器。

## 构建 / 验证

```
flock /tmp/pv_build.lock bash -c 'cd ~/lineage && source build/envsetup.sh >/dev/null 2>&1 && lunch lineage_TB711FU-cp2a-userdebug >/dev/null 2>&1 && export SOONG_BUILD_GOMEMLIMIT=22GiB && m ParallelView -j16'
```

产物：`out/target/product/TB711FU/system_ext/priv-app/ParallelView/ParallelView.apk`。
