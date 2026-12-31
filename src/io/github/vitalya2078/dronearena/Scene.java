package io.github.vitalya2078.dronearena;

import java.util.Random;

/** Превращает состояние игры в треугольники и матрицу камеры. Без Android. */
final class Scene {
    final Mesh world = new Mesh();      // неподвижное: строится один раз
    final Mesh actors = new Mesh();     // герой, аптечки
    final Mesh weapon = new Mesh();     // оружие в виде от первого лица (поверх мира)
    /** Неподвижные тени построек; рисуются через трафарет, чтобы не темнеть внахлёст. */
    final Sprites groundShadows = new Sprites();
    final Sprites shadows = new Sprites();
    final Sprites glows = new Sprites();
    final Sprites weaponGlows = new Sprites();

    final float[] vp = new float[16];   // проекция * вид, по столбцам
    final float[] cam = new float[3];
    /** Небо: 4 вершины полосой, x y + направление взгляда. */
    final float[] sky = new float[20];

    private final float[] f = new float[3];
    private float rx, rz, ux, uy, uz;   // вправо (y = 0) и вверх для камеры

    // ------------------------------------------------------------ арена

    void buildWorld(Game game) {
        Level l = game.level;
        world.clear();
        groundShadows.clear();
        if (l.id == Level.ISLAND) terrain(world); else arena(world);
        for (int i = 0; i < l.boxes.size(); i++) { obstacle(world, l.boxes.get(i)); boxShadow(l, l.boxes.get(i)); }
        for (int i = 0; i < l.deco.size(); i++) {
            obstacle(world, l.deco.get(i));
            if (l.deco.get(i).y0 > 0.5f) boxShadow(l, l.deco.get(i));
        }
        for (int i = 0; i < l.props.size(); i++) prop(world, l, l.props.get(i));
        world.identity();
        world.pattern = 0;
    }

    private void arena(Mesh m) {
        float a = Game.ARENA, h = Game.WALL_H;
        m.color(0.20f, 0.22f, 0.30f).pattern = 1;
        m.box(0, -0.5f, 0, a * 2, 1, a * 2);
        for (int i = 0; i < 4; i++) {
            m.push();
            m.rotY(i * 1.5707964f);
            m.color(0.36f, 0.35f, 0.45f).pattern = 2;
            m.box(0, h / 2, -a - 0.5f, a * 2 + 2, h, 1);
            m.pattern = 0;
            m.color(0.22f, 0.22f, 0.30f);
            m.box(0, h + 0.1f, -a - 0.45f, a * 2 + 2, 0.2f, 1.2f);
            m.light(0.20f, 0.85f, 0.95f);
            m.box(0, h - 0.35f, -a + 0.02f, a * 2, 0.09f, 0.06f);
            // Опоры вдоль стены.
            for (int k = -2; k <= 2; k++) {
                m.color(0.27f, 0.26f, 0.35f);
                m.taper(k * 8.5f, h / 2, -a + 0.05f, 0.9f, h, 0.5f, 0.75f);
            }
            // Угловая башня с маяком.
            m.color(0.30f, 0.29f, 0.39f);
            m.prism(a, 0, 6.2f, -a, 1.5f, 1.1f, 8);
            m.color(0.20f, 0.20f, 0.28f);
            m.prism(a, 6.2f, 6.6f, -a, 1.5f, 1.5f, 8);
            m.light(1f, 0.55f, 0.25f);
            m.prism(a, 6.6f, 7.2f, -a, 0.5f, 0.2f, 8);
            m.pop();
        }
        city(m);
    }

    private void obstacle(Mesh m, Game.Box b) {
        float cx = (b.x0 + b.x1) / 2, cz = (b.z0 + b.z1) / 2, sx = b.x1 - b.x0, sz = b.z1 - b.z0, h = b.h;
        if (b.kind == 3) return;
        if (b.kind == 2) {
            m.color(b.r, b.g, b.b).pattern = b.pattern;
            m.box(cx, (b.y0 + h) / 2, cz, sx, h - b.y0, sz);
            m.pattern = 0;
            return;
        }
        if (b.kind == 0) {
            m.color(0.42f, 0.41f, 0.52f);
            m.box(cx, h / 2, cz, sx - 0.16f, h, sz - 0.16f);
            m.color(0.26f, 0.26f, 0.35f);
            m.box(cx, 0.3f, cz, sx, 0.6f, sz);
            m.box(cx, h - 0.2f, cz, sx, 0.4f, sz);
            m.light(0.20f, 0.85f, 0.95f);
            m.box(cx, 0.75f, cz, sx - 0.1f, 0.08f, sz - 0.1f);
            m.box(cx, h - 0.6f, cz, sx - 0.1f, 0.12f, sz - 0.1f);
            return;
        }
        // Контейнер: корпус, тёмный каркас по рёбрам, светлая метка.
        float e = 0.14f;
        m.color(0.86f, 0.45f, 0.20f);
        m.box(cx, h / 2, cz, sx - 0.08f, h - 0.04f, sz - 0.08f);
        m.color(0.25f, 0.20f, 0.24f);
        for (int i = 0; i < 4; i++) {
            float qx = (i & 1) == 0 ? b.x0 + e / 2 : b.x1 - e / 2, qz = (i & 2) == 0 ? b.z0 + e / 2 : b.z1 - e / 2;
            m.box(qx, h / 2, qz, e, h, e);
        }
        for (int k = 0; k < 2; k++) {
            float y = k == 0 ? e / 2 : h - e / 2;
            m.box(cx, y, b.z0 + e / 2, sx - e * 2, e, e); m.box(cx, y, b.z1 - e / 2, sx - e * 2, e, e);
            m.box(b.x0 + e / 2, y, cz, e, e, sz - e * 2); m.box(b.x1 - e / 2, y, cz, e, e, sz - e * 2);
        }
        m.light(1f, 0.82f, 0.45f);
        m.box(cx, h * 0.62f, cz, sx - 0.02f, 0.07f, sz * 0.4f);
        m.box(cx, h * 0.62f, cz, sx * 0.4f, 0.07f, sz - 0.02f);
    }

    /** Силуэты города за стеной. */
    private void city(Mesh m) {
        Random rnd = new Random(7);
        m.pattern = 3;
        for (int i = 0; i < 46; i++) {
            float ang = 6.2831853f * i / 46 + rnd.nextFloat() * 0.08f, d = 48 + rnd.nextFloat() * 34;
            float s = 5 + rnd.nextFloat() * 5, h = 9 + rnd.nextFloat() * 17;
            float k = 0.16f + rnd.nextFloat() * 0.07f;
            m.color(k, k * 0.85f, k * 1.5f);
            m.box((float) Math.cos(ang) * d, h / 2 - 1, (float) Math.sin(ang) * d, s, h, s);
        }
        m.pattern = 0;
    }

    // ------------------------------------------------------------ остров

    private static final float[] RINGS = {200, 45, 28, 18, 13, 9, 6.5f, 5, 4, 2.5f, 1, -1, -4, -9, -16};

    /** Рельеф: трава, пляж, дно; вокруг море до горизонта. */
    private void terrain(Mesh m) {
        int n = 96;
        m.pattern = 4;
        for (int i = 0; i < n; i++) for (int k = 0; k + 1 < RINGS.length; k++) {
            ground(m, i, k, n); ground(m, i + 1, k, n); ground(m, i, k + 1, n);
            ground(m, i + 1, k, n); ground(m, i + 1, k + 1, n); ground(m, i, k + 1, n);
        }
        m.pattern = 5;
        for (int i = 0; i < n; i++) for (int k = 0; k + 1 < SEA.length; k++) {
            sea(m, i, k, n); sea(m, i + 1, k, n); sea(m, i, k + 1, n);
            sea(m, i + 1, k, n); sea(m, i + 1, k + 1, n); sea(m, i, k + 1, n);
        }
        m.pattern = 0;
    }

    private void ground(Mesh m, int i, int k, int n) {
        double a = 2 * Math.PI * (i % n) / n;
        float r = Math.max(0, Level.shore(a) - RINGS[k]), d = RINGS[k];
        float y = d >= 4 ? 0 : -(float) Math.pow((4 - d) / 18, 1.2) * 3.2f;
        float s = Game.clamp((d - 6) / 5, 0, 1), wet = Game.clamp((d + 1) / 3, 0.72f, 1); // песок -> трава, у воды мокрый
        m.vertex((float) Math.cos(a) * r, y, (float) Math.sin(a) * r,
                (0.93f + (0.45f - 0.93f) * s) * wet, (0.83f + (0.62f - 0.83f) * s) * wet, (0.60f + (0.27f - 0.60f) * s) * wet);
    }

    /** Кольца моря: расстояние за кромку берега и цвет. */
    private static final float[][] SEA = {{-2, 0.92f, 0.97f, 0.95f}, {0.6f, 0.92f, 0.97f, 0.95f}, {2, 0.40f, 0.80f, 0.78f},
            {9, 0.20f, 0.62f, 0.70f}, {30, 0.09f, 0.40f, 0.58f}, {110, 0.07f, 0.31f, 0.50f}, {330, 0.07f, 0.31f, 0.50f}};

    private void sea(Mesh m, int i, int k, int n) {
        double a = 2 * Math.PI * (i % n) / n;
        float[] q = SEA[k];
        float r = Level.shore(a) + q[0];
        m.vertex((float) Math.cos(a) * r, -0.5f, (float) Math.sin(a) * r, q[1], q[2], q[3]);
    }

    /** Украшения. Начало координат фигуры — на земле, поворот вокруг Y. */
    private void prop(Mesh m, Level l, Level.Prop p) {
        float k = p.size;
        m.push();
        m.move(p.x, 0, p.z);
        m.rotY(p.rot);
        switch (p.type) {
            case Level.Prop.PINE:
                m.color(0.42f, 0.30f, 0.20f); m.prism(0, 0, 1.6f * k, 0, 0.2f, 0.15f, 6);
                for (int i = 0; i < 3; i++) {
                    m.color(0.17f + i * 0.03f, 0.40f + i * 0.045f, 0.27f + i * 0.02f);
                    m.prism(0, (1.2f + i * 1.35f) * k, (3.2f + i * 1.45f) * k, 0, (1.75f - i * 0.42f) * k, 0.02f, 7);
                }
                cone(l, p.x, p.z, 1.75f * k, 1.2f * k, 6.1f * k);
                break;
            case Level.Prop.OAK:
                m.color(0.45f, 0.33f, 0.23f); m.prism(0, 0, 2.4f * k, 0, 0.24f, 0.16f, 6);
                m.color(0.40f, 0.58f, 0.24f); m.ball(0, 3.3f * k, 0, 1.45f * k, 8);
                m.color(0.46f, 0.64f, 0.27f); m.ball(0.9f * k, 2.8f * k, 0.3f, 0.95f * k, 7);
                m.color(0.35f, 0.53f, 0.22f); m.ball(-0.8f * k, 2.9f * k, -0.4f, 1.0f * k, 7);
                cone(l, p.x, p.z, 1.6f * k, 2.4f * k, 4.6f * k);
                break;
            case Level.Prop.BUSH:
                m.color(0.35f, 0.54f, 0.24f); m.ball(0, 0.4f * k, 0, 0.62f * k, 7);
                m.color(0.43f, 0.61f, 0.27f); m.ball(0.42f * k, 0.3f * k, 0.2f, 0.45f * k, 6);
                cone(l, p.x, p.z, 0.7f * k, 0, 0.8f * k);
                break;
            case Level.Prop.ROCK:
                m.color(0.58f, 0.58f, 0.60f).pattern = 4;
                m.taper(0, 0.5f * k, 0, 1.8f * k, 1.3f * k, 1.5f * k, 0.55f);
                m.rotY(0.8f);
                m.color(0.50f, 0.50f, 0.53f); m.taper(0.5f * k, 0.25f * k, 0.3f * k, 1.2f * k, 0.8f * k, 1.1f * k, 0.6f);
                m.pattern = 0;
                cone(l, p.x, p.z, 0.95f * k, 0, 1.4f * k);
                break;
            case Level.Prop.GRASS:
                m.color(0.38f, 0.56f, 0.23f);
                for (int i = 0; i < 3; i++) {
                    m.push(); m.move((i - 1) * 0.13f, 0, (i % 2) * 0.12f); m.rotZ((1 - i) * 0.3f);
                    m.prism(0, 0, (0.32f + i % 2 * 0.14f) * k, 0, 0.05f, 0, 3); m.pop();
                }
                break;
            case Level.Prop.LAMP:
                m.color(0.27f, 0.31f, 0.34f); m.prism(0, 0, 4.4f, 0, 0.09f, 0.06f, 6); m.prism(0, 0, 0.35f, 0, 0.17f, 0.14f, 6);
                m.box(0, 4.35f, -0.55f, 0.08f, 0.08f, 1.2f); m.box(0, 4.3f, -1.15f, 0.26f, 0.12f, 0.46f);
                m.light(1f, 0.93f, 0.72f); m.box(0, 4.22f, -1.15f, 0.2f, 0.05f, 0.38f);
                castBox(l, p.x - 0.07f, 0, p.z - 0.07f, p.x + 0.07f, 4.4f, p.z + 0.07f);
                break;
            case Level.Prop.BARREL:
                m.color(p.r, p.g, p.bl); m.prism(0, 0, 0.95f, 0, 0.31f, 0.31f, 10);
                m.color(p.r * 0.6f, p.g * 0.6f, p.bl * 0.6f); m.prism(0, 0.28f, 0.34f, 0, 0.33f, 0.33f, 10); m.prism(0, 0.6f, 0.66f, 0, 0.33f, 0.33f, 10);
                castBox(l, p.x - 0.25f, 0, p.z - 0.25f, p.x + 0.25f, 0.95f, p.z + 0.25f);
                break;
            case Level.Prop.CAR: car(m, l, p); break;
            case Level.Prop.LIGHTHOUSE:
                m.color(0.55f, 0.54f, 0.52f); m.prism(0, 0, 0.8f, 0, 2.7f, 2.5f, 12);
                for (int i = 0; i < 6; i++) {
                    if (i % 2 == 0) m.color(0.93f, 0.92f, 0.88f); else m.color(0.78f, 0.24f, 0.20f);
                    m.prism(0, 0.8f + i * 2.1f, 2.9f + i * 2.1f, 0, 2.1f - i * 0.13f, 1.97f - i * 0.13f, 12);
                }
                m.color(0.24f, 0.27f, 0.32f); m.prism(0, 13.4f, 13.7f, 0, 1.9f, 1.9f, 12);
                for (int i = 0; i < 8; i++) { m.push(); m.rotY(i * 0.7854f); m.box(0, 14.1f, -1.8f, 0.06f, 0.8f, 0.06f); m.box(0, 14.5f, -1.75f, 1.4f, 0.06f, 0.06f); m.pop(); }
                m.light(1f, 0.90f, 0.60f); m.prism(0, 13.7f, 15.5f, 0, 0.95f, 0.95f, 8);
                m.color(0.24f, 0.27f, 0.32f);
                for (int i = 0; i < 4; i++) { m.push(); m.rotY(i * 1.5708f); m.box(0, 14.6f, -0.95f, 0.1f, 1.8f, 0.1f); m.pop(); }
                m.color(0.78f, 0.24f, 0.20f); m.prism(0, 15.5f, 16.8f, 0, 1.35f, 0.1f, 12);
                m.color(0.35f, 0.24f, 0.17f); m.box(-2.1f, 1.2f, 0, 0.5f, 2.2f, 1.1f);
                castBox(l, p.x - 1.4f, 0, p.z - 1.4f, p.x + 1.4f, 16, p.z + 1.4f);
                break;
            case Level.Prop.TANK:
                m.color(0.62f, 0.36f, 0.26f).pattern = 4; m.prism(0, 8.2f, 11.2f, 0, 2.1f, 2.1f, 12);
                m.pattern = 0;
                m.color(0.42f, 0.30f, 0.26f); m.prism(0, 9.0f, 9.12f, 0, 2.15f, 2.15f, 12); m.prism(0, 10.2f, 10.32f, 0, 2.15f, 2.15f, 12);
                m.color(0.36f, 0.40f, 0.44f); m.prism(0, 11.2f, 12.3f, 0, 2.35f, 0.1f, 12);
                castBox(l, p.x - 1.7f, 8.2f, p.z - 1.7f, p.x + 1.7f, 11.4f, p.z + 1.7f);
                break;
            case Level.Prop.GABLE:
                m.color(p.r, p.g, p.bl).pattern = 7;
                m.gable(0, k, 0, p.a, p.b, p.c);
                m.pattern = 0;
                hull.clear();
                for (int i = 0; i < 4; i++) cast(p.x + (i % 2 == 0 ? -1 : 1) * p.a / 2, k, p.z + (i < 2 ? -1 : 1) * p.c / 2);
                cast(p.x - p.a / 2, k + p.b, p.z); cast(p.x + p.a / 2, k + p.b, p.z);
                fan(l);
                break;
            case Level.Prop.BOAT:
                m.move(0, -0.5f, 0);
                m.color(0.88f, 0.87f, 0.82f); m.taper(0, 0.2f, 0, 1.2f, 0.7f, 3.4f, 1.25f);
                m.color(0.24f, 0.48f, 0.60f); m.taper(0, 0.5f, 0, 1.53f, 0.12f, 4.3f, 1.02f);
                m.color(0.50f, 0.37f, 0.25f); m.box(0, 0.57f, 0, 1.2f, 0.04f, 3.7f);
                m.color(0.38f, 0.27f, 0.18f); m.box(0, 0.68f, -0.7f, 1.4f, 0.08f, 0.35f); m.box(0, 0.68f, 0.9f, 1.4f, 0.08f, 0.35f);
                break;
            default:
        }
        m.pop();
    }

    private void car(Mesh m, Level l, Level.Prop p) {
        m.color(0.13f, 0.13f, 0.15f);
        for (int i = 0; i < 4; i++) {
            m.push(); m.move(i < 2 ? -1.3f : 1.35f, 0.34f, i % 2 == 0 ? -0.8f : 0.8f); m.rotX(1.5707964f);
            m.prism(0, -0.12f, 0.12f, 0, 0.35f, 0.35f, 10); m.pop();
        }
        m.color(p.r, p.g, p.bl);
        m.box(0, 0.62f, 0, 4.2f, 0.42f, 1.75f);          // кузов
        m.box(-1.5f, 0.88f, 0, 1.2f, 0.16f, 1.6f);       // капот
        m.taper(-0.35f, 1.27f, 0, 1.7f, 0.68f, 1.6f, 0.8f); // кабина
        m.box(1.3f, 0.94f, -0.8f, 1.6f, 0.26f, 0.12f); m.box(1.3f, 0.94f, 0.8f, 1.6f, 0.26f, 0.12f); m.box(2.04f, 0.94f, 0, 0.12f, 0.26f, 1.7f);
        m.color(0.16f, 0.22f, 0.27f);
        m.taper(-0.35f, 1.26f, 0, 1.76f, 0.44f, 1.35f, 0.83f); m.taper(-0.35f, 1.26f, 0, 1.35f, 0.44f, 1.66f, 0.83f);
        m.color(0.25f, 0.25f, 0.27f); m.box(-2.1f, 0.5f, 0, 0.12f, 0.2f, 1.6f); m.box(2.12f, 0.5f, 0, 0.08f, 0.2f, 1.6f);
        m.color(0.92f, 0.90f, 0.78f); m.box(-2.11f, 0.72f, -0.62f, 0.06f, 0.14f, 0.26f); m.box(-2.11f, 0.72f, 0.62f, 0.06f, 0.14f, 0.26f);
        float a = p.rot == 0 ? 2.1f : 0.88f, b = p.rot == 0 ? 0.88f : 2.1f;
        castBox(l, p.x - a, 0, p.z - b, p.x + a, 0.95f, p.z + b);
        castBox(l, p.x - 0.8f, 0.9f, p.z - 0.8f, p.x + 0.8f, 1.6f, p.z + 0.8f);
    }

    // ------------------------------------------------------------ тени от солнца на землю

    /** Точки тени {x, z}; их выпуклая оболочка и есть тень выпуклой фигуры. */
    private final java.util.ArrayList<float[]> hull = new java.util.ArrayList<>();

    /** Солнце то же, что в Shaders.WORLD_V: (0.42, 0.72, 0.55). */
    private void cast(float x, float y, float z) { hull.add(new float[]{x - y * 0.5833f, z - y * 0.7639f}); }

    private void boxShadow(Level l, Game.Box b) {
        if (b.kind != 3) castBox(l, b.x0, b.y0, b.z0, b.x1, b.h, b.z1);
    }

    private void castBox(Level l, float x0, float y0, float z0, float x1, float y1, float z1) {
        hull.clear();
        y0 = Math.max(0, y0);
        for (int i = 0; i < 8; i++) cast((i & 1) == 0 ? x0 : x1, (i & 2) == 0 ? y0 : y1, (i & 4) == 0 ? z0 : z1);
        fan(l);
    }

    private void cone(Level l, float x, float z, float r, float y0, float y1) {
        hull.clear();
        for (int i = 0; i < 9; i++) {
            float a = i * 0.698f, c = (float) Math.cos(a) * r, s = (float) Math.sin(a) * r;
            cast(x + c, y0 + (y1 - y0) * 0.15f, z + s);
            cast(x + c * 0.3f, y0 + (y1 - y0) * 0.85f, z + s * 0.3f);
        }
        fan(l);
    }

    private void fan(Level l) {
        java.util.Collections.sort(hull, new java.util.Comparator<float[]>() {
            @Override public int compare(float[] a, float[] b) { return a[0] != b[0] ? Float.compare(a[0], b[0]) : Float.compare(a[1], b[1]); }
        });
        int n = hull.size(), k = 0;
        float[][] h = new float[n * 2 + 1][];
        for (int pass = 0; pass < 2; pass++) { // нижняя и верхняя половины оболочки
            int base = k;
            for (int i = 0; i < n; i++) {
                float[] p = hull.get(pass == 0 ? i : n - 1 - i);
                while (k >= base + 2 && (h[k - 1][0] - h[k - 2][0]) * (p[1] - h[k - 2][1]) - (h[k - 1][1] - h[k - 2][1]) * (p[0] - h[k - 2][0]) <= 0) k--;
                h[k++] = p;
            }
            k--; // последняя точка половины — первая следующей
        }
        for (int i = 1; i + 1 < k; i++)
            groundShadows.flat(h[0][0], h[0][1], h[i][0], h[i][1], h[i + 1][0], h[i + 1][1], 0.045f, l.look.shadow);
    }

    // ------------------------------------------------------------ кадр

    /** В этом кадре героя рисует модель (EnemyRenderer.drawHero), а не кубики. */
    boolean heroModel;

    void frame(Game g, float aspect) {
        camera(g, aspect);
        actors.clear(); weapon.clear(); shadows.clear(); glows.clear(); weaponGlows.clear();
        heroModel = false;

        if (g.state != Game.OVER) {
            if (g.thirdPerson) {
                float dx = cam[0] - g.px, dy = cam[1] - 1.3f, dz = cam[2] - g.pz;
                // Прижало к стене: камера почти в голове, героя не рисуем.
                if (dx * dx + dy * dy + dz * dz > 1.3f * 1.3f) {
                    if (CharModel.available()) heroModel = true; // синий солдат-модель рисует EnemyRenderer (Claude Duet)
                    else hero(g);
                }
                shadows.shadow(g.px, g.pz, 0.75f, 0.75f, 0.7f);
            } else if (g.state != Game.MENU) {
                firstPersonGun(g);
            }
        }
        // Самих врагов рисует EnemyRenderer, здесь только их тени.
        for (int i = 0; i < g.drones.size(); i++) {
            Enemies.Drone d = g.drones.get(i);
            shadows.shadow(d.x, d.z, d.radius(), d.radius(), 0.55f);
        }
        for (int i = 0; i < g.pickups.size(); i++) pickup(g, g.pickups.get(i));
        for (int i = 0; i < g.crates.size(); i++) crate(g, g.crates.get(i));
        if (g.evacOpen) evac(g);
        for (int i = 0; i < g.shots.size(); i++) shot(g.shots.get(i));
        for (int i = 0; i < g.particles.size(); i++) {
            Game.Particle p = g.particles.get(i);
            billboard(glows, p.x, p.y, p.z, p.size * 1.8f, p.r, p.g, p.b, Math.min(1, p.life / p.maxLife * 1.5f));
        }
    }

    private void camera(Game g, float aspect) {
        g.cameraPos(cam);
        g.forward(f);
        rx = (float) Math.cos(g.yaw); rz = (float) -Math.sin(g.yaw);
        // вверх = вправо x вперёд
        ux = -rz * f[1]; uy = rz * f[0] - rx * f[2]; uz = rx * f[1];
        float t = (float) Math.tan((g.thirdPerson ? 60 : 68) * Math.PI / 360);
        float sx = 1 / (t * aspect), sy = 1 / t, near = 0.12f, far = 420f;
        float a = (far + near) / (near - far), b = 2 * far * near / (near - far);
        float dr = -(rx * cam[0] + rz * cam[2]), du = -(ux * cam[0] + uy * cam[1] + uz * cam[2]);
        float df = f[0] * cam[0] + f[1] * cam[1] + f[2] * cam[2]; // z вида = -(вперёд . p) + df
        vp[0] = sx * rx; vp[4] = 0;       vp[8] = sx * rz;  vp[12] = sx * dr;
        vp[1] = sy * ux; vp[5] = sy * uy; vp[9] = sy * uz;  vp[13] = sy * du;
        vp[2] = -a * f[0]; vp[6] = -a * f[1]; vp[10] = -a * f[2]; vp[14] = a * df + b;
        vp[3] = f[0]; vp[7] = f[1]; vp[11] = f[2]; vp[15] = -df;
        for (int i = 0; i < 4; i++) {
            float x = (i & 1) == 0 ? -1 : 1, y = (i & 2) == 0 ? -1 : 1;
            sky[i * 5] = x; sky[i * 5 + 1] = y;
            sky[i * 5 + 2] = f[0] + rx * x / sx + ux * y / sy;
            sky[i * 5 + 3] = f[1] + uy * y / sy;
            sky[i * 5 + 4] = f[2] + rz * x / sx + uz * y / sy;
        }
    }

    private void billboard(Sprites s, float x, float y, float z, float r, float cr, float cg, float cb, float a) {
        s.quad(x, y, z, rx * r, 0, rz * r, ux * r, uy * r, uz * r, cr, cg, cb, a);
    }

    // ------------------------------------------------------------ герой

    private void hero(Game g) {
        Mesh m = actors;
        float swing = (float) Math.sin(g.walkPhase) * 0.65f * g.moveAmount;
        float bob = Math.abs((float) Math.cos(g.walkPhase)) * 0.05f * g.moveAmount;
        m.push();
        m.move(g.px, bob, g.pz);
        m.rotY(g.yaw);
        for (int s = -1; s <= 1; s += 2) { // ноги
            m.push();
            m.move(0.15f * s, 0.86f, 0);
            m.rotX(swing * s);
            m.color(0.22f, 0.25f, 0.36f); m.taper(0, -0.2f, 0, 0.19f, 0.42f, 0.22f, 1.15f);
            m.move(0, -0.4f, 0);
            m.rotX(-Math.max(0, -swing * s) * 0.9f - 0.05f);
            m.color(0.85f, 0.88f, 0.94f); m.taper(0, -0.17f, 0, 0.17f, 0.36f, 0.2f, 1.15f);
            m.color(0.95f, 0.52f, 0.20f); m.box(0, -0.02f, -0.1f, 0.13f, 0.12f, 0.05f);
            m.color(0.16f, 0.17f, 0.24f); m.box(0, -0.4f, -0.05f, 0.2f, 0.11f, 0.34f);
            m.pop();
        }
        m.color(0.22f, 0.25f, 0.36f); m.box(0, 0.92f, 0, 0.42f, 0.16f, 0.27f);
        m.color(0.85f, 0.88f, 0.94f); m.taper(0, 1.2f, 0, 0.42f, 0.44f, 0.29f, 1.25f);
        m.color(0.95f, 0.52f, 0.20f); m.box(0, 1.27f, -0.17f, 0.24f, 0.2f, 0.05f);
        // Ранец с двумя светящимися соплами.
        m.color(0.27f, 0.30f, 0.42f); m.taper(0, 1.22f, 0.25f, 0.36f, 0.42f, 0.2f, 0.85f);
        m.light(0.25f, 0.9f, 1f); m.box(-0.09f, 1.2f, 0.355f, 0.05f, 0.24f, 0.02f); m.box(0.09f, 1.2f, 0.355f, 0.05f, 0.24f, 0.02f);
        m.push(); // голова
        m.move(0, 1.5f, 0);
        m.rotX(g.pitch * 0.6f);
        m.color(0.90f, 0.92f, 0.97f); m.ball(0, 0.16f, 0, 0.21f, 10);
        m.light(0.25f, 0.9f, 1f); m.box(0, 0.17f, -0.17f, 0.27f, 0.1f, 0.1f);
        m.color(0.95f, 0.52f, 0.20f); m.box(0, 0.36f, 0.02f, 0.06f, 0.07f, 0.26f);
        m.pop();
        m.push(); // руки и оружие смотрят туда же, куда прицел
        m.move(0, 1.32f, 0);
        m.rotX(g.pitch);
        m.color(0.85f, 0.88f, 0.94f);
        m.ball(-0.33f, 0.03f, 0, 0.13f, 8); m.ball(0.33f, 0.03f, 0, 0.13f, 8);
        m.color(0.22f, 0.25f, 0.36f);
        m.box(0.37f, -0.07f, -0.16f, 0.12f, 0.12f, 0.36f);
        m.push(); m.move(-0.3f, -0.05f, -0.1f); m.rotY(-0.95f); m.box(0, 0, -0.3f, 0.12f, 0.12f, 0.62f); m.pop();
        m.move(0.34f, -0.07f, -0.35f + g.recoil * 0.07f);
        gun(m);
        m.pop();
        m.pop();
        if (g.recoil > 0.55f && g.state == Game.PLAYING) {
            float[] p = gunTip;
            g.gunPos(p);
            billboard(glows, p[0] + f[0] * 0.35f, p[1] + f[1] * 0.35f, p[2] + f[2] * 0.35f, 0.34f, 1f, 0.75f, 0.3f, g.recoil);
        }
    }

    private final float[] gunTip = new float[3];

    /** Импульсный карабин, ствол вдоль -Z. */
    private static void gun(Mesh m) {
        m.color(0.20f, 0.22f, 0.31f); m.box(0, 0, 0, 0.09f, 0.14f, 0.46f);
        m.color(0.88f, 0.90f, 0.95f); m.box(0, 0.045f, -0.06f, 0.105f, 0.07f, 0.34f);
        m.color(0.15f, 0.16f, 0.23f); m.box(0, 0.01f, -0.36f, 0.055f, 0.055f, 0.3f);
        m.box(0, -0.13f, 0.08f, 0.06f, 0.16f, 0.09f);
        m.color(0.95f, 0.52f, 0.20f); m.box(0, 0.01f, -0.5f, 0.08f, 0.08f, 0.07f);
        m.light(0.25f, 0.9f, 1f); m.box(0, 0.03f, -0.05f, 0.112f, 0.022f, 0.24f);
    }

    private void firstPersonGun(Game g) {
        Mesh m = weapon;
        float sway = (float) Math.sin(g.walkPhase * 0.5f) * 0.012f * g.moveAmount;
        float bob = Math.abs((float) Math.cos(g.walkPhase * 0.5f)) * 0.014f * g.moveAmount;
        m.push();
        m.move(cam[0], cam[1], cam[2]);
        m.rotY(g.yaw);
        m.rotX(g.pitch);
        m.move(0.31f + sway, -0.29f - bob, -0.72f + g.recoil * 0.05f);
        m.rotX(g.recoil * 0.05f);
        gun(m);
        m.color(0.22f, 0.25f, 0.36f); m.box(0.02f, -0.12f, 0.24f, 0.1f, 0.1f, 0.34f);
        m.color(0.85f, 0.88f, 0.94f); m.box(0.01f, -0.1f, 0.08f, 0.1f, 0.1f, 0.1f);
        m.pop();
        if (g.recoil > 0.55f) {
            float d = 1.27f, r = 0.31f, u = -0.27f;
            billboard(weaponGlows, cam[0] + f[0] * d + rx * r + ux * u, cam[1] + f[1] * d + uy * u,
                    cam[2] + f[2] * d + rz * r + uz * u, 0.16f, 1f, 0.75f, 0.3f, g.recoil);
        }
    }

    // ------------------------------------------------------------ остальное

    private void pickup(Game g, Game.Pickup p) {
        if (p.t < 3 && (p.t * 6) % 2 < 0.7f) return; // мигает перед исчезновением
        Mesh m = actors;
        shadows.shadow(p.x, p.z, 0.5f, 0.5f, 0.5f);
        m.push();
        m.move(p.x, 0.6f + (float) Math.sin(g.time * 3) * 0.1f, p.z);
        m.rotY(g.time * 1.8f);
        if (p.ammo) {
            m.color(0.36f, 0.42f, 0.24f); m.box(0, 0, 0, 0.55f, 0.4f, 0.32f);
            m.light(1f, 0.78f, 0.25f);
            for (int i = -1; i <= 1; i++) m.box(i * 0.14f, 0.02f, 0, 0.06f, 0.26f, 0.34f);
            m.pop();
            billboard(glows, p.x, 0.6f, p.z, 0.8f, 0.6f, 0.4f, 0.1f, 0.35f);
            return;
        }
        m.color(0.93f, 0.96f, 0.95f); m.box(0, 0, 0, 0.5f, 0.5f, 0.5f);
        m.light(0.25f, 0.95f, 0.5f);
        m.box(0, 0, 0, 0.52f, 0.34f, 0.12f); m.box(0, 0, 0, 0.34f, 0.12f, 0.52f);
        m.box(0, 0, 0, 0.12f, 0.34f, 0.521f); m.box(0, 0, 0, 0.521f, 0.12f, 0.34f);
        m.pop();
        billboard(glows, p.x, 0.6f, p.z, 0.9f, 0.1f, 0.6f, 0.3f, 0.35f);
    }

    /** Цвет крышки: патроны, аптечка, броня. */
    private static final float[][] LID = {{0.95f, 0.70f, 0.22f}, {0.30f, 0.85f, 0.45f}, {0.30f, 0.62f, 0.98f}};

    private void crate(Game g, Game.Crate c) {
        float dx = c.x - g.px, dz = c.z - g.pz;
        if (dx * dx + dz * dz > 75 * 75) return;
        float[] q = LID[c.type];
        Mesh m = actors;
        shadows.shadow(c.x, c.z, 0.75f, 0.6f, 0.6f);
        m.push();
        m.move(c.x, 0.03f, c.z);
        m.color(0.30f, 0.34f, 0.30f); m.box(0, 0.24f, 0, 1.0f, 0.44f, 0.62f);
        m.color(0.19f, 0.21f, 0.20f);
        m.box(-0.38f, 0.24f, 0, 0.09f, 0.48f, 0.66f); m.box(0.38f, 0.24f, 0, 0.09f, 0.48f, 0.66f);
        if (c.open) { m.color(0.10f, 0.10f, 0.11f); m.box(0, 0.465f, 0, 0.88f, 0.01f, 0.5f); }
        m.push(); // крышка откидывается назад
        m.move(0, 0.48f, 0.31f);
        m.rotX(c.open ? Math.min(1, c.openT * 4) * 1.9f : 0);
        float dim = c.open ? 0.55f : 1;
        m.color(q[0] * dim, q[1] * dim, q[2] * dim); m.box(0, 0.07f, -0.31f, 1.04f, 0.14f, 0.66f);
        m.color(0.95f, 0.95f, 0.92f);
        if (c.type == Game.Crate.MEDKIT) { m.box(0, 0.145f, -0.31f, 0.34f, 0.02f, 0.1f); m.box(0, 0.146f, -0.31f, 0.1f, 0.02f, 0.34f); }
        else if (c.type == Game.Crate.ARMOR) m.taper(0, 0.15f, -0.31f, 0.34f, 0.03f, 0.34f, 0.6f);
        else for (int i = -1; i <= 1; i++) m.box(i * 0.15f, 0.145f, -0.31f, 0.07f, 0.02f, 0.34f);
        m.pop();
        m.pop();
        if (!c.open) billboard(glows, c.x, 0.9f, c.z, 1.1f + 0.12f * (float) Math.sin(g.time * 3), q[0], q[1], q[2], 0.28f);
    }

    /** Круг на земле и столб зелёного дыма, видный через весь остров. */
    private void evac(Game g) {
        Mesh m = actors;
        float x = g.evacX, z = g.evacZ;
        m.push();
        m.move(x, 0.06f, z);
        m.rotY(g.time * 0.4f);
        for (int i = 0; i < 16; i++) {
            m.push();
            m.rotY(i * 0.3927f);
            if (i < 16 * g.evacT / Game.EVAC_TIME) m.light(1, 1, 1); else m.light(0.25f, 0.95f, 0.45f);
            m.box(0, 0.03f, -Game.EVAC_R, 0.62f, 0.06f, 0.16f);
            m.pop();
        }
        m.pop();
        // Вблизи дым прозрачнее: стоя в круге, надо видеть, кто идёт.
        float dim = Game.clamp(((float) Math.hypot(x - g.px, z - g.pz) - 1) / 9, 0.22f, 1);
        for (int i = 0; i < 26; i++) {
            float k = ((i + g.time * 0.9f) % 26) / 26, a = i * 2.4f;
            billboard(glows, x + (float) Math.cos(a) * k * 1.4f + k * k * 3, 0.2f + k * 21, z + (float) Math.sin(a) * k * 1.4f,
                    0.7f + k * 2.2f, 0.10f, 0.62f, 0.14f, dim * (0.30f * (1 - k) + 0.03f));
        }
    }

    private void shot(Game.Shot s) {
        if (s.enemy) {
            billboard(glows, s.x, s.y, s.z, 0.42f, 1f, 0.2f, 0.35f, 0.9f);
            return;
        }
        // Вытянутый след, развёрнутый к камере.
        float l = (float) Math.sqrt(s.dx * s.dx + s.dy * s.dy + s.dz * s.dz);
        float x = s.dx / l, y = s.dy / l, z = s.dz / l;
        float cx = cam[0] - s.x, cy = cam[1] - s.y, cz = cam[2] - s.z;
        float wx = y * cz - z * cy, wy = z * cx - x * cz, wz = x * cy - y * cx;
        float w = (float) Math.sqrt(wx * wx + wy * wy + wz * wz);
        if (w < 1e-3f) return;
        w = 0.09f / w;
        glows.quad(s.x, s.y, s.z, x * 0.75f, y * 0.75f, z * 0.75f, wx * w, wy * w, wz * w, 0.4f, 0.9f, 1f, 1f);
    }
}
