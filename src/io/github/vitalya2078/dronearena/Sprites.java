package io.github.vitalya2078.dronearena;

/** Мягкие пятна: тени на полу, искры, следы пуль. Вершина: позиция 3, uv 2, цвет 4. */
final class Sprites {
    static final int STRIDE = 9;
    private static final float[] U = {-1, 1, 1, -1, 1, -1}, W = {-1, -1, 1, -1, 1, 1};

    float[] v = new float[STRIDE * 6 * 128];
    int size;

    void clear() { size = 0; }
    int vertices() { return size / STRIDE; }

    /** Прямоугольник с центром (x,y,z) и полуосями a и b. */
    void quad(float x, float y, float z, float ax, float ay, float az, float bx, float by, float bz,
              float r, float g, float b, float alpha) {
        if (size + STRIDE * 6 > v.length) v = java.util.Arrays.copyOf(v, v.length * 2);
        for (int i = 0; i < 6; i++) {
            float u = U[i], w = W[i];
            v[size++] = x + ax * u + bx * w; v[size++] = y + ay * u + by * w; v[size++] = z + az * u + bz * w;
            v[size++] = u; v[size++] = w;
            v[size++] = r; v[size++] = g; v[size++] = b; v[size++] = alpha;
        }
    }

    /** Плоский треугольник на полу без размытия (тени от построек). */
    void flat(float ax, float az, float bx, float bz, float cx, float cz, float y, float alpha) {
        if (size + STRIDE * 3 > v.length) v = java.util.Arrays.copyOf(v, v.length * 2);
        for (int i = 0; i < 3; i++) {
            v[size++] = i == 0 ? ax : i == 1 ? bx : cx; v[size++] = y; v[size++] = i == 0 ? az : i == 1 ? bz : cz;
            v[size++] = 0; v[size++] = 0;
            v[size++] = 0; v[size++] = 0.02f; v[size++] = 0.06f; v[size++] = alpha;
        }
    }

    void shadow(float x, float z, float rx, float rz, float alpha) {
        quad(x, 0.058f, z, rx, 0, 0, 0, 0, -rz, 0, 0, 0.02f, alpha);
    }
}
