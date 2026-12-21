package dz.orsec.core;

import dz.orsec.core.Domain.Record;
import dz.orsec.core.Domain.Role;
import dz.orsec.core.Domain.State;
import dz.orsec.core.TichyGeo.Feature;
import dz.orsec.core.TichyGeo.Layer;
import dz.orsec.core.TichyGeo.Point;
import dz.orsec.core.TichyGeo.Shape;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.stage.FileChooser;
import javafx.stage.Window;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;

import static dz.orsec.core.TichyUi.*;

final class TichyMapsPane extends VBox {
    record Sheet(int page,String title,String description) {
        @Override public String toString(){return "p. "+page+" · "+title;}
    }
    static final List<Sheet> SHEETS=List.of(
        new Sheet(16,"Topographie","Relief et configuration du territoire."),
        new Sheet(17,"Situation administrative","Commune de Tichy et communes voisines."),
        new Sheet(18,"Territoire, aménagement et développement","Principales zones d’aménagement."),
        new Sheet(20,"Occupation des sols","Types d’occupation et éléments naturels."),
        new Sheet(21,"Géologie","Formations géologiques de la région de Tichy."),
        new Sheet(22,"Pluviométrie","Répartition des précipitations et légende d’origine."),
        new Sheet(23,"Éboulements et glissements","Risques de mouvements de terrain."),
        new Sheet(24,"Inondations","Zones exposées aux inondations dans le plan."),
        new Sheet(25,"Synthèse des aléas naturels","Récapitulatif cartographique du plan."),
        new Sheet(26,"Feux de forêt","Zones exposées aux incendies de forêt."),
        new Sheet(27,"Concentration de l’habitat","Bâti et concentration des habitations."),
        new Sheet(28,"Zonage sismique","Deux figures du zonage sismique de l’Algérie."));
    private final ComboBox<Record> scope=recordBox();
    private final MapCanvas map=new MapCanvas();
    private final Label selection=text("Sélectionnez un objet pour consulter sa source.","muted");
    private final Label mapStatus=text("","hint");
    private final Set<Layer> layers=EnumSet.allOf(Layer.class);
    private final TextArea vertices=area("",2);
    private final List<Point> draft=new ArrayList<>();
    private final TabPane tabs=new TabPane();
    private final ClientService client;
    private final Role role;
    private final Window window;
    private final Runnable changed;
    private boolean drawing;
    private Feature sourceRoad;
    private Feature selected;
    private TichyMap friendMap;

    TichyMapsPane(Window window,Role role,ClientService client,Runnable changed,Runnable legacy) {
        this(window,role,client,changed,legacy,r->{},f->{});
    }

    TichyMapsPane(Window window,Role role,ClientService client,Runnable changed,Runnable legacy,
        java.util.function.Consumer<Record> open,java.util.function.Consumer<OsmData.Feature> road){
        this.window=window;this.role=role;this.client=client;this.changed=changed;
        map.setId("tichy-gis-canvas");
        friendMap=new TichyMap(role);
        friendMap.onSelect(open);friendMap.onRoad(road);
        tabs.getTabs().addAll(tab("Carte opérationnelle",friendMap),tab("Zones et tracés",gis()),tab("Planches de la fiche 01",sheets()),
            tab("Cartes des mesures · fiche 09",measureSheets()));
        getChildren().add(page("Cartographie de Tichy","Consulter le plan communal et situer les opérations sur un fond WGS84 hors ligne.",
            tabs,row(button("Ouvrir la carte historique de Béjaïa",legacy))));
        refresh();
    }

    void selectExercise(String id) {
        scope.getItems().stream().filter(r->r.id.equals(id)).findFirst().ifPresent(scope::setValue);
        if(friendMap!=null)friendMap.selectExercise(id);
        if(!id.isBlank())map.focusTown();
    }

    void focusSheet(int page) {
        tabs.getSelectionModel().select(2);
        for(Node node:tabs.getTabs().get(2).getContent().lookupAll(".combo-box"))
            if(node instanceof ComboBox<?> box) for(int i=0;i<SHEETS.size();i++) if(SHEETS.get(i).page==page)box.getSelectionModel().select(i);
    }

    void refresh() {
        State s=client.getState();
        options(scope,s.byKind(TichyExercise.RUN),false);
        if(friendMap!=null)friendMap.render(s);
        map.features=TichyGeo.operational(s,id(scope.getValue()));
        map.render();
    }

    private Node gis() {
        scope.setPromptText("Opérations courantes");
        scope.valueProperty().addListener((o,a,b)->{selected=null;selection.setText("Sélectionnez un objet pour consulter sa source.");refresh();});
        FlowPane layerControls=row();
        VBox layerBody=new VBox(8,layerControls,mapStatus);
        for(Layer layer:Layer.values()){
            CheckBox c=new CheckBox(layer.label);
            c.setSelected(true);
            c.setOnAction(e->{if(c.isSelected())layers.add(layer);else layers.remove(layer);map.render();updateCounts();});
            layerControls.getChildren().add(c);
        }
        TitledPane filters=new TitledPane("Couches géographiques et disponibilité des données",layerBody);
        filters.setExpanded(false);
        StackPane viewport=new StackPane(map);viewport.setMinHeight(270);viewport.setPrefHeight(430);
        map.widthProperty().bind(viewport.widthProperty());map.heightProperty().bind(viewport.heightProperty());
        FlowPane tools=row(button("+",()->map.zoom(1.35)),button("−",()->map.zoom(1/1.35)),
            button("Recentrer",map::reset),button("Zoom sur le bourg",map::focusTown),button("Opérations courantes",()->scope.setValue(null)),scope);
        Label modes=text("","hint");
        if(canCreate(TichyGeo.FEATURE)){
            tools.getChildren().addAll(button("Tracer un objet",()->{
                draft.clear();vertices.clear();sourceRoad=null;drawing=true;
                modes.setText("Cliquez sur la carte pour poser les sommets, puis choisissez Enregistrer le tracé.");
                map.render();
            }),button("Annuler le tracé",()->{
                drawing=false;draft.clear();vertices.clear();sourceRoad=null;modes.setText("");map.render();
            }),button("Enregistrer le tracé",()->edit(null,modes)),button("Modifier l’objet",()->{
                if(selected!=null&&selected.record()!=null&&selected.record().kind.equals(TichyGeo.FEATURE)
                    &&canEdit(selected.record()))edit(selected.record(),modes);
                else message(window,"Objet SIG","Sélectionnez un objet de votre module à modifier.");
            }),button("Signaler l’état d’un axe",()->{
                if(selected==null||selected.layer()!=Layer.ROADS||selected.shape()!=Shape.Ligne){
                    message(window,"Axe routier","Sélectionnez un tronçon de route.");return;
                }
                sourceRoad=selected;draft.clear();draft.addAll(selected.points());vertices.setText(TichyGeo.encode(draft));edit(null,modes);
            }),button("Importer CSV WGS84",this::importCsv));
        }
        VBox box=new VBox(9,tools,viewport,selection,modes,filters,
            text("© OpenStreetMap contributors · ODbL 1.0. Plans de risques disponibles dans la fiche 01. Les zones dessinées et les données importées portent leur propre source et statut.", "muted"));
        box.setPadding(new Insets(10,0,0,0));
        filters.expandedProperty().addListener((o,a,b)->updateCounts());
        return box;
    }


    private boolean canCreate(String kind){
        if(client.localOnly())return ServerEngine.allowed(role,kind);
        Record draft=Record.of("POLICY-CHECK",kind,"Autorisation",role.name(),Catalog.states(kind).get(0),"","Tichy",0,0);
        return PermissionPolicy.canWrite(client.session(),client.createOperation(draft),client.getState());
    }

    private boolean canEdit(Record record){
        if(record==null)return false;
        Record current=client.getState().get(record.id);
        if(current==null)return canCreate(record.kind);
        return PermissionPolicy.canWrite(client.session(),client.editOperation(current,current.version),client.getState());
    }

    private void updateCounts(){
        StringJoiner result=new StringJoiner("   ·   ");
        for(Layer layer:layers){
            long count=TichyGeo.base().stream().filter(f->f.layer()==layer).count()
                +map.features.stream().filter(f->f.layer()==layer).count();
            result.add(layer.label+" : "+count);
        }
        mapStatus.setText(result.toString());
    }

    private void edit(Record old,Label modes) {
        Record r=old==null?TichyPlan.record(newId("T6GIS"),TichyGeo.FEATURE,"","À VÉRIFIER",""):old.copy();
        if(old==null)r.owner=role.name();
        ComboBox<Layer> layer=combo(List.of(Layer.values()),old==null?(sourceRoad==null?Layer.CRISIS:Layer.ROUTE):Layer.valueOf(r.f("layer")));
        ComboBox<Shape> shape=combo(List.of(Shape.values()),old==null?(sourceRoad!=null?Shape.Ligne:draft.size()<=1?Shape.Point:draft.size()==2?Shape.Ligne:Shape.Polygone):Shape.valueOf(r.f("shape")));
        TextField name=field(sourceRoad!=null&&old==null?sourceRoad.title():r.title),source=field(r.f("source")),date=field(old==null?LocalDate.now().toString():r.f("sourceDate"));
        TextField precision=field(r.f("precision")),by=field(r.f("verifiedBy")),verified=field(r.f("verifiedDate"));
        ComboBox<String> status=combo(TichyGeo.STATES,r.status);
        TextArea geo=area(old==null?vertices.getText():r.f("geometry"),3);
        ComboBox<String> traffic=combo(List.of("Sans objet","OUVERTE","RESTREINTE","BLOQUÉE","INCONNUE"),
            r.f("roadState").isBlank()?(sourceRoad==null?"Sans objet":"BLOQUÉE"):r.f("roadState"));
        TextField routeNote=field(r.f("routeNote"));
        ComboBox<Record> event=recordBox();
        String scopeId=old==null?id(scope.getValue()):TichyPlan.scope(old);
        State s=client.getState();
        options(event,s.byKind("EVENT").stream().filter(e->e.location.equals("Tichy")&&TichyPlan.scope(e).equals(scopeId)).toList(),false);
        event.setValue(s.get(r.f("eventId")));event.setPromptText("Sans événement associé");
        Button clearEvent=button("Délier",()->event.setValue(null));
        new Form(window,"Objet géographique",group("Nom",name),group("Couche",layer),group("Géométrie",shape),
            group("Sommets WGS84 · latitude,longitude séparés par ;",geo),group("Événement",new HBox(8,event,clearEvent)),
            group("Source",source),group("Date de la source · AAAA-MM-JJ",date),group("Précision ou échelle",precision),
            group("Statut",status),group("Circulation",traffic),group("Observation / déviation",routeNote),group("Vérifié par",by),group("Date de vérification · AAAA-MM-JJ",verified)).show("Enregistrer",()->{
            TichyPlan.check(!name.getText().isBlank(),"Indiquez le nom.");
            r.title=name.getText().trim();r.status=status.getValue();
            r.put("layer",layer.getValue().name()).put("shape",shape.getValue().name()).put("geometry",geo.getText())
                .put("eventId",id(event.getValue())).put("exerciseId",scopeId).put("source",source.getText())
                .put("sourceDate",date.getText()).put("precision",precision.getText()).put("roadState",traffic.getValue()).put("routeNote",routeNote.getText()).put("verifiedBy",by.getText()).put("verifiedDate",verified.getText());
            TichyGeo.validate(client.getState(),r,old);
            save(client,role,r,old,changed);
            draft.clear();vertices.clear();drawing=false;sourceRoad=null;modes.setText("");refresh();
        });
    }

    private void importCsv() {
        FileChooser chooser=new FileChooser();
        chooser.setTitle("Importer un objet CSV préparé dans QGIS");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV UTF-8","*.csv"));
        java.io.File file=chooser.showOpenDialog(window);
        if(file==null)return;
        try{
            TichyPlan.check(file.length()<100_000,"CSV supérieur à 100 ko.");
            List<String> lines=Files.readAllLines(file.toPath());
            TichyPlan.check(!lines.isEmpty()&&lines.get(0).strip().replace("\uFEFF","").equals("latitude,longitude"),"En-tête requis : latitude,longitude.");
            String geometry=String.join(";",lines.subList(1,lines.size()));
            List<Point> points=TichyGeo.parse(geometry);
            sourceRoad=null;draft.clear();draft.addAll(points);vertices.setText(geometry);
            edit(null,new Label());
        }catch(IOException|RuntimeException e){message(window,"Import SIG",e.getMessage());}
    }

    private Node sheets() {
        ComboBox<Sheet> choice=combo(SHEETS,SHEETS.get(0));
        choice.setId("tichy-sheets");
        Raster raster=new Raster();
        Label meta=text("","muted");
        Runnable show=()->{
            Sheet sheet=choice.getValue();
            raster.load(getClass().getResourceAsStream("tichy/"+sheet.page+".jpg"));
            meta.setText(sheet.description+"  Source · ORSEC TICHY 2026, fiche 01, p. "+sheet.page+
                ".  Échelle et légende de la planche. Référence documentaire · géoréférencement à valider.");
        };
        choice.valueProperty().addListener((o,a,b)->show.run());show.run();
        return new VBox(9,row(choice,raster.controls()),meta,raster.view);
    }

    private Node measureSheets() {
        ComboBox<Integer> code=combo(java.util.stream.IntStream.rangeClosed(1,60).boxed().toList(),1);
        Label meta=text("","muted");
        Raster raster=new Raster();
        Path folder=AppPaths.data().resolve("tichy-cartes-mesures");
        Runnable show=()->{
            Path chosen=folder.resolve("m"+code.getValue()+".jpg");
            raster.load(null);
            meta.setText("Fiche 09-"+String.format("%02d",code.getValue())+" · La rubrique des cartes spécifiques figure dans le plan. Aucune planche correspondante dans le document fourni.");
            if(Files.isRegularFile(chosen))try{
                raster.load(Files.newInputStream(chosen));
                meta.setText(Files.readString(folder.resolve("m"+code.getValue()+".txt")));
            }catch(IOException e){meta.setText("Carte locale illisible.");}
        };
        code.valueProperty().addListener((o,a,b)->show.run());show.run();
        FlowPane bar=row(text("Mesure ORSEC",null),code,raster.controls());
        if(client.moduleCode().equals(ModuleCatalog.GENERAL_SECRETARIAT))bar.getChildren().add(button("Ajouter une planche autorisée",()->{
            FileChooser picker=new FileChooser();picker.getExtensionFilters().add(new FileChooser.ExtensionFilter("Image JPEG ou PNG","*.jpg","*.jpeg","*.png"));
            java.io.File file=picker.showOpenDialog(window);if(file==null)return;
            TextField source=field(""),date=field(LocalDate.now().toString()),page=field(""),scale=field("");
            new Form(window,"Référencer la carte de la mesure",group("Source autorisée",source),group("Date de la source",date),
                group("Page ou référence",page),group("Échelle ou précision",scale)).show("Ajouter au poste",()->{
                try{
                    TichyPlan.check(file.length()<=25_000_000,"Image supérieure à 25 Mo.");
                    LocalDate.parse(date.getText());
                    TichyPlan.check(!source.getText().isBlank()&&!page.getText().isBlank()&&!scale.getText().isBlank(),"Complétez les métadonnées.");
                    var image=javax.imageio.ImageIO.read(file);
                    TichyPlan.check(image!=null,"Image illisible.");
                    var rgb=new java.awt.image.BufferedImage(image.getWidth(),image.getHeight(),java.awt.image.BufferedImage.TYPE_INT_RGB);
                    var graphics=rgb.createGraphics();graphics.setColor(java.awt.Color.WHITE);graphics.fillRect(0,0,rgb.getWidth(),rgb.getHeight());graphics.drawImage(image,0,0,null);graphics.dispose();
                    Files.createDirectories(folder);
                    String stem="m"+code.getValue();
                    javax.imageio.ImageIO.write(rgb,"jpg",folder.resolve(stem+".jpg").toFile());
                    Files.writeString(folder.resolve(stem+".txt"),"Fiche 09-"+code.getValue()+" · "+source.getText()+" · "+page.getText()+" · "+date.getText()+" · "+scale.getText()+" · Référence locale sans recalage GIS.");
                    show.run();
                }catch(IOException e){throw new IllegalArgumentException("Échec d’enregistrement de la carte.",e);}
            });
        }));
        return new VBox(9,bar,meta,raster.view);
    }

    private static final class Raster {
        final ImageView image=new ImageView();
        final ScrollPane view=new ScrollPane(new StackPane(image));
        double zoom=1;
        Raster(){
            view.setPannable(true);view.setPrefHeight(460);view.setMinHeight(260);
            view.setFitToWidth(true);image.setPreserveRatio(true);
            view.viewportBoundsProperty().addListener((o,a,b)->fit());
        }
        Node controls(){return row(button("Zoom +",()->{zoom=Math.min(5,zoom*1.35);fit();}),
            button("Zoom −",()->{zoom=Math.max(.45,zoom/1.35);fit();}),button("Ajuster",()->{zoom=1;fit();}));}
        void load(InputStream stream){
            try(InputStream source=stream){image.setImage(source==null?null:new Image(source));}
            catch(IOException e){throw new IllegalArgumentException(e);}
            zoom=1;fit();view.setVvalue(0);view.setHvalue(.5);
        }
        void fit(){image.setFitWidth(Math.max(180,Math.min(820,view.getViewportBounds().getWidth()-20))*zoom);}
    }

    private final class MapCanvas extends Canvas {
        List<Feature> features=List.of();
        private double centreLat=36.622,centreLon=5.165,scale=1,xDown,yDown,panX,panY;
        MapCanvas(){
            widthProperty().addListener((o,a,b)->render());
            heightProperty().addListener((o,a,b)->render());
            setOnScroll(e->{if(e.isControlDown()){zoom(e.getDeltaY()>0?1.2:1/1.2);e.consume();}});
            setOnMousePressed(e->{xDown=e.getX();yDown=e.getY();panX=centreLon;panY=centreLat;});
            setOnMouseDragged(e->{
                if(drawing)return;
                centreLon=panX-(e.getX()-xDown)/(factor()*.805);
                centreLat=panY+(e.getY()-yDown)/factor();render();
            });
            setOnMouseClicked(e->{
                if(Math.hypot(e.getX()-xDown,e.getY()-yDown)>4)return;
                if(drawing){
                    if(draft.size()>=350)return;
                    draft.add(new Point(centreLat-(e.getY()-getHeight()/2)/factor(),
                        centreLon+(e.getX()-getWidth()/2)/(factor()*.805)));
                    vertices.setText(TichyGeo.encode(draft));render();return;
                }
                selected=hit(e.getX(),e.getY());selection.setText(selected==null?"Aucun objet sélectionné.":selected.summary());render();
            });
        }
        void zoom(double mult){scale=Math.max(.6,Math.min(80,scale*mult));render();}
        void reset(){centreLat=36.622;centreLon=5.165;scale=1;render();}
        void focusTown(){centreLat=36.6665;centreLon=5.16;scale=8;render();}
        private double factor(){return Math.max(20,Math.min(getWidth()/.105*.805,getHeight()/.125))*scale;}
        private double x(Point p){return getWidth()/2+(p.lon()-centreLon)*factor()*.805;}
        private double y(Point p){return getHeight()/2-(p.lat()-centreLat)*factor();}
        private List<Feature> visible(){
            List<Feature> result=new ArrayList<>(TichyGeo.base());
            result.addAll(features);return result;
        }
        void render(){
            if(getWidth()<50||getHeight()<50)return;
            GraphicsContext g=getGraphicsContext2D();g.setFill(Color.web("#E7EFF1"));g.fillRect(0,0,getWidth(),getHeight());
            List<Feature> all=visible();
            for(Layer layer:Layer.values()) if(layers.contains(layer))
                for(Feature f:all) if(f.layer()==layer&&(layer!=Layer.BUILDINGS||scale>=1.35)) paint(g,f);
            if(selected!=null&&layers.contains(selected.layer()))paint(g,selected);
            if(!draft.isEmpty()){
                g.setLineWidth(2);g.setStroke(Color.web("#D4553D"));g.setFill(Color.web("#D4553D"));
                for(int i=0;i<draft.size();i++){
                    Point p=draft.get(i);g.fillOval(x(p)-4,y(p)-4,8,8);
                    if(i>0){Point q=draft.get(i-1);g.strokeLine(x(q),y(q),x(p),y(p));}
                }
            }
            g.setFill(Color.web("#1A3044"));g.fillText("N ↑     Tichy · WGS84",14,22);
            int metres=scale>=6?200:scale>=2?500:1000;
            double bar=factor()*metres/111_320d;
            g.setStroke(Color.web("#1A3044"));g.setLineWidth(2);g.strokeLine(14,getHeight()-21,14+bar,getHeight()-21);
            g.fillText(metres+" m",14,getHeight()-27);
        }
        void paint(GraphicsContext g,Feature f){
            Point first=f.points().get(0);
            boolean selectedFeature=f==selected;
            Color color=f.verification().contains("BLOQUÉE")?Color.web("#C44040"):f.layer().color;
            g.setStroke(color);g.setFill(color);g.setLineWidth(selectedFeature?3:f.layer()==Layer.ROADS?1.15:1.4);
            if(f.shape()==Shape.Point){
                double radius=selectedFeature?7:4;
                g.fillOval(x(first)-radius,y(first)-radius,2*radius,2*radius);
                g.setStroke(Color.WHITE);g.strokeOval(x(first)-radius,y(first)-radius,2*radius,2*radius);
                if(selectedFeature){g.setFill(Color.web("#18283A"));g.fillText(f.title(),Math.min(x(first)+10,getWidth()-155),y(first)-8,145);}
                return;
            }
            double[] xs=new double[f.points().size()],ys=new double[xs.length];
            for(int i=0;i<xs.length;i++){xs[i]=x(f.points().get(i));ys[i]=y(f.points().get(i));}
            if(Arrays.stream(xs).max().orElse(-1)<0||Arrays.stream(xs).min().orElse(getWidth()+1)>getWidth()
                ||Arrays.stream(ys).max().orElse(-1)<0||Arrays.stream(ys).min().orElse(getHeight()+1)>getHeight())return;
            if(f.shape()==Shape.Polygone){
                g.setFill(Color.color(color.getRed(),color.getGreen(),color.getBlue(),f.layer()==Layer.BOUNDARY?.12:.30));
                g.fillPolygon(xs,ys,xs.length);g.strokePolygon(xs,ys,xs.length);
            }else g.strokePolyline(xs,ys,xs.length);
        }
        Feature hit(double px,double py){
            Feature near=null;double distance=9;
            for(Feature f:visible()){
                if(!layers.contains(f.layer())||f.layer()==Layer.BUILDINGS&&scale<1.35)continue;
                List<Point> ps=f.points();
                for(int i=0;i<ps.size();i++){
                    Point a=ps.get(i),b=ps.get(Math.min(i+1,ps.size()-1));
                    double dx=x(b)-x(a),dy=y(b)-y(a),d=dx*dx+dy*dy;
                    double t=d==0?0:Math.max(0,Math.min(1,((px-x(a))*dx+(py-y(a))*dy)/d));
                    double gap=Math.hypot(px-x(a)-t*dx,py-y(a)-t*dy);
                    if(f.record()!=null)gap*=.6;
                    if(gap<=distance){distance=gap;near=f;}
                }
            }
            return near;
        }
    }
}
