#!/system/bin/sh
echo "=== youtube (uid 10056) tcp sockets:"
cat /proc/net/tcp /proc/net/tcp6 2>/dev/null | awk '$8 == 10056 {print "  local="$2, "remote="$3, "state="$4}'
echo "=== youtube udp sockets:"
cat /proc/net/udp /proc/net/udp6 2>/dev/null | awk '$8 == 10056 {print "  local="$2, "remote="$3, "state="$4}'
echo "=== uid of app:"
dumpsys package com.google.android.youtube.tv 2>/dev/null | grep -E 'userId=' | head -2
