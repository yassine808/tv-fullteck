# restore.ps1 - write a backed-up partition image back to the TV
#
#   powershell -File scripts\backup\restore.ps1 -Partition boot -Image images\boot.img
#   powershell -File scripts\backup\restore.ps1 -Partition panel -Image images\panel.img -Force
#
# DANGER: writing the wrong image to the wrong partition bricks the TV.
# The script refuses on size mismatch and on mounted partitions.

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

if (-not (Test-Path $Image)) { Fail "image not found: $Image" }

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
$imgBytes = (Get-Item $Image).Length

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

# Class B partitions are mounted through device-mapper while Android runs, so
# their mmcblk node may not appear in /proc/mounts at all. Refuse them outright:
# gating this on sys.boot_completed failed open, because that property is empty
# during boot - exactly when a write does the most damage.
$classB = @('system','vendor','product','odm','cdata','userdata')
if ($classB -contains $Partition) {
    Fail "$Partition is a Class B partition; restore it from recovery, never with dd on a live system"
}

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
$fs = [System.IO.File]::OpenRead((Resolve-Path $Image))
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

Write-Host ("written in {0:N1}s" -f $sw.Elapsed.TotalSeconds)

# read back and compare hashes
Write-Host "verifying..."
$devHash = (((& $adb -s $serial shell "sha256sum /dev/block/by-name/$Partition") -join '').Trim() -split '\s+' | Select-Object -First 1)
$locHash = (Get-FileHash -Path $Image -Algorithm SHA256).Hash.ToLower()

if ($devHash -eq $locHash) {
    Write-Host "VERIFIED: $Partition matches image" -ForegroundColor Green
} else {
    Write-Host "MISMATCH: device=$devHash image=$locHash" -ForegroundColor Red
    exit 2
}
