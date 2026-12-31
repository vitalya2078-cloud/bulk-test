package android.opengl;

import java.nio.*;
import java.util.*;
import java.util.regex.*;

/** Вместо видеокарты записывает вызовы; tests/preview.mjs повторяет их в WebGL. */
public final class GLES20 {
    public static final int GL_FALSE = 0, GL_TRUE = 1, GL_TRIANGLES = 4, GL_TRIANGLE_STRIP = 5, GL_ONE = 1, GL_SRC_ALPHA = 0x302,
        GL_ONE_MINUS_SRC_ALPHA = 0x303, GL_CULL_FACE = 0xB44, GL_STENCIL_TEST = 0xB90, GL_EQUAL = 0x202, GL_KEEP = 0x1E00, GL_INCR = 0x1E02, GL_STENCIL_BUFFER_BIT = 0x400, GL_DEPTH_TEST = 0xB71, GL_BLEND = 0xBE2, GL_FLOAT = 0x1406,
        GL_DEPTH_BUFFER_BIT = 0x100, GL_COLOR_BUFFER_BIT = 0x4000, GL_ARRAY_BUFFER = 0x8892, GL_STREAM_DRAW = 0x88E0,
        GL_STATIC_DRAW = 0x88E4, GL_FRAGMENT_SHADER = 0x8B30, GL_VERTEX_SHADER = 0x8B31, GL_COMPILE_STATUS = 0x8B81, GL_LINK_STATUS = 0x8B82,
        GL_EXTENSIONS = 0x1F03, GL_TEXTURE_2D = 0xDE1, GL_TEXTURE0 = 0x84C0, GL_RGBA = 0x1908, GL_UNSIGNED_BYTE = 0x1401,
        GL_TEXTURE_MIN_FILTER = 0x2801, GL_TEXTURE_MAG_FILTER = 0x2800, GL_TEXTURE_WRAP_S = 0x2802, GL_TEXTURE_WRAP_T = 0x2803,
        GL_LINEAR = 0x2601, GL_LINEAR_MIPMAP_LINEAR = 0x2703, GL_MAX_TEXTURE_IMAGE_UNITS = 0x8872, GL_CLAMP_TO_EDGE = 0x812F, GL_FRAMEBUFFER_COMPLETE = 0x8CD5,
        GL_TEXTURE1 = 0x84C1, GL_CW = 0x900, GL_CCW = 0x901, GL_REPEAT = 0x2901;

    public static final List<String> log = new ArrayList<>();
    public static final Map<Integer, String> sources = new TreeMap<>();
    private static final Map<Integer, Integer> types = new HashMap<>();
    private static final Map<Integer, Map<String, Integer>> attrs = new HashMap<>();
    private static final Map<Integer, List<Integer>> parts = new HashMap<>();
    private static int next = 1;

    public static void reset() { log.clear(); sources.clear(); types.clear(); attrs.clear(); parts.clear(); next = 1; }
    public static boolean isVertex(int shader) { return types.get(shader) == GL_VERTEX_SHADER; }

    private static void rec(String f, Object... a) {
        StringBuilder s = new StringBuilder("[\"" + f + "\"");
        for (Object o : a) s.append(',').append(o instanceof String ? "\"" + ((String) o).replace("\n", "\\n").replace("\"", "\\\"") + "\"" : o);
        log.add(s.append(']').toString());
    }
    private static String b64(FloatBuffer f, int n) {
        ByteBuffer b = ByteBuffer.allocate(n * 4).order(ByteOrder.LITTLE_ENDIAN);
        FloatBuffer d = f.duplicate();
        for (int i = 0; i < n; i++) b.putFloat(d.get());
        return Base64.getEncoder().encodeToString(b.array());
    }

    public static int glCreateShader(int t) { types.put(next, t); rec("shader", next, t); return next++; }
    public static void glShaderSource(int s, String src) { sources.put(s, src); rec("source", s, src); }
    public static void glCompileShader(int s) { rec("compile", s); }
    public static void glGetShaderiv(int s, int p, int[] o, int i) { o[i] = 1; }
    public static String glGetShaderInfoLog(int s) { return ""; }
    public static void glDeleteShader(int s) { }
    public static int glCreateProgram() { attrs.put(next, new LinkedHashMap<>()); parts.put(next, new ArrayList<>()); rec("program", next); return next++; }
    public static void glAttachShader(int p, int s) { parts.get(p).add(s); rec("attach", p, s); }
    public static void glBindAttribLocation(int p, int i, String n) { attrs.get(p).put(n, i); rec("bindAttrib", p, i, n); }
    public static void glLinkProgram(int p) {
        for (int s : parts.get(p)) { // номера, которые на телефоне раздал бы драйвер
            Matcher m = Pattern.compile("attribute\\s+\\w+\\s+(\\w+)").matcher(sources.get(s));
            while (m.find()) if (!attrs.get(p).containsKey(m.group(1))) glBindAttribLocation(p, attrs.get(p).size(), m.group(1));
        }
        rec("link", p);
    }
    public static void glGetProgramiv(int p, int q, int[] o, int i) { o[i] = 1; }
    public static String glGetProgramInfoLog(int p) { return ""; }
    public static int glGetAttribLocation(int p, String n) { Integer i = attrs.get(p).get(n); return i == null ? -1 : i; }
    public static int glGetUniformLocation(int p, String n) { rec("location", next, p, n); return next++; }
    public static void glUseProgram(int p) { rec("use", p); }
    public static void glUniformMatrix4fv(int l, int n, boolean t, float[] v, int o) { rec("mat4", l, b64(FloatBuffer.wrap(v, o, 16), 16)); }
    public static void glUniform3fv(int l, int n, float[] v, int o) {
        if (n == 1) { glUniform3f(l, v[o], v[o + 1], v[o + 2]); return; }
        rec("u3v", l, b64(FloatBuffer.wrap(v, o, n * 3), n * 3));
    }
    public static void glUniform4fv(int l, int n, float[] v, int o) { rec("u4v", l, b64(FloatBuffer.wrap(v, o, n * 4), n * 4)); }
    public static void glUniform3f(int l, float x, float y, float z) { rec("u3", l, x, y, z); }
    public static void glUniform1f(int l, float x) { rec("u1", l, x); }
    public static void glGenBuffers(int n, int[] o, int i) { for (int k = 0; k < n; k++) { rec("buffer", next); o[i + k] = next++; } }
    public static void glBindBuffer(int t, int b) { rec("bind", b); }
    public static void glBufferData(int t, int bytes, Buffer b, int u) {
        if (b.remaining() * 4 < bytes) throw new IllegalStateException("в буфере меньше данных, чем заявлено");
        rec("data", b64((FloatBuffer) b, bytes / 4), u);
    }
    public static void glEnableVertexAttribArray(int i) { rec("on", i); }
    public static void glDisableVertexAttribArray(int i) { rec("off", i); }
    public static void glVertexAttribPointer(int i, int n, int t, boolean z, int st, int off) { rec("pointer", i, n, st, off); }
    public static void glDrawArrays(int m, int f, int n) { rec("draw", m, f, n); }
    public static void glEnable(int c) { rec("enable", c); }
    public static void glDisable(int c) { rec("disable", c); }
    public static void glDepthMask(boolean b) { rec("depthMask", b); }
    public static void glBlendFunc(int a, int b) { rec("blend", a, b); }
    public static void glStencilFunc(int f, int r, int m) { rec("stencilFunc", f, r, m); }
    public static void glStencilOp(int a, int b, int c) { rec("stencilOp", a, b, c); }
    public static void glClear(int m) { rec("clear", m); }
    public static void glViewport(int x, int y, int w, int h) { rec("viewport", x, y, w, h); }

    // Кадр в текстуру (PostFx). Заглушка сообщает, что расширения есть, чтобы кадры шли через постобработку.
    public static String glGetString(int n) { return n == GL_EXTENSIONS ? "GL_OES_packed_depth_stencil GL_OES_depth_texture" : "stub"; }
    public static void glGenTextures(int n, int[] o, int i) { for (int k = 0; k < n; k++) { rec("texture", next); o[i + k] = next++; } }
    public static void glBindTexture(int t, int x) { rec("bindTex", x); }
    public static void glGenerateMipmap(int t) { rec("mipmap"); }
    public static void glGetIntegerv(int p, int[] o, int i) { o[i] = Integer.getInteger("dronearena.units", 16); }
    public static void glActiveTexture(int u) { rec("activeTex", u); }
    public static void glTexImage2D(int t, int lvl, int ifmt, int w, int h, int b, int fmt, int type, Buffer px) {
        if (px == null) { rec("texImage", fmt, w, h, type); return; }
        ByteBuffer d = ((ByteBuffer) px).duplicate();
        byte[] a = new byte[w * h * 4];
        d.get(a);
        rec("texData", fmt, w, h, type, Base64.getEncoder().encodeToString(a));
    }
    public static void glTexParameteri(int t, int p, int v) { rec("texParam", p, v); }
    public static void glGenFramebuffers(int n, int[] o, int i) { for (int k = 0; k < n; k++) { rec("framebuffer", next); o[i + k] = next++; } }
    public static void glBindFramebuffer(int t, int f) { rec("bindFb", f); }
    public static void glFramebufferTexture2D(int t, int att, int tt, int x, int lvl) { rec("fbTex", att, x); }
    public static void glGenRenderbuffers(int n, int[] o, int i) { for (int k = 0; k < n; k++) { rec("renderbuffer", next); o[i + k] = next++; } }
    public static void glBindRenderbuffer(int t, int r) { rec("bindRb", r); }
    public static void glRenderbufferStorage(int t, int fmt, int w, int h) { rec("rbStorage", fmt, w, h); }
    public static void glFramebufferRenderbuffer(int t, int att, int rt, int r) { rec("fbRb", att, r); }
    public static int glCheckFramebufferStatus(int t) { return GL_FRAMEBUFFER_COMPLETE; }
    public static void glUniform1i(int l, int x) { rec("u1i", l, x); }
    public static void glFrontFace(int m) { rec("frontFace", m); }
    public static void glUniform2f(int l, float x, float y) { rec("u2", l, x, y); }
}
