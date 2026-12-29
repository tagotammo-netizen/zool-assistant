#!/bin/bash
# Installs the built app on the running emulator, runs PhoneTest, and keeps the log and the screenshots.
mkdir -p phone-out
adb install -r -t app/build/outputs/apk/debug/app-debug.apk
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb logcat -c
adb shell am instrument -w org.jarvis.assistant.test/androidx.test.runner.AndroidJUnitRunner | tee phone-out/result.txt
adb logcat -d > phone-out/logcat.txt
for f in $(adb shell 'ls /sdcard/Download/zol-*.png' | tr -d '\r'); do adb pull "$f" phone-out/ > /dev/null; done
# what failed goes on the build's page as notes, so it can be read without downloading anything
python3 - <<'PY'
import re
r = open('phone-out/result.txt', errors='replace').read()
log = open('phone-out/logcat.txt', errors='replace').read()
def note(kind, title, text):
    print(f"::{kind} title={title}::" + text[:3500].replace('%', '%25').replace('\r', '').replace('\n', '%0A'))
parts = re.split(r'\n(?=\d+\) )', r)
note('notice', 'summary', '\n'.join(l for l in r.splitlines() if re.match(r'(OK|Tests run|Time|FAILURES)', l) or 'crashed' in l or 'shortMsg' in l or 'longMsg' in l) or r[-1500:])
for p in parts[1:9]:
    lines = [l for l in p.splitlines() if not re.match(r'\s+at (java|android|androidx|org\.junit|com\.android|dalvik)', l)]
    note('error', lines[0][:60].replace(',', ' ').replace(':', ' '), '\n'.join(lines))
for m in list(re.finditer(r'FATAL EXCEPTION.*?(?=\n[^\n]*\bI/|\Z)', log, re.S))[:1]:
    note('error', 'crash', m.group(0)[:3500])
a = [l for l in log.splitlines() if 'ANR in org.jarvis' in l or 'Reason: ' in l][:6]
if any('org.jarvis' in l for l in a): note('error', 'frozen', '\n'.join(a))
PY
grep -A12 -E 'FATAL EXCEPTION|ANR in org.jarvis' phone-out/logcat.txt | head -60
grep -qE '^OK \(' phone-out/result.txt && ! grep -q 'ANR in org.jarvis' phone-out/logcat.txt
