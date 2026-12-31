#!/usr/bin/env python3
"""Повторяет вызовы OpenGL, записанные tests/Preview.java, на настоящем GLES2 без экрана
(Mesa llvmpipe через EGL) и кладёт сверху HUD. Замена tests/preview.mjs там, где нет браузера.
Нужно: apt-get install -y libegl-mesa0 libegl1 libgles2; pip install PyOpenGL numpy pillow
Запуск: python3 tests/replay_egl.py build/preview
"""
import base64, ctypes, json, os, sys
os.environ['PYOPENGL_PLATFORM'] = 'egl'
os.environ.setdefault('EGL_PLATFORM', 'surfaceless')
from OpenGL import EGL
import numpy as np
from PIL import Image

d = sys.argv[1]
meta = json.load(open(os.path.join(d, 'frames.json'), encoding='utf-8'))
W, H = meta['w'], meta['h']

dpy = EGL.eglGetDisplay(EGL.EGL_DEFAULT_DISPLAY)
EGL.eglInitialize(dpy, None, None)
EGL.eglBindAPI(EGL.EGL_OPENGL_ES_API)
cfg, n = EGL.EGLConfig(), EGL.EGLint()
EGL.eglChooseConfig(dpy, (EGL.EGLint * 15)(EGL.EGL_RENDERABLE_TYPE, EGL.EGL_OPENGL_ES2_BIT, EGL.EGL_SURFACE_TYPE,
    EGL.EGL_PBUFFER_BIT, EGL.EGL_RED_SIZE, 8, EGL.EGL_GREEN_SIZE, 8, EGL.EGL_BLUE_SIZE, 8, EGL.EGL_DEPTH_SIZE, 16,
    EGL.EGL_STENCIL_SIZE, 8, EGL.EGL_NONE), ctypes.byref(cfg), 1, ctypes.byref(n))
ctx = EGL.eglCreateContext(dpy, cfg, EGL.EGL_NO_CONTEXT, (EGL.EGLint * 3)(EGL.EGL_CONTEXT_CLIENT_VERSION, 2, EGL.EGL_NONE))
surf = EGL.eglCreatePbufferSurface(dpy, cfg, (EGL.EGLint * 5)(EGL.EGL_WIDTH, W, EGL.EGL_HEIGHT, H, EGL.EGL_NONE))
EGL.eglMakeCurrent(dpy, surf, surf, ctx)
from OpenGL import GLES2 as G

def fl(s):
    return np.frombuffer(base64.b64decode(s), dtype='<f4')

for name in meta['names']:
    calls = json.load(open(os.path.join(d, name + '.json'), encoding='utf-8'))
    o = {}
    G.glBindFramebuffer(G.GL_FRAMEBUFFER, 0)
    for c in calls:
        f, a = c[0], c[1:]
        if f == 'shader': o[a[0]] = G.glCreateShader(a[1])
        elif f == 'source': G.glShaderSource(o[a[0]], a[1])
        elif f == 'compile':
            G.glCompileShader(o[a[0]])
            if not G.glGetShaderiv(o[a[0]], G.GL_COMPILE_STATUS): raise SystemExit(G.glGetShaderInfoLog(o[a[0]]))
        elif f == 'program': o[a[0]] = G.glCreateProgram()
        elif f == 'attach': G.glAttachShader(o[a[0]], o[a[1]])
        elif f == 'bindAttrib': G.glBindAttribLocation(o[a[0]], a[1], a[2])
        elif f == 'link':
            G.glLinkProgram(o[a[0]])
            if not G.glGetProgramiv(o[a[0]], G.GL_LINK_STATUS): raise SystemExit(G.glGetProgramInfoLog(o[a[0]]))
        elif f == 'location':
            o[a[0]] = G.glGetUniformLocation(o[a[1]], a[2])
            if o[a[0]] < 0: raise SystemExit('нет uniform ' + a[2])
        elif f == 'use': G.glUseProgram(o[a[0]])
        elif f == 'mat4': G.glUniformMatrix4fv(o[a[0]], 1, False, fl(a[1]))
        elif f == 'u3': G.glUniform3f(o[a[0]], *a[1:])
        elif f == 'u2': G.glUniform2f(o[a[0]], *a[1:])
        elif f == 'u1': G.glUniform1f(o[a[0]], a[1])
        elif f == 'u1i': G.glUniform1i(o[a[0]], a[1])
        elif f == 'buffer': o[a[0]] = G.glGenBuffers(1)
        elif f == 'bind': G.glBindBuffer(G.GL_ARRAY_BUFFER, o.get(a[0], 0))
        elif f == 'data':
            v = fl(a[0]); G.glBufferData(G.GL_ARRAY_BUFFER, v.nbytes, v, a[1])
        elif f == 'on': G.glEnableVertexAttribArray(a[0])
        elif f == 'off': G.glDisableVertexAttribArray(a[0])
        elif f == 'pointer': G.glVertexAttribPointer(a[0], a[1], G.GL_FLOAT, False, a[2], ctypes.c_void_p(a[3]))
        elif f == 'draw': G.glDrawArrays(*a)
        elif f == 'enable': G.glEnable(a[0])
        elif f == 'disable': G.glDisable(a[0])
        elif f == 'depthMask': G.glDepthMask(bool(a[0]))
        elif f == 'stencilFunc': G.glStencilFunc(*a)
        elif f == 'stencilOp': G.glStencilOp(*a)
        elif f == 'blend': G.glBlendFunc(*a)
        elif f == 'clear': G.glClear(a[0])
        elif f == 'clearColor': G.glClearColor(*a)
        elif f == 'viewport': G.glViewport(*a)
        elif f == 'frontFace': G.glFrontFace(a[0])
        elif f == 'texture': o[a[0]] = G.glGenTextures(1)
        elif f == 'u3v': G.glUniform3fv(o.get(a[0], -1), len(base64.b64decode(a[1])) // 12, np.frombuffer(base64.b64decode(a[1]), '<f4'))
        elif f == 'u4v': G.glUniform4fv(o.get(a[0], -1), len(base64.b64decode(a[1])) // 16, np.frombuffer(base64.b64decode(a[1]), '<f4'))
        elif f == 'mipmap': G.glGenerateMipmap(G.GL_TEXTURE_2D)
        elif f == 'bindTex': G.glBindTexture(G.GL_TEXTURE_2D, o.get(a[0], 0))
        elif f == 'activeTex': G.glActiveTexture(a[0])
        elif f == 'texImage': G.glTexImage2D(G.GL_TEXTURE_2D, 0, a[0], a[1], a[2], 0, a[0], a[3], None)
        elif f == 'texData': G.glTexImage2D(G.GL_TEXTURE_2D, 0, a[0], a[1], a[2], 0, a[0], a[3], base64.b64decode(a[4]))
        elif f == 'texParam': G.glTexParameteri(G.GL_TEXTURE_2D, a[0], a[1])
        elif f == 'framebuffer': o[a[0]] = G.glGenFramebuffers(1)
        elif f == 'bindFb': G.glBindFramebuffer(G.GL_FRAMEBUFFER, o.get(a[0], 0))
        elif f == 'fbTex': G.glFramebufferTexture2D(G.GL_FRAMEBUFFER, a[0], G.GL_TEXTURE_2D, o[a[1]], 0)
        elif f == 'renderbuffer': o[a[0]] = G.glGenRenderbuffers(1)
        elif f == 'bindRb': G.glBindRenderbuffer(G.GL_RENDERBUFFER, o.get(a[0], 0))
        elif f == 'rbStorage': G.glRenderbufferStorage(G.GL_RENDERBUFFER, a[0], a[1], a[2])
        elif f == 'fbRb': G.glFramebufferRenderbuffer(G.GL_FRAMEBUFFER, a[0], G.GL_RENDERBUFFER, o[a[1]])
        else: raise SystemExit('неизвестный вызов ' + f)
        if f == 'draw':
            e = G.glGetError()
            if e: raise SystemExit(f'ошибка GL {e} в draw{a}')
    G.glBindFramebuffer(G.GL_FRAMEBUFFER, 0)
    G.glFinish()
    px = G.glReadPixels(0, 0, W, H, G.GL_RGBA, G.GL_UNSIGNED_BYTE)
    img = Image.frombytes('RGBA', (W, H), px).transpose(Image.FLIP_TOP_BOTTOM)
    hud = os.path.join(d, 'hud-' + name + '.png')
    if os.path.exists(hud): img.alpha_composite(Image.open(hud).convert('RGBA'))
    img.convert('RGB').save(os.path.join(d, name + '.png'))
    print('кадр', name)
