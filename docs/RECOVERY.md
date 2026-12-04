# RECOVERY.md - from "frozen at the fullteck logo" to a TV that boots

The TV is a CVTE `TPSK759S.PC822` board (HiSilicon Hi3751V570, Android 15), 52
partitions on `mmcblk0`, no GPT. Everything below is ordered from least to most
destructive. Stop at the first door that opens.

This file is the map. The tools it names are already in the repo:

| Tool | What it reads/writes |
|---|---|
| `scripts\device\recover-boot.ps1` | Android over the LAN (this unit has no USB device port): display overrides, HOME components, `boot_completed` |
| `scripts\device\recovery-check.ps1` | read-only diagnosis in USB recovery, plus `-Fix` (`e2fsck`) |
| `scripts\device\flash-restore.ps1` | **writes** one sealed partition image (fastboot or recovery adb) |
| `scripts\backup\verify.ps1` | re-hashes every image on disk against `meta\` |
| `D:\Projects\tools\android-sdk\platform-tools\adb.exe` + `fastboot.exe` | the transports (scripts also look in `..\tools\platform-tools`, absent on this machine) |

Read the state of the restore point before you need it: `flash-restore.ps1 -List`
and `-VerifyOnly` (section 7).

---

## 0. Decision tree

```mermaid
flowchart TD
    A[TV frozen at the fullteck logo] --> B{LAN: does the TV answer?}
    B -- "ping or adb 192.168.1.x:5555" --> C[recover-boot.ps1]
    C --> D{"sys.boot_completed = 1?"}
    D -- yes --> Z[fixed: do not reboot again without a reason]
    D -- no --> E
    B -- "no ARP, eth0 no carrier" --> E["cold boot with the REMOTE's power key<br/>held 60 s (section 2)"]
    E --> E2{"recovery screen?"}
    E2 -- yes --> W["headless recovery: it wipes /data by itself<br/>(ro.recovery.autowipedata=1, no menu<br/>strings exist in /system) and reboots"]
    W --> Z
    E2 -- no --> F["USB-A stick: allupgrade_*.bin on FAT32<br/>(section 4, the only door that can<br/>rewrite the boot chain and /system)"]
    F -- "no package on this machine" --> N["UART console, ttyAMA0 115200<br/>(section 5.2 / 5.7), or a vendor-service reflash"]
```

A USB-A host port cannot present the TV as a USB device, so the `18D1` adb and
fastboot branches that older versions of this tree carried are removed: on this
set they cannot be reached (section 0).

**Recovery has no menu.** `system.img` contains zero instances of
`Wipe data/factory reset`, `Apply update from ADB`, `Apply update from SD card` or
`Reboot system now`; the `minui` hits are localization strings for the word
"dynamic", and `/system/etc/res/images/` is the charging animation. Combined with
`ro.recovery.autowipedata=1`, that means this recovery **wipes userdata and
reboots on its own**, and the remote has nothing to navigate. Reaching it is
therefore an action, not a menu: it will destroy `/data` whether you want that or
not.

Three doors, three different powers:

| Door | Observation | What it can write | Survives a reboot |
|---|---|---|---|
| LAN adb (Android running) | `adb devices` shows `192.168.1.x:5555`; `getprop ro.product.model` is `SMART_TV` | properties, packages, `/system` files, display overrides | yes |
| USB recovery adb | `adb devices` shows `18D1:D001` | raw blocks of every partition that is **not mounted** | yes |
| USB fastboot | `18D1:4EE0` - **never observed on this unit** (see 3) | raw blocks by partition name | yes |
| USB stick upgrade | nothing on the panel, only the vendor logo | every partition including the boot chain | yes, and it wipes `userdata` |

**Closed door, added 2026-12-01.** Yassine reports this TV has **USB-A ports
only**. A USB-A port is a host port: the TV is the host, the stick is the device.
It can never present itself to a PC as a USB device, so no cable, no `18D1:D001`
and no `fastboot` device will ever appear on this unit, whatever key is held.
Sections 2 and 3 stay in the file as the procedure for a board that *does* have a
device port, but on this set they cannot succeed and further attempts only cost
power cycles. The USB-A sockets are still useful in the other direction: they are
host ports, so the bootloader can read a FAT stick from them (section 4).

The LAN address is a DHCP lease and has moved before (`.22`, `.45`). Run
`adb devices` first; pass `-Serial` where a script supports it.

---

## 1. Power-cycle: the free attempt

No data is touched. Do this first, because a hung `surfaceflinger`, a stale
`screenshare` service and a half-written `/data` journal all look identical from
the sofa.

**Action**

1. Unplug the TV from the wall, wait 30 s.
2. With the TV still unplugged, hold the power button on the TV (not the remote)
   for 10 s. This drains the standby rail; the vendor's own recovery trigger is a
   long press, so the button is wired to the bootloader, not just to Android.
3. Plug it back in and leave it alone for **90 s**. Android's boot budget on this
   board is well under that when it is healthy.

**Expected observation**

- Panel backlight comes on, the vendor logo stays, no boot animation: the boot
  animation is off by design (`vendor-rc\nobootanim.rc`), so a still logo is
  normal and proves nothing.
- After ~40-60 s, `ping 192.168.1.45` starts answering if the boot completed, and
  `adb connect 192.168.1.45:5555` succeeds.

**If it stays dark:** the bootloader did not reach the kernel. Go to 2.
**If the logo returns and the LAN stays silent for 90 s:** go to 2.
**If the LAN answers but there is no HOME screen:** the TV is in the
`boot_progress_enable_screen` trap, not bricked. Run
`powershell -File scripts\device\recover-boot.ps1`. It refuses `-Fix` on any
serial whose model is not `SMART_TV`.

**Revert:** none needed. A power cycle changes no stored state.

---

## 2. USB recovery

> **Not available on this unit.** These sockets are USB-A, i.e. host ports. A
> host port cannot enumerate as a USB device, so `18D1:D001` is unreachable by
> construction (2026-12-01, recorded in section 0). Read this section only if a
> device port turns up on the board.

Recovery is the only USB-cable door this unit could have had. It is enabled in
the bootargs partition, not in Android:

| Evidence | Where | Value |
|---|---|---|
| Long-press recovery is enabled | `images\bootargs.img` (strings) | `CVT_EN_RECOVERY_BY_LONGPRESS=1` |
| Recovery USB gadget | `meta\getprop.txt` | `ro.recovery.usb.vid=18D1`, `ro.recovery.usb.adb.pid=D001`, `ro.recovery.usb.fastboot.pid=4EE0` |
| Android turns its own adb gadget off | `meta\getprop.txt` | `sys.usb.adb.disabled=true` |
| Why the cable does nothing on a booted TV | same | the adb gadget is disabled until recovery sets it up |

### Action

1. Connect a **data** cable to the PC. On this unit that step is theatre (section
   0: no device port), so what matters is the panel: after the hold, does a
   recovery menu appear on the TV?
2. Unplug the TV at the wall and wait 30 s.
3. **Press and keep holding** a key, then plug the power lead back in while still
   holding. Hold for **60 s** after power is applied, then let go and watch the
   screen. The bootloader samples the key five times, 10 s apart
   (`mdelay(0x2710)` x 5), so the window is ~50 s, not one instant.
4. The keys that work are specific (section 5.3):

   | Hold this | Boot type | Result |
   |---|---|---|
   | the **remote's power key** | 1 | recovery - the door you want |
   | the **body power button** | 1 or 2 | recovery, or upgrade (needs a package on a stick) |

   `VOL+`, `OK`, `MENU` and the arrow keys do **nothing** here: the IR decoder
   compares the whole 32-bit frame against four constants, and only the power
   command of the four supported remote models matches. If the set came with more
   than one remote, try the other one too - the four constants are four different
   remote custom codes (section 5.3).
5. **Watch the panel, not `adb`.** With no device port there is no `18D1:D001`
   to wait for. A recovery *screen* is the signal - and there is no menu to
   operate: this build wipes `/data` and reboots by itself (section 0). Treat
   reaching it as "the TV will factory-reset itself now", because that is what
   `ro.recovery.autowipedata=1` plus a `recovery --wipe_data` BCB means.
6. If a device port ever turns up, this is the command set (on this machine
   `..\tools\platform-tools\` is absent; the binaries are under
   `..\tools\android-sdk\platform-tools\`):

```powershell
..\tools\platform-tools\adb.exe devices
..\tools\platform-tools\adb.exe -s 18D1:D001 shell getprop sys.boot_completed
..\tools\platform-tools\adb.exe -s 18D1:D001 shell mount | findstr /i "on /system "
..\tools\platform-tools\adb.exe -s 18D1:D001 shell ls -l /system/bin/recovery
```

**The key must already be down when power arrives.** The bootloader samples the
key at its own start-up. A 10-second press on a TV that is already running
never reaches that code: Android's `power_key.sh` sees it as
`long press ... power off` and shuts the set down. That is the single most likely
reason an earlier attempt "did nothing".

### Expected observation

```
List of devices attached
18D1:D001       device
```

- `getprop sys.boot_completed` prints **nothing**. `1` means Android booted and
  you are not in recovery.
- `mount` prints a line like `/dev/block/dm-0 on /system type ext4 (ro,seclabel,...)`.
  Recovery mounts `/system`; that is how it finds its own binary.
- `ls -l /system/bin/recovery` prints a file. If `/system` did not mount, this is
  where you find out (section 6).

If no port enumerates, try the TV's other USB ports one at a time. Only one of
them is the gadget port.

### Diagnosis

```powershell
powershell -File scripts\device\recovery-check.ps1 -Wait 300
```

It refuses anything that is not this board (`androidboot.hardware=huanglong` in
`/proc/cmdline`), and it re-checks recovery itself: `sys.boot_completed` empty,
`/system` mounted `ro`, `/data` not mounted. Then it prints the four places the
boot chain leaves evidence:

| Source | What it answers |
|---|---|
| `/sys/fs/pstore/console-ramoops*` | the kernel's last words after a panic |
| `/proc/last_kmsg` | the previous kernel log, if pstore is empty |
| `/cache/recovery/last_log` | what recovery itself attempted and failed |
| `/data/system/dropbox` | the last Java crashes before the hang |

### Repair

```powershell
powershell -File scripts\device\recovery-check.ps1 -Wait 300 -Fix
```

`-Fix` runs `e2fsck -f -y` on every ext4 partition that is not mounted. It prints
each command and each result (clean / fixed / errors) as it goes.

**Expected observation:** `e2fsck` ends with `FILE SYSTEM WAS MODIFIED` or
`clean, N/N files`. A partition that reports `UNEXPECTED INCONSISTENCY` twice is
not a filesystem problem any more - go to 3 or 4.

**Revert:** `-Fix` is a repair, not a change of content: it replays the journal
and repairs counters. There is no undo command. If it damaged data you needed,
the only revert is restoring that partition from `images\` with
`flash-restore.ps1` - which now works for all 56 rows, `system` included, because
the five big images are back on disk (section 7).

---

## 3. Fastboot

> **Not available on this unit.** Same reason as section 2: fastboot needs the TV
> to be a USB *device*, and these sockets are USB-A host ports. `18D1:4EE0` was
> never observed in this repo's history, and on this hardware it never will be.

The bootloader advertises a fastboot pid, but no session on this unit has ever
shown it, and the images say why:

| Evidence | Where | Value |
|---|---|---|
| No fastboot version in the kernel command line | `meta\cmdline.txt` | `fastboot_version=NO_FASTBOOT_VERSION` |
| The bootloader can refuse the USB gadget | `images\sbl.img` (strings) | `Fastboot USB not enabled` |
| The fastboot code is present anyway | same | `run as a fastboot usb or udp device`, `fastboot#`, `fastboot_partition_alias_`, `fastboot_raw_partition_` |

So: **absence of `18D1:4EE0` is expected, not a fault.** If it does appear, it is
the strongest door available, because it writes the partitions that recovery
cannot unmount (`/system` included).

### Action

(On this machine use `..\tools\android-sdk\platform-tools\fastboot.exe`.)

```powershell
..\tools\platform-tools\fastboot.exe devices
..\tools\platform-tools\fastboot.exe -s 18D1:4EE0 getvar product
..\tools\platform-tools\fastboot.exe -s 18D1:4EE0 getvar all
```

### Expected observation

```
18D1:4EE0       fastboot
product: huanglong
```

The product line is what `flash-restore.ps1` requires; it has never been read on
this unit. `getvar all` is the authority on partition names: the bootloader's
strings show an alias table (`fastboot_partition_alias_`,
`fastboot_raw_partition_`), so a name that works in
`meta\manifest_*.csv` can still be rejected. Write nothing until `getvar all`
lists the partition you mean.

### Write

```powershell
powershell -File scripts\device\flash-restore.ps1 -List
powershell -File scripts\device\flash-restore.ps1 -Partition recovery -FromImages
```

The script:

- refuses unless the local file size equals the manifest and its SHA-256 matches
  **both** `meta\manifest_*.csv` and `meta\SHA256SUMS.txt`;
- refuses when those two, or `meta\partition_table.csv`, disagree with each other;
- requires the board to identify itself (`getvar product` must say
  `huanglong` / `hi3751` / `TV-E6W`), and the device partition size to equal the
  manifest size;
- requires you to type `RESTORE <partition>`;
- prints the exact revert before it writes;
- can only flash by-name partitions. The four raw entries
  (`disk_head_34sectors`, `disk_tail_33sectors`, `mmcblk0boot0/1`) are listed and
  hash-checked but refused, because they have no `/dev/block/by-name` node.

**Expected observation:** `flashed in N.Ns`, then either
`VERIFIED: <partition> matches the sealed image` (exit 0) or
`WRITTEN, NOT VERIFIED` (exit 3). Fastboot has no read-back command on this
bootloader, and `fastboot boot` is not available either, so the only honest
read-back is recovery adb:

```powershell
..\tools\platform-tools\adb.exe -s 18D1:D001 shell sha256sum /dev/block/by-name/recovery
```

Compare with `meta\SHA256SUMS.txt`. Exit 0 from the script is the only result
that means verified.

**Revert:** the script prints it on every path. Before the write, it dumps the
current bytes to `backups\pre-flash\<partition>-<timestamp>.img` (gitignored),
hashes the file, hashes the partition, and deletes the dump if the two differ.
Revert is then the same script with `-AllowUnsealed`:

```powershell
powershell -File scripts\device\flash-restore.ps1 -Partition boot `
  -Image "backups\pre-flash\boot-20261201-101500.img" -AllowUnsealed -NoBackup
```

Fastboot cannot read a partition, so on that path **no pre-flash dump exists**:
if you want a revert for a fastboot write, dump the partition from recovery adb
first (`adb exec-out dd if=/dev/block/by-name/<p> bs=4M > backups\pre-flash\<p>.img`).

---

## 4. Vendor USB stick upgrade

This is the door that repairs the boot chain itself, and the only one that can
put back a partition nothing else can write. It is also the only door that wipes
`userdata` and rewrites everything, with no undo. The *lookup* is no longer
reconstructed: the bootloader's own log shows it running on this TV, on every
cold boot, with no key press (see Evidence). The *flash* itself has still never
been executed on this unit, because the package has never been present.

**2026-12-01: the package is not on this machine, and not in the TV's own
`/data` either.** A full scan of the 3.4 GB `images\userdata.img` for the name,
the `_sos` variant, `hisi570`, `ref60` and the hardware-version constant
`0x37a709d0` found 174 name hits and **zero package headers** — every hit is
boot-log text, e.g. `[CVTE]no upgrade file!` and
`get upgrade type: 0 from buttom, 0 from reg!`, which is the bootloader saying it
looked for the file on the stick and did not find it. `cache`, `cdata`,
`metadata`, `factorydata` and `securestore` hold no package either. So the stick
door needs a file that has to come from CVTE or a repair shop; it cannot be
recovered from the dumps.

### Evidence

**2026-12-01: the bootloader's own log was found inside `images\userdata.img`, and
it settles this section.** Two U-Boot runs are captured there verbatim, one hot
and one cold. At offset `0x1FC02AA6` (`reboot_reason=AP_S_COLDBOOT`):

```text
[    3.012923][cpu0]<CVTE-AT-BOOT> <CVET-WB> check wb Upgrade File Entry
[    3.016799][cpu0]<CVET-WB> wbImprotFlag false
[    3.019403][cpu0]NO Such file: config_allupgrade_hisi570_an15_8G_1P5G_ref60_common.bin on usb device
[    3.026778][cpu0]NO Such file: config_allupgrade_hisi570_an15_8G_1P5G_sos_common.bin on usb device
[    3.033980][cpu0]NO Such file: allupgrade_hisi570_an15_8G_1P5G_ref60.bin on usb device
[    3.040141][cpu0]NO Such file: allupgrade_hisi570_an15_8G_1P5G_sos.bin on usb device
[    3.046128][cpu0]NO Such file: config_allupgrade_hisi570_an15_8G_1P5G_ref60_common.bin on usb device
[    3.053504][cpu0]NO Such file: config_allupgrade_hisi570_an15_8G_1P5G_sos_common.bin on usb device
[    3.060706][cpu0][CVTE]no upgrade file!
[    3.073723][cpu0]get upgrade type: 0 from buttom, 0 from reg!
```

That is the whole door in eight lines: **no key press, no menu, no command.** About
three seconds after power is applied the bootloader probes the USB stick for all
four names, twice, and either takes the upgrade or continues to a normal boot.

The hot boot in the same image (offset `0x609000`,
`reboot_reason=POWERON_STANDBY`) shows the other half:

```text
[    5.328144][cpu0][CVTE]HOT_BOOT and not need to check Upgrade Bin
[    5.339398][cpu0]get upgrade type: 0 from buttom, 0 from reg!
```

**A warm reboot never checks the stick at all.** Only an AC cold boot does. This
is now measured, not inferred: an `adb reboot` or a power-key restart cannot
start an upgrade no matter what is on the stick.

The same log also shows the device probe failing with nothing inserted
(`** Bad device specification usb 0 **`, `Couldn't find partition usb 0`), which
confirms the bootloader addresses a USB **host** device, and
`<AT> cvte_at_open_uart enter.` which confirms the UART console opens on every
boot.

The upgrade names are stored in the bootargs partition, which the bootloader
parses before Android exists:

`images\bootargs.img`, verbatim strings:

```
full_upgrade_name=allupgrade_hisi570_an15_8G_1P5G_ref60.bin
full_upgrade_sos_name=allupgrade_hisi570_an15_8G_1P5G_sos.bin
config_upgrade_name=config_allupgrade_hisi570_an15_8G_1P5G_ref60_common.bin
config_upgrade_sos_name=config_allupgrade_hisi570_an15_8G_1P5G_sos_common.bin
CVT_DEF_UPGRADE_FIRST_CUS_AT_CHECK_FILENAME=FAC_USB_UPGRADE_FILE
CVT_DEF_UPGRADE_WB_FILE_NAME=FAC_BOOT_WB_CONFIG_SCHEME_NAME.txt
```

`meta\getprop.txt` (Android's view of the same values):

```
ro.cvte.upgradebin_name=allupgrade_hisi570_an15_8G_1P5G_ref60.bin
ro.cvte.config.upgradebin_name=config_allupgrade_hisi570_an15_8G_1P5G_ref60_common.bin
ro.cvte.ota.version=20251222_180437_20251224_163014
ro.cvte.ota.url=myou.cvte.com
```

`images\sbl.img` (the bootloader that runs the upgrade):

```
cvte_api_find_usb_file              find the package on the stick
cvte_uboot_parse_udish_file         "parse cvte project id file in udish"
[CVTE]get upgradeName = %s
[CVTE]no upgrade file!
[CVTE] get upgrade file size failed!
[CVTE] usb_file_read: %s Fail!
[CVTE] Upgrade Version Is Same! sw version = 0x%x!
[CVTE] Upgrade failed, maybe config pkg dolby not compatible with base pkg
   or partition table is not same!
FAT32 / No valid FAT fs found / Error: Invalid FAT entry: 0x%08x
usbboot / boot from USB device
```

Read together: the bootloader scans a USB mass-storage device, reads a FAT
filesystem, looks for the file named in `full_upgrade_name`, compares its
version, and only then writes. `*_sos.bin` is the second-chance package.

### Action

1. Format a stick **FAT32**, MBR, no exFAT, no NTFS. The bootloader carries a FAT
   driver (`FAT32`, `No valid FAT fs found`); there is no evidence of an exFAT or
   NTFS path in `sbl.img`. **Do not reformat `E:`** - that Verbatim stick is the
   only second copy of the five big images (section 7). Use a different stick.
2. Put the package in the **root**, named exactly as `full_upgrade_name` says.
   A mismatch is the most likely cause of a silent "no upgrade file". The log
   above shows it looks for four names, so having both the base and the config
   package present is the safest layout:

   | Name | Env key |
   |---|---|
   | `allupgrade_hisi570_an15_8G_1P5G_ref60.bin` | `full_upgrade_name` |
   | `allupgrade_hisi570_an15_8G_1P5G_sos.bin` | `full_upgrade_sos_name` |
   | `config_allupgrade_hisi570_an15_8G_1P5G_ref60_common.bin` | `config_upgrade_name` |
   | `config_allupgrade_hisi570_an15_8G_1P5G_sos_common.bin` | `config_upgrade_sos_name` |

   The same file can be copied to both the `ref60` and the `_sos` name; the
   bootloader reads it twice and the second name is the fallback.
3. **Version check.** The parser compares the package's software version with the
   running one and prints `[CVTE] Upgrade Version Is Same! sw version = 0x%x!` if
   they match, then skips. The installed build is `base_buildtime=20251222_180437`
   (`0x37a709d0` is the hardware version, which must be present and equal). A
   package of exactly this build will be refused; whether the `_sos` name bypasses
   the check is **not proven**.
4. Power the TV off at the wall, insert the stick, power it on. Do not press
   anything on the remote, do not remove the stick, and do not cut power while
   it runs. A warm reboot cannot start this (see Evidence: `HOT_BOOT`).
5. Wait. There is no Android log to watch; the bootloader's own output goes to
   the serial console (`console=ttyAMA0,115200` in `meta\cmdline.txt`), not to
   the panel or to adb. A 2 GB package takes minutes, not seconds.

### Expected observation

- The panel keeps the vendor logo. This is not a failure signal.
- With no UART, the only pass/fail signal is the next boot:

```powershell
..\tools\platform-tools\adb.exe connect 192.168.1.45:5555
..\tools\platform-tools\adb.exe shell getprop ro.cvte.ota.version
..\tools\platform-tools\adb.exe shell getprop sys.boot_completed
```

`ro.cvte.ota.version` must differ from `20251222_180437_20251224_163014`, and
`sys.boot_completed` must be `1`. If the version is unchanged, the bootloader
skipped the package (`Upgrade Version Is Same!`) or never found it.

### Risks, in the order they bite

| Risk | What you see | Result |
|---|---|---|
| Version equal or older | version unchanged after boot | silently skipped, nothing written |
| Stick not FAT32, or wrong name/path | same: nothing happens | skipped |
| Different partition table or Dolby config | upgrade starts, then aborts (`Upgrade failed ... partition table is not same`) | **partitions partly written** - the worst outcome |
| Power loss mid-write | TV does not reach the logo at all | boot chain dead, section 6 |
| Success | new build, `userdata` wiped | every app, account and setting is gone |

### Revert

**There is none on this path.** The upgrade rewrites partitions from a package
this machine does not have, and it clears `userdata`. The closest thing to a
revert is flashing the previous package, if you kept it. The 56 images in
`images\` are a snapshot of the build that is on the TV now, not of an older one,
so they restore *this* build, not the one the upgrade replaces. Copy the package
and its hash into `backups\` before you run it.

---

## 5. What the bootloader does at power-on

Everything in this section was read out of `images\bootargs.img` (the u-boot
environment, plain text after a CRC block) and `images\sbl.img` (the CVTE
bootloader, ARM code at load base `0x10C00000`). It is the reason the physical
steps above are worded the way they are, and it is what changes the plan when
neither network nor recovery comes back.

### 5.1 The environment, decoded

| Variable | Value | Why it matters |
|---|---|---|
| `bootdelay` | `0` | **There is no autoboot window.** Ctrl+C cannot interrupt a healthy boot; the console is only reachable when a boot step fails |
| `baudrate`, `stdin`, `stdout`, `stderr` | `115200`, `serial` x3 | The console is `ttyAMA0` at 115200, matching `console=ttyAMA0,115200` in `bootargs` |
| `verify` | `n` | Image signature checks are off in the bootloader |
| `hardware_version` | `0x37a709d0` | The value an upgrade package must carry in its header, or the bootloader refuses it |
| `full_upgrade_name` | `allupgrade_hisi570_an15_8G_1P5G_ref60.bin` | The one file name the USB-stick upgrade looks for |
| `config_upgrade_name` | `config_allupgrade_hisi570_an15_8G_1P5G_ref60_common.bin` | The config half of the same package |
| `CVT_EN_RECOVERY_BY_LONGPRESS` | `1` | The long-press recovery path is **enabled** on this unit |
| `base_buildtime` | `20251222_180437` | Build stamp of the firmware on the TV |
| `bootargs` | `... androidboot.selinux=permissive ... console=ttyAMA0,115200 blkdevparts=...` | SELinux is permissive from the first boot; the partition table is the `blkdevparts` string, not a GPT |

### 5.2 The console exists, and it has a shell

`sbl.img` carries a full u-boot: prompt string `huanglong #`, `Autobooting in
%d seconds, Press Ctrl+C to stop autoboot`, and these commands:

| Command | Use for recovery |
|---|---|
| `fatload`, `fatls`, `fatinfo`, `fatwrite`, `fatsize` | read a partition image from a **FAT12/16/32** USB stick (no exFAT) |
| `ext4load`, `ext4ls`, `ext4size` | read from an ext4 stick |
| `mmc read`, `mmc write` | dump or restore any raw partition by block number |
| `usb start`, `usb storage`, `usb tree` | bring the stick up first |
| `setenv`, `saveenv`, `printenv` | change the environment (this is the `bootargs` partition) |
| `fastboot` | `run as a fastboot usb or udp device` |
| `reset` | reboot |

A restore from the console, worked through for `/system` (block numbers from
`meta\partition_table.csv`: start LBA `1691648` = `0x19D000`, `4096000` sectors
= `0x3E8000`):

```text
usb start
fatload usb 0:1 0x10000000 system.img
mmc dev 0
mmc write 0x10000000 0x19D000 0x3E8000
```

That is the same write `flash-restore.ps1` performs over adb, minus Android. It
is the only path in this document that can put a sealed image back while
`/system` will not mount, because u-boot does not need `/system` for anything.

There is also a hint that the console can be forced: the string `<AT> Handle key
U or u, debug console will enable.` and `setenv bootargs ${bootargs}
androidboot.uart_silent=0` sit in `cvte_at_open_uart`. Untested on this unit.

### 5.3 The recovery trigger reads a hardware boot reason

The decision is one short function at `0x10C58568` in `sbl.img`, and it was read
end to end:

```text
r3 = *(0xF80000FC)              ; SoC register the MCU writes in standby
r7 = (r3 >> 16) & 7             ; three bits only
if (r7 > 3) r7 = 0              ; 4..7 are treated as a normal boot
if (r7 == 0) {                  ; nothing latched: probe for a key held right now
    for each of 3 decoders at 0x10CD7098 (IR, keypad, stub):
        r4 = decoder.poll()     ; returns 0..3, first non-zero wins
    return r4
}
return r7
```

So there are two independent ways to get a recovery boot reason:

| Path | What sets it | Evidence |
|---|---|---|
| MCU latch | a key held while the set is in standby; the reason lands in bits 16-18 of `0xF80000FC` | `ubfx r7, r3, #0x10, #3`, log `[CVTE] enter recovery mode, reason index = %d !!!` |
| Live key probe | the IR and body-keypad decoders are polled at bootloader start | table `0x10CD7098`, `get upgrade type: %d from buttom, %d from reg!` |

The value then reaches `0x10C5A080` (`is_ir_key_demo`), which is equally short:

```text
r4 = boot_reason()
print("is_ir_key_demo. boot_reason: %d", r4)
if (r4 != 1) { print("custom no recovery mode. "); return 0; }
print("custom recovery mode. ")
write_recovery_bcb()
return 1
```

`write_recovery_bcb` (`0x10C59FBC`) zeroes 0x800 bytes, copies the literal
`recovery` into the BCB command field, copies the `recoverybootargs` string into
the message field, and writes that block to the `misc` partition
(`EXT_Flash_Open partion misc`, `Write misc fail!`). The adjacent `--wipe_data`
literal is the factory-reset variant. A second function logs
`is_keypad_key_demo. boot_reason: %d` for the body keypad.

The IR decoder (`0x10C5839C`) prints `press the ir!!!` and `get the ir key code
0x%x`, then classifies the frame at `0x10C58478`. It accepts **four exact 32-bit
values and nothing else**:

| Raw frame | Custom code | Returns | Boot type |
|---|---|---|---|
| `0x6798FF00` | `0x6798` | 1 | **recovery** |
| `0x7E81FF00` | `0x7E81` | 1 | **recovery** |
| `0x35CAFF00` | `0x35CA` | 2 | upgrade |
| `0x6F90FF00` | `0x6F90` | 2 | upgrade |

All four carry command `0xFF`, the power command. They are four different remote
models' power keys, not four buttons. `VOL+`, `OK`, `MENU`, arrows: none of them
is in this table, so holding them at power-on cannot trigger anything - the
earlier "try VOL+, then OK" advice in this file was wrong and is now corrected.

The keypad reader polls with `movw r0,#0x2710; bl mdelay` (10 000 ms) and its
loop count is 5, so the sampling window is **~50 s**, not one moment. The
`0x58BF8` classifier then accepts key codes `0x53`-`0xFF` and `0x301`-`0x39F`.

**What is proven and what is not.** The register, the three bits, the clamp to
0..3, both decoders, the four IR constants, the 5 x 10 s poll, the index-1 test
and the `misc` write are all read from the code. **Which of the four custom codes
Yassine's remote actually sends cannot be read here** - that needs the remote in
hand, or a `getevent` capture from a working boot. `dmcu.img`, the MCU firmware,
is one of the zero-filled images on this unit, so the MCU's own latch table is
also unreadable.

Two consequences that matter at the set:

1. The probe runs at **bootloader start**, over a ~50 s window. The key must be
   down before power is applied and stay down through that window; a press that
   begins after Android is running never reaches this code.
2. On a running TV the same press is Android's `power_key.sh` long press, which
   logs `long press ... power off`. A "hold the power button" attempt on a live
   set therefore looks identical to a failed recovery attempt and is not one.
3. A type-2 (upgrade) result with no package on a stick is **not** a brick: the
   code prints `[CVTE]no upgrade file!` and falls through to a normal boot. The
   wrong remote key wastes a power cycle; it does not make things worse.

### 5.4 Files the bootloader looks for on a FAT stick

Beyond the upgrade package it probes for these trigger files at power-on:

| File | Bootloader action |
|---|---|
| `FAC_PID.cvt` | parse the product id, and `pid change,should be enter recovery !!!` |
| `FAC_BOOT_CVTE.cvt` | CVTE factory boot |
| `FAC_BOOT_AMLOGIC.cvt` | `Start Cvte AT` (the factory aging/test flow) |
| `FAC_BOOT_WB_CONFIG_SCHEME_NAME.txt` (`CVT_DEF_UPGRADE_WB_FILE_NAME`) | white-balance import |

Treat every one of these as a **write** operation, not a probe: the AT flow runs
`cvte_at_init_mac` and burns a random MAC into `factorydata` when the MAC is
empty. Do not put them on a stick as an experiment.

### 5.5 Why the USB port matters

`images\dtbo.img` declares the USB controller at `0xF9890000` as
`compatible = "snps,dwc3"` with `dr_mode = "otg"` and `usb-role-switch`, inside a
parent `compatible = "wing-usb,drd"` node with `support-drd` and
`init_mode = "host"`. So the SoC can be a USB device; the board decides whether
to wire that to a connector and whether to power up as host or peripheral. A
host-only USB-A port can read a stick but **can never appear in `adb devices`,
however the TV is booted** - that is the difference between section 2 and
section 4, and the reason section 4 exists at all.

### 5.6 The upgrade package format: known, and deliberately not synthesised

The CVTE upgrade check is a function at `0x10C58E70` in `sbl.img`. It is short
enough to read end to end, and it does this:

1. Open the file named by `full_upgrade_name` on the stick.
2. `malloc(0x14)`, then `fread(..., 0x16, ...)` - a **22-byte header**, read into
   a 20-byte buffer.
3. Load bytes `4..7` and `8..11` and byte-swap them, so both are **big-endian
   `u32`**. Bytes `4..7` become the variable it compares against the `hardware_version`
   environment value; bytes `8..11` are the software version.
4. `if (sw_version == current_sw_version)` -> `[CVTE] Upgrade Version Is Same! sw
   version = 0x%x!` and the upgrade is refused.
5. `if (strstr(filename, "config") || strstr(filename, "CONFIG"))` -> skip the
   hardware check; otherwise compare bytes `4..7` with `hardware_version`
   (`0x37a709d0` on this unit) and refuse with `flash_md5 0x%x is not equal to hw
   version 0x%x !`.
6. Hand the file to `master_loader_upgrade` for the actual writing, which can
   still fail with `... maybe config pkg dolby not compatible with base pkg or
   partition table is not same!`.

So the 22-byte header is understood and **the body after it is not**. The body is
parsed by the master loader, not by `sbl.img`, and no sample of this package
exists on this machine or anywhere public (section 8). A guessed body is a write
to the boot chain, and getting it wrong is the one failure that no image in
`images\` can repair without a console. **Do not build one from `images\`.**

The format used by the *sibling* board `TP.SK508.PB801` (Hi3751V350) is
documented publicly and is different: magic `LOADT`, a partition table at `0x40`
with `0x20`-byte big-endian entries, and per-partition `(size, crc32)` chunks.
`sbl.img` contains **no `LOADT` string at all**, so this unit does not use it.
Do not assume the two are interchangeable because the board names and the
`allupgrade_*` filename pattern match.

### 5.7 The practical restore path once the console is open

u-boot here has a `fastboot` command - the strings are `run as a fastboot usb or
udp device`, `fastboot udp error: %d`, `Fastboot USB not enabled`. The **udp**
transport is the interesting one, because it runs over the Ethernet port and
needs no USB device mode at all:

```text
fastboot udp          # on the TV, at the huanglong # prompt
fastboot devices      # on the PC, with serverip reachable
```

The environment already carries `ipaddr=192.168.1.10` and `serverip=192.168.1.1`.
Once `fastboot devices` answers, `scripts\device\flash-restore.ps1` works
unchanged - it already prefers fastboot and already refuses to claim a verified
write it could not read back (section 6).

If fastboot is refused, the fallback is `fatload` + `mmc write`, chunked because
`system.img` is 2 GB and will not fit in one load:

```text
usb start
setenv img system.img
setenv lba 0x19D000
fatload usb 0:1 ${loadaddr} ${img} 0x1000000 0x0      ; 64 MiB at offset 0
mmc write ${loadaddr} ${lba} 0x8000                    ; 64 MiB = 0x8000 sectors
```

then repeat with `0x1000000/0x2000000/...` offsets, adding the same `0x8000` to
`${lba}` each time. `printenv` and `bdinfo` give the real `${loadaddr}` before
the first write; do not guess it. `meta\partition_table.csv` has the start LBA
for all 52 partitions.

### 5.8 The one stick-only trigger that exists, and why it is a gamble

There is a second path to a recovery boot that needs no package and no console:
`cvte_pid_changed`. It is reachable from a FAT stick, and the file format is
plain text.

```text
0x10C59018  FAC_PID.cvt handler
    if (*(0xF8408AB4) == 0x5A5AA5A5) return -1     ; burn stage owns this
    0x10C8AF14("FAC_PID.cvt")                      ; find it on the stick
    read 100 bytes
    0x10C9786C -> atoi(buf)                        ; decimal text, nothing fancy
    if (idx - 1 > 99) return                       ; only 1..100 is accepted
    print "[CVTE] parse pid idx: %d !"
    0x10C99BE0(1, idx)
```

A second block near `0x10C86610` compares that number with the stored index and,
when they differ, runs `setenv("cvte_pid_changed", "1")` then `saveenv()`. The
boot chooser treats a non-zero `cvte_pid_changed` as boot type 1, i.e. recovery,
and the `write_recovery_bcb` path writes `recovery\n--wipe_data` into `misc`.

So a stick containing a file named `FAC_PID.cvt` with the text `2` would, on the
next cold boot, send the TV into a recovery that **wipes `/data` and reboots**,
with no menu and no confirmation.

**Why it is not the recommendation.** Three reasons, measured:

1. The wipe is silent. Recovery has no menu strings (section 0), so the remote
   cannot drive it and there is no confirmation step.
2. The same code sets `cvte_pid_index` to the value in the file. This unit has
   `pid_total=1`, so any index other than `1` is outside the range the env
   declares. The panel parameter lookup then has no matching entry, and nothing
   in the images says what it falls back to.
3. It only helps under one theory: that `/data` is what hangs the boot. That
   theory rests on `userdata` having `RECOVER=True`, which is also what an
   ordinary unclean shutdown looks like, so the evidence is weak.

It is listed because it is free and it is the only stick-only action that exists.
Treat it as a coin flip that costs the apps and settings.

**Revert:** the same file with the text `1` sets the index back and triggers one
more wipe. If the panel stops responding, only the UART console (§5.2) can put
`cvte_pid_index` back.

---

## 6. The limits, stated plainly

These are the reasons a step above can fail for a reason that is not your
mistake.

**Recovery needs `/system`.** The recovery ramdisk is 1.7 MB and contains no
recovery binary; its `init` execs `/system/bin/recovery` (`images\recovery.img`,
17 cpio entries). That is why `recovery-check.ps1` requires `/system` mounted `ro`
before it will call the unit "in recovery", and why a corrupt `/system` takes
recovery away with it. `flash-restore.ps1` refuses to `dd` `/system` over adb for
the same reason: recovery is running from it, so it is always mounted.

| Symptom | What it means | Door |
|---|---|---|
| `18D1:D001` never appears, logo stays | recovery never started: `/system` will not mount, or the boot chain is broken | 3, then 4 |
| recovery starts, `/system/bin/recovery` missing | `/system` mounted but its contents are damaged | 3 (fastboot), 4 |
| recovery starts, `e2fsck` says the same error twice | not a filesystem problem; the data is wrong | 3, 4 |
| no logo at all, no backlight | bootloader or `sbl` is gone | 4, then UART |

**A complete restore point, on disk only.** `images\` now holds all 56 manifest
rows, 7.29 GB, every hash matching. It was not complete for about a day: the five
largest files (`system` 2,097,152,000 B, `vendor` 775,946,240 B, `product`
419,430,400 B, `cdata` 314,572,800 B, `userdata` 3,442,475,008 B) were missing
from this machine until 2026-12-01 21:16, when they were copied back from a
Verbatim stick at `E:\images` and hashed against `meta\SHA256SUMS.txt` (see
section 7). Only the 51 small images are in git; the five big ones are gitignored
by size, so the stick is the only copy of them that survives this machine. Keep
it, or copy the five files somewhere else, before the next experiment.

**No fastboot read-back.** `fastboot flash` has no dump command, `fastboot boot`
is not available (`NO_FASTBOOT_VERSION`), so a fastboot write cannot be hashed
from fastboot itself. The script exits 3 and prints the recovery command instead
of claiming success.

**USB recovery is USB 2.0.** On the earlier board that had a device port, the
direct cable measured ~6.8 MB/s, Wi-Fi ~1.6 MB/s. `userdata` is 3.4 GB: about
8.5 minutes on the cable, about 36 minutes over Wi-Fi - and recovery does not
start a Wi-Fi stack. **This unit has no device port** (USB-A host sockets,
AGENTS.md section 2), so neither figure applies to it.

**UART is the only channel that shows the bootloader's own log.** The kernel
command line sets `console=ttyAMA0,115200`. Opening the case for that console is
outside this repo; there is no pinout evidence here, and the SoC-level USB burn
tool (HiSilicon's, not in this repo) is untested on this unit. If the boot chain
is dead and the stick does nothing, that is the remaining option.

---

## 7. State of the restore point

Re-run these before trusting any restore:

```powershell
powershell -File scripts\backup\verify.ps1
powershell -File scripts\device\flash-restore.ps1 -VerifyOnly
```

Last run, 2026-12-01 21:17, `flash-restore.ps1 -VerifyOnly`:

```
verified: 56   corrupt: 0   missing: 0   extra: 0
READY: every requested image matches its sealed size and hash.
```

`powershell -File scripts\backup\verify.ps1` agrees: `verified: 56   corrupt: 0
missing: 0`, exit 0. All three sources agree row by row (`meta\manifest_*.csv`,
`meta\SHA256SUMS.txt`, `meta\partition_table.csv`); the only deliberate gap is
that `partition_table.csv` has no rows for the four raw entries, because it
describes the 52 by-name partitions.

History, so nobody repeats it: on 2026-11-30 `images\` held 51 files (0.72 GB)
and `verify.ps1` exited 2 with five `MISSING`. The manifests still carried their
2026-11-27 hashes, so the dumps had been complete when they were taken. On
2026-12-01 a stick was found with all 56 images, the five were copied back and
hashed one by one (`system` 67 s to copy, `userdata` 107 s), and the set verified
again in full. The five are still gitignored: 7.29 GB does not belong in git.

**2026-12-04: the five are missing again.** `images\` holds 51 files (0.72 GB);
`verify.ps1` prints `verified: 51   corrupt: 0   missing: 5` and exits 2. Copy
them back from the stick before trusting this section.

Before flashing after any re-dump, prove the file first:

```powershell
powershell -File scripts\device\flash-restore.ps1 -VerifyOnly -Partition system
```

---

## 8. Evidence index

| Claim | File |
|---|---|
| Long-press recovery enabled, upgrade file names, console speed | `images\bootargs.img` (strings) |
| Fastboot refusals, USB upgrade flow, FAT driver | `images\sbl.img` (strings) |
| Recovery has no recovery binary, execs `/system/bin/recovery`, model `huanglong` | `images\recovery.img` |
| Recovery gadget IDs, `sys.usb.adb.disabled`, OTA version | `meta\getprop.txt` |
| `NO_FASTBOOT_VERSION`, `blkdevparts`, `hardware=huanglong` | `meta\cmdline.txt` |
| Sealed sizes and hashes | `meta\manifest_*.csv`, `meta\SHA256SUMS.txt` |
| By-name layout | `meta\partition_table.csv` |
| The HOME hang that makes a healthy TV look dead | `docs\BOOT-AUDIT.md`, `scripts\device\recover-boot.ps1` |
| Vendor upgrade UI strings ("may result in data clearance") | `apks\original\removed-20261128\system_priv-app_SystemUpgrade\SystemUpgrade.apk.bak` |
