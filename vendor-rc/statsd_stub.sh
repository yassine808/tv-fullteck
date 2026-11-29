#!/system/bin/sh
# [2026-11-28] The vendor shipped the statsd APEX without the statsd binary.
# Every process that logs stats then spins in libstatssocket BufferWriterQueue
# retrying /dev/socket/statsdw (~23 % of one core in total).
# This stub owns that socket (created by init, see statsd_stub.rc) and
# discards whatever is written. The 1 s pause prevents any busy loop.
fd=$ANDROID_SOCKET_statsdw
if [ -z "$fd" ]; then
  log -t StatsdStub "no socket fd"
  exit 1
fi
log -t StatsdStub "listening on fd $fd"
while :; do
  eval "cat <&$fd" > /dev/null
  sleep 1
done
