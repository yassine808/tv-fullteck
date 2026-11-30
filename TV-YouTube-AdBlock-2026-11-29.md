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
- `ip rule add pref 9000 uidrange 10056-10056 lookup 777`: only YouTube's uid (10056) uses table 777.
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

- **It doesn't start after a reboot yet.** To start at boot, the service has to be copied into `/system` (`yt_adblock.sh` and `yt_adblock.rc`). My automatic permission check blocked me from writing there, so run `.\yt-adblock.ps1 install-boot` yourself. Until then, run `.\yt-adblock.ps1 start` after each reboot.
- If YouTube updates itself, the blocker goes idle and YouTube shows ads. The new apk would need patching again.
- The old test scripts are still in `/data/local/tmp` (`proxy-only.sh`, `noquic.sh`, ...). They're harmless and can be deleted.

## Files changed on the PC

- `D:\Projects\tv-fullteck\yt-inspect\proxy\src\Mitm.java`: proxy fixes
- `D:\Projects\tv-fullteck\yt-inspect\device\yt_adblock.sh`: new, the on-TV supervisor
- `D:\Projects\tv-fullteck\yt-inspect\device\yt_adblock.rc`: new, the boot service (not installed yet)
- `D:\Projects\tv-fullteck\yt-adblock.ps1`: rewritten control script
- `D:\Projects\tv-fullteck\README.md`: documentation updated
