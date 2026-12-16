# lineage_TB711FU.mk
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
PRODUCT_MODEL := Legion Y900 11
PRODUCT_SYSTEM_BRAND := Lenovo
PRODUCT_SYSTEM_MANUFACTURER := Lenovo

PRODUCT_GMS_CLIENTID_BASE := android-lenovo

# Identity: keep the clean Lineage identity (userdebug/test-keys). An earlier
# version spoofed the stock ZUXOS release-keys fingerprint/description here,
# which made the build.prop internally inconsistent (type=userdebug,
# tags=test-keys, description=release-keys) and is not needed by any blob.
