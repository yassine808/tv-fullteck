$ErrorActionPreference = "Stop"
$p = "D:\projects\tv-backup\yt-inspect\libcheck\libcobalt.so"
$b = [System.IO.File]::ReadAllBytes($p)
$t = [System.Text.Encoding]::ASCII.GetString($b)

function Show-Around([string]$needle, [int]$before, [int]$after) {
    "===== $needle ====="
    $idx = 0
    $found = 0
    while (($idx = $t.IndexOf($needle, $idx)) -ge 0 -and $found -lt 4) {
        $start = [Math]::Max(0, $idx - $before)
        $len = [Math]::Min($t.Length - $start, $before + $needle.Length + $after)
        $chunk = $t.Substring($start, $len)
        # keep printable only
        $clean = -join ($chunk.ToCharArray() | ForEach-Object { if ([int]$_ -ge 32 -and [int]$_ -lt 127) { $_ } else { '.' } })
        "offset $idx :"
        $clean
        ""
        $idx += $needle.Length
        $found++
    }
}

Show-Around 'cert_verifier' 300 300
