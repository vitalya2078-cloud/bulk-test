package io.github.vitalya2078.dronearena;

import android.app.Activity;
import android.content.SharedPreferences;
import android.opengl.GLSurfaceView;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;

import javax.microedition.khronos.egl.EGL10;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.egl.EGLDisplay;

public final class MainActivity extends Activity {
    private Game game;
    private Controls controls;
    private GLSurfaceView gl;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        SharedPreferences prefs = getSharedPreferences("arena", MODE_PRIVATE);
        game = new Game(System.nanoTime());
        game.bests[Level.ARENA] = prefs.getInt("best", 0);
        game.bests[Level.ISLAND] = prefs.getInt("bestIsland", 0);
        game.openMenu(Level.ISLAND);
        int quality = prefs.getInt("gfx", -1);
        if (quality >= 0) Gfx.set(quality, false);
        controls = new Controls();

        gl = new GLSurfaceView(this);
        gl.setEGLContextClientVersion(2);
        gl.setEGLConfigChooser(new Chooser());
        gl.setPreserveEGLContextOnPause(true);
        int sky = getResources().getIdentifier("sky", "raw", getPackageName()); // небо HDRI, если файл есть
        if (sky != 0) HdriSky.load(getResources().openRawResource(sky));
        Textures.decoder = new TexturesAndroid(this); // текстуры-картинки из res/raw, если есть
        gl.setRenderer(new GameRenderer(game, controls));

        FrameLayout root = new FrameLayout(this);
        root.addView(gl);
        root.addView(new HudView(this, game, controls, prefs));
        setContentView(root);
    }

    @Override protected void onResume() { super.onResume(); gl.onResume(); }

    @Override protected void onPause() {
        pauseGame();
        gl.onPause();
        super.onPause();
    }

    @Override public void onBackPressed() {
        if (!pauseGame()) super.onBackPressed();
    }

    /** Ставит бой на паузу; false, если боя нет или он уже на паузе. */
    private boolean pauseGame() {
        boolean fight = game.state == Game.PLAYING || game.state == Game.BETWEEN;
        if (!fight || controls.isPaused()) return false;
        controls.pause();
        return true;
    }

    @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus) getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    /** Лучшее из доступного: {глубина, сглаживание, трафарет для теней}. */
    private static final class Chooser implements GLSurfaceView.EGLConfigChooser {
        private static final int ES2 = 4;
        private static final int[][] WANT = {{24, 4, 8}, {24, 0, 8}, {16, 0, 8}, {16, 0, 0}};

        @Override public EGLConfig chooseConfig(EGL10 egl, EGLDisplay display) {
            for (int[] want : WANT) {
                int[] spec = {
                    EGL10.EGL_RED_SIZE, 8, EGL10.EGL_GREEN_SIZE, 8, EGL10.EGL_BLUE_SIZE, 8,
                    EGL10.EGL_DEPTH_SIZE, want[0], EGL10.EGL_STENCIL_SIZE, want[2], EGL10.EGL_RENDERABLE_TYPE, ES2,
                    EGL10.EGL_SAMPLE_BUFFERS, want[1] > 0 ? 1 : 0, EGL10.EGL_SAMPLES, want[1], EGL10.EGL_NONE};
                EGLConfig[] out = new EGLConfig[1];
                int[] n = new int[1];
                if (egl.eglChooseConfig(display, spec, out, 1, n) && n[0] > 0) return out[0];
            }
            throw new IllegalArgumentException("Нет подходящего режима OpenGL ES 2.0");
        }
    }
}
