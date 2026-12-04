# Builds com.tvhome.modern (HomeActivity) into launcher\tvhome.apk, without Gradle:
# aapt2 -> javac -> d8 -> zipalign -> apksigner.
# Sources, resources, manifest and debug.keystore are all in this folder; nothing is read
# from %TEMP% any more.
# Usage: powershell -File launcher\build.ps1
# Writes launcher\tvhome.apk; does not touch the TV.
$ErrorActionPreference = "Stop"

$root = $PSScriptRoot
$sdk  = 'D:\Projects\tools\android-sdk'
$bt   = "$sdk\build-tools\35.0.0"
$aj   = "$sdk\platforms\android-34\android.jar"

$jdkHome = $env:JAVA_HOME
if (-not $jdkHome) {
    foreach ($c in @("C:\Android\jdk-21.0.13+9", "C:\Program Files\Eclipse Adoptium\jdk-21.0.13.10002-hotspot")) {
        if (Test-Path (Join-Path $c "bin\javac.exe")) { $jdkHome = $c; break }
    }
}
if (-not $jdkHome) { $jdkHome = "C:\Program Files\Eclipse Adoptium\jdk-21.0.13.10002-hotspot" }
$jdk  = Join-Path $jdkHome "bin"
$out  = Join-Path $root "build"

if (-not (Test-Path (Join-Path $jdk "javac.exe"))) {
    throw "No JDK found: set JAVA_HOME to a JDK 21 ('$jdkHome' has no bin\javac.exe)."
}
if (-not (Test-Path $aj)) { throw "android.jar not found: $aj" }
if (-not (Test-Path (Join-Path $root "src"))) { throw "source folder missing: $root\src" }
if (-not (Test-Path (Join-Path $root "res"))) { throw "resource folder missing: $root\res" }

$env:JAVA_HOME = $jdkHome
$env:PATH = "$jdk;$env:PATH"

Remove-Item $out -Recurse -Force -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Path "$out\compiled", "$out\gen", "$out\classes", "$out\dex" -Force | Out-Null

Write-Host "=== aapt2 compile ==="
& "$bt\aapt2.exe" compile --dir "$root\res" -o "$out\compiled\res.zip"
if ($LASTEXITCODE -ne 0) { throw "aapt2 compile failed" }

# target 28: the last API level whose apps may still switch Wi-Fi on/off themselves
Write-Host "=== aapt2 link ==="
& "$bt\aapt2.exe" link -o "$out\base.apk" -I "$aj" `
    --manifest "$root\AndroidManifest.xml" `
    "$out\compiled\res.zip" `
    --java "$out\gen" `
    --min-sdk-version 21 --target-sdk-version 28 `
    --version-code 6 --version-name "3.3" `
    --auto-add-overlay
if ($LASTEXITCODE -ne 0) { throw "aapt2 link failed" }

Write-Host "=== javac ==="
$srcs = @(Get-ChildItem "$root\src" -Recurse -Filter *.java | ForEach-Object { $_.FullName })
$gens = @(Get-ChildItem "$out\gen" -Recurse -Filter *.java | ForEach-Object { $_.FullName })
& "$jdk\javac.exe" --release 8 -Xlint:-options -nowarn -encoding UTF-8 -classpath "$aj" `
    -d "$out\classes" @($srcs + $gens)
if ($LASTEXITCODE -ne 0) { throw "javac failed" }

Write-Host "=== jar ==="
& "$jdk\jar.exe" cf "$out\classes.jar" -C "$out\classes" .

Write-Host "=== d8 ==="
& "$bt\d8.bat" --lib "$aj" --min-api 21 --output "$out\dex" "$out\classes.jar"
if ($LASTEXITCODE -ne 0) { throw "d8 failed" }

Write-Host "=== add classes.dex to apk ==="
Copy-Item "$out\base.apk" "$out\unsigned.apk" -Force
Push-Location "$out\dex"
try {
    & "$jdk\jar.exe" uf "$out\unsigned.apk" classes.dex
    if ($LASTEXITCODE -ne 0) { throw "jar failed" }
} finally {
    Pop-Location
}

# assets (the Manrope font) go in stored with jar: aapt2 mangles asset paths on Windows
if (Test-Path "$root\assets") {
    Write-Host "=== add assets ==="
    Push-Location $root
    try {
        & "$jdk\jar.exe" uf0 "$out\unsigned.apk" assets
        if ($LASTEXITCODE -ne 0) { throw "jar assets failed" }
    } finally {
        Pop-Location
    }
}

Write-Host "=== zipalign ==="
& "$bt\zipalign.exe" -f -p 4 "$out\unsigned.apk" "$out\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "zipalign failed" }

$ks = Join-Path $root "debug.keystore"
if (-not (Test-Path $ks)) {
    Write-Host "=== keystore ==="
    & "$jdk\keytool.exe" -genkeypair -keystore $ks `
        -storepass android -keypass android -alias tvhome -keyalg RSA -keysize 2048 `
        -validity 10000 -dname "CN=TvHome, O=TvHome, C=FR"
    if ($LASTEXITCODE -ne 0) { throw "keytool failed" }
}

Write-Host "=== sign ==="
& "$bt\apksigner.bat" sign --ks $ks --ks-pass pass:android `
    --key-pass pass:android --ks-key-alias tvhome `
    --out "$out\tvhome.apk" "$out\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "apksigner failed" }

Write-Host "=== verify ==="
& "$bt\apksigner.bat" verify --print-certs "$out\tvhome.apk" | Select-Object -First 6
if ($LASTEXITCODE -ne 0) { throw "apksigner verify failed" }

# Only replace the last-good artifact once the new one is signed and verified.
Copy-Item "$out\tvhome.apk" "$root\tvhome.apk" -Force
$apk = Get-Item "$root\tvhome.apk"
Write-Host "BUILT: $($apk.FullName)  $($apk.Length) bytes"
