#!/system/bin/sh
echo "=== media_session:"
dumpsys media_session 2>/dev/null | grep -iE 'state=|package=|description' | head -20
echo "=== audio players:"
dumpsys audio 2>/dev/null | grep -iE 'player|Active' | head -12
echo "=== codec log:"
logcat -d -v brief 2>/dev/null | grep -iE 'ACodec|MediaCodec|NuPlayer|ExoPlayer|OMX|CCodec' | tail -20
echo "=== screen:"
dumpsys power 2>/dev/null | grep -E 'Display Power|mWakefulness' | head -3
