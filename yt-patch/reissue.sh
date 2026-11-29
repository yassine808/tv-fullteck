#!/bin/sh
set -e
cd "D:/projects/tv-backup/yt-inspect/proxy/certs"
OPENSSL="C:/Program Files/Git/usr/bin/openssl.exe"

"$OPENSSL" req -new -key leaf.key -out leaf.csr -subj "/CN=youtubei.googleapis.com"
"$OPENSSL" x509 -req -in leaf.csr -CA ca.pem -CAkey ca.key -CAcreateserial \
  -days 397 -extfile ext.cnf -out leaf.pem
cat leaf.pem ca.pem > chain.pem
"$OPENSSL" x509 -in leaf.pem -noout -dates -subject -issuer
echo "--- chain certs:"
grep -c "BEGIN CERTIFICATE" chain.pem
