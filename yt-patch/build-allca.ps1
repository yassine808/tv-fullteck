$ErrorActionPreference = "Stop"
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem

$src = "D:\projects\tv-backup\yt-inspect\apk\base.apk"
$dst = "D:\projects\tv-backup\yt-patch\base-allca.apk"
$ca  = [System.IO.File]::ReadAllBytes("D:\projects\tv-backup\yt-inspect\proxy\certs\ca.pem")

Copy-Item $src $dst -Force

$zip = [System.IO.Compression.ZipFile]::Open($dst, 'Update')
$certs = @($zip.Entries | Where-Object { $_.FullName -like 'assets/ssl/certs/*.0' })
"replacing $($certs.Count) cert entries"
$i = 0
foreach ($e in $certs) {
    $name = $e.FullName
    $e.Delete()
    $ne = $zip.CreateEntry($name, [System.IO.Compression.CompressionLevel]::Optimal)
    $s = $ne.Open()
    $s.Write($ca, 0, $ca.Length)
    $s.Dispose()
    $i++
}
$zip.Dispose()
"replaced $i"

# verify
$z = [System.IO.Compression.ZipFile]::OpenRead($dst)
$check = @($z.Entries | Where-Object { $_.FullName -like 'assets/ssl/certs/*.0' })
"entries now: $($check.Count), sizes distinct: $((@($check | Select-Object -ExpandProperty Length -Unique)).Count)"
$z.Dispose()
Get-Item $dst | Select-Object Name, Length | Format-Table -AutoSize
