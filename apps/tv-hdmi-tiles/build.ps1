# Builds the one-tap Projectivy tiles: HDMI 1/2/3, TV, Paramètres (one small app each).
# Usage: powershell -File apps\tv-hdmi-tiles\build.ps1
# Writes apps\tv-hdmi-tiles\*.apk; does not touch the TV.
$ErrorActionPreference = 'Stop'
$jdkHome = $env:JAVA_HOME
if (-not $jdkHome) {
    foreach ($c in @('C:\Android\jdk-21.0.13+9', 'C:\Program Files\Eclipse Adoptium\jdk-21.0.13.10002-hotspot')) {
        if (Test-Path (Join-Path $c 'bin\javac.exe')) { $jdkHome = $c; break }
    }
}
if (-not $jdkHome) { $jdkHome = 'C:\Program Files\Eclipse Adoptium\jdk-21.0.13.10002-hotspot' }
$jdk  = Join-Path $jdkHome 'bin'
if (-not (Test-Path (Join-Path $jdk 'javac.exe'))) {
  throw "No JDK found: set JAVA_HOME to a JDK 21 ('$jdkHome' has no bin\javac.exe)."
}
$env:JAVA_HOME = $jdkHome
$sdk  = 'D:\Projects\tools\android-sdk'
$bt   = "$sdk\build-tools\35.0.0"
$jar  = "$sdk\platforms\android-34\android.jar"
$root = $PSScriptRoot
$art  = Join-Path $root '..\tv-sources-app\res\drawable-xhdpi'
$ks   = Join-Path $root '..\tv-sources-app\tvsources.keystore'

# id (package suffix), label, banner, icon, cmd, launch
$tiles = @(
  @('hdmi1',    'HDMI 1',     'banner_hdmi1',    'icon_hdmi',     'hdmi1', ''),
  @('hdmi2',    'HDMI 2',     'banner_hdmi2',    'icon_hdmi',     'hdmi2', ''),
  @('hdmi3',    'HDMI 3',     'banner_hdmi3',    'icon_hdmi',     'hdmi3', ''),
  # TV = the antenna (digital TV), not "whatever input was last used"
  @('tile.tv',  'TV',         'banner_tv',       'icon_tv',       'dtv',   ''),
  @('tile.settings', 'Paramètres', 'banner_settings', 'icon_settings', '', 'com.local.tvsources/com.local.tvsources.SettingsActivity')
)

foreach ($t in $tiles) {
  $id, $label, $banner, $icon, $cmd, $launch = $t
  $b = Join-Path $root "build\$id"
  Remove-Item -Recurse -Force $b -ErrorAction SilentlyContinue
  New-Item -ItemType Directory -Force "$b\res\drawable-xhdpi", "$b\res\values", "$b\classes", "$b\dex", "$b\gen" | Out-Null

  Copy-Item "$art\$banner.png" "$b\res\drawable-xhdpi\banner.png"
  Copy-Item "$art\$icon.png" "$b\res\drawable-xhdpi\icon.png"
  $utf8 = New-Object Text.UTF8Encoding $false
  [IO.File]::WriteAllText("$b\res\values\strings.xml",
    "<resources><string name=`"cmd`">$cmd</string><string name=`"launch`">$launch</string><string name=`"label`">$label</string></resources>", $utf8)
  $m = [IO.File]::ReadAllText("$root\AndroidManifest.template.xml", [Text.Encoding]::UTF8).Replace('com.local.hdmi{{N}}', "com.local.$id").Replace('HDMI {{N}}', '@string/label')
  [IO.File]::WriteAllText("$b\AndroidManifest.xml", $m, $utf8)

  & "$bt\aapt2.exe" compile --dir "$b\res" -o "$b\res.zip"
  if ($LASTEXITCODE) { throw "aapt2 compile failed ($id)" }
  & "$bt\aapt2.exe" link -I $jar --manifest "$b\AndroidManifest.xml" -o "$b\unsigned.apk" "$b\res.zip" `
      --java "$b\gen" --custom-package com.local.hdmi --min-sdk-version 28 --target-sdk-version 34
  if ($LASTEXITCODE) { throw "aapt2 link failed ($id)" }

  $src = @(Get-ChildItem -Recurse "$root\src", "$b\gen" -Filter *.java | ForEach-Object FullName)
  & "$jdk\javac.exe" --release 8 -Xlint:-options -nowarn -encoding UTF-8 -classpath $jar -d "$b\classes" @src
  if ($LASTEXITCODE) { throw "javac failed ($id)" }
  Push-Location "$b\classes"; & "$jdk\jar.exe" cf "$b\classes.jar" .; Pop-Location
  & "$bt\d8.bat" --release --min-api 28 --lib $jar --output "$b\dex" "$b\classes.jar"
  if ($LASTEXITCODE) { throw "d8 failed ($id)" }
  Push-Location "$b\dex"; & "$jdk\jar.exe" uf "$b\unsigned.apk" classes.dex; Pop-Location

  & "$bt\zipalign.exe" -f 4 "$b\unsigned.apk" "$b\aligned.apk"
  if ($LASTEXITCODE) { throw "zipalign failed ($id)" }
  & "$bt\apksigner.bat" sign --ks $ks --ks-pass pass:tvsources --key-pass pass:tvsources --out "$b\signed.apk" "$b\aligned.apk"
  if ($LASTEXITCODE) { throw "apksigner failed ($id)" }
  & "$bt\apksigner.bat" verify "$b\signed.apk"
  if ($LASTEXITCODE) { throw "apksigner verify failed ($id)" }
  # Replace the last-good artifact only once the new one signs and verifies.
  Copy-Item "$b\signed.apk" "$root\$id.apk" -Force
}
Get-ChildItem "$root\*.apk" | Select-Object Name, Length
