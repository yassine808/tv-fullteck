import java.io.*;
import java.net.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;

/**
 * Phase 1 probe: a CONNECT-only proxy that records which hosts the app wants
 * and then refuses them. No TLS, no certificates. Purpose is to prove the app
 * routes through the platform proxy and to enumerate the host set.
 */
public class ProxyLog {

    static final SimpleDateFormat TS = new SimpleDateFormat("HH:mm:ss.SSS");

    public static void main(String[] args) throws Exception {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : 8080;
        ServerSocket ss = new ServerSocket();
        ss.setReuseAddress(true);
        ss.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), port), 100);
        log("listening 127.0.0.1:" + port);
        ExecutorService pool = Executors.newCachedThreadPool();
        while (true) {
            final Socket c = ss.accept();
            pool.submit(() -> handle(c));
        }
    }

    static void handle(Socket c) {
        String peer = String.valueOf(c.getRemoteSocketAddress());
        try {
            c.setSoTimeout(15000);
            BufferedReader r = new BufferedReader(
                    new InputStreamReader(c.getInputStream(), "ISO-8859-1"));
            String line = r.readLine();
            if (line == null || line.isEmpty()) { c.close(); return; }
            String h;
            StringBuilder hdrs = new StringBuilder();
            while ((h = r.readLine()) != null && !h.isEmpty()) {
                hdrs.append(h).append(" | ");
            }
            log("CONNECT from " + peer + "  ->  " + line);
            if (hdrs.length() > 0) log("        hdrs: " + hdrs);

            OutputStream o = c.getOutputStream();
            o.write("HTTP/1.1 502 Bad Gateway\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                    .getBytes("ISO-8859-1"));
            o.flush();
            c.close();
        } catch (Exception e) {
            log("ERR from " + peer + ": " + e);
            try { c.close(); } catch (IOException ignored) { }
        }
    }

    static synchronized void log(String s) {
        System.out.println(TS.format(new Date()) + "  " + s);
        System.out.flush();
    }
}
