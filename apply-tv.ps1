# apply-tv.ps1 - put everything in this repo onto the TV in one go.
#
# WRITES TO THE DEVICE (adb root, /system remount). Steps, each skipped when the
# TV already has the same bytes:
#   1. launcher   apps\launcher\tvhome.apk        -> adb install -r  (com.tvhome.modern)
#   2. screensaver apps\tv-sources-app\tv-sources.apk -> adb install -r (com.local.tvsources)
#   3. homebridge apps\homebridge\homebridge.apk  -> /system/priv-app/HomeBridge (takes effect at reboot)
#   4. YouTube ad blocker: yt-inspect\device\yt_adblock.sh -> /system/bin and
#      /data/local/yt-adblock, then scripts\device\yt-adblock.ps1 deploy (proxy
#      dex, certs, supervisor). The proxy step is skipped with a warning when
#      certs3\leaf.key or the patched base-labca.apk is absent.
#   5. boot services: keep_music (Spotify keeps playing on HOME), power_key (Reglages >
#      Alimentation), yt_adblock.rc; then the TV settings the home relies on: idle screen
#      com.tvhome.modern/.IdleDream, media-session listener, usage stats
#      no start-up film (bootvideo_on.rc removed); projectivy_guard.sh enables the remote pointer
#   6. system ad blocker: scripts\device\adblock.ps1 deploy (hosts bind-mount + Settings switch)
# Every replaced file is first copied to /data/local/tmp/apply-prev/ on the TV.
#
# Usage:
#   powershell -File apply-tv.ps1                      # build the apps, apply, verify
#   powershell -File apply-tv.ps1 -NoBuild             # use the APKs already in the repo
#   powershell -File apply-tv.ps1 -Reboot              # also reboot and check the boot
#   powershell -File apply-tv.ps1 -Serial 192.168.42.2:5555
#
# Revert: README.md, entry "apply-tv.ps1" (2026-12-01): each step's previous file is in
# /data/local/tmp/apply-prev/, and scripts\device\adblock.ps1 revert removes the hosts block.
param(
    [string]$Serial = '192.168.1.81:5555',   # DHCP lease, moves; the script searches the LAN if it does not answer
    [switch]$NoBuild,
    [switch]$Reboot
)
$ErrorActionPreference = 'Stop'

$root = $PSScriptRoot
$adb  = Join-Path $root '..\tools\platform-tools\adb.exe'
if (-not (Test-Path $adb)) {
    $adbSdk = Join-Path $root '..\tools\android-sdk\platform-tools\adb.exe'
    if (Test-Path $adbSdk) { $adb = $adbSdk }
    else { throw "adb not found at $adb or $adbSdk" }
}
$prevDir = '/data/local/tmp/apply-prev'

function Sh([string]$Cmd) {
    $p = $ErrorActionPreference; $ErrorActionPreference = 'SilentlyContinue'
    try { $o = & $adb -s $Serial shell $Cmd 2>&1 } finally { $ErrorActionPreference = $p }
    return (@($o | Where-Object { $_ -isnot [System.Management.Automation.ErrorRecord] }) -join "`n").Trim()
}
function Adb {
    $p = $ErrorActionPreference; $ErrorActionPreference = 'SilentlyContinue'
    try { $o = & $adb -s $Serial @args 2>&1 } finally { $ErrorActionPreference = $p }
    return (@($o | ForEach-Object { "$_" }) -join "`n").Trim()
}
function Step([string]$t) { Write-Host ''; Write-Host "=== $t ===" -ForegroundColor Cyan }
function LocalHash([string]$f) { (Get-FileHash $f -Algorithm SHA256).Hash.ToLower() }
function DevHash([string]$f) { ((Sh "sha256sum $f 2>/dev/null") -split '\s+')[0] }
function Wait-Device([int]$Seconds) {
    $deadline = (Get-Date).AddSeconds($Seconds)
    do {
        # adb writes "device not found" to stderr; under 'Stop' that would throw in PS 5.1
        $p = $ErrorActionPreference; $ErrorActionPreference = 'SilentlyContinue'
        try {
            & $adb connect $Serial 2>&1 | Out-Null
            $st = ((& $adb -s $Serial get-state 2>&1 | ForEach-Object { "$_" }) -join '').Trim()
        } finally { $ErrorActionPreference = $p }
        if ($st -eq 'device') { return $true }
        Start-Sleep -Seconds 2
    } while ((Get-Date) -lt $deadline)
    return $false
}

# The DHCP lease moves (.22, .45, .81 so far): if the TV is not at -Serial, look for
# the one host on the PC's /24 that answers on 5555 and is a SMART_TV.
function Find-Tv {
    # the adapter with the default route is the home LAN (not a VPN or the TV cable)
    $ip = @((Get-NetIPConfiguration -ErrorAction SilentlyContinue |
        Where-Object { $_.IPv4DefaultGateway }).IPv4Address.IPAddress) | Select-Object -First 1
    if (-not $ip) { return $null }
    $net = $ip -replace '\.\d+$', ''
    $probes = foreach ($i in 1..254) {
        $c = New-Object Net.Sockets.TcpClient
        [pscustomobject]@{ Host = "$net.$i"; Client = $c; Task = $c.ConnectAsync("$net.$i", 5555) }
    }
    Start-Sleep -Milliseconds 2500
    $open = @($probes | Where-Object { $_.Task.Status -eq 'RanToCompletion' } | ForEach-Object { $_.Host })
    $probes | ForEach-Object { $_.Client.Close() }
    foreach ($h in $open) {
        $script:Serial = "${h}:5555"
        if ((Wait-Device 6) -and (Sh 'getprop ro.product.model') -eq 'SMART_TV') { return $script:Serial }
    }
    return $null
}

# ---------------------------------------------------------------- connect
Step 'connect'
if (-not (Wait-Device 15)) {
    Write-Host "no answer at $Serial; searching the network for the TV"
    if (-not (Find-Tv)) { throw 'TV not found on the network: is it on? (adb devices)' }
}
if ((Sh 'id') -notmatch 'uid=0') {
    Adb root | Out-Null
    Start-Sleep -Seconds 2
    if (-not (Wait-Device 20)) { throw 'TV dropped after adb root' }
}
if ((Sh 'id') -notmatch 'uid=0') { throw 'adb is not root on the TV' }
Write-Host ("TV {0}, boot_completed={1}" -f $Serial, (Sh 'getprop sys.boot_completed'))
Sh "mkdir -p $prevDir" | Out-Null

# ---------------------------------------------------------------- build
if (-not $NoBuild) {
    Step 'build'
    foreach ($b in 'apps\launcher\build.ps1', 'apps\tv-sources-app\build.ps1', 'apps\homebridge\build.ps1') {
        Write-Host "building $b"
        & powershell -NoProfile -ExecutionPolicy Bypass -File (Join-Path $root $b) | Out-Null
        if ($LASTEXITCODE -ne 0) { throw "$b failed" }
    }
}

# ---------------------------------------------------------------- apps
function Install-App([string]$Pkg, [string]$Apk) {
    Step "app $Pkg"
    $path = (Sh "pm path $Pkg") -replace '^package:', ''
    if ($path -and (DevHash $path) -eq (LocalHash $Apk)) { Write-Host 'already up to date'; return }
    if ($path) { Sh "cp -f $path $prevDir/$Pkg.apk" | Out-Null; Write-Host "previous APK kept as $prevDir/$Pkg.apk" }
    $r = Adb install -r -d $Apk
    Write-Host $r
    if ($r -notmatch 'Success') { throw "install of $Pkg failed (a signature mismatch means the TV's copy was signed with another key)" }
    Write-Host ((Sh "dumpsys package $Pkg | grep -m2 -E 'versionCode|versionName'") -replace '\s+', ' ')
}
Install-App 'com.tvhome.modern'   (Join-Path $root 'apps\launcher\tvhome.apk')
Install-App 'com.local.tvsources' (Join-Path $root 'apps\tv-sources-app\tv-sources.apk')

# ---------------------------------------------------------------- /system files
$needReboot = $false
function Remount {
    Adb remount | Out-Null
    if ((Sh 'touch /system/.apply-rw && rm /system/.apply-rw && echo RW') -ne 'RW') { throw '/system is not writable (adb remount failed)' }
}
function Push-System([string]$Local, [string]$Dest, [string]$Mode, [string]$Owner) {
    if ((DevHash $Dest) -eq (LocalHash $Local)) { Write-Host "$Dest already up to date"; return $false }
    Remount
    $name = ($Dest -replace '/', '_').TrimStart('_')
    Sh "[ -f $Dest ] && cp -f $Dest $prevDir/$name" | Out-Null
    Adb push $Local "/data/local/tmp/apply.stage" | Out-Null
    if ((DevHash '/data/local/tmp/apply.stage') -ne (LocalHash $Local)) { throw "staged copy of $Local does not match" }
    Sh "mkdir -p `$(dirname $Dest); cp -f /data/local/tmp/apply.stage $Dest; rm -f /data/local/tmp/apply.stage; chown $Owner $Dest; chmod $Mode $Dest; chcon u:object_r:system_file:s0 $Dest; sync" | Out-Null
    if ((DevHash $Dest) -ne (LocalHash $Local)) { throw "$Dest does not match after the copy" }
    Write-Host "$Dest updated (previous copy: $prevDir/$name)"
    return $true
}

Step 'homebridge (priv-app)'
if (Push-System (Join-Path $root 'apps\homebridge\homebridge.apk') '/system/priv-app/HomeBridge/HomeBridge.apk' '644' 'root:root') {
    $needReboot = $true
    Write-Host 'takes effect at the next boot'
}

Step 'YouTube ad blocker script'
$yt = Join-Path $root 'yt-inspect\device\yt_adblock.sh'
$ytNew = Push-System $yt '/system/bin/yt_adblock.sh' '755' 'root:shell'
# yt-adblock.ps1 stop runs the /data copy with "off": an old copy without that mode
# would start a second supervisor instead, so keep the two in step.
if ((DevHash '/data/local/yt-adblock/yt_adblock.sh') -ne (LocalHash $yt)) {
    Sh "[ -f /data/local/yt-adblock/yt_adblock.sh ] && cp -f /data/local/yt-adblock/yt_adblock.sh $prevDir/data_yt_adblock.sh" | Out-Null
    Adb push $yt '/data/local/yt-adblock/yt_adblock.sh' | Out-Null
    Sh 'chmod 755 /data/local/yt-adblock/yt_adblock.sh' | Out-Null
    $ytNew = $true
}
if ($ytNew) {
    # init owns the service: stop it, clear the rules, start it again
    Sh 'stop yt_adblock; sleep 1; for p in $(pidof sh); do tr "\0" " " < /proc/$p/cmdline 2>/dev/null | grep -q "yt_adblock\.sh $" && kill $p; done; sh /system/bin/yt_adblock.sh off; start yt_adblock' | Out-Null
    Start-Sleep -Seconds 8
    Write-Host 'supervisor restarted'
}
Write-Host (Sh 'sh /system/bin/yt_adblock.sh status')

# The supervisor alone does not block ads: it needs the MITM dex, the lab CA and
# the patched base.apk. deploy builds the dex from src\Mitm.java and pushes all
# three, then verifies the dex hash read back from the TV.
$ytKey = Join-Path $root 'yt-inspect\proxy\certs3\leaf.key'
$ytApk = Sh 'ls /data/local/yt-adblock/base-labca.apk /data/local/tmp/base-labca.apk 2>/dev/null'
if ((Test-Path $ytKey) -and $ytApk) {
    & powershell -NoProfile -ExecutionPolicy Bypass -File (Join-Path $root 'scripts\device\yt-adblock.ps1') deploy -Serial $Serial
    if ($LASTEXITCODE -ne 0) { throw 'yt-adblock deploy failed' }
} else {
    Write-Warning 'YouTube proxy not deployed: need yt-inspect\proxy\certs3\leaf.key and a patched base-labca.apk on the TV. YouTube shows ads until then.'
}

# ---------------------------------------------------------------- boot services
Step 'boot services'
$rc = Join-Path $root 'vendor-rc'
foreach ($f in @(
        @('keep_music.rc', '/system/etc/init/keep_music.rc', '644', 'root:root'),
        @('performance_config.xml', '/system/etc/performance_config.xml', '644', 'root:root'))) {
    if (Push-System (Join-Path $rc $f[0]) $f[1] $f[2] $f[3]) { $needReboot = $true }
}
Push-System (Join-Path $root 'yt-inspect\device\yt_adblock.rc') '/system/etc/init/yt_adblock.rc' '644' 'root:root' | Out-Null
$pk = (Push-System (Join-Path $rc 'power_key.sh') '/system/bin/power_key.sh' '755' 'root:shell')
$pk = (Push-System (Join-Path $rc 'power_key.rc') '/system/etc/init/power_key.rc' '644' 'root:root') -or $pk
$running = Sh "for p in `$(pidof sh); do tr '\0' ' ' < /proc/`$p/cmdline 2>/dev/null | grep -q '/power_key\.sh `$' && echo `$p; done"
if ($pk -or -not $running) {
    # stop the old copy (init's or a manual one), then start: init knows the service only after a boot
    Sh "stop power_key 2>/dev/null; for p in `$(pidof sh); do tr '\0' ' ' < /proc/`$p/cmdline 2>/dev/null | grep -q '/power_key\.sh `$' && kill `$p; done" | Out-Null
    Start-Sleep -Seconds 1
    if (Sh 'getprop init.svc.power_key') { Sh 'start power_key' | Out-Null }
    else { Sh 'nohup setsid /system/bin/sh /system/bin/power_key.sh >/dev/null 2>&1 < /dev/null &' | Out-Null }
    Start-Sleep -Seconds 3
}
Write-Host (Sh 'sh /system/bin/power_key.sh status')

Step 'start-up'
# no start-up film (faster to the home): without bootvideo_on.rc the vendor player sees
# service.bootop.type=bootanim and exits at once; nobootanim.rc keeps bootanimation off too
if (Sh 'ls /system/etc/init/bootvideo_on.rc 2>/dev/null') {
    Remount
    Sh "cp -f /system/etc/init/bootvideo_on.rc $prevDir/bootvideo_on.rc; rm -f /system/etc/init/bootvideo_on.rc; sync" | Out-Null
    $needReboot = $true
    Write-Host 'start-up film removed (bootvideo_on.rc kept in apply-prev)'
} else { Write-Host 'no start-up film already' }
Push-System (Join-Path $rc 'projectivy_guard.sh') '/system/bin/projectivy_guard.sh' '755' 'root:shell' | Out-Null

Step 'settings'
$old = Sh 'settings get secure screensaver_components'
if ($old -ne 'com.tvhome.modern/.IdleDream') {
    Sh "echo 'screensaver_components=$old' >> $prevDir/settings.txt" | Out-Null
    Sh 'settings put secure screensaver_components com.tvhome.modern/.IdleDream; settings put secure screensaver_default_component com.tvhome.modern/.IdleDream' | Out-Null
    Write-Host "idle screen: $old -> com.tvhome.modern/.IdleDream"
} else { Write-Host 'idle screen already com.tvhome.modern/.IdleDream' }
Sh 'cmd notification allow_listener com.tvhome.modern/com.tvhome.modern.MediaListener; appops set com.tvhome.modern GET_USAGE_STATS allow; appops set com.tvhome.modern WRITE_SETTINGS allow' | Out-Null
Sh 'pm grant com.tvhome.modern android.permission.RECORD_AUDIO' | Out-Null
Sh 'settings put secure enabled_accessibility_services com.tvhome.modern/com.tvhome.modern.CursorService; settings put secure accessibility_enabled 1' | Out-Null
Write-Host 'media listener, usage stats, write-settings, record-audio (beat) and the remote pointer granted to com.tvhome.modern'

# ---------------------------------------------------------------- system ad blocker
Step 'system ad blocker'
& powershell -NoProfile -ExecutionPolicy Bypass -File (Join-Path $root 'scripts\device\adblock.ps1') deploy -Serial $Serial
if ($LASTEXITCODE -ne 0) { throw 'adblock deploy failed' }

# ---------------------------------------------------------------- reboot / verify
if ($Reboot) {
    Step 'reboot'
    Adb reboot | Out-Null
    Start-Sleep -Seconds 20
    $deadline = (Get-Date).AddSeconds(180)
    $booted = $false
    while ((Get-Date) -lt $deadline) {
        if ((Wait-Device 10) -and (Sh 'getprop sys.boot_completed') -eq '1') { $booted = $true; break }
        Start-Sleep -Seconds 3
    }
    if (-not $booted) { throw "TV did not finish booting within 180 s after the reboot (adb $Serial); check it before re-running" }
    Start-Sleep -Seconds 15
    $needReboot = $false
}

Step 'verify'
Write-Host ('boot_completed : ' + (Sh 'getprop sys.boot_completed'))
Write-Host ('top activity   : ' + (Sh "dumpsys activity activities | grep -m1 topResumedActivity").Trim())
Write-Host ('launcher       : ' + ((Sh "dumpsys package com.tvhome.modern | grep -m1 versionName").Trim()))
Write-Host ('ad blocker     : ' + ((Sh 'sh /system/bin/adblock.sh status') -replace "`n", ' | '))
Write-Host ('yt blocker     : ' + ((Sh 'getprop init.svc.yt_adblock')))
Write-Host ('power button   : ' + ((Sh "sh /system/bin/power_key.sh status | grep -E 'handling|service pid'") -replace "`n", ' | '))
Write-Host ('music on HOME  : ' + ((Sh 'grep -c spotify /cdata/project_id/1/menu_config_xml/performance_config.xml') + ' spotify entries in the vod kill list (0 = kept alive)'))
Write-Host ('idle screen    : ' + (Sh 'settings get secure screensaver_components'))
Write-Host ('doubleclick.net: ' + (Sh 'ping -c1 -W1 doubleclick.net 2>&1 | head -1'))
if ($needReboot) { Write-Host ''; Write-Host 'homebridge changed: reboot the TV (or re-run with -Reboot) for it to load.' -ForegroundColor Yellow }
Write-Host ''
Write-Host 'done.' -ForegroundColor Green
