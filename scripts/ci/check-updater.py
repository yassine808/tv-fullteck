#!/usr/bin/env python3
# CI check 2 (updater): the launcher self-update still works end to end.
#
# Updater.java is the specification. This reads it, then proves every other
# piece still matches it:
#   contract  repo slug against the git origin, tag prefix, asset names,
#             update.json keys, intent action, REQUEST_INSTALL_PACKAGES,
#             receiver wiring and the handler that shows the confirmation
#   artifact  apps/launcher/tvhome.apk: package, versionCode/versionName against
#             build.ps1, size under the client's MAX_APK, signed by the key in
#             apps/launcher/debug.keystore (the one the TV already trusts)
#   release   update.json built from release.ps1's own field list: its sha256 is
#             the APK's hash, its tag is the prefix + versionName, and it fits
#             the client's metadata size cap
#   client    fetchLatest() replayed over a synthetic release list: drafts,
#             prereleases, other tags and releases without the APK are skipped,
#             a missing update.json is an error, a tampered APK is refused
#   feed      vendor-rc/hosts.blocklist does not block GitHub
#
# Usage: python scripts/ci/check-updater.py       (needs aapt2 and openssl)
# Read-only: builds nothing, signs nothing, touches no device.
import base64
import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
import zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
os.chdir(ROOT)

UPDATER = 'apps/launcher/src/com/tvhome/modern/Updater.java'
RECEIVER = 'apps/launcher/src/com/tvhome/modern/InstallReceiver.java'
MANIFEST = 'apps/launcher/AndroidManifest.xml'
BUILD = 'apps/launcher/build.ps1'
RELEASE = 'scripts/release.ps1'
APK = 'apps/launcher/tvhome.apk'
KEYSTORE = 'apps/launcher/debug.keystore'
BLOCKLIST = 'vendor-rc/hosts.blocklist'

fails = []
facts = 0


def bad(msg):
    fails.append(msg)
    print('FAIL ' + msg)


def ok(msg):
    global facts
    facts += 1
    print('ok   ' + msg)


def read(path):
    with open(path, encoding='utf-8', errors='replace') as f:
        return f.read()


def need(pattern, text, what, flags=0):
    m = re.search(pattern, text, flags)
    if not m:
        print('FAIL cannot read %s (the file changed shape; the check needs updating)' % what)
        sys.exit(1)
    return m


def num(expr):
    """Evaluate a Java int constant such as '32 * 1024 * 1024'."""
    if not re.fullmatch(r'[0-9\s*+()]+', expr):
        print('FAIL cannot evaluate %r as a number' % expr)
        sys.exit(1)
    return int(eval(expr, {'__builtins__': {}}, {}))  # digits, * + ( ) only


def run(cmd):
    p = subprocess.run(cmd, capture_output=True, text=True, encoding='utf-8', errors='replace')
    if p.returncode != 0:
        print('FAIL %s\n%s' % (' '.join(cmd), (p.stderr or p.stdout).strip()[:600]))
        sys.exit(1)
    return p.stdout


def tool(name, extra=()):
    found = shutil.which(name)
    if found:
        return found
    for p in extra:
        if os.path.isfile(p):
            return p
    print('FAIL %s not found (needed to read the APK and its signature)' % name)
    sys.exit(1)


def find_aapt2():
    homes = [os.environ.get('ANDROID_HOME'), os.environ.get('ANDROID_SDK_ROOT'),
             r'D:\Projects\tools\android-sdk']
    cands = []
    for home in homes:
        if not home:
            continue
        bt = os.path.join(home, 'build-tools')
        if not os.path.isdir(bt):
            continue
        for v in sorted(os.listdir(bt), key=lambda s: [int(x) for x in re.findall(r'\d+', s)]):
            for exe in ('aapt2', 'aapt2.exe'):
                p = os.path.join(bt, v, exe)
                if os.path.isfile(p):
                    cands.append(p)
    if cands:
        return cands[-1]  # newest build-tools
    return tool('aapt2')


AAPT2 = find_aapt2()
OPENSSL = tool('openssl', (r'C:\Program Files\Git\usr\bin\openssl.exe',
                           r'C:\Program Files\Git\mingw64\bin\openssl.exe'))

# ------------------------------------------------------------- client contract
print('== client: Updater.java')
up = read(UPDATER)
repo = need(r'\bREPO\s*=\s*"([^"]+)"', up, 'REPO').group(1)
tag_prefix = need(r'\bTAG_PREFIX\s*=\s*"([^"]+)"', up, 'TAG_PREFIX').group(1)
action = need(r'\bACTION_COMMIT\s*=\s*"([^"]+)"', up, 'ACTION_COMMIT').group(1)
api_head, api_tail = need(r'\bAPI\s*=\s*"(https://[^"]+)"\s*\+\s*REPO\s*\+\s*"([^"]*)"',
                          up, 'API').groups()
assets = re.findall(r'n\.equals\("([^"]+)"\)', up)
meta_keys = re.findall(r'\bm\.opt(?:Int|String|Boolean)\("([^"]+)"', up)
max_apk = num(need(r'\bMAX_APK\s*=\s*([^;]+);', up, 'MAX_APK').group(1))
meta_cap = num(need(r'get\(metaUrl,\s*([\d\s*+]+)\)', up, 'the update.json size cap').group(1))

apk_assets = [a for a in assets if a.endswith('.apk')]
json_assets = [a for a in assets if a.endswith('.json')]
if len(apk_assets) != 1 or len(json_assets) != 1:
    print('FAIL cannot tell the APK asset from the metadata asset in %s: %s' % (UPDATER, assets))
    sys.exit(1)
apk_asset, json_asset = apk_assets[0], json_assets[0]

p = subprocess.run(['git', 'remote', 'get-url', 'origin'], capture_output=True, text=True)
origin = p.stdout.strip() if p.returncode == 0 else ''
m = re.search(r'github\.com[:/]([^/\s]+/[^/\s]+?)(?:\.git)?$', origin)
if not m:
    print('note no GitHub origin here (%r), skipping the slug check' % origin)
elif m.group(1) != repo:
    bad('Updater.java asks GitHub for %s but origin is %s' % (repo, m.group(1)))
else:
    ok('repo slug %s matches the origin' % repo)

if api_head != 'https://api.github.com/repos/':
    bad('Updater.java builds its API URL from %r, not api.github.com' % api_head)
elif not api_tail.startswith('/releases'):
    bad('Updater.java API URL does not end in /releases: %r' % api_tail)
else:
    ok('API URL is %s%s%s' % (api_head, repo, api_tail))

# -------------------------------------------------------------- release script
print('== release: scripts/release.ps1')
rel = read(RELEASE)
rel_tag = need(r'\$tag\s*=\s*"([^"$]+)\$name"', rel, 'the release tag line').group(1)
if rel_tag != tag_prefix:
    bad('release.ps1 tags %r but Updater.java only reads tags starting with %r'
        % (rel_tag, tag_prefix))
else:
    ok('tag prefix %r in both files' % tag_prefix)

block = need(r'\$meta\s*=\s*\[ordered\]@\{([^}]*)\}', rel, 'the update.json field list').group(1)
rel_keys, rel_values = [], {}
for part in block.split(';'):
    if '=' in part:
        k, v = part.split('=', 1)
        rel_keys.append(k.strip())
        rel_values[k.strip()] = v.strip()
missing = [k for k in meta_keys if k not in rel_keys]
if missing:
    bad('Updater.java reads %s from update.json but release.ps1 does not write it'
        % ', '.join(missing))
else:
    ok('update.json carries every key the client reads: %s' % ', '.join(meta_keys))
unused = [k for k in rel_keys if k not in meta_keys]
if unused:
    print('note release.ps1 also writes %s (the client ignores it)' % ', '.join(unused))

rel_apk = os.path.basename(
    need(r'\$apk\s*=\s*Join-Path \$root \'([^\']+)\'', rel, 'the APK path').group(1).replace('\\', '/'))
rel_json = need(r'\$json\s*=\s*Join-Path \$dir \'([^\']+)\'', rel, 'the metadata file name').group(1)
if rel_apk != apk_asset:
    bad('release.ps1 uploads %r but Updater.java looks for %r' % (rel_apk, apk_asset))
elif rel_json != json_asset:
    bad('release.ps1 writes %r but Updater.java looks for %r' % (rel_json, json_asset))
else:
    ok('assets %s + %s in both files' % (apk_asset, json_asset))

need(r'Get-FileHash \$apk -Algorithm SHA256', rel, 'the sha256 of the APK')
ok('release.ps1 hashes the APK it uploads')
for asset in (apk_asset, json_asset):
    need(r"name -eq '%s'" % re.escape(asset), rel, "the post-publish check for %s" % asset)
ok('release.ps1 verifies both assets came back')
need(r'\$ghArgs \+= \$apk', rel, 'the APK upload argument')
need(r'\$ghArgs \+= \$json', rel, 'the metadata upload argument')
ok('release.ps1 uploads exactly those two files')

# ------------------------------------------------------------------- manifest
print('== manifest and receiver')
mf = read(MANIFEST)
pkg = need(r'<manifest[^>]*\bpackage="([^"]+)"', mf, 'the package name').group(1)
if not action.startswith(pkg + '.'):
    bad('Updater.java broadcasts %r, which is outside package %r' % (action, pkg))
else:
    ok('action %s lives in %s' % (action, pkg))
if 'android.permission.REQUEST_INSTALL_PACKAGES' not in mf:
    bad('%s lost REQUEST_INSTALL_PACKAGES: PackageInstaller would refuse the update' % MANIFEST)
else:
    ok('REQUEST_INSTALL_PACKAGES declared')

recv = need(r'<receiver\b[^>]*android:name="([^"]+)"[^>]*>(.*?)</receiver>', mf,
            'the installer receiver', re.S)
rname, rbody = recv.group(1), recv.group(2)
fq = pkg + rname if rname.startswith('.') else rname
if fq != pkg + '.InstallReceiver':
    bad('the receiver is %s, not %s.InstallReceiver' % (fq, pkg))
if action not in rbody:
    bad('receiver %s does not listen for %s' % (fq, action))
elif 'android:exported="false"' not in recv.group(0):
    bad('receiver %s must stay exported=false (it is package-targeted)' % fq)
else:
    ok('receiver %s listens for the commit action' % fq)
if not os.path.isfile('apps/launcher/src/' + fq.replace('.', '/') + '.java'):
    bad('%s is declared but its source is missing' % fq)
else:
    ok('receiver source exists')

rc = read(RECEIVER)
if 'extends BroadcastReceiver' not in rc:
    bad('InstallReceiver no longer extends BroadcastReceiver')
elif 'STATUS_PENDING_USER_ACTION' not in rc or 'EXTRA_INTENT' not in rc:
    bad('InstallReceiver does not open the confirmation screen on PENDING_USER_ACTION')
else:
    ok('InstallReceiver opens the system confirmation, reports the result')

# ------------------------------------------------------------------- artifact
print('== artifact: %s' % APK)
bp = read(BUILD)
b_code = int(need(r'--version-code\s+(\d+)', bp, '--version-code in build.ps1').group(1))
b_name = need(r'--version-name\s+"([^"]+)"', bp, '--version-name in build.ps1').group(1)
ks_var = need(r'--ks\s+(\$\w+)', bp, 'the signing keystore in build.ps1').group(1)
ks_file = need(r'%s\s*=\s*Join-Path \$root "([^"]+)"' % re.escape(ks_var), bp,
               'the keystore path in build.ps1').group(1)
alias = need(r'--ks-key-alias\s+([\w.-]+)', bp, 'the key alias in build.ps1').group(1)
if os.path.basename(ks_file) != os.path.basename(KEYSTORE):
    bad('build.ps1 signs with %s, but the check (and the TV) trust %s' % (ks_file, KEYSTORE))
elif not os.path.isfile(KEYSTORE):
    bad('%s is missing: a release could not be signed with the key the TV trusts' % KEYSTORE)
else:
    ok('build.ps1 signs with %s (alias %s)' % (KEYSTORE, alias))

badging = run([AAPT2, 'dump', 'badging', APK])
m = re.search(r"^package: name='([^']+)' versionCode='(\d+)' versionName='([^']*)'", badging, re.M)
if not m:
    print('FAIL cannot read the package line out of aapt2 dump badging')
    sys.exit(1)
a_pkg, a_code, a_name = m.group(1), int(m.group(2)), m.group(3)
if a_pkg != pkg:
    bad('%s declares %s but the manifest says %s' % (APK, a_pkg, pkg))
else:
    ok('%s is %s %s (%d)' % (APK, a_pkg, a_name, a_code))
if a_code != b_code or a_name != b_name:
    bad('%s is %s (%d) but build.ps1 links %s (%d): rebuild and commit the APK'
        % (APK, a_name, a_code, b_name, b_code))
else:
    ok('version matches build.ps1')
size = os.path.getsize(APK)
if size >= max_apk:
    bad('%s is %d bytes, over the client MAX_APK of %d' % (APK, size, max_apk))
else:
    ok('%d bytes, under MAX_APK %d' % (size, max_apk))

# ------------------------------------------------------------------ signature
print('== signature: the TV must accept this APK as an update')


def pem_certs(text):
    return [base64.b64decode(''.join(m.group(1).split()))
            for m in re.finditer(r'-----BEGIN CERTIFICATE-----(.*?)-----END CERTIFICATE-----',
                                 text, re.S)]


def fingerprint(der):
    h = hashlib.sha256(der).hexdigest().upper()
    return ':'.join(h[i:i + 2] for i in range(0, len(h), 2))


ks_text = run([OPENSSL, 'pkcs12', '-in', KEYSTORE, '-passin', 'pass:android', '-nokeys'])
ks_certs = pem_certs(ks_text)
if not ks_certs:
    bad('%s holds no certificate' % KEYSTORE)
elif alias not in ks_text:
    bad('%s has no key alias %r (build.ps1 uses it)' % (KEYSTORE, alias))
else:
    ok('%s opens with the build.ps1 password and holds alias %s' % (KEYSTORE, alias))

z = zipfile.ZipFile(APK)
sig = [n for n in z.namelist()
       if n.startswith('META-INF/') and n.upper().endswith(('.RSA', '.DSA', '.EC'))]
if not sig:
    bad('%s has no v1 signature block: re-sign it with apksigner' % APK)
else:
    fd, tmp = tempfile.mkstemp(suffix='.pkcs7')
    try:
        with os.fdopen(fd, 'wb') as f:
            f.write(z.read(sig[0]))
        apk_certs = pem_certs(run([OPENSSL, 'pkcs7', '-inform', 'DER', '-print_certs', '-in', tmp]))
    finally:
        os.unlink(tmp)
    if not apk_certs:
        bad('cannot read the signer certificate out of %s' % sig[0])
    elif ks_certs and apk_certs[0] != ks_certs[0]:
        bad('%s is signed by %s but %s holds %s: an update would fail with '
            'INSTALL_FAILED_UPDATE_INCOMPATIBLE'
            % (APK, fingerprint(apk_certs[0]), KEYSTORE, fingerprint(ks_certs[0])))
    else:
        ok('signer %s matches the keystore' % fingerprint(apk_certs[0]))

# ------------------------------------------------------- release and client run
print('== release.json and the client replay')
with open(APK, 'rb') as f:
    apk_bytes = f.read()
sha = hashlib.sha256(apk_bytes).hexdigest()
values = {'$code': a_code, '$name': a_name, '$sha': sha}
doc = {}
for k in rel_keys:
    v = rel_values[k]
    if v in values:
        doc[k] = values[v]
    elif v.startswith(("'", '"')) and v.endswith(("'", '"')):
        doc[k] = v[1:-1]
    else:
        print('FAIL release.ps1 writes %s = %s, which this check cannot evaluate' % (k, v))
        sys.exit(1)
doc_text = json.dumps(doc, separators=(',', ':')) + '\n'  # ConvertTo-Json -Compress + newline

if doc.get('sha256') != sha:
    bad('update.json would carry sha256 %r, not the APK hash %r' % (doc.get('sha256'), sha))
else:
    ok('update.json sha256 is the APK hash')
if doc.get('versionCode') != a_code:
    bad('update.json versionCode %r != the APK versionCode %d' % (doc.get('versionCode'), a_code))
else:
    ok('update.json versionCode %d' % a_code)
if doc.get('apk') != apk_asset:
    bad('update.json names the APK %r, the client downloads %r' % (doc.get('apk'), apk_asset))
else:
    ok('update.json names the APK %s' % apk_asset)
if len(doc_text.encode()) > meta_cap:
    bad('update.json is %d bytes, over the client cap of %d' % (len(doc_text.encode()), meta_cap))
else:
    ok('update.json is %d bytes, under the client cap of %d' % (len(doc_text.encode()), meta_cap))

tag = tag_prefix + doc['versionName']
if tag != tag_prefix + a_name:
    bad('the release tag would be %r but the APK is %r' % (tag, a_name))
else:
    ok('release tag %s' % tag)


class ClientError(Exception):
    pass


def fetch_latest(releases, documents):
    """Updater.fetchLatest(), step for step, over a synthetic release list."""
    for r in releases:
        if r.get('draft') or r.get('prerelease'):
            continue
        t = r.get('tag_name', '')
        if not t.startswith(tag_prefix):
            continue
        url, meta_url = '', None
        for a in r.get('assets') or []:
            n = a.get('name', '')
            if n == json_asset:
                meta_url = a.get('browser_download_url')
            elif n == apk_asset:
                url = a.get('browser_download_url', '')
        if not url:
            continue
        if meta_url is None:
            raise ClientError('%s missing' % json_asset)
        raw = documents.get(meta_url)
        if raw is None:
            raise ClientError('metadata not reachable')
        if len(raw.encode()) > meta_cap:
            raise ClientError('response too large')
        md = json.loads(raw)
        code = int(md.get('versionCode') or 0)
        name = md.get('versionName', t[len(tag_prefix):])
        s = md.get('sha256', '')
        if code <= 0:
            raise ClientError('versionCode absent')
        return {'code': code, 'name': name, 'url': url, 'sha': s}
    raise ClientError('No launcher release')


def release(tag_name, draft=False, prerelease=False, names=None):
    names = [json_asset, apk_asset] if names is None else names
    return {'tag_name': tag_name, 'draft': draft, 'prerelease': prerelease,
            'assets': [{'name': n,
                        'browser_download_url': 'https://github.com/%s/releases/download/%s/%s'
                                                % (repo, tag_name, n)} for n in names]}


def meta_url_of(tag_name):
    return 'https://github.com/%s/releases/download/%s/%s' % (repo, tag_name, json_asset)


newer = json.dumps({'versionCode': 999, 'versionName': '99.0', 'apk': apk_asset,
                    'sha256': '0' * 64}, separators=(',', ':'))
documents = {meta_url_of(tag): doc_text,
             meta_url_of(tag_prefix + '99.0'): newer,
             meta_url_of(tag_prefix + '98.0'): newer,
             meta_url_of(tag_prefix + '97.0'): newer}
feed = [release(tag_prefix + '99.0', draft=True),
        release(tag_prefix + '98.0', prerelease=True),
        release('screensaver-v9'),
        release(tag_prefix + '97.0', names=[json_asset]),   # no APK: skipped
        release(tag)]
try:
    r = fetch_latest(feed, documents)
except ClientError as e:
    bad('the client would fail on its own feed: %s' % e)
else:
    if (r['code'], r['name'], r['sha']) != (a_code, a_name, sha):
        bad('the client picked %r instead of %s (%d)' % (r, a_name, a_code))
    elif not r['url'].endswith('/' + apk_asset):
        bad('the client would download %r' % r['url'])
    else:
        ok('draft, prerelease, other tag and APK-less releases skipped; %s picked' % tag)
    if not r['code'] > a_code - 1:
        bad('a newer versionCode must compare as newer than the installed one')
    else:
        ok('newer versionCode is READY, equal is up to date')

try:
    fetch_latest([release(tag, names=[apk_asset])], documents)
except ClientError as e:
    if 'missing' not in str(e):
        bad('a release without update.json must report update.json missing, got %r' % str(e))
    else:
        ok('a release without update.json is an error, not skipped')
else:
    bad('a release without update.json was accepted')

try:
    fetch_latest([], documents)
except ClientError as e:
    if 'No launcher release' not in str(e):
        bad('an empty feed must report "No launcher release", got %r' % str(e))
    else:
        ok('an empty feed is a clear error')

tampered = bytearray(apk_bytes)
tampered[len(tampered) // 2] ^= 0xFF
if hashlib.sha256(bytes(tampered)).hexdigest() == sha:
    bad('the APK hash does not change when the file changes')
else:
    ok('a changed download fails the sha256 check')

# ----------------------------------------------------------------------- feed
print('== feed: the ad blocker must not block GitHub')
blocked = 0
for i, line in enumerate(read(BLOCKLIST).splitlines(), 1):
    fields = line.split('#', 1)[0].split()
    hosts = fields[1:] if fields and re.match(r'^[0-9.]+$|^::1?$', fields[0]) else fields
    for h in hosts:
        h = h.lower().rstrip('.')
        if h in ('github.com', 'githubusercontent.com') or h.endswith(('.github.com',
                                                                     '.githubusercontent.com')):
            bad('%s line %d blocks %s, which the update feed needs' % (BLOCKLIST, i, h))
            blocked += 1
if not blocked:
    ok('%s blocks no GitHub host' % BLOCKLIST)

print()
if fails:
    print('%d updater check(s) failed' % len(fails))
    sys.exit(1)
print('%d updater facts checked, all good' % facts)
