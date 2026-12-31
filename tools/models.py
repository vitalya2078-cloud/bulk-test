#!/usr/bin/env python3
"""Переводит солдата Quaternius (glb, CC0) в res/raw/soldier.bin для игры (скелет считает видеокарта).
Берёт геометрию из Soldier_Male.glb, цвета из обоих файлов (зелёный — враги, синий — игрок) и анимации,
кадры которых запекаются в матрицы костей с частотой FPS. Модель приводится к росту 1,8 м, стопы на y=0,
лицом к +Z. Последняя матрица каждого кадра — кисть FistR (к ней игра крепит автомат).

Формат (little endian): 'MDL1', V, I, J, M, C (int32)
  вершины V x [pos f32 x3, normal i8 x3, материал u8, кости u8 x4, веса u8 x4]  (24 байта)
  индексы I x u16
  цвета M x [враг rgb f32 x3, игрок rgb f32 x3] (sRGB)
  клипы C x [имя 16 байт, fps f32, кадров i32, повтор i32, кадры x (J+1) x 12 f32 (матрица 3x4 по строкам)]
Запуск: python3 tools/models.py
"""
import json, struct, math
import numpy as np

FPS = 20
CLIPS = [('Idle', True), ('Walk', True), ('Run', True), ('Shoot_OneHanded', False), ('RecieveHit', False), ('Defeat', False)]

def load(path):
    b = open(path, 'rb').read()
    L = struct.unpack('<I', b[12:16])[0]
    j = json.loads(b[20:20 + L])
    off = 20 + L
    blen = struct.unpack('<I', b[off:off + 4])[0]
    binary = b[off + 8: off + 8 + blen]
    return j, binary

TYPES = {5126: np.float32, 5123: np.uint16, 5121: np.uint8, 5125: np.uint32, 5122: np.int16, 5120: np.int8}
SIZES = {'SCALAR': 1, 'VEC2': 2, 'VEC3': 3, 'VEC4': 4, 'MAT4': 16}

def acc(j, binary, i):
    a = j['accessors'][i]; v = j['bufferViews'][a['bufferView']]
    dt = TYPES[a['componentType']]; n = SIZES[a['type']]
    start = v.get('byteOffset', 0) + a.get('byteOffset', 0)
    stride = v.get('byteStride', 0)
    if stride and stride != n * np.dtype(dt).itemsize:
        raw = np.frombuffer(binary, np.uint8, a['count'] * stride, start).reshape(a['count'], stride)
        out = raw[:, :n * np.dtype(dt).itemsize].copy().view(dt).reshape(a['count'], n)
    else:
        out = np.frombuffer(binary, dt, a['count'] * n, start).reshape(a['count'], n)
    if a.get('normalized'):
        out = out.astype(np.float32) / np.iinfo(dt).max
    return out

def quat_mat(q):
    x, y, z, w = q
    return np.array([[1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w)],
                     [2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w)],
                     [2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y)]])

def trs(t, r, s):
    m = np.eye(4); m[:3, :3] = quat_mat(r) * np.array(s)[None, :]; m[:3, 3] = t
    return m

def slerp(a, b, t):
    d = np.dot(a, b)
    if d < 0: b = -b; d = -d
    if d > 0.9995: q = a + (b - a) * t; return q / np.linalg.norm(q)
    th = math.acos(d); s = math.sin(th)
    return (math.sin((1 - t) * th) * a + math.sin(t * th) * b) / s

def main():
    j, binary = load('art/models/Soldier_Male.glb')
    jb, _ = load('art/models/BlueSoldier_Male.glb')
    nodes = j['nodes']
    parent = {}
    for i, n in enumerate(nodes):
        for c in n.get('children', []): parent[c] = i
    rest = [(np.array(n.get('translation', [0, 0, 0]), float), np.array(n.get('rotation', [0, 0, 0, 1]), float),
             np.array(n.get('scale', [1, 1, 1]), float)) for n in nodes]

    def globals_(pose):
        g = [None] * len(nodes)
        def get(i):
            if g[i] is None:
                m = trs(*pose[i]); g[i] = get(parent[i]) @ m if i in parent else m
            return g[i]
        for i in range(len(nodes)): get(i)
        return g

    skin = j['skins'][0]; joints = skin['joints']; J = len(joints)
    inv = acc(j, binary, skin['inverseBindMatrices']).reshape(J, 4, 4).transpose(0, 2, 1)
    prim = j['meshes'][0]['primitives']
    pos = acc(j, binary, prim[0]['attributes']['POSITION']).astype(np.float64)
    nor = acc(j, binary, prim[0]['attributes']['NORMAL']).astype(np.float64)
    jnt = acc(j, binary, prim[0]['attributes']['JOINTS_0']).astype(np.int32)
    wgt = acc(j, binary, prim[0]['attributes']['WEIGHTS_0']).astype(np.float64)
    wgt = wgt / wgt.sum(1, keepdims=True)
    V = len(pos)
    mat = np.zeros(V, np.uint8); idx = []
    for k, p in enumerate(prim):
        ii = acc(j, binary, p['indices']).reshape(-1)
        mat[ii] = p['material']; idx.append(ii)
    idx = np.concatenate(idx).astype(np.uint16)

    def skin_mats(pose):
        g = globals_(pose)
        return np.array([g[joints[k]] @ inv[k] for k in range(J)]), g

    # нормировка по позе покоя Idle кадр 0: рост 1,8 м, стопы на 0, центр по x,z
    def deform(sm):
        out = np.zeros((V, 3))
        h = np.c_[pos, np.ones(V)]
        for w in range(4):
            out += wgt[:, w:w + 1] * np.einsum('vij,vj->vi', sm[jnt[:, w]], h)[:, :3]
        return out
    sm0, _ = skin_mats(rest)
    p0 = deform(sm0)
    lo, hi = p0.min(0), p0.max(0)
    scale = 1.8 / (hi[1] - lo[1])
    fix = np.eye(4); fix[:3, :3] *= scale
    fix[:3, 3] = [-(lo[0] + hi[0]) / 2 * scale, -lo[1] * scale, -(lo[2] + hi[2]) / 2 * scale]
    # лицом к +Z: нос (материал Face) должен быть с +Z стороны
    face = p0[mat == 4].mean(0)
    if face[2] < (lo[2] + hi[2]) / 2:
        rot = np.diag([-1.0, 1.0, -1.0, 1.0]); fix = rot @ fix
    fist = next(i for i, n in enumerate(nodes) if n.get('name') == 'FistR')

    anims = {a['name']: a for a in j['animations']}
    clips = []
    for name, loop in CLIPS:
        a = anims[name]
        tracks = []
        dur = 0
        for ch in a['channels']:
            s = a['samplers'][ch['sampler']]
            t = acc(j, binary, s['input']).reshape(-1); v = acc(j, binary, s['output'])
            tracks.append((ch['target']['node'], ch['target']['path'], t, v)); dur = max(dur, t[-1])
        n = max(2, int(round(dur * FPS)) + (0 if loop else 1))
        frames = []
        for f in range(n):
            tt = f / FPS if loop else min(dur, f / FPS)
            pose = [list(r) for r in rest]
            for node, path, t, v in tracks:
                k = np.searchsorted(t, tt) if tt > t[0] else 0
                if k == 0 or k >= len(t): val = v[min(k, len(t) - 1)].astype(float)
                else:
                    u = (tt - t[k - 1]) / (t[k] - t[k - 1])
                    val = slerp(v[k - 1].astype(float), v[k].astype(float), u) if path == 'rotation' else v[k - 1] * (1 - u) + v[k] * u
                pose[node][{'translation': 0, 'rotation': 1, 'scale': 2}[path]] = np.array(val, float)
            sm, g = skin_mats(pose)
            ms = [fix @ m for m in sm] + [fix @ g[fist]]
            frames.append(np.array([m[:3, :] for m in ms], np.float32))
        clips.append((name, loop, frames))
        print(f'{name}: {n} кадров, {dur:.2f} с')

    def srgb(c):
        c = np.clip(np.array(c[:3]), 0, 1)
        return np.where(c <= 0.0031308, c * 12.92, 1.055 * c ** (1 / 2.4) - 0.055)
    cols = [(srgb(a['pbrMetallicRoughness']['baseColorFactor']), srgb(b['pbrMetallicRoughness']['baseColorFactor']))
            for a, b in zip(j['materials'], jb['materials'])]

    with open('res/raw/soldier.bin', 'wb') as f:
        f.write(b'MDL1' + struct.pack('<5i', V, len(idx), J, len(cols), len(clips)))
        n8 = np.clip(np.round(nor / np.linalg.norm(nor, axis=1, keepdims=True) * 127), -127, 127).astype(np.int8)
        w8 = np.round(wgt * 255).astype(np.int32)
        w8[:, 0] += 255 - w8.sum(1)
        for i in range(V):
            f.write(struct.pack('<3f', *pos[i]) + n8[i].tobytes() + bytes([mat[i]]) +
                    bytes(np.clip(jnt[i], 0, 255).astype(np.uint8)) + bytes(np.clip(w8[i], 0, 255).astype(np.uint8)))
        f.write(idx.tobytes())
        for a, b in cols: f.write(struct.pack('<6f', *a, *b))
        for name, loop, frames in clips:
            f.write(name.encode()[:16].ljust(16, b'\0') + struct.pack('<fii', FPS, len(frames), 1 if loop else 0))
            for fr in frames: f.write(fr.astype('<f4').tobytes())
    import os
    print(f'res/raw/soldier.bin: {os.path.getsize("res/raw/soldier.bin") // 1024} КБ, вершин {V}, треугольников {len(idx) // 3}, костей {J}, масштаб {scale:.5f}')

main()
