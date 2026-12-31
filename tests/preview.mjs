// Повторяет в WebGL вызовы OpenGL, записанные Preview.java, и кладёт сверху HUD.
import { createRequire } from 'module';
import fs from 'fs';
const require = createRequire(import.meta.url);
const { chromium } = require('playwright');
const dir = process.argv[2];
const { w, h, names } = JSON.parse(fs.readFileSync(dir + '/frames.json', 'utf8'));
const browser = await chromium.launch({ args: ['--use-gl=angle', '--use-angle=swiftshader', '--enable-unsafe-swiftshader'] });
try {
  await Promise.all(names.map(async name => {
    const page = await browser.newPage({ viewport: { width: w, height: h } });
    await page.setContent(`<body style="margin:0"><canvas id=c width=${w} height=${h} style="position:absolute"></canvas><img id=h style="position:absolute">`);
    const calls = JSON.parse(fs.readFileSync(`${dir}/${name}.json`, 'utf8'));
    const hud = 'data:image/png;base64,' + fs.readFileSync(`${dir}/hud-${name}.png`).toString('base64');
    await page.evaluate(async ({ calls, hud }) => {
      const gl = document.getElementById('c').getContext('webgl', { alpha: false, stencil: true, antialias: true, preserveDrawingBuffer: true });
      const o = [null], fl = s => new Float32Array(Uint8Array.from(atob(s), c => c.charCodeAt(0)).buffer), AB = gl.ARRAY_BUFFER;
      const packed = {}; // какие буферы хранят глубину вместе с трафаретом
      let rb = 0;
      const run = {
        shader: (i, t) => o[i] = gl.createShader(t), source: (i, s) => gl.shaderSource(o[i], s),
        compile: i => { gl.compileShader(o[i]); if (!gl.getShaderParameter(o[i], gl.COMPILE_STATUS)) throw new Error(gl.getShaderInfoLog(o[i])); },
        program: i => o[i] = gl.createProgram(), attach: (p, s) => gl.attachShader(o[p], o[s]),
        bindAttrib: (p, i, n) => gl.bindAttribLocation(o[p], i, n),
        link: p => { gl.linkProgram(o[p]); if (!gl.getProgramParameter(o[p], gl.LINK_STATUS)) throw new Error(gl.getProgramInfoLog(o[p])); },
        location: (i, p, n) => { o[i] = gl.getUniformLocation(o[p], n); if (!o[i]) throw new Error('нет uniform ' + n); },
        use: p => gl.useProgram(o[p]), mat4: (l, v) => gl.uniformMatrix4fv(o[l], false, fl(v)),
        u3: (l, x, y, z) => gl.uniform3f(o[l], x, y, z), u3v: (l, d) => gl.uniform3fv(o[l], fl(d)), u4v: (l, d) => gl.uniform4fv(o[l], fl(d)), u1: (l, x) => gl.uniform1f(o[l], x),
        buffer: i => o[i] = gl.createBuffer(), bind: b => gl.bindBuffer(AB, o[b]), data: (v, u) => gl.bufferData(AB, fl(v), u),
        on: i => gl.enableVertexAttribArray(i), off: i => gl.disableVertexAttribArray(i),
        pointer: (i, n, s, f) => gl.vertexAttribPointer(i, n, gl.FLOAT, false, s, f), draw: (m, f, n) => gl.drawArrays(m, f, n),
        enable: c => gl.enable(c), disable: c => gl.disable(c), depthMask: b => gl.depthMask(b),
        stencilFunc: (f, r, m) => gl.stencilFunc(f, r, m), stencilOp: (a, b, c) => gl.stencilOp(a, b, c),
        blend: (a, b) => gl.blendFunc(a, b), clear: m => gl.clear(m), viewport: (...a) => gl.viewport(...a),
        u1i: (l, x) => gl.uniform1i(o[l], x), frontFace: m => gl.frontFace(m), u2: (l, x, y) => gl.uniform2f(o[l], x, y),
        texture: i => o[i] = gl.createTexture(), bindTex: t => gl.bindTexture(gl.TEXTURE_2D, o[t] || null), mipmap: () => gl.generateMipmap(gl.TEXTURE_2D),
        activeTex: u => gl.activeTexture(u), texParam: (p, v) => gl.texParameteri(gl.TEXTURE_2D, p, v),
        texImage: (f, w, h, t) => gl.texImage2D(gl.TEXTURE_2D, 0, f, w, h, 0, f, t, null),
        texData: (f, w, h, t, d) => gl.texImage2D(gl.TEXTURE_2D, 0, f, w, h, 0, f, t, Uint8Array.from(atob(d), c => c.charCodeAt(0))),
        framebuffer: i => o[i] = gl.createFramebuffer(), bindFb: f => gl.bindFramebuffer(gl.FRAMEBUFFER, o[f] || null),
        fbTex: (a, t) => gl.framebufferTexture2D(gl.FRAMEBUFFER, a, gl.TEXTURE_2D, o[t], 0),
        renderbuffer: i => o[i] = gl.createRenderbuffer(), bindRb: r => { rb = r; gl.bindRenderbuffer(gl.RENDERBUFFER, o[r] || null); },
        rbStorage: (f, w, h) => { packed[rb] = f === 0x88F0; gl.renderbufferStorage(gl.RENDERBUFFER, packed[rb] ? gl.DEPTH_STENCIL : f, w, h); },
        fbRb: (a, r) => { if (a !== 0x8D20) gl.framebufferRenderbuffer(gl.FRAMEBUFFER, a === 0x8D00 && packed[r] ? gl.DEPTH_STENCIL_ATTACHMENT : a, gl.RENDERBUFFER, o[r]); },
      };
      for (const [f, ...a] of calls) {
        run[f](...a);
        const e = f === 'draw' && gl.getError();
        if (e) throw new Error(`ошибка GL ${e} в ${f}(${a})`);
      }
      const img = document.getElementById('h'); img.src = hud; await img.decode();
    }, { calls, hud });
    await page.screenshot({ path: `${dir}/${name}.png` });
  }));
} finally { await browser.close(); }
