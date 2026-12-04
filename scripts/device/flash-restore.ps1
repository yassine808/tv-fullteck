# flash-restore.ps1 - write one sealed partition image back to the TV over USB.
#
#   powershell -File scripts\device\flash-restore.ps1 -List
#   powershell -File scripts\device\flash-restore.ps1 -VerifyOnly
#   powershell -File scripts\device\flash-restore.ps1 -VerifyOnly -Partition system
#   powershell -File scripts\device\flash-restore.ps1 -Partition boot -FromImages
#   powershell -File scripts\device\flash-restore.ps1 -Partition boot -Image D:\dump\boot.img
#   powershell -File scripts\device\flash-restore.ps1 -Partition boot -Image backups\pre-flash\boot-20261201-101500.img -AllowUnsealed -NoBackup
#
# DANGER: writing the wrong image to the wrong partition bricks the TV. This
# script refuses unless the local file size is exactly the manifest size and its
# SHA-256 matches both meta\manifest_*.csv and meta\SHA256SUMS.txt. It also
# refuses when the two manifests or meta\partition_table.csv disagree.
#
# Transport is picked, never guessed:
#   1. fastboot, only when `fastboot devices` lists a device at USB 18D1:4EE0 (the
#      recovery fastboot gadget) and `fastboot getvar product` names this board;
#   2. otherwise adb, only when the TV is really in recovery: /proc/cmdline says
#      hardware=huanglong, sys.boot_completed is empty, /system is mounted ro and
#      /data is not mounted;
#   3. otherwise it prints what both tools see and exits 2.
# A cable into a normally-booted TV gives no adb: the vendor sets
# sys.usb.adb.disabled=1 (meta\getprop.txt), so recovery is the USB door.
# On this unit the USB sockets are USB-A host ports, so neither USB door can
# appear (docs\RECOVERY.md section 0); -List, -VerifyOnly and the sealed-image
# checks are the parts that still apply here.
#
# Verification limits, stated so nobody reads a green line into a fastboot write:
#   adb    : dd, sync, then sha256sum of the partition node (by-name, or the
#            manifest's /dev/block/mmcblk0pNN when by-name is absent) is compared
#            with the manifest. That is a full read-back and it is required.
#   fastboot: `fastboot flash` has no read-back command. `fastboot boot` is not
#            available on this unit (meta\cmdline.txt says
#            fastboot_version=NO_FASTBOOT_VERSION, and sbl.img contains
#            "Fastboot USB not enabled"), so the script cannot boot a recovery
#            ramdisk to hash the result. It looks for recovery adb after the
#            flash; if adb is absent it exits 3 (WRITTEN, NOT VERIFIED) and
#            prints the exact command to run once recovery is up. Exit 0 means
#            a hash was read back and matched, on either transport.
#
# Revert: over adb the current bytes are dumped to backups\pre-flash\ (already
# gitignored) before the write, hashed, compared with the device's own hash, and
# the exact restore command for that dump is printed. Fastboot cannot read a
# partition, so no pre-flash copy exists on that path and the script says so
# instead of inventing one. -NoBackup skips the dump and prints that no revert
# copy exists.
#
# Class B partitions (system, vendor, product, odm, cdata, userdata) are refused
# over adb unless the TV is in recovery and the partition is not mounted. On
# this build recovery itself runs from /system, so /system is always mounted in
# recovery: it cannot be dd-ed from there. Use fastboot or the vendor USB
# upgrade for /system (docs\RECOVERY.md).
#
# Exit codes: 0 verified, 1 refused, 2 transport/verify failure, 3 written but
# not verified.

param(
    [string]$Partition = '',
    [string]$Image = '',
    [switch]$FromImages,
    [switch]$VerifyOnly,
    [switch]$List,
    [switch]$AllowUnsealed,
    [switch]$NoBackup,
    [string]$Serial = '',
    [int]$Wait = 15
)

$ErrorActionPreference = 'Stop'
$root     = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path   # repo root: scripts live in scripts\<group>\
$adbCandidates = @(
    (Join-Path $root '..\tools\platform-tools\adb.exe'),        # D:\Projects\tools, one level above the repo
    (Join-Path $root '..\tools\android-sdk\platform-tools\adb.exe')
)
$adb = $adbCandidates | Where-Object { Test-Path $_ } | Select-Object -First 1
$fastbootCandidates = @(
    (Join-Path $root '..\tools\platform-tools\fastboot.exe'),
    (Join-Path $root '..\tools\android-sdk\platform-tools\fastboot.exe')
)
$fastboot = $fastbootCandidates | Where-Object { Test-Path $_ } | Select-Object -First 1
$metaDir  = Join-Path $root 'meta'
$imgDir   = Join-Path $root 'images'
$classB   = @('system', 'vendor', 'product', 'odm', 'cdata', 'userdata')
$mountPoint = @{
    system = '/system'; vendor = '/vendor'; product = '/product'; odm = '/odm'
    cdata = '/cdata'; cache = '/cache'; metadata = '/metadata'; userdata = '/data'
}

if (-not $adb) { throw "adb not found (looked in: $($adbCandidates -join ', '))" }

$script:logPath = $null
$script:manifests = @()
$script:sums = @{}
$script:table = @{}

# ---------------------------------------------------------------- output ----
function Say {
    param([string]$Message = '', [string]$Color = 'Gray')
    Write-Host $Message -ForegroundColor $Color
    if ($script:logPath) { Add-Content -Path $script:logPath -Value $Message }
}

function Fail {
    param([string]$Message)
    Say "REFUSED: $Message" 'Red'
    if ($script:logPath) { Say "log: $script:logPath" }
    exit 1
}

function Start-Log {
    param([string]$Tag)
    $dir = Join-Path $root 'logs'
    if (-not (Test-Path $dir)) { New-Item -ItemType Directory -Path $dir | Out-Null }
    $safe = ($Tag -replace '[^A-Za-z0-9_.-]', '_')
    $script:logPath = Join-Path $dir ("flash-restore_{0}_{1}.log" -f $safe, (Get-Date -Format 'yyyyMMdd_HHmmss'))
    Add-Content -Path $script:logPath -Value ("# flash-restore.ps1 {0}" -f (Get-Date -Format 's'))
}

# ------------------------------------------------------------- manifests ----
function Read-Manifests {
    $rows = New-Object System.Collections.Generic.List[object]
    $files = @(Get-ChildItem -Path $metaDir -Filter 'manifest_*.csv' -File -ErrorAction SilentlyContinue)
    if (-not $files.Count) { Fail "no meta\manifest_*.csv found under $metaDir" }

    foreach ($f in $files) {
        $csv = @(Import-Csv -Path $f.FullName)
        if (-not $csv.Count) { Fail "manifest has no rows: $($f.Name)" }
        foreach ($r in $csv) {
            $name = "$($r.partition)".Trim()
            if (-not $name) { Fail "manifest row without a partition name: $($f.Name)" }
            $bytes = [int64]0
            if (-not [int64]::TryParse("$($r.bytes)", [ref]$bytes)) {
                Fail "manifest has a non-numeric size for $name in $($f.Name): '$($r.bytes)'"
            }
            $sha = "$($r.sha256)".Trim().ToLower()
            if ($sha -notmatch '^[0-9a-f]{64}$') {
                Fail "manifest has no usable sha256 for $name in $($f.Name): '$($r.sha256)'"
            }
            $node = "$($r.node)".Trim()
            $idx = 900
            if ($node -match 'p(\d+)$') { $idx = [int]$Matches[1] }
            $rows.Add([pscustomobject]@{
                Partition = $name
                Node      = $node
                Bytes     = $bytes
                Sha       = $sha
                Manifest  = $f.Name
                Index     = $idx
            })
        }
    }
    return $rows
}

function Read-Sums {
    $path = Join-Path $metaDir 'SHA256SUMS.txt'
    if (-not (Test-Path $path)) { Fail "meta\SHA256SUMS.txt is missing" }
    $map = @{}
    foreach ($line in Get-Content -Path $path) {
        if ($line -match '^\s*([0-9a-fA-F]{64})\s+\*?(\S+)\s*$') {
            $map[$Matches[2]] = $Matches[1].ToLower()
        }
    }
    if (-not $map.Count) { Fail "meta\SHA256SUMS.txt has no usable hash lines" }
    return $map
}

function Read-Table {
    $path = Join-Path $metaDir 'partition_table.csv'
    $map = @{}
    if (-not (Test-Path $path)) { return $map }
    foreach ($r in @(Import-Csv -Path $path)) {
        $name = "$($r.partition)".Trim()
        if (-not $name) { continue }
        $bytes = [int64]0
        if (-not [int64]::TryParse("$($r.bytes)", [ref]$bytes)) { continue }
        $map[$name] = [pscustomobject]@{
            Bytes = $bytes
            Sha   = "$($r.sha256)".Trim().ToLower()
        }
    }
    return $map
}

function Get-PartitionRecord {
    param([string]$Name)
    $hits = @($script:manifests | Where-Object { $_.Partition -ieq $Name })
    if (-not $hits.Count) {
        Fail "unknown partition '$Name'. Run -List to see the 52 by-name partitions and 4 raw entries."
    }
    $first = $hits[0]
    foreach ($h in $hits) {
        if ($h.Bytes -ne $first.Bytes -or $h.Sha -ne $first.Sha) {
            Fail "manifests disagree about '$Name': $($first.Manifest) says $($first.Bytes) bytes / $($first.Sha.Substring(0,16))..., $($h.Manifest) says $($h.Bytes) bytes / $($h.Sha.Substring(0,16))..."
        }
    }
    return $first
}

function Assert-Sealed {
    param([object]$Rec)
    $file = "$($Rec.Partition).img"
    if (-not $script:sums.ContainsKey($file)) {
        Fail "meta\SHA256SUMS.txt has no entry for $file"
    }
    if ($script:sums[$file] -ne $Rec.Sha) {
        Fail ("manifests and SHA256SUMS.txt disagree for {0}: manifest {1}..., sums {2}..." -f `
            $Rec.Partition, $Rec.Sha.Substring(0, 16), $script:sums[$file].Substring(0, 16))
    }
    if ($script:table.ContainsKey($Rec.Partition)) {
        $t = $script:table[$Rec.Partition]
        if ($t.Bytes -ne $Rec.Bytes) {
            Fail ("meta\partition_table.csv disagrees on size for {0}: {1} vs {2}" -f `
                $Rec.Partition, $t.Bytes, $Rec.Bytes)
        }
        if ($t.Sha -and $t.Sha -ne $Rec.Sha) {
            Fail ("meta\partition_table.csv disagrees on sha256 for {0}: {1}... vs {2}..." -f `
                $Rec.Partition, $t.Sha.Substring(0, 16), $Rec.Sha.Substring(0, 16))
        }
    }
}

function Get-ManifestIssues {
    $issues = New-Object System.Collections.Generic.List[string]
    foreach ($r in $script:manifests) {
        $file = "$($r.Partition).img"
        if (-not $script:sums.ContainsKey($file)) {
            $issues.Add("SHA256SUMS.txt has no entry for $file (manifest $($r.Manifest))")
        } elseif ($script:sums[$file] -ne $r.Sha) {
            $issues.Add("sha256 differs for $($r.Partition): manifest $($r.Manifest) vs SHA256SUMS.txt")
        }
        if ($script:table.ContainsKey($r.Partition)) {
            $t = $script:table[$r.Partition]
            if ($t.Bytes -ne $r.Bytes) { $issues.Add("size differs for $($r.Partition): manifest vs partition_table.csv") }
            if ($t.Sha -and $t.Sha -ne $r.Sha) { $issues.Add("sha256 differs for $($r.Partition): manifest vs partition_table.csv") }
        }
    }
    foreach ($name in $script:table.Keys) {
        if (-not ($script:manifests | Where-Object { $_.Partition -ieq $name })) {
            $issues.Add("partition_table.csv has $name but no manifest does")
        }
    }
    return $issues
}

# --------------------------------------------------------------- listing ----
function Show-List {
    $issues = @(Get-ManifestIssues)
    Say 'partition          node        bytes          image' 'Cyan'
    Say '-----------------  ----------  -------------  -----------------------------' 'DarkGray'

    $sorted = @($script:manifests | Sort-Object Index, Partition)
    foreach ($r in $sorted) {
        $path = Join-Path $imgDir "$($r.Partition).img"
        $state = 'ok'
        $color = 'Gray'
        if (-not $r.Node) {
            $state = 'raw device (not a by-name partition; not flashable here)'
            $color = 'DarkGray'
        } elseif (-not (Test-Path $path)) {
            $state = 'MISSING - supply it'
            $color = 'Yellow'
        } else {
            $len = (Get-Item $path).Length
            if ($len -ne $r.Bytes) {
                $state = "SIZE $len, expected $($r.Bytes)"
                $color = 'Red'
            }
        }
        if ($classB -contains $r.Partition -and $r.Node) { $state = "$state  [B]" }
        Say ("{0,-17}  {1,-10}  {2,13}  {3}" -f $r.Partition, $r.Node, $r.Bytes.ToString('N0'), $state) $color
    }

    Say ''
    $byName = @($script:manifests | Where-Object { $_.Node }).Count
    $onDisk = @($script:manifests | Where-Object {
        Test-Path (Join-Path $imgDir "$($_.Partition).img")
    }).Count
    $missing = @($script:manifests | Where-Object {
        -not (Test-Path (Join-Path $imgDir "$($_.Partition).img"))
    }).Count
    Say ("by-name partitions: {0}   raw entries: {1}   images on disk: {2}/{3}   missing: {4}" -f `
        $byName, ($script:manifests.Count - $byName), $onDisk, $script:manifests.Count, $missing)

    $extra = @()
    foreach ($f in @(Get-ChildItem -Path $imgDir -Filter '*.img' -File -ErrorAction SilentlyContinue)) {
        $known = @($script:manifests | Where-Object { "$($_.Partition).img" -ieq $f.Name })
        if (-not $known.Count) { $extra += $f }
    }
    if ($extra.Count) {
        Say ''
        Say 'images on disk that no manifest lists (not sealed, never flash them without a hash):' 'Yellow'
        foreach ($e in $extra) { Say ("  {0}  {1} bytes" -f $e.Name, $e.Length) 'Yellow' }
    }

    if ($issues.Count) {
        Say ''
        Say 'manifest inconsistencies:' 'Red'
        foreach ($i in $issues) { Say "  $i" 'Red' }
    } else {
        Say ''
        Say 'manifests, SHA256SUMS.txt and partition_table.csv agree on every row they share.' 'Green'
    }
    Say ''
    Say 'Run -VerifyOnly to hash the images on disk. [B] = Class B, restore from recovery only.'
}

# ---------------------------------------------------------------- verify ----
function Invoke-VerifyOnly {
    $targets = @()
    if ($Partition) {
        $targets = @(Get-PartitionRecord $Partition)
    } else {
        $targets = @($script:manifests | Sort-Object Index, Partition)
    }

    $ok = 0; $bad = 0; $missing = 0
    Say '== local images vs meta\manifest_*.csv and meta\SHA256SUMS.txt ==' 'Cyan'
    foreach ($r in $targets) {
        Assert-Sealed $r
        $path = Join-Path $imgDir "$($r.Partition).img"
        if (-not (Test-Path $path)) {
            Say ("MISSING  {0,-20} {1,13} bytes  no image on this machine" -f $r.Partition, $r.Bytes.ToString('N0')) 'Yellow'
            $missing++
            continue
        }
        $len = (Get-Item $path).Length
        if ($len -ne $r.Bytes) {
            Say ("SIZE     {0,-20} disk {1} bytes, manifest {2}" -f $r.Partition, $len, $r.Bytes) 'Red'
            $bad++
            continue
        }
        $h = $null
        try {
            $h = (Get-FileHash -Path $path -Algorithm SHA256).Hash.ToLower()
        } catch {
            # Another process may be replacing or writing this image right now
            # (a re-dump, or import-images.ps1 copying it back from the USB
            # stick). Say so instead of dying on a raw Get-FileHash error.
            Say ("UNREADABLE {0,-20} {1}" -f $r.Partition, $_.Exception.Message) 'Red'
            $bad++
            continue
        }
        if ($h -ne $r.Sha) {
            Say ("CORRUPT  {0,-20} disk {1}..., manifest {2}..." -f $r.Partition, $h.Substring(0, 16), $r.Sha.Substring(0, 16)) 'Red'
            $bad++
            continue
        }
        $ok++
    }

    $extra = 0
    if (-not $Partition) {
        $extraList = @(Get-ChildItem -Path $imgDir -Filter '*.img' -File -ErrorAction SilentlyContinue | Where-Object {
            $f = $_; -not ($script:manifests | Where-Object { "$($_.Partition).img" -ieq $f.Name })
        })
        foreach ($e in $extraList) {
            Say ("EXTRA    {0,-20} not in any manifest" -f $e.Name) 'Yellow'
            $extra++
        }
    }

    Say ''
    Say ("verified: {0}   corrupt: {1}   missing: {2}   extra: {3}" -f $ok, $bad, $missing, $extra)
    $issues = @(Get-ManifestIssues)
    if ($issues.Count) {
        Say 'manifest inconsistencies:' 'Red'
        foreach ($i in $issues) { Say "  $i" 'Red' }
    }
    if ($bad -or $missing -or $issues.Count) {
        Say 'NOT READY: fix the rows above before trusting a restore.' 'Red'
        exit 2
    }
    Say 'READY: every requested image matches its sealed size and hash.' 'Green'
    exit 0
}

# ------------------------------------------------------------- transports ----
function Get-AdbDevices {
    $ErrorActionPreference = 'Continue'   # adb writes warnings to stderr; Stop would abort on them
    & $adb start-server 2>&1 | Out-Null
    $raw = (& $adb devices 2>&1 | Out-String)
    $list = @()
    foreach ($line in ($raw -split "`r?`n")) {
        if ($line -match '^\s*(\S+)\s+(device|recovery)\s*$') {
            $list += [pscustomobject]@{ Serial = $Matches[1]; State = $Matches[2] }
        }
    }
    return $list
}

function Get-FastbootRaw {
    $ErrorActionPreference = 'Continue'   # fastboot writes warnings to stderr; Stop would abort on them
    if (-not $fastboot -or -not (Test-Path $fastboot)) { return @() }
    $raw = (& $fastboot devices -l 2>&1 | Out-String)
    $lines = @()
    foreach ($line in ($raw -split "`r?`n")) {
        if ($line -match '^\s*(\S+)\s+fastboot(\s|$)') {
            $lines += [pscustomobject]@{ Serial = $Matches[1]; Line = $line }
        }
    }
    return $lines
}

function Test-UsbPresent {
    param([string]$VidPid)   # "18D1:4EE0"
    $cmd = Get-Command Get-PnpDevice -ErrorAction SilentlyContinue
    if (-not $cmd) { return $null }
    $vid = $VidPid.Substring(0, 4)
    $pid4 = $VidPid.Substring(5, 4)
    try {
        $hit = @(Get-PnpDevice -PresentOnly -ErrorAction Stop | Where-Object {
            $_.InstanceId -match ("VID_{0}&PID_{1}" -f $vid, $pid4)
        })
        return ($hit.Count -gt 0)
    } catch {
        return $null
    }
}

function Get-FastbootTarget {
    $raw = @(Get-FastbootRaw)
    if (-not $raw.Count) { return $null }

    $pnp = Test-UsbPresent '18D1:4EE0'
    if ($Serial -and $Serial -match '^18D1:4EE0$') {
        if ($pnp -eq $false) { Fail 'Windows does not see USB 18D1:4EE0, although you passed it as -Serial.' }
        if ($raw.Count -eq 1) { return $raw[0].Serial }
        return $null
    }
    if ($Serial) {
        $exact = @($raw | Where-Object { $_.Serial -eq $Serial })
        if ($exact.Count -eq 1) { return $exact[0].Serial }
    }
    if ($pnp -eq $true) {
        if ($raw.Count -eq 1) { return $raw[0].Serial }
        Fail "multiple fastboot devices and 18D1:4EE0 does not identify which one; pass -Serial with the right serial."
    }
    foreach ($r in $raw) {
        if ($r.Serial -match '18D1:4EE0' -or $r.Line -match '18D1:4EE0') { return $r.Serial }
    }
    return $null
}

function Get-AdbTarget {
    $list = @(Get-AdbDevices)
    if (-not $list.Count) { return $null }
    if ($Serial) {
        $exact = @($list | Where-Object { $_.Serial -eq $Serial })
        if ($exact.Count -eq 1) { return $exact[0].Serial }
        if ($Serial -match '^18D1:D001$') {
            $recovery = @($list | Where-Object { $_.Serial -match '^18D1' })
            if ($recovery.Count -eq 1) { return $recovery[0].Serial }
        }
        return $null
    }
    $recovery = @($list | Where-Object { $_.Serial -match '^18D1' })
    if ($recovery.Count -eq 1) { return $recovery[0].Serial }
    if ($recovery.Count -gt 1) {
        Fail "several 18D1 adb devices are attached; pass -Serial with the TV's serial: $($recovery.Serial -join ', ')"
    }
    # Anything else (a phone, an emulator, the TV over Wi-Fi) is not a write
    # transport. Returning null lets the caller report "no TV on USB" instead of
    # refusing with a message about the wrong device.
    return $null
}

function Adb-Sh {
    param([string]$SerialArg, [string]$Command)
    $ErrorActionPreference = 'Continue'   # adb writes warnings to stderr; Stop would abort on them
    $out = & $adb -s $SerialArg shell $Command 2>&1
    return (($out | Out-String).TrimEnd())
}

function Get-RecoveryState {
    param([string]$SerialArg)
    $cmdline = Adb-Sh $SerialArg 'cat /proc/cmdline'
    if ($cmdline -notmatch 'androidboot\.hardware=huanglong') {
        Fail "adb device $SerialArg is not this TV: /proc/cmdline does not say androidboot.hardware=huanglong."
    }
    $bootCompleted = (Adb-Sh $SerialArg 'getprop sys.boot_completed').Trim()
    $bootmode = (Adb-Sh $SerialArg 'getprop ro.bootmode').Trim()
    # `mount` prints "dev on /system type ext4 (ro,...)", which is what the
    # mount-point test below expects. /proc/mounts uses a different layout.
    $mounts = Adb-Sh $SerialArg 'mount'
    $isRecovery = ($bootCompleted -eq '') -and
                  ($mounts -match ' on /system type ext4 \(ro') -and
                  ($mounts -notmatch ' on /data type ')
    return [pscustomobject]@{
        Serial        = $SerialArg
        Cmdline       = $cmdline
        BootCompleted = $bootCompleted
        Bootmode      = $bootmode
        Mounts        = $mounts
        IsRecovery    = $isRecovery
    }
}

function Test-Mounted {
    param([string]$Name, [string]$MountText)
    $mp = $mountPoint[$Name]
    if (-not $mp) { return $false }
    return ($MountText -match [regex]::Escape(" on $mp type "))
}

function Get-DeviceBytes {
    param([string]$SerialArg, [string]$Name, [string]$ManifestNode = '')
    # Recovery normally has /dev/block/by-name symlinks (restore.ps1 depends on
    # them). If this recovery lacks the directory, fall back to the raw node the
    # manifest recorded (mmcblk0p42 etc.) rather than refusing a recoverable TV.
    $path = "/dev/block/by-name/$Name"
    $probe = (Adb-Sh $SerialArg "readlink -f $path").Trim()
    if (-not $probe -or $probe -match 'No such|^$' -or $probe -eq $path) {
        if (-not $ManifestNode) {
            Fail "no /dev/block/by-name/$Name on the device and the manifest has no node for it"
        }
        $path = "/dev/block/$ManifestNode"
        $probe = (Adb-Sh $SerialArg "readlink -f $path").Trim()
        if (-not $probe -or $probe -match 'No such|^$') {
            Fail "neither /dev/block/by-name/$Name nor $path exists on the device"
        }
        Say "no by-name entry for $Name; using $path from the manifest" 'Yellow'
    }
    $node = $probe
    $sectors = (Adb-Sh $SerialArg "cat /sys/class/block/$(Split-Path $node -Leaf)/size").Trim()
    $n = [int64]0
    if (-not [int64]::TryParse($sectors, [ref]$n)) {
        Fail "could not read /sys/class/block/$(Split-Path $node -Leaf)/size on the device (got '$sectors')"
    }
    return [pscustomobject]@{ Node = $node; Path = $path; Bytes = ($n * 512) }
}

function Get-FastbootBytes {
    param([string]$SerialArg, [string]$Name)
    $ErrorActionPreference = 'Continue'   # fastboot writes warnings to stderr; Stop would abort on them
    $out = (& $fastboot -s $SerialArg "getvar:partition-size:$Name" 2>&1 | Out-String)
    if ($out -match '(?im)partition-size(?::[^:\r\n]+)?:\s*(0x[0-9a-fA-F]+|\d+)') {
        $v = $Matches[1]
        if ($v -match '^0x') { return [Convert]::ToInt64($v.Substring(2), 16) }
        return [int64]$v
    }
    return $null
}

function Assert-FastbootBoard {
    param([string]$SerialArg)
    $ErrorActionPreference = 'Continue'   # fastboot writes warnings to stderr; Stop would abort on them
    $out = (& $fastboot -s $SerialArg 'getvar:product' 2>&1 | Out-String)
    if ($out -notmatch '(?im)^\s*product:\s*(\S+)') {
        Fail "fastboot getvar:product returned no product; refusing to flash a device that does not identify itself. Output: $($out.Trim())"
    }
    $product = $Matches[1]
    if ($product -notmatch 'huanglong|hi3751|tv[-_]?e6w|cvte|smart_tv') {
        Fail "fastboot product is '$product', which is not this TV (expected huanglong / hi3751 / TV-E6W)."
    }
    return $product
}

# --------------------------------------------------------------- transfer ----
function Save-Partition {
    param([string]$SerialArg, [string]$Name, [int64]$Bytes, [string]$DevPath = '')

    if (-not $DevPath) { $DevPath = "/dev/block/by-name/$Name" }

    $dir = Join-Path $root 'backups\pre-flash'
    if (-not (Test-Path $dir)) { New-Item -ItemType Directory -Path $dir -Force | Out-Null }
    $out = Join-Path $dir ("{0}-{1}.img" -f $Name, (Get-Date -Format 'yyyyMMdd-HHmmss'))

    try {
        $drive = [IO.Path]::GetPathRoot($out).Substring(0, 1)
        $free = (Get-PSDrive -Name $drive -ErrorAction Stop).Free
        if ($free -lt ($Bytes + 64MB)) {
            Fail ("not enough free space on {0}: for a {1} byte revert copy plus 64 MB. Free: {2} bytes. Use -NoBackup to write without a revert copy." -f `
                $drive, $Bytes, $free)
        }
    } catch {
        Say "could not confirm free space before the pre-flash dump; continuing." 'Yellow'
    }

    Say "saving the current $Name to $out" 'Cyan'
    $psi = New-Object System.Diagnostics.ProcessStartInfo
    $psi.FileName               = $adb
    $psi.Arguments              = "-s $SerialArg exec-out dd if=$DevPath bs=4M"
    $psi.UseShellExecute        = $false
    $psi.RedirectStandardInput  = $false
    $psi.RedirectStandardOutput = $true
    $psi.RedirectStandardError  = $true
    $psi.CreateNoWindow         = $true

    $p = [System.Diagnostics.Process]::Start($psi)
    $errTask = $p.StandardError.ReadToEndAsync()
    $fs = [System.IO.File]::Create($out)
    $copyErr = $null
    try {
        $p.StandardOutput.BaseStream.CopyTo($fs)
    } catch {
        $copyErr = $_
    } finally {
        $fs.Close()
    }
    $p.WaitForExit()

    if ($p.ExitCode -ne 0 -or $copyErr) {
        Remove-Item -Path $out -Force -ErrorAction SilentlyContinue
        Fail ("pre-flash dump failed (dd exit {0}): {1}. Nothing was written to the TV." -f $p.ExitCode, $errTask.Result.Trim())
    }
    $len = (Get-Item $out).Length
    if ($len -ne $Bytes) {
        Remove-Item -Path $out -Force -ErrorAction SilentlyContinue
        Fail "pre-flash dump is $len bytes, expected $Bytes; deleted it rather than keep a bad revert copy."
    }

    $hash = (Get-FileHash -Path $out -Algorithm SHA256).Hash.ToLower()
    $devHash = Get-DeviceHash $SerialArg $Name $DevPath
    if (-not $devHash) {
        Remove-Item -Path $out -Force -ErrorAction SilentlyContinue
        Fail "could not hash the partition on the device to check the pre-flash dump; deleted it. Use -NoBackup to write without a revert copy."
    }
    if ($devHash -ne $hash) {
        Remove-Item -Path $out -Force -ErrorAction SilentlyContinue
        Fail "pre-flash dump does not match the device hash (file $hash, device $devHash); deleted it. Nothing was written to the TV."
    }
    Set-Content -Path "$out.sha256" -Value "$hash  $([IO.Path]::GetFileName($out))" -Encoding ASCII
    Say "pre-flash copy verified: $hash" 'Green'
    return [pscustomobject]@{ Path = $out; Hash = $hash; Bytes = $len }
}

function Get-DeviceHash {
    param([string]$SerialArg, [string]$Name, [string]$DevPath = '')
    if (-not $DevPath) { $DevPath = "/dev/block/by-name/$Name" }
    $raw = Adb-Sh $SerialArg "sha256sum $DevPath"
    if (-not $raw -or $raw -match 'not found|inaccessible|No such') {
        $raw = Adb-Sh $SerialArg "toybox sha256sum $DevPath"
    }
    if (-not $raw -or $raw -match 'not found|inaccessible|No such') { return $null }
    $parts = @($raw -split '\s+' | Where-Object { $_ })
    if ($parts.Count -lt 1) { return $null }
    $h = $parts[0].ToLower()
    if ($h -notmatch '^[0-9a-f]{64}$') { return $null }
    return $h
}

function Write-AdbImage {
    param([string]$SerialArg, [string]$Name, [string]$Path, [string]$DevPath = '')
    Say "writing $Name with dd over adb..." 'Cyan'
    $sw = [System.Diagnostics.Stopwatch]::StartNew()
    if (-not $DevPath) { $DevPath = "/dev/block/by-name/$Name" }

    $psi = New-Object System.Diagnostics.ProcessStartInfo
    $psi.FileName               = $adb
    $psi.Arguments              = "-s $SerialArg shell `"dd of=$DevPath bs=4M`""
    $psi.UseShellExecute        = $false
    $psi.RedirectStandardInput  = $true
    $psi.RedirectStandardOutput = $true
    $psi.RedirectStandardError  = $true
    $psi.CreateNoWindow         = $true

    $p = [System.Diagnostics.Process]::Start($psi)
    # Drain both pipes while copying: adb and dd can otherwise block on a full
    # stderr buffer and deadlock the write (the same failure mode restore.ps1 hit).
    $outTask = $p.StandardOutput.ReadToEndAsync()
    $errTask = $p.StandardError.ReadToEndAsync()
    $fs = [System.IO.File]::OpenRead((Resolve-Path $Path).Path)
    $pipeErr = $null
    try {
        $fs.CopyTo($p.StandardInput.BaseStream)
    } catch {
        # dd can exit before reading the whole image (bad node, write error).
        # Without this catch the raw IOException escapes the exit-code check and
        # the partition is left half-written with no warning.
        $pipeErr = $_
    } finally {
        $fs.Close()
        try { $p.StandardInput.Close() } catch { }
    }
    $p.WaitForExit()
    $sw.Stop()

    $ddErr = $errTask.Result
    if ($p.ExitCode -ne 0 -or $pipeErr) {
        Say ("dd failed (exit {0}): {1}" -f $p.ExitCode, $ddErr.Trim()) 'Red'
        Say 'the partition may now be partially written; re-run the same command.' 'Red'
        exit 2
    }
    Say ("written in {0:N1}s" -f $sw.Elapsed.TotalSeconds) 'Green'
    Adb-Sh $SerialArg 'sync' | Out-Null
}

function Write-FastbootImage {
    param([string]$SerialArg, [string]$Name, [string]$Path)
    $ErrorActionPreference = 'Continue'   # fastboot writes progress to stderr; Stop would abort on it
    Say "flash $Name with fastboot..." 'Cyan'
    $sw = [System.Diagnostics.Stopwatch]::StartNew()
    $out = (& $fastboot -s $SerialArg flash $Name $Path 2>&1 | Out-String)
    $sw.Stop()
    Say $out.Trim()
    if ($LASTEXITCODE -ne 0 -or $out -match '(?im)^\s*FAILED' -or $out -match '(?i)error:') {
        Say 'fastboot flash failed; the partition may be partially written. Re-run the same command.' 'Red'
        exit 2
    }
    Say ("flashed in {0:N1}s" -f $sw.Elapsed.TotalSeconds) 'Green'
}

# ------------------------------------------------------------------ revert ----
function Show-Revert {
    param([object]$Rec, [object]$Dump, [string]$Transport, [string]$FbSerial)

    Say ''
    Say 'REVERT (exact):' 'Cyan'
    if ($Dump) {
        Say ("  powershell -File scripts\device\flash-restore.ps1 -Partition {0} -Image `"{1}`" -AllowUnsealed -NoBackup" -f $Rec.Partition, $Dump.Path)
        Say ("  # that file is {0} bytes, sha256 {1}" -f $Dump.Bytes, $Dump.Hash)
        Say '  # -AllowUnsealed accepts only a backups\pre-flash\ dump with a matching .sha256 sidecar.'
    } elseif ($Transport -eq 'fastboot') {
        Say '  fastboot cannot read a partition, so no pre-flash copy exists on this path.'
        Say '  The command that would undo this flash writes the bytes that were there before:'
        Say ("    fastboot -s {0} flash {1} <pre-flash image>" -f $FbSerial, $Rec.Partition)
        Say '  If you did not dump that image first from recovery adb, it does not exist.'
        Say ("  Re-flashing images\{0}.img is idempotent, not a revert." -f $Rec.Partition)
    } else {
        Say '  none: -NoBackup was given, or no pre-flash copy was taken. The old bytes are gone.'
    }
    Say ''
    Say 'If the goal was to recover a brick, the pre-flash state was the fault; this write is the repair.'
    Say 'Keep a pre-flash dump if you may need the old bytes back.'
}

# -------------------------------------------------------------------- main ----
if ($List -and $VerifyOnly) { Fail '-List and -VerifyOnly are separate read-only modes; pick one.' }
if ($List -and ($Partition -or $Image -or $FromImages)) {
    Fail '-List is a read-only overview of every manifest row; it takes no -Partition, -Image or -FromImages.'
}
if ($VerifyOnly -and ($Image -or $FromImages)) {
    Fail '-VerifyOnly hashes the sealed images on disk; it takes no -Image or -FromImages.'
}
if ($AllowUnsealed -and -not $Image) { Fail '-AllowUnsealed is only for -Image <backups\pre-flash\...>; it cannot be used with -FromImages.' }
if ($NoBackup -and ($List -or $VerifyOnly)) { Fail '-NoBackup only applies to a write.' }

$script:manifests = Read-Manifests
$script:sums = Read-Sums
$script:table = Read-Table

if ($List) { Show-List; exit 0 }
if ($VerifyOnly) { Invoke-VerifyOnly }

if (-not $Partition) {
    Say 'usage:' 'Cyan'
    Say '  powershell -File scripts\device\flash-restore.ps1 -List'
    Say '  powershell -File scripts\device\flash-restore.ps1 -VerifyOnly [-Partition <name>]'
    Say '  powershell -File scripts\device\flash-restore.ps1 -Partition <name> -FromImages'
    Say '  powershell -File scripts\device\flash-restore.ps1 -Partition <name> -Image <path>'
    exit 1
}
if ($FromImages -and $Image) { Fail 'use either -FromImages or -Image, not both.' }
if (-not $FromImages -and -not $Image) { Fail 'a write needs -FromImages or -Image <path>.' }

$rec = Get-PartitionRecord $Partition
Assert-Sealed $rec
if (-not $rec.Node) {
    Fail ("{0} has no /dev/block/by-name node; it is a raw device in meta\manifest_raw.csv. This script flashes by-name partitions only; use dd with an explicit offset for raw devices." -f $rec.Partition)
}

if ($FromImages) {
    $imgPath = Join-Path $imgDir "$($rec.Partition).img"
    if (-not (Test-Path $imgPath)) {
        Fail ("images\{0}.img is not on this machine. The manifest has its sealed size and hash; supply the file, then run -VerifyOnly before flashing." -f $rec.Partition)
    }
} else {
    $resolved = Resolve-Path -Path $Image -ErrorAction SilentlyContinue
    if (-not $resolved) { Fail "image not found: $Image" }
    $imgPath = $resolved.Path
}

$len = (Get-Item $imgPath).Length
if ($len -ne $rec.Bytes) {
    Fail ("size mismatch for {0}: image is {1} bytes, the manifest says {2}. Refusing; a partition write must be exact." -f `
        $rec.Partition, $len, $rec.Bytes)
}

Start-Log $rec.Partition
Say ("partition : {0} ({1})" -f $rec.Partition, $rec.Node)
Say ("image     : {0}" -f $imgPath)
Say ("bytes     : {0}" -f $len)
Say 'hashing the local image...'
$sw = [System.Diagnostics.Stopwatch]::StartNew()
$localHash = (Get-FileHash -Path $imgPath -Algorithm SHA256).Hash.ToLower()
$sw.Stop()

if ($AllowUnsealed) {
    $preDir = (Join-Path $root 'backups\pre-flash').ToLower() + '\'
    if (-not $imgPath.ToLower().StartsWith($preDir)) {
        Fail "-AllowUnsealed only accepts a file under backups\pre-flash\; got $imgPath"
    }
    $sidecar = "$imgPath.sha256"
    if (-not (Test-Path $sidecar)) { Fail "no sidecar hash next to $imgPath; refusing an unsealed image without one." }
    $sideLine = (Get-Content -Path $sidecar -TotalCount 1)
    if ($sideLine -notmatch '^([0-9a-fA-F]{64})\s') { Fail "sidecar is not a sha256 line: $sidecar" }
    $sideHash = $Matches[1].ToLower()
    if ($sideHash -ne $localHash) { Fail "sidecar hash does not match the file: file $localHash, sidecar $sideHash" }
    Say "revert image accepted: sidecar matches $localHash (took $([math]::Round($sw.Elapsed.TotalSeconds,1))s)" 'Yellow'
} else {
    if ($localHash -ne $rec.Sha) {
        Fail ("image hash does not match the sealed manifest for {0}: file {1}..., manifest {2}... Refusing." -f `
            $rec.Partition, $localHash.Substring(0, 16), $rec.Sha.Substring(0, 16))
    }
    Say "image hash matches the sealed manifest: $localHash (took $([math]::Round($sw.Elapsed.TotalSeconds,1))s)" 'Green'
}

# ---- find a transport ----
Say ''
Say 'looking for the TV on USB...'

$deadline = (Get-Date).AddSeconds([Math]::Max(0, $Wait))
$fbSerial = $null
$adbSerial = $null
do {
    $fbSerial = Get-FastbootTarget
    $adbSerial = Get-AdbTarget
    if ($fbSerial -or $adbSerial) { break }
    if ((Get-Date) -ge $deadline) { break }
    Start-Sleep -Seconds 2
} while ($true)

$recovery = $null
$devPath = ''

if (-not $fbSerial -and -not $adbSerial) {
    Say 'no TV on USB.' 'Red'
    Say ''
    Say 'adb devices:' 'Cyan'
    Say ((& $adb devices 2>&1 | Out-String).TrimEnd())
    if ($fastboot -and (Test-Path $fastboot)) {
        Say 'fastboot devices -l:' 'Cyan'
        Say ((& $fastboot devices -l 2>&1 | Out-String).TrimEnd())
    }
    Say ''
    Say 'Expected: 18D1:D001 (adb, recovery) or 18D1:4EE0 (fastboot).'
    Say 'On this unit neither can appear: its USB sockets are USB-A host ports, so it can'
    Say 'never enumerate as a USB device (docs\RECOVERY.md section 0). A data cable cannot'
    Say 'reach recovery here; section 4 lists the vendor USB-stick upgrade and the UART console.'
    exit 2
}

if ($fbSerial) {
    $product = Assert-FastbootBoard $fbSerial
    Say ("fastboot: {0}  product={1}" -f $fbSerial, $product) 'Green'
    $devBytes = Get-FastbootBytes $fbSerial $rec.Partition
    if ($devBytes -and $devBytes -ne $rec.Bytes) {
        Fail ("device partition {0} is {1} bytes, manifest says {2}; refusing to write a layout this script does not know." -f `
            $rec.Partition, $devBytes, $rec.Bytes)
    }
    if (-not $devBytes) {
        Say 'partition-size was not reported; fastboot will still reject an oversized image.' 'Yellow'
    }
    $transport = 'fastboot'
} else {
    $recovery = Get-RecoveryState $adbSerial
    if (-not $recovery.IsRecovery) {
        Say ("adb device {0}: boot_completed='{1}' bootmode='{2}'" -f $adbSerial, $recovery.BootCompleted, $recovery.Bootmode) 'Red'
        Fail 'adb is present but the TV is not in recovery (or /system is not mounted ro / /data is mounted). Writes are refused on a live system.'
    }
    Say ("adb recovery: {0}" -f $adbSerial) 'Green'
    Say ("cmdline hardware=huanglong, sys.boot_completed empty, /system ro, /data unmounted") 'Green'
    if ($classB -contains $rec.Partition -and (Test-Mounted $rec.Partition $recovery.Mounts)) {
        Fail ("{0} is a Class B partition and is mounted at {1}; writing it live corrupts the filesystem. Unmount it, or use fastboot / the vendor USB upgrade." -f `
            $rec.Partition, $mountPoint[$rec.Partition])
    }
    foreach ($p in $mountPoint.Keys) {
        if (Test-Mounted $p $recovery.Mounts) {
            Say ("mounted now: {0} at {1}" -f $p, $mountPoint[$p]) 'DarkGray'
        }
    }
    if (Test-Mounted $rec.Partition $recovery.Mounts) {
        Fail ("{0} is mounted at {1}; refusing to dd over a mounted filesystem. On this build recovery runs from /system, so /system can only be flashed with fastboot or the vendor USB upgrade." -f `
            $rec.Partition, $mountPoint[$rec.Partition])
    }
    $dev = Get-DeviceBytes $adbSerial $rec.Partition $rec.Node
    if ($dev.Bytes -ne $rec.Bytes) {
        Fail ("device partition {0} is {1} bytes, manifest says {2}; refusing." -f $rec.Partition, $dev.Bytes, $rec.Bytes)
    }
    $devPath = $dev.Path
    Say ("device node {0}, {1} bytes" -f $dev.Node, $dev.Bytes)
    $transport = 'adb'
}

# ---- confirm, capture, write ----
Say ''
Say ("About to overwrite {0} on the TV via {1}." -f $rec.Partition, $transport) 'Red'
Say ("  image  : {0}" -f $imgPath)
Say ("  bytes  : {0}" -f $len)
Say ("  sha256 : {0}" -f $localHash)
if ($transport -eq 'adb' -and -not $NoBackup) {
    Say 'A pre-flash copy will be written to backups\pre-flash\ before the TV is touched.'
} elseif ($NoBackup) {
    Say 'No pre-flash copy will be taken (-NoBackup). There will be no exact revert.' 'Yellow'
} else {
    Say 'Fastboot cannot read a partition, so no pre-flash copy can be taken on this path.' 'Yellow'
}
$answer = Read-Host "Type RESTORE $($rec.Partition) to continue"
if ($answer -ne "RESTORE $($rec.Partition)") { Fail 'confirmation not given; nothing was written.' }

$dump = $null
if ($transport -eq 'adb' -and -not $NoBackup) {
    $dump = Save-Partition $adbSerial $rec.Partition $rec.Bytes $devPath
}
Show-Revert $rec $dump $transport $fbSerial

Say ''
if ($transport -eq 'fastboot') {
    Write-FastbootImage $fbSerial $rec.Partition $imgPath
} else {
    Write-AdbImage $adbSerial $rec.Partition $imgPath $devPath
}

# ---- read back ----
Say ''
Say 'reading the partition back...' 'Cyan'
$devHash = $null
if ($adbSerial) {
    Say 'hashing on the TV; userdata can take minutes.'
    $devHash = Get-DeviceHash $adbSerial $rec.Partition $devPath
}

if (-not $devHash) {
    if ($transport -eq 'fastboot') {
        Say 'WRITTEN, NOT VERIFIED.' 'Yellow'
        Say 'fastboot cannot read a partition back and no recovery adb is present.'
        Say 'On a board with a USB device port: get into recovery until adb sees 18D1:D001, then run:'
        Say ("  adb -s 18D1:D001 shell sha256sum /dev/block/by-name/{0}" -f $rec.Partition)
        if ($rec.Node) {
            Say ("  # if by-name is absent: adb -s 18D1:D001 shell sha256sum /dev/block/{0}" -f $rec.Node)
        }
        Say ("  expected: {0}" -f $localHash)
        Say 'This unit has USB-A host ports, so that door cannot open (docs\RECOVERY.md section 0).'
        Say 'Exit 0 is the only result that means verified; this run switched the partition and nothing more.'
    } else {
        Say 'WRITTEN, NOT VERIFIED: sha256sum is missing in this recovery.' 'Yellow'
        Say ("Run from another shell: adb -s {0} shell sha256sum {1}" -f $adbSerial, $devPath)
        Say ("expected: {0}" -f $localHash)
    }
    Say ''
    Show-Revert $rec $dump $transport $fbSerial
    exit 3
}

Say ("device sha256: {0}" -f $devHash)
if ($devHash -eq $localHash) {
    Say "VERIFIED: $($rec.Partition) read back matches $localHash" 'Green'
    Say ''
    Show-Revert $rec $dump $transport $fbSerial
    Say ''
    Say ("log: {0}" -f $script:logPath)
    exit 0
}

Say ("MISMATCH: device {0}, expected {1}" -f $devHash, $localHash) 'Red'
Say 'The write did not land as sealed. Re-run the same command; if it fails again, stop and read docs\RECOVERY.md.'
Show-Revert $rec $dump $transport $fbSerial
exit 2
