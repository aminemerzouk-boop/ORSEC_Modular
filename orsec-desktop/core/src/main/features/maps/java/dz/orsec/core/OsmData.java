package dz.orsec.core;
import java.io.*;import java.util.*;
/** Offline geometry compiled losslessly from the user supplied GeoJSON files. */
public final class OsmData {
 public static final class Feature {
  public String layer,id,name,category,kind,address,type;public List<double[]> paths=new ArrayList<>();public double minX=999,minY=999,maxX=-999,maxY=-999;
  public double lon(){return (minX+maxX)/2;}public double lat(){return inverseY((minY+maxY)/2);}
  public String title(){return name.isBlank()?(layer.equals("road")?"Voie OSM "+id:kind.isBlank()?id:kind):name;}
 }
 public static final List<Feature> FEATURES=read();
 public static double projectY(double lat){return Math.toDegrees(Math.log(Math.tan(Math.PI/4+Math.toRadians(lat)/2)));}
 public static double inverseY(double y){return Math.toDegrees(2*Math.atan(Math.exp(Math.toRadians(y)))-Math.PI/2);}
 private static String str(DataInputStream in)throws IOException{int n=in.readInt();if(n<0||n>100000)throw new IOException("Champ OSM invalide");return new String(in.readNBytes(n),java.nio.charset.StandardCharsets.UTF_8);}
 private static List<Feature> read(){try(var in=new DataInputStream(OsmData.class.getResourceAsStream("osm/bejaia.bin"))){int n=in.readInt();List<Feature> all=new ArrayList<>();for(int i=0;i<n;i++){Feature f=new Feature();f.layer=str(in);f.id=str(in);f.name=str(in);f.category=str(in);f.kind=str(in);f.address=str(in);f.type=str(in);int count=in.readInt();for(int j=0;j<count;j++){int length=in.readInt();double[] a=new double[length*2];for(int k=0;k<a.length;k+=2){a[k]=in.readDouble();a[k+1]=projectY(in.readDouble());f.minX=Math.min(f.minX,a[k]);f.maxX=Math.max(f.maxX,a[k]);f.minY=Math.min(f.minY,a[k+1]);f.maxY=Math.max(f.maxY,a[k+1]);}f.paths.add(a);}all.add(f);}all.sort(Comparator.comparingInt(f->List.of("commune","boundary","water","building","road","poi","label").indexOf(f.layer)));return List.copyOf(all);}catch(Exception e){throw new IllegalStateException("Données cartographiques hors ligne illisibles",e);}}
 public static String norm(String x){return java.text.Normalizer.normalize(x,java.text.Normalizer.Form.NFD).replaceAll("\\p{M}","").toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]","");}
 private static final Map<String,Feature> COMMUNE_INDEX=new HashMap<>(),ROAD_INDEX=new HashMap<>();static{for(Feature f:FEATURES){if(f.layer.equals("commune"))COMMUNE_INDEX.put(norm(f.name),f);if(f.layer.equals("road"))ROAD_INDEX.put(f.id,f);}}
 public static Feature commune(String name){return COMMUNE_INDEX.get(norm(name));}
 public static Feature road(String id){return ROAD_INDEX.get(id);}
}
