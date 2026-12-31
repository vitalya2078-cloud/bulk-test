package io.github.vitalya2078.dronearena;

import android.opengl.GLES20;
import android.opengl.GLSurfaceView;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/** Отдаёт Scene видеокарте. Шаг игры тоже делается здесь, в потоке отрисовки. */
final class GameRenderer implements GLSurfaceView.Renderer {
    private final Game game;
    private final Controls controls;
    private final Scene scene = new Scene();
    private final EnemyRenderer enemies = new EnemyRenderer();
    private final PostFx post = new PostFx(); // постобработка и качество: зона Claude Duet

    private int worldProg, worldFxProg, spriteProg, skyProg;
    private int worldVbo, shadowVbo, streamVbo;
    private Level shown; // какая карта сейчас в видеопамяти
    private FloatBuffer buf = alloc(1 << 16);
    private float aspect = 1;
    private long last;

    GameRenderer(Game game, Controls controls) { this.game = game; this.controls = controls; }

    @Override public void onSurfaceCreated(GL10 gl, EGLConfig config) {
        // Контекст мог быть потерян: создаём всё заново.
        worldProg = program(Shaders.WORLD_V, Shaders.WORLD_F, "aPos", "aNor", "aCol", "aMat");
        worldFxProg = program(Shaders.WORLD_FX_V, Shaders.WORLD_FX_F, "aPos", "aNor", "aCol", "aMat");
        spriteProg = program(Shaders.SPRITE_V, Shaders.SPRITE_F, "aPos", "aUv", "aCol");
        skyProg = program(Shaders.SKY_V, Shaders.SKY_F, "aPos", "aDir");
        int[] b = new int[3];
        GLES20.glGenBuffers(3, b, 0);
        worldVbo = b[0]; streamVbo = b[1]; shadowVbo = b[2];
        enemies.init();
        post.init();
        GLES20.glEnable(GLES20.GL_CULL_FACE);
        shown = null;
        last = 0;
    }

    /** Карта сменилась (или контекст пересоздан): строим её заново. */
    private void loadLevel() {
        shown = game.level;
        Level.Look k = shown.look;
        enemies.setFog(k.fog[0], k.fog[1], k.fog[2], k.fogDensity);
        scene.buildWorld(game);
        upload(worldVbo, scene.world.v, scene.world.size, GLES20.GL_STATIC_DRAW);
        upload(shadowVbo, scene.groundShadows.v, scene.groundShadows.size, GLES20.GL_STATIC_DRAW);
        last = 0; // время загрузки не считаем игровым
    }

    @Override public void onSurfaceChanged(GL10 gl, int w, int h) {
        GLES20.glViewport(0, 0, w, h);
        aspect = (float) w / Math.max(1, h);
        post.resize(w, h);
    }

    @Override public void onDrawFrame(GL10 gl) {
        long now = System.nanoTime();
        float dt = last == 0 ? 1 / 60f : (now - last) / 1e9f;
        last = now;
        Gfx.frame(dt);
        controls.step(game, dt);
        if (shown != game.level) loadLevel();
        scene.frame(game, aspect);

        post.begin();
        GLES20.glDepthMask(true);
        GLES20.glClear(GLES20.GL_DEPTH_BUFFER_BIT | GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_STENCIL_BUFFER_BIT);
        GLES20.glDisable(GLES20.GL_BLEND);

        // Небо закрывает весь экран.
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        GLES20.glUseProgram(skyProg);
        Level.Look k = shown.look;
        color(skyProg, "uLow", k.skyLow); color(skyProg, "uMid", k.skyMid); color(skyProg, "uTop", k.skyTop);
        number(skyProg, "uPlanet", k.planet); number(skyProg, "uTime", game.time);
        upload(streamVbo, scene.sky, scene.sky.length, GLES20.GL_STREAM_DRAW);
        attribs(5, 2, 3);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);

        useWorld();
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, worldVbo);
        attribs(Mesh.STRIDE, 3, 3, 3, 2);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, scene.world.vertices());
        groundShadows();
        useWorld();
        draw(scene.actors);
        enemies.draw(scene.vp, scene.cam, game);

        GLES20.glDepthMask(false);
        GLES20.glEnable(GLES20.GL_BLEND);
        draw(scene.shadows, GLES20.GL_ONE_MINUS_SRC_ALPHA);
        draw(scene.glows, GLES20.GL_ONE);

        if (scene.weapon.size > 0) { // оружие не должно тонуть в стенах
            GLES20.glDepthMask(true);
            GLES20.glDisable(GLES20.GL_BLEND);
            GLES20.glClear(GLES20.GL_DEPTH_BUFFER_BIT);
            useWorld();
            draw(scene.weapon);
            GLES20.glEnable(GLES20.GL_BLEND);
            draw(scene.weaponGlows, GLES20.GL_ONE);
        }
        post.end(shown.look, game.time);
    }

    /** Тени построек: трафарет закрашивает каждую точку земли не больше одного раза. */
    private void groundShadows() {
        GLES20.glDepthMask(false);
        GLES20.glEnable(GLES20.GL_BLEND);
        GLES20.glEnable(GLES20.GL_STENCIL_TEST);
        GLES20.glStencilFunc(GLES20.GL_EQUAL, 0, 0xFF);
        GLES20.glStencilOp(GLES20.GL_KEEP, GLES20.GL_KEEP, GLES20.GL_INCR);
        GLES20.glDisable(GLES20.GL_CULL_FACE);
        useSprites(GLES20.GL_ONE_MINUS_SRC_ALPHA);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, shadowVbo);
        attribs(Sprites.STRIDE, 3, 2, 4);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, scene.groundShadows.vertices());
        GLES20.glEnable(GLES20.GL_CULL_FACE);
        GLES20.glDisable(GLES20.GL_STENCIL_TEST);
        GLES20.glDisable(GLES20.GL_BLEND);
        GLES20.glDepthMask(true);
    }

    private void useSprites(int dstBlend) {
        GLES20.glUseProgram(spriteProg);
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(spriteProg, "uVP"), 1, false, scene.vp, 0);
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, dstBlend);
    }

    private static void color(int prog, String name, float[] c) {
        GLES20.glUniform3fv(GLES20.glGetUniformLocation(prog, name), 1, c, 0);
    }
    private static void number(int prog, String name, float v) { GLES20.glUniform1f(GLES20.glGetUniformLocation(prog, name), v); }

    private void useWorld() {
        int p = Gfx.quality >= Gfx.MEDIUM ? worldFxProg : worldProg; // свет в каждой точке — с среднего качества
        GLES20.glUseProgram(p);
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(p, "uVP"), 1, false, scene.vp, 0);
        Level.Look k = shown.look;
        color(p, "uCam", scene.cam);
        color(p, "uAmbLow", k.ambLow); color(p, "uAmbHigh", k.ambHigh); color(p, "uSun", k.sun);
        color(p, "uFog", k.fog); number(p, "uFogDen", k.fogDensity); number(p, "uTime", game.time);
        if (p == worldFxProg) number(p, "uBump", Gfx.quality >= Gfx.HIGH ? 1 : 0);
    }

    private void draw(Mesh m) {
        if (m.size == 0) return;
        upload(streamVbo, m.v, m.size, GLES20.GL_STREAM_DRAW);
        attribs(Mesh.STRIDE, 3, 3, 3, 2);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, m.vertices());
    }

    private void draw(Sprites s, int dstBlend) {
        if (s.size == 0) return;
        GLES20.glDisable(GLES20.GL_CULL_FACE);
        useSprites(dstBlend);
        upload(streamVbo, s.v, s.size, GLES20.GL_STREAM_DRAW);
        attribs(Sprites.STRIDE, 3, 2, 4);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, s.vertices());
        GLES20.glEnable(GLES20.GL_CULL_FACE);
    }

    /** Раскладка вершины: размеры атрибутов подряд, номера 0, 1, 2... */
    private static void attribs(int stride, int... sizes) {
        int off = 0;
        for (int i = 0; i < 4; i++) {
            if (i < sizes.length) {
                GLES20.glEnableVertexAttribArray(i);
                GLES20.glVertexAttribPointer(i, sizes[i], GLES20.GL_FLOAT, false, stride * 4, off * 4);
                off += sizes[i];
            } else GLES20.glDisableVertexAttribArray(i);
        }
    }

    private void upload(int vbo, float[] data, int n, int usage) {
        if (buf.capacity() < n) buf = alloc(Math.max(n, buf.capacity() * 2));
        buf.clear();
        buf.put(data, 0, n);
        buf.flip();
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vbo);
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, n * 4, buf, usage);
    }

    private static FloatBuffer alloc(int floats) {
        return ByteBuffer.allocateDirect(floats * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
    }

    static int program(String vs, String fs, String... attrs) {
        int p = GLES20.glCreateProgram();
        GLES20.glAttachShader(p, shader(GLES20.GL_VERTEX_SHADER, vs));
        GLES20.glAttachShader(p, shader(GLES20.GL_FRAGMENT_SHADER, fs));
        for (int i = 0; i < attrs.length; i++) GLES20.glBindAttribLocation(p, i, attrs[i]);
        GLES20.glLinkProgram(p);
        int[] ok = new int[1];
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0);
        if (ok[0] == 0) throw new RuntimeException("link: " + GLES20.glGetProgramInfoLog(p));
        return p;
    }

    private static int shader(int type, String src) {
        int s = GLES20.glCreateShader(type);
        GLES20.glShaderSource(s, src);
        GLES20.glCompileShader(s);
        int[] ok = new int[1];
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] == 0) throw new RuntimeException("shader: " + GLES20.glGetShaderInfoLog(s));
        return s;
    }
}
