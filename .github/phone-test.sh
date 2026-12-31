#!/bin/bash
# Installs the built app on the running emulator, runs PhoneTest, and keeps the log and the screenshots.
mkdir -p phone-out
adb install -r -t app/build/outputs/apk/debug/app-debug.apk
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb logcat -c
adb root; adb wait-for-device; sleep 3
KEYS=$(adb shell getevent -pl 2>/dev/null | tr -d '\r' | awk '/add device/{d=$4} /KEY_VOLUMEDOWN/{print d; exit}')
echo "::notice title=keys::${KEYS:-none} $(adb shell id -u)"
# the test asks for a real phone call by writing in the log
(adb logcat -T 1 -s ZolCall:I | while read -r l; do case "$l" in *RING*) adb emu gsm call 5551234 </dev/null ;; *HANG*) adb emu gsm cancel 5551234 </dev/null ;; *" KEY "*) set -- ${l##*" KEY "}; adb shell "sendevent $KEYS 1 $1 1; sendevent $KEYS 0 0 0; sleep $2; sendevent $KEYS 1 $1 0; sendevent $KEYS 0 0 0" </dev/null; echo "key $1 $2: $?" ;; esac; done) > phone-out/calls.txt 2>&1 &
adb shell am instrument -w org.jarvis.assistant.test/androidx.test.runner.AndroidJUnitRunner | tee phone-out/result.txt
adb logcat -d > phone-out/logcat.txt
echo "::notice title=calls::$(tail -n 40 phone-out/calls.txt | tr '\r\n' '; ' | cut -c1-1500)"
adb logcat -b events -d > phone-out/events.txt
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
a = [l for l in log.splitlines() if 'ANR in org.jarvis' in l][:6]
if a: note('error', 'frozen', '\n'.join(a))
PY
# which app came to the front, and who asked for it
grep -E 'ActivityTaskManager: START|ANR in|am_anr|Force finishing|has died|Displayed ' phone-out/logcat.txt | grep -vE 'gms|bugle' | cut -c1-230 > phone-out/fronts.txt
python3 - <<'PY'
l = open('phone-out/fronts.txt').read().splitlines()
i = max([n for n, x in enumerate(l) if 'com.android.settings' in x and 'START' in x] or [len(l)])
print('::notice title=fronts::' + '%0A'.join(x.replace('%', '%25') for x in l[max(0, i - 14):i + 6]))
import re
e = [x for x in open('phone-out/events.txt', errors='replace') if re.search(r'wm_(finish|resume|pause|set_resumed|on_resume|on_paused|task_to|task_moved|focused|relaunch|destroy)|am_(anr|kill|crash|proc_died)|input_focus', x)]
j = max([n for n, x in enumerate(e) if 'com.android.settings/.Settings' in x or 'homepage.SettingsHomepage' in x] or [len(e)])
k = min([n for n, x in enumerate(e) if n > j - 40 and 'com.android.settings/.Settings' in x] or [j])
print('::notice title=events::' + '%0A'.join(x.strip()[6:210].replace('%', '%25') for x in e[max(0, k - 3):j + 14][:34]))
print('::notice title=split::' + '%0A'.join(x[-300:] for x in open('phone-out/logcat.txt', errors='replace') if 'ZolTest' in x)[:900])
print('::notice title=stalls::' + '%0A'.join([x for x in l if 'ANR in' in x or 'has died' in x][:8]))
PY
grep -A12 -E 'FATAL EXCEPTION|ANR in org.jarvis' phone-out/logcat.txt | head -60
grep -qE '^OK \(' phone-out/result.txt && ! grep -q 'ANR in org.jarvis' phone-out/logcat.txt

