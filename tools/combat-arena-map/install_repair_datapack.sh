#!/usr/bin/env bash
# 把 repair_arena 函数包复制进开发存档（不经过 MCP）。
set -euo pipefail
ROOT="$(cd "$(dirname "$0")" && pwd)"
RUN_CLIENT="${MCBOT_RUN_CLIENT:-$(cd "$ROOT/../../run/client" && pwd)}"
WORLD_NAME="${MCBOT_WORLD:-MCBot Combat Lab 2026-12-06}"
DEST="$RUN_CLIENT/saves/$WORLD_NAME/datapacks/mcbot-combat-arena"

rm -rf "$DEST"
mkdir -p "$DEST"
cp "$ROOT/datapack/pack.mcmeta" "$DEST/"
cp -R "$ROOT/datapack/data" "$DEST/data"

echo "已安装 datapack -> $DEST"
echo "进该存档后（需开启作弊）："
echo "  /reload"
echo "  /function mcbot:repair_arena"