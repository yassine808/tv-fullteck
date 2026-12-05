import javax.net.ssl.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.spec.PKCS8EncodedKeySpec;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.GZIPInputStream;

/**
 * Dual-mode TLS proxy for the YouTube TV app.
 *
 *   proxy mode       - plain CONNECT from Cronet (honours the platform proxy)
 *   transparent mode - redirected connections from Cobalt (ignores the proxy);
 *                      the host is recovered from the TLS ClientHello SNI.
 *
 * Only Innertube hosts are terminated; everything else is tunnelled opaquely.
 */
public class Mitm {

    static final SimpleDateFormat TS = new SimpleDateFormat("HH:mm:ss.SSS");
    static final Set<String> INTERCEPT = new HashSet<>(Arrays.asList(
            "youtubei.googleapis.com",
            "www.youtube.com",
            "m.youtube.com",
            "youtube.com",
            "youtube.googleapis.com",
            "redirector.googlevideo.com"));

    /** Hosts that are always tunneled raw even in intercept-all mode (images only; media is logged). */
    static boolean TUNNEL_ALWAYS(String h) {
        return h.endsWith("ytimg.com") || h.endsWith("ggpht.com")
                || h.endsWith("gstatic.com") || h.endsWith("googleusercontent.com");
    }

    /** Ad delivery / tracking hosts: refused at TCP level so the ad module fails fast. */
    static final Set<String> BLOCK = new HashSet<>(Arrays.asList(
            "pagead2.googlesyndication.com",
            "tpc.googlesyndication.com",
            "googleads.g.doubleclick.net",
            "static.doubleclick.net",
            "securepubads.g.doubleclick.net",
            "pubads.g.doubleclick.net",
            "pagead-googlehosted.l.google.com",
            "ad.doubleclick.net",
            "cm.g.doubleclick.net"));

    /** Request paths that carry ad tokens or ad beacons; answered locally with 204. */
    static boolean adPath(String reqLine) {
        return reqLine.contains("/api/jnn/")
                || reqLine.contains("/pagead/")
                || reqLine.contains("/ptracking")
                || reqLine.contains("/api/stats/ads");
    }

    /** Remove the stitched-ad hints (oad/ovd/oaad/oavd) from an initplayback URL. */
    static String stripAdParams(String s) {
        String out = s.replaceAll("&(oad|ovd|oaad|oavd)=[0-9]+", "");
        out = out.replaceAll("\\?(oad|ovd|oaad|oavd)=[0-9]+&", "?");
        // Sole query parameter: no leading '&' and no trailing '&' to match.
        out = out.replaceAll("\\?(oad|ovd|oaad|oavd)=[0-9]+$", "");
        return out;
    }

    static final boolean INTERCEPT_ALL = Boolean.getBoolean("interceptall");

    /** Cap on a buffered request body; Cobalt's SABR requests are a few KB. */
    static final int MAX_REQUEST_BODY = 16 * 1024 * 1024;

    static boolean intercept(String h) {
        if (INTERCEPT.contains(h)) return true;
        return INTERCEPT_ALL && !TUNNEL_ALWAYS(h);
    }

    static SSLContext serverCtx;
    static SSLContext clientCtx;
    static boolean REWRITE = Boolean.getBoolean("rewrite");
    static File DUMP = new File(System.getProperty("dump", "dump"));
    static ExecutorService pool = Executors.newCachedThreadPool();

    public static void main(String[] args) throws Exception {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : 8080;
        File certDir = new File(args.length > 1 ? args[1] : "certs");
        serverCtx = buildServerContext(certDir);
        clientCtx = SSLContext.getInstance("TLS");
        clientCtx.init(null, null, null);
        DUMP.mkdirs();
        log("listening 127.0.0.1:" + port + "  rewrite=" + REWRITE);

        ServerSocket ss = new ServerSocket();
        ss.setReuseAddress(true);
        ss.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), port), 200);
        while (true) {
            Socket c;
            try {
                c = ss.accept();
            } catch (IOException e) {
                // A transient accept failure (fd exhaustion, aborted handshake)
                // must not kill the listener: the supervisor would only notice
                // a dead proxy after its next probe.
                log("accept failed: " + e);
                try { Thread.sleep(200); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }
                continue;
            }
            final Socket fc = c;
            try {
                pool.submit(() -> handle(fc));
            } catch (RuntimeException e) {
                closeQuietly(fc);
                log("submit failed: " + e);
            }
        }
    }

    static SSLContext buildServerContext(File dir) throws Exception {
        CertificateFactory cf = CertificateFactory.getInstance("X.509");
        List<Certificate> chain = new ArrayList<>();
        try (InputStream in = new FileInputStream(new File(dir, "chain.pem"))) {
            chain.addAll(cf.generateCertificates(in));
        }
        PrivateKey key = readPrivateKey(new File(dir, "leaf.key"));
        KeyStore ks = KeyStore.getInstance("PKCS12");
        ks.load(null, null);
        ks.setKeyEntry("leaf", key, "".toCharArray(), chain.toArray(new Certificate[0]));
        KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        kmf.init(ks, "".toCharArray());
        SSLContext ctx = SSLContext.getInstance("TLS");
        ctx.init(kmf.getKeyManagers(), null, null);
        return ctx;
    }

    static PrivateKey readPrivateKey(File f) throws Exception {
        String pem = new String(java.nio.file.Files.readAllBytes(f.toPath()), StandardCharsets.US_ASCII);
        String b64 = pem.replaceAll("-----BEGIN [^-]+-----", "")
                       .replaceAll("-----END [^-]+-----", "")
                       .replaceAll("\\s", "");
        byte[] der = Base64.getDecoder().decode(b64);
        return KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(der));
    }

    // ----------------------------------------------------------------- handle

    static void handle(Socket c) {
        String peer = String.valueOf(c.getRemoteSocketAddress());
        try {
            c.setSoTimeout(30000);
            InputStream in = c.getInputStream();
            OutputStream out = c.getOutputStream();

            byte[] first = new byte[1];
            int n = in.read(first);
            if (n <= 0) { c.close(); return; }

            if (first[0] == 'C') {
                String reqLine = "C" + readLine(in);
                Map<String, String> hdrs = readHeaders(in);
                if (!reqLine.startsWith("CONNECT ")) {
                    log("non-CONNECT proxy request from " + peer + ": " + reqLine);
                    c.close();
                    return;
                }
                String hostPort = reqLine.substring(8).trim();
                String host = hostPort.contains(":") ? hostPort.substring(0, hostPort.lastIndexOf(':')) : hostPort;
                log("PROXY CONNECT " + host + "  from " + peer);
                out.write("HTTP/1.1 200 Connection Established\r\n\r\n".getBytes(StandardCharsets.ISO_8859_1));
                out.flush();
                if (!intercept(host)) { tunnel(c, in, out, host, new byte[0]); return; }
                serveTls(c, in, out, host, new byte[0]);
                return;
            }

            // transparent: binary TLS ClientHello, host comes from SNI
            byte[] buf = new byte[8192];
            buf[0] = first[0];
            int len = 1;
            String sni = null;
            while (len < buf.length) {
                int r = in.read(buf, len, buf.length - len);
                if (r <= 0) break;
                len += r;
                sni = parseSni(buf, len);
                if (sni != null) break;
            }
            if (sni == null) { log("transparent: no SNI from " + peer); c.close(); return; }
            byte[] pre = Arrays.copyOf(buf, len);
            log("TRANS " + sni + "  from " + peer + "  (" + len + "B hello)");
            if (BLOCK.contains(sni)) { log("  ** BLOCKED " + sni); c.close(); return; }
            if (Boolean.getBoolean("hellodump")) {
                try {
                    File hd = new File(DUMP, "hello");
                    hd.mkdirs();
                    FileOutputStream fo = new FileOutputStream(new File(hd, "hello-" + System.currentTimeMillis() + ".bin"));
                    fo.write(pre);
                    fo.close();
                } catch (Exception ignored) { }
            }

            if (!intercept(sni)) { tunnel(c, in, out, sni, pre); return; }
            serveTls(c, in, out, sni, pre);
        } catch (Exception e) {
            log("ERR " + peer + ": " + e);
            try { c.close(); } catch (IOException ignored) { }
        }
    }

    static void tunnel(Socket c, InputStream in, OutputStream out, String host, byte[] pre) throws Exception {
        Socket up = new Socket();
        try {
            up.connect(new InetSocketAddress(host, 443), 10000);
            if (pre.length > 0) {
                OutputStream uout0 = up.getOutputStream();
                uout0.write(pre);
                uout0.flush();
            }
        } catch (Exception e) {
            closeQuietly(up);
            throw e;
        }
        InputStream uin = up.getInputStream();
        OutputStream uout = up.getOutputStream();
        Thread t = new Thread(() -> pipe(uin, out, c, up));
        t.setDaemon(true);
        t.start();
        pipe(in, uout, c, up);
    }

    static void pipe(InputStream src, OutputStream dst, Socket a, Socket b) {
        byte[] buf = new byte[16384];
        try {
            int n;
            while ((n = src.read(buf)) > 0) { dst.write(buf, 0, n); dst.flush(); }
        } catch (IOException ignored) {
        } finally {
            try { a.close(); } catch (IOException ignored) { }
            try { b.close(); } catch (IOException ignored) { }
        }
    }

    /** Terminate TLS via a server-mode SSLServerSocket on loopback. */
    static void serveTls(Socket c, InputStream rawIn, OutputStream rawOut, String host, byte[] pre)
            throws Exception {
        SSLServerSocket sss = (SSLServerSocket) serverCtx.getServerSocketFactory()
                .createServerSocket(0, 1, InetAddress.getLoopbackAddress());
        int local = sss.getLocalPort();
        Future<SSLSocket> accepted = pool.submit(() -> (SSLSocket) sss.accept());

        Socket bridge;
        try {
            bridge = new Socket(InetAddress.getLoopbackAddress(), local);
        } catch (IOException e) {
            // The accept task is parked in sss.accept(): closing the listener
            // releases it, and the future would otherwise leak the socket.
            accepted.cancel(true);
            closeQuietly(sss);
            throw e;
        }
        OutputStream bOut = bridge.getOutputStream();
        InputStream bIn = bridge.getInputStream();
        if (pre.length > 0) { bOut.write(pre); bOut.flush(); }

        Thread pumpDown = new Thread(() -> {
            byte[] buf = new byte[16384];
            try {
                int n;
                while ((n = rawIn.read(buf)) > 0) { bOut.write(buf, 0, n); bOut.flush(); }
            } catch (IOException ignored) {
            } finally { try { bridge.close(); } catch (IOException ignored) { } }
        });
        pumpDown.setDaemon(true);
        pumpDown.start();

        Thread pumpUp = new Thread(() -> {
            byte[] buf = new byte[16384];
            try {
                int n;
                while ((n = bIn.read(buf)) > 0) { rawOut.write(buf, 0, n); rawOut.flush(); }
            } catch (IOException ignored) {
            } finally { try { c.close(); } catch (IOException ignored) { } }
        });
        pumpUp.setDaemon(true);
        pumpUp.start();

        SSLSocket tls;
        try {
            tls = accepted.get(15, TimeUnit.SECONDS);
        } catch (Exception e) {
            // No TLS session: drop the loopback listener and bridge too, or both
            // leak for as long as the proxy runs.
            closeQuietly(bridge, sss);
            throw e;
        }
        tls.setSoTimeout(30000);
        boolean media = host.endsWith("googlevideo.com");
        if (media) log("  == TLS ok " + host + "  " + tls.getSession().getProtocol()
                + " " + tls.getSession().getCipherSuite());
        try {
            serveHttp(tls, host);
        } finally {
            // Closing tls sends close_notify + FIN into the bridge; pumpUp must
            // drain the bridge to EOF before the client socket is closed, or the
            // tail of large responses is lost (truncated JS/HTML on slow CPUs).
            closeQuietly(tls, sss);
            pumpUp.join(30000);
            closeQuietly(c);
        }
    }

    /** Stream a media request/response through untouched, logging only the URL. */
    /** One-line histogram of a UMP body: part types, media header ids, leftover bytes. */
    static String umpSummary(byte[] body) {
        int[] p = {0};
        int n = 0;
        TreeMap<Integer, Integer> hist = new TreeMap<>();
        LinkedHashSet<String> ids = new LinkedHashSet<>();
        StringBuilder extra = new StringBuilder();
        String fail = "";
        while (p[0] < body.length) {
            long type, size;
            try { type = umpVarint(body, p); size = umpVarint(body, p); }
            catch (Exception e) { fail = " VARINTFAIL@" + p[0]; break; }
            if (size < 0 || size > body.length - p[0]) { fail = " SIZEFAIL@" + p[0]; break; }
            hist.merge((int) type, 1, Integer::sum);
            if (type == 20) {
                String[] mh = mediaHeader(body, p[0], (int) size);
                ids.add(mh[0] + "#" + mh[1]);
            }
            if (type == 52 || type == 53 || type == 58) {
                StringBuilder hex = new StringBuilder();
                for (int i = p[0]; i < Math.min(p[0] + 16, p[0] + size); i++)
                    hex.append(String.format("%02x", body[i]));
                extra.append(" t").append(type).append("=").append(hex);
            }
            p[0] += (int) size;
            n++;
        }
        return "parts=" + n + " " + hist + " ids=" + ids + fail
                + " remain=" + (body.length - p[0]) + extra;
    }

    /** Opens the upstream TLS socket with a bounded TCP connect. */
    static SSLSocket connectUpstream(String host) throws IOException {
        Socket raw = new Socket();
        try {
            raw.connect(new InetSocketAddress(host, 443), 10000);
        } catch (IOException e) {
            closeQuietly(raw);
            throw e;
        }
        return (SSLSocket) clientCtx.getSocketFactory().createSocket(raw, host, 443, true);
    }

    /** Buffering variant of relayMedia: needed to inspect/rewrite UMP responses. */
    static void relayUmpMedia(SSLSocket tls, InputStream tin, OutputStream tout,
                              String host, String reqLine, Map<String, String> h, byte[] body)
            throws Exception {
        String sid = onesieId(reqLine);

        // An ad-only SABR session: answer straight from the cached policy body
        // instead of pulling another megabyte of ad media we would throw away.
        if (sid != null && Boolean.getBoolean("umpfilter")) {
            byte[] cached = AD_SESSIONS.get(sid);
            if (cached != null) {
                // Fail fast instead of replaying a 140 B body with no ad media:
                // Cobalt treated that as a stalled ad and retried for ~16 s.
                log("  ** ad SABR refused: 403 " + sid + " " + cached.length + "B");
                StringBuilder resp = new StringBuilder();
                resp.append("HTTP/1.1 403 Forbidden\r\n");
                resp.append("Content-Length: 0\r\n");
                resp.append("Connection: close\r\n\r\n");
                tout.write(resp.toString().getBytes(StandardCharsets.ISO_8859_1));
                tout.flush();
                return;
            }
        }

        SSLSocket up = connectUpstream(host);
        String statusLine;
        Map<String, String> rh;
        byte[] rbody;
        try {
            up.setSoTimeout(60000);
            InputStream uin = up.getInputStream();
            OutputStream uout = up.getOutputStream();

            StringBuilder req = new StringBuilder();
            req.append(reqLine).append("\r\n");
            for (Map.Entry<String, String> e : h.entrySet()) {
                String k = e.getKey();
                if (k.equals("proxy-connection") || k.equals("connection")) continue;
                req.append(k).append(": ").append(e.getValue()).append("\r\n");
            }
            req.append("Connection: close\r\n\r\n");
            uout.write(req.toString().getBytes(StandardCharsets.ISO_8859_1));
            if (body.length > 0) uout.write(body);
            uout.flush();

            statusLine = readLine(uin);
            rh = readHeaders(uin);
            String ctype0 = rh.getOrDefault("content-type", "?");
            boolean chunkedUp = rh.getOrDefault("transfer-encoding", "").toLowerCase(Locale.ROOT).contains("chunked");
            int rcl = parseInt(rh.get("content-length"), -1);
            log("  <- " + statusLine + "  " + ctype0 + "  cl=" + rcl + (chunkedUp ? " chunked" : ""));
            if (chunkedUp || rcl >= 0) rbody = readBody(uin, rh);
            else rbody = readToEof(uin);
        } finally {
            closeQuietly(up);
        }

        String enc = rh.getOrDefault("content-encoding", "").toLowerCase(Locale.ROOT);
        boolean decoded = false;
        if (enc.contains("gzip")) {
            try { rbody = gunzip(rbody); decoded = true; }
            catch (Exception e) { log("  gunzip failed: " + e); }
        }

        String ctype = rh.getOrDefault("content-type", "?");
        log("  <- body " + rbody.length + "B");
        if (body.length > 0 && Boolean.getBoolean("sabrlog")) {
            String pd = pbDump(body, 0, body.length, 0);
            if (pd.length() > 900) pd = pd.substring(0, 900) + "...";
            log("  ** sabr req: " + pd);
        }
        if (ctype.toLowerCase(Locale.ROOT).contains("vnd.yt-ump")) {
            log("  ** media UMP: " + umpSummary(rbody));
            String anchorId = CONTENT_ID;
            if (Boolean.getBoolean("umpfilter") && anchorId != null) {
                LAST_UMP_AD_ONLY.set(Boolean.FALSE);
                byte[] filtered = filterUmp(rbody, anchorId, true);
                if (filtered != null) {
                    log("  ** media UMP filtered: " + rbody.length + " -> " + filtered.length + "B");
                    rbody = filtered;
                    if (LAST_UMP_AD_ONLY.get() && sid != null) {
                        if (AD_SESSIONS.size() >= MAX_AD_SESSIONS) {
                            AD_SESSIONS.clear();
                            log("  ** ad SABR cache full, cleared");
                        }
                        AD_SESSIONS.put(sid, filtered);
                        log("  ** ad SABR session remembered: " + sid);
                    }
                }
            }
        }

        StringBuilder resp = new StringBuilder();
        resp.append(statusLine).append("\r\n");
        for (Map.Entry<String, String> e : rh.entrySet()) {
            String k = e.getKey();
            if (k.equals("content-length") || (k.equals("content-encoding") && decoded)
                    || k.equals("transfer-encoding") || k.equals("connection")) continue;
            resp.append(k).append(": ").append(e.getValue()).append("\r\n");
        }
        resp.append("Content-Length: ").append(rbody.length).append("\r\n");
        resp.append("Connection: close\r\n\r\n");
        tout.write(resp.toString().getBytes(StandardCharsets.ISO_8859_1));
        tout.write(rbody);
        tout.flush();
    }

    static void relayMedia(SSLSocket tls, InputStream tin, OutputStream tout,
                           String host, String reqLine, Map<String, String> h, byte[] body)
            throws Exception {
        SSLSocket up = connectUpstream(host);
        up.setSoTimeout(30000);
        InputStream uin = up.getInputStream();
        OutputStream uout = up.getOutputStream();

        StringBuilder req = new StringBuilder();
        req.append(reqLine).append("\r\n");
        for (Map.Entry<String, String> e : h.entrySet()) {
            String k = e.getKey();
            if (k.equals("proxy-connection") || k.equals("connection")) continue;
            req.append(k).append(": ").append(e.getValue()).append("\r\n");
        }
        req.append("Connection: close\r\n\r\n");
        try {
            uout.write(req.toString().getBytes(StandardCharsets.ISO_8859_1));
            if (body.length > 0) uout.write(body);
            uout.flush();
        } catch (IOException e) {
            // The reader thread that normally closes this socket was never started.
            closeQuietly(up);
            throw e;
        }

        Thread up2down = new Thread(() -> {
            byte[] buf = new byte[65536];
            try {
                int n;
                while ((n = uin.read(buf)) > 0) { tout.write(buf, 0, n); tout.flush(); }
            } catch (IOException ignored) {
            } finally {
                try { up.close(); } catch (IOException ignored) { }
                try { tls.close(); } catch (IOException ignored) { }
            }
        });
        up2down.setDaemon(true);
        up2down.start();

        // The client is only receiving while it downloads: its 30 s read timeout
        // would cut a slow segment short. Five minutes still bounds a client that
        // vanished; the upstream read timeout closes both sockets on a stall.
        try { tls.setSoTimeout(300000); } catch (SocketException ignored) { }

        byte[] buf = new byte[65536];
        try {
            int n;
            while ((n = tin.read(buf)) > 0) { uout.write(buf, 0, n); uout.flush(); }
        } catch (IOException ignored) {
        } finally {
            try { uout.close(); } catch (IOException ignored) { }
        }
    }

    static void serveHttp(SSLSocket tls, String host) throws Exception {
        InputStream tin = tls.getInputStream();
        OutputStream tout = tls.getOutputStream();

        String reqLine = readLine(tin);
        if (reqLine == null) { log("  ** no request line from " + host); return; }
        Map<String, String> h = readHeaders(tin);

        boolean reqChunked = h.getOrDefault("transfer-encoding", "").toLowerCase(Locale.ROOT).contains("chunked");
        int cl = parseInt(h.get("content-length"), 0);
        byte[] body;
        try {
            if (cl > MAX_REQUEST_BODY) throw new IOException("content-length " + cl + " exceeds " + MAX_REQUEST_BODY);
            if (reqChunked) {
                // A chunked request has no Content-Length; without this it would be
                // forwarded header-only and the upstream would wait for chunks.
                body = readBody(tin, h, MAX_REQUEST_BODY);
                h.remove("transfer-encoding");
                h.put("content-length", Integer.toString(body.length));
            } else {
                body = cl > 0 ? readN(tin, cl) : new byte[0];
            }
        } catch (IOException e) {
            log("  ** request body refused: " + e.getMessage());
            tout.write(("HTTP/1.1 413 Payload Too Large\r\nContent-Length: 0\r\nConnection: close\r\n\r\n")
                    .getBytes(StandardCharsets.ISO_8859_1));
            tout.flush();
            return;
        }

        boolean initPlayback = host.endsWith("googlevideo.com") && reqLine.contains("/initplayback");
        if (initPlayback) {
            String fixed = stripAdParams(reqLine);
            if (!fixed.equals(reqLine)) {
                log("  ** initplayback: ad hints removed from request");
                reqLine = fixed;
            }
        }
        log("  -> " + host + "  " + reqLine + "  (body " + body.length + "B)");

        if (adPath(reqLine)) {
            log("  ** ad request answered locally: 204");
            tout.write(("HTTP/1.1 204 No Content\r\nContent-Length: 0\r\nConnection: close\r\n\r\n")
                    .getBytes(StandardCharsets.ISO_8859_1));
            tout.flush();
            return;
        }

        if (Boolean.getBoolean("blockinit") && initPlayback && reqLine.startsWith("POST")) {
            log("  ** initplayback POST refused: 403");
            tout.write(("HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\nConnection: close\r\n\r\n")
                    .getBytes(StandardCharsets.ISO_8859_1));
            tout.flush();
            return;
        }

        if (Boolean.getBoolean("blocksabr") && host.endsWith("googlevideo.com")
                && reqLine.contains("/videoplayback") && !reqLine.contains("itag=")) {
            log("  ** ad SABR init refused: 403");
            tout.write(("HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\nConnection: close\r\n\r\n")
                    .getBytes(StandardCharsets.ISO_8859_1));
            tout.flush();
            return;
        }

        if (host.endsWith("googlevideo.com") && !reqLine.contains("/initplayback")) {
            if (Boolean.getBoolean("mediaump")) {
                relayUmpMedia(tls, tin, tout, host, reqLine, h, body);
            } else {
                relayMedia(tls, tin, tout, host, reqLine, h, body);
            }
            return;
        }

        SSLSocket up = connectUpstream(host);
        String statusLine;
        Map<String, String> rh;
        byte[] rbody;
        try {
            up.setSoTimeout(30000);
            InputStream uin = up.getInputStream();
            OutputStream uout = up.getOutputStream();

            StringBuilder req = new StringBuilder();
            req.append(reqLine).append("\r\n");
            for (Map.Entry<String, String> e : h.entrySet()) {
                String k = e.getKey();
                if (k.equals("proxy-connection") || k.equals("connection")) continue;
                String v = e.getValue();
                if (k.equals("accept-encoding")) v = "gzip";
                req.append(k).append(": ").append(v).append("\r\n");
            }
            req.append("Connection: close\r\n\r\n");
            uout.write(req.toString().getBytes(StandardCharsets.ISO_8859_1));
            if (body.length > 0) uout.write(body);
            uout.flush();

            statusLine = readLine(uin);
            rh = readHeaders(uin);
            rbody = readToEof(uin);
        } finally {
            closeQuietly(up);
        }

        if (rh.getOrDefault("transfer-encoding", "").toLowerCase(Locale.ROOT).contains("chunked")) {
            rbody = dechunk(rbody);
        }
        String enc = rh.getOrDefault("content-encoding", "").toLowerCase(Locale.ROOT);
        boolean decoded = false;
        if (enc.contains("gzip")) {
            try { rbody = gunzip(rbody); decoded = true; }
            catch (Exception e) { log("  gunzip failed: " + e); }
        }

        log("  <- " + statusLine + "  " + rh.getOrDefault("content-type", "?") + "  " + rbody.length + "B");

        if (initPlayback && Boolean.getBoolean("umpfilter")
                && rh.getOrDefault("content-type", "").toLowerCase(Locale.ROOT).contains("vnd.yt-ump")) {
            byte[] filtered = filterUmp(rbody, null, false);
            if (filtered != null) {
                log("  ** UMP filter applied: " + rbody.length + " -> " + filtered.length + "B");
                rbody = filtered;
            } else {
                log("  ** UMP filter: parse failed or no ad, passing through");
            }
        }

        if (initPlayback && !rh.getOrDefault("content-type", "").toLowerCase(Locale.ROOT).contains("yt-ump")) {
            String b = new String(rbody, StandardCharsets.UTF_8);
            String nb = stripAdParams(b);
            if (!nb.equals(b)) {
                log("  ** initplayback: ad hints removed from redirect URL");
                rbody = nb.getBytes(StandardCharsets.UTF_8);
            }
        }

        boolean playerCall = reqLine.contains("/youtubei/v1/player")
                || reqLine.contains("/youtubei/v1/browse")
                || reqLine.contains("/youtubei/v1/next")
                || reqLine.contains("/youtubei/v1/search")
                || reqLine.contains("/youtubei/v1/reel/reel_watch_sequence");
        if (!Boolean.getBoolean("nodump")) {
            try (FileOutputStream fo = new FileOutputStream(
                    new File(DUMP, sanitize(reqLine) + ".txt"))) {
                fo.write(("REQUEST " + reqLine + "\n\n").getBytes(StandardCharsets.UTF_8));
                for (Map.Entry<String, String> e : h.entrySet())
                    fo.write((e.getKey() + ": " + e.getValue() + "\n").getBytes(StandardCharsets.UTF_8));
                fo.write("\n\nBODY\n".getBytes(StandardCharsets.UTF_8));
                fo.write(body);
                fo.write(("\n\nRESPONSE " + statusLine + "\n").getBytes(StandardCharsets.UTF_8));
                for (Map.Entry<String, String> e : rh.entrySet())
                    fo.write((e.getKey() + ": " + e.getValue() + "\n").getBytes(StandardCharsets.UTF_8));
                fo.write("\n\nBODY\n".getBytes(StandardCharsets.UTF_8));
                fo.write(rbody);
            } catch (Exception e) {
                log("  !! dump write failed: " + e);
            }
        }

        if (REWRITE && playerCall) {
            String before = new String(rbody, StandardCharsets.UTF_8);
            String after = stripAds(before);
            if (!after.equals(before)) {
                log("  ** rewrote response: " + (before.length() - after.length()) + " bytes removed");
                rbody = after.getBytes(StandardCharsets.UTF_8);
            } else {
                log("  ** player response unchanged");
            }
        }

        StringBuilder resp = new StringBuilder();
        resp.append(statusLine).append("\r\n");
        for (Map.Entry<String, String> e : rh.entrySet()) {
            String k = e.getKey();
            if (k.equals("content-length") || (k.equals("content-encoding") && decoded)
                    || k.equals("transfer-encoding") || k.equals("connection")) continue;
            resp.append(k).append(": ").append(e.getValue()).append("\r\n");
        }
        resp.append("Content-Length: ").append(rbody.length).append("\r\n");
        resp.append("Connection: close\r\n\r\n");
        tout.write(resp.toString().getBytes(StandardCharsets.ISO_8859_1));
        tout.write(rbody);
        tout.flush();
    }

    // ------------------------------------------------------- UMP (SABR) filter

    /** UMP varint: length is encoded in the number of leading 1 bits of the first byte. */
    static long umpVarint(byte[] d, int[] p) {
        if (p[0] < 0 || p[0] >= d.length) throw new IllegalArgumentException("UMP varint past end");
        int b0 = d[p[0]++] & 0xFF;
        int size = 0;
        for (int i = 1; i <= 5; i++) if ((b0 & (128 >> (i - 1))) == 0) { size = i; break; }
        if (size == 0) throw new IllegalArgumentException("bad UMP varint 0x" + Integer.toHexString(b0));
        if (size == 1) return b0;
        if (d.length - p[0] < size - 1) throw new IllegalArgumentException("truncated UMP varint");
        if (size == 5) {
            long v = (d[p[0]] & 0xFFL) | ((d[p[0] + 1] & 0xFFL) << 8)
                    | ((d[p[0] + 2] & 0xFFL) << 16) | ((d[p[0] + 3] & 0xFFL) << 24);
            p[0] += 4;
            return v;
        }
        int shift = 8 - size;
        long v = b0 & ((1L << shift) - 1);
        for (int i = 1; i < size; i++) { v |= ((long) (d[p[0]++] & 0xFF)) << shift; shift += 8; }
        return v;
    }

    static long pbVarint(byte[] d, int[] p, int end) {
        long v = 0;
        int shift = 0;
        while (p[0] < end) {
            int b = d[p[0]++] & 0xFF;
            v |= (long) (b & 0x7F) << shift;
            if ((b & 0x80) == 0) return v;
            shift += 7;
            if (shift > 63) break;
        }
        throw new IllegalArgumentException("bad protobuf varint");
    }

    /** Reads field 1 (stream id) and field 2 (video id) from a MEDIA_HEADER payload. */
    static String[] mediaHeader(byte[] d, int off, int len) {
        int end = off + len;
        int[] p = {off};
        String id = null;
        int stream = -1;
        while (p[0] < end) {
            long tag;
            try { tag = pbVarint(d, p, end); } catch (Exception e) { break; }
            int field = (int) (tag >>> 3), wire = (int) (tag & 7);
            if (wire == 0) {
                long v;
                try { v = pbVarint(d, p, end); } catch (Exception e) { break; }
                if (field == 1) stream = (int) v;
            } else if (wire == 2) {
                long n;
                try { n = pbVarint(d, p, end); } catch (Exception e) { break; }
                if (n < 0 || n > end - p[0]) break;
                if (field == 2) id = new String(d, p[0], (int) n, StandardCharsets.ISO_8859_1);
                p[0] += (int) n;
            } else if (wire == 5) p[0] += 4;
            else if (wire == 1) p[0] += 8;
            else break;
        }
        return new String[]{id, Integer.toString(stream)};
    }

    /** Compact protobuf walker for logging SABR request bodies. */
    static String pbDump(byte[] d, int off, int len, int depth) {
        int end = off + len;
        int[] p = {off};
        StringBuilder sb = new StringBuilder();
        int guard = 0;
        while (p[0] < end && guard++ < 200) {
            long tag;
            try { tag = pbVarint(d, p, end); } catch (Exception e) { sb.append("!tag"); break; }
            int field = (int) (tag >>> 3), wire = (int) (tag & 7);
            if (field <= 0) { sb.append("!f").append(field); break; }
            if (wire == 0) {
                long v;
                try { v = pbVarint(d, p, end); } catch (Exception e) { sb.append("!v").append(field); break; }
                sb.append(field).append('=').append(v).append(' ');
            } else if (wire == 2) {
                long n;
                try { n = pbVarint(d, p, end); } catch (Exception e) { sb.append("!l").append(field); break; }
                if (n < 0 || n > end - p[0]) { sb.append('!').append(field).append("len").append(n); break; }
                boolean nested = false;
                if (depth < 2 && n > 1 && n < 4096) {
                    String sub = pbDump(d, p[0], (int) n, depth + 1);
                    if (sub.indexOf('!') < 0) { sb.append(field).append("={").append(sub.trim()).append("} "); nested = true; }
                }
                if (!nested) sb.append(field).append(":s").append(n).append(' ');
                p[0] += (int) n;
            } else if (wire == 5) p[0] += 4;
            else if (wire == 1) p[0] += 8;
            else { sb.append("!w").append(wire); break; }
        }
        return sb.toString();
    }

    static boolean containsAscii(byte[] d, int off, int len, String s) {
        if (s.isEmpty()) return false;
        byte[] t = s.getBytes(StandardCharsets.ISO_8859_1);
        if (len < t.length) return false;
        outer:
        for (int i = off; i <= off + len - t.length; i++) {
            for (int j = 0; j < t.length; j++) if (d[i + j] != t[j]) continue outer;
            return true;
        }
        return false;
    }

    static volatile String CONTENT_ID = null;

    /** Holds the content-id change and the ad-body cache clear in one step. */
    static final Object CONTENT_LOCK = new Object();

    /**
     * Records the content id learned from an initplayback response. A new id
     * means a new video, so ad bodies cached for the previous one are dropped
     * while the id is replaced: no request can see a half-updated cache.
     */
    static void learnContentId(String id) {
        synchronized (CONTENT_LOCK) {
            if (id.equals(CONTENT_ID)) return;
            CONTENT_ID = id;
            AD_SESSIONS.clear();
            log("  ** ad SABR cache cleared for " + id);
        }
    }

    /** Per-thread result of the last filterUmp call: the body had no content parts. */
    static final ThreadLocal<Boolean> LAST_UMP_AD_ONLY = new ThreadLocal<Boolean>() {
        @Override protected Boolean initialValue() { return Boolean.FALSE; }
    };

    /** Onesie session id -> the tiny body we answered an ad-only request with. */
    static final Map<String, byte[]> AD_SESSIONS = new ConcurrentHashMap<>();

    /** Bound on the ad-session cache; a miss only costs one extra upstream fetch. */
    static final int MAX_AD_SESSIONS = 64;

    /** Pulls the {@code id=} query parameter out of a request line. */
    static String onesieId(String reqLine) {
        int q = reqLine.indexOf('?');
        if (q < 0) return null;
        String qs = reqLine.substring(q + 1);
        int sp = qs.indexOf(' ');
        if (sp >= 0) qs = qs.substring(0, sp);
        for (String kv : qs.split("&")) {
            if (kv.startsWith("id=") && kv.length() > 3) return kv.substring(3);
        }
        return null;
    }

    /**
     * Removes every part that belongs to an ad stream from a UMP body.
     * The anchor identifies the content; when null, the first MEDIA_HEADER is
     * taken as the content (initplayback ordering). Any other video id is an ad.
     * Returns null when the body does not parse or carries no ad.
     */
    static byte[] filterUmp(byte[] body, String anchor, boolean mediaMode) {
        ArrayList<int[]> parts = new ArrayList<>();
        int[] pp = {0};
        while (pp[0] < body.length) {
            int at = pp[0];
            long type, size;
            try {
                type = umpVarint(body, pp);
                size = umpVarint(body, pp);
            } catch (Exception e) { return null; }
            if (size < 0 || size > body.length - pp[0]) return null;
            parts.add(new int[]{(int) type, at, pp[0], (int) size});
            pp[0] += (int) size;
        }
        if (parts.size() < 4) return null;

        String contentId = anchor;
        if (contentId == null || contentId.isEmpty()) {
            contentId = null;
            for (int[] pt : parts) {
                if (pt[0] != 20) continue;
                String[] mh = mediaHeader(body, pt[2], pt[3]);
                if (mh[0] != null && !mh[0].isEmpty()) { contentId = mh[0]; break; }
            }
            if (contentId == null) return null;
            // Learned from this body: this is an initplayback, so the cache of
            // the previous video is dropped here, atomically with the id swap.
            learnContentId(contentId);
        }

        Set<Integer> adStreams = new HashSet<>();
        Set<String> adIds = new HashSet<>();
        for (int[] pt : parts) {
            if (pt[0] != 20) continue;
            String[] mh = mediaHeader(body, pt[2], pt[3]);
            if (mh[0] != null && !mh[0].isEmpty() && !mh[0].equals(contentId)) {
                adIds.add(mh[0]);
                try { adStreams.add(Integer.parseInt(mh[1])); } catch (Exception ignored) { }
            }
        }
        if (adIds.isEmpty()) return null;

        ByteArrayOutputStream out = new ByteArrayOutputStream(body.length);
        int dropped = 0;
        for (int[] pt : parts) {
            int type = pt[0], hdr = pt[1], pay = pt[2], size = pt[3];
            boolean drop = false;
            if (mediaMode) {
                // "dropstream" removes the ad stream entirely (header, media,
                // end): its MEDIA_END may collide with content stream indices
                // and end the real video. "dropmedia" keeps the header and end
                // marker but drops the media; measured on the TV, the client
                // aborts playback after ~9 s. An unknown value must not fall
                // back to that mode.
                String mm = System.getProperty("umpmedia", "dropstream").trim().toLowerCase(Locale.ROOT);
                if (!mm.equals("dropstream") && !mm.equals("dropmedia") && !mm.endsWith("policy"))
                    mm = "dropstream";
                if (mm.equals("dropstream")) {
                    if (type == 20) {
                        String[] mh = mediaHeader(body, pay, size);
                        try {
                            if (adStreams.contains(Integer.parseInt(mh[1]))) drop = true;
                        } catch (Exception ignored) { }
                    } else if (type == 21 || type == 22 || type == 12) {
                        int s = size > 0 ? (body[pay] & 0xFF) : -1;
                        if (adStreams.contains(s)) drop = true;
                    }
                } else if (type == 21 || type == 12) {
                    int s = size > 0 ? (body[pay] & 0xFF) : -1;
                    if (adStreams.contains(s)) drop = true;
                }
                if (!drop && (mm.equals("dropstream") || mm.endsWith("policy"))
                        && (type == 10 || type == 35 || type == 42 || type == 47)) {
                    for (String id : adIds) if (containsAscii(body, pay, size, id)) { drop = true; break; }
                }
            } else {
                if (type == 20) {
                    String[] mh = mediaHeader(body, pay, size);
                    try {
                        if (adStreams.contains(Integer.parseInt(mh[1]))) drop = true;
                    } catch (Exception ignored) { }
                } else if (type == 21 || type == 22 || type == 12) {
                    int s = size > 0 ? (body[pay] & 0xFF) : -1;
                    if (adStreams.contains(s)) drop = true;
                }
                if (!drop && (type == 10 || type == 35 || type == 42 || type == 47)) {
                    for (String id : adIds) if (containsAscii(body, pay, size, id)) { drop = true; break; }
                }
            }
            if (drop) { dropped++; continue; }
            out.write(body, hdr, pay - hdr + size);
        }
        if (dropped == 0) return null;
        if (out.size() == 0) return null;
        int keptMedia = 0;
        for (int[] pt : parts) {
            if (pt[0] == 20) {
                String[] mh = mediaHeader(body, pt[2], pt[3]);
                if (mh[0] != null && mh[0].equals(contentId)) keptMedia++;
            } else if (pt[0] == 21 || pt[0] == 22) {
                if (pt[3] > 0 && !adStreams.contains(body[pt[2]] & 0xFF)) keptMedia++;
            }
        }
        LAST_UMP_AD_ONLY.set(keptMedia == 0);
        log("  ** UMP" + (mediaMode ? "(media)" : "") + ": content=" + contentId
                + " adStreams=" + adStreams + " adIds=" + adIds
                + " dropped=" + dropped + " " + body.length + "->" + out.size());
        return out.toByteArray();
    }

    // ------------------------------------------------------------------ TLS

    static String parseSni(byte[] b, int len) {
        if (len < 5 || (b[0] & 0xff) != 0x16) return null;
        int recLen = ((b[3] & 0xff) << 8) | (b[4] & 0xff);
        if (len < 5 + recLen) return null;
        int p = 5;
        if ((b[p] & 0xff) != 0x01) return null;         // ClientHello
        p += 4;
        p += 2 + 32;                                     // version + random
        if (p >= len) return null;
        int sidLen = b[p] & 0xff; p += 1 + sidLen;
        if (p + 2 > len) return null;
        int csLen = ((b[p] & 0xff) << 8) | (b[p + 1] & 0xff); p += 2 + csLen;
        if (p >= len) return null;
        int compLen = b[p] & 0xff; p += 1 + compLen;
        if (p + 2 > len) return null;
        int extTotal = ((b[p] & 0xff) << 8) | (b[p + 1] & 0xff); p += 2;
        int end = Math.min(p + extTotal, len);
        while (p + 4 <= end) {
            int extType = ((b[p] & 0xff) << 8) | (b[p + 1] & 0xff);
            int extLen = ((b[p + 2] & 0xff) << 8) | (b[p + 3] & 0xff);
            p += 4;
            if (extType == 0x0000) {
                if (p + 5 > end) return null;
                int nameType = b[p + 2] & 0xff;
                int nameLen = ((b[p + 3] & 0xff) << 8) | (b[p + 4] & 0xff);
                if (nameType == 0 && p + 5 + nameLen <= end) {
                    return new String(b, p + 5, nameLen, StandardCharsets.US_ASCII);
                }
            }
            p += extLen;
        }
        return null;
    }

    // ------------------------------------------------------------------ ads

    static String stripAds(String json) {
        if (!json.trim().startsWith("{")) return json;
        String out = json;
        for (String key : new String[]{"adPlacements", "playerAds", "adSlots", "adBreakHeartbeatParams"}) {
            out = removeKey(out, key);
        }
        // A stripped ad break with adThrottled:false still makes Cobalt open an
        // ad SABR session and poll it. Flip the flag so the break reads declined.
        out = setBool(out, "adThrottled", true);
        for (String marker : new String[]{"\"adSlotRenderer\":", "\"inFeedAdLayoutRenderer\":"}) {
            out = removeAdItems(out, marker);
        }
        if (out != json && !validJson(out)) {
            log("  !! stripped JSON does not parse, passing original through");
            return json;
        }
        return out;
    }

    /** Parses with org.json when present (Android); on a desktop JVM there is no check. */
    static boolean validJson(String s) {
        try {
            Class<?> c = Class.forName("org.json.JSONObject");
            c.getConstructor(String.class).newInstance(s);
            return true;
        } catch (ClassNotFoundException e) {
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** Remove whole array elements that are ad renderers, e.g. items:[{"adSlotRenderer":{...}}]. */
    static String removeAdItems(String s, String marker) {
        int i = s.indexOf(marker);
        while (i >= 0) {
            int open = -1;
            for (int k = i - 1; k >= 0; k--) {
                char ch = s.charAt(k);
                if (ch == '{') { open = k; break; }
                if (ch == '}' || ch == ']' || ch == '[') break;
            }
            if (open < 0) return s;
            int p = open - 1;
            while (p >= 0 && Character.isWhitespace(s.charAt(p))) p--;
            if (p < 0 || (s.charAt(p) != '[' && s.charAt(p) != ',')) {
                i = s.indexOf(marker, i + marker.length());
                continue;
            }
            int depth = 0;
            boolean inStr = false, esc = false;
            int close = -1;
            for (int k = open; k < s.length(); k++) {
                char ch = s.charAt(k);
                if (inStr) {
                    if (esc) esc = false;
                    else if (ch == '\\') esc = true;
                    else if (ch == '"') inStr = false;
                    continue;
                }
                if (ch == '"') { inStr = true; continue; }
                if (ch == '{') depth++;
                else if (ch == '}') { depth--; if (depth == 0) { close = k; break; } }
            }
            if (close < 0) return s;
            int start = open, end = close + 1;
            int e2 = end;
            while (e2 < s.length() && Character.isWhitespace(s.charAt(e2))) e2++;
            if (e2 < s.length() && s.charAt(e2) == ',') {
                end = e2 + 1;
            } else {
                int s2 = start - 1;
                while (s2 >= 0 && Character.isWhitespace(s.charAt(s2))) s2--;
                if (s2 >= 0 && s.charAt(s2) == ',') start = s2;
            }
            s = s.substring(0, start) + s.substring(end);
            i = s.indexOf(marker);
        }
        return s;
    }

    /** Replace a boolean member's value in place, leaving the member present. */
    static String setBool(String s, String key, boolean value) {
        String needle = "\"" + key + "\":";
        int i = s.indexOf(needle);
        while (i >= 0) {
            int j = i + needle.length();
            while (j < s.length() && Character.isWhitespace(s.charAt(j))) j++;
            int end = j;
            while (end < s.length() && Character.isLetter(s.charAt(end))) end++;
            String cur = s.substring(j, end);
            if (cur.equals("true") || cur.equals("false")) {
                return s.substring(0, j) + value + s.substring(end);
            }
            i = s.indexOf(needle, i + needle.length());
        }
        return s;
    }

    static String removeKey(String s, String key) {
        String needle = "\"" + key + "\":";
        int i = s.indexOf(needle);
        while (i >= 0) {
            int j = i + needle.length();
            while (j < s.length() && Character.isWhitespace(s.charAt(j))) j++;
            if (j >= s.length()) break;
            char open = s.charAt(j);
            char close = open == '[' ? ']' : open == '{' ? '}' : 0;
            int end;
            if (close != 0) {
                int depth = 0;
                boolean inStr = false, esc = false;
                int k = j;
                for (; k < s.length(); k++) {
                    char ch = s.charAt(k);
                    if (inStr) {
                        if (esc) esc = false;
                        else if (ch == '\\') esc = true;
                        else if (ch == '"') inStr = false;
                        continue;
                    }
                    if (ch == '"') { inStr = true; continue; }
                    if (ch == open) depth++;
                    else if (ch == close) { depth--; if (depth == 0) { k++; break; } }
                }
                end = k;
            } else if (open == '"') {
                // Scalar string value (adBreakHeartbeatParams is one). Removing
                // the member needs the closing quote, not just the next brace.
                boolean esc = false;
                int k = j + 1;
                for (; k < s.length(); k++) {
                    char ch = s.charAt(k);
                    if (esc) esc = false;
                    else if (ch == '\\') esc = true;
                    else if (ch == '"') { k++; break; }
                }
                end = k;
            } else if (Character.isDigit(open) || open == '-' || open == 't'
                    || open == 'f' || open == 'n') {
                int k = j;
                while (k < s.length() && s.charAt(k) != ',' && s.charAt(k) != '}'
                        && s.charAt(k) != ']' && !Character.isWhitespace(s.charAt(k))) k++;
                end = k;
            } else {
                break;
            }
            int e2 = end;
            while (e2 < s.length() && Character.isWhitespace(s.charAt(e2))) e2++;
            int start = i;
            if (e2 < s.length() && s.charAt(e2) == ',') {
                end = e2 + 1;                 // drop the trailing comma only
            } else {
                int s2 = start - 1;           // last member: drop the leading comma
                while (s2 >= 0 && Character.isWhitespace(s.charAt(s2))) s2--;
                if (s2 >= 0 && s.charAt(s2) == ',') start = s2;
            }
            s = s.substring(0, start) + s.substring(end);
            i = s.indexOf(needle);
        }
        return s;
    }

    // -------------------------------------------------------------- plumbing

    static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int ch;
        while ((ch = in.read()) != -1) {
            if (ch == '\n') break;
            if (ch != '\r') b.write(ch);
            if (b.size() > 65536) break;
        }
        if (ch == -1 && b.size() == 0) return null;
        return b.toString("ISO-8859-1");
    }

    static Map<String, String> readHeaders(InputStream in) throws IOException {
        Map<String, String> m = new LinkedHashMap<>();
        String line;
        while ((line = readLine(in)) != null && !line.isEmpty()) {
            int c = line.indexOf(':');
            if (c > 0) m.put(line.substring(0, c).trim().toLowerCase(Locale.ROOT), line.substring(c + 1).trim());
        }
        return m;
    }

    static byte[] readN(InputStream in, int n) throws IOException {
        byte[] b = new byte[n];
        int off = 0;
        while (off < n) {
            int r = in.read(b, off, n - off);
            if (r < 0) break;
            off += r;
        }
        return off == n ? b : Arrays.copyOf(b, off);
    }

    static byte[] readToEof(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
        return b.toByteArray();
    }

    /** Reads a response body honouring chunked framing / Content-Length. */
    static byte[] readBody(InputStream in, Map<String, String> h) throws IOException {
        return readBody(in, h, Integer.MAX_VALUE);
    }

    /** Same, refusing to buffer more than {@code max} bytes. */
    static byte[] readBody(InputStream in, Map<String, String> h, int max) throws IOException {
        String te = h.getOrDefault("transfer-encoding", "").toLowerCase(Locale.ROOT);
        int cl = parseInt(h.get("content-length"), -1);
        if (te.contains("chunked")) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            while (true) {
                String line = readLine(in);
                if (line == null) break;
                int semi = line.indexOf(';');
                String sz = (semi >= 0 ? line.substring(0, semi) : line).trim();
                int n;
                try { n = Integer.parseInt(sz, 16); } catch (Exception e) { break; }
                if (n < 0 || (long) out.size() + n > max) throw new IOException("chunked body exceeds " + max);
                if (n == 0) { readLine(in); break; }
                byte[] chunk = readN(in, n);
                out.write(chunk);
                readLine(in);
                if (chunk.length < n) break;
            }
            return out.toByteArray();
        }
        if (cl > max) throw new IOException("content-length " + cl + " exceeds " + max);
        if (cl >= 0) return readN(in, cl);
        return readToEof(in);
    }

    static byte[] gunzip(byte[] in) throws IOException {
        try (GZIPInputStream g = new GZIPInputStream(new ByteArrayInputStream(in))) {
            return readToEof(g);
        }
    }

    static byte[] dechunk(byte[] in) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int i = 0;
        while (i < in.length) {
            int j = i;
            while (j < in.length - 1 && !(in[j] == '\r' && in[j + 1] == '\n')) j++;
            String sz = new String(in, i, j - i, StandardCharsets.ISO_8859_1).trim();
            int semi = sz.indexOf(';');
            if (semi > 0) sz = sz.substring(0, semi);
            int n;
            try { n = Integer.parseInt(sz, 16); } catch (Exception e) { break; }
            i = j + 2;
            if (n == 0) break;
            if (i >= in.length) break;          // truncated chunk header, no data
            out.write(in, i, Math.min(n, in.length - i));
            i += n + 2;
        }
        return out.toByteArray();
    }

    static int parseInt(String s, int def) {
        if (s == null) return def;
        try { return Integer.parseInt(s.trim()); } catch (Exception e) { return def; }
    }

    static String sanitize(String s) {
        String r = s.replaceAll("[^A-Za-z0-9._/-]", "_").replace('/', '_');
        if (r.length() > 96) {
            r = r.substring(0, 80) + "_" + Integer.toHexString(r.hashCode());
        }
        return r;
    }

    static void closeQuietly(Closeable... cs) {
        for (Closeable c : cs) try { if (c != null) c.close(); } catch (IOException ignored) { }
    }

    static synchronized void log(String s) {
        System.out.println(TS.format(new Date()) + "  " + s);
        System.out.flush();
    }
}
