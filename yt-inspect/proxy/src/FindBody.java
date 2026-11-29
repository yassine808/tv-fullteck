import java.nio.file.*;

/** Prints byte offsets of a marker and optional UMP part dump at an offset. */
public class FindBody {
    public static void main(String[] a) throws Exception {
        byte[] d = Files.readAllBytes(Paths.get(a[0]));
        byte[] m = a[1].getBytes("ISO-8859-1");
        System.out.println("len=" + d.length + " marker=" + a[1]);
        outer:
        for (int i = 0; i + m.length <= d.length; i++) {
            for (int k = 0; k < m.length; k++) if (d[i + k] != m[k]) continue outer;
            System.out.println("at " + i);
        }
    }
}
