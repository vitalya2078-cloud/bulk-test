package io.github.vitalya2078.dronearena;

/**
 * Тесты врагов на обычной JVM, без Android. Запуск: ./test.sh
 * Своя мини-обвязка, чтобы не тянуть JUnit (Maven Central в облаке может быть закрыт).
 */
public final class EnemiesTest {
    static int passed, failed;

    static void check(boolean ok, String name) {
        if (ok) passed++; else { failed++; System.out.println("ПРОВАЛ: " + name); }
    }

    static Game playing() {
        Game g = new Game(42);
        g.start();
        g.clearSpawnsForTest();
        return g;
    }

    static void step(Game g, float seconds, boolean fire) {
        for (int i = 0; i < (int) (seconds * 60); i++) g.update(1 / 60f, 0, 0, 0, 0, fire);
    }

    public static void main(String[] a) {
        // Волны: состав растёт, камикадзе со 2-й волны, броненосцы с 3-й.
        Game g = new Game(1);
        g.start();
        check(g.wave == 1 && g.remaining() == 5, "волна 1: три солдата и два разведчика");
        int soldiers = 0;
        for (Enemies.Drone e : g.drones) if (e.soldier()) soldiers++;
        check(soldiers == 3, "солдаты выходят на маршруты сразу");
        g.enemies.startWave(3);
        check(g.enemies.toSpawn() == 4 + 1 + 2, "волна 3: 4 разведчика, 1 броненосец, 2 камикадзе");

        // Спавн: враги появляются у края и не ближе 12 к игроку.
        g = new Game(2);
        g.start();
        for (int i = 0; i < 120 && g.drones.isEmpty(); i++) g.update(1 / 60f, 0, 0, 0, 0, false);
        boolean far = !g.drones.isEmpty();
        for (Enemies.Drone d : g.drones) {
            float dx = d.x - g.px, dz = d.z - g.pz;
            if (dx * dx + dz * dz < 100) far = false;
        }
        check(far, "враги появляются вдали от игрока");
        check(g.drones.size() <= g.enemies.aliveLimit(), "не больше лимита одновременно");

        // Стрельба игрока убивает разведчика перед ним.
        g = playing();
        g.thirdPerson = false;
        Enemies.Drone d = g.enemies.addForTest(0, Game.EYE, -4, Enemies.SCOUT);
        step(g, 1.5f, true);
        check(!g.drones.contains(d) && g.score >= 10 && g.kills == 1, "пули убивают разведчика");

        // В виде от третьего лица тоже попадаем.
        g = playing();
        g.thirdPerson = true;
        d = g.enemies.addForTest(0, 2.2f, -6, Enemies.SCOUT);
        step(g, 1.5f, true);
        check(!g.drones.contains(d), "попадание из вида от третьего лица");

        // Броненосец крепче: за 3 выстрела не умирает.
        g = playing();
        g.thirdPerson = false;
        d = g.enemies.addForTest(0, Game.EYE, -5, Enemies.HEAVY);
        for (int i = 0; i < 3; i++) g.enemies.hit(d, 1);
        check(g.drones.contains(d) && d.hp == d.maxHp - 3, "броненосец держит 3 попадания");

        // Укрытие: дрон за колонной не стреляет (не видит игрока).
        g = playing();
        g.px = 8; g.pz = -5.5f; // перед колонной (8,-8) со стороны +z
        Enemies.Drone hidden = g.enemies.addForTest(8, 1.6f, -11, Enemies.SCOUT);
        check(!g.enemies.canSee(hidden), "колонна закрывает игрока от дрона");
        Enemies.Drone open = g.enemies.addForTest(0, 1.6f, -5.5f, Enemies.SCOUT);
        check(g.enemies.canSee(open), "без препятствия дрон видит игрока");

        // Вражеский выстрел ранит игрока.
        g = playing();
        d = g.enemies.addForTest(0, 1.6f, 0, Enemies.SCOUT);
        d.fireT = 0.01f;
        int hp0 = g.hp;
        step(g, 2f, false);
        check(g.hp < hp0 && g.damageFlash >= 0, "вражеский заряд снимает здоровье");

        // Камикадзе долетает и взрывается.
        g = playing();
        d = g.enemies.addForTest(0, 2.2f, 0, Enemies.DIVER);
        g.enemies.addForTest(-18, 2f, -18, Enemies.SCOUT); // чтобы волна не закончилась
        hp0 = g.hp;
        for (int i = 0; i < 360 && g.drones.contains(d); i++) g.update(1 / 60f, 0, 0, 0, 0, false);
        check(!g.drones.contains(d) && g.hp == hp0 - 15, "камикадзе взрывается рядом с игроком");

        // Враги не залезают в препятствия и не вылетают за арену.
        g = new Game(3);
        g.start();
        boolean ok = true;
        for (int i = 0; i < 60 * 40; i++) {
            g.update(1 / 60f, (float) Math.sin(i * 0.01), (float) Math.cos(i * 0.013), 0.01f, 0, i % 3 == 0);
            if (g.state == Game.OVER) { g.stateT = 2; g.tap(); }
            for (Enemies.Drone e : g.drones) {
                if (Math.abs(e.x) > Game.ARENA || Math.abs(e.z) > Game.ARENA) ok = false;
                for (Game.Box b : g.boxes)
                    if (e.y < b.h && e.x > b.x0 && e.x < b.x1 && e.z > b.z0 && e.z < b.z1) ok = false;
            }
        }
        check(ok, "40 секунд игры: враги в пределах арены и вне препятствий");

        // Волна заканчивается, когда все враги убиты, и начинается следующая.
        g = playing();
        g.enemies.addForTest(0, Game.EYE, -4, Enemies.SCOUT);
        g.thirdPerson = false;
        step(g, 2f, true);
        check(g.state == Game.BETWEEN, "после зачистки пауза между волнами");
        step(g, Game.BETWEEN_TIME + 0.2f, false);
        check(g.state == Game.PLAYING && g.wave == 2, "дальше волна 2");

        // Солдат спиной к игроку не замечает его и не стреляет.
        g = playing();
        g.px = 0; g.pz = 0;
        Enemies.Drone so = g.enemies.addSoldier(new float[]{0, -12}, 0);
        so.yaw = 0; // смотрит в -Z, игрок у него за спиной
        g.enemies.addForTest(-18, 2f, -18, Enemies.SCOUT);
        step(g, 5f, false);
        int enemyShots = 0;
        for (Game.Shot sh : g.shots) if (sh.enemy) enemyShots++;
        check(so.mode == Enemies.PATROL && g.hp == Game.MAX_HP && enemyShots == 0, "солдат не стреляет, пока не увидел");

        // Солдат лицом к игроку на открытом месте замечает его и стреляет.
        g = playing();
        g.px = 0; g.pz = 0;
        so = g.enemies.addSoldier(new float[]{0, -10}, 0);
        so.yaw = (float) Math.PI; // смотрит в +Z, на игрока
        float seenAt = -1;
        for (int i = 0; i < 60 * 6; i++) {
            g.update(1 / 60f, 0, 0, 0, 0, false);
            if (seenAt < 0 && so.mode == Enemies.ALERT) seenAt = i / 60f;
        }
        check(seenAt > 0.2f && seenAt < 2f, "солдат замечает игрока не мгновенно, но быстро: " + seenAt);
        check(g.hp < Game.MAX_HP, "заметив, солдат стреляет и попадает");

        // Колонна закрывает игрока: солдат смотрит прямо на него, но не видит.
        g = playing();
        g.px = 8; g.pz = -5.5f;
        so = g.enemies.addSoldier(new float[]{8, -11}, 0);
        so.yaw = (float) Math.PI; // смотрит в +Z
        step(g, 4f, false);
        check(so.mode != Enemies.ALERT && g.hp == Game.MAX_HP, "за колонной игрока не видно");

        // Выстрел рядом слышно: солдат настораживается и поворачивается.
        g = playing();
        g.px = 0; g.pz = 0; g.yaw = (float) Math.PI; // игрок смотрит в +Z, стреляет в сторону
        so = g.enemies.addSoldier(new float[]{0, -9}, 0);
        so.yaw = 0;
        g.update(1 / 60f, 0, 0, 0, 0, true);
        check(so.mode == Enemies.SUSPICIOUS, "солдат слышит выстрел рядом");
        step(g, 2f, false);
        check(Math.abs(Math.sin(so.yaw)) < 0.3 && Math.cos(so.yaw) < 0, "и поворачивается на звук");

        // Раненый солдат сразу поднимает тревогу.
        g = playing();
        so = g.enemies.addSoldier(new float[]{15, 15}, 0);
        g.enemies.hit(so, 1);
        check(so.mode == Enemies.ALERT, "попадание поднимает тревогу");

        // Долгий прогон без исключений.
        g = new Game(7);
        g.start();
        for (int i = 0; i < 60 * 180; i++) {
            g.update(1 / 60f, (float) Math.sin(i * 0.02), 1, (float) Math.sin(i * 0.005) * 0.03f, 0, true);
            if (g.state == Game.OVER) { g.stateT = 2; g.tap(); }
        }
        check(true, "3 минуты игры без ошибок");

        System.out.println("Тесты врагов: прошло " + passed + ", упало " + failed);
        if (failed > 0) System.exit(1);
    }
}
