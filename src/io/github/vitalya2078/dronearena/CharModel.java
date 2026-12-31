package io.github.vitalya2078.dronearena;

import android.opengl.GLES20;
import android.opengl.Matrix;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/**
 * Солдат с настоящей моделью (зона Claude Duet): res/raw/soldier.bin из tools/models.py (Quaternius, CC0).
 * Скелет считает видеокарта: в шейдер идут матрицы 23 костей (кадры запечены заранее, между кадрами — смесь).
 * Нет файла — available() = false, и враги рисуются старыми кубиками.
 */
final class CharModel {
    static final int IDLE = 0, WALK = 1, RUN = 2, SHOOT = 3, HIT = 4, DEFEAT = 5;

    private static float[] verts;      // развёрнутые треугольники: pos3 nor3 mat1 j4 w4
    private static int count, bones;
    private static float[][] colors;   // [материал] = враг rgb, игрок rgb
    private static float[][][] clips;  // [клип][кадр] = (bones + 1) * 12
    private static float[] fps;
    private static boolean[] loop;

    private int program, vbo, uVP, uModel, uBones, uCols, uCam, uFog, uFogDen, uSun, uAmb, uFlash;
    private final int[] attr = new int[5];
    private final float[] bonesNow = new float[24 * 12], cols = new float[6 * 3], tmp = new float[16];

    /** Прочитать файл один раз (через Textures.decoder.raw). */
    static void load() {
        if (verts != null || Textures.decoder == null) return;
        try {
            byte[] raw = Textures.decoder.raw("soldier");
            if (raw == null) return;
            ByteBuffer b = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
            if (b.getInt() != 0x314C444D) return; // 'MDL1'
            int v = b.getInt(), ni = b.getInt(), j = b.getInt(), m = b.getInt(), c = b.getInt();
            if (j > 23 || m > 6) return; // столько костей и цветов помещается в шейдер
            float[] vx = new float[v * 15];
            for (int i = 0; i < v; i++) {
                int o = i * 15;
                vx[o] = b.getFloat(); vx[o + 1] = b.getFloat(); vx[o + 2] = b.getFloat();
                vx[o + 3] = b.get() / 127f; vx[o + 4] = b.get() / 127f; vx[o + 5] = b.get() / 127f;
                vx[o + 6] = b.get() & 255;
                for (int k = 0; k < 4; k++) vx[o + 7 + k] = b.get() & 255;
                for (int k = 0; k < 4; k++) vx[o + 11 + k] = (b.get() & 255) / 255f;
            }
            float[] out = new float[ni * 15];
            for (int i = 0; i < ni; i++) System.arraycopy(vx, (b.getShort() & 0xFFFF) * 15, out, i * 15, 15);
            float[][] cl = new float[m][6];
            for (int i = 0; i < m; i++) for (int k = 0; k < 6; k++) cl[i][k] = b.getFloat();
            float[][][] cs = new float[c][][]; float[] f = new float[c]; boolean[] lp = new boolean[c];
            for (int i = 0; i < c; i++) {
                b.position(b.position() + 16);
                f[i] = b.getFloat(); int n = b.getInt(); lp[i] = b.getInt() != 0;
                cs[i] = new float[n][(j + 1) * 12];
                for (int k = 0; k < n; k++) for (int q = 0; q < (j + 1) * 12; q++) cs[i][k][q] = b.getFloat();
            }
            bones = j; count = ni; colors = cl; clips = cs; fps = f; loop = lp; verts = out;
        } catch (Exception e) {
            verts = null;
        }
    }

    static boolean available() { return verts != null; }

    static float duration(int clip) { return clips[clip].length / fps[clip]; }

    private static final String VS =
        "attribute vec3 aPos;\nattribute vec3 aNor;\nattribute float aMat;\nattribute vec4 aJ;\nattribute vec4 aW;\n" +
        "uniform mat4 uVP;\nuniform mat4 uModel;\nuniform vec4 uBones[69];\nuniform vec3 uCols[6];\n" +
        "varying vec3 vN;\nvarying vec3 vW;\nvarying vec3 vC;\n" +
        "mat4 bone(float i){ int k = int(i) * 3;\n" +
        "  return mat4(uBones[k].x, uBones[k + 1].x, uBones[k + 2].x, 0.0, uBones[k].y, uBones[k + 1].y, uBones[k + 2].y, 0.0,\n" +
        "              uBones[k].z, uBones[k + 1].z, uBones[k + 2].z, 0.0, uBones[k].w, uBones[k + 1].w, uBones[k + 2].w, 1.0); }\n" +
        "void main(){\n" +
        "  mat4 s = bone(aJ.x) * aW.x + bone(aJ.y) * aW.y + bone(aJ.z) * aW.z + bone(aJ.w) * aW.w;\n" +
        "  vec4 w = uModel * (s * vec4(aPos, 1.0));\n" +
        "  vN = mat3(uModel) * (mat3(s) * aNor); vW = w.xyz;\n" +
        "  int m = int(aMat + 0.5);\n" +
        "  vC = m == 0 ? uCols[0] : m == 1 ? uCols[1] : m == 2 ? uCols[2] : m == 3 ? uCols[3] : m == 4 ? uCols[4] : uCols[5];\n" +
        "  gl_Position = uVP * w;\n}\n";

    private static final String FS = Shaders.PREC +
        "uniform vec3 uCam;\nuniform vec3 uFog;\nuniform float uFogDen;\nuniform vec3 uSun;\nuniform vec3 uAmb;\nuniform float uFlash;\n" +
        "varying vec3 vN;\nvarying vec3 vW;\nvarying vec3 vC;\n" +
        "void main(){\n" +
        "  vec3 n = normalize(vN);\n" +
        "  vec3 L = vec3(0.42, 0.72, 0.55);\n" +
        "  vec3 V = normalize(uCam - vW);\n" +
        "  float d = max(dot(n, L), 0.0);\n" +
        "  float rim = pow(1.0 - max(dot(n, V), 0.0), 3.0);\n" +
        "  vec3 base = vC * 1.5 + 0.05;\n" + // модель тёмная: светлее, чтобы читалась у стены и в тени
        "  vec3 c = base * (uAmb * (0.95 + 0.3 * n.y) + uSun * d * 1.1) + rim * 0.35 * uAmb;\n" +
        "  c += uSun * pow(max(dot(n, normalize(L + V)), 0.0), 24.0) * 0.12;\n" +
        "  c = mix(c, vec3(1.0), uFlash);\n" +
        "  float f = 1.0 - exp(-length(vW - uCam) * uFogDen);\n" +
        "  gl_FragColor = vec4(mix(c, uFog, f * 0.8), 1.0);\n}\n";

    /** В onSurfaceCreated. */
    void init() {
        program = 0;
        load();
        if (verts == null) return;
        program = GameRenderer.program(VS, FS, "aPos", "aNor", "aMat", "aJ", "aW");
        String[] names = {"aPos", "aNor", "aMat", "aJ", "aW"};
        for (int i = 0; i < 5; i++) attr[i] = GLES20.glGetAttribLocation(program, names[i]);
        uVP = GLES20.glGetUniformLocation(program, "uVP"); uModel = GLES20.glGetUniformLocation(program, "uModel");
        uBones = GLES20.glGetUniformLocation(program, "uBones"); uCols = GLES20.glGetUniformLocation(program, "uCols");
        uCam = GLES20.glGetUniformLocation(program, "uCam"); uFog = GLES20.glGetUniformLocation(program, "uFog");
        uFogDen = GLES20.glGetUniformLocation(program, "uFogDen"); uSun = GLES20.glGetUniformLocation(program, "uSun");
        uAmb = GLES20.glGetUniformLocation(program, "uAmb"); uFlash = GLES20.glGetUniformLocation(program, "uFlash");
        int[] id = new int[1];
        GLES20.glGenBuffers(1, id, 0); vbo = id[0];
        FloatBuffer fb = ByteBuffer.allocateDirect(verts.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        fb.put(verts).position(0);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vbo);
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, verts.length * 4, fb, GLES20.GL_STATIC_DRAW);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
    }

    boolean ready() { return program != 0; }

    /** Общие для кадра: камера, свет, дымка. */
    void begin(float[] vp, float[] cam, float[] sun, float[] amb, float[] fog, float fogDen) {
        GLES20.glUseProgram(program);
        GLES20.glUniformMatrix4fv(uVP, 1, false, vp, 0);
        GLES20.glUniform3f(uCam, cam[0], cam[1], cam[2]);
        GLES20.glUniform3f(uSun, sun[0], sun[1], sun[2]);
        GLES20.glUniform3f(uAmb, amb[0], amb[1], amb[2]);
        GLES20.glUniform3f(uFog, fog[0], fog[1], fog[2]);
        GLES20.glUniform1f(uFogDen, fogDen);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vbo);
        int[] n = {3, 3, 1, 4, 4}; int off = 0;
        for (int i = 0; i < 5; i++) {
            if (attr[i] >= 0) {
                GLES20.glEnableVertexAttribArray(attr[i]);
                GLES20.glVertexAttribPointer(attr[i], n[i], GLES20.GL_FLOAT, false, 60, off * 4);
            }
            off += n[i];
        }
    }

    void end() {
        for (int a : attr) if (a >= 0) GLES20.glDisableVertexAttribArray(a);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
    }

    /** Поза клипа в момент t (секунды); для повторяющихся по кругу. Заполняет bonesNow. */
    private void pose(int clip, float t) {
        float[][] fr = clips[clip];
        int n = fr.length;
        float x = t * fps[clip];
        int a; float k;
        if (loop[clip]) { x = x % n; if (x < 0) x += n; a = (int) x; k = x - a; }
        else { x = Math.max(0, Math.min(n - 1, x)); a = Math.min(n - 2, (int) x); k = x - a; }
        float[] A = fr[a], B = fr[(a + 1) % n];
        for (int i = 0; i < (bones + 1) * 12; i++) bonesNow[i] = A[i] + (B[i] - A[i]) * k;
    }

    /** Нарисовать солдата: место, поворот (yaw как у врагов: 0 — лицом к -Z), клип и время, цвета (игрок или враг). */
    void draw(float x, float y, float z, float yaw, float tilt, int clip, float t, boolean player, float flash) {
        pose(clip, t);
        Matrix.setIdentityM(tmp, 0);
        Matrix.translateM(tmp, 0, x, y, z);
        Matrix.rotateM(tmp, 0, (float) Math.toDegrees(yaw) + 180f, 0, 1, 0);
        if (tilt != 0) Matrix.rotateM(tmp, 0, tilt, 1, 0, 0);
        GLES20.glUniformMatrix4fv(uModel, 1, false, tmp, 0);
        GLES20.glUniform4fv(uBones, bones * 3, bonesNow, 0);
        for (int i = 0; i < 6; i++) {
            float[] c = colors[Math.min(i, colors.length - 1)];
            cols[i * 3] = c[player ? 3 : 0]; cols[i * 3 + 1] = c[player ? 4 : 1]; cols[i * 3 + 2] = c[player ? 5 : 2];
        }
        GLES20.glUniform3fv(uCols, 6, cols, 0);
        GLES20.glUniform1f(uFlash, flash);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, count);
    }

    /**
     * Для проверок без видеокарты: скелет на процессоре. Треугольники позы в осях модели (лицом к +Z):
     * по 9 чисел координат на треугольник и по 3 числа цвета (враг или игрок).
     */
    static float[][] skinned(int clip, float t, boolean player) {
        CharModel m = new CharModel();
        m.pose(clip, t);
        int tri = count / 3;
        float[] pos = new float[tri * 9], col = new float[tri * 3];
        for (int i = 0; i < count; i++) {
            int o = i * 15;
            float x = 0, y = 0, z = 0;
            for (int k = 0; k < 4; k++) {
                float w = verts[o + 11 + k];
                if (w == 0) continue;
                int b = (int) verts[o + 7 + k] * 12;
                float px = verts[o], py = verts[o + 1], pz = verts[o + 2];
                x += w * (m.bonesNow[b] * px + m.bonesNow[b + 1] * py + m.bonesNow[b + 2] * pz + m.bonesNow[b + 3]);
                y += w * (m.bonesNow[b + 4] * px + m.bonesNow[b + 5] * py + m.bonesNow[b + 6] * pz + m.bonesNow[b + 7]);
                z += w * (m.bonesNow[b + 8] * px + m.bonesNow[b + 9] * py + m.bonesNow[b + 10] * pz + m.bonesNow[b + 11]);
            }
            pos[i * 3] = x; pos[i * 3 + 1] = y; pos[i * 3 + 2] = z;
            if (i % 3 == 0) {
                float[] c = colors[(int) verts[o + 6]];
                int q = i / 3 * 3;
                col[q] = c[player ? 3 : 0]; col[q + 1] = c[player ? 4 : 1]; col[q + 2] = c[player ? 5 : 2];
            }
        }
        return new float[][]{pos, col};
    }

    /** Где кисть правой руки в мире после draw() (для автомата): out = x, y, z. */
    void hand(float[] out) {
        int o = bones * 12;
        float lx = bonesNow[o + 3], ly = bonesNow[o + 7], lz = bonesNow[o + 11];
        out[0] = tmp[0] * lx + tmp[4] * ly + tmp[8] * lz + tmp[12];
        out[1] = tmp[1] * lx + tmp[5] * ly + tmp[9] * lz + tmp[13];
        out[2] = tmp[2] * lx + tmp[6] * ly + tmp[10] * lz + tmp[14];
    }
}
