package io.github.vitalya2078.dronearena;

import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.Map;

import android.opengl.GLES20;

/** Готовит кадры для tests/preview.mjs: вызовы OpenGL от GameRenderer в JSON, Hud в PNG. */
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
    public void poly(float[] xy, int n, int k) {
        Path2D.Float f = new Path2D.Float();
        f.moveTo(xy[0], xy[1]);
        for (int i = 2; i < n; i += 2) f.lineTo(xy[i], xy[i + 1]);
        g.setColor(new Color(k, true)); g.fill(f);
    }
    public void vignette(float w, float h, int k) {
        Color c = new Color(k, true), z = new Color(k & 0xFFFFFF, true);
        g.setPaint(new RadialGradientPaint(w / 2, h / 2, w * 0.6f, new float[]{0, 0.35f, 1}, new Color[]{z, z, c}));
        g.fill(new Rectangle2D.Float(0, 0, w, h));
    }

    static void aim(Game g, Enemies.Drone d) {
        for (int i = 0; i < 20; i++) {
            float[] c = new float[3]; g.cameraPos(c);
            float x = d.x - c[0], y = d.y - c[1], z = d.z - c[2];
            g.yaw = (float) Math.atan2(-x, -z); g.pitch = (float) Math.atan2(y, Math.sqrt(x * x + z * z));
        }
    }

    /** Кадры острова: x, z, взгляд, вверх-вниз, вид, где солдат. */
    static void island(Game g, int k) {
        float[][] v = {{0, 82, 0, 0.05f, 3}, {-6, 1.5f, -1.45f, 0, 3}, {20, 1, 1.75f, 0.03f, 1}, {-34, -13, 2.75f, -0.04f, 1},
            {40, 58, 0.45f, 0.1f, 3}, {1, 20, 0.35f, 0.02f, 3}, {-8, 25, 2.2f, 0.05f, 3}, {-33.2f, -11.5f, 0.6f, -0.35f, 1}, {-40, 1.5f, 1.5f, 0.12f, 3}, {-58, 0, -1.7f, 0, 3}};
        g.startOn(Level.ISLAND);
        for (int i = 0; i < 300; i++) g.update(1 / 60f, 0, 0, 0, 0, false);
        g.px = v[k][0]; g.pz = v[k][1]; g.yaw = v[k][2]; g.pitch = v[k][3]; g.thirdPerson = v[k][4] == 3; g.hp = 100 - k * 9; g.score = k * 40;
        if (k == 1 || k == 2 || k == 5) {
            float s = (float) -Math.sin(g.yaw), c = (float) -Math.cos(g.yaw);
            for (int i = 0; i < 2; i++) {
                Enemies.Drone d = g.drones.get(i);
                d.x = g.px + s * (9 + i * 6) - c * (i * 2.2f - 0.6f); d.z = g.pz + c * (9 + i * 6) + s * (i * 2.2f - 0.6f);
                d.yaw = g.yaw + 3.1f; d.mode = i == 0 ? Enemies.ALERT : Enemies.SUSPICIOUS; d.lastX = g.px; d.lastZ = g.pz;
            }
        }
        if (k == 7) {
            for (int i = 0; i < 3; i++) { Game.Crate c = g.crates.get(i); c.type = i; c.x = -35.4f + i * 1.3f; c.z = -14.2f; c.open = i == 1; c.openT = 1; }
            g.armor = 60; g.ammo = 24; g.supplies = 3; g.note = "Аптечка: +50 здоровья"; g.noteT = 1.5f;
        }
        if (k >= 8) { g.supplies = 10; g.evacOpen = true; g.evacX = -58; g.evacZ = 0; g.armor = 35; g.ammo = 130; g.hp = 74; g.stateT = 9; }
        if (k == 9) { g.evacT = 7.9f; for (int i = 0; i < 90; i++) g.update(0.016f, 0, 0, 0, 0, false); }
        if (k == 6) { g.damagePlayer(999); for (int i = 0; i < 70; i++) g.update(0.016f, 0, 0, 0, 0, false); }
    }

    public static void main(String[] a) throws Exception {
        File out = new File(a[0]); out.mkdirs();
        String sky = System.getProperty("dronearena.sky"); // кадры с небом HDRI (Claude Duet)
        if (sky != null) HdriSky.load(new FileInputStream(sky));
        Textures.decoder = new Textures.Decoder() { // картинки из res/raw, как на телефоне
            public byte[] raw(String name) {
                try { File f = new File("res/raw/" + name + ".bin"); return f.exists() ? Files.readAllBytes(f.toPath()) : null; }
                catch (IOException e) { return null; }
            }
            public Textures.Image decode(String name) {
                try {
                    File f = new File("res/raw/" + name + ".jpg");
                    if (!f.exists()) f = new File("res/raw/" + name + ".png");
                    if (!f.exists()) return null;
                    BufferedImage im = javax.imageio.ImageIO.read(f);
                    int w = im.getWidth(), h = im.getHeight();
                    byte[] out = new byte[w * h * 4];
                    for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
                        int c = im.getRGB(x, y), i = (y * w + x) * 4;
                        out[i] = (byte) (c >> 16); out[i + 1] = (byte) (c >> 8); out[i + 2] = (byte) c; out[i + 3] = (byte) (c >>> 24);
                    }
                    return new Textures.Image(w, h, out);
                } catch (IOException e) { return null; }
            }
        };
        String[] names = {"menu", "third", "first", "wall", "pause", "over", "i-pier", "i-street", "i-first", "i-house", "i-shore", "i-square", "i-over", "i-crate", "i-evac", "i-win"};
        for (int k = 0; k < names.length; k++) {
            Game g = new Game(5); Controls c = new Controls(); c.resize(W, H); g.bests[0] = g.best = 480;
            if (k == 0) { g.openMenu(Level.ISLAND); for (int i = 0; i < 60; i++) g.update(0.016f, 0, 0, 0, 0, false); }
            else if (k >= 6) island(g, k - 6);
            else {
                g.tap(); g.wave = 4; g.stateT = 5; g.score = 340; g.clearSpawnsForTest();
                Enemies.Drone h = g.enemies.addForTest(-3, 2.6f, -6, Enemies.HEAVY);
                g.enemies.addForTest(1.5f, 2f, -3, Enemies.SCOUT); g.enemies.addForTest(5, 2.4f, -9, Enemies.SCOUT);
                g.enemies.addForTest(3f, 2f, -12, Enemies.DIVER);
                Game.Pickup p = new Game.Pickup(); p.x = -2; p.z = 1.5f; p.t = 10; g.pickups.add(p);
                g.thirdPerson = k != 2;
                if (k == 3) { g.px = -8; g.pz = 21; }
                aim(g, h);
                c.down(0, 260, 520, Game.PLAYING); c.move(0, 300, 430); c.down(1, c.fireX, c.fireY, Game.PLAYING);
                for (int i = 0; i < 28; i++) c.step(g, 0.016f);
                if (k == 2) g.hp = 28;
                Game.Shot s = new Game.Shot(); s.x = 0.8f; s.y = 1.6f; s.z = -1; s.dx = 1; s.enemy = true; s.life = 1; g.shots.add(s);
                g.recoil = 0.9f;
                if (k == 4) c.pause();
                if (k == 5) { g.damagePlayer(999); for (int i = 0; i < 80; i++) g.update(0.016f, 0, 0, 0, 0, false); }
            }
            GLES20.reset();
            GameRenderer r = new GameRenderer(g, c);
            r.onSurfaceCreated(null, null); r.onSurfaceChanged(null, W, H); r.onDrawFrame(null);
            Files.write(new File(out, names[k] + ".json").toPath(), ("[" + String.join(",", GLES20.log) + "]").getBytes("UTF-8"));
            for (Map.Entry<Integer, String> e : GLES20.sources.entrySet())
                Files.write(new File(out, "s" + e.getKey() + (GLES20.isVertex(e.getKey()) ? ".vert" : ".frag")).toPath(), ("#version 100\n" + e.getValue()).getBytes("UTF-8"));
            BufferedImage im = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
            Hud.draw(new Preview(im.createGraphics()), g, c);
            javax.imageio.ImageIO.write(im, "png", new File(out, "hud-" + names[k] + ".png"));
        }
        Files.write(new File(out, "frames.json").toPath(),
            ("{\"w\":" + W + ",\"h\":" + H + ",\"names\":[\"" + String.join("\",\"", names) + "\"]}").getBytes("UTF-8"));
        // Иконка приложения рисуется тем же кодом: res/drawable/icon.png
        if (a.length > 1) {
            int n = 192;
            BufferedImage im = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
            Preview p = new Preview(im.createGraphics());
            p.g.setPaint(new GradientPaint(0, 0, new Color(0x1B1D45), 0, n, new Color(0xE0704F)));
            p.g.fill(new RoundRectangle2D.Float(0, 0, n, n, 44, 44));
            p.circle(96, 96, 74, 0x40FFFFFF);
            p.rect(18, 88, 174, 104, 8, 0xFF46DDF2);
            int[][] px = {{96, 26, 50, 96}, {96, 26, 142, 96}, {96, 166, 50, 96}, {96, 166, 142, 96}};
            int[] col = {0xE58BFF, 0xB34BE0, 0x7E2FB0, 0x5B2188};
            for (int i = 0; i < 4; i++) {
                p.g.setColor(new Color(col[i]));
                p.g.fillPolygon(new int[]{px[i][0], px[i][2], 96}, new int[]{px[i][1], px[i][3], 96}, 3);
            }
            p.circle(96, 96, 13, 0xFFFF4B73); p.circle(96, 96, 5, 0xFFFFFFFF);
            javax.imageio.ImageIO.write(im, "png", new File(a[1]));
        }
    }
}
