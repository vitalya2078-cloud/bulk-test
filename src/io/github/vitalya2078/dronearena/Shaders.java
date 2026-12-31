package io.github.vitalya2078.dronearena;

/** Шейдеры GLSL ES 1.00. Те же строки использует предпросмотр в браузере (tests/preview.mjs). */
final class Shaders {
    static final String PREC =
        "#ifdef GL_FRAGMENT_PRECISION_HIGH\nprecision highp float;\n#else\nprecision mediump float;\n#endif\n";

    static final String WORLD_V =
        "attribute vec3 aPos;\nattribute vec3 aNor;\nattribute vec3 aCol;\nattribute vec2 aMat;\n" +
        "uniform mat4 uVP;\nuniform vec3 uAmbLow;\nuniform vec3 uAmbHigh;\nuniform vec3 uSun;\n" +
        "varying vec3 vPos;\nvarying vec3 vCol;\nvarying vec2 vMat;\n" +
        "void main(){\n" +
        "  float sun = max(dot(aNor, vec3(0.42, 0.72, 0.55)), 0.0);\n" +
        "  vec3 amb = mix(uAmbLow, uAmbHigh, aNor.y * 0.5 + 0.5);\n" +
        "  vec3 lit = aCol * (amb + uSun * sun);\n" +
        "  vCol = mix(lit, aCol, aMat.x);\n" +
        "  vPos = aPos; vMat = aMat;\n" +
        "  gl_Position = uVP * vec4(aPos, 1.0);\n}\n";

    private static final String NOISE =
        "float hash(vec2 p){ p = fract(p * vec2(0.1031, 0.1137)); p += dot(p, p.yx + 19.19); return fract((p.x + p.y) * p.x); }\n" +
        "float noise(vec2 p){ vec2 i = floor(p), f = fract(p); f = f * f * (3.0 - 2.0 * f);\n" +
        "  return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), f.x), mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), f.x), f.y); }\n";

    /** Узоры материалов (номер в vMat.y): умножают цвет, свечение (окна, пена) отдают в add. */
    private static final String PATTERNS =
        "vec3 pattern(vec3 c, float dist, out vec3 add){\n" +
        "  add = vec3(0.0);\n" +
        "  float w = 0.010 + dist * 0.0011;\n" +
        "  if (vMat.y > 6.5) {\n" + // 7: черепица рядами
        "    float t = fract(vPos.y * 3.2);\n" +
        "    c *= 0.86 + 0.2 * t; c *= 0.92 + 0.14 * noise(vPos.xz * 2.5);\n" +
        "  } else if (vMat.y > 5.5) {\n" + // 6: доски
        "    float s = abs(fract(vPos.y * 3.4) - 0.5);\n" +
        "    c *= 1.0 - 0.28 * smoothstep(0.5 - w * 3.4, 0.5 - w, s) * exp(-dist * 0.03);\n" +
        "    c *= 0.86 + 0.2 * noise(vec2((vPos.x + vPos.z) * 0.9, floor(vPos.y * 3.4) * 7.3));\n" +
        "    c *= 0.78 + 0.22 * smoothstep(0.0, 0.7, vPos.y);\n" +
        "  } else if (vMat.y > 4.5) {\n" + // 5: море
        "    vec2 p = vPos.xz * 0.35;\n" +
        "    float n = noise(p + vec2(uTime * 0.35, uTime * 0.2)) * 0.6 + noise(p * 2.7 - vec2(uTime * 0.5, uTime * 0.3)) * 0.4;\n" +
        "    c *= 0.86 + 0.28 * n;\n" +
        "    add = vec3(0.55, 0.60, 0.55) * smoothstep(0.70, 0.80, n) * exp(-dist * 0.012);\n" +
        "  } else if (vMat.y > 3.5) {\n" + // 4: трава, песок, штукатурка
        "    vec2 p = vPos.xz + vPos.y * vec2(0.7, 1.3) + 200.0;\n" +
        "    c *= 0.82 + 0.24 * noise(p * 0.31) + 0.14 * noise(p * 1.9);\n" +
        "  } else if (vMat.y > 2.5) {\n" + // 3: дома за стеной, окна
        "    vec2 p = vec2((vPos.x + vPos.z) * 0.55, vPos.y * 0.5);\n" +
        "    vec2 f = fract(p), id = floor(p);\n" +
        "    float h = fract(sin(dot(id, vec2(12.7, 31.1))) * 437.5);\n" +
        "    float win = step(0.25, f.x) * step(f.x, 0.75) * step(0.3, f.y) * step(f.y, 0.75);\n" +
        "    add = vec3(1.0, 0.72, 0.38) * win * step(0.72, h) * 0.75;\n" +
        "  } else if (vMat.y > 1.5) {\n" + // 2: панели стен
        "    float s = abs(fract((vPos.x + vPos.z) * 0.25) - 0.5);\n" +
        "    float l = smoothstep(0.5 - w, 0.5 - w * 0.4, s);\n" +
        "    c *= 1.0 - 0.45 * l;\n" +
        "    c *= 0.8 + 0.2 * step(1.0, vPos.y);\n" +
        "  } else if (vMat.y > 0.5) {\n" + // 1: плитка пола
        "    vec2 t = vPos.xz * 0.5;\n" +
        "    vec2 g = abs(fract(t) - 0.5);\n" +
        "    float d = 0.5 - max(g.x, g.y);\n" +
        "    vec2 id = floor(t);\n" +
        "    c *= 0.93 + 0.14 * mod(id.x + id.y, 2.0);\n" +
        "    float line = 1.0 - smoothstep(w, w * 2.0, d);\n" +
        "    c = mix(c, vec3(0.10, 0.46, 0.56), line * 0.6 * exp(-dist * 0.035));\n" +
        "    float r = length(vPos.xz);\n" +
        "    float ring = 1.0 - smoothstep(0.05 + w, 0.09 + w * 2.0, min(abs(r - 3.0), abs(r - 3.45)));\n" +
        "    c = mix(c, vec3(1.0, 0.58, 0.22), ring * 0.75);\n" +
        "  }\n" +
        "  return c;\n}\n";

    static final String WORLD_F = PREC +
        "uniform vec3 uCam;\nuniform vec3 uFog;\nuniform float uFogDen;\nuniform float uTime;\n" +
        "varying vec3 vPos;\nvarying vec3 vCol;\nvarying vec2 vMat;\n" + NOISE + PATTERNS +
        "void main(){\n" +
        "  float dist = length(vPos - uCam);\n" +
        "  vec3 add;\n" +
        "  vec3 c = pattern(vCol, dist, add) + add;\n" +
        "  float fog = 1.0 - exp(-dist * uFogDen);\n" +
        "  gl_FragColor = vec4(mix(c, uFog, fog * (1.0 - vMat.x * 0.6)), 1.0);\n}\n";

    /**
     * Мир на среднем и высоком качестве (зона Claude Duet): свет считается в каждой точке, а не в вершинах.
     * Шероховатость по материалу и шуму даёт блики; затенение у земли и в щелях; листва и трава
     * просвечивают на солнце (имитация подповерхностного рассеивания). uBump = 1 (высокое качество):
     * нормали искажаются шумом, как карта нормалей, у моря — волнами.
     */
    static final String WORLD_FX_V =
        "attribute vec3 aPos;\nattribute vec3 aNor;\nattribute vec3 aCol;\nattribute vec2 aMat;\n" +
        "uniform mat4 uVP;\n" +
        "varying vec3 vPos;\nvarying vec3 vNor;\nvarying vec3 vBase;\nvarying vec2 vMat;\n" +
        "void main(){ vPos = aPos; vNor = aNor; vBase = aCol; vMat = aMat; gl_Position = uVP * vec4(aPos, 1.0); }\n";

    static String worldFx(boolean full) { return PREC + (full ? "#define FULL\n" : "") + WORLD_FX_BODY; }

    private static final String WORLD_FX_BODY =
        "uniform vec3 uCam;\nuniform vec3 uFog;\nuniform float uFogDen;\nuniform float uTime;\n" +
        "uniform vec3 uAmbLow;\nuniform vec3 uAmbHigh;\nuniform vec3 uSun;\nuniform float uBump;\n" +
        "uniform float uClip;\nuniform float uReflOn;\nuniform sampler2D uRefl;\nuniform vec2 uInvRes;\n" +
        "uniform float uTexOn;\nuniform sampler2D uT1, uT2, uT3, uT4, uT5, uT6, uT7;\n" +
        "#ifdef FULL\nuniform sampler2D uT8, uT9, uT10, uT11, uNor;\n#endif\n" +
        "varying vec3 vPos;\nvarying vec3 vNor;\nvarying vec3 vBase;\nvarying vec2 vMat;\n" + NOISE + PATTERNS +
        // какая картинка у точки: по узору, нормали и цвету из уровня (цвет плавный, граница ровная); 0 — без картинки.
        // 1 трава 2 песок 3 асфальт 4 кирпич 5 доски 6 штукатурка 7 черепица 8 трава с листьями 9 грунт 10 бетон 11 шифер
        "float material(vec3 c, vec3 n, float m){\n" +
        "  float lum = dot(c, vec3(0.3, 0.59, 0.11));\n" +
        "  float sat = max(c.r, max(c.g, c.b)) - min(c.r, min(c.g, c.b));\n" +
        "  float id = 0.0;\n" +
        "  if (m > 6.5 && m < 7.5) id = c.r > c.b + 0.15 ? 7.0 : 11.0;\n" +
        "  else if (m > 5.5 && m < 6.5) id = 5.0;\n" +
        "  else if (m > 3.5 && m < 4.5) {\n" +
        "    if (n.y > 0.7) {\n" +
        "      if (c.g > c.r + 0.03 && c.g > c.b) id = 1.0;\n" +
        "      else if (c.r > c.b + 0.15 && lum > 0.68) id = 2.0;\n" +
        "      else if (c.r > c.b + 0.15 && lum > 0.5) id = 9.0;\n" +
        "      else if (sat < 0.07 && lum < 0.5) id = 3.0;\n" +
        "      else if (c.r > c.b + 0.1 && lum < 0.5) id = 5.0;\n" +
        "      else if (sat < 0.1) id = 10.0;\n" +
        "    } else if (n.y > -0.5) {\n" +
        "      if (c.r > c.g + 0.1 && c.r > c.b + 0.15 && lum < 0.6) id = 4.0;\n" +
        "      else if (c.r > c.b + 0.08 && lum < 0.45) id = 5.0;\n" +
        "      else id = lum > 0.6 ? 6.0 : 10.0;\n" +
        "    }\n" +
        "  }\n" +
        "#ifndef FULL\n" + // на телефоне с 8 текстурными блоками — ближайшая из семи
        "  if (id > 10.5) id = 7.0; else if (id > 9.5) id = 6.0; else if (id > 8.5) id = 2.0; else if (id > 7.5) id = 1.0;\n" +
        "#endif\n" +
        "  return id;\n}\n" +
        "float tileSize(float id){ return id < 2.5 ? 4.0 : id < 3.5 ? 3.0 : id < 4.5 ? 2.0 : id < 7.5 ? 2.5 : id < 9.5 ? 4.0 : 2.5; }\n" +
        // проекция по главной оси нормали (развёртки у мира нет)
        "vec2 project(vec3 nn){ vec3 a = abs(nn);\n" +
        "  return a.y >= max(a.x, a.z) ? vPos.xz : a.x > a.z ? vec2(vPos.z, vPos.y) : vec2(vPos.x, vPos.y); }\n" +
        "vec3 surface(float id, vec2 q){\n" +
        "  if (id < 1.5) {\n" +
        "    vec3 g = texture2D(uT1, q).rgb;\n" +
        "#ifdef FULL\n" + // трава пятнами двух видов
        "    g = mix(g, texture2D(uT8, q * 1.3).rgb, smoothstep(0.35, 0.65, noise(vPos.xz * 0.045 + 7.0)));\n" +
        "#endif\n" +
        "    return g;\n  }\n" +
        "  if (id < 2.5) return texture2D(uT2, q).rgb;\n" +
        "  if (id < 3.5) return texture2D(uT3, q).rgb;\n" +
        "  if (id < 4.5) return texture2D(uT4, q).rgb;\n" +
        "  if (id < 5.5) return texture2D(uT5, q).rgb;\n" +
        "  if (id < 6.5) return texture2D(uT6, q).rgb;\n" +
        "#ifdef FULL\n" +
        "  if (id < 7.5) return texture2D(uT7, q).rgb;\n" +
        "  if (id < 8.5) return texture2D(uT8, q).rgb;\n" +
        "  if (id < 9.5) return texture2D(uT9, q).rgb;\n" +
        "  if (id < 10.5) return texture2D(uT10, q).rgb;\n" +
        "  return texture2D(uT11, q).rgb;\n" +
        "#else\n" +
        "  return texture2D(uT7, q).rgb;\n" +
        "#endif\n}\n" +
        // рельеф из атласа: клетка = номер - 1, 4x4, поле 8/256 по краям
        "#ifdef FULL\n" +
        "vec3 relief(float id, vec2 q){\n" +
        "  float k = id - 1.0; vec2 cell = vec2(mod(k, 4.0), floor(k / 4.0));\n" +
        "  vec2 uv = (cell + 0.03125 + fract(q) * 0.9375) * 0.25;\n" +
        "  return texture2D(uNor, uv).rgb * 2.0 - 1.0;\n}\n" +
        "#endif\n" +
        "void main(){\n" +
        "  if (vPos.y < uClip) discard;\n" + // проход отражения: всё, что под водой, не рисуем
        "  float dist = length(vPos - uCam);\n" +
        "  vec3 add;\n" +
        "  vec3 c;\n" +
        "  float id = uTexOn > 0.5 ? material(vBase, vNor, vMat.y) : 0.0;\n" +
        "  vec2 tq = project(vNor) / tileSize(max(id, 1.0));\n" +
        "  if (id > 0.5) {\n" + // настоящая картинка вместо раскраски кодом
        "    vec3 t = mix(vec3(1.0), surface(id, tq) * 2.0, 1.35 - smoothstep(40.0, 140.0, dist) * 0.7);\n" +
        // трава, песок, асфальт, стены: крупные пятна кодом + мелкий узор с картинки; доски и крыши — только картинка
        "    bool own = (id > 4.5 && id < 5.5) || (id > 6.5 && id < 7.5) || id > 10.5;\n" +
        "    c = (own ? vBase : pattern(vBase, dist, add)) * max(t, vec3(0.0));\n" +
        "    add = vec3(0.0);\n" +
        "  } else c = pattern(vBase, dist, add);\n" +
        "  float m = vMat.y;\n" +
        "  vec3 n = normalize(vNor);\n" +
        "  vec3 L = vec3(0.42, 0.72, 0.55);\n" +
        "  vec3 V = normalize(uCam - vPos);\n" +
        "  bool hor = abs(n.y) > 0.7;\n" +
        "  vec2 uv = hor ? vPos.xz : vec2(vPos.x + vPos.z, vPos.y);\n" +
        // шероховатость: море гладкое, плитка и панели полугладкие, штукатурка и трава матовые
        "  float rough = m > 6.5 ? 0.55 : m > 5.5 ? 0.8 : m > 4.5 ? 0.12 : m > 3.5 ? 0.92 : m > 2.5 ? 0.6 : m > 1.5 ? 0.42 : m > 0.5 ? 0.35 : 0.7;\n" +
        "  float nz = noise(uv * 1.7 + 31.0);\n" +
        "  rough = clamp(rough + (nz - 0.5) * 0.35, 0.05, 1.0);\n" +
        "  float cav = 1.0;\n" +
        "#ifdef FULL\n" +
        "  if (uBump > 1.5 && id > 0.5 && dist < 45.0) {\n" + // карта рельефа с фото, вблизи
        "    vec3 a = abs(n);\n" +
        "    vec3 T = a.y >= max(a.x, a.z) ? vec3(1.0, 0.0, 0.0) : a.x > a.z ? vec3(0.0, 0.0, 1.0) : vec3(1.0, 0.0, 0.0);\n" +
        "    vec3 B = a.y >= max(a.x, a.z) ? vec3(0.0, 0.0, 1.0) : vec3(0.0, 1.0, 0.0);\n" +
        "    vec3 r = relief(id, tq);\n" +
        "    float fade = 1.0 - smoothstep(25.0, 45.0, dist);\n" +
        "    n = normalize(n + (r.x * T + r.y * B) * 0.9 * fade);\n" +
        "    cav = 0.8 + 0.2 * r.z;\n" +
        "  } else\n" +
        "#endif\n" +
        "  if (uBump > 0.5 && dist < 45.0) {\n" + // карта нормалей из шума, вблизи
        "    float k = m > 4.5 && m < 5.5 ? 0.0 : m > 5.5 ? 0.12 : m > 3.5 ? 0.16 : 0.07;\n" +
        "    float sc = m > 3.5 && m < 4.5 ? 2.3 : 3.6;\n" +
        "    vec2 q = uv * sc;\n" +
        "    float h0 = noise(q), hx = noise(q + vec2(0.35, 0.0)), hy = noise(q + vec2(0.0, 0.35));\n" +
        "    vec3 T = hor ? vec3(1.0, 0.0, 0.0) : normalize(vec3(1.0, 0.0, 1.0));\n" +
        "    vec3 B = hor ? vec3(0.0, 0.0, 1.0) : vec3(0.0, 1.0, 0.0);\n" +
        "    float fade = 1.0 - smoothstep(25.0, 45.0, dist);\n" +
        "    n = normalize(n - k * fade * ((hx - h0) * T + (hy - h0) * B) / 0.35);\n" +
        "    cav = 0.86 + 0.14 * h0;\n" +
        "  }\n" +
        "  if (m > 4.5 && m < 5.5) {\n" + // море: нормаль от волн
        "    vec2 p = vPos.xz * 0.35 + vec2(uTime * 0.35, uTime * 0.2);\n" +
        "    float a = noise(p), b = noise(p + vec2(0.3, 0.0)), d = noise(p + vec2(0.0, 0.3));\n" +
        "    float far = 1.0 - smoothstep(30.0, 90.0, dist);\n" + // вдали волны гаснут: без ряби и мерцания
        "    n = normalize(vec3(-(b - a) * 1.6 * far, 1.0, -(d - a) * 1.6 * far));\n" +
        "  }\n" +
        "  float leaf = (m < 0.5 || (m > 3.5 && m < 4.5)) ? smoothstep(0.04, 0.2, c.g - max(c.r, c.b)) : 0.0;\n" +
        "  float nl = dot(n, L);\n" +
        "  float dif = mix(max(nl, 0.0), max((nl + 0.5) / 1.5, 0.0), leaf * 0.75);\n" +
        // затенение: низ стен у земли и щели узоров
        "  float ao = cav;\n" +
        "  if (!hor) ao *= mix(0.62, 1.0, smoothstep(0.0, 1.2, vPos.y));\n" +
        "  vec3 amb = mix(uAmbLow, uAmbHigh, n.y * 0.5 + 0.5);\n" +
        "  vec3 lit = c * (amb * ao + uSun * dif * mix(1.0, ao, 0.5));\n" +
        // просвет листвы против солнца
        "  lit += c * uSun * leaf * 0.45 * pow(max(dot(-V, L), 0.0), 3.0);\n" +
        // блик: острее у гладких, Френель у краёв
        "  vec3 H = normalize(L + V);\n" +
        "  float g = 1.0 - rough;\n" +
        "  float fres = 0.04 + 0.96 * pow(1.0 - max(dot(n, V), 0.0), 5.0);\n" +
        "  lit += uSun * pow(max(dot(n, H), 0.0), mix(6.0, 120.0, g * g)) * g * (0.3 + fres) * step(0.0, nl);\n" +
        "  if (m > 4.5 && m < 5.5) {\n" + // небо в воде; на высоком качестве — настоящее отражение
        "    vec3 sky = uFog * 1.05 + vec3(0.02, 0.05, 0.08);\n" +
        "    if (uReflOn > 0.5) sky = texture2D(uRefl, gl_FragCoord.xy * uInvRes + n.xz * 0.035).rgb;\n" +
        "    float keep = mix(0.5, 1.0, 1.0 - smoothstep(40.0, 160.0, dist));\n" + // вдали меньше неба, вода темнее
        "    lit = mix(lit, sky, (fres * 0.6 + uReflOn * 0.18) * keep) * mix(0.82, 1.0, keep);\n" +
        "  }\n" +
        "  c = mix(lit, c, vMat.x) + add;\n" +
        "  float fog = 1.0 - exp(-dist * uFogDen);\n" +
        "  gl_FragColor = vec4(mix(c, uFog, fog * (1.0 - vMat.x * 0.6)), 1.0);\n}\n";

    static final String SPRITE_V =
        "attribute vec3 aPos;\nattribute vec2 aUv;\nattribute vec4 aCol;\n" +
        "uniform mat4 uVP;\nvarying vec2 vUv;\nvarying vec4 vCol;\n" +
        "void main(){ vUv = aUv; vCol = aCol; gl_Position = uVP * vec4(aPos, 1.0); }\n";

    static final String SPRITE_F = PREC +
        "varying vec2 vUv;\nvarying vec4 vCol;\n" +
        "void main(){\n" +
        "  float a = clamp(1.0 - dot(vUv, vUv), 0.0, 1.0);\n" +
        "  gl_FragColor = vec4(vCol.rgb + vec3(a * a * a * 0.6) * step(0.1, vCol.r + vCol.g + vCol.b), vCol.a * a * a);\n}\n";

    /** Мягкие тени (зона Claude Duet): тот же спрайт, но с общей долей прозрачности uAlpha на проход. */
    static final String SOFT_F = PREC +
        "varying vec2 vUv;\nvarying vec4 vCol;\nuniform float uAlpha;\n" +
        "void main(){\n" +
        "  float a = clamp(1.0 - dot(vUv, vUv), 0.0, 1.0);\n" +
        "  gl_FragColor = vec4(vCol.rgb, vCol.a * a * a * uAlpha);\n}\n";

    /** Небо из HDRI-панорамы (HdriSky): направление -> широта и долгота, RGBM -> свет, мягкое тонирование. */
    static final String SKY_HDRI_F = PREC +
        "varying vec3 vDir;\nuniform sampler2D uSky;\nuniform float uRot;\nuniform float uExposure;\n" +
        "void main(){\n" +
        "  vec3 d = normalize(vDir);\n" +
        "  float lon = atan(d.z, d.x) - uRot;\n" +
        "  float lat = asin(clamp(d.y, 0.0, 1.0));\n" + // ниже горизонта — цвет горизонта (там море)
        "  vec2 uv = vec2(fract(lon / 6.2831853 + 0.5), 1.0 - lat / 1.5707963);\n" +
        "  vec4 t = texture2D(uSky, uv);\n" +
        "  vec3 c = t.rgb * t.a * 8.0 * uExposure;\n" +
        "  c = c / (1.0 + c * 0.35);\n" + // тонирование: яркое солнце не обрезается в белое пятно
        "  c = pow(c, vec3(1.0 / 2.2));\n" +
        "  gl_FragColor = vec4(c, 1.0);\n}\n";

    static final String SKY_V =
        "attribute vec2 aPos;\nattribute vec3 aDir;\nvarying vec3 vDir;\n" +
        "void main(){ vDir = aDir; gl_Position = vec4(aPos, 0.0, 1.0); }\n";

    static final String SKY_F = PREC +
        "varying vec3 vDir;\n" +
        "uniform vec3 uLow;\nuniform vec3 uMid;\nuniform vec3 uTop;\nuniform float uPlanet;\nuniform float uTime;\n" +
        "float hash(vec2 p){ p = fract(p * vec2(0.1031, 0.1137)); p += dot(p, p.yx + 19.19); return fract((p.x + p.y) * p.x); }\n" +
        "float noise(vec2 p){ vec2 i = floor(p), f = fract(p); f = f * f * (3.0 - 2.0 * f);\n" +
        "  return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), f.x), mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), f.x), f.y); }\n" +
        "void main(){\n" +
        "  vec3 d = normalize(vDir);\n" +
        "  float h = max(d.y, 0.0);\n" +
        "  vec3 c = mix(uLow, uMid, smoothstep(0.0, 0.22, h));\n" +
        "  c = mix(c, uTop, smoothstep(0.15, 0.75, h));\n" +
        "  if (uPlanet > 0.5) {\n" + // арена: вечер и большая планета
        "    float s = dot(d, normalize(vec3(-0.45, 0.27, -0.85)));\n" +
        "    float disc = smoothstep(0.9780, 0.9790, s);\n" +
        "    float band = 0.5 + 0.5 * sin(d.y * 95.0 + d.x * 14.0);\n" +
        "    c = mix(c, mix(vec3(0.98, 0.72, 0.50), vec3(0.90, 0.56, 0.46), band), disc * 0.85);\n" +
        "    c += vec3(0.9, 0.45, 0.3) * pow(max(s, 0.0), 24.0) * 0.28;\n" +
        "  } else {\n" + // остров: день, солнце и облака
        "    float s = max(dot(d, normalize(vec3(0.42, 0.72, 0.55))), 0.0);\n" +
        "    vec2 p = d.xz / (h + 0.16) * 1.5 + vec2(uTime * 0.012, 0.0) + 40.0;\n" +
        "    float n = noise(p) * 0.55 + noise(p * 2.1) * 0.29 + noise(p * 4.3) * 0.16;\n" +
        "    c = mix(c, vec3(0.97, 0.98, 1.0), smoothstep(0.50, 0.72, n) * smoothstep(0.02, 0.16, h) * 0.8);\n" +
        "    c += vec3(1.0, 0.92, 0.72) * (pow(s, 600.0) + pow(s, 14.0) * 0.16);\n" +
        "  }\n" +
        "  gl_FragColor = vec4(c, 1.0);\n}\n";

    /**
     * Небо на среднем и высоком качестве (зона Claude Duet): вместо HDRI-файла считается само —
     * дымка у горизонта, ореол вокруг солнца, объёмные облака со светлой стороной к солнцу и тенью снизу.
     */
    static final String SKY_FX_F = PREC +
        "varying vec3 vDir;\n" +
        "uniform vec3 uLow;\nuniform vec3 uMid;\nuniform vec3 uTop;\nuniform float uPlanet;\nuniform float uTime;\n" + NOISE +
        "float fbm(vec2 p){ return noise(p) * 0.5 + noise(p * 2.03) * 0.27 + noise(p * 4.1) * 0.15 + noise(p * 8.3) * 0.08; }\n" +
        "void main(){\n" +
        "  vec3 d = normalize(vDir);\n" +
        "  float h = max(d.y, 0.0);\n" +
        "  vec3 c = mix(uLow, uMid, smoothstep(0.0, 0.22, h));\n" +
        "  c = mix(c, uTop, smoothstep(0.15, 0.75, h));\n" +
        "  if (uPlanet > 0.5) {\n" + // арена: как раньше, плюс мягкое свечение у горизонта
        "    float s = dot(d, normalize(vec3(-0.45, 0.27, -0.85)));\n" +
        "    float disc = smoothstep(0.9780, 0.9790, s);\n" +
        "    float band = 0.5 + 0.5 * sin(d.y * 95.0 + d.x * 14.0);\n" +
        "    c = mix(c, mix(vec3(0.98, 0.72, 0.50), vec3(0.90, 0.56, 0.46), band), disc * 0.85);\n" +
        "    c += vec3(0.9, 0.45, 0.3) * (pow(max(s, 0.0), 24.0) * 0.28 + pow(max(s, 0.0), 4.0) * 0.08);\n" +
        "    c += vec3(0.25, 0.10, 0.18) * exp(-h * 9.0) * 0.5;\n" +
        "  } else {\n" +
        "    vec3 sunD = normalize(vec3(0.42, 0.72, 0.55));\n" +
        "    float s = max(dot(d, sunD), 0.0);\n" +
        "    c = mix(c, vec3(0.86, 0.90, 0.95), exp(-h * 7.0) * 0.45);\n" + // дымка у горизонта
        "    c += vec3(1.0, 0.85, 0.6) * pow(s, 6.0) * 0.18;\n" +              // широкий ореол солнца
        "    vec2 p = d.xz / (h + 0.16) * 1.5 + vec2(uTime * 0.012, 0.0) + 40.0;\n" +
        "    float n = fbm(p);\n" +
        "    float n2 = fbm(p + sunD.xz * 0.18);\n" +                          // сдвиг к солнцу: светлая кромка
        "    float cov = smoothstep(0.46, 0.70, n) * smoothstep(0.02, 0.16, h);\n" +
        "    float lightSide = clamp((n - n2) * 6.0 + 0.55, 0.0, 1.0);\n" +
        "    vec3 cloud = mix(vec3(0.70, 0.74, 0.82), vec3(1.0, 0.99, 0.96), lightSide);\n" +
        "    cloud += vec3(1.0, 0.9, 0.7) * pow(s, 8.0) * 0.35;\n" +           // облака у солнца светятся
        "    c = mix(c, cloud, cov * 0.9);\n" +
        "    c += vec3(1.0, 0.92, 0.72) * pow(s, 600.0) * (1.0 - cov);\n" +    // диск солнца за облаками гаснет
        "  }\n" +
        "  gl_FragColor = vec4(c, 1.0);\n}\n";
}
