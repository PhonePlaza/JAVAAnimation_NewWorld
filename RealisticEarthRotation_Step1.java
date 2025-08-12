/*
 RealisticEarthRotation_Step1.java
 Step 1: สร้าง "โลก" ที่มีลักษณะสมจริงเล็กน้อย (procedural texture) และหมุนรอบตัวเอง
 - ใช้ Java2D (Swing) เท่านั้น ไม่ต้องพึ่งรูปภาพภายนอก
 - สร้าง texture แบบ procedural (value-noise + fbm) เพื่อวาดพื้นทะเลและทวีป
 - ใช้ shading (Lambertian + specular rim) และ atmospheric glow
 - ใช้ javax.swing.Timer สำหรับ animation (frame-rate independent)

 คำสั่งคอมไพล์และรัน:
 javac RealisticEarthRotation_Step1.java
 java RealisticEarthRotation_Step1

 ปรับแต่งค่าต่าง ๆ ที่ส่วน TOP ของโค้ด (EARTH_RADIUS_PX, ROTATION_SPEED_DEG_PER_SEC, TEXTURE_SIZE)
*/

import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.Random;

public class RealisticEarthRotation_Step1 extends JPanel {
    // ====== ปรับแต่งได้ง่ายที่นี่ ======
    private static final int WINDOW_W = 1000;
    private static final int WINDOW_H = 700;
    private static final int EARTH_RADIUS_PX = 220;          // ขนาดโลกที่วาด (pixel)
    private static final int TEXTURE_SIZE = 1024;            // ขนาด texture (square)
    private static final double ROTATION_SPEED_DEG_PER_SEC = 8.0; // deg / second (ปรับเพื่อให้หมุนเร็ว/ช้า)
    private static final long RANDOM_SEED = 12345L;          // ถ้าต้องการผลซ้ำ ให้เปลี่ยนค่า
    // ==================================

    private BufferedImage earthTexture; // precomputed texture (circle) with alpha outside
    private double angleDeg = 0.0;      // current rotation angle (degrees)

    // timing
    private long lastTime;
    private Timer timer;

    public RealisticEarthRotation_Step1() {
        setPreferredSize(new Dimension(WINDOW_W, WINDOW_H));
        setBackground(Color.black);

        // สร้าง texture ตอนเริ่มต้น (ใช้เวลาเล็กน้อย)
        earthTexture = generateEarthTexture(TEXTURE_SIZE, RANDOM_SEED);

        lastTime = System.currentTimeMillis();
        timer = new Timer(16, e -> {
            long now = System.currentTimeMillis();
            double dt = (now - lastTime) / 1000.0; // in seconds
            lastTime = now;
            // update rotation (frame-rate independent)
            angleDeg = (angleDeg + ROTATION_SPEED_DEG_PER_SEC * dt) % 360.0;
            repaint();
        });
        timer.start();
    }

    // ---------- procedural noise (value noise + fbm) utility ----------
    private static class ValueNoise {
        final int size;
        final double[][] grid;
        final Random rnd;
        ValueNoise(int gridSize, long seed) {
            size = gridSize;
            rnd = new Random(seed);
            grid = new double[size + 1][size + 1];
            for (int i = 0; i <= size; i++) {
                for (int j = 0; j <= size; j++) {
                    grid[i][j] = rnd.nextDouble();
                }
            }
        }
        private static double fade(double t) { return t * t * (3 - 2 * t); }
        private static double lerp(double a, double b, double t) { return a + t * (b - a); }
        // sample with wrapping (periodic texture)
        double sample(double x, double y) {
            double fx = Math.floor(x);
            double fy = Math.floor(y);
            int ix = ((int)fx) % size; if (ix < 0) ix += size;
            int iy = ((int)fy) % size; if (iy < 0) iy += size;
            double rx = x - Math.floor(x);
            double ry = y - Math.floor(y);
            double v00 = grid[ix][iy];
            double v10 = grid[(ix + 1) % size][iy];
            double v01 = grid[ix][(iy + 1) % size];
            double v11 = grid[(ix + 1) % size][(iy + 1) % size];
            double u = fade(rx);
            double v = fade(ry);
            double a = lerp(v00, v10, u);
            double b = lerp(v01, v11, u);
            return lerp(a, b, v);
        }
    }

    // fractal brownian motion (multiple octaves)
    private static double fbm(ValueNoise vn, double x, double y, int octaves) {
        double amp = 1.0, freq = 1.0, sum = 0.0, max = 0.0;
        for (int i = 0; i < octaves; i++) {
            sum += vn.sample(x * freq, y * freq) * amp;
            max += amp;
            amp *= 0.5;
            freq *= 2.0;
        }
        return sum / max;
    }

    // ---------- generate earth texture ----------
    private BufferedImage generateEarthTexture(int size, long seed) {
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        ValueNoise vn = new ValueNoise(128, seed);

        // light direction (in world-space of sphere). Points toward camera slightly from top-left
        double lx = -0.3, ly = -0.4, lz = 1.0;
        double lLen = Math.sqrt(lx*lx + ly*ly + lz*lz);
        lx /= lLen; ly /= lLen; lz /= lLen;

        int cx = size / 2;
        double invC = 1.0 / cx;

        for (int j = 0; j < size; j++) {
            for (int i = 0; i < size; i++) {
                double dx = (i - cx) * invC; // -1..1
                double dy = (j - cx) * invC; // -1..1 (note: use cx for square)
                double r2 = dx*dx + dy*dy;
                if (r2 > 1.0) {
                    img.setRGB(i, j, 0); // transparent outside sphere
                    continue;
                }
                double dz = Math.sqrt(Math.max(0.0, 1.0 - r2)); // sphere z

                // sample noise using spherical coordinates-ish mapping (stretch a bit for nice continents)
                double scale = 2.6; // controls island sizes
                double nx = dx * scale + 100.0; // offset to avoid symmetry near zero
                double ny = dy * scale + 200.0;
                double n = fbm(vn, nx * 1.2, ny * 1.2, 5);

                // create clouds (higher-frequency noise)
                double cloud = fbm(vn, nx * 3.0, ny * 3.0, 4);

                // land threshold
                double landThresh = 0.48; // raise -> less land
                boolean isLand = n > landThresh;

                // base colors
                int r=0,g=0,b=0;
                if (isLand) {
                    // mix of greens/browns based on noise
                    double m = (n - landThresh) / (1.0 - landThresh);
                    m = Math.max(0.0, Math.min(1.0, m));
                    int r0 = 100, g0 = 140, b0 = 80;   // greenish
                    int r1 = 160, g1 = 120, b1 = 70;   // brownish
                    r = (int)lerp(r0, r1, m);
                    g = (int)lerp(g0, g1, m);
                    b = (int)lerp(b0, b1, m);
                } else {
                    // ocean base color variations
                    double m = n; // lower noise -> deep blue
                    int r0 = 10, g0 = 40, b0 = 100;
                    int r1 = 20, g1 = 90, b1 = 160;
                    r = (int)lerp(r0, r1, m);
                    g = (int)lerp(g0, g1, m);
                    b = (int)lerp(b0, b1, m);
                }

                // apply lighting (Lambertian)
                double ndotl = Math.max(0.0, dx*lx + dy*ly + dz*lz);
                double ambient = 0.35;
                double shade = ambient + 0.65 * ndotl; // 0..1 ish

                // specular highlight (small bright spot)
                double viewZ = 1.0; // camera looks along +z
                // reflect term approx: (n dot half-vector)^power
                double hx = lx; double hy = ly; double hz = lz + viewZ; // half-vector approx
                double hlen = Math.sqrt(hx*hx + hy*hy + hz*hz);
                hx/=hlen; hy/=hlen; hz/=hlen;
                double spec = Math.pow(Math.max(0.0, dx*hx + dy*hy + dz*hz), 30);

                // rim/atmosphere (blue rim near edges)
                double viewDot = dz; // dot(normal, viewDir=(0,0,1))
                double rim = Math.pow(1.0 - viewDot, 3.0) * 0.5;

                // combine color
                double dr = (r * (shade) + 255 * spec + 30 * rim);
                double dg = (g * (shade) + 255 * spec + 60 * rim);
                double db = (b * (shade) + 255 * spec + 120 * rim);

                // subtle cloud overlay (only above ocean & land with alpha)
                double cloudAlpha = Math.max(0.0, cloud - 0.55);
                dr = lerp(dr, 255, cloudAlpha * 0.6);
                dg = lerp(dg, 255, cloudAlpha * 0.6);
                db = lerp(db, 255, cloudAlpha * 0.6);

                int ai = 255;
                int rr = clamp((int)dr);
                int gg = clamp((int)dg);
                int bb = clamp((int)db);

                int argb = (ai << 24) | (rr << 16) | (gg << 8) | bb;
                img.setRGB(i, j, argb);
            }
        }

        return img;
    }

    private static double lerp(double a, double b, double t) { return a + (b - a) * t; }
    private static int clamp(int v) { return Math.max(0, Math.min(255, v)); }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);

        // background
        g2.setColor(new Color(6, 8, 18));
        g2.fillRect(0,0,getWidth(),getHeight());

        // center transform
        int cx = getWidth() / 2;
        int cy = getHeight() / 2;
        g2.translate(cx, cy);

        // radius for drawing
        int r = EARTH_RADIUS_PX;

        // rotate the whole sphere around its center
        g2.rotate(Math.toRadians(angleDeg));

        // clip to circular planet
        Shape planetClip = new Ellipse2D.Double(-r, -r, 2*r, 2*r);
        Shape oldClip = g2.getClip();
        g2.setClip(planetClip);

        // draw texture image centered, scaled to diameter (2r)
        g2.drawImage(earthTexture, -r, -r, 2*r, 2*r, null);

        // restore clip
        g2.setClip(oldClip);

        // draw rim / atmosphere (outer glow)
        float[] dist = {0.0f, 0.8f, 1.0f};
        Color[] colors = {new Color(100,160,255,0), new Color(100,180,255,60), new Color(100,200,255,120)};
        RadialGradientPaint rimPaint = new RadialGradientPaint(new Point2D.Double(0,0), r*1.15f, dist, colors, MultipleGradientPaint.CycleMethod.NO_CYCLE);
        Composite oldComp = g2.getComposite();
        g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.65f));
        g2.setPaint(rimPaint);
        g2.fill(new Ellipse2D.Double(-r*1.15, -r*1.15, 2*r*1.15, 2*r*1.15));
        g2.setComposite(oldComp);

        // small specular highlight (based on angle)
        // compute highlight position from light direction used when generating texture (same used there)
        double lx = -0.3, ly = -0.4, lz = 1.0;
        double lLen = Math.sqrt(lx*lx + ly*ly + lz*lz);
        lx/=lLen; ly/=lLen; lz/=lLen;
        // project's 3D highlight to 2D screen coords: highlight at (lx, ly) scaled by radius
        double hx = -lx * r * 0.4; // note the negative sign to position highlight opposite the light
        double hy = -ly * r * 0.4;
        Ellipse2D highlight = new Ellipse2D.Double(hx - r*0.12, hy - r*0.12, r*0.24, r*0.24);
        g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.55f));
        g2.setPaint(new RadialGradientPaint(new Point2D.Double(hx, hy), (float)(r*0.12), new float[]{0f,1f}, new Color[]{new Color(255,255,255,220), new Color(255,255,255,0)}));
        g2.fill(highlight);
        g2.setComposite(oldComp);

        // optional: thin outline
        g2.setColor(new Color(200,220,255,60));
        g2.setStroke(new BasicStroke(1.2f));
        g2.draw(new Ellipse2D.Double(-r, -r, 2*r, 2*r));

        g2.dispose();
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            JFrame f = new JFrame("Realistic Earth - Step 1 (Rotation)");
            f.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
            RealisticEarthRotation_Step1 panel = new RealisticEarthRotation_Step1();
            f.setContentPane(panel);
            f.pack();
            f.setLocationRelativeTo(null);
            f.setVisible(true);
        });
    }
}
