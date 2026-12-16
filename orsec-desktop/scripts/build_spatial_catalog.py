import sqlite3,json,unicodedata,hashlib
from pathlib import Path
p=Path(__file__).resolve().parents[1]/'core/src/main/resources/dz/orsec/core/osm';dest=p/'spatial-catalog.sqlite'
c=sqlite3.connect(dest)
c.executescript('''CREATE TABLE IF NOT EXISTS metadata(key TEXT PRIMARY KEY,value TEXT); CREATE TABLE IF NOT EXISTS map_features(id TEXT PRIMARY KEY,source_id TEXT,layer TEXT,category TEXT,label TEXT,commune TEXT,longitude REAL,latitude REAL,geometry_json TEXT);CREATE TABLE IF NOT EXISTS locations(id TEXT PRIMARY KEY,label TEXT,search_key TEXT,category TEXT,commune TEXT,longitude REAL,latitude REAL,segments INTEGER);CREATE TABLE IF NOT EXISTS location_features(location_id TEXT,feature_id TEXT,PRIMARY KEY(location_id,feature_id));CREATE INDEX IF NOT EXISTS locations_search ON locations(search_key);CREATE INDEX IF NOT EXISTS features_layer_category ON map_features(layer,category);''')
c.executescript("DELETE FROM location_features; DELETE FROM locations; DELETE FROM map_features; DELETE FROM metadata;")
files=[('road','bejaia-city-roads.geojson'),('poi','bejaia-city-pois.geojson'),('building','bejaia-city-buildings.geojson'),('commune','bejaia-communes.geojson'),('water','bejaia-city-water.geojson'),('boundary','bejaia-city-boundary.geojson'),('label','bejaia-city-road-labels.geojson')]
def norm(s):return ''.join(x for x in unicodedata.normalize('NFD',s.lower()) if unicodedata.category(x)!='Mn')
def coords(x):
 if isinstance(x[0],(int,float)):return [x]
 return [v for sub in x for v in coords(sub)]
groups={}
for layer,name in files:
 for i,f in enumerate(json.loads((p/name).read_text())['features']):
  v=f['properties'];g=f['geometry'];a=coords(g['coordinates']);point=a[len(a)//2];label=v.get('name:fr') or v.get('name') or v.get('label') or v.get('ref') or '';source=str(v.get('osm_id') or v.get('@id') or i);key=layer+':'+source+':'+str(i)
  cat=('Rues et axes' if layer=='road' else v.get('category') or v.get('kind') or layer);commune=label if layer=='commune' else 'Béjaïa'
  c.execute('INSERT OR REPLACE INTO map_features VALUES(?,?,?,?,?,?,?,?,?)',(key,source,layer,cat,label,commune,point[0],point[1],json.dumps(g,separators=(',',':'))))
  if label and layer in ('road','poi','commune'):
   group=(commune,cat,norm(label));groups.setdefault(group,[]).append((key,label,point))
for (commune,cat,n),items in groups.items():
 id=hashlib.sha256((commune+'|'+cat+'|'+n).encode()).hexdigest()[:24];sample=items[len(items)//2];c.execute('INSERT OR REPLACE INTO locations VALUES(?,?,?,?,?,?,?,?)',(id,sample[1],norm(sample[1]),cat,commune,sample[2][0],sample[2][1],len(items)))
 for item in items:c.execute('INSERT OR REPLACE INTO location_features VALUES(?,?)',(id,item[0]))
c.execute('INSERT OR REPLACE INTO metadata VALUES(?,?)',('source','User supplied OSM GeoJSON / ODbL 1.0'));c.execute('INSERT OR REPLACE INTO metadata VALUES(?,?)',('schema','1'));c.commit();print('Features',c.execute('SELECT count(*) FROM map_features').fetchone()[0],'Locations',c.execute('SELECT count(*) FROM locations').fetchone()[0]);c.close()
