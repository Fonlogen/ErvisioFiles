#!/usr/bin/env bash
# End-to-end smoke test of the RELEASE (minified) APK on an emulator:
# launches the app, opens the network tab, adds an SMB location pointing at the Samba
# server running on the CI host (reachable from the emulator as 10.0.2.2) and tests the connection.
set -uo pipefail
APK="$1"
OUT="${2:-smoke}"
PKG=it.ervisio.files
mkdir -p "$OUT"

raw_dump() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb shell cat /sdcard/ui.xml; }
# Emulators on CI sometimes show "X isn't responding" for system apps: press "Wait" and go on.
dump() {
  local xml
  xml="$(raw_dump)"
  if echo "$xml" | grep -q "isn't responding"; then
    local b
    b="$(echo "$xml" | tr '>' '\n' | grep -F 'text="Wait"' | head -1 | grep -oE '\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]')"
    if [ -n "$b" ]; then
      read -r x1 y1 x2 y2 <<<"$(echo "$b" | grep -oE '[0-9]+' | tr '\n' ' ')"
      adb shell input tap $(( (x1 + x2) / 2 )) $(( (y1 + y2) / 2 )); sleep 2
    else
      adb shell input keyevent 4; sleep 2
    fi
    xml="$(raw_dump)"
  fi
  echo "$xml"
}
shot() { adb exec-out screencap -p > "$OUT/$1.png"; }
# Taps the centre of the first node whose text, content-desc or hint equals $1.
tap_text() {
  local label="$1" xml bounds node
  for i in $(seq 1 15); do
    # Hide the keyboard and scroll down a little when the element is not on screen.
    if [ "$i" -gt 3 ]; then adb shell input keyevent 111; adb shell input swipe 540 1600 540 1100 400; sleep 1; fi
    xml="$(dump)"
    node="$(echo "$xml" | tr '>' '\n' | grep -F -e "text=\"$label\"" -e "content-desc=\"$label\"" -e "hint=\"$label\"" | head -1)"
    bounds="$(echo "$node" | grep -oE 'bounds="\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]"')"
    if [ -n "$bounds" ]; then
      read -r x1 y1 x2 y2 <<<"$(echo "$bounds" | grep -oE '[0-9]+' | tr '\n' ' ')"
      adb shell input tap $(( (x1 + x2) / 2 )) $(( (y1 + y2) / 2 ))
      sleep 1
      return 0
    fi
    sleep 1
  done
  echo "Element not found: $label"; echo "$xml" > "$OUT/ui-missing.xml"; shot "missing"
  return 1
}
wait_text() {
  for _ in $(seq 1 "${2:-30}"); do
    dump | grep -qF "$1" && return 0
    sleep 1
  done
  echo "Text not found: $1"; dump > "$OUT/ui-missing.xml"; shot "missing-text"; return 1
}
type_into() { tap_text "$1" && adb shell input text "$(echo "$2" | sed 's/ /%s/g')" && sleep 0.5; }
fail() { echo "SMOKE TEST FAILED: $1"; adb logcat -d > "$OUT/logcat.txt"; exit 1; }

adb install -r "$APK" || fail "install"
adb shell appops set --uid $PKG MANAGE_EXTERNAL_STORAGE allow || adb shell appops set $PKG MANAGE_EXTERNAL_STORAGE allow

# Test archive placed in Download, opened later from the Downloads category.
mkdir -p "$OUT/zip/Cartella"
echo "hello from the archive" > "$OUT/zip/Cartella/inside.txt"
(cd "$OUT/zip" && zip -qr ../smoke.zip .)
adb push "$OUT/smoke.zip" /sdcard/Download/smoke.zip
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/smoke.zip >/dev/null 2>&1 || true

adb logcat -c
adb shell am start -W -n $PKG/.MainActivity || fail "launch"
wait_text "Categories" 40 || fail "browse screen not shown"
shot 01-browse

# Network location against the Samba server of the CI host.
tap_text "Network" || fail "network tab"
shot 02-network
tap_text "Add location" || fail "add button"
wait_text "New network location" || fail "form not shown"
type_into "Name" "Samba CI" || fail "name"
type_into "Host" "10.0.2.2" || fail "host"
type_into "Share" "test" || fail "share"
type_into "Username (empty = guest)" "ervisio" || fail "user"
type_into "Password" "ervisio-pass" || fail "password"
adb shell input keyevent 111
sleep 1
tap_text "Test connection" || fail "test button"
wait_text "Connection successful" 40 || fail "SMB connection from release build"
shot 03-smb-connection
tap_text "Save" || fail "save"
sleep 4
shot 04-smb-folder

# Archives: open the zip from the Downloads category and look inside.
adb shell input keyevent 4; sleep 2   # SMB folder -> Network tab
tap_text "Browse" || fail "browse tab"
tap_text "Downloads" || fail "downloads category"
tap_text "smoke.zip" || fail "zip in downloads"
wait_text "Cartella" 30 || fail "zip contents"
tap_text "Cartella" || fail "folder inside zip"
wait_text "inside.txt" 20 || fail "file inside zip"
shot 05-zip-contents
tap_text "inside.txt" || fail "open file inside zip"
wait_text "hello from the archive" 20 || fail "text viewer"
shot 06-text-viewer

# Settings: accent color presets.
# viewer -> folder in zip -> zip root -> Downloads -> Browse
for _ in 1 2 3 4; do adb shell input keyevent 4; sleep 1; done
tap_text "Settings" || fail "settings"
wait_text "Accent color" 20 || fail "settings screen"
shot 07-settings

if adb logcat -d | grep -E "FATAL EXCEPTION|AndroidRuntime: Process: $PKG"; then fail "crash in logcat"; fi
adb shell pidof $PKG >/dev/null || fail "app not running"
adb logcat -d > "$OUT/logcat.txt"
echo "Smoke test passed"
