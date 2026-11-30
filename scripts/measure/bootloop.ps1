# Multi-boot measurement: reboot N times, collect the boot timeline each time.
# Usage: .\bootloop.ps1 -Count 3 -Tag "aot" [-Serial 192.168.1.45:5555]
# Appends one row per boot to bench\boot-runs.csv.
param(
    [int]$Count = 3,
    [string]$Tag = "run",
    [string]$Serial = "192.168.1.45:5555"   # DHCP lease, check adb devices
)
$ErrorActionPreference = 'Continue'
$adb = Join-Path $PSScriptRoot '..\..\..\tools\platform-tools\adb.exe'
if (-not (Test-Path $adb)) { Write-Host "adb not found at $adb"; exit 1 }
$s   = $Serial
$out = Join-Path $PSScriptRoot '..\..\bench\boot-runs.csv'
$header = 'tag,run,start,preload_end,pms_ready,ams_ready,enable_screen,anim_done,launcher_ms'
if ((-not (Test-Path $out)) -or ((Get-Item $out).Length -eq 0)) {
    Set-Content -Path $out -Value $header -Encoding ASCII
}

function Csv([string]$v) { '"' + $v.Replace('"', '""') + '"' }

for ($i = 1; $i -le $Count; $i++) {
    Write-Host "=== $Tag run $i ==="
    & $adb -s $s reboot 2>$null | Out-Null
    Start-Sleep -Seconds 10

    # wait-for-device on a TCP serial can return before the reboot starts, and
    # a fixed sleep reported the previous boot's logcat. Poll the property.
    $booted = $false
    for ($w = 0; $w -lt 120; $w++) {
        & $adb connect $s 2>$null | Out-Null
        $bc = ((& $adb -s $s shell getprop sys.boot_completed 2>$null) -join '').Trim()
        if ($bc -eq '1') { $booted = $true; break }
        Start-Sleep -Seconds 2
    }
    if (-not $booted) { Write-Host "ERROR: $s never reported boot_completed=1"; exit 2 }
    Start-Sleep -Seconds 5

    $raw = (& $adb -s $s shell "logcat -b events -d 2>/dev/null | grep -E 'boot_progress_start|boot_progress_preload_end|boot_progress_pms_ready|boot_progress_ams_ready|boot_progress_enable_screen|wm_boot_animation_done'" 2>$null) -join "`n"
    $launch = (& $adb -s $s shell "logcat -b events -d 2>/dev/null | grep 'wm_activity_launch_time' | grep launcher | head -1" 2>$null) -join ''

    $vals = @{}
    foreach ($line in ($raw -split "`n")) {
        if ($line -match 'boot_progress_start:\s*(\d+)')          { $vals['start']      = $Matches[1] }
        if ($line -match 'boot_progress_preload_end:\s*(\d+)')    { $vals['preload']    = $Matches[1] }
        if ($line -match 'boot_progress_pms_ready:\s*(\d+)')      { $vals['pms']        = $Matches[1] }
        if ($line -match 'boot_progress_ams_ready:\s*(\d+)')      { $vals['ams']        = $Matches[1] }
        if ($line -match 'boot_progress_enable_screen:\s*(\d+)')  { $vals['screen']     = $Matches[1] }
        if ($line -match 'wm_boot_animation_done:\s*(\d+)')       { $vals['anim']       = $Matches[1] }
    }
    $lms = ''
    if ($launch -match 'HomeActivity,(\d+)') { $lms = $Matches[1] }

    # Quote the tag: a comma used to shift every later field by one.
    $row = "$(Csv $Tag),$i,$($vals['start']),$($vals['preload']),$($vals['pms']),$($vals['ams']),$($vals['screen']),$($vals['anim']),$lms"
    Write-Host $row
    Add-Content $out $row
}
Write-Host "=== results in $out ==="
Get-Content $out
