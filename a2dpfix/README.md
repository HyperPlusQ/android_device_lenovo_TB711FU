# A2DP 游戏音频低延迟重配修复（AirPods 在游戏中无声）

## 问题

连接 AirPods Pro 后在游戏（原神，`com.miHoYo.Yuanshen`）内播放音频没有声音；
连接后播放普通音乐/视频正常。A2DP 空闲约 50 s 后可能自行断开，重配后也可能维持连接但静音。

## 根因

1. 游戏音轨使用 `USAGE_GAME`；A2DP 侧 `BluetoothAudioPortImpl::updateSourceMetadata()`
   把 track usage 映射为 `audio_context`（`AUDIO_USAGE_GAME` → `BTAV_A2DP_CODEC_AUDIO_CONTEXT_GAME`）。
2. `btif_av_source_metadata_changed(audio_context)` 因此发出
   `BTIF_AV_SET_LATENCY_REQ_EVT{is_low_latency=true, reconfigure_codec=true}`：
   `bta_av_co` 更新 codec 配置 → `btif_a2dp_source_end_session` / `stop_audio_req` / `endSession`
   → `a2dp_aac_encoder_update` → `start_session` → `AVDT_SuspendReq`，并置 ACL low latency。
3. A2DP offload 关闭（`persist.bluetooth.a2dp_offload.disabled=true`，走 MTK 软件 AAC 编码，
   因为 offload 开启时 ADSP 约 3 s 后 suspend，同样无声）时，这条重配路径在 MTK 软件通路上
   不能正常恢复：`A2dpStateMachine: Connected: ignoring event: CONNECT`，不再 `started playing`
   （静音）；或恢复后持续 `A2DP aac underflow: ONLY READ 0 BYTES OUT OF 4096`，约 10 s 后
   `BTA_AV_STOP/CLOSE` 断连。普通音乐为 `USAGE_MEDIA`，不触发重配，所以正常。

日志见 2026-12-21 19:59 复现：`btif_av_source_metadata_changed: audio_context=8` →
`BTIF_AV_SET_LATENCY_REQ_EVT ... is_low_latency=true` → `updating the codec configuration for low_latency=true`。

## 修复

`packages/modules/Bluetooth/system/audio_hal_interface/aidl/a2dp/bluetooth_audio_port_impl.cc`
`audioUsageToAudioContext()`：`AUDIO_USAGE_GAME` 返回 `BTAV_A2DP_CODEC_AUDIO_CONTEXT_MEDIA`（不再产生 GAME context）。

- 之后 `SourceMetadataChanged(MEDIA)` → `is_low_latency=false`，`GetLowLatencyMode()` 默认 false → 跳过 codec 重配，
  软件 A2DP 流保持稳定（软件编码本来也没有低延迟收益）。
- 影响面：仅蓝牙栈对 `USAGE_GAME` 的 audio context 归类；音乐/通话/通知等分类不变；HAL 侧
  `SetLatencyMode` 回调路径不受影响（本补丁不涉及）。

## 状态 / 验证

- 源码补丁已应用到 WSL 树 `~/lineage/packages/modules/Bluetooth`（2026-12-21），**尚未编译**；
  编译：`cd ~/lineage && source build/envsetup.sh && lunch lineage_TB711FU-cp2a-userdebug && m systemimage -j16`
  （Bluetooth 在 `com.android.btservices` APEX，随 system.img），再重建 vbmeta trio 并刷机。
- 验证：刷机后连 AirPods，启动原神；logcat 不应再出现
  `BTIF_AV_SET_LATENCY_REQ_EVT ... is_low_latency=true` / `updating the codec configuration`；
  应看到游戏音轨走 A2DP（`deviceIds:[BT A2DP Out port]`）且 `A2dpStateMachine: Connected: started playing` 持续、无 underflow、声音正常。
- 相关 commit：`5ef2e40`（BT 经典 profile 补齐 + A2DP offload 关闭 + 20261221 构建/AppMarket 2.6.1）。

## 编译与验证（2026-12-21 21:04 已上机）

- 编译：只改 `packages/modules/Bluetooth/system/audio_hal_interface/aidl/a2dp/bluetooth_audio_port_impl.cc`，
  `m systemimage -j16` 重编 `libbt-audio-hal-interface` → `libbluetooth_jni` → `com.android.bt` APEX（2m59s）
  + vbmeta 三件（1m28s）；`system.img` sha256 `04a71849fcdb06332aa722f9f09e0f0b31201e6d017fb9ac5d8c5a672e5e8d95`
  （2026-12-21 20:57:35，inc 1797857855）。
- 刷机：bootloader 刷 vbmeta/vbmeta_system/vbmeta_vendor + fastbootd 刷 system（system_ext/product 沿用 12-20 的 21:22:25 构建）。
- 验证（20261221c 系统 + btfix，AirPods Pro 自动回连，原神在前台）：
  - `btif_av_source_metadata_changed: audio_context=4`（MEDIA，原为 8=GAME）；
  - `BTIF_AV_SET_LATENCY_REQ_EVT ... is_low_latency=false`（9 次）、`is_low_latency=true` 0 次；
  - `A2dpStateMachine: Connected: ignoring event: CONNECT` 及 `UNDERFLOW` 0 次；
  - A2DP 软件通路 `state=STARTED`，游戏音轨（AAudio `USAGE_GAME` piid 95 与 AudioTrack piid 111）
    的 `deviceIds` 均为 `[26]` = "BT A2DP Out"（AirPods Pro）`@:70:AE:2A:5A:98:B0`；
  - 连接 3+ 分钟保持 `STATE_CONNECTED`、`mActiveDevice` = AirPods、A2DP 未 suspend（此前数秒内静音/断连）。
- 2026-12-22：包含以上修复的 20261222 整包已发布（`release\TB711FU-LineageOS-24.0-20261222.7z`；20261221 未单独打包）。
