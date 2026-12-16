#!/bin/bash
# extract blobs from live TB711FU via adb
set -e
DEVICE=TB711FU
VENDOR=lenovo
SRC=adb
MY_DIR=$(dirname ${BASH_SOURCE[0]})
CM_ROOT=$(realpath $MY_DIR/../../../..)
HELPER=$CM_ROOT/tools/extract-utils/extract_utils.sh
if [ ! -f $HELPER ]; then
  echo "Missing extract_utils, run from Lineage tree"
  echo "Fallback: use adb pull manually, see README"
  exit 1
fi
set -a
. $HELPER
setup_vendor $DEVICE $VENDOR $CM_ROOT false $SRC
extract $MY_DIR/proprietary-files.txt $SRC
setup_makefiles
