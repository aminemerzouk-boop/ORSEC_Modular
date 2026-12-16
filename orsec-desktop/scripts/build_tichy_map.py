"""Build the offline Tichy layer file from the supplied boundary and OpenStreetMap XML exports.

Usage: python scripts/build_tichy_map.py path/to/extract.osm [...]
OpenStreetMap contributors, Open Database License 1.0.
"""
import json
import pathlib
import sys
import xml.etree.ElementTree as ET

ROOT = pathlib.Path(__file__).resolve().parents[1] / 'core/src/main/resources/dz/orsec/core'
nodes, entries = {}, {}
for path in sys.argv[1:]:
    for _, item in ET.iterparse(path, events=('end',)):
        if item.tag not in ('node', 'way', 'relation'):
            continue
        location = (float(item.get('lat')), float(item.get('lon'))) if item.tag == 'node' else None
        tags = {tag.get('k'): tag.get('v') for tag in item.findall('tag')}
        key = (item.tag, item.get('id'))
        if location is not None and item.find('tag') is not None or location is None:
            entries[key] = (location, tags, [nd.get('ref') for nd in item.findall('nd')])
        if location is not None:
            nodes[key[1]] = location
        item.clear()

def classifications(tags):
    amenity = tags.get('amenity')
    if amenity in ('hospital', 'clinic', 'doctors', 'health_post') or tags.get('healthcare') in ('hospital', 'clinic', 'doctor'):
        yield 'HEALTH', 'Site de santé'
    if amenity == 'fire_station' or tags.get('emergency') == 'fire_station':
        yield 'FIRE', 'Caserne'
    if tags.get('emergency') in ('first_aid', 'lifeguard'):
        yield 'AID', 'Point de secours'
    if tags.get('emergency') == 'assembly_point':
        yield 'ASSEMBLY', 'Point de rassemblement'
    if amenity in ('school', 'kindergarten', 'college'):
        yield 'SCHOOL', 'Établissement scolaire'
    if amenity in ('townhall', 'police') or tags.get('power') in ('substation', 'plant'):
        yield 'CRITICAL', 'Infrastructure'
    if tags.get('waterway') in ('dam', 'weir'):
        yield 'DAM', 'Ouvrage hydraulique'
    if tags.get('power') in ('line', 'minor_line', 'substation', 'plant'):
        yield 'POWER', 'Réseau électrique'
    if tags.get('substance') in ('water', 'drinking_water') and tags.get('man_made') == 'pipeline' or tags.get('man_made') in ('water_tower', 'water_works'):
        yield 'WATER_NETWORK', 'Ouvrage ou réseau d’eau'
    if tags.get('landuse') == 'industrial':
        yield 'INDUSTRY', 'Zone industrielle'

def put(out, layer, shape, name, identifier, coords):
    title = ' '.join(name.split())
    vertices = ';'.join(f'{lat:.6f},{lon:.6f}' for lat, lon in coords)
    out.write(f'{layer}\t{shape}\t{title}\t{identifier}\t{vertices}\n')

target = ROOT / 'tichy/osm.tsv'
with target.open('w', encoding='utf-8') as out:
    communes = json.loads((ROOT / 'osm/bejaia-communes.geojson').read_text())
    boundary = next(f for f in communes['features'] if f['properties']['@id'] == 'relation/4112952')
    for ring in boundary['geometry']['coordinates']:
        put(out, 'BOUNDARY', 'Polygone', 'Commune de Tichy', 'relation/4112952', [(lat,lon) for lon,lat in ring])
    for (kind, ident), (location, tags, refs) in sorted(entries.items()):
        if not tags or kind == 'relation':
            continue
        if location is None:
            if not refs or not all(ref in nodes for ref in refs):
                continue
            coords = [nodes[ref] for ref in refs]
            if len(coords) < 2:
                continue
            shape = 'Polygone' if len(coords) >= 4 and coords[0] == coords[-1] else 'Ligne'
        else:
            coords = [location]
            shape = 'Point'
        groups = list(classifications(tags))
        if kind == 'way':
            if 'highway' in tags and tags['highway'] not in ('proposed','construction'):
                groups.append(('ROADS', tags.get('ref', 'Voie OSM')))
            if 'building' in tags and tags['building'] != 'no' and shape == 'Polygone':
                groups.append(('BUILDINGS','Bâtiment'))
            if tags.get('natural') in ('water','coastline') or tags.get('waterway') in ('river','stream','canal'):
                groups.append(('WATER','Cours d’eau ou littoral'))
        for layer, label in groups:
            put(out, layer, 'Ligne' if layer == 'ROADS' else shape, tags.get('name:fr',tags.get('name',label)),
                f'{kind}/{ident}', coords)
print(target)
