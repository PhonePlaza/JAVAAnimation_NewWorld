import javax.swing.*;
import java.awt.*;
import java.awt.event.ActionEvent; // ใช้กับ ActionListener (เหตุการณ์จาก Timer)
import java.awt.event.ActionListener;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.util.Random;

public class NewWorld extends JPanel {

    private int scene = 0; // 0=โลก, 1=ฉากใหม่

    // สร้าง scene objects
    private Scene0 scene0;
    private Scene1 scene1;

    public NewWorld() {
        setPreferredSize(new Dimension(600, 600));// กำหนดขนาดหน้าจอ
        setBackground(Color.BLACK); // ตั้งสีพื้นหลังเป็นสีดำ

        // สร้าง scene 0 และ scene 1 แยกกันทำงาน
        scene0 = new Scene0();
        scene1 = new Scene1();

        // สร้าง Timer ที่จะทำงานทุก ๆ 16 มิลลิวินาที
        Timer timer = new Timer(16, new ActionListener() {
            public void actionPerformed(ActionEvent e) {
                if (scene == 0) {
                    scene0.update();
                    if (scene0.isFinished()) {
                        scene = 1;
                    }
                } else if (scene == 1) {
                    scene1.update();
                }
                repaint(); // สั่งให้หน้าจอวาดใหม่ (เรียก paintComponent)
            }
        });
        timer.start();
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g); // เคลียร์พื้นหลังด้วยสีที่ตั้งไว้ (Color.BLACK)

        Graphics2D g2 = (Graphics2D) g.create(); // g.create การเปลี่ยนแปลงจะไม่เกี่ยวกับ g เดิม
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        if (scene == 0) {
            scene0.draw(g2, getWidth(), getHeight());
        } else if (scene == 1) {
            scene1.draw(g2, getWidth(), getHeight());
            scene1.drawBuildings(g2, getWidth(), getHeight());

        }
    }

    // ---------------- Scene 0 ----------------
    private class Scene0 {
        private double angle = 0; // เก็บค่ามุมการหมุนปัจจุบันของโลก (เริ่มจาก 0)
        private BufferedImage earthTexture; // เก็บ texture ของโลก
        private long seed = System.currentTimeMillis(); // seed สำหรับ noise

        private enum GlowState {
            GROW, HOLD, FADE, AFTER_FADE, DONE
        }

        private GlowState glowState = GlowState.GROW;
        private float greenGlowRadius = 0f; // รัศมีแสงสีเขียว (unit เป็นพิกเซล)
        private boolean glowGrowing = true; // สถานะว่าแสงกำลังขยายหรือหด
        private float greenGlowAlpha = 0.2f; // เริ่มโปร่งใส 20%
        private int holdCounter = 0;
        private int afterFadeCounter = 0; // ใช้รอหลัง FADE

        private float zoom = 1.0f; // ค่า zoom เริ่มต้น
        private boolean zoomingIn = true; // สถานะ zoom in หรือ out

        public Scene0() {
            // สร้าง texture โลก
            earthTexture = generateEarthTexture(200, seed);
        }

        public void update() {
            angle += 1;
            if (angle >= 360)
                angle -= 360;

            switch (glowState) {
                case GROW:
                    greenGlowRadius += 1f;
                    if (greenGlowRadius > 110) {
                        glowState = GlowState.HOLD;
                        holdCounter = 60; // ค้างไว้ 30 frame ≈ 0.5 วินาที
                    }
                    break;
                case HOLD:
                    holdCounter--;
                    if (holdCounter <= 0) {
                        glowState = GlowState.FADE;
                    }
                    break;
                case FADE:
                    greenGlowAlpha -= 0.01f;
                    if (greenGlowAlpha <= 0f) {
                        greenGlowAlpha = 0f;
                        glowState = GlowState.AFTER_FADE;
                        afterFadeCounter = 30;
                    }
                    break;
                case AFTER_FADE:
                    afterFadeCounter--;
                    if (afterFadeCounter <= 0) {
                        glowState = GlowState.DONE;
                    }
                    break;
                case DONE:
                    break;
            }

            // ซูมจอในขณะที่แสงสีเขียวขยาย
            if (glowState != GlowState.DONE && greenGlowRadius > 10) {
                if (zoomingIn) {
                    zoom += 0.01f;
                    if (zoom >= 4.0f) {
                        zoomingIn = false;
                    }
                }
            }
        }

        public void draw(Graphics2D g2, int width, int height) {
            int cx = width / 2;
            int cy = height / 2;

            g2.translate(cx, cy);
            g2.rotate(Math.toRadians(angle));

            // --- ใช้ zoom ---
            g2.scale(zoom, zoom);

            // วาดโลกจาก texture โดยให้จุดศูนย์กลางอยู่ที่ (0,0)
            int r = earthTexture.getWidth() / 2;
            g2.drawImage(earthTexture, -r, -r, null);

            if (glowState != GlowState.DONE) {
                g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, greenGlowAlpha));
                g2.setColor(new Color(0, 255, 0)); // สีเขียวสด
                int diameter = (int) (greenGlowRadius * 2);
                g2.fillOval(-(int) greenGlowRadius, -(int) greenGlowRadius, diameter, diameter);
            }
        }

        public boolean isFinished() {
            return glowState == GlowState.DONE;
        }
    }

    // ---------------- Scene 1 ----------------
    private class Scene1 {
        // = ตัวแปรสำหรับเมฆ =
        private double cloudOffsetBack = 0; // ตำแหน่งเลื่อนของเมฆชั้นหลัง
        private double cloudOffsetFront = 0; // ตำแหน่งเลื่อนของเมฆชั้นหน้า

        private double cloudSpeedBack = 0.2; // ความเร็วเมฆชั้นหลัง (ช้า)
        private double cloudSpeedFront = 0.5; // ความเร็วเมฆชั้นหน้า (เร็วกว่า)

        public void update() {
            // อัปเดตตำแหน่งเมฆ
            cloudOffsetBack += cloudSpeedBack;
            cloudOffsetFront += cloudSpeedFront;

            // วนกลับเมื่อเมฆลอยพ้นจอ (ความกว้างจอ 800 px)
            if (cloudOffsetBack > 800)
                cloudOffsetBack = -800;
            if (cloudOffsetFront > 800)
                cloudOffsetFront = -800;

            // อัปเดต object อื่นๆ ของ Scene1 ตามปกติ
        }

        public void draw(Graphics2D g2, int width, int height) {
            // วาดฉากท้องฟ้า + เมฆ
            drawSkyScene(g2, width, height);
        }

        // ---------------- ฟังก์ชันวาดฉากท้องฟ้า ----------------
        private void drawSkyScene(Graphics2D g2d, int width, int height) {
            drawSky(g2d, width, height); // วาดพื้นหลังท้องฟ้า
            drawClouds(g2d, width, height, true); // วาดเมฆชั้นหลัง (จางกว่า)
            drawClouds(g2d, width, height, false); // วาดเมฆชั้นหน้า (เข้มกว่า)
        }

        // วาดพื้นหลังท้องฟ้าด้วยการไล่สีจากบนลงล่าง
        private void drawSky(Graphics2D g2d, int width, int height) {
            Color topColor = new Color(70, 130, 220); // สีฟ้าเข้มด้านบน
            Color bottomColor = new Color(135, 206, 250); // สีฟ้าอ่อนด้านล่าง

            // สร้าง GradientPaint ไล่สีจากด้านบน (y=0) ลงไปด้านล่าง (y=height)
            GradientPaint skyGradient = new GradientPaint(
                    0, 0, topColor, // จุดเริ่มไล่สี (บนสุด)
                    0, height, bottomColor // จุดสิ้นสุดไล่สี (ล่างสุด)
            );

            g2d.setPaint(skyGradient); // ตั้งค่าแปรงเป็นการไล่สี
            g2d.fillRect(0, 0, width, height); // วาดสี่เหลี่ยมเต็มจอเป็นท้องฟ้า
        }

        // วาดกลุ่มเมฆ (ชั้นหลังหรือชั้นหน้า)

        private void drawClouds(Graphics2D g2d, int width, int height, boolean isBackground) {
            if (isBackground) {
                // เมฆชั้นหลัง
                // เมฆชั้นหลัง (แก้ไขเพิ่มก้อนและปรับตำแหน่ง)
                createCloudCluster(
                        g2d,
                        new Color(255, 255, 255, 200),
                        new int[][] {
                                {
                                        (int) ((width * 0.35) + cloudOffsetBack), // x เริ่มใกล้ซ้ายจอ (35%)
                                        (int) (height * 0.22), // y เลื่อนลงมา (22%)
                                        (int) (width * 0.12), // กว้าง 12%
                                        (int) (height * 0.06) // สูง 12%
                                },
                                {
                                        (int) ((width * 0.40) + cloudOffsetBack),
                                        (int) (height * 0.20),
                                        (int) (width * 0.10),
                                        (int) (height * 0.05)
                                },
                                // เพิ่มเมฆก้อนใหม่ ชั้นหลัง
                                {
                                        (int) ((width * 0.43) + cloudOffsetBack),
                                        (int) (height * 0.18),
                                        (int) (width * 0.15),
                                        (int) (height * 0.07)
                                }
                        });

            } else {
                // เมฆชั้นหน้า
                createCloudCluster(
                        g2d,
                        new Color(255, 255, 255, 230),
                        new int[][] {
                                {
                                        (int) ((width * 0.65) + cloudOffsetFront),
                                        (int) (height * 0.1),
                                        (int) (width * 0.3),
                                        (int) (height * 0.2)
                                },
                                {
                                        (int) ((width * 0.75) + cloudOffsetFront), (int) (height * 0.05),
                                        (int) (width * 0.25), (int) (height * 0.15) },

                                // ------- ------- ก้อนเมฆใหญ่อีกก้อน ------- -------
                                {
                                        (int) ((width * 0.2) + cloudOffsetFront), // x เริ่มใกล้ซ้ายจอ (20%)
                                        (int) (height * 0.04), // y เลื่อนลงมา (3%)
                                        (int) (width * 0.3), // กว้าง 30%
                                        (int) (height * 0.18) // สูง 18%
                                },
                                {
                                        (int) ((width * 0.04) + cloudOffsetFront),
                                        (int) (height * 0.01),
                                        (int) (width * 0.2),
                                        (int) (height * 0.1)
                                },
                                {
                                        (int) ((width * 0.1) + cloudOffsetFront),
                                        (int) (height * 0.03),
                                        (int) (width * 0.3),
                                        (int) (height * 0.18)
                                },

                                // ------- ------- ก้อนเมฆใหญ่ (ก้อนนี้ชิดซ้ายจอ) ------- -------
                                {
                                        (int) ((width * 0.05) + cloudOffsetFront), // x เริ่มใกล้ซ้ายจอ (5%)
                                        (int) (height * 0.25), // y เลื่อนลงมา (25%)
                                        (int) (width * 0.25), // กว้าง 25%
                                        (int) (height * 0.12) // สูง 12%
                                },
                                {
                                        (int) ((width * 0.15) + cloudOffsetFront), // x ถัดมาขวาหน่อย (15%)
                                        (int) (height * 0.22), // y เลื่อนลงมา (22%)
                                        (int) (width * 0.18), // กว้าง 18%
                                        (int) (height * 0.10) // สูง 10%
                                },
                                {
                                        (int) ((width * 0.00) + cloudOffsetFront), // x เริ่มซ้ายสุด (0%)
                                        (int) (height * 0.28), // y เลื่อนลงมาอีก (28%)
                                        (int) (width * 0.15), // กว้าง 15%
                                        (int) (height * 0.08) // สูง 8%
                                }

                        });
            }
        }

        // สร้างกลุ่มเมฆจากวงรีหลายวงรวมกัน
        private void createCloudCluster(Graphics2D g2d, Color color, int[][] ellipses) {
            java.awt.geom.Area cloudArea = new java.awt.geom.Area();
            for (int[] e : ellipses) {
                cloudArea.add(new java.awt.geom.Area(
                        new java.awt.geom.Ellipse2D.Double(e[0], e[1], e[2], e[3])));
            }

            // ใช้ Gradient แบบรัศมีให้ขอบจางลง
            Rectangle bounds = cloudArea.getBounds();
            RadialGradientPaint gradient = new RadialGradientPaint(
                    new Point2D.Double(bounds.getCenterX(), bounds.getCenterY()),
                    (float) bounds.width / 2,
                    new float[] { 0f, 1f },
                    new Color[] {
                            new Color(255, 255, 255, color.getAlpha()), // ขาวกลาง
                            new Color(255, 255, 255, 0) // โปร่งใสขอบ
                    });

            g2d.setPaint(gradient);
            g2d.fill(cloudArea);
        }

        // ===== Helper: สีเข้ม/อ่อน =====
        private Color shade(Color c, float factor) {
            factor = Math.max(0f, factor);
            int r = Math.min(255, Math.round(c.getRed() * factor));
            int g = Math.min(255, Math.round(c.getGreen() * factor));
            int b = Math.min(255, Math.round(c.getBlue() * factor));
            return new Color(r, g, b, c.getAlpha());
        }

        // ===== Helper: วาดเงาตึกแบบเรียบง่าย =====
        private void drawCastShadow(Graphics2D g2d, int baseX, int baseY, int width, int height,
                double dirDeg, double length, Color shadowColor) {
            double rad = Math.toRadians(dirDeg);
            int dx = (int) Math.round(Math.cos(rad) * length);
            int dy = (int) Math.round(Math.sin(rad) * length);

            Polygon p = new Polygon();
            // ฐานตึก (พื้น) -> ดันไปตามทิศเป็นสี่เหลี่ยมขนมเปียกปูน
            p.addPoint(baseX, baseY + height);
            p.addPoint(baseX + width, baseY + height);
            p.addPoint(baseX + width + dx, baseY + height + dy);
            p.addPoint(baseX + dx, baseY + height + dy);

            g2d.setColor(new Color(shadowColor.getRed(), shadowColor.getGreen(), shadowColor.getBlue(), 80));
            g2d.fillPolygon(p);
        }

        // ===== Helper: วาดกริดหน้าต่าง (ป้องกันทะลุขอบ) =====
        private void fillWindowGrid(Graphics2D g2d,
                int x, int y, int w, int h,
                int cols, int rows,
                int marginX, int marginY,
                int gapX, int gapY,
                Color onColor, Color offColor,
                long seed, float onRatio) {
            if (cols <= 0 || rows <= 0)
                return;

            int availW = w - marginX * 2 - gapX * (cols - 1);
            int availH = h - marginY * 2 - gapY * (rows - 1);
            if (availW <= 0 || availH <= 0)
                return;

            int winW = Math.max(2, availW / cols);
            int winH = Math.max(2, availH / rows);

            java.util.Random rnd = new java.util.Random(seed);

            // ไล่แสงแนวตั้งในกระจกเล็กน้อย
            GradientPaint glass = new GradientPaint(0, y, new Color(255, 255, 255, 30),
                    0, y + h, new Color(255, 255, 255, 0));

            for (int r = 0; r < rows; r++) {
                for (int c = 0; c < cols; c++) {

                    int wx = x + marginX + c * (winW + gapX);
                    int wy = y + marginY + r * (winH + gapY);

                    // clamp กันทะลุขอบ
                    if (wx + winW > x + w)
                        continue;
                    if (wy + winH > y + h)
                        continue;

                    boolean on = rnd.nextFloat() < onRatio;

                    // พื้นหน้าต่าง (เปิด/ปิด)
                    g2d.setColor(on ? onColor : offColor);
                    g2d.fillRect(wx, wy, winW, winH);

                    // เงาขอบในกระจก
                    g2d.setPaint(glass);
                    g2d.fillRect(wx, wy, winW, winH);

                    // กรอบหน้าต่าง
                    g2d.setColor(new Color(0, 0, 0, 40));
                    g2d.drawRect(wx, wy, winW, winH);
                }
            }
        }

        // ===== Template ตึกสมจริง (มีด้านข้าง+เฉด+หน้าต่าง) =====
        private void drawBuilding(Graphics2D g2d,
                int x, int y, int w, int h,
                Color frontColor,
                int windowCols, int windowRows,
                int sideDepth, // ความลึกด้านข้าง (px) 0 = ไม่มี
                boolean roofEdge, // มีขอบดาดฟ้าไหม
                boolean antenna, // ใส่เสาอากาศไหม
                double lightDirDeg, // ทิศแสง (องศา 0=ขวา 90=ลง)
                float windowOnRatio, // อัตราไฟเปิด 0..1
                long seedForWindows) {

            // 1) ไลท์/เงาโดยรวมหน้าตึก
            Color frontDark = shade(frontColor, 0.85f);
            Color frontLight = shade(frontColor, 1.15f);
            GradientPaint frontGrad = new GradientPaint(x, y, frontLight,
                    x, y + h, frontDark);

            // 2) ด้านข้าง (ถ้ามีความลึก)
            if (sideDepth > 0) {
                Color sideColorTop = shade(frontColor, 0.75f);
                Color sideColorBot = shade(frontColor, 0.6f);
                Polygon side = new Polygon();
                side.addPoint(x + w, y);
                side.addPoint(x + w + sideDepth, y + sideDepth / 2);
                side.addPoint(x + w + sideDepth, y + h + sideDepth / 2);
                side.addPoint(x + w, y + h);

                GradientPaint sideGrad = new GradientPaint(x + w, y, sideColorTop,
                        x + w + sideDepth, y + h, sideColorBot);
                g2d.setPaint(sideGrad);
                g2d.fillPolygon(side);
            }

            // 3) หน้าตึก (ด้านหน้า)
            g2d.setPaint(frontGrad);
            g2d.fillRect(x, y, w, h);
            g2d.setColor(shade(frontColor, 0.55f));
            g2d.drawRect(x, y, w, h);

            // 4) ขอบดาดฟ้า (option)
            if (roofEdge) {
                int edgeH = Math.max(3, h / 50);
                g2d.setColor(shade(frontColor, 0.5f));
                g2d.fillRect(x - 1, y - edgeH, w + 2, edgeH);
                g2d.setColor(shade(frontColor, 0.35f));
                g2d.drawRect(x - 1, y - edgeH, w + 2, edgeH);
            }

            // 5) เสาอากาศ (option)
            if (antenna) {
                int ax = x + w / 2;
                int ay = y - (h / 10) - 6;
                g2d.setColor(new Color(60, 60, 60));
                g2d.fillRect(ax - 1, ay, 2, h / 10 + 6);
                g2d.setColor(new Color(120, 120, 120));
                g2d.drawLine(ax - 2, ay + 5, ax + 2, ay + 5);
            }

            // 6) เงาตกพื้น (ดูทิศแสง)
            // สมมติพื้นอยู่แถวๆ y+h
            drawCastShadow(g2d, x, y, w, h, lightDirDeg, Math.min(200, h * 0.9), new Color(0, 0, 0));

            // 7) หน้าต่าง (กันทะลุ + สุ่มไฟ)
            int marginX = Math.max(6, w / 12);
            int marginY = Math.max(6, h / 12);
            int gapX = Math.max(3, w / 60);
            int gapY = Math.max(3, h / 60);

            Color onColor = new Color(255, 230, 130); // สีไฟเปิด
            Color offColor = new Color(40, 60, 80, 180); // กระจกมืด

            fillWindowGrid(g2d, x, y, w, h,
                    windowCols, windowRows,
                    marginX, marginY, gapX, gapY,
                    onColor, offColor,
                    seedForWindows, windowOnRatio);

            // 8) ไฮไลต์ขอบซ้าย/ขวาให้มีมิติ
            g2d.setColor(new Color(255, 255, 255, 25));
            g2d.drawLine(x + 1, y + 1, x + 1, y + h - 1);
            g2d.setColor(new Color(0, 0, 0, 40));
            g2d.drawLine(x + w - 1, y + 1, x + w - 1, y + h - 1);
        }

        // ===== ตัวอย่างการใช้งานใน drawBuildings(...) =====
        private void drawBuildings(Graphics2D g2d, int width, int height) {
            // ระยะฟ้า/หมอก (ทำให้ไกลจางลงนิด)
            Composite old = g2d.getComposite();

            // ฉากหลัง (ชั้นไกล)
            g2d.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.85f));
            drawBuilding(g2d,
                    (int) (width * 0.08), (int) (height * 0.54),
                    (int) (width * 0.14), (int) (height * 0.40),
                    new Color(170, 180, 205),
                    4, 7,
                    (int) (width * 0.03),
                    true, false,
                    120, // แสงเฉียงลงขวา
                    0.35f, // เปิดไฟ ~35%
                    1001L);

            // ชั้นกลาง
            g2d.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.95f));
            drawBuilding(g2d,
                    (int) (width * 0.26), (int) (height * 0.50),
                    (int) (width * 0.16), (int) (height * 0.45),
                    new Color(145, 155, 185),
                    4, 8,
                    (int) (width * 0.04),
                    true, true,
                    120,
                    0.25f,
                    2002L);

            // ชั้นหน้า (คมชัดสุด)
            g2d.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 1.0f));
            drawBuilding(g2d,
                    (int) (width * 0.46), (int) (height * 0.58),
                    (int) (width * 0.20), (int) (height * 0.36),
                    new Color(120, 130, 165),
                    5, 7,
                    (int) (width * 0.05),
                    true, false,
                    120,
                    0.18f,
                    3003L);

            g2d.setComposite(old);

            // พื้นถนน (แตะความสมจริงด้วยเส้นขอบ)
            int groundY = (int) (height * 0.94);
            g2d.setColor(new Color(40, 45, 55));
            g2d.fillRect(0, groundY, width, height - groundY);
            g2d.setColor(new Color(255, 255, 255, 40));
            g2d.drawLine(0, groundY, width, groundY);
        }

    }

    // ---------- generate earth texture Credit : ChatGPT ----------
    private BufferedImage generateEarthTexture(int size, long seed) {
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        ValueNoise vn = new ValueNoise(128, seed);

        // light direction (ใน world-space ของ sphere) เอียงไปทางซ้ายบนเล็กน้อย
        double lx = -0.3, ly = -0.4, lz = 1.0;
        double lLen = Math.sqrt(lx * lx + ly * ly + lz * lz);
        lx /= lLen;
        ly /= lLen;
        lz /= lLen;

        int cx = size / 2;
        double invC = 1.0 / cx;

        for (int j = 0; j < size; j++) {
            for (int i = 0; i < size; i++) {
                double dx = (i - cx) * invC; // -1..1
                double dy = (j - cx) * invC; // -1..1
                double r2 = dx * dx + dy * dy;
                if (r2 > 1.0) {
                    img.setRGB(i, j, 0); // โปร่งใสนอกทรงกลม
                    continue;
                }
                double dz = Math.sqrt(Math.max(0.0, 1.0 - r2)); // ค่า z ของผิว sphere

                // sample noise สำหรับสร้างทวีป/ทะเล
                double scale = 2.6;
                double nx = dx * scale + 100.0;
                double ny = dy * scale + 200.0;
                double n = fbm(vn, nx * 1.2, ny * 1.2, 5);

                // clouds (noise ความถี่สูง)
                double cloud = fbm(vn, nx * 3.0, ny * 3.0, 4);

                // land threshold
                double landThresh = 0.48;
                boolean isLand = n > landThresh;

                int r = 0, g = 0, b = 0;
                if (isLand) {
                    double m = (n - landThresh) / (1.0 - landThresh);
                    m = Math.max(0.0, Math.min(1.0, m));
                    int r0 = 100, g0 = 140, b0 = 80; // สีเขียว
                    int r1 = 160, g1 = 120, b1 = 70; // สีน้ำตาล
                    r = (int) lerp(r0, r1, m);
                    g = (int) lerp(g0, g1, m);
                    b = (int) lerp(b0, b1, m);
                } else {
                    double m = n;
                    int r0 = 10, g0 = 40, b0 = 100; // น้ำเงินเข้ม
                    int r1 = 20, g1 = 90, b1 = 160; // น้ำเงินอ่อน
                    r = (int) lerp(r0, r1, m);
                    g = (int) lerp(g0, g1, m);
                    b = (int) lerp(b0, b1, m);
                }

                // แสงเงา Lambertian
                double ndotl = Math.max(0.0, dx * lx + dy * ly + dz * lz);
                double ambient = 0.35;
                double shade = ambient + 0.65 * ndotl;

                // specular highlight
                double viewZ = 1.0;
                double hx = lx;
                double hy = ly;
                double hz = lz + viewZ;
                double hlen = Math.sqrt(hx * hx + hy * hy + hz * hz);
                hx /= hlen;
                hy /= hlen;
                hz /= hlen;
                double spec = Math.pow(Math.max(0.0, dx * hx + dy * hy + dz * hz), 30);

                // rim light
                double viewDot = dz;
                double rim = Math.pow(1.0 - viewDot, 3.0) * 0.5;

                double dr = (r * shade + 255 * spec + 30 * rim);
                double dg = (g * shade + 255 * spec + 60 * rim);
                double db = (b * shade + 255 * spec + 120 * rim);

                // cloud overlay
                double cloudAlpha = Math.max(0.0, cloud - 0.55);
                dr = lerp(dr, 255, cloudAlpha * 0.6);
                dg = lerp(dg, 255, cloudAlpha * 0.6);
                db = lerp(db, 255, cloudAlpha * 0.6);

                int ai = 255;
                int rr = clamp((int) dr);
                int gg = clamp((int) dg);
                int bb = clamp((int) db);

                int argb = (ai << 24) | (rr << 16) | (gg << 8) | bb;
                img.setRGB(i, j, argb);
            }
        }
        return img;
    }

    // fbm function Credit : ChatGPT
    private double fbm(ValueNoise vn, double x, double y, int octaves) {
        double total = 0, frequency = 1, amplitude = 1, maxValue = 0;
        for (int i = 0; i < octaves; i++) {
            total += vn.noise(x * frequency, y * frequency) * amplitude;
            maxValue += amplitude;
            amplitude *= 0.5;
            frequency *= 2;
        }
        return total / maxValue;
    }

    private double lerp(double a, double b, double t) {
        return a + t * (b - a);
    }

    private int clamp(int v) {
        return v < 0 ? 0 : (v > 255 ? 255 : v);
    }

    // ValueNoise class Credit : ChatGPT
    static class ValueNoise {
        private final double[][] grid;
        private final int size;

        public ValueNoise(int size, long seed) {
            this.size = size;
            grid = new double[size + 1][size + 1];
            Random rand = new Random(seed);
            for (int y = 0; y <= size; y++) {
                for (int x = 0; x <= size; x++) {
                    grid[x][y] = rand.nextDouble();
                }
            }
        }

        public double noise(double x, double y) {
            int xi = ((int) Math.floor(x)) % size;
            int yi = ((int) Math.floor(y)) % size;
            if (xi < 0)
                xi += size;
            if (yi < 0)
                yi += size;
            double xf = x - Math.floor(x);
            double yf = y - Math.floor(y);

            double topLeft = grid[xi][yi];
            double topRight = grid[(xi + 1) % size][yi];
            double bottomLeft = grid[xi][(yi + 1) % size];
            double bottomRight = grid[(xi + 1) % size][(yi + 1) % size];

            double u = fade(xf);
            double v = fade(yf);

            double lerpTop = lerp(topLeft, topRight, u);
            double lerpBottom = lerp(bottomLeft, bottomRight, u);
            return lerp(lerpTop, lerpBottom, v);
        }

        private double fade(double t) {
            return t * t * (3 - 2 * t);
        }

        private double lerp(double a, double b, double t) {
            return a + t * (b - a);
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            JFrame f = new JFrame("New World");
            f.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
            f.setContentPane(new NewWorld());
            f.pack();
            f.setLocationRelativeTo(null);
            f.setVisible(true);
        });
    }
}
