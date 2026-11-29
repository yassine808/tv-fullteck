#!/system/bin/sh
P=$(pidof com.google.android.youtube.tv)
echo "pid=$P"
A=$(awk '{print $14+$15}' /proc/$P/stat)
sleep 5
B=$(awk '{print $14+$15}' /proc/$P/stat)
echo "cpu_ticks_5s=$((B-A))  (100 ticks = 1 core-second, 6 cores = 600/s)"
grep -E "VmRSS|VmSwap" /proc/$P/status
echo "=== decoder threads:"
ps -T -p $P -o TID,PCY,STAT,CMD 2>/dev/null | head -12
echo "=== mem:"
free -m 2>/dev/null || cat /proc/meminfo | head -4
