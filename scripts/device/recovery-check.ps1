# recovery-check.ps1 - read and repair the TV from recovery, over USB only.
#
#   powershell -File scripts\device\recovery-check.ps1
#   powershell -File scripts\device\recovery-check.ps1 -Wait 300
#   powershell -File scripts\device\recovery-check.ps1 -Fix
#   powershell -File scripts\device\recovery-check.ps1 -Fix -IncludeData
#   powershell -File scripts\device\recovery-check.ps1 -Serial 18D1:D001
#
# NOT REACHABLE ON THIS UNIT (2026-12-01): the TV's USB sockets are USB-A host
# ports, so it can never enumerate as a USB device and 18D1:D001 cannot appear.
# docs\RECOVERY.md section 0 records the measurement. This script is kept as
# procedure for a board that has a device port; on this set the remaining doors
# are the FAT32 vendor upgrade stick and the UART console (RECOVERY.md 4/5).
#
# Why USB and not the network: in recovery a USB device port comes up as
# Google 18D1:D001 for adb and 18D1:4EE0 for fastboot, both taken from
# ro.recovery.usb.vid / adb.pid / fastboot.pid inside images\recovery.img.
# No DHCP, no Wi-Fi, no cable to a router. On a normal boot the vendor sets
# sys.usb.adb.disabled=1, so a cable into a hung TV enumerates nothing.
#
# Modes:
#   (default)          read-only: why the last boot died, and the ext4 state
#   -Fix               e2fsck -f -y on every ext4 partition that is NOT mounted
#   -Fix -IncludeData  also userdata, which holds every installed app
#
# -Fix is the only write mode. e2fsck repairs filesystem metadata in place and
# is safe to re-run, so there is nothing to undo for a successful run. The
# revert for a partition e2fsck cannot repair is the raw image:
#   dd if=images\<name>.img of=/dev/block/by-name/<name>
# with the hash in meta\SHA256SUMS.txt proving which image is which.
#   NOTE 2026-12-01 21:17: images\ holds all 56 rows of meta\manifest_*.csv,
#   7.29 GB, and verify.ps1 exits 0. The five big ones (system, vendor,
#   product, userdata, cdata) were copied back from E:\images and hashed
#   against meta\SHA256SUMS.txt; they stay gitignored by size, so the stick is
#   still the only second copy. A damaged partition can be reflashed from here
#   with flash-restore.ps1, subject to that script's own guards.
#
# Refuses -Fix unless /proc/cmdline names this board
# (androidboot.hardware=huanglong) and the TV really is in recovery: /system
# mounted read-only and userdata not mounted. Recovery is entered by holding
# the power button while the TV is plugged in (CVT_EN_RECOVERY_BY_LONGPRESS=1
# in images\bootargs.img), and it needs /system to mount, because this build
# keeps the recovery binary on /system rather than in the boot ramdisk.

param(
    [string]$Serial = '',
    [switch]$Fix,
    [switch]$IncludeData,
    [int]$Wait = 0
)

$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path   # repo root: scripts live in scripts\<group>\
$adbCandidates = @(
    (Join-Path $root '..\tools\platform-tools\adb.exe'),        # D:\Projects\tools, one level above the repo
    (Join-Path $root '..\tools\android-sdk\platform-tools\adb.exe')
)
$adb = $adbCandidates | Where-Object { Test-Path $_ } | Select-Object -First 1
if (-not $adb) { throw "adb not found (looked in: $($adbCandidates -join ', '))" }
$fastbootCandidates = @(
    (Join-Path $root '..\tools\platform-tools\fastboot.exe'),
    (Join-Path $root '..\tools\android-sdk\platform-tools\fastboot.exe')
)
$fastboot = $fastbootCandidates | Where-Object { Test-Path $_ } | Select-Object -First 1

function Sh {
    param([string]$Cmd)
    return (& $adb -s $Serial shell $Cmd 2>&1 | Out-String).TrimEnd()
}

function Find-Device {
    & $adb start-server 2>&1 | Out-Null
    $deadline = (Get-Date).AddSeconds($Wait)
    do {
        $found = $null
        foreach ($line in (& $adb devices)) {
            if ($line -match '^(\S+)\s+(device|recovery)$') {
                $found = $Matches[1]
                if ($Matches[1] -match '^18D1') { return $found }   # recovery gadget: prefer it
            }
        }
        if ($found) { return $found }
        if ($Wait -le 0) { break }
        Start-Sleep -Seconds 2
    } while ((Get-Date) -lt $deadline)
    return $null
}

# ---------------------------------------------------------------- connect ---
Write-Host '=== 1. find the TV on USB ==='
if (-not $Serial) { $Serial = Find-Device }

if (-not $Serial) {
    & $adb devices
    Write-Host ''
    Write-Host 'no adb device.' -ForegroundColor Yellow
    Write-Host 'On this unit that is expected: its USB sockets are USB-A host ports, so' -ForegroundColor Yellow
    Write-Host '18D1:D001 cannot appear however the TV is started (docs\RECOVERY.md section 0).' -ForegroundColor Yellow
    if ($fastboot -and (Test-Path $fastboot)) {
        $fb = (& $fastboot devices 2>&1 | Out-String).Trim()
        if ($fb) {
            Write-Host 'fastboot sees:' -ForegroundColor Cyan
            Write-Host $fb
            Write-Host ''
            Write-Host 'In fastboot the boot chain can be repaired from the sealed images:'
            Write-Host '  fastboot flash misc   images\misc.img'
            Write-Host '  fastboot flash boot   images\boot.img'
            Write-Host '  fastboot flash recovery images\recovery.img'
            Write-Host 'Nothing is flashed by this script. Reboot the TV (power-cycle) after choosing.'
        } else {
            Write-Host 'fastboot sees nothing either.'
            Write-Host 'On this unit 18D1:4EE0 cannot appear either: USB-A host ports, not a device port.'
            Write-Host 'docs\RECOVERY.md section 4 lists the doors that remain: a FAT32 stick with the'
            Write-Host 'vendor allupgrade_*.bin, or the UART console at ttyAMA0 115200 (section 5).'
        }
    }
    exit 2
}
Write-Host "serial: $Serial"

# mount output is "/dev/block/dm-0 on /system type ext4 (ro,seclabel,...)", so a
# partition is matched by its mount point, not by its by-name device: recovery
# can mount /system through dm-verity, and userdata always lands on /data.
$mountPoint = @{
    system = '/system'; vendor = '/vendor'; product = '/product'; odm = '/odm'
    cdata = '/cdata'; cache = '/cache'; metadata = '/metadata'; userdata = '/data'
}

function Test-Mounted {
    param([string]$Name)
    $mp = $mountPoint[$Name]
    if (-not $mp) { return $false }
    return ($script:mount -match [regex]::Escape(" on $mp type "))
}

# --------------------------------------------------------------- identity ---
Write-Host ''
Write-Host '=== 2. identity ==='
$cmdline = Sh 'cat /proc/cmdline'
Write-Host "cmdline: $cmdline"
if ($cmdline -notmatch 'androidboot\.hardware=huanglong') {
    Write-Host 'refusing: /proc/cmdline does not say hardware=huanglong, this is not the TV' -ForegroundColor Red
    exit 3
}

$bootmode = Sh 'getprop ro.bootmode'
$bootCompleted = Sh 'getprop sys.boot_completed'
$model = Sh 'getprop ro.product.model'
if (-not $model) { $model = Sh 'grep -m1 ^ro.product.model= /system/build.prop' }
Write-Host "model: $model"
Write-Host "ro.bootmode: $bootmode"
Write-Host "sys.boot_completed: $bootCompleted"
Write-Host "getenforce: $(Sh 'getenforce')"
Write-Host "uptime: $(Sh 'cat /proc/uptime')"

$script:mount = Sh 'mount'
$isRecovery = ($bootCompleted -eq '') -and ($script:mount -match ' on /system type ext4 \(ro') -and -not (Test-Mounted 'userdata')
Write-Host "in recovery: $isRecovery"

# ---------------------------------------------------------- last boot post ---
Write-Host ''
Write-Host '=== 3. why the last boot died ==='
Write-Host '--- /sys/fs/pstore'
Write-Host (Sh 'ls -l /sys/fs/pstore 2>/dev/null')
Write-Host '--- console-ramoops (tail 100)'
Write-Host (Sh 'cat /sys/fs/pstore/console-ramoops* 2>/dev/null | tail -100')
Write-Host '--- /proc/last_kmsg (tail 60)'
Write-Host (Sh 'cat /proc/last_kmsg 2>/dev/null | tail -60')
Write-Host '--- /cache/recovery/last_log (tail 80)'
Write-Host (Sh 'cat /cache/recovery/last_log 2>/dev/null | tail -80')
Write-Host '--- /data/system/dropbox (newest 10)'
Write-Host (Sh 'ls -l /data/system/dropbox 2>/dev/null | tail -10')

# ------------------------------------------------------------- ext4 state ---
Write-Host ''
Write-Host '=== 4. ext4 state ==='
$parts = @('system', 'vendor', 'product', 'odm', 'cdata', 'cache', 'metadata', 'userdata')
$devs = @{}
foreach ($p in $parts) {
    $d = Sh "readlink -f /dev/block/by-name/$p 2>/dev/null"
    if (-not $d -or $d -match 'No such|^$') { Write-Host "$p : no /dev/block/by-name entry"; continue }
    $devs[$p] = $d
    $mounted = Test-Mounted $p
    $state = Sh "dumpe2fs -h $d 2>/dev/null | grep -E 'Filesystem state|Last mount time|Last write time|Mount count|Filesystem features'"
    if (-not $state) { $state = Sh "tune2fs -l $d 2>/dev/null | grep -E 'Filesystem state|Last mount time|Last write time|Mount count'" }
    Write-Host "--- $p ($d)"
    Write-Host "    mounted: $mounted"
    if ($state) { $state -split "`n" | ForEach-Object { Write-Host "    $($_.Trim())" } }
    else { Write-Host '    (no dumpe2fs/tune2fs in this recovery)' }
}

# ---------------------------------------------------------------- repair ----
if ($Fix) {
    Write-Host ''
    Write-Host '=== 5. e2fsck ===' -ForegroundColor Cyan
    if (-not $isRecovery) {
        Write-Host 'refusing -Fix: not in recovery, or /system is mounted rw / userdata is mounted.' -ForegroundColor Red
        Write-Host 'Run e2fsck only from recovery. On a normal boot use scripts\device\recover-boot.ps1 instead.'
        exit 4
    }
    $fsck = Sh 'command -v e2fsck'
    if (-not $fsck) { $fsck = Sh 'test -x /sbin/e2fsck && echo /sbin/e2fsck' }
    if (-not $fsck) { throw 'e2fsck not found in this recovery' }
    Write-Host "e2fsck: $fsck"

    $targets = @('vendor', 'product', 'odm', 'cdata', 'cache', 'metadata')
    if ($IncludeData) { $targets += 'userdata' }

    foreach ($p in $targets) {
        if (-not $devs.ContainsKey($p)) { continue }
        $d = $devs[$p]
        if (Test-Mounted $p) {
            Write-Host "skip $p : mounted at $d" -ForegroundColor Yellow
            continue
        }
        Write-Host "--- fsck $p ($d)"
        Write-Host (Sh "$fsck -f -y $d 2>&1 | tail -25")
        Write-Host "    after: $(Sh "dumpe2fs -h $d 2>/dev/null | grep -m1 'Filesystem state'")"
    }

    if ($devs.ContainsKey('system')) {
        Write-Host '--- system'
        Write-Host '    not fsck-ed: recovery runs from /system on this build, so it is mounted'
        Write-Host '    and cannot be checked from inside the running recovery.'
        if (-not (Test-Path (Join-Path $root 'images\system.img'))) {
            Write-Host '    images\system.img is NOT on this machine, so it cannot be reflashed here.' -ForegroundColor Yellow
        }
    }
    if (-not $IncludeData) {
        Write-Host ''
        Write-Host 'userdata was not touched. Add -IncludeData to check it too (it holds every'
        Write-Host 'installed app; e2fsck fixes metadata, but a damaged /data can still lose files).'
    }
}

Write-Host ''
Write-Host 'done.'
