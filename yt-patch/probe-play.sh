#!/system/bin/sh
echo "=== resumed activity:"
dumpsys activity activities 2>/dev/null | grep -E 'mResumedActivity|ResumedActivity' | head -3
echo "=== media sessions:"
dumpsys media_session 2>/dev/null | grep -E 'state=PlaybackState|package=' | head -12
echo "=== launching watch url"
am force-stop com.google.android.youtube.tv
sleep 1
am start -a android.intent.action.VIEW \
  -d 'https://www.youtube.com/tv#/watch?v=dQw4w9WgXcQ' \
  -n com.google.android.youtube.tv/com.google.android.apps.youtube.tv.activity.ShellActivity 2>&1 | head -3
sleep 18
echo "=== resumed now:"
dumpsys activity activities 2>/dev/null | grep -E 'mResumedActivity' | head -2
echo "=== media sessions now:"
dumpsys media_session 2>/dev/null | grep -E 'state=PlaybackState|package=|metadata' | head -12
echo "=== surface/player:"
dumpsys SurfaceFlinger --list 2>/dev/null | grep -iE 'surfaceview|video' | head -5
echo "=== starboard log:"
logcat -d -v brief 2>/dev/null | grep -iE 'starboard|player|drm|manifest|googlevideo' | tail -14
