# lineage_TB711FU.mk
# 2026-12-20: 构建号日期段固定为 20261221（用户要求；vendor/lineage/config/version.mk 的 LINEAGE_BUILD_DATE 支持提前定义）
LINEAGE_BUILD_DATE := 20261221

$(call inherit-product, $(SRC_TARGET_DIR)/product/core_64_bit_only.mk)
$(call inherit-product, $(SRC_TARGET_DIR)/product/full_base.mk)
$(call inherit-product, $(SRC_TARGET_DIR)/product/languages_full.mk)

$(call inherit-product, device/lenovo/TB711FU/device.mk)

# Lineage common
$(call inherit-product, vendor/lineage/config/common_full_tablet_wifionly.mk)

PRODUCT_NAME := lineage_TB711FU
PRODUCT_DEVICE := TB711FU
PRODUCT_MANUFACTURER := Lenovo
PRODUCT_BRAND := Lenovo
# 2026-12-19: match stock TB711FU identity for tablet-aware apps
# (QQ PadUtil reads ro.config.zui.devicetype; WeChat server "aspad" uses Build.MODEL;
# generic apps read ro.build.characteristics). Stock ZUI: model TB711FU, characteristics tablet.
PRODUCT_MODEL := TB711FU
PRODUCT_CHARACTERISTICS := tablet
PRODUCT_SYSTEM_BRAND := Lenovo
PRODUCT_SYSTEM_MANUFACTURER := Lenovo

PRODUCT_GMS_CLIENTID_BASE := android-lenovo

# Identity: keep the clean Lineage identity (userdebug/test-keys). An earlier
# version spoofed the stock ZUXOS release-keys fingerprint/description here,
# which made the build.prop internally inconsistent (type=userdebug,
# tags=test-keys, description=release-keys) and is not needed by any blob.
