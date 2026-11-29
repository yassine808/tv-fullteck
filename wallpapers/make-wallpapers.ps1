# Minimal wallpapers for Projectivy: solid / soft-gradient black, gray and slate,
# dark enough that white tile text keeps strong contrast. 1920x1080 PNG.
Add-Type -AssemblyName System.Drawing
$out = Join-Path $PSScriptRoot 'png'
New-Item -ItemType Directory -Force $out | Out-Null
$W = 1920; $H = 1080
function C($hex) { [System.Drawing.ColorTranslator]::FromHtml($hex) }

function New-Canvas { $b = New-Object System.Drawing.Bitmap $W,$H; $g = [System.Drawing.Graphics]::FromImage($b); $g.SmoothingMode='AntiAlias'; $g.InterpolationMode='HighQualityBicubic'; ,@($b,$g) }
function Save($pair, $name) { $pair[0].Save((Join-Path $out $name), [System.Drawing.Imaging.ImageFormat]::Png); $pair[1].Dispose(); $pair[0].Dispose() }

function Solid($name, $hex) { $p = New-Canvas; $p[1].Clear((C $hex)); Save $p $name }

function Linear($name, $a, $b, $angle) {
  $p = New-Canvas; $r = New-Object System.Drawing.Rectangle 0,0,$W,$H
  $br = New-Object System.Drawing.Drawing2D.LinearGradientBrush $r,(C $a),(C $b),$angle
  $p[1].FillRectangle($br,$r); Save $p $name
}

# centre glow fading to the edge colour (vignette)
function Glow($name, $center, $edge, [float]$cx, [float]$cy) {
  $p = New-Canvas; $p[1].Clear((C $edge))
  $path = New-Object System.Drawing.Drawing2D.GraphicsPath
  $path.AddEllipse([float](-0.35*$W), [float](-0.45*$H), [float](1.7*$W), [float](1.9*$H))
  $pg = New-Object System.Drawing.Drawing2D.PathGradientBrush $path
  $pg.CenterPoint = New-Object System.Drawing.PointF ($cx*$W), ($cy*$H)
  $pg.CenterColor = (C $center); $pg.SurroundColors = @((C $edge))
  $p[1].FillPath($pg,$path); Save $p $name
}

# contrast piece: dark field split by one thin light line
function Split($name, $bg, $line, [float]$x) {
  $p = New-Canvas; $p[1].Clear((C $bg))
  $pen = New-Object System.Drawing.Pen (C $line), 3
  $p[1].DrawLine($pen, [float]($x*$W), 0, [float]($x*$W - 0.18*$W), [float]$H)
  Save $p $name
}

Solid  '01-black.png'            '#000000'
Solid  '02-graphite.png'         '#141518'
Solid  '03-charcoal.png'         '#22252B'
Linear '04-black-to-gray.png'    '#050506' '#2E3138' 90
Linear '05-slate-diagonal.png'   '#0B0E14' '#323846' 35
Glow   '06-gray-glow.png'        '#3A3D44' '#08090B' 0.5 0.35
Glow   '07-cool-glow.png'        '#28324A' '#05070C' 0.75 0.25
Split  '08-black-line.png'       '#060607' '#9AA0AA' 0.78
Linear '09-steel.png'            '#1A1D23' '#0A0B0D' 160
Split  '10-graphite-line.png'    '#17191D' '#E6E8EC' 0.30
Get-ChildItem $out | Select-Object Name, @{n='KB';e={[int]($_.Length/1KB)}}
