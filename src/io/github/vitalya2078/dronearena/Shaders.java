package io.github.vitalya2078.dronearena;

/** Шейдеры GLSL ES 1.00. Те же строки использует предпросмотр в браузере (tests/preview.mjs). */
final class Shaders {
    private static final String PREC =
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

    static final String WORLD_F = PREC +
        "uniform vec3 uCam;\nuniform vec3 uFog;\nuniform float uFogDen;\nuniform float uTime;\n" +
        "varying vec3 vPos;\nvarying vec3 vCol;\nvarying vec2 vMat;\n" +
        "float hash(vec2 p){ p = fract(p * vec2(0.1031, 0.1137)); p += dot(p, p.yx + 19.19); return fract((p.x + p.y) * p.x); }\n" +
        "float noise(vec2 p){ vec2 i = floor(p), f = fract(p); f = f * f * (3.0 - 2.0 * f);\n" +
        "  return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), f.x), mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), f.x), f.y); }\n" +
        "void main(){\n" +
        "  vec3 c = vCol;\n" +
        "  float dist = length(vPos - uCam);\n" +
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
        "    c += vec3(0.55, 0.60, 0.55) * smoothstep(0.70, 0.80, n) * exp(-dist * 0.012);\n" +
        "  } else if (vMat.y > 3.5) {\n" + // 4: трава, песок, штукатурка
        "    vec2 p = vPos.xz + vPos.y * vec2(0.7, 1.3) + 200.0;\n" +
        "    c *= 0.82 + 0.24 * noise(p * 0.31) + 0.14 * noise(p * 1.9);\n" +
        "  } else if (vMat.y > 2.5) {\n" + // 3: дома за стеной, окна
        "    vec2 p = vec2((vPos.x + vPos.z) * 0.55, vPos.y * 0.5);\n" +
        "    vec2 f = fract(p), id = floor(p);\n" +
        "    float h = fract(sin(dot(id, vec2(12.7, 31.1))) * 437.5);\n" +
        "    float win = step(0.25, f.x) * step(f.x, 0.75) * step(0.3, f.y) * step(f.y, 0.75);\n" +
        "    c += vec3(1.0, 0.72, 0.38) * win * step(0.72, h) * 0.75;\n" +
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
}
