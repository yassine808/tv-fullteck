# verify.ps1 - re-hash every image and compare against the manifests
#
#   powershell -File verify.ps1

$ErrorActionPreference = 'Continue'
$root   = $PSScriptRoot
$imgDir = Join-Path $root 'images'
$metaDir= Join-Path $root 'meta'

$manifests = Get-ChildItem -Path $metaDir -Filter 'manifest_*.csv' -ErrorAction SilentlyContinue
if (-not $manifests) { Write-Host 'no manifests found - run a backup phase first'; exit 1 }

$ok = 0; $bad = 0; $missing = 0

foreach ($mf in $manifests) {
    Write-Host ""
    Write-Host "== $($mf.Name) ==" -ForegroundColor Cyan
    $rows = Import-Csv $mf.FullName
    foreach ($r in $rows) {
        $img = Join-Path $imgDir "$($r.partition).img"
        if (-not (Test-Path $img)) {
            Write-Host ("  MISSING  {0}" -f $r.partition) -ForegroundColor Yellow
            $missing++; continue
        }
        $h = (Get-FileHash -Path $img -Algorithm SHA256).Hash
        if ($h -ieq $r.sha256) {
            $ok++
        } else {
            Write-Host ("  CORRUPT  {0}  expected {1} got {2}" -f $r.partition, $r.sha256.Substring(0,16), $h.Substring(0,16)) -ForegroundColor Red
            $bad++
        }
    }
}

Write-Host ""
Write-Host "verified: $ok   corrupt: $bad   missing: $missing"
if ($bad -gt 0 -or $missing -gt 0) { exit 2 }
