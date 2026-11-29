param([string]$src, [string]$dst, [switch]$DropCerts, [string]$AddCa)
Add-Type -AssemblyName System.IO.Compression.FileSystem
if (Test-Path $dst) { Remove-Item $dst -Force }
$zin = [System.IO.Compression.ZipFile]::OpenRead($src)
$zout = [System.IO.Compression.ZipFile]::Open($dst, 'Create')
$skip = 0; $stored = 0
foreach ($e in $zin.Entries) {
    if ($DropCerts -and $e.FullName -like 'assets/ssl/certs/*') { $skip++; continue }
    $lvl = [System.IO.Compression.CompressionLevel]::Optimal
    if ($e.CompressedLength -eq $e.Length) { $lvl = [System.IO.Compression.CompressionLevel]::NoCompression; $stored++ }
    $ne = $zout.CreateEntry($e.FullName, $lvl)
    $ne.LastWriteTime = $e.LastWriteTime
    $is = $e.Open(); $os = $ne.Open(); $is.CopyTo($os); $os.Dispose(); $is.Dispose()
}
if ($AddCa) {
    $pem = [System.IO.File]::ReadAllText($AddCa)
    foreach ($n in @('084b60e2.0','ea752baa.0')) {
        $ne = $zout.CreateEntry("assets/ssl/certs/$n", [System.IO.Compression.CompressionLevel]::Optimal)
        $w = New-Object System.IO.StreamWriter($ne.Open())
        $w.Write($pem); $w.Dispose()
    }
}
$zout.Dispose(); $zin.Dispose()
"built $dst  skipped=$skip stored=$stored size=$((Get-Item $dst).Length)"
