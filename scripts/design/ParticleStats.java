import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Measures the particles (bokeh motes) of a background image so a capture can be matched to a reference.
 *   java scripts/design/ParticleStats.java <image> [<image> ...]
 * Each image is scaled to 960x540. A mote is a connected group of pixels clearly brighter than the image
 * blurred around it. Reports, per image: count, size histogram (equivalent diameter at 1920 wide), the band
 * (median y and spread of motes per eighth of the width), share of motes per third, and the mean mote colour.
 * Capture the home background alone with: adb shell setprop debug.tvhome.flags 16 (then 0).
 */
public class ParticleStats {
    static final int W = 960, H = 540;

    public static void main(String[] a) throws Exception {
        for (String f : a) {
            report(f, ImageIO.read(new File(f)));
        }
    }

    static void report(String name, BufferedImage src) {
        BufferedImage b = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = b.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(src, 0, 0, W, H, null);
        g.dispose();
        float[][] l = new float[H][W];
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                int c = b.getRGB(x, y);
                l[y][x] = .2126f * ((c >> 16) & 255) + .7152f * ((c >> 8) & 255) + .0722f * (c & 255);
            }
        }
        float[][] s = l;
        for (int p = 0; p < 3; p++) {
            s = box(s, 8);
        }
        boolean[][] m = new boolean[H][W];
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                m[y][x] = l[y][x] > s[y][x] + 7;
            }
        }
        // connected components
        boolean[][] seen = new boolean[H][W];
        List<float[]> motes = new ArrayList<>();   // x, y, area, peak, r, g, b
        int[] stack = new int[W * H];
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                if (!m[y][x] || seen[y][x]) {
                    continue;
                }
                int sp = 0;
                stack[sp++] = y * W + x;
                seen[y][x] = true;
                float sx = 0, sy = 0, n = 0, peak = 0, rr = 0, gg = 0, bb = 0;
                while (sp > 0) {
                    int q = stack[--sp];
                    int qx = q % W, qy = q / W;
                    sx += qx;
                    sy += qy;
                    n++;
                    peak = Math.max(peak, l[qy][qx] - s[qy][qx]);
                    int c = b.getRGB(qx, qy);
                    rr += (c >> 16) & 255;
                    gg += (c >> 8) & 255;
                    bb += c & 255;
                    for (int d = 0; d < 4; d++) {
                        int nx = qx + (d == 0 ? 1 : d == 1 ? -1 : 0), ny = qy + (d == 2 ? 1 : d == 3 ? -1 : 0);
                        if (nx >= 0 && ny >= 0 && nx < W && ny < H && m[ny][nx] && !seen[ny][nx]) {
                            seen[ny][nx] = true;
                            stack[sp++] = ny * W + nx;
                        }
                    }
                }
                if (n >= 2 && n < 2000) {
                    motes.add(new float[]{sx / n, sy / n, n, peak, rr / n, gg / n, bb / n});
                }
            }
        }
        System.out.println("== " + name + "   motes: " + motes.size());
        int[] hist = new int[6];
        String[] lab = {"<4px", "4-8", "8-12", "12-18", "18-28", ">28"};
        float sr = 0, sg = 0, sb = 0, speak = 0;
        for (float[] t : motes) {
            float d = 2f * (float) Math.sqrt(t[2] / Math.PI) * 2f;   // diameter at 1920 wide
            hist[d < 4 ? 0 : d < 8 ? 1 : d < 12 ? 2 : d < 18 ? 3 : d < 28 ? 4 : 5]++;
            sr += t[4];
            sg += t[5];
            sb += t[6];
            speak += t[3];
        }
        StringBuilder hs = new StringBuilder("  size (diam @1920): ");
        for (int i = 0; i < 6; i++) {
            hs.append(lab[i]).append('=').append(hist[i]).append("  ");
        }
        System.out.println(hs);
        int k = Math.max(1, motes.size());
        System.out.printf("  mean colour %.0f %.0f %.0f   mean contrast %.1f%n", sr / k, sg / k, sb / k, speak / k);
        StringBuilder band = new StringBuilder("  band per eighth (n, median y, p10-p90 y as fraction of height):\n");
        for (int e = 0; e < 8; e++) {
            List<Float> ys = new ArrayList<>();
            for (float[] t : motes) {
                if (t[0] >= e * W / 8f && t[0] < (e + 1) * W / 8f) {
                    ys.add(t[1] / H);
                }
            }
            ys.sort(null);
            if (ys.isEmpty()) {
                band.append(String.format("   %d: n=0%n", e));
            } else {
                band.append(String.format("   %d: n=%3d  y=%.2f  [%.2f-%.2f]%n", e, ys.size(), ys.get(ys.size() / 2),
                        ys.get(ys.size() / 10), ys.get(ys.size() * 9 / 10)));
            }
        }
        System.out.print(band);
    }

    static float[][] box(float[][] s, int r) {
        float[][] o = new float[H][W], t = new float[H][W];
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                float sum = 0;
                int n = 0;
                for (int d = -r; d <= r; d += 2) {
                    int xx = x + d;
                    if (xx >= 0 && xx < W) {
                        sum += s[y][xx];
                        n++;
                    }
                }
                t[y][x] = sum / n;
            }
        }
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                float sum = 0;
                int n = 0;
                for (int d = -r; d <= r; d += 2) {
                    int yy = y + d;
                    if (yy >= 0 && yy < H) {
                        sum += t[yy][x];
                        n++;
                    }
                }
                o[y][x] = sum / n;
            }
        }
        return o;
    }
}
