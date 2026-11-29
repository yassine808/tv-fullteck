#!/system/bin/sh
# press center a few times to get past onboarding
input keyevent 23
sleep 3
input keyevent 23
sleep 3
input keyevent 23
sleep 6
echo "=== state:"
dumpsys activity activities 2>/dev/null | grep -E 'topResumedActivity' | head -2
