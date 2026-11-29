#!/system/bin/sh
# [fw-audit 2026-11-28] see /system/etc/init/selinux_enforce.rc
# SELinux is LEFT PERMISSIVE (vendor default). Enforcing was tried on
# 2026-11-28 and reverted the same day: the vendor policy is incomplete and
# enforcing breaks Bluetooth (hal_bluetooth denied /dev/atbm_ioctl -> stack
# abort, so the BLE air-mouse remote and BT audio stop) and makes
# com.cvte.tv.api.impl crash-loop if it ever restarts.
# (swappiness 100 was A/B-tested 18:45 and gave no benefit; left at vendor 60)
sleep 60
# / (system) comes up rw on this unit and first-stage e2fsck is missing;
# keep it ro so a power cut cannot leave it dirty. Use `adb remount` to edit.
mount -o ro,remount / && log -t SelinuxEnforce "system remounted ro"
# harmless under permissive; keeps the TV-API database label correct
chcon -R u:object_r:system_app_data_file:s0 /data/hoteldata
log -t SelinuxEnforce "selinux=$(getenforce) (left permissive by design)"
