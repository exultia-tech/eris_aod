#!/usr/bin/env python3
# ERIS_AOD — Unihertz Titan Slim Cyberdeck Platform
# Copyright (C) 2026 William Strika / Exultia Technologies, PBC.
# SPDX-License-Identifier: GPL-3.0-or-later
"""
flipperctl.py — Shared Kali NetHunter <-> Flipper Zero CLI & Bridge Client.

Supports two transports with zero third-party dependencies:
  1. --tcp 127.0.0.1:4242   Talks to Titan Slim Cyberdeck App's local TCP bridge
                            (works over BLE OR userspace USB-OTG without cdc-acm.ko!)
  2. --serial /dev/ttyACM0  Direct USB CDC-ACM serial (when cdc-acm.ko is loaded)

Examples:
  python3 flipperctl.py status
  python3 flipperctl.py info
  python3 flipperctl.py ls /ext/subghz
  python3 flipperctl.py pull /ext/infrared/tv.ir ./tv.ir
  python3 flipperctl.py push ./macro.txt /ext/badusb/macro.txt
  python3 flipperctl.py sync-loot /sdcard/nh_files/flipper_loot
  python3 flipperctl.py app "Sub-GHz" /ext/subghz/gate.sub
  python3 flipperctl.py button ok
  python3 flipperctl.py otg on
"""
import argparse
import base64
import json
import os
import socket
import sys


def tcp_request(host: str, port: int, payload: dict, timeout: float = 10.0) -> dict:
    raw = (json.dumps(payload) + "\n").encode("utf-8")
    with socket.create_connection((host, port), timeout=timeout) as sock:
        sock.settimeout(timeout)
        sock.sendall(raw)
        buf = bytearray()
        while True:
            chunk = sock.recv(4096)
            if not chunk:
                break
            buf.extend(chunk)
            if b"\n" in chunk:
                break
    line = buf.decode("utf-8", errors="replace").strip().splitlines()[0]
    return json.loads(line)


def serial_cli_command(device: str, command: str) -> str:
    """Send a plain CLI command directly to /dev/ttyACM0 when cdc-acm.ko is active."""
    import select
    import termios

    fd = os.open(device, os.O_RDWR | os.O_NOCTTY | os.O_NONBLOCK)
    try:
        attrs = termios.tcgetattr(fd)
        attrs[4] = termios.B115200
        attrs[5] = termios.B115200
        attrs[3] &= ~(termios.ECHO | termios.ICANON)
        termios.tcsetattr(fd, termios.TCSANOW, attrs)
        os.write(fd, (command.strip() + "\r").encode("utf-8"))
        out = bytearray()
        for _ in range(20):
            r, _, _ = select.select([fd], [], [], 0.15)
            if not r:
                if out:
                    break
                continue
            data = os.read(fd, 4096)
            if not data:
                break
            out.extend(data)
        return out.decode("utf-8", errors="replace")
    finally:
        os.close(fd)


def cmd_sync_loot(host: str, port: int, dest_root: str) -> dict:
    folders = ["/ext/subghz", "/ext/nfc", "/ext/lfrfid", "/ext/infrared"]
    summary = {}
    for remote_dir in folders:
        sub = os.path.basename(remote_dir)
        local_dir = os.path.join(dest_root, sub)
        os.makedirs(local_dir, exist_ok=True)
        res = tcp_request(host, port, {"cmd": "ls", "path": remote_dir})
        if not res.get("ok"):
            summary[remote_dir] = f"error: {res.get('error')}"
            continue
        pulled = 0
        for item in res.get("data", []):
            if item.get("dir"):
                continue
            rfile = tcp_request(host, port, {"cmd": "read", "path": item["path"]}, timeout=15.0)
            if rfile.get("ok"):
                data = base64.b64decode(rfile["data"]["b64"])
                with open(os.path.join(local_dir, item["name"]), "wb") as f:
                    f.write(data)
                pulled += 1
        summary[remote_dir] = pulled
    return {"ok": True, "synced": summary, "dest": dest_root}


def build_parser() -> argparse.ArgumentParser:
    p = argparse.ArgumentParser(prog="flipperctl", description="ERIS_AOD // REV 1 — Titan Slim <-> Flipper Zero CLI")
    p.add_argument("--tcp", default="127.0.0.1:4242", help="Cyberdeck TCP bridge host:port (default 127.0.0.1:4242)")
    p.add_argument("--serial", default=None, help="Direct serial device (e.g. /dev/ttyACM0) for raw CLI mode")
    sub = p.add_subparsers(dest="action", required=True)

    sub.add_parser("status", help="Show Flipper Zero bridge & device status")
    sub.add_parser("ping", help="Send RPC Ping")
    sub.add_parser("info", help="Fetch Flipper DeviceInfo")
    sub.add_parser("power", help="Fetch Flipper PowerInfo")
    sub.add_parser("alert", help="Play Flipper audiovisual alert")

    p_ls = sub.add_parser("ls", help="List SD card directory")
    p_ls.add_argument("path", nargs="?", default="/ext")

    p_pull = sub.add_parser("pull", help="Pull file from Flipper SD card")
    p_pull.add_argument("remote")
    p_pull.add_argument("local")

    p_push = sub.add_parser("push", help="Push local file to Flipper SD card")
    p_push.add_argument("local")
    p_push.add_argument("remote")

    p_sync = sub.add_parser("sync-loot", help="Sync subghz/nfc/lfrfid/infrared folders into Kali workspace")
    p_sync.add_argument("dest", nargs="?", default="/sdcard/nh_files/flipper_loot")

    p_app = sub.add_parser("app", help="Launch a Flipper Zero application")
    p_app.add_argument("name")
    p_app.add_argument("args", nargs="?", default="")

    p_open = sub.add_parser("open", help="Open/emulate a file on Flipper Zero")
    p_open.add_argument("path")

    p_btn = sub.add_parser("button", help="Send D-pad button event")
    p_btn.add_argument("key", choices=["up", "down", "left", "right", "ok", "back"])
    p_btn.add_argument("--long", action="store_true")

    p_otg = sub.add_parser("otg", help="Toggle 5V GPIO OTG power")
    p_otg.add_argument("state", choices=["on", "off"])

    p_gpio = sub.add_parser("gpio", help="Write GPIO output pin (0..7)")
    p_gpio.add_argument("pin", type=int)
    p_gpio.add_argument("level", choices=["high", "low"])

    p_cli = sub.add_parser("cli", help="Send raw serial CLI command (requires --serial)")
    p_cli.add_argument("command")
    return p


def main(argv=None) -> int:
    args = build_parser().parse_args(argv)

    if args.action == "cli":
        if not args.serial:
            print("ERROR: 'cli' requires --serial /dev/ttyACM0", file=sys.stderr)
            return 2
        print(serial_cli_command(args.serial, args.command))
        return 0

    host, port_str = args.tcp.rsplit(":", 1)
    port = int(port_str)

    if args.action == "sync-loot":
        resp = cmd_sync_loot(host, port, args.dest)
        print(json.dumps(resp, indent=2))
        return 0

    if args.action == "pull":
        resp = tcp_request(host, port, {"cmd": "read", "path": args.remote}, timeout=15.0)
        if not resp.get("ok"):
            print(json.dumps(resp, indent=2), file=sys.stderr)
            return 1
        data = base64.b64decode(resp["data"]["b64"])
        with open(args.local, "wb") as f:
            f.write(data)
        print(f"Pulled {len(data)} bytes -> {args.local}")
        return 0

    if args.action == "push":
        with open(args.local, "rb") as f:
            raw = f.read()
        b64 = base64.b64encode(raw).decode("ascii")
        resp = tcp_request(host, port, {"cmd": "write", "path": args.remote, "b64": b64}, timeout=15.0)
        print(json.dumps(resp, indent=2))
        return 0 if resp.get("ok") else 1

    req_map = {
        "status": {"cmd": "status"},
        "ping": {"cmd": "ping"},
        "info": {"cmd": "info"},
        "power": {"cmd": "power"},
        "alert": {"cmd": "alert"},
        "ls": {"cmd": "ls", "path": getattr(args, "path", "/ext")},
        "app": {"cmd": "app_start", "app": getattr(args, "name", ""), "args": getattr(args, "args", "")},
        "open": {"cmd": "open", "path": getattr(args, "path", "")},
        "button": {"cmd": "button", "key": getattr(args, "key", "ok"), "long": getattr(args, "long", False)},
        "otg": {"cmd": "otg", "on": getattr(args, "state", "off") == "on"},
        "gpio": {"cmd": "gpio_write", "pin": getattr(args, "pin", 0), "high": getattr(args, "level", "low") == "high"},
    }
    resp = tcp_request(host, port, req_map[args.action])
    print(json.dumps(resp, indent=2))
    return 0 if resp.get("ok") else 1


if __name__ == "__main__":
    raise SystemExit(main())
