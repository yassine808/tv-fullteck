#!/system/bin/sh
echo "=== dmesg oom lines"
dmesg 2>/dev/null | grep -iE 'lowmemory|oom|out of memory|killed process' | tail -15
echo "=== meminfo"
head -5 /proc/meminfo
echo "=== lmkd props"
getprop | grep -iE 'lmk|lowmemory' | head -20
echo "=== app_process procs"
ps -A 2>/dev/null | grep app_process
echo "=== logcat kills"
logcat -d -b main,system 2>/dev/null | grep -iE 'lowmemorykiller|lmkd|Killing.*app_process|app_process.*died' | tail -15
