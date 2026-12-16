# MindTheGapps 17.0.0-arm64 (20261127_104311) integration for TB711FU.
#
# Included at the end of device/lenovo/TB711FU/device.mk via:
#     include $(LOCAL_PATH)/gapps.mk
#
# Payload: gapps/files/{product,system_ext}/... (staged from the official
# flashable zip; see gapps/README.md for provenance and size accounting).
#
# - APKs and RRO overlays are Soong modules in gapps/Android.bp: PRODUCT_COPY_FILES
#   rejects *.apk destinations (build/make/core/Makefile check-product-copy-files).
#   The modules are discovered through the existing
#   "PRODUCT_SOONG_NAMESPACES += $(LOCAL_PATH)" and the device tree's root
#   soong_namespace (Android.bp), exactly like ledcontrol/ and cornertest/.
# - Everything else is installed below with PRODUCT_COPY_FILES into /product
#   and /system_ext.
# - Files intentionally NOT staged/copied:
#     * product/etc/init/gapps.rc:
#         "on init / setprop ro.com.google.gmsversion ..." is denied at runtime
#         (SELinux: init has no allow for default_prop:property_service set; ro.*
#         props are also write-once) so the two properties are added to
#         product/etc/build.prop via PRODUCT_PRODUCT_PROPERTIES instead.
#     * addon.d/addond_head, addon.d/addond_tail:
#         only used by recovery addon.d backup/restore; irrelevant when the
#         payload is built into the images.
#     * system/build.prop from the zip (arch/sdk checks are for the installer;
#         the build's own build.prop is used instead).
#     * META-INF/update-binary, gapps.prop:
#         installer-only; the installer's removal logic is not desired anyway
#         (it drops VelvetTitan on non-tablets and optionally strips apps).

GAPPS_PATH := $(LOCAL_PATH)/gapps

# --- APKs + overlays (Soong modules in gapps/Android.bp) ---------------------
GAPPS_PRODUCT_APPS := \
    GoogleCalendarSyncAdapter \
    GoogleContactsSyncAdapter \
    PrebuiltExchange3Google \
    SpeechServicesByGoogle \
    talkback \
    AndroidAutoStub \
    FamilyLinkParentalControls \
    GooglePartnerSetup \
    GoogleRestore \
    Phonesky \
    Velvet \
    VelvetTitan \
    Wellbeing

GAPPS_SYSTEM_EXT_APPS := \
    GoogleFeedback \
    GoogleServicesFramework \
    SetupWizard

GAPPS_OVERLAYS := \
    GmsOverlay \
    GmsSettingsOverlay \
    GmsSettingsProviderOverlay \
    GmsSetupWizardOverlay

PRODUCT_PACKAGES += \
    $(GAPPS_PRODUCT_APPS) \
    $(GAPPS_SYSTEM_EXT_APPS) \
    $(GAPPS_OVERLAYS)

# --- /product non-APK files ---------------------------------------------------
PRODUCT_COPY_FILES += \
    $(GAPPS_PATH)/files/product/apex/com.google.android.gmssystem.prodvic.apex:$(TARGET_COPY_OUT_PRODUCT)/apex/com.google.android.gmssystem.prodvic.apex \
    $(GAPPS_PATH)/files/product/etc/default-permissions/default-permissions-google.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/default-permissions/default-permissions-google.xml \
    $(GAPPS_PATH)/files/product/etc/default-permissions/default-permissions-mtg.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/default-permissions/default-permissions-mtg.xml \
    $(GAPPS_PATH)/files/product/etc/permissions/com.google.android.dialer.support.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/permissions/com.google.android.dialer.support.xml \
    $(GAPPS_PATH)/files/product/etc/permissions/privapp-permissions-google-product.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/permissions/privapp-permissions-google-product.xml \
    $(GAPPS_PATH)/files/product/etc/permissions/privapp-permissions-mtg.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/permissions/privapp-permissions-mtg.xml \
    $(GAPPS_PATH)/files/product/etc/security/fsverity/gms_fsverity_cert.der:$(TARGET_COPY_OUT_PRODUCT)/etc/security/fsverity/gms_fsverity_cert.der \
    $(GAPPS_PATH)/files/product/etc/sysconfig/allowed_apex_com.google.android.gmssystem.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/sysconfig/allowed_apex_com.google.android.gmssystem.xml \
    $(GAPPS_PATH)/files/product/etc/sysconfig/d2d_cable_migration_feature.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/sysconfig/d2d_cable_migration_feature.xml \
    $(GAPPS_PATH)/files/product/etc/sysconfig/google-hiddenapi-package-allowlist.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/sysconfig/google-hiddenapi-package-allowlist.xml \
    $(GAPPS_PATH)/files/product/etc/sysconfig/google.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/sysconfig/google.xml \
    $(GAPPS_PATH)/files/product/etc/sysconfig/sysconfig-mtg.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/sysconfig/sysconfig-mtg.xml \
    $(GAPPS_PATH)/files/product/etc/sysconfig/wellbeing.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/sysconfig/wellbeing.xml \
    $(GAPPS_PATH)/files/product/framework/com.google.android.dialer.support.jar:$(TARGET_COPY_OUT_PRODUCT)/framework/com.google.android.dialer.support.jar \
    $(GAPPS_PATH)/files/product/lib64/libjni_latinimegoogle.so:$(TARGET_COPY_OUT_PRODUCT)/lib64/libjni_latinimegoogle.so

# --- /system_ext non-APK files -------------------------------------------------
PRODUCT_COPY_FILES += \
    $(GAPPS_PATH)/files/system_ext/etc/permissions/privapp-permissions-google-system_ext.xml:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/permissions/privapp-permissions-google-system_ext.xml

# --- Properties (replace gapps.rc; see header) ---------------------------------
PRODUCT_PRODUCT_PROPERTIES += \
    ro.com.google.gmsversion=17_202606 \
    ro.opa.eligible_device=true
