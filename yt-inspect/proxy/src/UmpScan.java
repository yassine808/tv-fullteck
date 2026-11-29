import java.io.*;
import java.nio.file.*;
import java.util.*;

/** UMP (Ultra-Minimal Playback) part scanner for Cobalt/YouTube TV SABR streams. */
public class UmpScan {

    static long readVarint(byte[] d, int[] p) {
        int b0 = d[p[0]++] & 0xFF;
        int size = 0;
        for (int i = 1; i <= 5; i++) {
            if ((b0 & (128 >> (i - 1))) == 0) { size = i; break; }
        }
        if (size == 0) throw new RuntimeException("bad varint prefix 0x" + Integer.toHexString(b0));
        if (size == 1) return b0;
        if (size == 5) {
            long v = (d[p[0]] & 0xFFL) | ((d[p[0] + 1] & 0xFFL) << 8)
                    | ((d[p[0] + 2] & 0xFFL) << 16) | ((d[p[0] + 3] & 0xFFL) << 24);
            p[0] += 4;
            return v;
        }
        int shift = 8 - size;
        long mask = (1L << shift) - 1;
        long v = b0 & mask;
        for (int i = 1; i < size; i++) {
            v |= ((long) (d[p[0]++] & 0xFF)) << shift;
            shift += 8;
        }
        return v;
    }

    static String hex(byte[] d, int off, int n) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < n && off + i < d.length; i++) s.append(String.format("%02x", d[off + i]));
        return s.toString();
    }

    static String asc(byte[] d, int off, int n) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < n && off + i < d.length; i++) {
            int c = d[off + i] & 0xFF;
            s.append(c >= 32 && c < 127 ? (char) c : '.');
        }
        return s.toString();
    }

    static boolean contains(byte[] d, int off, int len, String s) {
        byte[] t = s.getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
        outer:
        for (int i = off; i <= off + len - t.length; i++) {
            for (int j = 0; j < t.length; j++) if (d[i + j] != t[j]) continue outer;
            return true;
        }
        return false;
    }

    public static void main(String[] args) throws Exception {
        byte[] d = Files.readAllBytes(Paths.get(args[0]));
        int[] p = new int[]{ Integer.parseInt(args[1]) };
        int max = args.length > 2 ? Integer.parseInt(args[2]) : 60;
        String[] ids = args.length > 3 ? Arrays.copyOfRange(args, 3, args.length) : new String[0];
        Map<Long, Integer> hist = new TreeMap<>();
        int i = 0;
        while (p[0] < d.length) {
            int at = p[0];
            long type, size;
            try {
                type = readVarint(d, p);
                size = readVarint(d, p);
            } catch (Exception e) {
                System.out.printf("STOP varint at %d: %s%n", at, e.getMessage());
                break;
            }
            if (size < 0 || size > d.length - p[0]) {
                System.out.printf("STOP part %d type=%d size=%d at=%d remain=%d%n", i, type, size, at, d.length - p[0]);
                break;
            }
            hist.merge(type, 1, Integer::sum);
            if (i < max) {
                StringBuilder hits = new StringBuilder();
                for (String id : ids) if (contains(d, p[0], (int) size, id)) hits.append(' ').append(id);
                System.out.printf("part %d type=%d size=%d at=%d hdr=%d payload=%d head=%s | %s%s%n",
                        i, type, size, at, p[0] - at, p[0], hex(d, p[0], 16), asc(d, p[0], 24), hits);
            }
            p[0] += (int) size;
            i++;
            if (i > 200000) { System.out.println("STOP part limit"); break; }
        }
        System.out.printf("--- parsed=%d end=%d total=%d remain=%d%n", i, p[0], d.length, d.length - p[0]);
        StringBuilder h = new StringBuilder();
        for (Map.Entry<Long, Integer> e : hist.entrySet()) h.append(e.getKey()).append('x').append(e.getValue()).append(' ');
        System.out.println("types: " + h);
    }
}
