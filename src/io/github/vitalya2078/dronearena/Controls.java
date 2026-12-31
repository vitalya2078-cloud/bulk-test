package io.github.vitalya2078.dronearena;

/**
 * Касания экрана -> команды игре. Слева плавающий джойстик, свайп по остальному
 * экрану крутит камеру (в том числе пальцем, который держит «огонь»).
 * Пишет поток интерфейса, читает поток отрисовки, поэтому всё synchronized.
 */
final class Controls {
    static final int MAX_POINTERS = 16;
    private static final int NONE = 0, STICK = 1, LOOK = 2, FIRE = 3;
    /** Поворот за свайп длиной в высоту экрана, радианы. */
    private static final float SENS = 2.6f;
    private static final float DEAD = 0.12f;

    float w = 1, h = 1;
    // Раскладка (центры и радиусы), её же рисует Hud.
    float stickX, stickY, stickR, fireX, fireY, fireR, viewX, viewY, viewR, pauseX, pauseY, pauseR;
    /** Карточки режимов на заставке (центры по X) и кнопка «в меню» на паузе и после боя. */
    float cardW, cardH, islandX, arenaX, cardY, menuX, menuY, menuW, menuH;
    /** Кнопка качества картинки на заставке и на паузе. */
    float gfxX, gfxY, gfxW, gfxH;
    /** Где сейчас ручка джойстика, -1..1; baseX/baseY — его центр. */
    float baseX, baseY, moveX, moveY;
    boolean stickOn;

    private final int[] role = new int[MAX_POINTERS];
    private final float[] lx = new float[MAX_POINTERS], ly = new float[MAX_POINTERS];
    private float dYaw, dPitch;
    private boolean toggle, tap, firePulse, toMenu;
    private int pick = -1;
    private boolean paused;

    synchronized void resize(float w, float h) {
        this.w = w; this.h = h;
        stickR = h * 0.16f; stickX = h * 0.32f; stickY = h * 0.70f;
        fireR = h * 0.125f; fireX = w - h * 0.27f; fireY = h * 0.70f;
        viewR = h * 0.075f; viewX = w - h * 0.13f; viewY = h * 0.42f;
        pauseR = h * 0.05f; pauseX = w - h * 0.10f; pauseY = h * 0.10f;
        cardW = Math.min(w * 0.36f, h * 0.68f); cardH = h * 0.36f; cardY = h * 0.66f;
        islandX = w / 2 - cardW * 0.53f; arenaX = w / 2 + cardW * 0.53f;
        menuW = h * 0.40f; menuH = h * 0.12f; menuX = w / 2; menuY = h * 0.80f;
        gfxW = h * 0.54f; gfxH = h * 0.09f; gfxX = w - gfxW / 2 - h * 0.05f; gfxY = h * 0.09f;
        reset();
    }

    private static boolean box(float x, float y, float cx, float cy, float w, float h) {
        return Math.abs(x - cx) <= w / 2 && Math.abs(y - cy) <= h / 2;
    }

    /** @param state состояние игры: от него зависит, что значит касание */
    synchronized void down(int id, float x, float y, int state) {
        if (id < 0 || id >= MAX_POINTERS) return;
        role[id] = NONE;
        lx[id] = x; ly[id] = y;
        if ((paused || state == Game.MENU) && box(x, y, gfxX, gfxY, gfxW, gfxH)) { nextQuality(); return; }
        if (paused) {
            paused = false;
            if (box(x, y, menuX, menuY, menuW, menuH)) toMenu = true;
            return;
        }
        if (state == Game.MENU) {
            if (box(x, y, islandX, cardY, cardW, cardH)) pick = Level.ISLAND;
            else if (box(x, y, arenaX, cardY, cardW, cardH)) pick = Level.ARENA;
            return;
        }
        if (state == Game.OVER || state == Game.WIN) {
            if (box(x, y, menuX, menuY, menuW, menuH)) toMenu = true; else tap = true;
            return;
        }
        if (in(x, y, pauseX, pauseY, pauseR * 1.5f)) { pause(); return; }
        if (in(x, y, viewX, viewY, viewR * 1.25f)) { toggle = true; return; }
        if (in(x, y, fireX, fireY, fireR * 1.25f)) { role[id] = FIRE; firePulse = true; return; }
        if (!stickOn && x < w * 0.4f && y > h * 0.3f) {
            role[id] = STICK;
            stickOn = true;
            baseX = Math.max(stickR, x); baseY = Math.min(h - stickR, y);
            stick(x, y);
            return;
        }
        role[id] = LOOK;
    }

    /** Авто → низкое → среднее → высокое → авто. */
    private static void nextQuality() {
        if (Gfx.auto) Gfx.set(Gfx.LOW, false);
        else if (Gfx.quality == Gfx.HIGH) Gfx.set(Gfx.MEDIUM, true);
        else Gfx.set(Gfx.quality + 1, false);
    }

    synchronized void move(int id, float x, float y) {
        if (id < 0 || id >= MAX_POINTERS) return;
        if (role[id] == STICK) stick(x, y);
        else if (role[id] == LOOK || role[id] == FIRE) {
            dYaw -= (x - lx[id]) / h * SENS;
            dPitch -= (y - ly[id]) / h * SENS;
        }
        lx[id] = x; ly[id] = y;
    }

    synchronized void up(int id) {
        if (id < 0 || id >= MAX_POINTERS) return;
        if (role[id] == STICK) { stickOn = false; moveX = moveY = 0; }
        role[id] = NONE;
    }

    synchronized void reset() {
        java.util.Arrays.fill(role, NONE);
        stickOn = false; moveX = moveY = 0; dYaw = dPitch = 0; firePulse = false;
    }

    synchronized void pause() { reset(); paused = true; }
    synchronized boolean isPaused() { return paused; }

    private static boolean in(float x, float y, float cx, float cy, float r) {
        return (x - cx) * (x - cx) + (y - cy) * (y - cy) <= r * r;
    }

    private void stick(float x, float y) {
        float dx = (x - baseX) / stickR, dy = (baseY - y) / stickR;
        float l = (float) Math.sqrt(dx * dx + dy * dy);
        if (l < DEAD) { moveX = moveY = 0; return; }
        float k = Math.min(1, (l - DEAD) / (1 - DEAD)) / l;
        moveX = dx * k; moveY = dy * k;
    }

    synchronized boolean firing() {
        for (int i = 0; i < MAX_POINTERS; i++) if (role[i] == FIRE) return true;
        return false;
    }

    /** Применить накопленный ввод и сделать шаг игры. Вызывает поток отрисовки. */
    void step(Game g, float dt) {
        float mx, my, yaw, pitch;
        boolean fire;
        synchronized (this) {
            if (toMenu) { toMenu = false; if ((g.state != Game.OVER && g.state != Game.WIN) || g.stateT > 1) g.openMenu(g.level.id); }
            if (pick >= 0) { if (g.state == Game.MENU) g.startOn(pick); pick = -1; }
            if (tap) { tap = false; g.tap(); }
            if (toggle) { toggle = false; g.toggleView(); }
            if (paused) return;
            mx = moveX; my = moveY; yaw = dYaw; pitch = dPitch;
            dYaw = dPitch = 0;
            fire = firing() || firePulse; // короткий тычок между кадрами тоже стреляет
            firePulse = false;
        }
        g.update(dt, mx, my, yaw, pitch, fire);
    }
}
