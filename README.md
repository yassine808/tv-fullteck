# Fulltech TV-E6W — our own TV software

[![CI](https://github.com/yassine808/tv-fullteck/actions/workflows/ci.yml/badge.svg)](https://github.com/yassine808/tv-fullteck/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)
[![Android 15](https://img.shields.io/badge/Android-15%20(API%2035)-3ddc84.svg)](#what-you-need)
[![Launcher release](https://img.shields.io/github/v/release/yassine808/tv-fullteck?label=launcher)](https://github.com/yassine808/tv-fullteck/releases)

A Fulltech TV-E6W (`SMART_TV`, HiSilicon Hi3751V570, Android 15) running a console-style
home, an OLED-style idle screen, and no ads. This repository holds every file needed to
put that software on a TV, plus a byte-for-byte backup of the whole eMMC and the scripts
that restore it.

![The home screen](docs/screenshots/home-recent.jpg)

**Jump to:** [What you get](#what-you-get) · [Screenshots](#screenshots) ·
[Put this on a new TV](#put-this-on-a-new-tv) · [Mirror on your PC](#mirror-the-tv-on-your-pc) ·
[Every day](#every-day) · [Updating and restoring](#updating-and-restoring) ·
[Troubleshooting](#troubleshooting) · [Links](#links) · [License](#license) ·
[Repository map](#repository-map)

---

## What you get

| | |
|---|---|
| **Console home** | Tabs (Recent / Apps / Inputs), HDMI tiles, app grid, now-playing island, clock. Launcher `com.tvhome.modern` 3.3. |
| **Idle screen** | True-black clock, Gregorian + Hijri date, the five Rabat-Salé prayer times, cover art while music plays. Fades in over the home, pixel-shifts to protect the panel. |
| **No ads** | YouTube pre-rolls blocked per-uid (the app keeps working), plus an optional system-wide hosts blocker behind a switch in Settings. |
| **Music everywhere** | Spotify keeps playing when you go HOME; the island and the idle screen show the track, and particles move with the beat. |
| **Display control** | 1080p at 30, 60 or 120 Hz from Settings, plus a 4K-video toggle for players that read the display size. |
| **Self-update** | Settings → System → Update reads the newest `launcher-v*` GitHub release and installs it on the TV, no PC involved. |
| **Full backup** | 51 sealed partition images, a restore script that verifies its own read-back, and a verify script that re-hashes everything. |

---

## Screenshots

The home screen is the image at the top of this page. The other eighteen pages:

### Home

| | | |
|---|---|---|
| **Apps** — everything installed, grouped by kind<br>![Home, Apps](docs/screenshots/home-apps.jpg) | **Inputs** — HDMI 1–3, screen sharing, network<br>![Home, Inputs](docs/screenshots/home-inputs.jpg) | **Network** — signal, address, saved networks<br>![Network drawer](docs/screenshots/network-drawer.jpg) |

### Idle screen

| |
|---|
| **Idle** — clock, both calendars, prayer times, cover art<br>![Idle screen](docs/screenshots/idle-screen.jpg) |

### Settings

| | |
|---|---|
| **Screensaver** — idle timeout, standby, prayers<br>![Screensaver](docs/screenshots/settings-screensaver.jpg) | **Display** — clock format, background, resolution<br>![Display](docs/screenshots/settings-display.jpg) |
| **Sounds** — volume, key clicks, start-up sound<br>![Sounds](docs/screenshots/settings-sounds.jpg) | **Music** — cover colour, beat particles, stop on launch<br>![Music](docs/screenshots/settings-music.jpg) |
| **Language and input** — English / Français, keyboard<br>![Language](docs/screenshots/settings-language.jpg) | **Picture and sound** — picture mode, equaliser, audio out<br>![Picture and sound](docs/screenshots/settings-picture-sound.jpg) |
| **Power** — what the power button does<br>![Power](docs/screenshots/settings-power.jpg) | **Bluetooth** — remote, soundbar or gamepad<br>![Bluetooth](docs/screenshots/settings-bluetooth.jpg) |
| **Network** — Wi-Fi, saved networks, cable state<br>![Network](docs/screenshots/settings-network.jpg) | **Date and time** — 12/24 h, time zone, auto time<br>![Date and time](docs/screenshots/settings-date-time.jpg) |
| **Accounts** — Google and app accounts<br>![Accounts](docs/screenshots/settings-accounts.jpg) | **Privacy** — ad-blocker switch, usage access<br>![Privacy](docs/screenshots/settings-privacy.jpg) |
| **General** — vendor settings the home depends on<br>![General](docs/screenshots/settings-general.jpg) | **About** — version, update, model, storage<br>![About](docs/screenshots/settings-about.jpg) |

---

## Put this on a new TV

The fast path is one script. It finds the TV on your network, builds the three apps,
installs them, writes the boot services and verifies what it wrote. Every file it replaces
is first copied to `/data/local/tmp/apply-prev/` on the TV, so the change can be undone.

### What you need

| | |
|---|---|
| **The TV** | Same model: `SMART_TV` / TV-E6W, Hi3751V570, Android 15, adb on port 5555 with root (`adb root` works, no prompt). Stock adbd on this model is already root. |
| **A PC** | Windows, on the same LAN as the TV. |
| **adb** | `D:\Projects\tools\platform-tools\adb.exe`. Every script in this repo expects that path. |
| **Build tools** | JDK 21 (`C:\Program Files\Eclipse Adoptium\jdk-21...`) and Android build-tools 35.0.0 (`D:\Projects\tools\android-sdk\build-tools\35.0.0`). Only needed when the script builds the APKs; `-NoBuild` uses the ones already in the repo. |

### Step 1 — find the TV

```powershell
D:\Projects\tools\platform-tools\adb.exe devices
```

If the list is empty, connect to the lease it currently has (the address moves):

```powershell
D:\Projects\tools\platform-tools\adb.exe connect 192.168.1.81:5555
D:\Projects\tools\platform-tools\adb.exe devices
```

You want one line ending in `device`. `unauthorized` means the TV is asking for permission;
`offline` usually means the TV went to standby and dropped Wi-Fi — wake it with the remote.

### Step 2 — get the repo

```powershell
cd D:\Projects
git clone https://github.com/yassine808/tv-fullteck
cd tv-fullteck
git config core.longpaths true      # the YouTube traffic dumps have 190+ character paths
```

### Step 3 — install everything

```powershell
powershell -File apply-tv.ps1
```

That is the whole install. It prints one line per step and stops on the first failure.

| Step | What it does |
|---|---|
| connect | Tries `-Serial`, then scans the LAN for the host that answers on 5555 as `SMART_TV`. Gets `adb root`. |
| apps | `com.tvhome.modern` (home) and `com.local.tvsources` (wallpapers, HDMI tiles, prayer reminder), each skipped when the TV already has the same bytes. |
| homebridge | Puts a tiny `HOME` resolver in `/system/priv-app/HomeBridge` so the console home survives direct boot. Needs a reboot. |
| YouTube ad block | `yt_adblock.sh` into `/system/bin` and `/data/local/yt-adblock`, supervisor started. |
| boot services | Keeps music alive on HOME, hands the power key to Settings → Power, restores the idle screen and the remote pointer, grants the permissions the home needs. |
| ad block | Deploys the hosts blocker (stock hosts is bind-mounted over, never edited). |
| verify | Reads every file back from the TV and compares SHA-256. |

Useful switches:

```powershell
powershell -File apply-tv.ps1 -NoBuild          # use the APKs already in the repo
powershell -File apply-tv.ps1 -Reboot           # apply, reboot, then check the boot
powershell -File apply-tv.ps1 -Serial 192.168.42.2:5555   # direct cable
```

### Step 4 — reboot and look

```powershell
D:\Projects\tools\platform-tools\adb.exe reboot
```

After the boot: the console home is the start screen, `HOME` returns to it, the idle screen
appears after the timeout set in Settings → Screensaver, and Settings shows the version under
About. If the home does not come up, see Troubleshooting before changing anything else.

### Step 5 — keep it updated

The launcher updates itself: Settings → System → About → *Check for updates* pulls the newest
`launcher-v*` release from GitHub. Automatic updates can be switched on in the same page.

Publishing an update (maintainer, needs `gh` logged in):

```powershell
powershell -File scripts\release.ps1 -Notes "what changed"
```

---

## Mirror the TV on your PC

`mirror.ps1` shows the TV screen in a window, finds the TV the same way `apply-tv.ps1` does,
and installs scrcpy by itself if it is missing.

```powershell
powershell -File mirror.ps1
powershell -File mirror.ps1 -BitRate 8          # sharper (direct cable)
powershell -File mirror.ps1 -NoAudio            # video only
powershell -File mirror.ps1 -Serial 192.168.42.2:5555
```

It looks for scrcpy at `..\tools\scrcpy\scrcpy.exe` or on `PATH`, and otherwise downloads the
latest official win64 build into `..\tools\scrcpy`. Nothing on the TV is modified; scrcpy
pushes its own server to `/data/local/tmp` and removes it on exit.

---

## Every day

| Key | Does |
|---|---|
| LEFT / RIGHT on the top row | Recent → Apps → Inputs |
| UP | Jump to the tabs, the now-playing island, the network button, the settings gear |
| OK | Open the focused app / tile, or the focused control |
| Settings gear | The 14-section Settings page (home, TV, system) |
| Wi-Fi chip | Network drawer: signal, saved networks, advanced network settings |
| Power | Settings → Power decides: standby, power menu, or nothing |

The launcher's own hints sit at the bottom of every screen (`Change line`, `App info`, `Move`,
`Back`). `Change line` is the shortcut that moves along a row.

---

## Updating and restoring

### Undo the apps

`apply-tv.ps1` stores the previous copy of every file it replaces:

```powershell
adb -s 192.168.1.81:5555 shell ls /data/local/tmp/apply-prev
```

Copy the file you want back to its original path (`system_bin_...`, `system_etc_init_...`,
or the previous APK), then reboot. To go back to the stock home only, uninstall the launcher:

```powershell
adb -s 192.168.1.81:5555 uninstall com.tvhome.modern
```

### Spotify

The TV build (`com.spotify.tv.android` 9.2.4.2658, Spotify-signed, armeabi-v7a) is not
installed by `apply-tv.ps1`; the `/data` wipe removed the copy that was on the TV. The
bundle is kept in `apks\new\spotify-tv-9.2.4.2658.xapk`; extract it and install the base
with its ABI and language splits:

```powershell
7z x apks\new\spotify-tv-9.2.4.2658.xapk -oapks\new\spotify-tv
adb -s 192.168.1.81:5555 install-multiple apks\new\spotify-tv\com.spotify.tv.android.apk `
    apks\new\spotify-tv\config.armeabi_v7a.apk apks\new\spotify-tv\config.xhdpi.apk `
    apks\new\spotify-tv\config.fr.apk apks\new\spotify-tv\config.en.apk
```

The first screen is a QR code: log in with the Spotify app on a phone. The launcher's
now-playing island and idle screen pick the track up once it plays.

Revert: `adb -s 192.168.1.81:5555 uninstall com.spotify.tv.android`.

### Remove the system ad blocker

```powershell
powershell -File scripts\device\adblock.ps1 status
powershell -File scripts\device\adblock.ps1 revert
```

Revert stops the service, unmounts the blocklist and deletes its files. The stock
`/system/etc/hosts` is never touched.

### YouTube ad blocker

The per-app blocker sends only YouTube's uid (10044) through a local MITM proxy and strips
the ad fields out of the player and media responses; everything else on the TV keeps its
normal route. `status` shows the proxy pid, the ip rule and the two iptables counters.

```powershell
powershell -File scripts\device\yt-adblock.ps1 status
powershell -File scripts\device\yt-adblock.ps1 deploy     # rebuild, push, restart
powershell -File scripts\device\yt-adblock.ps1 stop       # rules off, YouTube stock
```

`deploy` writes the supervisor to the file init actually runs (`/system/bin/yt_adblock.sh`,
falling back to `/data/local/yt-adblock/yt_adblock.sh`), pushes the current
`yt-patch\base-labca.apk`, and restarts the service. The patched APK is the stock
Google-signed base with the lab root added under `assets/ssl/certs/`; it is bind-mounted
over the installed `base.apk`, so PackageManager keeps reporting Google's signature and GMS
sign-in keeps working. Rebuild it with `python yt-patch\swapca.py yt-patch\base-labca.apk
yt-inspect\proxy\certs3\ca.pem yt-patch\base-labca.apk`; the script preserves every other
zip entry byte-for-byte (the dex and `resources.arsc` alignment matters).

The lab CA must be in the proxy and in the Android trust store. The same PEM lives at
`/system/etc/security/cacerts/084b60e2.0` and `/system/apex/com.android.conscrypt/cacerts/084b60e2.0`
(plus the `ea752baa.0` old-hash twin of each): Android 14+ reads the APEX copy, older code
reads the `/system` copy. `certs3\ca.key` is gitignored - back it up, or the next reinstall
needs a fresh CA and a rebuilt `base-labca.apk`.

**2026-12-04 - why YouTube still showed ads after the flash.** Two certificate faults, both
in `proxy.log`/logcat, not in the filter. First the TV's CA stores still held the pre-flash
root while the proxy served a leaf from a new root, so Cobalt aborted every handshake with
`SSLV3_ALERT_CERTIFICATE_UNKNOWN` and fell back to direct playback. After that was aligned,
Cronet rejected the leaf with `net::ERR_CERT_VALIDITY_TOO_LONG` (it refuses leaves valid for
more than 398 days). Fixed by minting the new root with the old subject (`CN=TV Lab Root CA`,
so the hash filenames stay `084b60e2.0`/`ea752baa.0`), a 365-day leaf, replacing the CA in
both stores, and rebuilding `base-labca.apk`. Proof from `proxy.log`: `UMP filter applied:
1453497 -> 144896B`, `media UMP filtered: 885374 -> 142B`, 11 x `ad SABR served from cache`,
and `rewrote response: 410769 bytes removed`.

Revert (restores the pre-flash CA and leaves YouTube stock):

```powershell
powershell -File scripts\device\yt-adblock.ps1 stop
adb -s 192.168.1.110:5555 remount
adb -s 192.168.1.110:5555 push vendor-rc\cacerts-084b60e2.0.orig /system/etc/security/cacerts/084b60e2.0
adb -s 192.168.1.110:5555 push vendor-rc\cacerts-ea752baa.0.orig /system/etc/security/cacerts/ea752baa.0
adb -s 192.168.1.110:5555 push vendor-rc\apex-cacerts-084b60e2.0.orig /system/apex/com.android.conscrypt/cacerts/084b60e2.0
adb -s 192.168.1.110:5555 push vendor-rc\apex-cacerts-ea752baa.0.orig /system/apex/com.android.conscrypt/cacerts/ea752baa.0
adb -s 192.168.1.110:5555 shell 'chmod 644 /system/etc/security/cacerts/084b60e2.0 /system/etc/security/cacerts/ea752baa.0 /system/apex/com.android.conscrypt/cacerts/084b60e2.0 /system/apex/com.android.conscrypt/cacerts/ea752baa.0'
```

To remove the blocker from the boot path as well, delete `/system/bin/yt_adblock.sh` and
`/system/etc/init/yt_adblock.rc`; `deploy` puts them back.

### Restore partitions

`images/` is the restore point. `restore.ps1` refuses to run on a size mismatch or a mounted
partition, asks you to type `RESTORE <name>`, then verifies the SHA-256 it reads back.

```powershell
powershell -File scripts\backup\verify.ps1                       # re-hash everything
powershell -File scripts\backup\restore.ps1 -Partition logo -Image images\logo.img
```

`system`, `vendor`, `product`, `odm`, `cdata` and `userdata` are mounted while Android runs:
restore those from recovery, never with `dd` on a live system. Five images bigger than GitHub's
limit (`userdata`, `system`, `vendor`, `product`, `cdata`) are not in git; re-dump them with
`scripts\backup\backup.ps1 -Phase all`.

**2026-12-01: those five were missing for a day, then came back.** `images/` held 51 of the 56
files, 0.72 GB instead of 7.29 GB, and `verify.ps1` reported the five `MISSING` and exited 2.
Their manifests still carried the 2026-11-27 hashes (all `verify: local`), so the dumps had been
complete when they were taken. They were found on a Verbatim stick (`E:\images`), copied back one
at a time and hashed against `meta/SHA256SUMS.txt`; `verify.ps1` now reports `verified: 56`,
`corrupt: 0`, `missing: 0` and exits 0. The five stay out of git by size, so the stick is the only
other copy: keep it.

### When the TV will not boot

`docs/RECOVERY.md` is the decision tree: power-cycle, then the recovery menu via a
held remote key, then the vendor USB stick upgrade, then the UART console, with the limits of each
door stated. The USB-cable doors (recovery adb, fastboot) do not exist on this unit: its sockets are
USB-A host ports, so the TV can never enumerate as a USB device. `flash-restore.ps1` writes
one sealed image over fastboot or recovery adb; it refuses a file whose size or SHA-256 does not
match `meta/`, refuses a normal boot, and prints the exact revert before it writes.

```powershell
powershell -File scripts\device\flash-restore.ps1 -List
powershell -File scripts\device\flash-restore.ps1 -VerifyOnly
powershell -File scripts\device\flash-restore.ps1 -Partition recovery -FromImages
```

### Check the seal

```powershell
powershell -File scripts\backup\verify.ps1
```

Exits 0 only when every tracked image still matches `meta\SHA256SUMS.txt`.

---

## Troubleshooting

| Symptom | Cause and fix |
|---|---|
| `adb devices` is empty | The TV is in standby and its Wi-Fi left the network. Wake it with the remote; the lease can also move, so let `apply-tv.ps1` / `mirror.ps1` scan, or pass `-Serial`. |
| `device offline` after a command | Same standby. Wait for the TV to come back, then `adb connect <ip>:5555`. |
| TV black screen, no Wi-Fi, no HOME | Do not disable the vendor `HOME` / `COMMON_HOME` component. Plug the LAN port into the router and run `recover-boot.ps1`; `eth0` DHCP does not wait for `BOOT_COMPLETED`. There is no USB-cable fallback on this unit: its sockets are USB-A host ports. |
| TV stays on the **fullteck** logo, never leaves it | No `HOME` activity painted a first frame, so `sys.boot_completed` never fires and Wi-Fi never auto-joins. Plug the TV's LAN port into the router (or into the PC's USB Ethernet dongle) and run `powershell -File scripts\device\recover-boot.ps1`; add `-Fix` to deploy and start the apps. |
| **fullteck** logo and **no network at all** (no ping, no ARP, `eth0` never gets a carrier) | The boot stopped before Android's `class main` services, so `eth0` and `adbd` over TCP never came up and the row above cannot work. Read `docs/RECOVERY.md`. The USB-cable doors are closed on this unit (USB-A host ports only), and its recovery has no menu and auto-wipes `/data`, so the useful doors left are: the UART console at `ttyAMA0` 115200, or a FAT32 stick carrying the vendor `allupgrade_*.bin` (that file is not on this machine and not in `/data`). |
| `INSTALL_FAILED_UPDATE_INCOMPATIBLE` | The TV's copy is signed with another key. Uninstall the package first (`adb uninstall com.tvhome.modern`), then apply again. App data and settings are lost. |
| `INSTALL_FAILED_OLDER_SDK` / manifest error | The APK in the repo is stale. Run without `-NoBuild`, or `powershell -File apps\launcher\build.ps1`. |
| `/system is not writable` | `adb remount` failed. Run `adb root` first; SELinux flips to enforcing about a minute after boot, so re-run. |
| Mirror window is slow or blocky | Wi-Fi carries about 2 Mbit/s. Use `-BitRate 2`, or the direct cable and `-BitRate 8`. |
| `Filename too long` on clone | `git config core.longpaths true` inside the repo, then `git restore --source=HEAD :/`. |
| No picture from an HDMI tile | The tile opens the input; a device that is off shows `No signal`. Not a launcher fault. |
| Settings does not open | `adb shell am start -n com.tvhome.modern/.SettingsActivity`; if that works, the remote focus, not the app, is stuck. |

---

## Links

| | |
|---|---|
| **Source** | [github.com/yassine808/tv-fullteck](https://github.com/yassine808/tv-fullteck) |
| **Releases** | [github.com/yassine808/tv-fullteck/releases](https://github.com/yassine808/tv-fullteck/releases) — the feed the TV's updater reads |
| **Issues** | [github.com/yassine808/tv-fullteck/issues](https://github.com/yassine808/tv-fullteck/issues) |
| **CI** | [six checks on every push](https://github.com/yassine808/tv-fullteck/actions/workflows/ci.yml) |
| **Engineering log** | [README at 5849890](https://github.com/yassine808/tv-fullteck/blob/5849890/README.md) — every experiment and its revert block |
| **Audits** | [`docs/`](docs/) — firmware, boot, deep and package audits |
| **Device** | Fulltech TV-E6W, HiSilicon Hi3751V570, Android 15 (API 35) |

---

## Repository map

| Path | What it holds |
|---|---|
| `apps/launcher/` | Console home + Settings + idle screen (`com.tvhome.modern`), `build.ps1`, signing key |
| `apps/tv-sources-app/` | Wallpapers, HDMI tiles, prayer reminder, screensaver (`com.local.tvsources`) |
| `apps/homebridge/` | Tiny `HOME` resolver installed as a privileged app |
| `apps/tv-hdmi-tiles/` | Five standalone HDMI shortcut APKs |
| `apps/bootvideo/` | Start-up animation generator |
| `apply-tv.ps1` | One-shot installer / updater for everything above |
| `mirror.ps1` | TV screen on the PC (scrcpy), with TV discovery |
| `scripts/backup/` | `backup.ps1`, `restore.ps1`, `verify.ps1`, progress viewers |
| `scripts/device/` | `adblock.ps1` (system hosts block), `make-blocklist.ps1`, `yt-adblock.ps1`, `cleanup-pass2.ps1` |
| `scripts/measure/` | `bootloop.ps1`, the boot-time harness |
| `scripts/release.ps1` | Publish a launcher release for the in-app updater |
| `scripts/ci/` | The six checks every push runs |
| `images/` | Partition images — **the restore point**, sealed in `meta/SHA256SUMS.txt` |
| `meta/`, `logs/`, `bench/` | Manifests, partition table, backup logs, measured results |
| `vendor-rc/` | Copies of every `/system/etc/init` and shell file pushed to the TV, `.orig` for the originals |
| `yt-inspect/` | On-TV YouTube ad blocker (supervisor + `Mitm.java`) and raw traffic captures |
| `docs/` | Firmware, boot, deep and package audits, plans, the project story |
| `evidence/` | Raw read-only captures from the firmware and HOME audits |
| `LICENSE` | MIT; the exclusions are listed under [License](#license) |
| `todo.md`, `fixed.md` | Open work and the completed items moved out of it |

Partitions have no GPT: the layout is a HiSilicon `blkdevparts` line, kept verbatim in
`meta/cmdline.txt` and `meta/partition_table.csv`. 23 images are all zeros because those
partitions are blank on the device — that is expected, and `verify.ps1` proves it.

---

## The old engineering log

Until this rewrite, `README.md` was a 1,970-line append-only lab log: every experiment, every
revert, every rejected idea with its numbers. It is preserved in git, not deleted:

- [README.md as of `5849890`](https://github.com/yassine808/tv-fullteck/blob/5849890/README.md)
- the audits stay in `docs/` (`FIRMWARE-AUDIT.md`, `BOOT-AUDIT.md`, `DEEP-AUDIT.md`,
  `PACKAGE-AUDIT.md`, the ad-blocker write-up, the project story)

---

## License

MIT — see [`LICENSE`](LICENSE). That covers the scripts, the app sources and this guide.
It does not cover:

- `images/` — a dump of this TV's own eMMC, kept so the device can be restored;
- `apks/` — third-party APKs kept so they can be reinstalled;
- `apps/*/assets/fonts/` — Manrope, Inter, Amiri, Fraunces and Noto Kufi Arabic, under
  the SIL Open Font License 1.1 (the `OFL-*.txt` files sit next to them);
- `apps/launcher/assets/sfx/` — Kenney's Interface Sounds, CC0;
- `.claude/skills/` — vendored design skills, each under its upstream licence.
