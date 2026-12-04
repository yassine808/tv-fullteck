# Measures the custom launcher's cold start and frame health.
# Usage: powershell -File measure-launcher.ps1 [-Runs 5] [-Serial 192.168.1.45:5555]
param(
    [int]$Runs = 5,
    [string]$Serial = "192.168.1.45:5555"   # DHCP lease, check adb devices
)

$ErrorActionPreference = "Continue"
$adb = Join-Path $PSScriptRoot '..\..\..\tools\platform-tools\adb.exe'
if (-not (Test-Path $adb)) {
    $adbSdk = Join-Path $PSScriptRoot '..\..\..\tools\android-sdk\platform-tools\adb.exe'
    if (Test-Path $adbSdk) { $adb = $adbSdk }
    else { Write-Host "adb not found at $adb or $adbSdk"; exit 1 }
}
$s   = $Serial
$pkg = "com.tvhome.modern"
$act = "$pkg/.HomeActivity"

& $adb connect $s 2>$null | Out-Null
& $adb -s $s root 2>$null | Out-Null
Start-Sleep -Seconds 2
& $adb -s $s wait-for-device

$cold = @()
$warm = @()

for ($i = 1; $i -le $Runs; $i++) {
    & $adb -s $s shell "am force-stop $pkg" 2>$null | Out-Null
    Start-Sleep -Milliseconds 600
    $out = & $adb -s $s shell "am start -W -n $act" 2>$null
    $coldMs = ($out | Select-String -Pattern "TotalTime:\s*(\d+)").Matches.Groups[1].Value
    if ($coldMs) { $cold += [int]$coldMs }

    # Warm: press HOME, then re-enter. The first start is a no-op (singleTask home
    # is already on top) and the second one is the measured one.
    & $adb -s $s shell "input keyevent KEYCODE_HOME" 2>$null | Out-Null
    Start-Sleep -Milliseconds 900
    & $adb -s $s shell "am start -W -n $act" 2>$null | Out-Null
    Start-Sleep -Milliseconds 400
    $out = & $adb -s $s shell "am start -W -n $act" 2>$null
    $warmMs = ($out | Select-String -Pattern "TotalTime:\s*(\d+)").Matches.Groups[1].Value
    if ($warmMs) { $warm += [int]$warmMs }

    if (-not $coldMs) { $coldMs = 'n/a' }
    if (-not $warmMs) { $warmMs = 'n/a' }
    Write-Host "run $i  cold=$coldMs  warm=$warmMs"
}

# Frame health: reset stats, scroll the focus ring across every tile, read back.
& $adb -s $s shell "dumpsys gfxinfo $pkg reset" 2>$null | Out-Null
Start-Sleep -Milliseconds 300
for ($k = 1; $k -le 3; $k++) {
    foreach ($key in @("KEYCODE_DPAD_RIGHT","KEYCODE_DPAD_RIGHT","KEYCODE_DPAD_RIGHT","KEYCODE_DPAD_RIGHT",
                       "KEYCODE_DPAD_UP","KEYCODE_DPAD_LEFT","KEYCODE_DPAD_LEFT","KEYCODE_DPAD_LEFT",
                       "KEYCODE_DPAD_DOWN","KEYCODE_DPAD_RIGHT")) {
        & $adb -s $s shell "input keyevent $key" 2>$null | Out-Null
        Start-Sleep -Milliseconds 120
    }
}
Start-Sleep -Seconds 1
$gfx = & $adb -s $s shell "dumpsys gfxinfo $pkg" 2>$null
$gfx | Select-String -Pattern "Total frames rendered|Janky frames|50th percentile|90th percentile|95th percentile|99th percentile"

function Median($a) {
    if ($a.Count -eq 0) { return 0 }
    $s = $a | Sort-Object
    $m = [int][math]::Floor($s.Count / 2)
    if ($s.Count % 2) { return $s[$m] }
    return [int](($s[$m - 1] + $s[$m]) / 2)
}

if ($cold.Count -eq 0 -and $warm.Count -eq 0) {
    Write-Host "ERROR: no launch time parsed (device offline or adb failed)"
    exit 2
}

Write-Host ""
Write-Host "cold runs : $($cold -join ', ')"
Write-Host "cold median: $(Median $cold) ms"
Write-Host "warm runs : $($warm -join ', ')"
Write-Host "warm median: $(Median $warm) ms"
