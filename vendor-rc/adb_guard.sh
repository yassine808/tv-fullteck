#!/system/bin/sh
# [fw-audit 2026-11-28] ADB (tcp 5555) is root with no auth. Only allow:
#   loopback, the eth0 cable port (recovery path), and the owner PC by MAC.
# Revert: delete this file + /system/etc/init/adb_guard.rc, reboot
#   (or at runtime: iptables -D INPUT -p tcp --dport 5555 -j adb_guard).
PC_MAC=ac:12:03:a6:b1:34
for T in iptables ip6tables; do
  $T -w -N adb_guard 2>/dev/null
  $T -w -F adb_guard
  $T -w -A adb_guard -i lo -j RETURN
  $T -w -A adb_guard -i eth0 -j RETURN
  $T -w -A adb_guard -m mac --mac-source $PC_MAC -j RETURN
  $T -w -A adb_guard -j DROP
  $T -w -C INPUT -p tcp --dport 5555 -j adb_guard 2>/dev/null || $T -w -I INPUT 1 -p tcp --dport 5555 -j adb_guard
done
log -t AdbGuard "adb_guard applied (allow lo, eth0, $PC_MAC)"
