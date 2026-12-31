#!/usr/bin/env bash
# Runs inside the emulator step: install both apps, run the end-to-end test, collect screenshots.
set -u
adb install -r -g demochat/build/outputs/apk/debug/demochat-debug.apk
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb logcat -c
adb shell am instrument -w com.ab0x.notificationcentral.test/androidx.test.runner.AndroidJUnitRunner | tee test.log
adb logcat -d -v time > full.txt
grep -E "NCTEST|AndroidRuntime|FATAL|CompanionDevice|CDM_|AssociationRequest|NotificationService.*W/|notificationcentral" full.txt | tail -400 > logcat.log
adb pull /sdcard/Download/shots shots || true
grep -q "^OK (" test.log
