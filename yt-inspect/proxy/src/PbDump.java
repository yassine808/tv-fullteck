import java.nio.file.*;
import java.nio.charset.StandardCharsets;

/** Generic protobuf walker for inspecting captured request/response bodies. */
public class PbDump {

    public static void main(String[] a) throws Exception {
        byte[] all = Files.readAllBytes(Paths.get(a[0]));
        String marker = "BODY\n";
        int start = indexOf(all, marker.getBytes(StandardCharsets.ISO_8859_1), 0);
        if (start < 0) { System.out.println("no BODY marker"); return; }
        start += marker.length();
        int end = indexOf(all, "\n\nRESPONSE".getBytes(StandardCharsets.ISO_8859_1), start);
        if (end < 0) end = all.length;
        int len = end - start;
        if (a.length > 2) len = Math.min(len, Integer.parseInt(a[2]));
        byte[] body = new byte[len];
        System.arraycopy(all, start, body, 0, len);
        System.out.println("body offset=" + start + " len=" + len);
        walk(body, 0, len, 0, "");
    }

    static int indexOf(byte[] h, byte[] n, int from) {
        outer:
        for (int i = from; i <= h.length - n.length; i++) {
            for (int j = 0; j < n.length; j++) if (h[i + j] != n[j]) continue outer;
            return i;
        }
        return -1;
    }

    static long varint(byte[] b, int[] p, int end) {
        long v = 0; int s = 0;
        while (p[0] < end) {
            int x = b[p[0]++] & 0xFF;
            v |= (long) (x & 0x7F) << s;
            if ((x & 0x80) == 0) return v;
            s += 7;
            if (s > 63) throw new RuntimeException("varint too long");
        }
        throw new RuntimeException("eof");
    }

    static void walk(byte[] b, int off, int len, int depth, String indent) {
        int[] p = {off};
        int end = off + len;
        while (p[0] < end) {
            int at = p[0];
            long tag;
            try { tag = varint(b, p, end); } catch (Exception e) { return; }
            int field = (int) (tag >>> 3);
            int wt = (int) (tag & 7);
            if (wt == 0) {
                long v;
                try { v = varint(b, p, end); } catch (Exception e) { return; }
                System.out.println(indent + "f" + field + " varint=" + v + " @" + at);
            } else if (wt == 2) {
                long l;
                try { l = varint(b, p, end); } catch (Exception e) { return; }
                if (l < 0 || l > end - p[0]) { System.out.println(indent + "f" + field + " badlen=" + l + " @" + at); return; }
                int s = p[0];
                String txt = printable(b, s, (int) l);
                if (txt != null) {
                    System.out.println(indent + "f" + field + " str[" + l + "]=\"" + txt + "\" @" + at);
                } else {
                    boolean nested = looksProto(b, s, (int) l);
                    System.out.println(indent + "f" + field + " bytes[" + l + "] @" + at
                            + " head=" + hex(b, s, Math.min(16, (int) l)) + (nested ? "  {nested}" : ""));
                    if (nested && depth < 4) walk(b, s, (int) l, depth + 1, indent + "  ");
                }
                p[0] = s + (int) l;
            } else if (wt == 5) {
                p[0] += 4;
                System.out.println(indent + "f" + field + " fixed32 @" + at);
            } else if (wt == 1) {
                p[0] += 8;
                System.out.println(indent + "f" + field + " fixed64 @" + at);
            } else {
                System.out.println(indent + "f" + field + " wt=" + wt + " @ " + at);
                return;
            }
        }
    }

    static String printable(byte[] b, int off, int len) {
        if (len == 0) return "";
        for (int i = off; i < off + len; i++) {
            int c = b[i] & 0xFF;
            if (c < 0x20 || c > 0x7E) return null;
        }
        return new String(b, off, len, StandardCharsets.ISO_8859_1);
    }

    static boolean looksProto(byte[] b, int off, int len) {
        if (len < 2) return false;
        int[] p = {off};
        int end = off + len;
        int fields = 0;
        try {
            while (p[0] < end) {
                long tag = varint(b, p, end);
                int wt = (int) (tag & 7);
                int f = (int) (tag >>> 3);
                if (f <= 0 || f > 5000) return false;
                if (wt == 0) varint(b, p, end);
                else if (wt == 2) {
                    long l = varint(b, p, end);
                    if (l < 0 || l > end - p[0]) return false;
                    p[0] += (int) l;
                } else if (wt == 5) p[0] += 4;
                else if (wt == 1) p[0] += 8;
                else return false;
                fields++;
            }
        } catch (Exception e) { return false; }
        return fields >= 2 && p[0] == end;
    }

    static String hex(byte[] b, int off, int len) {
        StringBuilder s = new StringBuilder();
        for (int i = off; i < off + len; i++) s.append(String.format("%02x", b[i]));
        return s.toString();
    }
}
