# Builds com.halah.homebridge (direct-boot HOME bridge)
$ErrorActionPreference = "Stop"

$bt   = "C:\Tools\android-re\sdk\build-tools\35.0.0"
$jar  = "C:\Tools\android-re\sdk\platforms\android-35\android.jar"
$jdk  = "C:\Program Files\Eclipse Adoptium\jdk-21.0.13.10002-hotspot"
$root = "D:\projects\tv-backup\homebridge"
$out  = Join-Path $root "build"

$env:JAVA_HOME = $jdk
$env:PATH = "$jdk\bin;$env:PATH"

Remove-Item $out -Recurse -Force -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force -Path (Join-Path $out "classes") | Out-Null

& "$jdk\bin\javac.exe" --release 8 -cp $jar -d (Join-Path $out "classes") (Join-Path $root "src\com\halah\homebridge\BootHomeActivity.java")
if ($LASTEXITCODE -ne 0) { throw "javac failed" }

& "$jdk\bin\jar.exe" cf (Join-Path $out "classes.jar") -C (Join-Path $out "classes") .
if ($LASTEXITCODE -ne 0) { throw "jar failed" }

& "$bt\d8.bat" --lib $jar --min-api 21 --output $out (Join-Path $out "classes.jar")
if ($LASTEXITCODE -ne 0) { throw "d8 failed" }

& "$bt\aapt.exe" package -f -M (Join-Path $root "AndroidManifest.xml") -I $jar -F (Join-Path $out "unsigned.apk")
if ($LASTEXITCODE -ne 0) { throw "aapt package failed" }

Push-Location $out
try {
    & "$bt\aapt.exe" add unsigned.apk classes.dex
    if ($LASTEXITCODE -ne 0) { throw "aapt add failed" }
} finally {
    Pop-Location
}

& "$bt\zipalign.exe" -f 4 (Join-Path $out "unsigned.apk") (Join-Path $out "aligned.apk")
if ($LASTEXITCODE -ne 0) { throw "zipalign failed" }

$ks = Join-Path $root "homebridge.jks"
if (-not (Test-Path $ks)) {
    & "$jdk\bin\keytool.exe" -genkeypair -keystore $ks -alias homebridge -keyalg RSA -keysize 2048 -validity 10000 -storepass homebridge -keypass homebridge -dname "CN=HomeBridge" -noprompt
    if ($LASTEXITCODE -ne 0) { throw "keytool failed" }
}

& "$bt\apksigner.bat" sign --ks $ks --ks-pass pass:homebridge --key-pass pass:homebridge --out (Join-Path $root "homebridge.apk") (Join-Path $out "aligned.apk")
if ($LASTEXITCODE -ne 0) { throw "apksigner sign failed" }

& "$bt\apksigner.bat" verify --print-certs (Join-Path $root "homebridge.apk")
Write-Host "OK: $root\homebridge.apk"
