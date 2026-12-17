# Starts (or restarts) the Select Brightness helper. Run by Install.bat over ADB,
# or as root from Handheld Settings > Advanced > Run script as Root (via start-select-helper.sh).
PKG=io.github.selectbrightness
APK=$(pm path $PKG | head -1 | cut -d: -f2)
if [ -z "$APK" ]; then echo "Select Brightness is not installed"; exit 1; fi
AUID=$(pm list packages -U $PKG | grep "package:$PKG " | sed 's/.*uid://' | cut -d, -f1)
LOG=/data/local/tmp/sb_helper.log
rm -f $LOG
(setsid app_process -Djava.class.path=$APK /system/bin --nice-name=selbright_helper io.github.selectbrightness.Helper "$AUID" "$APK" > $LOG 2>&1 < /dev/null &)
sleep 2
chmod 644 $LOG 2>/dev/null
if pidof selbright_helper > /dev/null; then echo "helper running"; else echo "helper failed to start"; cat $LOG; fi
