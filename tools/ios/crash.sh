#!/bin/sh
# Says why the app closed in a started simulator: runs it again under the debugger, then gathers what it left.
# Usage, on a Mac: tools/ios/crash.sh SIMULATOR_UDID FOLDER
set -u
app=com.alananasss.kittytune
mkdir -p "$2"

pid=$(xcrun simctl launch --terminate-running-process --wait-for-debugger "$1" $app | sed 's/.*: //')
xcrun lldb --batch -p "$pid" -o "process handle -s false -n false SIGPIPE" -o continue \
  -k "thread info" -k "bt 80" -k "thread backtrace all -c 25" -k quit > "$2/debugger.txt" 2>&1 &
lldb=$!
for _ in $(seq 90); do kill -0 $lldb 2> /dev/null || break; sleep 2; done
kill $lldb 2> /dev/null && echo "Still running after three minutes under the debugger"

xcrun simctl spawn "$1" log show --last 15m --style compact --info \
  --predicate 'process == "KittyTune" OR eventMessage CONTAINS "com.alananasss.kittytune"' > "$2/system.txt" 2>&1
data=$(xcrun simctl get_app_container "$1" $app data)
find "$data" -name '*crash*' -type f -exec cp {} "$2/" \;
for report in "$HOME"/Library/Logs/DiagnosticReports/KittyTune*; do [ -f "$report" ] && cp "$report" "$2/"; done

for note in "$2"/*crash*; do [ -f "$note" ] && grep -v 'kfun:kotlin\.' "$note" | cut -c1-400 | head -60; done
grep -vE '^\(lldb\) (process handle|target create)' "$2/debugger.txt" | cut -c1-300 | head -120
echo "--- What the app and the system said last"
grep -iE 'terminat|exception|crash|fault|kotlin|privacy|usage description|watchdog|exited' "$2/system.txt" | cut -c1-600 | tail -40
