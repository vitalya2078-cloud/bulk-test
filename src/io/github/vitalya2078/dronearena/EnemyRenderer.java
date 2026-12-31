package io.github.vitalya2078.dronearena;

import android.opengl.GLES20;
import android.opengl.Matrix;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/**
 * Отрисовка врагов и их зарядов (зона Claude Duet, см. HANDOFF.md).
 * Самостоятельный: свой шейдер и свои модели, от GameRenderer нужно только
 *   init()                          — в onSurfaceCreated (и после потери контекста);
 *   draw(viewProj, camPos, game)    — каждый кадр после мира, с включённым тестом глубины.
 * Цвет тумана по умолчанию тёмно-синий; если у мира другой — setFog(r, g, b, density).
 */
public final class EnemyRenderer {

    // Модели: позиция (3) + нормаль (3), треугольники без индексов.
    private final int[] vbo = new int[3];
    private final int[] count = new int[3];
    private float[] viewProj;
    private int program, aPos, aNor, uMvp, uModel, uColor, uEmit, uCam, uFog, uFogDen;
    private float fogR = 0.04f, fogG = 0.05f, fogB = 0.12f, fogDen = 0.035f;

    private final float[] model = new float[16];
    private final float[] mvp = new float[16];

    private static final String VS =
        "uniform mat4 uMvp;\n" +
        "uniform mat4 uModel;\n" +
        "attribute vec3 aPos;\n" +
        "attribute vec3 aNor;\n" +
        "varying vec3 vN;\n" +
        "varying vec3 vW;\n" +
        "void main() {\n" +
        "  vec4 w = uModel * vec4(aPos, 1.0);\n" +
        "  vW = w.xyz;\n" +
        "  vN = mat3(uModel[0].xyz, uModel[1].xyz, uModel[2].xyz) * aNor;\n" +
        "  gl_Position = uMvp * vec4(aPos, 1.0);\n" +
        "}\n";

    private static final String FS =
        "#ifdef GL_FRAGMENT_PRECISION_HIGH\n" +
        "precision highp float;\n" +
        "#else\n" +
        "precision mediump float;\n" +
        "#endif\n" +
        "uniform vec3 uColor;\n" +
        "uniform float uEmit;\n" +
        "uniform vec3 uCam;\n" +
        "uniform vec3 uFog;\n" +
        "uniform float uFogDen;\n" +
        "varying vec3 vN;\n" +
        "varying vec3 vW;\n" +
        "void main() {\n" +
        "  vec3 n = normalize(vN);\n" +
        "  vec3 l = normalize(vec3(0.4, 0.9, 0.3));\n" +
        "  float d = max(dot(n, l), 0.0);\n" +
        "  vec3 v = normalize(uCam - vW);\n" +
        "  float rim = pow(1.0 - max(dot(n, v), 0.0), 2.0);\n" +
        "  vec3 c = uColor * (0.3 + 0.7 * d) + uColor * rim * 0.6;\n" +
        "  c = mix(c, uColor * 1.3, uEmit);\n" +
        "  float f = 1.0 - exp(-length(vW - uCam) * uFogDen);\n" +
        "  gl_FragColor = vec4(mix(c, uFog, f * 0.8), 1.0);\n" +
        "}\n";

    private final CharModel figure = new CharModel();
    private float[] sun = {1, 1, 1}, amb = {0.5f, 0.5f, 0.5f};
    private final float[] fogC = new float[3], hand = new float[3];
    private float[] hands = new float[48];

    /** Свет уровня для солдат-моделей. */
    public void setLight(float[] sun, float[] amb) { this.sun = sun; this.amb = amb; }

    public void setFog(float r, float g, float b, float density) {
        fogR = r; fogG = g; fogB = b; fogDen = density;
    }

    /** Создать шейдер и модели. Вызывать в GL-потоке. */
    public void init() {
        program = link(VS, FS);
        figure.init(); // модель солдата, если есть res/raw/soldier.bin
        aPos = GLES20.glGetAttribLocation(program, "aPos");
        aNor = GLES20.glGetAttribLocation(program, "aNor");
        uMvp = GLES20.glGetUniformLocation(program, "uMvp");
        uModel = GLES20.glGetUniformLocation(program, "uModel");
        uColor = GLES20.glGetUniformLocation(program, "uColor");
        uEmit = GLES20.glGetUniformLocation(program, "uEmit");
        uCam = GLES20.glGetUniformLocation(program, "uCam");
        uFog = GLES20.glGetUniformLocation(program, "uFog");
        uFogDen = GLES20.glGetUniformLocation(program, "uFogDen");

        GLES20.glGenBuffers(3, vbo, 0);
        for (int m = 0; m < 3; m++) {
            float[] data = meshData(m);
            upload(vbo[m], data);
            count[m] = data.length / 6;
        }
    }

    /** Нарисовать всех врагов и вражеские заряды. */
    public void draw(float[] viewProj, float[] cam, Game game) {
        this.viewProj = viewProj;
        GLES20.glUseProgram(program);
        GLES20.glUniform3f(uCam, cam[0], cam[1], cam[2]);
        GLES20.glUniform3f(uFog, fogR, fogG, fogB);
        GLES20.glUniform1f(uFogDen, fogDen);
        GLES20.glEnableVertexAttribArray(aPos);
        GLES20.glEnableVertexAttribArray(aNor);

        float t = game.time;
        boolean models = collector == null && figure.ready();
        for (int i = 0; i < game.drones.size(); i++) {
            Enemies.Drone d = game.drones.get(i);
            if (models && d.type == Enemies.SOLDIER) continue; // ниже, моделью
            drawDrone(d, t, game.px, game.pz);
        }

        // Вражеские заряды: пульсирующие красные ромбы.
        for (int i = 0; i < game.shots.size(); i++) {
            Game.Shot s = game.shots.get(i);
            if (!s.enemy) continue;
            if (s.dx * s.dx + s.dy * s.dy + s.dz * s.dz > 400f) {
                // Пуля солдата: маленький жёлтый трассер.
                part(CUBE, s.x, s.y, s.z, t * 400f, 0, 0, 0, 0, 0.09f, 0.09f, 0.09f, 1f, 0.85f, 0.3f, 1f);
                continue;
            }
            float k = 0.22f + 0.05f * (float) Math.sin(t * 25f + i);
            part(OCTA, s.x, s.y, s.z, t * 400f, 0, 0, 0, 0, k, k, k, 1f, 0.15f, 0.3f, 1f);
        }

        GLES20.glDisableVertexAttribArray(aPos);
        GLES20.glDisableVertexAttribArray(aNor);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        if (models) soldierModels(viewProj, cam, game);
    }

    /** Точка у груди справа, где держат автомат на бегу (в тех же осях, что part: 0 — лицом к -Z). */
    private static void chest(float x, float y, float z, float yaw, float[] out) {
        float ox = 0.2f, oy = 1.0f, oz = -0.3f, c = (float) Math.cos(yaw), s = (float) Math.sin(yaw);
        out[0] = x + ox * c + oz * s; out[1] = y + oy; out[2] = z - ox * s + oz * c;
    }

    /** Автомат у кисти, стволом по взгляду: крупный и светлее тела, чтобы читался спереди и издали. */
    private void gun(float hx, float hy, float hz, float ry, float r, float g, float b) {
        part(CUBE, hx, hy, hz, ry, 0, 0.03f, -0.26f, 0, 0.09f, 0.13f, 0.72f, r, g, b, 0f);          // корпус
        part(CUBE, hx, hy, hz, ry, 0, 0.07f, -0.7f, 0, 0.045f, 0.045f, 0.24f, 0.16f, 0.16f, 0.17f, 0f); // ствол
        part(CUBE, hx, hy, hz, ry, 0, -0.1f, -0.2f, 0, 0.06f, 0.2f, 0.09f, 0.16f, 0.16f, 0.17f, 0f);   // магазин
        part(CUBE, hx, hy, hz, ry, 0, 0.0f, 0.16f, 0, 0.08f, 0.16f, 0.2f, r * 0.8f, g * 0.8f, b * 0.8f, 0f); // приклад
    }

    /** Герой в виде от третьего лица: синий солдат, бег и шаг по скорости, стоя держит автомат наготове. */
    public void drawHero(float[] vp, float[] cam, Game g) {
        if (!figure.ready()) return;
        fogC[0] = fogR; fogC[1] = fogG; fogC[2] = fogB;
        int clip; float ct;
        float cycle = (float) (g.walkPhase / (Math.PI * 2));
        if (g.moveAmount > 0.65f) { clip = CharModel.RUN; ct = cycle * CharModel.duration(clip); }
        else if (g.moveAmount > 0.1f) { clip = CharModel.WALK; ct = cycle * CharModel.duration(clip); }
        else if (g.recoil > 0) { clip = CharModel.SHOOT; ct = 0.12f + (1f - Math.min(1f, g.recoil)) * 0.2f; }
        else { clip = CharModel.SHOOT; ct = 0.12f; }
        figure.begin(vp, cam, sun, amb, fogC, fogDen);
        figure.draw(g.px, 0, g.pz, g.yaw, 0, clip, ct, true, 0f);
        if (clip == CharModel.SHOOT) figure.hand(hand); else chest(g.px, 0, g.pz, g.yaw, hand);
        figure.end();
        GLES20.glUseProgram(program);
        GLES20.glEnableVertexAttribArray(aPos);
        GLES20.glEnableVertexAttribArray(aNor);
        white = false;
        float ry = (float) Math.toDegrees(g.yaw);
        gun(hand[0], hand[1], hand[2], ry, 0.62f, 0.66f, 0.74f);
        part(CUBE, hand[0], hand[1], hand[2], ry, 0, 0.04f, -0.66f, 0, 0.05f, 0.05f, 0.08f, 0.25f, 0.9f, 1f, 1f);
        GLES20.glDisableVertexAttribArray(aPos);
        GLES20.glDisableVertexAttribArray(aNor);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
    }

    /** Солдаты моделью: шаг, бег, прицел, стойка; потом автомат у кисти и знаки над головой кубиками. */
    private void soldierModels(float[] vp, float[] cam, Game game) {
        int n = 0;
        for (int i = 0; i < game.drones.size(); i++) if (game.drones.get(i).type == Enemies.SOLDIER) n++;
        if (n == 0 && game.enemies.fallen.isEmpty()) return;
        fogC[0] = fogR; fogC[1] = fogG; fogC[2] = fogB;
        float t = game.time;
        if (hands.length < n * 3) hands = new float[n * 3];
        figure.begin(vp, cam, sun, amb, fogC, fogDen);
        int k = 0;
        for (int i = 0; i < game.drones.size(); i++) {
            Enemies.Drone d = game.drones.get(i);
            if (d.type != Enemies.SOLDIER) continue;
            int clip; float ct;
            float cycle = (float) (d.walk / (Math.PI * 2));
            if (d.speedNow > 2.4f) { clip = CharModel.RUN; ct = cycle * CharModel.duration(clip); }
            else if (d.speedNow > 0.2f) { clip = CharModel.WALK; ct = cycle * CharModel.duration(clip); }
            else if (d.flash > 0 && d.shotT <= 0) { clip = CharModel.HIT; ct = (0.08f - d.flash) * 3f; }
            else if (d.shotT > 0) { clip = CharModel.SHOOT; ct = (0.5f - d.shotT) * 1.2f; }
            else if (d.mode == Enemies.ALERT) { clip = CharModel.SHOOT; ct = 0.12f; } // держит прицел
            else { clip = CharModel.IDLE; ct = t + d.phase; }
            figure.draw(d.x, 0, d.z, d.yaw, 0, clip, ct, false, d.flash > 0 ? 0.8f : 0f);
            if (clip == CharModel.SHOOT) figure.hand(hand); // целится: автомат в руке
            else chest(d.x, 0, d.z, d.yaw, hand);           // идёт или стоит: автомат у груди
            System.arraycopy(hand, 0, hands, k * 3, 3);
            k++;
        }
        // павшие: клип поражения, потом падение навзничь и уход в землю
        for (int i = 0; i < game.enemies.fallen.size(); i++) {
            float[] f = game.enemies.fallen.get(i);
            float a = f[3];
            float fall = Math.min(1f, Math.max(0f, (a - 0.25f) / 0.45f));
            fall = fall * fall * (3 - 2 * fall);
            float sink = Math.max(0f, a - (Enemies.FALLEN_LIFE - 1.5f)) * 0.35f;
            figure.draw(f[0], -sink + fall * 0.12f, f[1], f[2], 88f * fall, CharModel.DEFEAT, Math.min(a, 0.5f), false, 0f);
        }
        figure.end();
        GLES20.glUseProgram(program);
        GLES20.glEnableVertexAttribArray(aPos);
        GLES20.glEnableVertexAttribArray(aNor);
        k = 0;
        for (int i = 0; i < game.drones.size(); i++) {
            Enemies.Drone d = game.drones.get(i);
            if (d.type != Enemies.SOLDIER) continue;
            white = false;
            float ry = (float) Math.toDegrees(d.yaw);
            float hx = hands[k * 3], hy = hands[k * 3 + 1], hz = hands[k * 3 + 2];
            k++;
            gun(hx, hy, hz, ry, 0.62f, 0.6f, 0.52f);
            if (d.mode == Enemies.ALERT || d.mode == Enemies.SUSPICIOUS) {
                float s = d.mode == Enemies.ALERT ? 1f : 0.75f;
                float r = 1f, g = d.mode == Enemies.ALERT ? 0.15f : 0.6f, b = 0.1f;
                part(CUBE, d.x, 0, d.z, ry, 0, 2.22f, 0, 0, 0.08f * s, 0.3f * s, 0.08f * s, r, g, b, 1f);
                part(CUBE, d.x, 0, d.z, ry, 0, 2.22f - 0.26f * s, 0, 0, 0.08f * s, 0.08f * s, 0.08f * s, r, g, b, 1f);
            }
        }
        GLES20.glDisableVertexAttribArray(aPos);
        GLES20.glDisableVertexAttribArray(aNor);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
    }

    private boolean white;

    /** Один враг из нескольких деталей. При попадании (flash) весь белеет. */
    void drawDrone(Enemies.Drone d, float t, float px, float pz) {
        white = d.flash > 0;
        float deg = (float) Math.toDegrees(d.spin);
        if (d.type == Enemies.SOLDIER) {
            drawSoldier(d);
        } else if (d.type == Enemies.HEAVY) {
            // Броненосец: плоский стальной корпус, тёмное кольцо брони, четыре оранжевых
            // двигателя по бокам и светящееся ядро сверху. Ядро тускнеет и краснеет с уроном.
            float hpk = d.maxHp > 0 ? Math.max(0f, (float) d.hp / d.maxHp) : 1f;
            part(OCTA, d.x, d.y, d.z, deg, 0, 0, 0, 0, 1.1f, 0.45f, 1.1f, 0.34f, 0.38f, 0.48f, 0.05f);
            part(CUBE, d.x, d.y, d.z, deg + 45, 0, 0, 0, 0, 1.3f, 0.22f, 1.3f, 0.2f, 0.23f, 0.3f, 0f);
            for (int k = 0; k < 4; k++) {
                float ox = k == 0 ? 0.95f : (k == 1 ? -0.95f : 0), oz = k == 2 ? 0.95f : (k == 3 ? -0.95f : 0);
                part(CUBE, d.x, d.y, d.z, deg, ox, -0.05f, oz, 0, 0.32f, 0.32f, 0.32f, 1f, 0.5f, 0.1f, 0.9f);
            }
            part(OCTA, d.x, d.y, d.z, -deg * 2, 0, 0.5f, 0, 0, 0.48f, 0.48f, 0.48f,
                    1f, 0.25f + 0.4f * hpk, 0.08f, 0.5f + 0.5f * hpk);
        } else if (d.type == Enemies.DIVER) {
            // Камикадзе: жёлтый шип остриём к игроку с огненным хвостом; при разгоне мигает всё чаще.
            boolean blink = d.charge > 0.3f && Math.sin(t * (10f + 30f * d.charge)) > 0;
            float ry = (float) Math.toDegrees(Math.atan2(px - d.x, pz - d.z));
            part(SPIKE, d.x, d.y, d.z, ry, 0, 0, 0, 0, 0.55f, 0.55f, 1.1f,
                    1f, blink ? 1f : 0.8f, 0.1f, blink ? 1f : 0.35f);
            part(CUBE, d.x, d.y, d.z, ry, 0, 0, -0.6f, 45, 0.22f, 0.22f, 0.3f, 1f, 0.45f, 0.05f, 1f);
        } else {
            // Разведчик: фиолетовый ромб, по бокам два голубых крыла с огнями на концах.
            float wob = (float) Math.sin(t * 6f + d.phase) * 0.08f;
            part(OCTA, d.x, d.y, d.z, deg, 0, 0, 0, 0, 0.55f, 0.7f, 0.55f, 0.85f, 0.2f, 1f, 0.35f);
            for (int side = -1; side <= 1; side += 2) {
                part(CUBE, d.x, d.y + wob, d.z, deg, side * 0.85f, 0, 0, side * 12, 0.75f, 0.06f, 0.38f,
                        0.2f, 0.85f, 1f, 0.6f);
                part(OCTA, d.x, d.y + wob, d.z, deg, side * 1.25f, side * 0.08f, 0, 0, 0.12f, 0.12f, 0.12f,
                        0.8f, 1f, 1f, 1f);
            }
        }
        white = false;
    }

    /**
     * Солдат из коробок: тёмно-красная броня, шлем со светящимся забралом. Цвет забрала и знак
     * над головой показывают, заметил ли он игрока: голубой — патрулирует, оранжевый «?» —
     * насторожился, красный «!» — заметил и стреляет.
     */
    private void drawSoldier(Enemies.Drone d) {
        float ry = (float) Math.toDegrees(d.yaw);
        float x = d.x, z = d.z;
        float sw = (float) Math.sin(d.walk) * 0.18f, lift = Math.abs((float) Math.cos(d.walk)) * 0.04f;
        float vr, vg, vb;
        if (d.mode == Enemies.ALERT) { vr = 1f; vg = 0.15f; vb = 0.1f; }
        else if (d.mode == Enemies.SUSPICIOUS || d.mode == Enemies.SEARCH) { vr = 1f; vg = 0.6f; vb = 0.1f; }
        else { vr = 0.3f; vg = 0.8f; vb = 1f; }
        // Ноги шагают навстречу друг другу.
        part(CUBE, x, 0, z, ry, -0.16f, 0.42f + lift, sw, 0, 0.2f, 0.84f, 0.22f, 0.32f, 0.36f, 0.28f, 0f);
        part(CUBE, x, 0, z, ry, 0.16f, 0.42f, -sw, 0, 0.2f, 0.84f, 0.22f, 0.32f, 0.36f, 0.28f, 0f);
        part(CUBE, x, 0, z, ry, 0, 1.15f, 0, 0, 0.6f, 0.62f, 0.34f, 0.72f, 0.2f, 0.14f, 0.12f);
        part(CUBE, x, 0, z, ry, 0, 1.27f, -0.175f, 0, 0.3f, 0.07f, 0.02f, vr, vg, vb, 1f);
        part(CUBE, x, 0, z, ry, -0.38f, 1.12f, -0.12f, 0, 0.14f, 0.5f, 0.16f, 0.62f, 0.17f, 0.12f, 0.08f);
        part(CUBE, x, 0, z, ry, 0.38f, 1.12f, -0.12f, 0, 0.14f, 0.5f, 0.16f, 0.62f, 0.17f, 0.12f, 0.08f);
        part(CUBE, x, 0, z, ry, 0, 1.62f, 0, 0, 0.32f, 0.3f, 0.32f, 0.2f, 0.21f, 0.24f, 0f);
        part(CUBE, x, 0, z, ry, 0, 1.64f, -0.165f, 0, 0.26f, 0.08f, 0.02f, vr, vg, vb, 1f);
        part(CUBE, x, 0, z, ry, 0.18f, 1.2f, -0.48f, 0, 0.1f, 0.12f, 0.72f, 0.1f, 0.1f, 0.12f, 0f);
        if (d.mode == Enemies.ALERT || d.mode == Enemies.SUSPICIOUS) {
            float k = d.mode == Enemies.ALERT ? 1f : 0.75f;
            part(CUBE, x, 0, z, ry, 0, 2.22f, 0, 0, 0.08f * k, 0.3f * k, 0.08f * k, vr, vg, vb, 1f);
            part(CUBE, x, 0, z, ry, 0, 2.22f - 0.26f * k, 0, 0, 0.08f * k, 0.08f * k, 0.08f * k, vr, vg, vb, 1f);
        }
    }

    static final int OCTA = 0, CUBE = 1, SPIKE = 2;

    /**
     * Деталь врага: центр (x,y,z), поворот вокруг Y, смещение (ox,oy,oz) уже в повёрнутых осях,
     * наклон roll вокруг Z, размер (sx,sy,sz), цвет и свечение 0..1.
     */
    private void part(int mesh, float x, float y, float z, float rotY, float ox, float oy, float oz, float roll,
                      float sx, float sy, float sz, float r, float g, float b, float emit) {
        if (white) { r = 1; g = 1; b = 1; emit = 1; }
        Matrix.setIdentityM(model, 0);
        Matrix.translateM(model, 0, x, y, z);
        Matrix.rotateM(model, 0, rotY, 0, 1, 0);
        Matrix.translateM(model, 0, ox, oy, oz);
        if (roll != 0) Matrix.rotateM(model, 0, roll, 0, 0, 1);
        Matrix.scaleM(model, 0, sx, sy, sz);
        if (collector != null) { collector.add(mesh, model, r, g, b, emit); return; }
        Matrix.multiplyMM(mvp, 0, viewProj, 0, model, 0);
        GLES20.glUniformMatrix4fv(uMvp, 1, false, mvp, 0);
        GLES20.glUniformMatrix4fv(uModel, 1, false, model, 0);
        GLES20.glUniform3f(uColor, r, g, b);
        GLES20.glUniform1f(uEmit, emit);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vbo[mesh]);
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 24, 0);
        GLES20.glVertexAttribPointer(aNor, 3, GLES20.GL_FLOAT, false, 24, 12);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, count[mesh]);
    }

    /** Для проверок без телефона: вместо вызовов OpenGL складывает детали в список. */
    static final class Collector {
        final java.util.ArrayList<float[]> models = new java.util.ArrayList<float[]>();
        final java.util.ArrayList<float[]> colors = new java.util.ArrayList<float[]>();
        final java.util.ArrayList<Integer> meshes = new java.util.ArrayList<Integer>();
        void add(int mesh, float[] m, float r, float g, float b, float e) {
            models.add(m.clone()); colors.add(new float[]{r, g, b, e}); meshes.add(mesh);
        }
    }

    Collector collector;

    static float[] meshData(int mesh) {
        return mesh == OCTA ? octahedron() : (mesh == CUBE ? cube() : spike());
    }

    // ---------------------------------------------------------------- модели

    /** Октаэдр радиусом 1. */
    static float[] octahedron() {
        float[][] v = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        int[][] f = {{0, 2, 4}, {4, 2, 1}, {1, 2, 5}, {5, 2, 0}, {4, 3, 0}, {1, 3, 4}, {5, 3, 1}, {0, 3, 5}};
        return faces(v, f);
    }

    /** Куб со стороной 1 с центром в нуле. */
    static float[] cube() {
        float h = 0.5f;
        float[][] v = {{-h, -h, -h}, {h, -h, -h}, {h, h, -h}, {-h, h, -h},
                {-h, -h, h}, {h, -h, h}, {h, h, h}, {-h, h, h}};
        int[][] f = {{4, 5, 6}, {4, 6, 7}, {1, 0, 3}, {1, 3, 2}, {0, 4, 7}, {0, 7, 3},
                {5, 1, 2}, {5, 2, 6}, {7, 6, 2}, {7, 2, 3}, {0, 1, 5}, {0, 5, 4}};
        return faces(v, f);
    }

    /** Четырёхгранный шип остриём в +Z (камикадзе). */
    static float[] spike() {
        float[][] v = {{0, 0, 1}, {-0.6f, 0, -0.5f}, {0, 0.6f, -0.5f}, {0.6f, 0, -0.5f}, {0, -0.6f, -0.5f}};
        int[][] f = {{0, 2, 1}, {0, 3, 2}, {0, 4, 3}, {0, 1, 4}, {1, 2, 3}, {1, 3, 4}};
        return faces(v, f);
    }

    /** Плоские грани: нормаль на треугольник, наружу от центра. */
    static float[] faces(float[][] v, int[][] f) {
        float[] out = new float[f.length * 18];
        int o = 0;
        for (int[] t : f) {
            float[] a = v[t[0]], b = v[t[1]], c = v[t[2]];
            float ux = b[0] - a[0], uy = b[1] - a[1], uz = b[2] - a[2];
            float wx = c[0] - a[0], wy = c[1] - a[1], wz = c[2] - a[2];
            float nx = uy * wz - uz * wy, ny = uz * wx - ux * wz, nz = ux * wy - uy * wx;
            float cx = (a[0] + b[0] + c[0]) / 3, cy = (a[1] + b[1] + c[1]) / 3, cz = (a[2] + b[2] + c[2]) / 3;
            boolean flip = nx * cx + ny * cy + nz * cz < 0;
            float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            nx /= len; ny /= len; nz /= len;
            if (flip) { nx = -nx; ny = -ny; nz = -nz; }
            float[][] tri = flip ? new float[][]{a, c, b} : new float[][]{a, b, c};
            for (float[] p : tri) {
                out[o++] = p[0]; out[o++] = p[1]; out[o++] = p[2];
                out[o++] = nx; out[o++] = ny; out[o++] = nz;
            }
        }
        return out;
    }

    private static int upload(int id, float[] data) {
        FloatBuffer fb = ByteBuffer.allocateDirect(data.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        fb.put(data).position(0);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, id);
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, data.length * 4, fb, GLES20.GL_STATIC_DRAW);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        return id;
    }

    private static int compile(int type, String src) {
        int s = GLES20.glCreateShader(type);
        GLES20.glShaderSource(s, src);
        GLES20.glCompileShader(s);
        int[] ok = new int[1];
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] == 0) {
            String log = GLES20.glGetShaderInfoLog(s);
            GLES20.glDeleteShader(s);
            throw new RuntimeException("Шейдер врагов не собрался: " + log);
        }
        return s;
    }

    private static int link(String vs, String fs) {
        int p = GLES20.glCreateProgram();
        GLES20.glAttachShader(p, compile(GLES20.GL_VERTEX_SHADER, vs));
        GLES20.glAttachShader(p, compile(GLES20.GL_FRAGMENT_SHADER, fs));
        GLES20.glLinkProgram(p);
        int[] ok = new int[1];
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0);
        if (ok[0] == 0) throw new RuntimeException("Шейдер врагов не связался: " + GLES20.glGetProgramInfoLog(p));
        return p;
    }

    /** Исходники шейдеров для проверки glslangValidator в test.sh. */
    static String vertexSource() { return VS; }
    static String fragmentSource() { return FS; }
}
