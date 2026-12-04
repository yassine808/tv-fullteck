<#
    adblock.ps1 - install, inspect or remove the system-wide hosts ad blocker.

    The TV runs /system/bin/adblock.sh at every boot. It bind-mounts
    /system/etc/hosts.adblock (stock hosts + 9,850 blocked names) over
    /system/etc/hosts while the launcher setting Reglages > Confidentialite >
    Bloquer les publicites is on, and unmounts it when the setting is off.
    The stock hosts file is never edited, so "off" is instant and revert is clean.

    Usage:
        .\adblock.ps1 deploy    # push the service, build hosts.adblock, start it
        .\adblock.ps1 status    # pref, mount state, active name count, service pid
        .\adblock.ps1 revert    # stop, unmount, delete the files; stock hosts stays

    deploy writes /system (adb remount), so it needs adb root. The TV is left
    read-only again at the end. Revert does not touch /system/etc/hosts.
#>

param(
    [Parameter(Position = 0)]
    [ValidateSet('deploy', 'status', 'revert')]
    [string]$Action = 'status',

    [string]$Serial = '192.168.1.45:5555'   # DHCP lease, check adb devices
)

$ErrorActionPreference = 'Stop'

$root = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$adbCandidates = @(
    (Join-Path $root '..\tools\platform-tools\adb.exe'),
    (Join-Path $root '..\tools\android-sdk\platform-tools\adb.exe'),
    'C:\Android\Sdk\platform-tools\adb.exe'
)
$Adb = $adbCandidates | Where-Object { Test-Path $_ } | Select-Object -First 1
if (-not $Adb) { throw "adb not found (looked in: $($adbCandidates -join ', '))" }

$DevDir  = Join-Path $root 'vendor-rc'
$Remote  = '/data/local/adblock'
$Bin     = '/system/bin/adblock.sh'
$Rc      = '/system/etc/init/adblock.rc'
$Base    = '/system/etc/hosts.base'
$On      = '/system/etc/hosts.adblock'
$TmpList = '/data/local/tmp/hosts.blocklist'

function Sh([string]$Cmd) {
    $prev = $ErrorActionPreference; $ErrorActionPreference = 'SilentlyContinue'
    try { $o = & $Adb -s $Serial shell $Cmd 2>&1 } finally { $ErrorActionPreference = $prev }
    return (@($o | Where-Object { $_ -isnot [System.Management.Automation.ErrorRecord] }) | Out-String).Trim()
}

function Push([string]$Local, [string]$Dest) {
    $prev = $ErrorActionPreference; $ErrorActionPreference = 'SilentlyContinue'
    try { & $Adb -s $Serial push $Local $Dest 2>&1 | Out-Null } finally { $ErrorActionPreference = $prev }
    if ($LASTEXITCODE -ne 0) { throw "push failed: $Local" }
}

function Connect-Device {
    & $Adb connect $Serial | Out-Null
    $id = Sh 'id'
    if ($id -notmatch 'uid=0') {
        & $Adb -s $Serial root 2>&1 | Out-Null
        Start-Sleep -Seconds 2
        & $Adb connect $Serial | Out-Null
        $id = Sh 'id'
    }
    if ($id -notmatch 'uid=0') { throw "adb root shell not available on $Serial ($id)" }
}

function Remount-Rw {
    $prev = $ErrorActionPreference; $ErrorActionPreference = 'SilentlyContinue'
    try { $o = & $Adb -s $Serial remount 2>&1 } finally { $ErrorActionPreference = $prev }
    if ((Sh 'touch /system/.adblock-rw && rm /system/.adblock-rw && echo RW') -ne 'RW') {
        throw "could not remount /system read-write: $o"
    }
}

function Stop-Service {
    # stop the init service first: without this, init respawns a killed
    # non-oneshot service while the files are being replaced
    Sh "stop adblock" | Out-Null
    Sh "for p in `$(pidof sh); do tr '\0' ' ' < /proc/`$p/cmdline 2>/dev/null | grep -q '/adblock\.sh' && kill `$p; done; rm -f $Remote/service.pid" | Out-Null
    Start-Sleep -Seconds 1
}

function Start-Service {
    if (Sh "getprop init.svc.adblock") {
        Sh "start adblock" | Out-Null
        Start-Sleep -Seconds 3
        Write-Host 'service: started (init)'
    } else {
        $script = if (Sh "ls $Bin 2>/dev/null") { $Bin } else { "$Remote/adblock.sh" }
        Sh "nohup setsid /system/bin/sh $script >/dev/null 2>&1 < /dev/null &" | Out-Null
        Start-Sleep -Seconds 3
        Write-Host "service: started ($script)"
    }
}

function Unmount-Hosts {
    Sh "grep -q ' /system/etc/hosts ' /proc/mounts && { umount /system/etc/hosts 2>/dev/null || umount -l /system/etc/hosts; }" | Out-Null
    Start-Sleep -Milliseconds 500
}

function Do-Status {
    $prev = $ErrorActionPreference; $ErrorActionPreference = 'SilentlyContinue'
    try { $state = ((& $Adb -s $Serial get-state 2>&1) -join ' ').Trim() } finally { $ErrorActionPreference = $prev }
    if ($state -ne 'device') {
        Write-Host "adblock: TV not reachable at $Serial (adb state '$state')"
        exit 2
    }
    if (-not (Sh "ls $Bin 2>/dev/null")) {
        Write-Host 'adblock: not installed on the TV'
        Write-Host ("hosts.adblock: " + (Sh "ls -l $On 2>/dev/null"))
        return
    }
    Write-Host (Sh "sh $Bin status")
    Write-Host ("pref xml     : " + (Sh "grep -o 'name=`"adblock`" value=`"[0-9]*`"' /data/data/com.tvhome.modern/shared_prefs/settings.xml 2>/dev/null"))
}

function Do-Deploy {
    Connect-Device
    Remount-Rw

    Stop-Service
    Unmount-Hosts

    # Capture the stock file only when the target is really stock. A mounted
    # blocklist is ~9.9k lines; the stock file is a few dozen.
    $stockLines = [int](Sh "wc -l < /system/etc/hosts")
    if ($stockLines -gt 1000) { throw "refusing to capture /system/etc/hosts ($stockLines lines): unmount failed" }
    Sh "cp -f /system/etc/hosts $Base" | Out-Null
    # cat would glue the first blocklist line onto the last stock line if the
    # stock file does not end with a newline; make it end with one.
    Sh "[ -n `"`$(tail -c 1 $Base)`" ] && echo >> $Base" | Out-Null
    $stockLines = [int](Sh "wc -l < $Base")

    Push (Join-Path $DevDir 'hosts.blocklist') $TmpList
    Push (Join-Path $DevDir 'adblock.sh') $Bin
    Push (Join-Path $DevDir 'adblock.rc') $Rc

    $built = Sh "cat $Base $TmpList > $On && wc -l < $On"
    if (-not ($built -match '^\d+$')) { throw "could not build $On ($built)" }
    $want = [int]$stockLines + [int](Sh "wc -l < $TmpList")
    if ([int]$built -ne $want) { throw "$On has $built lines, expected $want" }

    Sh "chown root:root $Base $On $Bin $Rc; chmod 644 $Base $On $Rc; chmod 755 $Bin; chcon u:object_r:system_file:s0 $Base $On $Bin $Rc; sync" | Out-Null
    $syntax = Sh "sh -n $Bin && echo SYNTAX_OK"
    if ($syntax -ne 'SYNTAX_OK') { throw "adblock.sh syntax check failed: $syntax" }

    Start-Service
    Sh "mount -o ro,remount /" | Out-Null
    Write-Host ("hosts.base   : $stockLines lines")
    Write-Host ("hosts.adblock: $built lines")
    Do-Status
}

function Do-Revert {
    Connect-Device
    Remount-Rw
    Stop-Service
    Unmount-Hosts
    Sh "rm -f $Bin $Rc $On $Base; rm -rf $Remote; sync" | Out-Null
    Sh "mount -o ro,remount /" | Out-Null
    $lines = Sh "wc -l < /system/etc/hosts"
    Write-Host "removed adblock files; /system/etc/hosts is stock ($lines lines)"
    $left = Sh "grep -c ' /system/etc/hosts ' /proc/mounts"
    Write-Host ("leftover mount: " + $left)
    if ($left -ne '0') { Write-Host 'a lazy mount is still in place: reboot the TV to drop it' }
}

switch ($Action) {
    'deploy' { Do-Deploy }
    'status' { Do-Status }
    'revert' { Do-Revert }
}
