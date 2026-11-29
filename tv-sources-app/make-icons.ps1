# Draws the white line icons (96x96, transparent) used by the Sources / Paramètres screens
# and the home-screen banners. Pure GDI+ shapes, no third-party glyphs.
Add-Type -AssemblyName System.Drawing
$out = Join-Path $PSScriptRoot 'res\drawable-xhdpi'
New-Item -ItemType Directory -Force $out | Out-Null
$S = 96

function New-Icon([scriptblock]$draw, [string]$name, [float]$w = 6) {
  $bmp = New-Object System.Drawing.Bitmap $S, $S
  $g = [System.Drawing.Graphics]::FromImage($bmp)
  $g.SmoothingMode = 'AntiAlias'
  $pen = New-Object System.Drawing.Pen ([System.Drawing.Color]::White), $w
  $pen.StartCap = 'Round'; $pen.EndCap = 'Round'; $pen.LineJoin = 'Round'
  $fill = [System.Drawing.Brushes]::White
  & $draw $g $pen $fill
  $bmp.Save((Join-Path $out "$name.png"), [System.Drawing.Imaging.ImageFormat]::Png)
  $g.Dispose(); $bmp.Dispose()
}
function RR($x, $y, $w, $h, $r) {
  $p = New-Object System.Drawing.Drawing2D.GraphicsPath
  $p.AddArc($x, $y, 2*$r, 2*$r, 180, 90); $p.AddArc($x+$w-2*$r, $y, 2*$r, 2*$r, 270, 90)
  $p.AddArc($x+$w-2*$r, $y+$h-2*$r, 2*$r, 2*$r, 0, 90); $p.AddArc($x, $y+$h-2*$r, 2*$r, 2*$r, 90, 90)
  $p.CloseFigure(); $p
}

# TV: screen + stand
New-Icon { param($g,$p,$f) $g.DrawPath($p, (RR 12 18 72 48 8)); $g.DrawLine($p, 36, 80, 60, 80); $g.DrawLine($p, 48, 66, 48, 80) } 'ic_tv'
# HDMI connector
New-Icon { param($g,$p,$f)
  $pts = [System.Drawing.PointF[]]@((New-Object System.Drawing.PointF 14,32),(New-Object System.Drawing.PointF 82,32),(New-Object System.Drawing.PointF 82,52),(New-Object System.Drawing.PointF 72,64),(New-Object System.Drawing.PointF 24,64),(New-Object System.Drawing.PointF 14,52))
  $g.DrawPolygon($p, $pts); $g.DrawLine($p, 30, 46, 66, 46) } 'ic_hdmi'
# Sources: stacked layers
New-Icon { param($g,$p,$f) $g.DrawPath($p, (RR 26 14 56 40 7)); $g.DrawPath($p, (RR 14 40 56 40 7)) } 'ic_sources'
# Gear
New-Icon { param($g,$p,$f)
  $g.DrawEllipse($p, 26, 26, 44, 44); $g.DrawEllipse($p, 40, 40, 16, 16)
  $t = New-Object System.Drawing.Pen ([System.Drawing.Color]::White), 12
  for ($i = 0; $i -lt 8; $i++) { $a = $i * [Math]::PI / 4; $g.DrawLine($t, 48 + 22*[Math]::Cos($a), 48 + 22*[Math]::Sin($a), 48 + 32*[Math]::Cos($a), 48 + 32*[Math]::Sin($a)) } } 'ic_settings'
# Picture: frame + sun + mountain
New-Icon { param($g,$p,$f) $g.DrawPath($p, (RR 12 18 72 60 8)); $g.DrawEllipse($p, 56, 30, 12, 12)
  $g.DrawLines($p, [System.Drawing.PointF[]]@((New-Object System.Drawing.PointF 18,70),(New-Object System.Drawing.PointF 40,46),(New-Object System.Drawing.PointF 56,62),(New-Object System.Drawing.PointF 64,54),(New-Object System.Drawing.PointF 80,70))) } 'ic_picture'
# Sound: speaker + waves
New-Icon { param($g,$p,$f)
  $g.DrawPolygon($p, [System.Drawing.PointF[]]@((New-Object System.Drawing.PointF 14,38),(New-Object System.Drawing.PointF 28,38),(New-Object System.Drawing.PointF 46,22),(New-Object System.Drawing.PointF 46,74),(New-Object System.Drawing.PointF 28,58),(New-Object System.Drawing.PointF 14,58)))
  $g.DrawArc($p, 44, 34, 20, 28, -60, 120); $g.DrawArc($p, 42, 22, 38, 52, -60, 120) } 'ic_sound'
# Channels: antenna
New-Icon { param($g,$p,$f) $g.DrawLine($p, 48, 40, 48, 82); $g.DrawLine($p, 30, 82, 66, 82); $g.FillEllipse($f, 42, 32, 12, 12)
  $g.DrawArc($p, 30, 20, 36, 36, 200, 50); $g.DrawArc($p, 30, 20, 36, 36, 290, 50); $g.DrawArc($p, 18, 8, 60, 60, 205, 45); $g.DrawArc($p, 18, 8, 60, 60, 290, 45) } 'ic_channels'
# Scan: magnifier
New-Icon { param($g,$p,$f) $g.DrawEllipse($p, 16, 16, 46, 46); $g.DrawLine($p, 56, 56, 80, 80) } 'ic_search'
# General TV: sliders
New-Icon { param($g,$p,$f) foreach ($y in 26, 48, 70) { $g.DrawLine($p, 14, $y, 82, $y) }
  $g.FillEllipse($f, 54, 19, 14, 14); $g.FillEllipse($f, 26, 41, 14, 14); $g.FillEllipse($f, 60, 63, 14, 14) } 'ic_tune'
# Wi-Fi: arcs + dot
New-Icon { param($g,$p,$f) $g.FillEllipse($f, 42, 70, 12, 12); $g.DrawArc($p, 30, 50, 36, 36, 225, 90); $g.DrawArc($p, 16, 34, 64, 64, 225, 90); $g.DrawArc($p, 4, 20, 88, 88, 225, 90) } 'ic_wifi'
# Ethernet: plug
New-Icon { param($g,$p,$f) $g.DrawPath($p, (RR 22 30 52 40 6)); foreach ($x in 34, 44, 54, 64) { $g.DrawLine($p, $x - 2, 30, $x - 2, 42) }; $g.DrawLine($p, 48, 70, 48, 84) } 'ic_ethernet'
# Bluetooth rune
New-Icon { param($g,$p,$f) $g.DrawLines($p, [System.Drawing.PointF[]]@((New-Object System.Drawing.PointF 30,32),(New-Object System.Drawing.PointF 64,62),(New-Object System.Drawing.PointF 48,78),(New-Object System.Drawing.PointF 48,18),(New-Object System.Drawing.PointF 64,34),(New-Object System.Drawing.PointF 30,64))) } 'ic_bluetooth'
# Language: globe
New-Icon { param($g,$p,$f) $g.DrawEllipse($p, 14, 14, 68, 68); $g.DrawEllipse($p, 34, 14, 28, 68); $g.DrawLine($p, 14, 48, 82, 48); $g.DrawArc($p, 20, 24, 56, 20, 200, 140); $g.DrawArc($p, 20, 52, 56, 20, 20, 140) } 'ic_language'
# Date & time: clock
New-Icon { param($g,$p,$f) $g.DrawEllipse($p, 14, 14, 68, 68); $g.DrawLine($p, 48, 48, 48, 28); $g.DrawLine($p, 48, 48, 62, 56) } 'ic_time'
# Keyboard
New-Icon { param($g,$p,$f) $g.DrawPath($p, (RR 10 26 76 46 7)); foreach ($x in 22, 36, 50, 64) { $g.FillEllipse($f, $x, 36, 8, 8) }; $g.DrawLine($p, 30, 60, 66, 60) } 'ic_keyboard' 6
# Accessibility: person
New-Icon { param($g,$p,$f) $g.FillEllipse($f, 41, 10, 14, 14); $g.DrawLine($p, 20, 36, 76, 36); $g.DrawLine($p, 48, 36, 48, 58); $g.DrawLine($p, 48, 58, 36, 84); $g.DrawLine($p, 48, 58, 60, 84) } 'ic_accessibility'
# About: i in circle
New-Icon { param($g,$p,$f) $g.DrawEllipse($p, 14, 14, 68, 68); $g.FillEllipse($f, 43, 28, 10, 10); $g.DrawLine($p, 48, 46, 48, 68) } 'ic_info'
# USB
New-Icon { param($g,$p,$f) $g.DrawPath($p, (RR 30 40 36 44 6)); $g.DrawPath($p, (RR 36 14 24 26 3)); $g.FillRectangle($f, 41, 22, 5, 7); $g.FillRectangle($f, 50, 22, 5, 7) } 'ic_usb'
# Apps grid
New-Icon { param($g,$p,$f) foreach ($x in 18, 54) { foreach ($y in 18, 54) { $g.DrawPath($p, (RR $x $y 24 24 5)) } } } 'ic_apps'

Get-ChildItem $out -Filter 'ic_*.png' | Measure-Object | Select-Object Count
