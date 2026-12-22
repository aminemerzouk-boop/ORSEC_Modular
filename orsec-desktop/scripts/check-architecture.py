#!/usr/bin/env python3
"""Check feature ownership, the 14-module launch matrix, and extracted boundaries."""
import json
from pathlib import Path
import re
import xml.etree.ElementTree as ET

root = Path(__file__).resolve().parents[1]
manifest = json.loads((root / 'architecture.json').read_text())
ns = {'m': 'http://maven.apache.org/POM/4.0.0'}

# The compatibility feature roots must agree with both the feature manifest and core Maven POM.
pom = ET.parse(root / 'core/pom.xml')
roots = {n.text for n in pom.findall('.//m:configuration/m:sources/m:source', ns)}
expected_roots = set()
seen = set()
for name, feature in manifest['features'].items():
    source = root / feature['source_root']
    expected_roots.add(str(Path(feature['source_root']).relative_to('core')))
    files = list(source.rglob('*.java'))
    assert {f.stem for f in files} == set(feature['classes']), f'Update ownership manifest for {name}'
    for file in files:
        text = file.read_text()
        assert re.search(r'^package\s+dz\.orsec\.core\s*;', text, re.M), file
        assert file.stem not in seen, f'Duplicate compatibility class: {file.stem}'
        seen.add(file.stem)
assert roots == expected_roots, 'Maven feature roots differ from architecture.json'

# Exactly two user-facing Windows launchers stay at the project root; supporting batch files live under windows/.
root_batch_launchers = {path.name for path in root.glob('*.bat')}
assert root_batch_launchers == {'START-ORSEC.bat', 'START-ORSEC-SIMULATION.bat'}, \
    f'Unexpected top-level Windows launchers: {sorted(root_batch_launchers)}'
windows_scripts = root / 'windows'
assert windows_scripts.is_dir(), 'Missing Windows utility folder'
assert all(windows_scripts in path.parents for path in root.rglob('*.bat') if path.parent != root), \
    'Supporting Windows batch files must remain grouped under windows/'

# Each authoritative module has one Maven project, launcher, backend, and Windows entry point.
modules = manifest['modules']
module_codes = [module['code'] for module in modules]
assert len(modules) == 14 and len(set(module_codes)) == 14, 'Expected exactly 14 unique account-assigned modules'
root_pom = ET.parse(root / 'pom.xml')
reactor_modules = {node.text for node in root_pom.findall('./m:modules/m:module', ns)}
expected_projects = {'core', *(module['project'] for module in modules)}
assert reactor_modules == expected_projects, 'Maven reactor projects differ from the module manifest'
backend_classes = set()
for module in modules:
    code = module['code']
    project = root / module['project']
    assert project.is_dir(), f'Missing Maven project for {code}'
    launcher_path = project / 'src/main/java' / Path(module['launcher_package'].replace('.', '/')) / 'Launcher.java'
    launchers = list((project / 'src/main/java').rglob('*.java'))
    assert launchers == [launcher_path], f'{code} must contain exactly its declared launcher'
    launcher_text = launcher_path.read_text()
    assert re.search(r'^package\s+' + re.escape(module['launcher_package']) + r'\s*;', launcher_text, re.M), launcher_path
    assert f'DesktopApp.launchModule("{code}", args)' in launcher_text, f'Launcher selects the wrong module: {launcher_path}'
    backend_classes.add(module['backend_class'])
    assert (root / module['windows_launcher']).is_file(), f'Missing Windows launcher for {code}'
    for script in ('RUN-LINUX.sh', 'scripts/Launch-Orsec.ps1', 'windows/BUILD-MAVEN-WINDOWS.bat', 'windows/BUILD-OFFLINE-WINDOWS.bat'):
        assert code in (root / script).read_text(), f'{code} missing from {script}'
    assert module['project'] in (root / 'BUILD-MAVEN-LINUX.sh').read_text(), f'{module["project"]} missing from Linux build'

module_api = root / 'core/src/main/java/dz/orsec/modules'
api_classes = {file.stem for file in module_api.glob('*.java')}
expected_api_classes = backend_classes | {'AbstractModuleBackend', 'ModuleBackend', 'ModuleBackendRegistry'}
assert api_classes == expected_api_classes, 'Update the module backend API ownership manifest'
registry = (module_api / 'ModuleBackendRegistry.java').read_text()
for backend in backend_classes:
    assert backend in registry, f'Module backend not registered: {backend}'
module_catalog = (root / 'core/src/main/features/platform/java/dz/orsec/core/ModuleCatalog.java').read_text()
for code in module_codes:
    assert f'"{code}"' in module_catalog, f'ModuleCatalog is missing {code}'

# Extracted JDK/library infrastructure must not reach back into legacy compatibility features.
for file in (root / 'core/src/main/java').rglob('*.java'):
    text = file.read_text()
    package_match = re.search(r'^package\s+([\w.]+)\s*;', text, re.M)
    assert package_match, f'Java package declaration missing: {file}'
    package = package_match.group(1)
    if package in manifest.get('module_api_packages', {}):
        assert file.parent.as_posix().endswith(package.replace('.', '/')), file
        continue
    if package in manifest.get('shared_entry_packages', {}):
        assert file.stem == 'OrsecServerMain', f'Unexpected shared entrypoint: {file}'
        continue
    assert package in manifest['extracted_packages'], f'Unregistered extracted package: {package}'
    assert file.relative_to(root / 'core/src/main/java').parent.as_posix() == package.replace('.', '/'), file
    if package == 'dz.orsec.platform.cache':
        text = text.replace('dz.orsec.core.Domain', '').replace('dz.orsec.core.Codec', '')
    assert 'dz.orsec.core' not in text, f'Extracted infrastructure depends on legacy features: {file}'
print(f'PASS: {len(seen)} compatibility classes, {len(roots)} feature roots, '
      f'{len(modules)} standalone modules, {len(manifest["extracted_packages"])} infrastructure boundaries')
