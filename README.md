# Fulltech TV-E6W — Full Backup Project

Restore point for a **Fulltech TV-E6W** (CVTE board `TPSK759S.PC822`, HiSilicon
`Hi3751V570`, Android 15), reachable over ADB at `192.168.1.22:5555`.

Goal: capture every readable byte of the device so any failure — bad setting,
failed flash, corrupted partition, bricked boot — can be walked back.

## Status: complete and verified

Taken 2026-11-27 between 18:41 and 19:47 over a direct Ethernet cable.

| Metric | Value |
|---|---|
| Images | **56** (52 partitions + raw disk head/tail + `mmcblk0boot0/1`) |
| Total size | **7.29 GB** raw, byte-exact |
| SHA-256 checks | 52 verified, **0 corrupt, 0 missing** (`verify.ps1`) |
| Disk coverage | **100.0 %** of `mmcblk0` — 52/52 partitions, no unpartitioned gaps |
| Portable seal | `meta\SHA256SUMS.txt` (standard `sha256sum -c` format, all 56 images) |
| Manifests | `manifest_critical.csv` (46), `manifest_system.csv` (5), `manifest_userdata.csv` (1), `manifest_raw.csv` (4) |
| System metadata | `meta\` — getprop, meminfo, cpuinfo, mounts, partitions, package list, settings global/secure/system, dumpsys window/activity/display, Wi-Fi + Bluetooth configs, accounts DBs |
| Throughput | 6.8 MB/s over direct LAN (vs 1.6 MB/s over Wi-Fi) |

The dump covers every partition on `mmcblk0`; nothing on the device was left
unread. `securestore` and `trustedcore` are included as read — see
[Known limitations](#known-limitations) for what the TEE will not expose.

---

## Device identity

| Field | Value |
|---|---|
| Model | `SMART_TV` (marketing: TV-E6W) |
| Board | `TPSK759S.PC822` |
| SoC | HiSilicon Hi3751V570, `armeabi-v7a` |
| Android | 15 / API 35 / `AP3A.240905.015.A2` |
| Build | `tv_hi3751v570-userdebug 15 AP3A.240905.015.A2 eng.builde.00000000.000000 dev-keys` |
| Storage | 7.28 GB eMMC (`mmcblk0`, 7634944 sectors) |
| RAM | 1.5 GB + 768 MB zram |
| Serial | `J25110522-0A00144` |
| Ethernet MAC | `E4:04:29:3C:B2:01` |
| Region | `MA` (Morocco), locale `fr-FR` |
| Firmware | `allupgrade_hisi570_an15_8G_1P5G_ref60.bin` |
| ADB over Wi-Fi | `192.168.1.22:5555` (2.4 GHz extender, ~1.6 MB/s) |
| ADB over LAN | `192.168.42.2:5555` (direct cable, ~6.8 MB/s) |

---

## Partition map

`mmcblk0` — 15,269,888 sectors × 512 B = 7.28 GiB (7,634,944 KiB).

The 52 partitions tile the disk exactly: **every sector belongs to a partition,
with no gaps between them** (verified against `/sys/class/block/mmcblk0p*/start`
and `size`). Capturing all 52 plus `boot0/1` therefore captures the entire device.

### There is no GPT on this disk

This is a HiSilicon `blkdevparts` layout, not a GUID partition table. The kernel
builds `mmcblk0p1..p52` from the command line:

```
blkdevparts=mmcblk0:1M(fastboot),1M(bootargs),...,16M(metadata),-(userdata)
```

So LBA 0 holds the bootloader header (`fe 70 00 ea`), not an `EFI PART`
signature, and the last 33 sectors are zeros rather than a secondary GPT. Both
regions are still captured for completeness as `disk_head_34sectors.img` and
`disk_tail_33sectors.img` — do not treat them as GPT backups, `sgdisk` will
reject them.

The authoritative map is `meta\partition_table.csv` (index, name, start LBA,
sectors, bytes, image, SHA-256) together with `meta\cmdline.txt`, which preserves
the `blkdevparts` string verbatim. That pair is what a restore needs; no GPT
reconstruction is involved.

| # | Name | Size | Role |
|---|---|---|---|
| p1 | fastboot | 1 MB | bootloader stub |
| p2–3 | bootargs / bak | 1 MB | kernel command line |
| p4–5 | sbl / bak | 4 MB | secondary bootloader |
| p6 | batt_nv | 1 MB | battery/NV data |
| p7 | ddrparam | 1 MB | DDR training parameters |
| p8–9 | dtbo / bak | 10 MB | device tree overlays |
| p10 | hrf | 1 MB | HiSilicon RF data |
| p11 | sensorhub | 1 MB | sensor firmware |
| p12 | dmcu | 4 MB | display MCU firmware |
| p13–14 | slaveboot / bak | 4 MB | secondary core boot |
| p15 | reserved1 | 3 MB | — |
| p16–17 | atf / bak | 2 MB | ARM Trusted Firmware |
| p18–19 | hhee / bak | 3 MB | secure execution env |
| p20–21 | trustedcore / bak | 10 MB | TEE |
| p22 | boot | 60 MB | kernel + ramdisk |
| p23 | ramdisk | 3 MB | recovery ramdisk |
| p24–25 | recovery / bak | 60 MB | recovery |
| p26 | reserved2 | 49 MB | — |
| p27 | deviceinfo | 2 MB | **serial, MAC, model** |
| p28 | misc | 1 MB | boot slot / BCB |
| p29 | versioninfo | 1 MB | version block |
| p30 | logo | 40 MB | boot logo |
| p31–32 | bootmusic / sec | 10 MB | startup sound |
| p33–34 | panel / bak | 48 MB | **panel calibration** |
| p35 | demura | 4 MB | **panel uniformity compensation** |
| p36 | baseparam | 8 MB | factory base parameters |
| p37 | factorydata | 10 MB | **factory menu values** |
| p38 | cdata | 300 MB | carrier/customer data |
| p39 | reserved3 | 30 MB | — |
| p40–41 | vbmeta_system / vendor | 1 MB | AVB metadata |
| p42 | system | 2000 MB | Android system (erofs) |
| p43 | vendor | 740 MB | vendor (erofs) |
| p44 | product | 400 MB | product (erofs) |
| p45 | odm | 54 MB | odm (erofs) |
| p46 | cache | 10 MB | cache |
| p47 | securestore | 8 MB | **keys / secure storage** |
| p48 | dfx | 16 MB | diagnostics |
| p49 | eng | 50 MB | engineering |
| p50 | reserved4 | 53 MB | — |
| p51 | metadata | 16 MB | encryption metadata |
| p52 | userdata | 3283 MB | **all user data** |

Also dumped separately: raw disk head (34 sectors) and tail (33 sectors) —
captured as evidence, not as GPT backups — plus `mmcblk0boot0` and
`mmcblk0boot1` (4 MB each).

---

## Layout

```
tv-backup\
  backup.ps1        phased dumper (resume + stall watchdog, -Serial to pick the link)
  restore.ps1       write one partition back, size-checked
  verify.ps1        re-hash everything against the manifests
  watch.ps1         live terminal progress bar (reads meta\progress.json only)
  progress.ps1      optional graphical dashboard, same data
  images\           <partition>.img  (raw, byte-exact)
  meta\             manifest_<phase>.csv + system metadata dumps + progress.json
  logs\             one log per run
```

### Phases

| Phase | Contents | Size | Time @1.6 MB/s (Wi-Fi) | Time @6.8 MB/s (LAN) |
|---|---|---|---|---|
| `critical` | boot0/1, raw disk head/tail, all partitions up to 100 MB, panel, demura, deviceinfo, factorydata, securestore | ~680 MB | ~15 min | ~2 min |
| `system` | system, vendor, product, odm, cdata | ~3.5 GB | ~36 min | ~9 min |
| `userdata` | userdata | ~3.3 GB | ~34 min | ~8 min |
| `meta` | props, settings DBs, package list, wifi/bt configs, dumpsys | small | ~1 min | ~1 min |

Run in order:

```powershell
powershell -File backup.ps1 -Phase critical
powershell -File backup.ps1 -Phase system
powershell -File backup.ps1 -Phase userdata
powershell -File backup.ps1 -Phase meta
powershell -File verify.ps1
```

Re-running any phase is safe: complete images are skipped, truncated ones are
resumed from the last whole megabyte already on disk (`dd skip=N` + append), and
a 45 s no-bytes watchdog kills the dead adb stream, reconnects and resumes — up
to 5 attempts per partition. Every image is SHA-256 hashed into
`meta\manifest_<phase>.csv`, and partitions under 100 MB are additionally
verified against the device's own `sha256sum`.

### Live progress

```powershell
powershell -File watch.ps1
```

Redraws one screen in place every 500 ms from `meta\progress.json`: bar,
current partition, MB/s, ETA, phase total, and a line per finished partition
with its SHA-256 and how it was checked. It is read-only and can be closed and
reopened at any time without disturbing a running dump. `progress.ps1` is the
same data in a borderless dark GUI window.

### Direct LAN link (fast path)

Wi-Fi through the 2.4 GHz extender measures ~1.6 MB/s; a cable straight from the
TV to the PC measures ~6.8 MB/s (the TV's SoC caps adb below the 100 Mbps link).
There is no DHCP on a direct cable, so both ends get static addresses:

```powershell
# TV side, over any working adb connection
adb shell "ip addr add 192.168.42.2/24 dev eth0; ip link set eth0 up"
adb shell "ip rule add from 192.168.42.2 lookup main pref 14000"

# PC side, elevated
New-NetIPAddress -InterfaceAlias 'Ethernet' -IPAddress 192.168.42.1 -PrefixLength 24

adb connect 192.168.42.2:5555
powershell -File backup.ps1 -Phase system -Serial 192.168.42.2:5555
```

The `ip rule` matters: without it replies leave via `wlan0` and the connection
dies. The Wi-Fi address stays usable as a control path while the dump runs over
the cable.

---

## Restore

### Class A — unmounted partitions (safe with `restore.ps1`)

`boot`, `recovery`, `bootargs`, `sbl`, `atf`, `hhee`, `trustedcore`, `dtbo`,
`panel`, `panelbak`, `demura`, `baseparam`, `factorydata`, `deviceinfo`,
`misc`, `versioninfo`, `logo`, `bootmusic`, `vbmeta_*`, `cache`, `securestore`,
`dfx`, `eng`, `metadata`, and all `reserved*`.

```powershell
powershell -File restore.ps1 -Partition panel -Image images\panel.img
```

The script refuses unless the image size exactly equals the partition size,
refuses if the partition is mounted, requires you to type `RESTORE <name>`, and
verifies the SHA-256 read back from the device afterwards.

### Class B — mounted partitions (recovery only)

`system`, `vendor`, `product`, `odm`, `cdata`, `userdata`.

These are mounted (erofs / f2fs) while Android runs, so `dd` over them
corrupts the filesystem. Restore them from recovery:

1. `adb reboot recovery` (or the hardware combo: hold **Power** on the TV body
   while plugging in).
2. In recovery, ADB may come up as `shell` not `root` — check `adb shell id`.
3. `adb shell dd if=/dev/block/by-name/system of=...` is not possible without a
   path to the image, so push the image to `/tmp` first:
   `adb push images\system.img /tmp/system.img`
   then `adb shell "dd if=/tmp/system.img of=/dev/block/by-name/system bs=4M"`.
4. `userdata` needs `mkfs.f2fs` afterwards or Android will reformat on boot.

### Class C — nuclear option

The stock firmware `allupgrade_hisi570_an15_8G_1P5G_ref60.bin` (name confirmed
in the factory menu) reflashes everything over USB. This is the guaranteed
recovery path if the boot chain is damaged beyond `restore.ps1`'s reach. Keep a
copy of that file next to this project.

---

## Blank partitions (expected, not corruption)

23 of the 56 images are entirely zero-filled — 240 MB total. This is what the
device actually holds: the TV's own `sha256sum` returns the identical hash for
each one, so the reads are genuine, not short or failed dumps. Do not mistake
them for broken backups.

| Partition | Size | Why it is empty |
|---|---|---|
| `atf`, `atfbak` | 2 MB each | ATF is carried inside `sbl`, not in its own partition |
| `vbmeta_system`, `vbmeta_vendor` | 1 MB each | AVB not enforced on this `userdebug` build |
| `versioninfo` | 1 MB | version block unused; build string lives in `deviceinfo`/props |
| `batt_nv`, `ddrparam`, `hrf` | 1 MB each | factory NV/DDR/RF blobs never written on this unit |
| `demura`, `dmcu` | 4 MB each | panel compensation not stored here (`panel`/`baseparam` hold it) |
| `bootmusic`, `bootmusicsec` | 10 MB each | no startup sound shipped |
| `eng` | 50 MB | engineering partition unused in production |
| `hhee`, `hheebak` | 3 MB each | secure execution env unused |
| `ramdisk` | 3 MB | ramdisk lives inside `boot` |
| `mmcblk0boot0`, `mmcblk0boot1` | 4 MB each | bootloader resides in the user area (`fastboot`, `sbl`) |
| `reserved1..4` | 3/49/30/53 MB | reserved by definition |
| `disk_tail_33sectors` | 33 sectors | no secondary GPT exists — this disk uses `blkdevparts` |

Everything else — 33 images including `boot`, `recovery`, `panel`, `baseparam`,
`factorydata`, `deviceinfo`, `misc`, `securestore`, `metadata`, `cache`, `dfx`,
`system`, `vendor`, `product`, `odm`, `cdata`, `userdata` — carries real data.

Restoring a blank image writes zeros, which is exactly the state the device was
in. It is a no-op in practice, and harmless.

---

## Known limitations

- **`securestore` / `trustedcore`** may read back partially or fail — some
  blocks are gated by the TEE. A dump is attempted; do not rely on it.
- **DRM keys** (Widevine, HDCP) live in protected storage. The factory menu
  shows `HDCP1.4/2.2` as `BURN`, meaning they are fused. These cannot be
  copied and cannot be restored — only the vendor reflash path restores them.
- **`userdata`** is captured raw. Restoring it onto a different unit will not
  work (encryption keys are per-device).
- **eMMC health** is not captured. Check `cat /sys/block/mmcblk0/device/life_time`
  if the TV starts misbehaving.
- Images are **uncompressed** for byte-exactness. Compress with 7-Zip for
  archival storage if space matters — `system`/`vendor` are erofs and barely
  compress, `userdata` and the reserved partitions compress well.

---

## Post-backup changes (2026-11-27)

The device has been modified since the dump. `images\system.img` remains the
rollback for `/system` edits; user-space changes and their reverts are below.

### Genuine YouTube + fake-reinstall block

- Replaced the preinstalled fake `com.google.android.youtube.tv` (WebTube stub)
  with genuine YouTube TV **5.30.340** (versionCode 530340320), installed by
  `com.android.vending`. The original fake APK is kept at
  `apks-original\com.google.android.youtube.tv-fake-webtube.apk`.
- `/system/etc/hosts` blocks the launcher's update sources:

  ```text
  127.0.0.1 myou.cvte.com
  127.0.0.1 friday-tx-sgp.cvtapi.com
  127.0.0.1 appstore.cvtapi.com
  ```

  `appstore.cvtapi.com` is the launcher's `StarkAppStoreDataSource` update
  check; without it the launcher never fetches or installs the fake APK.
- Stark Store's silent fake-APK download is blocked by an immutable directory
  at `/data/media/0/StarkStore/download/com.google.android.youtube.tv-2464.apk`
  (`chattr +i`). Stark writes a `.download` fallback and fails silently; the
  App Store and app grid remain functional.
- On this unit `/system` mounts as **ext4**, not erofs, and `adb remount`
  succeeded without overlayfs. The hosts edit persists across reboot; the
  partition remounts read-only but the file content does not revert.
- Revert: `adb remount`, delete the three hosts lines (or restore
  `images\system.img`), then `chattr -i` and `rmdir` the Stark path.

### Package state

- `com.android.vending` — **re-enabled** and held enabled by a watchdog (see
  below); Play Store opens and is signed in.
- `com.zeasn.services.general` — left enabled. Disabling it produced
  `Failed to find provider info` errors and freed only ~2 MB; reverted.
- `com.seraphic.openinet.cvte` — uninstalled for user 0 (system priv-app).
- `com.tcl.browser` — **uninstalled** (user app, Play-installed). APK + splits
  backed up at `apks-original\tcl-browser\`. It was the only `ACTION_VIEW`
  handler for `https://` on the device, so external web links no longer open
  anywhere. Reinstall from Play or with `adb install-multiple`.
- `com.invicttusx.developeroptions_v1_sca_ut_gtv` — **uninstalled** (shortcut
  app, 3.2 MB). Backup at `apks-original\dev-options\`. Developer options are
  still reachable through Settings.
- `com.cvte.tv.systemupgrade` — APK renamed to
  `/system/priv-app/SystemUpgrade/SystemUpgrade.apk.bak`; the package is no
  longer scanned (measured ~61 MB RSS plus the 5.9 MB APK, vendor OTA blocked).
  Revert by renaming back and rebooting.
- `com.cvte.factory.at`, `com.cvte.factory.service` — vendor default state.
- Animation scales: window `0.0`, transition `0.0`, animator `0.5`.

**Important:** `com.screenshare.platform` (uid 1000) calls
`setApplicationEnabledSetting` at boot and resets `pm disable-user` / `pm hide`
states. Package-state disables do not survive a reboot; renaming the APK is the
durable method. `pm uninstall --user 0` is a different state and *does* survive
(proven with Seraphic and the Tier 1 removals below).

### Play Store was being disabled by the vendor

`com.android.vending` was repeatedly set to `DISABLED_USER`
(`enabled=3`, `enabledCaller="android"` — i.e. called from inside
`system_server`) with no UI hint; the store simply stopped opening. Timing was
not a plain boot policy: it fired ~3.5 min after one boot and not at all on the
next, so it is triggered by a runtime event, not by boot itself.

`pm enable` fixes it until the next occurrence, so the fix is an init service
that watches the package:

- `/system/bin/playstore_guard.sh` — every 180 s, `pm list packages -e
  com.android.vending`; if the package is missing from the enabled list, run
  `pm enable` and log to `PlayStoreGuard`.
- `/system/etc/init/playstore_guard.rc` — `class late_start`, `user root`,
  `seclabel u:r:shell:s0`, no `oneshot` so init restarts it if it ever exits.

Verified: manual `pm disable-user com.android.vending` at 23:35:00 was reverted
by the guard at 23:37:54 (`PlayStoreGuard: re-enabled com.android.vending
(check #1)`), and the store launched to `TvMainActivity` afterwards.

Revert: `adb remount`, delete both files, reboot. SELinux is `Permissive` on
this build, so the init exec is not blocked.

### Package audit and Tier 1 removals (2026-11-28)

Full per-package verdicts with evidence are in `PACKAGE-AUDIT.md`. Five packages
were inert — no activities, no boot receivers, nothing bound at runtime — and
were removed for user 0 with `pm uninstall --user 0`:

| Package | Role | APK still on `/system` |
|---|---|---|
| `com.google.android.feedback` | Google bug-report client | yes |
| `com.cvte.license.at` | license-info menu, `DEBUGGABLE`, 0 components | yes |
| `com.cvte.CleanupStub` | placeholder stub, 0 components | yes |
| `com.android.cameraextensions` | camera extension proxy, TV has no camera | yes |
| `com.android.providers.contactkeys` | E2EE contact keys, no contacts on TV | yes |

Revert: `adb shell pm install-existing --user 0 <package>`.

### Tier 2 removals (2026-11-28, second pass)

Two more packages were removed for user 0 after checking that nothing on the
device calls them:

| Package | Role | Verification |
|---|---|---|
| `com.google.android.apps.restore` | Google cloud-restore client, only used during initial setup | 9 activities, 5 receivers, 0 running processes, 0 bound services |
| `com.cvte.tv.steward` | CVTE "LiteTvAssistant" — app management, deep clean, network test | 0 running processes; `com.cvte.tv.setting` and `com.cvte.tv.launcher.haumea` dex contain **no** reference to the package or its `APP_MANAGEMENT` / `DEEP_CLEAN` / `NET_CHECK` actions |

`com.cvte.tv.steward` had `BOOT_COMPLETED` and `SCREEN_ON` receivers, so removing
it also drops two wake-up paths. Revert: `adb shell pm install-existing --user 0
<pkg>`.

The audit's conclusion: the install is not bloated in the usual sense. ~76 of
84 packages are Android platform or vendor services that other processes bind
to; the RSS weight sits in the vendor stack (Stark 173 MB, launcher 126 MB,
maxhub 107 MB, API service 78 MB, globalui 76 MB), not in removable apps.
`com.cvte.tv.pictorial` (screensaver, `INTERNET`, 13 receivers) turned out to be
the only real ad surface — it bundles Seraphic, Zeasn, Metax, Huawei Ads,
SpringServe and Aniview SDKs — so its ad hosts were blocked instead of removing
the screensaver (next section).

### Screensaver ad stack blocked (2026-11-28)

`com.cvte.tv.pictorial` is the idle screensaver *and* an ad platform: its
services include `com.seraphic.ad.AdWebService`,
`com.zeasn.ad.connector.ConnectorService` and
`com.zeasn.ad.connector.access.ABService` (an accessibility connector, never
enabled: `enabled_accessibility_services=null`). Its dex/resources reference
Seraphic, Zeasn SSP, SystemAdSolution, Metax, Huawei Ads, SpringServe, Aniview
and Sensors hosts.

Those hosts are mapped to `127.0.0.1` in `/system/etc/hosts`. Google ad hosts
are deliberately **not** blocked, so YouTube and Play Store are unchanged.

The four ad services inside the app are additionally disabled at the component
level, so they never start at all:

```text
com.seraphic.ad.AdWebService
com.zeasn.ad.connector.ConnectorService
com.zeasn.ad.connector.access.ABService
com.zeasn.dynamic.plugin.CompanionService
```

Method note: `pm disable-user` on a *component* is silently normalised back to
`default` on this build; `pm disable` (state 2) works and persists:

```powershell
adb root
adb shell pm disable --user 0 com.cvte.tv.pictorial/com.seraphic.ad.AdWebService
```

They show up under `disabledComponents` in `dumpsys package` and survived two
reboots. Re-enable with `pm enable`.

### Other vendor ad kits blocked (2026-11-28)

Dex scans of the remaining vendor apps found ad SDKs outside the screensaver:

| App | Kit / endpoint |
|---|---|
| `com.cvte.tv.launcher.haumea` | `com.cvte.kit.leiniao` (Huawei Ads SSP), `euads-o.api.leiniao.com` |
| `com.zeasn.services.general` | `tv.ads.spotx.tv` |
| `com.maxhub.screenshare.server.tv` | `ads.aralego.com` |

All three are now in `/system/etc/hosts`, bringing the file to **39 lines /
23 blocked hosts** (20 ad/SSP endpoints + the 3 launcher update sources). Nothing was removed from these apps — they are
load-bearing (launcher, Zeasn provider layer, cast server), so only the ad
traffic is cut.

Verified after reboot: every blocked host resolves to `127.0.0.1`,
`www.google.com` still resolves publicly, `ClockSaverActivity` renders, and no
ad service is running (`dumpsys activity services com.cvte.tv.pictorial` is
empty). Revert: restore `/system/etc/hosts` from
`/data/local/tmp/hosts.bak.20261127` (pre-block) or
`/data/local/tmp/hosts.bak.20261128` (31-line state).

Revert commands:

```powershell
adb shell pm enable --user 0 com.android.vending
adb shell cmd package install-existing --user 0 com.seraphic.openinet.cvte
# OTA package (requires adb remount, then reboot):
adb shell "mv /system/priv-app/SystemUpgrade/SystemUpgrade.apk.bak /system/priv-app/SystemUpgrade/SystemUpgrade.apk"
```

### Restore drill: `logo` partition (2026-11-27)

The write path was exercised for real, not just described. `logo`
(`mmcblk0p30`, 41,943,040 bytes, partition 30) was used because it is raw,
unmounted, and 40 MB — large enough to be meaningful, small enough to be safe.

| Step | Result |
|---|---|
| Read `logo` → `/data/local/tmp/logo-before.img` | `d126b3fd…` (matches backup) |
| Push `images\logo.img` to device | 41,943,040 bytes |
| Hash pushed file on device | `d126b3fd…` |
| `dd` backup → `/dev/block/by-name/logo` | 40 MB, 196 MB/s, `sync` |
| Read back → `logo-after.img` | `d126b3fd…` |
| Pull + independent local SHA-256 | `d126b3fd…`, match `True` |
| Reboot | `sys.boot_completed=1`, logo intact, home focused |

The drill proves the full chain — backup image → push → raw write → read-back →
independent hash — on real hardware. The same `dd` path is what `restore.ps1`
uses for Class A partitions.

### Deep audit: nothing left worth removing (2026-11-28)

Full report in `DEEP-AUDIT.md`. Live dumps, not manifest guesses: package,
cpuinfo, meminfo, alarm, power, jobscheduler, activity services, deviceidle,
`/proc/*/task`, logcat.

What it found:

- **No inert package remains.** 13 packages declare zero components; all are
  RRO overlays, shared libraries or providers loaded by other processes. The
  genuinely inert ones were already removed in Tiers 1–2.
- **No app alarms, no app jobs, no wakelocks.** Only `system_server` and
  `networkstack` schedule anything.
- **Load average ~12 is cosmetic.** Nine HiSilicon threads sit in `D`
  permanently (`mntn_thread`, `bbox_main`, `HDMIRX`, `CEC`, thermal). Real CPU
  pressure is PSI `some ≈ 5.8%` — the SoC is ~94% idle.
- **The real cost is memory churn under load**: ~150 process kills/hour, worst
  under YouTube + store + screensaver together. At idle there is no pressure
  (`MemAvailable` ~713 MB).
- **The clock is not a dream.** `mDreamsEnabledSetting=false`, yet
  `com.cvte.screensaver.service.ScreenSaverService` (a foreground service in
  `pictorial`) launches `ClockSaverActivity` directly, re-launching it after LMK
  kills it. `HOME` dismisses it and it stays down.

Three removal candidates were tested and rejected:

| Candidate | Why rejected |
|---|---|
| revert `pictorial` 7.7.2 → system 6.3.2.46 | both APKs bundle the same Seraphic/Zeasn/AdMob SDKs; the update only adds `libxcrash` |
| remove `com.huanglong.miracast` | `miracast` is compiled into `apiimpl` and `maxhub`; 9 MB that never runs |
| remove the 4 streaming apps | all in `/data/app` — they are user apps, not vendor bloat |

The remaining costs are architectural (a vendor SDK poll thread in 7 processes,
the cast stack, the screensaver) and each is the price of a visible feature.

### Final measured state (post-reboot)

| Metric | Value |
|---|---|
| Idle `MemAvailable` | 530–740 MB (varies with screensaver/scrcpy/launcher state) |
| `SwapFree` | 600–767 MB of 768 MB (zram, no thrash) |
| Storage `/data` | 0.9 GB used, 1.9 GB free (33%) |
| Install attempts since boot | **0** |
| Fake-APK downloads | none |
| OTA package | absent |
| Seraphic | absent for user 0 |
| Zeasn | present, running, no provider errors |
| Play Store | enabled, signed in, held by `playstore_guard` |
| YouTube TV | 5.30.340 genuine, plays |
| Tier 1 removals | 5 packages `installed=false` for user 0, persisted across reboot |
| Tier 2 removals | `com.google.android.apps.restore`, `com.cvte.tv.steward` — `installed=false`, persisted |
| Screensaver ad services | 4 components `disabled`, persisted across reboot |
| Blocked ad hosts | 20 (39-line hosts file) |
| Installed packages | 76 (was 84) |
| Deep audit | complete — no further removals justified (`DEEP-AUDIT.md`) |
| Default HOME | **Projectivy Launcher** (`com.spocky.projengmenu`), vendor launcher kept installed as fallback |
| Display refresh rate | **60 Hz** (was pinned at 20 Hz — biggest smoothness fix of the session) |
| Boot to first frame | **20.06 s median** (was 21.10 s), best 19.47 s |
| Boot animation | skipped — `nobootanim.rc`, was drawing black for 13 s |

### Display was running at 20 Hz — fixed to 60 Hz (2026-11-28)

The largest smoothness defect on this unit, and it was not a performance problem
at all: **the panel was being driven at 1080p20.**

Evidence from the vendor stack, before the fix:

```
mActiveModeId=2                 # 1920x1080 @ 20 Hz
mUserPreferredModeId=-1         # nobody had set a preference
mDefaultModeId=8                # 1920x1080 @ 120 Hz
SurfaceFlinger: activeMode vsyncRate=20.00 Hz
HWC: peak-refresh-rate 20.00 Hz
```

Every animation, scroll and transition on the TV was capped at 20 fps while the
panel advertised 20/30/60/120. The DisplayModeDirector's own votes allowed up to
60 Hz (`PRIORITY_DEFAULT_REFRESH_RATE -> max 60.0`), so the pin was below
DisplayManager — the HWC's preferred config — not an app request.

Fix (one command, persisted by `DisplayManagerSettings`):

```
adb shell cmd display set-user-preferred-display-mode 1920 1080 60
```

After: `mActiveModeId=6`, `mUserPreferredModeId=6`, `vsyncRate=60.00 Hz`.

**Measured result** on the launcher, foreground, 60 Hz:

| | 20 Hz | 60 Hz |
|---|---|---|
| Frames sampled | — | 417 |
| Janky frames | — | 1 (0.24 %) |
| 50th percentile draw | — | 12 ms |
| 90th percentile | — | 13 ms |
| 95th percentile | — | 14 ms |

12 ms median against a 16.7 ms budget, so the launcher genuinely sustains 60 fps.
At 20 Hz it had a 50 ms budget, which is why the defect was invisible to every
frame-statistic check and only showed up as "the TV feels sluggish".

Persistence verified across a full reboot, across the clock screensaver taking
foreground, and across a screen-off/on cycle. `mUserPreferredModeId` stays 6.

Revert: `adb shell cmd display set-user-preferred-display-mode 1920 1080 20`
(or `... 120` for the vendor default). This is a user preference, not a system
file — nothing to back up and no boot risk.

Note: `ignore_app_preferred_refresh_rate_request` is `true` on this build, so
apps cannot switch the panel themselves. Everything now runs at a fixed 60 Hz,
which also means 24p video plays with normal 3:2 pulldown instead of a mode
switch.

### Boot optimisation (2026-11-28)

Boot time reduced **21096 → 20060 ms (−1036 ms, −4.9 %)**, median of three boots,
best observed 19473 ms. Full method and every rejected experiment in
`BOOT-AUDIT.md` §8.

Two things survived measurement:

**1. Boot animation skipped.** There is no `/product/media/bootanimation.zip` on
this unit — `ro.prop.bootanim.path` points at a file that does not exist — so
`bootanim` was running a 60 fps black-screen render loop from 8.85 s to 22.3 s
at `ioprio rt 0` / `MaxPerformance`, competing with PMS scan and the launcher
draw. New file `/system/etc/init/nobootanim.rc`:

```
on init
    setprop debug.sf.nobootanimation 1

on boot
    setprop service.bootanim.exit 1
```

Backup: `vendor-rc\nobootanim.rc`. Revert: delete the file, reboot. Visually
identical — the animation was already drawing black.

**2. Fresh vdex for the launcher and SystemUI** (`cmd package compile -m verify
-f`). Not a tweak but a repair: see the trap below. This alone moved the median
from 21096 to 20426.

Rejected, each measured over 3 boots: `bootvideo` removal (22334 ms, slower),
CPU governor pinned to `performance` during boot (21071 ms, neutral),
`preloaded-classes` removal (unused by ART), `speed` AOT on launcher + SystemUI
(launcher 2153 → 2321 ms), and block I/O tuning with `read_ahead_kb=2048` +
scheduler `none` (22729 ms, clear regression — the vendor's `read_ahead=128` is
already correct).

Boot is now 5.3 s kernel, ~4 s zygote preload, ~3.7 s package scan, ~3.3 s system
services, ~3.0 s launcher. Remaining blocks are inside the boot image, inside
`system_server`, or bound by cold-cache reads on a 1.2 GHz A55.

### ART compilation: do not force full AOT

`cmd package compile -m speed` was measured on YouTube TV and Stark Store and
was **slower** in both cases (YouTube 1053–1160 ms vs 898–1120 ms; Stark grid
800–958 ms vs 637–784 ms cold start). On this eMMC the larger native image
costs more in page faults than it saves in JIT work. YouTube was returned to
`speed-profile`; Stark was reset to `verify`. Leave the vendor's compile
filters alone.

The same was confirmed on the boot path: `speed` on the launcher produced a
21.9 MB odex against a 111 KB stock one and made first frame **1.4 s slower**
(2153 → 2321 ms).

**Never delete an `oat/` directory.** It also holds the `.vdex`, the cached
verified dex. Removing it makes ART re-verify the whole APK on every launch —
measured as **+1.4 s** on the launcher (2153 → 3625 ms), with `dumpsys package`
showing no compiler filter and therefore looking correctly reverted.

Always revert a compile-filter change with:

```
adb shell cmd package compile -m verify -f <package>
```

This device ships 120 `.odex` files in `/system`; the launcher and SystemUI are
among the few that ship without one, which is why they are the slowest cold
starts and the only ones worth touching.

### Firmware audit (2026-11-28, read-only)

Full report in `FIRMWARE-AUDIT.md`, raw captures in `audit-20261128\`. Nothing
was changed. Headline findings: ADB is open on Wi-Fi as root with no auth; a
factory root binder service `cvte.at_sudo` is running with SELinux permissive;
`mmcblk0p50` is world-writable; Zeasn keeps a silent install/uninstall channel
whose hosts are not blocked; security patch 2024-09-05 and WebView 124 cannot
be updated; and the fake battery (`AC=false, level=0`) means background dexopt
and all platform maintenance jobs never run.

Fixes applied the same day (see the "Applied fixes" table in `FIRMWARE-AUDIT.md`):
ADB 5555 now accepts only the owner PC's MAC, the cable port and loopback
(`adb_guard`); `at_sudo` and the `chmod 777` lines are disabled; 16 more
vendor push/telemetry hosts are blocked (hosts file now 57 lines); the fake
battery reports mains power at boot (`battery_fix`); the camera log flood is
muted.

Round 2 (same day): ADB lock removed and adbd comes up as root on every boot;
**SELinux switches to enforcing 60 s after boot** (`selinux_enforce`);
Zeasn, Stark store, `cvte.industries` and the factory AT apps were removed for
user 0; `com.tvhome.modern`'s Home component was disabled so the Home key no
longer shows a chooser.

**Warning: black-screen boot.** If the vendor HomeActivity is disabled and
no other app resolves for `HOME` + `COMMON_HOME`, the boot hangs behind a black
screen with no Wi-Fi. Recover over the direct cable: give the TV an address
by DHCP (its Ethernet MAC is `B4:04:29:3C:B2:01`, not `E4:…`), then run
`adb root` and `pm enable com.cvte.tv.launcher.haumea/.ui.home.HomeActivity`.
Details are in the incident note in `FIRMWARE-AUDIT.md`.

### Projectivy Launcher as system HOME, with direct-boot bridge (2026-11-28)

The TV now boots to and returns to **Projectivy Launcher** (`com.spocky.projengmenu`,
v4.74) instead of the CVTE launcher (`com.cvte.tv.launcher.haumea`). The vendor
launcher stays installed and enabled as a fallback.

A plain "set default launcher" was not enough. CVTE's
`CvteHomeManager.getRealHomeIntent()` builds the HOME intent as
`MAIN + HOME + COMMON_HOME`, and only the vendor launcher declares
`android.intent.category.COMMON_HOME`. Projectivy does not, so it was never a
candidate no matter what the preferred activity or HOME role said. The visible
effect was the vendor launcher starting first, then Projectivy catching the
`com.cvte.tv.launcher.home` broadcast ~350 ms later and relaunching itself on
top.

Fix, two parts:

1. `/cdata/project_id/1/cvte.prop` line 87: `ro.CVT_EN_COMMON_HOME_INTENT=1` → `0`.
   That is the only definition of the prop on the device; init reads it at boot,
   so the vendor framework now builds `MAIN + HOME` without the extra category.
2. Point the preferred activity and the HOME role at Projectivy:

   ```powershell
   adb shell cmd package set-home-activity com.spocky.projengmenu/.ui.home.MainActivity
   ```

Result after part 1 + 2:

| Check | Before | After |
|---|---|---|
| `getprop ro.CVT_EN_COMMON_HOME_INTENT` | 1 | 0 |
| `cmd role get-role-holders android.app.role.HOME` | `com.cvte.tv.launcher.haumea` | `com.spocky.projengmenu` |
| `resolve-activity -a MAIN -c HOME` | `com.cvte.tv.launcher.haumea/.ui.home.HomeActivity` | `com.halah.homebridge/.BootHomeActivity` |
| HOME key from YouTube (logcat) | vendor START, then Projectivy START from uid 10004 | one START to Projectivy from uid 1000 |

That fixed the HOME key but **not the boot**. The framework starts the home
activity ~0.26 s after `ssm_user_starting`, about 3.3 s *before* user 0 is
unlocked, and during that window only `directBootAware` HOME activities are
candidates. Projectivy is not direct-boot aware, so it was not in the list at
all and the stored preference was never consulted — the vendor launcher won by
default and painted the first frame of every boot.

Part 3, the boot gap: `com.halah.homebridge`, a small privileged system app at
`/system/priv-app/HomeBridge/HomeBridge.apk` (source and build pipeline in
`homebridge\`). Its `BootHomeActivity` is `directBootAware` with a `MAIN` +
`HOME` + `DEFAULT` filter at `priority=1000`, so it is the first candidate
during the locked phase and wins that resolution. The activity draws nothing —
its window is translucent and `FLAG_NOT_FOCUSABLE` — and forwards to Projectivy
the moment `ACTION_USER_UNLOCKED` arrives.

Priority 1000 is required, not cosmetic: `chooseBestActivity()` returns the top
candidate without consulting the stored preferred activity whenever the top two
differ in priority, so a non-privileged app (priority clamped to 0) cannot win
the locked phase against the vendor launcher, and a bridge that ties at 0 loses
to it. The consequence is that the bridge also wins the post-unlock resolution,
which is why it forwards again on every HOME press instead of finishing. The
round trip is a few milliseconds, the window is invisible, and because it is not
focusable the keys keep going to Projectivy underneath.

Boot timeline after the fix (cold boot, 2026-11-28 23:35):

```
23:35:51.595  ssm_user_starting
23:35:51.855  wm_create_activity com.halah.homebridge/.BootHomeActivity
23:35:53.229  Unlocked CE storage for unsecured user 0
23:35:54.111  wm_create_activity com.spocky.projengmenu/.ui.home.MainActivity
```

No vendor activity is created at any point. Verified over two cold boots, plus
HOME from Settings and from a running app: `topResumedActivity` is Projectivy,
`mCurrentFocus` is Projectivy, and D-pad input moves Projectivy's selection
while the bridge sits in the home task.

The vendor launcher remains `installed=true`, `enabled=0` (default): launching it
manually still works and it still renders. If Projectivy is ever uninstalled the
bridge falls back to the first other HOME candidate, which is the vendor
launcher. One edge case: CVTE's `startTVOrHome()` returns early when its own
package is the top activity, so if the vendor launcher is ever opened explicitly,
HOME keeps it there until you leave it (BACK or launch another app). Normal
paths — boot and apps → HOME — go to Projectivy.

`home-projectivy.ps1` applies or reverts the whole thing:

```powershell
powershell -File home-projectivy.ps1            # apply (prop + bridge + preference)
powershell -File home-projectivy.ps1 -Status    # read-only check
powershell -File home-projectivy.ps1 -Revert    # vendor launcher, prop back to 1, bridge removed
```

Rebuild the bridge after changing its source:

```powershell
powershell -File homebridge\build.ps1
```

Revert manually:

```powershell
adb shell mount -o remount,rw /cdata
adb shell "sed -i 's/^ro.CVT_EN_COMMON_HOME_INTENT=0$/ro.CVT_EN_COMMON_HOME_INTENT=1/' /cdata/project_id/1/cvte.prop"
adb shell "mount -o remount,ro /cdata; sync"
adb shell mount -o remount,rw /
adb shell "rm -rf /system/priv-app/HomeBridge; sync"
adb shell mount -o remount,ro /
adb shell cmd package set-home-activity com.cvte.tv.launcher.haumea/.ui.home.HomeActivity
adb reboot
```

`/` is ext4 on `mmcblk0p42`, mounted `rw`, so the privileged install persists
across reboots but not across a firmware update.

The bridge targets Projectivy by component name (`BootHomeActivity.PROJECTIVY`).
If you ever switch to a different launcher, edit that constant, rerun
`homebridge\build.ps1`, and re-apply. Picking another launcher in Settings →
Home app alone will not stick, because the bridge is still the highest-priority
HOME candidate.

Original prop backup: `audit-home\cvte.prop.orig` (md5
`2bff38d390d90722e25edaef70594b71`), also on the device at
`/data/local/tmp/cvte.prop.bak`.

### Seal re-verification

`verify.ps1` was re-run after all post-backup changes: **56 verified, 0 corrupt,
0 missing**.
## YouTube TV ad-blocking attempt (2026-11-29) - outcome: blocked by design
## YouTube TV ad blocking (2026-11-29) - working

Goal: strip the pre-roll from the official app (com.google.android.youtube.tv
5.30.340) on the wire, without replacing the app.

Supersedes the earlier "blocked by design" note: the trust problem was solved,
and the pre-roll is now removed end to end.

### Trust: Cobalt reads its own bundled roots

libcobalt.so does not use any Android CA store. It loads PEM roots from
`assets/ssl/certs/*.0` **inside its own base.apk** (133 files). That is why
`/system/etc/security/cacerts` and `/apex/.../cacerts` changed nothing for it.

Fix: rebuild base.apk with the lab CA added to `assets/ssl/certs` and
**bind-mount it over the installed base.apk**:

```
mount --bind /data/local/tmp/base-labca.apk <pm path base.apk>
```

PackageManager keeps the cached Google signature (it never re-reads the
replaced file), so GMS and the package manager stay satisfied. The asset
reader sees the extra root. `yt-patch\mkasset.ps1` rebuilds the APK
(`resources.arsc` and `classes.dex` must stay STORED and 4-byte aligned,
`zipalign -f -p 4` afterwards).

Controls: `base-nocerts.apk` (roots removed) aborts with SIGABRT inside
libcobalt.so; `base-labca.apk` completes every handshake.

### Where the pre-roll lives

The player is Cobalt using onesie/UMP over `POST /initplayback` and SABR
`POST /videoplayback`. There is no separate ad call to block:

- `POST /initplayback` returns `application/vnd.yt-ump` with the content
  streams (0-3) **and the pre-roll** (streams 4-8, a different video id, plus
  its own `MEDIA_HEADER`/`MEDIA`/`MEDIA_END`, `PLAYBACK_START_POLICY`,
  `NEXT_REQUEST_POLICY` and format metadata).
- Later SABR responses re-inject the ad on their own onesie session
  (`id=o-...`, `ctier=L`), independent of the content session.
- The ad is decided server-side: the initplayback request protobuf (6125 B)
  has no client-side ad switch, and stripping `oad`/`ovd`/`oaad`/`oavd` from
  the URL changes nothing.

UMP framing is `[type varint][size varint][payload]`. Types seen: 10
ONESIE_HEADER, 11 ONESIE_DATA, 12 onesie data variant, 20 MEDIA_HEADER,
21 MEDIA, 22 MEDIA_END, 35 NEXT_REQUEST_POLICY, 42 FORMAT_INITIALIZATION_METADATA,
47 PLAYBACK_START_POLICY, 52/53/58 server state. MEDIA_HEADER payload is
protobuf `1=stream index, 2=video id, 3=itag`; MEDIA/MEDIA_END payloads start
with the 1-byte stream index.

### The filter

`Mitm.filterUmp(byte[], anchor, mediaMode)` in
`yt-inspect\proxy\src\Mitm.java`:

- parses the whole body into parts, resolves the content video id (from
  initplayback's first MEDIA_HEADER, then from the id learned at
  initplayback for every SABR response);
- treats every MEDIA_HEADER whose video id differs as an ad stream;
- `mediaMode=false` (initplayback): drops ad headers, media, end markers and
  every policy/format part that mentions an ad id;
- `mediaMode=true` with `-Dumpmedia=dropstream`: drops the ad stream
  completely (header, media, end) plus ad-referencing policy parts. The
  response that carried only the ad becomes the policy-only tail
  (35/47/52/53/58), which the client tolerates.
- `-Dumpmedia=dropmedia` (header+end kept, media dropped) makes the client
  abort playback after ~9 s - do not use it.

Because the client retries the ad request ~10-40 times, the proxy remembers
the ad onesie id and serves the cached policy-only body from memory
(`AD_SESSIONS`), so only the first ad response is downloaded. The cache is
cleared whenever a new content id is learned.

### Verified result

- Pre-roll dropped, content starts immediately, `el=adunit` stats = **0**.
- `dQw4w9WgXcQ` played 0 -> 252.2 s (full duration), then auto-advanced;
  the next video (`__6sIqZk-DA`) also started with its ad dropped.
- In-feed/search ads are stripped separately from the JSON responses
  (`stripAds`, `removeAdItems`).
- 2160p/HDR10 playback still works; media is relayed, not re-encoded.

### Operating it (since 2026-11-29 14:00: runs on the TV, PC not needed)

The first version redirected TCP 443 of **every app** to a proxy on the PC
(adb reverse). When the PC proxy was gone, every app on the TV lost HTTPS
(ECONNREFUSED) while Wi-Fi looked fine. Replaced by:

- **Proxy on the TV**: `Mitm` dexed (`ao2/classes.dex`, javac --release 8 +
  d8 35) and run with `app_process` from `/data/local/yt-adblock/`.
- **Only YouTube is redirected**: the kernel has no `xt_owner` and the BPF
  loader is disabled, so `ip rule pref 9000 uidrange <yt uid> lookup 777`
  sends YouTube's packets through table 777 whose routes carry `realm 7`;
  `iptables -t nat ... -m realm --realm 7 --dport 443 -j REDIRECT 8080` and a
  realm-7 UDP/443 REJECT (QUIC off) apply to YouTube only.
- **Fail-open supervisor** `yt-inspect/device/yt_adblock.sh` (5 s loop):
  rules exist only while the proxy answers and the patched apk is mounted;
  restarts a dead proxy; mirrors the current default route into table 777;
  if base.apk is neither stock (8262729) nor patched size (YouTube updated)
  it stays idle and YouTube runs stock. Kill switch:
  `touch /data/local/yt-adblock/disabled`.

Proxy fixes made for Android: `serveTls` closed the client socket while the
bridge pump still had data in flight (large HTML/JS truncated at 224 KiB ->
"Impossible de se connecter" / grey screen); `removeKey` deleted the commas
on both sides of a middle member (invalid JSON); stripped JSON is now checked
with org.json and passed through unmodified if it does not parse.

```
D:\projects\tv-backup\yt-adblock.ps1 deploy        # build dex, push, restart service
D:\projects\tv-backup\yt-adblock.ps1 start | stop | status
D:\projects\tv-backup\yt-adblock.ps1 install-boot  # /system/bin + /system/etc/init (start at boot)
```

Without `install-boot` the service runs from /data until the next reboot.

### Restore drill: `logo` partition (2026-11-27)

The write path was exercised for real, not just described. `logo`
(`mmcblk0p30`, 41,943,040 bytes, partition 30) was used because it is raw,
unmounted, and 40 MB — large enough to be meaningful, small enough to be safe.

| Step | Result |
|---|---|
| Read `logo` → `/data/local/tmp/logo-before.img` | `d126b3fd…` (matches backup) |
| Push `images\logo.img` to device | 41,943,040 bytes |
| Hash pushed file on device | `d126b3fd…` |
| `dd` backup → `/dev/block/by-name/logo` | 40 MB, 196 MB/s, `sync` |
| Read back → `logo-after.img` | `d126b3fd…` |
| Pull + independent local SHA-256 | `d126b3fd…`, match `True` |
| Reboot | `sys.boot_completed=1`, logo intact, home focused |

The drill proves the full chain — backup image → push → raw write → read-back →
independent hash — on real hardware. The same `dd` path is what `restore.ps1`
uses for Class A partitions.

### Deep audit: nothing left worth removing (2026-11-28)

Full report in `DEEP-AUDIT.md`. Live dumps, not manifest guesses: package,
cpuinfo, meminfo, alarm, power, jobscheduler, activity services, deviceidle,
`/proc/*/task`, logcat.

What it found:

- **No inert package remains.** 13 packages declare zero components; all are
  RRO overlays, shared libraries or providers loaded by other processes. The
  genuinely inert ones were already removed in Tiers 1–2.
- **No app alarms, no app jobs, no wakelocks.** Only `system_server` and
  `networkstack` schedule anything.
- **Load average ~12 is cosmetic.** Nine HiSilicon threads sit in `D`
  permanently (`mntn_thread`, `bbox_main`, `HDMIRX`, `CEC`, thermal). Real CPU
  pressure is PSI `some ≈ 5.8%` — the SoC is ~94% idle.
- **The real cost is memory churn under load**: ~150 process kills/hour, worst
  under YouTube + store + screensaver together. At idle there is no pressure
  (`MemAvailable` ~713 MB).
- **The clock is not a dream.** `mDreamsEnabledSetting=false`, yet
  `com.cvte.screensaver.service.ScreenSaverService` (a foreground service in
  `pictorial`) launches `ClockSaverActivity` directly, re-launching it after LMK
  kills it. `HOME` dismisses it and it stays down.

Three removal candidates were tested and rejected:

| Candidate | Why rejected |
|---|---|
| revert `pictorial` 7.7.2 → system 6.3.2.46 | both APKs bundle the same Seraphic/Zeasn/AdMob SDKs; the update only adds `libxcrash` |
| remove `com.huanglong.miracast` | `miracast` is compiled into `apiimpl` and `maxhub`; 9 MB that never runs |
| remove the 4 streaming apps | all in `/data/app` — they are user apps, not vendor bloat |

The remaining costs are architectural (a vendor SDK poll thread in 7 processes,
the cast stack, the screensaver) and each is the price of a visible feature.

### Final measured state (post-reboot)

| Metric | Value |
|---|---|
| Idle `MemAvailable` | 530–740 MB (varies with screensaver/scrcpy/launcher state) |
| `SwapFree` | 600–767 MB of 768 MB (zram, no thrash) |
| Storage `/data` | 0.9 GB used, 1.9 GB free (33%) |
| Install attempts since boot | **0** |
| Fake-APK downloads | none |
| OTA package | absent |
| Seraphic | absent for user 0 |
| Zeasn | present, running, no provider errors |
| Play Store | enabled, signed in, held by `playstore_guard` |
| YouTube TV | 5.30.340 genuine, plays |
| Tier 1 removals | 5 packages `installed=false` for user 0, persisted across reboot |
| Tier 2 removals | `com.google.android.apps.restore`, `com.cvte.tv.steward` — `installed=false`, persisted |
| Screensaver ad services | 4 components `disabled`, persisted across reboot |
| Blocked ad hosts | 20 (39-line hosts file) |
| Installed packages | 76 (was 84) |
| Deep audit | complete — no further removals justified (`DEEP-AUDIT.md`) |
| Default HOME | **Projectivy Launcher** (`com.spocky.projengmenu`), vendor launcher kept installed as fallback |
| Display refresh rate | **60 Hz** (was pinned at 20 Hz — biggest smoothness fix of the session) |
| Boot to first frame | **20.06 s median** (was 21.10 s), best 19.47 s |
| Boot animation | skipped — `nobootanim.rc`, was drawing black for 13 s |

### Display was running at 20 Hz — fixed to 60 Hz (2026-11-28)

The largest smoothness defect on this unit, and it was not a performance problem
at all: **the panel was being driven at 1080p20.**

Evidence from the vendor stack, before the fix:

```
mActiveModeId=2                 # 1920x1080 @ 20 Hz
mUserPreferredModeId=-1         # nobody had set a preference
mDefaultModeId=8                # 1920x1080 @ 120 Hz
SurfaceFlinger: activeMode vsyncRate=20.00 Hz
HWC: peak-refresh-rate 20.00 Hz
```

Every animation, scroll and transition on the TV was capped at 20 fps while the
panel advertised 20/30/60/120. The DisplayModeDirector's own votes allowed up to
60 Hz (`PRIORITY_DEFAULT_REFRESH_RATE -> max 60.0`), so the pin was below
DisplayManager — the HWC's preferred config — not an app request.

Fix (one command, persisted by `DisplayManagerSettings`):

```
adb shell cmd display set-user-preferred-display-mode 1920 1080 60
```

After: `mActiveModeId=6`, `mUserPreferredModeId=6`, `vsyncRate=60.00 Hz`.

**Measured result** on the launcher, foreground, 60 Hz:

| | 20 Hz | 60 Hz |
|---|---|---|
| Frames sampled | — | 417 |
| Janky frames | — | 1 (0.24 %) |
| 50th percentile draw | — | 12 ms |
| 90th percentile | — | 13 ms |
| 95th percentile | — | 14 ms |

12 ms median against a 16.7 ms budget, so the launcher genuinely sustains 60 fps.
At 20 Hz it had a 50 ms budget, which is why the defect was invisible to every
frame-statistic check and only showed up as "the TV feels sluggish".

Persistence verified across a full reboot, across the clock screensaver taking
foreground, and across a screen-off/on cycle. `mUserPreferredModeId` stays 6.

Revert: `adb shell cmd display set-user-preferred-display-mode 1920 1080 20`
(or `... 120` for the vendor default). This is a user preference, not a system
file — nothing to back up and no boot risk.

Note: `ignore_app_preferred_refresh_rate_request` is `true` on this build, so
apps cannot switch the panel themselves. Everything now runs at a fixed 60 Hz,
which also means 24p video plays with normal 3:2 pulldown instead of a mode
switch.

### Boot optimisation (2026-11-28)

Boot time reduced **21096 → 20060 ms (−1036 ms, −4.9 %)**, median of three boots,
best observed 19473 ms. Full method and every rejected experiment in
`BOOT-AUDIT.md` §8.

Two things survived measurement:

**1. Boot animation skipped.** There is no `/product/media/bootanimation.zip` on
this unit — `ro.prop.bootanim.path` points at a file that does not exist — so
`bootanim` was running a 60 fps black-screen render loop from 8.85 s to 22.3 s
at `ioprio rt 0` / `MaxPerformance`, competing with PMS scan and the launcher
draw. New file `/system/etc/init/nobootanim.rc`:

```
on init
    setprop debug.sf.nobootanimation 1

on boot
    setprop service.bootanim.exit 1
```

Backup: `vendor-rc\nobootanim.rc`. Revert: delete the file, reboot. Visually
identical — the animation was already drawing black.

**2. Fresh vdex for the launcher and SystemUI** (`cmd package compile -m verify
-f`). Not a tweak but a repair: see the trap below. This alone moved the median
from 21096 to 20426.

Rejected, each measured over 3 boots: `bootvideo` removal (22334 ms, slower),
CPU governor pinned to `performance` during boot (21071 ms, neutral),
`preloaded-classes` removal (unused by ART), `speed` AOT on launcher + SystemUI
(launcher 2153 → 2321 ms), and block I/O tuning with `read_ahead_kb=2048` +
scheduler `none` (22729 ms, clear regression — the vendor's `read_ahead=128` is
already correct).

Boot is now 5.3 s kernel, ~4 s zygote preload, ~3.7 s package scan, ~3.3 s system
services, ~3.0 s launcher. Remaining blocks are inside the boot image, inside
`system_server`, or bound by cold-cache reads on a 1.2 GHz A55.

### ART compilation: do not force full AOT

`cmd package compile -m speed` was measured on YouTube TV and Stark Store and
was **slower** in both cases (YouTube 1053–1160 ms vs 898–1120 ms; Stark grid
800–958 ms vs 637–784 ms cold start). On this eMMC the larger native image
costs more in page faults than it saves in JIT work. YouTube was returned to
`speed-profile`; Stark was reset to `verify`. Leave the vendor's compile
filters alone.

The same was confirmed on the boot path: `speed` on the launcher produced a
21.9 MB odex against a 111 KB stock one and made first frame **1.4 s slower**
(2153 → 2321 ms).

**Never delete an `oat/` directory.** It also holds the `.vdex`, the cached
verified dex. Removing it makes ART re-verify the whole APK on every launch —
measured as **+1.4 s** on the launcher (2153 → 3625 ms), with `dumpsys package`
showing no compiler filter and therefore looking correctly reverted.

Always revert a compile-filter change with:

```
adb shell cmd package compile -m verify -f <package>
```

This device ships 120 `.odex` files in `/system`; the launcher and SystemUI are
among the few that ship without one, which is why they are the slowest cold
starts and the only ones worth touching.

### Firmware audit (2026-11-28, read-only)

Full report in `FIRMWARE-AUDIT.md`, raw captures in `audit-20261128\`. Nothing
was changed. Headline findings: ADB is open on Wi-Fi as root with no auth; a
factory root binder service `cvte.at_sudo` is running with SELinux permissive;
`mmcblk0p50` is world-writable; Zeasn keeps a silent install/uninstall channel
whose hosts are not blocked; security patch 2024-09-05 and WebView 124 cannot
be updated; and the fake battery (`AC=false, level=0`) means background dexopt
and all platform maintenance jobs never run.

Fixes applied the same day (see the "Applied fixes" table in `FIRMWARE-AUDIT.md`):
ADB 5555 now accepts only the owner PC's MAC, the cable port and loopback
(`adb_guard`); `at_sudo` and the `chmod 777` lines are disabled; 16 more
vendor push/telemetry hosts are blocked (hosts file now 57 lines); the fake
battery reports mains power at boot (`battery_fix`); the camera log flood is
muted.

Round 2 (same day): ADB lock removed and adbd comes up as root on every boot;
**SELinux switches to enforcing 60 s after boot** (`selinux_enforce`);
Zeasn, Stark store, `cvte.industries` and the factory AT apps were removed for
user 0; `com.tvhome.modern`'s Home component was disabled so the Home key no
longer shows a chooser.

**Warning: black-screen boot.** If the vendor HomeActivity is disabled and
no other app resolves for `HOME` + `COMMON_HOME`, the boot hangs behind a black
screen with no Wi-Fi. Recover over the direct cable: give the TV an address
by DHCP (its Ethernet MAC is `B4:04:29:3C:B2:01`, not `E4:…`), then run
`adb root` and `pm enable com.cvte.tv.launcher.haumea/.ui.home.HomeActivity`.
Details are in the incident note in `FIRMWARE-AUDIT.md`.

### Projectivy Launcher as system HOME, with direct-boot bridge (2026-11-28)

The TV now boots to and returns to **Projectivy Launcher** (`com.spocky.projengmenu`,
v4.74) instead of the CVTE launcher (`com.cvte.tv.launcher.haumea`). The vendor
launcher stays installed and enabled as a fallback.

A plain "set default launcher" was not enough. CVTE's
`CvteHomeManager.getRealHomeIntent()` builds the HOME intent as
`MAIN + HOME + COMMON_HOME`, and only the vendor launcher declares
`android.intent.category.COMMON_HOME`. Projectivy does not, so it was never a
candidate no matter what the preferred activity or HOME role said. The visible
effect was the vendor launcher starting first, then Projectivy catching the
`com.cvte.tv.launcher.home` broadcast ~350 ms later and relaunching itself on
top.

Fix, two parts:

1. `/cdata/project_id/1/cvte.prop` line 87: `ro.CVT_EN_COMMON_HOME_INTENT=1` → `0`.
   That is the only definition of the prop on the device; init reads it at boot,
   so the vendor framework now builds `MAIN + HOME` without the extra category.
2. Point the preferred activity and the HOME role at Projectivy:

   ```powershell
   adb shell cmd package set-home-activity com.spocky.projengmenu/.ui.home.MainActivity
   ```

Result after part 1 + 2:

| Check | Before | After |
|---|---|---|
| `getprop ro.CVT_EN_COMMON_HOME_INTENT` | 1 | 0 |
| `cmd role get-role-holders android.app.role.HOME` | `com.cvte.tv.launcher.haumea` | `com.spocky.projengmenu` |
| `resolve-activity -a MAIN -c HOME` | `com.cvte.tv.launcher.haumea/.ui.home.HomeActivity` | `com.halah.homebridge/.BootHomeActivity` |
| HOME key from YouTube (logcat) | vendor START, then Projectivy START from uid 10004 | one START to Projectivy from uid 1000 |

That fixed the HOME key but **not the boot**. The framework starts the home
activity ~0.26 s after `ssm_user_starting`, about 3.3 s *before* user 0 is
unlocked, and during that window only `directBootAware` HOME activities are
candidates. Projectivy is not direct-boot aware, so it was not in the list at
all and the stored preference was never consulted — the vendor launcher won by
default and painted the first frame of every boot.

Part 3, the boot gap: `com.halah.homebridge`, a small privileged system app at
`/system/priv-app/HomeBridge/HomeBridge.apk` (source and build pipeline in
`homebridge\`). Its `BootHomeActivity` is `directBootAware` with a `MAIN` +
`HOME` + `DEFAULT` filter at `priority=1000`, so it is the first candidate
during the locked phase and wins that resolution. The activity draws nothing —
its window is translucent and `FLAG_NOT_FOCUSABLE` — and forwards to Projectivy
the moment `ACTION_USER_UNLOCKED` arrives.

Priority 1000 is required, not cosmetic: `chooseBestActivity()` returns the top
candidate without consulting the stored preferred activity whenever the top two
differ in priority, so a non-privileged app (priority clamped to 0) cannot win
the locked phase against the vendor launcher, and a bridge that ties at 0 loses
to it. The consequence is that the bridge also wins the post-unlock resolution,
which is why it forwards again on every HOME press instead of finishing. The
round trip is a few milliseconds, the window is invisible, and because it is not
focusable the keys keep going to Projectivy underneath.

Boot timeline after the fix (cold boot, 2026-11-28 23:35):

```
23:35:51.595  ssm_user_starting
23:35:51.855  wm_create_activity com.halah.homebridge/.BootHomeActivity
23:35:53.229  Unlocked CE storage for unsecured user 0
23:35:54.111  wm_create_activity com.spocky.projengmenu/.ui.home.MainActivity
```

No vendor activity is created at any point. Verified over two cold boots, plus
HOME from Settings and from a running app: `topResumedActivity` is Projectivy,
`mCurrentFocus` is Projectivy, and D-pad input moves Projectivy's selection
while the bridge sits in the home task.

The vendor launcher remains `installed=true`, `enabled=0` (default): launching it
manually still works and it still renders. If Projectivy is ever uninstalled the
bridge falls back to the first other HOME candidate, which is the vendor
launcher. One edge case: CVTE's `startTVOrHome()` returns early when its own
package is the top activity, so if the vendor launcher is ever opened explicitly,
HOME keeps it there until you leave it (BACK or launch another app). Normal
paths — boot and apps → HOME — go to Projectivy.

`home-projectivy.ps1` applies or reverts the whole thing:

```powershell
powershell -File home-projectivy.ps1            # apply (prop + bridge + preference)
powershell -File home-projectivy.ps1 -Status    # read-only check
powershell -File home-projectivy.ps1 -Revert    # vendor launcher, prop back to 1, bridge removed
```

Rebuild the bridge after changing its source:

```powershell
powershell -File homebridge\build.ps1
```

Revert manually:

```powershell
adb shell mount -o remount,rw /cdata
adb shell "sed -i 's/^ro.CVT_EN_COMMON_HOME_INTENT=0$/ro.CVT_EN_COMMON_HOME_INTENT=1/' /cdata/project_id/1/cvte.prop"
adb shell "mount -o remount,ro /cdata; sync"
adb shell mount -o remount,rw /
adb shell "rm -rf /system/priv-app/HomeBridge; sync"
adb shell mount -o remount,ro /
adb shell cmd package set-home-activity com.cvte.tv.launcher.haumea/.ui.home.HomeActivity
adb reboot
```

`/` is ext4 on `mmcblk0p42`, mounted `rw`, so the privileged install persists
across reboots but not across a firmware update.

The bridge targets Projectivy by component name (`BootHomeActivity.PROJECTIVY`).
If you ever switch to a different launcher, edit that constant, rerun
`homebridge\build.ps1`, and re-apply. Picking another launcher in Settings →
Home app alone will not stick, because the bridge is still the highest-priority
HOME candidate.

Original prop backup: `audit-home\cvte.prop.orig` (md5
`2bff38d390d90722e25edaef70594b71`), also on the device at
`/data/local/tmp/cvte.prop.bak`.

### Seal re-verification

`verify.ps1` was re-run after all post-backup changes: **56 verified, 0 corrupt,
0 missing**.
## YouTube TV ad-blocking attempt (2026-11-29) - outcome: blocked by design
## YouTube TV ad blocking (2026-11-29) - working

Goal: strip the pre-roll from the official app (com.google.android.youtube.tv
5.30.340) on the wire, without replacing the app.

Supersedes the earlier "blocked by design" note: the trust problem was solved,
and the pre-roll is now removed end to end.

### Trust: Cobalt reads its own bundled roots

libcobalt.so does not use any Android CA store. It loads PEM roots from
`assets/ssl/certs/*.0` **inside its own base.apk** (133 files). That is why
`/system/etc/security/cacerts` and `/apex/.../cacerts` changed nothing for it.

Fix: rebuild base.apk with the lab CA added to `assets/ssl/certs` and
**bind-mount it over the installed base.apk**:

```
mount --bind /data/local/tmp/base-labca.apk <pm path base.apk>
```

PackageManager keeps the cached Google signature (it never re-reads the
replaced file), so GMS and the package manager stay satisfied. The asset
reader sees the extra root. `yt-patch\mkasset.ps1` rebuilds the APK
(`resources.arsc` and `classes.dex` must stay STORED and 4-byte aligned,
`zipalign -f -p 4` afterwards).

Controls: `base-nocerts.apk` (roots removed) aborts with SIGABRT inside
libcobalt.so; `base-labca.apk` completes every handshake.

### Where the pre-roll lives

The player is Cobalt using onesie/UMP over `POST /initplayback` and SABR
`POST /videoplayback`. There is no separate ad call to block:

- `POST /initplayback` returns `application/vnd.yt-ump` with the content
  streams (0-3) **and the pre-roll** (streams 4-8, a different video id, plus
  its own `MEDIA_HEADER`/`MEDIA`/`MEDIA_END`, `PLAYBACK_START_POLICY`,
  `NEXT_REQUEST_POLICY` and format metadata).
- Later SABR responses re-inject the ad on their own onesie session
  (`id=o-...`, `ctier=L`), independent of the content session.
- The ad is decided server-side: the initplayback request protobuf (6125 B)
  has no client-side ad switch, and stripping `oad`/`ovd`/`oaad`/`oavd` from
  the URL changes nothing.

UMP framing is `[type varint][size varint][payload]`. Types seen: 10
ONESIE_HEADER, 11 ONESIE_DATA, 12 onesie data variant, 20 MEDIA_HEADER,
21 MEDIA, 22 MEDIA_END, 35 NEXT_REQUEST_POLICY, 42 FORMAT_INITIALIZATION_METADATA,
47 PLAYBACK_START_POLICY, 52/53/58 server state. MEDIA_HEADER payload is
protobuf `1=stream index, 2=video id, 3=itag`; MEDIA/MEDIA_END payloads start
with the 1-byte stream index.

### The filter

`Mitm.filterUmp(byte[], anchor, mediaMode)` in
`yt-inspect\proxy\src\Mitm.java`:

- parses the whole body into parts, resolves the content video id (from
  initplayback's first MEDIA_HEADER, then from the id learned at
  initplayback for every SABR response);
- treats every MEDIA_HEADER whose video id differs as an ad stream;
- `mediaMode=false` (initplayback): drops ad headers, media, end markers and
  every policy/format part that mentions an ad id;
- `mediaMode=true` with `-Dumpmedia=dropstream`: drops the ad stream
  completely (header, media, end) plus ad-referencing policy parts. The
  response that carried only the ad becomes the policy-only tail
  (35/47/52/53/58), which the client tolerates.
- `-Dumpmedia=dropmedia` (header+end kept, media dropped) makes the client
  abort playback after ~9 s - do not use it.

Because the client retries the ad request ~10-40 times, the proxy remembers
the ad onesie id and serves the cached policy-only body from memory
(`AD_SESSIONS`), so only the first ad response is downloaded. The cache is
cleared whenever a new content id is learned.

### Verified result

- Pre-roll dropped, content starts immediately, `el=adunit` stats = **0**.
- `dQw4w9WgXcQ` played 0 -> 252.2 s (full duration), then auto-advanced;
  the next video (`__6sIqZk-DA`) also started with its ad dropped.
- In-feed/search ads are stripped separately from the JSON responses
  (`stripAds`, `removeAdItems`).
- 2160p/HDR10 playback still works; media is relayed, not re-encoded.

### Operating it

```
D:\projects\tv-backup\yt-adblock.ps1 start    # proxy + adb reverse + CA + bind mount + iptables + restart app
D:\projects\tv-backup\yt-adblock.ps1 status
D:\projects\tv-backup\yt-adblock.ps1 stop     # full stock restore
```

`start` is idempotent and re-applies everything that does not survive a
reboot (iptables redirect, adb reverse, the bind mount, the proxy process).
The CA files in `/system` and `/apex` do persist.

Requirements: PC on, TV reachable at 192.168.1.45:5555 with adbd root,
`yt-patch\base-labca.apk` present at `/data/local/tmp/base-labca.apk`,
`/data/local/tmp/ca.pem` present, proxy classes compiled
(`javac -d classes src\Mitm.java`).

### Restore

`yt-adblock.ps1 stop` returns the device to stock: nat table flushed, udp/443
reject removed, CA files deleted from both stores and the user keychain,
base.apk unmounted, http_proxy cleared, adb reverse removed, proxy stopped.
`yt-patch\restore-final.sh` does the same from the device side and prints the
verification counters (sys=145 apex=145, user=0, proxy=null, redirects=0,
base.apk=8262729 bytes).

---

### Documentation corrections (2026-11-30)

Three stale identifiers had spread through the docs: an old folder name, an old
device address, and a toolchain path that only ever existed on another machine.
Nothing on the TV and nothing under `images\` changed; this entry records the
drift and the correct values. Earlier entries above are left exactly as written -
they are history, per the append-only rule.

| What | Old value in some commands | Correct value |
|---|---|---|
| Project folder | `D:\projects\tv-backup` | `D:\Projects\tv-fullteck` |
| TV Wi-Fi serial | `192.168.1.45:5555` | `192.168.1.22:5555` |
| adb binary fallback | `C:\Tools\android-re\sdk\platform-tools\adb.exe` | `..\tools\platform-tools\adb.exe` |

- **Folder.** The working tree was renamed from `tv-backup` to `tv-fullteck`. Any
  command block above that starts with `D:\projects\tv-backup\...` will not
  resolve; read it as `D:\Projects\tv-fullteck\...`.
- **Serial.** `192.168.1.45:5555` is not this TV. It answers on
  `192.168.1.22:5555` over Wi-Fi and `192.168.42.2:5555` over the direct cable.
  `yt-adblock.ps1` still hardcodes the old address, so run `adb devices` first.
- **Toolchain.** `C:\Tools` does not exist on this machine. The only working SDK
  root is `D:\Projects\tools\`; the hardcoded
  `C:\Program Files\Eclipse Adoptium\jdk-21.0.13.10002-hotspot` is also absent,
  so `build.ps1` scripts need `JAVA_HOME` set before they will run.

Corrected in place (operational text only): `TV-YouTube-AdBlock-2026-11-29.md`,
`Fulltech-TV-Project-Story-Day1-to-Now.md`, `BOOT-AUDIT.md`, and `AGENTS.md`.

Verified: `Test-Path` on `D:\Projects\tv-fullteck`,
`D:\Projects\tools\platform-tools\adb.exe`,
`D:\Projects\tools\android-sdk\build-tools\35.0.0` and
`D:\Projects\tools\android-sdk\platforms\android-34\android.jar` - all True;
`C:\Tools` and the Adoptium JDK path - both False.

**Revert:** documentation only - delete this section.

---

### Script correctness sweep (2026-11-30)

PC-side only. No command in this section was sent to the TV, and nothing under
`images\`, `meta\` or `logs\` was written.

**What was wrong.** The backup, restore and measurement scripts had failure
modes that reported success: a dropped stream was fatal instead of retried, a
failed dump still exited 0, a good manifest could be overwritten by an empty one,
and `dd` results were logged without checking size or exit code. The restore
mount guard could both miss a mounted partition and refuse an unmounted one. Two
scripts wrote to `D:\projects\tv-backup\`, which does not exist.

| File | Defect | Fix |
|---|---|---|
| `backup.ps1` | `-Phase all` wrote `manifest_all.csv` three times; only the userdata set survived | writes `manifest_critical.csv`, `manifest_system.csv`, `manifest_userdata.csv` |
| `backup.ps1` | failed/short partitions were counted nowhere and the run exited 0 | `$script:failed` collected, exit 2, no empty manifest export |
| `backup.ps1` | a clean EOF before the expected size was treated as fatal | retries it like a stall, up to 5 attempts |
| `backup.ps1` | GPT/boot-area `dd` output logged `OK` at any size or exit code | compared against `count * 512`, failures recorded |
| `backup.ps1` | `-Only` left `manifest_<phase>.csv` stale and a missing name exited 0 | manifest row merged, missing name exits 1 |
| `backup.ps1` | metadata progress total said 17 for 20 writes | 20 |
| `backup.ps1` | device `sha256sum` output not trimmed | trimmed before compare |
| `restore.ps1` | mount check matched `mmcblk0p3` inside `mmcblk0p33`; dm-mounted Class B partitions can be absent from `mount` | anchored `/proc/mounts` match; Class B refused while booted |
| `restore.ps1` | stderr never drained (deadlock risk), `dd` exit code ignored | both pipes drained, non-zero exit aborts |
| `restore.ps1` | no `-Serial`; device hash not trimmed | parameter added, hash trimmed |
| `verify.ps1` | a read error or empty `sha256` threw past the counters and could exit 0 | counted as bad, exit 2 |
| `watch.ps1` | ETA 0 rendered `00:00` while `backup.ps1` rendered `--:--` | `--:--` |
| `progress.ps1` | 46 rows at 30 px were drawn into a 520 px form; past ~6 invisible | 6-row window paged around the current partition |
| `bootloop.ps1` | wrote to dead `D:\projects\tv-backup\`; header only when absent; tag unquoted; fixed sleeps read the previous boot | repo-local CSV, header on empty, quoted tag, `sys.boot_completed` poll |
| `yt-adblock.ps1` | serial `.45`; dead `C:\Tools`/`D:\projects` paths; supervisor overwritten while running | `.22` + `-Serial`; paths from `$PSScriptRoot`/`JAVA_HOME`; stop before push |
| `cleanup-pass2.ps1` | mojibake; unchecked adb; offline device printed success | ASCII, path check, `boot_completed` guard exits 3 |
| `home-projectivy.ps1` | dead `C:\Tools` fallback; unchecked bridge APK push | fallback removed, push failure exits 2 |
| `yt_adblock.sh` | status grepped `realm 0x7` but iptables prints `0x00000007`; `apk_off` trusted an empty `PATCHED_SIZE` | `0x0*` match; size must be greater than 0 |

**Verified.**

- `[System.Management.Automation.Language.Parser]::ParseFile` on all nine edited
  `.ps1` files: `PARSE OK` each.
- `powershell -File verify.ps1`: `verified: 56   corrupt: 0   missing: 0`,
  exit 0 — the sealed set still matches its manifests.
- `sh -n yt-inspect\device\yt_adblock.sh`: exit 0.
- `javac --release 8` for `Mitm.java` and the four app trees: exit 0 (details in
  the `8c1f3ac` entry above).

**Revert:** PC-only. `git revert` the commit titled
"Fix backup/restore/measurement scripts and device-state paths". There is no
device state to undo.

---

### Panel set to 1920x1080 @ 120 Hz (2026-11-30)

The TV was pinned to 60 Hz by a user preference. The panel exposes no 4K mode at
all, so the highest real configuration is 1080p120.

Measured modes (`dumpsys display` -> `mSupportedModes`, display 0):

```
1280x720  @ 20, 30, 60, 120
1920x1080 @ 20, 30, 60, 120
```

Before:

```
cmd display get-user-preferred-display-mode -> 1920 1080 60.0
settings get system min_refresh_rate        -> null
settings get system peak_refresh_rate       -> null
mActiveSfDisplayMode -> 1920x1080, vsyncRate=60.0
```

Change (three commands; the first alone did not raise the render cap, the TV
stayed at 60/20 Hz until the minimum was pinned):

```
adb shell cmd display set-user-preferred-display-mode 1920 1080 120.00001
adb shell settings put system peak_refresh_rate 120
adb shell settings put system min_refresh_rate 120
```

After:

```
cmd display get-user-preferred-display-mode -> 1920 1080 120.00001
settings get system min_refresh_rate        -> 120
settings get system peak_refresh_rate       -> 120
mActiveSfDisplayMode -> 1920x1080, vsyncRate=120.00001
dumpsys SurfaceFlinger -> VSYNC period: 8333333 ns
```

The exact `120.00001` matters: the HAL reports the mode as `120.00001`, and a
preference of `120` matched no mode (`mUserPreferredModeId=-1`) until the value
matched the float. `min_refresh_rate=120` pins the panel there instead of letting
it idle down to 20 Hz.

Persistence: `cmd display` and `settings` are both persistent stores, so the mode
survives reboot by design. Not reboot-tested in this session.

**Revert:**

```
adb shell cmd display set-user-preferred-display-mode 1920 1080 60
adb shell settings delete system peak_refresh_rate
adb shell settings delete system min_refresh_rate
```

Then confirm `get-user-preferred-display-mode` returns `1920 1080 60.0` and
`dumpsys SurfaceFlinger | grep "VSYNC period"` returns `16666667 ns`.

**ADB address.** The TV came back on the network at `192.168.1.45:5555`, not
`.22`; the lease moved. All script defaults now use `.45`, and `AGENTS.md` says
the address is DHCP, so run `adb devices` first. The older `.22` entries above are
history, not current state.

### Console-style home screen, preview install (2026-11-30)

`launcher\` (`com.tvhome.modern`) was rewritten as a console-style home (plan:
`plan1.md`): one row of 16:9 app tiles with the focused one pinned at the left
anchor, a system row (HDMI 1-3 with live signal state, screen share, network,
settings), a Windows-tray style network icon (Wi-Fi bars from RSSI / RJ45 /
offline), a slowly drifting tinted background, and calm synthesised UI sounds.

Installed as a **normal app only** - the `HOME` category is *not* in the manifest
yet, so HOME still resolves through `homebridge` to Projectivy and no chooser can
appear. Open it with:

    adb shell am start -n com.tvhome.modern/.HomeActivity

Device changes: `adb install -r launcher\tvhome.apk` (versionCode 2) and
`pm grant com.tvhome.modern android.permission.ACCESS_FINE_LOCATION` (so the
network name can be shown).

Measured on the TV (`dumpsys gfxinfo ... framestats`, 2 right presses):

| Build | Delivered frame interval | Notes |
|---|---|---|
| background rendered on UI thread | 81 ms median | 134 % CPU - rejected |
| background on worker thread, 256x144, no shadows/grain | 17.1 ms avg (58 fps), 5 gaps > 25 ms | kept |

Issue-draw time stays ~14 ms even with background, focus ring and tile redraws
disabled (`setprop debug.tvhome.flags 14`), so the remaining cost is the
compositor's pacing on this 120 Hz panel, not the launcher's drawing.

#### Revert

    adb uninstall com.tvhome.modern
    adb shell setprop debug.tvhome.flags 0    # only if it was set while testing

### Console home v2: PS5-style layout, and the "Back twice goes to Projectivy" finding (2026-11-30)

What changed (same package `com.tvhome.modern`, reinstalled with `adb install -r launcher\tvhome.apk`):
square icon row with the focused tile's name beside it, two tabs (Applications / Entrees & systeme,
UP/DOWN switches), the focused app's artwork blurred full-screen behind everything (cross-fade 700 ms,
slow drift, rendered on the background thread at 256x144), big title + white "Ouvrir" button + glass info
cards (version / last update; HDMI signal; Wi-Fi name and IP).

Measured while navigating (`dumpsys gfxinfo`, 616 frames): 50th 36 ms / 90th 40 ms, GPU 50th 7 ms.

Back-button finding: after a burst of real-remote BACK presses the TV jumped to Projectivy. Logcat shows the
start came from Projectivy itself, not from the launcher finishing:

    START u0 {act=MAIN cat=[HOME,LEANBACK_LAUNCHER] cmp=com.spocky.projengmenu/.ui.home.MainActivity}
          ... from uid 10004 (com.spocky.projengmenu)

`enabled_accessibility_services` = `com.spocky.projengmenu/...ProjectivyAccessibilityService`
(capabilities=9: window content + key filtering). The launcher consumes BACK; 8 injected BACKs via
`input keyevent 4` do not reproduce it, so Projectivy reacts to the physical remote only. Not changed yet.

Revert: `adb uninstall com.tvhome.modern` (nothing else on the device was modified).

### Console home is now HOME and the boot screen; Projectivy stood down (2026-11-30)

What was wrong: HOME always went to Projectivy (`homebridge` 1.3 hardcoded it), and at boot
`projectivy_guard.sh` re-enabled Projectivy's accessibility service and opened Projectivy ~9 s after the
bridge had already shown the console home:

    18:27:49 START cmp=com.tvhome.modern/.HomeActivity from uid 10047 (homebridge)
    18:27:58 START cmp=com.spocky.projengmenu/.ui.home.MainActivity from uid 0 (projectivy_guard)

That service also opens Projectivy after a burst of BACK presses on the real remote (entry above).

What was changed:

| Item | Before | After |
|---|---|---|
| `/system/priv-app/HomeBridge/HomeBridge.apk` | 1.3, sha256 `3490fef7...2dbe` | 1.4, sha256 `641977bc...e0b4`: forwards to `com.tvhome.modern` if installed, else Projectivy, else any other HOME |
| `/system/bin/projectivy_guard.sh` | sha256 `b79a589e...c227` | sha256 `83f1061f...f5f`: if `com.tvhome.modern` is installed, turns Projectivy's accessibility service off and exits |
| `secure enabled_accessibility_services` | Projectivy service | `null` (set by the guard at each boot) |

Kept installed and enabled: Projectivy and the vendor launcher (fallbacks; the vendor HOME was not touched).
The previous files are in the repo as `homebridge\homebridge.apk.orig-v1.3` and
`vendor-rc\projectivy_guard.sh.orig`, and on the TV as `/data/local/tmp/HomeBridge-1.3.orig.apk`.

Verification after reboot: `sys.boot_completed=1`, `topResumedActivity=com.tvhome.modern/.HomeActivity`,
accessibility services `null`. HOME from Spotify -> `com.tvhome.modern/.HomeActivity`; 8 x BACK stays there.

Quick revert (old behaviour returns at the next boot): `adb uninstall com.tvhome.modern` (homebridge falls
back to Projectivy; the guard re-arms Projectivy because the console package is gone).

### Revert

    adb root
    adb remount
    adb push homebridge\homebridge.apk.orig-v1.3 /system/priv-app/HomeBridge/HomeBridge.apk
    adb push vendor-rc\projectivy_guard.sh.orig /system/bin/projectivy_guard.sh
    adb shell chmod 644 /system/priv-app/HomeBridge/HomeBridge.apk
    adb shell chmod 755 /system/bin/projectivy_guard.sh
    adb shell chown root:shell /system/bin/projectivy_guard.sh
    adb reboot

### Repository reorganised into folders (2026-11-30)

No device change. Files moved, names unchanged; older entries above use the old paths.

| Old | New |
|---|---|
| `backup.ps1`, `restore.ps1`, `verify.ps1`, `watch.ps1`, `progress.ps1` | `scripts\backup\` |
| `home-projectivy.ps1`, `yt-adblock.ps1`, `cleanup-pass2.ps1` | `scripts\device\` |
| `bootloop.ps1` / `boot-runs.csv` | `scripts\measure\` / `bench\boot-runs.csv` |
| `launcher\`, `homebridge\`, `tv-sources-app\`, `tv-hdmi-tiles\` | `apps\...` |
| `*-AUDIT.md`, `plan*.md`, `progress.md`, project story, ad-blocker write-up | `docs\` |
| `audit-20261128\`, `audit-home\` | `evidence\...` (the stray `audit-20261128$f.png` is now `evidence\audit-20261128\stray-capture.png`) |
| `apks-original\`, `apks-new\`, `smarttube\` | `apks\original\`, `apks\new\`, `apks\smarttube\` |
| `wallpaper\` | `wallpapers\device-orig\` |

Unchanged on purpose: `images\`, `meta\`, `logs\` (restore point), `vendor-rc\`, `yt-inspect\`, `yt-patch\`
(its scratch scripts hardcode their own paths). Scripts now resolve the repo root as `$PSScriptRoot\..\..`.
Verified: all nine scripts parse; `scripts\device\home-projectivy.ps1 -Status` runs and reads the TV.
`.gitattributes` keeps `*.sh` / `*.rc` LF so device scripts survive a Windows checkout.

### Console home 3.0: Settings screen, minimal PS5-style home, idle time from Settings (2026-11-30)

What changed on the TV:

| Item | Change |
|---|---|
| `com.tvhome.modern` 3.0 | new **Réglages** screen (tile in *Entrées & système*): idle screen (start after 1-30 min / never, TV standby 30 min-4 h / never, animated sky, prayer times, Hijri date, brightness, preview), sounds (on/off, level, start-up chord), display (12/24 h, date, animated background, particles, app artwork), network (Wi-Fi on/off, name, IP, signal), system (model, Android, free storage/memory, uptime) |
| home | minimal redesign: light-weight title, one meta line, no info cards; text tabs with a sliding underline; floating light particles (90, three depths, parallax on moves); two flowing light ribbons in the background |
| target SDK | 34 -> **28**, the last level whose apps may call `WifiManager.setWifiEnabled` |
| app-op | `appops set com.tvhome.modern WRITE_SETTINGS allow` (hour format mirrored into `system time_12_24`) |
| `/system/bin/tv_idle.sh` | sha256 `2f8c034f...8dc8` -> `a66c65e7...9e85`: reads `dream_min` / `sleep_min` from `/data/data/com.tvhome.modern/shared_prefs/settings.xml` every loop, 0 = never; defaults 3 / 60 as before |

Bug fixed on the way: the background thread painted into a bitmap the RenderThread could still be
uploading (two-buffer swap), which tore the frame - a hard-edged rectangle in a screenshot
(brightness 12 -> 69 within 4 px at y 352, gone 6 s later). Now a ring of 4 buffers.

Verified: Settings change (RIGHT/LEFT on "Démarrer après") lands in `settings.xml` and in
`content query --uri content://com.tvhome.modern.settings/all`; `tv_idle.sh` passes `sh -n` on the TV and its
`pref()` parser returns `5` from a test file; service `running` after restart. Frames while navigating
(643 frames): 50th 36 ms / 90th 44 ms, GPU 50th 7 ms - unchanged by the particles.
Not tested from here: the Wi-Fi switch (turning Wi-Fi off would drop this adb session).

### Revert

    adb install -r -d <previous tvhome.apk>          # or: adb uninstall com.tvhome.modern
    adb shell appops set com.tvhome.modern WRITE_SETTINGS default
    adb root; adb remount
    adb push vendor-rc\tv_idle.sh.orig /system/bin/tv_idle.sh
    adb shell "chmod 755 /system/bin/tv_idle.sh; chown root:shell /system/bin/tv_idle.sh; stop tv_idle; start tv_idle"

### Idle screen 1.2: soft animated sky that follows the sun, settings from the console home (2026-11-30)

Found first: the TV ran `com.local.tvsources` **1.1 (versionCode 3)**, installed 2026-11-30 17:47, whose
source is not in this repo (it added `BackdropView`, `StageView` and `Ease`; every other class matches the repo
method for method). Its APK is kept as `apks\original\com.local.tvsources-1.1-vc3-installed.apk`
(sha256 `c841db05...4f99`). The repo version is now 1.2 (versionCode 4) so it installs over it.

What changed (`apps\tv-sources-app`):

- `SkyView`: the sky colours follow the real sun over Rabat (`PrayerTimes.sunPos`: night, twilight, blue hour,
  sunrise/sunset, golden hour, a softened day); a warm glow where the sun is; four broad veils of light that take
  minutes to cross; soft twinkling stars at night. Painted at 160x90 on a worker thread and stretched with
  filtering, so nothing in the background has an edge. Ring of four buffers (no tearing).
- `ClockDream` reads the console home's Settings through `content://com.tvhome.modern.settings/all`:
  animated sky, prayer times, Hijri date, brightness (veil 0 / 25 / 50 %), 12/24 h. The text block drifts on a
  16-minute loop (about 1 % of the screen) for the panel; secondary text is lighter and shadowed for the day sky.
- Test hook: `adb shell setprop debug.tvsources.sky_hours N` shifts the sky by N hours (0 = normal).

Measured on the TV while the screensaver runs: 306 frames, 50th 14 ms / 90th 20 ms, GPU 50th 7 ms.
Screenshots checked at dusk, night and day (`sky_hours` -2, 0, 16).

### Revert

    adb uninstall com.local.tvsources
    adb install apks\original\com.local.tvsources-1.1-vc3-installed.apk
    adb shell settings put secure screensaver_components com.local.tvsources/.ClockDream

### CI: four checks on every push (2026-11-30)

No device change. `.github/workflows/ci.yml` + `scripts/ci/`:

1. **Apps build** - launcher, homebridge, screensaver through aapt2 -> javac -> d8 -> zipalign -> apksigner
   (throwaway CI key), plus a check that every manifest component class was compiled; the boot-animation
   generator must compile too.
2. **PowerShell** - all 34 `.ps1` parse; ASCII, or UTF-8 with BOM (three app scripts carry French UI strings
   behind a BOM; `cleanup-pass2.ps1` keeps its documented exemption); header comment and no dead
   `C:\Tools\android-re` path under `scripts\` and `apps\`.
3. **Device scripts** - LF only, `#!/system/bin/sh`, `sh -n`, shellcheck errors, and every init service's
   script has a copy in the repo.
4. **Hygiene** - no file over 95 MB, no private keys or held-back credential dumps, README.md append-only
   against the previous push, and the 51 tracked `images\` files still match `meta\SHA256SUMS.txt`.

All four passed locally before the first push (job 4: 51 images verified, 2 min 49 s).

Also added: `apps\bootvideo\` (start-up animation generator, `BootAnim.java` + `make.ps1`); the video itself is
not encoded or installed yet.

### Repository NOT made public: account tokens in the YouTube traffic dumps (2026-11-30)

Pre-publication scan of the whole history (`git log --all`): 2031 tracked files under `yt-inspect\proxy\dump*\`
are raw MITM captures of the TV's YouTube traffic. 7 of them hold **Google OAuth refresh tokens with real values**
(`refresh_token` followed by 20+ characters; counted, not printed), in history since `ca4811d` (2026-11-29).
50 files mention `refresh_token`, 20 `SAPISID`, 13 `LOGIN_INFO`. A refresh token stays valid until revoked.
No private keys, Wi-Fi keys or held-back dumps (`meta\*WifiConfigStore*` etc.) are tracked; author emails are
GitHub noreply or `yassine@local`.

Decision: the repository stays **private**. Making it public needs, in order: revoke the TV's YouTube/Google
sessions (Google account > Security > Your devices), purge `yt-inspect/proxy/dump*` from all history
(`git filter-repo --path-glob 'yt-inspect/proxy/dump*' --invert-paths`), force-push, then change visibility.
CI job 4 now detects these credential shapes and fails until that is done.

### Correction: no OAuth tokens in the dumps; CI check 5 scans the whole history (2026-11-30)

The entry above ("Repository NOT made public") was wrong about the tokens. The 7 matches were
`refresh_token:c.<field>` in YouTube's minified JavaScript, not tokens; the three `POST /o/oauth2/token` captures
are all `"error"` responses. Re-checked across every tracked dump: 0 values for SID, HSID, SSID, APISID, SAPISID,
`__Secure-*PSID`, LOGIN_INFO; 0 `Authorization` headers; 0 Gmail addresses; one anonymous `VISITOR_INFO1_LIVE`.
The hygiene rule now matches real token shapes only (`1//0...`, `ya29.`). `.env` is git-ignored.

New CI check 5 (`scripts/ci/check-secrets.sh`): every line ever added on every branch, against private keys,
Google OAuth tokens and session cookies, GitHub/AWS/Slack/Stripe/OpenAI-style keys and Wi-Fi keys, plus any
committed `.env`. Current history (25 commits): clean. Negative test in a scratch repo: a GitHub token and a
`1//0` token that were committed and then deleted, and a committed `.env`, were all reported.

Still personal or third-party before going public: one Google account e-mail (54 times) in
`evidence\audit-20261128\hunt\content_observers.txt`, `hunt\jobs.txt`, `raw\jobs_full.txt`; per-unit data in
`images\securestore.img` (9788 non-zero bytes) and `images\factorydata.img` (1528); 45 third-party or patched APKs.

### Idle screen 1.3: the serif-clock design back, now from source and following Settings (2026-11-30)

Request: the idle screen should be the design installed as 1.1 (serif rolling clock, Arabic date, prayer
timeline with bead, hills under a living sky), not 1.2's soft sky. 1.1's source was never committed, so it was
recovered from `apks\original\com.local.tvsources-1.1-vc3-installed.apk` with jadx 1.5.1 (already on this PC,
`%TEMP%\opencode\build\jadx`): `BackdropView`, `StageView`, `Ease` and its fonts (Fraunces, Amiri + OFL texts)
are now in `apps\tv-sources-app`. Decompiler placeholders fixed by hand, checked against
`preview\screensaver.template.html`: the `?? r3` local in `StageView.setTime`, `r5` = low colour byte in
`mix`/`blend`, `r6` = the 480 s mist phase, `r0`/`r5` in the hour angle = `(double) j` / `sun[1]`; the two
bead-progress divisions are now floating-point (the decompiled form divided longs).

New in 1.3 (versionCode 5) over 1.1: Settings from the console home - 12/24 h (`hh:mm`, the roller has five
slots), prayer timeline on/off, Hijri date on/off, brightness veil 0/25/50 %, still sky when "Ciel animé" is off.
`SkyView` (1.2) removed.

Verified on the TV: screenshot matches 1.1's layout with the current settings (12 h, very soft); frames while
dreaming 50th 17 ms / GPU 11 ms; no crash from `com.local.tvsources` (the only crash in the buffer is Spotify's
boot receiver, `ForegroundServiceDidNotStartInTimeException`, unrelated). Other components re-checked by hash:
home 3.0, homebridge 1.4 (`641977bc...`), `tv_idle.sh` (`a66c65e7...`), `projectivy_guard.sh` (`83f1061f...`).

### Revert

    adb install -r -d apks\original\com.local.tvsources-1.1-vc3-installed.apk

### Spotify and Stremio may run in the background again (2026-11-30)

What was wrong: both apps had the app-ops `RUN_ANY_IN_BACKGROUND` and `RUN_IN_BACKGROUND` set to `ignore`
(not set by any script in this repo; vendor policy or a Settings toggle). Effects in
`dumpsys activity exit-info com.spotify.tv.android`: the 19:32 boot crash
`ForegroundServiceDidNotStartInTimeException` (its media service could not start), and repeated kills.
They were the only two third-party apps restricted.

Changed:

    adb shell cmd appops set com.spotify.tv.android RUN_ANY_IN_BACKGROUND allow
    adb shell cmd appops set com.spotify.tv.android RUN_IN_BACKGROUND allow
    adb shell dumpsys deviceidle whitelist +com.spotify.tv.android
    (same three for com.stremio.one)

Verified: `cmd appops get` reads `allow` for both ops on both apps; both are on the deviceidle whitelist.
Still to verify: that it survives a reboot (the vendor may re-apply it). "Too many empty procs" kills of an idle,
non-playing Spotify are normal Android cache trimming and are not prevented on purpose.

### Revert

    adb shell cmd appops set com.spotify.tv.android RUN_ANY_IN_BACKGROUND ignore
    adb shell cmd appops set com.spotify.tv.android RUN_IN_BACKGROUND ignore
    adb shell dumpsys deviceidle whitelist -com.spotify.tv.android
    (same three for com.stremio.one)

### History scrubbed of one account e-mail; repository made public (2026-11-30)

Before publishing, the only personal data the scans found was one Google account e-mail (54 times) in three
device-audit dumps. Those three files were removed from every commit on `main` and `screensaver`
(`git filter-branch --index-filter 'git rm --cached ...'`, old and new paths), are kept on disk, and are now
git-ignored. Verified: 0 commits of the rewritten history contain the address. Commit ids before this point
changed (e.g. `ca4811d`, `35bd557` named in older entries now have new ids; same content minus the 3 files).

Published as-is by decision: the partition images under `images\` (including per-unit data in
`securestore.img` and `factorydata.img`) and the third-party APKs.

### Console home 4.0 (TV-standard layout), Langue, start-up video live (2026-11-30)

Design: impeccable run (`PRODUCT.md`, surface brief `.impeccable/surfaces/...homeactivity...md`, seed
`c90cb05b4a67edd7`). The family chose "Le standard des TV" over the rolled direction; craft bar PS5 home +
Steam Big Picture.

Home (`com.tvhome.modern`, installed with `adb install -r apps\launcher\tvhome.apk`):
- featured area about the focused item (title, one meta line, Ouvrir / Afficher / Reprendre); "Récents" row of
  16:9 banners ordered by last use; "Entrées et fonctions" row with HDMI 1-3 (live signal, amber lamp), Partage
  d'écran, Réseau, Réglages, Langue, Téléviseur; both rows always on screen.
- "En cours" line when a named app is playing (media sessions via a notification listener that reads no
  notifications).
- Réglages > Langue: Français / English for the home and Réglages (`L.t(fr, en)` on every label); "Langue du
  téléviseur" opens the system picker. Arabic deferred (needs a right-to-left layout).
- Grants: `appops set com.tvhome.modern GET_USAGE_STATS allow`,
  `cmd notification allow_listener com.tvhome.modern/com.tvhome.modern.MediaListener`.
- Fix: `AuroraView` could run two drawing threads after a quick pause/resume, crashing in Skia
  (`SIGSEGV ... SkCanvas::attemptBlurredRRectDraw`, tombstone 22:11:32); now one thread at a time.
  Stress (3x Home / Réglages / Back): 0 crashes.
- Measured while navigating: 119 frames, delivered 59 fps (median interval 16.6 ms, 1 gap > 25 ms).

Start-up video: the vendor player only plays when `service.bootop.type=bootvideo`; the firmware leaves it at
`bootanim` (log: "property is not bootvideo"). New `/system/etc/init/bootvideo_on.rc` (sha256 `42640b23...a0f3`)
sets it at early-init. Video `/data/local/bootvideo.mp4` (sha256 `b89d7ba7...b19c`, from `apps\bootvideo`), also
copied to `/data/local/strbootvideo.mp4`, the player's slot for waking from standby (not verifiable remotely).
Verified after reboot: player started at 2.2 s, its UI thread at 6.1 s, 5.3 s CPU by 13.7 s (before: exited at
once); `boot_progress_enable_screen` 15.9 s; HOME = `com.tvhome.modern`.

Spotify / Stremio background app-ops: still `allow` after two reboots.

Power-off sound: standby test log shows no app starting audio at screen-off (audio HAL only logs
`screen_state=off`); the firmware sends HOME at standby, which homebridge forwards twice. Cause not found yet.

### Revert

    adb install -r -d <previous tvhome.apk>
    adb shell appops set com.tvhome.modern GET_USAGE_STATS default
    adb shell cmd notification disallow_listener com.tvhome.modern/com.tvhome.modern.MediaListener
    adb root; adb remount
    adb shell rm /system/etc/init/bootvideo_on.rc /data/local/bootvideo.mp4 /data/local/strbootvideo.mp4
    adb reboot

### Home design recorded: DESIGN.md, finish review (2026-11-30)

`DESIGN.md` (north star "Le salon du soir", chosen by the user) and `.impeccable/design.json` describe the built
home: tokens from the Java sources (colours, type roles, tile and button sizes, motion). The finish review ran
in-thread (impeccable's documented substitute; its reviewer agents are not installed here) over captures from
the TV: it found French category names in English mode and 20 px status lines on idle tiles; both fixed
(categories through `L.t`, status 23 px) and rechecked on the TV. Recorded decision: focus and the primary button
are white, not the blue the direction contract first named. The home language was set back to Français after
the test.

### Home background: lit stage with reactive bokeh (2026-11-30)

The blurred colour field (`AuroraView`, 256x144 stretched) and the old particles are replaced by `LightStage`,
matched to the user's reference image: near-black blue-charcoal ground, seven warm-peach light rays from above the
top-left corner, grey haze low left, and a band of amber bokeh through the middle, drawn crisp at full resolution.
Focus moves push the motes against the move (depth-scaled) and brighten them briefly. The app-artwork backdrop and
its Réglages option are gone with it.

Frame cost, delivered while navigating (119 frames each): first version 41 fps (25 gaps > 25 ms); motes batched
into `drawPoints` 52 fps; ground + rays + haze baked into one half-resolution layer 58 / 57 fps (0 / 2 gaps).

4K: not possible for the interface. `dumpsys display` lists only 1280x720 and 1920x1080 modes (20/30/60/120 Hz);
the active mode is already 1920x1080 @ 120 (panel `T550QVN10`). The SoC outputs its UI plane at 1080p; 4K
applies to decoded video only.

### Home: one row with a top panel of lines, per-line light, start-up animation (2026-11-30)

- Layout: a top panel of line cards - Récents (last used first, up to 12), Applications (all apps A to Z),
  Entrées et fonctions - and one row on screen for the chosen line. UP reaches the panel, LEFT/RIGHT changes the
  line (old row sinks, new row rises), DOWN/OK goes back to the row, BACK returns to the first recent app.
- `LightStage` rewritten from the user's second reference (a console start-up screen; its logo and text are
  not copied): rose-gold rays from above the top-left, cool haze low left, vignette, 300 motes in a band rising
  from the lower left to the right with real depth (pin-points, glowing motes, large out-of-focus discs).
  Each line has its own light (gold / violet / azure), cross-faded in 0.9 s; the three palettes are baked off
  the UI thread into half-resolution layers.
- Start-up animation: ground lifts from black, the light blooms out of its source, motes stream out of the light
  into the band; text at 0.9 s, tiles cascade from 1.15 s.
- Delivered while navigating (119 frames, two runs): 56 fps (3 gaps > 25 ms) and 60 fps (0 gaps).

### Home background light matched to the reference (2026-11-30)

The light is now one broad, very soft cone from just above the top edge (~18 % across) with four faint streaks
inside it, a glow at the source and a warm spill over the left half; the ground runs from warm dark grey on the
lit left to deep navy on the right; the cool haze is a long horizontal band low on the left. No hard beams.
Still one baked layer per palette (gold / violet / azure). Delivered while navigating: 60 fps, 0 gaps > 25 ms
(119 frames).

### Home background measured against the reference until it matched (2026-12-01)

Method: `setprop debug.tvhome.flags 16` shows the background alone; `scripts/design/CompareBackground.java`
scales the capture and the reference to 960x540 and compares a 16x9 grid of blurred luminance (the light) and of
bright detail (the motes), plus mean colour per third, and writes a side-by-side + difference map.

Mean |dL| per round: 13.35 -> 9.86 -> 7.17 -> 5.20 -> 4.97 -> 4.61 -> 4.65 (the last counts the reference's logo
cells, which are not copied; without them about 3.4). Every other cell within +-11, mean colour of the left third
56/54/58 against 56/51/56. Changes: dimmer and wider light source moved to 14 % across, cone leaning right,
faint streaks inside it, light carried towards the middle top, navy lightening towards the floor on the right,
haze band brighter and lower, bokeh band on the measured curve (y .80 at the left, .64 at 30 %, .52 at 60 %,
.50 at the right) with the large discs lower on the right. Full home afterwards: 60 fps, 0 gaps > 25 ms.
Flag reset to 0.

### Network drawer from the home's network button (2026-12-01)

The network status at the top right is now a button: on the top panel, RIGHT past the last line card focuses it,
OK opens a drawer from the left (`apps/launcher/src/com/tvhome/modern/NetPanel.java`). It shows the Ethernet cable
(eth0 carrier: plugged in or not, and whether it carries the connection), a Wi-Fi switch, networks in range
(signal, lock, connected/saved) with connect and password entry, and a link to the TV's network settings.
Verified on the TV: drawer opens, lists "TP-Link_Extender" (connected, 192.168.1.45) and "Home 2.4", cable
"Not plugged in"; password step opens and BACK cancels; no crash in logcat. App-only change.
Revert: `git revert` this commit, rebuild, `adb install -r apps/launcher/tvhome.apk`.

### Network drawer: forget a network (2026-12-01)

MENU on a saved network in the drawer forgets it (`WifiManager.removeNetwork`; on API 28 Android may refuse for
networks the launcher did not add, which the drawer then says). Forgetting the network in use is refused while no
cable carries the connection ("Connect to another network first"): checked on the TV, TP-Link_Extender stayed
connected. Revert: `git revert` this commit, rebuild, reinstall `apps/launcher/tvhome.apk`.

### Home particles and light matched to the second PS5-style reference (2026-12-01)

New tool `scripts/design/ParticleStats.java` finds every mote (connected pixels brighter than their blurred
surroundings) and reports count, size histogram, colour, contrast and the band's median y per eighth of the width.
Reference vs capture after 9 rounds: band median y .57-.67 vs .58-.65, contrast 35.5 vs 38-50, sizes mostly
8-18 px in both. Background grid (`CompareBackground.java`): mean |dL| 7.93 -> 3.31; colour per third
66/61/64, 36/37/44, 19/21/32 (reference) vs 69/62/63, 38/35/40, 20/21/30.
Changes: 150 motes (was 300) in five measured clumps, drawn as warm copper soft discs; light from just above
the top edge at 17 % across as seven broad beams fanning both ways; neutral grey haze low on the left; lighter
navy ground. App-only change. Revert: `git revert` this commit, rebuild, reinstall `apps/launcher/tvhome.apk`.

### Manrope type, and Réglages + network drawer restyled on the home's glass (2026-12-01)

The launcher now carries its own type: Manrope, variable, SIL Open Font License (`apps/launcher/assets/fonts/`,
licence alongside, 165 kB, added stored by `build.ps1` with `jar uf0` as the CI build already did for assets).
`Fonts.java` cuts it at 300/400/600/700 and falls back to the system face if loading fails. New `Glass.java`
holds the home's surfaces (smoked-glass card, focus ring 7 px off the surface, pill, toggle); Réglages puts each
category's options on one glass card with hairlines and the home's focus ring, and the network drawer uses the
same card, ring, toggle and toast on an opaque warm-navy sheet. Verified on the TV: home 60 fps, 0 gaps > 25 ms;
Réglages and the drawer open, no crash in logcat. Revert: `git revert` this commit, rebuild, reinstall.

### Bug pass on branch `bugs`: backup, restore, dashboards, device scripts, launcher, CI (2026-12-01)

A read-only bug hunt across the repo. No device write was made and no command was run on the
TV: `adb devices` was empty and both leases (192.168.1.45:5555, 192.168.42.2:5555) timed out.
Every fix below is verified offline: stub-adb harnesses for the backup scripts, a JVM harness
for the Java logic, `check-powershell.ps1`, `check-device-scripts.sh`, `check-secrets.sh`,
`check-hygiene.sh`, and a full `scripts/ci/build-apps.sh` build. Branch `bugs` only; `main`
stays at `940aa1f`.

**backup.ps1**

- `Log` used `Write-Output` inside `Dump-Partition`, so its log line joined the function's
  return value and the partition row became an array. Now `Write-Host`; `Dump-Partition`
  returns only its row.
- `$manifest = @()` collided with the `$Manifest` parameter (PowerShell variable names are
  case-insensitive). The `[string]` constraint flattened the array, so `Export-Csv` wrote a
  `Length` column instead of the rows. Renamed to `$rows`.
- An unreadable `/sys/class/block/<node>/size` became `0`, and a 0-byte expectation made an
  empty image look complete. `ExpectedBytes -le 0` now errors and saves progress instead of
  accepting the image.

Verified with a stub-adb harness (17 checks pass). Revert: `git checkout main -- scripts/backup/backup.ps1`.

**verify.ps1 / restore.ps1**

- A missing or header-only manifest yielded zero rows and the old loop counted nothing:
  `verified: 0` exited 0. An empty manifest is now an `EMPTY` failure.
- The Class B guard (`system`, `vendor`, `product`, `odm`, `cdata`, `userdata`) was gated on
  `sys.boot_completed=1`. That property is empty during boot, exactly when a live `dd` does
  the most damage, so the guard failed open. It now refuses Class B unconditionally.
- `dd` writing into a dead pipe raised a raw `IOException` past the exit-code check, leaving a
  half-written partition with no warning. The write error is captured, the partition is
  reported as possibly partial with a re-run instruction, and a non-zero `dd` exit is checked.
- `restore.ps1` now also refuses on a size mismatch before writing, as documented.

Verified with a stub-adb harness (dead-pipe and exit-code cases). Revert:
`git checkout main -- scripts/backup/verify.ps1 scripts/backup/restore.ps1`.

**watch.ps1 / progress.ps1**

- Neither viewer read `updated`, so a killed `backup.ps1` left `progress.json` at
  `state:"dumping"` and both drew a live bar and countdown forever. A `stale N min/h` note now
  turns the TUI header yellow and the GUI sub-line amber after 300 s (twice the 126 s longest
  measured save gap).
- The TUI frame could be 21 lines in a 20-row window and 40 chars wide in a 30-column buffer,
  scrolling or wrapping the header every refresh. Width and row slots are now clamped to the
  real buffer, frame is at most `Height-1`.
- `ConvertFrom-Json` maps an empty string to `$null` without throwing, so a 0-byte file was
  accepted as a valid state (`partition /0`, phantom completed row). Empty text and `$null`
  parses are now rejected and the last good frame is kept.

Verified against the pre-fix scripts with a temp tree (line counts 17/21 -> 15/13, PNG hash
differs for stale runs, empty file rejected). Revert:
`git checkout main -- scripts/backup/watch.ps1 scripts/backup/progress.ps1`.

**home-projectivy.ps1 / cleanup-pass2.ps1**

- `-Status` ran `adb root`, which restarts adbd on the TV; the read-only mode now only waits
  for the device and never escalates.
- A bare `adb wait-for-device` blocks forever on a stale DHCP lease; both scripts wait at most
  20 s and exit with the observed state.
- `cleanup-pass2.ps1` treated an unreadable `dumpsys` answer as `installed=false` and reported
  a pass. Unknown states are collected and make `-VerifyOnly` exit 2 (and the apply mode exit 3)
  without removing anything.

Verified with a stub-adb harness. Revert:
`git checkout main -- scripts/device/home-projectivy.ps1 scripts/device/cleanup-pass2.ps1`.

**yt-adblock.ps1 / yt_adblock.sh**

- `stop` only wrote the disabled flag, which a dead supervisor never reads, so the per-uid
  redirect could keep sending YouTube to a dead proxy. `stop` now also runs the new
  `yt_adblock.sh off` (rules_off, stop_proxy, apk_off) directly.
- The base APK path was resolved once; an update or reinstall moves `base.apk`, and the old
  path then fails silently. It is re-resolved every pass.
- A second supervisor could fight the first over the same rules and pidfile. A cmdline scan
  (`yt_adblock.sh` with no argument) makes a second start exit.

Verified with `sh -n` and a stub harness. Revert:
`git checkout main -- scripts/device/yt-adblock.ps1 yt-inspect/device/yt_adblock.sh`, then
`adb push yt-inspect/device/yt_adblock.sh /data/local/yt-adblock/` if the deployed copy matters.

**bootloop.ps1 / measure-launcher.ps1**

- `bootloop.ps1` read `launcher_ms` from `HomeActivity,(\d+)`, which no longer matches the
  events format `[display,pkg/activity,thisTime,totalTime]`; the console home
  `com.tvhome.modern` also was not selected. The launcher package is now a `-Launcher`
  parameter (default `com.tvhome.modern`) and the first trailing number is parsed.
- Empty timeline fields are warned per run and zero captured runs exit 3 instead of writing a
  row of blanks.
- `measure-launcher.ps1` still pointed at `192.168.1.22` and the dead
  `D:\projects\tools\platform-tools` path. It takes `-Serial`, resolves adb from `$PSScriptRoot`,
  connects, and no longer reuses `$total` for cold then warm (which printed the wrong value).

Verified with a synthetic events line (`launcher_ms=812`) and parse checks. Revert:
`git checkout main -- scripts/measure/bootloop.ps1 apps/launcher/measure-launcher.ps1`.

**homebridge**

- A HOME press inside the debounce window scheduled a second forward; one press delivers
  `onNewIntent` then `onResume`, and the first call already started the launcher. The retry
  runnable was removed; a failed forward still re-arms the poll. Build and signature verified.

Revert: `git checkout main -- apps/homebridge`, rebuild, reinstall the APK as root.

**tv-sources-app**

- Prayer times added `h*60` minutes to the epoch of local midnight, which is one hour off on a
  DST switch day. The wall clock is now resolved through `Calendar` in the target zone.
- `BackdropView` started each minute's star fade from `this.night`, the first sky's value, so
  the stars jumped back every minute. It now starts from `nightNow()`.

Verified with a JVM harness (DST day) and a signed build. Revert:
`git checkout main -- apps/tv-sources-app`, rebuild.

**launcher**

- `TvApi.connect()` queued `onReady` and then returned when `connecting || bound`. With the
  vendor binder bound but the input sub-API null, nothing ever flushed: the queue grew on every
  `onResume` and `refreshInputs()` never ran again. Duplicates are now rejected and a bound but
  unconnected state flushes the waiters.
- `NetPanel.activate()` announced the Wi-Fi state from the cached `wifiOn` field instead of the
  state it requested, so a stale field printed the opposite message. The target is computed
  once and used for both the call and the message.
- `join()`, `submitPassword()` and the network row called `wm.disconnect/enableNetwork/
  reconnect/addNetwork` with no null check although `WifiManager` is treated as nullable
  elsewhere in the file; a no-Wi-Fi build crashed the launcher from a remote key. All three
  entry points now report "Wi-Fi unavailable" and return.

Verified with a JVM harness for the pending queue and a signed build containing the new
strings. Revert: `git checkout main -- apps/launcher`, rebuild, reinstall.

**CI**

- `check-hygiene.sh` matched removed README lines with `^-[^-]|^-$`, which misses the removal
  of any line whose text starts with `-` (every `- bullet` rule). It now reads every `-` line
  after the first hunk header.
- The seal check read `meta/SHA256SUMS.txt` with a `$` anchor; a CRLF checkout left a trailing
  CR and reported all images unsealed. CR is stripped before matching; 51 tracked images
  verify.
- `check-secrets.sh` scanned `git log -p` without `-m`, so a merge commit printed no diff and a
  secret typed into a conflict resolution was invisible; `.env` detection also used rename
  detection, which hides a rename to `.env`. Both run with `-m`, and `.env` detection uses
  `--no-renames`.

Verified: `all hygiene checks passed`, `no secrets found in history`, and the removed-bullet
case detected in a throwaway repo. Revert:
`git checkout main -- scripts/ci/check-hygiene.sh scripts/ci/check-secrets.sh`.

**Build headers**

- `apps/homebridge/build.ps1` and `apps/tv-hdmi-tiles/build.ps1` still printed the pre-move
  paths (`homebridge\build.ps1`, `tv-hdmi-tiles\build.ps1`). Comments only.

**Not changed / still open**

- `verify.ps1` exits 2 with 51 images verified and 5 Class B images missing; those five are
  gitignored by design, so this is the baseline, not a regression.
- `watch.ps1` under redirected stdout still exits 0 with an "invalid handle" message; rendering
  to stdout vs refusing with exit 1 needs a decision.
- `Invoke-GptBackup` sets neither `partTotal` nor `phaseTotal`, so the `gpt` phase shows 0 % in
  both viewers.
- The TV was unreachable for the whole pass: no fix here is device-verified until it is
  installed and measured.

### System-wide ad blocking and the Settings switch (2026-12-01)

**What was wrong.** Only YouTube ads were blocked (the on-TV MITM proxy), and the
screensaver's 23 vendor ad hosts were in `/system/etc/hosts`. Every other app's ad
SDK (Google IMA, AdMob, Google ad tags, the long tail of SSPs) still resolved and
delivered. There was no user switch.

**What was built (branch `bugs`, not merged).**

- `vendor-rc/hosts.blocklist` - 9,850 names, every one mapped to `127.0.0.1`.
  Sources: the AdAway default list (CC BY 3.0) and Peter Lowe's list, plus a
  small curated set of TV ad-SDK hosts the lists miss (`imasdk.googleapis.com`,
  `www.googletagservices.com`, ...). Generated by
  `scripts/device/make-blocklist.ps1`; exact core-service names (accounts, Play,
  updates, YouTube/Netflix/Spotify/Prime playback, the weather host) are
  allow-listed so the blocklist cannot take them out.
- `vendor-rc/adblock.sh` + `vendor-rc/adblock.rc` - a root service started on
  `sys.boot_completed=1`. It bind-mounts `/system/etc/hosts.adblock` (the stock
  hosts file + the blocklist) over `/system/etc/hosts` while the launcher pref
  `adblock=1`, and unmounts it when `adblock=0`. The stock file is never edited;
  "off" is an unmount. It polls `shared_prefs/settings.xml` every 2 s, defaults
  to on when the pref is missing, and re-applies if the mount disappears.
- `scripts/device/adblock.ps1` - `deploy` captures `/system/etc/hosts` as
  `/system/etc/hosts.base`, builds `/system/etc/hosts.adblock`, installs the
  service and starts it; `status` shows the pref, mount state, active name count
  and pid; `revert` stops, unmounts and deletes the four files.
- Launcher 3.1 (versionCode 4) - new `Confidentialité` category with
  `Bloquer les publicités` (French/English), backed by `Prefs.ADBLOCK` and a
  shield glyph. The switch writes the pref the root service reads.

**Evidence (repo only; the TV was offline).**

- Blocklist: 9,850 entries, 0 malformed lines, 0 duplicates, 0 allowlist
  conflicts; `googleads.g.doubleclick.net`, `pubads.g.doubleclick.net`,
  `imasdk.googleapis.com`, `app-measurement.com` and the rest are present;
  `localhost` is not blocked.
- Merged with the 57-line hosts copy in `evidence/audit-20261128/hunt/hosts.txt`:
  9,912 lines / 9,890 `127.0.0.1` names.
- `sh -n vendor-rc/adblock.sh` passes; the pref parser returns 1/0 for the two
  XML states and 1 when the pref is missing or malformed.
- `scripts/ci/check-powershell.ps1` and `check-device-scripts.sh` pass; launcher
  `build.ps1` builds and signs `apps/launcher/tvhome.apk`; `aapt2 dump badging`
  shows versionCode 4 / 3.1 and the APK contains `Bloquer les publicités`,
  `Block ads` and `adblock`. `scripts/ci/build-apps.sh` builds launcher,
  homebridge and tvsources and finds every manifest component.
- `.gitattributes` pins `vendor-rc/hosts.blocklist` to LF so a Windows checkout
  cannot put a CR into a hosts entry.
- `adb devices` is empty and `192.168.1.45:5555` does not answer, so nothing
  below has been run on the TV yet.

**Deploy (when the TV is back).**

```powershell
powershell -File scripts\device\adblock.ps1 deploy
adb install -r apps\launcher\tvhome.apk
powershell -File scripts\device\adblock.ps1 status
```

Then check on the TV: Réglages > Confidentialité, toggle off, `status` shows
`mounted: no`; toggle on, `mounted: yes`. The first deploy needs `adb remount`
(the script does it) and leaves `/system` read-only again.

**Limits.** A hosts file blocks names, not first-party ad slots served from a
content domain; YouTube's own ads are still the MITM blocker's job. Apps that use
DoH or hard-coded IPs bypass it. 9.9k names adds a linear scan to DNS lookups
(AdAway-scale; the cost is a few ms, not yet measured on this TV).

**Revert.** `powershell -File scripts\device\adblock.ps1 revert` stops the
service, unmounts the blocklist and deletes `/system/bin/adblock.sh`,
`/system/etc/init/adblock.rc`, `/system/etc/hosts.adblock` and
`/system/etc/hosts.base`; `/system/etc/hosts` was never modified. The launcher
switch stays in the APK until the previous APK is reinstalled:
`git checkout main -- apps/launcher/src apps/launcher/build.ps1`, rebuild,
`adb install -r apps\launcher\tvhome.apk`.

### 2026-12-01 — Launcher 3.2: self-update from GitHub Releases

**What was wrong.** Every launcher change needed a cable and `adb install -r`.
Settings showed the version but never whether a newer one existed.

**What changed.**

- `apps/launcher/src/com/tvhome/modern/Updater.java` — reads
  `api.github.com/repos/yassine808/tv-fullteck/releases`, keeps the newest
  published release whose tag starts with `launcher-v`, reads its `update.json`
  (`versionCode`, `versionName`, `sha256`), compares `versionCode` with the
  installed one, downloads `tvhome.apk` into `cache/update/`, checks the SHA-256
  and hands the file to `PackageInstaller` (`MODE_FULL_INSTALL`, own package).
- `InstallReceiver.java` — answers the installer callback: starts the system
  confirmation on `STATUS_PENDING_USER_ACTION`, toasts the result otherwise.
- `AndroidManifest.xml` — `REQUEST_INSTALL_PACKAGES`; receiver `.InstallReceiver`
  (`exported=false`, action `com.tvhome.modern.INSTALL_COMMIT`).
- `SettingsActivity` — `Système` shows `Version` (`3.2 (5)`), a live
  `Mise à jour` row (`Vérification…`, `À jour`, `3.3 disponible`,
  `Téléchargement 42 %`, `Installation…`, or the error) and
  `Vérifier les mises à jour`. A check runs when Settings opens, at most every
  10 minutes; a failed check retries on the next open.
- The option list now scrolls: `Système` grew to nine rows and the last one ran
  under the description line. The list is clipped to the panel and follows the
  highlight.
- `scripts/release.ps1` — builds with the lab key, writes `update.json`, refuses
  a dirty tree, an unpushed HEAD or an existing tag, then runs
  `gh release create launcher-v<version> tvhome.apk update.json` and verifies
  both assets came back.

**Evidence (emulator `ytv32`, Android 10 / API 29 x86; the TV is still offline).**

- `aapt2 dump badging apps\launcher\tvhome.apk` reads `versionCode='5'
  versionName='3.2'`, and the manifest carries `REQUEST_INSTALL_PACKAGES`;
  after `adb install -r`, `dumpsys package com.tvhome.modern` agrees.
- Settings on the emulator: `Version 3.2 (5)`, `Mise à jour → À jour` against the
  published `launcher-v3.2`, and the `Vérifier les mises à jour` row present.
- Update run: a temporary `launcher-v3.3` (versionCode 6, sha256
  `0cebf2bf…`) turned the row into `3.3 disponible`; OK downloaded it, showed
  `Installation…`, and the system dialog "Do you want to install an update to
  this existing application?" appeared. INSTALL replaced the app; `dumpsys
  package` then read `versionCode=6 versionName=3.3`. The temporary release and
  tag were deleted; `gh release list` shows only `launcher-v3.2` (`tvhome.apk`
  90,590 bytes, `update.json` 133 bytes, sha256 `8137f4ca…`).
- Two release-script bugs were caught by running it, not by reading it: the
  metadata asset was uploaded as `tvhome-update-5.json` (the temp file name)
  instead of `update.json`, and `gh release view` on a missing tag aborted the
  script under `$ErrorActionPreference = 'Stop'`. Both fixed in `82b8249` and
  `71504bc`.
- CI: all five checks pass locally — `build-apps.sh` (launcher, homebridge,
  tvsources, manifest components), 39 PowerShell files, 11 shell + 17 init
  files, hygiene over 51 images, secrets over the full history.

**Install on the TV.**

```powershell
adb install -r apps\launcher\tvhome.apk
```

The TV runs 3.1 today, which has no updater, so this first install is still by
cable. After it, `Réglages > Système > Vérifier les mises à jour` is enough. The
first in-app update needs *Paramètres du téléviseur > Sécurité > Sources
inconnues > Accueil* once; the row opens that screen when it is missing. The
release key is `apps/launcher/debug.keystore` (alias `tvhome`, password
`android`) — CI's throwaway key cannot replace an installed app.

**Limits.** GitHub serves 60 unauthenticated API calls per hour per IP; one TV
checking every 10 minutes is far below that. The updater trusts HTTPS and the
SHA-256 in `update.json`, which comes from the same release: it detects a
truncated or swapped download, not a compromised GitHub account. A release
without `update.json` is reported as an error rather than skipped.

**Update feed and the ad blocker.** `vendor-rc/hosts.blocklist` holds no GitHub
name (0 matches for `github`), so the check and the download keep working with
the ad blocker on. If a future list adds one, the row will show an error instead
of a version.

**Revert.** `git checkout ec66d73 -- apps/launcher`, rebuild
(`powershell -File apps\launcher\build.ps1`), then
`adb install -r apps\launcher\tvhome.apk`; or delete the feed with
`gh release delete launcher-v3.2 --yes --cleanup-tag`. With no release the row
shows `Aucune release launcher` and nothing else changes.


### Review and merge of branch `bugs`; `apply-tv.ps1` puts the repo on the TV (2026-12-01)

Branch `bugs` (bug pass, system ad blocker, launcher self-update) was reviewed line by line and
merged into `screensaver`/`main` with the Manrope/glass launcher work. Found and fixed in review:

| Where | Problem | Fix |
|---|---|---|
| `vendor-rc/adblock.sh` | the single-instance check `grep 'adblock\.sh $'` also matches `/system/bin/yt_adblock.sh`, which runs at every boot: the hosts blocker would see the YouTube supervisor and exit | anchored on `/adblock\.sh $` |
| `scripts/device/adblock.ps1` | Stop-Service killed every `sh` whose cmdline contains `adblock.sh`, the YouTube supervisor included | anchored on `/adblock\.sh` |
| `vendor-rc/adblock.rc` | `seclabel u:r:shell:s0`: SELinux turns enforcing 60 s after boot, so a later mount/umount from the switch would be denied | `u:r:su:s0`, as `yt_adblock.rc` |
| `SettingsActivity` | conflict: the branch's scrolling option list vs. the glass card | the card stays fixed (bottom clamped at 962 px); hairlines, focus ring and rows scroll inside it |
| launcher version | the merged build would share versionCode 5 with release `launcher-v3.2`, which lacks Manrope/glass | 3.3 (versionCode 6) |

`apply-tv.ps1` (repo root) applies everything: launcher and screensaver by `adb install -r`,
`HomeBridge.apk` and `yt_adblock.sh` into `/system` (staged in `/data/local/tmp`, hashed, then
copied), and `scripts\device\adblock.ps1 deploy`. Each step is skipped when the TV already has
the same bytes, and every replaced file is first copied to `/data/local/tmp/apply-prev/`.

### Revert

    adb root; adb remount
    powershell -File scripts\device\adblock.ps1 revert
    adb shell cp /data/local/tmp/apply-prev/system_priv-app_HomeBridge_HomeBridge.apk /system/priv-app/HomeBridge/HomeBridge.apk
    adb shell cp /data/local/tmp/apply-prev/system_bin_yt_adblock.sh /system/bin/yt_adblock.sh
    adb shell cp /data/local/tmp/apply-prev/data_yt_adblock.sh /data/local/yt-adblock/yt_adblock.sh
    adb install -r -d /data/local/tmp/apply-prev/com.tvhome.modern.apk   # pull it first: adb pull ... .
    adb reboot

### Spotify no longer stops when HOME is pressed; YouTube blocker starts at boot (2026-12-01)

**What was wrong.** Spotify stopped the moment the home screen came up. Not the launcher: the log shows
system_server force-stopping it 0.2 s after the HOME transition:

    16:04:04.477 I ActivityManager: Force stopping com.spotify.tv.android appid=10049 user=0: from pid 2770 (system)

The caller is CVTE's `CvteBlackWhiteListManager.reportEvent` (decompiled in
`evidence\audit-home\jadx-central`): on every top-app change it force-stops the app being left when that app
is on the `vod` list of `/cdata/project_id/1/menu_config_xml/performance_config.xml` and the next app is not on
`nextnotkillpackagelist`. `vod` lists Spotify (twice), Wynk, Hungama and JioSaavn next to some video apps.
A first try that added Spotify to HiSilicon's `dfp_bwl_config.json` KillWhiteList changed nothing (measured:
still force-stopped after a reboot) and was removed again.

**Change.** `/system/etc/performance_config.xml` = the vendor file with the four music apps taken off `vod`
(5 lines); `/system/etc/init/keep_music.rc` binds it over the read-only `/cdata` copy at `post-fs-data`, before
system_server reads it. Copies: `vendor-rc\keep_music.rc`, `vendor-rc\performance_config.xml`, original
`vendor-rc\performance_config.xml.orig`. `/cdata` itself is not written.

**Verified** after a reboot: bind in `/proc/mounts`, `grep -c spotify` on the bound file = 0. Spotify playing,
HOME: 8 s and 23 s later `state=PLAYING`, same pid, audio focus held by Spotify, top activity
`com.tvhome.modern/.HomeActivity`, 0 "Force stopping" lines.

**YouTube blocker.** The ads were back because `yt_adblock` had not run since the last reboots
(`/system/etc/init/yt_adblock.rc` was missing, `getprop init.svc.yt_adblock` empty). `yt-adblock.ps1 install-boot`
put it back; after a reboot `init.svc.yt_adblock=running`, proxy answering, patched base.apk bound, and the log
shows `ad request answered locally: 204`, `initplayback: ad hints removed`, `UMP filter applied`.

### Revert

    adb root; adb remount
    adb shell rm /system/etc/init/keep_music.rc /system/etc/performance_config.xml
    adb reboot
    # YouTube blocker at boot: adb shell rm /system/etc/init/yt_adblock.rc

### Launcher 3.3: Réglages with the TV settings merged in, apps grid, now-playing island, new idle screen, power button, start-up film (2026-12-01)

**Home.** A settings button sits right of the network button (top panel: tabs → island → network → settings).
While a media session plays or is paused, a now-playing island sits at the top centre: cover, title, artist and
app, live progress bar, previous / play-pause / next (OK on the focused control; MediaController transport
controls through the existing notification listener). The network button shrinks to its icon while the island
is shown; the line tabs are shorter (Récents / Applis / Entrées) to make room. The "Téléviseur" tile is gone:
its pages live in Réglages now. Vendor apps no longer fill Récents.

**Applications** is a full-screen grid (5 columns, names under the tiles, vertical scroll) in sections, most
useful first: Vidéo et streaming, Musique, Jeux, Outils, Système (package hints + ApplicationInfo.category +
system flag, `HomeActivity.group`). Inside a section: last used, favourites, A to Z.

**Réglages** has a sidebar in three groups and a header per section. Everything the vendor's "Paramètres système"
offered is reachable (Réseau, Temps, Paramètres communs, Bluetooth, Comptes, Infos système), plus the picture /
sound / aspect / source menus (`com.cvte.intent.action.TV_MENU`, `ASPECT_RATIO`, `SHOW_INPUT`) and the full vendor
menu as a last row. Bluetooth (switch, connected and paired devices), date and time, and network show live state
natively. New section Alimentation (below).

**Network drawer** restyled: floating glass sheet, a connection card (network, IP, band, link speed, signal meter,
cable state), rows with signal bars, a lock and a "connected" badge, remote-button hints.

**Idle screen.** `com.tvhome.modern/.IdleDream` replaces `com.local.tvsources/.ClockDream`
(`settings put secure screensaver_components` and `screensaver_default_component`; the old value is kept in
`/data/local/tmp/apply-prev/settings.txt`): the home's light and motes, a large clock, the date and Hijri date,
the five Rabat-Salé prayer times with the next one lit and a countdown, and the island (LEFT/RIGHT/OK control the
music without waking the TV). Burn-in drift of up to 26 px over ten minutes.

**Power button** (Réglages > Alimentation; `vendor-rc\power_key.sh` + `.rc`, root service, `u:r:su:s0`):
one press = standby (default) or power off; long press = power off (default), power menu or nothing; an optional
goodbye animation (`ByeActivity`: the screen dims, the light gathers, folds into a line and goes out, "Bonne nuit"
/ "À bientôt"). PhoneWindowManager cannot shut down on a short press or play anything first, so while either is
wanted the service sets `power_button_short_press=0` and `power_button_long_press=0|1` and watches `KEY_POWER` with
`getevent`; the press that wakes the TV (`mLastWakeTime` < 2.5 s) is ignored. "Standby now", "Restart" and
"Power off" in Réglages go through the same animation and a request file (`files/power_req`) the service polls.
Verified: `power_key.sh status` → `mShortPressOnPowerBehavior=SHORT_PRESS_POWER_NOTHING`,
`mLongPressOnPowerBehavior=LONG_PRESS_POWER_NOTHING`; a 1.47 s press injected with `sendevent` on
`/dev/input/event6` logged `KEY_POWER 1470ms` → `long press 1470ms: power off` and the TV shut down through the
animation (the test meant to use "nothing"; the prefs file already held `power_long=0`).

**Start-up film** (`apps\bootvideo\BootAnim.java`, 8 s): the copper light opens from the top, motes rise into a
turning ring that collapses into a flash with a long streak, "Bienvenue" (Manrope) opens out of it, then the
light slides to the upper left and the motes settle into the home's band, so the last frame matches the home.
`/data/local/bootvideo.mp4` (pushed by `apply-tv.ps1`). The static vendor logo shown before it comes from the
bootloader and is not touched.

`apply-tv.ps1` now also installs keep_music, power_key, yt_adblock.rc, the film, and the idle-screen / listener /
app-op settings; it finds the TV on the LAN when its lease moved (it is at `.81` now).

### Revert

    adb root; adb remount
    adb shell "stop power_key; rm /system/bin/power_key.sh /system/etc/init/power_key.rc"
    adb shell "settings delete global power_button_short_press; settings delete global power_button_long_press"
    adb shell "settings put secure screensaver_components com.local.tvsources/.ClockDream"
    adb shell "settings put secure screensaver_default_component com.local.tvsources/.ClockDream"
    adb shell cp /data/local/tmp/apply-prev/bootvideo.mp4 /data/local/bootvideo.mp4
    adb shell cp /data/local/tmp/apply-prev/com.tvhome.modern.apk /data/local/tmp/l.apk && adb shell pm install -r -d /data/local/tmp/l.apk

### Launcher 3.3 (cont.): faster start, no goodbye/hello films, music-aware home, OLED idle screen, 4K, remote pointer, recorded sounds (2026-12-01)

- **Start-up.** No start-up film: `/system/etc/init/bootvideo_on.rc` removed (copy in `/data/local/tmp/apply-prev/`),
  so the vendor player sees `service.bootop.type=bootanim` and exits; `nobootanim.rc` keeps bootanimation off. The
  home's intro is shorter: text after 0.2 s (was 0.9 s), tiles from 0.25 s with a 30 ms cascade (was 1.15 s / 55 ms).
- **Power.** Goodbye animation removed (`ByeActivity` deleted). `power_key.sh` takes the button over only for
  "one press = power off"; otherwise Android's own handling (instant standby, long press off) is restored
  (`handling: 0`, `SHORT_PRESS_POWER_GO_TO_SLEEP`, `LONG_PRESS_POWER_SHUT_OFF_NO_CONFIRM`). It also runs root
  requests from the app: display mode, `am force-stop`, `pm install` of an update.
- **Music on the home.** The light takes the cover's main colour (`LightStage.setTint`, cross-fade), the motes swell
  and lift with the bass (`Beat`: Visualizer on session 0, RECORD_AUDIO granted by apply-tv), and opening another
  app from the home stops and closes Spotify / YouTube Music (transport stop, then `am force-stop` through the
  helper). Réglages > Musique: cover colour, particles to the beat (off/soft/lively/strong), stop on app launch.
- **Island.** Body made of the blurred cover, round cover, a fourth button "open in the app" with the app's icon,
  and a swell (taller, bigger cover and title) for 2 s when the track changes.
- **Idle screen** rebuilt for the panel: true black, a large thin clock, date and Hijri date, prayer times along the
  bottom with the next one in copper, and while music plays the cover beside the clock (title, artist, progress,
  previous / play-pause / next / open). Translucent window: it fades in over the home and fades out on wake
  (`onWakeUp`). Pixel shift up to 22 px.
- **Display.** Réglages > Affichage > Résolution et fréquence (1080p/720p at 30/60/120 Hz, via
  `cmd display set-user-preferred-display-mode`), and Vidéo 4K: `vendor.display-size` and `sys.display-size` =
  `3840x2160` (the panel is a 4K AUO T550QVN10; the interface is drawn at 1080p, the only modes the HWC exposes),
  which is how ExoPlayer-based players decide to offer 2160p. Verified: both props read `3840x2160`.
- **Automatic updates** switch (Réglages > À propos): every 6 h the home checks GitHub; a newer, checksum-verified
  APK is installed silently by the helper (`pm install -r`).
- **Remote pointer.** The vendor cursor (`com.cvte.mouse` in the TV API) moved once per key repeat (4-7 px x up to
  10, about 10 Hz) and clicked with an injected touchscreen event that the home ignored. `CursorService`
  (accessibility, enabled by `projectivy_guard.sh` and apply-tv) takes the mouse key (1072) first, glides at frame
  rate with acceleration (260 -> 1760 px/s over 0.9 s, bridging remote repeat gaps), taps with `dispatchGesture`
  (held OK = long press), scrolls when pushed past an edge. The home, Réglages and the network drawer now act on taps.
  Verified: `dumpsys accessibility` lists it bound and enabled.
- **Sounds.** Recorded set from Kenney "Interface Sounds" (CC0, licence in `apps/launcher/assets/sfx/`): glass_006
  (move), switch_005 (row), select_005 (select), back_002 (back), drop_003 (edge), maximize_006 (start-up); chosen by
  measured length and brightness (zero crossings). The synth stays as fallback.

### Revert

    adb root; adb remount
    adb shell cp /data/local/tmp/apply-prev/bootvideo_on.rc /system/etc/init/bootvideo_on.rc
    adb shell cp /data/local/tmp/apply-prev/system_bin_projectivy_guard.sh /system/bin/projectivy_guard.sh
    adb shell "settings delete secure enabled_accessibility_services; settings put secure accessibility_enabled 0"
    adb shell "setprop vendor.display-size ''; setprop sys.display-size ''"
    adb shell cp /data/local/tmp/apply-prev/system_bin_power_key.sh /system/bin/power_key.sh
    adb reboot
