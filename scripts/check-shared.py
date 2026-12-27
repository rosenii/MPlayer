#!/usr/bin/env python3
"""Fast consistency checks for shared Android/iOS migrations, no SDK required."""
from pathlib import Path
import re
import xml.etree.ElementTree as ET

root = Path(__file__).resolve().parents[1]
common = root / 'shared/src/commonMain'
errors = []


def facades(folder):
    result = {}
    for path in folder.rglob('*.kt'):
        source = path.read_text(encoding='utf-8')
        package = re.search(r'^package ([\w.]+)', source, re.M)
        if not package or not re.search(r'^(?:(?:internal|private|public|suspend|actual|const|inline|operator|tailrec) )*(?:fun |val |var )', source, re.M):
            continue
        custom = re.search(r'@file:(?:kotlin.jvm.)?JvmName\("(\w+)"\)', source)
        name = custom[1] if custom else path.stem.replace('.', '_') + 'Kt'
        result[package[1] + '.' + name] = path
    return result


shared = facades(common / 'kotlin')
for module in ['app/src/main/kotlin', 'shared/src/androidMain/kotlin']:
    platform = facades(root / module)
    for name in sorted(shared.keys() & platform.keys()):
        errors.append(f'{name}: duplicate JVM facade in {shared[name]} and {platform[name]}')

for path in (common / 'kotlin').rglob('*.kt'):
    source = path.read_text(encoding='utf-8')
    for bad in re.findall(r'^import ((?:android|java|platform|androidx\.activity)\.[^\n]+)', source, re.M):
        errors.append(f'{path}: platform import {bad}')

for path in (common / 'composeResources').glob('values*/strings.xml'):
    seen = set()
    for node in ET.parse(path).getroot():
        key = (node.tag, node.get('name'))
        if key in seen:
            errors.append(f'{path}: duplicate {key}')
        seen.add(key)

# Kotlin rejects stale imports even when the imported string is never used.
resources = {'Res'}
for xml in (common / 'composeResources').glob('values*/*.xml'):
    resources.update(node.get('name') for node in ET.parse(xml).getroot() if node.get('name'))
for folder in ('drawable', 'font'):
    resources.update(p.stem for p in (common / 'composeResources').glob(folder + '*/*') if p.is_file())
for path in (root / 'shared/src/iosMain/kotlin').rglob('*.kt'):
    for line_no, line in enumerate(path.read_text(encoding='utf-8').splitlines(), 1):
        match = re.match(r'^import com\.rosenii\.player\.resources\.(\w+)\b', line)
        if match and match[1] not in resources:
            errors.append(f'{path}:{line_no}: unknown Compose resource {match[1]}')

bridge = (common / 'kotlin/com/rosenii/player/network/MusicFreeBridge.kt').read_text()
modules = re.search(r'var __bundled = \[(.*?)\]', bridge)
if not modules:
    errors.append('Missing MusicFree bundled modules declaration')
else:
    for name in re.findall(r"'([^']+)'", modules[1]):
        module = root / 'app/src/main/resources/musicfree' / (name + '.js')
        if not module.is_file() or not module.stat().st_size:
            errors.append(f'Missing or empty MusicFree module: {name}')
# iOS keeps its own copy of the version (XcodeGen cannot read Gradle files); it must match Android's.
gradle = (root / 'app/build.gradle.kts').read_text(encoding='utf-8')
xcodegen = (root / 'iosApp/project.yml').read_text(encoding='utf-8')
for android_key, ios_key in (('versionName', 'MARKETING_VERSION'), ('versionCode', 'CURRENT_PROJECT_VERSION')):
    android = re.search(rf'^\s*{android_key} = "?([^"\s]+)', gradle, re.M)
    ios = re.search(rf'^\s*{ios_key}: "([^"]+)"', xcodegen, re.M)
    if not android or not ios or android[1] != ios[1]:
        errors.append(f'iosApp/project.yml {ios_key} must equal {android_key} in app/build.gradle.kts')
if errors:
    raise SystemExit('\n'.join(errors))
print(f'Shared source checks passed ({len(shared)} JVM facade candidates).')
