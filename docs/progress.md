# Progress — Fulltech TV (tv-fullteck)

## Plan

- [x] `plan.md` written: five-agent bug-fix sweep, disjoint file sets
- [x] `progress.md` created (this file)
- [x] Agent A — backup pipeline scripts (agent stalled; parent finished)
- [x] Agent B — device-state scripts
- [x] Agent C — `Mitm.java` proxy
- [x] Agent D — TV apps (Java + build scripts)
- [x] Agent E — documentation consistency
- [x] Review all reports, reconcile overlaps
- [ ] Central verification (PS parser done, javac done, image hash done)
- [x] Commit by group and push (`de4b240`)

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
