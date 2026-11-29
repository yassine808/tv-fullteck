#!/system/bin/sh
for b in strace perfetto atrace simpleperf ltrace gdb; do
  p=$(command -v $b 2>/dev/null)
  if [ -z "$p" ]; then p="-"; fi
  echo "$b -> $p"
done
echo "=== tracing fs:"
ls -d /sys/kernel/debug/tracing 2>/dev/null
ls -d /sys/kernel/tracing 2>/dev/null
echo "=== debugfs mount count: $(mount 2>/dev/null | grep -c debugfs)"
echo "=== ro.debuggable=$(getprop ro.debuggable)  build.type=$(getprop ro.build.type)"
echo "=== avc denials mentioning cert:"
logcat -d -b events 2>/dev/null | grep -c avc
dmesg 2>/dev/null | grep -i 'avc.*cert' | tail -5
