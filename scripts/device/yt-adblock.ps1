<#
    yt-adblock.ps1 - control the YouTube TV ad blocker that runs ON THE TV.

    Since 2026-11-29 the PC is not involved at runtime. The TV runs:
        /data/local/yt-adblock/yt_adblock.sh   supervisor + fail-open watchdog
        /data/local/yt-adblock/mitm.dex        the Mitm proxy (app_process, 127.0.0.1:8080)
        /data/local/yt-adblock/base-labca.apk  CA-patched YouTube base.apk (bind-mounted)
    and only the YouTube TV uid is redirected (uid policy routing + realm match),
    so no other app can ever lose network because of the blocker.

    Usage:
        .\yt-adblock.ps1 deploy        # build dex, push all files, (re)start the service
        .\yt-adblock.ps1 start         # turn the blocker on (starts service if needed)
        .\yt-adblock.ps1 stop          # turn it off: rules removed, proxy stopped, apk unmounted
        .\yt-adblock.ps1 status
        .\yt-adblock.ps1 install-boot  # copy service into /system so it starts at every boot
#>

param(
    [Parameter(Position = 0)]
    [ValidateSet('deploy', 'start', 'stop', 'status', 'install-boot')]
    [string]$Action = 'status',

    [string]$Serial = '192.168.1.45:5555'   # DHCP lease, check adb devices
)

$ErrorActionPreference = 'Stop'

$root     = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path   # repo root: scripts live in scripts\<group>\
# adb: ..\tools\platform-tools first, then the SDK copy (the one present on
# this machine), then PATH.
$AdbCandidates = @(
    (Join-Path $root '..\tools\platform-tools\adb.exe'),
    (Join-Path $root '..\tools\android-sdk\platform-tools\adb.exe')
)
$Adb = $AdbCandidates | Where-Object { Test-Path $_ } | Select-Object -First 1
if (-not $Adb) {
    $cmd = Get-Command adb -ErrorAction SilentlyContinue
    if ($cmd) { $Adb = $cmd.Source }
}
if (-not $Adb) {
    throw "adb not found. Looked for: $($AdbCandidates -join ', ') and 'adb' on PATH."
}
# JDK 21: JAVA_HOME, the machine's JDK, then the Adoptium default. d8.bat needs
# java on PATH, so the resolved bin is always prepended.
$JavaCandidates = @($env:JAVA_HOME, 'C:\Android\jdk-21.0.13+9',
    'C:\Program Files\Eclipse Adoptium\jdk-21.0.13.10002-hotspot') | Where-Object { $_ }
$JavaHome = $JavaCandidates | Where-Object { Test-Path (Join-Path $_ 'bin\javac.exe') } | Select-Object -First 1
if (-not $JavaHome) {
    throw "javac not found. Set JAVA_HOME to a JDK 21 (looked at: $($JavaCandidates -join ', '))."
}
$env:JAVA_HOME = $JavaHome
$env:PATH      = "$JavaHome\bin;$env:PATH"
$D8       = Join-Path $root '..\tools\android-sdk\build-tools\35.0.0\d8.bat'
$ProxyDir = Join-Path $root 'yt-inspect\proxy'
$DevDir   = Join-Path $root 'yt-inspect\device'
$Remote   = '/data/local/yt-adblock'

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
    if ($id -notmatch 'uid=0') { throw "adb root shell not available on $Serial ($id)" }
}

function Service-Running {
    $r = Sh "p=`$(cat $Remote/service.pid 2>/dev/null); grep -q yt_adblock /proc/`$p/cmdline 2>/dev/null && echo yes"
    return ($r -eq 'yes')
}

function Stop-Supervisor {
    Sh "p=`$(cat $Remote/service.pid 2>/dev/null); grep -q yt_adblock /proc/`$p/cmdline 2>/dev/null && kill `$p; rm -f $Remote/service.pid" | Out-Null
    Sh "for p in `$(pidof app_process); do grep -q Mitm /proc/`$p/cmdline && kill `$p; done" | Out-Null
    Start-Sleep -Seconds 1
}

function Start-Service {
    if (Service-Running) { Write-Host 'service: already running'; Start-Sleep -Seconds 10; return }
    $script = if ((Sh 'ls /system/bin/yt_adblock.sh 2>/dev/null')) { '/system/bin/yt_adblock.sh' } else { "$Remote/yt_adblock.sh" }
    if (-not (Sh "ls $script 2>/dev/null")) { throw "missing $script - run deploy (or install-boot) first" }
    Sh "nohup setsid /system/bin/sh $script >/dev/null 2>&1 < /dev/null &" | Out-Null
    Start-Sleep -Seconds 10
    Write-Host "service: started ($script)"
    if (-not (Service-Running)) { Write-Warning "supervisor did not come up - check $Remote/proxy.log" }
}

function Do-Status { Write-Host (Sh "sh $Remote/yt_adblock.sh status") }

function Do-Deploy {
    Connect-Device
    if (-not (Get-Command javac -ErrorAction SilentlyContinue)) { throw "javac not found: install JDK 21 and set JAVA_HOME (looked in $JavaHome)" }
    if (-not (Test-Path $D8)) { throw "d8 not found at $D8" }
    $Chain   = Join-Path $ProxyDir 'certs3\chain.pem'
    $LeafKey = Join-Path $ProxyDir 'certs3\leaf.key'
    if (-not (Test-Path $Chain)) { throw "missing $Chain" }
    if (-not (Test-Path $LeafKey)) { throw "missing $LeafKey - the private key is not in git; restore it next to certs3\chain.pem" }
    New-Item -ItemType Directory -Force "$ProxyDir\ac2", "$ProxyDir\ao2" | Out-Null
    & javac --release 8 -nowarn -d "$ProxyDir\ac2" "$ProxyDir\src\Mitm.java"
    if ($LASTEXITCODE -ne 0) { throw 'javac failed' }
    # only this build's classes: a stale class left in ac2 must not reach the dex
    $cls = (Get-ChildItem "$ProxyDir\ac2\Mitm*.class").FullName
    if (-not $cls) { throw 'javac produced no Mitm classes' }
    $prev = $ErrorActionPreference; $ErrorActionPreference = 'SilentlyContinue'
    & $D8 --min-api 26 --output "$ProxyDir\ao2" $cls
    $ErrorActionPreference = $prev
    if ($LASTEXITCODE -ne 0) { throw 'd8 failed' }

    Sh "touch $Remote/disabled" | Out-Null          # let the running service stand down
    Start-Sleep -Seconds 7
    # stop it before overwriting yt_adblock.sh: sh reads a script lazily, so
    # replacing the file under a running supervisor feeds it garbage
    Stop-Supervisor
    Sh "mkdir -p $Remote/certs $Remote/dump" | Out-Null
    Push "$ProxyDir\ao2\classes.dex" "$Remote/mitm.dex"
    $localDex  = (Get-FileHash "$ProxyDir\ao2\classes.dex" -Algorithm SHA256).Hash.ToLower()
    $remoteDex = (Sh "sha256sum $Remote/mitm.dex 2>/dev/null").Split(' ')[0].ToLower()
    if ($remoteDex -ne $localDex) { throw "dex hash mismatch after push: local=$localDex remote=$remoteDex" }
    Push "$ProxyDir\certs3\chain.pem" "$Remote/certs/chain.pem"
    Push "$ProxyDir\certs3\leaf.key" "$Remote/certs/leaf.key"
    Push "$DevDir\yt_adblock.sh" "$Remote/yt_adblock.sh"
    if (-not (Sh "ls $Remote/base-labca.apk 2>/dev/null")) {
        if (-not (Sh "ls /data/local/tmp/base-labca.apk 2>/dev/null")) {
            throw "no patched YouTube APK: push it to /data/local/tmp/base-labca.apk (or $Remote/base-labca.apk) first"
        }
        Sh "cp /data/local/tmp/base-labca.apk $Remote/base-labca.apk" | Out-Null
        if (-not (Sh "ls $Remote/base-labca.apk 2>/dev/null")) { throw "copy failed: /data/local/tmp/base-labca.apk -> $Remote/base-labca.apk" }
    }
    Sh "chmod 755 $Remote/yt_adblock.sh; chown system:system $Remote/base-labca.apk; chmod 644 $Remote/base-labca.apk; chcon u:object_r:apk_data_file:s0 $Remote/base-labca.apk" | Out-Null
    # restart the supervisor so it runs the new script and the new dex
    Sh "rm -f $Remote/disabled" | Out-Null
    Start-Service
    Do-Status
}

function Do-Start {
    Connect-Device
    Sh "rm -f $Remote/disabled" | Out-Null
    Start-Service
    Do-Status
}

function Do-Stop {
    Connect-Device
    $script = if ((Sh "ls $Remote/yt_adblock.sh 2>/dev/null")) { "$Remote/yt_adblock.sh" } else { '/system/bin/yt_adblock.sh' }
    if (-not (Sh "ls $script 2>/dev/null")) { throw "missing yt_adblock.sh (deploy or install-boot first) - cannot remove the redirect" }
    Sh "touch $Remote/disabled" | Out-Null
    Start-Sleep -Seconds 7
    # the flag is only read by a live supervisor: clean up directly too, or the
    # redirect keeps sending YouTube to a dead proxy when the supervisor is gone
    Sh "sh $script off" | Out-Null
    Write-Host 'blocker off - YouTube runs stock'
    Do-Status
}

function Do-InstallBoot {
    Connect-Device
    Sh 'true' | Out-Null; $prev = $ErrorActionPreference; $ErrorActionPreference = 'SilentlyContinue'; & $Adb -s $Serial remount 2>&1 | Out-Null; $ErrorActionPreference = $prev
    Push "$DevDir\yt_adblock.sh" /system/bin/yt_adblock.sh
    Push "$DevDir\yt_adblock.rc" /system/etc/init/yt_adblock.rc
    Sh 'chown root:shell /system/bin/yt_adblock.sh; chmod 755 /system/bin/yt_adblock.sh; chmod 644 /system/etc/init/yt_adblock.rc; chcon u:object_r:system_file:s0 /system/bin/yt_adblock.sh /system/etc/init/yt_adblock.rc' | Out-Null
    Write-Host (Sh 'ls -laZ /system/bin/yt_adblock.sh /system/etc/init/yt_adblock.rc')
    Write-Host 'installed: starts at every boot (on sys.boot_completed=1). Remove both files to undo.'
}

switch ($Action) {
    'deploy'       { Do-Deploy }
    'start'        { Do-Start }
    'stop'         { Do-Stop }
    'status'       { Do-Status }
    'install-boot' { Do-InstallBoot }
}
