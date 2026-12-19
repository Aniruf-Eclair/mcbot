"""Minimal Minecraft RCON client (Source protocol)."""
from __future__ import annotations

import socket
import struct


def _packet(req_id: int, typ: int, body: str) -> bytes:
    payload = struct.pack("<ii", req_id, typ) + body.encode("utf-8") + b"\x00\x00"
    return struct.pack("<i", len(payload)) + payload


def _recv_packet(sock: socket.socket) -> tuple[int, int, str]:
    raw_len = sock.recv(4)
    if len(raw_len) < 4:
        raise RuntimeError("RCON connection closed")
    (plen,) = struct.unpack("<i", raw_len)
    data = b""
    while len(data) < plen:
        chunk = sock.recv(plen - len(data))
        if not chunk:
            raise RuntimeError("RCON truncated")
        data += chunk
    req_id, typ = struct.unpack("<ii", data[:8])
    body = data[8:-2].decode("utf-8", errors="replace")
    return req_id, typ, body


class RconClient:
    def __init__(self, host: str, port: int, password: str, *, timeout: float = 5.0) -> None:
        self.host = host
        self.port = port
        self.password = password
        self.timeout = timeout
        self._req_id = 2

    def command(self, cmd: str) -> str:
        with socket.create_connection((self.host, self.port), timeout=self.timeout) as sock:
            sock.sendall(_packet(1, 3, self.password))
            rid, _, _ = _recv_packet(sock)
            if rid == -1:
                raise RuntimeError("RCON auth failed")
            self._req_id += 1
            sock.sendall(_packet(self._req_id, 2, cmd))
            _, _, out = _recv_packet(sock)
            return out