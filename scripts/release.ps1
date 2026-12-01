<#
    release.ps1 - publish the launcher as a GitHub release for the in-app updater.

    The launcher (Reglages > Systeme > Mise a jour) reads the newest GitHub
    release whose tag starts with launcher-v, compares its versionCode with the
    installed one, then downloads and installs tvhome.apk through
    PackageInstaller. No PC is involved at update time.

    A release carries:
        tvhome.apk    built here, signed with apps\launcher\debug.keystore
        update.json   versionCode, versionName, apk, sha256

    Usage:
        powershell -File scripts\release.ps1 -Notes "what changed"
        powershell -File scripts\release.ps1 -Notes "..." -Draft

    Requires gh (authenticated) and a clean branch already pushed. The CI key is
    a throwaway key and cannot replace an installed app, so the release is built
    here with the lab key the TV trusts. Does not touch the TV.
#>
param(
    [Parameter(Mandatory = $true)][string]$Notes,
    [switch]$Draft
)

$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
Set-Location $root

$branch = (& git rev-parse --abbrev-ref HEAD).Trim()
if ($branch -eq 'HEAD') { throw 'detached HEAD: check out a branch first' }
$dirty = @(& git status --porcelain)
if ($dirty.Count) { throw "working tree is not clean; commit first:`n$($dirty -join "`n")" }
$head = (& git rev-parse HEAD).Trim()
$up = $null
try { $up = (& git rev-parse '@{u}' 2>$null).Trim() } catch { }
if (-not $up -or $up -ne $head) { throw "HEAD is not pushed to its upstream; push $branch first" }

# build.ps1 takes JAVA_HOME first, then its old Adoptium path, which is gone on
# this machine. Point it at the JDK that exists before failing.
if (-not $env:JAVA_HOME -or -not (Test-Path (Join-Path $env:JAVA_HOME 'bin\javac.exe'))) {
    foreach ($c in @('C:\Android\jdk-21.0.13+9', 'C:\Program Files\Eclipse Adoptium\jdk-21.0.13.10002-hotspot')) {
        if (Test-Path (Join-Path $c 'bin\javac.exe')) { $env:JAVA_HOME = $c; break }
    }
}
if (-not $env:JAVA_HOME) { throw 'no JDK 21 found: set JAVA_HOME to one with bin\javac.exe' }

Write-Host '=== build ==='
& powershell -NoProfile -ExecutionPolicy Bypass -File (Join-Path $root 'apps\launcher\build.ps1')
if ($LASTEXITCODE -ne 0) { throw 'launcher build failed' }

$apk = Join-Path $root 'apps\launcher\tvhome.apk'
$bt = 'D:\Projects\tools\android-sdk\build-tools\35.0.0'
$badging = & (Join-Path $bt 'aapt2.exe') dump badging $apk
if ($LASTEXITCODE -ne 0) { throw 'aapt2 dump badging failed' }
$line = ($badging | Select-String -Pattern '^package:' | Select-Object -First 1).Line
if ($line -notmatch "versionCode='(\d+)' versionName='([^']+)'") { throw "cannot read version from: $line" }
$code = [int]$Matches[1]
$name = $Matches[2]
$tag = "launcher-v$name"

$sha = (Get-FileHash $apk -Algorithm SHA256).Hash.ToLowerInvariant()
$size = (Get-Item $apk).Length
# The asset name is the file name: it must be exactly update.json, which is what
# Updater.java looks for. A uniquely named temp folder keeps reruns from clashing.
$dir = Join-Path $env:TEMP "tvhome-release-$code"
New-Item -ItemType Directory -Force -Path $dir | Out-Null
$json = Join-Path $dir 'update.json'
$meta = [ordered]@{ versionCode = $code; versionName = $name; apk = 'tvhome.apk'; sha256 = $sha }
[IO.File]::WriteAllText($json, ($meta | ConvertTo-Json -Compress) + "`n", (New-Object Text.UTF8Encoding $false))

Write-Host "tag    : $tag"
Write-Host "apk    : $size bytes"
Write-Host "sha256 : $sha"
Write-Host "json   : $json"

& cmd /c "gh release view $tag >nul 2>nul"
if ($LASTEXITCODE -eq 0) { throw "release $tag already exists; bump the version in apps\launcher\build.ps1" }

$ghArgs = @('release', 'create', $tag, '--target', $branch, '--title', "Accueil $name", '--notes', $Notes)
if ($Draft) { $ghArgs += '--draft' }
$ghArgs += $apk
$ghArgs += $json
& gh @ghArgs
if ($LASTEXITCODE -ne 0) { throw 'gh release create failed' }

Write-Host '=== published ==='
$view = & gh release view $tag --json 'tagName,isDraft,assets' | ConvertFrom-Json
if ($LASTEXITCODE -ne 0 -or -not $view) { throw 'gh release view failed' }
$list = ($view.assets | ForEach-Object { "$($_.name) $($_.size)" }) -join ', '
Write-Host ("{0} draft={1} {2}" -f $view.tagName, $view.isDraft, $list)
if (-not ($view.assets | Where-Object { $_.name -eq 'update.json' })) { throw 'update.json is not an asset of the release' }
if (-not ($view.assets | Where-Object { $_.name -eq 'tvhome.apk' })) { throw 'tvhome.apk is not an asset of the release' }
Remove-Item $dir -Recurse -Force
Write-Host "https://github.com/yassine808/tv-fullteck/releases/tag/$tag"
