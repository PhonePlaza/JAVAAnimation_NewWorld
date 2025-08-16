import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.Random;

public class AnimeEarthTilted extends JPanel {

    // ============================== Constants ===============================
    private static final int SCENE_EARTH = 1; // id ฉากโลก
    private static final int SCENE_SKY = 2; // id ฉากท้องฟ้า / เมือง

    private static final long SPREAD_DURATION_MS = 1000; // เวลาแพร่ลำแสง
    private static final long FADE_DURATION_MS = 800; // เวลาเฟด
    private static final int TIMER_DELAY_MS = 16; // ~60 FPS

    private static final double EARTH_TILT_DEGREES = 23.5; // เอียงแกนโลก
    private static final double EARTH_DIAMETER_SCALE = 0.85; // ขนาดโลกเทียบจอ

    // Colors (shared)
    private static final Color SPACE_COLOR = new Color(5, 5, 40); // สีอวกาศ
    private static final Color SKY_TOP_COLOR = new Color(70, 130, 220); // ฟ้าด้านบน
    private static final Color SKY_BOTTOM_COLOR = new Color(135, 206, 250); // ฟ้าด้านล่าง
    private static final Color ATMOSPHERE_WARM_COLOR = new Color(255, 210, 160); // โทนอุ่น
    private static final Color ATMOSPHERE_COOL_COLOR = new Color(170, 220, 255); // โทนเย็น

    // Noise & textures
    private static final long EARTH_SEED = 63666L; // seed โลก
    private static final long CLOUD_SEED = 95823L; // seed เมฆ
    private static final int TEXTURE_SIZE = 1024; // ขนาด buffer โลก

    // Motion
    private static final double EARTH_ROTATION_SPEED = 0.2; // deg/frame
    private static final double CLOUD_ROTATION_SPEED = 0.25; // deg/frame
    private static final double SHADOW_SOFTNESS = 0.15; // ฟุ้งขอบเงา (hemisphere softness)

    // ============================ State =================================
    private int currentSceneId = SCENE_EARTH; // กำหนดฉากปัจจุบัน
    private Scene sceneEarth; // อินสแตนซ์ฉากโลก
    private Scene sceneSky; // อินสแตนซ์ฉากท้องฟ้า

    // Minimal contract each scene follows.
    private interface Scene {
        void update();

        void draw(Graphics2D g2d, int width, int height);
    }

    // ========================= Constructor & Loop ============================
    public AnimeEarthTilted() {
        // สร้างฉากทั้งสอง
        sceneEarth = new SceneEarth();
        sceneSky = new SceneSky();

        // Timer อัปเดต/วาดทุก ๆ 16 ms
        Timer timer = new Timer(TIMER_DELAY_MS, new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                (currentSceneId == SCENE_EARTH ? sceneEarth : sceneSky).update();
                repaint();
            }
        });
        timer.start();
    }

    // วาดพิกเซล/สแปน/เส้น/วงกลม โดยใช้ Polygon แทนตระกูล draw/fill อื่น ๆ
    static class Plot {

        // วาดพิกเซล 1 จุดเป็นสี่เหลี่ยม 1x1 (fillPolygon อนุญาตเพราะใช้ Polygon)
        static void put(Graphics2D g, int x, int y) {
            int[] xs = { x, x + 1, x + 1, x };
            int[] ys = { y, y, y + 1, y + 1 };
            g.fillPolygon(xs, ys, 4);
        }

        // วาดแถบแนวนอนสูง 1 พิกเซล จาก x1..x2 ที่แถว y
        static void hspan(Graphics2D g, int x1, int x2, int y) {
            if (x1 > x2) {
                int t = x1;
                x1 = x2;
                x2 = t;
            }
            int[] xs = { x1, x2 + 1, x2 + 1, x1 };
            int[] ys = { y, y, y + 1, y + 1 };
            g.fillPolygon(xs, ys, 4);
        }

        // Bresenham line: ใช้ put() วาดทีละพิกเซล
        static void line(Graphics2D g, int x0, int y0, int x1, int y1) {
            int dx = Math.abs(x1 - x0), dy = Math.abs(y1 - y0);
            int sx = x0 < x1 ? 1 : -1, sy = y0 < y1 ? 1 : -1;
            int err = dx - dy;
            while (true) {
                put(g, x0, y0);
                if (x0 == x1 && y0 == y1)
                    break;
                int e2 = err << 1;
                if (e2 > -dy) {
                    err -= dy;
                    x0 += sx;
                }
                if (e2 < dx) {
                    err += dx;
                    y0 += sy;
                }
            }
        }

        // Midpoint circle
        static void fillCircle(Graphics2D g, int xc, int yc, int r) {
            int x = 0, y = r, d = 1 - r;
            while (x <= y) {
                hspan(g, xc - x, xc + x, yc + y);
                hspan(g, xc - x, xc + x, yc - y);
                hspan(g, xc - y, xc + y, yc + x);
                hspan(g, xc - y, xc + y, yc - x);
                x++;
                if (d < 0)
                    d += 2 * x + 1;
                else {
                    y--;
                    d += 2 * (x - y) + 1;
                }
            }
        }

        // (ถ้าต้องการ) แปลงโค้ง Quadratic Bézier เป็น polyline สำหรับรอยเมฆ ฯลฯ
        static java.util.List<java.awt.Point> quadToPolyline(
                int x0, int y0, int cx, int cy, int x1, int y1, int steps) {
            java.util.List<java.awt.Point> pts = new java.util.ArrayList<>();
            for (int i = 0; i <= steps; i++) {
                double t = i / (double) steps, u = 1 - t;
                int x = (int) Math.round(u * u * x0 + 2 * u * t * cx + t * t * x1);
                int y = (int) Math.round(u * u * y0 + 2 * u * t * cy + t * t * y1);
                pts.add(new java.awt.Point(x, y));
            }
            return pts;
        }
    }

    /*
     * =======================================================================
     * POLYGON / SHAPE HELPERS
     * กลุ่มนี้ “สร้างรูปด้วย Polygon เท่านั้น”
     * ใช้แทน fillRect/drawRect/drawLine/fillOval ฯลฯ โดย
     * - สี่เหลี่ยม → สร้าง 4 จุดแล้ว g.fillPolygon / g.drawPolygon
     * - เส้นหนา → สี่เหลี่ยมผืนผ้าตามแกนเส้น
     * - วงกลม/วงรี → n-gon (แบ่งเป็นหลายเหลี่ยมรอบจุดศูนย์กลาง)
     * =======================================================================
     */
    static class PolyDraw {

        /** สี่เหลี่ยมทึบ (แทน fillRect) */
        static void fillRectPoly(Graphics2D g, int x, int y, int w, int h) {
            int[] xs = { x, x + w, x + w, x };
            int[] ys = { y, y, y + h, y + h };
            g.fillPolygon(xs, ys, 4);
        }

        /** สี่เหลี่ยมเส้นรอบ (แทน drawRect) */
        static void drawRectPoly(Graphics2D g, int x, int y, int w, int h) {
            int[] xs = { x, x + w, x + w, x };
            int[] ys = { y, y, y + h, y + h };
            g.drawPolygon(xs, ys, 4);
        }

        /** เส้นหนา = สี่เหลี่ยมผืนผ้าตามทิศทางเส้น (แทน drawLine + setStroke) */
        static void fillThickLine(Graphics2D g, float x0, float y0, float x1, float y1, float thickness) {
            double dx = x1 - x0, dy = y1 - y0, len = Math.hypot(dx, dy);
            if (len == 0)
                return;
            // เวคเตอร์ตั้งฉาก (normalize) คูณครึ่งความหนา
            double ox = -dy / len * (thickness / 2.0);
            double oy = dx / len * (thickness / 2.0);
            int[] xs = {
                    (int) Math.round(x0 + ox), (int) Math.round(x0 - ox),
                    (int) Math.round(x1 - ox), (int) Math.round(x1 + ox)
            };
            int[] ys = {
                    (int) Math.round(y0 + oy), (int) Math.round(y0 - oy),
                    (int) Math.round(y1 - oy), (int) Math.round(y1 + oy)
            };
            g.fillPolygon(xs, ys, 4);
        }

        /** วงกลมแบบ n-gon (แทน fillOval สำหรับวงกลม) */
        static void fillCircleNGon(Graphics2D g, int cx, int cy, int r, int sides) {
            int[] xs = new int[sides], ys = new int[sides];
            for (int i = 0; i < sides; i++) {
                double a = 2 * Math.PI * i / sides;
                xs[i] = cx + (int) Math.round(r * Math.cos(a));
                ys[i] = cy + (int) Math.round(r * Math.sin(a));
            }
            g.fillPolygon(xs, ys, sides);
        }

        /** วงรีแบบ n-gon (แทน fillOval สำหรับวงรี rx≠ry เช่น เมฆ) */
        static void fillEllipseNGon(Graphics2D g, int cx, int cy, int rx, int ry, int sides) {
            int[] xs = new int[sides], ys = new int[sides];
            for (int i = 0; i < sides; i++) {
                double a = 2 * Math.PI * i / sides;
                xs[i] = cx + (int) Math.round(rx * Math.cos(a));
                ys[i] = cy + (int) Math.round(ry * Math.sin(a));
            }
            g.fillPolygon(xs, ys, sides);
        }
    }

    // ============================== Painting =================================
    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g); // เคลียร์พื้นหลัง
        Graphics2D g2d = (Graphics2D) g.create(); // clone context
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        if (currentSceneId == SCENE_EARTH)
            sceneEarth.draw(g2d, getWidth(), getHeight());
        else
            sceneSky.draw(g2d, getWidth(), getHeight());

        g2d.dispose();
    }

    // ============================== Scene: Earth (procedural globe + green sweep)
    // =============================
    private class SceneEarth implements Scene {
        // ทรัพยากร
        private final BufferedImage earthAlbedo; // พื้นผิวโลก (seamless)
        private final BufferedImage cloudMap; // แผนที่เมฆ (alpha)

        private enum AnimationState {
            SPREADING, FADING, FINISHED
        }

        private AnimationState animationState = AnimationState.SPREADING;

        private long animationStartTime; // เวลาสตาร์ทเอฟเฟกต์ (ตั้งหลังสร้างเท็กซ์เจอร์)
        private double expansionDistance = 0; // รัศมีคลื่น (หน่วยพิกเซลใน buffer)
        private double greenGlowIntensity = 0.0; // ความเข้มลำแสง (0..1)

        private double earthRotationAngle = 0; // มุมโลก deg
        private double cloudRotationAngle = 0; // มุมเมฆ deg

        SceneEarth() {

            // สร้าง texture equirectangular (กว้าง = 2*สูง)
            earthAlbedo = generateSeamlessEarthAlbedoTexture(TEXTURE_SIZE * 2, TEXTURE_SIZE, EARTH_SEED);
            cloudMap = generateSeamlessCloudTexture(TEXTURE_SIZE * 2, TEXTURE_SIZE, CLOUD_SEED);

            // สำคัญ: เริ่มจับเวลาหลังงานหนักเสร็จ เฟรมแรกจะเริ่มที่ t=0
            animationStartTime = System.currentTimeMillis();
            animationState = AnimationState.SPREADING;
            expansionDistance = 0.0;
            greenGlowIntensity = 0.0; // จะถูก set = 1.0 ในช่วง SPREADING
        }

        @Override
        public void update() {
            // rotate earth & clouds
            earthRotationAngle += EARTH_ROTATION_SPEED;
            if (earthRotationAngle >= 360)
                earthRotationAngle -= 360;
            cloudRotationAngle += CLOUD_ROTATION_SPEED;
            if (cloudRotationAngle >= 360)
                cloudRotationAngle -= 360;

            // green sweep timing
            if (animationState == AnimationState.FINISHED)
                return;
            long el = System.currentTimeMillis() - animationStartTime;

            if (animationState == AnimationState.SPREADING) {
                float t = (float) el / SPREAD_DURATION_MS; // 0..1
                double maxDist = Math.sqrt(2.0 * Math.pow(TEXTURE_SIZE, 2)); // เพดานระยะ 2D เดิม
                expansionDistance = maxDist * Math.min(1.0f, t); // ขยายรัศมีตามเวลา
                greenGlowIntensity = 1.0; // ช่วงแพร่ = เข้มสุด
                if (el >= SPREAD_DURATION_MS) {
                    animationState = AnimationState.FADING;
                    animationStartTime = System.currentTimeMillis(); // รีสตาร์ทนาฬิกาเพื่อเฟด
                }
            } else if (animationState == AnimationState.FADING) {
                float t = (float) el / FADE_DURATION_MS; // 0..1
                greenGlowIntensity = 1.0 - Math.min(1.0f, t); // ค่อยๆ จาง
                if (el >= FADE_DURATION_MS) {
                    animationState = AnimationState.FINISHED; // จบเอฟเฟกต์
                    // เปลี่ยนฉากปัจจุบันให้เป็น ฉากท้องฟ้าและเมือง
                    currentSceneId = SCENE_SKY;
                }
            }
        }

        @Override
        public void draw(Graphics2D g2d, int width, int height) {
            // พื้นหลังอวกาศ
            g2d.setColor(SPACE_COLOR);
            PolyDraw.fillRectPoly(g2d, 0, 0, width, height);

            // กำหนดกรอบโลกให้เต็มจออย่างมี margin
            double smallerDim = Math.min(width, height);
            double earthDiameter = smallerDim * EARTH_DIAMETER_SCALE;
            double earthX = (width - earthDiameter) / 2.0;
            double earthY = (height - earthDiameter) / 2.0;

            // เรนเดอร์โลกลง buffer (TEXTURE_SIZE x TEXTURE_SIZE)
            BufferedImage finalLit = createLitScene(); // มีลำแสง/เมฆ/บรรยากาศ

            // วาดสเกลลงจอ
            g2d.drawImage(finalLit, (int) earthX, (int) earthY, (int) earthDiameter, (int) earthDiameter, null);
        }

        // เรนเดอร์โลกแบบ per-pixel
        private BufferedImage createLitScene() {
            int size = TEXTURE_SIZE;
            BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);

            // แสงส่องจากซ้ายไปขวา
            double lightX = -1.0, lightY = 0.0, lightZ = 0.0;

            // จุดกำเนิดลำแสง (สูตรเดิม: พิกัด 2D นอกเฟรมขวาบนเล็กน้อย)
            double waveSourceX = size * 1.1;
            double waveSourceY = size * -0.1;

            int cx = size / 2; // กึ่งกลาง
            double invC = 1.0 / cx; // ใช้ normalize พิกัดเป็น -1..1

            // precompute มุมหมุน/เอียง
            double ea = Math.toRadians(earthRotationAngle);
            double ec = Math.cos(ea), es = Math.sin(ea);
            double ca = Math.toRadians(cloudRotationAngle);
            double cc = Math.cos(ca), cs = Math.sin(ca);
            double tr = Math.toRadians(EARTH_TILT_DEGREES);
            double tc = Math.cos(tr), ts = Math.sin(tr);

            for (int j = 0; j < size; j++) {
                for (int i = 0; i < size; i++) {
                    double sx = (i - cx) * invC;
                    double sy = (j - cx) * invC;
                    double r2 = sx * sx + sy * sy;
                    if (r2 > 1.0)
                        continue; // นอกทรงกลม ไม่วาด
                    double sz = Math.sqrt(1.0 - r2); // z บนทรงกลมหน่วย

                    // เอียงแกนโลก (รอบแกน x)
                    double ty = sy * tc - sz * ts;
                    double tz = sy * ts + sz * tc;

                    // normal หลังเอียง
                    double nx = sx, ny = ty, nz = tz;

                    // sample albedo โลก (หมุนรอบแกน y)
                    int earthTexW = earthAlbedo.getWidth();
                    double rx = nx * ec - nz * es;
                    int sxE = (int) ((rx * 0.5 + 0.5) * earthTexW);
                    int syE = (int) ((ny * 0.5 + 0.5) * TEXTURE_SIZE);
                    int eARGB = earthAlbedo.getRGB(sxE % earthTexW, clamp(syE, 0, TEXTURE_SIZE - 1));

                    // sample เมฆ (หมุนอิสระ)
                    int cloudTexW = cloudMap.getWidth();
                    double rxC = nx * cc - nz * cs;
                    int sxC = (int) ((rxC * 0.5 + 0.5) * cloudTexW);
                    int syC = (int) ((ny * 0.5 + 0.5) * TEXTURE_SIZE);
                    int cARGB = cloudMap.getRGB(sxC % cloudTexW, clamp(syC, 0, TEXTURE_SIZE - 1));

                    // แสงนุ่มด้วย smoothstep
                    double rawNdotL = nx * lightX + ny * lightY + nz * lightZ;
                    double softNdotL = smoothstep(-SHADOW_SOFTNESS, SHADOW_SOFTNESS, rawNdotL);

                    // diffuse โลก
                    double diff = 0.95 * softNdotL;
                    int eR = (eARGB >> 16) & 0xFF, eG = (eARGB >> 8) & 0xFF, eB = eARGB & 0xFF;
                    double litER = eR * (0.05 + diff);
                    double litEG = eG * (0.05 + diff);
                    double litEB = eB * (0.05 + diff);

                    // แสงบนเมฆ
                    double cA = ((cARGB >> 24) & 0xFF) / 255.0;
                    double litCR = 0, litCG = 0, litCB = 0;
                    if (cA > 0) {
                        double cloudLight = 0.55 + 0.45 * softNdotL;
                        litCR = 255 * cloudLight;
                        litCG = 255 * cloudLight;
                        litCB = 255 * cloudLight;
                    }

                    // ผสมโลก + เมฆ
                    double baseR = lerp(litER, litCR, cA);
                    double baseG = lerp(litEG, litCG, cA);
                    double baseB = lerp(litEB, litCB, cA);

                    // บรรยากาศริมขอบ (ใช้ rawNdotL เพื่อรู้ด้านสว่าง)
                    double limb = Math.pow(1.0 - sz, 2.5);
                    double lightF = smoothstep(0.0, 0.1, rawNdotL);
                    double atmos = limb * lightF * 1.5;
                    if (atmos > 0) {
                        double hueT = smoothstep(0.0, 0.2, rawNdotL);
                        double aR = lerp(ATMOSPHERE_WARM_COLOR.getRed(), ATMOSPHERE_COOL_COLOR.getRed(), hueT);
                        double aG = lerp(ATMOSPHERE_WARM_COLOR.getGreen(), ATMOSPHERE_COOL_COLOR.getGreen(), hueT);
                        double aB = lerp(ATMOSPHERE_WARM_COLOR.getBlue(), ATMOSPHERE_COOL_COLOR.getBlue(), hueT);
                        baseR = lerp(baseR, aR, atmos);
                        baseG = lerp(baseG, aG, atmos);
                        baseB = lerp(baseB, aB, atmos);
                    }

                    // ลำแสงสีเขียว (เวอร์ชันเดิม: ระยะ 2D บน buffer)
                    if (greenGlowIntensity > 0) {
                        double dist = Math.sqrt(Math.pow(i - waveSourceX, 2) + Math.pow(j - waveSourceY, 2));
                        if (dist < expansionDistance) {
                            double softness = 120.0; // ขอบคลื่นนุ่ม
                            double edge = 1.0 - smoothstep(expansionDistance - softness, expansionDistance, dist);
                            double k = edge * greenGlowIntensity;
                            baseR = lerp(baseR, 50, k * 0.7);
                            baseG = lerp(baseG, 255, k * 0.7);
                            baseB = lerp(baseB, 50, k * 0.7);
                        }
                    }

                    int finalARGB = (255 << 24) | (clamp((int) baseR) << 16) | (clamp((int) baseG) << 8)
                            | clamp((int) baseB);
                    img.setRGB(i, j, finalARGB);
                }
            }
            return img;
        }
    }

    // ============================== Scene: SKY ==============================
    private class SceneSky implements Scene {
        // ---------- Clouds ----------
        private double cloudOffsetBack = 0, cloudOffsetFront = 0;
        private double cloudSpeedBack = 0.2, cloudSpeedFront = 0.5;

        // ---------- Phases ----------
        private enum Phase {
            GLOW_EXPAND, GLOW_FADE, CRACK, CRUMBLE, DUST, GROW_TREES, DONE
        }

        private boolean started = false;
        private Phase phase = Phase.GLOW_EXPAND;
        private long phaseStartMs;
        private long lastUpdateMs = -1; // สำหรับคำนวณ dt

        // Durations (ms)
        private static final long GLOW_EXPAND_MS = 1200;
        private static final long GLOW_FADE_MS = 900;
        private static final long CRACK_MS = 700; // เผยรอยร้าว
        private static final long CRUMBLE_MS = 1800; // หล่นแตกเป็นชิ้น
        private static final long DUST_MS = 900; // ฝุ่นควันจาง
        private static final long GROW_TREES_MS = 3500; // เวลาโตต้นไม้

        // ===== Eyes (blink) =====
        private long eyeStartMs = -1; // เวลาเริ่มแสดงตา (ยังไม่เริ่ม = -1)
        private static final int EYE_PERIOD_MS = 2200; // คาบกระพริบ (มิลลิวินาที)
        private static final int EYE_BLINK_MS = 140; // เวลาหลับตา (มิลลิวินาที)
        private static final int LEAF_SIDES = 20;
        private static final int EYE_SIDES = 24;

        // สำหรับป่า
        private boolean forestInit = false;
        private float growT = 0f; // 0..1

        private static class Tree {
            float x; // ตำแหน่งแนวนอน
            float h; // ความสูงฐาน
            float w; // ความหนาลำต้นฐาน (stroke)
            float crown; // รัศมีพุ่มฐาน
            long seed; // สุ่มใบให้คงที่

            Tree(float x, float h, float w, float crown, long seed) {
                this.x = x;
                this.h = h;
                this.w = w;
                this.crown = crown;
                this.seed = seed;
            }
        }

        private java.util.List<Tree> sideTrees = new java.util.ArrayList<>();
        private Tree bigTree = null;

        // เวลาแปลงพื้นเป็นดิน/หญ้า

        private float soilT = 0f; // 0=ถนนเทา, 1=ดิน/หญ้า

        // โทนท้องฟ้า: 0 = หม่น, 1 = สดใส
        private float skyT = 0f; // จะใช้ผสมสีท้องฟ้า
        private static final long SKY_RECOVER_MS = 2500; // เวลากลับมาสดใส

        // สีท้องฟ้า "หม่น" (ก่อนตึกสลาย)
        private static final Color SKY_GLOOM_TOP = new Color(24, 44, 74);
        private static final Color SKY_GLOOM_BOTTOM = new Color(70, 96, 130);

        // Glow state
        private double glowRadius = 0;
        private double glowMax = 0;
        private float glowAlpha = 1f;

        // Layers / caches
        private BufferedImage buildingsLayer; // ตึก (ไม่รวมพื้น)
        private BufferedImage cracksMasked; // รอยร้าวที่ถูก mask ด้วยรูปทรงตึกแล้ว

        // Shards (ชิ้นตึกที่แตก)
        private static class Shard {
            int sx, sy, sw, sh; // rect บน source (buildingsLayer)
            float x, y; // ตำแหน่งปลายทาง (บนจอ)
            float vx, vy; // ความเร็ว
            float alpha = 1f; // ค่อยๆ จางหลังตกถึงพื้น
        }

        private java.util.List<Shard> shards = new java.util.ArrayList<>();

        // ฝุ่น
        private float dustAlpha = 0f;

        @Override
        public void update() {
            // time
            long now = System.currentTimeMillis();
            if (!started) {
                started = true;
                phase = Phase.GLOW_EXPAND;
                phaseStartMs = now;
                lastUpdateMs = now;
            }
            int w = Math.max(1, getWidth());
            int h = Math.max(1, getHeight());
            long el = now - phaseStartMs;

            // dt (normalize กับ 60fps)
            float dt = (lastUpdateMs < 0) ? 1f : (now - lastUpdateMs) / 16f;
            if (dt <= 0)
                dt = 1f;
            lastUpdateMs = now;

            // เมฆเลื่อน
            cloudOffsetBack = wrap(cloudOffsetBack + cloudSpeedBack, w);
            cloudOffsetFront = wrap(cloudOffsetFront + cloudSpeedFront, w);

            double diag = Math.hypot(w, h);

            switch (phase) {
                case GLOW_EXPAND: {
                    skyT = 0f;
                    if (glowMax == 0)
                        glowMax = diag + 40;
                    float t = clamp01(el / (float) GLOW_EXPAND_MS);
                    float ease = 1f - (float) Math.pow(1f - t, 3); // easeOutCubic
                    glowRadius = lerp(0, glowMax, ease);
                    glowAlpha = 1f;
                    if (el >= GLOW_EXPAND_MS) {
                        phase = Phase.GLOW_FADE;
                        phaseStartMs = now;
                    }
                    break;
                }
                case GLOW_FADE: {
                    skyT = 0f;
                    glowRadius = glowMax;
                    float t = clamp01(el / (float) GLOW_FADE_MS);
                    float fade = t * t * (3f - 2f * t); // smoothstep
                    glowAlpha = 1f - fade;
                    if (el >= GLOW_FADE_MS) {
                        // เตรียมเลเยอร์ตึกและรอยร้าวครั้งเดียว
                        prepareBuildingsLayer(w, h);
                        prepareCracksMasked(w, h);
                        phase = Phase.CRACK;
                        phaseStartMs = now;
                    }
                    break;
                }
                case CRACK: {
                    skyT = 0f;

                    // แค่รอเวลาเผยรอยร้าว
                    if (el >= CRACK_MS) {
                        // เตรียมชิ้นส่วนสำหรับแตก
                        buildShardsFromBuildings(w, h);
                        phase = Phase.CRUMBLE;
                        phaseStartMs = now;
                    }
                    break;
                }
                case CRUMBLE: {
                    skyT = 0f;

                    // อัปเดตฟิสิกส์ของชิ้นตึก
                    final int groundY = (int) (h * 0.94);
                    final float gravity = 0.6f; // px/frame@60fps
                    final float wind = 0.05f; // ลมพัดขวาเล็กน้อย

                    boolean anyMoving = false;
                    for (Shard s : shards) {
                        // ถ้ายังลอยไม่ถึงพื้น ให้ตกต่อ
                        if (s.y + s.sh < groundY) {
                            s.vy += gravity * dt;
                            s.vx += wind * dt;
                            s.x += s.vx * dt;
                            s.y += s.vy * dt;
                            anyMoving = true;
                            if (s.y + s.sh >= groundY) {
                                s.y = groundY - s.sh;
                                s.vx = 0;
                                s.vy = 0;
                            }
                        } else {
                            // อยู่บนพื้นแล้ว ค่อยๆ จางเล็กน้อย
                            s.alpha = Math.max(0f, s.alpha - 0.02f * dt); // จางจน 0 ได้

                        }
                    }
                    // ฝุ่นควันเริ่มโผล่
                    float t = clamp01(el / (float) CRUMBLE_MS);
                    dustAlpha = Math.min(0.9f, t * 0.9f);

                    if (el >= CRUMBLE_MS) {
                        phase = Phase.DUST;
                        phaseStartMs = now;
                    }
                    break;
                }
                case DUST: {
                    skyT = 0f;

                    for (Shard s : shards)
                        s.alpha = Math.max(0f, s.alpha - 0.05f * dt);
                    float t = clamp01(el / (float) DUST_MS);
                    dustAlpha = (1f - t) * 0.9f;

                    if (el >= DUST_MS) {
                        // เคลียร์ซากตึก แล้วเริ่มซีนต้นไม้งอก
                        dustAlpha = 0f;
                        shards.clear();
                        buildingsLayer = null;
                        cracksMasked = null;

                        forestInit = false;
                        growT = 0f;
                        soilT = 0f; // <<< เริ่มแปลงพื้นจาก 0
                        phase = Phase.GROW_TREES;
                        phaseStartMs = now;
                    }
                    break;
                }
                case GROW_TREES: {
                    skyT = 0f;

                    if (!forestInit) {
                        initForest(w, h);
                        forestInit = true;
                    }
                    float t = clamp01(el / (float) GROW_TREES_MS);
                    growT = t;
                    // ให้พื้นเปลี่ยนจากเทา → ดิน/หญ้าไปพร้อม ๆ กัน
                    soilT = clamp01(el / (float) (GROW_TREES_MS * 0.6f)); // หรือ soilT = growT;
                    // เริ่มแสดง/จับเวลาตาเมื่อโตเกือบเต็ม

                    // เริ่มโชว์ตา + ฟ้าค่อยเรื่มสดใส
                    if (eyeStartMs < 0 && growT >= 0.98f)
                        eyeStartMs = now;

                    // ท้องฟ้าค่อย ๆ กลับมาสดใส
                    skyT = clamp01(el / (float) SKY_RECOVER_MS);

                    if (el >= GROW_TREES_MS) {
                        phase = Phase.DONE;
                        phaseStartMs = now;
                    }
                    break;
                }

                case DONE: {
                    skyT = 1f;
                    if (eyeStartMs < 0)
                        eyeStartMs = now;
                    break;
                }
            }

        }

        // วาดพื้นเปลี่ยนจากถนนเทา → ดิน/หญ้า (ทับด้วยอัลฟา = t)
        private void drawGroundSoilMorph(Graphics2D g2d, int width, int height, float t) {
            int groundY = (int) (height * 0.94);
            int gh = height - groundY;
            int mid = groundY + gh / 2;

            // ชั้นฐาน: ถนนสีเทา (ใช้เมธอดเดิม)
            drawGround(g2d, width, height);

            // ทับด้วยดิน/หญ้าตามค่า t
            Composite old = g2d.getComposite();
            g2d.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, t));

            // ครึ่งบน = หญ้า
            g2d.setColor(new Color(78, 155, 86)); // เขียวหญ้า
            PolyDraw.fillRectPoly(g2d, 0, groundY, width, mid - groundY);

            // ครึ่งล่าง = ดิน
            g2d.setColor(new Color(132, 102, 72)); // น้ำตาลดิน
            PolyDraw.fillRectPoly(g2d, 0, mid, width, height - mid);

            g2d.setComposite(old);
        }

        @Override
        public void draw(Graphics2D g2d, int width, int height) {
            // 1) ฟ้า (ชั้นหลังสุด)
            drawSky(g2d, width, height);

            // 2) ดวงอาทิตย์ (midpoint) — ต้องวาดตรงนี้เสมอ เพื่อให้อยู่หลังทุกอย่าง
            drawSunMidpointFilled(g2d, width, height);

            // 3) เมฆ — วาดหลังดวงอาทิตย์ เพื่อให้เมฆ “บัง” ดวงอาทิตย์
            drawClouds(g2d, width, height, true);
            drawClouds(g2d, width, height, false);

            if (phase == Phase.CRUMBLE || phase == Phase.DUST) {
                // ถนน + เศษตึกตก
                drawGround(g2d, width, height);
                drawShards(g2d, width, height);
                if (phase == Phase.DUST) {
                    drawDustBand(g2d, width, height, dustAlpha);
                }
            } else if (phase == Phase.GROW_TREES || phase == Phase.DONE) {
                // ป่าเกิดแทนตึก
                drawGroundSoilMorph(g2d, width, height, soilT);
                drawForest(g2d, width, height, growT);
            } else {
                // เฟสก่อนแตก: วาดตึกปกติ
                drawBuildingsOnly(g2d, width, height, false);
                drawGround(g2d, width, height);
                if (phase == Phase.CRACK && cracksMasked != null) {
                    float t = clamp01((System.currentTimeMillis() - phaseStartMs) / (float) CRACK_MS);
                    Composite old = g2d.getComposite();
                    g2d.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, t * 0.9f));
                    g2d.drawImage(cracksMasked, 0, 0, null);
                    g2d.setComposite(old);
                }
            }

            // 5) เอฟเฟกต์เรืองแสงสีเขียว — ทับทุกอย่าง (ถ้ายังอยู่ในเฟสนี้)
            if (phase == Phase.GLOW_EXPAND || phase == Phase.GLOW_FADE) {
                drawGreenSweepOverlay(g2d, width, height);
            }
        }

        // ----------------- Sky & Clouds -----------------
        private void drawSky(Graphics2D g2d, int width, int height) {
            // ผสมระหว่างสีหม่นกับสีสดใส (SKY_* จากคลาสหลัก)
            Color top = lerpColor(SKY_GLOOM_TOP, SKY_TOP_COLOR, skyT);
            Color bot = lerpColor(SKY_GLOOM_BOTTOM, SKY_BOTTOM_COLOR, skyT);
            GradientPaint skyGradient = new GradientPaint(0, 0, top, 0, height, bot);
            g2d.setPaint(skyGradient);
            PolyDraw.fillRectPoly(g2d, 0, 0, width, height);
        }

        private Color lerpColor(Color a, Color b, float t) {
            t = clamp01(t);
            int r = (int) (a.getRed() + (b.getRed() - a.getRed()) * t);
            int g = (int) (a.getGreen() + (b.getGreen() - a.getGreen()) * t);
            int bl = (int) (a.getBlue() + (b.getBlue() - a.getBlue()) * t);
            int al = (int) (a.getAlpha() + (b.getAlpha() - a.getAlpha()) * t);
            return new Color(r, g, bl, al);
        }

        private void drawClouds(Graphics2D g2d, int width, int height, boolean back) {
            if (back) {
                createCloudCluster(g2d, new Color(255, 255, 255, 200), new int[][] {
                        { (int) ((width * 0.35) + cloudOffsetBack), (int) (height * 0.22), (int) (width * 0.12),
                                (int) (height * 0.06) },
                        { (int) ((width * 0.40) + cloudOffsetBack), (int) (height * 0.20), (int) (width * 0.10),
                                (int) (height * 0.05) },
                        { (int) ((width * 0.43) + cloudOffsetBack), (int) (height * 0.18), (int) (width * 0.15),
                                (int) (height * 0.07) }
                });
            } else {
                createCloudCluster(g2d, new Color(255, 255, 255, 230), new int[][] {
                        { (int) ((width * 0.65) + cloudOffsetFront), (int) (height * 0.10), (int) (width * 0.30),
                                (int) (height * 0.20) },
                        { (int) ((width * 0.75) + cloudOffsetFront), (int) (height * 0.05), (int) (width * 0.25),
                                (int) (height * 0.15) },
                        { (int) ((width * 0.20) + cloudOffsetFront), (int) (height * 0.04), (int) (width * 0.30),
                                (int) (height * 0.18) },
                        { (int) ((width * 0.04) + cloudOffsetFront), (int) (height * 0.01), (int) (width * 0.20),
                                (int) (height * 0.10) },
                        { (int) ((width * 0.10) + cloudOffsetFront), (int) (height * 0.03), (int) (width * 0.30),
                                (int) (height * 0.18) },
                        { (int) ((width * 0.05) + cloudOffsetFront), (int) (height * 0.25), (int) (width * 0.25),
                                (int) (height * 0.12) },
                        { (int) ((width * 0.15) + cloudOffsetFront), (int) (height * 0.22), (int) (width * 0.18),
                                (int) (height * 0.10) },
                        { (int) ((width * 0.00) + cloudOffsetFront), (int) (height * 0.28), (int) (width * 0.15),
                                (int) (height * 0.08) }
                });
            }
        }

        private void createCloudCluster(Graphics2D g2d, Color color, int[][] ellipses) {
            Area area = new Area();
            for (int[] e : ellipses)
                area.add(new Area(new Ellipse2D.Double(e[0], e[1], e[2], e[3])));
            Rectangle b = area.getBounds();
            RadialGradientPaint grad = new RadialGradientPaint(
                    new Point2D.Double(b.getCenterX(), b.getCenterY()),
                    Math.max(1, b.width / 2f),
                    new float[] { 0f, 1f },
                    new Color[] {
                            new Color(255, 255, 255, color.getAlpha()),
                            new Color(255, 255, 255, 150)
                    });
            g2d.setPaint(grad);
            g2d.fill(area);
        }

        // วาดดวงอาทิตย์: แกนกลางถมด้วย midpoint-scanline + ฮาโล่ส้มแบบเรเดียล
        private void drawSunMidpointFilled(Graphics2D g2d, int width, int height) {
            int cx = (int) (width * 0.16);
            int cy = (int) (height * 0.18);

            int baseR = (int) (Math.min(width, height) * 0.10);

            // pulse เบา ๆ ให้มีชีวิต
            double tt = (System.currentTimeMillis() % 4000) / 4000.0;
            int R = baseR + (int) Math.round(Math.sin(tt * Math.PI * 2) * 2.0);

            // ปิด AA ชั่วคราวเพื่อให้พิกเซลเนียนแน่น (เลี่ยงลายตาราง)
            Object oldAA = g2d.getRenderingHint(RenderingHints.KEY_ANTIALIASING);
            g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);

            // core (แดงอมส้ม) — ถมด้วย scanline จาก midpoint (ไม่มีเส้นแกน)
            fillCircleMidpoint(g2d, cx, cy, R, new Color(255, 110, 40));

            // วาดเส้นขอบบาง ๆ ด้วย midpoint
            g2d.setColor(new Color(255, 80, 30));
            Plot.fillCircle(g2d, cx, cy, R);

            // คืนค่า AA
            g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, oldAA);

            // halo ส้ม (นุ่ม ไม่เกิดเส้นจากการวาดซ้ำ)
            int halo = (int) (Math.min(width, height) * 0.08);
            float innerFrac = R / (float) (R + halo);
            RadialGradientPaint rgp = new RadialGradientPaint(
                    new Point2D.Float(cx, cy),
                    R + halo,
                    new float[] { 0f, innerFrac, 1f },
                    new Color[] {
                            new Color(255, 0, 0, 180),
                            new Color(0, 170, 60, 40),
                            new Color(0, 170, 60, 0)
                    });
            Paint old = g2d.getPaint();
            g2d.setPaint(rgp);
            PolyDraw.fillRectPoly(g2d, cx - (R + halo), cy - (R + halo), (R + halo) * 2, (R + halo) * 2);
            g2d.setPaint(old);
        }

        // ===== midpoint "scanline fill" (ไม่เกิด cross-line) =====
        private void fillCircleMidpoint(Graphics2D g, int xc, int yc, int r, Color color) {
            g.setColor(color);
            int x = 0, y = r;
            int d = 1 - r;
            while (x <= y) {
                // วาดสแปนแนวนอน 4 คู่ (ซ้าย→ขวา) แทนที่จะจิ้มพิกเซล 8 จุด
                drawHSpan(g, xc - x, xc + x, yc + y);
                drawHSpan(g, xc - x, xc + x, yc - y);
                drawHSpan(g, xc - y, xc + y, yc + x);
                drawHSpan(g, xc - y, xc + y, yc - x);

                x++;
                if (d < 0)
                    d += 2 * x + 1;
                else {
                    y--;
                    d += 2 * (x - y) + 1;
                }
            }
        }

        // ขีดเส้นแนวนอน 1 พิกเซลสูง
        private void drawHSpan(Graphics2D g, int x1, int x2, int y) {
            if (x1 > x2) {
                int t = x1;
                x1 = x2;
                x2 = t;
            }
            Plot.line(g, x1, y, x2, y);
        }

        // ----------------- Green Sweep -----------------
        private void drawGreenSweepOverlay(Graphics2D g2d, int width, int height) {
            if (glowAlpha <= 0f)
                return;
            double srcX = width * 1.02; // มุมขวาบน (นอกจอเล็กน้อย)
            double srcY = -height * 0.02;

            float r = Math.max(2f, (float) glowRadius);
            float softness = Math.max(6f, (float) (Math.hypot(width, height) * 0.18));
            float inner = (r - softness) / r;

            final float EPS = 1e-3f;
            inner = Math.max(EPS, Math.min(1f - EPS, inner));

            RadialGradientPaint disk = new RadialGradientPaint(
                    new Point2D.Double(srcX, srcY),
                    r,
                    new float[] { 0f, inner, 1f },
                    new Color[] {
                            new Color(50, 255, 50, Math.round(160 * glowAlpha)),
                            new Color(50, 255, 50, Math.round(160 * glowAlpha)),
                            new Color(50, 255, 50, 0)
                    });

            Composite old = g2d.getComposite();
            g2d.setComposite(AlphaComposite.SrcOver);
            g2d.setPaint(disk);
            PolyDraw.fillRectPoly(g2d, 0, 0, width, height);
            g2d.setComposite(old);
        }

        // ----------------- Buildings (normal) -----------------
        private void drawBuildingsOnly(Graphics2D g2d, int width, int height, boolean drawShadow) {
            Composite old = g2d.getComposite();

            g2d.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.85f));
            drawBuilding(g2d, (int) (width * 0.08), (int) (height * 0.54),
                    (int) (width * 0.14), (int) (height * 0.40),
                    new Color(170, 180, 205), 4, 7, (int) (width * 0.03),
                    true, false, 120, 0.35f, 1001L, drawShadow);

            g2d.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.95f));
            drawBuilding(g2d, (int) (width * 0.26), (int) (height * 0.50),
                    (int) (width * 0.16), (int) (height * 0.45),
                    new Color(145, 155, 185), 4, 8, (int) (width * 0.04),
                    true, true, 120, 0.25f, 2002L, drawShadow);

            g2d.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 1.0f));
            drawBuilding(g2d, (int) (width * 0.46), (int) (height * 0.58),
                    (int) (width * 0.20), (int) (height * 0.36),
                    new Color(120, 130, 165), 5, 7, (int) (width * 0.05),
                    true, false, 120, 0.18f, 3003L, drawShadow);

            g2d.setComposite(old);
        }

        private void drawGround(Graphics2D g2d, int width, int height) {
            int y = (int) (height * 0.94);
            g2d.setColor(new Color(40, 45, 55));
            PolyDraw.fillRectPoly(g2d, 0, y, width, height - y);
            g2d.setColor(new Color(255, 255, 255, 40));
            Plot.line(g2d, 0, y, width, y);
        }

        // ----------------- Prep Layers -----------------
        private void prepareBuildingsLayer(int width, int height) {
            buildingsLayer = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g2 = buildingsLayer.createGraphics();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int groundY = (int) (height * 0.94);
            g2.setClip(0, 0, width, groundY); // ไม่เอาใต้พื้น
            drawBuildingsOnly(g2, width, height, false);
            g2.dispose();
        }

        private void prepareCracksMasked(int width, int height) {
            if (buildingsLayer == null)
                return;

            // วาดรอยร้าวดิบ
            BufferedImage cracksRaw = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = cracksRaw.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            java.util.Random rnd = new java.util.Random(4321L);
            int groundY = (int) (height * 0.94);
            int crackCount = 22;

            for (int i = 0; i < crackCount; i++) {
                // หา seed ที่อยู่บนตึก
                int sx, sy;
                int tries = 0;
                while (true) {
                    sx = rnd.nextInt(width);
                    sy = rnd.nextInt(Math.max(1, groundY - (int) (height * 0.35))) + (int) (height * 0.35);
                    int a = (buildingsLayer.getRGB(sx, sy) >>> 24) & 0xFF;
                    if (a > 0 || ++tries > 400)
                        break;
                }
                // วาดรอยร้าวแบบ polyline ลงล่างด้วย jitter
                int segs = 40 + rnd.nextInt(70);
                float x = sx, y = sy;
                float dir = (float) (Math.PI / 2 + (rnd.nextFloat() - 0.5f) * 0.6f); // ลงเกือบตรง
                g.setColor(new Color(0, 0, 0, 140));
                for (int s = 0; s < segs; s++) {
                    float len = 4 + rnd.nextFloat() * 6;
                    float nx = (float) (x + Math.cos(dir) * len);
                    float ny = (float) (y + Math.sin(dir) * len);
                    Plot.line(g, Math.round(x), Math.round(y), Math.round(nx), Math.round(ny));
                    x = nx;
                    y = ny;
                    dir += (rnd.nextFloat() - 0.5f) * 0.4f; // คดเคี้ยว
                    if (y >= groundY)
                        break;

                    // แตกกิ่ง
                    if (rnd.nextFloat() < 0.08f) {
                        float bd = dir + (rnd.nextBoolean() ? 1f : -1f) * (0.6f + rnd.nextFloat() * 0.6f);
                        float bx = x, by = y;
                        for (int bs = 0; bs < 15; bs++) {
                            float bl = 3 + rnd.nextFloat() * 5;
                            float nx2 = (float) (bx + Math.cos(bd) * bl);
                            float ny2 = (float) (by + Math.sin(bd) * bl);
                            Plot.line(g, Math.round(bx), Math.round(by), Math.round(nx2), Math.round(ny2));
                            bx = nx2;
                            by = ny2;
                            bd += (rnd.nextFloat() - 0.5f) * 0.5f;
                            if (by >= groundY)
                                break;
                        }
                    }
                }
            }
            g.dispose();

            // mask ด้วยรูปร่างตึก (เอา alpha ของตึกมาคูณ)
            cracksMasked = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    int c = cracksRaw.getRGB(x, y);
                    int b = buildingsLayer.getRGB(x, y);
                    int ca = (c >>> 24) & 0xFF;
                    int ba = (b >>> 24) & 0xFF;
                    if (ca == 0 || ba == 0)
                        continue;
                    int r = (c >> 16) & 0xFF, gch = (c >> 8) & 0xFF, bl = c & 0xFF;
                    int a = (ca * ba) / 255;
                    cracksMasked.setRGB(x, y, (a << 24) | (r << 16) | (gch << 8) | bl);
                }
            }
        }

        // ----------------- Shards -----------------
        private void buildShardsFromBuildings(int width, int height) {
            shards.clear();
            if (buildingsLayer == null)
                return;
            java.util.Random rnd = new java.util.Random(9876L);
            int groundY = (int) (height * 0.94);

            // ขนาด tile (หยาบพอให้ลื่น)
            int tile = Math.max(10, width / 60);
            for (int y = 0; y < groundY; y += tile) {
                for (int x = 0; x < width; x += tile) {
                    int sw = Math.min(tile, width - x);
                    int sh = Math.min(tile, groundY - y);
                    // ตรวจว่าจุดกลาง tile เป็นส่วนของตึกไหม
                    int cx = Math.min(width - 1, x + sw / 2);
                    int cy = Math.min(groundY - 1, y + sh / 2);
                    int a = (buildingsLayer.getRGB(cx, cy) >>> 24) & 0xFF;
                    if (a == 0)
                        continue;

                    Shard s = new Shard();
                    s.sx = x;
                    s.sy = y;
                    s.sw = sw;
                    s.sh = sh;
                    s.x = x;
                    s.y = y;

                    // ความเร็วเริ่มต้น (ลมขวาเล็กน้อย + กระดิก)
                    s.vx = 0.5f + rnd.nextFloat() * 1.5f;
                    s.vy = -0.5f + rnd.nextFloat() * 1.0f;
                    s.alpha = 1f;
                    shards.add(s);
                }
            }
        }

        private void drawShards(Graphics2D g2d, int width, int height) {
            if (shards.isEmpty() || buildingsLayer == null)
                return;
            for (Shard s : shards) {
                if (s.alpha <= 0f)
                    continue;
                int dx1 = Math.round(s.x), dy1 = Math.round(s.y);
                int dx2 = dx1 + s.sw, dy2 = dy1 + s.sh;
                int sx1 = s.sx, sy1 = s.sy, sx2 = s.sx + s.sw, sy2 = s.sy + s.sh;
                Composite old = g2d.getComposite();
                g2d.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, s.alpha));
                g2d.drawImage(buildingsLayer, dx1, dy1, dx2, dy2, sx1, sy1, sx2, sy2, null);
                g2d.setComposite(old);
            }
        }

        private void drawDustBand(Graphics2D g2d, int width, int height, float alpha) {
            if (alpha <= 0f)
                return;
            int groundY = (int) (height * 0.94);
            int bandH = Math.max(30, (int) (height * 0.18));
            GradientPaint gp = new GradientPaint(
                    0, groundY, new Color(170, 170, 170, (int) (160 * alpha)),
                    0, groundY - bandH, new Color(170, 170, 170, 0));
            Composite old = g2d.getComposite();
            g2d.setComposite(AlphaComposite.SrcOver);
            g2d.setPaint(gp);
            PolyDraw.fillRectPoly(g2d, 0, groundY - bandH, width, bandH);
            g2d.setComposite(old);
        }

        // ----------------- Building drawing (เดิม) -----------------
        private void drawBuilding(Graphics2D g2d,
                int x, int y, int w, int h,
                Color frontColor,
                int windowCols, int windowRows,
                int sideDepth,
                boolean roofEdge,
                boolean antenna,
                double lightDirDeg,
                float windowOnRatio,
                long seedForWindows,
                boolean drawShadow) {

            // side
            if (sideDepth > 0) {
                Color sideTop = shade(frontColor, 0.75f), sideBot = shade(frontColor, 0.6f);
                Polygon side = new Polygon();
                side.addPoint(x + w, y);
                side.addPoint(x + w + sideDepth, y + sideDepth / 2);
                side.addPoint(x + w + sideDepth, y + h + sideDepth / 2);
                side.addPoint(x + w, y + h);
                GradientPaint sideGrad = new GradientPaint(x + w, y, sideTop, x + w + sideDepth, y + h, sideBot);
                g2d.setPaint(sideGrad);
                g2d.fillPolygon(side);
            }
            // front
            Color fDark = shade(frontColor, 0.85f), fLight = shade(frontColor, 1.15f);
            GradientPaint frontGrad = new GradientPaint(x, y, fLight, x, y + h, fDark);
            g2d.setPaint(frontGrad);
            PolyDraw.fillRectPoly(g2d, x, y, w, h);
            g2d.setColor(shade(frontColor, 0.55f));
            PolyDraw.drawRectPoly(g2d, x, y, w, h);

            // roof
            if (roofEdge) {
                int eh = Math.max(3, h / 50);
                g2d.setColor(shade(frontColor, 0.5f));
                PolyDraw.fillRectPoly(g2d, x - 1, y - eH(eh), w + 2, eH(eh));
                g2d.setColor(shade(frontColor, 0.35f));
                PolyDraw.drawRectPoly(g2d, x - 1, y - eH(eh), w + 2, eH(eh));
            }
            // antenna
            if (antenna) {
                int ax = x + w / 2, ay = y - (h / 10) - 6;
                g2d.setColor(new Color(60, 60, 60));
                PolyDraw.fillRectPoly(g2d, ax - 1, ay, 2, h / 10 + 6);
                g2d.setColor(new Color(120, 120, 120));
                Plot.line(g2d, ax - 2, ay + 5, ax + 2, ay + 5);
            }
            // shadow on ground (optional)
            if (drawShadow)
                drawCastShadow(g2d, x, y, w, h, lightDirDeg, Math.min(200, h * 0.9), new Color(0, 0, 0));

            // windows
            int marginX = Math.max(6, w / 12), marginY = Math.max(6, h / 12);
            int gapX = Math.max(3, w / 60), gapY = Math.max(3, h / 60);
            Color onColor = new Color(255, 230, 130);
            Color offColor = new Color(40, 60, 80, 180);
            fillWindowGrid(g2d, x, y, w, h, windowCols, windowRows, marginX, marginY, gapX, gapY,
                    onColor, offColor, seedForWindows, windowOnRatio);

            // edge highlights
            g2d.setColor(new Color(255, 255, 255, 25));
            Plot.line(g2d, x + 1, y + 1, x + 1, y + h - 1);
            g2d.setColor(new Color(0, 0, 0, 40));
            Plot.line(g2d, x + w - 1, y + 1, x + w - 1, y + h - 1);
        }

        // สร้างป่า: ต้นใหญ่กลางจอ + ต้นเล็กซ้าย/ขวา
        private void initForest(int width, int height) {
            sideTrees.clear();
            bigTree = null;

            // ต้นใหญ่ตรงกลาง
            // ต้นใหญ่ตรงกลาง — ลำต้นหนาขึ้น + พุ่มใหญ่ขึ้นนิดหน่อย
            float H = (float) (height * 0.40f);
            float W = (float) (width * 0.060f); // หนาขึ้น (เดิม ~0.03)
            float C = (float) (width * 0.115f); // พุ่มใหญ่ขึ้นเล็กน้อย
            bigTree = new Tree(width * 0.50f, H, W, C, 999L);

            // ต้นเล็กด้านข้าง (อย่างละ ~9 ต้น)
            java.util.Random rnd = new java.util.Random(1337L);
            for (int i = 0; i < 9; i++) {
                // ฝั่งซ้าย (0.05..0.45)
                float xL = (float) (width * (0.05 + rnd.nextDouble() * 0.35));
                float hL = (float) (height * (0.14 + rnd.nextDouble() * 0.11));
                float wL = Math.max(2f, (float) (width * (0.008 + rnd.nextDouble() * 0.006)));
                float cL = (float) (width * (0.035 + rnd.nextDouble() * 0.025));
                sideTrees.add(new Tree(xL, hL, wL, cL, rnd.nextLong()));

                // ฝั่งขวา (0.55..0.95)
                float xR = (float) (width * (0.55 + rnd.nextDouble() * 0.40));
                float hR = (float) (height * (0.14 + rnd.nextDouble() * 0.11));
                float wR = Math.max(2f, (float) (width * (0.008 + rnd.nextDouble() * 0.006)));
                float cR = (float) (width * (0.035 + rnd.nextDouble() * 0.025));
                sideTrees.add(new Tree(xR, hR, wR, cR, rnd.nextLong()));
            }
        }

        // วาดทั้งป่า ตาม growT (0..1)
        private void drawForest(Graphics2D g2d, int width, int height, float growT) {
            int groundY = (int) (height * 0.94);

            // <<< กันไม่ให้ลำต้น/ใบทับลงไปใต้พื้น
            java.awt.Shape oldClip = g2d.getClip();
            g2d.setClip(0, 0, width, groundY); // วาดได้ถึงเส้นพื้นพอดี

            Object oldAA = g2d.getRenderingHint(RenderingHints.KEY_ANTIALIASING);
            g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            float bigG = easeOutCubic(Math.min(1f, growT * 1.1f));
            if (bigTree != null) {
                drawTree(g2d, bigTree, groundY, bigG);
                if (bigG >= 0.98f) {
                    drawBlinkingEyes(g2d, bigTree, groundY, bigG, System.currentTimeMillis());
                }
            }
            for (Tree t : sideTrees) {
                float tt = easeOutCubic(Math.max(0f, (growT - 0.10f) / 0.90f));
                drawTree(g2d, t, groundY, tt);
            }

            g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, oldAA);
            g2d.setClip(oldClip); // <<< คืน clip
        }

        // วาดต้นไม้ 1 ต้น: ลำต้น(เส้นหนา) + กิ่ง(เส้นโค้ง) + ใบ(วงกลม)
        // วาดต้นไม้เรียบง่าย: ลำต้นเส้นตรง, กิ่งเส้นตรงรูปตัว Y, ใบกระจายในวงรีรอบยอด
        private void drawTree(Graphics2D g2d, Tree t, int groundY, float g) {
            if (g <= 0f)
                return;

            // ขนาดตามสัดส่วนการโต g (0..1)
            float H = t.h * g; // ความสูงลำต้น
            float W = Math.max(1.5f, t.w * (0.45f + 0.55f * g)); // ความหนาลำต้น
            float C = t.crown * g; // รัศมีพุ่มโดยรวม

            int x = Math.round(t.x);
            int yTop = Math.round(groundY - H);

            // ---------- ลำต้น (เส้นตรง) ----------
            java.awt.Stroke old = g2d.getStroke();
            g2d.setStroke(new java.awt.BasicStroke(W, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
            g2d.setColor(new Color(120, 85, 55));
            PolyDraw.fillThickLine(g2d, x, groundY, x, yTop, W);

            // ---------- กิ่ง (เส้นตรงรูปตัว Y) ----------
            float gb = Math.max(0f, (g - 0.30f) / 0.70f); // เริ่มงอกเมื่อโต ~30%
            if (gb > 0f) {
                int yBranch = Math.round(groundY - H * 0.55f);
                int len = Math.round(H * 0.48f * gb);
                int dx = Math.round(Math.max(W * 2f, (H * 0.25f) * gb));
                float bt = Math.max(1.5f, W * 0.55f * gb); // ความหนากิ่ง
                g2d.setColor(new Color(110, 78, 50));
                PolyDraw.fillThickLine(g2d, x, yBranch, x - dx, yBranch - len, bt); // ซ้าย
                PolyDraw.fillThickLine(g2d, x, yBranch, x + dx, yBranch - len, bt); // ขวา
            }

            // ---------- ใบไม้ (กระจายกว้างขึ้น) ----------
            // เริ่มโผล่เมื่อ g > 0.5 และเพิ่มจำนวนตาม g แบบง่าย ๆ
            // ---------- ใบไม้ (หนามากขึ้น โดยเฉพาะต้นใหญ่) ----------
            float gl = Math.max(0f, (g - 0.50f) / 0.50f);
            if (gl > 0f && C > 1f) {
                java.util.Random rnd = new java.util.Random(t.seed);

                // ต้นใหญ่ = ใบเยอะกว่าเยอะ, ต้นข้าง ๆ เท่าเดิม
                int baseLeaves = (t == bigTree) ? 320 : 60; // ปรับเลขนี้ถ้ายังอยากหนา/บางกว่านี้
                int leaves = Math.max(10, Math.round(baseLeaves * gl));

                // กระจายใน "วงรี" รอบยอด
                double aX = C * (t == bigTree ? 1.10 : 0.95) * (0.9 + 0.2 * gl);
                double aY = C * (t == bigTree ? 0.90 : 0.70) * (0.9 + 0.2 * gl);

                // ---- (เฉพาะต้นใหญ่) ใบชั้นหลัง (เข้มกว่า ใหญ่กว่า) ----
                int backPass = (t == bigTree) ? (int) (leaves * 0.5) : 0;
                for (int i = 0; i < backPass; i++) {
                    double ang = rnd.nextDouble() * Math.PI * 2;
                    double rad = Math.sqrt(rnd.nextDouble());
                    int cx = (int) Math.round(x + Math.cos(ang) * aX * rad);
                    int cy = (int) Math.round(yTop + Math.sin(ang) * aY * rad + C * 0.08);

                    int rrBack = Math.max(4, (int) (C * 0.11 * (0.85 + 0.4 * rnd.nextDouble())));
                    g2d.setColor(new Color(34, 110, 62, (int) (140 * gl)));
                    PolyDraw.fillCircleNGon(g2d, cx, cy, (int) (rrBack * 1.2), LEAF_SIDES);
                }

                // ---- ใบหลัก (ทุกต้น) ----
                for (int i = 0; i < leaves; i++) {
                    double ang = rnd.nextDouble() * Math.PI * 2;
                    double rad = Math.sqrt(rnd.nextDouble()); // กระจายสม่ำเสมอ
                    int cx = (int) Math.round(x + Math.cos(ang) * aX * rad);
                    int cy = (int) Math.round(yTop + Math.sin(ang) * aY * rad + C * 0.08);

                    int rMin = 3;
                    int rMax = (t == bigTree) ? Math.max(7, (int) (C * 0.11)) : Math.max(5, (int) (C * 0.08));
                    int rr = rMin + rnd.nextInt(Math.max(1, rMax - rMin + 1));

                    Color leaf = (rnd.nextBoolean())
                            ? new Color(56, 165, 86, 200)
                            : new Color(46, 145, 74, 185);
                    g2d.setColor(leaf);
                    PolyDraw.fillCircleNGon(g2d, cx, cy, rr, LEAF_SIDES);
                }
            }

            g2d.setStroke(old);
        }

        // วาดตากระพริบบน "ลำต้น" ของต้นใหญ่ (ตาเป็นวงกลม, ไม่ขยับ)
        private void drawBlinkingEyes(Graphics2D g2d, Tree t, int groundY, float g, long now) {
            if (eyeStartMs < 0)
                return; // ยังไม่เริ่มโชว์ตา

            // ขนาดลำต้นเหมือนสูตรใน drawTree(...)
            float H = t.h * g;
            float W = Math.max(1.5f, t.w * (0.45f + 0.55f * g));

            int x = Math.round(t.x);
            int yTop = Math.round(groundY - H);

            // --- ให้ตาอยู่ "บนลำต้น" ชัดเจน (ใต้จุดแยกกิ่ง) ---
            // จุดแยกกิ่งใน drawTree ใช้ 0.55f ⇒ เลือกต่ำกว่านั้นเล็กน้อย เช่น 0.50f
            int eyeY = Math.round(groundY - H * 0.50f);

            // ระยะห่างตาซ้าย-ขวา และรัศมีตา (ต้องไม่ล้ำขอบลำต้น)
            int half = Math.round(W / 2f);
            int spacing = Math.round(W * 0.28f); // ระยะจากกึ่งกลางลำต้น
            int eyeR = Math.round(W * 0.18f); // รัศมีตา (วงกลม)
            eyeR = Math.max(2, Math.min(eyeR, half - spacing - 1)); // กันไม่ให้ล้ำขอบ
            spacing = Math.max(spacing, eyeR + 2);

            int leftX = x - spacing;
            int rightX = x + spacing;

            // ตัดคลิปเฉพาะพื้นที่ลำต้น (กันวาดทับนอกลำต้น)
            java.awt.Shape oldClip = g2d.getClip();
            g2d.setClip(Math.round(x - W / 2f), yTop, Math.round(W), groundY - yTop);

            // เช็กกระพริบ (เปิด/ปิด) — ไม่มีการขยับตำแหน่งตา
            boolean blink = ((now - eyeStartMs) % EYE_PERIOD_MS) < EYE_BLINK_MS;

            Object oldAA = g2d.getRenderingHint(RenderingHints.KEY_ANTIALIASING);
            g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            if (blink) {
                // หลับตา = เส้นหนาแนวนอน
                java.awt.Stroke old = g2d.getStroke();
                g2d.setStroke(new java.awt.BasicStroke(Math.max(2f, W * 0.26f),
                        java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
                g2d.setColor(new Color(70, 55, 40, 220));
                PolyDraw.fillThickLine(g2d, leftX - eyeR, eyeY, leftX + eyeR, eyeY, Math.max(2f, W * 0.26f));
                PolyDraw.fillThickLine(g2d, rightX - eyeR, eyeY, rightX + eyeR, eyeY, Math.max(2f, W * 0.26f));
                g2d.setStroke(old);
            } else {
                // ลืมตา -> วงกลมศูนย์กลาง/รัศมี
                g2d.setColor(new Color(245, 255, 240, 230)); // ตาขาว
                PolyDraw.fillCircleNGon(g2d, leftX, eyeY, eyeR, EYE_SIDES);
                PolyDraw.fillCircleNGon(g2d, rightX, eyeY, eyeR, EYE_SIDES);

                g2d.setColor(new Color(30, 60, 40)); // รูม่านตา
                int pR = Math.max(2, Math.round(eyeR * 0.45f));
                PolyDraw.fillCircleNGon(g2d, leftX, eyeY, pR, EYE_SIDES);
                PolyDraw.fillCircleNGon(g2d, rightX, eyeY, pR, EYE_SIDES);
            }

            g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, oldAA);
            g2d.setClip(oldClip); // คืน clip
        }

        // ease-out นุ่ม ๆ
        private float easeOutCubic(float t) {
            t = clamp01(t);
            return (float) (1.0 - Math.pow(1.0 - t, 3.0));
        }

        // ----------------- Helpers -----------------
        private double wrap(double v, double w) {
            if (v > w)
                return v - w;
            if (v < -w)
                return v + w;
            return v;
        }

        private float clamp01(float v) {
            return v < 0f ? 0f : (v > 1f ? 1f : v);
        }

        private double lerp(double a, double b, double t) {
            return a + t * (b - a);
        }

        private int eH(int v) {
            return v;
        }

        private Color shade(Color c, float f) {
            int r = Math.min(255, Math.round(c.getRed() * f));
            int g = Math.min(255, Math.round(c.getGreen() * f));
            int b = Math.min(255, Math.round(c.getBlue() * f));
            return new Color(r, g, b, c.getAlpha());
        }

        private void drawCastShadow(Graphics2D g2d, int x, int y, int w, int h,
                double dirDeg, double len, Color sc) {
            double rad = Math.toRadians(dirDeg);
            int dx = (int) Math.round(Math.cos(rad) * len), dy = (int) Math.round(Math.sin(rad) * len);
            Polygon p = new Polygon();
            p.addPoint(x, y + h);
            p.addPoint(x + w, y + h);
            p.addPoint(x + w + dx, y + h + dy);
            p.addPoint(x + dx, y + h + dy);
            g2d.setColor(new Color(sc.getRed(), sc.getGreen(), sc.getBlue(), 80));
            g2d.fillPolygon(p);
        }

        private void fillWindowGrid(Graphics2D g2d, int x, int y, int w, int h,
                int cols, int rows, int mx, int my, int gx, int gy,
                Color on, Color off, long seed, float onRatio) {
            if (cols <= 0 || rows <= 0)
                return;
            int availW = w - mx * 2 - gx * (cols - 1), availH = h - my * 2 - gy * (rows - 1);
            if (availW <= 0 || availH <= 0)
                return;
            int winW = Math.max(2, availW / cols), winH = Math.max(2, availH / rows);
            java.util.Random rnd = new java.util.Random(seed);
            GradientPaint glass = new GradientPaint(0, y, new Color(255, 255, 255, 30), 0, y + h,
                    new Color(255, 255, 255, 0));
            for (int r = 0; r < rows; r++)
                for (int c = 0; c < cols; c++) {
                    int wx = x + mx + c * (winW + gx), wy = y + my + r * (winH + gy);
                    if (wx + winW > x + w || wy + winH > y + h)
                        continue;
                    boolean onLamp = rnd.nextFloat() < onRatio;
                    g2d.setColor(onLamp ? on : off);
                    PolyDraw.fillRectPoly(g2d, wx, wy, winW, winH);
                    g2d.setPaint(glass);
                    PolyDraw.fillRectPoly(g2d, wx, wy, winW, winH);
                    g2d.setColor(new Color(0, 0, 0, 40));
                    PolyDraw.drawRectPoly(g2d, wx, wy, winW, winH);
                }
        }

    }

    // ============================ Texture Tools ==============================
    private static BufferedImage generateSeamlessEarthAlbedoTexture(int width, int height, long seed) {
        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        ValueNoise3D elevationNoise = new ValueNoise3D(128, seed);
        ValueNoise3D moistureNoise = new ValueNoise3D(128, seed * 2);
        double scale = 3.0; // ขนาดทวีป

        for (int j = 0; j < height; j++)
            for (int i = 0; i < width; i++) {
                double angle = 2.0 * Math.PI * i / width;
                double x3d = Math.cos(angle), z3d = Math.sin(angle);
                double y3d = ((double) j / height - 0.5) * 2.0;

                double elevation = fbm3D(elevationNoise, x3d * scale, y3d * scale, z3d * scale, 7);
                double moisture = fbm3D(moistureNoise, x3d, y3d, z3d, 5);

                double landThresh = 0.5;
                boolean isLand = elevation > landThresh;
                int r = 0, g = 0, b = 0;

                if (isLand) {
                    double m = (elevation - landThresh) / (1.0 - landThresh);
                    if (m < 0.08) {
                        r = 210;
                        g = 180;
                        b = 140;
                    } // ชายหาด
                    else if (moisture < 0.35 && m < 0.8) {
                        r = 200;
                        g = 160;
                        b = 110;
                    } // ดินแห้ง
                    else if (m < 0.4) {
                        r = 60;
                        g = 120;
                        b = 60;
                    } // ป่า
                    else if (m < 0.75) {
                        r = 100;
                        g = 110;
                        b = 70;
                    } // ทุ่งหญ้า
                    else {
                        double t = (m - 0.75) / 0.25; // ไล่โทนหิมะ
                        r = (int) lerp(130, 240, t);
                        g = (int) lerp(120, 240, t);
                        b = (int) lerp(110, 245, t);
                    }
                } else {
                    if (elevation > landThresh - 0.02) {
                        r = 20;
                        g = 140;
                        b = 150;
                    } // น้ำตื้น
                    else {
                        double m = elevation / landThresh;
                        r = (int) lerp(10, 20, m);
                        g = (int) lerp(40, 90, m);
                        b = (int) lerp(100, 160, m);
                    }
                }
                int argb = (255 << 24) | (r << 16) | (g << 8) | b;
                img.setRGB(i, j, argb);
            }
        return img;
    }

    private static BufferedImage generateSeamlessCloudTexture(int width, int height, long seed) {
        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        ValueNoise3D cloudNoise = new ValueNoise3D(256, seed);

        double cloudScale = 6.0; // ความละเอียดก้อนเมฆ
        double coverage = 0.6; // เกณฑ์เกิดเมฆ
        double sharpness = 0.15; // ฟุ้งขอบ

        for (int j = 0; j < height; j++)
            for (int i = 0; i < width; i++) {
                double angle = 2.0 * Math.PI * i / width;
                double x3d = Math.cos(angle), z3d = Math.sin(angle);
                double yCoord = (double) j / height;

                double n = fbm3D(cloudNoise, x3d * cloudScale, yCoord * cloudScale, z3d * cloudScale, 6);
                double alpha = smoothstep(coverage, coverage + sharpness, n);

                if (alpha > 0) {
                    int a = clamp((int) (alpha * 255 * (0.8 + n * 0.2)));
                    int color = (a << 24) | 0xFFFFFF;
                    img.setRGB(i, j, color);
                }
            }
        return img;
    }

    // =============================== Utils ===================================
    private static double smoothstep(double e0, double e1, double x) {
        x = clamp((x - e0) / (e1 - e0), 0.0, 1.0);
        return x * x * (3.0 - 2.0 * x);
    }

    private static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    private static int clamp(int v) {
        return v < 0 ? 0 : (v > 255 ? 255 : v);
    }

    private static double lerp(double a, double b, double t) {
        return a + t * (b - a);
    }

    private static double fbm3D(ValueNoise3D vn, double x, double y, double z, int octaves) {
        double t = 0, f = 1, a = 1, m = 0;
        for (int i = 0; i < octaves; i++) {
            t += vn.noise(x * f, y * f, z * f) * a; // รวมชั้น noise
            m += a;
            a *= 0.5;
            f *= 2; // ลดแอมป์/เพิ่มความถี่
        }
        return t / m;
    }

    // ============================ ValueNoise3D ================================
    static class ValueNoise3D {
        private final double[][][] grid;
        private final int size;

        public ValueNoise3D(int size, long seed) {
            this.size = size;
            grid = new double[size + 1][size + 1][size + 1];
            Random rand = new Random(seed);
            for (int z = 0; z <= size; z++)
                for (int y = 0; y <= size; y++)
                    for (int x = 0; x <= size; x++)
                        grid[x][y][z] = rand.nextDouble();
        }

        public double noise(double x, double y, double z) {
            int xi = (int) Math.floor(x) % size;
            if (xi < 0)
                xi += size;
            int yi = (int) Math.floor(y) % size;
            if (yi < 0)
                yi += size;
            int zi = (int) Math.floor(z) % size;
            if (zi < 0)
                zi += size;

            double xf = x - Math.floor(x);
            double yf = y - Math.floor(y);
            double zf = z - Math.floor(z);

            double u = fade(xf), v = fade(yf), w = fade(zf);

            double c00 = lerp(grid[xi][yi][zi], grid[(xi + 1) % size][yi][zi], u);
            double c01 = lerp(grid[xi][yi][(zi + 1) % size], grid[(xi + 1) % size][yi][(zi + 1) % size], u);
            double c10 = lerp(grid[xi][(yi + 1) % size][zi], grid[(xi + 1) % size][(yi + 1) % size][zi], u);
            double c11 = lerp(grid[xi][(yi + 1) % size][(zi + 1) % size],
                    grid[(xi + 1) % size][(yi + 1) % size][(zi + 1) % size], u);

            double c0 = lerp(c00, c10, v);
            double c1 = lerp(c01, c11, v);
            return lerp(c0, c1, w);
        }

        private double fade(double t) {
            return t * t * (3 - 2 * t);
        }

        private double lerp(double a, double b, double t) {
            return a + t * (b - a);
        }
    }

    // ================================= Main ==================================
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            JFrame frame = new JFrame("NEW WORLD");
            frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
            frame.add(new AnimeEarthTilted());
            frame.setSize(600, 600);
            frame.setLocationRelativeTo(null);
            frame.setVisible(true);
        });
    }
}
