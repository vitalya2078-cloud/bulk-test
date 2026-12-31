package io.github.vitalya2078.dronearena;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;

/**
 * Портрет врагов без браузера и телефона: рисует модели EnemyRenderer программно (Java2D,
 * плоская заливка с тем же светом, что в шейдере). Запуск: ./tests/run.sh enemies
 * Результат: build/preview/enemies.png — разведчик, броненосец (целый и подбитый), камикадзе.
 */
public final class EnemyPreview {
    public static void main(String[] a) throws Exception {
        String out = a.length > 0 ? a[0] : "build/preview/enemies.png";
        int w = 1800, h = 420;
        Textures.decoder = new Textures.Decoder() { // модель солдата из res/raw, как на телефоне
            public Textures.Image decode(String name) { return null; }
            public byte[] raw(String name) {
                try { File f = new File("res/raw/" + name + ".bin"); return f.exists() ? java.nio.file.Files.readAllBytes(f.toPath()) : null; }
                catch (java.io.IOException e) { return null; }
            }
        };
        CharModel.load();
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(10, 13, 30));
        g.fillRect(0, 0, w, h);

        Game game = new Game(1);
        Enemies en = game.enemies;
        int[] types = {Enemies.SCOUT, Enemies.HEAVY, Enemies.HEAVY, Enemies.DIVER, Enemies.SOLDIER, Enemies.SOLDIER};
        String[] names = {"разведчик", "броненосец", "броненосец, подбит", "камикадзе", "солдат, патруль", "солдат, заметил"};
        for (int i = 0; i < types.length; i++) {
            Enemies.Drone d = en.make(types[i], 3);
            d.x = 0; d.y = 0; d.z = 0; d.spin = 0.5f;
            if (i == 2) d.hp = 1;
            if (i == 3) d.charge = 0;
            if (i >= 4) { d.yaw = 2.6f; d.walk = 0.8f; }
            if (i == 5) d.mode = Enemies.ALERT;
            if (types[i] == Enemies.SOLDIER && CharModel.available()) { // модель: патруль стоит, заметивший целится
                float[][] s = CharModel.skinned(i == 5 ? CharModel.SHOOT : CharModel.IDLE, i == 5 ? 0.12f : 0.6f, false);
                drawModel(g, s, i * (w / types.length) + w / types.length / 2, h / 2 + 130, 160f, i == 5 ? -0.4f : 0.5f);
                g.setColor(new Color(200, 210, 230));
                g.drawString(names[i] + " (модель)", i * (w / types.length) + 20, h - 20);
                continue;
            }
            EnemyRenderer r = new EnemyRenderer();
            r.collector = new EnemyRenderer.Collector();
            r.drawDrone(d, 0f, 3f, 3f); // игрок справа-спереди
            draw(g, r.collector, i * (w / types.length) + w / types.length / 2, h / 2 - 10 + (types[i] == Enemies.SOLDIER ? 100 : 0), 95f);
            g.setColor(new Color(200, 210, 230));
            g.drawString(names[i], i * (w / types.length) + 20, h - 20);
        }
        new File(out).getParentFile().mkdirs();
        javax.imageio.ImageIO.write(img, "png", new File(out));
        System.out.println("Портрет врагов: " + out);
    }

    /** Камера: чуть сверху и сбоку, как в виде от третьего лица. */
    static void draw(Graphics2D g, EnemyRenderer.Collector c, int cx, int cy, float scale) {
        float yaw = 0.6f, pitch = 0.45f;
        float cyw = (float) Math.cos(yaw), syw = (float) Math.sin(yaw), cp = (float) Math.cos(pitch), sp = (float) Math.sin(pitch);
        float[] l = norm(0.4f, 0.9f, 0.3f);
        ArrayList<float[]> tris = new ArrayList<float[]>();
        for (int p = 0; p < c.models.size(); p++) {
            float[] m = c.models.get(p), col = c.colors.get(p);
            float[] v = EnemyRenderer.meshData(c.meshes.get(p));
            for (int t = 0; t < v.length; t += 18) {
                float[] tri = new float[6 * 3 + 4];
                float depth = 0;
                float[][] wp = new float[3][];
                for (int k = 0; k < 3; k++) wp[k] = mul(m, v[t + k * 6], v[t + k * 6 + 1], v[t + k * 6 + 2], 1);
                float[] n = norm(cross(sub(wp[1], wp[0]), sub(wp[2], wp[0])));
                for (int k = 0; k < 3; k++) {
                    float x = wp[k][0], y = wp[k][1], z = wp[k][2];
                    float x1 = x * cyw - z * syw, z1 = x * syw + z * cyw;
                    float y2 = y * cp - z1 * sp, z2 = y * sp + z1 * cp;
                    tri[k * 2] = cx + x1 * scale;
                    tri[k * 2 + 1] = cy - y2 * scale;
                    depth += z2;
                }
                // Нормаль к зрителю: отбрасываем задние грани.
                float vx = syw * cp, vy = sp, vz = cyw * cp; // направление на камеру
                float facing = n[0] * -vx + n[1] * vy + n[2] * -vz;
                tri[6] = depth / 3;
                float d = Math.max(0, n[0] * l[0] + n[1] * l[1] + n[2] * l[2]);
                float rim = (float) Math.pow(1 - Math.max(0, Math.abs(facing)), 2);
                for (int k = 0; k < 3; k++) {
                    float base = col[k] * (0.3f + 0.7f * d) + col[k] * rim * 0.6f;
                    tri[7 + k] = Math.min(1f, base + (col[k] * 1.3f - base) * col[3]);
                }
                tri[10] = facing;
                tris.add(tri);
            }
        }
        Collections.sort(tris, new Comparator<float[]>() {
            public int compare(float[] p, float[] q) { return Float.compare(q[6], p[6]); }
        });
        for (float[] t : tris) {
            g.setColor(new Color(clamp(t[7]), clamp(t[8]), clamp(t[9])));
            int[] xs = {(int) t[0], (int) t[2], (int) t[4]}, ys = {(int) t[1], (int) t[3], (int) t[5]};
            g.fillPolygon(xs, ys, 3);
        }
    }

    /** Модель солдата (треугольники в осях модели, лицом к +Z), поворот turn и та же камера, что у draw. */
    static void drawModel(Graphics2D g, float[][] s, int cx, int cy, float scale, float turn) {
        float yaw = 0.6f + turn, pitch = 0.3f;
        float cyw = (float) Math.cos(yaw), syw = (float) Math.sin(yaw), cp = (float) Math.cos(pitch), sp = (float) Math.sin(pitch);
        float[] l = norm(0.42f, 0.72f, 0.55f);
        float[] pos = s[0], col = s[1];
        ArrayList<float[]> tris = new ArrayList<float[]>();
        for (int t = 0; t < pos.length / 9; t++) {
            float[][] wp = new float[3][];
            for (int k = 0; k < 3; k++) wp[k] = new float[]{pos[t * 9 + k * 3], pos[t * 9 + k * 3 + 1], -pos[t * 9 + k * 3 + 2]};
            float[] n = norm(cross(sub(wp[1], wp[0]), sub(wp[2], wp[0])));
            float[] tri = new float[11];
            float depth = 0;
            for (int k = 0; k < 3; k++) {
                float x = wp[k][0], y = wp[k][1], z = wp[k][2];
                float x1 = x * cyw - z * syw, z1 = x * syw + z * cyw;
                float y2 = y * cp - z1 * sp, z2 = y * sp + z1 * cp;
                tri[k * 2] = cx + x1 * scale; tri[k * 2 + 1] = cy - y2 * scale; depth += z2;
            }
            tri[6] = depth / 3;
            float d = Math.abs(n[0] * l[0] + n[1] * l[1] + n[2] * l[2]);
            for (int k = 0; k < 3; k++) tri[7 + k] = (col[t * 3 + k] * 1.5f + 0.05f) * (0.55f + 0.6f * d);
            tris.add(tri);
        }
        Collections.sort(tris, new Comparator<float[]>() {
            public int compare(float[] p, float[] q) { return Float.compare(q[6], p[6]); }
        });
        for (float[] t : tris) {
            g.setColor(new Color(clamp(t[7]), clamp(t[8]), clamp(t[9])));
            int[] xs = {(int) t[0], (int) t[2], (int) t[4]}, ys = {(int) t[1], (int) t[3], (int) t[5]};
            g.fillPolygon(xs, ys, 3);
        }
    }

    static float clamp(float v) { return v < 0 ? 0 : (v > 1 ? 1 : v); }
    static float[] mul(float[] m, float x, float y, float z, float w) {
        return new float[]{m[0] * x + m[4] * y + m[8] * z + m[12] * w, m[1] * x + m[5] * y + m[9] * z + m[13] * w,
                m[2] * x + m[6] * y + m[10] * z + m[14] * w};
    }
    static float[] sub(float[] a, float[] b) { return new float[]{a[0] - b[0], a[1] - b[1], a[2] - b[2]}; }
    static float[] cross(float[] a, float[] b) {
        return new float[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }
    static float[] norm(float... v) {
        float l = (float) Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]) + 1e-9f;
        return new float[]{v[0] / l, v[1] / l, v[2] / l};
    }
}
