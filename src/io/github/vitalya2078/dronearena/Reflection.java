package io.github.vitalya2078.dronearena;

import android.opengl.GLES20;
import android.opengl.Matrix;

/**
 * Плоское отражение в море (зона Claude Duet), только на высоком качестве и на острове.
 * Мир перерисовывается зеркально относительно воды (y = SEA_Y) в текстуру половинного размера,
 * море берёт из неё отражение по экранным координатам с искажением волнами.
 */
final class Reflection {
    static final float SEA_Y = -0.5f; // высота моря в Scene.sea()
    private static final int GL_FRAMEBUFFER = 0x8D40, GL_RENDERBUFFER = 0x8D41, GL_COLOR_ATTACHMENT0 = 0x8CE0,
        GL_DEPTH_ATTACHMENT = 0x8D00, GL_DEPTH_COMPONENT16 = 0x81A5, GL_FRAMEBUFFER_COMPLETE = 0x8CD5;

    private int fbo, tex, rb, w, h;
    private boolean ready;
    /** Зеркало: y' = 2·SEA_Y − y. */
    final float[] mirror = new float[16];
    final float[] vp = new float[16];
    final float[] cam = new float[3];
    final float[] sky = new float[20];

    Reflection() {
        Matrix.setIdentityM(mirror, 0);
        mirror[5] = -1;
        mirror[13] = 2 * SEA_Y;
    }

    void init() { fbo = tex = rb = 0; ready = false; }

    void resize(int fullW, int fullH) {
        w = Math.max(1, fullW / 2); h = Math.max(1, fullH / 2);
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
        GLES20.glRenderbufferStorage(GL_RENDERBUFFER, GL_DEPTH_COMPONENT16, w, h);
        if (fbo == 0) { GLES20.glGenFramebuffers(1, id, 0); fbo = id[0]; }
        GLES20.glBindFramebuffer(GL_FRAMEBUFFER, fbo);
        GLES20.glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, tex, 0);
        GLES20.glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_RENDERBUFFER, rb);
        ready = GLES20.glCheckFramebufferStatus(GL_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE;
        GLES20.glBindFramebuffer(GL_FRAMEBUFFER, 0);
        GLES20.glBindRenderbuffer(GL_RENDERBUFFER, 0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0);
    }

    boolean wanted(Game g) { return ready && Gfx.quality >= Gfx.HIGH && g.level.id == Level.ISLAND; }

    /** Видно ли море: хоть одна точка кольца воды вокруг острова попадает в кадр. Дома не учитываются. */
    boolean seaInView(float[] sceneVp) {
        for (int i = 0; i < 24; i++) {
            double a = 2 * Math.PI * i / 24;
            for (int k = 0; k < 2; k++) {
                float r = Level.shore(a) + (k == 0 ? 3 : 40);
                float x = (float) Math.cos(a) * r, z = (float) Math.sin(a) * r;
                float cx = sceneVp[0] * x + sceneVp[4] * SEA_Y + sceneVp[8] * z + sceneVp[12];
                float cy = sceneVp[1] * x + sceneVp[5] * SEA_Y + sceneVp[9] * z + sceneVp[13];
                float cw = sceneVp[3] * x + sceneVp[7] * SEA_Y + sceneVp[11] * z + sceneVp[15];
                if (cw > 0 && Math.abs(cx) < cw * 1.1f && Math.abs(cy) < cw * 1.1f) return true;
            }
        }
        return false;
    }

    /** Зеркальные матрица, камера и небо для прохода отражения. */
    void prepare(float[] sceneVp, float[] sceneCam, float[] sceneSky) {
        Matrix.multiplyMM(vp, 0, sceneVp, 0, mirror, 0);
        cam[0] = sceneCam[0]; cam[1] = 2 * SEA_Y - sceneCam[1]; cam[2] = sceneCam[2];
        System.arraycopy(sceneSky, 0, sky, 0, 20);
        for (int i = 0; i < 4; i++) sky[i * 5 + 3] = -sky[i * 5 + 3]; // взгляд в небе — вниз, зеркально
    }

    void begin() {
        GLES20.glBindFramebuffer(GL_FRAMEBUFFER, fbo);
        GLES20.glViewport(0, 0, w, h);
    }

    void end() { GLES20.glBindFramebuffer(GL_FRAMEBUFFER, 0); }

    int texture() { return tex; }
}
