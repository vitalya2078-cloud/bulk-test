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
    private final Reflection refl = new Reflection();
    private final Ambience ambience = new Ambience();
    private int softProg, skyHdriProg;
    private final HdriSky hdri = new HdriSky();
    private static final String[] TEX = {"tex_grass", "tex_sand", "tex_asphalt", "tex_brick", "tex_planks", "tex_plaster", "tex_roof",
            "tex_leafy", "tex_dirt", "tex_concrete", "tex_slates"};
    private final int[] tex = new int[TEX.length];
    private int texNormals;
    private boolean texTried, normalsTried, fullTex; // fullTex: 16+ текстурных блоков — все 11 картинок и рельеф
    private int width = 1, height = 1;
    private final float[] shifted = new float[16];

    private int worldProg, worldFxProg, spriteProg, skyProg, skyFxProg;
    private int worldVbo, shadowVbo, streamVbo;
    private Level shown; // какая карта сейчас в видеопамяти
    private FloatBuffer buf = alloc(1 << 16);
    private float aspect = 1;
    private long last;

    GameRenderer(Game game, Controls controls) { this.game = game; this.controls = controls; }

    @Override public void onSurfaceCreated(GL10 gl, EGLConfig config) {
        // Контекст мог быть потерян: создаём всё заново.
        worldProg = program(Shaders.WORLD_V, Shaders.WORLD_F, "aPos", "aNor", "aCol", "aMat");
        int[] units = new int[1];
        GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_IMAGE_UNITS, units, 0);
        fullTex = units[0] >= 16;
        worldFxProg = program(Shaders.WORLD_FX_V, Shaders.worldFx(fullTex), "aPos", "aNor", "aCol", "aMat");
        spriteProg = program(Shaders.SPRITE_V, Shaders.SPRITE_F, "aPos", "aUv", "aCol");
        skyProg = program(Shaders.SKY_V, Shaders.SKY_F, "aPos", "aDir");
        skyFxProg = program(Shaders.SKY_V, Shaders.SKY_FX_F, "aPos", "aDir");
        softProg = program(Shaders.SPRITE_V, Shaders.SOFT_F, "aPos", "aUv", "aCol");
        skyHdriProg = program(Shaders.SKY_V, Shaders.SKY_HDRI_F, "aPos", "aDir");
        hdri.init();
        texTried = normalsTried = false; texNormals = 0; java.util.Arrays.fill(tex, 0); // текстуры грузим, когда впервые нужны (не на низком)
        int[] b = new int[3];
        GLES20.glGenBuffers(3, b, 0);
        worldVbo = b[0]; streamVbo = b[1]; shadowVbo = b[2];
        enemies.init();
        post.init();
        refl.init();
        GLES20.glEnable(GLES20.GL_CULL_FACE);
        shown = null;
        last = 0;
    }

    /** Карта сменилась (или контекст пересоздан): строим её заново. */
    private void loadLevel() {
        shown = game.level;
        Level.Look k = shown.look;
        enemies.setFog(k.fog[0], k.fog[1], k.fog[2], k.fogDensity);
        enemies.setLight(k.sun, k.ambHigh);
        scene.buildWorld(game);
        upload(worldVbo, scene.world.v, scene.world.size, GLES20.GL_STATIC_DRAW);
        upload(shadowVbo, scene.groundShadows.v, scene.groundShadows.size, GLES20.GL_STATIC_DRAW);
        last = 0; // время загрузки не считаем игровым
    }

    @Override public void onSurfaceChanged(GL10 gl, int w, int h) {
        GLES20.glViewport(0, 0, w, h);
        aspect = (float) w / Math.max(1, h);
        post.resize(w, h);
        refl.resize(w, h);
        width = Math.max(1, w); height = Math.max(1, h);
    }

    @Override public void onDrawFrame(GL10 gl) {
        long now = System.nanoTime();
        float dt = last == 0 ? 1 / 60f : (now - last) / 1e9f;
        last = now;
        Gfx.frame(dt);
        controls.step(game, dt);
        if (shown != game.level) loadLevel();
        scene.frame(game, aspect);

        boolean mirror = refl.wanted(game) && refl.seaInView(scene.vp);
        if (mirror) { // отражение в море: зеркальный мир в текстуру половинного размера
            refl.prepare(scene.vp, scene.cam, scene.sky);
            refl.begin();
            GLES20.glDepthMask(true);
            GLES20.glClear(GLES20.GL_DEPTH_BUFFER_BIT | GLES20.GL_COLOR_BUFFER_BIT);
            GLES20.glDisable(GLES20.GL_BLEND);
            sky(refl.sky);
            GLES20.glFrontFace(GLES20.GL_CW); // зеркало меняет обход граней
            useWorld(refl.vp, refl.cam, Reflection.SEA_Y, false);
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, worldVbo);
            attribs(Mesh.STRIDE, 3, 3, 3, 2);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, scene.world.vertices());
            GLES20.glFrontFace(GLES20.GL_CCW);
            refl.end();
            GLES20.glViewport(0, 0, width, height);
        }

        post.begin();
        GLES20.glDepthMask(true);
        GLES20.glClear(GLES20.GL_DEPTH_BUFFER_BIT | GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_STENCIL_BUFFER_BIT);
        GLES20.glDisable(GLES20.GL_BLEND);

        sky(scene.sky); // небо закрывает весь экран

        useWorld(scene.vp, scene.cam, -1e4f, mirror);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, worldVbo);
        attribs(Mesh.STRIDE, 3, 3, 3, 2);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, scene.world.vertices());
        groundShadows();
        useWorld();
        draw(scene.actors);
        enemies.draw(scene.vp, scene.cam, game);
        if (scene.heroModel) enemies.drawHero(scene.vp, scene.cam, game);

        GLES20.glDepthMask(false);
        GLES20.glEnable(GLES20.GL_BLEND);
        draw(scene.shadows, GLES20.GL_ONE_MINUS_SRC_ALPHA);
        draw(scene.glows, GLES20.GL_ONE);
        ambience.build(game, scene.cam, scene.vp);
        draw(ambience.sprites, GLES20.GL_ONE);

        if (scene.weapon.size > 0) { // оружие не должно тонуть в стенах
            GLES20.glDepthMask(true);
            GLES20.glDisable(GLES20.GL_BLEND);
            GLES20.glClear(GLES20.GL_DEPTH_BUFFER_BIT);
            useWorld();
            draw(scene.weapon);
            GLES20.glEnable(GLES20.GL_BLEND);
            draw(scene.weaponGlows, GLES20.GL_ONE);
        }
        post.end(shown.look, game.time, scene.vp, scene.cam);
    }

    /** Тени построек: трафарет закрашивает каждую точку земли не больше одного раза. */
    private void groundShadows() {
        GLES20.glDepthMask(false);
        GLES20.glEnable(GLES20.GL_BLEND);
        GLES20.glEnable(GLES20.GL_STENCIL_TEST);
        GLES20.glStencilFunc(GLES20.GL_EQUAL, 0, 0xFF);
        GLES20.glStencilOp(GLES20.GL_KEEP, GLES20.GL_KEEP, GLES20.GL_INCR);
        GLES20.glDisable(GLES20.GL_CULL_FACE);
        if (Gfx.quality >= Gfx.HIGH) {
            // Мягкие края: четыре прохода со сдвигом по земле, каждый со своей долей тени.
            GLES20.glUseProgram(softProg);
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA);
            GLES20.glUniform1f(GLES20.glGetUniformLocation(softProg, "uAlpha"), 0.36f);
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, shadowVbo);
            attribs(Sprites.STRIDE, 3, 2, 4);
            for (int k = 0; k < 4; k++) {
                float ox = (k & 1) == 0 ? -0.06f : 0.06f, oz = (k & 2) == 0 ? -0.06f : 0.06f;
                System.arraycopy(scene.vp, 0, shifted, 0, 16);
                for (int r = 0; r < 4; r++) shifted[12 + r] += scene.vp[r] * ox + scene.vp[8 + r] * oz;
                GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(softProg, "uVP"), 1, false, shifted, 0);
                if (k > 0) GLES20.glClear(GLES20.GL_STENCIL_BUFFER_BIT);
                GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, scene.groundShadows.vertices());
            }
        } else {
            useSprites(GLES20.GL_ONE_MINUS_SRC_ALPHA);
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, shadowVbo);
            attribs(Sprites.STRIDE, 3, 2, 4);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, scene.groundShadows.vertices());
        }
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

    /** Небо на весь экран (или на всю текстуру отражения). */
    private void sky(float[] verts) {
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        if (hdri.wanted(shown)) { // небо с фото-карты
            GLES20.glUseProgram(skyHdriProg);
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, hdri.texture());
            GLES20.glUniform1i(GLES20.glGetUniformLocation(skyHdriProg, "uSky"), 0);
            number(skyHdriProg, "uRot", HdriSky.rotation);
            number(skyHdriProg, "uExposure", 1.3f);
            upload(streamVbo, verts, verts.length, GLES20.GL_STREAM_DRAW);
            attribs(5, 2, 3);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0);
            GLES20.glEnable(GLES20.GL_DEPTH_TEST);
            return;
        }
        int p = Gfx.quality >= Gfx.MEDIUM ? skyFxProg : skyProg;
        GLES20.glUseProgram(p);
        Level.Look k = shown.look;
        color(p, "uLow", k.skyLow); color(p, "uMid", k.skyMid); color(p, "uTop", k.skyTop);
        number(p, "uPlanet", k.planet); number(p, "uTime", game.time);
        upload(streamVbo, verts, verts.length, GLES20.GL_STREAM_DRAW);
        attribs(5, 2, 3);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
    }

    /** Картинки поверхностей на блоки 0 и 2..7 (блок 1 занят отражением). Только среднее и высокое качество. */
    private void surfaces(int p) {
        int n = fullTex ? TEX.length : 7; // на 8 блоках — семь основных, остальные заменяет шейдер
        if (!texTried) { texTried = true; for (int i = 0; i < n; i++) tex[i] = Textures.load(TEX[i]); }
        if (fullTex && Gfx.quality >= Gfx.HIGH && !normalsTried) { normalsTried = true; texNormals = Textures.load("tex_normals"); }
        boolean on = shown.id == Level.ISLAND; // арена остаётся как была
        for (int i = 0; i < n; i++) on &= tex[i] != 0;
        number(p, "uTexOn", on ? 1 : 0);
        if (!on) return;
        if (fullTex) { // блоки 2..12 — картинки, 13 — атлас рельефа (без него рельеф шумом)
            GLES20.glUniform1i(GLES20.glGetUniformLocation(p, "uNor"), 13);
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0 + 13);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texNormals != 0 ? texNormals : tex[0]);
        }
        for (int i = 0; i < n; i++) {
            int unit = fullTex ? i + 2 : i == 0 ? 0 : i + 1;
            GLES20.glUniform1i(GLES20.glGetUniformLocation(p, "uT" + (i + 1)), unit);
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0 + unit);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex[i]);
        }
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
    }

    private final float[] mixed = new float[3];
    private float[] mix(float[] a, float[] b, float t) {
        for (int i = 0; i < 3; i++) mixed[i] = a[i] + (b[i] - a[i]) * t;
        return mixed;
    }

    private void useWorld() { useWorld(scene.vp, scene.cam, -1e4f, false); }

    /** clipY: не рисовать ниже (проход отражения); reflect: море берёт текстуру отражения. */
    private void useWorld(float[] vp, float[] cam, float clipY, boolean reflect) {
        int p = Gfx.quality >= Gfx.MEDIUM ? worldFxProg : worldProg; // свет в каждой точке — с среднего качества
        GLES20.glUseProgram(p);
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(p, "uVP"), 1, false, vp, 0);
        Level.Look k = shown.look;
        color(p, "uCam", cam);
        boolean photo = hdri.wanted(shown); // небо с карты: дымка и свет сверху тоже из неё
        color(p, "uAmbLow", k.ambLow); color(p, "uAmbHigh", photo ? mix(k.ambHigh, HdriSky.sky, 0.5f) : k.ambHigh);
        color(p, "uSun", k.sun);
        color(p, "uFog", photo ? mix(k.fog, HdriSky.fog, 0.7f) : k.fog); number(p, "uFogDen", k.fogDensity); number(p, "uTime", game.time);
        if (p != worldFxProg) return;
        number(p, "uBump", Gfx.quality >= Gfx.HIGH ? (texNormals != 0 ? 2 : 1) : 0); // 2 — есть атлас рельефа с фото
        number(p, "uClip", clipY);
        number(p, "uReflOn", reflect ? 1 : 0);
        GLES20.glUniform2f(GLES20.glGetUniformLocation(p, "uInvRes"), 1f / width, 1f / height);
        GLES20.glUniform1i(GLES20.glGetUniformLocation(p, "uRefl"), 1);
        surfaces(p);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE1);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, reflect ? refl.texture() : 0);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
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
