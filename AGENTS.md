# AGENTS.md — Fulltech TV-E6W

Working tree for one physical TV: a verified partition-level restore point **and**
a live modification lab on the same device. There is no build system at the root,
no test suite, and no server. The "product" is the TV at `192.168.1.45:5555`
(DHCP; was `.22` earlier) and the evidence in this folder that it can always be
put back.

Read this before touching anything. `README.md` is the master log; it is long and
authoritative, and this file only summarises the rules that keep it true.

---

## 1. Non-negotiables

1. **`images\` is the restore point.** 56 raw images, 7.29 GB, SHA-256 sealed in
   `meta\SHA256SUMS.txt` and `meta\manifest_*.csv`. Never edit, rename, move,
   re-compress or "clean up" an image. Never delete a zero-filled one — 23 of them
   are blank on the real device, and `verify.ps1` proves it.
2. **The device is read-only by default.** `getprop`, `dumpsys`, `logcat`, `ls`,
   `pm list packages`, `ip addr` are fine. Writes — `dd`, `pm uninstall`,
   `setprop`, `cmd package`, `/system` or `/cdata` edits, `reboot` — only when the
   user asked for that specific change or approved it in this session.
3. **Every device change ships with its revert.** Exact commands, plus a copy of
   any file you replace in `vendor-rc\` (`.orig` suffix for the original), plus a
   dated `### Revert` block in `README.md`. A change without a revert path is
   incomplete, not done.
4. **Measure, never assert.** "Faster", "fixed", "blocked" require evidence:
   a hash read back from the device, a logcat timestamp, a `dumpsys` line, or a
   median of three boots (`bootloop.ps1`). The docs are full of rejected
   experiments for exactly this reason — do not re-litigate one without new
   numbers.
5. **Never redirect all apps' HTTPS to a proxy.** That is the outage that made the
   TV look dead while Wi-Fi was fine. Only the YouTube uid is redirected, and the
   redirect is fail-open (`yt-inspect\device\yt_adblock.sh`).
6. **Never disable the vendor launcher's `HOME` / `COMMON_HOME` component.** With
   no other `HOME` resolver the TV boots to a black screen with no Wi-Fi.
   Recoverable over the cable, but do not create the situation.
7. **Git does not hold the big binaries or secrets.** `.gitignore` lists the
   >100 MB images, the Wi-Fi/Bluetooth/account dumps and `yt-inspect\jadx\`.
   Keep it that way; do not `git add -f` them.

---

## 2. Device

| Field | Value |
|---|---|
| Model / board | `SMART_TV` (TV-E6W) / CVTE `TPSK759S.PC822` |
| SoC | HiSilicon Hi3751V570, `armeabi-v7a`, Android 15 / API 35 |
| Storage | 7.28 GB eMMC, `mmcblk0`, **52 partitions, no GPT** (`blkdevparts`) |
| Wi-Fi ADB | `192.168.1.45:5555` (DHCP; was `.22`) |
| Direct-cable ADB | `192.168.42.2:5555` (~6.8 MB/s vs ~1.6 MB/s on Wi-Fi) |
| Shell | `adb root`; adbd comes up as root on every boot |

- The Wi-Fi address is **DHCP-leased and has moved**. On 2026-11-30 the TV
  answers at `192.168.1.45:5555`; earlier entries say `.22`, which now times out.
  Run `adb devices` first, then pass `-Serial` where the script supports it. Do
  not assume either address; the lease can change again.
- The adb binary is `..\tools\platform-tools\adb.exe`
  (`D:\Projects\tools\platform-tools\adb.exe`). The fallback several scripts
  hardcode, `C:\Tools\android-re\sdk\platform-tools\adb.exe`, **does not exist on
  this machine** — `C:\Tools` is absent entirely. Trust `..\tools`.
- `adb root` is needed for `dd`, `/system`, `/cdata`. SELinux is permissive at
  boot and flips to **enforcing 60 s later** (`vendor-rc\selinux_enforce.*`) —
  do privileged work early, or account for the flip.
- `/system` (`mmcblk0p42`) is **ext4, mounted rw**, and `adb remount` works. Edits
  persist across reboot; a firmware flash wipes them.

---

## 3. Commands

```powershell
# Backup / integrity
powershell -File backup.ps1 -Phase critical        # critical | system | userdata | meta | all
powershell -File backup.ps1 -Phase critical -Only misc
powershell -File backup.ps1 -Phase system -Serial 192.168.42.2:5555
powershell -File verify.ps1                        # re-hash all 56 images vs manifests
powershell -File watch.ps1                         # live TUI progress (read-only)
powershell -File progress.ps1                      # same data as a GUI window

# Restore (Class A: unmounted partitions only)
powershell -File restore.ps1 -Partition panel -Image images\panel.img

# Measurement
powershell -File bootloop.ps1 -Count 3 -Tag "baseline"   # appends to boot-runs.csv

# Device state
powershell -File home-projectivy.ps1 -Status       # also: (apply) | -Revert | -Reboot
powershell -File yt-adblock.ps1 status             # deploy | start | stop | install-boot
powershell -File cleanup-pass2.ps1 -VerifyOnly     # package removal pass 2
```

`backup.ps1` resumes truncated images, has a 45 s stall watchdog, and skips
complete ones — re-running a phase is safe. `restore.ps1` refuses on size
mismatch, on a mounted partition, and requires typing `RESTORE <name>`; it
verifies the read-back SHA-256 afterwards.

Class B partitions (`system`, `vendor`, `product`, `odm`, `cdata`, `userdata`) are
mounted while Android runs: restore them from recovery only, never with `dd` on a
live system.

---

## 4. Layout

| Path | What it is |
|---|---|
| `images\` | 56 raw partition images — **the restore point** |
| `meta\` | manifests, `SHA256SUMS.txt`, `partition_table.csv`, `cmdline.txt`, system dumps, `progress.json` |
| `logs\` | one log per backup run |
| `backup.ps1` / `restore.ps1` / `verify.ps1` / `watch.ps1` / `progress.ps1` | backup pipeline |
| `bootloop.ps1` / `boot-runs.csv` | boot-time measurement harness and its results |
| `home-projectivy.ps1`, `homebridge\` | Projectivy as HOME + direct-boot bridge APK (source, keystore, `build.ps1`) |
| `yt-adblock.ps1`, `yt-inspect\device\`, `yt-inspect\proxy\` | on-TV YouTube ad blocker: control script, supervisor shell, `Mitm.java` (~1.1k lines) |
| `yt-patch\` | CA-patched YouTube APK experiments, `mkasset.ps1`, screenshots, scratch scripts |
| `vendor-rc\` | copies of every `/system/etc/init` + shell file pushed to the device, `.orig` for originals |
| `launcher\`, `tv-hdmi-tiles\`, `tv-sources-app\` | small Java TV apps (source + `build.ps1` + signed APK) |
| `apks-original\` | APKs removed or replaced on the device, kept for reinstall |
| `audit-20261128\`, `audit-home\` | raw read-only captures from the firmware and HOME audits |
| `README.md` | master log: what was done, why, and how to revert |
| `FIRMWARE-AUDIT.md`, `BOOT-AUDIT.md`, `DEEP-AUDIT.md`, `PACKAGE-AUDIT.md` | per-domain audits with evidence |
| `TV-YouTube-AdBlock-2026-11-29.md`, `Fulltech-TV-Project-Story-Day1-to-Now.md` | ad-blocker design/outcome, project narrative |

`images\` holds 52 partition images plus `mmcblk0boot0/1`, `disk_head_34sectors`
and `disk_tail_33sectors`. There is no GPT to reconstruct: the layout is a
HiSilicon `blkdevparts` command line, preserved verbatim in `meta\cmdline.txt` and
`meta\partition_table.csv`. `sgdisk` will reject the disk head/tail images — that
is expected, not corruption.

---

## 5. Build toolchain

No Gradle anywhere. Every app builds with `javac --release 8` → `d8` → `aapt2`
→ `zipalign` → `apksigner`, driven by a per-project `build.ps1`.

| Tool | Path |
|---|---|
| JDK 21 | **not installed here.** Every `build.ps1` hardcodes `C:\Program Files\Eclipse Adoptium\jdk-21.0.13.10002-hotspot`; that directory does not exist. Install a JDK 21 and set `JAVA_HOME` before building, or the scripts fail at `javac`. |
| build-tools | `D:\Projects\tools\android-sdk\build-tools\35.0.0` (34.0.0 also present). The `C:\Tools\android-re\sdk\...` path the scripts hardcode is dead. |
| `android.jar` | `D:\Projects\tools\android-sdk\platforms\android-34\android.jar` — android-34 is the only platform installed, so `homebridge` has no android-35 jar to compile against on this machine. |

| App | Build | Notes |
|---|---|---|
| `homebridge` | `powershell -File homebridge\build.ps1` | privileged `/system/priv-app/HomeBridge`, signed with `homebridge.jks` |
| `tv-sources-app` | `powershell -File tv-sources-app\build.ps1` | assets added with `jar uf0` (aapt2 mangles asset paths on Windows) |
| `tv-hdmi-tiles` | `powershell -File tv-hdmi-tiles\build.ps1` | five APKs from one template, signed with `tv-sources-app\tvsources.keystore` |
| `launcher` | `powershell -File launcher\build.ps1` | **stale**: hardcodes `C:\Users\halah\AppData\Local\Temp\opencode\...` for `$proj`, `$sdk` and `$jdk`, none of which exist on this machine, so it cannot run as written; `tvhome.apk` in this folder is the last good artifact |

`yt-adblock.ps1 deploy` compiles `yt-inspect\proxy\src\Mitm.java` itself
(`javac --release 8`, `d8 --min-api 26`), pushes the dex, patched APK and
supervisor to `/data/local/yt-adblock/`, and restarts the service.

APK signing keys live in the repo (`homebridge.jks`, `debug.keystore`,
`tvsources.keystore`, `ytpatch.jks`). They are throwaway lab keys with known
passwords; do not reuse them for anything real.

---

## 6. Conventions

**PowerShell**

- Header comment first: what the script does, exact usage lines, and the warning
  if it writes to the device.
- `param(...)` block next, with defaults for `-Serial`.
- `$ErrorActionPreference = 'Stop'` for scripts that must not half-run,
  `'Continue'` for audit/measurement scripts that should keep going.
- Resolve adb as `Join-Path $PSScriptRoot '..\tools\platform-tools\adb.exe'`. Do
  not reintroduce the old `C:\Tools\android-re\sdk\platform-tools\adb.exe`
  fallback — `C:\Tools` does not exist on this machine, so the fallback silently
  points `$adb` at nothing.
- Keep `.ps1` files ASCII. `cleanup-pass2.ps1` already has mojibake from a
  cp1252/UTF-8 round trip; do not add more. Write generated XML as UTF-8 **without
  BOM** (`New-Object Text.UTF8Encoding $false`).
- Long device operations log to `logs\` and update `meta\progress.json`.

**Markdown**

- `README.md` is an append-only project log. Add a dated `###` section for each
  change; do not rewrite or "tidy" earlier entries. Some blocks repeat because
  sessions were appended — that is history, not a bug.
- Structure a change note as: what was wrong → evidence (command output, table) →
  what was changed → verification → **Revert**.
- Audit docs stay domain-scoped (`FIRMWARE-AUDIT.md` = security/vendor,
  `BOOT-AUDIT.md` = boot timeline, `DEEP-AUDIT.md` = resource use,
  `PACKAGE-AUDIT.md` = per-package verdicts). Put findings there, not in a new
  file, unless the domain is genuinely new.
- Tables with measured numbers beat prose. Percentages need the raw pair.

**Device changes**

- Stage files in `/data/local/tmp/` first, hash them on the device, then move.
- Prefer the least destructive mechanism, in this order: user preference
  (`cmd display`, `set-home-activity`) → `pm uninstall --user 0` →
  component disable (`pm disable`, state 2) → APK rename → file edit → `dd`.
- `pm disable-user` on a *component* is silently normalised back to `default` on
  this build. Use `pm disable --user 0` (state 2) for components and
  `pm uninstall --user 0` for packages; both survive reboot.
  `com.screenshare.platform` resets package-enabled state at boot, so
  `pm disable-user` on a package does not stick either.
- After any boot-path change, prove it: `sys.boot_completed=1`, `topResumedActivity`,
  and no black screen. Keep the cable path available.

---

## 7. Traps that have already cost hours

- **Never delete an `oat/` directory.** It also holds the `.vdex`; removing it
  costs +1.4 s on the launcher cold start and `dumpsys` looks correctly reverted
  while it is not. Revert compile filters with
  `cmd package compile -m verify -f <pkg>`, never by deleting files.
- **`speed` AOT is slower on this eMMC.** Measured on YouTube, Stark Store and
  the launcher. Leave vendor compile filters alone.
- **`ignore_app_preferred_refresh_rate_request=true`** — apps cannot change the
  panel mode; it is a user preference (`cmd display set-user-preferred-display-mode
  1920 1080 60`). It was pinned at 20 Hz for the device's whole life.
- **23 images are all zeros.** The device's own `sha256sum` agrees. Not corruption.
- **Cobalt (YouTube) ignores the Android CA store.** It reads PEM roots from
  `assets/ssl/certs/*.0` inside its own `base.apk`; hence the bind-mount of
  `base-labca.apk`. The patched APK must keep `resources.arsc` and
  `classes.dex` **STORED** and 4-byte aligned.
- **The kernel has no `xt_owner` and the BPF loader is disabled.** Per-uid
  redirect is done with `ip rule ... uidrange` + route `realm` + `iptables -m realm`.
- **`com.cvte.tv.pictorial`** (the clock screensaver) is a foreground service that
  relaunches itself after LMK kills; `HOME` dismisses it. Its four ad services are
  disabled at component level and its hosts are in `/system/etc/hosts`.
- **Stark Store's fake-APK path** is an immutable directory
  (`chattr +i /data/media/0/StarkStore/download/...`). `chattr -i` before touching it.
- **ADB over the direct cable** needs the `ip rule ... pref 14000` on the TV, or
  replies leave via `wlan0` and the connection dies.

---

## 8. Definition of done

A device change is finished when all of these are true:

1. Applied and verified on the TV with a command whose output is quoted.
2. Revert path exists, is exact, and has been written into `README.md` (and
   `vendor-rc\` if it touched a system file).
3. Survives a reboot if it is meant to (state it explicitly if it does not).
4. `verify.ps1` still passes if anything under `images\` was involved.
5. No secret, no image over 100 MB, and no regenerable decompile added to git.

If a measurement contradicts a documented claim, update the doc with the new
numbers and say so — do not quietly leave the old conclusion in place.
