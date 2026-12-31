package io.github.vitalya2078.dronearena;

/**
 * Накопитель треугольников в мировых координатах. Без Android, проверяется на JVM.
 * Вершина: позиция 3, нормаль 3, цвет 3, свечение 1, узор 1 (см. Shaders).
 */
final class Mesh {
    static final int STRIDE = 11;

    float[] v = new float[STRIDE * 6 * 256];
    int size; // занято float'ов

    float r = 1, g = 1, b = 1, glow, pattern;

    // Текущее преобразование: поворот (строки) + сдвиг, и стек.
    private float[] m = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0};
    private final float[][] stack = new float[8][12];
    private int sp;

    private final float[] c = new float[24]; // углы текущей фигуры

    void clear() { size = 0; sp = 0; identity(); glow = 0; pattern = 0; }
    int vertices() { return size / STRIDE; }

    Mesh color(float r, float g, float b) { this.r = r; this.g = g; this.b = b; glow = 0; return this; }
    Mesh light(float r, float g, float b) { this.r = r; this.g = g; this.b = b; glow = 1; return this; }

    void identity() { m = new float[]{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0}; }
    void push() { System.arraycopy(m, 0, stack[sp++], 0, 12); }
    void pop() { System.arraycopy(stack[--sp], 0, m, 0, 12); }

    void move(float x, float y, float z) {
        for (int i = 0; i < 12; i += 4) m[i + 3] += m[i] * x + m[i + 1] * y + m[i + 2] * z;
    }
    void rotX(float a) { rot(1, 2, a); }
    void rotY(float a) { rot(2, 0, a); }
    void rotZ(float a) { rot(0, 1, a); }

    private void rot(int p, int q, float a) {
        float cs = (float) Math.cos(a), sn = (float) Math.sin(a);
        for (int i = 0; i < 12; i += 4) {
            float u = m[i + p], w = m[i + q];
            m[i + p] = u * cs + w * sn;
            m[i + q] = w * cs - u * sn;
        }
    }

    void box(float cx, float cy, float cz, float sx, float sy, float sz) { taper(cx, cy, cz, sx, sy, sz, 1); }

    /** Брусок, у которого верх сужен (или расширен) в k раз. */
    void taper(float cx, float cy, float cz, float sx, float sy, float sz, float k) {
        float hx = sx / 2, hy = sy / 2, hz = sz / 2;
        for (int i = 0; i < 8; i++) {
            float s = (i & 2) != 0 ? k : 1;
            corner(i, cx + ((i & 1) != 0 ? hx : -hx) * s, cy + ((i & 2) != 0 ? hy : -hy),
                    cz + ((i & 4) != 0 ? hz : -hz) * s);
        }
        face(4, 5, 7, 6); face(1, 0, 2, 3); face(5, 1, 3, 7);
        face(0, 4, 6, 2); face(6, 7, 3, 2); face(0, 1, 5, 4);
    }

    /** Вертикальная n-гранная призма/конус: радиус снизу r0, сверху r1. */
    void prism(float cx, float y0, float y1, float cz, float r0, float r1, int n) {
        for (int i = 0; i < n; i++) {
            float a = 6.2831853f * i / n, d = 6.2831853f * (i + 1) / n;
            float ca = (float) Math.cos(a), sa = (float) Math.sin(a), cd = (float) Math.cos(d), sd = (float) Math.sin(d);
            corner(0, cx + ca * r0, y0, cz + sa * r0); corner(1, cx + cd * r0, y0, cz + sd * r0);
            corner(2, cx + ca * r1, y1, cz + sa * r1); corner(3, cx + cd * r1, y1, cz + sd * r1);
            corner(4, cx, y0, cz); corner(5, cx, y1, cz);
            if (r0 > 1e-4f) { tri(0, 2, 1); tri(4, 0, 1); }
            if (r1 > 1e-4f) { tri(1, 2, 3); tri(5, 3, 2); }
        }
    }

    /** Гранёный шар. */
    void ball(float x, float y, float z, float rad, int n) {
        int rows = Math.max(3, n / 2);
        for (int k = 0; k < rows; k++) {
            double a = Math.PI * k / rows - Math.PI / 2, d = Math.PI * (k + 1) / rows - Math.PI / 2;
            float r0 = rad * (float) Math.cos(a), r1 = rad * (float) Math.cos(d);
            float y0 = y + rad * (float) Math.sin(a), y1 = y + rad * (float) Math.sin(d);
            for (int i = 0; i < n; i++) {
                double p = 2 * Math.PI * i / n, q = 2 * Math.PI * (i + 1) / n;
                float cp = (float) Math.cos(p), spn = (float) Math.sin(p), cq = (float) Math.cos(q), sq = (float) Math.sin(q);
                corner(0, x + cp * r0, y0, z + spn * r0); corner(1, x + cq * r0, y0, z + sq * r0);
                corner(2, x + cp * r1, y1, z + spn * r1); corner(3, x + cq * r1, y1, z + sq * r1);
                if (k > 0) tri(0, 2, 1);
                if (k < rows - 1) tri(1, 2, 3);
            }
        }
    }

    /** Одна вершина как есть, в мировых координатах (рельеф и море). */
    void vertex(float x, float y, float z, float cr, float cg, float cb) {
        if (size + STRIDE > v.length) v = java.util.Arrays.copyOf(v, v.length * 2);
        float[] o = v;
        int s = size;
        o[s] = x; o[s + 1] = y; o[s + 2] = z; o[s + 3] = 0; o[s + 4] = 1; o[s + 5] = 0;
        o[s + 6] = cr; o[s + 7] = cg; o[s + 8] = cb; o[s + 9] = glow; o[s + 10] = pattern;
        size = s + STRIDE;
    }

    /** Двускатная крыша: конёк вдоль X, низ на высоте y. */
    void gable(float x, float y, float z, float sx, float h, float sz) {
        float a = sx / 2, b = sz / 2;
        corner(0, x - a, y, z - b); corner(1, x + a, y, z - b); corner(2, x + a, y, z + b); corner(3, x - a, y, z + b);
        corner(4, x - a, y + h, z); corner(5, x + a, y + h, z);
        face(3, 2, 5, 4); face(1, 0, 4, 5); tri(0, 3, 4); tri(2, 1, 5); face(0, 1, 2, 3);
    }

    private void corner(int i, float x, float y, float z) {
        c[i * 3] = m[0] * x + m[1] * y + m[2] * z + m[3];
        c[i * 3 + 1] = m[4] * x + m[5] * y + m[6] * z + m[7];
        c[i * 3 + 2] = m[8] * x + m[9] * y + m[10] * z + m[11];
    }

    private void face(int a, int b, int d, int e) { tri(a, b, d); tri(a, d, e); }

    /** Треугольник против часовой стрелки; нормаль считается по вершинам. */
    private void tri(int i, int j, int k) {
        i *= 3; j *= 3; k *= 3;
        float ux = c[j] - c[i], uy = c[j + 1] - c[i + 1], uz = c[j + 2] - c[i + 2];
        float wx = c[k] - c[i], wy = c[k + 1] - c[i + 1], wz = c[k + 2] - c[i + 2];
        float nx = uy * wz - uz * wy, ny = uz * wx - ux * wz, nz = ux * wy - uy * wx;
        float l = (float) Math.sqrt(nx * nx + ny * ny + nz * nz) + 1e-12f;
        if (size + STRIDE * 3 > v.length) v = java.util.Arrays.copyOf(v, v.length * 2);
        put(i, nx / l, ny / l, nz / l); put(j, nx / l, ny / l, nz / l); put(k, nx / l, ny / l, nz / l);
    }

    private void put(int i, float nx, float ny, float nz) {
        float[] o = v;
        int s = size;
        o[s] = c[i]; o[s + 1] = c[i + 1]; o[s + 2] = c[i + 2];
        o[s + 3] = nx; o[s + 4] = ny; o[s + 5] = nz;
        o[s + 6] = r; o[s + 7] = g; o[s + 8] = b; o[s + 9] = glow; o[s + 10] = pattern;
        size = s + STRIDE;
    }
}
