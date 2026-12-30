package io.github.vitalya2078.dronearena;

import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.Base64;

/** Готовит кадры для tests/preview.mjs: геометрия Scene в JSON, Hud в PNG. */
public final class Preview implements Hud.Pen {
    static final int W = 1600, H = 720;
    final Graphics2D g;
    Preview(Graphics2D g) {
        this.g = g;
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
    }
    public void rect(float a, float b, float c, float d, float r, int k) { g.setColor(new Color(k, true)); g.fill(new RoundRectangle2D.Float(a, b, c - a, d - b, r * 2, r * 2)); }
    public void circle(float x, float y, float r, int k) { g.setColor(new Color(k, true)); g.fill(new Ellipse2D.Float(x - r, y - r, r * 2, r * 2)); }
    public void ring(float x, float y, float r, float w, int k) { g.setColor(new Color(k, true)); g.setStroke(new BasicStroke(w)); g.draw(new Ellipse2D.Float(x - r, y - r, r * 2, r * 2)); }
    public void line(float a, float b, float c, float d, float w, int k) { g.setColor(new Color(k, true)); g.setStroke(new BasicStroke(w, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER)); g.draw(new Line2D.Float(a, b, c, d)); }
    public void text(String s, float x, float y, float size, int k, int al, boolean b) {
        g.setFont(new Font("SansSerif", b ? Font.BOLD : Font.PLAIN, 10).deriveFont(size * 0.9f));
        g.setColor(new Color(k, true));
        float w = (float) g.getFontMetrics().getStringBounds(s, g).getWidth();
        g.drawString(s, x - (al == 0 ? w / 2 : al > 0 ? w : 0), y);
    }
    public void vignette(float w, float h, int k) {
        Color c = new Color(k, true), z = new Color(k & 0xFFFFFF, true);
        g.setPaint(new RadialGradientPaint(w / 2, h / 2, w * 0.6f, new float[]{0, 0.35f, 1}, new Color[]{z, z, c}));
        g.fill(new Rectangle2D.Float(0, 0, w, h));
    }

    static String b64(float[] v, int n) {
        ByteBuffer b = ByteBuffer.allocate(n * 4).order(ByteOrder.LITTLE_ENDIAN);
        b.asFloatBuffer().put(v, 0, n);
        return "\"" + Base64.getEncoder().encodeToString(b.array()) + "\"";
    }
    static String js(String s) { return "\"" + s.replace("\n", "\\n").replace("\"", "\\\"") + "\""; }

    static void aim(Game g, Game.Drone d) {
        for (int i = 0; i < 20; i++) {
            float[] c = new float[3]; g.cameraPos(c);
            float x = d.x - c[0], y = d.y - c[1], z = d.z - c[2];
            g.yaw = (float) Math.atan2(-x, -z); g.pitch = (float) Math.atan2(y, Math.sqrt(x * x + z * z));
        }
    }

    public static void main(String[] a) throws Exception {
        File out = new File(a[0]); out.mkdirs();
        StringBuilder sh = new StringBuilder("{\"w\":" + W + ",\"h\":" + H);
        String[][] src = {{"wv", Shaders.WORLD_V}, {"wf", Shaders.WORLD_F}, {"pv", Shaders.SPRITE_V}, {"pf", Shaders.SPRITE_F}, {"sv", Shaders.SKY_V}, {"sf", Shaders.SKY_F}};
        for (String[] s : src) {
            sh.append(",\"" + s[0] + "\":" + js(s[1]));
            Files.write(new File(out, s[0] + (s[0].endsWith("v") ? ".vert" : ".frag")).toPath(), ("#version 100\n" + s[1]).getBytes("UTF-8"));
        }
        sh.append(",\"frames\":[");
        String[] names = {"menu", "third", "first", "wall", "pause", "over"};
        for (int k = 0; k < names.length; k++) {
            Game g = new Game(5); Controls c = new Controls(); c.resize(W, H); g.best = 480;
            if (k == 0) for (int i = 0; i < 60; i++) g.update(0.016f, 0, 0, 0, 0, false);
            else {
                g.tap(); g.wave = 4; g.stateT = 5; g.score = 340; g.clearSpawnsForTest();
                Game.Drone h = g.addDroneForTest(-3, 2.6f, -6, true);
                g.addDroneForTest(1.5f, 2f, -3, false); g.addDroneForTest(5, 2.4f, -9, false);
                Game.Pickup p = new Game.Pickup(); p.x = -2; p.z = 1.5f; p.t = 10; g.pickups.add(p);
                g.thirdPerson = k != 2;
                if (k == 3) { g.px = -8; g.pz = 21; }
                aim(g, h);
                c.down(0, 260, 520, true); c.move(0, 300, 430); c.down(1, c.fireX, c.fireY, true);
                for (int i = 0; i < 28; i++) c.step(g, 0.016f);
                if (k == 2) g.hp = 28;
                Game.Shot s = new Game.Shot(); s.x = 0.8f; s.y = 1.6f; s.z = -1; s.dx = 1; s.enemy = true; s.life = 1; g.shots.add(s);
                g.recoil = 0.9f;
                if (k == 4) c.pause();
                if (k == 5) { g.damagePlayer(999); for (int i = 0; i < 80; i++) g.update(0.016f, 0, 0, 0, 0, false); }
            }
            Scene s = new Scene(); s.buildWorld(g); s.frame(g, (float) W / H);
            if (k > 0) sh.append(",");
            sh.append("{\"name\":\"" + names[k] + "\",\"vp\":" + b64(s.vp, 16) + ",\"cam\":" + b64(s.cam, 3) + ",\"sky\":" + b64(s.sky, 20)
                + ",\"world\":" + b64(s.world.v, s.world.size) + ",\"actors\":" + b64(s.actors.v, s.actors.size) + ",\"weapon\":" + b64(s.weapon.v, s.weapon.size)
                + ",\"shadows\":" + b64(s.shadows.v, s.shadows.size) + ",\"glows\":" + b64(s.glows.v, s.glows.size) + ",\"weaponGlows\":" + b64(s.weaponGlows.v, s.weaponGlows.size) + "}");
            System.out.println("  " + names[k] + ": вершин мир " + s.world.vertices() + ", кадр " + (s.actors.vertices() + s.weapon.vertices()) + ", пятна " + (s.glows.vertices() + s.shadows.vertices()));
            BufferedImage im = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
            Hud.draw(new Preview(im.createGraphics()), g, c);
            javax.imageio.ImageIO.write(im, "png", new File(out, "hud-" + names[k] + ".png"));
        }
        Files.write(new File(out, "frames.json").toPath(), sh.append("]}").toString().getBytes("UTF-8"));
        // Иконка приложения рисуется тем же кодом: res/drawable/icon.png
        if (a.length > 1) {
            int n = 192;
            BufferedImage im = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
            Preview p = new Preview(im.createGraphics());
            p.g.setPaint(new GradientPaint(0, 0, new Color(0x1B1D45), 0, n, new Color(0xE0704F)));
            p.g.fill(new RoundRectangle2D.Float(0, 0, n, n, 44, 44));
            for (int i = 0; i < 4; i++) {
                float x = i % 2 == 0 ? 46 : 146, y = i < 2 ? 50 : 142;
                p.line(96, 96, x, y, 11, 0xFF23233A); p.circle(x, y, 23, 0x66FFFFFF); p.ring(x, y, 23, 5, 0xFFF4F6FB);
            }
            p.circle(96, 96, 40, 0xFF23233A); p.circle(96, 96, 33, 0xFF75489A);
            p.rect(72, 86, 120, 104, 9, 0xFFFF4B73); p.circle(96, 95, 6, 0xFFFFFFFF);
            javax.imageio.ImageIO.write(im, "png", new File(a[1]));
        }
    }
}
