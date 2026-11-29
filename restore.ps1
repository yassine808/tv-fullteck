# restore.ps1 - write a backed-up partition image back to the TV
#
#   powershell -File restore.ps1 -Partition boot -Image images\boot.img
#   powershell -File restore.ps1 -Partition panel -Image images\panel.img -Force
#
# DANGER: writing the wrong image to the wrong partition bricks the TV.
# The script refuses on size mismatch and on mounted partitions.

param(
    [Parameter(Mandatory=$true)][string]$Partition,
    [Parameter(Mandatory=$true)][string]$Image,
    [switch]$Force
)

$ErrorActionPreference = 'Stop'
$root   = $PSScriptRoot
$adb    = Join-Path $root '..\tools\platform-tools\adb.exe'
$serial = '192.168.1.22:5555'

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
$mounts = & $adb -s $serial shell mount
$isMounted = $mounts | Where-Object { $_ -match $node }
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
$fs = [System.IO.File]::OpenRead((Resolve-Path $Image))
try {
    $fs.CopyTo($p.StandardInput.BaseStream)
} finally {
    $fs.Close()
    $p.StandardInput.Close()
}
$p.WaitForExit()
$sw.Stop()

Write-Host ("written in {0:N1}s" -f $sw.Elapsed.TotalSeconds)

# read back and compare hashes
Write-Host "verifying..."
$devHash = ((& $adb -s $serial shell "sha256sum /dev/block/by-name/$Partition") -join '') -split '\s+' | Select-Object -First 1
$locHash = (Get-FileHash -Path $Image -Algorithm SHA256).Hash.ToLower()

if ($devHash -eq $locHash) {
    Write-Host "VERIFIED: $Partition matches image" -ForegroundColor Green
} else {
    Write-Host "MISMATCH: device=$devHash image=$locHash" -ForegroundColor Red
    exit 2
}
