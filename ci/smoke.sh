#!/bin/bash
# Emulator smoke test: install the debug APK, set up a public test playlist, visit each tab,
# screenshot it, and fail if the app crashes or freezes (ANR).
set -u
APK=app/build/outputs/apk/debug/app-debug.apk
PKG=com.dekstream.tv
ACT=$PKG/.ui.MainActivity
OUT=smoke
M3U=${TEST_M3U:-https://iptv-org.github.io/iptv/countries/us.m3u}
mkdir -p $OUT

shot()  { adb exec-out screencap -p > "$OUT/$1.png"; }
start() { adb shell am start -n $ACT "$@" >/dev/null; }
alive() { adb shell pidof $PKG >/dev/null 2>&1; }
key()   { adb shell input keyevent "$@"; }
step()  { echo "== $1"; echo "$1" >> $OUT/steps.txt; }

adb install -r $APK || exit 1
adb logcat -c
adb shell wm size 1920x1080 >/dev/null 2>&1
adb shell settings put secure show_ime_with_hard_keyboard 1 >/dev/null 2>&1
adb shell setprop persist.sys.timezone America/New_York >/dev/null 2>&1
adb shell cmd alarm set-timezone America/New_York >/dev/null 2>&1 || adb shell service call alarm 3 s16 America/New_York >/dev/null 2>&1

step "launch + test playlist"
start --es test_m3u "$M3U" --es test_tab Home
sleep 25
start --ei test_fav 5 --es test_tab Home
sleep 15; shot 01-home

n=2
for t in Live Favorites Guide Sports Movies Series Search Settings Home; do
  step "tab $t"
  start --es test_tab $t
  sleep 12
  shot "$(printf %02d $n)-$t"; n=$((n+1))
  alive || { echo "App died on $t"; break; }
done

step "side menu: move through tabs with the remote and back into the page"
start --es test_tab Home; sleep 8
for downs in 2 4 6 8; do
  key 21; sleep 1; key 21; sleep 1
  for i in $(seq 1 $downs); do key 20; sleep 0.4; done
  key 23; sleep 4
  key 22; sleep 2; key 20; sleep 1; key 22; sleep 1
  shot "$(printf %02d $n)-menu-$downs"; n=$((n+1))
done

step "search: keyboard stays closed until OK"
start --es test_tab Search; sleep 8
key 22; sleep 3
adb shell dumpsys input_method | grep -E "mInputShown" | head -1 > $OUT/kb-landed.txt
shot "$(printf %02d $n)-search-landed"; n=$((n+1))
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb shell cat /sdcard/ui.xml | grep -oE '<node[^>]*focused="true"[^>]*>' | sed -E 's/.*(text="[^"]*").*(class="[^"]*").*/\1 \2/' | head -3 > $OUT/kb-focus.txt
key 23; sleep 3
adb shell dumpsys input_method | grep -E "mInputShown" | head -1 > $OUT/kb-after-ok.txt
shot "$(printf %02d $n)-search-ok"; n=$((n+1))
key 4; sleep 1; key 4; sleep 1

step "live tv: move focus (no autoplay), then OK = preview"
start --es test_tab Live; sleep 8
key 22 22; sleep 1; key 20 20 20; sleep 4; shot "$(printf %02d $n)-live-focus"; n=$((n+1))
key 23; sleep 8; shot "$(printf %02d $n)-live-preview"; n=$((n+1))
step "player: full screen with quality badge"
key 23; sleep 10; key 23; sleep 1; shot "$(printf %02d $n)-player"; n=$((n+1))
sleep 6
step "player: guide strip (down) and recent channels (left)"
key 20; sleep 3; shot "$(printf %02d $n)-guide-strip"; n=$((n+1))
key 4; sleep 1; key 21; sleep 2; shot "$(printf %02d $n)-recent"; n=$((n+1))
key 4; sleep 1
step "back from player stops it"
key 4; sleep 2; shot "$(printf %02d $n)-back-a"; n=$((n+1))
key 4; sleep 3; shot "$(printf %02d $n)-back"; n=$((n+1))

step "game detail (sources tab)"
start --es test_game nba; sleep 15
shot "$(printf %02d $n)-game"; n=$((n+1))
key 4; sleep 2

step "home scroll"
start --es test_tab Home; sleep 6
for i in 1 2 3 4 5 6; do key 20; sleep 0.5; done; sleep 3
shot "$(printf %02d $n)-home-scrolled"; n=$((n+1))

step "light theme"
start --es test_tab Home --ei test_palette 4; sleep 8
shot "$(printf %02d $n)-home-light"; n=$((n+1))
start --ei test_palette 0

step "favorites reorder"
start --es test_tab Favorites; sleep 6
key 20; sleep 1; key 22; sleep 1; key 23; sleep 3
shot "$(printf %02d $n)-favorites-reorder"; n=$((n+1))
key 4; sleep 1

step "shield home screen row"
adb shell content query --uri content://android.media.tv/channel --projection display_name:browsable:package_name > $OUT/tv-channels.txt 2>&1
adb shell content query --uri content://android.media.tv/preview_program --projection title:channel_id > $OUT/tv-programs.txt 2>&1
key 3; sleep 10
shot "$(printf %02d $n)-launcher"; n=$((n+1))
for i in 1 2 3 4 5 6; do key 20; sleep 1; done; sleep 3
shot "$(printf %02d $n)-launcher-rows"; n=$((n+1))

step "sync: send screen + fetch setup over the network"
start --ei test_sync 1; sleep 6
shot "$(printf %02d $n)-sync-send"; n=$((n+1))
line=$(adb logcat -d | grep "SYNC code=" | tail -1)
scode=$(echo "$line" | sed -E 's/.*code=([0-9]+).*/\1/'); sport=$(echo "$line" | sed -E 's/.*port=([0-9]+).*/\1/')
if [ -n "$scode" ] && [ -n "$sport" ]; then
  adb forward tcp:18787 tcp:$sport >/dev/null
  curl -s -o $OUT/sync.json -w "%{http_code}" "http://127.0.0.1:18787/hello" > $OUT/sync-status.txt
  for i in 1 2 3 4 5 6; do curl -s -o /dev/null -w "%{http_code} " -X POST --data "bm90LWVuY3J5cHRlZC1ub3QtZW5jcnlwdGVkLW5vdC1lbmNyeXB0ZWQ" "http://127.0.0.1:18787/pull"; done > $OUT/sync-wrong.txt
  echo "sync: hello -> $(cat $OUT/sync-status.txt) $(cat $OUT/sync.json), 6 bad requests -> $(cat $OUT/sync-wrong.txt)" | tee $OUT/sync-result.txt
  rm -f $OUT/sync.json
else
  echo "sync: no code in log" | tee $OUT/sync-result.txt
fi
key 4; sleep 2
start --ei test_sync 2; sleep 6
shot "$(printf %02d $n)-sync-receive"; n=$((n+1))
key 4; sleep 2

step "multiview (3 tiles, one-connection mode)"
start --ez test_multiview true; sleep 20
shot "$(printf %02d $n)-multiview"; n=$((n+1))
key 4; sleep 2

step "discover"
start --es test_tab Discover; sleep 20
shot "$(printf %02d $n)-discover"; n=$((n+1))
key 20; sleep 1; key 20; sleep 3
shot "$(printf %02d $n)-discover-rows"; n=$((n+1))
start --es test_collections "https://imkaptain.github.io/nuvio-assets/nuvio-share-hub/collections/nuvio_mega_collection.json" --es test_tab Discover; sleep 20
shot "$(printf %02d $n)-collections"; n=$((n+1))
key 20; sleep 1; key 20; sleep 1; key 22; sleep 3
shot "$(printf %02d $n)-collections-focus"; n=$((n+1))
start --ez test_title true; sleep 12
shot "$(printf %02d $n)-title"; n=$((n+1))
key 4; sleep 2

step "update prompt"
start --es test_tab Settings --ez test_update true; sleep 6
shot "$(printf %02d $n)-update-prompt"; n=$((n+1))
key 4; sleep 2

adb logcat -d > $OUT/logcat.txt

# ---- Verdict ----
fail=0
{
  echo "DekTV smoke test"
  if grep -q "FATAL EXCEPTION" $OUT/logcat.txt; then echo "CRASH:"; grep -A25 "FATAL EXCEPTION" $OUT/logcat.txt | head -60; fail=1; fi
  if grep -qE "ANR in $PKG|Application Not Responding: $PKG" $OUT/logcat.txt; then echo "FREEZE (ANR):"; grep -A8 -E "ANR in $PKG" $OUT/logcat.txt | head -30; fail=1; fi
  alive || { echo "App is not running at the end"; fail=1; }
  if grep -q "mInputShown=true" $OUT/kb-landed.txt 2>/dev/null; then echo "KEYBOARD opened on its own on Search"; fail=1; fi
  echo "Keyboard: landed -> $(cat $OUT/kb-landed.txt 2>/dev/null | tr -d ' '), after OK -> $(cat $OUT/kb-after-ok.txt 2>/dev/null | tr -d ' '), focus -> $(cat $OUT/kb-focus.txt 2>/dev/null | tr '\n' ' ')"
  worst=$(grep -oE "Skipped [0-9]+ frames" $OUT/logcat.txt | grep -oE "[0-9]+" | sort -n | tail -1)
  echo "Worst UI stall: ${worst:-0} skipped frames (~$(( ${worst:-0} * 16 )) ms)"
  [ "${worst:-0}" -gt 300 ] && echo "WARNING: UI stalled more than ~5 s"
  [ $fail -eq 0 ] && echo "RESULT: PASS" || echo "RESULT: FAIL"
} | tee $OUT/summary.txt
exit $fail
