# Progress — Fulltech TV (tv-fullteck)

## Plan

- [x] Branch `bugs` fast-forwarded to `main` (`d1f4618`)
- [x] Six-agent sweep launched, disjoint file sets: A backup/restore, B device scripts, C launcher, D companion apps, E adblock stack, F CI/docs
- [x] Review all six reports, reconcile overlaps
- [x] Central verification: six CI jobs, app builds, `verify.ps1`, image hash
- [x] Commit by area and push `bugs`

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

### 2026-12-04 - six-agent bug sweep: backup, device, launcher, adblock, CI

- Goal: fix real defects across the whole repo on branch `bugs`, verify on the
  host only, commit by area and push.
- Done: A (backup/restore) 11 fixes: adb fallback in five scripts, sealed
  `disk_head_34sectors`/`disk_tail_33sectors` raw dumps plus `manifest_raw.csv`,
  `-Phase all` progress state, stderr drain in `Dump-Partition`, missing
  partition now fails the phase, `restore.ps1` refuses a same-size wrong image
  (seal + manifest + `sync` before read-back), `verify.ps1` checks
  `SHA256SUMS.txt` and seal-only entries, `bootloop.ps1` connects before the
  first reboot, `apply-tv.ps1 -Reboot` throws on a boot timeout, `mirror.ps1`
  LAN discovery no longer dies on `get-state` stderr. B (device) fixed the adb
  fallback in `adblock.ps1`, `cleanup-pass2.ps1`, `home-projectivy.ps1`,
  `recover-boot.ps1`, `recovery-check.ps1`, `flash-restore.ps1` (plus its
  read-back compared the sealed hash instead of the written file), and the
  USB-A-only recovery wording. C (launcher) fixed the `CursorService` null
  dereference, `IdleDream` pre-attach wake, the `Updater` offline 6 h window,
  and the measurement adb path; `tvhome.apk` rebuilt (3.3/6). E (adblock) 19
  fixes: `TestFilter` compile error, guarded accept loop, 10 s upstream
  connect timeout, 300 s client read bound, bounded ad-session cache, sole
  `?oad=` strip, request-body cap with 413, bounded UMP parsing, fail-open
  signal trap in `yt_adblock.sh`, `off` now sets the disabled flag,
  `install-ca.sh` fail-fast and read-only trap, `yt-adblock.ps1` preflights,
  dex hash check and verified stop/start. F (CI/docs) hardened the six CI
  scripts against empty checkouts, extended the PowerShell header rule to root
  scripts, removed the stale `BASE` contract, and corrected the adb/JDK/recovery
  paths in `AGENTS.md`, `README.md` and `docs/RECOVERY.md`.
- Verified: `check-powershell.ps1` 44 files pass; `check-device-scripts.sh`
  12 scripts + 19 init files pass; `check-updater.py` 30 facts pass;
  `build-apps.sh` builds launcher, homebridge, tvsources and bootvideo, exit 0;
  `check-hygiene.sh` 51 images pass, exit 0; `check-secrets.sh` 75 commits,
  no secrets; `javac --release 8` on every `yt-inspect` source, exit 0.
  `verify.ps1` reports `verified: 51 corrupt: 0 missing: 5`, exit 2 - the five
  large images (`system`, `vendor`, `product`, `userdata`, `cdata`) are absent
  again; copy them from the Verbatim stick before trusting a restore.
  `certs3\leaf.key` is still absent, so `yt-adblock.ps1 deploy` fails fast with
  an actionable message.
- Next: copy the five images back and re-run `verify.ps1` (expect 56/0/0); no
  device write was attempted in this sweep.

### 2026-12-05 — YouTube ad block: fail-fast ad SABR, five-review comparison

- Goal: block YouTube ads on the TV and remove the 16 s mid-roll stall; compare
  five independent reviews of the whole approach.
- Done: `Mitm.java` now answers a known ad SABR session with `403` instead of a
  140 B `200`, and flips `adThrottled` to `true` in stripped player JSON. Dex
  `fafb44da...` deployed; docs updated with the numbers.
- Verified: pre-roll `kJQP7kiw5Fk` ad request `20:36:07.417` -> content UMP
  `08.246` (0.83 s), `state=PLAYING(3)`; mid-roll `fJ9rUzIMcZQ&t=240` content
  UMP at `20:37:07.310` before the ad request, `403` at `08.140`, playback
  uninterrupted (`position=241672`); control `aqz-KE-bpKQ&t=300` had no ad
  request and played (`position=302609`). All three videos were new; each run
  used a different video. Dex hash on the TV matches the local build. Commit
  `89b9680` pushed.
- Next: none blocking. SmartTube remains the fallback if the official app is not
  required; the remaining cold-start black is app start + seek, not ad
  negotiation.
