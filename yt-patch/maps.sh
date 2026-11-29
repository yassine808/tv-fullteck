PID=$(pidof com.google.android.youtube.tv)
echo "pid=$PID"
echo "=== mapped tls/net libs:"
grep -E "libssl|libcrypto|libcobalt|libcronet|conscrypt" /proc/$PID/maps 2>/dev/null | sed "s/.* //" | sort -u
echo "=== app lib dir:"
ls -l /data/app/*/com.google.android.youtube.tv*/lib/arm/ 2>/dev/null
echo "=== extractNativeLibs:"
dumpsys package com.google.android.youtube.tv | grep -E "primaryCpuAbi|codePath|nativeLibraryDir|extractNativeLibs|legacyNativeLibraryDir" | head
