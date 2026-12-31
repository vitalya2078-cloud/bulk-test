package io.github.vitalya2078.dronearena;

/** Проверки управления, камеры и цикла боя на обычной JVM. Запуск: tests/run.sh */
public final class LogicTest {
    static int n;
    static void ok(boolean c, String what) { n++; if (!c) throw new AssertionError(what); }
    static Controls ctl() { Controls c = new Controls(); c.resize(2000, 1000); return c; }
    static Game started() { Game g = new Game(1); g.tap(); return g; }

    public static void main(String[] a) {
        gfxButton();
        joystick(); look(); fireAndLook(); viewAndPause(); projection(); winding(); battle(); taps();
        System.out.println("LogicTest: " + n + " проверок прошли");
    }

    static void joystick() {
        Controls c = ctl(); Game g = started();
        c.down(0, 300, 700, Game.PLAYING);
        c.move(0, 300, 300); // вперёд до упора
        ok(Math.abs(c.moveY - 1) < 1e-3 && Math.abs(c.moveX) < 1e-3, "джойстик вперёд");
        float z = g.pz; c.step(g, 0.05f);
        ok(g.pz < z, "вперёд = к -Z");
        c.move(0, 900, 700); float x = g.px; c.step(g, 0.05f);
        ok(g.px > x && c.moveX <= 1.001f, "вправо = к +X, не больше 1");
        ok(g.yaw == 0, "джойстик не крутит камеру");
        c.up(0);
        ok(c.moveX == 0 && c.moveY == 0 && !c.stickOn, "отпустил — стоим");
    }

    static void look() {
        Controls c = ctl(); Game g = started();
        c.down(3, 1100, 400, Game.PLAYING); c.move(3, 1200, 350); c.step(g, 0.016f);
        ok(g.yaw < 0, "свайп вправо поворачивает направо");
        ok(g.pitch > 0, "свайп вверх поднимает взгляд");
        float y = g.yaw; c.step(g, 0.016f);
        ok(g.yaw == y, "свайп применяется один раз");
        ok(!c.firing() && g.shots.isEmpty(), "свайп не стреляет");
    }

    static void fireAndLook() {
        Controls c = ctl(); Game g = started();
        c.down(0, 300, 700, Game.PLAYING); c.move(0, 300, 500);
        c.down(1, c.fireX, c.fireY, Game.PLAYING);
        c.move(1, c.fireX - 80, c.fireY); c.step(g, 0.016f);
        ok(!g.shots.isEmpty(), "огонь стреляет");
        ok(g.yaw > 0 && c.moveY > 0, "бег, огонь и камера одновременно");
        c.up(1); ok(!c.firing() && c.stickOn, "отпустил огонь, джойстик жив");
        Controls q = ctl(); Game h = started();
        q.down(1, q.fireX, q.fireY, Game.PLAYING); q.up(1); q.step(h, 0.016f);
        ok(h.shots.size() == 1, "короткий тычок даёт выстрел");
    }

    static void viewAndPause() {
        Controls c = ctl(); Game g = started();
        c.down(0, c.viewX, c.viewY, Game.PLAYING); c.up(0); c.step(g, 0.016f);
        ok(!g.thirdPerson, "кнопка вида переключает");
        float t = g.time;
        c.down(0, c.pauseX, c.pauseY, Game.PLAYING); c.step(g, 0.016f);
        ok(c.isPaused() && g.time == t, "на паузе время стоит");
        c.down(0, 1000, 500, Game.PLAYING); c.step(g, 0.016f);
        ok(!c.isPaused() && g.time > t, "касание снимает с паузы");
    }

    /** Точка на луче взгляда попадает в центр экрана, правая — справа, верхняя — сверху. */
    static void projection() {
        for (int k = 0; k < 24; k++) {
            Game g = started();
            g.yaw = k * 0.7f; g.pitch = (k % 5 - 2) * 0.5f; g.thirdPerson = k % 2 == 0;
            Scene s = new Scene(); s.frame(g, 2);
            float[] f = new float[3]; g.forward(f);
            float x = s.cam[0] + f[0] * 10, y = s.cam[1] + f[1] * 10, z = s.cam[2] + f[2] * 10;
            float[] p = clip(s.vp, x, y, z);
            ok(Math.abs(p[0]) < 1e-3 && Math.abs(p[1]) < 1e-3 && p[3] > 0 && Math.abs(p[2]) < 1, "прицел в центре");
            ok(clip(s.vp, x + (float) Math.cos(g.yaw), y, z - (float) Math.sin(g.yaw))[0] > 0, "право справа");
            ok(clip(s.vp, x, y + 1, z)[1] > 0, "верх сверху");
            ok(clip(s.vp, s.cam[0] - f[0], s.cam[1] - f[1], s.cam[2] - f[2])[3] < 0, "сзади не видно");
        }
    }
    static float[] clip(float[] m, float x, float y, float z) {
        float[] o = new float[4];
        for (int i = 0; i < 4; i++) o[i] = m[i] * x + m[4 + i] * y + m[8 + i] * z + m[12 + i];
        for (int i = 0; i < 3; i++) o[i] /= Math.abs(o[3]);
        return o;
    }

    /** Все грани фигур смотрят наружу, иначе их съест отсечение. */
    static void winding() {
        for (int k = 0; k < 5; k++) {
            Mesh m = new Mesh();
            m.move(3, 1, -2); m.rotY(0.7f); m.rotX(0.4f); m.rotZ(-0.3f);
            if (k == 0) m.box(0, 0, 0, 1, 2, 3);
            if (k == 1) m.taper(0, 0, 0, 1, 1, 1, 0.5f);
            if (k == 2) m.prism(0, -1, 1, 0, 1, 0.5f, 8);
            if (k == 3) m.ball(0, 0, 0, 1, 10);
            if (k == 4) m.gable(0, -0.5f, 0, 3, 1.5f, 2);
            for (int i = 0; i < m.size; i += Mesh.STRIDE) {
                float d = (m.v[i] - 3) * m.v[i + 3] + (m.v[i + 1] - 1) * m.v[i + 4] + (m.v[i + 2] + 2) * m.v[i + 5];
                ok(d > 0, "грань наружу, фигура " + k);
            }
        }
    }

    /** Бот целится в ближайшего дрона: волны должны проходиться, герой — не проваливаться в стены. */
    static void battle() {
        Scene s = new Scene();
        int bestWave = 0;
        for (int seed = 1; seed <= 4; seed++) {
            Game g = new Game(seed); g.tap(); g.thirdPerson = seed % 2 == 0;
            for (int i = 0; i < 60 * 180 && g.state != Game.OVER; i++) {
                Enemies.Drone t = null; float bd = 1e9f;
                for (Enemies.Drone d : g.drones) {
                    float q = (d.x - g.px) * (d.x - g.px) + (d.z - g.pz) * (d.z - g.pz);
                    if (q < bd) { bd = q; t = d; }
                }
                float dy = 0, dp = 0;
                if (t != null) {
                    s.frame(g, 2);
                    float ex = t.x - s.cam[0], ey = t.y - s.cam[1], ez = t.z - s.cam[2];
                    dy = (float) Math.IEEEremainder(Math.atan2(-ex, -ez) - g.yaw, 2 * Math.PI);
                    dp = (float) Math.atan2(ey, Math.sqrt(ex * ex + ez * ez)) - g.pitch;
                }
                g.update(1 / 60f, (float) Math.sin(i / 50f), (float) Math.cos(i / 90f), dy * 0.3f, dp * 0.3f, t != null);
                ok(Math.abs(g.px) <= Game.ARENA && Math.abs(g.pz) <= Game.ARENA && !Float.isNaN(g.px), "герой на арене");
                ok(g.hp >= 0 && g.hp <= Game.MAX_HP, "здоровье в пределах");
            }
            bestWave = Math.max(bestWave, g.wave);
            ok(g.kills > 0, "бот сбивает дронов");
            System.out.println("  бот " + seed + ": волна " + g.wave + ", сбито " + g.kills + ", очки " + g.score + ", здоровье " + g.hp);
        }
        ok(bestWave >= 2, "первую волну можно пройти");
    }

    static void taps() {
        Controls c = ctl(); Game g = new Game(1);
        c.step(g, 0.016f); ok(g.state == Game.MENU, "сначала заставка");
        c.down(0, 10, 10, g.state); c.step(g, 0.016f); ok(g.state == Game.MENU, "мимо карточек ничего не происходит");
        c.down(0, c.arenaX, c.cardY, g.state); c.step(g, 0.016f);
        ok(g.state == Game.PLAYING && g.level.id == Level.ARENA && !c.stickOn, "карточка начинает арену");
        c.pause(); c.down(0, c.menuX, c.menuY, g.state); c.step(g, 0.016f); ok(g.state == Game.MENU && !c.isPaused(), "с паузы в меню");
        c.down(0, c.islandX, c.cardY, g.state); c.step(g, 0.016f);
        ok(g.state == Game.PLAYING && g.level.id == Level.ISLAND && g.pz > 60, "карточка начинает остров, старт на причале");
        g.damagePlayer(1000); ok(g.state == Game.OVER, "поражение");
        c.down(0, 500, 500, g.state); c.step(g, 0.016f); ok(g.state == Game.OVER, "случайное касание не перезапускает");
        for (int i = 0; i < 80; i++) c.step(g, 0.016f);
        c.down(0, 500, 500, g.state); c.step(g, 0.016f);
        ok(g.state == Game.PLAYING && g.level.id == Level.ISLAND && g.hp == Game.MAX_HP && g.score == 0, "новая игра с нуля");
    }

    /** Кнопка качества: авто → низкое → среднее → высокое → авто; карточки и бой не задевает. */
    static void gfxButton() {
        Controls c = new Controls(); c.resize(1600, 720);
        Game g = new Game(1);
        int q = Gfx.quality; boolean a = Gfx.auto;
        Gfx.set(Gfx.MEDIUM, true);
        int[] want = {Gfx.LOW, Gfx.MEDIUM, Gfx.HIGH, Gfx.MEDIUM};
        for (int i = 0; i < 4; i++) {
            c.down(0, c.gfxX, c.gfxY, Game.MENU); c.up(0); c.step(g, 0.016f);
            if (Gfx.quality != want[i] || Gfx.auto != (i == 3) || g.state != Game.MENU) throw new AssertionError("кнопка качества, шаг " + i);
        }
        c.down(0, c.gfxX, c.gfxY, Game.PLAYING); c.up(0);
        if (!Gfx.auto) throw new AssertionError("в бою кнопки качества нет");
        Gfx.set(q, a);
    }
}
