# mirror.ps1 - show the TV screen in a window on this PC, over adb, with scrcpy.
#
# Finds the TV itself: tries -Serial, then scans the PC's /24 for the one host that
# answers on port 5555 and reports ro.product.model=SMART_TV (the DHCP lease moves).
# Finds scrcpy at ..\tools\scrcpy\scrcpy.exe or on PATH, and downloads the latest
# official win64 build into ..\tools\scrcpy when it is missing.
#
# Does not write to the TV. scrcpy pushes its own server to /data/local/tmp and
# removes it when it exits; nothing else on the device changes.
#
# Usage:
#   powershell -File mirror.ps1                       # find the TV, mirror at 2 Mbit/s
#   powershell -File mirror.ps1 -BitRate 8            # more quality (direct cable)
#   powershell -File mirror.ps1 -NoAudio              # video only
#   powershell -File mirror.ps1 -Serial 192.168.42.2:5555
#   powershell -File mirror.ps1 -NoDownload           # never fetch scrcpy
#
# Close the window or press Ctrl+C to stop. The TV keeps running.

param(
    [string]$Serial = '192.168.1.81:5555',   # DHCP lease, moves; the script searches the LAN if it does not answer
    [int]$BitRate = 2,                        # Mbit/s; Wi-Fi tops out near 2-3, the cable takes 8+
    [int]$MaxFps = 30,
    [string]$Title = 'TV-E6W',
    [switch]$NoAudio,
    [switch]$NoDownload
)

$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$adb = Join-Path $root '..\tools\platform-tools\adb.exe'
if (-not (Test-Path $adb)) {
    $adbSdk = Join-Path $root '..\tools\android-sdk\platform-tools\adb.exe'
    if (Test-Path $adbSdk) { $adb = $adbSdk }
    else { throw "adb not found at $adb or $adbSdk" }
}

function Sh([string]$Cmd) {
    $p = $ErrorActionPreference; $ErrorActionPreference = 'SilentlyContinue'
    try { $o = & $adb -s $script:device shell $Cmd 2>&1 } finally { $ErrorActionPreference = $p }
    return (@($o | Where-Object { $_ -isnot [System.Management.Automation.ErrorRecord] }) -join "`n").Trim()
}

function Wait-Device([string]$Id, [int]$Seconds) {
    $deadline = (Get-Date).AddSeconds($Seconds)
    do {
        # adb writes "device not found" to stderr; under 'Stop' that would throw
        # in PS 5.1, aborting the LAN search before it ever scans.
        $p = $ErrorActionPreference; $ErrorActionPreference = 'SilentlyContinue'
        try {
            & $adb connect $Id 2>&1 | Out-Null
            $st = ((& $adb -s $Id get-state 2>&1 | ForEach-Object { "$_" }) -join '').Trim()
        } finally { $ErrorActionPreference = $p }
        if ($st -eq 'device') { return $true }
        Start-Sleep -Seconds 2
    } while ((Get-Date) -lt $deadline)
    return $false
}

# The lease has already moved three times (.22, .45, .81). Look for the single host
# on the home LAN that opens 5555 and answers as a SMART_TV.
function Find-Tv {
    $ip = @((Get-NetIPConfiguration -ErrorAction SilentlyContinue |
        Where-Object { $_.IPv4DefaultGateway }).IPv4Address.IPAddress) | Select-Object -First 1
    if (-not $ip) { return $null }
    $net = $ip -replace '\.\d+$', ''
    Write-Host "no answer at $Serial; scanning $net.0/24 for the TV"
    $probes = foreach ($i in 1..254) {
        $c = New-Object Net.Sockets.TcpClient
        [pscustomobject]@{ Host = "$net.$i"; Client = $c; Task = $c.ConnectAsync("$net.$i", 5555) }
    }
    Start-Sleep -Milliseconds 2500
    $open = @($probes | Where-Object { $_.Task.Status -eq 'RanToCompletion' } | ForEach-Object { $_.Host })
    $probes | ForEach-Object { $_.Client.Close() }
    foreach ($h in $open) {
        $id = "${h}:5555"
        $script:device = $id
        if ((Wait-Device $id 6) -and (Sh 'getprop ro.product.model') -eq 'SMART_TV') {
            return $id
        }
    }
    return $null
}

# --- scrcpy ---------------------------------------------------------------
function Find-Scrcpy {
    $local = Join-Path $root '..\tools\scrcpy\scrcpy.exe'
    if (Test-Path $local) { return (Resolve-Path $local).Path }
    $onPath = Get-Command scrcpy.exe -ErrorAction SilentlyContinue
    if ($onPath) { return $onPath.Source }
    return $null
}

function Get-Scrcpy {
    if ($NoDownload) { throw "scrcpy not found and -NoDownload was given. Put scrcpy.exe in D:\Projects\tools\scrcpy or install it on PATH." }
    $tools = Join-Path $root '..\tools\scrcpy'
    New-Item -ItemType Directory -Path $tools -Force | Out-Null
    Write-Host "scrcpy not found; downloading the latest win64 build into $tools"
    $rel = Invoke-RestMethod 'https://api.github.com/repos/Genymobile/scrcpy/releases/latest' -Headers @{ 'User-Agent' = 'mirror.ps1' }
    $asset = $rel.assets | Where-Object { $_.name -like 'scrcpy-win64-*.zip' } | Select-Object -First 1
    if (-not $asset) { throw 'no scrcpy-win64 zip in the latest release' }
    $zip = Join-Path $env:TEMP "scrcpy-$($rel.tag_name).zip"
    Invoke-WebRequest $asset.browser_download_url -OutFile $zip -UseBasicParsing
    $tmp = Join-Path $env:TEMP "scrcpy-$($rel.tag_name)"
    if (Test-Path $tmp) { Remove-Item $tmp -Recurse -Force }
    Expand-Archive $zip -DestinationPath $tmp -Force
    $inner = Get-ChildItem $tmp -Directory | Select-Object -First 1
    Copy-Item (Join-Path $inner.FullName '*') $tools -Recurse -Force
    Remove-Item $zip -Force
    Remove-Item $tmp -Recurse -Force
    return (Join-Path $tools 'scrcpy.exe')
}

# --- connect --------------------------------------------------------------
$script:device = $Serial
if (-not (Wait-Device $Serial 10)) {
    $found = Find-Tv
    if (-not $found) { throw "no TV found: nothing on the LAN answers on 5555 as SMART_TV. Is the TV on and on the same network?" }
    $script:device = $found
    $Serial = $found
}
$model = Sh 'getprop ro.product.model'
$res = Sh 'wm size'
Write-Host "TV: $device  ($model, $res)"

$scrcpy = Find-Scrcpy
if (-not $scrcpy) { $scrcpy = Get-Scrcpy }
Write-Host "scrcpy: $scrcpy"

# --- mirror ---------------------------------------------------------------
$env:ADB = $adb          # discovery and scrcpy share one adb server
$scrcpyArgs = @(
    "--serial=$Serial",
    "--window-title=$Title",
    "--video-bit-rate=${BitRate}M",
    "--max-fps=$MaxFps"
)
if ($NoAudio) { $scrcpyArgs += '--no-audio' }
# This TV (Android 15) has no opus encoder; the default opus attempt kills the
# server. It exposes OMX.google.aac.encoder, so ask for aac instead.
else { $scrcpyArgs += '--audio-codec=aac' }
Write-Host "mirroring at ${BitRate} Mbit/s, up to $MaxFps fps; close the window to stop"
& $scrcpy @scrcpyArgs
exit $LASTEXITCODE
