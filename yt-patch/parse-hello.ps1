param([string]$file)

$b = [System.IO.File]::ReadAllBytes($file)
"total $($b.Length) bytes"
$p = 0
"record: type=0x{0:X2} ver=0x{1:X2}{2:X2} len={3}" -f $b[0], $b[1], $b[2], (([int]$b[3] -shl 8) -bor [int]$b[4])
$p = 5
"handshake type=0x{0:X2}" -f $b[$p]
$p += 4
$legacyVer = (([int]$b[$p] -shl 8) -bor [int]$b[$p+1]); "legacy_version=0x{0:X4}" -f $legacyVer
$p += 2 + 32
$sidLen = [int]$b[$p]; $p += 1 + $sidLen
"session_id_len=$sidLen"
$csLen = (([int]$b[$p] -shl 8) -bor [int]$b[$p+1]); $p += 2
"cipher_suites: $($csLen/2) suites"
$ciphers = @()
for ($i = 0; $i -lt $csLen; $i += 2) { $ciphers += (([int]$b[$p+$i] -shl 8) -bor [int]$b[$p+$i+1]) }
$p += $csLen
$ciphers | ForEach-Object { "   0x{0:X4}" -f $_ }
$compLen = [int]$b[$p]; $p += 1 + $compLen
"compression_len=$compLen"
$extTotal = (([int]$b[$p] -shl 8) -bor [int]$b[$p+1]); $p += 2
"extensions: $extTotal bytes"
$end = $p + $extTotal
while ($p + 4 -le $end) {
    $t = (([int]$b[$p] -shl 8) -bor [int]$b[$p+1])
    $l = (([int]$b[$p+2] -shl 8) -bor [int]$b[$p+3])
    $p += 4
    $name = switch ($t) {
        0 { 'server_name' } 10 { 'supported_groups' } 11 { 'ec_point_formats' }
        13 { 'signature_algorithms' } 16 { 'alpn' } 21 { 'padding' }
        23 { 'extended_master_secret' } 35 { 'session_ticket' }
        43 { 'supported_versions' } 45 { 'psk_key_exchange_modes' }
        51 { 'key_share' } 5 { 'status_request' } 18 { 'signed_certificate_timestamp' }
        65281 { 'renegotiation_info' } default { "ext_$t" }
    }
    $detail = ""
    if ($t -eq 43 -and $l -ge 1) {
        $n = $b[$p]; $vs = @()
        for ($i = 0; $i -lt $n; $i += 2) { $vs += ("0x{0:X4}" -f ((([int]$b[$p+1+$i] -shl 8) -bor [int]$b[$p+2+$i]))) }
        $detail = " versions=" + ($vs -join ',')
    }
    if ($t -eq 16 -and $l -ge 2) {
        $alpn = @(); $q = $p + 2; $qend = $p + $l
        while ($q -lt $qend) { $nl = [int]$b[$q]; $alpn += [System.Text.Encoding]::ASCII.GetString($b, $q+1, $nl); $q += 1 + $nl }
        $detail = " alpn=" + ($alpn -join ',')
    }
    if ($t -eq 10 -and $l -ge 2) {
        $grp = @(); for ($i = 2; $i -lt $l; $i += 2) { $grp += ("0x{0:X4}" -f ((([int]$b[$p+$i] -shl 8) -bor [int]$b[$p+$i+1]))) }
        $detail = " groups=" + ($grp -join ',')
    }
    if ($t -eq 21) { $detail = " padding=$l" }
    "   {0,-26} len={1}{2}" -f $name, $l, $detail
    $p += $l
}
$grease = $ciphers | Where-Object { ($_ -band 0x0F0F) -eq 0x0A0A }
"GREASE ciphers: $($grease.Count)  => $(if($grease.Count){'Chromium/BoringSSL'}else{'NOT Chromium (Java/Conscrypt or other)'})"
