import javax.imageio.ImageIO;
import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.MultipleGradientPaint;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.GeneralPath;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Random;

/**
 * Renders the TV's start-up animation as PNG frames (1280x720, 30 fps); make.ps1 encodes them.
 *
 *   0.0 - 1.2 s  deep navy field fades up from black
 *   0.2 - 1.8 s  a point of light blooms in the centre
 *   0.7 - 4.5 s  sparks leave the light and drift outward; two light ribbons sweep in
 *   2.4 - 4.2 s  "Bienvenue" settles in, tracking closing from wide to normal
 *   4.8 - 7.0 s  everything calms to a frame that matches the home screen's background;
 *                the TV's boot player holds this last frame until the home appears
 *
 * Usage: java BootAnim.java <outDir>
 */
public class BootAnim {

    static final int W = 1280, H = 720, FPS = 30;
    static final double T = 7.0;
    static final int N = 140;
    static final int LW = 160, LH = 90;   // soft-layer resolution

    public static void main(String[] a) throws Exception {
        File out = new File(a.length > 0 ? a[0] : "frames");
        out.mkdirs();
        Random r = new Random(42);
        double[] ang = new double[N], spd = new double[N], born = new double[N], size = new double[N], curl = new double[N];
        for (int i = 0; i < N; i++) {
            ang[i] = r.nextDouble() * Math.PI * 2;
            spd[i] = 40 + r.nextDouble() * 150;
            born[i] = .7 + r.nextDouble() * 2.6;
            size[i] = 1.2 + Math.pow(r.nextDouble(), 3) * 7;
            curl[i] = (r.nextDouble() - .5) * .9;
        }
        BufferedImage spark = sprite(48);
        Font font = new Font("Segoe UI Light", Font.PLAIN, 60);
        if (!font.getFamily().toLowerCase().contains("segoe")) {
            font = new Font(Font.SANS_SERIF, Font.PLAIN, 58);
        }
        int frames = (int) Math.round(T * FPS);
        for (int f = 0; f < frames; f++) {
            double t = f / (double) FPS;
            BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = img.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);

            double cx = W / 2.0, cy = H * .44;
            double calm = ease((t - 4.8) / 2.0);   // 0 -> 1 over the last two seconds

            // 1. field
            double field = ease(t / 1.2);
            g.setPaint(new RadialGradientPaint(new Point2D.Double(cx, H * .55), W * .85f,
                    new float[]{0f, .55f, 1f},
                    new Color[]{mix(0x000000, 0x0E1A3A, field), mix(0x000000, 0x08102A, field), mix(0x000000, 0x04060E, field)}));
            g.fillRect(0, 0, W, H);

            // 2. ribbons: painted at 160x90 and stretched (two bilinear steps), so they are pure soft
            //    light with no edge; they fade in and drift, and extend past both screen edges
            double rib = ease((t - 0.9) / 2.4);
            if (rib > 0) {
                BufferedImage low = new BufferedImage(LW, LH, BufferedImage.TYPE_INT_ARGB);
                Graphics2D lg = low.createGraphics();
                lg.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                for (int k = 0; k < 2; k++) {
                    double base = LH * (k == 0 ? .74 : .80);
                    double amp = LH * (k == 0 ? .055 : .04);
                    double thick = LH * (k == 0 ? .09 : .06);
                    double drift = t * (k == 0 ? .35 : -.28);
                    GeneralPath p = new GeneralPath();
                    int steps = 48;
                    for (int i = 0; i <= steps; i++) {
                        double x = -LW * .25 + LW * 1.5 * i / steps;
                        double y = base + amp * Math.sin(x / LW * 5.2 + drift + k * 1.7)
                                + amp * .45 * Math.sin(x / LW * 11 - drift * .7);
                        if (i == 0) p.moveTo(x, y); else p.lineTo(x, y);
                    }
                    for (int i = steps; i >= 0; i--) {
                        double x = -LW * .25 + LW * 1.5 * i / steps;
                        double y = base + thick * (.6 + .4 * Math.sin(x / LW * 3.1 + drift * .5 + k))
                                + amp * Math.sin(x / LW * 4.4 + drift * .8 + k * 2.3);
                        p.lineTo(x, y);
                    }
                    p.closePath();
                    float al = (float) (rib * (k == 0 ? .5 : .36) * (1 - .3 * calm));
                    lg.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, al));
                    lg.setPaint(new GradientPaint(0, (float) (base - amp), new Color(0xB4CCFF),
                            0, (float) (base + thick + amp), new Color(0x0B1430)));
                    lg.fill(p);
                }
                lg.dispose();
                BufferedImage mid = new BufferedImage(LW * 4, LH * 4, BufferedImage.TYPE_INT_ARGB);
                Graphics2D mg = mid.createGraphics();
                mg.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                mg.drawImage(low, 0, 0, LW * 4, LH * 4, null);
                mg.dispose();
                g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 1f));
                g.drawImage(mid, 0, 0, W, H, null);
            }

            // 3. the light
            double bloom = ease((t - .2) / 1.6);
            double glowR = 18 + 300 * bloom * (1 - .25 * calm);
            double core = bloom * (1 - .55 * calm);
            if (bloom > 0) {
                g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) Math.min(1, core)));
                g.setPaint(new RadialGradientPaint(new Point2D.Double(cx, cy), (float) glowR,
                        new float[]{0f, .06f, .25f, 1f},
                        new Color[]{new Color(255, 255, 255, 255), new Color(205, 226, 255, 220),
                                new Color(90, 130, 220, 70), new Color(20, 40, 100, 0)},
                        MultipleGradientPaint.CycleMethod.NO_CYCLE));
                g.fillRect((int) (cx - glowR), (int) (cy - glowR), (int) (glowR * 2), (int) (glowR * 2));
                // a breathing halo ring
                double ring = 60 + 40 * bloom + 6 * Math.sin(t * 2.2);
                g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) (.18 * core)));
                g.setPaint(new RadialGradientPaint(new Point2D.Double(cx, cy), (float) (ring * 1.6),
                        new float[]{0f, .55f, .62f, .7f, 1f},
                        new Color[]{new Color(0, 0, 0, 0), new Color(0, 0, 0, 0), new Color(200, 220, 255, 200),
                                new Color(0, 0, 0, 0), new Color(0, 0, 0, 0)},
                        MultipleGradientPaint.CycleMethod.NO_CYCLE));
                g.fillRect((int) (cx - ring * 1.6), (int) (cy - ring * 1.6), (int) (ring * 3.2), (int) (ring * 3.2));
            }

            // 4. sparks
            for (int i = 0; i < N; i++) {
                double age = t - born[i];
                if (age <= 0) continue;
                double life = 3.4;
                double u = age / life;
                if (u >= 1) continue;
                double d = spd[i] * age * (1 - .35 * u);
                double an = ang[i] + curl[i] * age;
                double x = cx + Math.cos(an) * d, y = cy + Math.sin(an) * d * .72 - 12 * age;
                double al = Math.sin(Math.PI * Math.min(1, u * 1.3)) * (1 - calm * .6);
                if (al <= .01) continue;
                double s = size[i] * 3;
                g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) Math.min(1, al)));
                g.drawImage(spark, (int) (x - s), (int) (y - s), (int) (s * 2), (int) (s * 2), null);
            }

            // 5. the word
            double word = ease((t - 2.4) / 1.8);
            if (word > 0) {
                String s = "Bienvenue";
                float tracking = (float) (26 * (1 - word) + 6);
                g.setFont(font);
                FontMetrics fm = g.getFontMetrics();
                double width = 0;
                for (char ch : s.toCharArray()) width += fm.charWidth(ch) + tracking;
                width -= tracking;
                double x = cx - width / 2, y = cy + 150 + 10 * (1 - word);
                g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) (word * (1 - .35 * calm))));
                g.setColor(new Color(0xEEF2FA));
                for (char ch : s.toCharArray()) {
                    g.drawString(String.valueOf(ch), (float) x, (float) y);
                    x += fm.charWidth(ch) + tracking;
                }
            }

            // 6. vignette
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 1f));
            g.setPaint(new RadialGradientPaint(new Point2D.Double(cx, H * .5), W * .8f,
                    new float[]{0f, .6f, 1f},
                    new Color[]{new Color(0, 0, 0, 0), new Color(0, 0, 0, 0), new Color(0, 0, 0, 150)}));
            g.fillRect(0, 0, W, H);
            g.dispose();
            ImageIO.write(img, "png", new File(out, String.format("f%04d.png", f)));
        }
        System.out.println("frames: " + frames + " -> " + out.getAbsolutePath());
    }

    static BufferedImage sprite(int s) {
        BufferedImage b = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = b.createGraphics();
        g.setPaint(new RadialGradientPaint(new Point2D.Double(s / 2.0, s / 2.0), s / 2f,
                new float[]{0f, .2f, .55f, 1f},
                new Color[]{new Color(255, 255, 255, 255), new Color(210, 228, 255, 190),
                        new Color(140, 175, 255, 50), new Color(0, 0, 0, 0)}));
        g.fillRect(0, 0, s, s);
        g.dispose();
        return b;
    }

    static double ease(double x) {
        x = Math.max(0, Math.min(1, x));
        return x * x * (3 - 2 * x);
    }

    static Color mix(int a, int b, double t) {
        int r = (int) (((a >> 16) & 255) + (((b >> 16) & 255) - ((a >> 16) & 255)) * t);
        int g = (int) (((a >> 8) & 255) + (((b >> 8) & 255) - ((a >> 8) & 255)) * t);
        int bl = (int) ((a & 255) + ((b & 255) - (a & 255)) * t);
        return new Color(r, g, bl);
    }
}
