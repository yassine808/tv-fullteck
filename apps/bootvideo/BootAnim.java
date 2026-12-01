import javax.imageio.ImageIO;
import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.MultipleGradientPaint;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Random;

/**
 * Renders the TV's start-up film as PNG frames (1280x720, 30 fps, 8 s); make.ps1 encodes them.
 * Same light, colours and type as the home (copper light, navy ground, Manrope), so the film
 * ends on a frame that looks like the home's background and the hand-over is seamless.
 *
 *   0.0 - 0.5 s  black
 *   0.3 - 1.8 s  the light opens: a slit of copper light from the top widens into a soft cone
 *   0.8 - 3.3 s  motes rise from below and are drawn into a slowly turning ring of light
 *   2.9 - 3.7 s  the ring collapses into the centre: a flash and a long horizontal streak
 *   3.4 - 6.4 s  "Bienvenue" opens out of the flash, a hairline grows under it, then it fades
 *   5.0 - 8.0 s  everything settles into the home: the cone slides to the upper left, the ground
 *                turns to the home's navy, the motes float in a band at mid height
 * The TV's boot player holds the last frame until the home appears.
 *
 * Usage: java BootAnim.java <outDir> [fontFile]
 */
public class BootAnim {

    static final int W = 1280, H = 720, FPS = 30;
    static final double T = 8.0;
    static final int N = 170;
    static final int LW = 320, LH = 180;   // soft-layer resolution

    public static void main(String[] a) throws Exception {
        File out = new File(a.length > 0 ? a[0] : "frames");
        out.mkdirs();
        Font font = null;
        File ff = new File(a.length > 1 ? a[1] : "apps/launcher/assets/fonts/Manrope.ttf");
        if (ff.exists()) {
            try {
                font = Font.createFont(Font.TRUETYPE_FONT, ff).deriveFont(Font.PLAIN, 64f);
            } catch (Exception ignored) {
            }
        }
        if (font == null) {
            font = new Font("Segoe UI Light", Font.PLAIN, 62);
        }

        Random r = new Random(11);
        double[] ox = new double[N], oy = new double[N], ang = new double[N], rad = new double[N], born = new double[N],
                size = new double[N], bx = new double[N], by = new double[N], tw = new double[N];
        for (int i = 0; i < N; i++) {
            ox[i] = r.nextDouble() * W;
            oy[i] = H + 20 + r.nextDouble() * 220;
            ang[i] = r.nextDouble() * Math.PI * 2;
            rad[i] = 120 + r.nextGaussian() * 12;
            born[i] = .7 + r.nextDouble() * 1.2;
            size[i] = 1.4 + Math.pow(r.nextDouble(), 3) * 6;
            // the home's band of motes: a long thin cloud right of centre, a little below mid height
            bx[i] = W * (.1 + r.nextDouble() * .9);
            by[i] = H * (.62 + r.nextGaussian() * .035);
            tw[i] = r.nextDouble() * Math.PI * 2;
        }
        BufferedImage spark = sprite(48);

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

            double cx = W / 2.0, cy = H * .45;
            double settle = ease((t - 5.0) / 3.0);   // 0 -> 1: into the home's look

            // 1. ground: black, then the home's navy (top warm grey, bottom deep blue)
            double ground = ease((t - .3) / 1.6);
            int top = mixI(0x000000, mixI(0x0B0A0E, 0x1A181D, settle), ground);
            int mid = mixI(0x000000, mixI(0x07080D, 0x121319, settle), ground);
            int bot = mixI(0x000000, mixI(0x05070E, 0x0D101B, settle), ground);
            g.setPaint(new java.awt.LinearGradientPaint(0, 0, 0, H, new float[]{0f, .5f, 1f},
                    new Color[]{new Color(top), new Color(mid), new Color(bot)}));
            g.fillRect(0, 0, W, H);

            // 2. the light: a soft cone from above the top edge, centred, then sliding to the home's 17 %
            double open = ease((t - .3) / 1.5);
            if (open > 0) {
                BufferedImage low = new BufferedImage(LW, LH, BufferedImage.TYPE_INT_ARGB);
                Graphics2D lg = low.createGraphics();
                lg.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                double sx = LW * (.5 + (.17 - .5) * settle), sy = -LH * .1;
                double spread = .05 + .5 * open;          // half-width of the cone at the bottom, in widths
                double reach = LH * (.7 + .5 * open);
                int rays = 9;
                for (int k = 0; k < rays; k++) {
                    double u = (k / (double) (rays - 1)) * 2 - 1;   // -1 .. 1 across the cone
                    double a0 = Math.atan2(reach, u * spread * LW);
                    double w = .07 + .05 * Math.cos(k * 1.7 + t * .6);
                    double al = (.10 + .08 * Math.cos(u * 1.6)) * open * (1 - .35 * settle);
                    java.awt.geom.GeneralPath p = new java.awt.geom.GeneralPath();
                    p.moveTo(sx, sy);
                    p.lineTo(sx + Math.cos(a0 - w) * reach * 1.4, sy + Math.sin(a0 - w) * reach * 1.4);
                    p.lineTo(sx + Math.cos(a0 + w) * reach * 1.4, sy + Math.sin(a0 + w) * reach * 1.4);
                    p.closePath();
                    lg.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) Math.min(1, al)));
                    lg.setPaint(new java.awt.GradientPaint((float) sx, (float) sy, new Color(0xF2C8B2),
                            (float) sx, (float) (sy + reach), new Color(0x2A1E1A, true)));
                    lg.fill(p);
                }
                // the mouth of the light
                lg.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) (.85 * open)));
                lg.setPaint(new RadialGradientPaint(new Point2D.Double(sx, sy + LH * .04), (float) (LW * .14),
                        new float[]{0f, .4f, 1f}, new Color[]{new Color(255, 232, 218, 200), new Color(240, 180, 150, 60), new Color(0, 0, 0, 0)}));
                lg.fillRect(0, 0, LW, LH);
                lg.dispose();
                g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 1f));
                g.drawImage(blurUp(low), 0, 0, W, H, null);
            }

            // 3. motes: rise, orbit the centre as a ring, collapse into it; later float in the home's band
            double collapse = ease((t - 2.9) / .55);
            double ringA = t * .9;
            for (int i = 0; i < N; i++) {
                double age = t - born[i];
                if (age <= 0) continue;
                double gather = ease(age / 1.6);                    // from below into the ring
                double ra = ang[i] + ringA * (1 + .15 * Math.sin(i));
                double rr = rad[i] * (1 - collapse) * (1 + .04 * Math.sin(t * 3 + i));
                double rx = cx + Math.cos(ra) * rr, ry = cy + Math.sin(ra) * rr * .92;
                double x = ox[i] + (rx - ox[i]) * gather, y = oy[i] + (ry - oy[i]) * gather;
                double al = Math.min(1, age * 2) * (1 - ease((t - 3.2) / .4));
                // after the flash the motes reappear in the home's band, drifting
                double band = ease((t - 4.6) / 2.4);
                if (band > 0) {
                    double drift = Math.sin(t * .4 + tw[i]) * 8;
                    x = bx[i] + drift;
                    y = by[i] + Math.cos(t * .3 + tw[i]) * 4;
                    al = band * (.35 + .4 * (.5 + .5 * Math.sin(t * 1.3 + tw[i])));
                }
                if (al <= .01) continue;
                double s = size[i] * (band > 0 ? 2.2 : 3);
                g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) Math.min(1, al)));
                g.drawImage(spark, (int) (x - s), (int) (y - s), (int) (s * 2), (int) (s * 2), null);
            }

            // 4. the ring's glow, then the flash and its streak
            double ringGlow = ease((t - 1.2) / 1.4) * (1 - collapse);
            if (ringGlow > 0) {
                float rr = (float) (150 * (1 - collapse) + 30);
                g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) (.35 * ringGlow)));
                g.setPaint(new RadialGradientPaint(new Point2D.Double(cx, cy), rr * 1.5f,
                        new float[]{0f, .55f, .66f, .8f, 1f},
                        new Color[]{new Color(0, 0, 0, 0), new Color(0, 0, 0, 0), new Color(255, 200, 170, 160), new Color(0, 0, 0, 0), new Color(0, 0, 0, 0)},
                        MultipleGradientPaint.CycleMethod.NO_CYCLE));
                g.fillRect((int) (cx - rr * 1.5), (int) (cy - rr * 1.5), (int) (rr * 3), (int) (rr * 3));
            }
            double flash = Math.max(0, 1 - Math.abs(t - 3.45) / .45);
            flash = flash * flash * (3 - 2 * flash);
            double after = ease((t - 3.4) / .4) * (1 - ease((t - 4.4) / 1.6));
            double glow = Math.max(flash, .35 * after);
            if (glow > .005) {
                float gr = (float) (60 + 260 * glow);
                g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) Math.min(1, glow)));
                g.setPaint(new RadialGradientPaint(new Point2D.Double(cx, cy), gr,
                        new float[]{0f, .08f, .3f, 1f},
                        new Color[]{new Color(255, 250, 244, 255), new Color(255, 220, 196, 210), new Color(230, 150, 110, 60), new Color(0, 0, 0, 0)}));
                g.fillRect((int) (cx - gr), (int) (cy - gr), (int) (gr * 2), (int) (gr * 2));
                // anamorphic streak
                AffineTransform keep = g.getTransform();
                g.translate(cx, cy);
                g.scale(1, .025);
                float sr = (float) (W * .55 * (.4 + .6 * glow));
                g.setPaint(new RadialGradientPaint(new Point2D.Double(0, 0), sr,
                        new float[]{0f, .3f, 1f}, new Color[]{new Color(255, 236, 222, 230), new Color(240, 170, 130, 90), new Color(0, 0, 0, 0)}));
                g.fillRect((int) -sr, (int) -sr, (int) (sr * 2), (int) (sr * 2));
                g.setTransform(keep);
            }

            // 5. the word, out of the flash; a hairline grows under it
            double word = ease((t - 3.45) / 1.3) * (1 - ease((t - 5.6) / .9));
            if (word > 0) {
                String s = "Bienvenue";
                float tracking = (float) (30 * (1 - ease((t - 3.45) / 1.6)) + 8);
                g.setFont(font);
                FontMetrics fm = g.getFontMetrics();
                double width = 0;
                for (char ch : s.toCharArray()) width += fm.charWidth(ch) + tracking;
                width -= tracking;
                double x = cx - width / 2, y = cy + fm.getAscent() * .36;
                g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) word));
                g.setColor(new Color(0xF8F1EB));
                for (char ch : s.toCharArray()) {
                    g.drawString(String.valueOf(ch), (float) x, (float) y);
                    x += fm.charWidth(ch) + tracking;
                }
                double line = ease((t - 3.9) / 1.2);
                float lw = (float) (width * .55 * line);
                g.setPaint(new java.awt.LinearGradientPaint((float) (cx - lw), 0, (float) (cx + lw + 1), 0, new float[]{0f, .5f, 1f},
                        new Color[]{new Color(242, 198, 106, 0), new Color(242, 198, 106, 220), new Color(242, 198, 106, 0)}));
                g.fillRect((int) (cx - lw), (int) (y + 34), (int) (lw * 2) + 1, 2);
            }

            // 6. vignette, lighter as the home's look settles in
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 1f));
            g.setPaint(new RadialGradientPaint(new Point2D.Double(cx, H * .5), W * .8f,
                    new float[]{0f, .6f, 1f},
                    new Color[]{new Color(0, 0, 0, 0), new Color(0, 0, 0, 0), new Color(0, 0, 0, (int) (150 - 90 * settle))}));
            g.fillRect(0, 0, W, H);
            g.dispose();
            ImageIO.write(img, "png", new File(out, String.format("f%04d.png", f)));
        }
        System.out.println("frames: " + frames + " -> " + out.getAbsolutePath());
    }

    /** Two bilinear upscales: pure soft light with no edge. */
    static BufferedImage blurUp(BufferedImage low) {
        BufferedImage mid = new BufferedImage(LW * 2, LH * 2, BufferedImage.TYPE_INT_ARGB);
        Graphics2D mg = mid.createGraphics();
        mg.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        BufferedImage tiny = new BufferedImage(LW / 4, LH / 4, BufferedImage.TYPE_INT_ARGB);
        Graphics2D tg = tiny.createGraphics();
        tg.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        tg.drawImage(low, 0, 0, LW / 4, LH / 4, null);
        tg.dispose();
        mg.drawImage(tiny, 0, 0, LW * 2, LH * 2, null);
        mg.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, .55f));
        mg.drawImage(low, 0, 0, LW * 2, LH * 2, null);
        mg.dispose();
        return mid;
    }

    static BufferedImage sprite(int s) {
        BufferedImage b = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = b.createGraphics();
        g.setPaint(new RadialGradientPaint(new Point2D.Double(s / 2.0, s / 2.0), s / 2f,
                new float[]{0f, .2f, .55f, 1f},
                new Color[]{new Color(255, 246, 238, 255), new Color(255, 214, 190, 190),
                        new Color(240, 162, 122, 50), new Color(0, 0, 0, 0)}));
        g.fillRect(0, 0, s, s);
        g.dispose();
        return b;
    }

    static double ease(double x) {
        x = Math.max(0, Math.min(1, x));
        return x * x * (3 - 2 * x);
    }

    static int mixI(int a, int b, double t) {
        int r = (int) (((a >> 16) & 255) + (((b >> 16) & 255) - ((a >> 16) & 255)) * t);
        int g = (int) (((a >> 8) & 255) + (((b >> 8) & 255) - ((a >> 8) & 255)) * t);
        int bl = (int) ((a & 255) + ((b & 255) - (a & 255)) * t);
        return (r << 16) | (g << 8) | bl;
    }
}
