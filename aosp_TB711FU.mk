# aosp_TB711FU.mk - minimal AOSP tablet wifi-only baseline for GSI comparison
$(call inherit-product, $(SRC_TARGET_DIR)/product/core_64_bit_only.mk)
$(call inherit-product, $(SRC_TARGET_DIR)/product/full_base.mk)
$(call inherit-product, $(SRC_TARGET_DIR)/product/languages_full.mk)
$(call inherit-product, device/lenovo/TB711FU/device.mk)

PRODUCT_NAME := aosp_TB711FU
PRODUCT_DEVICE := TB711FU
PRODUCT_MANUFACTURER := Lenovo
PRODUCT_BRAND := Lenovo
PRODUCT_MODEL := Legion Y900 11
PRODUCT_GMS_CLIENTID_BASE := android-lenovo
