# Progress — Fulltech TV (tv-fullteck)

## Plan

- [x] Identify the commits that belong to the forced-4K attempt: `11e98b8`, `f545df3`, `5849890`, `60a1fe5`, `6890b73`
- [x] Drop the 4K work from the repo: `4k-fix.md` and `docs\REAPPLY-PRE-4K.md` deleted
- [x] Find the TV on the LAN after the flash (`adb connect`, `adb root`)
- [x] Ground truth on the new firmware (build, HOME prop, display, packages)
- [x] `apply-tv.ps1 -NoBuild` - the README's "install everything", no 4K step in it
- [x] `ro.CVT_EN_COMMON_HOME_INTENT=0` in `/cdata` (already 0), then the boot gate
- [x] `persist.sys_im.appPrelaunch.enable=false`
- [ ] Optional HDMI tiles, 3-boot measurement (post-flash dump dropped by Yassine)

## Log

### 2026-11-30 — session start: mirror blocked, bug sweep started

- Goal: launch the TV's Android on the PC without touching the TV; then a
  five-agent bug-fix sweep.
- Done: dashboard attempt rejected by user; scrcpy 5.0.1 confirmed as the only
  mirror tool (no emulator, no AVD, no video source); LAN watcher stopped and
  `adb kill-server` run; TV unreachable at `192.168.1.22:5555` (ping fail, full
  /24 port-5555 sweep empty, direct-cable path unavailable on this PC).
  `plan.md` created; `progress.md` created.
- Verified: `adb devices` empty; scrcpy standalone exits 1 with
  "ERROR: Could not find any ADB device"; `images\` untouched (git status).
- Next: run the five agents, then consolidate and push.

### 2026-11-30 — sweep consolidated: scripts fixed, plan and bench committed

- Goal: finish the five-agent bug sweep, verify centrally, commit and push;
  extend the plan with benchmarks, 4K/highest-Hz, and a safe remote procedure.
- Done: C (proxy, 8 fixes), D (apps, 10 fixes), E (docs) committed `8c1f3ac`.
  B finished four files. A stalled after one edit, so the parent finished
  `backup.ps1`, `restore.ps1`, `verify.ps1`, `watch.ps1`, `progress.ps1`,
  `bootloop.ps1`. `bench\README.md` + `bench\results.csv` committed `97e5ad2`;
  plan rewritten with the 4K target and remote runbook `98f8386`.
- Verified: parser OK on nine `.ps1`; `verify.ps1` 56 verified / 0 corrupt /
  0 missing, exit 0; `sh -n` clean; javac exit 0 for Mitm and four app trees.
- Next: commit the six backup scripts + four device scripts + README entry,
  push, then wait for the TV before any bench run.

### 2026-11-30 — TV live in scrcpy, panel raised to 1080p120

- Goal: mirror the TV on the PC, then apply the highest real display mode.
- Done: the TV had moved to `192.168.1.45:5555` (DHCP); a /24 sweep on port 5555
  found it. scrcpy 5.0.1 mirrors it after dropping `--no-audio` (the TV audio
  encoder throws and kills the session). The panel has **no 4K mode**: only
  1280x720 and 1920x1080 at 20/30/60/120 Hz. Set 1920x1080 @ `120.00001` plus
  `min_refresh_rate=120` / `peak_refresh_rate=120`. Updated the stale `.22`
  serial in six scripts, `AGENTS.md`, and added the change + revert block to
  `README.md`, a display row to `bench\results.csv`, and the 4K finding to
  `bench\README.md`.
- Verified: `mActiveSfDisplayMode` id 7, `vsyncRate=120.00001`; SurfaceFlinger
  `VSYNC period: 8333333 ns`; preference reads `1920 1080 120.00001`; scrcpy
  still running; parser OK on all nine `.ps1`.
- Next: baseline bench rows (boot needs reboots — ask first). Reboot persistence
  of the display mode is documented as by-design but not yet tested.

### 2026-12-01 - 4K work paused; TV bricked after a plain `adb reboot`

- Goal: make the UI render in true 4K, then find why the TV stopped booting
  after a clean `adb reboot` at 19:33:45.
- Done: 4K closed as unreachable on this firmware - HWC offers only 1280x720 and
  1920x1080 (20/30/60/120 Hz), `TvMw.setVirtScreen()` is inert, `wm size
  3840x2160` is not the route, and `ro.CVT_EN_SCREEN_RESOLUTION_ADJUSTMENT` is
  an AIDA64-only spoof. External 4K HDMI input is the honest 4K route. Record in
  `4k-fix.md`. Then the five missing images came back from a Verbatim stick
  (`E:\images`), so `images\` is 56 files / 7.29 GB and `verify.ps1` exits 0
  again. Brick investigation: `misc` is clean (no BCB, so not a recovery loop),
  `system`/`vendor` superblocks are fine, `userdata` still has RECOVER set, the
  `boot`/`recovery` ramdisks are first-stage init only, USB never enumerated
  (`18D1` absent over a 20-minute watch), and the bootloader was reversed from
  `sbl.img`: the long-press check polls the IR/keypad 5 x 10 s and only four
  32-bit IR frames map to recovery or upgrade.
- Verified: `verify.ps1` verified 56 / corrupt 0 / missing 0, exit 0;
  `flash-restore.ps1 -List` 52 by-name + 4 raw + 56/56 images,
  `-VerifyOnly` 56/0/0, refusal paths exit 1/2; `check-powershell.ps1` 43 files
  pass; `usbwatch.ps1` 20 min, 0 changes.
- Next: the TV needs one physical action - a cold plug-in with the remote's
  power key held (the only key family the bootloader decodes), or a UART header
  at 115200. Until then no image can be written, because there is no channel
  into the device.

### 2026-12-04 - pre-4K re-apply planned; the TV is off the LAN after the flash

- Goal: put back what the TV had before the forced-4K session, and leave every
  4K write out.
- Done: traced the 4K work to five commits (`11e98b8`, `f545df3`, `5849890`,
  `60a1fe5`, `6890b73`); only `f545df3`, `5849890`, `60a1fe5` and `6890b73`
  touched the device, and `4k-fix.md` records those writes as reverted or inert.
  Diffed `meta\getprop.txt` (stock, 2026-11-29) against
  `backups\2026-12-01-pre-4k\getprop.txt`: only four properties differ -
  `ro.CVT_EN_COMMON_HOME_INTENT` 1 -> 0, `persist.sys_im.appPrelaunch.enable`
  true -> false, and the two volatile `display-size` props. Wrote
  `docs\REAPPLY-PRE-4K.md`: commit inventory, pre-4K state, and phases 0-7,
  each with a verify and a revert. It also records the gap `apply-tv.ps1` has:
  it installs the HOME bridge but never flips the `/cdata` property the bridge
  needs, so phase 4 is manual.
- Verified: `adb devices` empty; a /24 ping sweep answered from 11 hosts and a
  parallel port-5555 scan found none, so the TV is not on the LAN - the flash
  wiped `/data`, and with it the saved Wi-Fi network. `service.adb.tcp.port=5555`
  is in `/system/build.prop`, so adb over Wi-Fi will come back by itself once
  the TV is joined to the network.
- Next: join the TV to Wi-Fi (Settings > Network, or the RJ45 port), then
  phase 0 of the runbook.

### 2026-12-04 - the 4K documents are deleted; the install is the README's, minus 4K

- Goal: stop carrying the forced-4K work at all, and re-apply only what the
  README installs.
- Done: deleted `4k-fix.md` and `docs\REAPPLY-PRE-4K.md` (both chosen by
  Yassine). The re-apply is now just the README's `apply-tv.ps1 -NoBuild` plus
  the `/cdata` HOME property and `persist.sys_im.appPrelaunch.enable=false`;
  `apply-tv.ps1` contains no 4K, `wm size` or `wm density` step. The 4K-video
  toggle stays a Settings switch in the launcher (README line 31) and is not
  forced by the install.
- Verified: no tracked file references either deleted document except the older
  log entries above, which are append-only and stay.
- Next: find the TV on the LAN. The PC sits behind a TP-Link extender
  (`TP-Link_Extender_5GHz`, BSSID `9c:a2:f4:d4:6e:4f`, .25); the router is a
  ZTE F6600P at .1. A /24 scan on .1, .0, .2 and .100 found no host with 5555
  open, no SSDP or mDNS reply from any TV, and no ARP entry for the TV's CVTE
  MAC `b4:04:29`. `.110` is a different set (AltoBeam OUI, DLNA name `TV-YP8`),
  not this TV.

### 2026-12-04 - pre-4K design re-applied to the flashed TV, plus Spotify

- Goal: put the README install back on the TV that was re-flashed to escape the
  forced-4K boot loop, keep every 4K change out, and install Spotify.
- Correction to the previous entry: `.110` is this TV after all. Its Cast ID
  `afb6aaa2a6fc6271afb6aaa2a6fc6271` matches the TV-E6W record in
  `evidence/audit-20261128/raw/logcat_main.txt:634`; the AltoBeam OUI was a
  red herring. adb came back at `192.168.1.110:5555` once network debugging was
  turned on in the factory menu.
- Ground truth: build `20251222_180437_20251224_163014`, `SMART_TV`, Android 15,
  root shell. `/data` was wiped (`ro.boot.bootreason=reboot,factory_reset`) but
  `/system` and `/cdata` survived: every `power_key.sh`, `yt_adblock.sh`,
  `adblock.sh`, `projectivy_guard.sh`, rc and `HomeBridge.apk` still hashed
  identical to the repo, and `ro.CVT_EN_COMMON_HOME_INTENT` was already `0`.
  The forced-4K props were gone: `wm size` 1920x1080, `wm density` 240, no
  `persist.vendor.hwc.4kHighRefresh.*`, `ro.CVT_EN_SCREEN_RESOLUTION_ADJUSTMENT=0`.
- Done: `apply-tv.ps1 -NoBuild` installed `com.tvhome.modern` 3.3 and
  `com.local.tvsources` 1.3, kept the identical homebridge, pushed
  `performance_config.xml` and `yt_adblock.rc` (the device copies had CRLF; the
  repo copies are LF), deployed the hosts blocker (9,890 names, mounted) and the
  settings block. `persist.sys_im.appPrelaunch.enable=false`.
  Spotify TV `com.spotify.tv.android` 9.2.4.2658 (Spotify-signed,
  armeabi-v7a, from the APKPure XAPK) installed with `install-multiple`; it
  opens to the login QR. The XAPK is kept in
  `apks\new\spotify-tv-9.2.4.2658.xapk` and the README has the install and the
  uninstall.
- Verified: after `adb reboot` - `sys.boot_completed=1`,
  `topResumedActivity=com.tvhome.modern/.HomeActivity`, HOME resolves to
  `com.halah.homebridge/.BootHomeActivity`, `wlan0` 192.168.1.110/24,
  `init.svc.power_key/adblock/yt_adblock=running`, adblock `mounted: yes`.
  Screenshot of the home and of the Spotify login both taken.
- Next: YouTube is still absent - it lived in `/data/app` and the wipe removed
  it, so the per-uid ad blocker has no target until a YouTube APK is installed
  and `yt-adblock.ps1 deploy` runs. Optional: the five HDMI tiles, a 3-boot
  `bootloop.ps1` run.

### 2026-12-04 - YouTube back, Play Store pinned in the launcher

- Goal: install YouTube after the flash, and make the Play Store reachable from
  the home screen.
- Crash found: the first install used `yt-patch\base-signed.apk`, which is
  re-signed with `ytpatch.jks` (SHA-1 90916756...). YouTube opened, but every
  sign-in died with
  `java.lang.SecurityException: GoogleCertificatesRslt: not whitelisted:
  pkg=com.google.android.youtube.tv, sha1=90916756e6fbbbd61c45f6c9a81e74bcc29bf44e`.
  GMS only grants the account APIs to Google's own signature. The ad-block
  design never re-signed the installed copy: it installs the Google-signed base
  and bind-mounts `base-labca.apk` over it, so PackageManager keeps reporting
  the Google signature from install time.
- Done: uninstalled the re-signed build, installed `yt-inspect\apk\base.apk`
  (8,262,729 bytes, CN=ytandroidtv, SHA-1 61226bdb...) plus
  `yt-inspect\apk\split_config.armeabi_v7a.apk` with `install-multiple`.
  `pm path` + `stat` confirm 8,262,729 bytes, versionCode 530340320, 5.30.340.
  The sign-in flow now reaches the GMS account screen and no
  `GoogleCertificatesRslt` line appears in logcat. `yt_adblock.sh` STOCK_SIZE is
  back to 8262729.
- Launcher fix: Play Store was never missing, but it sat in the TOOLS section,
  below the fold and dim until the line was shown; after YouTube and Spotify
  were used it also fell off the first screen of Recents. `FAVOURITES` is now a
  real first section (`G_FAV = -1`, "Favoris" / "Favourites") and those apps no
  longer repeat in their old section. Launcher rebuilt (3.3, versionCode 6) and
  installed; the Recents row now opens with Play Store in view.
- Still blocked: the per-uid ad blocker has no working certificate. The CA and
  leaf private keys were never committed (`*.key` is in `.gitignore`) and are
  not on this PC, so `yt-adblock.ps1 deploy` fails pushing
  `yt-inspect\proxy\certs3\leaf.key` and the proxy cannot start. A new CA + leaf
  and a rebuilt `base-labca.apk` are needed before the blocker can run.
- Next: verify the FAVOURITES row on the TV, then either rebuild the CA or leave
  the blocker off.

### 2026-12-05 - YouTube ads: the certificate, not the filter

- Goal: find out why YouTube still showed ads although the blocker was deployed,
  and prove the fix on the TV.
- Root cause 1: after the flash the blocker had never run (disabled flag, no ip
  rule, no proxy). Deploying it exposed the real fault: the TV's CA stores still
  held the pre-flash root while the proxy served a leaf from a new root, so
  Cobalt answered every handshake with `SSLV3_ALERT_CERTIFICATE_UNKNOWN` and
  YouTube fell back to direct playback.
- Root cause 2: once both stores carried the new root, Cronet rejected the leaf
  with `net::ERR_CERT_VALIDITY_TOO_LONG` - it refuses leaves valid over 398
  days, and the leaf was minted for 825.
- Done: new root with the old subject (`CN=TV Lab Root CA`, hashes
  `084b60e2`/`ea752baa` so the existing filenames stay valid), 365-day leaf,
  CA replaced in `/system/etc/security/cacerts` and
  `/system/apex/com.android.conscrypt/cacerts` (Android 14 reads the APEX
  copy), `base-labca.apk` rebuilt with `yt-patch\swapca.py` (1010 entries, no
  bad data, dex/arsc offsets unchanged).
- Fixed the deploy footgun: `yt-adblock.ps1 deploy` started
  `/system/bin/yt_adblock.sh` but pushed the new script to
  `/data/local/yt-adblock/`, so the boot service kept the old `STOCK_SIZE`
  and refused to mount the APK. Deploy now writes the file init runs and always
  pushes `yt-patch\base-labca.apk`.
- Verified: `proxy.log` shows `UMP filter applied: 1453497 -> 144896B`,
  `media UMP filtered: 885374 -> 142B`, 11 x `ad SABR served from cache`,
  `rewrote response: 410769 bytes removed`, and a playing video
  (`vOZniIGahU4`) with no `CERTIFICATE_UNKNOWN` and no `ERR_CERT_*` in logcat.
- Next: Kindlink (IPTV remote) freeze - the DLNA service crashed at 23:39 with
  a Cling `getHardwareAddress` NPE right after a Wi-Fi reconnect; needs a
  reproduction.

### 2026-12-05 - Kindlink freeze: Wi-Fi Direct churn, not the app

- Goal: find why the TV freezes when the phone connects with KINDLINK TV
  (`tv.remote.control`, an IPTV remote with screen mirroring).
- Evidence: `dumpsys wifi` shows P2P `CONNECTING/CONNECTED` at 23:37:09,
  `DISCONNECTED` at 23:37:53, `CONNECTED` at 23:38:01, `DISCONNECTED` at
  23:39:12 - three group setups in three minutes. The infra link dropped at
  23:36:52 (`reasonCode: 3 locallyGenerated: true`), which is why `adb` and the
  deploy went offline for ~2.5 minutes. `com.huanglong.miracast` is the P2P
  caller (`API_P2P_START_LISTENING`/`REMOVE_GROUP`, uid 1000), and
  `DisplayActivity` was open at 23:42:04 before the process died.
- Side effect: `com.cvte.dssshare.dlna` crashed at 23:39:19 with a Cling
  `NetworkAddressFactory.getHardwareAddress` NPE on the interface change
  (one crash, self-restarted as pid 6385).
- Not the app: SSDP discovery answers correctly (`Cling/2.0`,
  `http://192.168.1.110:32811/upnp/dev/...`), ports 8008/8009 (maxhub cast)
  and 32811 (DLNA) listen, and the TV stayed healthy through a probe.
- Next: needs a live reproduction with the phone, or a decision - disable the
  Miracast sink (`com.huanglong.miracast`) for a stable TV, or keep it and put
  the TV on Ethernet (`eth0` is present but NO-CARRIER).
