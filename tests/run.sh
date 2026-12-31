#!/usr/bin/env bash
# Проверки без телефона: логика на JVM, шейдеры, кадры в build/preview/*.png (нужен playwright).
# ./tests/run.sh logic — только логика.
set -euo pipefail
cd "$(dirname "$0")/.."
O=build/test; rm -rf "$O"; mkdir -p "$O"
S=src/io/github/vitalya2078/dronearena
javac -nowarn -encoding UTF-8 -d "$O" $S/{Game,Level,Nav,Enemies,EnemyRenderer,GameRenderer,Gfx,PostFx,Reflection,Ambience,HdriSky,Textures,CharModel,Mesh,Sprites,Shaders,Scene,Controls,Hud}.java \
  $(find tests -name '*.java')
export JAVA_TOOL_OPTIONS="${JAVA_TOOL_OPTIONS:-} -Dstdout.encoding=UTF-8 -Dfile.encoding=UTF-8"
java -cp "$O" io.github.vitalya2078.dronearena.LogicTest
java -cp "$O" io.github.vitalya2078.dronearena.EnemiesTest
java -cp "$O" io.github.vitalya2078.dronearena.IslandTest
[ "${1:-}" = logic ] && exit 0
rm -rf build/preview
java -Djava.awt.headless=true -Ddronearena.sky=res/raw/sky.bin -cp "$O" io.github.vitalya2078.dronearena.Preview build/preview res/drawable/icon.png
java -Djava.awt.headless=true -cp "$O" io.github.vitalya2078.dronearena.EnemyPreview build/preview/enemies.png
command -v glslangValidator >/dev/null && glslangValidator build/preview/*.vert build/preview/*.frag
NODE_PATH="${NODE_PATH:-$(npm root -g)}" node tests/preview.mjs build/preview
echo "Кадры: build/preview/"
