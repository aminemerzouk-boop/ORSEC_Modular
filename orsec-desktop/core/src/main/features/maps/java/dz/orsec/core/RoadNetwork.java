package dz.orsec.core;

import dz.orsec.core.Domain.*;
import dz.orsec.core.Domain.Record;
import java.util.*;

/** Fully offline example graph, deliberately schematic (not OSM geometry). */
public final class RoadNetwork {
    private RoadNetwork(){}
    public record Point(double x,double y,String label){}
    public static final Map<String,Point> NODES=Map.of(
        "N1",new Point(100,120,"Caserne"), "N2",new Point(280,95,"Centre"),"N3",new Point(465,110,"Pont"),
        "N4",new Point(660,90,"Hôpital"),"N5",new Point(765,290,"Tichy"),"N6",new Point(130,340,"Oued Ghir"),
        "N7",new Point(350,315,"Carrefour"),"N8",new Point(610,365,"Accueil"),
        "N9",new Point(185,510,"El Kseur"),"N10",new Point(440,490,"Dépôt"));
    public record PathResult(List<String> nodes,int cost,String error){}
    public static PathResult route(State state,String from,String to){
        if(!NODES.containsKey(from)||!NODES.containsKey(to))return new PathResult(List.of(),0,"Unknown endpoint");
        Map<String,Double> distances=new HashMap<>();Map<String,String> prev=new HashMap<>();Set<String> done=new HashSet<>();distances.put(from,0d);
        while(true){String current=null;double min=Double.POSITIVE_INFINITY;for(var e:distances.entrySet())if(!done.contains(e.getKey())&&e.getValue()<min){min=e.getValue();current=e.getKey();}if(current==null||current.equals(to))break;done.add(current);
            for(Record r:state.byKind("ROAD")){
                if(r.status.equals("BLOQUÉE")||r.status.equals("INCONNUE"))continue;
                String[] ends=r.location.split("/");if(ends.length!=2)continue;
                String next=ends[0].equals(current)?ends[1]:ends[1].equals(current)?ends[0]:null;
                if(next==null||done.contains(next)||!NODES.containsKey(next))continue;
                Point a=NODES.get(current),b=NODES.get(next);double weight=Math.hypot(a.x-b.x,a.y-b.y)*(r.status.equals("RESTREINTE")?4:1);
                double tentative=min+weight;
                if(tentative<distances.getOrDefault(next,Double.POSITIVE_INFINITY)){distances.put(next,tentative);prev.put(next,current);}
            }
        }
        if(!distances.containsKey(to))return new PathResult(List.of(),0,"No available route");
        List<String> path=new ArrayList<>();for(String cur=to;cur!=null;cur=prev.get(cur)){path.add(cur);if(cur.equals(from))break;}Collections.reverse(path);
        return new PathResult(path,(int)Math.round(distances.get(to)),"");
    }
}
