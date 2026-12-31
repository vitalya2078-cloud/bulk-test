package io.github.vitalya2078.dronearena;

import android.opengl.GLES20;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Текстуры-картинки (зона Claude Duet): файлы res/raw/tex_*.jpg|png, размер степень двойки, с мип-уровнями и повтором.
 * Картинку раскрывает Decoder: на телефоне TexturesAndroid (BitmapFactory), в проверках tests/Preview (ImageIO).
 * Нет декодера или файла — id 0, шейдер остаётся на раскраске кодом.
 */
final class Textures {
    /** Раскрытая картинка: RGBA построчно сверху вниз. */
    static final class Image {
        final int w, h; final byte[] rgba;
        Image(int w, int h, byte[] rgba) { this.w = w; this.h = h; this.rgba = rgba; }
    }

    interface Decoder {
        Image decode(String name);
        /** Файл res/raw/<name> целиком (модели); null — нет. */
        byte[] raw(String name);
    }

    static Decoder decoder;

    /** Загружает картинку в видеопамять; 0 — если её нет. Вызывать в потоке GL (onSurfaceCreated). */
    static int load(String name) {
        Image im = null;
        try { if (decoder != null) im = decoder.decode(name); } catch (Exception e) { im = null; }
        if (im == null || im.w <= 0 || im.h <= 0 || (im.w & (im.w - 1)) != 0 || (im.h & (im.h - 1)) != 0) return 0;
        ByteBuffer b = ByteBuffer.allocateDirect(im.rgba.length).order(ByteOrder.nativeOrder());
        b.put(im.rgba).position(0);
        int[] id = new int[1];
        GLES20.glGenTextures(1, id, 0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id[0]);
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, im.w, im.h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, b);
        GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR_MIPMAP_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_REPEAT);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_REPEAT);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0);
        return id[0];
    }
}
