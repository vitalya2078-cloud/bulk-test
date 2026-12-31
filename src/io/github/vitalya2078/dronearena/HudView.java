package io.github.vitalya2078.dronearena;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

/** Прозрачный слой над 3D: рисует Hud и принимает касания. */
final class HudView extends View implements Hud.Pen {
    private final Game game;
    private final Controls controls;
    private final SharedPreferences prefs;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge = new Paint();
    private final RectF rect = new RectF();
    private final Typeface bold = Typeface.create("sans-serif-condensed", Typeface.BOLD);
    private final Typeface plain = Typeface.create("sans-serif-condensed", Typeface.NORMAL);
    private int edgeColor, savedGfx;
    private final int[] saved;
    private final android.graphics.Path path = new android.graphics.Path();
    private Canvas canvas;

    HudView(Context ctx, Game game, Controls controls, SharedPreferences prefs) {
        super(ctx);
        this.game = game;
        this.controls = controls;
        this.prefs = prefs;
        saved = game.bests.clone();
        savedGfx = gfx();
    }

    /** Выбор качества: -1 — авто, иначе Gfx.quality. */
    private static int gfx() { return Gfx.auto ? -1 : Gfx.quality; }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) { controls.resize(w, h); edgeColor = 0; }

    @Override protected void onDraw(Canvas c) {
        canvas = c;
        Hud.draw(this, game, controls);
        for (int i = 0; i < saved.length; i++) if (game.bests[i] > saved[i]) {
            saved[i] = game.bests[i];
            prefs.edit().putInt(i == Level.ARENA ? "best" : "bestIsland", saved[i]).apply();
        }
        if (gfx() != savedGfx) prefs.edit().putInt("gfx", savedGfx = gfx()).apply();
        postInvalidateOnAnimation();
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        int i = e.getActionIndex();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN:
                controls.down(e.getPointerId(i), e.getX(i), e.getY(i), game.state);
                break;
            case MotionEvent.ACTION_MOVE:
                for (int k = 0; k < e.getPointerCount(); k++) controls.move(e.getPointerId(k), e.getX(k), e.getY(k));
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP:
                controls.up(e.getPointerId(i));
                break;
            case MotionEvent.ACTION_CANCEL:
                controls.reset();
                break;
            default:
        }
        return true;
    }

    private Paint fill(int argb) { paint.setStyle(Paint.Style.FILL); paint.setColor(argb); return paint; }
    private Paint stroke(float w, int argb) {
        paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(w); paint.setColor(argb); return paint;
    }

    @Override public void rect(float x0, float y0, float x1, float y1, float round, int argb) {
        rect.set(x0, y0, x1, y1);
        canvas.drawRoundRect(rect, round, round, fill(argb));
    }
    @Override public void circle(float x, float y, float r, int argb) { canvas.drawCircle(x, y, r, fill(argb)); }
    @Override public void ring(float x, float y, float r, float w, int argb) { canvas.drawCircle(x, y, r, stroke(w, argb)); }
    @Override public void line(float x0, float y0, float x1, float y1, float w, int argb) {
        canvas.drawLine(x0, y0, x1, y1, stroke(w, argb));
    }
    @Override public void text(String s, float x, float y, float size, int argb, int align, boolean b) {
        Paint p = fill(argb);
        p.setTypeface(b ? bold : plain);
        p.setTextSize(size);
        p.setTextAlign(align < 0 ? Paint.Align.LEFT : align > 0 ? Paint.Align.RIGHT : Paint.Align.CENTER);
        canvas.drawText(s, x, y, p);
    }
    @Override public void poly(float[] xy, int n, int argb) {
        path.rewind();
        path.moveTo(xy[0], xy[1]);
        for (int i = 2; i < n; i += 2) path.lineTo(xy[i], xy[i + 1]);
        path.close();
        canvas.drawPath(path, fill(argb));
    }
    @Override public void vignette(float w, float h, int argb) {
        int rgb = argb & 0xFFFFFF;
        if (edgeColor != (rgb | 0xFF000000)) { // градиент пересоздаём только при смене цвета
            edgeColor = rgb | 0xFF000000;
            edge.setShader(new RadialGradient(w / 2, h / 2, w * 0.6f,
                    new int[]{rgb, rgb, edgeColor}, new float[]{0, 0.35f, 1}, Shader.TileMode.CLAMP));
        }
        edge.setAlpha(argb >>> 24);
        canvas.drawRect(0, 0, w, h, edge);
    }
}
