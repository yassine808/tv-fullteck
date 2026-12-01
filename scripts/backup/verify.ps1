# verify.ps1 - re-hash every image and compare against the manifests
#
#   powershell -File scripts\backup\verify.ps1
#
# Read-only. Exits 0 only when every manifest row hashes clean.

$ErrorActionPreference = 'Continue'
$root   = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path   # repo root: scripts live in scripts\<group>\
$imgDir = Join-Path $root 'images'
$metaDir= Join-Path $root 'meta'

$manifests = Get-ChildItem -Path $metaDir -Filter 'manifest_*.csv' -ErrorAction SilentlyContinue
if (-not $manifests) { Write-Host 'no manifests found - run a backup phase first'; exit 1 }

function Short([string]$s) {
    if ([string]::IsNullOrWhiteSpace($s)) { return '(none)' }
    if ($s.Length -le 16) { return $s }
    return $s.Substring(0, 16)
}

$ok = 0; $bad = 0; $missing = 0

foreach ($mf in $manifests) {
    Write-Host ""
    Write-Host "== $($mf.Name) ==" -ForegroundColor Cyan
    $rows = Import-Csv $mf.FullName
    if (-not $rows) {
        # A truncated or header-only manifest returns zero rows, and the old
        # loop counted nothing: "verified: 0" exited 0. That is the same
        # silent-green state backup.ps1 refuses to create.
        Write-Host ("  EMPTY    {0}  manifest has no rows" -f $mf.Name) -ForegroundColor Red
        $bad++; continue
    }
    foreach ($r in $rows) {
        $img = Join-Path $imgDir "$($r.partition).img"
        if (-not (Test-Path $img)) {
            Write-Host ("  MISSING  {0}" -f $r.partition) -ForegroundColor Yellow
            $missing++; continue
        }
        $expect = "$($r.sha256)".Trim()
        if (-not $expect) {
            # an empty hash used to throw on Substring and leave the row uncounted
            Write-Host ("  NO HASH  {0}  manifest row has no sha256" -f $r.partition) -ForegroundColor Yellow
            $bad++; continue
        }
        try {
            $h = (Get-FileHash -Path $img -Algorithm SHA256 -ErrorAction Stop).Hash
        } catch {
            Write-Host ("  UNREADABLE {0}  {1}" -f $r.partition, $_.Exception.Message) -ForegroundColor Red
            $bad++; continue
        }
        if ($h -ieq $expect) {
            $ok++
        } else {
            Write-Host ("  CORRUPT  {0}  expected {1} got {2}" -f $r.partition, (Short $expect), (Short $h)) -ForegroundColor Red
            $bad++
        }
    }
}

Write-Host ""
Write-Host "verified: $ok   corrupt: $bad   missing: $missing"
if ($bad -gt 0 -or $missing -gt 0) { exit 2 }
