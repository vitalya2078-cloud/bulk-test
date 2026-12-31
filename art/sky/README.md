# Небо для острова
`kloofendal_48d_partly_cloudy_puresky_1k.hdr` — Poly Haven, авторы Greg Zaal и Jarod Guest, лицензия CC0
(можно использовать и менять свободно, указывать авторов не обязательно).
Страница: https://polyhaven.com/a/kloofendal_48d_partly_cloudy_puresky

- Radiance HDR (RGBE), панорама 1024×512. Нижняя половина — размытое отражение неба, земли нет.
- Солнце: высота 48°, по горизонтали 0,59 ширины. В игре солнце (0,42; 0,72; 0,55), высота 46°:
  панораму повернуть по азимуту так, чтобы солнца совпали, иначе тени пойдут не туда.
- Это исходник, в APK он не попадает. Для игры: `python3 tools/hdri.py art/sky/kloofendal_48d_partly_cloudy_puresky_1k.hdr res/raw/sky.bin` (см. HANDOFF, «Небо HDRI»).
