# watch.ps1 - terminal progress bar for backup.ps1
#
#   powershell -File scripts\backup\watch.ps1
#
# Reads meta\progress.json (written several times per second by backup.ps1)
# and redraws one screen in place. Ctrl+C to quit; it never touches the dump.

$root     = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path   # repo root: scripts live in scripts\<group>\
$progFile = Join-Path $root 'meta\progress.json'

$Host.UI.RawUI.WindowTitle = 'TV BACKUP'
[Console]::CursorVisible = $false

# keep the buffer exactly as wide as the window, otherwise long lines scroll
# off to the right instead of wrapping
try {
    $raw = $Host.UI.RawUI
    $raw.BufferSize = New-Object System.Management.Automation.Host.Size($raw.WindowSize.Width, 400)
} catch { }
Clear-Host

function Format-Eta {
    param([double]$Seconds)
    if ($Seconds -le 0) { return '--:--' }   # same unknown-state glyph as backup.ps1
    if ($Seconds -gt 359999) { return '--:--' }
    $t = [TimeSpan]::FromSeconds([math]::Round($Seconds))
    if ($t.TotalHours -ge 1) { return ('{0}:{1:00}:{2:00}' -f [int]$t.TotalHours, $t.Minutes, $t.Seconds) }
    return ('{0:00}:{1:00}' -f $t.Minutes, $t.Seconds)
}

# A Ctrl+C'd or killed backup.ps1 leaves progress.json at its last state for
# ever, so without this the bar and the ETA keep looking live. 300 s is more
# than twice the longest gap between saves measured in logs\ (126 s, a stall
# plus retry on the system phase).
function Get-StaleNote {
    param($Updated, [string]$State)
    if (-not $Updated -or $State -eq 'complete' -or $State -eq 'error') { return '' }
    $t = $Updated
    if ($t -isnot [datetime]) {
        try { $t = [datetime]::Parse([string]$Updated, [Globalization.CultureInfo]::InvariantCulture, [Globalization.DateTimeStyles]::RoundtripKind) }
        catch { return '' }
    }
    $age = ((Get-Date) - $t).TotalSeconds
    if ($age -le 300) { return '' }
    if ($age -ge 3600) { return ('   stale {0:N1} h' -f ($age / 3600)) }
    return ('   stale {0:N0} min' -f [math]::Floor($age / 60))
}

function Fit {
    param([string]$Text, [int]$Width)
    if ($Text.Length -ge $Width) { return $Text.Substring(0, $Width) }
    return $Text.PadRight($Width)
}

try {
    while ($true) {
        if (-not (Test-Path $progFile)) {
            Clear-Host
            Write-Host '  waiting for a backup run...' -ForegroundColor DarkGray
            Start-Sleep -Milliseconds 500
            continue
        }

        # ConvertFrom-Json turns an empty string into $null without throwing, so a
        # torn (0-byte) write used to be drawn as a valid "0 %" state. Treat a
        # valueless read like a locked one and keep the last good frame.
        $d = $null
        try {
            $txt = [System.IO.File]::ReadAllText($progFile)
            if ($txt.Trim()) { $d = $txt | ConvertFrom-Json }
        } catch { }
        if ($null -eq $d) {
            Start-Sleep -Milliseconds 400
            continue
        }

        $overall = [double]$d.phaseDone + [double]$d.partDone
        $total   = [double]$d.phaseTotal
        $frac    = if ($total -gt 0) { $overall / $total } else { 0.0 }
        if ($frac -lt 0) { $frac = 0.0 }
        if ($frac -gt 1) { $frac = 1.0 }
        $pct = $frac * 100

        # Never wider than the real console: a line as wide as the buffer wraps
        # and the in-place redraw lands on the wrong row. Same for the height:
        # 9 fixed lines plus the row slots must fit the window, or the console
        # scrolls the frame and the header goes out of view on every refresh.
        $w     = [Math]::Max(18, [Math]::Min($Host.UI.RawUI.BufferSize.Width, $Host.UI.RawUI.WindowSize.Width) - 8)
        $barW  = [Math]::Max(4, [Math]::Min(90, $w - 16))
        $slots = [Math]::Min(6, [Math]::Max(0, $Host.UI.RawUI.WindowSize.Height - 10))
        $fill  = [int][Math]::Round($frac * $barW)
        $bar   = ('#' * $fill) + ('.' * ($barW - $fill))

        $eta   = Format-Eta ([double]$d.etaSec)
        $done  = @($d.completed | Where-Object { $_.verify -eq 'device' }).Count
        $local = @($d.completed | Where-Object { $_.verify -eq 'local' }).Count
        $bad   = @($d.completed | Where-Object { $_.verify -eq 'mismatch' }).Count

        $color = switch ($d.state) {
            'complete'  { 'Green' }
            'error'     { 'Red' }
            'verifying' { 'Yellow' }
            default     { 'Cyan' }
        }

        $note  = Get-StaleNote $d.updated $d.state
        $hdrCol = if ($note) { 'Yellow' } else { 'DarkGray' }

        [Console]::SetCursorPosition(0, 0)

        Write-Host (Fit ("  TV BACKUP   {0}{1}   partition {2}/{3}   {4}" -f $d.phase, $note, $d.index, $d.count, $d.state) $w) -ForegroundColor $hdrCol
        Write-Host ''
        Write-Host (Fit ("  [{0}] {1,5:N1}%" -f $bar, $pct) $w) -ForegroundColor $color
        Write-Host ''
        Write-Host (Fit ("  {0,-10} {1,8:N1} / {2:N1} MB      {3,5:N2} MB/s      ETA {4}" -f `
            $d.current, ($d.partDone / 1MB), ($d.partTotal / 1MB), $d.rate, $eta) $w) -ForegroundColor White
        Write-Host (Fit ("  phase total {0:N2} / {1:N2} GB" -f ($overall / 1GB), ($total / 1GB)) $w) -ForegroundColor DarkGray
        Write-Host ''
        Write-Host (Fit ("  sha256 verified vs device: {0}    local hash: {1}    mismatches: {2}" -f $done, $local, $bad) $w) -ForegroundColor DarkGray
        Write-Host ''

        # One line per slot, always: a row or a blank. The frame is 9 lines plus
        # the slots, so it never grows past the window and nothing scrolls.
        $shown = @(@($d.completed) | Select-Object -Last ([Math]::Max(1, $slots)))
        for ($i = 0; $i -lt $slots; $i++) {
            if ($i -ge $shown.Count) {
                $msg = if ($i -eq 0) { '  no partitions finished yet' } else { '' }
                Write-Host (Fit $msg $w) -ForegroundColor DarkGray
                continue
            }
            $c   = $shown[$i]
            $tag = switch ($c.verify) {
                'device'   { 'verified vs device' }
                'local'    { 'local hash, size exact' }
                'existing' { 'already on disk' }
                'mismatch' { 'HASH MISMATCH' }
                default    { [string]$c.verify }
            }
            $sha = [string]$c.sha256
            $shaTxt = if ($sha.Length -ge 16) { $sha.Substring(0, 16) + '...' } else { $sha }
            $line = "  {0,-10} {1,9:N1} MB   sha256 {2}   {3}" -f $c.partition, $c.mb, $shaTxt, $tag
            $col  = if ($c.verify -eq 'mismatch') { 'Red' } else { 'Green' }
            Write-Host (Fit $line $w) -ForegroundColor $col
        }

        Start-Sleep -Milliseconds 500
    }
} finally {
    [Console]::CursorVisible = $true
}
