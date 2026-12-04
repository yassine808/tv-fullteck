# TV Backup - Full partition-level restore point
# Device: Fulltech TV-E6W / CVTE TPSK759S.PC822 / Hi3751V570 / Android 15
#
# Usage:
#   powershell -File scripts\backup\backup.ps1 -Phase critical
#   powershell -File scripts\backup\backup.ps1 -Phase system
#   powershell -File scripts\backup\backup.ps1 -Phase userdata
#   powershell -File scripts\backup\backup.ps1 -Phase meta
#   powershell -File scripts\backup\backup.ps1 -Phase all
#   powershell -File scripts\backup\backup.ps1 -Phase critical -Only misc
#
# Live progress:
#   meta\progress.json is rewritten several times per second while dumping.
#   Run progress.ps1 for a download-style window that follows it, or just
#   watch the console bar when running this script directly.

param(
    [ValidateSet('critical','system','userdata','meta','all')]
    [string]$Phase = 'critical',
    [string]$Only = '',
    [string]$Serial = '192.168.1.45:5555'   # DHCP lease, check adb devices
)

$ErrorActionPreference = 'Stop'
$root   = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path   # repo root: scripts live in scripts\<group>\
$adb    = Join-Path $root '..\tools\platform-tools\adb.exe'
if (-not (Test-Path $adb)) {
    $adbSdk = Join-Path $root '..\tools\android-sdk\platform-tools\adb.exe'
    if (Test-Path $adbSdk) { $adb = $adbSdk }
    else { throw "adb not found at $adb or $adbSdk" }
}
$serial = $Serial
$imgDir = Join-Path $root 'images'
$metaDir= Join-Path $root 'meta'
$logDir = Join-Path $root 'logs'
$log    = Join-Path $logDir ("backup_{0}_{1}.log" -f $Phase, (Get-Date -Format 'yyyyMMdd_HHmmss'))
$progFile = Join-Path $metaDir 'progress.json'
$interactive = -not [Console]::IsOutputRedirected

foreach ($d in @($imgDir, $metaDir, $logDir)) {
    if (-not (Test-Path $d)) { New-Item -ItemType Directory -Path $d -Force | Out-Null }
}

# ---------- progress state ----------
$script:P = @{
    phase      = $Phase
    state      = 'starting'
    message    = 'connecting'
    device     = $serial
    current    = ''
    plan       = @()
    index      = 0
    count      = 0
    partDone   = 0
    partTotal  = 0
    phaseDone  = 0
    phaseTotal = 0
    rate       = 0
    etaSec     = 0
    started    = (Get-Date).ToString('o')
    updated    = (Get-Date).ToString('o')
    completed  = @()
}

$script:failed = @()

function Save-Progress {
    $script:P.updated = (Get-Date).ToString('o')
    try {
        $json = $script:P | ConvertTo-Json -Depth 6 -Compress
        $tmp  = "$progFile.tmp"
        [System.IO.File]::WriteAllText($tmp, $json)
        [System.IO.File]::Copy($tmp, $progFile, $true)
        Remove-Item $tmp -ErrorAction SilentlyContinue
    } catch { }
}

function Format-Eta {
    param([double]$Seconds)
    if ($Seconds -le 0 -or $Seconds -gt 359999) { return '--:--' }
    $t = [TimeSpan]::FromSeconds([math]::Round($Seconds))
    if ($t.TotalHours -ge 1) { return ('{0}:{1:00}:{2:00}' -f [int]$t.TotalHours, $t.Minutes, $t.Seconds) }
    return ('{0:00}:{1:00}' -f $t.Minutes, $t.Seconds)
}

function New-Bar {
    param([double]$Frac, [int]$Width = 34)
    # NOTE: 0.0 / 1.0 must stay double - [math]::Min(1, $x) binds the Int32
    # overload and truncates every fraction to 0.
    $f = [math]::Max(0.0, [math]::Min(1.0, $Frac))
    $fill = [int][math]::Round($f * $Width)
    return ('[' + ('#' * $fill) + ('-' * ($Width - $fill)) + ']')
}

# ---------- logging ----------
function Log {
    param([string]$Message)
    $line = "[{0}] {1}" -f (Get-Date -Format 'HH:mm:ss'), $Message
    if ($interactive) { Write-Host "" }
    # Write-Host, not Write-Output: uncaptured pipeline output inside a function
    # becomes its return value, and Dump-Partition must return only its row.
    Write-Host $line
    Add-Content -Path $log -Value $line
}

function Draw-Bar {
    param([string]$Name, [int64]$Done, [int64]$Total, [double]$Rate)
    $frac  = if ($Total -gt 0) { $Done / $Total } else { 0 }
    $pct   = $frac * 100
    $eta   = if ($Rate -gt 0.05) { ($Total - $Done) / 1MB / $Rate } else { 0 }
    $line  = "  {0} {1,5:N1}%  {2,-10} {3,8:N1}/{4:N1} MB  {5,6:N2} MB/s  ETA {6}" -f `
             (New-Bar $frac), $pct, $Name, ($Done / 1MB), ($Total / 1MB), $Rate, (Format-Eta $eta)
    if ($interactive) {
        $w = [math]::Max(0, [Console]::WindowWidth - 1)
        if ($line.Length -gt $w) { $line = $line.Substring(0, $w) }
        [Console]::Write("`r" + $line.PadRight($w))
    }
}

# ---------- adb ----------
function Adb {
    param([string[]]$Arguments)
    return (& $adb -s $serial @Arguments 2>&1)
}

# ---------- partition inventory ----------
function Get-PartitionMap {
    $map = @{}
    $lines = & $adb -s $serial shell 'ls -l /dev/block/by-name/'
    foreach ($l in $lines) {
        if ($l -match '(\S+)\s+->\s+/dev/block/(mmcblk0p\d+)') {
            $name = $matches[1]; $node = $matches[2]
            $sectors = (& $adb -s $serial shell "cat /sys/class/block/$node/size") -join ''
            $bytes = [int64]$sectors.Trim() * 512
            $map[$name] = [pscustomobject]@{ Name = $name; Node = $node; Bytes = $bytes }
        }
    }
    return $map
}

# ---------- raw dump ----------
function Dump-Partition {
    param([string]$Name, [int64]$ExpectedBytes)

    $out = Join-Path $imgDir "$Name.img"
    $script:P.current   = $Name
    $script:P.partTotal = $ExpectedBytes
    $script:P.partDone  = 0
    $script:P.state     = 'dumping'

    if ($ExpectedBytes -le 0) {
        # An unreadable /sys/class/block/<node>/size used to become 0 bytes, and
        # a 0-byte expectation makes the empty file look complete and hashable.
        Log ("BAD   {0}  expected size {1} bytes" -f $Name, $ExpectedBytes)
        $script:P.state   = 'error'
        $script:P.message = "bad size for $Name"
        Save-Progress
        return $null
    }

    if ((Test-Path $out) -and ((Get-Item $out).Length -eq $ExpectedBytes)) {
        Log ("SKIP  {0} (already complete, {1:N1} MB)" -f $Name, ($ExpectedBytes / 1MB))
        $hash = (Get-FileHash -Path $out -Algorithm SHA256).Hash.ToLower()
        $script:P.phaseDone += $ExpectedBytes
        Save-Progress
        return [pscustomobject]@{
            partition = $Name; bytes = $ExpectedBytes; actual = $ExpectedBytes
            sha256 = $hash; verify = 'existing'; seconds = 0
        }
    }

    Log ("BEGIN {0}  ({1:N1} MB)" -f $Name, ($ExpectedBytes / 1MB))

    # ---------- dump with resume + stall watchdog ----------
    # A dead adb stream looks exactly like a slow one, so the read runs async and
    # a watchdog trips when no bytes arrive for $stallLimit seconds. Every retry
    # restarts dd at the last whole megabyte already on disk, so a dropped link
    # costs a few hundred KB instead of the whole partition.
    $sw          = [System.Diagnostics.Stopwatch]::StartNew()
    $maxAttempts = 5
    $stallLimit  = 45
    $attempt     = 0
    $total       = [int64]0
    $rate        = 0.0
    $stalled     = $false

    while ($true) {
        $attempt++

        $existing = if (Test-Path $out) { (Get-Item $out).Length } else { [int64]0 }
        $startAt  = [int64]0
        if ($existing -gt 0 -and $existing -lt $ExpectedBytes) {
            $startAt = [int64]([math]::Floor($existing / 1MB)) * 1MB
            if ($startAt -lt $existing) {
                $fsTrim = [System.IO.File]::Open($out, [System.IO.FileMode]::Open, [System.IO.FileAccess]::Write)
                $fsTrim.SetLength($startAt)
                $fsTrim.Close()
            }
            Log ("RESUME {0} at {1:N1} MB of {2:N1} MB" -f $Name, ($startAt / 1MB), ($ExpectedBytes / 1MB))
        }

        $skipBlocks = [int64]($startAt / 1MB)
        $ddArgs = "dd if=/dev/block/by-name/$Name bs=1M"
        if ($skipBlocks -gt 0) { $ddArgs += " skip=$skipBlocks" }
        $ddArgs += " status=none"

        $psi = New-Object System.Diagnostics.ProcessStartInfo
        $psi.FileName               = $adb
        $psi.Arguments              = "-s $serial exec-out `"$ddArgs`""
        $psi.UseShellExecute        = $false
        $psi.RedirectStandardOutput = $true
        $psi.RedirectStandardError  = $true
        $psi.CreateNoWindow         = $true

        $p  = [System.Diagnostics.Process]::Start($psi)
        # Drain stderr too: a full pipe would block dd and stall the copy, the
        # same deadlock Invoke-GptBackup and restore.ps1 already avoid.
        $null = $p.StandardError.ReadToEndAsync()
        $fs = if ($startAt -gt 0) {
            [System.IO.FileStream]::new($out, [System.IO.FileMode]::Append, [System.IO.FileAccess]::Write)
        } else {
            [System.IO.File]::Create($out)
        }

        $buf      = New-Object byte[] (4MB)
        $total    = [int64]$startAt
        $lastT    = $sw.Elapsed.TotalSeconds
        $lastB    = [int64]$startAt
        $lastData = Get-Date
        $rate     = 0.0
        $nextLog  = ([math]::Floor((($startAt / [double]$ExpectedBytes) * 100) / 10) * 10) + 10
        $stalled  = $false
        Save-Progress

        try {
            $inS = $p.StandardOutput.BaseStream
            while ($true) {
                $task = $inS.ReadAsync($buf, 0, $buf.Length)
                $done = $false
                while (-not $done) {
                    try { $done = $task.Wait(500) } catch { $done = $true }
                    if (-not $done -and ((Get-Date) - $lastData).TotalSeconds -gt $stallLimit) { $stalled = $true; break }
                }
                if ($stalled) { break }

                $n = 0
                try { $n = $task.Result } catch { $n = 0 }
                if ($n -le 0) { break }

                $lastData = Get-Date
                $fs.Write($buf, 0, $n)
                $total += $n

                $nowT = $sw.Elapsed.TotalSeconds
                $dt   = $nowT - $lastT
                if ($dt -ge 0.35) {
                    $inst = ($total - $lastB) / 1MB / $dt
                    $rate = if ($rate -le 0) { $inst } else { 0.7 * $rate + 0.3 * $inst }
                    $lastT = $nowT
                    $lastB = $total

                    $script:P.partDone = $total
                    $script:P.rate     = [math]::Round($rate, 2)
                    $script:P.etaSec   = if ($rate -gt 0.05) { [int](($ExpectedBytes - $total) / 1MB / $rate) } else { 0 }
                    Save-Progress

                    if ($interactive) {
                        Draw-Bar -Name $Name -Done $total -Total $ExpectedBytes -Rate $rate
                    } else {
                        $pct = if ($ExpectedBytes -gt 0) { ($total / $ExpectedBytes) * 100 } else { 0 }
                        if ($pct -ge $nextLog) {
                            try {
                                # never hand an Int32 literal to [math]::Max here: a
                                # 3.6 GB phase total cannot convert to Int32 and the
                                # whole run dies at the 10 % mark.
                                $phaseDenom = [double]$script:P.phaseTotal
                                if ($phaseDenom -lt 1) { $phaseDenom = 1 }
                                $phaseFrac = ($script:P.phaseDone + $total) / $phaseDenom
                                $script:P.message = ("{0} {1:N0}%  phase {2:N0}%  {3:N2} MB/s  ETA {4}" -f `
                                    $Name, $pct, ($phaseFrac * 100), $rate, (Format-Eta $script:P.etaSec))
                                Log ("PROGRESS {0} {1,3:N0}%  {2:N1}/{3:N1} MB  {4:N2} MB/s  ETA {5}  phase {6:N0}%" -f `
                                    $Name, $pct, ($total / 1MB), ($ExpectedBytes / 1MB), $rate, (Format-Eta $script:P.etaSec), ($phaseFrac * 100))
                            } catch {
                                # progress logging must never kill a 30 minute dump
                            }
                            $nextLog += 10
                        }
                    }
                }
            }
        } finally {
            $fs.Close()
            if ($stalled) { try { $p.Kill() } catch { } }
            try { [void]$p.WaitForExit(5000) } catch { }
        }

        $lenNow = if (Test-Path $out) { (Get-Item $out).Length } else { [int64]0 }
        if ($lenNow -ge $ExpectedBytes) { break }

        # A clean EOF before the expected size is a dropped link too: without this,
        # one hiccup at 90 % was reported as SHORT and killed the whole phase.
        $why = if ($stalled) { 'STALL' } else { 'SHORT' }
        Log ("{0} {1} at {2:N1} MB - stream ended early, reconnecting (attempt {3}/{4})" -f `
            $why, $Name, ($total / 1MB), $attempt, $maxAttempts)
        if ($attempt -ge $maxAttempts) {
            $script:P.state   = 'error'
            $script:P.message = "$($why.ToLower()) on $Name after $attempt attempts"
            Save-Progress
            return $null
        }
        Start-Sleep -Seconds 2
        & $adb -s $serial connect $serial | Out-Null
        & $adb -s $serial wait-for-device | Out-Null
    }

    $sw.Stop()
    $len  = (Get-Item $out).Length
    $mb   = [math]::Round($len / 1MB, 1)
    $sec  = [math]::Round($sw.Elapsed.TotalSeconds, 1)
    $avg  = if ($sw.Elapsed.TotalSeconds -gt 0) { [math]::Round($len / 1MB / $sw.Elapsed.TotalSeconds, 2) } else { 0 }

    if ($interactive) { [Console]::WriteLine() }

    if ($len -ne $ExpectedBytes) {
        Log ("SHORT {0}  got {1} bytes expected {2} bytes" -f $Name, $len, $ExpectedBytes)
        $script:P.state   = 'error'
        $script:P.message = "short read on $Name"
        Save-Progress
        return $null
    }

    # ---------- verification ----------
    $script:P.state   = 'verifying'
    $script:P.message = "sha256 $Name"
    Save-Progress

    $locHash = (Get-FileHash -Path $out -Algorithm SHA256).Hash.ToLower()
    $mode    = 'local'

    if ($ExpectedBytes -le 100MB) {
        $devHash = (& $adb -s $serial shell "sha256sum /dev/block/by-name/$Name") -join ''
        $devHash = (($devHash -split '\s+')[0]).Trim()
        if ($devHash -eq $locHash) {
            $mode = 'device'
            Log ("OK    {0}  {1} MB  {2}s  {3} MB/s  sha256 {4} verified vs device" -f `
                $Name, $mb, $sec, $avg, $locHash.Substring(0, 12))
        } else {
            $mode = 'mismatch'
            Log ("HASH  {0}  MISMATCH dev={1} local={2}" -f $Name, $devHash, $locHash)
        }
    } else {
        Log ("OK    {0}  {1} MB  {2}s  {3} MB/s  sha256 {4} (local; size exact)" -f `
            $Name, $mb, $sec, $avg, $locHash.Substring(0, 12))
    }

    $script:P.completed += @{
        partition = $Name
        mb        = $mb
        sha256    = $locHash
        verify    = $mode
        seconds   = $sec
    }
    $script:P.phaseDone += $ExpectedBytes
    $script:P.partDone   = 0
    $script:P.state      = 'dumping'
    $script:P.message    = ''
    Save-Progress

    return [pscustomobject]@{
        partition = $Name; bytes = $ExpectedBytes; actual = $len
        sha256 = $locHash; verify = $mode; seconds = $sec
    }
}

# ---------- phases ----------
$criticalNames = @(
    'fastboot','bootargs','bootargsbak','sbl','sblbak','batt_nv','ddrparam',
    'dtbo','dtbobak','hrf','sensorhub','dmcu','slaveboot','slavebootbak',
    'reserved1','atf','atfbak','hhee','hheebak','trustedcore','trustedcorebak',
    'boot','ramdisk','recovery','recoverybak','reserved2','deviceinfo','misc',
    'versioninfo','logo','bootmusic','bootmusicsec','panel','panelbak','demura',
    'baseparam','factorydata','reserved3','vbmeta_system','vbmeta_vendor',
    'cache','securestore','dfx','eng','reserved4','metadata'
)
$systemNames   = @('system','vendor','product','odm','cdata')
$userdataNames = @('userdata')

function Invoke-PartitionSet {
    param([string[]]$Names, [string]$Manifest = $Phase)

    $map = Get-PartitionMap
    $present = @($Names | Where-Object { $map.ContainsKey($_) })
    foreach ($n in $Names) {
        if (-not $map.ContainsKey($n)) {
            # A missing by-name link means an incomplete phase, not a skip: an
            # empty map (ls format change, dead adb) used to log 52 MISSING
            # lines and still exit 0 with no images and no manifest.
            Log "MISSING partition $n"
            $script:failed += $n
        }
    }

    $script:P.plan       = $present
    $script:P.count      = $present.Count
    $script:P.index      = 0
    $script:P.phaseDone  = 0
    $script:P.phaseTotal = ($present | ForEach-Object { $map[$_].Bytes } | Measure-Object -Sum).Sum
    $script:P.state      = 'dumping'
    Save-Progress

    # Not $manifest: the parameter above is $Manifest and PowerShell variable
    # names are case-insensitive, so the [string] constraint would flatten this
    # array into one string and export "Length" instead of the rows.
    $rows = @()
    foreach ($n in $present) {
        $script:P.index += 1
        $p = $map[$n]
        $row = Dump-Partition -Name $n -ExpectedBytes $p.Bytes
        if ($row) {
            $rows += [pscustomobject]@{
                partition = $row.partition
                node      = $p.Node
                bytes     = $row.bytes
                actual    = $row.actual
                sha256    = $row.sha256
                verify    = $row.verify
            }
        } else {
            $script:failed += $n
        }
    }

    # -Phase all runs three sets; without a distinct manifest each run would
    # overwrite the same file and only the last set (userdata) would survive.
    $mf = Join-Path $metaDir "manifest_$Manifest.csv"
    if ($rows.Count -eq 0) {
        # Never replace a good manifest with an empty one: an all-failed run
        # used to export zero rows and wipe the hashes verify.ps1 needs.
        Log "WARN  no images captured; $mf left untouched"
    } else {
        $rows | Export-Csv -Path $mf -NoTypeInformation -Encoding UTF8
        Log "manifest written: $mf"
    }

    $script:P.state   = 'complete'
    $script:P.message = "$($rows.Count) images"
    Save-Progress
}

function Invoke-GptBackup {
    Log 'dumping GPT (primary + backup) and eMMC boot areas'
    $script:P.state   = 'dumping'
    $script:P.current = 'gpt'
    Save-Progress

    $totalSectors = [int64]((& $adb -s $serial shell 'cat /sys/class/block/mmcblk0/size') -join '').Trim()

    # The sealed restore point calls these disk_head_34sectors.img and
    # disk_tail_33sectors.img (meta\manifest_raw.csv, meta\SHA256SUMS.txt).
    # The old gpt_primary/gpt_backup names wrote two unsealed extras and left
    # the sealed head/tail images stale on every re-run.
    $jobs = @(
        @{ Name = 'disk_head_34sectors'; Skip = 0;                    Count = 34 },
        @{ Name = 'disk_tail_33sectors'; Skip = ($totalSectors - 33);  Count = 33 },
        @{ Name = 'mmcblk0boot0'; Skip = 0;                          Count = 8192; Dev = '/dev/block/mmcblk0boot0' },
        @{ Name = 'mmcblk0boot1'; Skip = 0;                          Count = 8192; Dev = '/dev/block/mmcblk0boot1' }
    )

    $rows = @()
    $gptFailed = 0
    foreach ($j in $jobs) {
        $dev  = if ($j.Dev) { $j.Dev } else { '/dev/block/mmcblk0' }
        $out  = Join-Path $imgDir "$($j.Name).img"
        $skip = $j.Skip; $cnt = $j.Count
        Log "BEGIN $($j.Name) ($cnt sectors)"

        $psi = New-Object System.Diagnostics.ProcessStartInfo
        $psi.FileName               = $adb
        $psi.Arguments              = "-s $serial exec-out `"dd if=$dev bs=512 skip=$skip count=$cnt status=none`""
        $psi.UseShellExecute        = $false
        $psi.RedirectStandardOutput = $true
        $psi.RedirectStandardError  = $true
        $psi.CreateNoWindow         = $true

        $p = [System.Diagnostics.Process]::Start($psi)
        # Drain stderr too: a full pipe would block dd and stall the copy.
        $null = $p.StandardError.ReadToEndAsync()
        $fs = [System.IO.File]::Create($out)
        try { $p.StandardOutput.BaseStream.CopyTo($fs) }
        finally { $fs.Close(); $p.WaitForExit() }

        $len  = (Get-Item $out).Length
        $want = [int64]$cnt * 512
        if (($p.ExitCode -ne 0) -or ($len -ne $want)) {
            # a 0-byte or truncated dd used to be logged as OK
            Log ("SHORT {0}  {1}/{2} bytes  dd exit {3}" -f $j.Name, $len, $want, $p.ExitCode)
            $script:failed += $j.Name
            $gptFailed++
        } else {
            $hash = (Get-FileHash -Path $out -Algorithm SHA256).Hash.ToLower()
            $rows += [pscustomobject]@{
                partition = $j.Name
                node      = ''
                bytes     = $want
                actual    = $len
                sha256    = $hash
                verify    = 'local'
            }
            Log ("OK    {0}  {1} bytes  sha256 {2}" -f $j.Name, $len, $hash.Substring(0, 12))
        }
    }

    # Same rule as Invoke-PartitionSet: never replace a good manifest with a
    # partial one. On a failure the old rows stay, so verify.ps1 reports the
    # truncated file as CORRUPT instead of skipping it.
    $mf = Join-Path $metaDir 'manifest_raw.csv'
    if ($gptFailed -gt 0) {
        Log "WARN  $gptFailed raw image(s) failed; $mf left untouched"
    } else {
        $rows | Export-Csv -Path $mf -NoTypeInformation -Encoding UTF8
        Log "manifest written: $mf"
    }
}

function Invoke-Meta {
    Log 'collecting metadata'
    $script:P.state   = 'meta'
    $script:P.current = 'metadata'
    $script:P.phaseTotal = 20   # 16 shell dumps + 4 pulled files
    $script:P.phaseDone  = 0
    Save-Progress

    $targets = @{
        'getprop.txt'        = 'getprop'
        'settings_global.txt'= 'settings list global'
        'settings_secure.txt'= 'settings list secure'
        'settings_system.txt'= 'settings list system'
        'packages.txt'       = 'pm list packages -f'
        'packages_disabled.txt' = 'pm list packages -d'
        'users.txt'          = 'pm list users'
        'display.txt'        = 'wm size; wm density'
        'cpuinfo.txt'        = 'cat /proc/cpuinfo'
        'meminfo.txt'        = 'cat /proc/meminfo'
        'mounts.txt'         = 'mount'
        'partitions.txt'     = 'cat /proc/partitions'
        'dumpsys_window.txt' = 'dumpsys window'
        'dumpsys_display.txt'= 'dumpsys display'
        'dumpsys_activity.txt'='dumpsys activity activities'
        'dumpsys_media.txt'  = 'dumpsys media.codec'
    }

    foreach ($k in $targets.Keys) {
        $out = Join-Path $metaDir $k
        Log "  $k"
        & $adb -s $serial shell $targets[$k] | Out-File -FilePath $out -Encoding UTF8
        $script:P.phaseDone += 1
        Save-Progress
    }

    $files = @(
        '/data/misc/wifi/WifiConfigStore.xml',
        '/data/misc/bluedroid/bt_config.conf',
        '/data/system/users/0/accounts.db',
        '/data/property/persistent_properties'
    )
    foreach ($f in $files) {
        $name = ($f -replace '/', '_')
        $out = Join-Path $metaDir "file$name"
        Log "  $f"
        cmd /c "`"$adb`" -s $serial exec-out cat $f > `"$out`" 2>nul"
        $script:P.phaseDone += 1
        Save-Progress
    }
    Log 'metadata complete'
}

# ---------- run ----------
Log "=== TV BACKUP phase=$Phase only=$Only ==="
Log "adb: $adb"
Save-Progress

& $adb -s $serial connect $serial | Out-Null
& $adb -s $serial root | Out-Null
Start-Sleep -Seconds 3
& $adb -s $serial wait-for-device

$who = (& $adb -s $serial shell id) -join ''
if ($who -notmatch 'uid=0') {
    Log "ERROR: adb is not root ($who). Run 'adb root' first."
    $script:P.state = 'error'; $script:P.message = 'adb not root'; Save-Progress
    exit 1
}
Log "root: $who"

if ($Only) {
    $map = Get-PartitionMap
    if ($map.ContainsKey($Only)) {
        $script:P.plan = @($Only); $script:P.count = 1
        $script:P.phaseTotal = $map[$Only].Bytes; $script:P.index = 1
        Save-Progress
        $row = Dump-Partition -Name $Only -ExpectedBytes $map[$Only].Bytes
        if (-not $row) { exit 2 }
        # Keep manifest_<phase>.csv in step with the single-partition dump,
        # otherwise verify.ps1 later reports CORRUPT against the stale hash.
        $mf   = Join-Path $metaDir "manifest_$Phase.csv"
        $rows = if (Test-Path $mf) { @(Import-Csv $mf) } else { @() }
        $rows = @($rows | Where-Object { $_.partition -ne $Only })
        $rows += [pscustomobject]@{
            partition = $row.partition
            node      = $map[$Only].Node
            bytes     = $row.bytes
            actual    = $row.actual
            sha256    = $row.sha256
            verify    = $row.verify
        }
        $rows | Export-Csv -Path $mf -NoTypeInformation -Encoding UTF8
        Log "manifest updated: $mf"
        $script:P.state = 'complete'; Save-Progress
    } else {
        Log "no such partition: $Only"
        $script:P.state = 'error'; $script:P.message = "no such partition: $Only"; Save-Progress
        exit 1
    }
    exit 0
}

switch ($Phase) {
    'critical' { Invoke-GptBackup; Invoke-PartitionSet -Names $criticalNames }
    'system'   { Invoke-PartitionSet -Names $systemNames }
    'userdata' { Invoke-PartitionSet -Names $userdataNames }
    'meta'     { Invoke-Meta; $script:P.state = 'complete'; Save-Progress }
    'all'      { Invoke-GptBackup; Invoke-PartitionSet -Names $criticalNames -Manifest 'critical'
                 Invoke-PartitionSet -Names $systemNames -Manifest 'system'
                 Invoke-PartitionSet -Names $userdataNames -Manifest 'userdata'
                 Invoke-Meta; $script:P.state = 'complete'; Save-Progress }
}

if ($script:failed.Count -gt 0) {
    # A failed partition used to leave the script exiting 0 with a partial manifest.
    Log ("ERROR: {0} partition(s) failed: {1}" -f $script:failed.Count, ($script:failed -join ', '))
    $script:P.state = 'error'; $script:P.message = "failed: $($script:failed -join ',')"; Save-Progress
    Log '=== DONE (with errors) ==='
    exit 2
}

Log '=== DONE ==='
