package dz.orsec.core;

import dz.orsec.core.Domain.Record;
import dz.orsec.core.Domain.State;
import javafx.scene.paint.Color;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.*;

final class TichyGeo {
    static final String FEATURE="TICHY_GIS";
    static final List<String> STATES=List.of("À VÉRIFIER","VÉRIFIÉ","ARCHIVÉ");

    enum Layer {
        BOUNDARY("Limite communale","#496D77"), ROADS("Routes","#B9A488"), BUILDINGS("Bâtiments","#B8C7CB"),
        WATER("Cours d’eau","#3986B4"), HEALTH("Hôpitaux et centres de santé","#AA488F"),
        FIRE("Caserne / Protection civile","#B43D37"), AID("Postes et points de secours","#C35A37"),
        SHELTER("Centres d’accueil","#1B806A"), ASSEMBLY("Rassemblement","#206C54"), SCHOOL("Écoles","#534CAC"),
        CRITICAL("Infrastructures critiques","#444764"), DAM("Barrages","#3267A2"),
        POWER("Réseau électrique","#865691"), WATER_NETWORK("Réseau d’eau","#2E78B6"),
        INDUSTRY("Zones industrielles","#646571"), RISK("Zones à risque","#DF8B25"),
        EVENT("Événements et missions","#BB403B"), TEAM("Équipes","#224EA5"),
        VEHICLE("Véhicules","#316893"), RESOURCE("Ressources","#5A6887"),
        CRISIS("Zone de crise","#C44040"), PERIMETER("Périmètre de sécurité","#8E2C2C"),
        EVACUATION("Zone d’évacuation","#CE6934"), ROUTE("Itinéraires","#276CAA"),
        COMMAND("PCF / PCO / base logistique","#353A7A");
        final String label;
        final Color color;
        Layer(String label,String color){this.label=label;this.color=Color.web(color);}
        @Override public String toString(){return label;}
    }
    enum Shape {Point, Ligne, Polygone}
    record Point(double lat,double lon) {}
    record Feature(Layer layer,Shape shape,String title,String source,String date,String precision,String verification,
                   List<Point> points,Record record) {
        String summary() {
            return title+" · "+layer.label+"\n"+source+" · "+date+" · "+precision+" · "+verification;
        }
    }

    static List<Point> parse(String raw) {
        List<Point> result=new ArrayList<>();
        for(String vertex:raw.split(";")) {
            if(vertex.isBlank())continue;
            String[] pair=vertex.trim().split("\\s*,\\s*");
            TichyPlan.check(pair.length==2,"Coordonnées attendues : latitude,longitude.");
            double lat=Double.parseDouble(pair[0]),lon=Double.parseDouble(pair[1]);
            TichyPlan.check(Double.isFinite(lat)&&Double.isFinite(lon)&&lat>=36.48&&lat<=36.77&&lon>=5.03&&lon<=5.32,
                "Coordonnées hors du secteur de Tichy.");
            result.add(new Point(lat,lon));
        }
        TichyPlan.check(result.size()<=350,"350 sommets au maximum par objet.");
        return result;
    }

    static String encode(List<Point> points) {
        return String.join(";",points.stream().map(p->String.format(Locale.ROOT,"%.6f,%.6f",p.lat,p.lon)).toList());
    }

    static void validate(State state,Record r,Record old) {
        if(!r.kind.equals(FEATURE)) return;
        Layer.valueOf(r.f("layer"));
        Shape shape=Shape.valueOf(r.f("shape"));
        List<Point> points=parse(r.f("geometry"));
        int min=switch(shape){case Point->1;case Ligne->2;case Polygone->3;};
        TichyPlan.check(new HashSet<>(points).size()>=min&&(shape!=Shape.Point||points.size()==1),"Nombre de sommets insuffisant pour ce type.");
        TichyPlan.check(!r.f("source").isBlank()&&!r.f("precision").isBlank(),"Source et précision requises.");
        LocalDate.parse(r.f("sourceDate"));
        if(r.status.equals("VÉRIFIÉ")) {
            LocalDate.parse(r.f("verifiedDate"));
            TichyPlan.check(!r.f("verifiedBy").isBlank(),"Indiquez qui a validé la donnée.");
        }
        if(old!=null) TichyPlan.check(old.owner.equals(r.owner)&&TichyPlan.sameScope(r,old),"Auteur ou périmètre immuable.");
        if(!r.f("eventId").isBlank()) {
            Record e=TichyPlan.require(state,r.f("eventId"),"EVENT");
            TichyPlan.check(e.location.equals("Tichy")&&TichyPlan.sameScope(r,e),"Événement Tichy du même périmètre requis.");
        }
    }

    static List<Feature> operational(State state,String scope) {
        List<Feature> features=new ArrayList<>();
        for(Record r:state.records.values()){
            if(!r.location.equals("Tichy")||!TichyPlan.scope(r).equals(scope)) continue;
            if(r.kind.equals(FEATURE)) {
                if(!r.status.equals("ARCHIVÉ"))features.add(new Feature(Layer.valueOf(r.f("layer")),Shape.valueOf(r.f("shape")),
                    r.title,r.f("source"),r.f("sourceDate"),r.f("precision"),r.status+(r.f("verifiedDate").isBlank()?"":" · "+r.f("verifiedDate")+" · "+r.f("verifiedBy"))
                        +(r.f("roadState").isBlank()||r.f("roadState").equals("Sans objet")?"":" · "+r.f("roadState")+" · "+r.f("routeNote")),parse(r.f("geometry")),r));
                continue;
            }
            Layer l=switch(r.kind) {
                case "REPORT","EVENT","MISSION" -> Layer.EVENT;
                case "ROAD" -> Layer.ROADS;
                case "SHELTER" -> Layer.SHELTER;
                case "FACILITY" -> Layer.HEALTH;
                case "TEAM" -> Layer.TEAM;
                case "RESOURCE" -> Set.of("Véhicule","Ambulance","Bus","Camion","Bateau").contains(r.f("category"))?Layer.VEHICLE:Layer.RESOURCE;
                default -> null;
            };
            if(l==null||r.f("latitude").isBlank()||r.f("longitude").isBlank()) continue;
            try {
                Point point=new Point(Double.parseDouble(r.f("latitude")),Double.parseDouble(r.f("longitude")));
                if(point.lat<36.48||point.lat>36.77||point.lon<5.03||point.lon>5.32) continue;
                features.add(new Feature(l,Shape.Point,r.title,r.id+(TichyPlan.exercise(r)?" · exercice fictif":" · dossier ORSEC"),
                    java.time.Instant.ofEpochMilli(r.updated).toString(),"GPS du dossier",r.status,List.of(point),r));
            } catch(NumberFormatException ignored){}
        }
        Record run=state.get(scope);
        if(run!=null&&TichyExercise.active(run).stream().anyMatch(i->i.name().equals("Route bloquée"))){
            features.add(new Feature(Layer.ROADS,Shape.Point,"Exercice · axe signalé bloqué",
                "Incident injecté par le scénario","T+"+run.number+" min","Position fictive","BLOQUÉE (exercice)",
                List.of(new Point(36.6682,5.1635)),null));
        }
        return features;
    }

    static List<Feature> base() {return Base.DATA;}
    private static final class Base {
        static final List<Feature> DATA=load();
        static List<Feature> load() {
            List<Feature> data=new ArrayList<>();
            InputStream stream=TichyGeo.class.getResourceAsStream("tichy/osm.tsv");
            if(stream==null) return List.of();
            try(BufferedReader reader=new BufferedReader(new InputStreamReader(stream,StandardCharsets.UTF_8))){
                String line;
                while((line=reader.readLine())!=null){
                    String[] p=line.split("\\t",5);
                    List<Point> points=new ArrayList<>();
                    for(String vertex:p[4].split(";")){
                        String[] pair=vertex.split(",");
                        points.add(new Point(Double.parseDouble(pair[0]),Double.parseDouble(pair[1])));
                    }
                    data.add(new Feature(Layer.valueOf(p[0]),Shape.valueOf(p[1]),p[2],
                        "© OpenStreetMap contributors (ODbL) · "+p[3],
                        p[3].startsWith("relation/")?"date d’extraction d’origine non renseignée":"extraction 2026-11-17",
                        "WGS84 · précision contributive","À vérifier sur le terrain",points,null));
                }
            } catch(IOException e){throw new UncheckedIOException(e);}
            return List.copyOf(data);
        }
    }
}
