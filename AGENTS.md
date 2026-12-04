# AGENTS.md — Fulltech TV-E6W

Working tree for one physical TV: a verified partition-level restore point **and**
a live modification lab on the same device. There is no build system at the root,
no test suite, and no server. The "product" is the TV at `192.168.1.45:5555`
(DHCP; was `.22` earlier) and the evidence in this folder that it can always be
put back.

Read this before touching anything. `README.md` is the user guide (install, update,
restore, troubleshooting); the 1,970-line engineering log it replaced is preserved
in git at commit `5849890` and the guide must keep linking it.

---

## 1. Non-negotiables

1. **`images\` is the restore point.** 56 raw images, 7.29 GB, SHA-256 sealed in
   `meta\SHA256SUMS.txt` and `meta\manifest_*.csv`. Never edit, rename, move,
   re-compress or "clean up" an image. Never delete a zero-filled one — 23 of them
   are blank on the real device, and `verify.ps1` proves it.
   **State on 2026-12-01 21:17: 56 files, 7.29 GB, `verify.ps1` exits 0.** The five
   that `.gitignore` tells you to back up offline — `system.img` (2.0 GB),
   `vendor.img`, `product.img`, `userdata.img` (3.2 GB) and `cdata.img` — had been
   missing from this machine for a day; they were copied back from a Verbatim stick
   (`E:\images`) on 2026-12-01 and hashed one by one against `meta\SHA256SUMS.txt`.
   They are still outside git by size, so keep an offline copy: if they vanish
   again, `/system`, `/vendor`, `/product`, `/data` and `/cdata` have **no image to
   fall back on** and `verify.ps1` exits 2. **They vanished again: on 2026-12-04
   `images\` held 51 files (0.72 GB) and `verify.ps1` printed `verified: 51
   corrupt: 0 missing: 5`, exit 2.** Copy the five back from the stick before
   trusting a restore.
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
| Direct-cable ADB | **not possible on this unit** — its USB sockets are USB-A host ports (confirmed 2026-12-01), so the TV can never present itself as a USB device. `192.168.42.2:5555` is history from a board with a device port; the USB-A sockets read a FAT stick instead |
| Shell | `adb root`; adbd comes up as root on every boot |

- The Wi-Fi address is **DHCP-leased and has moved**. On 2026-11-30 the TV
  answers at `192.168.1.45:5555`; earlier entries say `.22`, which now times out.
  Run `adb devices` first, then pass `-Serial` where the script supports it. Do
  not assume either address; the lease can change again.
- The adb binary is `..\tools\platform-tools\adb.exe`
  (`D:\Projects\tools\platform-tools\adb.exe`); **that folder is absent on this
  machine**, where the copy is `..\tools\android-sdk\platform-tools\adb.exe`
  (`D:\Projects\tools\android-sdk\platform-tools\adb.exe`). `apply-tv.ps1` and
  `mirror.ps1` try both. The old fallback
  `C:\Tools\android-re\sdk\platform-tools\adb.exe` **does not exist either** —
  `C:\Tools` is absent entirely. Trust `..\tools`.
- `adb root` is needed for `dd`, `/system`, `/cdata`. SELinux stays
  **permissive** (vendor default; enforcing was tried on 2026-11-28 and reverted
  the same day, see `docs\FIRMWARE-AUDIT.md` round 10). The
  `vendor-rc\selinux_enforce.*` service only remounts `/` read-only 60 s after
  boot and fixes the `/data/hoteldata` label.
- `/system` (`mmcblk0p42`) is **ext4, mounted rw**, and `adb remount` works. Edits
  persist across reboot; a firmware flash wipes them.

---

## 3. Commands

Run everything from the repo root. Scripts find the repo root themselves
(`$PSScriptRoot\..\..`), so the working directory does not matter for paths,
but every usage line below is written relative to the root.

```powershell
# Backup / integrity
powershell -File scripts\backup\backup.ps1 -Phase critical   # critical | system | userdata | meta | all
powershell -File scripts\backup\backup.ps1 -Phase critical -Only misc
powershell -File scripts\backup\backup.ps1 -Phase system -Serial 192.168.1.45:5555
powershell -File scripts\backup\verify.ps1                   # re-hash all 56 images vs manifests
powershell -File scripts\backup\watch.ps1                    # live TUI progress (read-only)
powershell -File scripts\backup\progress.ps1                 # same data as a GUI window

# Restore (Class A: unmounted partitions only)
powershell -File scripts\backup\restore.ps1 -Partition panel -Image images\panel.img

# Measurement
powershell -File scripts\measure\bootloop.ps1 -Count 3 -Tag "baseline"   # appends to bench\boot-runs.csv

# Device state
powershell -File scripts\device\home-projectivy.ps1 -Status   # also: (apply) | -Revert | -Reboot
powershell -File scripts\device\yt-adblock.ps1 status         # deploy | start | stop | install-boot
powershell -File scripts\device\cleanup-pass2.ps1 -VerifyOnly # package removal pass 2

# Apps (each writes its signed APK next to its build.ps1; none touches the TV)
powershell -File apps\launcher\build.ps1        # console home, com.tvhome.modern
powershell -File apps\homebridge\build.ps1      # HOME bridge, com.halah.homebridge
powershell -File apps\tv-sources-app\build.ps1  # screensaver + tiles, com.local.tvsources
powershell -File apps\tv-hdmi-tiles\build.ps1   # five HDMI shortcut APKs
```

`home-projectivy.ps1` (apply) predates the console home: it points the HOME role
back at Projectivy. HOME now ends in `com.tvhome.modern` through `homebridge` 1.4
(README, 2026-11-30) — do not run the apply mode unless you mean to undo that.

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
| `scripts\backup\` | backup pipeline: `backup.ps1`, `restore.ps1`, `verify.ps1`, `watch.ps1`, `progress.ps1` |
| `scripts\device\` | device-state scripts: `home-projectivy.ps1`, `yt-adblock.ps1`, `adblock.ps1` (system hosts block), `make-blocklist.ps1` (regenerates `vendor-rc\hosts.blocklist`), `cleanup-pass2.ps1`, `recover-boot.ps1` (LAN boot repair), `recovery-check.ps1` (USB recovery), `flash-restore.ps1` (writes one sealed image) |
| `scripts\measure\` | `bootloop.ps1`, the boot-time harness |
| `bench\` | measured results: `boot-runs.csv` (bootloop), `results.csv` |
| `apps\launcher\` | console home `com.tvhome.modern` (the HOME screen since 2026-11-30) |
| `apps\homebridge\` | direct-boot HOME bridge APK (source, keystore, `build.ps1`, `.orig-v1.3` revert copy) |
| `apps\tv-sources-app\` | screensaver `ClockDream`, tiles, prayer reminder; `preview\screensaver.html` |
| `apps\tv-hdmi-tiles\` | five HDMI shortcut APKs from one template |
| `vendor-rc\` | copies of every `/system/etc/init` + shell file pushed to the device, `.orig` for originals |
| `yt-inspect\device\`, `yt-inspect\proxy\` | on-TV YouTube ad blocker: supervisor shell, `Mitm.java` (~1.1k lines) |
| `yt-patch\` | CA-patched YouTube APK experiments, `mkasset.ps1`, screenshots, scratch scripts (left in place: its scripts hardcode these paths) |
| `apks\original\`, `apks\new\`, `apks\smarttube\` | APKs removed or replaced on the device, kept for reinstall; newer APKs installed later |
| `wallpapers\` | wallpapers; `device-orig\` holds the TV's original wallpaper files |
| `evidence\audit-20261128\`, `evidence\audit-home\` | raw read-only captures from the firmware and HOME audits |
| `docs\` | `FIRMWARE-AUDIT.md`, `BOOT-AUDIT.md`, `DEEP-AUDIT.md`, `PACKAGE-AUDIT.md`, `RECOVERY.md` (brick decision tree), plans, progress, project story, ad-blocker write-up |
| `scripts\ci\`, `.github\workflows\ci.yml` | the six CI checks every push must pass (section 9) |
| `apps\bootvideo\` | start-up animation generator (`BootAnim.java`, `make.ps1`) |
| `README.md` | user guide: install, update, restore, troubleshooting; links the archived engineering log |
| `LICENSE` | MIT; the exclusions are listed in the README's License section |
| `todo.md`, `fixed.md` | open work and the completed items moved out of it |

**Moved on 2026-11-30.** Older README entries and audits name the old
locations (`backup.ps1` at the root, `launcher\`, `homebridge\`,
`apks-original\`, `audit-home\`, `BOOT-AUDIT.md` …). Read them through this
table: the file names did not change, only their folder.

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
| JDK 21 | `C:\Android\jdk-21.0.13+9` - installed, and the JDK every app builds with here. Each `build.ps1` tries `JAVA_HOME` first, then this path, then the old `C:\Program Files\Eclipse Adoptium\jdk-21.0.13.10002-hotspot`, which is **absent** on this machine; no exported `JAVA_HOME` is needed. |
| build-tools | `D:\Projects\tools\android-sdk\build-tools\35.0.0` (34.0.0 also present). The `C:\Tools\android-re\sdk\...` path the scripts hardcode is dead. |
| `android.jar` | `D:\Projects\tools\android-sdk\platforms\android-34\android.jar` — every `build.ps1` compiles against android-34; `android-37.0` is also installed but unused. |

| App | Build | Notes |
|---|---|---|
| `homebridge` | `powershell -File apps\homebridge\build.ps1` | privileged `/system/priv-app/HomeBridge`, signed with `homebridge.jks` |
| `tv-sources-app` | `powershell -File apps\tv-sources-app\build.ps1` | assets added with `jar uf0` (aapt2 mangles asset paths on Windows) |
| `tv-hdmi-tiles` | `powershell -File apps\tv-hdmi-tiles\build.ps1` | five APKs from one template, signed with `apps\tv-sources-app\tvsources.keystore` |
| `launcher` | `powershell -File apps\launcher\build.ps1` | console home; installs as a normal app (`adb install -r apps\launcher\tvhome.apk`) |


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
- Resolve adb as `Join-Path $PSScriptRoot '..\tools\platform-tools\adb.exe'`,
  falling back to `..\tools\android-sdk\platform-tools\adb.exe` when the first is
  absent (the case on this machine). Do not reintroduce the old
  `C:\Tools\android-re\sdk\platform-tools\adb.exe` fallback — `C:\Tools` does not
  exist on this machine, so the fallback silently points `$adb` at nothing.
- Keep `.ps1` files ASCII, or UTF-8 **with BOM** when a script must carry French UI
  strings (Windows PowerShell 5.1 reads a BOM-less file as ANSI). CI enforces this.
  Formerly: "Keep `.ps1` files ASCII." `cleanup-pass2.ps1` already has mojibake from a
  cp1252/UTF-8 round trip; do not add more. Write generated XML as UTF-8 **without
  BOM** (`New-Object Text.UTF8Encoding $false`).
- Long device operations log to `logs\` and update `meta\progress.json`.

**Markdown**

- `README.md` is the user guide. It was converted from the 1,970-line lab log on
  2026-12-01; that log is preserved in git at `5849890`, and CI job 5 checks that the
  guide still links it. The guide itself may be edited — it is no longer append-only.
  New engineering findings go in `docs/`, with the numbers and the revert path.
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
- **ADB over a direct cable** (only a board with a device port has one; not this
  unit) needs the `ip rule ... pref 14000` on the TV, or replies leave via `wlan0`
  and the connection dies.
- **Device shell scripts must be LF.** `/system/bin/sh` reads a CR as part of the
  command. `.gitattributes` now forces `*.sh` and `*.rc` to LF on checkout; still
  compare `sha256sum` on the TV with the repo copy before and after a push.
- **Projectivy is not HOME any more, but it is still installed.**
  `projectivy_guard.sh` turns its accessibility service off at boot while
  `com.tvhome.modern` is installed. That service, when on, opens Projectivy by
  itself after a burst of real-remote BACK presses; `input keyevent` does not
  reproduce it, so test that path with the physical remote.
- **The recovery is headless and auto-wipes.** `system.img` has no
  `Wipe data/factory reset` / `Apply update from ADB` / `Reboot system now`
  strings, and `/system` carries `ro.recovery.autowipedata=1`. So entering
  recovery destroys `/data` with no menu and no confirmation. Do not tell anyone
  to "pick wipe data from the recovery menu" - there is no menu. Also do not
  promise the USB-cable doors: the sockets are USB-A host ports, so `18D1:D001`
  and `18D1:4EE0` cannot appear.
- **Secrets live in `.env`, never in git.** `.env` is ignored; CI job 5 scans every
  line ever added on every branch and fails on credential shapes or a committed `.env`.
  `yt-inspect\proxy\dump*\` are raw YouTube captures: on 2026-11-30 they held no
  token or sign-in cookie (an earlier note claiming 7 OAuth tokens was wrong - they were
  `refresh_token:` in YouTube's minified JavaScript). Treat new captures as secret until
  job 5 says otherwise.
- **PowerShell variables are case-insensitive.** `$s` and `$S` are the same
  variable; a scratch path in `$S` silently replaces the serial in `$s`.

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

---

## 9. CI

`.github/workflows/ci.yml` runs six jobs on every push and pull request. The job
names are the plain words below; run the same script locally before pushing:

| # | Job | Local command | Fails when |
|---|---|---|---|
| 1 | `apps` | `ANDROID_HOME=D:/Projects/tools/android-sdk bash scripts/ci/build-apps.sh` | launcher, homebridge or the screensaver no longer compiles/links/signs, or a manifest names an activity/service/provider/receiver class that was not compiled (an install that would crash on launch) |
| 2 | `updater` | `python scripts\ci\check-updater.py` | the launcher self-update stops working: `Updater.java` and `release.ps1` disagree on the repo slug, tag prefix, asset names or `update.json` keys; `tvhome.apk` is not signed by `debug.keystore` (the update would fail `INSTALL_FAILED_UPDATE_INCOMPATIBLE`); the committed APK is not the version `build.ps1` links; the APK is over `MAX_APK`; the receiver, its action or `REQUEST_INSTALL_PACKAGES` is gone; `vendor-rc/hosts.blocklist` blocks a GitHub host |
| 3 | `powershell` | `powershell -File scripts\ci\check-powershell.ps1` | a `.ps1` does not parse; has non-ASCII without a UTF-8 BOM; a maintained script (`scripts\`, `apps\`, `wallpapers\`, the repo root) lacks its header comment or uses the dead `C:\Tools\android-re` path |
| 4 | `device` | `bash scripts/ci/check-device-scripts.sh` | a device `.sh`/`.rc` has CRLF; a `vendor-rc` script lacks `#!/system/bin/sh` or fails `sh -n` / shellcheck errors; an init service runs a script with no copy in the repo |
| 5 | `hygiene` | `bash scripts/ci/check-hygiene.sh` | a tracked file is over 95 MB; a private key or a held-back credential dump is tracked; README.md no longer links the archived engineering log; a tracked `images\` file no longer matches `meta\SHA256SUMS.txt` |
| 6 | `secrets` | `bash scripts/ci/check-secrets.sh` | any line ever added, on any branch, matches a private key, Google OAuth token or session cookie, GitHub/AWS/Slack/Stripe/OpenAI-style key or Wi-Fi key; or any commit ever added a `.env` |

The builds in CI are signed with a throwaway key generated per run; the lab
keys in the repo are never used there (`updater` reads them, it never signs
with them). Job 5 takes about 3 minutes locally (it hashes the 51 tracked
images, ~780 MB).
