# kernelsu.mk - opt-in KernelSU integration for TB711FU (GKI, prebuilt kernel only).
# There is no MTK kernel source for this tablet, so KernelSU rides on a prebuilt
# KernelSU-patched GKI Image (KMI android15-8, arm64) + the manager APK.
#
# Enable: `export TARGET_KERNELSU=true` before lunch (or add to vendorsetup.sh).
# Required files (NOT in repo - place them yourself, see kernel README):
#   kernel/lenovo/mt6991-prebuilt/Image-ksu
#       KernelSU-patched GKI kernel matching stock KMI android15-8, e.g. patched
#       from the stock 6.6.118 Image with the KernelSU manager ("select and patch").
#       KMI mismatch (e.g. android16-8 Image) will break vendor_dlkm modules.
#   kernel/lenovo/mt6991-prebuilt/kernelsu.apk
#       KernelSU manager APK, version matching the patched kernel driver.
#
# Notes:
# - Boot runs SELinux ENFORCING (stock user-build init; permissive is not possible), and this
#   device tree ships NO KernelSU sepolicy rules. If you enable KernelSU, add the standard
#   KernelSU sepolicy set (or expect denials) — see dev-notes/audit-selinux.md.
# - On-device flow (no rebuild): patch stock boot.img in the manager app,
#   `fastboot flash boot_<slot> <patched>.img`. See README "KernelSU" section.
TARGET_KERNELSU ?= false
ifeq ($(TARGET_KERNELSU),true)
# Swap the prebuilt kernel for the KSU-patched one (BoardConfig default points at Image.gz).
TARGET_PREBUILT_KERNEL := kernel/lenovo/mt6991-prebuilt/Image-ksu
# Ship the manager as a privileged app so it survives factory reset on user builds.
PRODUCT_PACKAGES += KernelSUManager
PRODUCT_COPY_FILES += \
    kernel/lenovo/mt6991-prebuilt/kernelsu.apk:$(TARGET_COPY_OUT_SYSTEM)/priv-app/KernelSUManager/KernelSUManager.apk
endif
