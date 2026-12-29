#!/usr/bin/env python3
"""Fails unless every given PE file (exe / dll) is built for the wanted architecture.

Windows on ARM runs x64 binaries under emulation, so a wrong one would otherwise ship unnoticed.
Usage: check-pe-arch.py <x64|arm64> FILE...
"""
import struct
import sys

MACHINES = {"x64": 0x8664, "arm64": 0xAA64}


def machine(path):
    with open(path, "rb") as f:
        head = f.read(64)
        if head[:2] != b"MZ":
            raise SystemExit(f"::error::{path} is not a PE file")
        f.seek(struct.unpack_from("<I", head, 0x3C)[0])
        pe = f.read(6)
    if pe[:4] != b"PE\0\0":
        raise SystemExit(f"::error::{path} is not a PE file")
    return struct.unpack_from("<H", pe, 4)[0]


wanted = MACHINES[sys.argv[1]]
for name in sys.argv[2:]:
    found = machine(name)
    if found != wanted:
        raise SystemExit(f"::error::{name} has machine {found:#06x}, expected {wanted:#06x} ({sys.argv[1]})")
    print(f"ok {sys.argv[1]} {name}")
