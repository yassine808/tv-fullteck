"""Replace the lab CA inside base-labca.apk without touching the rest of the zip.

The APK must keep resources.arsc and classes.dex byte-identical and 4-byte
aligned: Cobalt loads them from the bind-mounted file, and aapt/zipfile
rewrites break the alignment.  This copies every local entry verbatim and only
re-deflates the two assets/ssl/certs/<hash>.0 entries.

usage: python yt-patch\\swapca.py yt-patch\\base-labca.apk ^
           yt-inspect\\proxy\\certs3\\ca.pem yt-patch\\base-labca.apk

The destination may be the source; it is written in one pass.
"""
import struct
import sys
import zlib

SRC, CA, DST = sys.argv[1], sys.argv[2], sys.argv[3]
TARGETS = ('assets/ssl/certs/084b60e2.0', 'assets/ssl/certs/ea752baa.0')

d = open(SRC, 'rb').read()
eocd = d.rfind(b'PK\x05\x06')
if eocd < 0:
    sys.exit('no EOCD')
count = struct.unpack('<H', d[eocd + 10:eocd + 12])[0]
cd_off = struct.unpack('<I', d[eocd + 16:eocd + 20])[0]
comment = d[eocd + 22:eocd + 22 + struct.unpack('<H', d[eocd + 20:eocd + 22])[0]]

ents = []
off = cd_off
for _ in range(count):
    f = struct.unpack('<IHHHHHHIIIHHHHHII', d[off:off + 46])
    (sig, ver_made, ver_need, flag, meth, mtime, mdate, crc, csz, usz,
     nlen, elen, clen, disk, iattr, eattr, lho) = f
    name = d[off + 46:off + 46 + nlen].decode('utf-8')
    extra = d[off + 46 + nlen:off + 46 + nlen + elen]
    cmt = d[off + 46 + nlen + elen:off + 46 + nlen + elen + clen]
    ents.append(dict(name=name, ver_made=ver_made, ver_need=ver_need, flag=flag,
                     meth=meth, mtime=mtime, mdate=mdate, crc=crc, csz=csz, usz=usz,
                     extra=extra, cmt=cmt, iattr=iattr, eattr=eattr, lho=lho))
    off += 46 + nlen + elen + clen

ca = open(CA, 'rb').read()
out = bytearray()
central = []
for e in ents:
    lho = e['lho']
    lnlen, lelen = struct.unpack('<HH', d[lho + 26:lho + 30])
    data_start = lho + 30 + lnlen + lelen
    if e['name'] in TARGETS:
        co = zlib.compressobj(9, zlib.DEFLATED, -15)   # raw deflate, as zip wants
        payload = co.compress(ca) + co.flush()
        crc = zlib.crc32(ca) & 0xffffffff
        usz, csz, meth = len(ca), len(payload), 8
        nlho = len(out)
        out += struct.pack('<IHHHHHIIIHH', 0x04034b50, 20, e['flag'], meth,
                           e['mtime'], e['mdate'], crc, csz, usz,
                           len(e['name']), 0)
        out += e['name'].encode('utf-8')
        out += payload
    else:
        nlho = len(out)
        out += d[lho:data_start + e['csz']]
        crc, csz, usz, meth = e['crc'], e['csz'], e['usz'], e['meth']
    central.append((e, nlho, meth, crc, csz, usz))

cd_start = len(out)
for e, nlho, meth, crc, csz, usz in central:
    nm = e['name'].encode('utf-8')
    out += struct.pack('<IHHHHHHIIIHHHHHII', 0x02014b50, e['ver_made'], e['ver_need'],
                       e['flag'], meth, e['mtime'], e['mdate'], crc, csz, usz,
                       len(nm), len(e['extra']), len(e['cmt']), 0, e['iattr'],
                       e['eattr'], nlho)
    out += nm + e['extra'] + e['cmt']
cd_end = len(out)
out += struct.pack('<IHHHHIIH', 0x06054b50, 0, 0, count, count,
                   cd_end - cd_start, cd_start, len(comment)) + comment
open(DST, 'wb').write(out)
print('entries=%d  cd=%d..%d  out=%d bytes' % (count, cd_start, cd_end, len(out)))
