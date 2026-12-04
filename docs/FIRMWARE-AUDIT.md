# Firmware audit — security, vendor behaviour, updates, performance (2026-11-28)

Live audit of the running firmware over ADB (`192.168.1.22:5555`), 15:36–16:15.
Read-only: **no setting, file or package was changed.** Raw captures are in
`audit-20261128\raw\` (56 files), the Zeasn APK pulled for analysis is in
`audit-20261128\apk-zeasn\`.

This complements the earlier reports — `PACKAGE-AUDIT.md` (what to remove),
`DEEP-AUDIT.md` (CPU/memory per process) and `BOOT-AUDIT.md` (boot time). It
covers what those did not: the firmware's **security posture**, **remote-control
channels the vendors keep**, **update state**, and **platform-level performance
defects**.

Note: the TV was rebooted at ~16:06 (`sys.boot.reason=reboot,shell`) and adbd was
restarted as root at ~16:08 by another ADB client, not by this audit. Figures
taken before that are from a 4 h uptime; anything marked *(post-reboot)* is after.

---

## Summary

| # | Finding | Area | Severity |
|---|---|---|---|
| 1 | ADB is open on the LAN as **root with no authentication** | security | **critical** |
| 2 | `cvte.at_sudo` — a root binder service any app can reach (SELinux permissive) | security / vendor backdoor | **high** |
| 3 | SELinux forced **permissive** from the kernel command line | security | **high** |
| 4 | Raw eMMC partition `mmcblk0p50` is **world-writable** (`chmod 777` in vendor init) | security | **high** |
| 5 | Zeasn service can **silently install / uninstall apps** from a server-pushed list | vendor forcing | **high** |
| 6 | Security patch **2024-09-05** (26 months old), no OTA path | missed updates | **high** |
| 7 | WebView **124** (May 2024), AOSP build that Play cannot update | missed updates | **high** |
| 8 | Google stack frozen: Play Store 33.9 (2023, never self-updated), GSF/Katniss Android-11 era | missed updates | medium |
| 9 | Fake battery reads `AC=false, level=0` → **background dexopt and 13 platform maintenance jobs never run** | performance | medium |
| 10 | Ad consent pre-accepted in Zeasn ad SDK; full-screen ad every 5 min, banner every 60 s configured | ads | medium (mitigated by hosts) |
| 11 | Vendor telemetry still open: `log.saas.zeasn.tv`, `deviceportal.zeasn.tv`, `acc-recommend.zeasn.tv`, `product.zeasn.tv`, `stark-cloud.cvte.com`, `tvweb.cvtapi.com`, `smes-md.cvte.com` | privacy | medium |
| 12 | CPU governor **locked to `performance` at 1.2 GHz for 97 % of uptime** by the `hwdfp` HAL | power / heat | low |
| 13 | Idle vendor polling: audio HAL 16 CPU-min / 4 h, plus ~6 min each in `vnaudiomanager`, `api.impl`, `hwtvmw` | performance | low |
| 14 | `system_server` polls a camera service that is deliberately not started, **twice a second, forever** | performance / log spam | low |
| 15 | BPF networking disabled by vendor → no per-app data usage, Data Saver or background-data restriction | platform | low |
| 16 | GMS code splits run **uncompiled from the APK**; Zeasn killed and restarted in a loop | performance | low |
| 17 | 180 MB of audit leftovers in `/data/local/tmp` | storage hygiene | low |

What is **healthy**: eMMC wear 0–10 % (Samsung `8GTF4R`, pre-EOL normal), CPU
55 °C / video 67 °C with no thermal throttling, PSI near zero at idle
(`cpu some 1.4 %`, `memory full 0`), `MemAvailable` ~700 MB, zram at 17 %, no
tombstones, one ANR (2026-11-27, during the backup), no device admins, no
accessibility services, no notification listeners.

---

## 1. ADB: root shell for anyone on the Wi-Fi — critical

```
persist.adb.tcp.port = 5555      # survives reboot
service.adb.root     = 1
ro.adb.secure        = (unset)
/data/misc/adb/adb_keys          # does not exist
adbd log: "authentication not required"
```

adbd listens on `[::]:5555` (all interfaces, Wi-Fi included), comes back on every
boot, does not ask for key confirmation, and grants `uid=0` with SELinux
permissive. Any device on the same network — a guest phone, a compromised IoT
gadget on the TP-Link extender — gets a full root shell with one
`adb connect 192.168.1.22:5555`, without anything showing on screen.

This is also the channel this project works through, so it is a trade-off, not
an accident. Options, least to most disruptive:

- When work on the TV is done: `adb shell setprop persist.adb.tcp.port ""` and
  turn off network debugging in Developer options (re-enable from the TV menu
  when needed).
- Keep ADB but only while working, from a trusted LAN: this unit's USB sockets
  are host-only (USB-A), so there is no direct-cable ADB link (AGENTS.md section 2);
  ADB is Wi-Fi only.
- Put the TV on an isolated SSID / guest VLAN on the router.

## 2. `cvte.at_sudo` — root command service — high

`/vendor/etc/init/hw/init.cvteat.rc`:

```
service at_sudo /system/bin/at_sudo
    class AT_SUDO_START
    user root
    seclabel u:r:su:s0

on property:persist.sys.at_sudo=1
    class_start AT_SUDO_START
    setprop persist.sys.at_sudo 0
```

It is **running now** (PID 3560 before the reboot, parent `init`, uid 0, context
`su`). It registers a binder service `cvte.at_sudo` with **no interface
descriptor** and references `com.cvte.factory.service`. The property is reset to
0 right after start, so whatever set it leaves no trace. A root process that
accepts binder calls, on a build where SELinux does not enforce, is reachable by
any installed app. It exists for factory "auto-test" tooling and has no purpose
on a sold unit.

It was **not called** during this audit (doing so could execute commands).

Fix (needs `adb remount`; back up the rc first, same pattern as `vendor-rc\`):
`stop at_sudo`, then remove or comment out the `on property:persist.sys.at_sudo=1`
trigger. Same file also starts `at_v10` on every boot as root — read-only
diagnostics, lower risk.

## 3. SELinux permissive — high

`/proc/cmdline` contains `androidboot.selinux=permissive`; `getenforce` →
`Permissive`. Every SELinux denial is logged and then allowed (e.g. Zeasn's
`avc: denied { open } … net_dns_prop` passes). The app sandbox therefore rests on
Unix uids alone; findings 2 and 4 are only exploitable because of this.

The flag lives in the `bootargs` partition. Switching to enforcing is possible
but **not recommended blind**: vendor services (`at_*`, `playstore_guard`,
`nobootanim`) rely on permissive, and a wrong `bootargs` write stops boot.
`images\bootargs.img` is the rollback if it is ever attempted.

## 4. World-writable raw partition — high

```
on late-fs
    chmod 777 /dev/block/mmcblk0p50          # reserved4, 53 MB
    chmod 777 /dev/block/by-name/factorydata
```

`mmcblk0p50` is `brwxrwxrwx root root` — any app can write raw sectors to a
53 MB partition that no factory reset ever wipes. That is a ready-made place for
persistence that survives a reset. (`factorydata` is re-owned to
`system:system 660` later in boot, so only `p50` stays open.) The partition is
blank in the backup (`reserved4.img`, all zeros).

Fix: remove the two `chmod 777` lines in `init.cvteat.rc` (with the change in 2).

## 5. Zeasn remote install / uninstall channel — high

`com.zeasn.services.general` is a `/vendor/priv-app` with `INSTALL_PACKAGES`.
Its dex contains `core/update/UpdateManager`, `InstallRunnable`,
`productupdatelib`, `silentInstall`, `silentUninstallApk` and the endpoint
`sp/api/device/v1/app/upgrade/android/list` — a server-side list of APKs the
service downloads (`FileDownloader`) and installs without a prompt. Hosts:
`product.zeasn.tv`, `deviceportal.zeasn.tv/{direct,accdirect,devdirect}`,
`saas.zeasn.tv`.

None of those are in `/system/etc/hosts`. No install activity was seen in the
logs, but the channel is live. `PACKAGE-AUDIT.md` established Zeasn cannot be
disabled (its provider is load-bearing), so the fix is network-side: add
`product.zeasn.tv`, `deviceportal.zeasn.tv`, `saas.zeasn.tv`, `acc-saas.zeasn.tv`,
`dev-saas.zeasn.tv` to hosts. Keep `accuweather.zeasn.tv` if the weather widget
is wanted.

Other holders of `INSTALL_PACKAGES` outside uid 1000: Play Store, GMS, package
installer, `com.cvte.tv.launcher.haumea`, `com.stark.store` (store, its update
host already blocked).

## 6–8. Updates — high / medium

| Component | Installed | Age | Updatable? |
|---|---|---|---|
| Security patch | `2024-09-05` | 26 months | no — vendor OTA (`myou.cvte.com`) is blocked and `SystemUpgrade` disabled; CVTE has not shipped a newer patch level for this build |
| Kernel | 6.6.47, built 2025-12-22 | — | only via firmware |
| WebView | `com.android.webview` 124.0.6367.219 | May 2024 | **no** — only `com.android.webview` is an allowed provider; Play cannot update the AOSP package |
| Play Store | 33.9.15 (system image) | 2023 | never self-updated (`lastUpdateTime` = factory) |
| GMS | 21.48.57 (updated 2026-11-12) | — | updates, but stays on a very old line |
| GSF / onetimeinitializer | `11-6639917` | Android 11 era | no |
| Katniss (voice search) | 3.10 | — | — |

The build is `userdebug` / `dev-keys`, verified boot `orange` (unlocked). It is
a vendor test-signed image, which is also the likely reason Google's components
are not moving: an uncertified device usually gets frozen versions (not
verified — the Play Store certification screen would confirm).

WebView matters most: Zeasn's ad web views, Stark and the launcher render remote
HTML through a Chromium that is 2.5 years behind. The only fix is a firmware
overlay allowing `com.google.android.webview` as a provider, which requires
editing `framework-res` — not a hosts-level change.

## 9. Fake battery blocks maintenance — medium

```
ro.boot.fake_battery = 1
dumpsys battery:  AC powered: false   status: 0   level: 0
BackgroundDexoptJobService  Unsatisfied: CHARGING BATTERY_NOT_LOW IDLE
```

A TV is always on mains, but the fake battery reports "unplugged, 0 %". Every
job that requires charging or a non-low battery can never run. On this unit
that is **13 of the 13 platform (`android`) jobs**, including ART's
`BackgroundDexoptJobService`, plus Katniss (4), YouTube Music (2), downloads and
network stack. Consequences:

- no profile-guided compilation, ever — apps stay on `verify` and JIT on every
  launch (71 of 93 compiled code paths are `verify`);
- 6 GMS code splits are `run-from-apk` (interpreted + JIT), in the most-killed
  process on the device;
- platform cleanups tied to these jobs (usage stats compaction, etc.) do not run.

Test fix, no persistence, reverts on reboot:
`adb shell dumpsys battery set ac 1; adb shell dumpsys battery set level 100`.
If it helps, a small init service like `playstore_guard` can apply it at boot.
`BOOT-AUDIT.md` showed forced `speed` compilation is slower here. This is
different: it lets the vendor's own `speed-profile` policy run as intended.
Measure before keeping it.

## 10–11. Ads and telemetry — medium

Zeasn's ad SDK state (`AD_SDK_SP.xml`), with no consent screen ever shown:

```
agreeTouProtocol=true   RECOMMEND_AD_AGREE=true   ad_dp_switch_on=true
INTERNAL_FULL_SCREEN_PLAY_MS=300000 (5 min)   INTERNAL_AD_BANNER_PLAY_MS=60000
ad_uuid=<set>
```

Ad delivery is already dead because `ssp.zeasn.tv`, `ssp-acc` and `staticssp`
are blocked, so nothing is shown. The remaining open vendor endpoints are
telemetry and remote config:

| Host | Used by | Purpose (from code) |
|---|---|---|
| `log.saas.zeasn.tv` | Zeasn | event log upload |
| `deviceportal.zeasn.tv` | Zeasn | device registration / remote push (see 5) |
| `acc-recommend.zeasn.tv` | Zeasn | recommendation / ad feed |
| `ping.zeasn.tv` | Zeasn | heartbeat |
| `product.zeasn.tv` | Zeasn | app update list (see 5) |
| `stark-cloud.cvte.com` | `ucservice`, `industries` | launcher auth / Stark cloud; **live HTTPS seen** to 163.181.253.x (Alibaba CDN) |
| `tvweb.cvtapi.com` | `ucservice`, `industries` | launcher web config |
| `smes-md.cvte.com` | `api.impl` | factory MES endpoint |

During a 2-minute idle sample, only two external connections existed: GMS to
Google (`5228`) and `ucservice` to the Alibaba CDN. Blocking `stark-cloud` and
`tvweb` may break launcher sign-in or Stark tiles, so test them one at a time.
The Zeasn log/ping/recommend hosts are safe to add.

## 12. Governor locked at max — low

Boot rc files set `schedutil` at `sys.boot_completed`, but the governor reads
`performance` and `time_in_state` shows 1.2 GHz for 97 % of uptime, even with only
the clock screensaver up. The writer is `vendor.huanglong.hardware.hwdfp@1.0`
(strings: `cpufreq/policy0/scaling_governor`, `drop_caches`,
`ksm/pages_to_scan`), driven by `imdfp` in `system_server`. Thermals are fine
(55 °C), so this costs power and heat, not smoothness. It is not worth fighting.
`BOOT-AUDIT.md` measured the governor as neutral for boot.

Related: `persist.sys_im.appPrelaunch.enable=true`. On 1.5 GB RAM, speculative app
prelaunch competes with the ~76 low-memory kills seen in 4 h. It is a candidate for
a measured A/B test, not a blind change.

## 13–14. Idle polling — low

Threads with the most CPU over 4 h of mostly idle time:

| Process / thread | CPU (ticks, 10 ms) | Note |
|---|---|---|
| `android.hardware.audio.service` HwBinder threads | ~94,000 (≈16 min) | AudioFlinger is in **standby**; the HAL is being called, not playing |
| `vnaudiomanager` `<pre-initialized>` | 33,761 | the vendor SDK poll thread from `DEEP-AUDIT.md` |
| `api.impl` `<pre-initialized>` | 33,753 | same |
| `screenshare.platform` `<pre-initialized>` | 18,287 | same |
| `hwtvmw` `src_detect` / `atvservice` | 6,806 / 6,072 | input-source detection loop |

Together that is roughly 40 CPU-minutes per 4 h at idle (≈3 % of the SoC). It is
vendor architecture. Nothing removable drives it.

`system_server` thread `pool-1-thread-1` calls `CameraManagerGlobal` every
500 ms: `Camera service is unavailable` is **831 of ~1,500** error-log lines.
`cameraserver` only starts `on property:vendor_im.camera_exist=true`, so on this
camera-less TV the poller never succeeds. Cost is small (13 s CPU / 4 h) but it
floods the log buffer and hides real errors.

## 15–16. Platform defects — low

- `ro.sys_im.net.bpf_disabled=true`: netd's BPF maps are not pinned, so
  `dumpsys netstats` is empty and throws (540 `NetworkStats` errors). Per-app
  data usage, Data Saver and "restrict background data" silently do nothing.
  A firewall therefore has to be hosts-based, as it already is.
- Zeasn churn: killed by low-memory 6 times, restarted each time by a
  `GeneralProvider` query (`Ad_CVTE_2013800 ### GeneralProvider query`).
  Memory-neutral but adds start-up CPU.
- `com.example.user.myapplication` at `/system/app/direc-tboot` looks alarming
  (uid 1000, template name) but is benign: a single `FallbackHome` activity at
  priority −1000, the stock Android direct-boot placeholder launcher.

## 17. Storage hygiene — low

`/data/local/tmp` holds ~180 MB of leftovers from earlier sessions (`apiimpl.dump`
56 MB, `central.dump`, `d_pkg.txt`, screenshots, `.sh` helpers). Another ADB
client was writing there during this audit, so nothing outside this audit's own
files was deleted. Clean it once that work is finished.

---

## Recommended order

Nothing below has been applied. Each is reversible.

| Step | Change | Risk | Revert |
|---|---|---|---|
| 1 | Add Zeasn `product`, `deviceportal`, `saas`, `acc-saas`, `dev-saas`, `log.saas`, `ping`, `acc-recommend` to `/system/etc/hosts` | low | restore `hosts.bak.20261128` |
| 2 | `stop at_sudo`; remove its property trigger and the two `chmod 777` lines in `init.cvteat.rc` | low–medium (factory test mode stops working) | restore rc from backup |
| 3 | Test `dumpsys battery set ac 1` / `level 100`, let bg-dexopt run overnight, compare cold starts | low (cleared by reboot) | `dumpsys battery reset` |
| 4 | Decide on ADB exposure (cable-only or off when idle) | none to the TV; changes how this project connects | `setprop persist.adb.tcp.port 5555` |
| 5 | Try blocking `stark-cloud.cvte.com` / `tvweb.cvtapi.com` one at a time | medium (launcher auth) | remove the line |
| 6 | A/B `persist.sys_im.appPrelaunch.enable=false` against kill rate | low | set back to `true` |

Not recommended: forcing SELinux enforcing (boot risk), fighting the
`performance` governor, or replacing WebView without a framework overlay.

## Applied fixes (2026-11-28, 16:20–16:50)

All verified after a cold reboot at 16:46 (boot completed in ~30 s, vendor
home in front, 0 crashes). Copies of every new or edited file are in `vendor-rc\`.

| Finding | Change | Verified after reboot | Revert |
|---|---|---|---|
| 1 ADB open to LAN | `/system/bin/adb_guard.sh` + `/system/etc/init/adb_guard.rc`: tcp 5555 accepts only `lo`, `eth0` (cable recovery path) and the owner PC by MAC `ac:12:03:a6:b1:34`; everything else DROP, IPv4 + IPv6 | chain hooked in both; PC packets counted on the allow rule, DROP 0 | delete both files, reboot |
| 2 `at_sudo` | `init.cvteat.rc`: service marked `disabled`, `persist.sys.at_sudo` trigger commented out; service stopped | not running, `cvte.at_sudo` not registered | `/data/local/tmp/init.cvteat.rc.orig` or `vendor-rc\init.cvteat.rc` |
| 4 world-writable p50 | `chmod 777` lines for `mmcblk0p50` and `factorydata` commented out | p50 `brw------- root`; `factorydata` still `660 system` (vendor `initfacdata` sets it) | same rc backup |
| 5, 11 Zeasn push + telemetry, CVTE MES | 14 hosts added (`product`, `deviceportal`, `saas`, `acc-saas`, `dev-saas`, `log.saas`, `dev-log.saas`, `ping`, `acc-recommend`, `dev-recommend`, `smarttv`, `acc-smarttv`, `dev-smarttv` `.zeasn.tv`, `smes-md.cvte.com`) | resolve to 127.0.0.1; `accuweather.zeasn.tv` and Google still public | `hosts.bak.20261128-pre-fw` |
| 11 CVTE launcher cloud | `stark-cloud.cvte.com`, `tvweb.cvtapi.com` added to hosts | launcher reaches home normally; `ucservice` logs `ConnectException` and carries on | delete the two lines |
| 10 Zeasn ad consent | `RECOMMEND_AD_AGREE` and `ad_dp_switch_on` set to false | `RECOMMEND_AD_AGREE` stays false; **Zeasn rewrites `ad_dp_switch_on=true` on start**, which is harmless because its SSP hosts are blocked | `/data/local/tmp/AD_SDK_SP.xml.orig` |
| 9 fake battery | `/system/bin/battery_fix.sh` + `battery_fix.rc`: `dumpsys battery set ac 1 / level 100 / status 5` at boot | `AC powered: true, level 100`; bg-dexopt now only waits on IDLE (TV standby) | delete both files, reboot |
| 14 camera log flood | `persist.log.tag.CameraManagerGlobal=S` | 0 lines (was ~4/s) | `setprop persist.log.tag.CameraManagerGlobal ""` |
| 17 temp leftovers | 162 MB of dumps, screenshots and APK copies deleted from `/data/local/tmp`; all `*.orig`, `hosts.bak*`, wallpaper, `appStore.db` and the other session's APKs kept | 27 MB left | — |

### Round 2 (17:00–17:30, owner request)

| Change | Detail | Verified (cold reboot, 17:25) | Revert |
|---|---|---|---|
| ADB lock removed | `adb_guard` deleted: ADB is open to the LAN again, by owner choice | — | restore `vendor-rc\adb_guard.*` |
| adbd root at boot | `/system/etc/init/adb_root.rc` sets `service.adb.root=1` at `post-fs-data` | `id -u` = 0 straight after boot | delete the rc |
| **SELinux enforcing** | `/system/bin/selinux_enforce.sh` + `selinux_enforce.rc`: `setenforce 1` 60 s after `boot_completed` (the kernel cmdline still says permissive, and `bootargs` is untouched, so boot itself cannot be broken by this) | `Enforcing` at 107 s uptime, 0 crashes | delete both files and reboot, or `setenforce 0` |
| Removed for user 0 | `com.zeasn.services.general`, `com.stark.store`, `com.cvte.industries`, `com.cvte.factory.at`, `com.cvte.factory.service` | `installed=0` after reboot; the launcher cold-started cleanly after each removal | `pm install-existing --user 0 <pkg>` |
| HOME chooser fixed | `com.tvhome.modern/.HomeActivity` (the other session's launcher) component disabled; HOME role set to `haumea` | 1 HOME candidate, Home key goes straight to the vendor home | `pm enable com.tvhome.modern/.HomeActivity` |

Kept at owner request: casting (maxhub, screenshare.platform, DLNA, Miracast),
clock screensaver (`pictorial`), Google voice search (Katniss).

Tested under enforcing: home screen, volume, input-source menu (reads the
current source from the TV API), picture and sound settings (read and write),
YouTube playback (`PLAYING`), scrcpy, root ADB. Not tested by hand: casting
from a phone, voice search, HDMI-CEC, standby/wake. Watch for breakage there.

Denials seen under enforcing (none caused a visible failure):

| Domain | Target | Note |
|---|---|---|
| `system_app` (TV API) | `block_device` read on `mmcblk0p37` (`factorydata`) | factory partition is unlabelled; the UI still shows and changes settings |
| `system_app` | `sysfs_net` dir search | network-info probe |
| `hal_audio_default` | `device` dir | audio HAL scanning `/dev`; audio playback worked |

Side notes: the DBC toggle in picture settings did not respond to injected
keys to switch back **off**, in permissive mode too. It was left **on**; set it
with the remote. `pictorial` crashed once (16:55) on `ECONNREFUSED` to a
blocked ad host and was restarted by its service.

### Round 3: hunt for rerouting, ads, installs without consent, resource favouritism, telemetry (17:27–17:45)

Raw data: `audit-20261128\hunt\` (43 files) and `/data/local/tmp/hunt_launches.1735.log`.

**Found:**

| Area | Finding |
|---|---|
| Installs without consent | **23 pending install sessions** in PackageInstaller. The ones captured were `com.stark.store` installing `com.google.android.youtube.tv` (the fake WebTube) over genuine YouTube, created 11-27 20:59–21:03, tagged `installReason=4` (= "user requested") with no user action |
| Installs without consent | **USB silent installer**: `copyapk` / `installapk` (root) copy any `apkinstall/` folder from a USB stick into `/cdata` and `pm install` it with no prompt; `copyapk` was still triggerable via `sys.cvt.apk_copy=1` |
| Installs without consent | `pictorial` 7.7.2 (11-14) and GMS 21.48 (11-12) were installed **as shell/root**, before this project, so they came through a root installer or ADB, not Play. `youtube.music` was installed by the Stark store |
| Resource favouritism | 7 vendor processes at `oom_score_adj −800` (never killed for memory, ~570 MB): `maxhub` cast, `screenshare.platform`, `api.impl`, `globalui`, `imstandbyservice`, **`ucservice`**, `vnaudiomanager`. GMS and user apps get killed instead |
| Resource favouritism | `persist.sys_im.appPrelaunch.enable=true`: the framework **starts YouTube in the background on speculation** (`Start proc … for prelaunch`) |
| Telemetry | `ucservice` (launcher "auth", phones home to `stark-cloud`) listens for every **PACKAGE_ADDED/REMOVED/REPLACED**, SCREEN_ON and connectivity change |
| Telemetry | Every app switch is written to `persist.sys.current/prev/top.apk` and `.class`, readable by any app without permission. The writer is in the vendor framework; not fixable without a framework patch |
| Telemetry | `maxhub` cast receiver holds FINE_LOCATION (**used 20 h ago**), RECORD_AUDIO, GET_USAGE_STATS (used 15 days ago); the launcher holds GET_USAGE_STATS + INSTALL/DELETE_PACKAGES; `api.impl` listens for Google ACCOUNT_REMOVED |
| Ads | The launcher's "Applications recommandées" row shows promoted install tiles (Prime Video, AIAChannel "Free", MovieArk, store) for apps that are not installed; "Populaire" is the YouTube recommendation feed |
| Rerouting | **None at network level** (no proxy, private DNS, NAT or ip-rule redirects; hosts file is the only DNS override). Link handlers are correct. The earlier "input key opened YouTube" was not reproducible; no unrequested activity start was logged during the hunt |
| Network | 90 s idle sample after the fixes: only GMS → Google 5228 and local DLNA |

**Fixed:**

| Change | Revert |
|---|---|
| All 23 pending install sessions abandoned (`pm install-abandon`) | — |
| `copyapk` trigger commented out and service marked `disabled` in `init.installapk.rc` (backup `/data/local/tmp/init.installapk.rc.pre-hunt`, copy `vendor-rc\init.installapk.rc.hunt`) | restore the backup |
| `com.cvte.tv.ucservice` removed for user 0; the launcher cold-starts and renders fine (only the brand-logo slot goes blank) | `pm install-existing --user 0 com.cvte.tv.ucservice` |
| `maxhub`: uid appops FINE/COARSE_LOCATION, RECORD_AUDIO and GET_USAGE_STATS set to `ignore`; casting still listens on 8008/8009 | `appops set com.maxhub.screenshare.server.tv <OP> allow` |
| Launcher: GET_USAGE_STATS set to `ignore` | `appops set com.cvte.tv.launcher.haumea GET_USAGE_STATS allow` |
| `persist.sys_im.appPrelaunch.enable=false` | set back to `true` |

All verified after a cold reboot at 17:45: enforcing, root ADB, vendor home,
casting ports up, 0 sessions, 0 crashes, swap barely touched (767 MB free).

Still left by design: the 6 remaining `−800` vendor processes (cast, TV API,
OSD, standby, audio; each needed or kept on request), the promoted tiles in
the launcher (server-driven inside the launcher), and the
`persist.sys.current.*` foreground-app properties (written by the vendor
framework).

### Round 4: dead code, boot speed and boot logic (17:45–18:00)

**USB APK installer:** the owner said "keep this". Restoring the vendor
original was blocked by the session's permission policy, so `copyapk` stays
**disabled** pending a clear decision. To re-enable it, copy
`/data/local/tmp/init.installapk.rc.orig` over
`/vendor/etc/init/hw/init.installapk.rc` (after `adb remount`) and reboot.

**Dead APKs deleted from the read-only partitions** (all were already
uninstalled for user 0; backups in `apks-original\removed-20261128\`, 136.5 MB):
`E2eeContactKeysProvider`, `zean-service`, `CleanupStub`, `cvte-fac-v7-service`,
`google-android-feedback`, `cvte-license-info-menu`, `StarkIndustries`,
`UCService2`, `LiteStarkAppStore`, `cvte-fac-v7-at`, `seraphic-open-browser`,
`LiteTvAssistant`, `CameraExtensionsProxy`, `SystemUpgrade` (`.apk.bak`).
`gms-core-backup-store` (Google restore) was kept for factory-reset setup.
PackageManager purged all of them and their `/data/data` dirs on the next boot.
Packages: **71** (84 at the start of the project).

| Space | Before | After |
|---|---|---|
| `/system` free | 147 MB | **214 MB** (+69 MB) |
| `/vendor` free | 81 MB | **131 MB** (+51 MB) |
| `/data/local/tmp` | | −24 MB (APK copies `lts`, `gu`, `industries`; `lts`/`gu` backed up) |

Note: `/system` and `/vendor` are fixed-size images. Freeing them makes
future firmware edits easier and speeds up the boot scan; it does not add
space for user apps (`/data`, 2.0 GB free).

**Boot timing** (`boot-runs.csv`, tag `deadcode`):

| | enable_screen | launcher draw |
|---|---|---|
| project start | 21.10 s median | — |
| `noanim2` (before today) | 20.06 s median | 1.97 s |
| `deadcode` (3 runs) | **19.85 s median**, best 18.72 s | **1.67 s** |
| later single boots | 18.92 s, 19.07 s | — |

Current shape: kernel + init ~5.2 s, zygote preload ~2.9–3.8 s, system services
~5–6 s, ams_ready → screen ~3.0 s (persistent vendor apps, then the launcher).

**Boot logic findings:**

| Finding | Action |
|---|---|
| `at_script` (root, `u:r:su:s0`, started by something ~25 s after boot) **runs any `AT_DEBUG/cvte_script_file.sh` from a USB stick as root**; otherwise it wipes that folder and copies getprop, ps, ANR traces and df onto the stick | service redirected to `/system/bin/true` in `init.cvteat.rc` (backup `/data/local/tmp/init.cvteat.rc.pre-atscript`, copy `vendor-rc\init.cvteat.rc.current`) |
| Vendor one-shots each boot (`at_v10`, `ctl_sys/eth/wifi/reset/factorydata`, `androidID`, `bootvideo`) | parallel and short, not on the critical path; left alone |
| `/` (system) comes up **read-write** on every boot (a `remount` process runs at ~5 s and ~7 s, left over from earlier `adb remount`) and first-stage `e2fsck` is missing, so every power cut leaves it dirty | `selinux_enforce.sh` now runs `mount -o ro,remount /` 60 s after boot. **Run `adb remount` before any future /system edit** |
| `system`, `vendor`, `product`, `odm` carry the ext4 "not cleanly shutdown / unchecked" flag | cannot clear without `e2fsck`; harmless with the journal, but an `e2fsck -fy` from recovery would clear it |
| `mount data partion error!!!, will reboot recovery` in dmesg | spurious vendor message; userdata was `clean` and mounted rw at 4.26 s |

### Round 5: resource and drawing optimisation (18:20–18:55)

Benchmark: `perf.sh` (scroll the launcher with remote keys, then gfxinfo,
SurfaceFlinger, meminfo, idle `top`). Outputs: `audit-20261128\perf_baseline.txt`,
`perf_baseline2.txt`, `perf_after.txt`.

**Root causes found:**

| Cause | Cost | Fix |
|---|---|---|
| **My own bug**: the round-2 `adb_root.rc` had `on property:sys.boot_completed=1 && property:service.adb.root=1 → setprop service.adb.root 1`, a trigger that re-fires itself | `init` at **91–118 % CPU**, ~1,077 property sets/s, from 17:00 to 18:30 | block removed; `adb_root.rc` now only sets the property at `post-fs-data`. Found by diffing the property areas: the hot property was `service.adb.root` in `shell_prop` |
| Launcher draws a bouncing "︿" chevron forever; with HWC doing **client (GPU) composition** for every layer, each frame re-composites the whole 1080p screen | launcher 54–63 %, SurfaceFlinger 48–52 %, 60 frames/s at idle | `settings put global animator_duration_scale 0` (window/transition were already 0). Idle frames 634/10 s → **0** |
| Vendor shipped the statsd APEX **without the statsd binary**; every process that logs stats spins in `libstatssocket` `BufferWriterQueue` retrying `/dev/socket/statsdw` | **22.7 %** of a core (5 persistent system-uid vendor apps) | `statsd_stub.rc` + `statsd_stub.sh`: init creates `statsdw` (dgram, `u:r:statsd:s0` socket context) and a `cat` loop discards the writes. Retry threads 22.7 % → **0 %**, stub ~0.3 %, 0 SELinux denials under enforcing |

**Measured, idle home screen:**

| | first baseline | after init fix | **final** |
|---|---|---|---|
| CPU busy (of 600 %) | 267 % | 155 % | **36 %** |
| PSI cpu `some` avg10 | 13.6 % | 7.2 % | **1.5 %** |
| launcher / SurfaceFlinger | 58 % / 52 % | 54 % / 48 % | **3.0 % / 1.1 %** |
| MemAvailable | 610 MB | 616 MB | 609 MB |

Scroll test: median frame 14 → 12 ms; jank 0.37 % (4/1087) → 1.83 % (7/383).
With animations off, each focus move is one heavier frame instead of an eased
series; not visible as stutter, but recorded.

**Tested and rejected:** `vm.swappiness` 60 → 100. A/B with the same 2×6-app
launch sequence gave 19 vs 20 kills and 18.1 s vs 19.2 s total launch time at
60 vs 100, so it was reverted to the vendor 60. Kills on this unit are driven by
lmkd PSI, not by swap preference.

**Left as is:** HWC client composition for all layers (Huanglong HWC 2.1;
not changeable without the vendor HAL), audio HAL ~11 % at idle (HwBinder
polling from `vnaudiomanager`), and the camera-service retry in
`system_server` (log muted; starting `cameraserver` is not safe here).

Revert: `settings put global animator_duration_scale 0.5`; delete
`/system/etc/init/statsd_stub.rc` + `/system/bin/statsd_stub.sh` and reboot.

### Round 6: dead / unused / no-value code sweep (18:55–19:10)

Inventory: `audit-20261128\inventory_packages.txt` (size, running state, last use per package).

| Item | Verdict | Action |
|---|---|---|
| `cvte_ctl_sys` **`CloseSelinux`** branch (`setenforce 0`), reachable via `debug.cvte.sys` (`debug_prop`, referenced by `cvte-api-service`) | no value, undoes enforcing | **neutralised** (prints "blocked"); tested: still Enforcing |
| `cvte_ctl_sys` **`DeleteFile`** branch (root `rm -rf $2`) | no value, root deletion primitive | **neutralised**. Original: `vendor-rc\cvte_ctl_sys.orig`, `/data/local/tmp/cvte_ctl_sys.orig` |
| `cvte_ctl_eth` `dropbear` branch (SSH server) | dead: no `dropbear` binary on the firmware | left (inert) |
| `com.google.android.apps.youtube.music` | installed by Stark without consent, never opened | uninstalled (owner choice) |
| `com.tvhome.modern` | the other session's launcher, Home disabled | uninstalled (owner choice; APK copy `apks-original\removed-20261128\tmp_lts.apk`) |
| `Download/uptodown-…activitylauncher.apk` (15 MB) | stray APK | deleted |
| Stremio, Shahid, Spotify | never opened per usage stats | **kept** (owner choice) |
| `com.cvte.tv.media` (USB player, ~16 MB RAM, always running) | unused so far | **kept** (owner uses or may use USB) |
| `com.huanglong.imdfpservice` (34 MB), `com.cvte.tv.focushelper` | `PERSISTENT` system-uid, no own process, so they likely load into `system_server` | **kept**: removal risks a bootloop |
| NFC, Passpoint OSU login, location-history stub, `cvte.tvservice`, HTMLViewer | never run, no runtime cost | kept: nothing to gain at runtime |
| `cvt_boot_counter.sh` (remounts `/odm` rw each boot) | factory-menu hours meter (74 boots / 67 h) | kept |
| `cvte_ctl_reset DataClean`, `cvte_ctl_eth ReloadMAC`, wifi scan helpers | used by factory reset and the factory menu | kept |
| Fonts (68 MB), `/system/lib`, framework, `/vendor/lib` | needed for rendering, loaded by core services | kept |
| `/data`: dalvik-cache 880 KB, ANR/tombstones/dropbox ~200 KB | nothing stale of note | — |

Result: `/data` free 2127 → **2186 MB**; packages 71 → **69**; boot 19.56 / 19.59 s
(tag `sweep`), consistent with `final`; idle CPU 563 % of 600 % free; 0 crashes.

### Round 7: modern, ad-free home screen (19:00–19:30)

**Constraint:** this firmware's Home intent is `MAIN` + `HOME` + **`COMMON_HOME`**.
Launchers from Play declare only `HOME`, so none of them can become the real
default (this is what caused the earlier black-screen boot). Solution: keep
the vendor launcher as the system Home (safety fallback) and let an ad-free
launcher take over through its accessibility service.

| Change | Detail |
|---|---|
| Installed **Projectivy Launcher 4.74** (`com.spocky.projengmenu`) from Play | ad-free TV launcher with a "replace current launcher" mode |
| Accessibility service enabled | `settings put secure enabled_accessibility_services com.spocky.projengmenu/com.spocky.projengmenu.services.ProjectivyAccessibilityService` |
| Onboarding choices | TV-input read: **allowed** (needed for input tiles); notification access: **denied**; anonymous usage + crash reports: **off** |
| Categories | only **Apps TV** visible; Apps Mobile, Paramètres, Affichage, Applications, Système, À propos hidden. Settings stay reachable from the gear icon |
| Animations | window / transition / animator = **0.5** (smooth). The idle-redraw problem was the vendor launcher's chevron; Projectivy at idle = **0 frames, 0 % CPU** |

Verified after a cold reboot: vendor home at 30 s, **Projectivy from ~60 s**,
override bound, SELinux enforcing, **0 YouTube auto-launches** (the vendor
launcher's recommendation deep-link no longer reaches the screen), 0 crashes.

Behaviour notes:

- **Home toggle:** the TV-API `HotkeyManager` (`isLauncherGoToTv`) sends Home
  to the live-TV activity (`com.cvte.tv.setting/.TvSettingActivity`,
  category `TV_HOME`) when a home app is already in front. Home therefore goes
  app → Projectivy → live TV (last input) → Projectivy. This was the stock
  behaviour too; changing it would need a patch to `cvte-api-service`.
- **Force-stopping Projectivy unbinds its accessibility service** (normal
  Android behaviour). After that, Home stays on the vendor launcher until the
  service is re-enabled (`enabled_accessibility_services` set to empty, then
  set again). A crash or LMK kill rebinds automatically.
- **Scroll cost:** Projectivy is GPU-bound (GPU 10 ms median / 16 ms p90 per
  frame) on a GPU fixed at 600 MHz with client composition; frame median 20 ms
  (~50 fps), 8.6 % late frames, against ~12–14 ms on the vendor launcher. It
  comes from the full-screen photo wallpaper. Hiding the second row cut GPU
  time from 12 to 10 ms.
- Wallpaper source: Wikimedia Commons, rotating, "zoom" transition.

Revert: `pm uninstall com.spocky.projengmenu` and clear
`enabled_accessibility_services`; the vendor launcher is untouched.

### Round 8: remote control, mouse key, and an enforcing pitfall (19:30–20:05)

**Remote path:** the IR remote is read by `/vendor/bin/android_ir_user` from
`/dev/soc_ir` and injected via `/dev/vinput` into the `HL_keyboard` (keys)
and `HL mouse` (pointer) input devices. Keys are then routed by the TV-API
`HotkeyManager` (in `com.cvte.tv.api.impl`) using
`/cdata/project_id/1/menu_config_xml/hotkey.xml`. Note: `input keyevent <n>`
takes framework keycodes, not `.kl` scan codes; inject vendor keys **by
name** (`input keyevent KEYCODE_CVT_NETFLIX`).

**Why the mouse key did nothing:** the system cursor (`com.cvte.mouse.*` inside
the TV API) is gated by `menu_config_xml/mouse_control.json`. Its whitelist
held only `com.android.browser`, which does not exist on this TV, so the
cursor could never appear. Not caused by today's changes.
Fix: whitelist + `com.stremio.one`, `net.mbc.shahidTV`,
`com.spotify.tv.android`, `com.android.vending`. Verified: the mouse key shows
the cursor in Stremio and the arrows move it (`enter MouseControl`), under
enforcing. Backup: `vendor-rc\mouse_control.json.orig`,
`/data/local/tmp/mouse_control.json.orig`.

**Dead shortcut keys remapped** (`hotkey.xml`; backup `vendor-rc\hotkey.xml.orig`,
`/data/local/tmp/hotkey.xml.orig`):

| Key | Was | Now |
|---|---|---|
| Netflix (`CVT_NETFLIX`) | Netflix (not installed) | **Stremio** |
| Prime (`CVT_AMAZON_PRIME_VIDEO`, `QUICK_START7`) | Prime Video (not installed) | **Shahid** |
| Apps (`CVT_APPS`), `QUICK_START6` | Stark store (removed) | **Projectivy all-apps panel** |
| Browser (`CVT_BROWSER` via `browser_package`) | Seraphic browser (removed) | **Play Store** |
| `QUICK_START4` | Stark store home | **Play Store** |

All verified by name-injection after a reboot.

**Enforcing pitfall found and contained:** restarting `com.cvte.tv.api.impl`
under enforcing makes it crash-loop (denied `/data/hoteldata/hotel_mode.db`,
then `/mnt/vendor` config → `NullPointerException` in `GlobalConfig`), and
Rescue Party rebooted the TV (`reboot,rescueparty`). At boot the service
starts during the permissive minute, so only a later crash triggers this.

- `/data/hoteldata` relabelled `system_app_data_file` (also re-applied in
  `selinux_enforce.sh` before `setenforce 1`).
- **Watchdog** in `selinux_enforce.sh`: if the TV-API pid changes twice within
  ~30 s or disappears for 20 s, it switches to permissive and logs
  `TV-API crash loop detected`. Tested: kill under enforcing → permissive
  after 15 s, service stable.
- `persist.sys.disable_rescue=true` (the vendor's own AT-mode switch) so a
  vendor crash loop can no longer escalate Rescue Party toward a
  factory-reset prompt. Revert: `setprop persist.sys.disable_rescue false`.

Crash log today: 18 × `api.impl` (all from the two deliberate restart tests),
1 × `pictorial`.

### Round 9: system-wide mouse, Home fixes, vendor home features (20:05–20:20)

**System-wide remote mouse:** `mouse_control.json` whitelist **and blacklist
emptied**. With an empty whitelist the vendor `MouseControl` allows the cursor
in every app. Verified: cursor in YouTube (previously blacklisted); on the
Projectivy home the mouse key shows the vendor "Move" overlay. Backup of the
vendor original: `vendor-rc\mouse_control.json.orig`.

**Home fixes** (all verified after a reboot):

| Problem | Fix | Result |
|---|---|---|
| Home on Projectivy jumped to live TV | `hotkey.xml`: `<SkipHotKey package="com.spocky.projengmenu" class="…ui.home.MainActivity"><keycode>KEYCODE_HOME</keycode>` | 3 Home presses on Projectivy stay on Projectivy |
| Vendor home showed 20–40 s after boot | `projectivy_guard.rc` + `projectivy_guard.sh`: at `boot_completed` re-enables the accessibility override and opens Projectivy | Projectivy in front at **22 s** (boot completes ≈ 20 s) |
| A force-stop disabled the override until manual re-enable | guard loop every 30 s: if the package flag is `stopped=true` (only a force-stop sets it), re-enable the override + reopen Projectivy. Low-memory kills are ignored (Android rebinds by itself), so playback is never interrupted | Home back on Projectivy within ≤ 30 s of a force-stop |

Note: Projectivy only re-arms its "replace current launcher" interception
after its home activity has been opened, which is why the guard reopens it.

**Vendor home features in Projectivy:** Wi-Fi (status-bar icon), settings
(gear → Paramètres Android → vendor `com.cvte.settings`), clock, all apps
(remote Apps key). HDMI/inputs: the vendor does **not** register inputs with
Android's TV input framework (`dumpsys tv_input` empty, no `TvInputService`),
so Projectivy cannot list them. Use the remote Source key (→ live TV, press
again for the input picker). A home tile would need a small stub APK.
The "Live TV" and "Raccourcis" categories were set visible but stay empty for
that reason.

### Round 10: air-mouse remote, and SELinux enforcing reverted (20:20–20:30)

**Why the remote mouse "stayed still":** the remote is a **BLE air mouse**
("TV Remote", 8D:E4:D6:5C:0F:4E, bonded). Its motion arrives over Bluetooth as
the `TV Remote Mouse` input device. **Bluetooth was off and could not start
under enforcing**: `hal_bluetooth_default` was denied `/dev/atbm_ioctl` (the
ATBM6032X Wi-Fi/BT combo chip) → `SIGABRT` in `bt_stack_manage`, and
AdapterService restart was deferred 30 min.

**Decision: SELinux back to permissive (vendor default).** Enforcing broke
Bluetooth (remote motion, BT audio) and made `api.impl` unrestartable; the
vendor policy is incomplete. `selinux_enforce.sh` now only remounts `/`
read-only and keeps the `hoteldata` label; no `setenforce 1`, no watchdog.
After `setenforce 0` + BT enable: BT on in 4 s; remote reconnected on a key
press as `TV Remote Keyboard` / `TV Remote Mouse` / `TV Remote` (bus 0005).
`bluetooth_on=1` persists.

All other hardening from rounds 1–9 stays (at_sudo, at_script, ctl_sys
blocks, p50 perms, hosts, removed apps, stub statsd, …).

**Pending:** a "TV Sources" launcher app (HDMI 1–3, AV, TV, USB when present,
TV settings) for the Projectivy home. Needs the Android build tools; the
SDK licence must be accepted by the owner (command in the session notes).

Not changed, by decision: WebView / security
patch (need a firmware build), `performance` governor (costs power, not
smoothness), BPF networking (vendor-disabled in the kernel build), and
`appPrelaunch` (needs hours of use to A/B against the kill rate).

### Incident: black screen at 16:25–16:43

The TV showed the logo, then stayed black and ignored the remote. Two things
overlapped:

1. During the camera test, `start cameraserver` was run by hand. The TV
   dropped off the network right after, so that probably triggered a restart.
   Never start `cameraserver` on this unit.
2. **The boot then hung for a different reason.** The other session had
   disabled the vendor home `com.cvte.tv.launcher.haumea/.ui.home.HomeActivity`
   to replace it with `com.tvhome.modern`, but that app never resolved for
   `HOME` + `COMMON_HOME`. `WindowManager` logged
   `No home screen found for Intent { … HOME, COMMON_HOME }`, so the system had
   no home to show, `boot_progress_enable_screen` never fired and
   `sys.boot_completed` stayed empty. With the boot animation removed
   (`nobootanim.rc`), that looks like a dead TV. Wi-Fi does not come up in
   that state.

Recovery: TV cable straight to the PC, a one-client DHCP responder on the PC
handing out `192.168.42.2` (the TV was sending DHCP DISCOVER from
`B4:04:29:3C:B2:01`; the README's `E4:…` MAC is wrong), `adb root`,
`pm enable` the vendor HomeActivity, then `am start` it. The boot completed at
once.

**Rule for future launcher work:** never disable the vendor HomeActivity until
`cmd package query-activities -a android.intent.action.MAIN -c android.intent.category.HOME -c android.intent.category.COMMON_HOME`
lists the replacement. `FallbackHome` alone means the next boot will hang.

## Not verified

- What commands `cvte.at_sudo` accepts (deliberately not invoked).
- Payload sent to `stark-cloud.cvte.com` (TLS; would need interception).
- Google Play device-certification status (check Play Store → Settings → About).
- Full host sweep of the launcher, screensaver and Stark APKs: their dex is
  compressed inside the APK. Their ad hosts were covered by the dex scans in
  `DEEP-AUDIT.md` and are already blocked.
