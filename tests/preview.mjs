// Рисует кадры из Preview.java в WebGL теми же шейдерами, что и на телефоне.
import { createRequire } from 'module';
import fs from 'fs';
const require = createRequire(import.meta.url);
const { chromium } = require('playwright');
const dir = process.argv[2];
const data = JSON.parse(fs.readFileSync(dir + '/frames.json', 'utf8'));
const browser = await chromium.launch({ args: ['--use-gl=angle', '--use-angle=swiftshader', '--enable-unsafe-swiftshader'] });
const page = await browser.newPage({ viewport: { width: data.w, height: data.h } });
page.on('pageerror', e => { console.error(e); process.exitCode = 1; });
await page.setContent('<body style="margin:0"><canvas id=c style="position:absolute"></canvas><img id=h style="position:absolute">');
for (const f of data.frames) {
  const hud = 'data:image/png;base64,' + fs.readFileSync(`${dir}/hud-${f.name}.png`).toString('base64');
  const err = await page.evaluate(async ({ d, f, hud }) => {
    const cv = document.getElementById('c'); cv.width = d.w; cv.height = d.h;
    const gl = window.gl ||= cv.getContext('webgl', { alpha: false, antialias: true, preserveDrawingBuffer: true });
    const fl = s => new Float32Array(Uint8Array.from(atob(s), c => c.charCodeAt(0)).buffer);
    const prog = (v, fr, ...at) => {
      const p = gl.createProgram();
      for (const [t, s] of [[gl.VERTEX_SHADER, v], [gl.FRAGMENT_SHADER, fr]]) {
        const o = gl.createShader(t); gl.shaderSource(o, s); gl.compileShader(o);
        if (!gl.getShaderParameter(o, gl.COMPILE_STATUS)) throw new Error(gl.getShaderInfoLog(o));
        gl.attachShader(p, o);
      }
      at.forEach((n, i) => gl.bindAttribLocation(p, i, n)); gl.linkProgram(p);
      if (!gl.getProgramParameter(p, gl.LINK_STATUS)) throw new Error(gl.getProgramInfoLog(p));
      return p;
    };
    const W = prog(d.wv, d.wf, 'aPos', 'aNor', 'aCol', 'aMat'), P = prog(d.pv, d.pf, 'aPos', 'aUv', 'aCol'), S = prog(d.sv, d.sf, 'aPos', 'aDir');
    const draw = (p, b64, mode, stride, ...sz) => {
      const v = fl(b64); if (!v.length) return;
      gl.useProgram(p); gl.bindBuffer(gl.ARRAY_BUFFER, gl.createBuffer()); gl.bufferData(gl.ARRAY_BUFFER, v, gl.STREAM_DRAW);
      let o = 0;
      for (let i = 0; i < 4; i++) if (i < sz.length) { gl.enableVertexAttribArray(i); gl.vertexAttribPointer(i, sz[i], gl.FLOAT, false, stride * 4, o * 4); o += sz[i]; } else gl.disableVertexAttribArray(i);
      if (p !== S) gl.uniformMatrix4fv(gl.getUniformLocation(p, 'uVP'), false, fl(f.vp));
      if (p === W) gl.uniform3fv(gl.getUniformLocation(p, 'uCam'), fl(f.cam));
      gl.drawArrays(mode, 0, v.length / stride);
    };
    const mesh = b => draw(W, b, gl.TRIANGLES, 11, 3, 3, 3, 2);
    const spr = (b, dst) => { gl.disable(gl.CULL_FACE); gl.blendFunc(gl.SRC_ALPHA, dst); draw(P, b, gl.TRIANGLES, 9, 3, 2, 4); gl.enable(gl.CULL_FACE); };
    gl.viewport(0, 0, d.w, d.h); gl.enable(gl.CULL_FACE); gl.depthMask(true); gl.disable(gl.BLEND);
    gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT);
    gl.disable(gl.DEPTH_TEST); draw(S, f.sky, gl.TRIANGLE_STRIP, 5, 2, 3); gl.enable(gl.DEPTH_TEST);
    mesh(f.world); mesh(f.actors);
    gl.depthMask(false); gl.enable(gl.BLEND); spr(f.shadows, gl.ONE_MINUS_SRC_ALPHA); spr(f.glows, gl.ONE);
    if (f.weapon) { gl.depthMask(true); gl.disable(gl.BLEND); gl.clear(gl.DEPTH_BUFFER_BIT); mesh(f.weapon); gl.enable(gl.BLEND); spr(f.weaponGlows, gl.ONE); }
    const h = document.getElementById('h'); h.src = hud; await h.decode();
    return gl.getError();
  }, { d: { ...data, frames: 0 }, f, hud });
  if (err) { console.error('GL error', err, f.name); process.exitCode = 1; }
  await page.screenshot({ path: `${dir}/${f.name}.png` });
}
await browser.close();
