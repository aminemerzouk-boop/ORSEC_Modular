package dz.orsec.core;

import javafx.geometry.Pos;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.shape.*;
import java.util.List;

final class Portal {
    record Service(String shortName,String first,String second,String register,String primary,String secondary,String symbol){}
    static final List<Service> SERVICES=List.of(
        new Service("Secours et évacuation","Secteur de recherche","Point de regroupement","Secteurs à couvrir","Missions","Évacuations","rescue"),
        new Service("Sécurité publique","Périmètre à sécuriser","Point de contrôle","Périmètres et accès","Routes","Missions","shield"),
        new Service("Santé et salubrité","Structure de réception","Capacité d’admission","Orientation sanitaire","Santé","Victimes","health"),
        new Service("Information du public","Public concerné","Canal de diffusion","Consignes à diffuser","Communications","Alertes","message"),
        new Service("Solidarité et ravitaillement","Point de distribution","Volume de rations","Distribution et besoins","Ressources","Missions","box"),
        new Service("Énergie","Secteur à réalimenter","Source de secours","Continuité électrique","Ressources","Atlas territorial","energy"),
        new Service("Hébergement provisoire","Centre d’accueil","Places vérifiées","Capacités d’accueil","Hébergement","Évacuations","house"),
        new Service("Travaux publics","Ouvrage à inspecter","Itinéraire de repli","Voirie et ouvrages","Routes","Atlas territorial","road"),
        new Service("Eau potable","Point de distribution","Volume disponible","Points d’eau","Ressources","Atlas territorial","water"),
        new Service("Équipements et matériels","Dépôt de retrait","Matériel prêt au départ","Stocks et dépôts","Ressources","Équipes","box"),
        new Service("Liaisons et télécommunications","Liaison à contrôler","Canal de secours","Continuité des liaisons","Communications","Atlas territorial","radio"),
        new Service("Transport","Point de départ","Véhicule et conducteur","Rotations et véhicules","Missions","Ressources","bus"),
        new Service("Expertise et bilan","Secteur expertisé","Rapport de constat","Évaluations et bilans","Missions","Communications","file")
    );
    static Service service(String code){
        String module=ModuleCatalog.moduleForLegacyMeasure(code);
        int index=ModuleCatalog.measureIndex(module);
        if(index<1||index>SERVICES.size())throw new IllegalArgumentException("Module de service inconnu.");
        return SERVICES.get(index-1);
    }
    static Node icon(String key,int size){
        String path=switch(key){
            case "shield"->"M3 4 L12 1 L21 4 V11 Q20 18 12 22 Q4 18 3 11 Z M8 11 L11 14 L16 8";
            case "health"->"M9 3 H15 V8 H21 V14 H15 V20 H9 V14 H3 V8 H9 Z";
            case "house"->"M2 10 L12 2 L22 10 M5 9 V21 H19 V9 M10 21 V14 H14 V21";
            case "energy"->"M13 2 L4 13 H11 L10 22 L20 9 H13 Z";
            case "water"->"M12 2 Q4 11 4 15 A8 8 0 0 0 20 15 Q20 11 12 2 Z";
            case "bus"->"M3 4 H20 V18 H3 Z M3 11 H20 M8 5 V11 M15 5 V11 M5 19 V21 M18 19 V21 M6 15 H8 M15 15 H17";
            case "road"->"M7 2 L2 21 M16 2 L22 21 M12 3 V7 M12 11 V15 M12 18 V22";
            case "radio"->"M5 4 Q0 11 5 18 M19 4 Q24 11 19 18 M8 7 Q5 11 8 15 M16 7 Q19 11 16 15 M12 11 V21";
            case "box"->"M2 6 L12 2 L22 6 V17 L12 22 L2 17 Z M2 6 L12 11 L22 6 M12 11 V22";
            case "message"->"M3 3 H21 V16 H10 L5 21 V16 H3 Z M7 8 H17 M7 12 H14";
            case "rescue"->"M2 12 A10 10 0 1 0 22 12 A10 10 0 1 0 2 12 M8 12 A4 4 0 1 0 16 12 A4 4 0 1 0 8 12 M5 5 L9 9 M15 15 L19 19 M19 5 L15 9 M9 15 L5 19";
            case "map"->"M2 5 L8 2 L15 5 L22 2 V18 L15 21 L8 18 L2 21 Z M8 2 V18 M15 5 V21";
            case "grid"->"M3 3 H10 V10 H3 Z M14 3 H21 V10 H14 Z M3 14 H10 V21 H3 Z M14 14 H21 V21 H14 Z";
            case "people"->"M5 7 A3 3 0 1 0 11 7 A3 3 0 1 0 5 7 M2 20 V17 Q2 12 8 12 Q14 12 14 17 V20 M16 5 Q23 7 17 11 M17 13 Q22 13 22 20";
            case "arrow"->"M3 12 H20 M14 5 L21 12 L14 19";
            default->"M5 2 H15 L20 7 V22 H5 Z M14 2 V8 H20 M8 12 H17 M8 16 H15";
        };
        SVGPath s=new SVGPath();s.setContent(path);s.setFill(Color.TRANSPARENT);s.setStroke(Color.web("#19625c"));s.setStrokeWidth(1.8);s.setStrokeLineCap(StrokeLineCap.ROUND);s.setStrokeLineJoin(StrokeLineJoin.ROUND);
        Group g=new Group(s);g.setScaleX(size/24d);g.setScaleY(size/24d);StackPane p=new StackPane(g);p.setAlignment(Pos.CENTER);p.setMinSize(size+6,size+6);p.setPrefSize(size+6,size+6);p.setMaxSize(size+6,size+6);p.setMouseTransparent(true);return p;
    }
    static String nav(String title){return switch(title){
        case "Tableau de bord"->"grid";case "Communications","Alertes","Assistant IA"->"message";case "Atlas territorial","Routes","Lieux & zones"->"map";
        case "Équipes","Personnel","Victimes","Parcours population","Espace humanitaire"->"people";case "Ressources"->"box";case "Simulation"->"arrow";case "Serveur","Synchronisation"->"radio";default->"file";};}
}
