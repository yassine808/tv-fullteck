$ErrorActionPreference = "Stop"

$t    = "C:\Users\halah\AppData\Local\Temp\opencode\build"
$proj = "C:\Users\halah\AppData\Local\Temp\opencode\launcher"
$sdk  = "$t\sdk"
$bt   = "$sdk\build-tools\35.0.0"
$aj   = "$sdk\platforms\android-35\android.jar"
$jdk  = (Get-ChildItem "$t\jdk" -Directory | Select-Object -First 1).FullName
$out  = "$proj\out"

$env:JAVA_HOME = $jdk
$env:PATH = "$jdk\bin;$env:PATH"

Remove-Item $out -Recurse -Force -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Path "$out\compiled", "$out\gen", "$out\classes", "$out\dex" -Force | Out-Null

Write-Host "=== aapt2 compile ==="
& "$bt\aapt2.exe" compile --dir "$proj\res" -o "$out\compiled\res.zip"
if ($LASTEXITCODE -ne 0) { throw "aapt2 compile failed" }

Write-Host "=== aapt2 link ==="
& "$bt\aapt2.exe" link -o "$out\base.apk" -I "$aj" `
    --manifest "$proj\AndroidManifest.xml" `
    "$out\compiled\res.zip" `
    --java "$out\gen" `
    --min-sdk-version 21 --target-sdk-version 34 `
    --version-code 1 --version-name "1.0" `
    --auto-add-overlay
if ($LASTEXITCODE -ne 0) { throw "aapt2 link failed" }

Write-Host "=== javac ==="
$srcs = @(Get-ChildItem "$proj\src" -Recurse -Filter *.java | ForEach-Object { $_.FullName })
$gens = @(Get-ChildItem "$out\gen" -Recurse -Filter *.java | ForEach-Object { $_.FullName })
& "$jdk\bin\javac.exe" -source 8 -target 8 -bootclasspath "$aj" -classpath "$aj" `
    -encoding UTF-8 -nowarn -d "$out\classes" @($srcs + $gens)
if ($LASTEXITCODE -ne 0) { throw "javac failed" }

Write-Host "=== jar ==="
& "$jdk\bin\jar.exe" cf "$out\classes.jar" -C "$out\classes" .

Write-Host "=== d8 ==="
& "$bt\d8.bat" --lib "$aj" --min-api 21 --output "$out\dex" "$out\classes.jar"
if ($LASTEXITCODE -ne 0) { throw "d8 failed" }

Write-Host "=== add classes.dex to apk ==="
Copy-Item "$out\base.apk" "$out\unsigned.apk" -Force
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::Open("$out\unsigned.apk", [System.IO.Compression.ZipArchiveMode]::Update)
$existing = $zip.GetEntry("classes.dex")
if ($existing) { $existing.Delete() }
[System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, "$out\dex\classes.dex", "classes.dex", [System.IO.Compression.CompressionLevel]::Optimal) | Out-Null
$zip.Dispose()

Write-Host "=== zipalign ==="
& "$bt\zipalign.exe" -f -p 4 "$out\unsigned.apk" "$out\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "zipalign failed" }

if (-not (Test-Path "$proj\debug.keystore")) {
    Write-Host "=== keystore ==="
    & "$jdk\bin\keytool.exe" -genkeypair -keystore "$proj\debug.keystore" `
        -storepass android -keypass android -alias tvhome -keyalg RSA -keysize 2048 `
        -validity 10000 -dname "CN=TvHome, O=TvHome, C=FR"
}

Write-Host "=== sign ==="
& "$bt\apksigner.bat" sign --ks "$proj\debug.keystore" --ks-pass pass:android `
    --key-pass pass:android --ks-key-alias tvhome `
    --out "$out\tvhome.apk" "$out\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "apksigner failed" }

Write-Host "=== verify ==="
& "$bt\apksigner.bat" verify --print-certs "$out\tvhome.apk" | Select-Object -First 6

$apk = Get-Item "$out\tvhome.apk"
Write-Host "BUILT: $($apk.FullName)  $($apk.Length) bytes"
