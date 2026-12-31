package io.github.vitalya2078.dronearena;

import java.util.Arrays;

/** Поиск пути вокруг домов: сетка 0,5 м и обход в ширину от цели к идущему. */
final class Nav {
    private static final int S = 330;
    private static final float CELL = 0.5f;
    /** Чуть меньше солдата, чтобы в любую дверь попадал хотя бы один узел сетки. */
    private static final float BODY = 0.42f;

    private final boolean[] free = new boolean[S * S];
    private final int[] from = new int[S * S], queue = new int[S * S];

    Nav(Level l) {
        for (int i = 0; i < S * S; i++) free[i] = i % S > 0 && i % S < S - 1 && i / S > 0 && i / S < S - 1
                && Level.inland(x(i), z(i)) > Level.SHORE;
        for (int k = 0; k < l.boxes.size(); k++) {
            Game.Box b = l.boxes.get(k);
            if (b.y0 >= Game.PLAYER_H) continue;
            int x0 = Math.max(0, up(b.x0 - BODY)), x1 = Math.min(S - 1, down(b.x1 + BODY));
            int z0 = Math.max(0, up(b.z0 - BODY)), z1 = Math.min(S - 1, down(b.z1 + BODY));
            for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) free[z * S + x] = false;
        }
    }

    private static int up(float v) { return (int) Math.ceil(v / CELL) + S / 2; }
    private static int down(float v) { return (int) Math.floor(v / CELL) + S / 2; }
    private static float x(int i) { return (i % S - S / 2) * CELL; }
    private static float z(int i) { return (i / S - S / 2) * CELL; }

    /** Ближайший свободный узел или -1. */
    private int node(float px, float pz) {
        int cx = Math.round(px / CELL) + S / 2, cz = Math.round(pz / CELL) + S / 2, best = -1;
        float bd = 1e9f;
        for (int dz = -4; dz <= 4; dz++) for (int dx = -4; dx <= 4; dx++) {
            int nx = cx + dx, nz = cz + dz;
            if (nx < 0 || nz < 0 || nx >= S || nz >= S || !free[nz * S + nx]) continue;
            float ex = x(nz * S + nx) - px, ez = z(nz * S + nx) - pz, d = ex * ex + ez * ez;
            if (d < bd) { bd = d; best = nz * S + nx; }
        }
        return best;
    }

    /** Можно ли пройти по прямой. */
    boolean clear(float ax, float az, float bx, float bz) {
        float dx = bx - ax, dz = bz - az;
        int n = (int) (Math.sqrt(dx * dx + dz * dz) / 0.25f) + 1;
        for (int i = 1; i < n; i++) {
            int cx = Math.round((ax + dx * i / n) / CELL) + S / 2, cz = Math.round((az + dz * i / n) / CELL) + S / 2;
            if (cx < 0 || cz < 0 || cx >= S || cz >= S || !free[cz * S + cx]) return false;
        }
        return true;
    }

    /** Путь парами x,z, включая цель; null, если дойти нельзя. */
    float[] path(float ax, float az, float bx, float bz) {
        int start = node(ax, az), goal = node(bx, bz);
        if (start < 0 || goal < 0) return null;
        Arrays.fill(from, -1);
        int head = 0, tail = 0;
        queue[tail++] = goal;
        from[goal] = goal;
        while (head < tail && from[start] < 0) {
            int c = queue[head++];
            for (int k = 0; k < 8; k++) {
                int sx = k == 0 || k == 4 || k == 5 ? 1 : k == 1 || k == 6 || k == 7 ? -1 : 0;
                int sz = k == 2 || k == 4 || k == 6 ? 1 : k == 3 || k == 5 || k == 7 ? -1 : 0;
                int e = c + sx + sz * S;
                if (!free[e] || from[e] >= 0 || (k > 3 && (!free[c + sx] || !free[c + sz * S]))) continue;
                from[e] = c;
                queue[tail++] = e;
            }
        }
        if (from[start] < 0) return null;
        int n = 1;
        for (int c = start; c != goal; c = from[c]) n++;
        float[] p = new float[n * 2];
        int i = 0;
        for (int c = start; ; c = from[c]) {
            p[i++] = x(c); p[i++] = z(c);
            if (c == goal) return p;
        }
    }
}
