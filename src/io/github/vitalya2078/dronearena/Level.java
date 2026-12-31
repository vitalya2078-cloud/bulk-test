package io.github.vitalya2078.dronearena;

import java.util.ArrayList;
import java.util.Random;

/**
 * Карта: препятствия, украшения, маршруты патруля, границы и цвета. Без Android.
 * boxes — всё, что останавливает людей и пули; deco и props только рисуются (Scene).
 */
public final class Level {
    public static final int ARENA = 0, ISLAND = 1;

    /** Украшение. Размеры a, b, c зависят от вида, см. Scene.prop(). */
    static final class Prop {
        static final int PINE = 0, OAK = 1, BUSH = 2, ROCK = 3, LAMP = 4, CAR = 5, BARREL = 6, LIGHTHOUSE = 7,
                TANK = 8, GABLE = 9, GRASS = 10, BOAT = 11;
        final int type;
        final float x, z, size, rot;
        float a, b, c, r, g, bl;
        Prop(int type, float x, float z, float size, float rot) { this.type = type; this.x = x; this.z = z; this.size = size; this.rot = rot; }
    }

    /** Свет, туман и небо. */
    static final class Look {
        float[] ambLow, ambHigh, sun, fog, skyTop, skyMid, skyLow;
        float fogDensity, planet, shadow;
    }

    public final int id;
    public final ArrayList<Game.Box> boxes = new ArrayList<>();
    final ArrayList<Game.Box> deco = new ArrayList<>();
    final ArrayList<Prop> props = new ArrayList<>();
    /** Маршруты патруля: пары x,z по кругу, отрезки не проходят сквозь препятствия (проверяет IslandTest). */
    public final ArrayList<float[]> routes = new ArrayList<>();
    /** Где могут стоять ящики с припасами и куда может прийти эвакуация: x, z. */
    final ArrayList<float[]> loot = new ArrayList<>(), evac = new ArrayList<>();
    /** Дома для мини-карты и тестов: x0, z0, x1, z1. */
    final ArrayList<float[]> houses = new ArrayList<>();
    /** Половина стороны квадрата, за который не вылетают пули и камера. */
    public float half;
    float startX, startZ, menuX, menuZ;
    final Look look = new Look();
    /** Обход препятствий для солдат; на арене не нужен (null). */
    Nav nav;

    /** Причал уходит на юг: полуширина и дальний край. */
    static final float PIER_W = 1.7f, PIER_END = 90f;
    /** Ближе к кромке берега игрок не подходит. */
    static final float SHORE = 4f;

    private Level(int id) { this.id = id; }

    static Level create(int id) { return id == ISLAND ? island() : arena(); }

    // ------------------------------------------------------------ границы

    /** Расстояние от центра острова до воды в направлении ang (от +X к +Z). */
    static float shore(double ang) {
        return (float) (72 + 7 * Math.sin(2 * ang + 0.6) + 5 * Math.sin(3 * ang + 2) + 3 * Math.sin(5 * ang));
    }

    /** Сколько метров от точки до берега (меньше нуля — море). */
    static float inland(float x, float z) {
        return shore(Math.atan2(z, x)) - (float) Math.sqrt(x * x + z * z);
    }

    /** Возвращает точку p = {x, z} на карту; pad — радиус того, кто идёт. */
    void clamp(float[] p, float pad) {
        if (id == ARENA) {
            float lim = half - pad;
            p[0] = Game.clamp(p[0], -lim, lim);
            p[1] = Game.clamp(p[1], -lim, lim);
            return;
        }
        float d = inland(p[0], p[1]);
        if (d >= SHORE) return;
        if (p[1] > 0 && Math.abs(p[0]) < PIER_W + 0.6f) { // на причале
            p[0] = Game.clamp(p[0], -PIER_W, PIER_W);
            p[1] = Math.min(p[1], PIER_END - 0.6f);
            return;
        }
        float r = (float) Math.sqrt(p[0] * p[0] + p[1] * p[1]), k = (r + d - SHORE) / r;
        p[0] *= k; p[1] *= k;
    }

    // ------------------------------------------------------------ арена

    private static Level arena() {
        Level l = new Level(ARENA);
        l.half = Game.ARENA;
        l.startZ = l.menuZ = 6;
        Look k = l.look;
        k.ambLow = new float[]{0.30f, 0.24f, 0.34f}; k.ambHigh = new float[]{0.42f, 0.48f, 0.66f};
        k.sun = new float[]{0.95f, 0.76f, 0.55f};
        k.fog = new float[]{0.62f, 0.36f, 0.42f}; k.fogDensity = 0.0085f;
        k.skyLow = new float[]{0.86f, 0.46f, 0.38f}; k.skyMid = new float[]{0.42f, 0.24f, 0.46f}; k.skyTop = new float[]{0.08f, 0.09f, 0.24f};
        k.planet = 1; k.shadow = 0.5f;
        // Четыре высокие колонны и укрытия-ящики. Расстановка симметричная,
        // чтобы на арене всегда было где спрятаться.
        float c = 8f;
        l.boxes.add(new Game.Box(-c, -c, 2f, 2f, 5f, 0));
        l.boxes.add(new Game.Box(c, -c, 2f, 2f, 5f, 0));
        l.boxes.add(new Game.Box(-c, c, 2f, 2f, 5f, 0));
        l.boxes.add(new Game.Box(c, c, 2f, 2f, 5f, 0));
        l.boxes.add(new Game.Box(0, -13, 4f, 1.2f, 1.3f, 1));
        l.boxes.add(new Game.Box(0, 13, 4f, 1.2f, 1.3f, 1));
        l.boxes.add(new Game.Box(-13, 0, 1.2f, 4f, 1.3f, 1));
        l.boxes.add(new Game.Box(13, 0, 1.2f, 4f, 1.3f, 1));
        l.boxes.add(new Game.Box(-4, 4, 1.6f, 1.6f, 1.6f, 1));
        l.boxes.add(new Game.Box(4, -4, 1.6f, 1.6f, 1.6f, 1));
        l.boxes.add(new Game.Box(16, 16, 2.5f, 2.5f, 2.2f, 1));
        l.boxes.add(new Game.Box(-16, -16, 2.5f, 2.5f, 2.2f, 1));
        return l;
    }

    // ------------------------------------------------------------ остров

    private static final int NORTH = 0, SOUTH = 1, WEST = 2, EAST = 3;
    private static final int RUIN = 0, GABLE = 1, FLAT = 2;
    private static final float WALL = 0.25f, DOOR = 1.4f, DOOR_H = 2.15f, WIN = 1.3f, WIN_LOW = 1.0f, WIN_HIGH = 2.05f;
    private static final float[][] PAINT = {{0.84f, 0.77f, 0.63f}, {0.50f, 0.68f, 0.61f}, {0.47f, 0.61f, 0.73f},
            {0.70f, 0.42f, 0.33f}, {0.84f, 0.83f, 0.78f}, {0.85f, 0.65f, 0.36f}};
    private static final float[][] TILES = {{0.62f, 0.29f, 0.21f}, {0.33f, 0.38f, 0.46f}, {0.29f, 0.44f, 0.37f}};

    private Random rnd;

    private static Level island() {
        Level l = new Level(ISLAND);
        l.rnd = new Random(20);
        l.half = 110;
        l.startX = 0; l.startZ = 84;
        l.menuX = 0; l.menuZ = 24;
        Look k = l.look;
        k.ambLow = new float[]{0.36f, 0.34f, 0.32f}; k.ambHigh = new float[]{0.46f, 0.54f, 0.66f};
        k.sun = new float[]{0.74f, 0.66f, 0.50f};
        k.fog = new float[]{0.74f, 0.84f, 0.88f}; k.fogDensity = 0.0042f;
        k.skyLow = new float[]{0.80f, 0.88f, 0.90f}; k.skyMid = new float[]{0.50f, 0.73f, 0.90f}; k.skyTop = new float[]{0.16f, 0.40f, 0.72f};
        k.planet = 0; k.shadow = 0.42f;

        l.streets();
        // Дома вдоль главной улицы (z = 0) и на задних дворах.
        l.house(-34, -14, 10, 9, SOUTH, 0, GABLE);
        l.house(-16, -14, 10, 9, SOUTH, 3, RUIN);
        l.house(17, -14, 12, 9, SOUTH, 4, FLAT);
        l.house(34, -14, 10, 9, SOUTH, 2, GABLE);
        l.house(-33, 14, 10, 9, NORTH, 5, GABLE);
        l.house(-16, 14, 10, 9, NORTH, 1, FLAT);
        l.house(17, 14, 10, 9, NORTH, 3, GABLE);
        l.house(34, 14, 10, 9, NORTH, 4, RUIN);
        l.house(-24, -33, 10, 8, SOUTH, 1, GABLE);
        l.house(20, -33, 10, 8, SOUTH, 5, RUIN);
        l.house(-24, 33, 11, 8, NORTH, 2, GABLE);
        l.house(24, 33, 10, 8, NORTH, 0, GABLE);
        l.landmarks();
        l.patrols();
        l.supplies();
        l.nature();
        l.nav = new Nav(l);
        return l;
    }

    private Game.Box solid(float x0, float y0, float z0, float x1, float y1, float z1, float[] c, int pattern) {
        Game.Box b = new Game.Box(x0, y0, z0, x1, y1, z1, c, pattern);
        boxes.add(b);
        return b;
    }

    private void flat(float x0, float z0, float x1, float z1, float y, float[] c) {
        deco.add(new Game.Box(x0, y - 0.3f, z0, x1, y, z1, c, 4));
    }

    private void hidden(float cx, float cz, float sx, float sz, float h) { boxes.add(new Game.Box(cx, cz, sx, sz, h, 3)); }

    private Prop prop(int type, float x, float z, float size, float rot) {
        Prop p = new Prop(type, x, z, size, rot);
        props.add(p);
        return p;
    }

    private void streets() {
        float[] asphalt = {0.40f, 0.41f, 0.43f}, dirt = {0.66f, 0.56f, 0.41f}, mark = {0.82f, 0.80f, 0.70f};
        flat(-48, -3.5f, 48, 3.5f, 0.012f, asphalt);
        flat(-3, -43, 3, -3.5f, 0.012f, dirt);
        flat(-3, 3.5f, 3, 68, 0.012f, dirt);
        for (int i = -7; i <= 7; i++) flat(i * 6.4f - 1.1f, -0.1f, i * 6.4f + 1.1f, 0.1f, 0.022f, mark);
        for (int i = 0; i < 6; i++) {
            float x = -40 + i * 16, z = i % 2 == 0 ? 4.7f : -4.7f;
            hidden(x, z, 0.3f, 0.3f, 4.6f);
            prop(Prop.LAMP, x, z, 1, i % 2 == 0 ? 0 : 3.1416f);
        }
        car(-25, 2.3f, 0, new float[]{0.30f, 0.52f, 0.60f});
        car(11, -2.2f, 0, new float[]{0.80f, 0.44f, 0.24f});
        car(29.5f, 2.2f, 0, new float[]{0.72f, 0.70f, 0.62f});
        car(-6.2f, 30, 1, new float[]{0.55f, 0.24f, 0.22f});
        // Баррикады и ящики — укрытия на улицах.
        float[][] c = {{-9, 1.9f, 1.4f}, {6.5f, 2.3f, 1.3f}, {21, -2.4f, 1.3f}, {-36, -2.3f, 1.4f}, {39, -1.9f, 1.4f},
                {-2.0f, 41, 1.3f}, {2.0f, 55, 1.4f}, {1.9f, -24, 1.3f}, {7.2f, 19, 1.3f}, {-5.2f, -27, 1.3f}};
        for (float[] q : c) boxes.add(new Game.Box(q[0], q[1], q[2], q[2], q[2] * 0.9f, 1));
        for (int i = 0; i < 9; i++) {
            float[][] at = {{-10.4f, 2.4f}, {7.7f, 2.9f}, {23, -9}, {-28, 9}, {3.2f, 56.5f}, {-39.6f, -9.2f}, {39.8f, 9}, {-18, -27.5f}, {13.8f, -28}};
            hidden(at[i][0], at[i][1], 0.62f, 0.62f, 0.95f);
            Prop b = prop(Prop.BARREL, at[i][0], at[i][1], 1, i);
            b.r = i % 2 == 0 ? 0.72f : 0.26f; b.g = i % 2 == 0 ? 0.34f : 0.46f; b.bl = i % 2 == 0 ? 0.20f : 0.50f;
        }
    }

    /** Брошенный пикап; along = 0 вдоль X, 1 вдоль Z. */
    private void car(float x, float z, int along, float[] c) {
        float l = 4.2f, w = 1.8f;
        boxes.add(along == 0 ? new Game.Box(x, z, l, w, 0.95f, 3) : new Game.Box(x, z, w, l, 0.95f, 3));
        float cx = along == 0 ? x - 0.35f : x, cz = along == 0 ? z : z - 0.35f;
        boxes.add(along == 0 ? new Game.Box(cx, cz, 1.6f, 1.6f, 1.6f, 3) : new Game.Box(cx, cz, 1.6f, 1.6f, 1.6f, 3));
        Prop p = prop(Prop.CAR, x, z, 1, along == 0 ? 0 : -1.5707964f);
        p.r = c[0]; p.g = c[1]; p.bl = c[2];
    }

    // ------------------------------------------------------------ дома

    private void house(float cx, float cz, float w, float d, int door, int paint, int roof) {
        float x0 = cx - w / 2, x1 = cx + w / 2, z0 = cz - d / 2, z1 = cz + d / 2, h = roof == FLAT ? 3.1f : 2.9f;
        houses.add(new float[]{x0, z0, x1, z1});
        float[] c = PAINT[paint];
        int pat = paint == 3 || paint == 4 ? 4 : 6; // штукатурка или доски
        flat(x0, z0, x1, z1, 0.03f, new float[]{0.52f, 0.40f, 0.29f});
        int back = door == NORTH ? SOUTH : NORTH;
        wall(true, z0, x0, x1, h, door == NORTH, back == NORTH, c, pat, roof == RUIN);
        wall(true, z1 - WALL, x0, x1, h, door == SOUTH, back == SOUTH, c, pat, roof == RUIN);
        wall(false, x0, z0 + WALL, z1 - WALL, h, false, false, c, pat, roof == RUIN);
        wall(false, x1 - WALL, z0 + WALL, z1 - WALL, h, false, false, c, pat, roof == RUIN);
        // Мебель по углам, чтобы не загораживать входы.
        float[] wood = {0.45f, 0.31f, 0.20f}, cloth = {0.42f, 0.48f, 0.56f};
        float ix0 = x0 + WALL, ix1 = x1 - WALL, iz0 = z0 + WALL, iz1 = z1 - WALL;
        solid(ix0 + 0.05f, 0, iz0 + 0.05f, ix0 + 0.55f, 1.9f, iz0 + 1.75f, wood, 6);
        solid(ix1 - 1.1f, 0, iz1 - 2.1f, ix1 - 0.1f, 0.5f, iz1 - 0.1f, cloth, 4);
        solid(ix1 - 1.5f, 0.68f, iz0 + 0.3f, ix1 - 0.3f, 0.78f, iz0 + 1.2f, wood, 4);
        solid(ix1 - 1.4f, 0, iz0 + 0.65f, ix1 - 0.4f, 0.68f, iz0 + 0.85f, wood, 4);
        if (roof == RUIN) { // обломки стен внутри
            solid(ix0 + 0.4f, 0, iz1 - 1.5f, ix0 + 1.5f, 0.45f, iz1 - 0.5f, c, 4);
            solid(ix0 + 0.7f, 0.45f, iz1 - 1.2f, ix0 + 1.3f, 0.75f, iz1 - 0.7f, c, 4);
            return;
        }
        float o = roof == FLAT ? 0.15f : 0.4f;
        float[] ceil = {0.70f, 0.66f, 0.58f};
        solid(x0 - o, h, z0 - o, x1 + o, h + 0.18f, z1 + o, ceil, 4);
        if (roof == FLAT) { // парапет
            float y = h + 0.18f, t = 0.2f;
            solid(x0 - o, y, z0 - o, x1 + o, y + 0.45f, z0 - o + t, c, 4);
            solid(x0 - o, y, z1 + o - t, x1 + o, y + 0.45f, z1 + o, c, 4);
            solid(x0 - o, y, z0 - o + t, x0 - o + t, y + 0.45f, z1 + o - t, c, 4);
            solid(x1 + o - t, y, z0 - o + t, x1 + o, y + 0.45f, z1 + o - t, c, 4);
        } else {
            Prop p = prop(Prop.GABLE, cx, cz, h + 0.18f, 0);
            p.a = w + o * 2 + 0.1f; p.b = 2.3f; p.c = d + o * 2 + 0.1f;
            float[] t = TILES[houses.size() % TILES.length];
            p.r = t[0]; p.g = t[1]; p.bl = t[2];
            solid(cx + w * 0.25f, h + 0.18f, cz - 0.4f, cx + w * 0.25f + 0.7f, h + 3.1f, cz + 0.3f, PAINT[3], 4);
        }
    }

    /**
     * Стена с проёмами. along = true — вдоль X (at — её ближняя грань по Z), иначе вдоль Z.
     * Дверь в средней ячейке, в остальных окна; у руин верх обвалился неровно.
     */
    private void wall(boolean along, float at, float from, float to, float h, boolean front, boolean back,
                      float[] c, int pat, boolean ruin) {
        float len = to - from;
        int n = Math.max(2, (int) (len / 2.9f));
        int doorAt = front ? n / 2 : back ? (n - 1) / 2 : -1;
        float cell = len / n, prev = from;
        for (int i = 0; i <= n; i++) {
            boolean door = i == doorAt;
            float half = i == n ? 0 : (door ? DOOR : WIN) / 2, mid = from + (i + 0.5f) * cell;
            float a = i == n ? to : mid - half, b = mid + half;
            part(along, at, prev, a, 0, ruin ? 1.3f + rnd.nextFloat() * 1.5f : h, c, pat);
            if (i == n) break;
            if (!door) part(along, at, a, b, 0, WIN_LOW, c, pat);
            if (!ruin) {
                part(along, at, a, b, door ? DOOR_H : WIN_HIGH, h, c, pat);
                float[] trim = {0.93f, 0.91f, 0.85f};
                if (!door) {
                    frame(along, at, a - 0.06f, b + 0.06f, WIN_LOW - 0.08f, WIN_LOW, trim);
                    frame(along, at, a - 0.06f, b + 0.06f, WIN_HIGH, WIN_HIGH + 0.08f, trim);
                    if (rnd.nextFloat() < 0.3f) { // заколочено досками
                        float[] plank = {0.55f, 0.41f, 0.27f};
                        part(along, at, a, b, 1.15f, 1.36f, plank, 4);
                        part(along, at, a, b, 1.62f, 1.83f, plank, 4);
                    }
                } else frame(along, at, a - 0.1f, b + 0.1f, DOOR_H, DOOR_H + 0.12f, trim);
            }
            prev = b;
        }
    }

    private void part(boolean along, float at, float a, float b, float y0, float y1, float[] c, int pat) {
        if (along) solid(a, y0, at, b, y1, at + WALL, c, pat); else solid(at, y0, a, at + WALL, y1, b, c, pat);
    }

    private void frame(boolean along, float at, float a, float b, float y0, float y1, float[] c) {
        float e = 0.05f;
        deco.add(along ? new Game.Box(a, y0, at - e, b, y1, at + WALL + e, c, 0) : new Game.Box(at - e, y0, a, at + WALL + e, y1, b, c, 0));
    }

    // ------------------------------------------------------------ ориентиры, маршруты, лес

    private void landmarks() {
        hidden(45, 36, 4.2f, 4.2f, 17);
        prop(Prop.LIGHTHOUSE, 45, 36, 1, 0);
        // Водонапорная башня: четыре опоры и бак наверху.
        float[] steel = {0.42f, 0.44f, 0.47f};
        for (int i = 0; i < 4; i++) {
            float x = 3 + ((i & 1) == 0 ? -1.9f : 1.9f), z = -47 + ((i & 2) == 0 ? -1.9f : 1.9f);
            solid(x - 0.15f, 0, z - 0.15f, x + 0.15f, 8, z + 0.15f, steel, 0);
        }
        for (int k = 0; k < 2; k++) {
            float y = 3 + k * 3;
            solid(1.2f, y, -49, 4.8f, y + 0.14f, -48.8f, steel, 0); solid(1.2f, y, -45.2f, 4.8f, y + 0.14f, -45, steel, 0);
            solid(1, y, -48.8f, 1.2f, y + 0.14f, -45.2f, steel, 0); solid(4.8f, y, -48.8f, 5, y + 0.14f, -45.2f, steel, 0);
        }
        solid(0.6f, 8, -49.4f, 5.4f, 8.2f, -44.6f, steel, 0);
        Game.Box tank = new Game.Box(3, -47, 3.6f, 3.6f, 11.4f, 3);
        boxes.add(new Game.Box(tank.x0, 8.2f, tank.z0, tank.x1, 11.4f, tank.z1));
        prop(Prop.TANK, 3, -47, 1, 0);
        // Причал: настил, сваи и лодка. Перила невидимые: сойти с причала не даёт clamp().
        float[] wood = {0.58f, 0.45f, 0.32f};
        for (int i = 0; i < 30; i++) {
            float z = 64 + i * (PIER_END - 64) / 30, s = (PIER_END - 64) / 30;
            float k = 0.88f + rnd.nextFloat() * 0.2f;
            deco.add(new Game.Box(-2.1f, -0.1f, z + 0.03f, 2.1f, 0.04f, z + s - 0.03f, new float[]{wood[0] * k, wood[1] * k, wood[2] * k}, 4));
        }
        for (int i = 0; i < 6; i++) for (int s = -1; s <= 1; s += 2) {
            float z = 70 + i * 3.9f;
            solid(s * 2.15f - 0.13f, -2, z - 0.13f, s * 2.15f + 0.13f, 0.9f, z + 0.13f, new float[]{0.40f, 0.30f, 0.21f}, 4);
        }
        prop(Prop.BOAT, 4.6f, 82, 1, 0.12f);
        prop(Prop.BOAT, -12, 78, 0.8f, 1.9f);
    }

    private void patrols() {
        routes.add(new float[]{-43, -1, -30, -0.6f, 0, 0, 25, -0.4f, 43, 1.2f, 25, 0, 0, 0.4f, -30, -0.2f});
        routes.add(new float[]{0, -40, 0.2f, -10, 0.2f, 25, 0.3f, 60, 0, 25, -0.2f, -10});
        routes.add(new float[]{-43, -23, -8, -23, -8, -6, -43, -6});
        routes.add(new float[]{43, 23, 8.6f, 23, 8.6f, 6, 43, 6});
        routes.add(new float[]{-8.6f, 6, -8.6f, 23, -43, 23, -43, 6});
        routes.add(new float[]{8.6f, -6, 43, -6, 43, -23, 8.6f, -23});
        routes.add(new float[]{34, 25, 50, 28, 50, 42, 34, 42});
        routes.add(new float[]{-4, -41, 10, -41, 10, -52, -4, -52});
    }

    private void supplies() {
        // По ящику в каждом доме (в стороне от дверей) и несколько снаружи.
        for (int i = 0; i < houses.size(); i++) {
            float[] h = houses.get(i);
            loot.add(new float[]{(h[0] + h[2]) / 2 + (i % 2 == 0 ? -1.9f : 1.7f), (h[1] + h[3]) / 2 + 0.2f});
        }
        float[][] out = {{-46, 5.5f}, {47, -5.5f}, {6.5f, -44}, {-5.5f, 47}, {41, 40}, {5.5f, 40}, {-46, -27}, {29, -40}, {-50, 27}, {-5.5f, -36}};
        for (float[] p : out) loot.add(p);
        float[][] to = {{0, 85}, {-58, 0}, {62, 1}, {-14, -50}, {40, 47}};
        for (float[] p : to) evac.add(p);
    }

    private boolean free(float x, float z, float pad) {
        if (inland(x, z) < 9) return false;
        if (Math.abs(z) < 4.5f + pad && Math.abs(x) < 50) return false;
        if (Math.abs(x) < 4 + pad && z > -44) return false;
        for (int i = 0; i < boxes.size(); i++) {
            Game.Box b = boxes.get(i);
            if (x > b.x0 - pad && x < b.x1 + pad && z > b.z0 - pad && z < b.z1 + pad) return false;
        }
        for (float[] p : loot) if (Math.hypot(x - p[0], z - p[1]) < pad + 1) return false;
        for (float[] p : evac) if (Math.hypot(x - p[0], z - p[1]) < pad + 3.2) return false;
        for (float[] h : houses) if (x > h[0] - pad && x < h[2] + pad && z > h[1] - pad && z < h[3] + pad) return false;
        for (float[] r : routes) for (int i = 0; i < r.length; i += 2) {
            int j = (i + 2) % r.length;
            float dx = r[j] - r[i], dz = r[j + 1] - r[i + 1];
            float t = Game.clamp(((x - r[i]) * dx + (z - r[i + 1]) * dz) / (dx * dx + dz * dz), 0, 1);
            float ex = x - r[i] - dx * t, ez = z - r[i + 1] - dz * t;
            if (ex * ex + ez * ez < (pad + 0.6f) * (pad + 0.6f)) return false;
        }
        return true;
    }

    private void nature() {
        for (int pass = 0; pass < 3; pass++) {
            int want = pass == 0 ? 105 : pass == 1 ? 26 : 330;
            for (int tries = 0; tries < 6000 && want > 0; tries++) {
                double a = rnd.nextFloat() * 6.2831853;
                float r = (float) Math.sqrt(rnd.nextFloat()) * 80, x = (float) Math.cos(a) * r, z = (float) Math.sin(a) * r;
                if (!free(x, z, pass == 2 ? 0.3f : 1.3f)) continue;
                float s = 0.8f + rnd.nextFloat() * 0.5f, rot = rnd.nextFloat() * 6.28f;
                want--;
                if (pass == 0) {
                    int kind = rnd.nextFloat() < 0.25f ? Prop.BUSH : rnd.nextFloat() < 0.6f ? Prop.PINE : Prop.OAK;
                    if (kind == Prop.BUSH) hidden(x, z, 1.1f * s, 1.1f * s, 0.9f * s); else hidden(x, z, 0.5f, 0.5f, 5);
                    prop(kind, x, z, s, rot);
                } else if (pass == 1) {
                    hidden(x, z, 1.7f * s, 1.7f * s, 1.25f * s);
                    prop(Prop.ROCK, x, z, s, rot);
                } else prop(Prop.GRASS, x, z, s, rot);
            }
        }
    }
}
