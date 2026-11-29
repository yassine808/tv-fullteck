# Builds tv-sources.apk without Gradle: aapt2 -> javac -> d8 -> zipalign -> apksigner.
# Needs: build-tools;34.0.0 and platforms;android-34 in D:\projects\tools\android-sdk, and the JDK below.
$ErrorActionPreference = 'Stop'
$env:JAVA_HOME = 'C:\Program Files\Eclipse Adoptium\jdk-21.0.13.10002-hotspot'
$jdk  = "$env:JAVA_HOME\bin"
$sdk  = 'D:\projects\tools\android-sdk'
$bt   = "$sdk\build-tools\35.0.0"
$jar  = "$sdk\platforms\android-34\android.jar"
$root = $PSScriptRoot
$b    = Join-Path $root 'build'

Remove-Item -Recurse -Force $b -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force "$b\res", "$b\classes", "$b\dex" | Out-Null

& "$bt\aapt2.exe" compile --dir "$root\res" -o "$b\res\res.zip"
if ($LASTEXITCODE) { throw 'aapt2 compile failed' }
& "$bt\aapt2.exe" link -I $jar --manifest "$root\AndroidManifest.xml" -o "$b\unsigned.apk" "$b\res\res.zip" --java "$b\gen" --min-sdk-version 28 --target-sdk-version 34
if ($LASTEXITCODE) { throw 'aapt2 link failed' }

$src = @(Get-ChildItem -Recurse "$root\src", "$b\gen" -Filter *.java | ForEach-Object FullName)
& "$jdk\javac.exe" --release 8 -Xlint:-options -nowarn -encoding UTF-8 -classpath $jar -d "$b\classes" @src
if ($LASTEXITCODE) { throw 'javac failed' }

# d8 is given one jar (it trips on loose inner-class files on Windows paths)
Push-Location "$b\classes"; & "$jdk\jar.exe" cf "$b\classes.jar" .; Pop-Location
& "$bt\d8.bat" --release --min-api 28 --lib $jar --output "$b\dex" "$b\classes.jar"
if ($LASTEXITCODE) { throw 'd8 failed' }

Push-Location "$b\dex"; & "$jdk\jar.exe" uf "$b\unsigned.apk" classes.dex; Pop-Location
# assets added with jar (aapt2 -A on Windows writes "assets/fonts\x.ttf" paths); stored uncompressed
& "$jdk\jar.exe" uf0 "$b\unsigned.apk" -C "$root" assets
& "$bt\zipalign.exe" -f 4 "$b\unsigned.apk" "$b\aligned.apk"
if ($LASTEXITCODE) { throw 'zipalign failed' }

$ks = Join-Path $root 'tvsources.keystore'
if (-not (Test-Path $ks)) {
  & "$jdk\keytool.exe" -genkeypair -keystore $ks -alias tvsources -keyalg RSA -keysize 2048 -validity 10000 -storepass tvsources -keypass tvsources -dname 'CN=TV Sources (local)'
}
& "$bt\apksigner.bat" sign --ks $ks --ks-pass pass:tvsources --key-pass pass:tvsources --out "$root\tv-sources.apk" "$b\aligned.apk"
if ($LASTEXITCODE) { throw 'apksigner failed' }
Get-Item "$root\tv-sources.apk" | Select-Object Name, Length
