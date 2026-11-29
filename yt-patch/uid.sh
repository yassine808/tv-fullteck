#!/system/bin/sh
echo "=== youtube processes ==="
ps -A -o PID,UID,NAME 2>/dev/null | grep -i youtube
echo "=== netstats per-uid (youtube-ish) ==="
dumpsys netstats detail 2>/dev/null | grep -E 'uid=[0-9]+' | grep -E '10056|1000[0-9]|u0_a' | head -20
echo "=== all uids with rxBytes > 100000 in last bucket ==="
dumpsys netstats detail 2>/dev/null | grep -oE 'uid=[0-9]+[^)]*' | head -5
echo "=== iface stats ==="
dumpsys netstats detail 2>/dev/null | grep -E 'ident=\[.*\]|rxBytes|txBytes' | head -30
