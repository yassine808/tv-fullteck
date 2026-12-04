# home-projectivy.ps1 - make Projectivy Launcher the system HOME, or revert
#
#   powershell -File scripts\device\home-projectivy.ps1            # apply
#   powershell -File scripts\device\home-projectivy.ps1 -Revert    # back to the vendor launcher
#   powershell -File scripts\device\home-projectivy.ps1 -Status    # read-only check
#   powershell -File scripts\device\home-projectivy.ps1 -Reboot    # apply, then reboot
#
# Why this exists:
#   CVTE's CvteHomeManager builds the HOME intent as
#   MAIN + HOME + COMMON_HOME. Projectivy (com.spocky.projengmenu) does not
#   declare COMMON_HOME, so the intent always resolved to the vendor launcher
#   (com.cvte.tv.launcher.haumea) no matter what the user picked.
#   Setting ro.CVT_EN_COMMON_HOME_INTENT=0 in /cdata/project_id/1/cvte.prop
#   removes that category; plain MAIN + HOME then resolves through the
#   preferred activity / HOME role, which this script points at Projectivy.
#
#   That alone fixes the HOME key but not the boot. The framework starts the
#   home activity ~0.3 s after ssm_user_starting and ~3 s BEFORE user 0 is
#   unlocked, and at that moment only directBootAware HOME activities are
#   candidates. Projectivy is not directBootAware, so the vendor launcher won
#   the early resolution and painted the first frame of every boot.
#
#   com.halah.homebridge closes that gap. It is a privileged system app in
#   /system/priv-app with a directBootAware HOME activity at intent-filter
#   priority 1000. It wins the locked-phase resolution, shows nothing (its
#   window is transparent and non-focusable), and forwards to Projectivy as
#   soon as the user is unlocked. Because it also wins the post-unlock
#   resolution, it forwards again on every HOME press - the round trip is a
#   few milliseconds and invisible, and keys keep reaching Projectivy because
#   the bridge window is not focusable.
#
#   The vendor launcher stays installed and enabled as a fallback; if
#   Projectivy is ever removed the bridge hands HOME to it instead.
#
# Undo: run with -Revert, then reboot. Nothing else on the TV is modified.

param(
    [switch]$Revert,
    [switch]$Status,
    [switch]$Reboot,
    [string]$Serial = ''
)

$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path   # repo root: scripts live in scripts\<group>\

$adbCandidates = @(
    (Join-Path $root '..\tools\platform-tools\adb.exe'),
    (Join-Path $root '..\tools\android-sdk\platform-tools\adb.exe')
)
$adb = $adbCandidates | Where-Object { Test-Path $_ } | Select-Object -First 1
if (-not $adb) { throw "adb not found (looked in: $($adbCandidates -join ', '))" }

$projPkg     = 'com.spocky.projengmenu'
$projHome    = 'com.spocky.projengmenu/.ui.home.MainActivity'
$vendorPkg   = 'com.cvte.tv.launcher.haumea'
$vendorHome  = 'com.cvte.tv.launcher.haumea/.ui.home.HomeActivity'
$propFile    = '/cdata/project_id/1/cvte.prop'
$propLine    = 'ro.CVT_EN_COMMON_HOME_INTENT'

$bridgePkg   = 'com.halah.homebridge'
$bridgeHome  = 'com.halah.homebridge/.BootHomeActivity'
$bridgeDir   = '/system/priv-app/HomeBridge'
$bridgeApk   = Join-Path $root 'apps\homebridge\homebridge.apk'

if (-not $Serial) {
    $lines = @(& $adb devices | Select-Object -Skip 1 | Where-Object { $_ -match '^\S+\s+device' })
    if ($lines.Count -eq 0) { Write-Host "no adb device connected" -ForegroundColor Red; exit 1 }
    $Serial = ($lines[0] -split '\s+')[0]
}

function Sh($cmd) { (& $adb -s $Serial shell $cmd) -join "`n" }

& $adb -s $Serial connect $Serial | Out-Null
# A bare `adb wait-for-device` blocks forever on a stale DHCP lease, so the
# read-only mode below would hang instead of reporting. Bound the wait.
$deadline = (Get-Date).AddSeconds(20)
do {
    $devState = ((& $adb -s $Serial get-state 2>$null) -join '').Trim()
    if ($devState -eq 'device') { break }
    Start-Sleep -Milliseconds 500
} while ((Get-Date) -lt $deadline)
if ($devState -ne 'device') { Write-Host "no adb device at $Serial (state '$devState')" -ForegroundColor Red; exit 1 }

# -Status is read-only: `adb root` restarts adbd on the TV, so only the modes
# that write to the device ask for it or refuse to run without it.
if (-not $Status) {
    & $adb -s $Serial root | Out-Null
    Start-Sleep -Seconds 2
    & $adb -s $Serial wait-for-device

    $who = Sh 'id'
    if ($who -notmatch 'uid=0') { Write-Host "REFUSED: adb is not root" -ForegroundColor Red; exit 1 }
}

function Get-BridgeState {
    $path = (Sh "pm path $bridgePkg").Trim()
    if ($path -notmatch '^package:') { return 'absent' }
    $codePath = (Sh "dumpsys package $bridgePkg | grep codePath | head -1").Trim()
    if ($codePath -match '/system/') { return 'system' }
    return 'data'
}

function Show-Status {
    Write-Host ""
    Write-Host "== HOME state ==" -ForegroundColor Cyan
    Write-Host ("prop   {0} = {1}" -f $propLine, (Sh "getprop $propLine").Trim())
    Write-Host ("role   android.app.role.HOME = {0}" -f (Sh 'cmd role get-role-holders android.app.role.HOME').Trim())
    $resolved = (Sh 'cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME') -split "`n" | Select-Object -Last 1
    Write-Host ("HOME   resolves to {0}" -f $resolved.Trim())

    $state = Get-BridgeState
    Write-Host ("bridge {0} ({1})" -f $bridgePkg, $state)
    if ($state -ne 'absent') {
        $prio = (Sh "cmd package query-activities -a android.intent.action.MAIN -c android.intent.category.HOME | grep -B1 '$bridgeHome' | head -1").Trim()
        if ($prio) { Write-Host ("       {0}" -f $prio) }
    }

    $top = (Sh 'dumpsys activity activities | grep topResumedActivity | head -1').Trim()
    Write-Host ("top    {0}" -f $top)
    Write-Host ""
}

if ($Status) { Show-Status; exit 0 }

$target      = if ($Revert) { $vendorHome } else { $projHome }
$targetPkg   = if ($Revert) { $vendorPkg }  else { $projPkg }
$propValue   = if ($Revert) { '1' }          else { '0' }
$label       = if ($Revert) { 'vendor launcher' } else { 'Projectivy Launcher' }

Write-Host "setting HOME to $label ($target)"

# 1. flip the vendor COMMON_HOME category
$current = (Sh "grep '^$propLine=' $propFile").Trim()
if ($current -ne "$propLine=$propValue") {
    Sh "mount -o remount,rw /cdata" | Out-Null
    Sh "sed -i 's|^$propLine=.*$|$propLine=$propValue|' $propFile" | Out-Null
    Sh "sync" | Out-Null
    Sh "mount -o remount,ro /cdata" | Out-Null
    $check = (Sh "grep '^$propLine=' $propFile").Trim()
    if ($check -ne "$propLine=$propValue") {
        Write-Host "FAILED to set $propLine (got '$check')" -ForegroundColor Red
        exit 2
    }
    Write-Host "  $propFile -> $check"
} else {
    Write-Host "  $propFile already $propValue"
}

# 2. install or remove the direct-boot HOME bridge
if ($Revert) {
    if ((Get-BridgeState) -ne 'absent' -or (Sh "ls -d $bridgeDir 2>/dev/null").Trim()) {
        Sh "mount -o remount,rw /" | Out-Null
        Sh "rm -rf $bridgeDir" | Out-Null
        Sh "sync" | Out-Null
        Sh "mount -o remount,ro /" | Out-Null
        Write-Host "  removed $bridgeDir"
    } else {
        Write-Host "  bridge not installed"
    }
} else {
    if (-not (Test-Path $bridgeApk)) {
        Write-Host "FAILED: bridge APK missing at $bridgeApk" -ForegroundColor Red
        Write-Host "        build it with: powershell -File apps\homebridge\build.ps1" -ForegroundColor Red
        exit 2
    }
    Sh "mount -o remount,rw /" | Out-Null
    Sh "mkdir -p $bridgeDir" | Out-Null
    & $adb -s $Serial push $bridgeApk "$bridgeDir/HomeBridge.apk" | Out-Null
    if ($LASTEXITCODE -ne 0) {
        Sh "mount -o remount,ro /" | Out-Null
        Write-Host "FAILED: could not push $bridgeApk to $bridgeDir" -ForegroundColor Red
        exit 2
    }
    Sh "chmod 755 $bridgeDir; chmod 644 $bridgeDir/HomeBridge.apk" | Out-Null
    Sh "chown root:root $bridgeDir $bridgeDir/HomeBridge.apk" | Out-Null
    Sh "restorecon -R $bridgeDir" | Out-Null
    Sh "sync" | Out-Null
    Sh "mount -o remount,ro /" | Out-Null
    $state = Get-BridgeState
    if ($state -eq 'absent') {
        Write-Host "FAILED: bridge APK is in place but the package is not known yet;" -ForegroundColor Yellow
        Write-Host "        it will be picked up on the next reboot." -ForegroundColor Yellow
    } else {
        Write-Host "  installed $bridgeDir ($state)"
    }
}

# 3. point the preferred activity and the HOME role at the chosen launcher
$r = Sh "cmd package set-home-activity $target"
if ($r -notmatch 'Success') { Write-Host "FAILED: set-home-activity: $r" -ForegroundColor Red; exit 2 }
Write-Host "  set-home-activity -> $target"

$role = (Sh 'cmd role get-role-holders android.app.role.HOME').Trim()
if ($role -ne $targetPkg) {
    Sh "cmd role add-role-holder android.app.role.HOME $targetPkg" | Out-Null
    $role = (Sh 'cmd role get-role-holders android.app.role.HOME').Trim()
}
Write-Host "  HOME role holder -> $role"

Show-Status

if ($Reboot) {
    Write-Host ""
    Write-Host "rebooting..."
    & $adb -s $Serial reboot | Out-Null
    Start-Sleep -Seconds 45
    & $adb -s $Serial wait-for-device
    Show-Status
} elseif (-not $Revert) {
    Write-Host "reboot the TV to pick up the bridge." -ForegroundColor Yellow
}
