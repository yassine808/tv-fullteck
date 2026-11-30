# Deep audit — what abuses resources, what does nothing

Date: 2026-11-28. Device: Fulltech TV-E6W, Hi3751V570, Android 15, 1.4 GB RAM.

Method: live dumps pulled from the running TV, not manifest guesses.

| Dump | What it answers |
|---|---|
| `dumpsys package` (21,516 lines) | every component of every package |
| `dumpsys cpuinfo` | CPU share per process |
| `dumpsys meminfo` | PSS per process (fairer than RSS) |
| `dumpsys alarm` | who schedules wake-ups |
| `dumpsys power` | who holds the device awake |
| `dumpsys jobscheduler` | who runs background jobs |
| `dumpsys activity services` | who binds to whom |
| `dumpsys deviceidle whitelist` | who is exempt from Doze |
| `ps`, `/proc/*/stat`, `/proc/*/task` | threads and accumulated CPU |
| `logcat` | kill churn |

---

## 1. Packages that do nothing

76 packages installed. 13 have **zero** declared components:

| Package | What it actually is | Removable? |
|---|---|---|
| `com.android.providers.settings` | Settings provider — core | **No** |
| `com.android.modulemetadata` | APEX module metadata | **No** |
| `com.android.server.deviceconfig.resources` | resource package | **No** |
| `com.android.appsearch.apk` | AppSearch APEX | **No** |
| `com.android.sharedstoragebackup` | legacy backup agent | technically yes, zero gain |
| `com.android.proxyhandler` | network proxy handler | **No** |
| `com.android.frameworkres.overlay` | RRO overlay | **No** |
| `android.auto_generated_characteristics_rro` | RRO overlay | **No** |
| `com.android.companiondevicemanager.auto_generated_characteristics_rro` | RRO overlay | **No** |
| `com.google.android.ext.shared` | shared GMS library | **No** (loaded by GMS) |
| `android.ext.shared` | shared library | **No** |
| `com.google.android.gms.location.history` | GMS stub | **No** (GMS may bind) |
| `com.huanglong.imdfpservice` | framework-linked, logs on every activity resume | **No** |

Zero components is not the same as useless: RRO overlays, shared libraries and
providers are loaded by other processes without declaring components.

**Verdict: no package left that is genuinely inert.** The seven inert ones were
already removed (`feedback`, `license.at`, `CleanupStub`, `cameraextensions`,
`contactkeys`, `apps.restore`, `tv.steward`).

## 2. Packages that abuse CPU

CPU is not dominated by apps. The top consumers over a 2-minute window:

| Process | CPU | Character |
|---|---|---|
| `android.hardware.audio.service` | 4.9% | HAL, 4.5% kernel |
| `system_server` | 3.1% | core |
| `com.cvte.tv.api.impl` | 2.4% | vendor |
| `com.vendor.vnaudiomanager` | 2.2% | vendor |
| `com.screenshare.platform` | 2.2% | vendor |
| `vendor...hwtvmw@1.0-service` | 2.1% | HAL |
| `com.huanglong.imstandbyservice` | 2.1% | vendor |
| `com.cvte.tv.ucservice` | 2.1% | vendor |
| `com.cvte.industries` | 2.1% | vendor |
| `com.cvte.tv.globalui` | 1.9% | vendor |
| `com.cvte.dssshare.dlna` | 1.2% | vendor |
| `com.google.android.gms.persistent` | 0.7% | Google |

Total system CPU: **4.4%** — the load average of ~10 comes from kernel threads
in D-state, not from these processes.

### The load average is a lie

`/proc/loadavg` reads 12.29 while the CPU is 95% idle. Nine HiSilicon threads sit
in `D` permanently, waiting on hardware events, and Linux counts uninterruptible
sleep as load:

```text
mntn_thread  bbox_main  klad_monitor  HDMIRX main task  CEC main task
disp_dfx_thread  SOCT_VFMW_FC  xthermal_task  temperature_control
```

They consume no measurable CPU. The honest metric is PSI, which reports
`cpu some avg10 = 5.8%` — i.e. ~94% of the time nothing is waiting for a core.
**Ignore load average on this SoC.**

### The shared poll thread

Seven unrelated vendor processes each carry a thread literally named
`re-initialized>` that burns ~1–2% CPU in `nanosleep` loops:

```text
com.cvte.tv.globalui           utime  348  stime 1877
com.vendor.vnaudiomanager      utime  411  stime 2113
com.huanglong.imstandbyservice utime  312  stime 1877
com.cvte.tv.api.impl           utime  613  stime 2155
com.cvte.tv.ucservice          utime  414  stime 1878
com.screenshare.platform       utime  535  stime 2006
com.cvte.industries            utime  322  stime 1878
```

Measured over 10 s, each thread consumed 20–26 kernel ticks (2–2.6% of a core).
Combined ≈ **7–14% of one core**, permanently. The thread name does not exist in
any `/system/lib` or `/vendor/lib` library — it is app-local, so it comes from a
shared vendor SDK bundled into each APK.

No package can be removed to fix this: all seven are load-bearing
(`globalui` = OSD, `api.impl` = TV API, `ucservice` = launcher auth,
`screenshare.platform` = cast, `industries` = Stark store, `vnaudiomanager` =
audio routing, `imstandbyservice` = standby).

## 3. Packages that abuse memory

PSS per process (fair ranking; RSS overstates shared code):

| Process | PSS | Needed? |
|---|---|---|
| `com.google.android.youtube.tv` | 131.9 MB | yes |
| `system_server` | 102.2 MB | yes |
| `com.google.android.gms.persistent` | 54.5 MB | yes |
| `com.cvte.tv.pictorial` | 53.4 MB | screensaver |
| `com.cvte.tv.launcher.haumea` | 50.1 MB | yes |
| `com.android.systemui` | 31.5 MB | yes |
| `com.maxhub.screenshare.server.tv` | 24.0 MB | cast |
| `com.cvte.dssshare.dlna` | 20.2 MB | cast |
| `surfaceflinger` | 17.3 MB | yes |
| `com.cvte.tv.api.impl` | 17.2 MB | yes |
| `com.android.providers.media.module` | 17.1 MB | yes |
| `com.android.inputmethod.latin` | 16.6 MB | yes |
| `com.cvte.tv.globalui` | 15.5 MB | yes |
| `com.screenshare.platform` | 11.9 MB | cast |
| `com.android.networkstack.process` | 10.6 MB | yes |

The whole vendor stack is ~120 MB PSS. The cast stack alone is ~56 MB
(`maxhub` + `dlna` + `screenshare.platform`).

## 4. Kill churn — the real cost

42 process kills in 16.5 minutes of normal use (`~150/hour`):

| Killed | Times |
|---|---|
| `com.google.android.gms` | 8 |
| `com.android.inputmethod.latin` | 5 |
| `com.google.android.youtube.tv` | 4 |
| `com.google.android.gms.unstable` | 4 |
| `com.zeasn.services.general` | 3 |
| `com.cvte.tv.pictorial` | 3 |
| `com.android.permissioncontroller` | 3 |
| `com.google.process.gapps` | 2 |
| `com.android.vending` | 2 |
| `com.android.keychain` | 2 |
| Spotify / Stremio / YouTube Music / Settings / DLNA / media | 1 each |

`com.zeasn.services.general` is killed at **adj −800 (persistent)** — the system
is killing even persistent processes to reclaim memory. GMS and Play Store being
killed repeatedly is consistent with the earlier mystery of `com.android.vending`
landing in `DISABLED_USER`.

Not all kills are equal. Sorted by oom-adj:

| adj | Kills | Meaning |
|---|---|---|
| 905 / 915 / 925 / 900 | 45 | cached / empty — **routine trimming**, harmless |
| **−800** | **6** | **persistent (Zeasn)** — real pressure |
| 200 | 3 | perceptible |
| 0 | 2 | foreground — but both were `stop com.android.vending` from system, not memory |
| 700 / 100 | 2 | cached / visible |

So the honest reading: ~45 of 61 kills are the low-RAM trimmer doing its job on
empty processes, which is normal on a 1.4 GB device. The signal is the six
persistent-process kills — the system is short enough on memory to reap a
process it is not supposed to reap, and it comes straight back.

At idle the pressure is gone: `MemFree` 370 MB, `MemAvailable` 684 MB, memory
PSI `some=0.05%`, `full=0.02%`. The churn happens under load (YouTube + store +
screensaver), not at rest.

## 5. Who binds to whom

41 bound services. The cast stack is a closed triangle:

```text
com.maxhub.screenshare.server.tv
  binds 11 services in com.screenshare.platform
com.screenshare.platform
  binds com.cvte.dssshare.dlna/.dmr.DssUpnpService
  binds com.maxhub.screenshare.server.tv/.KeepAliveService
com.cvte.tv.launcher.haumea
  binds com.cvte.tv.ucservice/.TvAuthService
com.cvte.tv.globalui
  binds com.cvte.tv.api.impl/.TvApiService
```

All three cast packages must stay together; removing any one leaves dangling
bindings and a broken cast tile.

## 6. Reference scan

Dex scans of the launcher and Settings APKs:

| Package | Referenced by launcher | Referenced by Settings |
|---|---|---|
| `com.cvte.tv.media` | yes | yes |
| `com.cvte.tv.provision` | yes | yes |
| `com.cvte.tv.pictorial` (provider `com.cvte.tv.pictorial.provider`) | yes — album/picture-frame pickers | no |

The launcher queries `com.cvte.tv.pictorial.provider` for
`getAllAlbum` / `getAllPictureFrame` / `selectAlbum` / `selectPictureFrame`.
Removing the screensaver would leave those launcher settings pointing at a dead
provider, so it stays.

## 7. Boot cost

35 packages declare `BOOT_COMPLETED` (or `LOCKED_BOOT_COMPLETED` /
`MY_PACKAGE_REPLACED`) receivers. After the removals, the user-installed ones
are the four streaming apps:

- `com.google.android.apps.youtube.music`
- `com.spotify.tv.android`
- `com.stremio.one`
- `net.mbc.shahidTV`

All four are installed in `/data/app` — they are apps someone installed, not
vendor bloat. APK sizes: 26.1 MB, 19.6 MB, 22.3 MB, 32.1 MB (~100 MB). They wake
at boot and get killed for memory, but removing them would be deleting the
user's apps, not cleaning the system. **Left alone.**

## 8. Other checks that came back clean

- **Wakelocks:** `Wake Locks: size=0` — nothing holds the device awake.
- **Alarms:** only `system_server` (WriteBufferAlarm, NETWORK_STATS_POLL,
  TIME_TICK) and `networkstack` (DHCP). No vendor app schedules alarms.
- **Jobs:** 37 registered, sources are `android`, `networkstack`,
  `providers.settings`. No vendor app uses JobScheduler.
- **Doze whitelist:** 5 entries, all standard (`downloads`, `vending`, `gms`,
  `proxyhandler`, `shell`).
- **Accessibility:** `enabled_accessibility_services=null` — the Zeasn
  accessibility connector in the screensaver is not enabled.
- **Bluetooth:** off; input devices are `HL_keyboard` / `HL mouse` / `Keypad`
  (IR/2.4G remote), so `com.cvte.tv.bluetoothguide` never runs.

## 9. The screensaver is a foreground service, not a dream

The clock is not Android's dream/screensaver framework. `dumpsys dreams` reports
`mDreamsEnabledSetting=false`, `mCurrentDream=null` — the framework path is off,
and `settings secure screensaver_enabled` is `0`. The clock still appears.

It comes from `com.cvte.tv.pictorial` itself:

```text
com.cvte.screensaver.service.ScreenSaverService   (foreground service)
        ↓ launches with FLAG_ACTIVITY_NEW_TASK|CLEAR_TOP
.module.clock.ClockSaverActivity
```

Evidence from logcat: the start arrives from uid 10022 (pictorial's own process)
in `FOREGROUND_SERVICE` state, is flagged `Background activity launch blocked!`,
and lands anyway. After LMK killed the process at 09:53:41, a new process
relaunched the clock at 09:55:40. `HOME` dismisses it and it stays dismissed —
it is not sticky, it is just re-asserted whenever the service runs.

Consequences:

- pictorial is an **updated system app**: `/system/app/Pictorial3` holds
  6.3.2.46-HOTFIX, while the running copy is 7.7.2 in `/data/app`, installed
  **2026-11-14 10:55** — two weeks before the OTA updater was renamed away.
- Both versions bundle the same ad stack (`com.seraphic`, `com.zeasn`,
  `com.google.android.gms.ads`). 7.7.2 only adds `libxcrash` crash reporting.
  **Reverting the update would remove no ads**, so it is not worth doing.
- Cost while the clock is up: ~53 MB PSS, and it is one of the processes LMK
  kills and restarts under load.

Keeping it is a deliberate trade: it is the only visible feature that costs
~53 MB at idle, and the launcher depends on its provider for the album and
picture-frame pickers, so it cannot simply be removed.

## 10. Remaining verdicts

| Package | Verdict | Why |
|---|---|---|
| `com.cvte.tv.pictorial` | **keep** | launcher queries its provider; removing breaks album/frame settings |
| `com.maxhub.screenshare.server.tv` | **keep** | cast tile; also a Chromecast receiver (8008/8009) |
| `com.cvte.dssshare.dlna` | **keep** | bound by `screenshare.platform` |
| `com.screenshare.platform` | **keep** | cast core + boot state enforcer |
| `com.zeasn.services.general` | **keep** | provider layer; disabling it produced provider errors |
| `com.cvte.industries` | **keep** | Stark store messenger |
| `com.cvte.tv.bluetoothguide` | **keep** | 6.9 MB in `/vendor`, never starts (BT off, IR remote), but `apiimpl`, `maxhub` and `globalui` all reference it for the pairing screen. Zero runtime cost, so removal buys nothing |
| `com.huanglong.miracast` | **keep** | no package-name references, but the string `miracast` is compiled into `apiimpl` and `maxhub` — it is reachable by intent. 9 MB that never runs; removing risks the cast path for no gain |
| `com.google.android.onetimeinitializer` | **keep** | one-shot, no runtime cost |
| `com.google.android.partnersetup` | **keep** | Google partner provisioning |
| `com.cvte.tv.media` / `provision` | **keep** | referenced by launcher and Settings |
| 4 streaming apps | **user decision** | ~100 MB, boot receivers, killed for memory |

## Conclusion

There is no remaining package that is pure dead weight. The measurable costs
that remain are architectural:

1. A vendor SDK poll thread in 7 processes: ~7–14% of one core, always on.
2. The cast stack: ~56 MB PSS, 7 listening TCP ports, 13 bound services.
3. The screensaver: ~53 MB PSS while visible, killed and restarted under load.
4. Memory churn under load: ~150 kills/hour, including GMS and Play Store.

Items 1–3 cannot be removed without losing a visible feature. Item 4 improves
only by freeing memory, which means dropping one of items 2–3 or the user's own
apps. Nothing here justifies a removal.

## What this audit changed

Two candidates were tested and rejected, one lever was tested and found empty:

| Candidate | Test | Result |
|---|---|---|
| revert pictorial to system 6.3.2.46 | scanned both APKs | **rejected** — identical ad SDKs in both, update only adds `libxcrash` |
| remove `com.huanglong.miracast` | string scan of every vendor APK | **rejected** — `miracast` compiled into `apiimpl` + `maxhub` |
| remove the 4 streaming apps | `pm path` | **rejected** — all in `/data/app`, they are user apps |

The only durable wins left are not package removals: the `re-initialized>` poll
thread and the cast stack are vendor architecture, and the screensaver is a
deliberate feature.

**Recommendation: stop removing packages.** The system is at 76 packages with
zero crashes, zero ANRs, no wakelocks, no app alarms, no app jobs, and ~713 MB
`MemAvailable` at idle. Further removals would cost features for no measurable
gain.
