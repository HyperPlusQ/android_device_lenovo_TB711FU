#!/bin/bash
set -e
DEVICE=TB711FU
VENDOR=lenovo
MY_DIR=$(dirname ${BASH_SOURCE[0]})
CM_ROOT=$(realpath $MY_DIR/../../../..)
HELPER=$CM_ROOT/tools/extract-utils/extract_utils.sh
. $HELPER
setup_vendor $DEVICE $VENDOR $CM_ROOT true
write_headers $DEVICE
write_makefiles $MY_DIR/proprietary-files.txt true
write_footers
