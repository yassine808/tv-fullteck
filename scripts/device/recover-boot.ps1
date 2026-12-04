# recover-boot.ps1 - diagnose or repair a TV that stops at the "fullteck" logo.
#
#   powershell -File scripts\device\recover-boot.ps1                  # read-only diagnosis
#   powershell -File scripts\device\recover-boot.ps1 -Scan            # sweep the local /24 for tcp/5555 first
#   powershell -File scripts\device\recover-boot.ps1 -Fix             # repair, then print the state
#   powershell -File scripts\device\recover-boot.ps1 -Fix -Reboot     # repair, then reboot
#   powershell -File scripts\device\recover-boot.ps1 -Serial 192.168.42.2:5555
#
# Why the TV can sit on the logo forever:
#   boot_progress_enable_screen only fires after a HOME activity has painted its
#   first frame. With no enabled HOME resolver, WindowManager logs "No home
#   screen found for Intent { ... HOME, COMMON_HOME }", sys.boot_completed stays
#   empty, and Wi-Fi auto-join (which waits for BOOT_COMPLETED) never runs, so
#   the TV disappears from the LAN. The boot animation is off (nobootanim.rc),
#   so the panel keeps the vendor logo and the TV looks dead.
#
#   eth0 does not wait for BOOT_COMPLETED. Plugging the TV's LAN port into the
#   router hands it a DHCP lease, and adb_guard.sh already lets tcp/5555 in on
#   eth0. A cable to the PC works too: PC at 192.168.42.1/24, a one-client DHCP
#   responder handing out 192.168.42.2, then -Serial 192.168.42.2:5555.
#
# -Fix is the only write mode. Every line it runs prints its own revert:
#   wm size reset                                   revert: wm size 1920x1080
#   wm density reset                                revert: wm density 240
#   cmd display set-user-preferred-display-mode 1920 1080 60
#                                                   revert: pick the old mode
#   setprop persist.vendor.hwc.4kHighRefresh.enable 0   revert: setprop ... ""
#   pm enable --user 0 <home component>             revert: pm disable --user 0
# All five values are the normal state of this TV, so re-running -Fix on a
# healthy unit changes nothing.
#
# Refuses to run -Fix against a serial whose ro.product.model is not SMART_TV,
# because the LAN also hosts devices that answer on 5555.

param(
    [switch]$Scan,
    [switch]$Fix,
    [switch]$Reboot,
    [string]$Serial = ''
)

$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path   # repo root: scripts live in scripts\<group>\
$adbCandidates = @(
    (Join-Path $root '..\tools\platform-tools\adb.exe'),          # D:\Projects\tools, one level above the repo
    (Join-Path $root '..\tools\android-sdk\platform-tools\adb.exe')
)
$adb = $adbCandidates | Where-Object { Test-Path $_ } | Select-Object -First 1
if (-not $adb) { throw "adb not found (looked in: $($adbCandidates -join ', '))" }

$script:Serial = $Serial

function Sh {
    param([string]$Cmd)
    & $adb -s $script:Serial shell $Cmd 2>&1
}

function Get-Model {
    param([string]$Target)
    $m = (& $adb -s $Target shell getprop ro.product.model 2>&1 | Out-String).Trim()
    return $m
}

# ---------------------------------------------------------------- connect ---
Write-Host '=== 1. find the TV ==='
& $adb start-server 2>&1 | Out-Null

if (-not $script:Serial) {
    $cands = @('192.168.1.45', '192.168.1.81', '192.168.1.22', '192.168.42.2', '192.168.1.80')
    foreach ($ip in $cands) { & $adb connect "${ip}:5555" 2>&1 | Out-Null }

    if ($Scan) {
        Write-Host 'scanning the local /24 for tcp/5555 ...'
        $local = Get-NetIPAddress -AddressFamily IPv4 -ErrorAction SilentlyContinue |
            Where-Object { $_.IPAddress -like '192.168.*' -and $_.IPAddress -notlike '192.168.42.*' } |
            Select-Object -First 1
        if ($local) {
            $prefix = ($local.IPAddress -split '\.')[0..2] -join '.'
            foreach ($n in 1..254) {
                $ip = "$prefix.$n"
                $c = New-Object System.Net.Sockets.TcpClient
                try {
                    if ($c.ConnectAsync($ip, 5555).Wait(250) -and $c.Connected) {
                        & $adb connect "${ip}:5555" 2>&1 | Out-Null
                    }
                } catch { }
                $c.Dispose()
            }
        } else {
            Write-Host 'no 192.168.x address on this PC; skipping -Scan'
        }
    }

    $found = $null
    foreach ($line in (& $adb devices)) {
        if ($line -match '^(\S+)\s+device$') {
            $cand = $Matches[1]
            if ($cand -notmatch ':5555$') { continue }        # network transports only
            if ((Get-Model $cand) -eq 'SMART_TV') { $found = $cand; break }
        }
    }
    if (-not $found) {
        Write-Host 'No 5555 host reports ro.product.model=SMART_TV.' -ForegroundColor Yellow
        Write-Host 'Plug the TV LAN port into the router (eth0 DHCP does not wait for boot),'
        Write-Host 'or cable it to the PC at 192.168.42.2 and pass -Serial 192.168.42.2:5555.'
        & $adb devices
        exit 2
    }
    $script:Serial = $found
}

Write-Host "serial: $($script:Serial)"
& $adb -s $script:Serial root 2>&1 | Out-Null
Start-Sleep -Seconds 2
& $adb -s $script:Serial wait-for-device 2>&1 | Out-Null
$model = Get-Model $script:Serial
Write-Host "model:  $model"

# --------------------------------------------------------------- diagnose ---
Write-Host ''
Write-Host '=== 2. boot state (read-only) ==='
$state = @(
    @('boot_completed',      'getprop sys.boot_completed'),
    @('bootanim',            'getprop init.svc.bootanim'),
    @('zygote',              'getprop init.svc.zygote'),
    @('surfaceflinger',      'getprop init.svc.surfaceflinger'),
    @('selinux',             'getenforce'),
    @('wm size',             'wm size'),
    @('wm density',          'wm density'),
    @('panel mode',          'cmd display get-user-preferred-display-mode 2>&1'),
    @('virtualscreen',       'grep -o "virtualscreen[^|]*" /proc/msp/disp0 2>/dev/null'),
    @('gfbg0',               'grep -E "xres,yres|xres_virtual" /proc/msp/gfbg0 2>/dev/null'),
    @('4kHighRefresh',       'getprop persist.vendor.hwc.4kHighRefresh.enable'),
    @('topResumedActivity',  'dumpsys activity activities | grep -m1 topResumedActivity'),
    @('currentFocus',        'dumpsys window | grep -m1 mCurrentFocus')
)
foreach ($row in $state) {
    $val = (Sh $row[1] | Out-String).Trim()
    if (-not $val) { $val = '(empty)' }
    '{0,-20} {1}' -f $row[0], $val
}

Write-Host ''
Write-Host '=== 3. HOME resolvers ==='
$resolvers = Sh 'cmd package query-activities -a android.intent.action.MAIN -c android.intent.category.HOME -c android.intent.category.COMMON_HOME 2>&1 | grep -E "packageName|name="'
if (-not $resolvers) { Write-Host 'NONE - this is the boot hang' -ForegroundColor Red }
else { $resolvers }

Write-Host ''
Write-Host '=== 4. relevant log lines (last 600) ==='
$log = Sh 'logcat -d -b all -t 600 2>/dev/null | grep -iE "no home screen|FATAL EXCEPTION|Watchdog|boot_progress_enable_screen|SystemServer.*BOOT"'
if ($log) { $log } else { Write-Host '(nothing matched)' }

# -------------------------------------------------------------------- fix ---
if ($Fix) {
    if ($model -ne 'SMART_TV') {
        Write-Host ''
        Write-Host "refusing -Fix: model is '$model', not SMART_TV" -ForegroundColor Red
        exit 3
    }
    Write-Host ''
    Write-Host '=== 5. repair ==='

    Write-Host '-- display overrides'
    Sh 'wm size reset'
    Sh 'wm density reset'
    Sh 'cmd display set-user-preferred-display-mode 1920 1080 60 2>&1'
    Sh 'setprop persist.vendor.hwc.4kHighRefresh.enable 0'
    Sh 'grep -o "virtualscreen[^|]*" /proc/msp/disp0 2>/dev/null'

    Write-Host '-- HOME components (missing ones just print an error)'
    foreach ($c in @(
            'com.halah.homebridge/.BootHomeActivity',
            'com.tvhome.modern/.HomeActivity',
            'com.cvte.tv.launcher.haumea/.ui.home.HomeActivity')) {
        $r = (Sh "pm enable --user 0 $c" | Out-String).Trim()
        '{0,-58} {1}' -f $c, $r
    }

    Write-Host '-- ask WindowManager for a HOME activity'
    Sh 'am start -a android.intent.action.MAIN -c android.intent.category.HOME 2>&1'
    Start-Sleep -Seconds 3
    $done = (Sh 'getprop sys.boot_completed' | Out-String).Trim()
    if ($done -eq '1') {
        Write-Host 'sys.boot_completed=1 - the boot finished' -ForegroundColor Green
    } else {
        Write-Host 'sys.boot_completed still empty; see the log lines above' -ForegroundColor Yellow
    }
    Write-Host '-- final state'
    Sh 'wm size'
    Sh 'dumpsys activity activities | grep -m1 topResumedActivity'
}

if ($Reboot) {
    Write-Host ''
    Write-Host '=== 6. reboot ==='
    Sh 'reboot'
    Start-Sleep -Seconds 5
    & $adb disconnect $script:Serial 2>&1 | Out-Null
    Write-Host "rebooted; wait 60 s, then: $adb connect $($script:Serial)"
}

Write-Host ''
Write-Host "done. serial=$($script:Serial)"
