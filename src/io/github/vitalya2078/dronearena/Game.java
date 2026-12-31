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

    public static final int MENU = 0, PLAYING = 1, BETWEEN = 2, OVER = 3, WIN = 4;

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

    /** Препятствие: прямоугольный брусок от y0 до h. */
    public static final class Box {
        public final float x0, y0, z0, x1, z1, h;
        /** 0 колонна, 1 ящик, 2 цветной брусок, 3 невидимое (рисует Level.Prop). */
        public final int kind;
        final float r, g, b;
        final int pattern;
        /** Стоит на полу: центр, размеры, высота. */
        Box(float cx, float cz, float sx, float sz, float h, int kind) {
            x0 = cx - sx / 2; x1 = cx + sx / 2; z0 = cz - sz / 2; z1 = cz + sz / 2;
            y0 = 0; this.h = h; this.kind = kind;
            r = g = b = 1; pattern = 0;
        }
        Box(float x0, float y0, float z0, float x1, float y1, float z1, float[] c, int pattern) {
            this.x0 = x0; this.y0 = y0; this.z0 = z0; this.x1 = x1; h = y1; this.z1 = z1;
            kind = 2; r = c[0]; g = c[1]; b = c[2]; this.pattern = pattern;
        }
        /** Невидимое препятствие, которое может висеть в воздухе. */
        Box(float x0, float y0, float z0, float x1, float y1, float z1) {
            this.x0 = x0; this.y0 = y0; this.z0 = z0; this.x1 = x1; h = y1; this.z1 = z1;
            kind = 3; r = g = b = 1; pattern = 0;
        }
        public boolean inside(float x, float y, float z, float pad) {
            return x > x0 - pad && x < x1 + pad && z > z0 - pad && z < z1 + pad && y < h + pad && y > y0 - pad;
        }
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
        /** true — патроны, иначе аптечка. */
        public boolean ammo;
    }

    /** Ящик с припасами на острове. */
    public static final class Crate {
        public static final int AMMO = 0, MEDKIT = 1, ARMOR = 2;
        public float x, z, openT;
        public int type;
        public boolean open;
    }

    /** Остров: запас патронов, сколько ящиков стоит и сколько нужно собрать, радиус и время эвакуации. */
    public static final int START_AMMO = 60, MAX_AMMO = 150, MAX_ARMOR = 100, CRATES = 16, NEED = 10, GUARDS = 6;
    public static final float EVAC_R = 2.6f, EVAC_TIME = 8f;

    /** Текущая карта и её препятствия; меняются вместе в setLevel(). */
    public volatile Level level;
    public ArrayList<Box> boxes;
    /** Враги (зона Claude Duet, см. Enemies.java). */
    public final Enemies enemies;
    public final ArrayList<Enemies.Drone> drones;
    public final ArrayList<Shot> shots = new ArrayList<>();
    public final ArrayList<Particle> particles = new ArrayList<>();
    public final ArrayList<Pickup> pickups = new ArrayList<>();
    public final ArrayList<Crate> crates = new ArrayList<>();
    /** Патроны (-1 — бесконечно, как на арене), броня, собрано припасов. */
    public int ammo = -1, armor, supplies;
    /** Эвакуация вызвана: где ждать и сколько уже простоял в круге. */
    public boolean evacOpen;
    public float evacX, evacZ, evacT;
    /** Короткое сообщение на экране и сколько секунд ему осталось. */
    public volatile String note = "";
    public float noteT;

    public float px, pz, yaw, pitch, walkPhase, moveAmount, recoil;
    public int hp = MAX_HP, score, wave, best, kills;
    public int state = MENU;
    public float stateT, damageFlash, fireCooldown, time;
    public boolean thirdPerson = true;
    /** true, если прицел сейчас наведён на дрона (для цвета прицела). */
    public boolean aimOnEnemy;
    /** Рекорды по картам: Level.ARENA, Level.ISLAND. */
    public final int[] bests = new int[2];
    /** Последний счёт, побивший рекорд (чтобы HUD сохранил его). */
    public boolean newBest;

    private final Random rnd;

    // Рабочие массивы, чтобы не создавать объекты каждый кадр.
    private final float[] cam = new float[3];
    private final float[] fwd = new float[3];

    public Game(long seed) {
        rnd = new Random(seed);
        enemies = new Enemies(this, seed * 31 + 7);
        drones = enemies.drones;
        setLevel(Level.create(Level.ARENA));
        px = level.startX; pz = level.startZ;
        resetPlayer();
    }

    /** Загрузить карту (Level.ARENA или Level.ISLAND) и показать её на заставке. */
    public void openMenu(int id) {
        if (id != level.id) setLevel(Level.create(id));
        clearAll();
        resetPlayer();
        px = level.menuX; pz = level.menuZ;
        state = MENU;
        stateT = 0;
    }

    /** Начать новую игру на выбранной карте. */
    public void startOn(int id) {
        if (id != level.id) setLevel(Level.create(id));
        start();
    }

    private void setLevel(Level l) {
        level = l;
        boxes = l.boxes;
        if (!l.routes.isEmpty()) enemies.setRoutes(l.routes);
        best = bests[l.id];
    }

    private void clearAll() { enemies.clear(); shots.clear(); particles.clear(); pickups.clear();
        crates.clear();
        ammo = -1; armor = 0; supplies = 0;
        evacOpen = false; evacT = 0; noteT = 0;
        fireCooldown = 0;
    }

    private void resetPlayer() {
        px = level.startX; pz = level.startZ; yaw = 0; pitch = 0;
        hp = MAX_HP;
    }

    /** Начать новую игру с первой волны. */
    public void start() {
        clearAll();
        resetPlayer();
        score = 0; kills = 0; wave = 0; newBest = false;
        if (level.id == Level.ISLAND) placeCrates();
        nextWave();
    }

    /** Каждый раз ящики стоят в новых местах и с новым содержимым. */
    private void placeCrates() {
        ammo = START_AMMO;
        ArrayList<float[]> spots = new ArrayList<>(level.loot);
        for (int i = 0; i < CRATES && !spots.isEmpty(); i++) {
            float[] p = spots.remove(rnd.nextInt(spots.size()));
            Crate c = new Crate();
            c.x = p[0]; c.z = p[1];
            c.type = i % 4 == 1 ? Crate.MEDKIT : i % 4 == 3 ? Crate.ARMOR : Crate.AMMO;
            crates.add(c);
        }
    }

    private void say(String s) { note = s; noteT = 2.2f; }

    private void updateIsland(float dt) {
        for (int i = 0; i < crates.size(); i++) {
            Crate c = crates.get(i);
            if (c.open) { c.openT += dt; continue; }
            float dx = c.x - px, dz = c.z - pz;
            if (dx * dx + dz * dz > 1.5f * 1.5f) continue;
            c.open = true;
            supplies++;
            score += 15;
            if (c.type == Crate.AMMO) { ammo = Math.min(MAX_AMMO, ammo + 30); say("+30 патронов"); }
            else if (c.type == Crate.MEDKIT) { hp = Math.min(MAX_HP, hp + 50); say("Аптечка: +50 здоровья"); }
            else { armor = Math.min(MAX_ARMOR, armor + 50); say("Броня +50"); }
            burst(c.x, 0.8f, c.z, 14, 1f, 0.85f, 0.4f, 3f);
            if (supplies == NEED) callEvac();
        }
        if (!evacOpen) return;
        float dx = evacX - px, dz = evacZ - pz;
        if (dx * dx + dz * dz < EVAC_R * EVAC_R) evacT += dt;
        else evacT = Math.max(0, evacT - dt * 2);
        if (evacT >= EVAC_TIME) {
            state = WIN;
            stateT = 0;
            score += 200 + hp + armor;
            record();
        }
    }

    /** Точка эвакуации — случайная из тех, до которых ещё надо добежать. */
    private void callEvac() {
        ArrayList<float[]> far = new ArrayList<>();
        for (float[] p : level.evac) if (Math.hypot(p[0] - px, p[1] - pz) > 45) far.add(p);
        float[] p = far.get(rnd.nextInt(far.size()));
        evacX = p[0]; evacZ = p[1];
        evacOpen = true;
        guards();
        say("Припасы собраны! Беги к столбу света");
    }

    /** На дым подходит подкрепление: ходит по ближайшему к точке маршруту. */
    private void guards() {
        float[] near = null;
        int at = 0;
        double bd = 1e9;
        for (float[] r : level.routes) for (int i = 0; i < r.length; i += 2) {
            double d = Math.hypot(r[i] - evacX, r[i + 1] - evacZ);
            if (d < bd) { bd = d; near = r; at = i / 2; }
        }
        int pts = near.length / 2;
        for (int i = 0; i < GUARDS; i++) {
            Enemies.Drone d = enemies.addSoldier(near, 0);
            int k = (at + i % 2) % pts;           // двумя тройками у соседних точек маршрута
            d.x = near[k * 2] + (i / 2 - 1) * 1.1f;
            d.z = near[k * 2 + 1];
            d.routeIdx = (k + 1) % pts;
        }
    }

    private void record() {
        if (score > best) { best = bests[level.id] = score; newBest = true; }
    }

    private void nextWave() {
        wave++;
        enemies.startWave(wave);
        state = PLAYING;
        stateT = 0;
    }

    public int remaining() { return enemies.remaining(); }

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
            if (y < 0.25f || Math.abs(x) > level.half - 0.3f || Math.abs(z) > level.half - 0.3f || blocked(x, y, z, 0.25f)) break;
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
        float half = level.half; // стены арены изнутри
        if (dx > 1e-5f) best = Math.min(best, (half - ox) / dx);
        if (dx < -1e-5f) best = Math.min(best, (-half - ox) / dx);
        if (dz > 1e-5f) best = Math.min(best, (half - oz) / dz);
        if (dz < -1e-5f) best = Math.min(best, (-half - oz) / dz);
        for (int i = 0; i < boxes.size(); i++) {
            Box b = boxes.get(i);
            // Быстрый отсев: на острове сотни брусков, а луч обычно короткий.
            if ((dx >= 0 ? b.x1 < ox || b.x0 > ox + dx * best : b.x0 > ox || b.x1 < ox + dx * best)
                    || (dz >= 0 ? b.z1 < oz || b.z0 > oz + dz * best : b.z0 > oz || b.z1 < oz + dz * best)) continue;
            float t = rayAabb(ox, oy, oz, dx, dy, dz, b.x0, b.y0, b.z0, b.x1, b.h, b.z1);
            if (t >= 0 && t < best) best = t;
        }
        return Math.max(best, 0);
    }

    static float rayAabb(float ox, float oy, float oz, float dx, float dy, float dz,
                         float x0, float y0, float z0, float x1, float y1, float z1) {
        float tmin = -1e9f, tmax = 1e9f;
        for (int a = 0; a < 3; a++) { // без массивов: вызывается тысячи раз за кадр
            float o = a == 0 ? ox : a == 1 ? oy : oz, d = a == 0 ? dx : a == 1 ? dy : dz;
            float lo = a == 0 ? x0 : a == 1 ? y0 : z0, hi = a == 0 ? x1 : a == 1 ? y1 : z1;
            if (Math.abs(d) < 1e-7f) {
                if (o < lo || o > hi) return -1;
            } else {
                float t1 = (lo - o) / d, t2 = (hi - o) / d;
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
    float rayDrone(float ox, float oy, float oz, float dx, float dy, float dz, float max, Enemies.Drone[] hit) {
        return enemies.ray(ox, oy, oz, dx, dy, dz, max, hit);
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

        if (noteT > 0) noteT -= dt;
        if (state == MENU || state == OVER || state == WIN) {
            yaw += dt * 0.15f; // медленный облёт арены на заставке
            enemies.update(dt, false);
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
        if (fire && fireCooldown <= 0) {
            if (ammo == 0) { if (noteT <= 0) say("Патроны кончились, ищи ящики"); }
            else {
                firePlayer();
                if (ammo > 0) ammo--;
                fireCooldown = FIRE_DELAY;
            }
        }

        if (state == PLAYING) enemies.spawn(dt);
        enemies.update(dt, true);
        updateShots(dt);
        updatePickups(dt);
        if (level.id == Level.ISLAND && state != OVER) updateIsland(dt);
        if (state == WIN) return;

        if (state == PLAYING && enemies.waveDone()) {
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

    private final float[] pos = new float[2];

    /** Выталкивает игрока из стен и препятствий. */
    void resolvePlayer() {
        pos[0] = px; pos[1] = pz;
        level.clamp(pos, PLAYER_R);
        px = pos[0]; pz = pos[1];
        for (int i = 0; i < boxes.size(); i++) {
            Box b = boxes.get(i);
            if (b.y0 >= PLAYER_H) continue; // притолока или крыша над головой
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
        enemies.heardShot(px, pz); // солдаты рядом слышат выстрел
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

    private final Enemies.Drone[] hitBuf = new Enemies.Drone[1];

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
                        enemies.hit(hitBuf[0], s.dmg);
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

    void dropPickup(float x, float z) {
        Pickup p = new Pickup();
        p.x = x; p.z = z; p.t = 15f;
        p.ammo = ammo >= 0 && rnd.nextBoolean();
        pickups.add(p);
    }

    void damagePlayer(int dmg) {
        if (state != PLAYING && state != BETWEEN) return;
        if (armor > 0) { // броня забирает 60% урона, пока не кончится
            int a = Math.min(armor, Math.round(dmg * 0.6f));
            armor -= a;
            dmg -= a;
        }
        hp -= dmg;
        damageFlash = 1f;
        if (hp <= 0) {
            hp = 0;
            state = OVER;
            stateT = 0;
            burst(px, 1f, pz, 40, 1f, 0.6f, 0.2f, 8f);
            record();
        }
    }

    private void updatePickups(float dt) {
        for (int i = pickups.size() - 1; i >= 0; i--) {
            Pickup p = pickups.get(i);
            p.t -= dt;
            float dx = p.x - px, dz = p.z - pz;
            if (dx * dx + dz * dz < 1.3f * 1.3f && (p.ammo ? ammo < MAX_AMMO : hp < MAX_HP)) {
                if (p.ammo) { ammo = Math.min(MAX_AMMO, ammo + 12); say("+12 патронов"); }
                else hp = Math.min(MAX_HP, hp + 25);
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
        if (state == MENU || ((state == OVER || state == WIN) && stateT > 1f)) start();
    }

    public void toggleView() { thirdPerson = !thirdPerson; }

    static float clamp(float v, float a, float b) { return v < a ? a : (v > b ? b : v); }

    private static <T> void removeAt(ArrayList<T> list, int i) {
        int last = list.size() - 1;
        if (i != last) list.set(i, list.get(last));
        list.remove(last);
    }

    // Доступ для тестов.
    void clearSpawnsForTest() { enemies.clear(); }

}
