# verify.ps1 - re-hash every image and compare against the manifests and the seal
#
#   powershell -File scripts\backup\verify.ps1
#
# Read-only. Exits 0 only when every image matches both its manifest row and
# meta\SHA256SUMS.txt.

$ErrorActionPreference = 'Continue'
$root   = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path   # repo root: scripts live in scripts\<group>\
$imgDir = Join-Path $root 'images'
$metaDir= Join-Path $root 'meta'

$manifests = Get-ChildItem -Path $metaDir -Filter 'manifest_*.csv' -ErrorAction SilentlyContinue
if (-not $manifests) { Write-Host 'no manifests found - run a backup phase first'; exit 1 }

# backup.ps1 rewrites the manifests on every run; SHA256SUMS.txt only moves
# when the restore point is re-sealed. Checking the manifests alone reported a
# clean tree after a re-dump from a corrupted device.
$sumsPath = Join-Path $metaDir 'SHA256SUMS.txt'
if (-not (Test-Path $sumsPath)) {
    Write-Host 'SEAL MISSING: meta\SHA256SUMS.txt not found - cannot prove the restore point' -ForegroundColor Red
    exit 2
}
$sums = @{}
foreach ($line in Get-Content -Path $sumsPath) {
    if ($line -match '^\s*([0-9a-fA-F]{64})\s+\*?(\S+)\s*$') { $sums[$Matches[2]] = $Matches[1].ToLower() }
}
if (-not $sums.Count) {
    Write-Host 'SEAL EMPTY: meta\SHA256SUMS.txt has no hash lines' -ForegroundColor Red
    exit 2
}

function Short([string]$s) {
    if ([string]::IsNullOrWhiteSpace($s)) { return '(none)' }
    if ($s.Length -le 16) { return $s }
    return $s.Substring(0, 16)
}

$ok = 0; $bad = 0; $missing = 0
$covered = @{}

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
        $file = "$($r.partition).img"
        $img  = Join-Path $imgDir $file
        $covered[$file] = $true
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
        $seal = $sums[$file]
        if (-not $seal) {
            Write-Host ("  UNSEALED {0}  no entry in meta\SHA256SUMS.txt" -f $r.partition) -ForegroundColor Red
            $bad++; continue
        }
        if ($seal -ne $expect.ToLower()) {
            Write-Host ("  DRIFT    {0}  manifest {1} vs seal {2}" -f $r.partition, (Short $expect), (Short $seal)) -ForegroundColor Red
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

# A seal line with no manifest row would otherwise go unchecked, so a deleted
# or truncated manifest could shrink the check without failing it.
$uncovered = @($sums.Keys | Where-Object { -not $covered.ContainsKey($_) } | Sort-Object)
if ($uncovered.Count) {
    Write-Host ""
    Write-Host "== seal entries with no manifest row ==" -ForegroundColor Cyan
    foreach ($file in $uncovered) {
        $img = Join-Path $imgDir $file
        if (-not (Test-Path $img)) {
            Write-Host ("  MISSING  {0}  (seal only)" -f $file) -ForegroundColor Yellow
            $missing++; continue
        }
        try {
            $h = (Get-FileHash -Path $img -Algorithm SHA256 -ErrorAction Stop).Hash
        } catch {
            Write-Host ("  UNREADABLE {0}  {1}" -f $file, $_.Exception.Message) -ForegroundColor Red
            $bad++; continue
        }
        if ($h -ieq $sums[$file]) {
            $ok++
        } else {
            Write-Host ("  CORRUPT  {0}  expected {1} got {2}" -f $file, (Short $sums[$file]), (Short $h)) -ForegroundColor Red
            $bad++
        }
    }
}

Write-Host ""
Write-Host "verified: $ok   corrupt: $bad   missing: $missing"
if ($bad -gt 0 -or $missing -gt 0) { exit 2 }
