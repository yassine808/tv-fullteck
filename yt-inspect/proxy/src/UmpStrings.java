import java.nio.file.*;
import java.nio.charset.StandardCharsets;

/** Dumps every printable ASCII run (len >= 6) inside each UMP part. */
public class UmpStrings {
    public static void main(String[] a) throws Exception {
        byte[] d = Files.readAllBytes(Paths.get(a[0]));
        int off = Integer.parseInt(a[1]);
        int bodyLen = d.length - off;
        byte[] body = new byte[bodyLen];
        System.arraycopy(d, off, body, 0, bodyLen);
        int[] p = {0};
        int idx = 0;
        while (p[0] < body.length) {
            long type, size;
            try {
                type = Mitm.umpVarint(body, p);
                size = Mitm.umpVarint(body, p);
            } catch (RuntimeException e) {
                System.out.println("parse end at " + p[0] + ": " + e.getMessage());
                break;
            }
            if (size < 0 || size > body.length - p[0]) {
                System.out.println("bad part size " + size + " at " + p[0]);
                break;
            }
            int pay = p[0];
            StringBuilder sb = new StringBuilder();
            int i = pay, end = pay + (int) size;
            while (i < end) {
                if (body[i] >= 0x20 && body[i] < 0x7f) {
                    int s = i;
                    while (i < end && body[i] >= 0x20 && body[i] < 0x7f) i++;
                    if (i - s >= 6) sb.append(new String(body, s, i - s, StandardCharsets.ISO_8859_1)).append(' ');
                } else i++;
            }
            System.out.println(idx + " t=" + type + " size=" + size + " :: " + sb);
            p[0] = end;
            idx++;
        }
        System.out.println("--- parts=" + idx + " end=" + p[0] + "/" + body.length);
    }
}
