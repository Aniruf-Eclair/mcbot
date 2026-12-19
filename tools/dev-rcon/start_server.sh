#!/usr/bin/env bash
# 专用开发服 + RCON（与 runClient 并行；世界为 Combat Lab 副本，见 run/server/world）
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
MOD="$ROOT"
CLIENT_SAVE="$MOD/run/client/saves/MCBot Combat Lab 2026-12-06"
SERVER_WORLD="$MOD/run/server/world"

if [[ ! -f "$CLIENT_SAVE/level.dat" ]]; then
  echo "找不到客户端存档: $CLIENT_SAVE" >&2
  exit 1
fi

mkdir -p "$MOD/run/server"
if [[ ! -f "$MOD/run/server/eula.txt" ]]; then
  echo "eula=true" > "$MOD/run/server/eula.txt"
fi

echo "同步世界副本 -> $SERVER_WORLD"
rsync -a --delete "$CLIENT_SAVE/" "$SERVER_WORLD/"

export JAVA_HOME="${JAVA_HOME:-$(/usr/libexec/java_home -v 17)}"
cd "$MOD"
exec ./gradlew :platform:forge:runServer -Dnet.minecraftforge.gradle.check.certs=false