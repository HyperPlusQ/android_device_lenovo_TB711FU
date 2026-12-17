# ParallelTest — 平行视窗 / 强制横屏测试 App

纯平台测试 App（包名 `com.lenovo.paralleltest`，模块名 `ParallelTest`），不依赖 AndroidX，
不加入 `PRODUCT_PACKAGES`、不进镜像；用 `m ParallelTest -j16` 单独构建后 `adb install -r`。

## 页面与按钮

| Activity | 作用 | 按钮 |
|---|---|---|
| `MainActivity`（LAUNCHER，exported=true） | 入口页；按钮在前、信息区在后 | 打开第二页、打开第三页、打开详情页、打开竖屏锁定页 |
| `SecondActivity` | 动态信息区 + 跳转 | 打开第三页(ThirdActivity)、返回 |
| `ThirdActivity` | 动态信息区 + 跳转 | 打开详情页(DetailActivity)、返回 |
| `DetailActivity` | 动态信息区 | 返回 |
| `PortraitLockActivity` | **manifest 锁定 `android:screenOrientation="portrait"`** | 返回 |

除 `MainActivity` 外全部 `exported="false"`；**所有 Activity 都不设 `configChanges`**（方向/尺寸变化时
自然重建，走 `onCreate`），只有 `PortraitLockActivity` 设了 `screenOrientation="portrait"`。
主题 `@android:style/Theme.DeviceDefault.DayNight`（跟随系统深浅色）。

## 动态信息区（onCreate 设置；onConfigurationChanged 也刷新，兜底）

```
页面: SecondActivity
更新: 14:52:03.123（onCreate）
方向 orientation: ORIENTATION_LANDSCAPE (2)      ← Configuration.orientation 文字
旋转 rotation: ROTATION_90 (90°)                  ← getDisplay().getRotation() 文字
屏幕宽高 px: 3840 x 2560                           ← getResources().getDisplayMetrics()
配置 dp: 1536 x 1024                                ← Configuration.screenWidthDp/HeightDp
窗口 bounds: 3840 x 2560 px                        ← getWindowManager().getCurrentWindowMetrics()
显示 ID: 0
多窗口: false                                      ← isInMultiWindowMode()
包名: com.lenovo.paralleltest
```

「屏幕宽高 px」是资源 metrics（平行视窗嵌入时通常被调整为该 Activity 所在分栏窗口的 metrics）；
「窗口 bounds」是当前窗口的真实 bounds；两者与「配置 dp」一起可判断分栏宽度、强制横屏后的窗口形态。

## 构建与安装

```bash
# 构建（与其它模块串行）：
flock /tmp/pv_build.lock bash -c 'cd ~/lineage && source build/envsetup.sh >/dev/null 2>&1 \
  && lunch lineage_TB711FU-cp2a-userdebug >/dev/null 2>&1 \
  && export SOONG_BUILD_GOMEMLIMIT=22GiB && m ParallelTest -j16'
# 产物（APK 已复制到 dev-notes/pv\ParallelTest.apk）：
find ~/lineage/out -name 'ParallelTest*.apk'

# 安装/启动：
adb install -r "dev-notes/pv\ParallelTest.apk"
adb shell am start -n com.lenovo.paralleltest/.MainActivity
```

> 非导出的 Second/Third/Detail/PortraitLock 不能用普通 `adb shell am start`（uid 2000）直接拉起，
> 会报 `not exported`；userdebug 设备可先 `adb root`（uid 0）再 `am start`，或从 Main 点按钮进入。
> `dev-scripts/pv_device.sh start <component>` 在失败时会提示这一点。

## 配合设备辅助脚本

```bash
bash "/mnt/d/Legion Y900/dev-scripts/pv_device.sh" state
bash "/mnt/d/Legion Y900/dev-scripts/pv_device.sh" rotation
bash "/mnt/d/Legion Y900/dev-scripts/pv_device.sh" acts
bash "/mnt/d/Legion Y900/dev-scripts/pv_device.sh" shot pv_second
bash "/mnt/d/Legion Y900/dev-scripts/pv_device.sh" raw shell uiautomator dump /sdcard/window_dump.xml
```

## 建议的观察点

1. 入口页 → 打开第二页：观察是否出现双栏（Main 左、Second 右），Second 的「窗口 bounds」是否≈半屏宽。
2. Second → Third → Detail：观察是否为同一 Task 内 TaskFragment 嵌入（`pv_device.sh acts` 看 TaskFragment/Hist/bounds）。
3. 打开竖屏锁定页：manifest 锁定 portrait 的页面在强制横屏/平行视窗策略下实际 orientation/rotation/bounds。
4. 各页面的「更新」时间与事件（onCreate）可确认方向变化时 Activity 是否重建。
