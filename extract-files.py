#!/usr/bin/env -S PYTHONPATH=../../../tools/extract-utils python3
#
# SPDX-FileCopyrightText: The LineageOS Project
# SPDX-License-Identifier: Apache-2.0
#

from extract_utils.fixups_blob import (
    blob_fixup,
    blob_fixups_user_type,
)
from extract_utils.fixups_lib import (
    lib_fixup_remove,
    lib_fixups,
    lib_fixups_user_type,
)
from extract_utils.main import (
    ExtractUtils,
    ExtractUtilsModule,
)

namespace_imports = [
    'device/lenovo/TB711FU',
]

blob_fixups: blob_fixups_user_type = {
}  # fmt: skip

# libformatter: tree has an unrelated HOST Rust module of the same name;
# dropping the build dep (the vendor .so is still installed to the image
# and resolves at runtime via DT_NEEDED).
# keymint V3/V4 skew: the beanpod service is V3-era; the tree keymaster
# stack moved to V4. Dropping these build deps keeps Soong's single-version
# rule happy; at runtime the service loads the system keymaster stack,
# mirroring the stock vendor-V3 + system-V4 layout.
lib_fixups: lib_fixups_user_type = {
    'libformatter': lib_fixup_remove,
    'libkeymint': lib_fixup_remove,
    'lib_android_keymaster_keymint_utils': lib_fixup_remove,
    # V3/V5 skew: vendor blobs are V3-era, tree conversion lib is V5.
    # Drop the build dep; runtime resolves to the system copy (AIDL NDK
    # backward compatible), mirroring how stock mixes vendor V3 + system.
    'libaudio_aidl_conversion_common_ndk': lib_fixup_remove,
    # Camera V1/V2/device-V3 skew: vendor camera stack links V1+V2 in one
    # closure (its own device-V3 needs V1 while hal_aidl_common needs V2).
    # Soong forbids two versions per module, so drop both build deps here;
    # the exact stock .so files are installed raw via PRODUCT_COPY_FILES
    # (device.mk) and resolve at runtime via DT_NEEDED.
    'android.hardware.camera.common-V1-ndk': lib_fixup_remove,
    'android.hardware.camera.common-V2-ndk': lib_fixup_remove,
    'android.hardware.camera.device-V3-ndk': lib_fixup_remove,
    # Sensors V2/V3 skew: vendor PQ stack pairs sensorservice-V1 with
    # sensors-V2; tree sensorservice-V1 pulls sensors-V3. Use the vendor
    # sensorservice raw copy (device.mk) and drop the build dep.
    'android.frameworks.sensorservice-V1-ndk': lib_fixup_remove,
    # Same for the sensor NDK bridge (vendor copy is V2-era; tree's pulls
    # V3 via sensors-V1-convert). Raw copy + drop dep, same pattern.
    'libsensorndkbridge': lib_fixup_remove,
    # Graphics V5/V7 skew: vendor GPU stack (libgpud etc.) pairs
    # allocator-V2 with common-V5; tree allocator-V2 pulls common-V7.
    # Raw-copy vendor allocator, drop the build dep.
    'android.hardware.graphics.allocator-V2-ndk': lib_fixup_remove,
    # Same for libgralloctypes (vendor copy is V5-era; tree's pulls V7).
    'libgralloctypes': lib_fixup_remove,
    # Same for libui (vendor copy is V5-era; tree's pulls V7 gralloctypes).
    'libui': lib_fixup_remove,
    # PQ stack mixes V7/V4 (impl->V7->V4) with V2/V5 (impl->libpqconfig->
    # sharememory->V2->V5). Drop the libpqconfig edge; the file still
    # installs via PRODUCT_PACKAGES and resolves at runtime.
    'libpqconfig': lib_fixup_remove,
    # Same: pq_aidl-impl also links libpqsharememory directly (->V2->V5).
    'libpqsharememory': lib_fixup_remove,
    # Same for composer3-V3 (vendor copy needs common-V5; tree's pulls V7).
    'android.hardware.graphics.composer3-V3-ndk': lib_fixup_remove,
    # Codec2 stack: vendor copies are V2/bufferpool-era; tree's chain pulls
    # V7 gralloctypes. Raw-copy vendor set, drop the build deps.
    'libcodec2_aidl': lib_fixup_remove,
    'libcodec2_hal_common': lib_fixup_remove,
    'libcodec2_vndk': lib_fixup_remove,
    # Codec2 HIDL runtime (vendor copy only needs vendor libui).
    'libcodec2_hidl@1.0': lib_fixup_remove,
    'libcodec2_hidl@1.1': lib_fixup_remove,
    'libcodec2_hidl@1.2': lib_fixup_remove,
    # Codec2 soft common (vendor copy; tree's pulls V7 via hal_common).
    'libcodec2_soft_common': lib_fixup_remove,
    # Codec2 sfplugin (vendor copy is clean; tree's pulls V7 vndk chain).
    'libsfplugin_ccodec_utils': lib_fixup_remove,
    # Camera provider-V3 (vendor copy is V1-era; tree's pulls V7 device).
    'android.hardware.camera.provider-V3-ndk': lib_fixup_remove,
}  # fmt: skip

module = ExtractUtilsModule(
    'TB711FU',
    'lenovo',
    blob_fixups=blob_fixups,
    lib_fixups=lib_fixups,
    namespace_imports=namespace_imports,
)

if __name__ == '__main__':
    utils = ExtractUtils.device(module)
    utils.run()
