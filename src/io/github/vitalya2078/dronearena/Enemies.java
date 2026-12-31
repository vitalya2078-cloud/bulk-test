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
    public static final int SOLDIER = 3; // солдат: ходит по маршруту, стреляет, только когда заметил игрока

    /** Состояния солдата. */
    public static final int PATROL = 0, SUSPICIOUS = 1, ALERT = 2, SEARCH = 3;

    /** Обзор солдата: дальность, половина угла конуса, ближе этого замечает даже спиной. */
    public static final float VIEW_RANGE = 22f, VIEW_HALF_ANGLE = 0.96f, VIEW_NEAR = 2.5f;
    /** Как далеко солдаты слышат выстрел игрока. */
    public static final float HEAR_RANGE = 14f;

    public static final class Drone {
        public int type;
        public float x, y, z, baseY, phase, strafe, strafeT, fireT, flash, spin;
        public int hp, maxHp;
        /** Камикадзе: 0..1, насколько разогнался перед ударом (для мигания). */
        public float charge;
        // Солдат: куда смотрит (как yaw игрока), состояние, насколько заметил игрока (0..1),
        // где видел его последний раз, маршрут (x0,z0,x1,z1,...), шаг анимации ходьбы.
        public float yaw, aware, lastX, lastZ, modeT, walk, reactT;
        public int mode, routeIdx, burst;
        /** Для модели: скорость шага сейчас (м/с) и сколько ещё держать позу выстрела (с). */
        public float speedNow, shotT;
        public float[] route;
        // Обход домов: путь, текущая точка, цель пути, время до пересчёта.
        float[] path;
        int pathI;
        float pathX, pathZ, pathT;
        public boolean heavy() { return type == HEAVY; }
        public boolean soldier() { return type == SOLDIER; }
        public float radius() { return type == HEAVY ? 1.0f : (type == DIVER ? 0.55f : (type == SOLDIER ? 0.75f : 0.7f)); }
        public int scoreValue() { return type == HEAVY ? 30 : (type == DIVER ? 15 : (type == SOLDIER ? 20 : 10)); }
    }

    public final ArrayList<Drone> drones = new ArrayList<>();
    /** Павшие солдаты для картинки: x, z, yaw, сколько секунд назад. Через FALLEN_LIFE исчезают. */
    public final ArrayList<float[]> fallen = new ArrayList<>();
    static final float FALLEN_LIFE = 6f;

    private final Game g;
    private final Random rnd;
    private int toSpawnScout, toSpawnHeavy, toSpawnDiver;
    private float spawnT;

    /**
     * Маршруты патруля: у каждого массива пары x,z, солдат обходит их по кругу.
     * Уровень может задать свои через setRoutes(); пока не задал — обход арены по двум кольцам.
     */
    private final ArrayList<float[]> routes = new ArrayList<>();

    public void setRoutes(java.util.List<float[]> r) {
        routes.clear();
        routes.addAll(r);
    }

    private void defaultRoutes() {
        float a = 18.5f, b = 10.5f;
        routes.add(new float[]{-a, -a, a, -a, a, a, -a, a});
        routes.add(new float[]{a, a, -a, a, -a, -a, a, -a});
        routes.add(new float[]{-b, -b, -b, b, b, b, b, -b});
        routes.add(new float[]{b, b, b, -b, -b, -b, -b, b});
    }

    Enemies(Game game, long seed) {
        g = game;
        rnd = new Random(seed);
        defaultRoutes();
    }

    // ---------------------------------------------------------------- волны

    /** Состав волны n: больше врагов, с 3-й волны броненосцы, с 2-й камикадзе. */
    void startWave(int wave) {
        if (g.level.id == Level.ISLAND) { // на острове только солдаты, сразу на маршрутах
            int soldiers = Math.min(4 + 2 * wave, 14);
            for (int i = 0; i < soldiers; i++) addSoldier(routes.get((i + wave - 1) % routes.size()), i);
            return;
        }
        toSpawnScout = Math.min(3 + 2 * wave, 22);
        toSpawnHeavy = wave >= 3 ? Math.min((wave - 1) / 2, 6) : 0;
        toSpawnDiver = wave >= 2 ? Math.min(wave - 1, 8) : 0;
        spawnT = 0.5f;
    }

    void clear() {
        drones.clear();
        fallen.clear();
        toSpawnScout = toSpawnHeavy = toSpawnDiver = 0;
    }

    int toSpawn() { return toSpawnScout + toSpawnHeavy + toSpawnDiver; }

    /** Сколько врагов осталось в волне (живые + ещё не появившиеся). */
    public int remaining() { return toSpawn() + drones.size(); }

    boolean waveDone() { return toSpawn() == 0 && drones.isEmpty(); }

    int aliveLimit() { return Math.min(6 + g.wave / 2, 12); }

    int flyingCount() {
        int n = 0;
        for (int i = 0; i < drones.size(); i++) if (drones.get(i).type != SOLDIER) n++;
        return n;
    }

    /** Поставить солдата на маршрут; start — с какой точки начать (берётся по кругу). */
    public Drone addSoldier(float[] route, int start) {
        Drone d = make(SOLDIER, g.wave);
        d.route = route;
        float away = g.level.id == Level.ISLAND ? 25 * 25 : 144;
        int pts = route.length / 2;
        d.routeIdx = (start * 2 + 1) % pts;
        // Не ставим солдата прямо возле игрока.
        for (int k = 0; k < pts; k++) {
            int i = (d.routeIdx + k) % pts;
            float dx = route[i * 2] - g.px, dz = route[i * 2 + 1] - g.pz;
            if (dx * dx + dz * dz > away) { d.routeIdx = i; break; }
        }
        d.x = route[d.routeIdx * 2];
        d.z = route[d.routeIdx * 2 + 1];
        d.routeIdx = (d.routeIdx + 1) % pts;
        d.yaw = (float) Math.atan2(-(route[d.routeIdx * 2] - d.x), -(route[d.routeIdx * 2 + 1] - d.z));
        drones.add(d);
        return d;
    }

    void spawn(float dt) {
        if (toSpawn() == 0) return;
        spawnT -= dt;
        if (spawnT > 0 || flyingCount() >= aliveLimit()) return;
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
        if (type == SOLDIER) { d.maxHp = 4 + wave / 4; d.baseY = 1.0f; }
        else if (type == HEAVY) { d.maxHp = 6 + wave / 3; d.baseY = 2.6f; }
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
        for (int i = fallen.size() - 1; i >= 0; i--) if ((fallen.get(i)[3] += dt) > FALLEN_LIFE) fallen.remove(i);
        for (int i = drones.size() - 1; i >= 0; i--) {
            Drone d = drones.get(i);
            d.spin += dt * (d.type == HEAVY ? 1.2f : 2.5f);
            if (d.flash > 0) d.flash -= dt;
            if (d.shotT > 0) d.shotT -= dt;
            if (d.type == SOLDIER) {
                updateSoldier(d, i, dt, active);
                keepOutOfBoxes(d);
                continue;
            }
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

    // ---------------------------------------------------------------- солдаты

    /**
     * Солдат не стреляет, пока не заметил игрока. Замечает, если игрок в конусе обзора и не за
     * препятствием; шкала aware растёт тем быстрее, чем ближе игрок. Слышит выстрелы рядом.
     */
    private void updateSoldier(Drone d, int i, float dt, boolean active) {
        boolean sees = active && seesPlayer(d);
        float dx = g.px - d.x, dz = g.pz - d.z;
        float dist = (float) Math.sqrt(dx * dx + dz * dz) + 1e-4f;
        if (sees) {
            d.lastX = g.px; d.lastZ = g.pz;
            float rate = dist < 6 ? 3f : (dist < 12 ? 1.4f : 0.7f);
            d.aware = Math.min(1f, d.aware + rate * dt);
            if (d.aware >= 1f && d.mode != ALERT) alert(d);
            else if (d.mode == PATROL && d.aware > 0.25f) setMode(d, SUSPICIOUS);
        } else if (d.mode != ALERT) {
            d.aware = Math.max(0f, d.aware - 0.25f * dt);
        }
        d.modeT += dt;
        float speed = 0;
        switch (d.mode) {
            case PATROL: {
                int pts = d.route.length / 2;
                float tx = d.route[d.routeIdx * 2], tz = d.route[d.routeIdx * 2 + 1];
                if (sq(tx - d.x, tz - d.z) < 0.36f) d.routeIdx = (d.routeIdx + 1) % pts;
                speed = moveTo(d, tx, tz, 1.6f, dt);
                break;
            }
            case SUSPICIOUS:
                // Остановился и смотрит туда, где что-то заметил или услышал.
                turnTo(d, d.lastX - d.x, d.lastZ - d.z, 2.5f, dt);
                if (!sees && d.modeT > 2.5f) setMode(d, SEARCH);
                break;
            case ALERT:
                if (sees) {
                    turnTo(d, dx, dz, 6f, dt);
                    // Держит дистанцию 6–12 и стреляет очередями.
                    if (dist > 12) speed = moveTo(d, g.px, g.pz, 2.8f, dt);
                    else if (dist < 6) speed = moveTo(d, d.x - dx, d.z - dz, 2.2f, dt);
                    d.modeT = 0;
                    if (active) shoot(d, dt);
                } else {
                    // Потерял из виду: бежит туда, где видел последний раз.
                    speed = moveTo(d, d.lastX, d.lastZ, 3.0f, dt);
                    d.burst = 0;
                    if (sq(d.lastX - d.x, d.lastZ - d.z) < 1f || d.modeT > 5f) setMode(d, SEARCH);
                }
                break;
            default: // SEARCH: осматривается на месте, потом возвращается к маршруту
                d.yaw += 1.4f * dt;
                if (d.modeT > 6f) { setMode(d, PATROL); d.aware = 0; }
                break;
        }
        separate(d, i);
        d.x += sepX * dt;
        d.z += sepZ * dt;
        clampToArena(d);
        d.y = d.baseY;
        d.walk += speed * dt * 3.2f;
        d.speedNow = speed;
    }

    /** Видит ли солдат игрока прямо сейчас: дальность, конус, препятствия. */
    boolean seesPlayer(Drone d) {
        if (g.state != Game.PLAYING && g.state != Game.BETWEEN) return false;
        float dx = g.px - d.x, dz = g.pz - d.z;
        float d2 = dx * dx + dz * dz;
        float range = d.mode == ALERT ? VIEW_RANGE * 1.4f : VIEW_RANGE;
        if (d2 > range * range) return false;
        float dist = (float) Math.sqrt(d2) + 1e-4f;
        if (dist > VIEW_NEAR && d.mode != ALERT) {
            float fx = (float) -Math.sin(d.yaw), fz = (float) -Math.cos(d.yaw);
            float cos = (fx * dx + fz * dz) / dist;
            if (cos < (float) Math.cos(VIEW_HALF_ANGLE)) return false;
        }
        // Луч от глаз солдата до груди игрока.
        float ex = d.x, ey = 1.6f, ez = d.z;
        float tx = g.px - ex, ty = 1.3f - ey, tz = g.pz - ez;
        float len = (float) Math.sqrt(tx * tx + ty * ty + tz * tz);
        float w = g.rayWorld(ex, ey, ez, tx / len, ty / len, tz / len, len);
        return w >= len - 0.3f;
    }

    /** Игрок выстрелил: солдаты рядом настораживаются и поворачиваются на звук. */
    public void heardShot(float x, float z) {
        for (int i = 0; i < drones.size(); i++) {
            Drone d = drones.get(i);
            if (d.type != SOLDIER || d.mode == ALERT) continue;
            if (sq(x - d.x, z - d.z) > HEAR_RANGE * HEAR_RANGE) continue;
            d.lastX = x; d.lastZ = z;
            d.aware = Math.max(d.aware, 0.4f);
            setMode(d, SUSPICIOUS);
        }
    }

    private void alert(Drone d) {
        setMode(d, ALERT);
        d.aware = 1f;
        d.reactT = 0.6f; // небольшая задержка перед первым выстрелом, чтобы было честно
        d.burst = 0;
        d.fireT = 0;
    }

    private static void setMode(Drone d, int m) { d.mode = m; d.modeT = 0; }

    private void shoot(Drone d, float dt) {
        if (d.reactT > 0) { d.reactT -= dt; return; }
        d.fireT -= dt;
        if (d.fireT > 0) return;
        if (d.burst <= 0) d.burst = 3;
        d.burst--;
        d.shotT = 0.5f;
        d.fireT = d.burst > 0 ? 0.12f : 1.4f + rnd.nextFloat() * 0.8f;
        float fx = (float) -Math.sin(d.yaw), fz = (float) -Math.cos(d.yaw);
        float sx = d.x + fx * 0.6f, sy = 1.35f, sz = d.z + fz * 0.6f;
        float tx = g.px - sx, ty = 1.1f - sy, tz = g.pz - sz;
        float len = (float) Math.sqrt(tx * tx + ty * ty + tz * tz) + 1e-4f;
        float spread = 0.05f;
        float a = (rnd.nextFloat() * 2 - 1) * spread;
        float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
        float speed = 24f;
        Game.Shot s = new Game.Shot();
        s.x = sx; s.y = sy; s.z = sz;
        s.dx = (tx * ca - tz * sa) / len * speed;
        s.dy = (ty / len + (rnd.nextFloat() * 2 - 1) * spread * 0.5f) * speed;
        s.dz = (tx * sa + tz * ca) / len * speed;
        s.life = 2f; s.enemy = true; s.dmg = 6;
        g.shots.add(s);
    }

    private float stepX, stepZ;

    /** Куда шагать, чтобы дойти до цели в обход домов: прямо или к дальней видимой точке пути. */
    private void around(Drone d, float tx, float tz, float dt) {
        Nav nav = g.level.nav;
        stepX = tx; stepZ = tz;
        d.pathT -= dt;
        if (d.path == null && d.pathT <= 0 && nav.clear(d.x, d.z, tx, tz)) return;
        if (d.pathT <= 0 || sq(tx - d.pathX, tz - d.pathZ) > 4f) {
            d.path = nav.path(d.x, d.z, tx, tz);
            d.pathI = 0; d.pathX = tx; d.pathZ = tz;
            d.pathT = 1.5f + rnd.nextFloat(); // вразнобой, чтобы не считать всех в одном кадре
        }
        if (d.path == null) return;
        int last = d.path.length / 2 - 1;
        while (d.pathI < last && sq(d.path[d.pathI * 2] - d.x, d.path[d.pathI * 2 + 1] - d.z) < 0.16f) d.pathI++;
        for (int k = 0; k < 6 && d.pathI < last
                && nav.clear(d.x, d.z, d.path[d.pathI * 2 + 2], d.path[d.pathI * 2 + 3]); k++) d.pathI++;
        if (d.pathI >= last) { d.path = null; d.pathT = 0; return; }
        stepX = d.path[d.pathI * 2]; stepZ = d.path[d.pathI * 2 + 1];
    }

    /** Шаг к точке с поворотом лицом по ходу; возвращает фактическую скорость. */
    private float moveTo(Drone d, float tx, float tz, float speed, float dt) {
        if (g.level.nav != null) {
            around(d, tx, tz, dt);
            tx = stepX; tz = stepZ;
        }
        float dx = tx - d.x, dz = tz - d.z;
        float dist = (float) Math.sqrt(dx * dx + dz * dz);
        if (dist < 0.05f) return 0;
        if (d.mode != ALERT || !seesPlayer(d)) turnTo(d, dx, dz, 5f, dt);
        float step = Math.min(dist, speed * dt);
        d.x += dx / dist * step;
        d.z += dz / dist * step;
        return step / dt;
    }

    private static void turnTo(Drone d, float dx, float dz, float rate, float dt) {
        if (dx * dx + dz * dz < 1e-6f) return;
        float want = (float) Math.atan2(-dx, -dz);
        float diff = want - d.yaw;
        while (diff > Math.PI) diff -= 2 * Math.PI;
        while (diff < -Math.PI) diff += 2 * Math.PI;
        float max = rate * dt;
        d.yaw += Math.max(-max, Math.min(max, diff));
    }

    private static float sq(float x, float z) { return x * x + z * z; }

    private float sepX, sepZ;

    private void separate(Drone d, int i) {
        sepX = 0; sepZ = 0;
        for (int j = 0; j < drones.size(); j++) {
            if (j == i) continue;
            Drone o = drones.get(j);
            float ox = d.x - o.x, oz = d.z - o.z, o2 = ox * ox + oz * oz;
            if (d.type == SOLDIER && g.level.nav != null) { // держатся ближе и обходят встречного сбоку
                if (o2 < 1.7f && o2 > 1e-6f) {
                    float k = (1.7f - o2) * 1.1f;
                    sepX += (ox - oz) * k; sepZ += (oz + ox) * k;
                }
                continue;
            }
            if (o2 < 4f && o2 > 1e-6f) { float k = (4f - o2) * 0.8f; sepX += ox * k; sepZ += oz * k; }
        }
    }

    private final float[] pos = new float[2];

    private void clampToArena(Drone d) {
        pos[0] = d.x; pos[1] = d.z;
        g.level.clamp(pos, 1.2f);
        d.x = pos[0]; d.z = pos[1];
    }

    private void keepOutOfBoxes(Drone d) {
        float r = d.type == SOLDIER ? 0.45f : d.radius(); // солдат проходит в двери
        for (int k = 0; k < g.boxes.size(); k++) {
            Game.Box b = g.boxes.get(k);
            if (d.y > b.h + r || b.y0 > d.y + 0.85f) continue;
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
        if (d.type == SOLDIER && d.mode != ALERT) {
            // Ранили — значит знает, где игрок.
            d.lastX = g.px; d.lastZ = g.pz;
            alert(d);
        }
        g.burst(d.x, d.y, d.z, 5, 1f, 0.95f, 0.6f, 4f);
        if (d.hp > 0) return;
        drones.remove(d);
        if (d.type == SOLDIER) fallen.add(new float[]{d.x, d.z, d.yaw, 0f});
        g.kills++;
        g.score += d.scoreValue();
        if (d.type == HEAVY) g.burst(d.x, d.y, d.z, 40, 1f, 0.55f, 0.1f, 9f);
        else if (d.type == DIVER) g.burst(d.x, d.y, d.z, 22, 1f, 0.8f, 0.1f, 7f);
        else if (d.type == SOLDIER) g.burst(d.x, d.y, d.z, 24, 0.9f, 0.15f, 0.1f, 6f);
        else g.burst(d.x, d.y, d.z, 26, 1f, 0.2f, 0.8f, 7f);
        if (rnd.nextFloat() < (d.type == HEAVY ? 0.6f : (d.type == SOLDIER ? 0.3f : 0.15f))) g.dropPickup(d.x, d.z);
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
