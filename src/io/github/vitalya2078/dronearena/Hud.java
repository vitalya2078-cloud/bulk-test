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
        /** Цвет по краям экрана, прозрачный в середине. */
        void vignette(float w, float h, int argb);
    }

    static final int WHITE = 0xFFF4F6FB, CYAN = 0xFF46DDF2, ORANGE = 0xFFFF9442, RED = 0xFFFF4B5C, DIM = 0xB0C9CEDF;
    private static final int GLASS = 0x590E1020;

    static void draw(Pen p, Game g, Controls c) {
        float w = c.w, h = c.h, u = h / 100f;
        if (g.state == Game.MENU) { menu(p, g, w, h, u); return; }
        if (g.damageFlash > 0) p.vignette(w, h, alpha(RED, g.damageFlash * 0.65f));
        if (g.state == Game.OVER) { over(p, g, w, h, u); return; }

        if (g.hp <= 30) p.vignette(w, h, alpha(RED, 0.22f + 0.1f * (float) Math.sin(g.time * 6)));
        status(p, g, w, u);
        if (c.isPaused()) {
            p.rect(0, 0, w, h, 0, 0x99080A16);
            p.text("ПАУЗА", w / 2, h * 0.48f, u * 13, WHITE, 0, true);
            p.text("Коснись экрана, чтобы продолжить", w / 2, h * 0.60f, u * 5, DIM, 0, false);
            return;
        }
        crosshair(p, g, w / 2, h / 2, u);
        buttons(p, g, c, u);
        if (g.state == Game.BETWEEN) {
            banner(p, "ВОЛНА " + g.wave + " ОТБИТА", "+" + 50 * g.wave + " очков", w, h, u, 1);
        } else if (g.stateT < 2) {
            banner(p, "ВОЛНА " + g.wave, "Сбей всех дронов", w, h, u, Math.min(1, (2 - g.stateT) * 2));
        }
    }

    private static void status(Pen p, Game g, float w, float u) {
        float x = u * 5, y = u * 5, bw = u * 46;
        int col = g.hp > 60 ? CYAN : g.hp > 30 ? ORANGE : RED;
        p.rect(x, y, x + bw, y + u * 5, u * 2.5f, GLASS);
        float f = bw * g.hp / Game.MAX_HP;
        if (g.hp > 0) p.rect(x, y, x + Math.max(f, u * 5), y + u * 5, u * 2.5f, col);
        p.text(g.hp + "", x + bw + u * 2.5f, y + u * 4.4f, u * 5.4f, WHITE, -1, true);
        p.rect(x, y + u * 7, x + bw, y + u * 13.4f, u * 2, GLASS);
        p.text("Волна " + g.wave + "   Дронов: " + g.remaining(), x + u * 2, y + u * 11.7f, u * 4.4f, WHITE, -1, false);
        p.text(g.score + "", w / 2, u * 10.5f, u * 8.5f, WHITE, 0, true);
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
        p.text(big, w / 2, h * 0.28f, u * 9, alpha(WHITE, a), 0, true);
        p.text(small, w / 2, h * 0.35f, u * 4.6f, alpha(ORANGE, a), 0, true);
    }

    private static void menu(Pen p, Game g, float w, float h, float u) {
        p.vignette(w, h, 0xD9080A16);
        p.text("ДРОН-АРЕНА", w / 2, h * 0.25f, u * 16, WHITE, 0, true);
        p.rect(w / 2 - u * 14, h * 0.29f, w / 2 + u * 14, h * 0.30f, 0, ORANGE);
        p.rect(w / 2 - u * 52, h * 0.79f, w / 2 + u * 52, h * 0.955f, u * 4, 0x8C0E1020);
        float k = 0.65f + 0.35f * (float) Math.sin(g.time * 3);
        p.text("Коснись экрана, чтобы начать", w / 2, h * 0.86f, u * 6, alpha(WHITE, k), 0, true);
        p.text("Слева джойстик, справа свайп — камера", w / 2, h * 0.93f, u * 4, DIM, 0, false);
        if (g.best > 0) p.text("Рекорд: " + g.best, w / 2, h * 0.37f, u * 5, CYAN, 0, true);
    }

    private static void over(Pen p, Game g, float w, float h, float u) {
        p.rect(0, 0, w, h, 0, 0x8C080A16);
        p.text("АРЕНА ПАЛА", w / 2, h * 0.30f, u * 13, WHITE, 0, true);
        p.text("Очки: " + g.score, w / 2, h * 0.46f, u * 8, ORANGE, 0, true);
        p.text("Волна " + g.wave + ", сбито дронов: " + g.kills, w / 2, h * 0.56f, u * 5, DIM, 0, false);
        p.text(g.newBest ? "Новый рекорд!" : "Рекорд: " + g.best, w / 2, h * 0.65f, u * 5, CYAN, 0, true);
        if (g.stateT > 1) p.text("Коснись, чтобы сыграть ещё", w / 2, h * 0.84f, u * 6, WHITE, 0, true);
    }

    static int alpha(int argb, float a) {
        return (Math.round((argb >>> 24) * Math.max(0, Math.min(1, a))) << 24) | (argb & 0xFFFFFF);
    }
}
