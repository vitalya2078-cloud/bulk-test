package io.github.vitalya2078.dronearena;

import android.opengl.GLES20;

import java.io.DataInputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Небо из HDRI-карты (зона Claude Duet): верхняя половина панорамы res/raw/sky.bin, её готовит tools/hdri.py из файла .hdr.
 * Цвет хранится как RGBM (свет ярче белого не обрезается), на экране тонируется.
 * Только остров и со среднего качества; без файла или на низком остаётся небо кодом.
 */
final class HdriSky {
    private static ByteBuffer pixels;   // держим в памяти: контекст GL может пересоздаться
    private static int w, h;
    static float rotation;
    static final float[] fog = new float[3], sky = new float[3]; // дымка у горизонта и свет с неба из карты
    private int tex;

    /** Из MainActivity (или проверок): прочитать файл один раз. Ошибку не бросает: просто нет неба. */
    static void load(InputStream in) {
        if (in == null || pixels != null) return;
        try {
            DataInputStream d = new DataInputStream(in);
            byte[] head = new byte[40];
            d.readFully(head);
            ByteBuffer hb = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN);
            if (hb.getInt(0) != 0x31594B53) return; // 'SKY1'
            int ww = hb.getInt(4), hh = hb.getInt(8);
            if (ww <= 0 || hh <= 0 || ww > 4096 || hh > 2048) return;
            byte[] px = new byte[ww * hh * 4];
            d.readFully(px);
            ByteBuffer b = ByteBuffer.allocateDirect(px.length).order(ByteOrder.nativeOrder());
            b.put(px).position(0);
            w = ww; h = hh; rotation = hb.getFloat(12);
            for (int i = 0; i < 3; i++) { fog[i] = hb.getFloat(16 + 4 * i); sky[i] = hb.getFloat(28 + 4 * i); }
            pixels = b;
        } catch (Exception e) {
            pixels = null;
        } finally {
            try { in.close(); } catch (Exception ignored) { }
        }
    }

    static boolean available() { return pixels != null; }

    /** В onSurfaceCreated. */
    void init() {
        tex = 0;
        if (pixels == null) return;
        int[] id = new int[1];
        GLES20.glGenTextures(1, id, 0);
        tex = id[0];
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex);
        pixels.position(0);
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, pixels);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_REPEAT);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0);
    }

    boolean wanted(Level shown) { return tex != 0 && Gfx.quality >= Gfx.MEDIUM && shown.id == Level.ISLAND; }

    int texture() { return tex; }
}
