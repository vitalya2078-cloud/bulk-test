package android.opengl;

/** Замена android.opengl.Matrix для JVM: то, что использует игра. */
public final class Matrix {
    public static void setIdentityM(float[] m, int o) { for (int i = 0; i < 16; i++) m[o + i] = i % 5 == 0 ? 1 : 0; }
    public static void translateM(float[] m, int o, float x, float y, float z) {
        for (int i = 0; i < 4; i++) m[o + 12 + i] += m[o + i] * x + m[o + 4 + i] * y + m[o + 8 + i] * z;
    }
    public static void scaleM(float[] m, int o, float x, float y, float z) {
        for (int i = 0; i < 4; i++) { m[o + i] *= x; m[o + 4 + i] *= y; m[o + 8 + i] *= z; }
    }
    public static void rotateM(float[] m, int o, float deg, float x, float y, float z) {
        float l = (float) Math.sqrt(x * x + y * y + z * z); x /= l; y /= l; z /= l;
        float c = (float) Math.cos(Math.toRadians(deg)), s = (float) Math.sin(Math.toRadians(deg)), k = 1 - c;
        float[] r = {x * x * k + c, y * x * k + z * s, x * z * k - y * s, 0, x * y * k - z * s, y * y * k + c, y * z * k + x * s, 0,
                x * z * k + y * s, y * z * k - x * s, z * z * k + c, 0, 0, 0, 0, 1};
        float[] t = new float[16], src = new float[16];
        System.arraycopy(m, o, src, 0, 16);
        multiplyMM(t, 0, src, 0, r, 0);
        System.arraycopy(t, 0, m, o, 16);
    }
    public static void multiplyMM(float[] d, int o, float[] a, int ao, float[] b, int bo) {
        for (int c = 0; c < 4; c++) for (int r = 0; r < 4; r++) {
            float v = 0;
            for (int k = 0; k < 4; k++) v += a[ao + k * 4 + r] * b[bo + c * 4 + k];
            d[o + c * 4 + r] = v;
        }
    }
}
