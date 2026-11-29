#!/bin/sh
set -e
cd "D:/projects/tv-backup/yt-inspect/proxy"
OPENSSL="C:/Program Files/Git/usr/bin/openssl.exe"
D=certs3
rm -rf $D; mkdir -p $D

# new short-lived root, same subject => same subject_hash 084b60e2
"$OPENSSL" req -x509 -newkey rsa:2048 -nodes -keyout $D/ca.key -out $D/ca.pem \
  -days 397 -subj "/CN=TV Lab Root CA" \
  -addext "basicConstraints=critical,CA:TRUE" \
  -addext "keyUsage=critical,keyCertSign,cRLSign,digitalSignature" \
  -addext "subjectKeyIdentifier=hash" 2>/dev/null

"$OPENSSL" req -new -key certs/leaf.key -out $D/leaf.csr -subj "/CN=youtubei.googleapis.com"
"$OPENSSL" x509 -req -in $D/leaf.csr -CA $D/ca.pem -CAkey $D/ca.key -CAcreateserial \
  -days 397 -extfile certs/ext.cnf -out $D/leaf.pem 2>/dev/null
cp certs/leaf.key $D/leaf.key
cp $D/leaf.pem $D/chain.pem

echo "=== CA:"
"$OPENSSL" x509 -in $D/ca.pem -noout -dates -subject
"$OPENSSL" x509 -in $D/ca.pem -noout -text | grep -A2 "Key Usage"
echo "=== LEAF:"
"$OPENSSL" x509 -in $D/leaf.pem -noout -dates -subject
echo "=== verify:"
"$OPENSSL" verify -CAfile $D/ca.pem -purpose sslserver -verify_hostname www.youtube.com $D/leaf.pem || true
echo "=== hash:"
"$OPENSSL" x509 -in $D/ca.pem -noout -subject_hash
