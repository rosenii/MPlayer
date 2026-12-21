#!/usr/bin/env python3
"""Fail before upload when shared Compose startup assets are missing in any ABI."""
import sys
from zipfile import ZipFile

if len(sys.argv) < 2:
    raise SystemExit('Pass APK or AAR paths')
base = 'assets/composeResources/com.rosenii.player.resources/'
required = ['values/strings.commonMain.cvr', 'values-zh-rCN/strings.commonMain.cvr',
            'drawable/app_icon.png', 'drawable/ic_source_emby.xml', 'drawable/ic_source_openlist.xml']
for path in sys.argv[1:]:
    with ZipFile(path) as z:
        files = {item.filename for item in z.infolist() if item.file_size > 0}
        missing = [name for name in required if base + name not in files]
        if missing:
            raise SystemExit(f'{path}: missing shared Compose assets: {missing}')
        print(f'{path}: {sum(name.startswith(base) for name in files)} Compose assets')
