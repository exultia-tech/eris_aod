#!/usr/bin/env python3
# ERIS_AOD — Unihertz Titan Slim Cyberdeck Platform
# Copyright (C) 2026 William Strika / Exultia Technologies, PBC.
# SPDX-License-Identifier: GPL-3.0-or-later
"""
uhppoted-flipper: Host USB-C Dual-CDC (or Serial) <-> LAN UDP/60000 Bridge
+ Built-in UHPPOTE UT0311-L0x Virtual Controller Simulator (--simulator).

Usage:
  1. Relay Flipper USB-C VCP1 to real UHPPOTE controllers on your LAN:
       python usb_udp_bridge.py --port COM6
  2. Test your Flipper Zero app offline against a virtual UT0311-L04 controller:
       python usb_udp_bridge.py --port COM6 --simulator
  3. Run standalone virtual UHPPOTE UDP/60000 simulator on your LAN (for W5500/ENC28J60/Wi-Fi testing):
       python usb_udp_bridge.py --standalone-sim --bind 0.0.0.0 --port-udp 60000
"""

import argparse
import datetime
import socket
import struct
import sys
import time


class VirtualUhppoteController:
    """In-memory UT0311-L04 UHPPOTE controller speaking the exact 64-byte protocol."""

    def __init__(self, serial_num=405419896, ip="192.168.1.100", mask="255.255.255.0", gw="192.168.1.1"):
        self.serial = serial_num
        self.ip = socket.inet_aton(ip)
        self.mask = socket.inet_aton(mask)
        self.gw = socket.inet_aton(gw)
        self.mac = bytes([0x00, 0x12, 0x23, 0x34, 0x45, 0x56])
        self.cards = {
            8165538: {
                "start": datetime.date(2025, 1, 1),
                "end": datetime.date(2029, 12, 31),
                "doors": [1, 1, 0, 0],
                "pin": 1234,
                "firstcard": 0,
            },
            10058400: {
                "start": datetime.date(2025, 1, 1),
                "end": datetime.date(2099, 12, 31),
                "doors": [1, 1, 1, 1],
                "pin": 0,
                "firstcard": 0,
            },
        }
        self.doors = {1: (3, 5), 2: (3, 5), 3: (3, 5), 4: (3, 5)}  # (mode, delay)
        self.listener = (socket.inet_aton("0.0.0.0"), 0, 0)
        self.antipassback = 0
        self.special_events = False
        self.event_index = 1
        self.events = [
            {
                "index": 1,
                "type": 1,
                "granted": True,
                "door": 1,
                "direction": 1,
                "card": 8165538,
                "timestamp": datetime.datetime.now(),
                "reason": 1,
            }
        ]
        self.time_offset = datetime.timedelta(0)

    def _now(self):
        return datetime.datetime.now() + self.time_offset

    @staticmethod
    def _bcd_date(d):
        return bytes.fromhex(f"{d:%Y%m%d}")

    @staticmethod
    def _bcd_datetime(dt):
        return bytes.fromhex(f"{dt:%Y%m%d%H%M%S}")

    @staticmethod
    def _bcd_shortdate(d):
        return bytes.fromhex(f"{d.year % 100:02d}{d.month:02d}{d.day:02d}")

    @staticmethod
    def _bcd_time(dt):
        return bytes.fromhex(f"{dt:%H%M%S}")

    def handle_packet(self, pkt: bytes):
        if len(pkt) != 64 or pkt[0] != 0x17:
            return None
        cmd = pkt[1]
        target = struct.unpack_from("<I", pkt, 4)[0]
        if cmd != 0x94 and target != self.serial:
            return None
        if cmd == 0x94 and target != 0 and target != self.serial:
            return None

        rsp = bytearray(64)
        rsp[0] = 0x17
        rsp[1] = cmd
        struct.pack_into("<I", rsp, 4, self.serial)

        if cmd == 0x94:  # GET_CONTROLLER
            rsp[8:12] = self.ip
            rsp[12:16] = self.mask
            rsp[16:20] = self.gw
            rsp[20:26] = self.mac
            rsp[26:28] = bytes([0x08, 0x92])  # v8.92
            rsp[28:32] = self._bcd_date(datetime.date(2025, 1, 15))
            return bytes(rsp)

        if cmd == 0x96:  # SET_IP (no reply)
            if struct.unpack_from("<I", pkt, 20)[0] == 0x55AAAA55:
                self.ip = bytes(pkt[8:12])
                self.mask = bytes(pkt[12:16])
                self.gw = bytes(pkt[16:20])
            return None

        if cmd == 0x20:  # GET_STATUS
            now = self._now()
            ev = self.events[-1] if self.events else None
            if ev:
                struct.pack_into("<I", rsp, 8, ev["index"])
                rsp[12] = ev["type"]
                rsp[13] = 1 if ev["granted"] else 0
                rsp[14] = ev["door"]
                rsp[15] = ev["direction"]
                struct.pack_into("<I", rsp, 16, ev["card"])
                rsp[20:27] = self._bcd_datetime(ev["timestamp"])
                rsp[27] = ev["reason"]
            rsp[37:40] = self._bcd_time(now)
            rsp[51:54] = self._bcd_shortdate(now.date())
            return bytes(rsp)

        if cmd == 0x32:  # GET_TIME
            rsp[8:15] = self._bcd_datetime(self._now())
            return bytes(rsp)

        if cmd == 0x30:  # SET_TIME
            bcd = pkt[8:15].hex()
            dt = datetime.datetime.strptime(bcd, "%Y%m%d%H%M%S")
            self.time_offset = dt - datetime.datetime.now()
            rsp[8:15] = self._bcd_datetime(self._now())
            return bytes(rsp)

        if cmd == 0x40:  # OPEN_DOOR
            door = pkt[8]
            ok = 1 <= door <= 4
            rsp[8] = 1 if ok else 0
            if ok:
                self.events.append({
                    "index": len(self.events) + 1,
                    "type": 2,
                    "granted": True,
                    "door": door,
                    "direction": 1,
                    "card": 0,
                    "timestamp": self._now(),
                    "reason": 44,
                })
            return bytes(rsp)

        if cmd == 0x58:  # GET_CARDS
            struct.pack_into("<I", rsp, 8, len(self.cards))
            return bytes(rsp)

        if cmd == 0x5A:  # GET_CARD
            num = struct.unpack_from("<I", pkt, 8)[0]
            if num in self.cards:
                self._fill_card(rsp, num, self.cards[num])
            return bytes(rsp)

        if cmd == 0x5C:  # GET_CARD_AT_INDEX
            idx = struct.unpack_from("<I", pkt, 8)[0]
            keys = sorted(self.cards.keys())
            if 1 <= idx <= len(keys):
                num = keys[idx - 1]
                self._fill_card(rsp, num, self.cards[num])
            return bytes(rsp)

        if cmd == 0x50:  # PUT_CARD
            num = struct.unpack_from("<I", pkt, 8)[0]
            s_dt = datetime.datetime.strptime(pkt[12:16].hex(), "%Y%m%d").date()
            e_dt = datetime.datetime.strptime(pkt[16:20].hex(), "%Y%m%d").date()
            pin = pkt[24] | (pkt[25] << 8) | (pkt[26] << 16)
            self.cards[num] = {
                "start": s_dt,
                "end": e_dt,
                "doors": list(pkt[20:24]),
                "pin": pin,
                "firstcard": pkt[27] & 0x0F,
            }
            rsp[8] = 1
            return bytes(rsp)

        if cmd == 0x52:  # DELETE_CARD
            num = struct.unpack_from("<I", pkt, 8)[0]
            self.cards.pop(num, None)
            rsp[8] = 1
            return bytes(rsp)

        if cmd == 0x54:  # DELETE_ALL_CARDS
            if struct.unpack_from("<I", pkt, 8)[0] == 0x55AAAA55:
                self.cards.clear()
                rsp[8] = 1
            return bytes(rsp)

        if cmd == 0x82:  # GET_DOOR
            door = pkt[8]
            mode, delay = self.doors.get(door, (3, 5))
            rsp[8], rsp[9], rsp[10] = door, mode, delay
            return bytes(rsp)

        if cmd == 0x80:  # SET_DOOR
            door, mode, delay = pkt[8], pkt[9], pkt[10]
            if 1 <= door <= 4:
                self.doors[door] = (mode, delay)
            rsp[8], rsp[9], rsp[10] = door, mode, delay
            return bytes(rsp)

        if cmd == 0x92:  # GET_LISTENER
            ip_b, port, interval = self.listener
            rsp[8:12] = ip_b
            struct.pack_into("<H", rsp, 12, port)
            rsp[14] = interval
            return bytes(rsp)

        if cmd == 0x90:  # SET_LISTENER
            self.listener = (bytes(pkt[8:12]), struct.unpack_from("<H", pkt, 12)[0], pkt[14])
            rsp[8] = 1
            return bytes(rsp)

        if cmd == 0x86:  # GET_ANTIPASSBACK
            rsp[8] = self.antipassback
            return bytes(rsp)

        if cmd == 0x84:  # SET_ANTIPASSBACK
            self.antipassback = pkt[8]
            rsp[8] = 1
            return bytes(rsp)

        if cmd == 0xB0:  # GET_EVENT
            idx = struct.unpack_from("<I", pkt, 8)[0]
            ev = None
            if idx == 0xFFFFFFFF and self.events:
                ev = self.events[-1]
            elif idx == 0 and self.events:
                ev = self.events[0]
            else:
                for e in self.events:
                    if e["index"] == idx:
                        ev = e
                        break
            if ev:
                struct.pack_into("<I", rsp, 8, ev["index"])
                rsp[12] = ev["type"]
                rsp[13] = 1 if ev["granted"] else 0
                rsp[14] = ev["door"]
                rsp[15] = ev["direction"]
                struct.pack_into("<I", rsp, 16, ev["card"])
                rsp[20:27] = self._bcd_datetime(ev["timestamp"])
                rsp[27] = ev["reason"]
            return bytes(rsp)

        if cmd == 0xB4:  # GET_EVENT_INDEX
            struct.pack_into("<I", rsp, 8, self.event_index)
            return bytes(rsp)

        if cmd == 0xB2:  # SET_EVENT_INDEX
            if struct.unpack_from("<I", pkt, 12)[0] == 0x55AAAA55:
                self.event_index = struct.unpack_from("<I", pkt, 8)[0]
                rsp[8] = 1
            return bytes(rsp)

        if cmd == 0x8E:  # RECORD_SPECIAL_EVENTS
            self.special_events = pkt[8] != 0
            rsp[8] = 1
            return bytes(rsp)

        if cmd == 0xC8:  # RESTORE_DEFAULTS
            if struct.unpack_from("<I", pkt, 8)[0] == 0x55AAAA55:
                self.doors = {1: (3, 5), 2: (3, 5), 3: (3, 5), 4: (3, 5)}
                self.antipassback = 0
                rsp[8] = 1
            return bytes(rsp)

        rsp[8] = 1
        return bytes(rsp)

    def _fill_card(self, rsp, num, rec):
        struct.pack_into("<I", rsp, 8, num)
        rsp[12:16] = self._bcd_date(rec["start"])
        rsp[16:20] = self._bcd_date(rec["end"])
        rsp[20:24] = bytes(rec["doors"][:4])
        pin = rec["pin"]
        rsp[24] = pin & 0xFF
        rsp[25] = (pin >> 8) & 0xFF
        rsp[26] = (pin >> 16) & 0xFF
        rsp[27] = rec["firstcard"] & 0x0F


def get_local_ip():
    try:
        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        s.connect(("8.8.8.8", 80))
        ip = s.getsockname()[0]
        s.close()
        return ip
    except OSError:
        return "127.0.0.1"


def run_standalone_simulator(bind_ip, udp_port, serial_num):
    sim = VirtualUhppoteController(serial_num=serial_num, ip=get_local_ip())
    sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    sock.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    sock.bind((bind_ip, udp_port))
    print(f"[SIM] Listening on {bind_ip}:{udp_port} as controller #{serial_num} ({socket.inet_ntoa(sim.ip)})")
    while True:
        data, addr = sock.recvfrom(1024)
        rsp = sim.handle_packet(data)
        print(f"[SIM] RX {len(data)}B cmd=0x{data[1]:02x} from {addr} -> {'64B reply' if rsp else 'no reply'}")
        if rsp:
            sock.sendto(rsp, addr)


def run_serial_bridge(port_name, baud, use_simulator, serial_num):
    try:
        import serial  # type: ignore
    except ImportError:
        print("ERROR: pyserial required. Install via: pip install pyserial", file=sys.stderr)
        sys.exit(1)

    sim = VirtualUhppoteController(serial_num=serial_num) if use_simulator else None
    sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    sock.setsockopt(socket.SOL_SOCKET, socket.SO_BROADCAST, 1)
    sock.bind(("0.0.0.0", 0))
    local_ip = get_local_ip()

    ser = serial.Serial(port_name, baudrate=baud, timeout=0.2)
    print(f"[BRIDGE] Connected to {port_name} @ {baud} ({'SIMULATOR' if sim else 'LAN UDP'}) IP={local_ip}")

    while True:
        raw = ser.readline()
        if not raw:
            continue
        line = raw.decode("utf-8", errors="ignore").strip()
        if not line:
            continue

        if line == "PING":
            tag = f"VirtualSim-{serial_num}" if sim else "Host-UDP-Relay"
            ser.write(f"PONG {local_ip} {tag}\n".encode())
            continue

        if line.startswith("POLL "):
            try:
                timeout_ms = min(int(line.split()[1]), 2000)
            except (IndexError, ValueError):
                timeout_ms = 200
            sock.settimeout(timeout_ms / 1000.0)
            try:
                data, (src_ip, src_port) = sock.recvfrom(1024)
                ser.write(f"RX {src_ip} {src_port} {data.hex()}\nEND 1\n".encode())
            except socket.timeout:
                ser.write(b"END 0\n")
            continue

        if line.startswith("TX "):
            parts = line.split()
            if len(parts) != 6:
                ser.write(b"ERR Bad TX syntax\n")
                continue
            dest_ip, dest_port_s, bcast_s, timeout_s, hex_data = parts[1:6]
            try:
                dest_port = int(dest_port_s)
                bcast = int(bcast_s) != 0
                timeout_ms = int(timeout_s)
                payload = bytes.fromhex(hex_data)
            except ValueError:
                ser.write(b"ERR Invalid TX arguments\n")
                continue

            if sim:
                rsp = sim.handle_packet(payload)
                if rsp:
                    sim_ip = socket.inet_ntoa(sim.ip)
                    ser.write(f"RX {sim_ip} 60000 {rsp.hex()}\nEND 1\n".encode())
                else:
                    ser.write(b"END 0\n")
                continue

            # Drain stale packets
            sock.setblocking(False)
            while True:
                try:
                    sock.recvfrom(1024)
                except BlockingIOError:
                    break

            try:
                sock.sendto(payload, (dest_ip, dest_port))
            except OSError as exc:
                ser.write(f"ERR {exc}\n".encode())
                continue

            deadline = time.monotonic() + (timeout_ms / 1000.0)
            count = 0
            while True:
                rem = deadline - time.monotonic()
                if rem <= 0:
                    break
                sock.settimeout(rem)
                try:
                    data, (src_ip, src_port) = sock.recvfrom(1024)
                    count += 1
                    ser.write(f"RX {src_ip} {src_port} {data.hex()}\n".encode())
                    if not bcast:
                        break
                except socket.timeout:
                    break
            ser.write(f"END {count}\n".encode())
            continue

        ser.write(b"ERR Unknown command\n")


def main():
    parser = argparse.ArgumentParser(description="UHPPOTE Flipper Zero USB-C / Serial UDP Bridge")
    parser.add_argument("--port", help="Serial/COM port for Flipper VCP1 (e.g., COM6 or /dev/ttyACM1)")
    parser.add_argument("--baud", type=int, default=115200, help="Baud rate (default 115200)")
    parser.add_argument("--simulator", action="store_true", help="Respond using built-in virtual UHPPOTE controller")
    parser.add_argument("--standalone-sim", action="store_true", help="Run standalone LAN UDP/60000 simulator")
    parser.add_argument("--bind", default="0.0.0.0", help="Bind IP for standalone simulator")
    parser.add_argument("--port-udp", type=int, default=60000, help="UDP port for standalone simulator")
    parser.add_argument("--serial-num", type=int, default=405419896, help="Simulated controller serial number")
    args = parser.parse_args()

    if args.standalone_sim:
        run_standalone_simulator(args.bind, args.port_udp, args.serial_num)
    elif args.port:
        run_serial_bridge(args.port, args.baud, args.simulator, args.serial_num)
    else:
        parser.print_help()


if __name__ == "__main__":
    main()
