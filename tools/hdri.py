#!/usr/bin/env python3
"""Готовит небо HDRI для игры: Radiance .hdr (как на Poly Haven) -> res/raw/sky.bin.
Формат sky.bin: 'SKY1', ширина, высота (int32 LE), поворот по горизонтали в радианах, цвет дымки у горизонта (3)
и цвет света с неба (3) (float32 LE), затем пиксели RGBM (по 4 байта: цвет / (M * 8) и M), строки сверху вниз.
Берётся только верхняя половина панорамы (от зенита до горизонта): ниже горизонта в игре море, а отражение
смотрит вверх. Цвета дымки и неба уже в тех же единицах, что у Level.Look (после тонирования, как в шейдере).
Поворот подобран так, чтобы солнце на карте стояло там же по сторонам света, где солнце игры
(направление (0.42, 0.72, 0.55)), и тени не спорили с небом. Высоту солнца над горизонтом не меняет.
Запуск: python3 tools/hdri.py карта.hdr res/raw/sky.bin [ширина=1024]
"""
import math, struct, sys
import numpy as np
from PIL import Image

RANGE = 8.0

def read_hdr(path):
    f = open(path, 'rb')
    if not f.readline().startswith(b'#?'): raise SystemExit('это не Radiance .hdr')
    while True:
        line = f.readline()
        if line in (b'\n', b''): break
        if line.startswith(b'FORMAT=') and b'32-bit_rle_rgbe' not in line: raise SystemExit('нужен формат RGBE')
    dims = f.readline().split()
    if dims[0] != b'-Y' or dims[2] != b'+X': raise SystemExit('ориентация не поддержана: ' + repr(dims))
    h, w = int(dims[1]), int(dims[3])
    data = f.read()
    out = np.zeros((h, w, 4), np.uint8)
    p = 0
    for y in range(h):
        if w >= 8 and w < 32768 and data[p] == 2 and data[p + 1] == 2 and (data[p + 2] << 8 | data[p + 3]) == w:
            p += 4
            for c in range(4):  # новое RLE: каналы по отдельности
                x = 0
                while x < w:
                    n = data[p]; p += 1
                    if n > 128:
                        n -= 128; out[y, x:x + n, c] = data[p]; p += 1
                    else:
                        out[y, x:x + n, c] = np.frombuffer(data, np.uint8, n, p); p += n
                    x += n
        else:  # без сжатия
            out[y] = np.frombuffer(data, np.uint8, w * 4, p).reshape(w, 4); p += w * 4
    rgbe = out.astype(np.float32)
    e = rgbe[..., 3]
    scale = np.where(e > 0, np.ldexp(1.0, (e - 136).astype(np.int32)), 0.0)
    return rgbe[..., :3] * scale[..., None]

def main():
    src, dst = sys.argv[1], sys.argv[2]
    width = int(sys.argv[3]) if len(sys.argv) > 3 else 1024
    img = read_hdr(src)
    h0, w0 = img.shape[:2]
    # уменьшение среднее по блокам, чтобы не терять яркость солнца целиком
    W, H = width, width // 4
    img_top = img[: h0 // 2]
    small = np.stack([np.asarray(Image.fromarray(np.ascontiguousarray(img_top[..., c])).resize((W, H), Image.BOX)) for c in range(3)], -1)
    # солнце: самый яркий пиксель верхней половины исходной карты
    lum = img[: h0 // 2].mean(-1)
    sy, sx = np.unravel_index(np.argmax(lum), lum.shape)
    sun_lon = (sx + 0.5) / w0 * 2 * math.pi - math.pi   # долгота солнца на карте
    game = (0.42, 0.72, 0.55)
    want_lon = math.atan2(game[2], game[0])            # такая же формула, как в шейдере
    rot = want_lon - sun_lon
    m = np.clip(small.max(-1) / RANGE, 1e-6, 1.0)
    m = np.ceil(m * 255) / 255
    rgb = np.clip(small / (m[..., None] * RANGE), 0, 1)
    out = np.concatenate([np.round(rgb * 255), np.round(m[..., None] * 255)], -1).astype(np.uint8)
    def tone(c):  # как в SKY_HDRI_F
        c = c * 1.3  # uExposure в GameRenderer
        c = c / (1 + c * 0.35)
        return np.power(c, 1 / 2.2)
    lat = math.pi / 2 - (np.arange(H) + 0.5) / H * (math.pi / 2)
    shown = tone(np.minimum(small, RANGE))
    ring = shown[lat < math.radians(8)].reshape(-1, 3).mean(0)          # дымка у горизонта
    wgt = (np.sin(lat) * np.cos(lat))[:, None, None] * np.ones((1, W, 1))  # свет сверху, по косинусу
    amb = (shown * wgt).sum((0, 1)) / wgt.sum((0, 1))
    with open(dst, 'wb') as f:
        f.write(b'SKY1' + struct.pack('<iif6f', W, H, rot, *ring, *amb))
        f.write(out.tobytes())
    print(f'{src}: {w0}x{h0} -> {W}x{H}, солнце на высоте {90 - (sy + 0.5) / h0 * 180:.0f}°, поворот {math.degrees(rot):.0f}°, '
          f'файл {W * H * 4 // 1024} КБ, дымка {np.round(ring, 2)}, небо {np.round(amb, 2)}')

if __name__ == '__main__':
    main()
