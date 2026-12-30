package io.github.vitalya2078.dronearena;

/** Шейдеры GLSL ES 1.00. Те же строки использует предпросмотр в браузере (tests/preview.mjs). */
final class Shaders {
    private static final String PREC =
        "#ifdef GL_FRAGMENT_PRECISION_HIGH\nprecision highp float;\n#else\nprecision mediump float;\n#endif\n";

    static final String WORLD_V =
        "attribute vec3 aPos;\nattribute vec3 aNor;\nattribute vec3 aCol;\nattribute vec2 aMat;\n" +
        "uniform mat4 uVP;\n" +
        "varying vec3 vPos;\nvarying vec3 vCol;\nvarying vec2 vMat;\n" +
        "void main(){\n" +
        "  float sun = max(dot(aNor, vec3(0.42, 0.72, 0.55)), 0.0);\n" +
        "  vec3 amb = mix(vec3(0.30, 0.24, 0.34), vec3(0.42, 0.48, 0.66), aNor.y * 0.5 + 0.5);\n" +
        "  vec3 lit = aCol * (amb + vec3(1.0, 0.80, 0.58) * sun * 0.95);\n" +
        "  vCol = mix(lit, aCol, aMat.x);\n" +
        "  vPos = aPos; vMat = aMat;\n" +
        "  gl_Position = uVP * vec4(aPos, 1.0);\n}\n";

    static final String WORLD_F = PREC +
        "uniform vec3 uCam;\n" +
        "varying vec3 vPos;\nvarying vec3 vCol;\nvarying vec2 vMat;\n" +
        "void main(){\n" +
        "  vec3 c = vCol;\n" +
        "  float dist = length(vPos - uCam);\n" +
        "  float w = 0.010 + dist * 0.0011;\n" +
        "  if (vMat.y > 2.5) {\n" + // 3: дома за стеной, окна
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
        "  float fog = 1.0 - exp(-dist * 0.0085);\n" +
        "  gl_FragColor = vec4(mix(c, vec3(0.62, 0.36, 0.42), fog * (1.0 - vMat.x * 0.6)), 1.0);\n}\n";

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
        "void main(){\n" +
        "  vec3 d = normalize(vDir);\n" +
        "  float h = max(d.y, 0.0);\n" +
        "  vec3 c = mix(vec3(0.86, 0.46, 0.38), vec3(0.42, 0.24, 0.46), smoothstep(0.0, 0.22, h));\n" +
        "  c = mix(c, vec3(0.08, 0.09, 0.24), smoothstep(0.15, 0.75, h));\n" +
        "  float s = dot(d, normalize(vec3(-0.45, 0.27, -0.85)));\n" + // большая планета
        "  float disc = smoothstep(0.9780, 0.9790, s);\n" +
        "  float band = 0.5 + 0.5 * sin(d.y * 95.0 + d.x * 14.0);\n" +
        "  c = mix(c, mix(vec3(0.98, 0.72, 0.50), vec3(0.90, 0.56, 0.46), band), disc * 0.85);\n" +
        "  c += vec3(0.9, 0.45, 0.3) * pow(max(s, 0.0), 24.0) * 0.28;\n" +
        "  gl_FragColor = vec4(c, 1.0);\n}\n";
}
