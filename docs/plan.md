# Plan — bug-fix sweep, benchmarks, and safe remote changes

Last updated: 2026-11-30.

Two workstreams:

1. **Bug sweep** (running): five agents on disjoint file sets, consolidated and
   verified by the parent session.
2. **Performance lab** (next): a `bench\` folder of CSV-driven tests, a 4K/highest-Hz
   display target, and a safe procedure for changing the TV remotely.

Constraints (from `AGENTS.md`):

- The TV is not touched unless a change is explicitly approved. Reads only until then.
- `images\` is the sealed restore point. No edit, move, delete or hash change.
- Every device change ships with its exact revert, and is measured, not asserted.

---

## 1. Bug sweep

| # | Agent | Files (only these) | Verification |
|---|---|---|---|
| A | Backup pipeline | `backup.ps1`, `restore.ps1`, `verify.ps1`, `watch.ps1`, `progress.ps1`, `bootloop.ps1` | PowerShell parser, 0 errors |
| B | Device-state scripts | `yt-adblock.ps1`, `cleanup-pass2.ps1`, `home-projectivy.ps1`, `yt-inspect\device\*.sh` | parser; `sh -n` |
| C | On-device proxy | `yt-inspect\proxy\src\Mitm.java` | `javac --release 8` + filter harness |
| D | TV apps | `homebridge\`, `tv-hdmi-tiles\`, `tv-sources-app\`, `launcher\` | `javac --release 8`, parser |
| E | Docs | `README.md`, `AGENTS.md`, audits, ad-block doc, story | paths/serials cross-checked |

Status: all five areas done. C, D and E committed in `8c1f3ac`; B in the
script-fix commit; A's files were taken over by the parent after the agent
stalled. All nine edited `.ps1` files parse clean.

Known defects being fixed:

- Scripts hardcoded a stale serial: the TV had moved to `192.168.1.45:5555`
  (DHCP), all defaults updated, `AGENTS.md` now says to check `adb devices`.
- Docs pointing at the old folder `D:\projects\tv-backup\`.
- `launcher\build.ps1` building from a `%TEMP%` copy instead of the repo.
- `cleanup-pass2.ps1` cp1252/UTF-8 mojibake.
- Toolchain paths that do not exist on this machine (`C:\Tools`,
  `C:\Program Files\Eclipse Adoptium\...`).

---

## 2. Benchmarks — `bench\`

Goal: make the TV faster and smoother with numbers, not opinions. Every test
writes one row per run; results are analysed as medians, never single runs.

```
bench\
  README.md          # how to run, what each test proves, CSV schema
  results.csv        # append-only, header only until the first run
  run-bench.ps1      # (later) runs the suite over adb, appends rows
  report.ps1         # (later) median + delta table, no device writes
```

CSV schema (one row per measurement):

```
date,tag,test,metric,value,unit,condition,notes
```

Minimum suite, in order of value:

| Test | Metric | How |
|---|---|---|
| Boot | `boot_ms`, `boot_slice_*` | `logcat -b events` + `bootloop.ps1`, median of 3 |
| Launcher cold start | `launch_ms` | `am start -W` x5, median |
| YouTube start | `launch_ms`, `first_frame_ms` | `am start -W`, `dumpsys gfxinfo` |
| Jank | `jank_pct`, `p95_frame_ms` | `dumpsys gfxinfo <pkg> reset` + scroll script |
| Display mode | `wxh`, `hz` | `dumpsys display`, one row per configuration |
| Memory | `mem_available_mb` | `dumpsys meminfo`, idle |
| Thermals | `temp_c` | `dumpsys thermalservice` |

Rules: same TV state before each run (idle 60 s, same app, same clip), name the
`tag` after the change, keep the raw pair (before/after) in `notes`.

Display target:

1. Enumerate real modes first: `dumpsys display` → `mSupportedModes`.
2. Set 3840x2160 at the highest refresh the panel lists
   (`cmd display set-user-preferred-display-mode 3840 2160 <hz>`).
3. ~~If the panel has no 4K mode~~ **Measured 2026-11-30: there is no 4K mode.**
   `mSupportedModes` for display 0 lists only 1280x720 and 1920x1080, each at
   20/30/60/120 Hz. Highest real configuration is 1920x1080 @ 120, applied.
4. One row in `results.csv` per configuration, with the measured `vsyncRate`.

Note: `ignore_app_preferred_refresh_rate_request=true` on this build, so the panel
mode is a user preference, not an app choice.

---

## 3. Safe remote changes on the TV

Order of operations for any change (each step is a gate):

1. **Read first.** `adb devices` (right serial), `getprop sys.boot_completed`,
   capture the before-state into `audit-*/` or `bench\`.
2. **Stage in `/data/local/tmp/`.** Hash on the PC and on the device; only move
   into place after both hashes match.
3. **Least destructive mechanism first:** user preference → `pm uninstall --user 0`
   → `pm disable --user 0` (state 2) → APK rename → file edit → `dd`.
4. **One change at a time.** No bundles; each change gets its own `### Revert`
   block in `README.md` and a `.orig` copy in `vendor-rc\` when a system file moves.
5. **Verify on device**, quote the output: `sys.boot_completed=1`,
   `topResumedActivity`, `dumpsys` line, or a hash read back.
6. **Survive reboot** if it is meant to. Then run `verify.ps1` if anything under
   `images\` was involved.
7. **Measure.** Three runs, median, row into `bench\results.csv`. A regression is
   reverted, not explained.

Never, per the documented incidents: blanket HTTPS redirect, vendor `HOME` /
`COMMON_HOME` disable, `oat/` deletion, `speed` AOT on this eMMC, or `dd` onto a
mounted Class B partition. Keep the direct-cable recovery path available.

---

## Status

- [x] Plan written
- [x] `progress.md` created
- [x] Agents C, D, E finished, reports reviewed
- [x] `bench\` scaffold committed (`97e5ad2`)
- [x] Central javac verification: Mitm + 4 app trees, exit 0
- [x] Agent B finished: 4 files
- [x] Agent A stopped; its six scripts finished by the parent
- [x] PowerShell parser pass on all nine edited scripts
- [x] `verify.ps1` image hash pass: 56 verified, 0 corrupt, 0 missing
- [x] TV mirrored on the PC with scrcpy 5.0.1 (`--no-audio`: the TV's audio encoder
      crashes and kills scrcpy)
- [x] Panel set to 1920x1080 @ 120 Hz; no 4K mode exists on this panel
- [x] Everything committed and pushed
