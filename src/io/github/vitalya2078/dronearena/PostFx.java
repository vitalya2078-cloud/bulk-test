package io.github.vitalya2078.dronearena;

import android.opengl.GLES20;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/**
 * Постобработка (зона Claude Duet): кадр рисуется в текстуру, потом одним проходом на экран
 * со сглаживанием FXAA, цветокоррекцией, виньеткой и лёгким зерном против полос.
 * Нужен GL_OES_packed_depth_stencil (тени построек рисуются через трафарет); без него и на
 * низком качестве кадр идёт прямо на экран, как раньше.
 */
final class PostFx {
    private static final int GL_DEPTH24_STENCIL8_OES = 0x88F0;
    private static final int GL_FRAMEBUFFER = 0x8D40, GL_RENDERBUFFER = 0x8D41, GL_COLOR_ATTACHMENT0 = 0x8CE0,
        GL_DEPTH_ATTACHMENT = 0x8D00, GL_STENCIL_ATTACHMENT = 0x8D20, GL_FRAMEBUFFER_COMPLETE = 0x8CD5;

    private int prog, vbo, fbo, tex, rb, w, h;
    private boolean supported, ready, active;
    private int uTex, uPx, uTime, uGain, uLift, uSat, uContrast, uVignette, uFxaa;
    private int uRays, uSunUv, uRayCol, uBlur, uInvVP, uPrevVP;
    private final float[] inv = new float[16], prevVp = new float[16], clip = new float[4];
    private boolean havePrev;

    static final String V =
        "attribute vec2 aPos;\nvarying vec2 vUv;\n" +
        "void main(){ vUv = aPos * 0.5 + 0.5; gl_Position = vec4(aPos, 0.0, 1.0); }\n";

    static final String F =
        "#ifdef GL_FRAGMENT_PRECISION_HIGH\nprecision highp float;\n#else\nprecision mediump float;\n#endif\n" +
        "uniform sampler2D uTex;\nuniform vec2 uPx;\nuniform float uTime;\nuniform vec3 uGain;\nuniform vec3 uLift;\n" +
        "uniform float uSat;\nuniform float uContrast;\nuniform float uVignette;\nuniform float uFxaa;\n" +
        "uniform float uRays;\nuniform vec2 uSunUv;\nuniform vec3 uRayCol;\nuniform float uBlur;\n" +
        "uniform mat4 uInvVP;\nuniform mat4 uPrevVP;\n" +
        "varying vec2 vUv;\n" +
        "const vec3 L = vec3(0.299, 0.587, 0.114);\n" +
        // FXAA (упрощённый вариант Т. Лоттса): размывает только вдоль найденного края.
        "vec3 fxaa(vec2 uv){\n" +
        "  vec3 nw = texture2D(uTex, uv + vec2(-1.0, -1.0) * uPx).rgb;\n" +
        "  vec3 ne = texture2D(uTex, uv + vec2(1.0, -1.0) * uPx).rgb;\n" +
        "  vec3 sw = texture2D(uTex, uv + vec2(-1.0, 1.0) * uPx).rgb;\n" +
        "  vec3 se = texture2D(uTex, uv + vec2(1.0, 1.0) * uPx).rgb;\n" +
        "  vec3 m = texture2D(uTex, uv).rgb;\n" +
        "  float lnw = dot(nw, L), lne = dot(ne, L), lsw = dot(sw, L), lse = dot(se, L), lm = dot(m, L);\n" +
        "  float lmin = min(lm, min(min(lnw, lne), min(lsw, lse)));\n" +
        "  float lmax = max(lm, max(max(lnw, lne), max(lsw, lse)));\n" +
        "  if (lmax - lmin < max(0.04, lmax * 0.12)) return m;\n" +
        "  vec2 dir = vec2(-((lnw + lne) - (lsw + lse)), (lnw + lsw) - (lne + lse));\n" +
        "  float red = max((lnw + lne + lsw + lse) * 0.03125, 1.0 / 128.0);\n" +
        "  float rcp = 1.0 / (min(abs(dir.x), abs(dir.y)) + red);\n" +
        "  dir = clamp(dir * rcp, -8.0, 8.0) * uPx;\n" +
        "  vec3 a = 0.5 * (texture2D(uTex, uv + dir * (1.0 / 3.0 - 0.5)).rgb + texture2D(uTex, uv + dir * (2.0 / 3.0 - 0.5)).rgb);\n" +
        "  vec3 b = a * 0.5 + 0.25 * (texture2D(uTex, uv - dir * 0.5).rgb + texture2D(uTex, uv + dir * 0.5).rgb);\n" +
        "  float lb = dot(b, L);\n" +
        "  return (lb < lmin || lb > lmax) ? a : b;\n" +
        "}\n" +
        "void main(){\n" +
        "  vec3 c;\n" +
        "  vec2 vel = vec2(0.0);\n" +
        "  if (uBlur > 0.5) {\n" + // размытие при повороте камеры: где эта точка неба была в прошлом кадре
        "    vec4 wp = uInvVP * vec4(vUv * 2.0 - 1.0, 1.0, 1.0);\n" +
        "    vec4 pp = uPrevVP * vec4(wp.xyz / wp.w, 1.0);\n" +
        "    if (pp.w > 0.0) vel = clamp((vUv - (pp.xy / pp.w * 0.5 + 0.5)) * 0.35, -0.012, 0.012);\n" +
        "  }\n" +
        "  if (dot(vel, vel) > 1e-6) {\n" +
        "    c = vec3(0.0);\n" +
        "    for (int i = 0; i < 6; i++) c += texture2D(uTex, vUv - vel * (float(i) / 5.0 - 0.5)).rgb;\n" +
        "    c /= 6.0;\n" +
        "  } else c = uFxaa > 0.5 ? fxaa(vUv) : texture2D(uTex, vUv).rgb;\n" +
        "  if (uRays > 0.01) {\n" + // объёмный свет: яркое небо у солнца тянется лучами к зрителю
        "    vec2 st = (uSunUv - vUv) / 14.0;\n" +
        "    vec2 q = vUv + st * fract(sin(dot(vUv, vec2(91.3, 47.7))) * 1753.1);\n" + // сдвиг вразнобой против полос
        "    float acc = 0.0, wgt = 1.0;\n" +
        "    for (int i = 0; i < 14; i++) {\n" +
        "      q += st;\n" +
        "      vec3 sm = texture2D(uTex, clamp(q, 0.001, 0.999)).rgb;\n" +
        "      acc += max(dot(sm, L) - 0.7, 0.0) * wgt;\n" +
        "      wgt *= 0.92;\n" +
        "    }\n" +
        "    c += uRayCol * acc * 0.3 * uRays;\n" +
        "  }\n" +
        // Цветокоррекция: подъём теней, усиление светов, мягкая S-кривая, насыщенность.
        "  c = c * uGain + uLift * (1.0 - c);\n" +
        "  c = clamp(c, 0.0, 1.0);\n" +
        "  c = mix(c, c * c * (3.0 - 2.0 * c), uContrast);\n" +
        "  float l = dot(c, L);\n" +
        "  c = mix(vec3(l), c, uSat);\n" +
        // Виньетка по краям кадра.
        "  vec2 d = (vUv - 0.5) * vec2(1.0, 0.75);\n" +
        "  c *= 1.0 - uVignette * smoothstep(0.08, 0.42, dot(d, d));\n" +
        // Зерно в полшага цвета: убирает полосы на небе и в тумане.
        "  float n = fract(sin(dot(vUv * 1000.0 + uTime, vec2(12.9898, 78.233))) * 43758.5453);\n" +
        "  c += (n - 0.5) / 255.0;\n" +
        "  gl_FragColor = vec4(c, 1.0);\n" +
        "}\n";

    private void project(float[] m, float x, float y, float z) {
        for (int r = 0; r < 4; r++) clip[r] = m[r] * x + m[4 + r] * y + m[8 + r] * z + m[12 + r];
    }

    /** Обратная матрица 4×4 (по столбцам, как в OpenGL); false, если не обращается. */
    static boolean invert(float[] m, float[] o) {
        float[] t = new float[16];
        t[0] = m[5] * m[10] * m[15] - m[5] * m[11] * m[14] - m[9] * m[6] * m[15] + m[9] * m[7] * m[14] + m[13] * m[6] * m[11] - m[13] * m[7] * m[10];
        t[4] = -m[4] * m[10] * m[15] + m[4] * m[11] * m[14] + m[8] * m[6] * m[15] - m[8] * m[7] * m[14] - m[12] * m[6] * m[11] + m[12] * m[7] * m[10];
        t[8] = m[4] * m[9] * m[15] - m[4] * m[11] * m[13] - m[8] * m[5] * m[15] + m[8] * m[7] * m[13] + m[12] * m[5] * m[11] - m[12] * m[7] * m[9];
        t[12] = -m[4] * m[9] * m[14] + m[4] * m[10] * m[13] + m[8] * m[5] * m[14] - m[8] * m[6] * m[13] - m[12] * m[5] * m[10] + m[12] * m[6] * m[9];
        t[1] = -m[1] * m[10] * m[15] + m[1] * m[11] * m[14] + m[9] * m[2] * m[15] - m[9] * m[3] * m[14] - m[13] * m[2] * m[11] + m[13] * m[3] * m[10];
        t[5] = m[0] * m[10] * m[15] - m[0] * m[11] * m[14] - m[8] * m[2] * m[15] + m[8] * m[3] * m[14] + m[12] * m[2] * m[11] - m[12] * m[3] * m[10];
        t[9] = -m[0] * m[9] * m[15] + m[0] * m[11] * m[13] + m[8] * m[1] * m[15] - m[8] * m[3] * m[13] - m[12] * m[1] * m[11] + m[12] * m[3] * m[9];
        t[13] = m[0] * m[9] * m[14] - m[0] * m[10] * m[13] - m[8] * m[1] * m[14] + m[8] * m[2] * m[13] + m[12] * m[1] * m[10] - m[12] * m[2] * m[9];
        t[2] = m[1] * m[6] * m[15] - m[1] * m[7] * m[14] - m[5] * m[2] * m[15] + m[5] * m[3] * m[14] + m[13] * m[2] * m[7] - m[13] * m[3] * m[6];
        t[6] = -m[0] * m[6] * m[15] + m[0] * m[7] * m[14] + m[4] * m[2] * m[15] - m[4] * m[3] * m[14] - m[12] * m[2] * m[7] + m[12] * m[3] * m[6];
        t[10] = m[0] * m[5] * m[15] - m[0] * m[7] * m[13] - m[4] * m[1] * m[15] + m[4] * m[3] * m[13] + m[12] * m[1] * m[7] - m[12] * m[3] * m[5];
        t[14] = -m[0] * m[5] * m[14] + m[0] * m[6] * m[13] + m[4] * m[1] * m[14] - m[4] * m[2] * m[13] - m[12] * m[1] * m[6] + m[12] * m[2] * m[5];
        t[3] = -m[1] * m[6] * m[11] + m[1] * m[7] * m[10] + m[5] * m[2] * m[11] - m[5] * m[3] * m[10] - m[9] * m[2] * m[7] + m[9] * m[3] * m[6];
        t[7] = m[0] * m[6] * m[11] - m[0] * m[7] * m[10] - m[4] * m[2] * m[11] + m[4] * m[3] * m[10] + m[8] * m[2] * m[7] - m[8] * m[3] * m[6];
        t[11] = -m[0] * m[5] * m[11] + m[0] * m[7] * m[9] + m[4] * m[1] * m[11] - m[4] * m[3] * m[9] - m[8] * m[1] * m[7] + m[8] * m[3] * m[5];
        t[15] = m[0] * m[5] * m[10] - m[0] * m[6] * m[9] - m[4] * m[1] * m[10] + m[4] * m[2] * m[9] + m[8] * m[1] * m[6] - m[8] * m[2] * m[5];
        float det = m[0] * t[0] + m[1] * t[4] + m[2] * t[8] + m[3] * t[12];
        if (Math.abs(det) < 1e-12f) return false;
        for (int i = 0; i < 16; i++) o[i] = t[i] / det;
        return true;
    }

    /** В onSurfaceCreated: контекст новый, всё старое пропало. */
    void init() {
        String ext = GLES20.glGetString(GLES20.GL_EXTENSIONS);
        supported = ext != null && ext.contains("GL_OES_packed_depth_stencil");
        prog = GameRenderer.program(V, F, "aPos");
        uTex = GLES20.glGetUniformLocation(prog, "uTex");
        uPx = GLES20.glGetUniformLocation(prog, "uPx");
        uTime = GLES20.glGetUniformLocation(prog, "uTime");
        uGain = GLES20.glGetUniformLocation(prog, "uGain");
        uLift = GLES20.glGetUniformLocation(prog, "uLift");
        uSat = GLES20.glGetUniformLocation(prog, "uSat");
        uContrast = GLES20.glGetUniformLocation(prog, "uContrast");
        uVignette = GLES20.glGetUniformLocation(prog, "uVignette");
        uFxaa = GLES20.glGetUniformLocation(prog, "uFxaa");
        uRays = GLES20.glGetUniformLocation(prog, "uRays");
        uSunUv = GLES20.glGetUniformLocation(prog, "uSunUv");
        uRayCol = GLES20.glGetUniformLocation(prog, "uRayCol");
        uBlur = GLES20.glGetUniformLocation(prog, "uBlur");
        uInvVP = GLES20.glGetUniformLocation(prog, "uInvVP");
        uPrevVP = GLES20.glGetUniformLocation(prog, "uPrevVP");
        havePrev = false;
        int[] b = new int[1];
        GLES20.glGenBuffers(1, b, 0);
        vbo = b[0];
        float[] tri = {-1, -1, 3, -1, -1, 3}; // один треугольник на весь экран
        FloatBuffer fb = ByteBuffer.allocateDirect(tri.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        fb.put(tri).position(0);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vbo);
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, tri.length * 4, fb, GLES20.GL_STATIC_DRAW);
        fbo = tex = rb = 0;
        ready = false;
    }

    /** В onSurfaceChanged: буфер кадра под размер экрана. */
    void resize(int width, int height) {
        w = width; h = height;
        ready = false;
        if (!supported || w <= 0 || h <= 0) return;
        int[] id = new int[1];
        if (tex == 0) { GLES20.glGenTextures(1, id, 0); tex = id[0]; }
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex);
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        if (rb == 0) { GLES20.glGenRenderbuffers(1, id, 0); rb = id[0]; }
        GLES20.glBindRenderbuffer(GL_RENDERBUFFER, rb);
        GLES20.glRenderbufferStorage(GL_RENDERBUFFER, GL_DEPTH24_STENCIL8_OES, w, h);
        if (fbo == 0) { GLES20.glGenFramebuffers(1, id, 0); fbo = id[0]; }
        GLES20.glBindFramebuffer(GL_FRAMEBUFFER, fbo);
        GLES20.glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, tex, 0);
        GLES20.glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_RENDERBUFFER, rb);
        GLES20.glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_STENCIL_ATTACHMENT, GL_RENDERBUFFER, rb);
        ready = GLES20.glCheckFramebufferStatus(GL_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE;
        GLES20.glBindFramebuffer(GL_FRAMEBUFFER, 0);
        GLES20.glBindRenderbuffer(GL_RENDERBUFFER, 0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0);
    }

    /** Перед очисткой кадра. true — рисуем в текстуру. */
    boolean begin() {
        active = ready && Gfx.post();
        if (active) {
            GLES20.glBindFramebuffer(GL_FRAMEBUFFER, fbo);
            GLES20.glViewport(0, 0, w, h);
        }
        return active;
    }

    /** После всего кадра, до HUD: выводит текстуру на экран с эффектами. */
    void end(Level.Look look, float time, float[] vp, float[] cam) {
        if (!active) { havePrev = false; return; }
        GLES20.glBindFramebuffer(GL_FRAMEBUFFER, 0);
        GLES20.glViewport(0, 0, w, h);
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        GLES20.glDisable(GLES20.GL_BLEND);
        GLES20.glDisable(GLES20.GL_STENCIL_TEST);
        GLES20.glDisable(GLES20.GL_CULL_FACE);
        GLES20.glUseProgram(prog);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex);
        GLES20.glUniform1i(uTex, 0);
        GLES20.glUniform2f(uPx, 1f / w, 1f / h);
        GLES20.glUniform1f(uTime, time % 100f);
        GLES20.glUniform1f(uFxaa, 1f);
        if (look.planet > 0.5f) { // арена: тёплый вечер
            GLES20.glUniform3f(uGain, 1.06f, 0.99f, 0.95f);
            GLES20.glUniform3f(uLift, 0.03f, 0.015f, 0.04f);
            GLES20.glUniform1f(uSat, 1.08f);
        } else { // остров: ясный день, чуть теплее света и прохладнее тени
            GLES20.glUniform3f(uGain, 1.04f, 1.02f, 0.97f);
            GLES20.glUniform3f(uLift, 0.01f, 0.018f, 0.035f);
            GLES20.glUniform1f(uSat, 1.12f);
        }
        boolean high = Gfx.quality >= Gfx.HIGH;
        // Объёмный свет: где солнце (на арене — планета) на экране и смотрит ли туда камера.
        float sx, sy, sz;
        if (look.planet > 0.5f) { sx = -0.45f; sy = 0.27f; sz = -0.85f; } else { sx = 0.42f; sy = 0.72f; sz = 0.55f; }
        float rays = 0;
        if (high) {
            project(vp, cam[0] + sx * 100, cam[1] + sy * 100, cam[2] + sz * 100);
            if (clip[3] > 0) {
                float u = clip[0] / clip[3] * 0.5f + 0.5f, v = clip[1] / clip[3] * 0.5f + 0.5f;
                float off = Math.max(Math.abs(u - 0.5f), Math.abs(v - 0.5f));
                rays = Math.max(0, Math.min(1, (1.3f - off) / 0.6f));
                GLES20.glUniform2f(uSunUv, u, v);
            }
        }
        GLES20.glUniform1f(uRays, rays);
        if (look.planet > 0.5f) GLES20.glUniform3f(uRayCol, 1.0f, 0.62f, 0.45f);
        else GLES20.glUniform3f(uRayCol, 1.0f, 0.93f, 0.78f);
        // Размытие при повороте: нужна матрица прошлого кадра.
        boolean blur = high && havePrev && invert(vp, inv);
        GLES20.glUniform1f(uBlur, blur ? 1 : 0);
        GLES20.glUniformMatrix4fv(uInvVP, 1, false, blur ? inv : vp, 0);
        GLES20.glUniformMatrix4fv(uPrevVP, 1, false, havePrev ? prevVp : vp, 0);
        System.arraycopy(vp, 0, prevVp, 0, 16);
        havePrev = true;
        GLES20.glUniform1f(uContrast, 0.22f);
        GLES20.glUniform1f(uVignette, 0.32f);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vbo);
        GLES20.glEnableVertexAttribArray(0);
        GLES20.glVertexAttribPointer(0, 2, GLES20.GL_FLOAT, false, 8, 0);
        for (int i = 1; i < 4; i++) GLES20.glDisableVertexAttribArray(i);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 3);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0);
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
        GLES20.glEnable(GLES20.GL_CULL_FACE);
    }
}
