#!/system/bin/sh
echo "=== processes for uid 10056:"
ps -A -o USER,PID,PPID,NAME | grep -E 'u0_a56|youtube'
echo "=== all youtube-named:"
ps -A | grep -i youtube
