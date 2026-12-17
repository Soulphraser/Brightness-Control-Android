# Runs on the handheld (via adb shell). Grants Select Brightness what it needs and switches it on,
# keeping every accessibility service that is already enabled.
PKG=io.github.selectbrightness
SVC=$PKG/.BrightnessService
appops set $PKG ACCESS_RESTRICTED_SETTINGS allow 2>/dev/null
appops set $PKG WRITE_SETTINGS allow || { echo "FAIL: could not grant brightness permission"; exit 1; }
CUR=$(settings get secure enabled_accessibility_services)
[ "$CUR" = "null" ] && CUR=""
case ":$CUR:" in
  *":$SVC:"*) NEW="$CUR" ;;
  *) if [ -z "$CUR" ]; then NEW="$SVC"; else NEW="$CUR:$SVC"; fi ;;
esac
settings put secure enabled_accessibility_services "$NEW"
settings put secure accessibility_enabled 1
sleep 2
if dumpsys accessibility | grep -q "label=Select Brightness"; then echo "OK"; else echo "FAIL: service did not start"; fi
