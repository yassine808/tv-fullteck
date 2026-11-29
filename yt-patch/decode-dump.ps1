param([string]$dir = "D:\projects\tv-backup\yt-inspect\proxy\dump7", [string]$filter = "")

Add-Type -AssemblyName System.IO.Compression

function Get-DumpBody([string]$path) {
    $raw = [System.IO.File]::ReadAllBytes($path)
    # find the LAST occurrence of "\nBODY\n" => response body
    $pat = [System.Text.Encoding]::ASCII.GetBytes("`nBODY`n")
    $last = -1
    for ($i = 0; $i -le $raw.Length - $pat.Length; $i++) {
        if ($raw[$i] -eq $pat[0] -and $raw[$i+1] -eq $pat[1] -and $raw[$i+2] -eq $pat[2] -and $raw[$i+3] -eq $pat[3] -and $raw[$i+4] -eq $pat[4] -and $raw[$i+5] -eq $pat[5]) { $last = $i }
    }
    if ($last -lt 0) { return $null }
    $start = $last + $pat.Length
    $len = $raw.Length - $start
    $body = New-Object byte[] $len
    [Array]::Copy($raw, $start, $body, 0, $len)
    # try gzip
    if ($body.Length -gt 2 -and $body[0] -eq 0x1F -and $body[1] -eq 0x8B) {
        $ms = New-Object System.IO.MemoryStream(,$body)
        $gz = New-Object System.IO.Compression.GZipStream($ms, [System.IO.Compression.CompressionMode]::Decompress)
        $out = New-Object System.IO.MemoryStream
        $gz.CopyTo($out)
        $gz.Dispose()
        return [System.Text.Encoding]::UTF8.GetString($out.ToArray())
    }
    return [System.Text.Encoding]::UTF8.GetString($body)
}

$files = Get-ChildItem $dir -File | Where-Object { $_.Name -like "*$filter*" }
foreach ($f in $files) {
    $txt = Get-DumpBody $f.FullName
    if (-not $txt) { continue }
    $out = Join-Path $dir ("dec_" + ($f.BaseName -replace '[^A-Za-z0-9_]','_') + ".json")
    [System.IO.File]::WriteAllText($out, $txt)
    "=== $($f.Name)  -> $(Split-Path $out -Leaf)  ($($txt.Length) chars)"
    $keys = @()
    foreach ($k in @('adPlacements','playerAds','adSlots','adBreakHeartbeatParams','adBreakServiceRenderer','promotedSparklesWebRenderer','adSlotRenderer','displayAdRenderer','adThumbnail','inFeedAdLayoutRenderer','playerAdParams')) {
        $c = ([regex]::Matches($txt, [regex]::Escape($k))).Count
        if ($c -gt 0) { $keys += "$k=$c" }
    }
    if ($keys.Count) { "    AD KEYS: " + ($keys -join ", ") }
}
