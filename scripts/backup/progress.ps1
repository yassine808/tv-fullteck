# progress.ps1 - live backup dashboard
#
#   powershell -File scripts\backup\progress.ps1
#
# Read-only view over meta\progress.json (written by backup.ps1 several times
# per second). Safe to open, close and reopen at any point during a run.

Add-Type -AssemblyName System.Windows.Forms
Add-Type -AssemblyName System.Drawing
Add-Type -TypeDefinition @"
using System.Runtime.InteropServices;
public class DpiHelper { [DllImport("user32.dll")] public static extern bool SetProcessDPIAware(); }
"@
[void][DpiHelper]::SetProcessDPIAware()
[void][System.Windows.Forms.Application]::EnableVisualStyles()

$root     = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path   # repo root: scripts live in scripts\<group>\
$progFile = Join-Path $root 'meta\progress.json'

# ---------------- palette ----------------
function C([string]$hex) { [System.Drawing.ColorTranslator]::FromHtml($hex) }

$cBg      = C '#0E0E14'
$cPanel   = C '#15151E'
$cPanel2  = C '#1A1A25'
$cLine    = C '#24243A'
$cText    = C '#ECECF4'
$cDim     = C '#7C7C96'
$cFaint   = C '#4A4A63'
$cAccent  = C '#4EA1FF'
$cAccent2 = C '#8B5CF6'
$cGreen   = C '#4ADE80'
$cAmber   = C '#FBBF24'
$cRed     = C '#F87171'

$fTitle = New-Object System.Drawing.Font('Segoe UI Semibold', 10.5)
$fBig   = New-Object System.Drawing.Font('Segoe UI Semibold', 46)
$fSub   = New-Object System.Drawing.Font('Segoe UI', 10)
$fCap   = New-Object System.Drawing.Font('Segoe UI', 7.5)
$fVal   = New-Object System.Drawing.Font('Segoe UI Semibold', 11)
$fRow   = New-Object System.Drawing.Font('Consolas', 8.5)
$fSmall = New-Object System.Drawing.Font('Segoe UI', 8)
$fTiny  = New-Object System.Drawing.Font('Consolas', 7.5)

# ---------------- state ----------------
$script:S = @{
    ok = $false; phase = ''; state = ''; current = ''; plan = @()
    index = 0; count = 0; partDone = 0; partTotal = 0
    phaseDone = 0; phaseTotal = 0; rate = 0; etaSec = 0
    completed = @(); message = ''; updated = ''
}
$script:shimmer  = 0
$script:hoverX   = $false
$script:dragging = $false
$script:dragPt   = New-Object System.Drawing.Point(0, 0)

function Read-State {
    if (-not (Test-Path $progFile)) { $script:S.ok = $false; return }
    # ConvertFrom-Json turns an empty string into $null without throwing, so a
    # torn (0-byte) write used to be accepted as a valid all-zero state and
    # wiped the dashboard. Treat a valueless read like a locked one.
    try {
        $txt = [System.IO.File]::ReadAllText($progFile)
        if (-not $txt.Trim()) { return }
        $d = $txt | ConvertFrom-Json
    } catch { return }
    if ($null -eq $d) { return }
    $script:S.ok         = $true
    $script:S.phase      = $d.phase
    $script:S.state      = $d.state
    $script:S.current    = $d.current
    $script:S.plan       = @($d.plan)
    $script:S.index      = [int]$d.index
    $script:S.count      = [int]$d.count
    $script:S.partDone   = [double]$d.partDone
    $script:S.partTotal  = [double]$d.partTotal
    $script:S.phaseDone  = [double]$d.phaseDone
    $script:S.phaseTotal = [double]$d.phaseTotal
    $script:S.rate       = [double]$d.rate
    $script:S.etaSec     = [double]$d.etaSec
    $script:S.completed  = @($d.completed)
    $script:S.message    = [string]$d.message
    $script:S.updated    = $d.updated
}

function Format-Eta {
    param([double]$Seconds)
    if ($Seconds -le 0 -or $Seconds -gt 359999) { return '--:--' }
    $t = [TimeSpan]::FromSeconds([math]::Round($Seconds))
    if ($t.TotalHours -ge 1) { return ('{0}:{1:00}:{2:00}' -f [int]$t.TotalHours, $t.Minutes, $t.Seconds) }
    return ('{0:00}:{1:00}' -f $t.Minutes, $t.Seconds)
}

# A Ctrl+C'd or killed backup.ps1 leaves progress.json at its last state for
# ever, so without this the dashboard keeps showing a live run. 300 s is more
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

function Round-Path {
    param([System.Drawing.RectangleF]$Rect, [float]$Radius)
    $p = New-Object System.Drawing.Drawing2D.GraphicsPath
    $d = $Radius * 2
    if ($d -le 0) { $p.AddRectangle($Rect); return $p }
    $p.AddArc($Rect.X, $Rect.Y, $d, $d, 180, 90)
    $p.AddArc($Rect.Right - $d, $Rect.Y, $d, $d, 270, 90)
    $p.AddArc($Rect.Right - $d, $Rect.Bottom - $d, $d, $d, 0, 90)
    $p.AddArc($Rect.X, $Rect.Bottom - $d, $d, $d, 90, 90)
    $p.CloseFigure()
    return $p
}

function Draw-Text {
    param($G, [string]$Text, $Font, $Color, [float]$X, [float]$Y, [string]$Align = 'left')
    $sz = $G.MeasureString($Text, $Font)
    $px = switch ($Align) {
        'right'  { $X - $sz.Width }
        'center' { $X - ($sz.Width / 2) }
        default  { $X }
    }
    $br = New-Object System.Drawing.SolidBrush($Color)
    $G.DrawString($Text, $Font, $br, $px, $Y)
    $br.Dispose()
}

# ---------------- form ----------------
$form                  = New-Object System.Windows.Forms.Form
$form.Text            = 'TV BACKUP'
$form.ClientSize       = New-Object System.Drawing.Size(720, 520)
$form.FormBorderStyle  = 'None'
$form.StartPosition    = 'CenterScreen'
$form.BackColor        = $cBg
$form.TopMost          = $true
$form.ShowInTaskbar    = $true
$form.KeyPreview       = $true

$prop = $form.GetType().GetProperty('DoubleBuffered', [System.Reflection.BindingFlags]'Instance,NonPublic')
$prop.SetValue($form, $true)

$form.Add_KeyDown({ if ($_.KeyCode -eq 'Escape') { $form.Close() } })

$form.Add_MouseDown({
    param($s, $e)
    if ($e.Button -eq 'Left') {
        if ($e.X -ge 668 -and $e.X -le 700 -and $e.Y -ge 14 -and $e.Y -le 44) { $form.Close(); return }
        $script:dragging = $true
        $script:dragPt   = $e.Location
    }
})
$form.Add_MouseMove({
    param($s, $e)
    $over = ($e.X -ge 668 -and $e.X -le 700 -and $e.Y -ge 14 -and $e.Y -le 44)
    if ($over -ne $script:hoverX) { $script:hoverX = $over; $form.Invalidate() }
    if ($script:dragging) {
        $form.Left += $e.X - $script:dragPt.X
        $form.Top  += $e.Y - $script:dragPt.Y
    }
})
$form.Add_MouseUp({ $script:dragging = $false })

# ---------------- paint ----------------
$form.Add_Paint({
    param($s, $e)
    $g = $e.Graphics
    $g.SmoothingMode     = 'AntiAlias'
    $g.TextRenderingHint = 'ClearTypeGridFit'
    $g.Clear($cBg)

    $W = $form.ClientSize.Width

    # top accent line
    $lr = [System.Drawing.RectangleF]::new([float]0, [float]0, [float]$W, [float]3)
    $lg = [System.Drawing.Drawing2D.LinearGradientBrush]::new($lr, $cAccent, $cAccent2, [float]0)
    $g.FillRectangle($lg, $lr)
    $lg.Dispose()

    # header
    Draw-Text $g 'TV BACKUP' $fTitle $cText 28 18

    $chipTxt = if ($script:S.ok) { "{0}   {1}/{2}" -f $script:S.phase, [math]::Max(1,$script:S.index), [math]::Max(1,$script:S.count) } else { 'waiting' }
    $chipSz  = $g.MeasureString($chipTxt, $fSmall)
    $chipW   = $chipSz.Width + 20
    $chipR   = [System.Drawing.RectangleF]::new([float](660 - $chipW), [float]15, [float]$chipW, [float]22)
    $chipP   = Round-Path $chipR 11
    $chipB   = New-Object System.Drawing.SolidBrush($cPanel2)
    $g.FillPath($chipB, $chipP)
    $chipB.Dispose()
    $penC = New-Object System.Drawing.Pen($cLine, 1)
    $g.DrawPath($penC, $chipP)
    $penC.Dispose()
    Draw-Text $g $chipTxt $fSmall $cDim ($chipR.X + 10) 19

    # close
    $xCol = if ($script:hoverX) { $cRed } else { $cFaint }
    Draw-Text $g 'X' $fSub $xCol 684 17

    if (-not $script:S.ok) {
        Draw-Text $g 'waiting for a backup run' $fSub $cDim 28 120
        Draw-Text $g 'meta\progress.json not found yet' $fSmall $cFaint 28 146
        return
    }

    $overall = $script:S.phaseDone + $script:S.partDone
    $frac    = if ($script:S.phaseTotal -gt 0) { $overall / $script:S.phaseTotal } else { 0.0 }
    if ($frac -lt 0) { $frac = 0.0 }
    if ($frac -gt 1) { $frac = 1.0 }
    $pct = $frac * 100

    $stateCol = switch ($script:S.state) {
        'complete'  { $cGreen }
        'error'     { $cRed }
        'verifying' { $cAmber }
        default     { $cText }
    }

    # big percentage
    Draw-Text $g ("{0:N1}%" -f $pct) $fBig $stateCol 26 50

    $sub = if ($script:S.state -eq 'complete') {
        'phase complete'
    } elseif ($script:S.state -eq 'verifying') {
        "verifying sha256   $($script:S.message)"
    } elseif ($script:S.partTotal -gt 0) {
        "{0}   {1:N1} / {2:N1} MB" -f $script:S.current, ($script:S.partDone / 1MB), ($script:S.partTotal / 1MB)
    } else {
        $script:S.state
    }
    $note = Get-StaleNote $script:S.updated $script:S.state
    if ($note) { $sub = "$sub$note" }
    $subCol = if ($note) { $cAmber } else { $cDim }
    Draw-Text $g $sub $fSub $subCol 30 128

    # main bar
    $barR = [System.Drawing.RectangleF]::new([float]28, [float]160, [float]664, [float]24)
    $trackP = Round-Path $barR 12
    $trackB = New-Object System.Drawing.SolidBrush($cPanel)
    $g.FillPath($trackB, $trackP)
    $trackB.Dispose()
    $tp = New-Object System.Drawing.Pen($cLine, 1)
    $g.DrawPath($tp, $trackP)
    $tp.Dispose()

    if ($frac -gt 0.001) {
        $fw = [float]($barR.Width * $frac)
        if ($fw -lt 24) { $fw = 24 }
        $fillR = [System.Drawing.RectangleF]::new([float]$barR.X, [float]$barR.Y, [float]$fw, [float]$barR.Height)
        $fillP = Round-Path $fillR 12
        $c1 = if ($script:S.state -eq 'complete') { $cGreen } else { $cAccent }
        $c2 = if ($script:S.state -eq 'complete') { C '#22C55E' } elseif ($script:S.state -eq 'error') { $cRed } else { $cAccent2 }
        $fg = [System.Drawing.Drawing2D.LinearGradientBrush]::new($fillR, $c1, $c2, [float]0)
        $g.FillPath($fg, $fillP)
        $fg.Dispose()

        # shimmer sweep
        $g.SetClip($fillP)
        $bandW = 90
        $bx = $barR.X + ($script:shimmer % ([int]$barR.Width + $bandW)) - $bandW
        $br2 = New-Object System.Drawing.SolidBrush([System.Drawing.Color]::FromArgb(26, 255, 255, 255))
        $g.FillRectangle($br2, [float]$bx, $barR.Y, [float]$bandW, $barR.Height)
        $br2.Dispose()
        $g.ResetClip()
    }

    # stat blocks
    $doneGb  = $overall / 1GB
    $totGb   = $script:S.phaseTotal / 1GB
    $stats = @(
        @{ cap = 'RATE';  val = ("{0:N2} MB/s" -f $script:S.rate) },
        @{ cap = 'ETA';   val = (Format-Eta $script:S.etaSec) },
        @{ cap = 'PHASE'; val = ("{0:N2} / {1:N2} GB" -f $doneGb, $totGb) }
    )
    $sx = 30
    foreach ($st in $stats) {
        Draw-Text $g $st.cap $fCap $cFaint $sx 200
        Draw-Text $g $st.val $fVal $cText $sx 212
        $sx += 222
    }

    # divider
    $dp = New-Object System.Drawing.Pen($cLine, 1)
    $g.DrawLine($dp, 28, 250, $W - 28, 250)
    $dp.Dispose()

    # rows: six fit between y=280 and the footer at 486. A 52-partition plan
    # used to draw every row, so everything past ~6 was off the form.
    $maxRows  = 6
    $plan     = @($script:S.plan)
    $planCount = $plan.Count
    $curIdx   = 0
    for ($i = 0; $i -lt $planCount; $i++) {
        if ($plan[$i] -eq $script:S.current) { $curIdx = $i; break }
    }
    $first = [math]::Max(0, $curIdx - [int][math]::Floor($maxRows / 2))
    if (($first + $maxRows) -gt $planCount) { $first = [math]::Max(0, $planCount - $maxRows) }
    $last  = [math]::Min($planCount - 1, $first + $maxRows - 1)

    if ($planCount -gt 0) {
        Draw-Text $g ("PARTITIONS  {0}-{1} of {2}" -f ($first + 1), ($last + 1), $planCount) $fCap $cFaint 30 260
    } else {
        Draw-Text $g 'PARTITIONS' $fCap $cFaint 30 260
    }

    # rows
    $y = 280
    for ($i = $first; $i -le $last; $i++) {
        $name = $plan[$i]
        $hit  = $script:S.completed | Where-Object { $_.partition -eq $name } | Select-Object -First 1

        $rowR = [System.Drawing.RectangleF]::new([float]28, [float]($y - 4), [float]664, [float]26)
        if ($i % 2 -eq 0) {
            $rowP = Round-Path $rowR 6
            $rowB = New-Object System.Drawing.SolidBrush($cPanel)
            $g.FillPath($rowB, $rowP)
            $rowB.Dispose()
        }

        $dotCol = $cFaint
        $stateTxt = 'pending'
        $stateCol2 = $cFaint
        $hashTxt = ''
        $hashCol = $cDim

        if ($hit) {
            switch ($hit.verify) {
                'device'   { $dotCol = $cGreen; $stateTxt = 'sha256 verified';  $stateCol2 = $cGreen }
                'existing' { $dotCol = $cGreen; $stateTxt = 'already present';   $stateCol2 = $cGreen }
                'mismatch' { $dotCol = $cRed;   $stateTxt = 'HASH MISMATCH';     $stateCol2 = $cRed }
                default    { $dotCol = $cAmber; $stateTxt = 'hashed, size exact'; $stateCol2 = $cAmber }
            }
            $sha = [string]$hit.sha256
            if ($sha.Length -gt 10) { $sha = $sha.Substring(0, 10) }
            $hashTxt = '{0}  {1:N0} MB' -f $sha, $hit.mb
            $hashCol = if ($hit.verify -eq 'mismatch') { $cRed } else { $cDim }
        } elseif ($name -eq $script:S.current) {
            $dotCol    = $cAccent
            $stateTxt  = if ($script:S.state -eq 'verifying') { 'verifying sha256...' } else { 'dumping...' }
            $stateCol2 = $cAccent
            if ($script:S.partTotal -gt 0) {
                $pctRow = ($script:S.partDone / $script:S.partTotal) * 100
                $hashTxt = '{0:N0}%  {1:N0} / {2:N0} MB' -f $pctRow, ($script:S.partDone / 1MB), ($script:S.partTotal / 1MB)
            }
        }

        $db = New-Object System.Drawing.SolidBrush($dotCol)
        $g.FillEllipse($db, 38, ($y + 4), 7, 7)
        $db.Dispose()

        Draw-Text $g $name $fRow $cText 56 $y
        Draw-Text $g $stateTxt $fSmall $stateCol2 200 $y
        Draw-Text $g $hashTxt $fTiny $hashCol 686 $y 'right'

        $y += 30
    }

    # footer
    $ver  = @($script:S.completed | Where-Object { $_.verify -eq 'device' }).Count
    $loc  = @($script:S.completed | Where-Object { $_.verify -eq 'local' }).Count
    $foot = if ($script:S.state -eq 'complete') { 'COMPLETE' } else { "sha256 verified {0}   local {1}" -f $ver, $loc }
    Draw-Text $g $foot $fSmall $cDim 30 486
    Draw-Text $g 'meta\progress.json' $fTiny $cFaint 686 489 'right'
})

# ---------------- timer ----------------
$timer = New-Object System.Windows.Forms.Timer
$timer.Interval = 400
$timer.Add_Tick({
    Read-State
    $script:shimmer += 22
    $form.Invalidate()
})
$timer.Start()

Read-State
[void][System.Windows.Forms.Application]::Run($form)
