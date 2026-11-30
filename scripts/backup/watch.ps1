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

        try {
            $d = [System.IO.File]::ReadAllText($progFile) | ConvertFrom-Json
        } catch {
            Start-Sleep -Milliseconds 400
            continue
        }

        $overall = [double]$d.phaseDone + [double]$d.partDone
        $total   = [double]$d.phaseTotal
        $frac    = if ($total -gt 0) { $overall / $total } else { 0.0 }
        if ($frac -lt 0) { $frac = 0.0 }
        if ($frac -gt 1) { $frac = 1.0 }
        $pct = $frac * 100

        $w     = [Math]::Max(40, $Host.UI.RawUI.WindowSize.Width - 8)
        $barW  = [Math]::Max(20, [Math]::Min(90, $w - 16))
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

        [Console]::SetCursorPosition(0, 0)

        Write-Host (Fit ("  TV BACKUP   {0}   partition {1}/{2}   {3}" -f $d.phase, $d.index, $d.count, $d.state) $w) -ForegroundColor DarkGray
        Write-Host ''
        Write-Host (Fit ("  [{0}] {1,5:N1}%" -f $bar, $pct) $w) -ForegroundColor $color
        Write-Host ''
        Write-Host (Fit ("  {0,-10} {1,8:N1} / {2:N1} MB      {3,5:N2} MB/s      ETA {4}" -f `
            $d.current, ($d.partDone / 1MB), ($d.partTotal / 1MB), $d.rate, $eta) $w) -ForegroundColor White
        Write-Host (Fit ("  phase total {0:N2} / {1:N2} GB" -f ($overall / 1GB), ($total / 1GB)) $w) -ForegroundColor DarkGray
        Write-Host ''
        Write-Host (Fit ("  sha256 verified vs device: {0}    local hash: {1}    mismatches: {2}" -f $done, $local, $bad) $w) -ForegroundColor DarkGray
        Write-Host ''

        $shown = @($d.completed) | Select-Object -Last 6
        foreach ($c in $shown) {
            $tag = switch ($c.verify) {
                'device'   { 'verified vs device' }
                'local'    { 'local hash, size exact' }
                'existing' { 'already on disk' }
                'mismatch' { 'HASH MISMATCH' }
                default    { [string]$c.verify }
            }
            $line = "  {0,-10} {1,9:N1} MB   sha256 {2}...   {3}" -f $c.partition, $c.mb, $c.sha256.Substring(0, 16), $tag
            $col  = if ($c.verify -eq 'mismatch') { 'Red' } else { 'Green' }
            Write-Host (Fit $line $w) -ForegroundColor $col
        }
        if ($shown.Count -eq 0) {
            Write-Host (Fit '  no partitions finished yet' $w) -ForegroundColor DarkGray
        }

        for ($i = 0; $i -lt 6; $i++) { Write-Host (' ' * $w) }

        Start-Sleep -Milliseconds 500
    }
} finally {
    [Console]::CursorVisible = $true
}
