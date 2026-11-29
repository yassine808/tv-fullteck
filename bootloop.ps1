# Multi-boot measurement: reboot N times, collect the boot timeline each time.
# Usage: .\bootloop.ps1 -Count 3 -Tag "aot"
param(
    [int]$Count = 3,
    [string]$Tag = "run"
)
$ErrorActionPreference = 'Continue'
$adb = "D:\projects\tools\platform-tools\adb.exe"
$s   = "192.168.1.22:5555"
$out = "D:\projects\tv-backup\boot-runs.csv"
if (-not (Test-Path $out)) { "tag,run,start,preload_end,pms_ready,ams_ready,enable_screen,anim_done,launcher_ms" | Set-Content $out }

for ($i = 1; $i -le $Count; $i++) {
    Write-Host "=== $Tag run $i ==="
    & $adb -s $s reboot 2>$null | Out-Null
    Start-Sleep -Seconds 10
    & $adb -s $s wait-for-device 2>$null | Out-Null
    Start-Sleep -Seconds 30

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

    $row = "$Tag,$i,$($vals['start']),$($vals['preload']),$($vals['pms']),$($vals['ams']),$($vals['screen']),$($vals['anim']),$lms"
    Write-Host $row
    Add-Content $out $row
}
Write-Host "=== results in $out ==="
Get-Content $out
