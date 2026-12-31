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

NAMES = {  # имя в игре: исходник в art/textures
    'grass': 'grass_ground', 'sand': 'sand_01', 'asphalt': 'asphalt_04', 'brick': 'red_brick',
    'planks': 'weathered_brown_planks', 'plaster': 'white_plaster_02', 'roof': 'clay_roof_tiles_02',
}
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
print(f'всего {total // 1024} КБ')
