package io.github.vitalya2078.dronearena;

/** Проверки острова: маршруты, входы в дома, берег, солдаты. */
public final class IslandTest {
    static int n;
    static void ok(boolean c, String what) { n++; if (!c) throw new AssertionError(what); }
    static final int S = 400; // сетка 0,5 м
    static Game g;

    static boolean open(float x, float z, float r) {
        if (Level.inland(x, z) < Level.SHORE) return false;
        for (Game.Box b : g.boxes)
            if (b.y0 < Game.PLAYER_H && x > b.x0 - r && x < b.x1 + r && z > b.z0 - r && z < b.z1 + r) return false;
        return true;
    }

    public static void main(String[] a) {
        g = new Game(1); g.startOn(Level.ISLAND);
        System.out.println("  препятствий " + g.boxes.size() + ", украшений " + (g.level.deco.size() + g.level.props.size()));
        ok(g.level.id == Level.ISLAND && g.wave == 1 && g.drones.size() == 6, "первый патруль на месте");
        for (Enemies.Drone d : g.drones) ok(d.soldier() && Math.hypot(d.x - g.px, d.z - g.pz) > 25, "только солдаты и не рядом с игроком");

        int bad = 0;
        for (int k = 0; k < g.level.routes.size(); k++) {
            float[] r = g.level.routes.get(k);
            for (int i = 0; i < r.length; i += 2) {
                int j = (i + 2) % r.length;
                for (int t = 0; t <= 200; t++) {
                    float x = r[i] + (r[j] - r[i]) * t / 200, z = r[i + 1] + (r[j + 1] - r[i + 1]) * t / 200;
                    if (!open(x, z, 0.46f)) { bad++; System.out.printf("  маршрут %d: занято у %.1f %.1f%n", k, x, z); break; }
                }
            }
        }
        ok(bad == 0, "маршруты свободны");

        // Заливка от причала: до середины каждого дома и каждого маршрута можно дойти.
        boolean[] seen = new boolean[S * S];
        java.util.ArrayDeque<Integer> q = new java.util.ArrayDeque<>();
        q.add(cell(0, 50)); seen[cell(0, 50)] = true;
        while (!q.isEmpty()) {
            int c = q.poll(), x = c % S, z = c / S;
            int[] to = {c - 1, c + 1, c - S, c + S};
            if (x < 1 || z < 1 || x > S - 2 || z > S - 2) continue;
            for (int e : to) if (!seen[e] && open((e % S - S / 2) * 0.5f, (e / S - S / 2) * 0.5f, 0.45f)) { seen[e] = true; q.add(e); }
        }
        for (float[] h : g.level.houses) ok(seen[cell((h[0] + h[2]) / 2, (h[1] + h[3]) / 2)], "в дом можно войти: " + h[0] + " " + h[1]);
        for (float[] p : g.level.loot) {
            boolean near = false;
            for (int i = 0; i < 16; i++) near |= seen[cell(p[0] + (float) Math.cos(i * 0.39) , p[1] + (float) Math.sin(i * 0.39))];
            ok(near && open(p[0], p[1], 0.3f), "ящик стоит свободно и доступен: " + p[0] + " " + p[1]);
        }
        for (float[] p : g.level.evac) ok(p[1] > 80 || (seen[cell(p[0], p[1])] && open(p[0], p[1], 1.5f)), "эвакуация доступна: " + p[0] + " " + p[1]);
        for (float[] r : g.level.routes) ok(seen[cell(r[0], r[1])], "до маршрута можно дойти");

        // Игрок бегает как попало и остаётся на суше или причале, не внутри стен.
        java.util.Random rnd = new java.util.Random(3);
        g.enemies.clear();
        g.enemies.addForTest(0, 50, 0, Enemies.HEAVY); // чтобы патруль не сменился
        float far = 0;
        for (int i = 0; i < 60 * 240; i++) {
            if (i % 90 == 0) g.yaw = rnd.nextFloat() * 6.28f;
            g.hp = 100;
            g.update(1 / 60f, 0, 1, 0, 0, false);
            boolean pier = g.pz > 0 && Math.abs(g.px) <= Level.PIER_W + 0.01f && g.pz < Level.PIER_END;
            ok(pier || Level.inland(g.px, g.pz) > Level.SHORE - 0.3f, "не в море: " + g.px + " " + g.pz);
            for (Game.Box b : g.boxes)
                ok(b.y0 >= Game.PLAYER_H || !(g.px > b.x0 && g.px < b.x1 && g.pz > b.z0 && g.pz < b.z1), "не внутри стены");
            far = Math.max(far, Math.abs(g.px));
        }
        ok(far > 20, "по острову можно убежать далеко");

        // Солдаты без тревоги обходят маршруты и не стреляют.
        g = new Game(4); g.startOn(Level.ISLAND); g.px = 0; g.pz = 88;
        float[] walked = new float[g.drones.size()];
        for (int i = 0; i < 60 * 60; i++) {
            float[][] was = new float[walked.length][];
            for (int k = 0; k < walked.length; k++) was[k] = new float[]{g.drones.get(k).x, g.drones.get(k).z};
            g.px = 0; g.pz = 88;
            g.update(1 / 60f, 0, 0, 0, 0, false);
            for (int k = 0; k < walked.length; k++) walked[k] += Math.hypot(g.drones.get(k).x - was[k][0], g.drones.get(k).z - was[k][1]);
        }
        for (float w : walked) ok(w > 60, "солдат идёт по маршруту, прошёл " + w);
        ok(g.hp == 100 && g.shots.isEmpty(), "никто не стреляет по тому, кого не видит");

        // Стены домов закрывают обзор, открытая улица — нет.
        g.enemies.clear();
        g.px = -34; g.pz = -14;
        Enemies.Drone d = g.enemies.addSoldier(new float[]{-34, 24, -34, 0}, 0);
        d.x = -44.5f; d.z = -14.5f; d.yaw = -1.57f;
        g.px = -30.6f; g.pz = -10.2f;
        ok(!g.enemies.seesPlayer(d), "сквозь стену дома не видит");
        d.x = -20; d.z = 0; d.yaw = 1.57f; g.px = -34; g.pz = 0;
        ok(g.enemies.seesPlayer(d), "на улице видит");

        // Погоня: солдат потерял игрока и должен вернуться к обходу, а не упереться в дом навсегда.
        int stuck = 0, total = 0;
        for (int seed = 0; seed < 16; seed++) {
            g = new Game(seed); g.startOn(Level.ISLAND);
            for (Enemies.Drone e : g.drones) { // тревога у дальнего угла
                e.mode = Enemies.ALERT; e.aware = 1; e.lastX = -60 + seed * 8; e.lastZ = seed % 2 == 0 ? 33 : -33;
            }
            int m = g.drones.size(); int[] idx = new int[m]; boolean[] moved = new boolean[m];
            for (int i = 0; i < 60 * 100; i++) {
                g.px = 0; g.pz = 88; g.hp = 100;
                g.update(1 / 60f, 0, 0, 0, 0, false);
                // Период обхода около минуты, поэтому ищем любую смену точки, а не сравниваем концы.
                for (int k = 0; k < m; k++) {
                    Enemies.Drone e = g.drones.get(k);
                    if (i == 60 * 45) idx[k] = e.routeIdx;
                    if (i > 60 * 45 && e.mode == Enemies.PATROL && e.routeIdx != idx[k]) moved[k] = true;
                }
            }
            for (int k = 0; k < m; k++) { total++; if (!moved[k]) { stuck++; Enemies.Drone e = g.drones.get(k); System.out.printf("    застрял %.1f %.1f, режим %d, цель %.1f %.1f%n", e.x, e.z, e.mode, e.route[e.routeIdx*2], e.route[e.routeIdx*2+1]); } }
        }
        System.out.println("  после погони: застряли " + stuck + " из " + total);
        ok(stuck == 0, "солдаты возвращаются к обходу");
        rules();
        int wins = 0;
        for (int seed = 1; seed <= 12; seed++) wins += round(seed) ? 1 : 0;
        System.out.println("  бот прошёл остров: " + wins + " из 12");
        ok(wins >= 4, "остров проходим");
        System.out.println("IslandTest: " + n + " проверок прошли");
    }
    /** Патроны, броня, припасы, эвакуация, победа. */
    static void rules() {
        g = new Game(9);
        g.start(); g.update(0.016f, 0, 0, 0, 0, true);
        ok(g.ammo == -1 && g.crates.isEmpty(), "на арене патроны бесконечны и ящиков нет");
        g.startOn(Level.ISLAND);
        ok(g.ammo == Game.START_AMMO && g.crates.size() == Game.CRATES && !g.evacOpen, "начало раунда");
        g.enemies.clear(); g.enemies.addForTest(0, 50, 0, Enemies.HEAVY);
        g.update(0.016f, 0, 0, 0, 0, true);
        ok(g.ammo == Game.START_AMMO - 1, "выстрел тратит патрон");
        g.ammo = 0; int shots = g.shots.size();
        for (int i = 0; i < 20; i++) g.update(0.016f, 0, 0, 0, 0, true);
        ok(g.ammo == 0 && g.shots.size() <= shots, "без патронов не стреляет");
        g.armor = 10; g.hp = 100; g.damagePlayer(10);
        ok(g.armor == 4 && g.hp == 96, "броня забирает часть урона");
        for (int i = 0; i < Game.NEED; i++) {
            ok(!g.evacOpen && g.supplies == i, "эвакуации ещё нет");
            Game.Crate c = g.crates.get(i); g.px = c.x; g.pz = c.z; g.hp = 40; g.armor = 0; int had = g.ammo;
            g.update(0.016f, 0, 0, 0, 0, false);
            ok(c.open && (c.type == 0 ? g.ammo == Math.min(Game.MAX_AMMO, had + 30) : c.type == 1 ? g.hp == 90 : g.armor == 50), "ящик отдал содержимое");
            g.update(0.016f, 0, 0, 0, 0, false);
            ok(g.supplies == i + 1, "ящик открывается один раз");
        }
        ok(g.evacOpen && Math.hypot(g.evacX - g.px, g.evacZ - g.pz) > 40, "эвакуация открылась вдалеке");
        g.px = g.evacX; g.pz = g.evacZ;
        g.hp = 100; for (int i = 0; i < 60 * 5; i++) { g.hp = 100; g.update(1 / 60f, 0, 0, 0, 0, false); }
        ok(g.state != Game.WIN, "надо продержаться");
        g.hp = 100; for (int i = 0; i < 60 * 5; i++) { g.hp = 100; g.update(1 / 60f, 0, 0, 0, 0, false); }
        ok(g.state == Game.WIN && g.bests[Level.ISLAND] == g.score, "победа и рекорд");
        g.stateT = 2; g.tap();
        ok(g.state == Game.PLAYING && g.supplies == 0 && !g.evacOpen && g.armor == 0, "новый раунд с нуля");
    }

    /** Бот: идёт к ближайшему ящику, потом к эвакуации, отстреливается от тех, кого видит. */
    static boolean round(int seed) {
        g = new Game(seed); g.startOn(Level.ISLAND); g.thirdPerson = false;
        float[] path = null; int at = 0, i = 0, seen = 0; java.util.Random hand = new java.util.Random(seed); float ax = 0, ay = 0;
        for (; i < 60 * 600 && g.state != Game.OVER && g.state != Game.WIN; i++) {
            if (i % 30 == 0) {
                float tx = g.evacX, tz = g.evacZ;
                if (!g.evacOpen) {
                    double bd = 1e9;
                    for (Game.Crate c : g.crates) { double d = Math.hypot(c.x - g.px, c.z - g.pz); if (!c.open && d < bd) { bd = d; tx = c.x; tz = c.z; } }
                }
                if (Math.abs(g.px) < 1.8f && g.pz > 66) { path = new float[]{0, tz > 80 ? tz : 60}; at = 0; } // причал вне сетки
                else if (tz > 80 && Math.hypot(g.px, g.pz - 64) < 2) { path = new float[]{0, tz}; at = 0; }
                else { path = g.level.nav.path(g.px, g.pz, tx, tz > 80 ? 64 : tz); at = 0; }
            }
            float mx = 0, mz = 0;
            if (path != null) {
                while (at < path.length / 2 - 1 && Math.hypot(path[at * 2] - g.px, path[at * 2 + 1] - g.pz) < 0.5) at++;
                mx = path[at * 2] - g.px; mz = path[at * 2 + 1] - g.pz;
                double l = Math.hypot(mx, mz);
                if (l > 0.3) { mx /= l; mz /= l; } else mx = mz = 0;
            }
            Enemies.Drone t = null; double bd = 26;
            for (Enemies.Drone d : g.drones) {
                double q = Math.hypot(d.x - g.px, d.z - g.pz);
                float ex = (float) ((d.x - g.px) / q), ez = (float) ((d.z - g.pz) / q);
                if (q < bd && g.rayWorld(g.px, 1.6f, g.pz, ex, (float) (-0.5 / q), ez, (float) q) > q - 0.5) { bd = q; t = d; }
            }
            seen = t == null ? 0 : seen + 1;
            if (i % 12 == 0) { ax = (float) hand.nextGaussian() * 0.06f; ay = (float) hand.nextGaussian() * 0.04f; } // рука дрожит
            float dy = 0, dp = 0; boolean fire = false;
            if (seen > 36) { // заметил не сразу
                float wy = (float) Math.IEEEremainder(Math.atan2(-(t.x - g.px), -(t.z - g.pz)) - g.yaw + ax, 2 * Math.PI), wp = (float) Math.atan2(1 - 1.6, bd) - g.pitch + ay;
                dy = Game.clamp(wy, -0.035f, 0.035f); dp = Game.clamp(wp, -0.035f, 0.035f); // рука человека, не мгновенно
                fire = Math.abs(wy) < 0.12f;
            }
            float s = (float) Math.sin(g.yaw), c = (float) Math.cos(g.yaw);
            g.update(1 / 60f, mx * c - mz * s, -mx * s - mz * c, dy, dp, fire);
        }
        System.out.println("    раунд " + seed + ": " + (g.state == Game.WIN ? "победа" : g.state == Game.OVER ? "убит" : "время") + " за " + i / 60 + " с, припасов " + g.supplies + ", сбито " + g.kills + ", патронов " + g.ammo + ", здоровье " + g.hp);
        return g.state == Game.WIN;
    }

    static int cell(float x, float z) { return Math.round(z * 2 + S / 2) * S + Math.round(x * 2 + S / 2); }
}
