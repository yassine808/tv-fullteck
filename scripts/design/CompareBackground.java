import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * Compares a background capture with a reference image.
 *   java scripts/design/CompareBackground.java <reference> <capture> <out.png>
 *   Capture the background alone with: adb shell setprop debug.tvhome.flags 16 (then 0 to restore).
 * Both are scaled to 960x540. For each cell of a 16x9 grid it reports:
 *   L  - mean luminance of the image blurred to 32x18 (the smooth light: rays, glow, haze, ground)
 *   D  - "detail": share of pixels clearly brighter than their blurred surroundings (the motes)
 * and prints the grids for reference, capture and the difference, plus mean colour per third.
 * out.png: reference | capture | luminance-difference heat map.
 */
public class CompareBackground {
    static final int W = 960, H = 540, GX = 16, GY = 9;

    public static void main(String[] a) throws Exception {
        BufferedImage ref = scale(ImageIO.read(new File(a[0])));
        BufferedImage cap = scale(ImageIO.read(new File(a[1])));
        float[][] lr = lum(ref), lc = lum(cap);
        float[][] sr = smooth(lr), sc = smooth(lc);
        System.out.println("smooth luminance L (0-255), reference / capture / capture-reference:");
        float err = 0;
        StringBuilder r1 = new StringBuilder(), r2 = new StringBuilder(), r3 = new StringBuilder();
        float[][] gr = grid(sr), gc = grid(sc), dr = detail(lr, sr), dc = detail(lc, sc);
        for (int y = 0; y < GY; y++) {
            for (int x = 0; x < GX; x++) {
                r1.append(String.format("%4.0f", gr[y][x]));
                r2.append(String.format("%4.0f", gc[y][x]));
                float d = gc[y][x] - gr[y][x];
                r3.append(String.format("%+4.0f", d));
                err += Math.abs(d);
            }
            r1.append('\n');
            r2.append('\n');
            r3.append('\n');
        }
        System.out.println("REF\n" + r1 + "CAP\n" + r2 + "DIFF\n" + r3);
        System.out.printf("mean |dL| = %.2f%n", err / (GX * GY));
        System.out.println("detail D (%% of pixels > blur+18), reference / capture:");
        StringBuilder d1 = new StringBuilder(), d2 = new StringBuilder();
        for (int y = 0; y < GY; y++) {
            for (int x = 0; x < GX; x++) {
                d1.append(String.format("%4.1f", dr[y][x]));
                d2.append(String.format("%4.1f", dc[y][x]));
            }
            d1.append('\n');
            d2.append('\n');
        }
        System.out.println("REF\n" + d1 + "CAP\n" + d2);
        colour("reference", ref);
        colour("capture  ", cap);
        BufferedImage out = new BufferedImage(W * 3, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.drawImage(ref, 0, 0, null);
        g.drawImage(cap, W, 0, null);
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                float d = sc[y][x] - sr[y][x];
                int v = (int) Math.min(255, Math.abs(d) * 4);
                out.setRGB(2 * W + x, y, d > 0 ? (v << 16) : v);   // red = capture brighter, blue = darker
            }
        }
        g.dispose();
        ImageIO.write(out, "png", new File(a[2]));
    }

    static BufferedImage scale(BufferedImage s) {
        BufferedImage b = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = b.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(s, 0, 0, W, H, null);
        g.dispose();
        return b;
    }

    static float[][] lum(BufferedImage b) {
        float[][] l = new float[H][W];
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                int c = b.getRGB(x, y);
                l[y][x] = .2126f * ((c >> 16) & 255) + .7152f * ((c >> 8) & 255) + .0722f * (c & 255);
            }
        }
        return l;
    }

    /** Box blur, radius 24 px at 960 wide (separable, 3 passes ~ Gaussian). */
    static float[][] smooth(float[][] l) {
        float[][] a = l;
        for (int pass = 0; pass < 3; pass++) {
            a = boxH(a, 12);
            a = boxV(a, 12);
        }
        return a;
    }

    static float[][] boxH(float[][] s, int r) {
        float[][] o = new float[H][W];
        for (int y = 0; y < H; y++) {
            float sum = 0;
            int n = 0;
            for (int x = -r; x < W + r; x++) {
                if (x + r < W) { sum += s[y][Math.max(0, x + r)]; n++; }
                if (x - r - 1 >= 0) { sum -= s[y][x - r - 1]; n--; }
                if (x >= 0 && x < W) o[y][x] = sum / Math.max(1, n);
            }
        }
        return o;
    }

    static float[][] boxV(float[][] s, int r) {
        float[][] o = new float[H][W];
        for (int x = 0; x < W; x++) {
            float sum = 0;
            int n = 0;
            for (int y = -r; y < H + r; y++) {
                if (y + r < H) { sum += s[Math.max(0, y + r)][x]; n++; }
                if (y - r - 1 >= 0) { sum -= s[y - r - 1][x]; n--; }
                if (y >= 0 && y < H) o[y][x] = sum / Math.max(1, n);
            }
        }
        return o;
    }

    static float[][] grid(float[][] l) {
        float[][] g = new float[GY][GX];
        int cw = W / GX, ch = H / GY;
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                g[Math.min(GY - 1, y / ch)][Math.min(GX - 1, x / cw)] += l[y][x] / (cw * ch);
            }
        }
        return g;
    }

    static float[][] detail(float[][] l, float[][] s) {
        float[][] g = new float[GY][GX];
        int cw = W / GX, ch = H / GY;
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                if (l[y][x] > s[y][x] + 18) {
                    g[Math.min(GY - 1, y / ch)][Math.min(GX - 1, x / cw)] += 100f / (cw * ch);
                }
            }
        }
        return g;
    }

    static void colour(String name, BufferedImage b) {
        for (int t = 0; t < 3; t++) {
            long r = 0, gg = 0, bl = 0, n = 0;
            for (int y = 0; y < H; y++) {
                for (int x = t * W / 3; x < (t + 1) * W / 3; x++) {
                    int c = b.getRGB(x, y);
                    r += (c >> 16) & 255;
                    gg += (c >> 8) & 255;
                    bl += c & 255;
                    n++;
                }
            }
            System.out.printf("%s third %d: mean RGB %3d %3d %3d%n", name, t + 1, r / n, gg / n, bl / n);
        }
    }
}
