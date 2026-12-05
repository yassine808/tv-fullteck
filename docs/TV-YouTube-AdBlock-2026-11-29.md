# Fulltech TV: app network fix and YouTube ad blocker (2026-11-29)

## 1. The problem: "apps can't connect but the network works"

**Symptom:** the TV had Wi-Fi and internet, but apps (YouTube, Stremio, ...) could not connect.

**Cause:** rules were left behind on the TV by the earlier YouTube ad-proxy experiments (`/data/local/tmp/*proxy*.sh`, `noquic.sh`):
- `iptables -t nat OUTPUT tcp 443 -> REDIRECT 8080` sent **every app's** HTTPS traffic to a proxy on port 8080. That proxy was not running, so the TV logged `ECONNREFUSED` for every HTTPS connection.
- `UDP 443 REJECT` blocked QUIC for every app.

**Fix:** I removed both rules, and every app connected again. These rules don't survive a reboot.

**If it happens again:** run `iptables -t nat -S OUTPUT` on the TV first.

## 2. Rebuilding the YouTube ad blocker

The goal was to bring the ad-proxy back without it ever being able to cut the whole TV off the network.

### Design: it runs entirely on the TV, so no PC is needed

| Part | What it does |
|---|---|
| `/data/local/yt-adblock/mitm.dex` | The Mitm proxy (Java, run with `app_process`). It listens on 127.0.0.1:8080 and removes ads from YouTube's responses: the home-screen masthead, pre-roll ads and mid-roll ads. |
| `/data/local/yt-adblock/base-labca.apk` | A copy of YouTube's base.apk with our certificate added. YouTube TV (Cobalt) trusts only the certificates bundled inside its own apk. This copy is mounted over the installed one (`mount --bind`). |
| `/data/local/yt-adblock/yt_adblock.sh` | The supervisor. It starts the proxy, checks every 5 s that it is healthy, and adds or removes the network rules. |
| `/data/local/yt-adblock/disabled` | Kill switch. If this file exists, the blocker is off. |

### Only YouTube is redirected

The TV's kernel has no `xt_owner` module (`iptables -m owner`) and no BPF. So per-app filtering uses policy routing:
- `ip rule add pref 9000 uidrange 10044-10044 lookup 777`: only YouTube's uid (10044) uses table 777.
- Table 777 is a copy of the normal routes, tagged with `realm 7`.
- `iptables -t nat ... -m realm --realm 7 -p tcp --dport 443 -j REDIRECT --to-ports 8080`
- `iptables ... -m realm --realm 7 -p udp --dport 443 -j REJECT` turns QUIC off for YouTube only.

No other app's traffic goes through the blocker.

### Fail-open (safety)

The rules exist **only** while both of these are true: the proxy answers and the patched apk is mounted. If either one fails, the rules are removed, and YouTube runs stock (with ads) instead of losing network.
- Proxy dies: the rules are removed within about 1.5 s, the proxy restarts, and the rules come back.
- YouTube auto-updates (new apk size): the blocker goes idle and logs it once.
- The proxy fails 3 health checks in a row: it is killed and restarted.

## 3. Bugs found and fixed in the proxy (`yt-inspect/proxy/src/Mitm.java`)

1. **Responses cut off at about 224 KiB:** the client socket was closed while data was still being sent. The fix waits for the upload pump (`pumpUp.join`) before closing. This caused YouTube's "Impossible de se connecter" error and the grey screen.
2. **Ad removal produced invalid JSON:** `removeKey` deleted the commas on both sides of the removed key. It now removes only one.
3. **Safety net:** if the cleaned JSON doesn't parse (checked with `org.json`), YouTube gets the original response unchanged.
4. **String-valued ad keys survived (fixed 2026-12-05):** `adBreakHeartbeatParams` is a JSON string, and `removeKey` only removed object/array values. It now removes scalars too (string, number, boolean, null). Re-audited on 16 real ad-bearing responses: all still parse, and no `adPlacements`, `playerAds`, `adSlots`, `adSlotRenderer` or `inFeedAdLayoutRenderer` remains. In the live mid-roll test the ad media response went from 1,329,245 B to 140 B.

## 4. Other problems along the way

- Git Bash rewrote adb paths. The fix was `MSYS_NO_PATHCONV=1`.
- `pkill -f "Mitm 8080"` killed its own shell. It was replaced by a loop that checks each pid's `/proc/<pid>/cmdline`.
- `d8.bat` hung inside Git Bash, so it runs from PowerShell instead.
- PowerShell 5.1 treated adb push progress output (stderr) as an error. I added a wrapper that checks the exit code instead.
- The service's "already running" check gave wrong answers, so it now uses a pidfile.
- `umount` failed with "busy". It falls back to `umount -l`.

## 5. What I tested on the TV

- YouTube cold start: the home screen loads, with no sponsored masthead.
- I played a video. The pre-roll ad was dropped (for example, the ad media went from 1.7 MB to 430 KB) and the video went to `PLAYING`.
- While Stremio was running, none of its traffic was redirected and it had 0 errors.
- Killing the proxy: the rules were removed, the proxy restarted, and the rules came back.
- `stop` put the stock apk back (8262729 bytes).
- The last check showed 47 requests through the service with 0 errors.

### 2026-12-05 - current build re-verified on the TV

The proxy was rebuilt with the scalar-key fix (`classes.dex` SHA-256 `f41ac14d3448a8963ef5e3eec37b797747a786d15f30af9b3d4694246ac5337a`) and deployed. The dex read back from the TV matches the local build.

| Surface | Evidence |
|---|---|
| Home | Screenshot has no masthead or sponsored tile. Proxy log: `** rewrote response: 178281 bytes removed` and `209198 bytes removed` on `/youtubei/v1/browse`. |
| Search | `best tv deals` results show only organic videos, no sponsored row. `/youtubei/v1/search` request in the log. |
| Mid-roll | `zMqIWPo58AE&t=600`: `** media UMP filtered: 1329245 -> 140B`, ad session `o-AJ9q...` answered from cache, then content UMP `ids=[zMqIWPo58AE#0, zMqIWPo58AE#1]`; video plays. |
| Pre-roll | `dQw4w9WgXcQ` on the current build: 05 s black while the ad was filtered, 30 s video playing; log `** media UMP filtered: 1308530 -> 140B`, `state=PLAYING(3)`. The 19:25 run showed the video at `0:02` with no ad. |
| Boot service | `init.svc.yt_adblock=running`, pid 965, ppid 1, `ro.boottime.yt_adblock=18692098091`. Init started it on the current boot. |

Caveat: in the mid-roll test the screen stayed black for ~16 s while Cobalt retried the ad SABR session (19:27:27 to 19:27:39), then the content UMP arrived at 19:27:49 and the video played. The pre-roll retest at 21:22 showed the same pattern: black at 05 s, content by 30 s. No ad is shown.

## 6. How to control it (from `D:\Projects\tv-fullteck`)

```
.\yt-adblock.ps1 status        # show state
.\yt-adblock.ps1 start         # turn the blocker on
.\yt-adblock.ps1 stop          # turn it off; YouTube runs stock
.\yt-adblock.ps1 deploy        # rebuild the proxy, push the files, restart
.\yt-adblock.ps1 install-boot  # start it automatically at every boot
```

On the TV itself: `touch /data/local/yt-adblock/disabled` turns it off, and `rm` of that file turns it back on.

## 7. Still to do

- **Boot start is installed and working.** `/system/bin/yt_adblock.sh` and `/system/etc/init/yt_adblock.rc` are on the TV, and the rc matches the repo copy. `init.svc.yt_adblock=running`, pid 965, ppid 1, `ro.boottime.yt_adblock=18692098091`: init started it on the current boot (files installed 22:53, TV booted 22:55). No manual `start` is needed after a reboot.
- **Mid-roll ad skip is not instant.** In the 2026-12-05 test Cobalt retried the ad SABR session for ~16 s (19:27:27 to 19:27:39) with a black screen; the first content UMP arrived at 19:27:49. `dropmedia` was worse (playback aborted after ~9 s), so `dropstream` stays.
- If YouTube updates itself, the blocker goes idle and YouTube shows ads. The new apk would need patching again.
- The old test scripts are still in `/data/local/tmp` (`proxy-only.sh`, `noquic.sh`, ...). They're harmless and can be deleted.

## Files changed on the PC

- `D:\Projects\tv-fullteck\yt-inspect\proxy\src\Mitm.java`: proxy fixes
- `D:\Projects\tv-fullteck\yt-inspect\device\yt_adblock.sh`: new, the on-TV supervisor
- `D:\Projects\tv-fullteck\yt-inspect\device\yt_adblock.rc`: new, the boot service
- `D:\Projects\tv-fullteck\yt-adblock.ps1`: rewritten control script
- `D:\Projects\tv-fullteck\README.md`: documentation updated

2026-12-05: `yt-inspect/proxy/src/Mitm.java` (scalar ad keys), `yt-inspect/proxy/ao2/classes.dex` and `ac2/Mitm.class` (rebuilt), `yt-inspect/proxy/certs3/chain.pem` (synced with the deployed leaf, serial `1BE87C17...`; the old tracked copy was the previous leaf `6D64E745...` and no longer matched the deployed key).
