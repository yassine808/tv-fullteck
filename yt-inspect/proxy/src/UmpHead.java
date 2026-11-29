import java.nio.file.*;

/** Dumps the protobuf fields of every UMP part of the given types. */
public class UmpHead {
    public static void main(String[] a) throws Exception {
        byte[] d = Files.readAllBytes(Paths.get(a[0]));
        int off = Integer.parseInt(a[1]);
        int end = a.length > 2 ? Math.min(d.length, off + Integer.parseInt(a[2])) : d.length;
        java.util.Set<Integer> want = new java.util.HashSet<>();
        if (a.length > 3) for (String s : a[3].split(",")) want.add(Integer.parseInt(s));
        else { want.add(20); want.add(42); want.add(47); }

        int p = off;
        int idx = 0;
        while (p < end) {
            int[] pp = {p};
            long type, size;
            try { type = varint(d, pp); size = varint(d, pp); }
            catch (Exception e) { System.out.println("parse end at " + p); break; }
            if (size < 0 || size > end - pp[0]) { System.out.println("bad size at " + p); break; }
            int pay = pp[0];
            if (want.contains((int) type)) {
                System.out.println("#" + idx + " type=" + type + " size=" + size + " @" + p);
                dumpFields(d, pay, pay + (int) size, "    ");
            }
            p = pay + (int) size;
            idx++;
        }
    }

    static void dumpFields(byte[] b, int off, int end, String ind) {
        int p = off;
        while (p < end) {
            int[] pp = {p};
            long tag;
            try { tag = varint(b, pp); } catch (Exception e) { return; }
            int f = (int) (tag >>> 3), wt = (int) (tag & 7);
            p = pp[0];
            if (wt == 0) {
                long v;
                try { v = varint(b, pp); } catch (Exception e) { return; }
                p = pp[0];
                System.out.println(ind + "f" + f + " = " + v);
            } else if (wt == 2) {
                long l;
                try { l = varint(b, pp); } catch (Exception e) { return; }
                p = pp[0];
                if (l < 0 || l > end - p) return;
                String s = ascii(b, p, (int) l);
                if (s != null) System.out.println(ind + "f" + f + " str[" + l + "] = \"" + s + "\"");
                else System.out.println(ind + "f" + f + " bytes[" + l + "] = " + hex(b, p, Math.min(24, (int) l)));
                p += (int) l;
            } else if (wt == 5) { p += 4; System.out.println(ind + "f" + f + " f32"); }
            else if (wt == 1) { p += 8; System.out.println(ind + "f" + f + " f64"); }
            else return;
        }
    }

    static long varint(byte[] b, int[] p) {
        long v = 0; int s = 0;
        while (p[0] < b.length) {
            int x = b[p[0]++] & 0xFF;
            v |= (long) (x & 0x7F) << s;
            if ((x & 0x80) == 0) return v;
            s += 7;
            if (s > 63) throw new RuntimeException("long varint");
        }
        throw new RuntimeException("eof");
    }

    static String ascii(byte[] b, int off, int len) {
        if (len == 0) return "";
        StringBuilder s = new StringBuilder();
        for (int i = off; i < off + len; i++) {
            int c = b[i] & 0xFF;
            if (c < 0x20 || c > 0x7E) return null;
            s.append((char) c);
        }
        return s.toString();
    }

    static String hex(byte[] b, int off, int len) {
        StringBuilder s = new StringBuilder();
        for (int i = off; i < off + len; i++) s.append(String.format("%02x", b[i]));
        return s.toString();
    }
}
