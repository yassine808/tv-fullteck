# Builds the start-up animation apps\bootvideo\bootvideo.mp4 (1920x1080, 30 fps, 8 s, no audio).
# Usage:
#   powershell -File apps\bootvideo\make.ps1 -Ffmpeg C:\path\to\ffmpeg.exe
# Renders frames with BootAnim.java (JDK 21, single-file launch) into a temp folder,
# then encodes H.264 with ffmpeg. Does not touch the TV; see README for the install step.
param(
    [Parameter(Mandatory = $true)][string]$Ffmpeg,
    [string]$Work = (Join-Path $env:TEMP 'bootvideo-frames')
)
$ErrorActionPreference = 'Stop'

$jdkHome = $env:JAVA_HOME
if (-not $jdkHome) {
    foreach ($c in @('C:\Android\jdk-21.0.13+9', 'C:\Program Files\Eclipse Adoptium\jdk-21.0.13.10002-hotspot')) {
        if (Test-Path (Join-Path $c 'bin\java.exe')) { $jdkHome = $c; break }
    }
}
if (-not $jdkHome) { $jdkHome = 'C:\Program Files\Eclipse Adoptium\jdk-21.0.13.10002-hotspot' }
$java = Join-Path $jdkHome 'bin\java.exe'
if (-not (Test-Path $java)) { throw "No JDK found: set JAVA_HOME to a JDK 21 ('$jdkHome' has no bin\java.exe)." }
if (-not (Test-Path $Ffmpeg)) { throw "ffmpeg not found: $Ffmpeg" }

Remove-Item $Work -Recurse -Force -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force -Path $Work | Out-Null

& $java (Join-Path $PSScriptRoot 'BootAnim.java') $Work (Join-Path $PSScriptRoot '..' | Join-Path -ChildPath 'launcher/assets/fonts/Manrope.ttf')
if ($LASTEXITCODE -ne 0) { throw "frame render failed" }

# lanczos upscale to the panel size; gradfun dithers the dark gradients so they do not band;
# High@4.0, yuv420p and +faststart are safe for the Hi3751 hardware decoder.
$mp4 = Join-Path $PSScriptRoot 'bootvideo.mp4'
& $Ffmpeg -y -loglevel error -framerate 30 -i (Join-Path $Work 'f%04d.png') `
    -vf "scale=1920:1080:flags=lanczos,gradfun=1.2:16,format=yuv420p" `
    -c:v libx264 -profile:v high -level 4.0 -preset slow -crf 17 -g 30 -movflags +faststart -an $mp4
if ($LASTEXITCODE -ne 0) { throw "ffmpeg encode failed" }
Get-Item $mp4 | Select-Object Name, Length
