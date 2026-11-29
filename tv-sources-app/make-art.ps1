# Draws the home-screen banners (320x180) and launcher icons (192x192) into res\drawable-xhdpi.
# Style: deep gradient, small icon top-left, large faint icon on the right, bold title.
# Needs make-icons.ps1 to have run first (uses its ic_*.png).
Add-Type -AssemblyName System.Drawing
$out = Join-Path $PSScriptRoot 'res\drawable-xhdpi'
New-Item -ItemType Directory -Force $out | Out-Null
function C($hex) { [System.Drawing.ColorTranslator]::FromHtml($hex) }

function Draw-Faded($g, $img, $x, $y, $size, [float]$alpha) {
  $cm = New-Object System.Drawing.Imaging.ColorMatrix; $cm.Matrix33 = $alpha
  $ia = New-Object System.Drawing.Imaging.ImageAttributes; $ia.SetColorMatrix($cm)
  $g.DrawImage($img, (New-Object System.Drawing.Rectangle $x, $y, $size, $size), 0, 0, $img.Width, $img.Height, 'Pixel', $ia)
}

function Draw-Banner($file, $title, $sub, $c1, $c2, $icon) {
  $bmp = New-Object System.Drawing.Bitmap 320, 180
  $g = [System.Drawing.Graphics]::FromImage($bmp)
  $g.SmoothingMode = 'AntiAlias'; $g.TextRenderingHint = 'AntiAliasGridFit'; $g.InterpolationMode = 'HighQualityBicubic'
  $rect = New-Object System.Drawing.Rectangle 0, 0, 320, 180
  $br = New-Object System.Drawing.Drawing2D.LinearGradientBrush $rect, (C $c1), (C $c2), 35
  $g.FillRectangle($br, $rect)
  $ic = [System.Drawing.Image]::FromFile((Join-Path $out "$icon.png"))
  Draw-Faded $g $ic 178 18 150 0.16
  Draw-Faded $g $ic 22 22 40 0.95
  $ic.Dispose()
  $g.DrawString($sub, (New-Object System.Drawing.Font 'Segoe UI', 12), (New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::FromArgb(200, 255, 255, 255))), 23, 104)
  $g.DrawString($title, (New-Object System.Drawing.Font 'Segoe UI Semibold', 28), [System.Drawing.Brushes]::White, 18, 122)
  $bmp.Save((Join-Path $out $file), [System.Drawing.Imaging.ImageFormat]::Png)
  $g.Dispose(); $bmp.Dispose()
}

function Draw-Icon($file, $c1, $c2, $icon) {
  $bmp = New-Object System.Drawing.Bitmap 192, 192
  $g = [System.Drawing.Graphics]::FromImage($bmp)
  $g.SmoothingMode = 'AntiAlias'; $g.InterpolationMode = 'HighQualityBicubic'
  $rect = New-Object System.Drawing.Rectangle 0, 0, 192, 192
  $br = New-Object System.Drawing.Drawing2D.LinearGradientBrush $rect, (C $c1), (C $c2), 45
  $p = New-Object System.Drawing.Drawing2D.GraphicsPath
  $p.AddArc(8, 8, 80, 80, 180, 90); $p.AddArc(104, 8, 80, 80, 270, 90); $p.AddArc(104, 104, 80, 80, 0, 90); $p.AddArc(8, 104, 80, 80, 90, 90); $p.CloseFigure()
  $g.FillPath($br, $p)
  $ic = [System.Drawing.Image]::FromFile((Join-Path $out "$icon.png")); Draw-Faded $g $ic 46 46 100 1.0; $ic.Dispose()
  $bmp.Save((Join-Path $out $file), [System.Drawing.Imaging.ImageFormat]::Png)
  $g.Dispose(); $bmp.Dispose()
}

#           file                   title         subtitle                 from       to         icon
Draw-Banner 'banner.png'           'Sources'     'HDMI · USB · TV'        '#2F6FED' '#0B1A3A' 'ic_sources'
Draw-Banner 'banner_hdmi1.png'     'HDMI 1'      'Entrée'                 '#2F6FED' '#132B5E' 'ic_hdmi'
Draw-Banner 'banner_hdmi2.png'     'HDMI 2'      'Entrée'                 '#5B4BDB' '#1E1A55' 'ic_hdmi'
Draw-Banner 'banner_hdmi3.png'     'HDMI 3'      'Entrée'                 '#13A386' '#0A3D33' 'ic_hdmi'
Draw-Banner 'banner_settings.png'  'Paramètres'  'Image · Son · Réseau'   '#3A4150' '#12151B' 'ic_settings'
Draw-Banner 'banner_tv.png'        'TV'          'Télévision en direct'   '#D9473F' '#4A1410' 'ic_tv'
Draw-Icon   'icon.png'             '#2F6FED' '#0B1A3A' 'ic_sources'
Draw-Icon   'icon_hdmi.png'        '#2F6FED' '#132B5E' 'ic_hdmi'
Draw-Icon   'icon_settings.png'    '#3A4150' '#12151B' 'ic_settings'
Draw-Icon   'icon_tv.png'          '#D9473F' '#4A1410' 'ic_tv'
'ok'
