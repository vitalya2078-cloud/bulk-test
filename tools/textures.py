#!/usr/bin/env python3
"""Готовит текстуры для APK из art/textures (Poly Haven, CC0) -> res/raw/tex_<имя>.jpg.
Каждая картинка уменьшается до 512x512 и делится на свой средний цвет (среднее = 0,5 по каждому каналу):
игра умножает её на цвет поверхности из уровня, поэтому палитра острова остаётся прежней, а картинка даёт
узор, швы и пятна. Шейдер: цвет = цвет_уровня * текстура * 2.
Запуск: python3 tools/textures.py [размер=512]
"""
import sys
import numpy as np
from PIL import Image

NAMES = {  # имя в игре: исходник в art/textures (порядок = номер материала в шейдере, с 1)
    'grass': 'grass_ground', 'sand': 'sand_01', 'asphalt': 'asphalt_04', 'brick': 'red_brick',
    'planks': 'weathered_brown_planks', 'plaster': 'white_plaster_02', 'roof': 'clay_roof_tiles_02',
    'leafy': 'leafy_grass', 'dirt': 'dirt_floor', 'concrete': 'concrete_wall_008', 'slates': 'roof_slates_03',
}
TILE, GUT = 256, 8  # атлас рельефа: 4x4 клетки по 256, по краям 8 точек повтора (чтобы мип-уровни не смешивали соседей)
size = int(sys.argv[1]) if len(sys.argv) > 1 else 512
total = 0
for game, src in NAMES.items():
    im = Image.open(f'art/textures/{src}_diff.jpg').convert('RGB').resize((size, size), Image.LANCZOS)
    a = np.asarray(im).astype(np.float32) / 255.0
    lin = a ** 2.2                       # усреднять в линейном свете
    mean = lin.reshape(-1, 3).mean(0)
    d = np.clip(lin / mean * 0.5 ** 2.2, 0, 1) ** (1 / 2.2)  # среднее 0,5 в гамме, как в шейдере
    out = f'res/raw/tex_{game}.jpg'
    Image.fromarray(np.round(d * 255).astype(np.uint8)).save(out, quality=85, optimize=True)
    n = len(open(out, 'rb').read()); total += n
    print(f'{out}: {n // 1024} КБ')
# атлас карт рельефа (нормали, OpenGL): клетка k = номер материала - 1, слева направо, сверху вниз
atlas = np.zeros((TILE * 4, TILE * 4, 3), np.uint8); atlas[..., 2] = 255; atlas[..., :2] = 128
inner = TILE - 2 * GUT
for k, src in enumerate(NAMES.values()):
    n = np.asarray(Image.open(f'art/textures/{src}_nor_gl.jpg').convert('RGB').resize((inner, inner), Image.LANCZOS))
    t = np.pad(n, ((GUT, GUT), (GUT, GUT), (0, 0)), mode='wrap')
    y, x = divmod(k, 4)
    atlas[y * TILE:(y + 1) * TILE, x * TILE:(x + 1) * TILE] = t
Image.fromarray(atlas).save('res/raw/tex_normals.jpg', quality=88, optimize=True)
n = len(open('res/raw/tex_normals.jpg', 'rb').read()); total += n
print(f'res/raw/tex_normals.jpg: {n // 1024} КБ (атлас 1024, клетка {TILE}, поле {GUT})')
print(f'всего {total // 1024} КБ')
