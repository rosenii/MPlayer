#!/usr/bin/env python3
"""Reject partial mavenLocal caches before compiling either iOS target."""
from pathlib import Path
import re
import sys
import zipfile

catalog = (Path(__file__).resolve().parents[1] / 'gradle/libs.versions.toml').read_text()
version = re.search(r'^miuix\s*=\s*"([^"]+)"', catalog, re.M)[1]
root = Path(sys.argv[1]) if len(sys.argv) > 1 else Path.home() / '.m2/repository/top/yukonga/miuix/kmp'
missing = []
for part in 'core squircle icons-symbol material blur ui nav preference glass'.split():
    name = 'miuix-' + part
    metadata = root / name / version / f'{name}-{version}.module'
    if not metadata.is_file():
        missing.append(str(metadata))
    for arch in ['iosarm64', 'iossimulatorarm64']:
        artifact = f'{name}-{arch}'
        path = root / artifact / version / f'{artifact}-{version}.klib'
        if not zipfile.is_zipfile(path):
            missing.append(str(path))
if missing:
    raise SystemExit('Incomplete Miuix iOS publications:\n' + '\n'.join(missing))
print(f'Validated Miuix {version}: 9 modules, device and Apple Silicon simulator')
