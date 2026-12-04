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
$Adb      = Join-Path $root '..\tools\platform-tools\adb.exe'
if (-not (Test-Path $Adb)) { throw "adb not found at $Adb" }
$JavaHome = $env:JAVA_HOME
if (-not $JavaHome) { $JavaHome = 'C:\Program Files\Eclipse Adoptium\jdk-21.0.13.10002-hotspot' }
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

function Script-Path {
    # the init service runs /system/bin/yt_adblock.sh when it exists; the
    # /data/local copy is only the fallback. Deploy must write the file that
    # will actually run, or the supervisor keeps the old constants.
    if ((Sh 'ls /system/bin/yt_adblock.sh 2>/dev/null')) { return '/system/bin/yt_adblock.sh' }
    return "$Remote/yt_adblock.sh"
}

function Start-Service {
    if (Service-Running) { Write-Host 'service: already running'; Start-Sleep -Seconds 10; return }
    $script = Script-Path
    Sh "nohup setsid /system/bin/sh $script >/dev/null 2>&1 < /dev/null &" | Out-Null
    Start-Sleep -Seconds 10
    Write-Host "service: started ($script)"
}

function Do-Status { Write-Host (Sh "sh $(Script-Path) status") }

function Do-Deploy {
    Connect-Device
    if (Test-Path (Join-Path $JavaHome 'bin\javac.exe')) {
        $env:JAVA_HOME = $JavaHome
        $env:PATH = "$JavaHome\bin;$env:PATH"
    }
    if (-not (Get-Command javac -ErrorAction SilentlyContinue)) { throw "javac not found: install JDK 21 and set JAVA_HOME (looked in $JavaHome)" }
    if (-not (Test-Path $D8)) { throw "d8 not found at $D8" }
    New-Item -ItemType Directory -Force "$ProxyDir\ac2", "$ProxyDir\ao2" | Out-Null
    & javac --release 8 -nowarn -d "$ProxyDir\ac2" "$ProxyDir\src\Mitm.java"
    if ($LASTEXITCODE -ne 0) { throw 'javac failed' }
    $cls = (Get-ChildItem "$ProxyDir\ac2\*.class").FullName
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
    Push "$ProxyDir\certs3\chain.pem" "$Remote/certs/chain.pem"
    Push "$ProxyDir\certs3\leaf.key" "$Remote/certs/leaf.key"
    Push "$DevDir\yt_adblock.sh" "$Remote/yt_adblock.sh"
    # init runs /system/bin/yt_adblock.sh when it exists; writing only the
    # /data/local copy leaves the boot service on stale constants.
    $script = Script-Path
    if ($script -ne "$Remote/yt_adblock.sh") {
        Sh 'true' | Out-Null; $prev = $ErrorActionPreference; $ErrorActionPreference = 'SilentlyContinue'
        & $Adb -s $Serial remount 2>&1 | Out-Null
        $ErrorActionPreference = $prev
        Push "$DevDir\yt_adblock.sh" $script
        Sh "chmod 755 $script; chown root:shell $script; chcon u:object_r:system_file:s0 $script" | Out-Null
    }
    # the patched base is the only copy with the current lab CA; always replace it
    Push (Join-Path $root 'yt-patch\base-labca.apk') "$Remote/base-labca.apk"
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
    Sh "touch $Remote/disabled" | Out-Null
    Start-Sleep -Seconds 7
    # the flag is only read by a live supervisor: clean up directly too, or the
    # redirect keeps sending YouTube to a dead proxy when the supervisor is gone
    Sh "sh $(Script-Path) off" | Out-Null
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
