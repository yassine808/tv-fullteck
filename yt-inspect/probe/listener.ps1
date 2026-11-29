$log = "D:\projects\tv-backup\yt-inspect\proxyhits.log"
"listening 0.0.0.0:8888  $(Get-Date -Format HH:mm:ss)" | Set-Content $log
$l = [System.Net.Sockets.TcpListener]::new([System.Net.IPAddress]::Any, 8888)
try { $l.Start() } catch { "BIND FAILED: $_" | Add-Content $log; exit 1 }
$deadline = (Get-Date).AddSeconds(180)
while ((Get-Date) -lt $deadline) {
    if ($l.Pending()) {
        try {
            $c = $l.AcceptTcpClient()
            $s = $c.GetStream()
            $s.ReadTimeout = 2000
            $buf = New-Object byte[] 2048
            $n = 0
            try { $n = $s.Read($buf, 0, 2048) } catch { $n = 0 }
            $line = ""
            if ($n -gt 0) { $line = ([System.Text.Encoding]::ASCII.GetString($buf, 0, $n) -split "`r`n")[0] }
            Add-Content $log ("{0}  {1}  {2}" -f (Get-Date -Format HH:mm:ss), $c.Client.RemoteEndPoint, $line)
            $c.Close()
        } catch {
            Add-Content $log "accept-error: $_"
        }
    } else {
        Start-Sleep -Milliseconds 150
    }
}
$l.Stop()
"listener stopped" | Add-Content $log
