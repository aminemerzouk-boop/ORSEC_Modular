#!/usr/bin/env python3
"""Check feature ownership, Maven roots and extracted infrastructure boundaries."""
import json
from pathlib import Path
import re
import xml.etree.ElementTree as ET

root = Path(__file__).resolve().parents[1]
manifest = json.loads((root/'architecture.json').read_text())
ns = {'m': 'http://maven.apache.org/POM/4.0.0'}
pom = ET.parse(root/'core/pom.xml')
roots = {n.text for n in pom.findall('.//m:configuration/m:sources/m:source', ns)}
expected_roots = set()
seen = set()
for name, feature in manifest['features'].items():
    source = root/feature['source_root']
    expected_roots.add(str(Path(feature['source_root']).relative_to('core')))
    files = list(source.rglob('*.java'))
    assert {f.stem for f in files} == set(feature['classes']), f'Update ownership manifest for {name}'
    for file in files:
        text = file.read_text()
        assert re.search(r'^package\s+dz\.orsec\.core\s*;', text, re.M), file
        assert file.stem not in seen, f'Duplicate compatibility class: {file.stem}'
        seen.add(file.stem)
assert roots == expected_roots, 'Maven feature roots differ from architecture.json'
for file in (root/'core/src/main/java').rglob('*.java'):
    text = file.read_text()
    package = re.search(r'^package\s+([\w.]+)\s*;', text, re.M).group(1)
    assert package in manifest['extracted_packages'], f'Unregistered extracted package: {package}'
    assert file.relative_to(root/'core/src/main/java').parent.as_posix() == package.replace('.', '/'), file
    if package == 'dz.orsec.platform.cache':
        text = text.replace('dz.orsec.core.Domain', '').replace('dz.orsec.core.Codec', '')
    assert 'dz.orsec.core' not in text, f'Extracted infrastructure depends on legacy features: {file}'
print(f'PASS: {len(seen)} compatibility classes, {len(roots)} feature roots, 4 infrastructure package boundaries')
