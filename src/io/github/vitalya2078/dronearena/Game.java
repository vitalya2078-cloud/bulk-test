package io.github.vitalya2078.dronearena;

import java.util.ArrayList;
import java.util.Random;

/**
 * Вся игровая логика «Дрон-Арены». Класс не зависит от Android, поэтому его
 * можно гонять в обычных тестах на JVM (см. tests/GameTest.java).
 *
 * Система координат: ось Y вверх, пол на y = 0, арена от -ARENA до +ARENA по X и Z.
 * yaw = 0 смотрит в сторону -Z, положительный yaw поворачивает налево.
 */
public final class Game {

    public static final int MENU = 0, PLAYING = 1, BETWEEN = 2, OVER = 3;

    public static final float ARENA = 22f;
    public static final float WALL_H = 3.2f;
    public static final float EYE = 1.6f;
    public static final float PLAYER_R = 0.45f;
    public static final float PLAYER_H = 1.8f;
    public static final float PLAYER_SPEED = 5.5f;
    public static final int MAX_HP = 100;
    public static final float FIRE_DELAY = 0.14f;
    public static final float BULLET_SPEED = 45f;
    public static final float PITCH_LIMIT = 1.1f;
    public static final float BETWEEN_TIME = 3f;
    public static final int MAX_PARTICLES = 320;

    /** Препятствие: прямоугольник на полу высотой h. */
    public static final class Box {
        public final float x0, z0, x1, z1, h;
        public final int kind; // 0 колонна, 1 ящик
        Box(float cx, float cz, float sx, float sz, float h, int kind) {
            x0 = cx - sx / 2; x1 = cx + sx / 2; z0 = cz - sz / 2; z1 = cz + sz / 2;
            this.h = h; this.kind = kind;
        }
        public boolean inside(float x, float y, float z, float pad) {
            return x > x0 - pad && x < x1 + pad && z > z0 - pad && z < z1 + pad && y < h + pad && y > -pad;
        }
    }

    public static final class Drone {
        public float x, y, z, baseY, phase, strafe, strafeT, fireT, flash, spin;
        public int hp, maxHp;
        public boolean heavy;
        public float radius() { return heavy ? 1.0f : 0.7f; }
    }

    public static final class Shot {
        public float x, y, z, dx, dy, dz, life;
        public boolean enemy;
        public int dmg;
    }

    public static final class Particle {
        public float x, y, z, vx, vy, vz, life, maxLife, size, r, g, b;
    }

    public static final class Pickup {
        public float x, z, t;
    }

    public final ArrayList<Box> boxes = new ArrayList<>();
    public final ArrayList<Drone> drones = new ArrayList<>();
    public final ArrayList<Shot> shots = new ArrayList<>();
    public final ArrayList<Particle> particles = new ArrayList<>();
    public final ArrayList<Pickup> pickups = new ArrayList<>();

    public float px, pz, yaw, pitch, walkPhase, moveAmount, recoil;
    public int hp = MAX_HP, score, wave, best, kills;
    public int state = MENU;
    public float stateT, damageFlash, fireCooldown, time;
    public boolean thirdPerson = true;
    /** true, если прицел сейчас наведён на дрона (для цвета прицела). */
    public boolean aimOnEnemy;
    /** Последний счёт, побивший рекорд (чтобы HUD сохранил его). */
    public boolean newBest;

    private int toSpawn, heavyToSpawn;
    private float spawnT;
    private final Random rnd;

    // Рабочие массивы, чтобы не создавать объекты каждый кадр.
    private final float[] cam = new float[3];
    private final float[] fwd = new float[3];

    public Game(long seed) {
        rnd = new Random(seed);
        buildLevel();
        resetPlayer();
    }

    private void buildLevel() {
        // Четыре высокие колонны и укрытия-ящики. Расстановка симметричная,
        // чтобы на арене всегда было где спрятаться.
        float c = 8f;
        boxes.add(new Box(-c, -c, 2f, 2f, 5f, 0));
        boxes.add(new Box(c, -c, 2f, 2f, 5f, 0));
        boxes.add(new Box(-c, c, 2f, 2f, 5f, 0));
        boxes.add(new Box(c, c, 2f, 2f, 5f, 0));
        boxes.add(new Box(0, -13, 4f, 1.2f, 1.3f, 1));
        boxes.add(new Box(0, 13, 4f, 1.2f, 1.3f, 1));
        boxes.add(new Box(-13, 0, 1.2f, 4f, 1.3f, 1));
        boxes.add(new Box(13, 0, 1.2f, 4f, 1.3f, 1));
        boxes.add(new Box(-4, 4, 1.6f, 1.6f, 1.6f, 1));
        boxes.add(new Box(4, -4, 1.6f, 1.6f, 1.6f, 1));
        boxes.add(new Box(16, 16, 2.5f, 2.5f, 2.2f, 1));
        boxes.add(new Box(-16, -16, 2.5f, 2.5f, 2.2f, 1));
    }

    private void resetPlayer() {
        px = 0; pz = 6; yaw = 0; pitch = 0;
        hp = MAX_HP;
    }

    /** Начать новую игру с первой волны. */
    public void start() {
        drones.clear(); shots.clear(); particles.clear(); pickups.clear();
        resetPlayer();
        score = 0; kills = 0; wave = 0; newBest = false;
        nextWave();
    }

    private void nextWave() {
        wave++;
        toSpawn = Math.min(3 + 2 * wave, 26);
        heavyToSpawn = wave >= 3 ? Math.min((wave - 1) / 2, 6) : 0;
        spawnT = 0.5f;
        state = PLAYING;
        stateT = 0;
    }

    public int aliveLimit() { return Math.min(6 + wave / 2, 12); }
    public int remaining() { return toSpawn + heavyToSpawn + drones.size(); }

    // ---------------------------------------------------------------- камера

    /** Направление взгляда (единичный вектор). */
    public void forward(float[] out) {
        float cp = (float) Math.cos(pitch);
        out[0] = (float) -Math.sin(yaw) * cp;
        out[1] = (float) Math.sin(pitch);
        out[2] = (float) -Math.cos(yaw) * cp;
    }

    /** Положение камеры с учётом режима вида. */
    public void cameraPos(float[] out) {
        float hx = px, hy = thirdPerson ? 1.75f : EYE, hz = pz;
        if (!thirdPerson) { out[0] = hx; out[1] = hy; out[2] = hz; return; }
        forward(fwd);
        float rx = (float) Math.cos(yaw), rz = (float) -Math.sin(yaw);
        float tx = hx - fwd[0] * 4.2f + rx * 0.75f;
        float ty = hy - fwd[1] * 4.2f + 0.45f;
        float tz = hz - fwd[2] * 4.2f + rz * 0.75f;
        // Камера не должна залезать в стены, пол и колонны: идём от головы к
        // желаемой точке и останавливаемся перед первым препятствием.
        float bx = hx, by = hy, bz = hz;
        for (int i = 1; i <= 16; i++) {
            float t = i / 16f;
            float x = hx + (tx - hx) * t, y = hy + (ty - hy) * t, z = hz + (tz - hz) * t;
            if (y < 0.25f || Math.abs(x) > ARENA - 0.3f || Math.abs(z) > ARENA - 0.3f || blocked(x, y, z, 0.25f)) break;
            bx = x; by = y; bz = z;
        }
        out[0] = bx; out[1] = by; out[2] = bz;
    }

    private boolean blocked(float x, float y, float z, float pad) {
        for (int i = 0; i < boxes.size(); i++) if (boxes.get(i).inside(x, y, z, pad)) return true;
        return false;
    }

    // ---------------------------------------------------------------- лучи

    /** Расстояние до первого препятствия (стены, пол, ящики) по лучу или max. */
    public float rayWorld(float ox, float oy, float oz, float dx, float dy, float dz, float max) {
        float best = max;
        if (dy < -1e-5f) { float t = -oy / dy; if (t > 0 && t < best) best = t; }
        // Стены арены изнутри.
        if (dx > 1e-5f) best = Math.min(best, (ARENA - ox) / dx);
        if (dx < -1e-5f) best = Math.min(best, (-ARENA - ox) / dx);
        if (dz > 1e-5f) best = Math.min(best, (ARENA - oz) / dz);
        if (dz < -1e-5f) best = Math.min(best, (-ARENA - oz) / dz);
        for (int i = 0; i < boxes.size(); i++) {
            Box b = boxes.get(i);
            float t = rayAabb(ox, oy, oz, dx, dy, dz, b.x0, 0, b.z0, b.x1, b.h, b.z1);
            if (t >= 0 && t < best) best = t;
        }
        return Math.max(best, 0);
    }

    static float rayAabb(float ox, float oy, float oz, float dx, float dy, float dz,
                         float x0, float y0, float z0, float x1, float y1, float z1) {
        float tmin = -1e9f, tmax = 1e9f;
        float[] o = {ox, oy, oz}, d = {dx, dy, dz}, lo = {x0, y0, z0}, hi = {x1, y1, z1};
        for (int a = 0; a < 3; a++) {
            if (Math.abs(d[a]) < 1e-7f) {
                if (o[a] < lo[a] || o[a] > hi[a]) return -1;
            } else {
                float t1 = (lo[a] - o[a]) / d[a], t2 = (hi[a] - o[a]) / d[a];
                if (t1 > t2) { float s = t1; t1 = t2; t2 = s; }
                if (t1 > tmin) tmin = t1;
                if (t2 < tmax) tmax = t2;
                if (tmin > tmax) return -1;
            }
        }
        if (tmax < 0) return -1;
        return tmin >= 0 ? tmin : 0;
    }

    /** Расстояние до ближайшего дрона по лучу (или -1). */
    float rayDrone(float ox, float oy, float oz, float dx, float dy, float dz, float max, Drone[] hit) {
        float best = -1;
        for (int i = 0; i < drones.size(); i++) {
            Drone d = drones.get(i);
            float r = d.radius() * 1.15f; // небольшая помощь в прицеливании
            float lx = d.x - ox, ly = d.y - oy, lz = d.z - oz;
            float tc = lx * dx + ly * dy + lz * dz;
            if (tc < 0) continue;
            float d2 = lx * lx + ly * ly + lz * lz - tc * tc;
            if (d2 > r * r) continue;
            float t = tc - (float) Math.sqrt(r * r - d2);
            if (t < 0) t = 0;
            if (t < max && (best < 0 || t < best)) { best = t; if (hit != null) hit[0] = d; }
        }
        return best;
    }

    // ---------------------------------------------------------------- шаг игры

    /**
     * Один шаг симуляции.
     * @param moveX  джойстик вправо (-1..1)
     * @param moveY  джойстик вперёд (-1..1)
     * @param dYaw   поворот камеры по горизонтали за кадр, радианы
     * @param dPitch поворот камеры по вертикали за кадр, радианы
     * @param fire   удерживается кнопка огня
     */
    public void update(float dt, float moveX, float moveY, float dYaw, float dPitch, boolean fire) {
        if (dt > 0.05f) dt = 0.05f;
        time += dt;
        stateT += dt;
        if (damageFlash > 0) damageFlash = Math.max(0, damageFlash - dt * 1.6f);
        if (recoil > 0) recoil = Math.max(0, recoil - dt * 6f);
        updateParticles(dt);

        if (state == MENU || state == OVER) {
            yaw += dt * 0.15f; // медленный облёт арены на заставке
            updateDrones(dt, false);
            updateShots(dt);
            return;
        }

        yaw += dYaw;
        pitch += dPitch;
        if (pitch > PITCH_LIMIT) pitch = PITCH_LIMIT;
        if (pitch < -PITCH_LIMIT) pitch = -PITCH_LIMIT;

        movePlayer(dt, moveX, moveY);
        updateAim();

        fireCooldown -= dt;
        if (fire && fireCooldown <= 0) { firePlayer(); fireCooldown = FIRE_DELAY; }

        if (state == PLAYING) spawnDrones(dt);
        updateDrones(dt, true);
        updateShots(dt);
        updatePickups(dt);

        if (state == PLAYING && toSpawn == 0 && heavyToSpawn == 0 && drones.isEmpty()) {
            state = BETWEEN;
            stateT = 0;
            score += 50 * wave;
            hp = Math.min(MAX_HP, hp + 15);
        } else if (state == BETWEEN && stateT >= BETWEEN_TIME) {
            nextWave();
        }
    }

    private void movePlayer(float dt, float mx, float my) {
        float len = (float) Math.sqrt(mx * mx + my * my);
        if (len > 1) { mx /= len; my /= len; len = 1; }
        moveAmount = len;
        float fx = (float) -Math.sin(yaw), fz = (float) -Math.cos(yaw);
        float rx = (float) Math.cos(yaw), rz = (float) -Math.sin(yaw);
        float vx = (fx * my + rx * mx) * PLAYER_SPEED, vz = (fz * my + rz * mx) * PLAYER_SPEED;
        px += vx * dt;
        pz += vz * dt;
        walkPhase += len * dt * 9f;
        resolvePlayer();
    }

    /** Выталкивает игрока из стен и препятствий. */
    void resolvePlayer() {
        float lim = ARENA - PLAYER_R;
        if (px > lim) px = lim;
        if (px < -lim) px = -lim;
        if (pz > lim) pz = lim;
        if (pz < -lim) pz = -lim;
        for (int i = 0; i < boxes.size(); i++) {
            Box b = boxes.get(i);
            float cx = clamp(px, b.x0, b.x1), cz = clamp(pz, b.z0, b.z1);
            float dx = px - cx, dz = pz - cz;
            float d2 = dx * dx + dz * dz;
            if (d2 >= PLAYER_R * PLAYER_R) continue;
            if (d2 > 1e-8f) {
                float d = (float) Math.sqrt(d2);
                px = cx + dx / d * PLAYER_R;
                pz = cz + dz / d * PLAYER_R;
            } else {
                // Центр игрока внутри ящика: выталкиваем к ближайшей грани.
                float l = px - b.x0, r = b.x1 - px, t = pz - b.z0, bt = b.z1 - pz;
                float m = Math.min(Math.min(l, r), Math.min(t, bt));
                if (m == l) px = b.x0 - PLAYER_R;
                else if (m == r) px = b.x1 + PLAYER_R;
                else if (m == t) pz = b.z0 - PLAYER_R;
                else pz = b.z1 + PLAYER_R;
            }
        }
    }

    private void updateAim() {
        cameraPos(cam);
        forward(fwd);
        float wall = rayWorld(cam[0], cam[1], cam[2], fwd[0], fwd[1], fwd[2], 80f);
        float dr = rayDrone(cam[0], cam[1], cam[2], fwd[0], fwd[1], fwd[2], wall, null);
        aimOnEnemy = dr >= 0;
    }

    /** Точка вылета пули: дуло оружия. */
    public void gunPos(float[] out) {
        float rx = (float) Math.cos(yaw), rz = (float) -Math.sin(yaw);
        forward(fwd);
        if (thirdPerson) {
            out[0] = px + rx * 0.42f + fwd[0] * 0.7f;
            out[1] = 1.25f + fwd[1] * 0.7f;
            out[2] = pz + rz * 0.42f + fwd[2] * 0.7f;
        } else {
            out[0] = px + rx * 0.22f + fwd[0] * 0.6f;
            out[1] = EYE - 0.22f + fwd[1] * 0.6f;
            out[2] = pz + rz * 0.22f + fwd[2] * 0.6f;
        }
    }

    private final float[] gun = new float[3];

    void firePlayer() {
        cameraPos(cam);
        forward(fwd);
        // Цель — то, что под прицелом; пуля летит от дула к этой точке.
        float wall = rayWorld(cam[0], cam[1], cam[2], fwd[0], fwd[1], fwd[2], 80f);
        float dr = rayDrone(cam[0], cam[1], cam[2], fwd[0], fwd[1], fwd[2], wall, null);
        float t = dr >= 0 ? dr : wall;
        if (thirdPerson && t < 4.6f) t = 4.6f; // не целимся в то, что между камерой и героем
        float tx = cam[0] + fwd[0] * t, ty = cam[1] + fwd[1] * t, tz = cam[2] + fwd[2] * t;
        gunPos(gun);
        float dx = tx - gun[0], dy = ty - gun[1], dz = tz - gun[2];
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-4f) { dx = fwd[0]; dy = fwd[1]; dz = fwd[2]; len = 1; }
        Shot s = new Shot();
        s.x = gun[0]; s.y = gun[1]; s.z = gun[2];
        s.dx = dx / len * BULLET_SPEED; s.dy = dy / len * BULLET_SPEED; s.dz = dz / len * BULLET_SPEED;
        s.life = 2f; s.enemy = false; s.dmg = 1;
        shots.add(s);
        recoil = 1f;
    }

    private void spawnDrones(float dt) {
        if (toSpawn + heavyToSpawn == 0) return;
        spawnT -= dt;
        if (spawnT > 0 || drones.size() >= aliveLimit()) return;
        spawnT = 0.7f;
        boolean heavy = heavyToSpawn > 0 && (toSpawn == 0 || rnd.nextFloat() < 0.35f);
        Drone d = new Drone();
        d.heavy = heavy;
        d.maxHp = heavy ? 6 + wave / 3 : 2 + wave / 4;
        d.hp = d.maxHp;
        // Появляется у края арены, подальше от игрока.
        for (int tries = 0; tries < 20; tries++) {
            float ang = rnd.nextFloat() * 6.2832f;
            d.x = (float) Math.cos(ang) * (ARENA - 2.5f);
            d.z = (float) Math.sin(ang) * (ARENA - 2.5f);
            float ddx = d.x - px, ddz = d.z - pz;
            if (ddx * ddx + ddz * ddz > 144) break;
        }
        d.baseY = heavy ? 2.6f : 1.6f + rnd.nextFloat() * 1.2f;
        d.y = d.baseY;
        d.phase = rnd.nextFloat() * 6.28f;
        d.strafe = rnd.nextBoolean() ? 1 : -1;
        d.strafeT = 2 + rnd.nextFloat() * 2;
        d.fireT = 1.5f + rnd.nextFloat() * 1.5f;
        drones.add(d);
        if (heavy) heavyToSpawn--; else toSpawn--;
        burst(d.x, d.y, d.z, 14, 0.4f, 0.9f, 1f, 4f);
    }

    private void updateDrones(float dt, boolean active) {
        for (int i = 0; i < drones.size(); i++) {
            Drone d = drones.get(i);
            d.spin += dt * (d.heavy ? 1.2f : 2.5f);
            if (d.flash > 0) d.flash -= dt;
            float dx = px - d.x, dz = pz - d.z;
            float dist = (float) Math.sqrt(dx * dx + dz * dz) + 1e-4f;
            float nx = dx / dist, nz = dz / dist;
            float pref = d.heavy ? 10f : 7f;
            float speed = d.heavy ? 2.0f : 3.2f;
            float vx = 0, vz = 0;
            if (dist > pref + 1) { vx += nx * speed; vz += nz * speed; }
            else if (dist < pref - 1) { vx -= nx * speed; vz -= nz * speed; }
            d.strafeT -= dt;
            if (d.strafeT <= 0) { d.strafe = -d.strafe; d.strafeT = 1.5f + rnd.nextFloat() * 2.5f; }
            vx += -nz * 1.8f * d.strafe;
            vz += nx * 1.8f * d.strafe;
            // Дроны не слипаются друг с другом.
            for (int j = 0; j < drones.size(); j++) {
                if (j == i) continue;
                Drone o = drones.get(j);
                float ox = d.x - o.x, oz = d.z - o.z, o2 = ox * ox + oz * oz;
                if (o2 < 4f && o2 > 1e-6f) { float k = (4f - o2) * 0.8f; vx += ox * k; vz += oz * k; }
            }
            d.x += vx * dt;
            d.z += vz * dt;
            float lim = ARENA - 1.2f;
            d.x = clamp(d.x, -lim, lim);
            d.z = clamp(d.z, -lim, lim);
            d.y = d.baseY + (float) Math.sin(time * 2f + d.phase) * 0.3f;
            for (int k = 0; k < boxes.size(); k++) {
                Box b = boxes.get(k);
                if (d.y > b.h + d.radius()) continue;
                float r = d.radius();
                if (d.x > b.x0 - r && d.x < b.x1 + r && d.z > b.z0 - r && d.z < b.z1 + r) {
                    float l = d.x - (b.x0 - r), rr = (b.x1 + r) - d.x, t = d.z - (b.z0 - r), bt = (b.z1 + r) - d.z;
                    float m = Math.min(Math.min(l, rr), Math.min(t, bt));
                    if (m == l) d.x = b.x0 - r; else if (m == rr) d.x = b.x1 + r;
                    else if (m == t) d.z = b.z0 - r; else d.z = b.z1 + r;
                }
            }
            if (!active) continue;
            d.fireT -= dt;
            if (d.fireT <= 0) {
                d.fireT = d.heavy ? 3.0f : 1.8f + rnd.nextFloat() * 1.4f;
                if (dist < 26 && canSee(d)) enemyFire(d);
            }
        }
    }

    private boolean canSee(Drone d) {
        float tx = px - d.x, ty = 1.2f - d.y, tz = pz - d.z;
        float len = (float) Math.sqrt(tx * tx + ty * ty + tz * tz);
        if (len < 1e-4f) return true;
        float w = rayWorld(d.x, d.y, d.z, tx / len, ty / len, tz / len, len);
        return w >= len - 0.3f;
    }

    private void enemyFire(Drone d) {
        float speed = Math.min(9f + wave * 0.4f, 15f);
        float tx = px - d.x, ty = 1.1f - d.y, tz = pz - d.z;
        float len = (float) Math.sqrt(tx * tx + ty * ty + tz * tz);
        int n = d.heavy ? 3 : 1;
        for (int k = 0; k < n; k++) {
            float a = (k - (n - 1) / 2f) * 0.22f;
            float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
            float dx = (tx * ca - tz * sa) / len, dz = (tx * sa + tz * ca) / len, dy = ty / len;
            Shot s = new Shot();
            s.x = d.x; s.y = d.y; s.z = d.z;
            s.dx = dx * speed; s.dy = dy * speed; s.dz = dz * speed;
            s.life = 4f; s.enemy = true; s.dmg = d.heavy ? 12 : 8;
            shots.add(s);
        }
    }

    private final Drone[] hitBuf = new Drone[1];

    private void updateShots(float dt) {
        for (int i = shots.size() - 1; i >= 0; i--) {
            Shot s = shots.get(i);
            s.life -= dt;
            boolean dead = s.life <= 0;
            // Два подшага, чтобы быстрая пуля не пролетала сквозь дрона.
            for (int step = 0; step < 2 && !dead; step++) {
                float h = dt / 2;
                float sp = (float) Math.sqrt(s.dx * s.dx + s.dy * s.dy + s.dz * s.dz);
                float ux = s.dx / sp, uy = s.dy / sp, uz = s.dz / sp, seg = sp * h;
                if (!s.enemy) {
                    hitBuf[0] = null;
                    float wall = rayWorld(s.x, s.y, s.z, ux, uy, uz, seg);
                    float td = rayDrone(s.x, s.y, s.z, ux, uy, uz, wall, hitBuf);
                    if (td >= 0 && hitBuf[0] != null) {
                        hitDrone(hitBuf[0], s);
                        dead = true;
                    } else if (wall < seg) {
                        burst(s.x + ux * wall, s.y + uy * wall, s.z + uz * wall, 4, 1f, 0.9f, 0.4f, 3f);
                        dead = true;
                    }
                } else {
                    float wall = rayWorld(s.x, s.y, s.z, ux, uy, uz, seg);
                    if (hitsPlayer(s.x, s.y, s.z, ux, uy, uz, Math.min(seg, wall))) {
                        damagePlayer(s.dmg);
                        dead = true;
                    } else if (wall < seg) {
                        burst(s.x + ux * wall, s.y + uy * wall, s.z + uz * wall, 3, 1f, 0.3f, 0.5f, 2f);
                        dead = true;
                    }
                }
                s.x += s.dx * h; s.y += s.dy * h; s.z += s.dz * h;
            }
            if (dead) removeAt(shots, i);
        }
    }

    /** Пересекает ли отрезок «капсулу» игрока. */
    private boolean hitsPlayer(float x, float y, float z, float ux, float uy, float uz, float seg) {
        if (state != PLAYING && state != BETWEEN) return false;
        for (int k = 0; k <= 4; k++) {
            float t = seg * k / 4f;
            float sx = x + ux * t, sy = y + uy * t, sz = z + uz * t;
            float dx = sx - px, dz = sz - pz;
            if (sy > -0.1f && sy < PLAYER_H + 0.1f && dx * dx + dz * dz < 0.55f * 0.55f) return true;
        }
        return false;
    }

    private void hitDrone(Drone d, Shot s) {
        d.hp -= s.dmg;
        d.flash = 0.08f;
        burst(d.x, d.y, d.z, 5, 1f, 0.95f, 0.6f, 4f);
        if (d.hp <= 0) {
            drones.remove(d);
            kills++;
            score += d.heavy ? 30 : 10;
            if (d.heavy) burst(d.x, d.y, d.z, 40, 1f, 0.55f, 0.1f, 9f);
            else burst(d.x, d.y, d.z, 26, 1f, 0.2f, 0.8f, 7f);
            if (rnd.nextFloat() < (d.heavy ? 0.6f : 0.15f)) {
                Pickup p = new Pickup();
                p.x = d.x; p.z = d.z; p.t = 15f;
                pickups.add(p);
            }
        }
    }

    void damagePlayer(int dmg) {
        if (state != PLAYING && state != BETWEEN) return;
        hp -= dmg;
        damageFlash = 1f;
        if (hp <= 0) {
            hp = 0;
            state = OVER;
            stateT = 0;
            burst(px, 1f, pz, 40, 1f, 0.6f, 0.2f, 8f);
            if (score > best) { best = score; newBest = true; }
        }
    }

    private void updatePickups(float dt) {
        for (int i = pickups.size() - 1; i >= 0; i--) {
            Pickup p = pickups.get(i);
            p.t -= dt;
            float dx = p.x - px, dz = p.z - pz;
            if (dx * dx + dz * dz < 1.3f * 1.3f && hp < MAX_HP) {
                hp = Math.min(MAX_HP, hp + 25);
                burst(p.x, 0.8f, p.z, 16, 0.3f, 1f, 0.5f, 4f);
                removeAt(pickups, i);
            } else if (p.t <= 0) {
                removeAt(pickups, i);
            }
        }
    }

    private void updateParticles(float dt) {
        for (int i = particles.size() - 1; i >= 0; i--) {
            Particle p = particles.get(i);
            p.life -= dt;
            if (p.life <= 0) { removeAt(particles, i); continue; }
            p.vy -= 9f * dt;
            p.x += p.vx * dt; p.y += p.vy * dt; p.z += p.vz * dt;
            if (p.y < 0.02f) { p.y = 0.02f; p.vy = -p.vy * 0.4f; p.vx *= 0.7f; p.vz *= 0.7f; }
        }
    }

    void burst(float x, float y, float z, int n, float r, float g, float b, float speed) {
        for (int i = 0; i < n; i++) {
            if (particles.size() >= MAX_PARTICLES) removeAt(particles, 0);
            Particle p = new Particle();
            p.x = x; p.y = y; p.z = z;
            float ax = rnd.nextFloat() * 2 - 1, ay = rnd.nextFloat() * 2 - 1, az = rnd.nextFloat() * 2 - 1;
            float l = (float) Math.sqrt(ax * ax + ay * ay + az * az) + 1e-4f;
            float sp = speed * (0.3f + rnd.nextFloat() * 0.7f);
            p.vx = ax / l * sp; p.vy = ay / l * sp + speed * 0.3f; p.vz = az / l * sp;
            p.maxLife = p.life = 0.4f + rnd.nextFloat() * 0.6f;
            p.size = 0.06f + rnd.nextFloat() * 0.1f;
            p.r = r; p.g = g; p.b = b;
            particles.add(p);
        }
    }

    /** Касание экрана на заставке или после поражения. */
    public void tap() {
        if (state == MENU || (state == OVER && stateT > 1f)) start();
    }

    public void toggleView() { thirdPerson = !thirdPerson; }

    static float clamp(float v, float a, float b) { return v < a ? a : (v > b ? b : v); }

    private static <T> void removeAt(ArrayList<T> list, int i) {
        int last = list.size() - 1;
        if (i != last) list.set(i, list.get(last));
        list.remove(last);
    }

    // Доступ для тестов.
    int toSpawnForTest() { return toSpawn + heavyToSpawn; }
    void clearSpawnsForTest() { toSpawn = 0; heavyToSpawn = 0; }
    Drone addDroneForTest(float x, float y, float z, boolean heavy) {
        Drone d = new Drone();
        d.x = x; d.y = y; d.z = z; d.baseY = y; d.heavy = heavy;
        d.hp = d.maxHp = heavy ? 6 : 2; d.fireT = 999; d.strafe = 0; d.strafeT = 999;
        drones.add(d);
        return d;
    }
}
