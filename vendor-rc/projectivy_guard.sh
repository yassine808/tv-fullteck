#!/system/bin/sh
# [2026-11-28] Keep Projectivy as the visible launcher.
# The firmware only accepts the vendor launcher as HOME (+COMMON_HOME), so
# Projectivy takes over through its accessibility service. That service binds
# late after boot (20-40 s) and is unbound by a force-stop. This script:
#  1. right after boot: re-enables the service and opens Projectivy at once;
#  2. every 30 s: if Projectivy was force-stopped (package flag stopped=true,
#     which a low-memory kill does NOT set), re-enables the service and opens
#     Projectivy so it re-arms its Home override. Low-memory kills are left to
#     Android, which rebinds the service by itself, so a movie is never
#     interrupted.
# Revert: delete this file and /system/etc/init/projectivy_guard.rc, reboot.
# [2026-11-30] When the console home (com.tvhome.modern) is installed it is HOME
# through homebridge, so this script stands Projectivy down instead: it turns its
# accessibility service off (that service jumps to Projectivy on repeated BACK
# presses) and exits. Uninstall com.tvhome.modern and the old behaviour returns at
# the next boot. Revert to the 2026-11-28 version: vendor-rc/projectivy_guard.sh.orig
PKG=com.spocky.projengmenu
SVC=$PKG/$PKG.services.ProjectivyAccessibilityService

rebind() {
  settings put secure enabled_accessibility_services ""
  sleep 1
  settings put secure enabled_accessibility_services $SVC
  settings put secure accessibility_enabled 1
}

pm path $PKG >/dev/null 2>&1 || { log -t ProjectivyGuard "not installed, exiting"; exit 0; }

if pm path com.tvhome.modern >/dev/null 2>&1; then
  sleep 2
  # [2026-12-01] the only accessibility service is the home's remote pointer (CursorService)
  settings put secure enabled_accessibility_services com.tvhome.modern/com.tvhome.modern.CursorService
  settings put secure accessibility_enabled 1
  log -t ProjectivyGuard "console home installed: Projectivy override off, remote pointer on, exiting"
  exit 0
fi

sleep 2
rebind
am start -n $PKG/.ui.home.MainActivity >/dev/null 2>&1
log -t ProjectivyGuard "boot: override re-enabled, Projectivy opened"

while :; do
  sleep 30
  pm path $PKG >/dev/null 2>&1 || exit 0
  if dumpsys package $PKG | grep -q "stopped=true"; then
    rebind
    am start -n $PKG/.ui.home.MainActivity >/dev/null 2>&1
    log -t ProjectivyGuard "Projectivy was force-stopped: override re-enabled and reopened"
  fi
done
