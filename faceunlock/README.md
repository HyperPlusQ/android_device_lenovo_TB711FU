# 人脸解锁（系统）— 录入失败修复

## 问题

设置 → 安全与隐私 → 设备解锁 → 人脸解锁 → 添加面孔，录入失败并提示「无法注册面孔」（通用错误弹窗）。
修复前实测：FaceEnrollEnrolling 启动后 0.14–3.16 s 即失败。

## 根因

Lineage Settings 在人脸录入时自己用 CameraManager 打开前置相机做预览（`FaceEnrollPreviewFragment`），
与 MTK/ArcSoft 人脸 HAL（`vendor/bin/hw/android.hardware.biometrics.face@4.0-service.face`，自管相机）冲突：

```
CameraService: connect call (PID 1017 face HAL, camera 1)   ← HAL 开相机
CameraService: connect call (PID settings, camera 1)        ← Settings 预览也开相机
CameraService: connect evicting conflicting client for camera ID 1
Camera2ClientBase: Camera 1: Shutting down / disconnect PID 1017
face@4.0-service.face: createDefaultRequest ... Device is not initialized!
Camera start failed! status:-10008
→ FaceEnrollClient error → 「无法注册面孔」
```

## 修复

`packages/apps/Settings/res/values/lineage_config.xml`：`config_face_enroll_hal_owns_camera` `false` → `true`（1 行）。

- true 时 `FaceEnrollEnrolling` 走 HAL-owned 分支：Settings 只提供 SurfaceView 表面，经 `FaceEnrollOptions.surfacePreview` 传给 HAL（AIDL v4 `enrollWithOptions`）；HAL 自己开相机并渲染预览，不再有第二个相机客户端。
- 平台侧需支持 AIDL v4+ 的 `enrollWithOptions`（本机 platform `IFace` v5；`system/sepolicy` 与 `plat_service_contexts` 已有 face 条目，无需改动）。
- 本机 2026-12-18 构建已包含此修补（镜像 `system_ext` / `Settings.apk`）；源码补丁见同目录 patch（`git apply` 到 `packages/apps/Settings`）。

## 验证（真机，2026-12-17/18）

- 录入：SurfaceView 1080×1080；HAL 自开相机（640×480 帧）；ArcSoft 取帧（中间帧 INSUFFICIENT/POOR_GAZE/FACE_OBSCURED/GOOD；期间 SystemUI 提示「无法创建您的脸部模型，请重试。」为过程引导，非失败）；`BiometricLogger: Enrolled! Modality: face, latency: 10133`（约 10.1 s）；`dumpsys face` prints count=1；Settings 显示「已添加面孔」。
- 锁屏：亮屏 keyguard → `FaceAuthenticationClient`（com.android.systemui, DeviceEntryAuthentication）→ `Authenticated! Modality: face` → `Scheduler Finishing success: true` → `authenticationState: Succeeded(FACE)` → `KeyguardUnlock` → 解锁，无需滑动（1.4 s / 2.0 s，两次均通过）。
- 全量报告：`D:\Legion Y900\flash\tmp\reports\audit-face-unlock.md`；包：`TB711FU-LineageOS-24.0-20261217-pv2`。
