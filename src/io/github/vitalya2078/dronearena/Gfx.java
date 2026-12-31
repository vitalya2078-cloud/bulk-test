package io.github.vitalya2078.dronearena;

/**
 * Качество картинки и замер кадров (зона Claude Duet, см. HANDOFF.md).
 * LOW — картинка как в 0.2, без постобработки. MEDIUM — кадр в текстуру, сглаживание FXAA,
 * цветокоррекция. HIGH — дальше сюда добавляются дорогие эффекты.
 * При auto игра сама снижает качество, если кадров меньше 42 в секунду три секунды подряд.
 * Поля для меню и HUD: Gfx.fps, Gfx.quality, Gfx.name(), Gfx.cycle(), Gfx.auto.
 */
final class Gfx {
    static final int LOW = 0, MEDIUM = 1, HIGH = 2;
    static final String[] NAMES = {"Низкое", "Среднее", "Высокое"};

    /** Текущее качество. Для проверок без телефона: -Ddronearena.gfx=0|1|2. */
    static int quality = start();
    /** Снижать качество само при просадке кадров; ручной выбор выключает. */
    static boolean auto = true;
    /** Кадров в секунду, усреднено за полсекунды. */
    static float fps = 60;

    private static float acc, slowT;
    private static int frames;

    private Gfx() { }

    private static int start() {
        String p = System.getProperty("dronearena.gfx");
        if (p != null && p.length() == 1 && p.charAt(0) >= '0' && p.charAt(0) <= '2') return p.charAt(0) - '0';
        return MEDIUM;
    }

    static String name() { return NAMES[quality]; }

    /** Переключить по кругу (кнопка в меню). Ручной выбор выключает автоснижение. */
    static void cycle() { quality = (quality + 1) % 3; auto = false; slowT = 0; }

    static void set(int q, boolean automatic) { quality = Math.max(LOW, Math.min(HIGH, q)); auto = automatic; slowT = 0; }

    /** Постобработка включена на среднем и высоком. */
    static boolean post() { return quality >= MEDIUM; }

    /** Вызывать раз в кадр с настоящей длительностью кадра в секундах. */
    static void frame(float dt) {
        if (dt <= 0 || dt > 1f) return; // загрузка карты и сворачивание не считаем
        acc += dt;
        frames++;
        if (acc < 0.5f) return;
        fps = frames / acc;
        acc = 0;
        frames = 0;
        if (!auto || quality == LOW) { slowT = 0; return; }
        slowT = fps < 42f ? slowT + 0.5f : 0;
        if (slowT >= 3f) { quality--; slowT = 0; }
    }
}
