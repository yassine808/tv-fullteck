# restore.ps1 - write a backed-up partition image back to the TV
#
#   powershell -File scripts\backup\restore.ps1 -Partition boot -Image images\boot.img
#   powershell -File scripts\backup\restore.ps1 -Partition panel -Image images\panel.img -Force
#
# DANGER: writing the wrong image to the wrong partition bricks the TV.
# The script refuses on size mismatch, on a mounted partition, and on an image
# under images\ whose sha256 does not match meta\manifest_*.csv and the
# meta\SHA256SUMS.txt seal.

param(
    [Parameter(Mandatory=$true)][string]$Partition,
    [Parameter(Mandatory=$true)][string]$Image,
    [string]$Serial = '192.168.1.45:5555',   # DHCP lease, check adb devices
    [switch]$Force
)

$ErrorActionPreference = 'Stop'
$root   = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path   # repo root: scripts live in scripts\<group>\
$adb    = Join-Path $root '..\tools\platform-tools\adb.exe'
$serial = $Serial

function Fail($msg) { Write-Host "REFUSED: $msg" -ForegroundColor Red; exit 1 }

if (-not (Test-Path $adb)) {
    $adbSdk = Join-Path $root '..\tools\android-sdk\platform-tools\adb.exe'
    if (Test-Path $adbSdk) { $adb = $adbSdk }
    else { Fail "adb not found at $adb or $adbSdk" }
}

if (-not (Test-Path $Image)) { Fail "image not found: $Image" }
$imgPath  = (Resolve-Path $Image).Path
$imgBytes = (Get-Item $imgPath).Length

# Class B partitions are mounted through device-mapper while Android runs, so
# their mmcblk node may not appear in /proc/mounts at all. Refuse them outright:
# gating this on sys.boot_completed failed open, because that property is empty
# during boot - exactly when a write does the most damage.
$classB = @('system','vendor','product','odm','cdata','userdata')
if ($classB -contains $Partition) {
    Fail "$Partition is a Class B partition; restore it from recovery, never with dd on a live system"
}

# A sealed image must match its manifest and meta\SHA256SUMS.txt. boot,
# recovery and recoverybak are all 62,914,560 bytes, so the size check alone
# cannot tell them apart; without this, -Partition boot -Image images\recovery.img
# passed every guard and then reported VERIFIED against the wrong image. Only
# files under images\ are sealed; -Image may name a dump elsewhere.
$locHash = (Get-FileHash -Path $imgPath -Algorithm SHA256).Hash.ToLower()
$imgDir  = (Join-Path $root 'images') + [IO.Path]::DirectorySeparatorChar
if ($imgPath.StartsWith($imgDir, [System.StringComparison]::OrdinalIgnoreCase)) {
    $sumsPath = Join-Path $root 'meta\SHA256SUMS.txt'
    if (-not (Test-Path $sumsPath)) { Fail 'meta\SHA256SUMS.txt is missing; cannot prove the sealed image' }
    $sums = @{}
    foreach ($line in Get-Content -Path $sumsPath) {
        if ($line -match '^\s*([0-9a-fA-F]{64})\s+\*?(\S+)\s*$') { $sums[$Matches[2]] = $Matches[1].ToLower() }
    }
    $seal = $sums["$Partition.img"]
    if (-not $seal) { Fail "meta\SHA256SUMS.txt has no entry for $Partition.img" }

    $rows = @()
    Get-ChildItem -Path (Join-Path $root 'meta') -Filter 'manifest_*.csv' -ErrorAction SilentlyContinue |
        ForEach-Object { $rows += @(Import-Csv $_.FullName | Where-Object { $_.partition -eq $Partition }) }
    if (-not $rows) { Fail "no manifest row for $Partition; refusing to write an unsealed image from images\" }
    foreach ($r in $rows) {
        if ("$($r.bytes)".Trim() -ne [string]$imgBytes) {
            Fail "manifest size for $Partition is $($r.bytes) bytes, image is $imgBytes bytes"
        }
        $expect = "$($r.sha256)".Trim().ToLower()
        if ($expect -ne $seal) {
            Fail "manifest and meta\SHA256SUMS.txt disagree for ${Partition}: manifest $expect, seal $seal"
        }
        if ($expect -ne $locHash) {
            Fail "image $imgPath does not match the sealed sha256 for ${Partition}: seal $seal, file $locHash"
        }
    }
}

& $adb -s $serial connect $serial | Out-Null
& $adb -s $serial root | Out-Null
Start-Sleep -Seconds 3
& $adb -s $serial wait-for-device

$who = (& $adb -s $serial shell id) -join ''
if ($who -notmatch 'uid=0') { Fail "adb is not root" }

# resolve partition node + size
$ls = & $adb -s $serial shell 'ls -l /dev/block/by-name/'
$node = $null
foreach ($l in $ls) {
    if ($l -match "(\S+)\s+->\s+/dev/block/(mmcblk0p\d+)") {
        if ($matches[1] -eq $Partition) { $node = $matches[2]; break }
    }
}
if (-not $node) { Fail "no such partition: $Partition" }

$sectors = [int64]((& $adb -s $serial shell "cat /sys/class/block/$node/size") -join '').Trim()
$devBytes = $sectors * 512

Write-Host "partition : $Partition ($node)"
Write-Host "device    : $devBytes bytes"
Write-Host "image     : $imgBytes bytes"

if ($imgBytes -ne $devBytes) {
    Fail "size mismatch - image is $imgBytes bytes, partition is $devBytes bytes"
}

# mounted check
# Anchor on path boundaries: an unanchored match of mmcblk0p3 also hits
# mmcblk0p33 and refuses a perfectly valid restore.
$mounts = & $adb -s $serial shell cat /proc/mounts
$nodePat = '(^|/)' + [regex]::Escape($node) + '(\s|$)'
$namePat = '/dev/block/by-name/' + [regex]::Escape($Partition) + '(\s|$)'
$isMounted = $mounts | Where-Object { $_ -match $nodePat -or $_ -match $namePat }

if ($isMounted) {
    Write-Host ""
    Write-Host "This partition is currently mounted:" -ForegroundColor Yellow
    $isMounted | ForEach-Object { Write-Host "  $_" }
    Write-Host ""
    Write-Host "Writing it live will corrupt the filesystem." -ForegroundColor Yellow
    Write-Host "Restore it from recovery instead (see README), or unmount first." -ForegroundColor Yellow
    Fail "partition is mounted"
}

if (-not $Force) {
    Write-Host ""
    Write-Host "About to overwrite $Partition on the TV." -ForegroundColor Red
    Write-Host "  image  : $imgPath"
    Write-Host "  sha256 : $locHash"
    $answer = Read-Host "Type RESTORE $Partition to continue"
    if ($answer -ne "RESTORE $Partition") { Fail "confirmation not given" }
}

Write-Host "writing..."
$sw = [System.Diagnostics.Stopwatch]::StartNew()

$psi = New-Object System.Diagnostics.ProcessStartInfo
$psi.FileName               = $adb
$psi.Arguments              = "-s $serial shell `"dd of=/dev/block/by-name/$Partition bs=4M`""
$psi.UseShellExecute        = $false
$psi.RedirectStandardInput  = $true
$psi.RedirectStandardOutput = $true
$psi.RedirectStandardError  = $true
$psi.CreateNoWindow         = $true

$p = [System.Diagnostics.Process]::Start($psi)
# Drain both pipes while copying: adb and dd can otherwise block on a full
# stderr buffer and deadlock the write.
$outTask = $p.StandardOutput.ReadToEndAsync()
$errTask = $p.StandardError.ReadToEndAsync()
$fs = [System.IO.File]::OpenRead($imgPath)
$pipeErr = $null
try {
    $fs.CopyTo($p.StandardInput.BaseStream)
} catch {
    # dd can exit before reading the whole image (bad node, write error). The
    # raw IOException used to escape past the exit-code check below, so the
    # only output was a .NET trace and the partition was left half-written
    # with no warning.
    $pipeErr = $_
} finally {
    $fs.Close()
    try { $p.StandardInput.Close() } catch { }
}
$p.WaitForExit()
$sw.Stop()

$ddErr = $errTask.Result
if ($p.ExitCode -ne 0 -or $pipeErr) {
    Write-Host ("dd failed (exit {0}): {1}" -f $p.ExitCode, $ddErr.Trim()) -ForegroundColor Red
    Write-Host "the partition may now be partially written; re-run this restore" -ForegroundColor Red
    exit 2
}

# dd returns before the eMMC write is durable; sync before hashing so the
# read-back cannot match a page cache that a power loss would lose.
& $adb -s $serial shell sync | Out-Null
Write-Host ("written in {0:N1}s" -f $sw.Elapsed.TotalSeconds)

# read back and compare hashes
Write-Host "verifying..."
$devHash = (((& $adb -s $serial shell "sha256sum /dev/block/by-name/$Partition") -join '').Trim() -split '\s+' | Select-Object -First 1)

if ($devHash -eq $locHash) {
    Write-Host "VERIFIED: $Partition matches image" -ForegroundColor Green
} else {
    Write-Host "MISMATCH: device=$devHash image=$locHash" -ForegroundColor Red
    exit 2
}
