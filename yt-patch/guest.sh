#!/system/bin/sh
input keyevent 20
sleep 1
input keyevent 20
sleep 1
input keyevent 20
sleep 1
input keyevent 23
sleep 8
echo "=== state:"
dumpsys activity activities 2>/dev/null | grep -E 'topResumedActivity' | head -2
