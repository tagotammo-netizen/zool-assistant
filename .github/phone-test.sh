#!/bin/bash
# Installs the built app on the running emulator, runs PhoneTest, and keeps the log and the screenshots.
mkdir -p phone-out
adb install -r -t app/build/outputs/apk/debug/app-debug.apk
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb logcat -c
adb shell am instrument -w org.jarvis.assistant.test/androidx.test.runner.AndroidJUnitRunner | tee phone-out/result.txt
adb logcat -d > phone-out/logcat.txt
for f in $(adb shell 'ls /sdcard/Download/zol-*.png' | tr -d '\r'); do adb pull "$f" phone-out/ > /dev/null; done
grep -A12 -E 'FATAL EXCEPTION|ANR in org.jarvis' phone-out/logcat.txt | head -60
grep -qE '^OK \(' phone-out/result.txt && ! grep -q 'ANR in org.jarvis' phone-out/logcat.txt
