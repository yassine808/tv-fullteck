#!/system/bin/sh
PID=$(pidof com.google.android.youtube.tv)
echo "pid=$PID"
echo "=== all app/apk-backed mappings:"
grep -E '\.so|\.apk' /proc/$PID/maps 2>/dev/null | sed 's/.* //' | sort -u
echo "=== count:"
grep -cE '\.so' /proc/$PID/maps 2>/dev/null
