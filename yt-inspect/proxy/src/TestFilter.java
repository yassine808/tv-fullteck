import java.nio.file.*;

public class TestFilter {
    public static void main(String[] a) throws Exception {
        byte[] d = Files.readAllBytes(Paths.get(a[0]));
        int off = Integer.parseInt(a[1]);
        if (off < 0 || off > d.length) { System.out.println("offset out of range: " + off); return; }
        byte[] body = new byte[d.length - off];
        System.arraycopy(d, off, body, 0, body.length);
        byte[] out = Mitm.filterUmp(body, null, false);
        if (out == null) {
            System.out.println("filter returned null (no ad / parse fail)");
            return;
        }
        System.out.println("in=" + body.length + " out=" + out.length + " saved=" + (body.length - out.length));
        Files.write(Paths.get(a[2]), out);
    }
}
