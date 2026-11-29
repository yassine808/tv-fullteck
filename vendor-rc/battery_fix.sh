#!/system/bin/sh
# [fw-audit 2026-11-28] The fake battery (ro.boot.fake_battery=1) reports
# AC=false level=0, so JobScheduler jobs requiring CHARGING/BATTERY_NOT_LOW
# (ART bg-dexopt, platform maintenance) never run. Report mains power instead.
# Revert: delete this file and /system/etc/init/battery_fix.rc, reboot.
dumpsys battery set ac 1
dumpsys battery set level 100
dumpsys battery set status 5
log -t BatteryFix "battery override applied: ac=1 level=100 status=full"
