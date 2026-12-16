from pathlib import Path
import json,struct,shutil,math
p=Path(__file__).resolve().parents[1]/'core/src/main/resources/dz/orsec/core/osm';out=p

items=[]
def lines(g):
 t=g['type'];c=g['coordinates']
 if t=='Point':return [c]
 if t=='LineString':return [c]
 if t=='Polygon':return c
 if t=='MultiPolygon':return [r for poly in c for r in poly]
 if t=='MultiLineString':return c
 return []
for layer,file in [('boundary','bejaia-city-boundary.geojson'),('water','bejaia-city-water.geojson'),('building','bejaia-city-buildings.geojson'),('road','bejaia-city-roads.geojson'),('poi','bejaia-city-pois.geojson'),('label','bejaia-city-road-labels.geojson'),('commune','bejaia-communes.geojson')]:
 d=json.loads((p/file).read_text());# GeoJSON already resides in the resource directory.
 for i,f in enumerate(d['features']):
  props=f['properties'];geom=f['geometry'];name=props.get('name:fr') or props.get('name') or props.get('label') or props.get('ref') or ''
  if layer=='commune' and not name:continue
  items.append((layer,str(props.get('osm_id') or props.get('@id') or layer+str(i)),str(name),str(props.get('class') or props.get('category') or ''),str(props.get('kind') or ''),str(props.get('address') or ''),geom['type'],lines(geom)))
with (out/'bejaia.bin').open('wb') as f:
 def integer(n):f.write(struct.pack('>i',n))
 def string(s):b=s.encode();integer(len(b));f.write(b)
 integer(len(items))
 for layer,id,name,cls,kind,address,typ,paths in items:
  for s in [layer,id,name,cls,kind,address,typ]:string(s)
  integer(len(paths))
  for points in paths:
   if typ=='Point':points=[points]
   integer(len(points))
   for x,y,*_ in points:f.write(struct.pack('>dd',x,y))
print(len(items),'features', (out/'bejaia.bin').stat().st_size)
