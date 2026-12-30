package io.github.vitalya2078.dronearena;

import java.util.Random;

/** Превращает состояние игры в треугольники и матрицу камеры. Без Android. */
final class Scene {
    final Mesh world = new Mesh();      // неподвижное: строится один раз
    final Mesh actors = new Mesh();     // герой, дроны, аптечки
    final Mesh weapon = new Mesh();     // оружие в виде от первого лица (поверх мира)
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
        Mesh m = world;
        m.clear();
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
        for (int i = 0; i < game.boxes.size(); i++) obstacle(m, game.boxes.get(i));
        city(m);
    }

    private void obstacle(Mesh m, Game.Box b) {
        float cx = (b.x0 + b.x1) / 2, cz = (b.z0 + b.z1) / 2, sx = b.x1 - b.x0, sz = b.z1 - b.z0, h = b.h;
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

    // ------------------------------------------------------------ кадр

    void frame(Game g, float aspect) {
        camera(g, aspect);
        actors.clear(); weapon.clear(); shadows.clear(); glows.clear(); weaponGlows.clear();

        for (int i = 0; i < g.boxes.size(); i++) {
            Game.Box b = g.boxes.get(i);
            shadows.shadow((b.x0 + b.x1) / 2 - 0.3f, (b.z0 + b.z1) / 2 - 0.4f,
                    (b.x1 - b.x0) * 0.95f + 0.2f, (b.z1 - b.z0) * 0.95f + 0.2f, 0.85f);
        }
        if (g.state != Game.OVER) {
            if (g.thirdPerson) {
                float dx = cam[0] - g.px, dy = cam[1] - 1.3f, dz = cam[2] - g.pz;
                // Прижало к стене: камера почти в голове, героя не рисуем.
                if (dx * dx + dy * dy + dz * dz > 1.3f * 1.3f) hero(g);
                shadows.shadow(g.px, g.pz, 0.75f, 0.75f, 0.7f);
            } else if (g.state != Game.MENU) {
                firstPersonGun(g);
            }
        }
        // ВРЕМЕННО: модели дронов. Заменит EnemyRenderer (зона Claude Duet).
        for (int i = 0; i < g.drones.size(); i++) drone(g, g.drones.get(i));
        for (int i = 0; i < g.pickups.size(); i++) pickup(g, g.pickups.get(i));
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
        float sx = 1 / (t * aspect), sy = 1 / t, near = 0.12f, far = 160f;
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

    private void drone(Game g, Game.Drone d) {
        Mesh m = actors;
        float s = d.radius() / 0.7f;
        shadows.shadow(d.x, d.z, 0.7f * s, 0.7f * s, 0.55f);
        float dx = g.px - d.x, dz = g.pz - d.z;
        m.push();
        m.move(d.x, d.y, d.z);
        m.rotY((float) Math.atan2(-dx, -dz));
        boolean hit = d.flash > 0;
        if (hit) m.light(1, 1, 1); else if (d.heavy) m.color(0.52f, 0.20f, 0.24f); else m.color(0.46f, 0.28f, 0.58f);
        m.ball(0, 0, 0, 0.4f * s, 10);
        if (!hit) m.color(0.18f, 0.16f, 0.24f);
        m.prism(0, -0.09f * s, 0.09f * s, 0, 0.45f * s, 0.45f * s, 10);
        if (d.heavy) { m.box(-0.36f, -0.3f, -0.35f, 0.16f, 0.16f, 0.7f); m.box(0.36f, -0.3f, -0.35f, 0.16f, 0.16f, 0.7f); }
        else m.box(0, -0.3f, -0.2f, 0.12f, 0.12f, 0.5f);
        if (d.heavy) m.light(1f, 0.62f, 0.15f); else m.light(1f, 0.25f, 0.45f);
        m.box(0, 0.12f * s, -0.36f * s, 0.34f * s, 0.11f * s, 0.12f * s);
        for (int i = 0; i < 4; i++) { // лучи с винтами
            m.push();
            m.rotY(0.7854f + i * 1.5707964f);
            m.color(0.24f, 0.22f, 0.32f);
            m.box(0, 0.06f * s, -0.5f * s, 0.07f * s, 0.06f * s, 0.4f * s);
            m.prism(0, 0, 0.17f * s, -0.68f * s, 0.07f * s, 0.05f * s, 6);
            m.move(0, 0.19f * s, -0.68f * s);
            m.rotY(d.spin * 9);
            m.color(0.75f, 0.76f, 0.85f);
            m.box(0, 0, 0, 0.5f * s, 0.02f, 0.06f * s);
            m.pop();
        }
        m.pop();
    }

    private void pickup(Game g, Game.Pickup p) {
        if (p.t < 3 && (p.t * 6) % 2 < 0.7f) return; // мигает перед исчезновением
        Mesh m = actors;
        shadows.shadow(p.x, p.z, 0.5f, 0.5f, 0.5f);
        m.push();
        m.move(p.x, 0.6f + (float) Math.sin(g.time * 3) * 0.1f, p.z);
        m.rotY(g.time * 1.8f);
        m.color(0.93f, 0.96f, 0.95f); m.box(0, 0, 0, 0.5f, 0.5f, 0.5f);
        m.light(0.25f, 0.95f, 0.5f);
        m.box(0, 0, 0, 0.52f, 0.34f, 0.12f); m.box(0, 0, 0, 0.34f, 0.12f, 0.52f);
        m.box(0, 0, 0, 0.12f, 0.34f, 0.521f); m.box(0, 0, 0, 0.521f, 0.12f, 0.34f);
        m.pop();
        billboard(glows, p.x, 0.6f, p.z, 0.9f, 0.1f, 0.6f, 0.3f, 0.35f);
    }

    private void shot(Game.Shot s) {
        if (s.enemy) {
            billboard(glows, s.x, s.y, s.z, 0.42f, 1f, 0.2f, 0.35f, 0.9f);
            billboard(glows, s.x, s.y, s.z, 0.17f, 1f, 0.9f, 0.8f, 1f);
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
