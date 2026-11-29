$ErrorActionPreference = "Stop"
$p = "D:\projects\tv-backup\yt-inspect\libcheck\libcobalt.so"
$b = [System.IO.File]::ReadAllBytes($p)
$t = [System.Text.Encoding]::ASCII.GetString($b)

foreach ($s in @('AndroidNetworkLibrary','verifyX509CertChain','X509Util','TrustManagerFactory','AndroidCAStore','KeyStore','root_store','certdata','certs.pem','ca-bundle','cacert','TrustStoreInMemory','TrustStoreAndroid','CronetCertVerifier','Cronet_Engine','test_root','additional trust anchors')) {
    $c = ([regex]::Matches($t, [regex]::Escape($s))).Count
    "{0,-26} {1}" -f $s, $c
}

"`n=== context around 'additional trust anchors':"
$i = $t.IndexOf('additional trust anchors')
if ($i -ge 0) {
    $start = [Math]::Max(0, $i - 200)
    $chunk = $t.Substring($start, [Math]::Min(600, $t.Length - $start))
    -join ($chunk.ToCharArray() | ForEach-Object { if ([int]$_ -ge 32 -and [int]$_ -lt 127) { $_ } else { '.' } })
}

"`n=== context around 'Cert chain verification failed':"
$i = $t.IndexOf('Cert chain verification failed')
if ($i -ge 0) {
    $start = [Math]::Max(0, $i - 120)
    $chunk = $t.Substring($start, [Math]::Min(400, $t.Length - $start))
    -join ($chunk.ToCharArray() | ForEach-Object { if ([int]$_ -ge 32 -and [int]$_ -lt 127) { $_ } else { '.' } })
}
