package io.github.vitalya2078.dronearena;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.InputStream;

/** Раскрывает res/raw/<name> через BitmapFactory (только на телефоне; в проверках не собирается). */
final class TexturesAndroid implements Textures.Decoder {
    private final Context ctx;
    TexturesAndroid(Context ctx) { this.ctx = ctx.getApplicationContext(); }

    @Override public byte[] raw(String name) {
        int id = ctx.getResources().getIdentifier(name, "raw", ctx.getPackageName());
        if (id == 0) return null;
        InputStream in = null;
        try {
            in = ctx.getResources().openRawResource(id);
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            return out.toByteArray();
        } catch (Exception e) {
            return null;
        } finally {
            try { if (in != null) in.close(); } catch (Exception ignored) { }
        }
    }

    @Override public Textures.Image decode(String name) {
        int id = ctx.getResources().getIdentifier(name, "raw", ctx.getPackageName());
        if (id == 0) return null;
        InputStream in = null;
        try {
            in = ctx.getResources().openRawResource(id);
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inScaled = false;
            o.inPremultiplied = false; // текстуры без прозрачности, цвет не трогаем
            o.inPreferredConfig = Bitmap.Config.ARGB_8888;
            Bitmap bm = BitmapFactory.decodeStream(in, null, o);
            if (bm == null) return null;
            int w = bm.getWidth(), h = bm.getHeight();
            int[] px = new int[w * h];
            bm.getPixels(px, 0, w, 0, 0, w, h);
            bm.recycle();
            byte[] out = new byte[w * h * 4];
            for (int i = 0; i < px.length; i++) {
                int c = px[i];
                out[i * 4] = (byte) (c >> 16); out[i * 4 + 1] = (byte) (c >> 8); out[i * 4 + 2] = (byte) c; out[i * 4 + 3] = (byte) (c >>> 24);
            }
            return new Textures.Image(w, h, out);
        } catch (Exception e) {
            return null;
        } finally {
            try { if (in != null) in.close(); } catch (Exception ignored) { }
        }
    }
}
