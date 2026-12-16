# BoardConfig for Lenovo Legion Y900 11 (TB711FU, beryl) - MT6991 bringup
# Based on: official ZUXOS_2.5.11.118_261024_PRC (Android 17 system SDK 37 + vendor SDK 35, Virtual A/B, GKI)
# Fingerprint: Lenovo/TB711FU_PRC/TB711FU:17/CP2A.260605.016/ZUXOS_2.5.11.118_261024_PRC:user/release-keys
# Kernel: 6.6.118-android15-8-ge6d21220be73-ab15042318 (GKI KMI android15-8; userspace is A17)
# NOTE: kernel KMI says android15 but live ro.build.version.release=17/sdk=37. Board shipping API
# follows the VENDOR (SDK 35); system side is 37. Do not "fix" shipping API to 37.
# Status: WIP, remaining TODO(真机) need live-device dump (fstab verbatim, avb rollback, getprop)

DEVICE_PATH := device/lenovo/TB711FU
BOARD_VENDOR := lenovo

# Architecture - Dimensity 9500s (MT6991 family): 1x X925 + 3x X4 + 4x A720, arm64
TARGET_ARCH := arm64
TARGET_ARCH_VARIANT := armv9-a
TARGET_CPU_ABI := arm64-v8a
TARGET_CPU_ABI2 :=
TARGET_CPU_VARIANT := generic
TARGET_CPU_VARIANT_RUNTIME := cortex-x925
TARGET_2ND_ARCH :=
TARGET_2ND_ARCH_VARIANT :=
TARGET_2ND_CPU_ABI :=
TARGET_BOARD_SUFFIX := _64
TARGET_USING_64_BIT_BINDER := true

# Platform
TARGET_BOARD_PLATFORM := mt6991
TARGET_BOARD_PLATFORM_GPU := immortalis-g925
TARGET_BOOTLOADER_BOARD_NAME := TB711FU
TARGET_NO_BOOTLOADER := true

# Official bootconfig confirms: androidboot.hardware=mt6991, project beryl_prc_wifi (MT6991_Android_scatter)
# TODO(真机): confirm via `adb shell getprop ro.board.platform ro.hardware` (expect mt6991)

# Bootloader / kernel - GKI 2.0, boot v4 + vendor_boot v4 + init_boot
# Official sizes (scatter + file sizes): boot 64MB, vendor_boot 64MB, init_boot 8MB, dtbo 8MB
# Measured images (TB711_ZUXOS_2.5.11.118_Tool/image):
#   boot 67108864 sha256:b20963abbbd8abbd985ce9033a90948cc6a87ef6f64fdfe51d6a617c3568ce4a (kernel 17265240, ramdisk 0, v4)
#   vendor_boot 67108864 sha256:28c63551722d527de7a1f60230392b3a421df8e7d3463d6282fd034f97873613
#     v4, page 4096, kernel_addr 0x80000000, ramdisk_addr 0xa6f00000, vendor_ramdisk 27340623,
#     tags 0x87c80000, dtb 549122 @0x87c80000, ramdisk_table 2x108, bootconfig 51
#     cmdline: "bootopt=64S3,32N2,64N2 bootconfig" (+ bootconfig: androidboot.hypervisor.protected_vm.supported=true)
#   init_boot 8388608 sha256:b4de492fbad51b6d5316b05c77b35cd7a26898a0e4395fe39cd09dde7279865b (ramdisk 2750601, v4)
#   dtbo 8388608 sha256:0ac586ad91302082382d117694939c3c24d55ea010461c3d0040c726e1556cc3
BOARD_BOOT_HEADER_VERSION := 4
BOARD_VENDOR_BOOT_HEADER_VERSION := 4
BOARD_INIT_BOOT_HEADER_VERSION := 4
BOARD_KERNEL_PAGESIZE := 4096
# Load addresses MUST match stock (verified 2026-12-12 via unpack_bootimg
# on official ZUXOS images: kernel 0x80000000, ramdisk 0xa6f00000,
# tags/dtb 0x87c80000, page 4096). The old 0x3fff8000 base put the kernel
# at 0x40000000 -> instant reboot loop. addr = base + offset.
# NOTE: the vendor_boot make rule only passes --base/--pagesize from
# BOARD_* vars; the offsets below are fed explicitly through
# BOARD_MKBOOTIMG_ARGS (mkbootimg defaults would land in 0x40xxxxxx).
BOARD_KERNEL_BASE := 0x7FFF8000
BOARD_KERNEL_OFFSET := 0x00008000
BOARD_RAMDISK_OFFSET := 0x26f08000
BOARD_KERNEL_TAGS_OFFSET := 0x07C88000
BOARD_DTB_OFFSET := 0x07C88000
# Official cmdline is "bootopt=64S3,32N2,64N2 bootconfig"; the build system
# appends the trailing "bootconfig" token itself for header v4 vendor_boot,
# so do NOT include it here (doing so produced a duplicated token).
# init_fatal_reboot_target=recovery removed: with no recovery available it
# turns any init failure into a reboot loop.
BOARD_KERNEL_CMDLINE := bootopt=64S3,32N2,64N2
# TODO(真机): append full `cat /proc/cmdline` from live device here

BOARD_KERNEL_IMAGE_NAME := Image.lz4
TARGET_KERNEL_SOURCE :=
TARGET_KERNEL_CONFIG :=
# MTK has no public kernel source for this tablet yet: use prebuilt
TARGET_FORCE_PREBUILT_KERNEL := true
TARGET_PREBUILT_KERNEL := kernel/lenovo/mt6991-prebuilt/Image.lz4
BOARD_PREBUILT_DTBOIMAGE := kernel/lenovo/mt6991-prebuilt/dtbo.img
# DTB: stock layout is DTB-in-vendor_boot (549122 bytes), boot.img v4 carries
# no DTB. The build system only generates out/.../dtb.img from
# BOARD_PREBUILT_DTBIMAGE_DIR (a dir of *.dtb), and vendor_boot hard-depends
# on it. INCLUDE must be literally true (board_config.mk errors otherwise);
# boot.img still gets NO --dtb because BUILDING_VENDOR_BOOT_IMAGE is set
# (see build/make boot/vendor_boot rules). Matches stock layout exactly.
BOARD_PREBUILT_DTBIMAGE_DIR := $(DEVICE_PATH)/dtb
BOARD_INCLUDE_DTB_IN_BOOTIMG := true
BOARD_KERNEL_SEPARATED_DTBO := true

# Boot image sizes - from your image folder (bytes)
# Confirmed by MT6991_Android_scatter.txt AND live fastboot getvar (2026-12-11, slot b, unlocked):
# boot/vendor_boot 0x4000000, init_boot/dtbo 0x800000, vbmeta* 0x800000, super 0x5c0000000.
# Live extras: modelname TB711FU, product beryl_prc_wifi, hwboardid MT8799_12+256_20 (12GB+256GB),
# lk 0x1000000/slot, userdata 0x34e37f8000 f2fs, bootloader beryl_prc_wifi_9d7e86150_202611261734.
BOARD_BOOTIMAGE_PARTITION_SIZE := 67108864
BOARD_VENDOR_BOOTIMAGE_PARTITION_SIZE := 67108864
BOARD_INIT_BOOT_IMAGE_PARTITION_SIZE := 8388608
BOARD_DTBOIMG_PARTITION_SIZE := 8388608
BOARD_FLASH_BLOCK_SIZE := 262144

# Output paths (new build system defaults to system/vendor; a real vendor
# image needs the split paths, cf. BoardConfigMainlineCommon.mk)
TARGET_COPY_OUT_VENDOR := vendor
TARGET_COPY_OUT_SYSTEM_EXT := system_ext
TARGET_COPY_OUT_PRODUCT := product
TARGET_COPY_OUT_VENDOR_DLKM := vendor_dlkm
TARGET_COPY_OUT_SYSTEM_DLKM := system_dlkm
TARGET_COPY_OUT_ODM_DLKM := odm_dlkm

# mkbootimg args
BOARD_MKBOOTIMG_ARGS += --header_version $(BOARD_BOOT_HEADER_VERSION)
BOARD_MKBOOTIMG_ARGS += --pagesize $(BOARD_KERNEL_PAGESIZE)
BOARD_MKBOOTIMG_ARGS += --kernel_offset $(BOARD_KERNEL_OFFSET)
BOARD_MKBOOTIMG_ARGS += --ramdisk_offset $(BOARD_RAMDISK_OFFSET)
BOARD_MKBOOTIMG_ARGS += --tags_offset $(BOARD_KERNEL_TAGS_OFFSET)
BOARD_MKBOOTIMG_ARGS += --dtb_offset $(BOARD_DTB_OFFSET)
BOARD_VENDOR_MKBOOTIMG_ARGS += --header_version $(BOARD_VENDOR_BOOT_HEADER_VERSION)

# init_boot uses its own arg var (NOT BOARD_MKBOOTIMG_ARGS). Without this,
# mkbootimg writes header_version 0 (stock: 4) and LK misparses the image
# -> instant reboot before fastbootd can even start.
BOARD_MKBOOTIMG_INIT_ARGS += --header_version $(BOARD_INIT_BOOT_HEADER_VERSION)

# The vendor_boot platform ramdisk needs real first-stage files at
# absolute /system paths (linker/tools/libs/contexts, all snapshotted
# into ramdisk-root/). They are ELF binaries, and AOSP forbids ELF in
# PRODUCT_COPY_FILES (check-elf-prebuilt-product-copy-files, wants
# cc_prebuilt_* which has no vendor_ramdisk support in this branch).
# These are NOT third-party blobs: byte-identical outputs of this same
# build, snapshotted for layout reasons. Escape hatch it is.
BUILD_BROKEN_ELF_PREBUILT_PRODUCT_COPY_FILES := true

# Stock vendor_boot carries a 51-byte bootconfig blob
# (androidboot.hypervisor.protected_vm.supported=true). Keep it.
# NOTE: androidboot.selinux=permissive does NOT work on this device: the
# stock user-build init is compiled with ALLOW_PERMISSIVE_SELINUX=0
# (system/core/init/selinux.cpp IsEnforcing() hard-returns true), so a
# permissive cmdline/bootconfig is ignored. Do not re-add it as a debug switch.
BOARD_BOOTCONFIG += androidboot.hypervisor.protected_vm.supported=true

# A/B + Virtual A/B - official super LP metadata carries _a/_b slots; no odm slot (odm empty on stock)
AB_OTA_UPDATER := true
AB_OTA_PARTITIONS += \
    boot \
    init_boot \
    vendor_boot \
    dtbo \
    vbmeta \
    vbmeta_system \
    vbmeta_vendor \
    vendor \
    vendor_dlkm \
    system \
    system_ext \
    product \
    odm_dlkm \
    system_dlkm
# Stock layout is boot(kernel-only) + vendor_boot(platform+recovery) +
# init_boot(generic). RECOVERY_AS_BOOT=true kills init_boot and stuffs the
# 16MB generic+recovery ramdisk into boot.img (stock: 0) -> reboot loop.
# Use vendor_boot recovery instead: generic ramdisk goes to init_boot,
# recovery fragment goes to vendor_boot (matches stock 26M+1M split).
BOARD_USES_RECOVERY_AS_BOOT := false
BOARD_MOVE_RECOVERY_RESOURCES_TO_VENDOR_BOOT := true
BOARD_INCLUDE_RECOVERY_RAMDISK_IN_VENDOR_BOOT := true
TARGET_NO_RECOVERY := true
# Vendor-boot first-stage kernel modules: the FULL 253 stock .ko set for
# the stock prebuilt kernel (GKI, no module source). An earlier partial
# copy (81 files, a-m only) missed watchdog/pinctrl/clk essentials ->
# instant reboot. Staged under modules/vendor_boot.
BOARD_VENDOR_RAMDISK_KERNEL_MODULES += $(wildcard $(DEVICE_PATH)/modules/vendor_boot/*.ko)
# Load ORDER replicates stock modules.load verbatim (watchdog/mrdump/
# pinctrl/clk first; alphabetical or depmod order bootloops). Order files
# are exact copies of stock lib/modules/modules.load{,.recovery}.
BOARD_VENDOR_RAMDISK_KERNEL_MODULES_LOAD += $(addprefix $(DEVICE_PATH)/modules/vendor_boot/,$(strip $(shell cat $(DEVICE_PATH)/modules/vendor_boot/load-order.txt)))
BOARD_VENDOR_RAMDISK_RECOVERY_KERNEL_MODULES_LOAD += $(addprefix $(DEVICE_PATH)/modules/vendor_boot/,$(strip $(shell cat $(DEVICE_PATH)/modules/vendor_boot/load-order-recovery.txt)))
# (BOARD_BUILD_SYSTEM_ROOT_IMAGE removed: obsolete upstream, system-as-root
# is now unconditional)
BOARD_USES_GENERIC_AUDIO := true

# Dynamic partitions - super 0x5c0000000 from MT6991_Android_scatter.txt (linear 0xe1000000)
# LP partition names seen in stock super.img: product_a, odm_dlkm_a, system_a/b, system_dlkm_a,
# system_ext_a, vendor_a, vendor_dlkm_a (no odm_a -> odm dropped).
# TODO(真机): `lpdump` on live device to confirm group name/size verbatim.
# NOTE: PRODUCT_* flags live in device.mk now (product/board split); BOARD_*
# sizes stay here.
BOARD_SUPER_PARTITION_SIZE := 24696061952
BOARD_SUPER_PARTITION_GROUPS := main
# Group max 24693964800 from live `su -c lpdump` (main_a/main_b); super 24696061952 via getvar.
BOARD_MAIN_SIZE := 24693964800
BOARD_MAIN_PARTITION_LIST := \
    vendor \
    vendor_dlkm \
    system \
    system_ext \
    product \
    odm_dlkm \
    system_dlkm
BOARD_PARTITION_LIST := $(BOARD_MAIN_PARTITION_LIST)

# Filesystems - stock fstab uses erofs ro + f2fs userdata, slotselect + avb
BOARD_SYSTEMIMAGE_FILE_SYSTEM_TYPE := erofs
BOARD_SYSTEM_EXTIMAGE_FILE_SYSTEM_TYPE := erofs
BOARD_PRODUCTIMAGE_FILE_SYSTEM_TYPE := erofs
BOARD_VENDORIMAGE_FILE_SYSTEM_TYPE := erofs
BOARD_VENDOR_DLKMIMAGE_FILE_SYSTEM_TYPE := erofs
BOARD_SYSTEM_DLKMIMAGE_FILE_SYSTEM_TYPE := erofs
BOARD_ODM_DLKMIMAGE_FILE_SYSTEM_TYPE := erofs
BOARD_USERDATAIMAGE_FILE_SYSTEM_TYPE := f2fs
TARGET_USERIMAGES_USE_EXT4 := false
TARGET_USERIMAGES_USE_F2FS := true
# mkfs.erofs -C takes the physical cluster size in bytes and requires it
# to be >= the 4096 block size (1024 fails with "invalid physical
# clustersize"). 16384 is the common value used by other devices.
BOARD_EROFS_PCLUSTER_SIZE := 16384
BOARD_USES_METADATA_PARTITION := true

# AVB - stock vbmeta* are AVB0 (vbmeta 12288B, system/vendor 4096B); keep enabled, testkey until release key ready
# TODO(真机): `avbtool info_image --image vbmeta.img` to fill real rollback indexes.
BOARD_AVB_ENABLE := true
BOARD_AVB_MAKE_VBMETA_IMAGE_ARGS += --flags 3
BOARD_AVB_VBMETA_SYSTEM := system system_ext product system_dlkm
BOARD_AVB_VBMETA_SYSTEM_KEY_PATH := external/avb/test/data/testkey_rsa2048.pem
BOARD_AVB_VBMETA_SYSTEM_ALGORITHM := SHA256_RSA2048
BOARD_AVB_VBMETA_SYSTEM_ROLLBACK_INDEX := 0
BOARD_AVB_VBMETA_SYSTEM_ROLLBACK_INDEX_LOCATION := 1
BOARD_AVB_VBMETA_VENDOR := vendor vendor_dlkm odm_dlkm
BOARD_AVB_VBMETA_VENDOR_KEY_PATH := external/avb/test/data/testkey_rsa2048.pem
BOARD_AVB_VBMETA_VENDOR_ALGORITHM := SHA256_RSA2048
BOARD_AVB_VBMETA_VENDOR_ROLLBACK_INDEX := 0
BOARD_AVB_VBMETA_VENDOR_ROLLBACK_INDEX_LOCATION := 2
# Stock system SPL is 2026-09-05 (ro.build.version.security_patch, live dump 2026-12-11).
BOARD_AVB_SECURITY_PATCH := 2026-09-05

# VNDK / API - vendor SDK 35 (release 15), system SDK 37 (release 17). Shipping API follows vendor.
# Live: ro.build.version.sdk=37, ro.vendor.build.version.sdk=35, ro.vndk.version unset on stock.
BOARD_SHIPPING_API_LEVEL := 35

# Display - 3840x2560 3:2 144Hz, density 400 (from product sf.lcd_density)
TARGET_SCREEN_HEIGHT := 2560
TARGET_SCREEN_WIDTH := 3840
TARGET_SCREEN_DENSITY := 400

# Wi-Fi only tablet: no RIL
TARGET_NO_TELEPHONY := true

# Properties
TARGET_SYSTEM_PROP += $(DEVICE_PATH)/system.prop
TARGET_VENDOR_PROP += $(DEVICE_PATH)/vendor.prop
TARGET_PRODUCT_PROP += $(DEVICE_PATH)/product.prop

# SELinux: user build init ignores permissive cmdline/bootconfig
# (ALLOW_PERMISSIVE_SELINUX=0); policy must be compiled and enforcing from the start.
BOARD_SEPOLICY_DIRS += $(DEVICE_PATH)/sepolicy
SELINUX_IGNORE_NEVERALLOWS := true

# Recovery / fastbootd
TARGET_RECOVERY_FSTAB := $(DEVICE_PATH)/fstab.mt6991
TARGET_RECOVERY_PIXEL_FORMAT := RGBX_8888

# Include vendor proprietary BoardConfig if present (after extract-files.sh)
-include vendor/lenovo/TB711FU/BoardConfigVendor.mk
