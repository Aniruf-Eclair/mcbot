#!/usr/bin/env python3
"""Combat arena map: RCON 拉实体 + 本地 EntityGroupWorker 快照聚群。"""
from __future__ import annotations

import json
import math
import os
import re
import sys
import uuid
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

ROOT = Path(__file__).resolve().parent
sys.path.insert(0, str(ROOT.parent / "dev-rcon"))
from rcon_lib import RconClient  # noqa: E402

from entity_group_snapshot import EntityGroupSticky, compute_entity_groups  # noqa: E402

_ENTITY_GROUP_STICKY = EntityGroupSticky()

LISTEN_HOST = os.environ.get("COMBAT_MAP_HOST", "127.0.0.1")
LISTEN_PORT = int(os.environ.get("COMBAT_MAP_PORT", "8765"))
RCON_HOST = os.environ.get("MCBOT_RCON_HOST", "127.0.0.1")
RCON_PORT = int(os.environ.get("MCBOT_RCON_PORT", "25575"))
RCON_PASSWORD = os.environ.get("MCBOT_RCON_PASSWORD", "mcbot-local-dev")
MAX_HOSTILES = int(os.environ.get("COMBAT_MAP_MAX_HOSTILES", "20"))

# RCON 广域扫描时排除的非战斗实体（其余一律当敌对/可攻击目标画红点，含模组怪）。
SCAN_EXCLUDE_TYPES = (
    "minecraft:player",
    "minecraft:item",
    "minecraft:experience_orb",
    "minecraft:arrow",
    "minecraft:spectral_arrow",
    "minecraft:trident",
    "minecraft:snowball",
    "minecraft:egg",
    "minecraft:ender_pearl",
    "minecraft:eye_of_ender",
    "minecraft:firework_rocket",
    "minecraft:armor_stand",
    "minecraft:item_frame",
    "minecraft:glow_item_frame",
    "minecraft:painting",
    "minecraft:text_display",
    "minecraft:block_display",
    "minecraft:item_display",
    "minecraft:marker",
    "minecraft:area_effect_cloud",
    "minecraft:lightning_bolt",
    "minecraft:fishing_bobber",
    "minecraft:falling_block",
    "minecraft:tnt",
)

# 专服 #minecraft:hostile 不可靠时的补充枚举
HOSTILE_TYPES_FALLBACK = (
    "minecraft:zombie",
    "minecraft:husk",
    "minecraft:drowned",
    "minecraft:skeleton",
    "minecraft:creeper",
    "minecraft:spider",
    "minecraft:enderman",
    "minecraft:witch",
    "minecraft:phantom",
    "minecraft:pillager",
    "minecraft:blaze",
    "minecraft:slime",
)

POS_RE = re.compile(
    r"\[(?P<x>[-+]?[0-9]*\.?[0-9]+)d,\s*(?P<y>[-+]?[0-9]*\.?[0-9]+)d,\s*(?P<z>[-+]?[0-9]*\.?[0-9]+)d\]"
)
LIST_RE = re.compile(r":\s*(.+)$")
ID_RE = re.compile(r'id:\s*"?([^"\]]+)"?')
UUID_INT_RE = re.compile(r"\[I;\s*(-?\d+),\s*(-?\d+),\s*(-?\d+),\s*(-?\d+)\]")


def parse_pos(text: str) -> dict[str, float] | None:
    m = POS_RE.search(text)
    if not m:
        return None
    return {k: float(m.group(k)) for k in ("x", "y", "z")}


def parse_uuid(text: str) -> str | None:
    m = UUID_INT_RE.search(text)
    if m:
        u32 = lambda v: int(v) & 0xFFFFFFFF
        ints = [int(x) for x in m.groups()]
        msb = (u32(ints[0]) << 32) | u32(ints[1])
        lsb = (u32(ints[2]) << 32) | u32(ints[3])
        combined = msb << 64 | lsb
        return str(uuid.UUID(int=combined))
    # 1.20 uuid as int pair sometimes — try standard string
    m2 = re.search(
        r"([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})",
        text,
        re.I,
    )
    return m2.group(1) if m2 else None


def parse_player_names(list_out: str) -> list[str]:
    if "no players" in list_out.lower():
        return []
    m = LIST_RE.search(list_out.strip())
    if not m:
        return []
    tail = m.group(1).strip()
    if not tail:
        return []
    return [p.strip() for p in tail.split(",") if p.strip()]


def parse_entity_id(text: str) -> str | None:
    m = ID_RE.search(text)
    if m:
        return m.group(1)
    return None


def parse_entity_display_name(text: str) -> str | None:
    line = text.strip().splitlines()[0] if text.strip() else ""
    marker = " has the following entity data"
    if marker not in line:
        return None
    label = line.split(marker, 1)[0].strip()
    return label or None


def _label_to_type_id(label: str) -> str:
    slug = label.lower().replace(" ", "_")
    return f"minecraft:{slug}"


def _exclude_selector_fragment() -> str:
    return "".join(f",type=!{t}" for t in SCAN_EXCLUDE_TYPES)


def _reset_scan_tags() -> None:
    rcon.command("execute as @e[tag=mcbot_map_scan] run tag @s remove mcbot_map_scan")
    rcon.command("execute as @e[tag=mcbot_map_done] run tag @s remove mcbot_map_done")


def _tag_next_hostile(sx: int, sy: int, sz: int, dist: int) -> bool:
    base = (
        f"execute as @e[distance=..{dist},x={sx},y={sy},z={sz},"
        "tag=!mcbot_map_scan,tag=!mcbot_map_done"
    )
    out = rcon.command(
        f"{base}{_exclude_selector_fragment()},limit=1,sort=nearest] run tag @s add mcbot_map_scan"
    )
    if "Added tag" in out:
        return True
    out = rcon.command(
        f"execute as @e[type=#minecraft:hostile,distance=..{dist},x={sx},y={sy},z={sz},"
        "tag=!mcbot_map_scan,tag=!mcbot_map_done,limit=1] run tag @s add mcbot_map_scan"
    )
    if "Added tag" in out:
        return True
    for mob_type in HOSTILE_TYPES_FALLBACK:
        out = rcon.command(
            f"execute as @e[type={mob_type},distance=..{dist},x={sx},y={sy},z={sz},"
            "tag=!mcbot_map_scan,tag=!mcbot_map_done,limit=1] run tag @s add mcbot_map_scan"
        )
        if "Added tag" in out:
            return True
    return False


def _read_tagged_hostile() -> tuple[dict[str, float], str, str] | None:
    pos_out = rcon.command(
        "execute as @e[tag=mcbot_map_scan,limit=1,sort=arbitrary] run data get entity @s Pos"
    )
    pos = parse_pos(pos_out)
    if not pos:
        return None
    label = parse_entity_display_name(pos_out) or "unknown"
    ent_type = _label_to_type_id(label)
    uuid_out = rcon.command(
        "execute as @e[tag=mcbot_map_scan,limit=1,sort=arbitrary] run data get entity @s UUID"
    )
    eid = parse_uuid(uuid_out) or f"{ent_type}:{pos['x']:.1f},{pos['z']:.1f}"
    return pos, ent_type, eid


def _finish_tagged_entity() -> None:
    rcon.command("execute as @e[tag=mcbot_map_scan] run tag @s add mcbot_map_done")
    rcon.command("execute as @e[tag=mcbot_map_scan] run tag @s remove mcbot_map_scan")


rcon = RconClient(RCON_HOST, RCON_PORT, RCON_PASSWORD)


def rcon_snapshot(
    *,
    cx: float,
    cy: float,
    cz: float,
    radius: float,
    companion_name: str | None,
    max_hostiles: int | None = None,
) -> dict:
    _reset_scan_tags()

    players = parse_player_names(rcon.command("list"))
    player_names_lower = {n.lower() for n in players}
    nearby_players: list[dict] = []
    body: dict = {}
    for name in players:
        pos_out = rcon.command(f"data get entity {name} Pos")
        pos = parse_pos(pos_out)
        if not pos:
            continue
        uuid_out = rcon.command(f"data get entity {name} UUID")
        eid = parse_uuid(uuid_out) or name
        entry = {"name": name, "id": eid, "position": pos}
        nearby_players.append(entry)
        if companion_name and name.lower() == companion_name.lower():
            body = {"position": pos, "name": name}

    if not body and nearby_players:
        for entry in nearby_players:
            n = (entry.get("name") or "").lower()
            if "bot" in n:
                body = {"position": entry["position"], "name": entry["name"]}
                break
        if not body:
            body = {"position": nearby_players[-1]["position"], "name": nearby_players[-1]["name"]}

    origin_pos = body.get("position") or {"x": cx, "y": cy, "z": cz}
    origin = (float(origin_pos["x"]), float(origin_pos["y"]), float(origin_pos["z"]))
    sx = int(math.floor(origin[0]))
    sy = int(math.floor(origin[1]))
    sz = int(math.floor(origin[2]))
    dist = max(8, min(96, int(math.ceil(radius))))

    scan_cap = max_hostiles if max_hostiles is not None else MAX_HOSTILES
    scan_cap = min(64, max(4, scan_cap))

    player_ids = {p["id"] for p in nearby_players}
    hostiles: list[dict] = []
    seen_ids: set[str] = set()
    attempts = 0
    max_attempts = scan_cap * 4
    while len(hostiles) < scan_cap and attempts < max_attempts:
        attempts += 1
        if not _tag_next_hostile(sx, sy, sz, dist):
            break
        row = _read_tagged_hostile()
        _finish_tagged_entity()
        if not row:
            continue
        pos, ent_type, eid = row
        if eid in player_ids or eid in seen_ids:
            continue
        base = ent_type.replace("minecraft:", "")
        if base in player_names_lower:
            continue
        seen_ids.add(eid)
        hostiles.append(
            {
                "id": eid,
                "type": ent_type,
                "hostile_type": ent_type,
                "hostile": True,
                "targeting": False,
                "position": pos,
            }
        )
    _reset_scan_tags()

    # 俯视只聚敌对实体；玩家仅蓝点展示（mod perception 会纳玩家，这里 deliberately 不跟）
    entity_groups, summary = compute_entity_groups(
        origin=origin,
        hostiles=hostiles,
        players=[],
        sticky=_ENTITY_GROUP_STICKY,
    )

    tick_text = rcon.command("time query gametime")
    tick = 0
    m = re.search(r"The time is (\d+)", tick_text)
    if m:
        tick = int(m.group(1))

    visible = [{k: v for k, v in h.items() if k != "targeting"} for h in hostiles]

    return {
        "tick": tick,
        "body": body,
        "threats": {
            "visible_entities": visible,
            "nearby_entities": visible,
            "nearby_players": nearby_players,
            "entity_groups": entity_groups,
            "entity_group_summary": summary,
        },
        "source": "rcon+local_groups",
        "_scan_cap": scan_cap,
    }


class Handler(BaseHTTPRequestHandler):
    def log_message(self, fmt: str, *args) -> None:
        sys.stderr.write("%s - %s\n" % (self.address_string(), fmt % args))

    def _cors(self) -> None:
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Access-Control-Allow-Methods", "GET, POST, OPTIONS")
        self.send_header("Access-Control-Allow-Headers", "Content-Type")

    def _json(self, code: int, payload: dict) -> None:
        body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self._cors()
        self.end_headers()
        self.wfile.write(body)

    def do_OPTIONS(self) -> None:
        self.send_response(204)
        self._cors()
        self.end_headers()

    def do_GET(self) -> None:
        path = self.path.split("?", 1)[0]
        if path in ("/", "/index.html"):
            data = (ROOT / "index.html").read_bytes()
            self.send_response(200)
            self.send_header("Content-Type", "text/html; charset=utf-8")
            self.send_header("Content-Length", str(len(data)))
            self._cors()
            self.end_headers()
            self.wfile.write(data)
            return
        self.send_error(404)

    def do_POST(self) -> None:
        path = self.path.split("?", 1)[0]
        try:
            length = int(self.headers.get("Content-Length") or 0)
            req: dict = {}
            if length > 0:
                raw = self.rfile.read(length)
                if raw.strip():
                    req = json.loads(raw.decode("utf-8"))

            if path == "/api/perception":
                cx = float(req.get("cx", 0))
                cy = float(req.get("cy", -60))
                cz = float(req.get("cz", 0))
                radius = float(req.get("radius", 40))
                companion = req.get("companion_name")
                companion_name = str(companion).strip() if companion else None
                cap_raw = req.get("max_hostiles")
                cap = int(cap_raw) if isinstance(cap_raw, (int, float)) and cap_raw else None
                payload = rcon_snapshot(
                    cx=cx,
                    cy=cy,
                    cz=cz,
                    radius=radius,
                    companion_name=companion_name or None,
                    max_hostiles=cap,
                )
                self._json(200, payload)
                return

            if path == "/api/rcon":
                command = (req.get("command") or "").strip()
                if not command:
                    self._json(400, {"error": "missing_command"})
                    return
                out = rcon.command(command)
                self._json(200, {"output": out})
                return

            self.send_error(404)
        except (ConnectionError, OSError, TimeoutError) as err:
            self._json(502, {"error": "rcon_unreachable", "detail": str(err)})
        except RuntimeError as err:
            self._json(502, {"error": "rcon_failed", "detail": str(err)})
        except Exception as err:  # noqa: BLE001 — small debug server
            self._json(500, {"error": "server_failed", "detail": str(err)})


def main() -> None:
    httpd = ThreadingHTTPServer((LISTEN_HOST, LISTEN_PORT), Handler)
    print(
        f"Combat arena map: http://{LISTEN_HOST}:{LISTEN_PORT}/  "
        f"RCON {RCON_HOST}:{RCON_PORT} · local entity_groups",
        flush=True,
    )
    httpd.serve_forever()


if __name__ == "__main__":
    main()