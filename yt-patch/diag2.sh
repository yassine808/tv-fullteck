#!/system/bin/sh
echo "=== cobalt/js:"
logcat -d -v brief 2>/dev/null | grep -iE 'cobalt|console|javascript|js error|net::ERR|ERR_' | tail -40
echo "=== yt app last 40:"
logcat -d -v brief 2>/dev/null | grep -iE 'youtube.tv' | tail -20
