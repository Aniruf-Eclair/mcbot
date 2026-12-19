#!/usr/bin/env python3
"""Send one command to Minecraft RCON."""
from __future__ import annotations

import argparse
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from rcon_lib import RconClient


def main() -> int:
    p = argparse.ArgumentParser(description="Send one command to Minecraft RCON")
    p.add_argument("--host", default="127.0.0.1")
    p.add_argument("--port", type=int, default=25575)
    p.add_argument("--password", default="mcbot-local-dev")
    p.add_argument("command")
    args = p.parse_args()
    try:
        out = RconClient(args.host, args.port, args.password).command(args.command)
    except RuntimeError as err:
        print(err, file=sys.stderr)
        return 1
    print(out)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())