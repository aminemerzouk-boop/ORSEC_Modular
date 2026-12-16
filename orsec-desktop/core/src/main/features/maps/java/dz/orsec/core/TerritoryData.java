package dz.orsec.core;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.GZIPInputStream;

final class TerritoryData {
    record Layer(String file,String label,String color,boolean visible){}
    static final List<Layer> TICHY=List.of(
        new Layer("tichy_buildings","Bâtiments","#809d98",true),new Layer("tichy_routes","Routes","#956436",true),
        new Layer("tichy_hazards_newer","Aléas","#ae3c41",true));
    static final List<Layer> SETIF=List.of(
        new Layer("setif_boundaries","Limites administratives","#70938a",true),new Layer("setif_routes","Routes principales","#9c6634",true),
        new Layer("setif_routes_detailed","Voirie détaillée","#936843",false),new Layer("setif_railways","Voies ferrées","#645782",false),
        new Layer("setif_pipelines","Canalisations","#367ba4",false),new Layer("setif_power","Énergie","#a26737",false),
        new Layer("setif_telecom","Télécommunications","#805c98",false),new Layer("setif_poi","Lieux d’intérêt","#2e6772",false));
    static final class Feature {
        final Layer layer;final String id,title,attributes,key;final int shape;
        final List<double[]> paths=new ArrayList<>();
        double left=180,right=-180,bottom=90,top=-90;
        Feature(Layer l,DataInputStream in)throws IOException{
            layer=l;id=string(in);title=string(in);attributes=string(in);shape=in.readInt();
            key=l.file.contains("routes")?(l.file.startsWith("setif")?"SETIF-":"")+TichyData.recordId(id):"SIG-"+Domain.digest((l.file.startsWith("setif_routes")?"setif_routes":l.file)+"|"+id+"|"+shape).substring(0,32);
            int rings=in.readInt();
            for(int r=0;r<rings;r++){double[] coords=new double[2*in.readInt()];paths.add(coords);
                for(int i=0;i<coords.length;i+=2){double x=in.readDouble(),y=in.readDouble();coords[i]=x;coords[i+1]=y;
                    left=Math.min(left,x);right=Math.max(right,x);bottom=Math.min(bottom,y);top=Math.max(top,y);}}
        }
        Feature(Feature source,String changes){
            layer=source.layer;id=source.id;title=source.title;attributes=source.attributes;key=source.key;shape=source.shape;
            for(double[] part:source.paths)paths.add(part.clone());
            for(var edit:vertices(changes).entrySet()){
                String[] index=edit.getKey().split(":");double[] path=paths.get(Integer.parseInt(index[0]));
                int i=2*Integer.parseInt(index[1]);double[] point=edit.getValue();
                path[i]=point[0];path[i+1]=point[1];
                if(shape==2&&(i==0||i==path.length-2)){path[0]=path[path.length-2]=point[0];path[1]=path[path.length-1]=point[1];}
            }
            for(double[] path:paths)for(int i=0;i<path.length;i+=2){left=Math.min(left,path[i]);right=Math.max(right,path[i]);
                bottom=Math.min(bottom,path[i+1]);top=Math.max(top,path[i+1]);}
        }
        static Map<String,double[]> vertices(String changes){
            Map<String,double[]> result=new LinkedHashMap<>();if(changes.isBlank())return result;
            for(String entry:changes.split(";")){String[] p=entry.split(",");
                if(p.length!=3||!p[0].matches("[0-9]+:[0-9]+"))throw new IllegalArgumentException("Sommet invalide.");
                double x=Double.parseDouble(p[1]),y=Double.parseDouble(p[2]);
                TichyPlan.check(Double.isFinite(x)&&Double.isFinite(y)&&Math.abs(x)<=180&&Math.abs(y)<=85,"Coordonnées GPS invalides.");
                result.put(p[0],new double[]{x,y});}
            return result;
        }
        public String toString(){return title+" · "+layer.label+" · "+id;}
    }
    static void validateCorrection(Domain.Record record,Domain.Record old){
        if(!record.kind.equals(TerritoryAtlas.NOTE)&&!record.kind.equals("ROAD"))return;
        for(var e:record.fields.entrySet()){
            if(!e.getKey().startsWith("coords_")||old!=null&&e.getValue().equals(old.f(e.getKey())))continue;
            String filename=e.getKey().substring(7);
            List<Layer> layers="Tichy".equals(record.location)?TICHY:SETIF;
            Layer layer=layers.stream().filter(l->l.file.equals(filename)).findFirst()
                .orElseThrow(()->new IllegalArgumentException("Couche cartographique inconnue."));
            Feature original=load(layer).join().stream().filter(f->f.key.equals(record.id)).findFirst()
                .orElseThrow(()->new IllegalArgumentException("Objet absent de la couche."));
            try{new Feature(original,e.getValue());}catch(IndexOutOfBoundsException ex){throw new IllegalArgumentException("Ce sommet est absent du tracé.");}
        }
    }
    private static String string(DataInputStream d)throws IOException{return new String(d.readNBytes(d.readInt()),StandardCharsets.UTF_8);}
    private static final Map<Layer,CompletableFuture<List<Feature>>> cache=new HashMap<>();
    static synchronized CompletableFuture<List<Feature>> load(Layer l){
        return cache.computeIfAbsent(l,k->CompletableFuture.supplyAsync(()->{
            try(var raw=TerritoryData.class.getResourceAsStream("territories/"+l.file+".gz");
                var in=new DataInputStream(new BufferedInputStream(new GZIPInputStream(Objects.requireNonNull(raw))))){
                int n=in.readInt();List<Feature> data=new ArrayList<>(n);
                for(int i=0;i<n;i++)data.add(new Feature(l,in));return List.copyOf(data);
            }catch(IOException e){throw new UncheckedIOException(e);}
        }));
    }
}
