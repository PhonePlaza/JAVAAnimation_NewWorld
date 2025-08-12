

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import java.util.Random;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

/**
 * A JPanel that displays a multi-scene animation.
 * Scene 1: An animation of a green energy wave washing over a procedural planet,
 *          using a texture style from a different version ("Code 1").
 * Scene 2: A static view of a sky with clouds.
 */
public class AnimeEarthTilted extends JPanel {

    //=========================================================================
    // Constants
    //=========================================================================

    // --- Scene & Animation Constants ---
    private static final int SCENE_EARTH = 1;
    private static final int SCENE_SKY = 2;
    private static final long SPREAD_DURATION_MS = 1000;
    private static final long FADE_DURATION_MS = 800;
    private static final int TIMER_DELAY_MS = 16; // Approx. 60 FPS

    // --- Earth Scene Constants ---
    private static final double EARTH_TILT_DEGREES = 9.8;
    private static final double EARTH_DIAMETER_SCALE = 3.0;
    private static final double EARTH_Y_OFFSET_SCALE = 0.133;
    private static final Color SPACE_COLOR = new Color(5, 5, 40);

    // --- Sky Scene Constants ---
    private static final Color SKY_TOP_COLOR = new Color(70, 130, 220);
    private static final Color SKY_BOTTOM_COLOR = new Color(135, 206, 250);

    // --- Texture Generation Constants ---
    private static final long EARTH_SEED = 63666L;
    private static final long CLOUD_SEED = 98765L;
    private static final int TEXTURE_SIZE = 1024;

    //=========================================================================
    // Member Variables
    //=========================================================================

    private final BufferedImage earthAlbedo;
    private final BufferedImage cloudMap;
    
    private enum AnimationState { SPREADING, FADING, FINISHED }
    private AnimationState animationState = AnimationState.SPREADING;
    private long animationStartTime;
    
    private double expansionDistance = 0;
    private double greenGlowIntensity = 0.0;
    private int currentScene = SCENE_EARTH;

    /**
     * Constructor: Initializes textures and starts the animation timer.
     */
    public AnimeEarthTilted() {
        this.earthAlbedo = generateEarthAlbedoTexture(TEXTURE_SIZE, EARTH_SEED);
        this.cloudMap = generateCloudTexture((int)(TEXTURE_SIZE * 1.5), TEXTURE_SIZE, CLOUD_SEED);
        
        this.animationStartTime = System.currentTimeMillis();
        
        Timer timer = new Timer(TIMER_DELAY_MS, new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                updateAnimationState();
                if (animationState == AnimationState.FINISHED) {
                    ((Timer) e.getSource()).stop();
                }
                repaint();
            }
        });
        timer.start();
    }
    
    /**
     * Updates the state of the green wave animation based on elapsed time.
     */
    private void updateAnimationState() {
        long elapsedTime = System.currentTimeMillis() - animationStartTime;

        if (animationState == AnimationState.SPREADING) {
            float progress = (float) elapsedTime / SPREAD_DURATION_MS;
            double maxDistance = Math.sqrt(2.0 * Math.pow(TEXTURE_SIZE, 2));
            expansionDistance = maxDistance * Math.min(1.0f, progress);
            greenGlowIntensity = 1.0;

            if (elapsedTime >= SPREAD_DURATION_MS) {
                animationState = AnimationState.FADING;
                animationStartTime = System.currentTimeMillis(); // Reset timer for the next phase
            }
        } else if (animationState == AnimationState.FADING) {
            float progress = (float) elapsedTime / FADE_DURATION_MS;
            greenGlowIntensity = 1.0 - Math.min(1.0f, progress);

            if (elapsedTime >= FADE_DURATION_MS) {
                animationState = AnimationState.FINISHED;
                currentScene = SCENE_SKY;
            }
        }
    }

    //=========================================================================
    // Main Drawing Method
    //=========================================================================

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2d = (Graphics2D) g.create();
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        int width = getWidth();
        int height = getHeight();

        if (currentScene == SCENE_EARTH) {
            drawEarthScene(g2d, width, height);
        } else if (currentScene == SCENE_SKY) {
            drawSkyScene(g2d, width, height);
        }
        
        g2d.dispose();
    }
    
    //=========================================================================
    // Scene Drawing Methods
    //=========================================================================
    
    /**
     * Draws the entire Earth scene, including the planet and atmospheric glow.
     */
    private void drawEarthScene(Graphics2D g2d, int width, int height) {
        g2d.setColor(SPACE_COLOR);
        g2d.fillRect(0, 0, width, height);
        
        var originalTransform = g2d.getTransform();
        g2d.rotate(Math.toRadians(EARTH_TILT_DEGREES), width / 2.0, height / 2.0);
        
        double earthDiameter = width * EARTH_DIAMETER_SCALE;
        double earthX = (width - earthDiameter) / 2.0;
        double earthY = height * EARTH_Y_OFFSET_SCALE;
        Shape earthShape = new Ellipse2D.Double(earthX, earthY, earthDiameter, earthDiameter);
        
        drawAtmosphericGlow(g2d, earthShape.getBounds2D());
        
        BufferedImage finalLitScene = createLitScene(-1.0, -0.5, 1.0);

        Shape originalClip = g2d.getClip();
        g2d.clip(earthShape);
        g2d.drawImage(finalLitScene, (int) earthX, (int) earthY, (int) earthDiameter, (int) earthDiameter, null);
        g2d.setClip(originalClip);
        
        g2d.setTransform(originalTransform);
    }

    /**
     * Draws the sky scene, which includes the sky and clouds.
     */
    private void drawSkyScene(Graphics2D g2d, int width, int height) {
        drawSky(g2d, width, height);
        drawClouds(g2d, width, height, true);
        drawClouds(g2d, width, height, false);
    }
    
    // --- Component Drawing Methods for Scenes ---
    
    private void drawAtmosphericGlow(Graphics2D g2d, java.awt.geom.Rectangle2D bounds) {
        int totalLayers = 30;
        for (int i = 0; i < totalLayers; i++) {
            float falloff = (float) i / totalLayers;
            float alphaFactor = 1.0f - (falloff * falloff);
            float finalAlpha = alphaFactor * 0.6f;
            g2d.setColor(new Color(220, 255, 255, Math.max(0, (int) (finalAlpha * 255))));
            double glowOffset = i * 0.8;
            g2d.setStroke(new BasicStroke(3));
            g2d.draw(new Ellipse2D.Double(
                bounds.getX() - glowOffset, bounds.getY() - glowOffset,
                bounds.getWidth() + 2 * glowOffset, bounds.getHeight() + 2 * glowOffset
            ));
        }
        g2d.setStroke(new BasicStroke(1));
    }
    
    private void drawSky(Graphics2D g2d, int width, int height) {
        GradientPaint skyGradient = new GradientPaint(0, 0, SKY_TOP_COLOR, 0, height, SKY_BOTTOM_COLOR);
        g2d.setPaint(skyGradient);
        g2d.fillRect(0, 0, width, height);
    }

    private void drawClouds(Graphics2D g2d, int width, int height, boolean isBackground) {
        if (isBackground) {
            createCloudCluster(g2d, new Color(255, 255, 255, 200), new int[][]{
                {(int)(width*0.4), (int)(height*0.2), (int)(width*0.1), (int)(height*0.05)},
                {(int)(width*0.45), (int)(height*0.22), (int)(width*0.08), (int)(height*0.04)}
            });
        } else {
            createCloudCluster(g2d, new Color(255, 255, 255, 230), new int[][]{
                {(int)(width*0.65), (int)(height*0.1), (int)(width*0.3), (int)(height*0.2)},
                {(int)(width*0.75), (int)(height*0.05), (int)(width*0.25), (int)(height*0.15)},
                {(int)(width*0.6), (int)(height*0.15), (int)(width*0.2), (int)(height*0.12)}
            });
        }
    }

    private void createCloudCluster(Graphics2D g2d, Color color, int[][] ellipses) {
        Area cloudArea = new Area();
        for (int[] e : ellipses) {
            cloudArea.add(new Area(new Ellipse2D.Double(e[0], e[1], e[2], e[3])));
        }
        g2d.setPaint(color);
        g2d.fill(cloudArea);
    }

    //=========================================================================
    // Texture Generation Engine
    //=========================================================================

    /**
     * The main lighting engine. Takes base color/cloud maps and a light direction,
     * and produces a final, fully lit and shaded image, including the green wave animation.
     */
    private BufferedImage createLitScene(double lightX, double lightY, double lightZ) {
        // This long method is kept as is for functionality
        int size = earthAlbedo.getWidth(); BufferedImage finalImage = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB); double lLen = Math.sqrt(lightX*lightX+lightY*lightY+lightZ*lightZ); lightX/=lLen; lightY/=lLen; lightZ/=lLen; double waveSourceX = size * 1.1; double waveSourceY = size * -0.1; int cx = size / 2; double invC = 1.0 / cx; for (int j = 0; j < size; j++) { for (int i = 0; i < size; i++) { int earthArgb = earthAlbedo.getRGB(i, j); if ((earthArgb >> 24) == 0) continue; double dx = (i-cx)*invC, dy = (j-cx)*invC, dz = Math.sqrt(1.0-(dx*dx+dy*dy)); double shadowFactor=1.0; int shadowI=i-(int)(lightX*20),shadowJ=j-(int)(lightY*20); if(shadowI>=0&&shadowI<cloudMap.getWidth()&&shadowJ>=0&&shadowJ<cloudMap.getHeight()){ double cloudAlphaAtShadow=((cloudMap.getRGB(shadowI,shadowJ)>>24)&0xFF)/255.0; shadowFactor=1.0-(cloudAlphaAtShadow*0.6); } double ndotl=Math.max(0.0,dx*lightX+dy*lightY+dz*lightZ); double diffuse=0.95*ndotl*shadowFactor; int earthR=(earthArgb>>16)&0xFF,earthG=(earthArgb>>8)&0xFF,earthB=earthArgb&0xFF; double litEarthR=earthR*(0.05+diffuse),litEarthG=earthG*(0.05+diffuse),litEarthB=earthB*(0.05+diffuse); int cloudArgb=cloudMap.getRGB(i,j); double cloudAlpha=((cloudArgb>>24)&0xFF)/255.0; double litCloudR=0,litCloudG=0,litCloudB=0; if(cloudAlpha>0){double cloudLight=0.3+0.7*ndotl;litCloudR=255*cloudLight;litCloudG=255*cloudLight;litCloudB=255*cloudLight;} double finalR=lerp(litEarthR,litCloudR,cloudAlpha); double finalG=lerp(litEarthG,litCloudG,cloudAlpha); double finalB=lerp(litEarthB,litCloudB,cloudAlpha); if (greenGlowIntensity > 0) { double dist = Math.sqrt(Math.pow(i-waveSourceX,2)+Math.pow(j-waveSourceY,2)); if (dist < expansionDistance) { double softness = 120.0; double waveEdgeIntensity = 1.0 - smoothstep(expansionDistance - softness, expansionDistance, dist); double finalGreenIntensity = waveEdgeIntensity * greenGlowIntensity; finalR=lerp(finalR,50,finalGreenIntensity*0.7); finalG=lerp(finalG,255,finalGreenIntensity*0.7); finalB=lerp(finalB,50,finalGreenIntensity*0.7); } } int finalArgb=(255<<24)|(clamp((int)finalR)<<16)|(clamp((int)finalG)<<8)|clamp((int)finalB); finalImage.setRGB(i,j,finalArgb); } } return finalImage;
    }
    
    /**
     * Generates the base color (albedo) map for the planet surface using the "Code 1" style.
     */
    private BufferedImage generateEarthAlbedoTexture(int size, long seed) {
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        ValueNoise vn = new ValueNoise(128, seed);

        int cx = size / 2;
        double invC = 1.0 / cx;

        for (int j = 0; j < size; j++) {
            for (int i = 0; i < size; i++) {
                double dx = (i - cx) * invC;
                double dy = (j - cx) * invC;
                if ((dx * dx + dy * dy) > 1.0) {
                    img.setRGB(i, j, 0); // Transparent outside the circle
                    continue;
                }
                
                double scale = 2.6;
                double nx = dx * scale + 100.0;
                double ny = dy * scale + 200.0;
                
                double n = fbm(vn, nx * 1.2, ny * 1.2, 7);
                double cloud = fbm(vn, nx * 3.0, ny * 3.0, 4);

                double landThresh = 0.48;
                boolean isLand = n > landThresh;

                int r = 0, g = 0, b = 0;

                if (isLand) {
                    double m = (n - landThresh) / (1.0 - landThresh);
                    if (m < 0.08) { r = 210; g = 180; b = 140; } // Beach
                    else if (m < 0.4) { r = 60; g = 120; b = 60; }   // Lowlands
                    else if (m < 0.75) { r = 100; g = 110; b = 70; }  // Highlands
                    else { // Mountains/Snow
                        double mountainT = (m - 0.75) / 0.25;
                        r = (int) lerp(130, 240, mountainT);
                        g = (int) lerp(120, 240, mountainT);
                        b = (int) lerp(110, 245, mountainT);
                    }
                } else { // Water
                    double m = n / landThresh;
                    r = (int) lerp(10, 20, m);
                    g = (int) lerp(40, 90, m);
                    b = (int) lerp(100, 160, m);
                }

                // Blend base color with surface-level clouds to create the final albedo
                double cloudAlpha = Math.max(0.0, cloud - 0.55);
                double finalR = lerp(r, 255, cloudAlpha * 0.6);
                double finalG = lerp(g, 255, cloudAlpha * 0.6);
                double finalB = lerp(b, 255, cloudAlpha * 0.6);

                int argb = (255 << 24) | (clamp((int) finalR) << 16) | (clamp((int) finalG) << 8) | clamp((int) finalB);
                img.setRGB(i, j, argb);
            }
        }
        return img;
    }
    
    /**
     * Generates a translucent cloud map for the upper atmosphere.
     */
    private BufferedImage generateCloudTexture(int width, int height, long seed) {
        // This long method is kept as is for functionality
        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB); ValueNoise cloudNoise = new ValueNoise(256, seed); ValueNoise detailNoise = new ValueNoise(128, seed * 2); for (int j = 0; j < height; j++) { for (int i = 0; i < width; i++) { double nx = (double) i / width * 12.0; double ny = (double) j / height * 6.0; double cloudValue = fbm(cloudNoise, nx, ny, 5); double detailValue = fbm(detailNoise, nx * 2.5, ny * 2.5, 6); double finalNoise = cloudValue + (detailValue * 0.3); double alpha = smoothstep(0.55, 0.75, finalNoise); if (alpha > 0) { int finalAlpha = clamp((int) (alpha * 255 * (0.8 + finalNoise * 0.2))); int color = (finalAlpha << 24) | 0xFFFFFF; img.setRGB(i, j, color); } } } return img;
    }

    //=========================================================================
    // Math & Utility Methods
    //=========================================================================

    private double smoothstep(double edge0, double edge1, double x) { x = clamp((x - edge0) / (edge1 - edge0), 0.0, 1.0); return x * x * (3.0 - 2.0 * x); }
    private double clamp(double v, double min, double max) { return Math.max(min, Math.min(max, v)); }
    private double fbm(ValueNoise vn, double x, double y, int octaves) { double t = 0, f = 1, a = 1, m = 0; for (int i = 0; i < octaves; i++) { t += vn.noise(x * f, y * f) * a; m += a; a *= 0.5; f *= 2; } return t / m; }
    private int clamp(int v) { return v < 0 ? 0 : (v > 255 ? 255 : v); }
    private double lerp(double a, double b, double t) { return a + t * (b - a); }

    //=========================================================================
    // Inner Classes & Main Method
    //=========================================================================
    
    /**
     * A simple Value Noise generator.
     */
    static class ValueNoise {
        // ... implementation is kept as is ...
        private final double[][] grid;
        private final int size;

        public ValueNoise(int size, long seed) {
            this.size = size;
            grid = new double[size + 1][size + 1];
            Random rand = new Random(seed);
            for (int y = 0; y <= size; y++)
                for (int x = 0; x <= size; x++)
                    grid[x][y] = rand.nextDouble();
        }

        public double noise(double x, double y) {
            int xi = (int) Math.floor(x) % size;
            if (xi < 0) xi += size;
                int yi = (int) Math.floor(y) % size;
                if (yi < 0) yi += size; double xf = x - Math.floor(x);
                    double yf = y - Math.floor(y);
                    double u = fade(xf), v = fade(yf);
                    return lerp(lerp(grid[xi][yi], grid[(xi + 1) % size][yi], u), lerp(grid[xi][(yi + 1) % size], grid[(xi + 1) % size][(yi + 1) % size], u), v); 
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
            JFrame frame = new JFrame("Scene Transition Animation (Refactored)");
            frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
            frame.add(new AnimeEarthTilted());
            frame.setSize(600, 600);
            frame.setLocationRelativeTo(null);
            frame.setVisible(true);
        });
    }
}