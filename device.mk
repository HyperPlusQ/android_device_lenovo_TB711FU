# device.mk for TB711FU (Lenovo Legion Y900 11, beryl)

# A/B
$(call inherit-product, $(SRC_TARGET_DIR)/product/virtual_ab_ota.mk)
$(call inherit-product, $(SRC_TARGET_DIR)/product/virtual_ab_ota/compression.mk)
$(call inherit-product, $(SRC_TARGET_DIR)/product/virtual_ab_ota/vabc_features.mk)

# Dynamic partitions (dynamic_partitions.mk was removed upstream; the flag
# alone is now canonical, see device/generic/* sdk_*.mk)
PRODUCT_USE_DYNAMIC_PARTITIONS := true
PRODUCT_BUILD_SUPER_PARTITION := false

# VNDK / API - vendor SDK 35 (release 15), system SDK 37 (release 17).
# Shipping API follows the vendor (moved here from BoardConfig.mk:
# product/board split forbids PRODUCT_* in BoardConfig).
PRODUCT_SHIPPING_API_LEVEL := 35
PRODUCT_TARGET_VNDK_VERSION := 35

# Rear RGB LED bridge: new platform-side service type + service_contexts
# (compiled into /system_ext/etc/selinux/system_ext_{sepolicy.cil,service_contexts};
#  the stock /vendor policy in use is untouched).
SYSTEM_EXT_PRIVATE_SEPOLICY_DIRS += device/lenovo/TB711FU/sepolicy_ext

# GSI keys: product/gsi_keys.mk was removed upstream. Lineage bringup does not
# need the GSI-testing key path; AVB testkey is already set in BoardConfig.mk.

# Emulated storage
$(call inherit-product, $(SRC_TARGET_DIR)/product/emulated_storage.mk)

# Audio - 4 speakers (Awinic amp + Dolby DAX/Vision services). Stock vendor ships
# audio.service-aidl.mediatek + audio.primary.mt6991.so (both confirmed on stock vendor).
# The aidl service comes from vendor blobs; the AOSP service below is the
# buildable fallback (audio.policy.stub does not exist upstream: dropped).
PRODUCT_PACKAGES += \
    android.hardware.audio.service \
    android.hardware.audio@7.0-impl \
    audio.primary.mt6991

# Bluetooth - stock vendor: bluetooth-service-mediatek + audio 2.0/2.1 + mediatek 2.1/2.2
# (connsys MT6653/MT6639 fw). Vendor side via blobs; keep AOSP audio-impl for the build.
PRODUCT_PACKAGES += \
    android.hardware.bluetooth.audio-impl

# Camera - stock HAL is camera.provider@2.6-impl-mediatek (+ atms/bgservice/isphal daemons,
# camerahalserver). Live cameras: OV13B10 rear 13MP AF+flash (90deg),
# SC820CS front 8MP + OG0VE1B front aux (both 270deg).
# Front aux + face@4.0-service.face + Lenovo faceimport-service suggest face unlock hw; revisit later.
# (No AOSP camera provider service exists upstream under the 2.6 name and
# the vendor ships only camerahalserver + impl lib; camera service wiring
# is deferred to post-boot bringup. The impl lib + daemons already install
# via vendor blobs.)

# Display / Graphics - 2560x3840 (3840x2560 landscape) 144Hz IPS, HDR10/HLG/DolbyVision,
# rounded corners 66px, density 400 (live dumpsys display confirmed).
# Stock vendor composer services are 3.2 + 3.3 (no 2.x binary); keep the AOSP 2.4 service as
# buildable fallback - framework picks the highest registered version at runtime.
# Panel cali: Novatek NT36536 (beryl_nt36536_* in /vendor/etc). Touch: Novatek BOE/CSOT + Goodix.
PRODUCT_PACKAGES += \
    android.hardware.graphics.composer@2.4-service \
    android.hardware.memtrack-service.example

# DRM
PRODUCT_PACKAGES += \
    android.hardware.drm-service.clearkey

# Fastbootd
PRODUCT_PACKAGES += \
    fastbootd \
    android.hardware.fastboot@1.1-impl-mock

# Health (stock also ships health-service.example - same module)
PRODUCT_PACKAGES += \
    android.hardware.health-service.example

# Lights - stock vendor backends: lights-service.mediatek AND vendor.lenovo.hardware.led-service
# (Awinic RGB fw). Keep the example as buildable fallback until a mediatek/lenovo rule exists.
PRODUCT_PACKAGES += \
    android.hardware.lights-service.example

# Power / Thermal - stock vendor backends are mediatek (power.default.so, thermal-service.mediatek,
# mtkpower-service.mediatek). Keep examples as buildable fallbacks.
PRODUCT_PACKAGES += \
    android.hardware.power-service.example
# (thermal-service.example is APEX-only upstream and not listable here;
# vendor thermal-service.mediatek installs via blobs.)

# Sensors - stock vendor backend is sensors-service.multihal + sensors.mt6991.so.
# Live list: bmi3xy accel+gyro (Bosch), stk6b9x ALS+RGBW (Sensortek), tmf880x ToF proximity (ams),
# MTK uncali/significant/step/tilt/wake/device-orientation. No magnetometer/barometer/GPS.
# (sensors-service.example is APEX-only upstream; use the source multihal
# service, which dlopens the vendor sensor HALs.)
PRODUCT_PACKAGES += \
    android.hardware.sensors-service.multihal

# USB - stock vendor backends are usb-aidl + gadget-aidl mediatek services (+ lenovo usb-service).
# Keep the example as buildable fallback. Type-C 3.2.
PRODUCT_PACKAGES += \
    android.hardware.usb-service.example

# Vibrator - stock vendor backend is vibrator-service.mediatek (vibrator.default.so also present).
# Keep the example as buildable fallback.
PRODUCT_PACKAGES += \
    android.hardware.vibrator-service.example

# WiFi (Wi-Fi only device) - stock vendor backend is wifi-service-lazy + hostapd.
# Keep AOSP wifi-service (buildable) + supplicant. hostapd has no such
# module name upstream (AP support comes via the wifi service deps).
PRODUCT_PACKAGES += \
    android.hardware.wifi-service \
    wpa_supplicant

# Auto-brightness tuning RRO (static, target "android", priority 9000).
# Installed as /product/overlay/TB711FUBrightnessOverlay.apk and default-enabled
# (no /product/etc/overlay/config/config.xml => static overlays are enabled and
# immutable, ordered by android:priority for the same target package).
# Overrides: config_autoBrightnessLevels/LcdBacklightValues (vendor RRO table was
# coarse/dim), debounce 1500/2500 (was 4000/8000), slow ramp rate 95 (was 60),
# config_screenBrightnessDimFloat 0.10 (was 0.05).  See rro/TB711FUBrightnessOverlay
# and dev-notes/audit-bright.md.
PRODUCT_PACKAGES += \
    TB711FUBrightnessOverlay

# Display rounded-corner RRO (static, target "android", priority 9000).
# Installed as /product/overlay/TB711FUCornerOverlay.apk and default-enabled
# (same mechanism as TB711FUBrightnessOverlay above).
# Declares the physical panel corner radius: rounded_corner_radius,
# rounded_corner_radius_top and rounded_corner_radius_bottom = 14dp
# (user-measured; 35px at 400dpi).  This makes RoundedCorners /
# ScreenDecorations / ScreenDecorationsUtils.getWindowCornerRadius() report
# 35px, so WM Shell transitions, Launcher3 Quickstep and AppCompatRoundedCorners
# animate app windows with 14dp corners matching the physical panel.
# Before: stock ZUXOS and the LineageOS T4 build had 0dp (no corner radius).
# See rro/TB711FUCornerOverlay and dev-notes/audit-corner.md.
PRODUCT_PACKAGES += \
    TB711FUCornerOverlay

# Lid/cover-sleep default RRO (static, target "android", priority 9000).
# Installed as /product/overlay/TB711FULidOverlay.apk and default-enabled
# (same static-overlay mechanism as the two RROs above).
# Overrides framework-res bool/config_lidControlsSleep from false to true.
# On a fresh settings database DatabaseHelper.defaultLidBehavior() derives
# Settings.Global lid_behavior = 1 (LID_BEHAVIOR_SLEEP) from that bool:
# closing the folio case/hall sensor -> goToSleep(LID_SWITCH),
# opening it -> wakeUpFromLid().  The RRO does not rewrite an existing
# settings database; set it once on an already-booted install with
# `settings put global lid_behavior 1`.
# See rro/TB711FULidOverlay and dt2w-lid/README.md.
PRODUCT_PACKAGES += \
    TB711FULidOverlay

# VINTF vendor manifest (base; HAL fragments from PRODUCT_PACKAGES
# services merge into it automatically as vendor_manifest.xml)
DEVICE_MANIFEST_FILE := $(LOCAL_PATH)/manifest.xml

# Fstab
PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/fstab.mt6991:$(TARGET_COPY_OUT_RAMDISK)/fstab.mt6991 \
    $(LOCAL_PATH)/fstab.mt6991:$(TARGET_COPY_OUT_VENDOR)/etc/fstab.mt6991 \
    $(LOCAL_PATH)/fstab.mt6991.ramdisk:$(TARGET_COPY_OUT_RAMDISK)/fstab.mt6991.ramdisk
# First-stage fstab inside the vendor_boot ramdisk (stock puts
# fstab.mt6991 + fstab.mt8799 alias under first_stage_ramdisk/).
PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/fstab.mt6991:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/first_stage_ramdisk/fstab.mt6991 \
    $(LOCAL_PATH)/fstab.mt6991:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/first_stage_ramdisk/fstab.mt8799 \
    $(LOCAL_PATH)/fstab.mt8799dm:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/first_stage_ramdisk/fstab.mt8799dm
# Ramdisk /sepolicy for the platform fragment (stock carries a monolithic
# policy at vendor_boot root; our build only installs one into the recovery
# fragment). Snapshot of this build's own recovery/root/sepolicy
# (self-consistent with our split policy; boot is SELinux enforcing).
PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/ramdisk-root/sepolicy:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/sepolicy
# Recovery fragment of vendor_boot. The sanctioned path for the recovery
# rc is the generic ramdisk: build/make auto-copies
# $(TARGET_ROOT_OUT)/init.recovery.*.rc into the recovery root when
# assembling it (Makefile ~2765), and the recovery fragment packs the
# recovery root. Recovery-mode first-stage reuses the platform fragment's
# first_stage_ramdisk fstab (AOSP never stages fstab in recovery/root;
# stock carries a redundant copy there); stage ours anyway, harmless.
PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/init.recovery.mt6991.rc:$(TARGET_COPY_OUT_RAMDISK)/init.recovery.mt6991.rc \
    $(LOCAL_PATH)/init.recovery.mt8799.rc:$(TARGET_COPY_OUT_RAMDISK)/init.recovery.mt8799.rc \
    $(LOCAL_PATH)/init.recovery.mt6991.rc:$(TARGET_COPY_OUT_RECOVERY)/root/init.recovery.mt6991.rc \
    $(LOCAL_PATH)/init.recovery.mt8799.rc:$(TARGET_COPY_OUT_RECOVERY)/root/init.recovery.mt8799.rc \
    $(LOCAL_PATH)/fstab.mt6991:$(TARGET_COPY_OUT_RECOVERY)/root/first_stage_ramdisk/fstab.mt6991 \
    $(LOCAL_PATH)/fstab.mt6991:$(TARGET_COPY_OUT_RECOVERY)/root/first_stage_ramdisk/fstab.mt8799 \
    $(LOCAL_PATH)/fstab.mt8799dm:$(TARGET_COPY_OUT_RECOVERY)/root/first_stage_ramdisk/fstab.mt8799dm \
    $(LOCAL_PATH)/fstab.emmc:$(TARGET_COPY_OUT_RECOVERY)/root/first_stage_ramdisk/fstab.emmc
# Recovery-mode second-stage init config. The recovery fragment's
# system/etc/init/hw/init.rc is owned by the Soong module
# bootable/recovery:init_recovery.rc (prebuilt_etc from
# bootable/recovery/etc/init.rc); a PRODUCT_COPY_FILES to the same path is a
# duplicate-target kati error (build#6 proved it). So F1+F2 are patched
# DIRECTLY into bootable/recovery/etc/init.rc (stock AOSP bytes + TB711FU
# bringup: charger de-criticalled, force_fastboot insurance trigger).
# Tree file ramdisk-recovery/.../init.rc is kept as reference only, NOT
# copied anywhere.

# First-stage root files in the vendor_boot platform ramdisk. Stock ships
# a full first-stage root here (init/contexts/linker/tools); our build
# only puts modules+fstab, so static init dies at logo (recovery works
# because AOSP gives ITS root the full set). Mirror the working set:
# - /system/{bin/linker64 + tools, lib64/*}: binaries under
#   first_stage_ramdisk reference absolute /system paths (INTERP/NEEDED);
#   without them e2fsck/fsck can't exec. Sources are the ramdisk-variant
#   outputs, snapshotted into ramdisk-root/ (PRODUCT_COPY_FILES srcs must
#   live in the source tree; Soong fsgen rejects PRODUCT_OUT srcs).
# - first-stage contexts + default.prop + empty linkerconfig: taken from
#   the recovery root of the same build (self-consistent policy).
#   If sepolicy/binaries change, re-snapshot ramdisk-root/ from
#   out/.../vendor_ramdisk/first_stage_ramdisk/system + out/.../recovery/root.
# Mount-point dirs (vendor/odm/product/...) are NOT copied: fs_mgr
# mkdirs them (verified in system/fs/fs_mgr). The 3 dangling symlinks in
# vendor_ramdisk/system/bin (linker_asan64 etc.) are left alone: they
# resolve once the real linker64 lands.
PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/ramdisk-root/system/bin/linker64:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/system/bin/linker64 \
    $(LOCAL_PATH)/ramdisk-root/system/bin/e2fsck:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/system/bin/e2fsck \
    $(LOCAL_PATH)/ramdisk-root/system/bin/fsck.f2fs:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/system/bin/fsck.f2fs \
    $(LOCAL_PATH)/ramdisk-root/system/bin/defrag.f2fs:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/system/bin/defrag.f2fs \
    $(LOCAL_PATH)/ramdisk-root/system/bin/dump.f2fs:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/system/bin/dump.f2fs \
    $(LOCAL_PATH)/ramdisk-root/system/bin/snapuserd:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/system/bin/snapuserd \
    $(LOCAL_PATH)/ramdisk-root/system/lib64/ld-android.so:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/system/lib64/ld-android.so \
    $(LOCAL_PATH)/ramdisk-root/system/lib64/libbase.so:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/system/lib64/libbase.so \
    $(LOCAL_PATH)/ramdisk-root/system/lib64/libc++.so:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/system/lib64/libc++.so \
    $(LOCAL_PATH)/ramdisk-root/system/lib64/libc.so:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/system/lib64/libc.so \
    $(LOCAL_PATH)/ramdisk-root/system/lib64/libdl.so:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/system/lib64/libdl.so \
    $(LOCAL_PATH)/ramdisk-root/system/lib64/libext2_blkid.so:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/system/lib64/libext2_blkid.so \
    $(LOCAL_PATH)/ramdisk-root/system/lib64/libext2_com_err.so:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/system/lib64/libext2_com_err.so \
    $(LOCAL_PATH)/ramdisk-root/system/lib64/libext2_e2p.so:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/system/lib64/libext2_e2p.so \
    $(LOCAL_PATH)/ramdisk-root/system/lib64/libext2fs.so:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/system/lib64/libext2fs.so \
    $(LOCAL_PATH)/ramdisk-root/system/lib64/libext2_quota.so:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/system/lib64/libext2_quota.so \
    $(LOCAL_PATH)/ramdisk-root/system/lib64/libext2_uuid.so:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/system/lib64/libext2_uuid.so \
    $(LOCAL_PATH)/ramdisk-root/system/lib64/liblog.so:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/system/lib64/liblog.so \
    $(LOCAL_PATH)/ramdisk-root/system/lib64/libm.so:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/system/lib64/libm.so \
    $(LOCAL_PATH)/ramdisk-root/system/lib64/libsparse.so:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/system/lib64/libsparse.so \
    $(LOCAL_PATH)/ramdisk-root/system/lib64/libz.so:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/system/lib64/libz.so
# ueventd config for first-stage device-node creation (stock platform
# ships system/etc/ueventd.rc; ours had no system/etc at all; recovery
# works because its ramdisk carries one). Same-build snapshot, text.
PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/ramdisk-root/system/etc/ueventd.rc:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/system/etc/ueventd.rc
# early-adb lifeline (userdebug + unlocked): adbd + its full NEEDED
# closure (verified via readelf). No adb_keys provisioned (product has
# none), so expect unauthorized-but-visible if init gets that far.
PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/ramdisk-root/system/bin/adbd:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/system/bin/adbd \
    $(LOCAL_PATH)/ramdisk-root/system/lib64/libadbd_fs.so:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/system/lib64/libadbd_fs.so \
    $(LOCAL_PATH)/ramdisk-root/system/lib64/libadbd_auth.so:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/system/lib64/libadbd_auth.so \
    $(LOCAL_PATH)/ramdisk-root/system/lib64/libselinux.so:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/system/lib64/libselinux.so \
    $(LOCAL_PATH)/ramdisk-root/system/lib64/libprocessgroup.so:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/system/lib64/libprocessgroup.so \
    $(LOCAL_PATH)/ramdisk-root/system/lib64/libcrypto.so:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/system/lib64/libcrypto.so \
    $(LOCAL_PATH)/ramdisk-root/system/lib64/libpcre2.so:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/system/lib64/libpcre2.so \
    $(LOCAL_PATH)/ramdisk-root/system/lib64/libpackagelistparser.so:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/system/lib64/libpackagelistparser.so
PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/ramdisk-root/default.prop:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/default.prop \
    $(LOCAL_PATH)/ramdisk-root/prop.default:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/prop.default \
    $(LOCAL_PATH)/ramdisk-root/linkerconfig/ld.config.txt:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/linkerconfig/ld.config.txt \
    $(LOCAL_PATH)/ramdisk-root/plat_file_contexts:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/plat_file_contexts \
    $(LOCAL_PATH)/ramdisk-root/plat_service_contexts:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/plat_service_contexts \
    $(LOCAL_PATH)/ramdisk-root/plat_property_contexts:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/plat_property_contexts \
    $(LOCAL_PATH)/ramdisk-root/system_ext_file_contexts:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/system_ext_file_contexts \
    $(LOCAL_PATH)/ramdisk-root/system_ext_service_contexts:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/system_ext_service_contexts \
    $(LOCAL_PATH)/ramdisk-root/system_ext_property_contexts:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/system_ext_property_contexts \
    $(LOCAL_PATH)/ramdisk-root/vendor_file_contexts:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/vendor_file_contexts \
    $(LOCAL_PATH)/ramdisk-root/vendor_service_contexts:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/vendor_service_contexts \
    $(LOCAL_PATH)/ramdisk-root/vendor_property_contexts:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/vendor_property_contexts \
    $(LOCAL_PATH)/ramdisk-root/odm_file_contexts:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/odm_file_contexts \
    $(LOCAL_PATH)/ramdisk-root/odm_property_contexts:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/odm_property_contexts \
    $(LOCAL_PATH)/ramdisk-root/product_file_contexts:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/product_file_contexts \
    $(LOCAL_PATH)/ramdisk-root/product_service_contexts:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/product_service_contexts \
    $(LOCAL_PATH)/ramdisk-root/product_property_contexts:$(TARGET_COPY_OUT_VENDOR_RAMDISK)/product_property_contexts

# TB711FU boot-milestone debug rc (remove after bringup): proves
# second-stage init runs. early-init = backlight+RGB on; boot = red
# off. LEDs never change = first-stage/mount death; red stays on =
# died between early-init and boot.
PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/init.tb711.rc:$(TARGET_COPY_OUT_VENDOR)/etc/init/init.tb711.rc
# NOTE on vendor-era framework libs: Soong already installs source-built
# vendor variants for all of these (verified against the generated
# installs mk), so raw PRODUCT_COPY_FILES would collide with duplicate
# install rules. Raw copies REMOVED. The lib_fixup_remove entries in
# extract-files.py stay: they only prune Soong dep closures so each of our
# prebuilt modules sees a single AIDL version; runtime files come from the
# Soong-installed source builds (same interface versions as stock).

# Permissions - tablet core, wifi, no telephony
PRODUCT_COPY_FILES += \
    frameworks/native/data/etc/tablet_core_hardware.xml:$(TARGET_COPY_OUT_SYSTEM)/etc/permissions/tablet_core_hardware.xml \
    frameworks/native/data/etc/android.hardware.wifi.xml:$(TARGET_COPY_OUT_SYSTEM)/etc/permissions/android.hardware.wifi.xml \
    frameworks/native/data/etc/android.hardware.bluetooth.xml:$(TARGET_COPY_OUT_SYSTEM)/etc/permissions/android.hardware.bluetooth.xml \
    frameworks/native/data/etc/android.hardware.bluetooth_le.xml:$(TARGET_COPY_OUT_SYSTEM)/etc/permissions/android.hardware.bluetooth_le.xml \
    frameworks/native/data/etc/android.hardware.camera.xml:$(TARGET_COPY_OUT_SYSTEM)/etc/permissions/android.hardware.camera.xml \
    frameworks/native/data/etc/android.hardware.camera.front.xml:$(TARGET_COPY_OUT_SYSTEM)/etc/permissions/android.hardware.camera.front.xml \
    frameworks/native/data/etc/android.hardware.opengles.aep.xml:$(TARGET_COPY_OUT_SYSTEM)/etc/permissions/android.hardware.opengles.aep.xml \
    frameworks/native/data/etc/android.hardware.touchscreen.multitouch.jazzhand.xml:$(TARGET_COPY_OUT_SYSTEM)/etc/permissions/android.hardware.touchscreen.multitouch.jazzhand.xml \
    frameworks/native/data/etc/android.hardware.usb.host.xml:$(TARGET_COPY_OUT_SYSTEM)/etc/permissions/android.hardware.usb.host.xml \
    frameworks/native/data/etc/android.hardware.vulkan.compute-0.xml:$(TARGET_COPY_OUT_SYSTEM)/etc/permissions/android.hardware.vulkan.compute.xml \
    frameworks/native/data/etc/android.hardware.vulkan.level-1.xml:$(TARGET_COPY_OUT_SYSTEM)/etc/permissions/android.hardware.vulkan.level.xml \
    frameworks/native/data/etc/android.hardware.vulkan.version-1_3.xml:$(TARGET_COPY_OUT_SYSTEM)/etc/permissions/android.hardware.vulkan.version.xml

# Rear RGB LED control app (source under ledcontrol/, module LedControl) + privapp allowlist.
# Guarded by wildcard so a build without the app directory cannot fail on an unknown module.
ifneq ($(wildcard $(LOCAL_PATH)/ledcontrol/Android.bp),)
PRODUCT_PACKAGES += LedControl
PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/ledcontrol/privapp-permissions-ledcontrol.xml:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/permissions/privapp-permissions-ledcontrol.xml
endif

# Display refresh-rate control app (source under refreshcontrol/, module RefreshControl) + privapp allowlist.
# Writes Settings.System min_refresh_rate / peak_refresh_rate (lock 144/120/60 Hz or auto);
# entry in Settings → Display → 「屏幕刷新率」 (DisplaySettings). Guarded by wildcard like ledcontrol.
ifneq ($(wildcard $(LOCAL_PATH)/refreshcontrol/Android.bp),)
PRODUCT_PACKAGES += RefreshControl
PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/refreshcontrol/privapp-permissions-refreshcontrol.xml:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/permissions/privapp-permissions-refreshcontrol.xml
endif

# Dolby Atmos control app (source under dolby/, module DolbySettings) + privapp allowlist;
# stereo audio policy (bind-mounted over /vendor/etc by init's builtin mount in
# dolby/policy/dolby_policy.rc; rule in sepolicy_ext/dolby_policy.te). See
# dev-notes/audit-dolby.md and audit-selinux.md. Guarded by wildcard like ledcontrol.
ifneq ($(wildcard $(LOCAL_PATH)/dolby/Android.bp),)
PRODUCT_PACKAGES += DolbySettings
PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/dolby/privapp-permissions-dolbysettings.xml:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/permissions/privapp-permissions-dolbysettings.xml \
    $(LOCAL_PATH)/dolby/policy/dolby_policy.rc:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/init/dolby_policy.rc \
    $(LOCAL_PATH)/dolby/policy/audio_policy_configuration_a2dp_offload_enable_cg_enable.xml:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/dolby/audio_policy_configuration_a2dp_offload_enable_cg_enable.xml
endif

# 平行视窗 / 强制横屏 模式设置 app (source under parallelview/, module ParallelView) + privapp allowlist.
# Writes Settings.Secure "parallel_view_modes" (pkg=mode;...); framework side
# (ParallelViewConfig / ActivityRecord / ActivityThread / Jetpack SplitController) consumes it.
# Entry in Settings → Display → 「平行视窗」 (DisplaySettings). Guarded by wildcard like ledcontrol.
ifneq ($(wildcard $(LOCAL_PATH)/parallelview/Android.bp),)
PRODUCT_PACKAGES += ParallelView
PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/parallelview/privapp-permissions-parallelview.xml:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/permissions/privapp-permissions-parallelview.xml
endif

# AppMarket 应用商店（预编译 APK，源码仓库 HyperPlusQ/AppMarket-Material v2.6.0 release，
# 模块 appmarket/Android.bp，安装到 /system_ext/priv-app）+ privapp allowlist。
# 作为系统特权应用授予 INSTALL_PACKAGES，供应用内「系统特权」方式后台静默安装
# （USER_ACTION_NOT_REQUIRED；UPDATE_PACKAGES_WITHOUT_USER_ACTION 为 normal 权限自动授予）。
# 详见 appmarket/README.md。Guarded by wildcard like ledcontrol.
ifneq ($(wildcard $(LOCAL_PATH)/appmarket/Android.bp),)
PRODUCT_PACKAGES += AppMarket
PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/appmarket/privapp-permissions-appmarket.xml:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/permissions/privapp-permissions-appmarket.xml
endif

# Soong namespaces
PRODUCT_SOONG_NAMESPACES += \
    $(LOCAL_PATH)

# Call proprietary blobs (generated by setup-makefiles.sh)
$(call inherit-product-if-exists, vendor/lenovo/TB711FU/TB711FU-vendor.mk)

# MindTheGapps 17.0.0-arm64 payload (gapps/files + gapps/Android.bp; installed by gapps.mk).
# Guarded by wildcard so a build without the gapps/ directory cannot fail on unknown modules.
ifneq ($(wildcard $(LOCAL_PATH)/gapps/Android.bp),)
include $(LOCAL_PATH)/gapps.mk
endif
