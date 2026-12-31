package io.github.vitalya2078.dronearena;

/** Рисует интерфейс поверх мира через Pen, поэтому не зависит от Android. */
final class Hud {
    interface Pen {
        void rect(float x0, float y0, float x1, float y1, float round, int argb);
        void circle(float x, float y, float r, int argb);
        void ring(float x, float y, float r, float width, int argb);
        void line(float x0, float y0, float x1, float y1, float width, int argb);
        /** align: -1 слева, 0 по центру, 1 справа; y — базовая линия. */
        void text(String s, float x, float y, float size, int argb, int align, boolean bold);
        /** Залитый многоугольник: n чисел x,y подряд. */
        void poly(float[] xy, int n, int argb);
        /** Цвет по краям экрана, прозрачный в середине. */
        void vignette(float w, float h, int argb);
    }

    static final int WHITE = 0xFFF4F6FB, CYAN = 0xFF46DDF2, ORANGE = 0xFFFF9442, RED = 0xFFFF4B5C, DIM = 0xB0C9CEDF;
    private static final int GLASS = 0x590E1020;

    static void draw(Pen p, Game g, Controls c) {
        float w = c.w, h = c.h, u = h / 100f;
        if (g.state == Game.MENU) { menu(p, g, c, w, h, u); return; }
        if (g.damageFlash > 0) p.vignette(w, h, alpha(RED, g.damageFlash * 0.65f));
        if (g.state == Game.OVER || g.state == Game.WIN) { over(p, g, c, w, h, u); return; }

        if (g.hp <= 30) p.vignette(w, h, alpha(RED, 0.22f + 0.1f * (float) Math.sin(g.time * 6)));
        boolean island = g.level.id == Level.ISLAND;
        status(p, g, w, u);
        if (island) map(p, g, u * 18, u * 32, u * 13);
        if (c.isPaused()) {
            p.rect(0, 0, w, h, 0, 0x99080A16);
            p.text("ПАУЗА", w / 2, h * 0.48f, u * 13, WHITE, 0, true);
            p.text("Коснись экрана, чтобы продолжить", w / 2, h * 0.60f, u * 5, DIM, 0, false);
            menuButton(p, c, u);
            quality(p, c, u);
            return;
        }
        crosshair(p, g, w / 2, h / 2, u);
        if (island) goal(p, g, c, w, h, u);
        buttons(p, g, c, u);
        shaded(p, Math.round(Gfx.fps) + " к/с", c.pauseX, c.pauseY + u * 9.5f, u * 3, WHITE, 0, u * 0.6f);
        if (g.noteT > 0) return; // сообщение важнее заголовка патруля
        if (g.state == Game.BETWEEN) {
            banner(p, island ? "ГОРОДОК ЗАЧИЩЕН" : "ВОЛНА " + g.wave + " ОТБИТА", "+" + 50 * g.wave + (island ? " очков, скоро новый патруль" : " очков"), w, h, u, 1);
        } else if (g.stateT < 3) {
            banner(p, island ? "ПАТРУЛЬ " + g.wave : "ВОЛНА " + g.wave, island ? g.wave == 1 ? "Собери " + Game.NEED + " ящиков и беги к эвакуации" : "Прибыло подкрепление" : "Сбей всех дронов", w, h, u, Math.min(1, (3 - g.stateT) * 2));
        }
    }

    private static void status(Pen p, Game g, float w, float u) {
        float x = u * 5, y = u * 5, bw = u * 46;
        int col = g.hp > 60 ? CYAN : g.hp > 30 ? ORANGE : RED;
        p.rect(x, y, x + bw, y + u * 5, u * 2.5f, GLASS);
        float f = bw * g.hp / Game.MAX_HP;
        if (g.hp > 0) p.rect(x, y, x + Math.max(f, u * 5), y + u * 5, u * 2.5f, col);
        shaded(p, g.hp + "", x + bw + u * 2.5f, y + u * 4.4f, u * 5.4f, WHITE, -1, u);
        if (g.armor > 0) {
            p.rect(x, y + u * 5.5f, x + bw, y + u * 6.7f, u * 0.6f, GLASS);
            p.rect(x, y + u * 5.5f, x + bw * g.armor / Game.MAX_ARMOR, y + u * 6.7f, u * 0.6f, 0xFF5AA2FF);
        }
        p.rect(x, y + u * 7, x + bw, y + u * 13.4f, u * 2, GLASS);
        p.text(g.level.id == Level.ISLAND ? "Ящики " + g.supplies + "/" + Game.NEED + "  Солдат: " + g.remaining() : "Волна " + g.wave + "   Дронов: " + g.remaining(), x + u * 2, y + u * 11.7f, u * (g.level.id == Level.ISLAND ? 4f : 4.4f), WHITE, -1, false);
        shaded(p, g.score + "", w / 2, u * 10.5f, u * 8.5f, WHITE, 0, u);
    }

    /** Текст с тенью: читается и на облаках, и на ночном небе. */
    private static void shaded(Pen p, String s, float x, float y, float size, int argb, int align, float u) {
        p.text(s, x + u * 0.35f, y + u * 0.35f, size, 0x99101628, align, true);
        p.text(s, x, y, size, argb, align, true);
    }

    /** Патроны, сообщение, стрелка к эвакуации и обратный отсчёт. */
    private static void goal(Pen p, Game g, Controls c, float w, float h, float u) {
        int col = g.ammo > 30 ? WHITE : g.ammo > 0 ? ORANGE : RED;
        float ax = c.fireX - c.fireR - u * 13, ay = c.fireY + c.fireR;
        p.rect(ax - u * 8.5f, ay - u * 8, ax + u * 8.5f, ay, u * 2.5f, 0x80101628);
        p.text(g.ammo + "", ax, ay - u * 3.2f, u * 5.4f, col, 0, true);
        p.text("патроны", ax, ay - u * 0.9f, u * 2.6f, WHITE, 0, false);
        if (g.noteT > 0) {
            float a = Math.min(1, g.noteT * 2);
            p.rect(w / 2 - u * 46, h * 0.255f, w / 2 + u * 46, h * 0.345f, u * 3, alpha(0x99101628, a));
            p.text(g.note, w / 2, h * 0.318f, u * 5, alpha(WHITE, a), 0, true);
        }
        if (!g.evacOpen) return;
        float dx = g.evacX - g.px, dz = g.evacZ - g.pz, d = (float) Math.sqrt(dx * dx + dz * dz);
        float y = u * 18;
        p.rect(w / 2 - u * 25, y - u * 4.2f, w / 2 + u * 25, y + u * 4.2f, u * 4, 0xB3125A33);
        if (d < Game.EVAC_R) {
            p.text("Держись! " + (int) Math.ceil(Math.max(0, Game.EVAC_TIME - g.evacT)), w / 2, y + u * 1.9f, u * 5.4f, WHITE, 0, true);
            return;
        }
        p.text("Эвакуация: " + Math.round(d) + " м", w / 2 + u * 4, y + u * 1.7f, u * 4.6f, WHITE, 0, true);
        // Стрелка: вверх — прямо по взгляду, вправо — направо.
        float s = (float) Math.sin(g.yaw), k = (float) Math.cos(g.yaw);
        arrow(p, w / 2 - u * 20.5f, y, u * 2.7f, (dx * k - dz * s) / d, (-dx * s - dz * k) / d, WHITE);
    }

    private static void arrow(Pen p, float x, float y, float r, float right, float fwd, int argb) {
        PTS[0] = x + right * r; PTS[1] = y - fwd * r;
        PTS[2] = x + (-right * 0.75f + fwd * 0.75f) * r; PTS[3] = y + (fwd * 0.75f + right * 0.75f) * r;
        PTS[4] = x + (-right * 0.75f - fwd * 0.75f) * r; PTS[5] = y + (fwd * 0.75f - right * 0.75f) * r;
        p.poly(PTS, 6, argb);
    }

    private static final float[] SHORE = new float[96], PTS = new float[96];
    static { // берег острова, один раз
        for (int i = 0; i < 48; i++) {
            double a = Math.PI * 2 * i / 48;
            SHORE[i * 2] = (float) Math.cos(a) * Level.shore(a); SHORE[i * 2 + 1] = (float) Math.sin(a) * Level.shore(a);
        }
    }

    /** Мини-карта: север сверху, видны дома, игрок и солдаты, которые что-то заметили. */
    private static void map(Pen p, Game g, float cx, float cy, float r) {
        float k = r / 92;
        p.circle(cx, cy, r, 0x8C1B4A66);
        for (int i = 0; i < 96; i += 2) { PTS[i] = cx + SHORE[i] * k; PTS[i + 1] = cy + SHORE[i + 1] * k; }
        p.poly(PTS, 96, 0xB37FA05A);
        p.rect(cx - 48 * k, cy - 3.5f * k, cx + 48 * k, cy + 3.5f * k, 0, 0xB3D8CDB2);
        p.rect(cx - 3 * k, cy - 43 * k, cx + 3 * k, cy + 90 * k, 0, 0xB3D8CDB2);
        java.util.ArrayList<float[]> hs = g.level.houses;
        for (int i = 0; i < hs.size(); i++) {
            float[] q = hs.get(i);
            p.rect(cx + q[0] * k, cy + q[1] * k, cx + q[2] * k, cy + q[3] * k, 0, 0xE6503A36);
        }
        p.circle(cx + 45 * k, cy + 36 * k, r * 0.045f, WHITE); // маяк
        for (int i = 0; i < g.crates.size(); i++) { // ящики видны только поблизости
            Game.Crate q = i < g.crates.size() ? g.crates.get(i) : null;
            if (q == null || q.open || Math.hypot(q.x - g.px, q.z - g.pz) > 38) continue;
            p.circle(cx + q.x * k, cy + q.z * k, r * 0.055f, 0xFFFFD34D);
        }
        if (g.evacOpen) {
            float e = r * (0.08f + 0.04f * (float) Math.sin(g.time * 5));
            p.circle(cx + g.evacX * k, cy + g.evacZ * k, e, 0xFF3DF07A);
            p.ring(cx + g.evacX * k, cy + g.evacZ * k, e, r * 0.03f, WHITE);
        }
        p.ring(cx, cy, r, r * 0.05f, 0x99FFFFFF);
        for (int i = g.drones.size() - 1; i >= 0; i--) {
            Enemies.Drone d = i < g.drones.size() ? g.drones.get(i) : null;
            if (d != null && d.mode != Enemies.PATROL)
                p.circle(cx + d.x * k, cy + d.z * k, r * 0.06f, d.mode == Enemies.ALERT ? RED : ORANGE);
        }
        float s = (float) Math.sin(g.yaw), c = (float) Math.cos(g.yaw), x = cx + g.px * k, y = cy + g.pz * k, a = r * 0.13f;
        PTS[0] = x - s * a; PTS[1] = y - c * a;
        PTS[2] = x + s * a * 0.6f - c * a * 0.6f; PTS[3] = y + c * a * 0.6f + s * a * 0.6f;
        PTS[4] = x + s * a * 0.6f + c * a * 0.6f; PTS[5] = y + c * a * 0.6f - s * a * 0.6f;
        p.poly(PTS, 6, WHITE);
    }

    private static void menuButton(Pen p, Controls c, float u) {
        p.rect(c.menuX - c.menuW / 2, c.menuY - c.menuH / 2, c.menuX + c.menuW / 2, c.menuY + c.menuH / 2, u * 3, 0xCC232A48);
        p.text("Выйти в меню", c.menuX, c.menuY + u * 1.8f, u * 5, WHITE, 0, true);
    }

    private static void crosshair(Pen p, Game g, float x, float y, float u) {
        int col = g.aimOnEnemy ? RED : 0xE6FFFFFF;
        float a = u * (1.5f + g.recoil * 0.9f), b = a + u * 2;
        for (int pass = 0; pass < 2; pass++) { // тёмная обводка, чтобы читалось на небе
            float t = u * (pass == 0 ? 1.0f : 0.5f);
            int k = pass == 0 ? 0x66000000 : col;
            p.line(x - b, y, x - a, y, t, k); p.line(x + a, y, x + b, y, t, k);
            p.line(x, y - b, x, y - a, t, k); p.line(x, y + a, x, y + b, t, k);
        }
        p.circle(x, y, u * 0.4f, col);
    }

    private static void buttons(Pen p, Game g, Controls c, float u) {
        // Джойстик
        float bx = c.stickOn ? c.baseX : c.stickX, by = c.stickOn ? c.baseY : c.stickY;
        p.circle(bx, by, c.stickR, 0x2EFFFFFF);
        p.ring(bx, by, c.stickR, u * 0.6f, c.stickOn ? 0xCC46DDF2 : 0x66FFFFFF);
        p.circle(bx + c.moveX * c.stickR * 0.62f, by - c.moveY * c.stickR * 0.62f, c.stickR * 0.42f,
                c.stickOn ? 0xE646DDF2 : 0x80FFFFFF);
        // Огонь
        boolean on = c.firing();
        float x = c.fireX, y = c.fireY, r = c.fireR * (on ? 0.94f : 1);
        p.circle(x, y, r, on ? 0xE6FF9442 : 0x8CFF7A2E);
        p.ring(x, y, r, u * 0.7f, 0xD9FFFFFF);
        p.ring(x, y, r * 0.38f, u * 0.8f, WHITE);
        for (int i = 0; i < 4; i++) {
            int dx = i == 0 ? 1 : i == 1 ? -1 : 0, dy = i == 2 ? 1 : i == 3 ? -1 : 0;
            p.line(x + dx * r * 0.22f, y + dy * r * 0.22f, x + dx * r * 0.62f, y + dy * r * 0.62f, u * 0.8f, WHITE);
        }
        // Вид
        p.circle(c.viewX, c.viewY, c.viewR, 0x73141830);
        p.ring(c.viewX, c.viewY, c.viewR, u * 0.5f, 0xB3FFFFFF);
        p.text(g.thirdPerson ? "3" : "1", c.viewX, c.viewY + u * 1.3f, u * 6.5f, WHITE, 0, true);
        p.text("ВИД", c.viewX, c.viewY + u * 4.8f, u * 2.9f, DIM, 0, true);
        // Пауза
        p.circle(c.pauseX, c.pauseY, c.pauseR, 0x73141830);
        p.line(c.pauseX - u * 1.2f, c.pauseY - u * 1.8f, c.pauseX - u * 1.2f, c.pauseY + u * 1.8f, u * 1.1f, WHITE);
        p.line(c.pauseX + u * 1.2f, c.pauseY - u * 1.8f, c.pauseX + u * 1.2f, c.pauseY + u * 1.8f, u * 1.1f, WHITE);
    }

    private static void banner(Pen p, String big, String small, float w, float h, float u, float a) {
        p.rect(w / 2 - u * 52, h * 0.18f, w / 2 + u * 52, h * 0.38f, u * 4, alpha(0x99101628, a));
        p.text(big, w / 2, h * 0.28f, u * 9, alpha(WHITE, a), 0, true);
        p.text(small, w / 2, h * 0.35f, u * 4.6f, alpha(ORANGE, a), 0, true);
    }

    private static void menu(Pen p, Game g, Controls c, float w, float h, float u) {
        p.vignette(w, h, 0xD9080A16);
        shaded(p, "ДРОН-АРЕНА", w / 2, h * 0.25f, u * 16, WHITE, 0, u);
        p.rect(w / 2 - u * 14, h * 0.29f, w / 2 + u * 14, h * 0.30f, 0, ORANGE);
        shaded(p, "Выбери, где сражаться", w / 2, h * 0.39f, u * 5.2f, WHITE, 0, u);
        card(p, c, c.islandX, "ОСТРОВ", "Заброшенный городок,", "припасы и эвакуация", g.bests[Level.ISLAND], 0xE61E6B7D, u);
        card(p, c, c.arenaX, "АРЕНА", "Волны дронов", "до последнего", g.bests[Level.ARENA], 0xE66B3A78, u);
        quality(p, c, u);
        p.rect(w / 2 - u * 42, h * 0.89f, w / 2 + u * 42, h * 0.965f, u * 2, 0x99101628);
        p.text("Слева джойстик, справа свайп — камера", w / 2, h * 0.94f, u * 4, WHITE, 0, false);
    }

    private static void quality(Pen p, Controls c, float u) {
        p.rect(c.gfxX - c.gfxW / 2, c.gfxY - c.gfxH / 2, c.gfxX + c.gfxW / 2, c.gfxY + c.gfxH / 2, u * 2.5f, 0xB3202A4A);
        String s = "Картинка: " + (Gfx.auto ? "авто, " + Gfx.name().toLowerCase() : Gfx.name().toLowerCase());
        p.text(s, c.gfxX, c.gfxY + u * 1.6f, u * 4.2f, WHITE, 0, true);
    }

    private static void card(Pen p, Controls c, float x, String name, String l1, String l2, int best, int argb, float u) {
        float x0 = x - c.cardW / 2, y0 = c.cardY - c.cardH / 2, y1 = c.cardY + c.cardH / 2;
        p.rect(x0, y0, x + c.cardW / 2, y1, u * 4, argb);
        p.rect(x0 + u * 5, y0 + u * 15, x0 + u * 15, y0 + u * 15.8f, 0, ORANGE);
        p.text(name, x0 + u * 5, y0 + u * 12, u * 9, WHITE, -1, true);
        p.text(l1, x0 + u * 5, y0 + u * 21.5f, u * 4.4f, WHITE, -1, false);
        p.text(l2, x0 + u * 5, y0 + u * 26.5f, u * 4.4f, WHITE, -1, false);
        p.text(best > 0 ? "Рекорд: " + best : "Рекорда пока нет", x0 + u * 5, y1 - u * 3.2f, u * 4, 0xFFFFD9A8, -1, true);
    }

    private static void over(Pen p, Game g, Controls c, float w, float h, float u) {
        boolean island = g.level.id == Level.ISLAND;
        p.rect(0, 0, w, h, 0, 0x8C080A16);
        p.text(g.state == Game.WIN ? "ЭВАКУАЦИЯ!" : island ? "ТЕБЯ НАШЛИ" : "АРЕНА ПАЛА", w / 2, h * 0.24f, u * 13, WHITE, 0, true);
        p.text("Очки: " + g.score, w / 2, h * 0.38f, u * 8, ORANGE, 0, true);
        p.text(island ? "Припасов собрано: " + g.supplies + ", побеждено солдат: " + g.kills : "Волна " + g.wave + ", сбито дронов: " + g.kills,
                w / 2, h * 0.47f, u * 5, DIM, 0, false);
        p.text(g.newBest ? "Новый рекорд!" : "Рекорд: " + g.best, w / 2, h * 0.55f, u * 5, CYAN, 0, true);
        if (g.stateT > 1) {
            p.text("Коснись, чтобы сыграть ещё", w / 2, h * 0.67f, u * 6, WHITE, 0, true);
            menuButton(p, c, u);
        }
    }

    static int alpha(int argb, float a) {
        return (Math.round((argb >>> 24) * Math.max(0, Math.min(1, a))) << 24) | (argb & 0xFFFFFF);
    }
}
