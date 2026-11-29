$ErrorActionPreference = "Stop"
$p = "D:\projects\tv-backup\yt-inspect\libcheck\libcobalt.so"
$b = [System.IO.File]::ReadAllBytes($p)
$t = [System.Text.Encoding]::ASCII.GetString($b)

"=== strings containing 'cert' (unique, len<=70):"
$m = [regex]::Matches($t, '[\x20-\x7E]{4,70}') | ForEach-Object { $_.Value }
$m | Where-Object { $_ -match 'cert' -and $_ -notmatch '\.cc|\.h$|third_party' } | Sort-Object -Unique | Select-Object -First 60

"`n=== starboard path symbols:"
foreach ($s in @('kSbSystemPath','CertificateHashStore','certificate_hash','CertificateStore','certificate_store','GetPath','system_get_path')) {
    $c = ([regex]::Matches($t, [regex]::Escape($s))).Count
    if ($c -gt 0) { "  {0,-28} {1}" -f $s, $c }
}
