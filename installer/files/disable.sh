# Removes Select Brightness from the enabled accessibility services, leaving all others alone,
# and stops/cleans up the helper.
SVC=io.github.selectbrightness/.BrightnessService
CUR=$(settings get secure enabled_accessibility_services)
[ "$CUR" = "null" ] && CUR=""
NEW=$(echo "$CUR" | tr ':' '\n' | grep -v "^io.github.selectbrightness/" | grep -v '^$' | paste -sd: -)
if [ -z "$NEW" ]; then settings delete secure enabled_accessibility_services; else settings put secure enabled_accessibility_services "$NEW"; fi
for p in $(pidof selbright_helper); do kill $p 2>/dev/null; done
rm -f /data/local/tmp/sb_launch_helper.sh /data/local/tmp/sb_helper.log 2>/dev/null
rm -rf /sdcard/SelectBrightness

# turn off the auto-restart ADB port (takes full effect on next reboot)
setprop persist.adb.tcp.port 0 2>/dev/null
rm -f /sdcard/Android/data/io.github.selectbrightness/files/selfstart.txt 2>/dev/null
echo OK
