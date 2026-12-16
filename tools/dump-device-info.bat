@echo off
REM TB711FU live-device dump helper (official ZUXOS_2.5.11.118 base).
REM Put adb.exe / fastboot.exe in PATH first. Tablet: enable OEM unlocking + USB debugging.
set OUT=dumps
mkdir %OUT% 2>nul
set TS=%DATE:~0,4%%DATE:~5,2%%DATE:~8,2%_%TIME:~0,2%%TIME:~3,2%%TIME:~6,2%
set TS=%TS: =0%
set LOG=%OUT%\dump_%TS%.txt
echo # TB711FU dump %TS% > %LOG%
adb devices -l | tee -a %LOG%
echo --- getprop --- >> %LOG%
adb shell getprop >> %LOG% 2>&1
echo --- cmdline / hardware --- >> %LOG%
adb shell "cat /proc/cmdline; echo; getprop ro.board.platform; getprop ro.hardware; getprop ro.boot.slot_suffix" >> %LOG% 2>&1
echo --- mounts / fstab --- >> %LOG%
adb shell "cat /proc/mounts; echo ---; ls -l /dev/block/by-name/; echo ---; cat /vendor/etc/fstab.mt6991 2>/dev/null || cat /first_stage_ramdisk/fstab.mt6991 2>/dev/null" >> %LOG% 2>&1
echo --- slot / avb / dynamic partitions --- >> %LOG%
adb shell "getprop ro.boot.slot_suffix; getprop ro.build.fingerprint; getprop ro.vendor.build.fingerprint; lpdump 2>&1 | head -80" >> %LOG% 2>&1
echo --- cameras / sensors / audio --- >> %LOG%
adb shell "dumpsys media.camera 2>&1 | head -60; echo ===; dumpsys sensorservice 2>&1 | head -40" >> %LOG% 2>&1
echo --- display --- >> %LOG%
adb shell "dumpsys display 2>&1 | head -40; echo ===; wm size; wm density" >> %LOG% 2>&1
echo Dump saved to %LOG%
echo Next (fastbootd): fastboot getvar all / fastboot getvar current-slot / fastboot getvar partition-size:super
