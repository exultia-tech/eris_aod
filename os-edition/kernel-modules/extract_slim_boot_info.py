#!/usr/bin/env python3
# ERIS_AOD — Unihertz Titan Slim Cyberdeck Platform
# Copyright (C) 2026 William Strika / Exultia Technologies, PBC.
# SPDX-License-Identifier: GPL-3.0-or-later
"""
Extract Titan Slim stock kernel banner, exact IKCONFIG (.config), and MODVERSIONS metadata
from `titan-slim-upgrade/ready-to-flash/boot.img` (`4.14.186-gd5b54dace-dirty`, MT6771).
"""
import gzip
import os
import re
import struct
import sys
import zlib

DEFAULT_BOOT = r"Z:\Antigravity\scratch\titan-slim-upgrade\ready-to-flash\boot.img"
OUT_DIR = os.path.dirname(os.path.abspath(__file__))


def extract(boot_img: str):
    data = open(boot_img, "rb").read()
    assert data[:8] == b"ANDROID!", "Invalid Android boot.img magic"
    _, ksize, _, rsize, _, _, _, _, psize, hdr_ver = struct.unpack("<8s9I", data[:44])
    raw_k = data[psize : psize + ksize]
    gz_off = raw_k.find(b"\x1f\x8b\x08")
    if gz_off >= 0:
        img = zlib.decompressobj(16 + zlib.MAX_WBITS).decompress(raw_k[gz_off:])
    else:
        img = raw_k

    m_ver = re.search(rb"Linux version [^\x00\n]{10,200}", img)
    banner = m_ver.group(0).decode("latin1", "ignore") if m_ver else "UNKNOWN"
    print(f"Boot header v{hdr_ver}, page_size={psize}, kernel_size={ksize}, decompressed={len(img)} bytes")
    print(f"Kernel banner: {banner}")

    ik_st = img.find(b"IKCFG_ST")
    if ik_st == -1:
        raise RuntimeError("IKCFG_ST not found in Titan Slim kernel image")
    ik_ed = img.find(b"IKCFG_ED", ik_st)
    cfg = gzip.decompress(img[ik_st + 8 : ik_ed]).decode("utf-8", errors="replace")

    cfg_path = os.path.join(OUT_DIR, "stock_config_slim")
    with open(cfg_path, "w", encoding="utf-8", newline="\n") as f:
        f.write(cfg)

    meta_path = os.path.join(OUT_DIR, "slim_kernel_info.txt")
    with open(meta_path, "w", encoding="utf-8", newline="\n") as f:
        f.write(f"source_boot={boot_img}\n")
        f.write(f"header_version={hdr_ver}\n")
        f.write(f"page_size={psize}\n")
        f.write(f"kernel_size={ksize}\n")
        f.write(f"decompressed_size={len(img)}\n")
        f.write(f"banner={banner}\n")

    print(f"Wrote {len(cfg.splitlines())} kernel config lines -> {cfg_path}")
    print(f"Wrote kernel metadata -> {meta_path}")


if __name__ == "__main__":
    extract(sys.argv[1] if len(sys.argv) > 1 else DEFAULT_BOOT)
