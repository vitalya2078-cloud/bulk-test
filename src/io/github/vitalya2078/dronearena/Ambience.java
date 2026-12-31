package io.github.vitalya2078.dronearena;

/**
 * Частицы в воздухе (зона Claude Duet): на острове пыльца и пылинки, светящиеся на солнце,
 * у моря брызги; на арене тлеющие искры. Висят вокруг камеры и медленно плывут, без Android.
 * Рисуются мягкими пятнами со сложением цвета, со среднего качества.
 */
final class Ambience {
    private static final int N = 140;
    private final float[] px = new float[N], py = new float[N], pz = new float[N], ph = new float[N];
    private boolean seeded;
    final Sprites sprites = new Sprites();

    /** Камера (x,y,z), направления вправо (rx,rz) и вверх для пятен-«билбордов». */
    void build(Game g, float[] cam, float[] vp) {
        sprites.clear();
        if (Gfx.quality < Gfx.MEDIUM) return;
        boolean arena = g.level.id != Level.ISLAND;
        int n = Gfx.quality >= Gfx.HIGH ? N : N / 2;
        if (!seeded) {
            java.util.Random r = new java.util.Random(7);
            for (int i = 0; i < N; i++) {
                px[i] = r.nextFloat() * 24 - 12; py[i] = r.nextFloat() * 4f + 0.2f;
                pz[i] = r.nextFloat() * 24 - 12; ph[i] = r.nextFloat() * 6.28f;
            }
            seeded = true;
        }
        // Направления экрана из матрицы вида-проекции: строки x и y — вправо и вверх.
        float rx = vp[0], ry = vp[4], rz = vp[8], ux = vp[1], uy = vp[5], uz = vp[9];
        float rl = (float) Math.sqrt(rx * rx + ry * ry + rz * rz) + 1e-6f, ul = (float) Math.sqrt(ux * ux + uy * uy + uz * uz) + 1e-6f;
        rx /= rl; ry /= rl; rz /= rl; ux /= ul; uy /= ul; uz /= ul;
        float t = g.time;
        for (int i = 0; i < n; i++) {
            // Частица живёт в кубе 24 м вокруг камеры и заворачивается по краям.
            float x = wrap(px[i] + (float) Math.sin(t * 0.21 + ph[i]) * 1.2f + t * 0.35f - cam[0]) + cam[0];
            float z = wrap(pz[i] + (float) Math.cos(t * 0.17 + ph[i] * 1.3) * 1.2f - cam[2]) + cam[2];
            float y = arena ? (py[i] + t * 0.45f * (0.5f + (i % 5) * 0.2f)) % 4.5f + 0.1f
                            : py[i] + (float) Math.sin(t * 0.5 + ph[i]) * 0.35f;
            float tw = 0.55f + 0.45f * (float) Math.sin(t * 2.3 + ph[i] * 3); // мерцание
            float s, r, gg, b, a;
            if (arena) { s = 0.05f; r = 1f; gg = 0.45f + 0.2f * tw; b = 0.15f; a = 0.65f * tw; }
            else if (i % 7 == 0) { s = 0.07f; r = 0.85f; gg = 0.95f; b = 1f; a = 0.35f * tw; } // брызги, светлые
            else { s = 0.035f; r = 1f; gg = 0.92f; b = 0.65f; a = 0.55f * tw; }                 // пыльца на солнце
            sprites.quad(x, y, z, rx * s, ry * s, rz * s, ux * s, uy * s, uz * s, r * a, gg * a, b * a, a);
        }
    }

    private static float wrap(float d) { return ((d % 24f) + 36f) % 24f - 12f; }
}
