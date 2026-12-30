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

    void shadow(float x, float z, float rx, float rz, float alpha) {
        quad(x, 0.025f, z, rx, 0, 0, 0, 0, -rz, 0, 0, 0.02f, alpha);
    }
}
