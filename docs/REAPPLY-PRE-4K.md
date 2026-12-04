# Re-applying the pre-4K stack after the vendor flash

**Written 2026-12-04.** The TV was restored with the vendor `allupgrade` stick on
2026-12-01. That rewrote `/system`, `/cdata` and `/data`, so every file and every
property this repo had put on the device is gone. This is the exact order to put
it back, **without** the forced-4K work.

Nothing here has been executed against the new firmware yet. Every "expected"
line is a prediction from `backups\2026-12-01-pre-4k\` (the last dump taken on
the old build). Verify each one before moving on.

---

## 0. The line that is drawn

| | |
|---|---|
| **Re-applied** | the console home, the HOME bridge, the screensaver app, the YouTube blocker, the system hosts block, the boot services, the display baseline |
| **Not re-applied** | every write from the 4K session: `wm size 3840x2160`, `wm density 480`, `persist.vendor.hwc.4kHighRefresh.*`, the `VirtScreenProbe` middleware call |

The 4K video flag (`uhd` -> `sys.display-size=3840x2160`) is **not** in that list
and is treated separately in section 5: it is written by `power_key.sh` only
after `sys.boot_completed=1`, so it cannot affect boot either way.

---

## 1. The commits that belong to the 4K attempt

Found with `git log --grep`, `-S 'sys.display-size'` and the `4k-fix.md` history.
Only two of them changed the device; the rest are records.

| Commit | Date | What it did | Device writes |
|---|---|---|---|
| `11e98b8` | 2026-11-30 | plan: 4K / highest-Hz target | none (docs) |
| `f545df3` | 2026-11-30 | set panel to 1920x1080@120, log the measurement | `cmd display set-user-preferred-display-mode 1920 1080 120` |
| `5849890` | 2026-12-01 | launcher: "display mode and 4K"; added `mode` + `uhd` to `power_key.sh`, the two Settings rows | `power_key.sh`, `power_key.rc`, launcher APK |
| `60a1fe5` | 2026-12-01 | `4k-fix.md` + the falsification test | `setprop persist.vendor.hwc.4kHighRefresh.enable 1`, `...maxSupportFps 60`, reboot, then cleared |
| `6890b73` | 2026-12-01 | middleware probe recorded | `app_process ... VirtScreenProbe set 2` (in-memory, inert) |

The device writes are listed in `4k-fix.md` "Appendix: commands used" and were
reverted there except the probe. `wm size 3840x2160` / `wm density 480` were
tested at 19:11 (screenshot `backups\2026-12-01-pre-4k\wm-size-4k.png`) and
reported reset before the 19:33:45 reboot.

**What this does not establish.** `4k-fix.md` section 8 says every 4K write was
reverted or inert before that reboot, so the docs do not prove the 4K work
caused the brick. The exclusion below is still correct - it is your decision and
the 4K UI was closed on the measurements anyway - but if the TV dies again, the
cause was something else and the phase gates in section 4 are what will find it.

---

## 2. The pre-4K device state, measured

From `backups\2026-12-01-pre-4k\getprop.txt`, diffed against the stock
`meta\getprop.txt` (2026-11-29). Only four properties differ that matter:

| Property | Stock | Pre-4K | Where it lives | How to set |
|---|---|---|---|---|
| `ro.CVT_EN_COMMON_HOME_INTENT` | `1` | `0` | `/cdata/project_id/1/cvte.prop` | `sed` on that file, reboot |
| `persist.sys_im.appPrelaunch.enable` | `true` | `false` | `/data/property` | `setprop`, survives reboot |
| `sys.display-size` | absent | `3840x2160` | volatile | `power_key.sh`, after `boot_completed` |
| `vendor.display-size` | absent | `3840x2160` | volatile | same |

`ro.CVT_EN_SCREEN_RESOLUTION_ADJUSTMENT` was `0` in both dumps: it was never
changed. `persist.vendor.hwc.4kHighRefresh.*` did not exist in the stock dump and
existed **empty** in the pre-4K dump - the residue of the falsification test.
The re-apply must not create them.

Display, from `backups\2026-12-01-pre-4k\dumpsys-display.txt` and `msp-disp0.txt`:

| Read | Value |
|---|---|
| `mActiveModeId` | `8` (1920x1080) |
| `mUserPreferredMode` | `1920x1080 @ 120.00001` |
| panel scan (`disp0` `vfreq`, ISR) | `60000`, 16.66 ms |
| `gfbg0 [xres,yres]` | `(1920, 1080)` |
| `gfbg0 GP0 Output` | `(0,0,3840,2160)` |
| `disp0 virtualscreen` | `1920*1080` |
| `wm size` / `wm density` | no override / `240` |

The 120 Hz entry is a **SurfaceFlinger scheduling rate on a 60 Hz scan**
(`gfbg0: refresh rate 60, repeat refresh frame times 18`, `4k-fix.md` section 1).
It buys latency, not motion. Section 5 asks which one to restore.

---

## 3. What `apply-tv.ps1` already covers

`apply-tv.ps1` is the re-apply source for everything except the display mode and
the `/cdata` property. It installs and verifies, and it keeps the previous copy
of every replaced file in `/data/local/tmp/apply-prev/`:

| Step | Puts on the TV |
|---|---|
| apps | `com.tvhome.modern` (launcher), `com.local.tvsources` (screensaver, tiles) |
| homebridge | `/system/priv-app/HomeBridge/HomeBridge.apk` (HOME resolver, forwards to the console home) |
| YouTube ad blocker | `/system/bin/yt_adblock.sh`, `/data/local/yt-adblock/`, `/system/etc/init/yt_adblock.rc` |
| boot services | `keep_music.rc`, `performance_config.xml`, `power_key.sh` + `power_key.rc`, `projectivy_guard.sh` |
| start-up | removes `bootvideo_on.rc` (the pre-4K decision: no start-up film) |
| settings | idle screen, media listener, usage stats, write-settings, record-audio, remote pointer |
| ad block | `adblock.ps1 deploy`: hosts bind-mount + Settings switch |

It does **not** touch `ro.CVT_EN_COMMON_HOME_INTENT`, which is why phase 4 exists:
without it the framework keeps asking for `MAIN+HOME+COMMON_HOME` and the bridge
never wins.

---

## 4. The phases

Run in this order. After each phase that reboots, do not continue until the boot
gate passes. If a gate fails, the last phase is the cause - that is the whole
point of splitting it this way.

### Phase 0 - reach the TV

The flash wiped `/data`, so the saved Wi-Fi network is gone. The TV has no
address until it is joined to the LAN again (Settings > Network on the TV, or the
RJ45 port). Then:

```powershell
$adb = 'D:\Projects\tools\platform-tools\adb.exe'
& $adb devices
& $adb connect <ip>:5555
& $adb -s <ip>:5555 shell 'getprop ro.product.model'
```

Expected: `SMART_TV`. `service.adb.tcp.port=5555` is in `/system/build.prop`, so
the flash restores Wi-Fi adb by itself; `persist.adb.tcp.port=5555` only needs to
exist for `adb root` to keep it across a restart.

**Revert:** nothing. `adb disconnect <ip>:5555`.

### Phase 1 - ground truth (read-only)

```powershell
& $adb -s <ip>:5555 root
& $adb -s <ip>:5555 shell 'getprop ro.build.fingerprint; getprop ro.cvte.ota.version; getprop ro.cvte.base_buildtime; getprop sys.boot_completed; id'
& $adb -s <ip>:5555 shell 'getprop ro.CVT_EN_COMMON_HOME_INTENT; getprop ro.CVT_EN_SCREEN_RESOLUTION_ADJUSTMENT'
& $adb -s <ip>:5555 shell 'getprop persist.vendor.hwc.4kHighRefresh.enable; getprop persist.vendor.hwc.4kHighRefresh.maxSupportFps; getprop sys.display-size'
& $adb -s <ip>:5555 shell 'wm size; wm density'
& $adb -s <ip>:5555 shell 'pm list packages | grep -E "tvhome|homebridge|tvsources|local\.hdmi"'
```

Record the answers in `docs/progress.md`. Three things decide the rest:

- `ro.CVT_EN_COMMON_HOME_INTENT`: `1` means `/cdata` was rewritten and phase 4 is
  required; `0` means the flash preserved it.
- `4kHighRefresh.*` and `sys.display-size`: any non-empty value is a leftover to
  clear before anything else.
- `base_buildtime`: if it is no longer `20251222_180437`, the firmware is a
  different build and `meta\getprop.txt` is not a valid reference any more.

### Phase 2 - display baseline

```powershell
& $adb -s <ip>:5555 shell 'wm size reset; wm density reset'
& $adb -s <ip>:5555 shell 'setprop persist.vendor.hwc.4kHighRefresh.enable ""'
& $adb -s <ip>:5555 shell 'setprop persist.vendor.hwc.4kHighRefresh.maxSupportFps ""'
& $adb -s <ip>:5555 shell 'cmd display set-user-preferred-display-mode 1920 1080 60'
```

Verify:

```powershell
& $adb -s <ip>:5555 shell 'wm size; wm density'
& $adb -s <ip>:5555 shell 'cmd display get-user-preferred-display-mode'
& $adb -s <ip>:5555 shell 'cat /proc/msp/disp0 | grep -E "hact|vact|vfreq|virtualscreen"'
& $adb -s <ip>:5555 shell 'cat /proc/msp/gfbg0 | grep -E "xres,yres|GP0 Output"'
```

Expected: `Physical size: 1920x1080` with no override, `Physical density: 240`,
preference `1920 1080 60`, `hact 3840 / vact 2160 / vfreq 60000 /
virtualscreen 1920*1080`, `gfbg0 (1920,1080)`, `GP0 (0,0,3840,2160)`.

**Revert:** `wm size reset; wm density reset; cmd display reset-user-preferred-display-mode`.

### Phase 3 - apps, /system files, services

```powershell
powershell -File apply-tv.ps1 -NoBuild -Serial <ip>:5555
```

`-NoBuild` uses the committed APKs. The script stops on the first failure and
prints a `=== verify ===` block at the end.

Verify, independently of its own output:

```powershell
& $adb -s <ip>:5555 shell 'sha256sum /system/priv-app/HomeBridge/HomeBridge.apk /system/bin/power_key.sh /system/bin/yt_adblock.sh /system/bin/adblock.sh'
& $adb -s <ip>:5555 shell 'dumpsys package com.tvhome.modern | grep -m1 versionName'
& $adb -s <ip>:5555 shell 'sh /system/bin/adblock.sh status; sh /system/bin/yt_adblock.sh status'
& $adb -s <ip>:5555 shell 'getprop init.svc.power_key; getprop init.svc.adblock; getprop init.svc.yt_adblock'
```

Compare the hashes with `Get-FileHash` of the repo copies. **Do not reboot yet.**

**Revert:** `/data/local/tmp/apply-prev/` holds every replaced file; the README
"Undo the apps" section is the exact sequence.

### Phase 4 - the HOME property, then the boot gate

```powershell
& $adb -s <ip>:5555 shell 'getprop ro.CVT_EN_COMMON_HOME_INTENT'
& $adb -s <ip>:5555 shell 'grep ^ro.CVT_EN_COMMON_HOME_INTENT= /cdata/project_id/1/cvte.prop'
```

If both read `1`, flip the file (this is the `home-projectivy.ps1` mechanism,
without its Projectivy target):

```powershell
& $adb -s <ip>:5555 shell 'mount -o remount,rw /cdata'
& $adb -s <ip>:5555 shell "sed -i 's|^ro.CVT_EN_COMMON_HOME_INTENT=.*$|ro.CVT_EN_COMMON_HOME_INTENT=0|' /cdata/project_id/1/cvte.prop"
& $adb -s <ip>:5555 shell 'sync; mount -o remount,ro /cdata'
& $adb -s <ip>:5555 shell 'grep ^ro.CVT_EN_COMMON_HOME_INTENT= /cdata/project_id/1/cvte.prop'
```

**Boot gate - the only step in this plan that can leave a black screen:**

```powershell
& $adb -s <ip>:5555 reboot
# wait ~60 s, then:
& $adb -s <ip>:5555 shell 'getprop sys.boot_completed'
& $adb -s <ip>:5555 shell 'dumpsys activity activities | grep -m1 topResumedActivity'
& $adb -s <ip>:5555 shell 'cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME'
& $adb -s <ip>:5555 shell 'ip addr show wlan0 | grep "inet "'
```

Expected: `1`, `com.tvhome.modern/.HomeActivity`, `com.halah.homebridge/.BootHomeActivity`,
and a Wi-Fi address. If `sys.boot_completed` stays empty or the top activity is
the vendor launcher, do **not** reboot again - set the property back to `1` over
the still-live adb and reboot.

**Revert:** the same `sed` with `=1`, then reboot. The vendor launcher is never
disabled, so it is always the fallback.

### Phase 5 - the property `apply-tv.ps1` leaves alone

```powershell
& $adb -s <ip>:5555 shell 'setprop persist.sys_im.appPrelaunch.enable false'
```

Verify with `getprop persist.sys_im.appPrelaunch.enable`.

**Revert:** `setprop persist.sys_im.appPrelaunch.enable true`.

### Phase 6 - optional extras

Only if the pre-flash TV actually had them. They are harmless standalone apps:

```powershell
foreach ($a in 'hdmi1','hdmi2','hdmi3','tile.tv','tile.settings') {
    & $adb -s <ip>:5555 install -r "apps\tv-hdmi-tiles\$a.apk"
}
```

**Revert:** `pm uninstall com.local.hdmi1` (and the other four).

`wallpapers\` was for Projectivy; the console home draws its own background, so
nothing from that folder goes back.

### Phase 7 - prove the boot, then decide about a new restore point

```powershell
powershell -File scripts\measure\bootloop.ps1 -Count 3 -Tag "post-flash-pre4k"
```

Three cold boots, median recorded in `bench\boot-runs.csv`. If the median is
within a second of the old rows, the stack is back.

`images\` is **stale**: it is the old build, and this TV now runs whatever the
vendor stick installed. Do not overwrite or re-seal it without deciding that
first. A fresh set would go to `backups\post-flash-20261204\` (~7.29 GB over
Wi-Fi, about 75 minutes) and `images\` would stay untouched.

---

## 5. Two decisions before phase 2

**Refresh rate.** The pre-4K preference was 1080p120, but the panel scans at 60
and the extra 60 is frame repeat (`4k-fix.md` section 1). 1080p60 is the honest
setting, the launcher's own default (`Prefs.DISP_MODE -> 1080060`), and the one
that cannot be mistaken for a 4K-adjacent experiment. 1080p120 is available if
the latency is worth it; it is not a real 120 Hz picture.

**The `uhd` video flag.** `power_key.sh` reads pref `uhd` (default `1`) and, after
`sys.boot_completed=1`, sets `sys.display-size` and `vendor.display-size` to
`3840x2160`. That is what makes YouTube and Stremio offer 2160p on this 4K panel.
It is **not** a display mode and it runs after boot, so it cannot be the thing
that stopped the TV. Leaving it on keeps real 4K video; setting `uhd=0` removes
every 4K claim from the system and caps those apps at 1080p.

Both are one-line changes with a one-line revert, so they can be flipped later
without redoing anything else.
