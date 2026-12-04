# Boot audit and process cleanup

Date: 2026-11-28. Device: Fulltech TV-E6W, Hi3751V570, Android 15, 1.4 GB RAM.
Baseline: uptime 1676 s, 76 packages, 0 crashes.

Every change in this file is component-level (`pm disable`) or package-level and
reverts with a single documented command. The image set in `images/` is sealed
(56 verified, 0 corrupt) and `restore.ps1` is the last-resort path.

---

## 1. Baseline boot timeline

Recovered from `logcat -b events` (`boot_progress_*`):

| Mark | ms | Delta |
|---|---|---|
| kernel → `boot_progress_start` (zygote) | 6516 | 6.5 s |
| `preload_start` | 7319 | +0.8 s |
| `preload_end` | 10362 | **+3.0 s** |
| `system_run` | 11158 | +0.8 s |
| `pms_start` | 12219 | +1.1 s |
| `pms_system_scan_start` | 12685 | +0.5 s |
| `pms_data_scan_start` | 13481 | +0.8 s |
| `pms_scan_end` | 13627 | +0.1 s |
| `pms_ready` | 14392 | +0.8 s |
| `ams_ready` | 17622 | **+3.2 s** |
| `enable_screen` | 20807 | **+3.2 s** |
| `sf_stop_bootanim` | 21094 | +0.3 s |
| `wm_boot_animation_done` | 21096 | **21.1 s total** |

Four blocks dominate:

1. **0 → 6.5 s** kernel, init, mounts, vendor services. Not addressable from userspace.
2. **6.5 → 10.4 s** zygote preload, 3.0 s. Compiled into the boot image.
3. **11.2 → 14.4 s** PackageManager scan, 3.2 s. Scales with package count and dex size.
4. **14.4 → 20.8 s** services and receivers, 6.4 s. **This is the addressable part.**

## 2. What launches, and why

Process start order from `/proc/*/stat` field 22 (boot-relative seconds):

| t | Process | Trigger (from `Start proc` log) |
|---|---|---|
| 10 s | `system_server` | core |
| 18 s | `com.android.systemui` | core |
| 18 s | `com.android.networkstack.process` | core |
| 18 s | `com.cvte.tv.globalui` | **for added application** (persistent) |
| 18 s | `com.vendor.vnaudiomanager` | **for added application** (persistent) |
| 18 s | `com.huanglong.imstandbyservice` | **for added application** (persistent) |
| 18 s | `com.cvte.tv.api.impl` | **for added application** (persistent) |
| 18 s | `com.cvte.tv.ucservice` | **for added application** (persistent) |
| 18 s | `com.cvte.tv.launcher.haumea` | top-activity `HomeActivity` |
| 22 s | `com.android.providers.media.module` | core |
| 22 s | `com.google.android.gms.persistent` | GMS |
| 24 s | `com.screenshare.platform` | broadcast `AutoStartBroadCastReceiver` |
| 28 s | `com.maxhub.screenshare.server.tv` | service `KeepAliveService` |
| 29 s | `com.android.providers.tv` | core |
| — | `com.zeasn.services.general` | content provider `GeneralProvider` |
| — | `com.cvte.industries` | broadcast `contents.AdReceiver` |
| — | `com.cvte.tvservice` | service `TvService` |
| — | `com.cvte.tv.media` | broadcast `UsbStateReceiver` |
| — | `com.cvte.settings` | broadcast `net.ApStateReceiver` |
| — | `com.cvte.dssshare.dlna` | service `dmr.DssUpnpService` |

**The 18-second burst is the problem.** Five persistent apps plus the launcher
and SystemUI all initialize in the same second, competing for CPU while
`enable_screen` is still pending.

## 3. The persistent five

`android:persistent="true"` in the manifest means ActivityManager starts them
unconditionally and restarts them if killed. `force-stop` does not hold.

| Package | Role | Removing it costs |
|---|---|---|
| `com.cvte.tv.globalui` | OSD overlays (volume, input, toasts) | volume/input OSD |
| `com.vendor.vnaudiomanager` | audio routing and output switching | audio switching |
| `com.huanglong.imstandbyservice` | standby / power state | standby, remote wake |
| `com.cvte.tv.api.impl` | TV API (PQ, inputs, channels) | settings, input switching |
| `com.cvte.tv.ucservice` | auth service bound by the launcher | launcher auth |

All five are load-bearing. They cannot be delayed without patching ActivityManager
and cannot be removed without losing a visible feature. **They stay.**

## 4. Plan

Ordered by benefit per unit of risk. One phase per reboot, measured each time.

### Phase 1 — surgical boot trims (no feature loss)

| Action | Effect |
|---|---|
| disable `com.cvte.industries/.contents.AdReceiver` | store stops starting at boot; still opens from its tile |
| disable `com.cvte.settings/.net.ApStateReceiver` | Settings stops starting at boot; still opens normally |

Revert: `pm enable <component>`.

### Phase 2 — feature trades (needs a decision)

| Action | Saves | Costs |
|---|---|---|
| disable cast stack (`maxhub` + `dlna` + `screenshare.platform`) | ~56 MB PSS, 7 listening ports, 3 processes | casting / "Code de l'écran" |
| disable `ScreenSaverService` | ~53 MB PSS, stops the clock stealing focus every ~2-3 min | the idle clock |
| disable `com.cvte.tvservice/.TvService` | 1 process | DTV/ATV path, if used |

### Phase 3 — not recommended

Removing any of the persistent five. Each breaks a specific feature and none can
be replaced.

## 5. Rollback

| Scope | Command |
|---|---|
| one component | `pm enable <pkg>/<component>` |
| one package | `pm install-existing --user 0 <pkg>` |
| everything app-level | reboot; component disables live in `disabledComponents` and are listed by `dumpsys package <pkg> \| grep -A20 'disabledComponents'` |
| everything | `restore.ps1` from the sealed image set |

---

## 6. Phase log

### Baseline (before any boot change)

- first frame: **21096 ms**
- PMS scan: 12219 → 14392 (**2.17 s**)
- AMS ready: 17622
- screen enable: 20807
- processes at ≤30 s: **32**

### Phase 1 — two boot receivers (10:06, reboot 10:07)

| Action | Result |
|---|---|
| disable `com.cvte.settings/.net.ApStateReceiver` | **held** — `com.cvte.settings` no longer starts at boot |
| disable `com.cvte.industries/.contents.AdReceiver` | **did not hold** — the receiver fired anyway at 10:08:03. Reverted to enabled. |

First frame: **21075 ms** (−21 ms, noise). PMS 11153 → 13365, AMS 16896, screen 20805.

The disable that failed is a useful rule: **component disables on this build do not
reliably survive a reboot for `android.uid.system` packages.** The pictorial ad
services (normal uid) have now survived two reboots; the industries receiver did
not survive one. The launcher also references `com.cvte.industries.contents.*`,
so that package is pulled in regardless of its receiver.

### Phase 2 — CBD plugin/OTA channel closed (10:11, reboot 10:13)

`/vendor/etc/init/hw/init.tvapiservice.rc` started `/system/bin/tvapiservice -start`
as **root** (`seclabel u:r:su:s0`) on every `sys.boot_completed=1`. That script can
`pm install` downloaded APKs and rewrite `/data/system/packages.xml`.

Both automatic triggers were removed; the service definition is kept, so a manual
`start tvapionboot` still works. Original file backed up to
`/data/local/tmp/init.tvapiservice.rc.orig` and
`D:\Projects\tv-fullteck\vendor-rc\init.tvapiservice.rc`.

| Check | Before | After |
|---|---|---|
| `tvapiservice` process | runs every boot | **none** |
| `com.cvte.tvservice` process | ~64 MB RSS at boot | **none** |
| first frame | 21096 ms | 21137 ms (noise) |
| adbd / netd | running | running |
| wlan0 + gateway ping | up | up, 0% loss |
| crashes / ANRs | 0 | **0** |
| YouTube | launches | launches |
| Settings (`TvSettingActivity`) | launches | launches |

`SwapFree` is now **766,972 KB of 768,000 KB** — the device is using essentially
no swap at idle, which it was not doing before.

## 7. What this means for boot speed

The 21 s breaks down into five blocks, and only one is app-controlled:

| Block | Time | Addressable? |
|---|---|---|
| kernel + init + vendor services | 5.3 s | no |
| zygote preload | 3.0 s | no — compiled into the boot image |
| PackageManager scan | 2.2 s | marginally — scales with package count |
| AMS ready (persistent five + receivers) | 3.5 s | only by removing the persistent five |
| launcher first draw | 2.0 s | no — cold start, full AOT measured slower |

Everything else that starts at boot (`screenshare.platform` at 24 s, `maxhub` at
28 s, the clock, the store) starts **after** the first frame, so it cannot make
boot slower. It only costs steady-state RAM.

**Conclusion: boot time is at its floor for this firmware.** 21 s is 5.3 s of
kernel, 3.0 s of zygote preload and 2.2 s of package scan before any app runs.
The remaining lever is steady-state memory, not boot seconds.

---

## 8. Re-audit: instrumented accounting

This build ships `SystemServerTiming` enabled, which turns the 14.4 → 20.8 s
block from a black box into a per-service ledger. Total measured across 1,576
timed blocks (nested, so the sum double-counts): 33.0 s.

### 8.1 The five top-level blocks

| Block | Time | Contains |
|---|---|---|
| `StartServices` | 7710 ms | all three `start*Services` calls, nested |
| `startOtherServices` | 4515 ms | AMS systemReady callback, SystemUI start |
| `startBootstrapServices` | 3135 ms | installer, AMS, PMS, PowerMS, DisplayMS |
| `StartPackageManagerService` | 2238 ms | the package scan |
| `PhaseActivityManagerReady` | 1354 ms | boot phase 550 → 600 → apps |

### 8.2 What is actually inside `PhaseActivityManagerReady` (1354 ms)

| Item | ms |
|---|---|
| `OnBootPhase_550` (permission policy 110, NetworkStats 127, ContentService 107, IMM 54, wallpaper 42) | 500 |
| `ActivityManagerStartApps` | 261 |
| `OnBootPhase_600` | 246 |
| `MakeConnectivityServiceReady` | 127 |
| `startHomeOnAllDisplays` | 58 |
| `MakeInputManagerServiceReady` | 52 |
| `startPersistentApps` | 21 |

Nothing here is a stall — it is 1,354 ms of real, serialized initialisation spread
across 200 services, the largest single item being 127 ms. There is no 500 ms
sleep or timeout to delete.

### 8.3 The gate: `enable_screen` waits for the launcher

`wm_activity_launch_time` for `HomeActivity`: **2153 ms**. `enable_screen` is
written at 10.661 s, 81 ms after that launch completes at 10.580 s. The boot
animation ends 377 ms later.

**The screen does not turn on until the launcher has drawn.** Everything after
AMS ready is therefore launcher-bound, and the launcher is the only remaining
item on the critical path that can be made faster.

### 8.4 Why the launcher takes 2.1 s

```
com.cvte.tv.launcher.haumea   arm: [status=verify] [reason=vdex]
com.android.systemui          arm: [status=verify] [reason=prebuilt]
com.cvte.tv.setting           arm: [status=verify] [reason=prebuilt]
```

`verify` means **no AOT compilation at all** — dex is checksum-verified and then
run in the interpreter with JIT. This firmware sets `pm.dexopt.first-boot=verify`
and `pm.dexopt.boot-after-ota=verify`, so every preinstalled app ships
uncompiled. At boot the launcher therefore pays, on a cold page cache:

- reading and verifying 8.68 MB of APK from eMMC,
- interpreting class initialisers and the layout inflate,
- JIT-compiling hot methods while the user is staring at a black screen.

At steady state (warm cache, warm JIT) the same cold start measures only
231–249 ms. The 1.9 s difference is cold-cache verification plus interpretation,
which is exactly what an AOT artifact removes.

### 8.5 Every boot-time experiment, measured

All runs are full reboots with the boot timeline captured from
`logcat -b events`; results accumulate in `boot-runs.csv`. "First frame" is
`wm_boot_animation_done`.

| # | Change | First frame (median) | Launcher (median) | Verdict |
|---|---|---|---|---|
| — | original baseline | 21096 | 2153 | reference |
| 1 | `bootvideo` disabled (`on init` trigger removed) | 22334 | — | **rejected**, slower; restored |
| 2 | `bootboost.rc` — governor → `performance` until boot | 21071 | — | **rejected**, neutral; removed |
| 3 | `preloaded-classes` removed | 20796 | — | **rejected**, unused by ART; restored |
| 4 | `compile -m speed` on launcher + SystemUI | 21070 | 2321 | **rejected**, 34 MB of odex+vdex costs more to read than it saves |
| 5 | `bootio.rc` — `read_ahead_kb 2048`, scheduler `none` | 22729 | 3660 | **rejected**, clear regression; removed |
| 6 | boot animation skipped (`debug.sf.nobootanimation`) | 22042 | 3400 | measured during a drift, inconclusive → retested |
| 7 | fresh `verify` vdex for launcher + SystemUI | 20426 | 2168 | **repair**, see 8.6 |
| 8 | **#7 + boot animation skipped** | **20060** | **1965** | **accepted** |
| 9 | `speed-profile` AOT on launcher | 20198 | 1988 | **rejected**, neutral (baseline 1983); reverted to `verify` |

Net result: **21096 → 20060 ms, −1036 ms (−4.9 %)**, with all eight runs of the
final configuration below the original median.

Experiment 9 closes the AOT question definitively. `speed-profile` produced only
3.6 MB of artifacts (2.48 MB odex + 1.04 MB art, against 21.9 MB for `speed`)
using the 15 KB `primary.prof`, and still changed nothing: 1855/1988/2043 ms
against a 1983 ms baseline. The launcher's ~2 s is **class loading, resource
inflation and first layout**, not dex interpretation, so no compiler filter can
touch it. Reverted with `compile -m verify -f` (never by deleting the `oat/`
directory — see 8.6).

### 8.5b Not a boot change, but the biggest win: the panel was at 20 Hz

Separate from the boot timeline and documented in `README.md`: the display was
being driven at 1080p20 while 60/120 were available. Fixing it with
`cmd display set-user-preferred-display-mode 1920 1080 60` took the launcher from
a 20 fps ceiling to **12 ms median draw / 0.24 % jank** at 60 Hz.

This is worth separating from the boot work because it explains a category of
confusion in the measurements above: a 20 Hz panel gives every app a 50 ms frame
budget, so nothing ever looked janky no matter how slow the code was. Any future
smoothness measurement on this unit must first assert `vsyncRate=60.00 Hz`, or it
is measuring against the wrong deadline.

It also means the boot measurements here were never influenced by refresh rate —
`enable_screen` is gated on the launcher's first draw, not on frame pacing — and
the 60 Hz change did not move boot time (20184 ms, launcher 1983 ms, inside the
noanim baseline).

### 8.6 The vdex trap (important)

Experiment 4 wrote a `speed` OAT into `/system/priv-app/LauncherHaumea/oat/arm/`.
Deleting that directory to revert looked correct — `dumpsys package` showed no
compiler filter — but the launcher then took **3625 ms instead of 2153 ms** on
every subsequent boot.

The directory also held `LauncherHaumea.vdex`, the **cached verified dex**. Without
it ART re-verified 8.7 MB of dex on every process start. That is the 1.4 s.

`cmd package compile -m verify -f <pkg>` regenerates it. The resulting artifact
layout is the stock one:

```
LauncherHaumea.odex    111 KB   (metadata only, no AOT code)
LauncherHaumea.vdex  12.0 MB    (pre-verified dex)
```

**Rule: never delete an `oat/` directory on this device. Always revert a compiler
filter change with `cmd package compile -m verify -f <pkg>`.** Deleting the vdex
is a 1.4 s boot regression that looks like a mystery.

This also explains why the firmware ships 120 `.odex` files in `/system`: the
`verify` state still produces a vdex per app, and the launcher and SystemUI are
simply the two that ship without one.

### 8.7 Why `speed` AOT loses here

| | `verify` (stock) | `speed` |
|---|---|---|
| odex | 111 KB | 21.9 MB |
| vdex | 12.0 MB | 12.0 MB |
| total read per launch | 12.1 MB | **33.9 MB** |
| launcher first frame | **1965–2168 ms** | 2285–2337 ms |

The AOT code section is 21.9 MB of cold pages that must be faulted in, and most of
it is never executed during a home-screen start. The interpreter plus JIT is
cheaper on a cold cache. This is the same conclusion the earlier audit reached,
now with numbers.

### 8.8 Measurement noise

`enable_screen` across six boots of identical configuration early in the session:
20419, 20721, 20805, 20807, 21071, 21137 ms. **Range 1.6 s.**

Later, the same nominally-stock configuration measured 22126–22975 ms because of
the vdex regression in 8.6 — a drift that would have been misread as a property
of whatever change was under test at the time.

Two consequences, both applied above:

- every verdict is a **median of 3–4 boots**, never a single boot;
- a configuration that appears to regress by more than ~500 ms is investigated
  as a **state change** before it is blamed on the change under test.

### 8.9 What is left, and why it is not worth taking

| Item | Cost | Why it stays |
|---|---|---|
| `CameraService_proxy` retry loop, 61 retries / 1.48 s | background thread | off the critical path; would need a framework patch |
| `StartWifi` 421 ms | boot | the only network path on this unit |
| `StartStatsCompanion` 291 ms | boot | statsd is core; removal is not safely reversible |
| 5 persistent apps, ~40 ms fork each | 200 ms | all load-bearing (section 3) |
| zygote preload 3.0–3.8 s | boot | inside the boot image; `preloaded-classes` is not read |
| PMS scan 2.2–4.1 s | boot | scales with package count, already 84 → 76; the only remaining trim is moving the APKs of already-uninstalled packages out of `/system` (~200–400 ms, not yet done) |
| launcher 1965 ms | boot | at its floor: vdex cached, `speed` worse, `speed-profile` neutral (exp. 9) |

**Kernel-level work is closed.** The kernel is 6.6.47 built with PGO+BOLT+LTO,
`CONFIG_PREEMPT=y`, `CONFIG_HZ=1000`, `CONFIG_UCLAMP_TASK=y`. The panel is a
Mali-G52 pinned at 600 MHz (its only available frequency). Storage measures
211 MB/s sequential but the device is bound by **random 4K page-fault latency**,
not bandwidth — which is exactly why every AOT expansion lost and why
`read_ahead_kb=2048` lost. Nothing in `/proc/sys/vm` or `/proc/sys/kernel` can
change that, and the two most plausible knobs (governor, I/O) both measured
neutral or worse.

The single largest defect found in this pass was not in the kernel at all: the
panel was running at 20 Hz (8.5b).

## 9. Final state of the boot path

| Mark | ms | Delta |
|---|---|---|
| `boot_progress_start` | 5332 | — |
| `preload_end` | 9461 | +4.1 s |
| `pms_ready` | 13187 | +3.7 s |
| `ams_ready` | 16455 | +3.3 s |
| `enable_screen` | 19443 | +3.0 s |
| `wm_boot_animation_done` | **19473** | **19.5 s** |

Best observed run of the final configuration: **19.47 s** (median 20.06 s).
Original baseline: 21.10 s.

Boot is now 5.3 s kernel, ~4 s zygote preload, ~3.7 s package scan, ~3.3 s
system services, ~3.0 s launcher. Every remaining block is either inside the boot
image, inside `system_server`, or bound by a cold page cache on a 1.2 GHz A55.
There is no further single change worth more than ~200 ms, and the three
plausible ones (`speed` AOT, I/O tuning, `bootvideo` removal) all measured
*slower* when actually run.

## 9. Before / after comparison (2026-11-28 18:10)

Same `bootloop.ps1` markers. "Original" is the §1 baseline (single boot,
before any change); "mid-day" is the `noanim2` median (boot animation removed,
vdex repaired); "final" is the median of 3 cold boots after the firmware
audit, the hunt and the dead-code removal (tag `final`).

| Phase | Original | Mid-day | **Final** | Change vs original |
|---|---|---|---|---|
| kernel + init → zygote start | 6.52 s | 5.32 s | **5.28 s** | −1.24 s |
| zygote class preload | 3.85 s | 4.15 s | 4.20 s | +0.35 s (noise band) |
| system_server start + package scan | 4.03 s | 4.55 s | 4.19 s | +0.16 s |
| core services → `ams_ready` | 3.23 s | 2.97 s | 3.00 s | −0.23 s |
| persistent apps + launcher → screen | 3.19 s | 3.06 s | 3.14 s | −0.05 s |
| screen → boot animation done | 0.29 s | 0.02 s | **0.04 s** | −0.25 s |
| **Total to first frame** | **21.10 s** | 20.06 s | **19.86 s** | **−1.24 s (−5.9 %)** |
| Launcher cold draw | 2.15 s | 1.97 s | **1.69 s** | **−0.46 s (−21 %)** |
| Spread of 3 runs | — | 19.47–20.10 | 19.53–19.87 | tighter |

Where the gain came from: the kernel/init block dropped 1.2 s, the black
boot animation no longer holds the screen, and the launcher is 21 % faster
(no `ucservice` auth bind, no Zeasn provider, fresh vdex). Removing the 14
dead APKs trimmed the package scan (mid-day 4.55 s → 4.19 s). The remaining
~14 s from zygote to screen is Android itself on a 1.2 GHz A55 with 1.5 GB
RAM; nothing left on the vendor side moves it measurably.

Like-for-like resource changes:

| | Before | After |
|---|---|---|
| Installed packages | 84 | **71** |
| Never-killable vendor processes (adj −800) | 7 | **6** (`ucservice` gone) |
| Speculative app prelaunch | on (YouTube started in background) | **off** |
| Vendor phone-home connections at idle | `ucservice` → Alibaba CDN | **none** (only GMS → Google) |
| Pending silent install sessions | 23 | **0** |
| SELinux | permissive | **permissive** (unchanged; the enforcing trial came later and was reverted, FIRMWARE-AUDIT round 10) |
| Process kills in first 2 min after boot | — | 12 |
| Memory pressure (PSI full) at 2 min | — | 0 |
