# cleanup-pass2.ps1 - second removal pass for Fulltech TV-E6W
#
# Removes packages that are unused on this TV, verifies the result, and prints
# a before/after snapshot. Every removal is reversible:
#   adb shell pm install-existing --user 0 <package>
#
# Nothing here touches the screensaver (com.cvte.tv.pictorial). Its ad hosts are
# already blocked in /system/etc/hosts; the clock keeps working.
#
# Usage:  powershell -ExecutionPolicy Bypass -File scripts\device\cleanup-pass2.ps1 [-Serial 192.168.1.45:5555]

param(
    [string]$Serial = "192.168.1.45:5555",   # DHCP lease, check adb devices
    [switch]$VerifyOnly
)

$ErrorActionPreference = "Continue"
$adbCandidates = @(
    (Join-Path $PSScriptRoot '..\..\..\tools\platform-tools\adb.exe'),
    (Join-Path $PSScriptRoot '..\..\..\tools\android-sdk\platform-tools\adb.exe')
)
$adb = $adbCandidates | Where-Object { Test-Path $_ } | Select-Object -First 1
if (-not $adb) { throw "adb not found (looked in: $($adbCandidates -join ', '))" }

function Dev([string]$cmd) {
    & $adb -s $Serial shell $cmd 2>&1
}

function Installed([string]$pkg) {
    $line = (Dev "dumpsys package $pkg | grep -m1 'installed='") -join ' '
    if ($line -match 'installed=(true|false)') { return $Matches[1] }
    return "unknown"
}

Write-Host "=== connect ==="
& $adb connect $Serial | Out-Null
# `adb wait-for-device` blocks forever on a stale DHCP lease, which would keep
# the sys.boot_completed guard below from ever running. Wait at most 20 s.
$deadline = (Get-Date).AddSeconds(20)
while ((((& $adb -s $Serial get-state 2>$null) -join '').Trim() -ne 'device') -and ((Get-Date) -lt $deadline)) {
    Start-Sleep -Milliseconds 500
}
Write-Host ("uptime: " + ((Dev "cat /proc/uptime") -join ''))
$boot = ((Dev "getprop sys.boot_completed") -join '').Trim()
Write-Host ("boot_completed: $boot")
if ($boot -ne "1") {
    # without this an unreachable device reads as "all targets installed=false" (exit 0)
    Write-Host ""
    Write-Host "RESULT: device not reachable or not booted (sys.boot_completed='$boot'); nothing was removed"
    exit 3
}

Write-Host ""
Write-Host "=== before ==="
Write-Host ("MemAvailable: " + ((Dev "grep MemAvailable /proc/meminfo") -join ''))
Write-Host ("storage: " + ((Dev "df -h /data | tail -1") -join ''))

# --- targets -------------------------------------------------------------
# restore  : Google cloud-restore client, only runs during initial setup
# steward  : CVTE "LiteTvAssistant" screens, nothing bound at runtime
$targets = @(
    "com.google.android.apps.restore",
    "com.cvte.tv.steward"
)

# --- preflight -----------------------------------------------------------
Write-Host ""
Write-Host "=== preflight ==="
$go = @()
$unknown = @()
foreach ($p in $targets) {
    $state = Installed $p
    $rss = ((Dev "ps -A -o RSS,NAME | grep -w $p") -join ' ').Trim()
    Write-Host ("{0,-40} installed={1}  rss=[{2}]" -f $p, $state, $rss)
    if ($state -eq "true") { $go += $p }
    if ($state -eq "unknown") { $unknown += $p }
}

if ($VerifyOnly) {
    Write-Host ""
    if ($go.Count -eq 0) {
        if ($unknown.Count -gt 0) {
            # a failed adb/dumpsys read is not the same result as installed=false
            Write-Host "RESULT (verify only): state unreadable for $($unknown -join ', '); not a pass"
            exit 2
        }
        Write-Host "RESULT (verify only): all targets installed=false"
        exit 0
    }
    Write-Host "RESULT (verify only): $($go.Count) target(s) still installed"
    exit 2
}

if ($go.Count -eq 0) {
    if ($unknown.Count -gt 0) {
        Write-Host "RESULT: state unreadable for $($unknown -join ', '); nothing removed"
        exit 3
    }
    Write-Host "nothing to remove; already gone."
    exit 0
}

# --- remove --------------------------------------------------------------
Write-Host ""
Write-Host "=== removing ==="
foreach ($p in $go) {
    $out = (Dev "pm uninstall --user 0 $p") -join ' '
    Write-Host ("{0,-40} -> {1}" -f $p, $out.Trim())
}

# --- verify --------------------------------------------------------------
Write-Host ""
Write-Host "=== verify ==="
$fail = 0
foreach ($p in $go) {
    $state = Installed $p
    Write-Host ("{0,-40} installed={1}" -f $p, $state)
    if ($state -ne "false") { $fail++ }
}

Write-Host ""
Write-Host "=== after ==="
Write-Host ("MemAvailable: " + ((Dev "grep MemAvailable /proc/meminfo") -join ''))
Write-Host ("storage: " + ((Dev "df -h /data | tail -1") -join ''))
Write-Host ("crash buffer: " + (((Dev "logcat -d -b crash | tail -3") -join ' ')))

if ($fail -gt 0) {
    Write-Host ""
    Write-Host "RESULT: $fail package(s) did not report installed=false"
    exit 2
}
Write-Host ""
Write-Host "RESULT: all removals confirmed. Reboot, then re-run with -VerifyOnly to confirm persistence."
exit 0
