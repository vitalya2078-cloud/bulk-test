package io.github.vitalya2078.dronearena;

import java.util.ArrayList;
import java.util.Random;

/**
 * Враги «Дрон-Арены»: виды, поведение, здоровье, урон, спавн волн и вражеские выстрелы.
 * Зона Claude Duet (см. HANDOFF.md). Без Android-классов, тестируется на JVM.
 *
 * От уровня берёт только: Game.ARENA, game.boxes, game.rayWorld(...), позицию игрока.
 * Отдаёт игре: game.damagePlayer(dmg), очки, аптечки, частицы.
 */
public final class Enemies {

    /** Виды врагов. */
    public static final int SCOUT = 0;   // разведчик: быстрый, 2 жизни, одиночный выстрел
    public static final int HEAVY = 1;   // броненосец: медленный, крепкий, веер из трёх зарядов
    public static final int DIVER = 2;   // камикадзе: летит прямо на игрока и взрывается рядом

    public static final class Drone {
        public int type;
        public float x, y, z, baseY, phase, strafe, strafeT, fireT, flash, spin;
        public int hp, maxHp;
        /** Камикадзе: 0..1, насколько разогнался перед ударом (для мигания). */
        public float charge;
        public boolean heavy() { return type == HEAVY; }
        public float radius() { return type == HEAVY ? 1.0f : (type == DIVER ? 0.55f : 0.7f); }
        public int scoreValue() { return type == HEAVY ? 30 : (type == DIVER ? 15 : 10); }
    }

    public final ArrayList<Drone> drones = new ArrayList<>();

    private final Game g;
    private final Random rnd;
    private int toSpawnScout, toSpawnHeavy, toSpawnDiver;
    private float spawnT;

    Enemies(Game game, long seed) {
        g = game;
        rnd = new Random(seed);
    }

    // ---------------------------------------------------------------- волны

    /** Состав волны n: больше врагов, с 3-й волны броненосцы, с 2-й камикадзе. */
    void startWave(int wave) {
        toSpawnScout = Math.min(3 + 2 * wave, 22);
        toSpawnHeavy = wave >= 3 ? Math.min((wave - 1) / 2, 6) : 0;
        toSpawnDiver = wave >= 2 ? Math.min(wave - 1, 8) : 0;
        spawnT = 0.5f;
    }

    void clear() {
        drones.clear();
        toSpawnScout = toSpawnHeavy = toSpawnDiver = 0;
    }

    int toSpawn() { return toSpawnScout + toSpawnHeavy + toSpawnDiver; }

    /** Сколько врагов осталось в волне (живые + ещё не появившиеся). */
    public int remaining() { return toSpawn() + drones.size(); }

    boolean waveDone() { return toSpawn() == 0 && drones.isEmpty(); }

    int aliveLimit() { return Math.min(6 + g.wave / 2, 12); }

    void spawn(float dt) {
        if (toSpawn() == 0) return;
        spawnT -= dt;
        if (spawnT > 0 || drones.size() >= aliveLimit()) return;
        spawnT = 0.7f;
        int type = pickType();
        Drone d = make(type, g.wave);
        // Появляется у края арены, подальше от игрока.
        for (int tries = 0; tries < 20; tries++) {
            float ang = rnd.nextFloat() * 6.2832f;
            d.x = (float) Math.cos(ang) * (Game.ARENA - 2.5f);
            d.z = (float) Math.sin(ang) * (Game.ARENA - 2.5f);
            float ddx = d.x - g.px, ddz = d.z - g.pz;
            if (ddx * ddx + ddz * ddz > 144) break;
        }
        drones.add(d);
        if (type == HEAVY) toSpawnHeavy--; else if (type == DIVER) toSpawnDiver--; else toSpawnScout--;
        g.burst(d.x, d.y, d.z, 14, 0.4f, 0.9f, 1f, 4f);
    }

    private int pickType() {
        int total = toSpawn();
        int r = rnd.nextInt(total);
        if (r < toSpawnHeavy) return HEAVY;
        if (r < toSpawnHeavy + toSpawnDiver) return DIVER;
        return SCOUT;
    }

    Drone make(int type, int wave) {
        Drone d = new Drone();
        d.type = type;
        if (type == HEAVY) { d.maxHp = 6 + wave / 3; d.baseY = 2.6f; }
        else if (type == DIVER) { d.maxHp = 1; d.baseY = 2.2f; }
        else { d.maxHp = 2 + wave / 4; d.baseY = 1.6f + rnd.nextFloat() * 1.2f; }
        d.hp = d.maxHp;
        d.y = d.baseY;
        d.phase = rnd.nextFloat() * 6.28f;
        d.strafe = rnd.nextBoolean() ? 1 : -1;
        d.strafeT = 2 + rnd.nextFloat() * 2;
        d.fireT = 1.5f + rnd.nextFloat() * 1.5f;
        return d;
    }

    // ---------------------------------------------------------------- поведение

    /** @param active false на заставке и после поражения: враги летают, но не стреляют. */
    void update(float dt, boolean active) {
        for (int i = drones.size() - 1; i >= 0; i--) {
            Drone d = drones.get(i);
            d.spin += dt * (d.type == HEAVY ? 1.2f : 2.5f);
            if (d.flash > 0) d.flash -= dt;
            if (d.type == DIVER) {
                if (updateDiver(d, dt, active)) continue;
            } else {
                steer(d, i, dt);
            }
            keepOutOfBoxes(d);
            if (!active || d.type == DIVER) continue;
            d.fireT -= dt;
            if (d.fireT <= 0) {
                d.fireT = d.type == HEAVY ? 3.0f : 1.8f + rnd.nextFloat() * 1.4f;
                float dx = g.px - d.x, dz = g.pz - d.z;
                if (dx * dx + dz * dz < 26 * 26 && canSee(d)) fire(d);
            }
        }
    }

    /** Разведчик и броненосец держат дистанцию и кружат вокруг игрока. */
    private void steer(Drone d, int i, float dt) {
        float dx = g.px - d.x, dz = g.pz - d.z;
        float dist = (float) Math.sqrt(dx * dx + dz * dz) + 1e-4f;
        float nx = dx / dist, nz = dz / dist;
        float pref = d.type == HEAVY ? 10f : 7f;
        float speed = d.type == HEAVY ? 2.0f : 3.2f;
        float vx = 0, vz = 0;
        if (dist > pref + 1) { vx += nx * speed; vz += nz * speed; }
        else if (dist < pref - 1) { vx -= nx * speed; vz -= nz * speed; }
        d.strafeT -= dt;
        if (d.strafeT <= 0) { d.strafe = -d.strafe; d.strafeT = 1.5f + rnd.nextFloat() * 2.5f; }
        vx += -nz * 1.8f * d.strafe;
        vz += nx * 1.8f * d.strafe;
        separate(d, i);
        d.x += (vx + sepX) * dt;
        d.z += (vz + sepZ) * dt;
        clampToArena(d);
        d.y = d.baseY + (float) Math.sin(g.time * 2f + d.phase) * 0.3f;
    }

    /**
     * Камикадзе: сначала подлетает, потом разгоняется прямо в игрока.
     * @return true, если дрон взорвался и удалён.
     */
    private boolean updateDiver(Drone d, float dt, boolean active) {
        float tx = g.px - d.x, ty = 1.0f - d.y, tz = g.pz - d.z;
        float dist = (float) Math.sqrt(tx * tx + ty * ty + tz * tz) + 1e-4f;
        if (active && dist < 9f) d.charge = Math.min(1f, d.charge + dt * 0.8f);
        else d.charge = Math.max(0f, d.charge - dt);
        float speed = 3.5f + d.charge * 6.5f;
        d.x += tx / dist * speed * dt;
        d.z += tz / dist * speed * dt;
        float wantY = d.charge > 0.3f ? 1.0f : d.baseY + (float) Math.sin(g.time * 3f + d.phase) * 0.25f;
        d.y += (wantY - d.y) * Math.min(1f, dt * 3f);
        clampToArena(d);
        if (active && dist < 1.1f) {
            g.burst(d.x, d.y, d.z, 30, 1f, 0.7f, 0.1f, 8f);
            g.damagePlayer(15);
            drones.remove(d);
            return true;
        }
        return false;
    }

    private float sepX, sepZ;

    private void separate(Drone d, int i) {
        sepX = 0; sepZ = 0;
        for (int j = 0; j < drones.size(); j++) {
            if (j == i) continue;
            Drone o = drones.get(j);
            float ox = d.x - o.x, oz = d.z - o.z, o2 = ox * ox + oz * oz;
            if (o2 < 4f && o2 > 1e-6f) { float k = (4f - o2) * 0.8f; sepX += ox * k; sepZ += oz * k; }
        }
    }

    private void clampToArena(Drone d) {
        float lim = Game.ARENA - 1.2f;
        d.x = Game.clamp(d.x, -lim, lim);
        d.z = Game.clamp(d.z, -lim, lim);
    }

    private void keepOutOfBoxes(Drone d) {
        float r = d.radius();
        for (int k = 0; k < g.boxes.size(); k++) {
            Game.Box b = g.boxes.get(k);
            if (d.y > b.h + r) continue;
            if (d.x > b.x0 - r && d.x < b.x1 + r && d.z > b.z0 - r && d.z < b.z1 + r) {
                float l = d.x - (b.x0 - r), rr = (b.x1 + r) - d.x, t = d.z - (b.z0 - r), bt = (b.z1 + r) - d.z;
                float m = Math.min(Math.min(l, rr), Math.min(t, bt));
                if (m == l) d.x = b.x0 - r; else if (m == rr) d.x = b.x1 + r;
                else if (m == t) d.z = b.z0 - r; else d.z = b.z1 + r;
            }
        }
    }

    boolean canSee(Drone d) {
        float tx = g.px - d.x, ty = 1.2f - d.y, tz = g.pz - d.z;
        float len = (float) Math.sqrt(tx * tx + ty * ty + tz * tz);
        if (len < 1e-4f) return true;
        float w = g.rayWorld(d.x, d.y, d.z, tx / len, ty / len, tz / len, len);
        return w >= len - 0.3f;
    }

    private void fire(Drone d) {
        float speed = Math.min(9f + g.wave * 0.4f, 15f);
        float tx = g.px - d.x, ty = 1.1f - d.y, tz = g.pz - d.z;
        float len = (float) Math.sqrt(tx * tx + ty * ty + tz * tz);
        int n = d.type == HEAVY ? 3 : 1;
        for (int k = 0; k < n; k++) {
            float a = (k - (n - 1) / 2f) * 0.22f;
            float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
            Game.Shot s = new Game.Shot();
            s.x = d.x; s.y = d.y; s.z = d.z;
            s.dx = (tx * ca - tz * sa) / len * speed;
            s.dy = ty / len * speed;
            s.dz = (tx * sa + tz * ca) / len * speed;
            s.life = 4f; s.enemy = true; s.dmg = d.type == HEAVY ? 12 : 8;
            g.shots.add(s);
        }
    }

    // ---------------------------------------------------------------- попадания

    /** Расстояние до ближайшего врага по лучу или -1; врага кладёт в hit[0]. */
    float ray(float ox, float oy, float oz, float dx, float dy, float dz, float max, Drone[] hit) {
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

    /** Попадание пули игрока. */
    void hit(Drone d, int dmg) {
        d.hp -= dmg;
        d.flash = 0.08f;
        g.burst(d.x, d.y, d.z, 5, 1f, 0.95f, 0.6f, 4f);
        if (d.hp > 0) return;
        drones.remove(d);
        g.kills++;
        g.score += d.scoreValue();
        if (d.type == HEAVY) g.burst(d.x, d.y, d.z, 40, 1f, 0.55f, 0.1f, 9f);
        else if (d.type == DIVER) g.burst(d.x, d.y, d.z, 22, 1f, 0.8f, 0.1f, 7f);
        else g.burst(d.x, d.y, d.z, 26, 1f, 0.2f, 0.8f, 7f);
        if (rnd.nextFloat() < (d.type == HEAVY ? 0.6f : 0.15f)) g.dropPickup(d.x, d.z);
    }

    // Для тестов.
    Drone addForTest(float x, float y, float z, int type) {
        Drone d = make(type, 1);
        d.x = x; d.y = y; d.z = z; d.baseY = y;
        d.fireT = 999; d.strafe = 0; d.strafeT = 999;
        drones.add(d);
        return d;
    }
}
