import java.nio.file.*;
import java.nio.charset.StandardCharsets;

/** Applies Mitm.stripAds to a dumped response body and reports what changed. */
public class TestStrip {
    public static void main(String[] a) throws Exception {
        byte[] all = Files.readAllBytes(Paths.get(a[0]));
        String s = new String(all, StandardCharsets.ISO_8859_1);
        int i = s.lastIndexOf("\n\nBODY\n");
        if (i < 0) { System.out.println("no BODY"); return; }
        i += 7;
        byte[] body = new byte[all.length - i];
        System.arraycopy(all, i, body, 0, body.length);
        String before = new String(body, StandardCharsets.UTF_8);
        String after = Mitm.stripAds(before);
        System.out.println("before=" + before.length() + " after=" + after.length()
                + " removed=" + (before.length() - after.length()));
        int p = 0;
        int min = Math.min(before.length(), after.length());
        while (p < min && before.charAt(p) == after.charAt(p)) p++;
        int q = 0;
        while (q < min - p && before.charAt(before.length() - 1 - q) == after.charAt(after.length() - 1 - q)) q++;
        int rs = p, re = before.length() - q;
        System.out.println("removed range [" + rs + "," + re + ") len=" + (re - rs));
        String cut = before.substring(rs, Math.min(re, rs + 1200));
        System.out.println("--- cut head:");
        System.out.println(cut);
        System.out.println("--- cut tail:");
        System.out.println(before.substring(Math.max(rs, re - 400), re));
    }
}
