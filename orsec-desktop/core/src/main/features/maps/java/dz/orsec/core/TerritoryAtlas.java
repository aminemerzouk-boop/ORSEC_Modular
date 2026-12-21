package dz.orsec.core;

import dz.orsec.core.Domain.Record;
import dz.orsec.core.Domain.Role;
import dz.orsec.core.Domain.State;
import dz.orsec.core.TerritoryData.Feature;
import dz.orsec.core.TerritoryData.Layer;
import javafx.application.Platform;
import javafx.scene.canvas.*;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.shape.FillRule;
import javafx.stage.Window;
import java.util.*;
import java.util.function.Consumer;
import static dz.orsec.core.TichyUi.*;

final class TerritoryAtlas extends VBox {
    static final String NOTE="ATLAS_FEATURE";
    record Place(String name,String ref,double lon,double lat){}
    private final Canvas canvas=new Canvas(450,450);
    private final ComboBox<String> territory=combo(List.of("Tichy","Sétif"),"Tichy");
    private final FlowPane switches=row(),actions=row();
    private final Label summary=text("","muted"),caption=text("Sélectionnez un objet sur la carte ou par son nom.","hint");
    private final ListView<Feature> matches=new ListView<>();
    private final TichyTiles tiles=new TichyTiles(this::schedule);
    private final ComboBox<String> base=combo(List.of("Plan","Satellite"),"Plan");
    private final CheckBox online=new CheckBox("Autoriser le chargement en ligne");
    private final Set<String> ops=new LinkedHashSet<>(List.of("EVENT","MISSION","REPORT","FACILITY","SHELTER","TEAM","RESOURCE","ROAD"));
    private final List<Record> markers=new ArrayList<>();
    private final Map<String,double[]> markerPoints=new HashMap<>();
    private final CheckBox overlay=new CheckBox("Observations et tracés de terrain");
    private final ComboBox<String> scope=combo(List.of("Toutes les données","Hors exercice"),"Toutes les données");
    private final ListView<Record> dossiers=new ListView<>();
    private final List<TichyGeo.Feature> drawn=new ArrayList<>();
    private void scopes(){String old=scope.getValue();List<String> names=new ArrayList<>(List.of("Toutes les données","Hors exercice"));for(Record r:state.byKind(TichyExercise.RUN))names.add(r.id);
        if(!names.equals(scope.getItems())){scope.getItems().setAll(names);scope.setValue(names.contains(old)?old:names.get(0));}}
    private boolean included(Record r){String want=scope.getValue();return want==null||want.equals("Toutes les données")||(want.equals("Hors exercice")?TichyPlan.scope(r).isEmpty():TichyPlan.scope(r).equals(want));}
    private double[] position(Record r){Record point=r;if(point.f("longitude").isBlank()&&!r.f("eventId").isBlank())point=state.get(r.f("eventId"));
        if(point==null||point.f("longitude").isBlank()||point.f("latitude").isBlank())return null;
        try{return new double[]{Double.parseDouble(point.f("longitude")),Double.parseDouble(point.f("latitude"))};}catch(NumberFormatException e){return null;}}
    private void showDossier(Record r){clearSelection();caption.setText(r.title+" · "+r.status+"\n"+r.id+(r.f("longitude").isBlank()?" · position de l’événement lié":""));
        if(openRecord!=null)actions.getChildren().add(button("Ouvrir le dossier",()->openRecord.accept(r)));}

    private Runnable openTools;
    private final Button toolsButton=button("Fiches cartographiques et dessins de Tichy",()->{if(openTools!=null)openTools.run();});
    void onTools(Runnable callback){openTools=callback;}
    private Consumer<Record> openRecord;
    void onRecord(Consumer<Record> opener){openRecord=opener;}
    private final Label tileStatus=text("","muted");
    private final TextField query=field("");
    private final Map<Layer,List<Feature>> loaded=new LinkedHashMap<>();
    private final Set<Layer> enabled=new LinkedHashSet<>();
    private final Window window;private final Role role;private final ClientService client;private final Runnable changed;
    private final Consumer<Place> pick;private boolean roadsOnly;
    private State state;private String revision="";
    private double lon,lat,span,downX,downY,startX,startY,anchorX,anchorY;
    private final Map<String,Feature> originals=new HashMap<>(),adjusted=new HashMap<>();
    private final Map<String,String> edits=new HashMap<>();
    private Feature selected;private boolean scheduled,dragged;
    private List<Layer> layers(){return isTichy()?TerritoryData.TICHY:TerritoryData.SETIF;}
    private boolean isTichy(){return "Tichy".equals(territory.getValue());}
    TerritoryAtlas(Window w,Role role,State state,ClientService client,Runnable changed,Consumer<Place> pick){
        this.window=w;this.role=role;this.state=state;this.client=client;this.changed=changed;this.pick=pick;
        StackPane frame=new StackPane(canvas);frame.setMinSize(0,0);
        var side=javafx.beans.binding.Bindings.min(frame.widthProperty(),frame.heightProperty());
        canvas.widthProperty().bind(side);canvas.heightProperty().bind(side);
        sceneProperty().addListener((o,old,scene)->{if(old!=null&&scene==null)tiles.close();});
        canvas.widthProperty().addListener(o->schedule());canvas.setFocusTraversable(true);canvas.setAccessibleText("Carte vectorielle. Utilisez les flèches pour déplacer la carte et les boutons pour zoomer.");
        canvas.setOnMousePressed(e->{canvas.requestFocus();downX=e.getX();downY=e.getY();startX=lon;startY=lat;dragged=false;});
        canvas.setOnMouseDragged(e->{if(Math.hypot(e.getX()-downX,e.getY()-downY)<4&&!dragged)return;dragged=true;
            lon=startX-(e.getX()-downX)/scaleX();lat=startY+(e.getY()-downY)/scaleY();schedule();});
        canvas.setOnMouseClicked(e->{if(!dragged)hit(e.getX(),e.getY());});
        canvas.setOnScroll(e->{zoom(e.getDeltaY()>0?.72:1.38,e.getX(),e.getY());e.consume();});
        canvas.setOnKeyPressed(e->{KeyCode k=e.getCode();switch(k){case LEFT->lon-=span*.15;case RIGHT->lon+=span*.15;
            case UP->lat+=span*.1;case DOWN->lat-=span*.1;default->{return;}}schedule();e.consume();});
        query.setPromptText("Nom, référence ou type");query.setOnAction(e->search());
        matches.setCellFactory(v->new ListCell<>(){protected void updateItem(Feature f,boolean empty){super.updateItem(f,empty);setText(empty||f==null?null:name(f)+" · "+f.layer.label()+" · "+f.id);}});
        matches.setPrefHeight(126);matches.setPlaceholder(new Label("Saisissez un nom de lieu ou une référence."));
        matches.getSelectionModel().selectedItemProperty().addListener((o,a,f)->{if(f!=null){select(f,f.paths.get(0)[0],f.paths.get(0)[1]);lon=(f.left+f.right)/2;lat=(f.top+f.bottom)/2;
            span=Math.max(isTichy()?.004:.012,Math.max(f.right-f.left,(f.top-f.bottom)*3)*1.4);schedule();}});
        javafx.animation.PauseTransition delay=new javafx.animation.PauseTransition(javafx.util.Duration.millis(220));
        delay.setOnFinished(e->search());query.textProperty().addListener((o,a,b)->delay.playFromStart());
        Button plus=button("+",()->zoom(.62,canvas.getWidth()/2,canvas.getHeight()/2)),minus=button("−",()->zoom(1.6,canvas.getWidth()/2,canvas.getHeight()/2));
        plus.setAccessibleText("Agrandir la carte");minus.setAccessibleText("Réduire la carte");
        HBox zoomBar=new HBox(5,minus,plus,button("Recentrer",this::home));zoomBar.setMaxSize(Region.USE_PREF_SIZE,Region.USE_PREF_SIZE);
        StackPane square=new StackPane(canvas,zoomBar);square.setMinSize(0,0);square.maxWidthProperty().bind(side);square.maxHeightProperty().bind(side);StackPane.setAlignment(zoomBar,javafx.geometry.Pos.TOP_LEFT);
        StackPane.setMargin(zoomBar,new javafx.geometry.Insets(9));frame.getChildren().setAll(square);
        FlowPane operational=row();for(String k:new ArrayList<>(ops)){CheckBox c=new CheckBox(Catalog.kindName(k));c.setSelected(true);
            c.setGraphic(Portal.icon(switch(k){case "EVENT","REPORT"->"shield";case "FACILITY"->"health";case "SHELTER"->"house";case "TEAM"->"people";case "ROAD"->"road";default->"box";},14));
            c.setOnAction(e->{if(c.isSelected())ops.add(k);else ops.remove(k);schedule();});operational.getChildren().add(c);}
        online.setSelected(!Boolean.getBoolean("orsec.map.offline"));base.setOnAction(e->schedule());online.setOnAction(e->{tiles.retry();schedule();});
        scopes();scope.setOnAction(e->{schedule();search();});overlay.setSelected(true);overlay.setOnAction(e->schedule());
        dossiers.setPrefHeight(100);dossiers.setVisible(false);dossiers.managedProperty().bind(dossiers.visibleProperty());dossiers.setCellFactory(v->new ListCell<>(){protected void updateItem(Record r,boolean empty){super.updateItem(r,empty);setText(empty||r==null?null:r.title+" · "+r.id);}});
        dossiers.getSelectionModel().selectedItemProperty().addListener((o,a,r)->{if(r!=null){double[] pt=position(r);if(pt!=null){lon=pt[0];lat=pt[1];span=isTichy()?.025:.08;}showDossier(r);schedule();}});
        VBox settings=new VBox(12,text("Atlas territorial","page-title"),row(group("Territoire",territory),group("Fond de carte",base)),online,tileStatus,
            group("Rechercher un objet ou un dossier",query),matches,dossiers,panel("Couches du territoire",switches),panel("Situation opérationnelle",scope,operational,overlay),summary,panel("Fiche de sélection",caption,actions));
        if(pick==null)settings.getChildren().add(toolsButton);
        settings.setPadding(new javafx.geometry.Insets(12));ScrollPane scroll=new ScrollPane(settings);scroll.setFitToWidth(true);scroll.setMinWidth(0);
        GridPane split=new GridPane();split.setHgap(10);for(int i=0;i<2;i++){ColumnConstraints c=new ColumnConstraints();c.setPercentWidth(50);split.getColumnConstraints().add(c);}
        RowConstraints r=new RowConstraints();r.setPercentHeight(100);split.getRowConstraints().add(r);split.add(frame,0,0);split.add(scroll,1,0);setVgrow(split,Priority.ALWAYS);
        getChildren().add(split);setPadding(new javafx.geometry.Insets(10));setPrefHeight(570);
        setSpacing(10);territory.setDisable(pick!=null);territory.setOnAction(e->switchTerritory());switchTerritory();
    }
    private void home(){
        lon=isTichy()?5.162:5.377;lat=isTichy()?36.606:36.106;
        double aspect=Math.max(1,canvas.getWidth())/(canvas.getHeight()*.806);
        span=Math.max(isTichy()?.168:1.30,(isTichy()?.168:.983)*aspect)*1.08;schedule();
    }
    private double scaleX(){return Math.max(1,canvas.getWidth())/span;}
    private double scaleY(){return scaleX()/.806;}
    private double x(double value){return canvas.getWidth()/2+(value-lon)*scaleX();}
    private double y(double value){return canvas.getHeight()/2-(value-lat)*scaleY();}
    private double lonAt(double x){return lon+(x-canvas.getWidth()/2)/scaleX();}
    private double latAt(double y){return lat-(y-canvas.getHeight()/2)/scaleY();}
    private void zoom(double factor,double x,double y){double beforeX=lonAt(x),beforeY=latAt(y);span=Math.max(.0003,Math.min(6,span*factor));lon+=beforeX-lonAt(x);lat+=beforeY-latAt(y);schedule();}
    private void switchTerritory(){
        toolsButton.setVisible(isTichy());toolsButton.setManaged(isTichy());selected=null;actions.getChildren().clear();caption.setText("Sélectionnez un objet sur la carte ou par son nom.");
        matches.getItems().clear();query.clear();enabled.clear();switches.getChildren().clear();home();Platform.runLater(this::home);
        for(Layer l:layers()){
            CheckBox c=new CheckBox(l.label());c.setGraphic(Portal.icon(l.file().contains("routes")?"road":l.file().contains("power")?"energy":l.file().contains("build")?"house":"map",15));c.setSelected(l.visible());switches.getChildren().add(c);
            c.setOnAction(e->{if(c.isSelected())enable(l);else{enabled.remove(l);if(selected!=null&&selected.layer.equals(l))clearSelection();}
                matches.getItems().clear();schedule();});
            if(l.visible())enable(l);
        }
    }
    private void enable(Layer l){enabled.add(l);if(loaded.containsKey(l)){schedule();return;}
        TerritoryData.load(l).whenComplete((features,error)->Platform.runLater(()->{
            if(error!=null){summary.setText("Lecture impossible de la couche "+l.label());return;}
            loaded.put(l,features);for(Feature f:features)originals.put(sourceKey(f),f);schedule();}));}
    private void schedule(){if(scheduled)return;scheduled=true;Platform.runLater(()->{scheduled=false;draw();});}
    private String key(Feature f){return f.key;}
    private Record edit(Feature f){return state.get(key(f));}
    private static String sourceKey(Feature f){return f.layer.file()+"/"+f.key;}
    private static String patchField(Feature f){return "coords_"+f.layer.file();}
    private Feature geometry(Feature f){
        Record r=edit(f);if(r==null||r.f(patchField(f)).isEmpty())return f;
        String key=sourceKey(f),patch=r.f(patchField(f));
        if(!patch.equals(edits.get(key))){adjusted.put(key,new Feature(f,patch));edits.put(key,patch);}
        return adjusted.get(key);
    }
    private String name(Feature f){Record r=edit(f);return r==null?f.title:r.title;}
    private boolean inView(Feature f){return x(f.right)>-8&&x(f.left)<canvas.getWidth()+8&&y(f.bottom)>-8&&y(f.top)<canvas.getHeight()+8;}
    private void draw(){
        GraphicsContext g=canvas.getGraphicsContext2D();double w=canvas.getWidth(),h=canvas.getHeight();g.setFill(Color.web("#edf3f1"));g.fillRect(0,0,w,h);
        background(g,w,h);g.setFillRule(FillRule.EVEN_ODD);int total=0,ready=0;
        for(Layer l:layers())if(enabled.contains(l)&&loaded.containsKey(l)){
            List<Feature> data=loaded.get(l);ready++;total+=data.size();
            Color color=Color.web(l.color());for(Feature original:data){Feature f=geometry(original);if(inView(f)&&f!=selected)paint(g,f,color,false);}}
        drawn.clear();if(isTichy()&&overlay.isSelected())for(Record r:state.byKind(TichyGeo.FEATURE))if(included(r)&&!r.status.equals("ARCHIVÉ")){
            try{var pts=TichyGeo.parse(r.f("geometry"));if(pts.isEmpty())continue;var shape=TichyGeo.Shape.valueOf(r.f("shape"));var layer=TichyGeo.Layer.valueOf(r.f("layer"));
                var feature=new TichyGeo.Feature(layer,shape,r.title,r.f("source"),r.f("sourceDate"),r.f("precision"),r.status,pts,r);drawn.add(feature);
                g.setStroke(layer.color);g.setFill(layer.color.deriveColor(0,1,1,.25));g.setLineWidth(2.6);g.beginPath();boolean first=true;
                for(var pt:pts){double px=x(pt.lon()),py=y(pt.lat());if(first){g.moveTo(px,py);first=false;}else g.lineTo(px,py);}
                if(shape==TichyGeo.Shape.Polygone){g.closePath();g.fill();}g.stroke();if(shape==TichyGeo.Shape.Point){var pt=pts.get(0);g.fillOval(x(pt.lon())-5,y(pt.lat())-5,10,10);}
            }catch(IllegalArgumentException ignored){}}
        markers.clear();markerPoints.clear();for(Record r:state.records.values()){
            if((isTichy()&&"Sétif".equals(r.location)||!isTichy()&&"Tichy".equals(r.location))||!ops.contains(r.kind)||!included(r))continue;
            try{double[] point=position(r);if(point==null)continue;double px=x(point[0]),py=y(point[1]);if(px<0||py<0||px>w||py>h)continue;
                markers.add(r);markerPoints.put(r.id,new double[]{px,py});g.setFill(Color.web(BejaiaMap.markerColor(r.kind)));g.fillOval(px-5,py-5,10,10);g.setStroke(Color.WHITE);g.setLineWidth(1.3);g.strokeOval(px-5,py-5,10,10);
            }catch(IllegalArgumentException ignored){}
        }
        if(selected!=null){
            paint(g,selected,Color.web("#4a3896"),true);
            double labelX=Math.max(5,Math.min(w-205,x(anchorX)+8)),labelY=Math.max(20,Math.min(h-30,y(anchorY)-10));
            String label=name(selected);if(label.length()>28)label=label.substring(0,26)+"…";
            g.setFill(Color.WHITE);g.fillRoundRect(labelX,labelY-16,198,24,7,7);g.setFill(Color.web("#282449"));g.fillText(label,labelX+5,labelY,190);
        }
        g.setFill(Color.color(1,1,1,.87));g.fillRect(0,h-23,Math.min(w,410),23);g.setFill(Color.web("#263e3c"));g.fillText("Satellite".equals(base.getValue())?"Imagerie Esri · couches © contributeurs OpenStreetMap":"Cartographie de l’équipe · © contributeurs OpenStreetMap",9,h-9);
        summary.setText(ready+" / "+enabled.size()+" couches chargées · "+total+" objets"+(isTichy()?" · 1 aléa fourni sans géométrie":" · Wilaya de Sétif"));
    }
    private void background(GraphicsContext g,double w,double h){
        if(w<1||h<1||!Double.isFinite(span)||span<=0)return;
        int z=(int)Math.round(Math.log(360*scaleX()/256)/Math.log(2));
        z=Math.max(isTichy()?12:9,Math.min(isTichy()?16:13,z));int n=1<<z;
        double west=isTichy()?5.079:4.728,east=isTichy()?5.246:6.027,north=isTichy()?36.690:36.597,south=isTichy()?36.522:35.615;
        int left=(int)(TichyData.worldX(Math.max(west,lonAt(0)))*n),right=(int)(TichyData.worldX(Math.min(east,lonAt(w)))*n);
        int top=(int)(TichyData.worldY(Math.min(north,latAt(0)))*n),bottom=(int)(TichyData.worldY(Math.max(south,latAt(h)))*n);
        boolean plan="Plan".equals(base.getValue());int seen=0;
        for(int i=left;i<=right;i++)for(int j=top;j<=bottom;j++){
            var tile=tiles.get(plan?TichyTiles.Base.PLAN:TichyTiles.Base.SATELLITE,z,i,j,online.isSelected()).image;
            if(tile==null)continue;seen++;
            double x0=x(TichyData.longitudeOf((double)i/n)),y0=y(TichyData.latitudeOf((double)j/n));
            double x1=x(TichyData.longitudeOf((i+1d)/n)),y1=y(TichyData.latitudeOf((j+1d)/n));
            g.drawImage(tile,x0,y0,x1-x0+.4,y1-y0+.4);
        }
        tileStatus.setText(seen==0?(plan?"Fond local en chargement ou hors couverture":online.isSelected()?"Imagerie en chargement ou indisponible · le fond Plan reste accessible":"Satellite hors ligne · aucune tuile en cache pour cette vue"):(plan?"Plan hors ligne · "+territory.getValue()+" · zoom "+z:"Imagerie satellite · Esri World Imagery · zoom "+z));
    }
    private void paint(GraphicsContext g,Feature f,Color c,boolean chosen){
        Record r=f.layer.file().contains("routes")?edit(f):null;
        boolean closed=r!=null&&r.status.equals("BLOQUÉE");
        if(closed&&!chosen)c=Color.web("#a92b32");
        double size=Math.max(x(f.right)-x(f.left),y(f.bottom)-y(f.top));
        if(!chosen&&size<1.2&&f.shape!=0&&!closed)return;
        g.setLineWidth(chosen?3.6:closed?2.8:f.shape==1?1.3:.8);g.setStroke(c);
        g.setFill(f.shape==2?c.deriveColor(0,1,1,chosen?.48:.20):c);
        if(f.shape==0){double[] a=f.paths.get(0);double radius=chosen?7:4;g.fillOval(x(a[0])-radius,y(a[1])-radius,radius*2,radius*2);return;}
        g.beginPath();
        for(double[] part:f.paths){double px=x(part[0]),py=y(part[1]);g.moveTo(px,py);
            for(int i=2;i<part.length;i+=2){double nx=x(part[i]),ny=y(part[i+1]);if(i+2<part.length&&Math.abs(nx-px)+Math.abs(ny-py)<1.35)continue;
                g.lineTo(nx,ny);px=nx;py=ny;}if(f.shape==2)g.closePath();}
        if(f.shape==2)g.fill();g.stroke();
    }
    private void hit(double mx,double my){
        for(Record r:markers){double[] pixel=markerPoints.get(r.id);double px=pixel[0],py=pixel[1];
            if(pick==null&&Math.hypot(mx-px,my-py)<6){showDossier(r);return;}}
        if(pick==null)for(var f:drawn)for(var pt:f.points())if(Math.hypot(mx-x(pt.lon()),my-y(pt.lat()))<7){showDossier(f.record());return;}
        Feature best=null;double minimum=9;
        for(Layer l:layers())if(enabled.contains(l))for(Feature original:loaded.getOrDefault(l,List.of())){
            Feature f=geometry(original);
            if(x(f.left)>mx+9||x(f.right)<mx-9||y(f.top)>my+9||y(f.bottom)<my-9)continue;
            double distance=Double.MAX_VALUE;boolean inside=false;
            for(double[] path:f.paths){
                double ax=x(path[0]),ay=y(path[1]);
                if(f.shape==0)distance=Math.hypot(mx-ax,my-ay);
                for(int i=2;i<path.length;i+=2){double bx=x(path[i]),by=y(path[i+1]);double dx=bx-ax,dy=by-ay;
                    double t=Math.max(0,Math.min(1,((mx-ax)*dx+(my-ay)*dy)/Math.max(1e-15,dx*dx+dy*dy)));
                    distance=Math.min(distance,Math.hypot(mx-ax-t*dx,my-ay-t*dy));
                    if(f.shape==2&&(ay>my)!=(by>my)&&mx<ax+(my-ay)*dx/dy)inside=!inside;
                    ax=bx;ay=by;}}
            if(inside)distance=Math.min(distance,8);
            if(distance<=minimum){minimum=distance;best=f;}
        }
        if(best!=null)select(best,lonAt(mx),latAt(my));else clearSelection();
    }
    private void clearSelection(){selected=null;actions.getChildren().clear();caption.setText("Aucun objet sélectionné.");schedule();}
    private void search(){
        String q=OsmData.norm(query.getText().trim());if(q.isBlank()){matches.getItems().clear();dossiers.getItems().clear();dossiers.setVisible(false);return;}
        if(pick==null){var list=state.records.values().stream().filter(r->ops.contains(r.kind)&&included(r)&&r.location.equals(territory.getValue())&&OsmData.norm(r.id+" "+r.title).contains(q)).limit(40).toList();
            dossiers.getItems().setAll(list);dossiers.setVisible(!list.isEmpty());}List<Feature> found=new ArrayList<>();
        outer: for(Layer l:layers())if(enabled.contains(l))for(Feature original:loaded.getOrDefault(l,List.of())){
            Feature f=geometry(original);
            if(OsmData.norm(name(f)+" "+f.id+" "+f.key).contains(q)){found.add(f);if(found.size()==80)break outer;}
        }matches.getItems().setAll(found.stream().limit(80).toList());
        if(found.isEmpty()){caption.setText(dossiers.getItems().isEmpty()?"Aucun résultat dans les couches affichées.":"Choisissez un dossier dans la liste des résultats.");return;}
        caption.setText(found.size()+" résultat(s) · sélectionnez une ligne pour la localiser.");
    }
    private void select(Feature f,double lng,double latitude){selected=f;anchorX=lng;anchorY=latitude;Record old=edit(f);
        caption.setText(name(f)+" · "+f.layer.label()+" · "+f.id+(old==null?"":" · "+old.status+"\n"+old.detail));actions.getChildren().clear();
        actions.getChildren().add(button("Lire les attributs",()->{
            Dialog<Void>d=new Dialog<>();d.initOwner(window);d.setTitle("Attributs de l’objet");d.setHeaderText(name(f));
            d.getDialogPane().setContent(output(f.attributes,12));d.getDialogPane().setPrefWidth(580);d.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
            d.getDialogPane().getStylesheets().add(getClass().getResource("retro.css").toExternalForm());d.showAndWait();}));
        if(pick!=null&&(!roadsOnly||f.layer.file().contains("routes")))actions.getChildren().add(button("Utiliser cet objet",()->pick.accept(new Place(name(f),key(f),anchorX,anchorY))));
        else if(client!=null&&canCreate(f.layer.file().contains("routes")?"ROAD":NOTE))
            actions.getChildren().addAll(button("Modifier la fiche",()->editFeature(f,false)),button("Corriger un sommet",()->editFeature(f,true)));
        schedule();
    }

    private boolean canCreate(String kind){
        if(client==null)return false;
        if(client.localOnly())return client.allowsLocalFixture(kind);
        Record draft=Record.of("POLICY-CHECK",kind,"Autorisation",role.name(),Catalog.states(kind).get(0),"",territory.getValue(),0,0);
        return PermissionPolicy.canWrite(client.session(),client.createOperation(draft),client.getState());
    }

    private void editFeature(Feature f,boolean correct){
        Record old=edit(f);boolean road=f.layer.file().contains("routes");
        Record next=old==null?Record.of(key(f),road?"ROAD":NOTE,f.title,role.name(),road?"INCONNUE":"SIGNALÉ","",territory.getValue(),0,0):old.copy();
        TextField title=field(next.title),alternate=field(next.f("alternative"));TextArea notes=area(next.detail,3);ComboBox<String> status=combo(Catalog.states(next.kind),next.status);
        List<javafx.scene.Node> fields=new ArrayList<>(List.of(group("Nom affiché",title),group("État opérationnel",status),group("Constat ou correction",notes)));
        if(road)fields.add(group("Déviation proposée",alternate));
        int ring=0,vertex=0;double nearest=Double.POSITIVE_INFINITY;
        for(int j=0;j<f.paths.size();j++){double[] part=f.paths.get(j);
            for(int i=0;i<part.length;i+=2){double dist=Math.hypot((part[i]-anchorX)*.806,part[i+1]-anchorY);
                if(dist<nearest){nearest=dist;ring=j;vertex=i/2;}}}
        final String index=ring+":"+vertex;
        TextField lng=field(Double.toString(f.paths.get(ring)[2*vertex])),latField=field(Double.toString(f.paths.get(ring)[2*vertex+1]));
        if(correct){fields.clear();fields.add(text("Sommet le plus proche de la sélection · "+(vertex+1)+". La correction sera partagée entre les postes.","hint"));
            fields.add(group("Longitude",lng));fields.add(group("Latitude",latField));}
        new Form(window,(correct?"Corriger le tracé · ":"Modifier la fiche · ")+f.id,fields.toArray(javafx.scene.Node[]::new)).show("Enregistrer la fiche",()->{
            next.title=title.getText().trim();next.status=status.getValue();next.detail=notes.getText().trim();TichyPlan.check(!next.title.isBlank(),"Indiquez un nom.");
            next.put("sourceLayer",f.layer.file()).put("sourceId",f.id).put("latitude",anchorY).put("longitude",anchorX);
            if(correct){
                String k=patchField(f);var patches=Feature.vertices(next.f(k));
                double nx,ny;
                try{nx=Double.parseDouble(lng.getText().trim().replace(',','.'));ny=Double.parseDouble(latField.getText().trim().replace(',','.'));}
                catch(NumberFormatException e){throw new IllegalArgumentException("Saisissez deux coordonnées décimales.");}
                patches.put(index,new double[]{nx,ny});
                StringJoiner changes=new StringJoiner(";");patches.forEach((id,point)->changes.add(id+","+point[0]+","+point[1]));
                String patch=changes.toString();new Feature(originals.get(sourceKey(f)),patch);next.put(k,patch);
                next.put("latitude",ny).put("longitude",nx);
            }
            if(road)next.put("osmId",f.id).put("alternative",alternate.getText().trim());
            String error=ServerEngine.validateDraft(client.getState(),client,next,old==null);TichyPlan.check(error.isBlank(),error);
            save(client,role,next,old,changed);state=client.getState();select(geometry(originals.get(sourceKey(f))),anchorX,anchorY);});
    }
    void refresh(){if(client==null)return;State latest=client.getState();String k=latest.revision+"/"+client.queued();
        if(!k.equals(revision)){state=latest;scopes();revision=k;if(selected!=null)select(geometry(originals.get(sourceKey(selected))),anchorX,anchorY);schedule();}}
    static void inspectRoad(Window w,Role role,State state,String ref){
        Dialog<Void> d=new Dialog<>();d.initOwner(w);d.setTitle("Tronçon du dossier · "+ref);d.setResizable(true);
        TerritoryAtlas atlas=new TerritoryAtlas(w,role,state,null,()->{},null);atlas.territory.setDisable(true);atlas.query.setText(ref);
        d.getDialogPane().setContent(atlas);d.getDialogPane().setPrefSize(Math.min(1050,w.getWidth()-30),Math.min(640,w.getHeight()-65));d.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        d.getDialogPane().getStylesheets().add(TerritoryAtlas.class.getResource("retro.css").toExternalForm());
        d.setOnShown(e->TerritoryData.load(TerritoryData.TICHY.get(1)).thenRun(()->Platform.runLater(()->{atlas.search();atlas.matches.getSelectionModel().selectFirst();})));d.showAndWait();
    }
    static void choose(Window w,Role role,State state,Consumer<Place> result){
        choose(w,role,state,result,false);
    }
    static void chooseRoad(Window w,Role role,State state,Consumer<Place> result){choose(w,role,state,result,true);}
    private static void choose(Window w,Role role,State state,Consumer<Place> result,boolean road){
        Dialog<Void>d=new Dialog<>();d.initOwner(w);d.setTitle(road?"Choisir un tronçon de route":"Choisir un objet à Tichy");d.setResizable(true);
        TerritoryAtlas atlas=new TerritoryAtlas(w,role,state,null,()->{},p->{result.accept(p);d.close();});
        atlas.roadsOnly=road;if(road)atlas.caption.setText("Sélectionnez un tronçon routier, puis utilisez cet objet.");ScrollPane sc=new ScrollPane(atlas);sc.setFitToWidth(true);sc.setPrefViewportHeight(Math.min(640,w.getHeight()-130));
        d.getDialogPane().setContent(sc);d.getDialogPane().setPrefWidth(Math.min(900,w.getWidth()-40));d.getDialogPane().getButtonTypes().add(ButtonType.CANCEL);
        d.getDialogPane().getStylesheets().add(TerritoryAtlas.class.getResource("retro.css").toExternalForm());d.showAndWait();
    }
}
