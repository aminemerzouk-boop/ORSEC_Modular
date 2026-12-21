package dz.orsec.core;
import dz.orsec.core.Domain.*;
import dz.orsec.core.Domain.Record;
import javafx.collections.*;import javafx.geometry.*;import javafx.scene.*;import javafx.scene.control.*;import javafx.scene.layout.*;import javafx.stage.*;import javafx.util.StringConverter;
import java.time.*;import java.time.format.*;import java.util.*;import java.util.function.*;
/** Domain-specific, themed and keyboard accessible forms. */
public final class RecordEditor {
 private final Record r;private final Role role;private final ClientService client;private final State state;private final boolean create;
 private final Map<String,Supplier<String>> values=new LinkedHashMap<>();
 private final Dialog<Record> dialog=new Dialog<>();private final Label error=new Label();private final TabPane tabs=new TabPane();private final List<Form> forms=new ArrayList<>();private BejaiaMap locationMap;private final Map<String,Consumer<String>> dateSetters=new HashMap<>();
 private ComboBox<String> owner,status,missionModule;private Form main;
 private final Map<String,CheckBox> reports=new LinkedHashMap<>();
 private RecordEditor(Window window,ClientService client,State state,Record record,boolean create){this.r=record.copy();this.client=Objects.requireNonNull(client);this.role=client.role();this.state=state;this.create=create;
  dialog.initOwner(window);dialog.setTitle((create?"Créer · ":"Dossier · ")+Catalog.kindName(r.kind));dialog.setHeaderText(Catalog.kindName(r.kind)+"   /   "+r.id);dialog.setResizable(true);
  dialog.getDialogPane().getStylesheets().add(RecordEditor.class.getResource("retro.css").toExternalForm());dialog.getDialogPane().getStyleClass().add("editor");
  UiKit.dialog(dialog,window,Math.min(980,UiKit.screen(window).getWidth()-32),Math.min(820,UiKit.screen(window).getHeight()-60));dialog.getDialogPane().getStyleClass().add("single-sheet-editor");
  tabs.setTabMinWidth(60);main=form("Identification");
  boolean sub=r.kind.equals("MISSION")&&role!=Role.PC01;
  main.text("title","Intitulé *",r.title).setDisable(sub);
  status=main.choice("status","État *",r.status,Catalog.states(r.kind));
  if(r.kind.equals("REPORT")&&role==Role.PC07)status.setDisable(true);
  if(r.kind.equals("ALERT"))status.setItems(FXCollections.observableArrayList("ACTIVE","LEVÉE"));
  if(r.kind.equals("MISSION")){var allowed=new ArrayList<String>();for(String s:Catalog.states("MISSION"))if(s.equals(r.status)||(create?Set.of("À AFFECTER","AFFECTÉE").contains(s):Catalog.transition(r.status,s)))allowed.add(s);status.setItems(FXCollections.observableArrayList(allowed));status.setValue(r.status);}
  if(r.kind.equals("MISSION")){
   List<String> owners=ModuleCatalog.MISSION_OWNER_MODULES.stream().sorted(Comparator.comparing(ModuleCatalog::label)).toList();
   String initialModule=ModuleCatalog.missionOwner(r);if(initialModule==null)initialModule=ModuleCatalog.RESCUE;
   missionModule=main.choice("module","Module responsable *",initialModule,owners);
   missionModule.setConverter(new StringConverter<>(){public String toString(String s){return s==null?"":ModuleCatalog.label(s);}public String fromString(String s){return s;}});
   missionModule.setDisable(sub||role!=Role.PC01);
   main.full(UiKit.text("L’affectation utilise le module canonique; le contexte d’exécution historique n’est qu’un adaptateur technique.","hint"));
  }else{
   List<String> owners=Arrays.stream(Role.values()).map(Enum::name).toList();
   owner=main.choice("owner","Organisme responsable *",r.owner,owners);owner.setConverter(new StringConverter<>(){public String toString(String s){return s==null?"":s+" · "+Role.parse(s).title;}public String fromString(String s){return s;}});
   owner.setDisable(role!=Role.PC01||r.kind.equals("REPORT")||r.kind.equals("MESSAGE")||r.kind.equals("PIN"));
  }
  if(r.kind.equals("ROAD"))main.text("location",r.f("osmId").isBlank()?"Extrémités (graphe d’exercice)":"Commune",r.location);
  else main.choice("location","Commune *",Catalog.COMMUNES.containsKey(r.location)?r.location:"Béjaïa",new ArrayList<>(Catalog.COMMUNES.keySet())).setDisable(sub);
  main.text("area","Quartier / zone précise",r.f("area")).setDisable(sub);

  switch(r.kind){
   case "REPORT" -> reportForm();case "EVENT" -> eventForm();case "MISSION" -> missionForm(sub);
   case "TEAM" -> teamForm();case "PERSON" -> personForm();case "RESOURCE" -> resourceForm();
   case "FACILITY" -> facilityForm();case "SHELTER" -> shelterForm();case "PATIENT" -> patientForm();
   case "EVACUATION" -> evacuationForm();case "PLAN" -> planForm();case "ALERT" -> alertForm();case "MESSAGE" -> messageForm();
   case "ROAD" -> {main.choice("cause","Cause",r.f("cause"),List.of("Inondation","Éboulement","Travaux","Sécurisation","Autre"));main.text("alternative","Déviation / consigne",r.f("alternative"));}
   default -> {}
  }
  installLocation();
  if(r.kind.equals("MISSION")&&role==Role.PC01){if(create){status.setItems(FXCollections.observableArrayList("À AFFECTER"));status.setValue("À AFFECTER");r.put("teams","").put("resources","");}else status.setItems(FXCollections.observableArrayList(r.status));status.setDisable(true);}

  if(!create){Form history=form("Historique");ListView<String> log=new ListView<>(FXCollections.observableArrayList(state.journal.stream().filter(e->e.subject.contains(r.id)).map(e->java.time.Instant.ofEpochMilli(e.time)+" · "+e.actor+" · "+e.verb+" · "+e.subject).toList()));log.setPrefHeight(110);log.setMinHeight(70);history.full(log);}

  main.area("detail",r.kind.equals("MISSION")?"Objectif *":"Description / observations",r.detail,4).setDisable(sub);
  error.getStyleClass().add("error");error.setWrapText(true);error.setMinHeight(24);error.managedProperty().bind(error.textProperty().isNotEmpty());error.visibleProperty().bind(error.managedProperty());
  VBox demoChoices=new VBox(6);DemoMode.bind(demoChoices);VBox content=new VBox(8,demoChoices,tabs,error);content.setPadding(new Insets(8));VBox.setVgrow(tabs,Priority.ALWAYS);dialog.getDialogPane().setContent(content);
  ButtonType save=new ButtonType("Enregistrer",ButtonBar.ButtonData.OK_DONE);dialog.getDialogPane().getButtonTypes().addAll(save,new ButtonType("Annuler",ButtonBar.ButtonData.CANCEL_CLOSE));
  if(!sub&&create){ButtonType demoType=new ButtonType("Préremplir · choisir un exemple",ButtonBar.ButtonData.OTHER);dialog.getDialogPane().getButtonTypes().add(0,demoType);Button demo=(Button)dialog.getDialogPane().lookupButton(demoType);demo.setId("fire-prefill");DemoMode.bind(demo);demo.addEventFilter(javafx.event.ActionEvent.ACTION,e->{e.consume();if(!demoChoices.getChildren().isEmpty()){demoChoices.getChildren().clear();return;}FlowPane options=new FlowPane(7,5);for(FireDemo.Choice choice:FireDemo.choices(r.kind,role)){boolean done=FireDemo.completed(choice,state);Button option=new Button((done?"✓ ":"")+choice.label()+(done?" · enregistré":""));option.setId("demo-choice-"+choice.id());option.setDisable(done);option.setTooltip(new Tooltip(done?"Déjà enregistré, y compris en attente de synchronisation":"Prépare un brouillon; Enregistrer reste nécessaire"));option.setOnAction(a->{try{Record selected=FireDemo.selected(r,choice,role,state);r.id=selected.id;r.owner=selected.owner;if(owner!=null)owner.setValue(selected.owner);String selectedModule=ModuleCatalog.missionOwner(selected);if(missionModule!=null&&selectedModule!=null)missionModule.setValue(selectedModule);fillFire();demoChoices.getChildren().clear();}catch(Exception ex){error.setText(ex.getMessage());}});options.getChildren().add(option);}demoChoices.getChildren().addAll(new Label(FireDemo.choices(r.kind,role).stream().filter(c->FireDemo.completed(c,state)).count()+" / "+FireDemo.choices(r.kind,role).size()+" déjà enregistrés · choisissez un exemple · Enregistrer reste nécessaire"),options);});}

  for(Form section:forms){
      VBox fields=new VBox(12);fields.getStyleClass().add("form-section");fields.getChildren().addAll(section.blocks);
      ScrollPane scroll=new ScrollPane(fields);scroll.setFitToWidth(true);tabs.getTabs().add(TichyUi.tab(section.title,scroll));
  }

  dialog.getDialogPane().lookupButton(save).addEventFilter(javafx.event.ActionEvent.ACTION,e->{try{collect();validate();}catch(Exception ex){error.setText(ex.getMessage());e.consume();}});
  dialog.setResultConverter(b->b==save?r:null);
 }
 public static Optional<Record> show(Window w,ClientService client,State s,Record r,boolean create){return new RecordEditor(w,client,s,r,create).dialog.showAndWait();}
 private void collect(){values.forEach((k,v)->{String x=v.get();switch(k){case "title"->r.title=x.trim();case "status"->r.status=x;case "owner"->r.owner=x;case "location"->r.location=x;case "detail"->r.detail=x;case "number"->r.number=Integer.parseInt(x);case "capacity"->r.capacity=Integer.parseInt(x);default->r.put(k,x);}});
  if(r.kind.equals("MISSION")){
   String canonical=ModuleCatalog.canonicalCode(r.f("module"));
   if(canonical==null||!ModuleCatalog.isMissionOwner(canonical))throw new IllegalArgumentException("Sélectionnez un module responsable de mission.");
   r.put("module",canonical);r.owner=ModuleCatalog.executionContext(canonical).name();
   if(role==Role.PC01&&!create){Record original=state.get(r.id);if(original!=null){r.number=original.number;for(String key:List.of("departure","arrival","result","report","reason","progress"))r.put(key,original.f(key));}}
  }
  if(r.kind.equals("EVENT"))r.put("reports",String.join(",",reports.entrySet().stream().filter(e->e.getValue().isSelected()).map(Map.Entry::getKey).toList()));
 }
 private void validate(){
  String reason=ServerEngine.validateDraft(state,client,r,create);if(reason!=null&&!reason.isBlank())throw new IllegalArgumentException(reason);
  if(r.kind.equals("EVENT")&&!create){Record previous=state.get(r.id);if(previous!=null&&(previous.number!=r.number||!previous.f("severityReason").equals(r.f("severityReason")))&&(r.f("severityReason").isBlank()||previous.number!=r.number&&previous.f("severityReason").equals(r.f("severityReason"))))throw new IllegalArgumentException("Toute validation de gravité doit inclure une justification nouvelle et non vide.");}
  if(r.title.isBlank())throw new IllegalArgumentException("Indiquez un intitulé.");
  if(r.kind.equals("EVENT")&&r.f("orsec").equals("Oui")&&(r.f("authority").isBlank()||r.f("decisionRef").isBlank()||r.f("decisionAt").isBlank()))throw new IllegalArgumentException("Complétez l'autorité, la référence et la date de la décision ORSEC.");
  if(r.kind.equals("MISSION")){if(r.f("eventId").isBlank())throw new IllegalArgumentException("Sélectionnez un événement.");if(!Set.of("À AFFECTER","ANNULÉE").contains(r.status)&&r.f("teams").isBlank())throw new IllegalArgumentException("Sélectionnez au moins une équipe dans Affectation.");if(r.status.equals("TERMINÉE")&&(r.f("result").isBlank()||r.f("report").isBlank()))throw new IllegalArgumentException("Pour terminer : renseignez résultat et compte rendu.");}
  if(Set.of("SHELTER","FACILITY","EVACUATION").contains(r.kind)&&r.number>r.capacity)throw new IllegalArgumentException("L'effectif dépasse la capacité prévue.");
  if(!r.f("latitude").isBlank()||!r.f("longitude").isBlank()){try{double lat=Double.parseDouble(r.f("latitude")),lon=Double.parseDouble(r.f("longitude"));if(lat< -90||lat>90||lon< -180||lon>180)throw new Exception();}catch(Exception e){throw new IllegalArgumentException("GPS : indiquez latitude et longitude décimales valides.");}}
 }
 private void reportForm(){main.choice("type","Type de crise *",r.f("type"),Catalog.TYPES);main.choice("source","Origine",r.f("source"),List.of("Téléphone","Citoyen","Agriculteur","Radio","Terrain","Autre"));main.dateTime("observedAt","Date et heure du signalement",r.f("observedAt"),true);
  Form facts=form("Constat & pièces");facts.integer("atRisk","Personnes potentiellement en danger",r.intField("atRisk"),0,1000000);facts.integer("injured","Blessés signalés (non confirmés)",r.intField("injured"),0,1000000);facts.text("contact","Contact / référence de l'appel",r.f("contact"));facts.area("damage","Dégâts constatés",r.f("damage"),3);
  facts.full(UiKit.text("Les photographies sont conservées séparément dans la galerie partagée de l’incident, avec plusieurs fichiers, métadonnées et transfert hors ligne. Enregistrez d’abord le signalement, puis ouvrez sa galerie.","hint"));
  if(!r.f("eventId").isBlank())facts.full(new Label("Rattaché à "+r.f("eventId")+" · liaison gérée dans le dossier événement"));
 }
 private void eventForm(){main.choice("type","Type de catastrophe *",r.f("type"),Catalog.TYPES);main.integer("number","Gravité évaluée · 0 à 5",r.number,0,5);main.controls.get("number").setStyle("-fx-font-size: 11px;");main.area("severityReason","Justification de gravité (requise pour une modification / validation)",r.f("severityReason"),3);main.choice("phase","Phase du cycle",r.f("phase"),Catalog.PHASES);main.text("responsible","Responsable de crise",r.f("responsible"));
  main.full(UiKit.text("La fin d’une mission ne clôture pas la crise. La décision de levée se consigne dans Revue et levée ORSEC côté PC1.","hint"));Form decision=form("Décision ORSEC");if(r.location.equals("Tichy")&&r.f("orsecState").isBlank())decision.full(UiKit.text("Le commandement consigne la préalerte, le lancement et la levée depuis Plan d’urgence Tichy.","hint"));decision.choice("orsec","Décision d'activation consignée",r.f("orsec").isBlank()?"Non":r.f("orsec"),List.of("Non","Oui"));decision.text("authority","Autorité ayant pris la décision",r.f("authority"));decision.text("decisionRef","Référence de la décision",r.f("decisionRef"));decision.dateTime("decisionAt","Date / heure de la décision",r.f("decisionAt"),false);decision.area("decisionReason","Motif / périmètre de coordination",r.f("decisionReason"),4);
  Form linked=form("Signalements liés");TextField search=new TextField();search.setPromptText("Filtrer les signalements à rattacher…");linked.full(search);VBox list=new VBox(7);
  Set<String> ids=Catalog.ids(r.f("reports"));
  for(Record p:state.byKind("REPORT")){if(!TichyPlan.sameScope(r,p)||p.status.equals("REJETÉ")||(!p.f("eventId").isBlank()&&!p.f("eventId").equals(r.id)))continue;CheckBox c=new CheckBox(p.id+" · "+p.title+" · "+p.location+" / "+p.f("type"));c.setSelected(ids.contains(p.id)||p.f("eventId").equals(r.id));c.setWrapText(true);reports.put(p.id,c);list.getChildren().add(c);search.textProperty().addListener((o,a,b)->{boolean show=c.getText().toLowerCase(Locale.ROOT).contains(b.toLowerCase(Locale.ROOT));c.setVisible(show);c.setManaged(show);});}
  linked.full(UiKit.listScroll(list));
 }
 private void missionForm(boolean sub){main.reference("eventId","Événement *",r.f("eventId"),"EVENT",e->!e.status.equals("CLOS")).setDisable(sub);main.choice("priority","Priorité",r.f("priority").isBlank()?"Prioritaire":r.f("priority"),Catalog.PRIORITIES).setDisable(sub);main.text("responsible","Responsable de mission",r.f("responsible")).setDisable(sub);main.integer("peopleRequired","Personnes à prendre en charge (objectif)",r.intField("peopleRequired"),0,1000000);if(sub)main.controls.get("peopleRequired").setDisable(true);
  main.full(UiKit.text("Le poste responsable affectera ses équipes et ses moyens, puis acceptera et démarrera la mission.","hint"));

 }
 private void teamForm(){Form members=form("Membres & missions");for(Record p:state.byKind("PERSON"))if(p.f("teamId").equals(r.id))members.full(new Label(p.title+" · "+p.f("function")+" · "+p.f("qualification")+" · "+p.status));for(Record m:state.byKind("MISSION"))if(Catalog.ids(m.f("teams")).contains(r.id))members.full(new Label(m.id+" · "+m.title+" · "+m.status));members.full(new Label("L'affectation nominative des intervenants se gère dans Personnel. L'effectif déclaré de l'équipe peut inclure des membres non encore saisis."));main.integer("number","Effectif déclaré *",Math.max(1,r.number),1,10000);main.choice("specialty","Spécialité",r.f("specialty"),List.of("Sauvetage","Sécurité","Médical","Travaux","Logistique","Polyvalente"));main.text("responsible","Chef d'équipe",r.f("responsible"));main.text("contact","Radio / moyen de communication",r.f("contact"));}
 private void personForm(){main.reference("teamId","Équipe",r.f("teamId"),"TEAM",x->x.owner.equals(owner.getValue()));main.text("function","Fonction",r.f("function"));main.text("qualification","Qualification",r.f("qualification"));main.text("contact","Moyen de communication",r.f("contact"));}
 private void resourceForm(){Form allocations=form("Réservations");for(Record m:state.byKind("MISSION")){int quantity=Catalog.allocations(m).getOrDefault(r.id,0);if(quantity>0)allocations.full(new Label(m.id+" · "+m.title+" · "+quantity+" unité(s) · "+m.status));}main.choice("category","Catégorie",r.f("category"),TichyExercise.CATEGORIES);main.integer("capacity","Quantité totale *",Math.max(1,r.capacity),1,1000000);main.text("unit","Unité",r.f("unit").isBlank()?"unité":r.f("unit"));main.text("identifier","Immatriculation / inventaire",r.f("identifier"));}
 private void facilityForm(){main.integer("capacity","Capacité totale",r.capacity,0,1000000);main.integer("number","Places occupées",r.number,0,1000000);main.choice("specialty","Service",r.f("specialty"),List.of("Urgences","Chirurgie","Triage","Soins généraux"));main.text("responsible","Responsable",r.f("responsible"));}
 private void shelterForm(){main.integer("capacity","Capacité d'accueil",r.capacity,0,1000000);main.integer("number","Occupants actuels",r.number,0,1000000);main.text("responsible","Responsable du centre",r.f("responsible"));Form services=form("Équipements & besoins");for(String[] p:new String[][]{{"water","Eau"},{"food","Alimentation"},{"sanitation","Sanitaires"},{"energy","Énergie"},{"security","Sécurité"},{"medical","Équipements médicaux"}})services.choice(p[0],p[1],r.f(p[0]).isBlank()?"À vérifier":r.f(p[0]),List.of("Oui","Non","À vérifier"));services.integer("beds","Lits disponibles",r.intField("beds"),0,100000);services.area("needs","Besoins à couvrir",r.f("needs"),4);}
 private void patientForm(){main.choice("needs","Orientation nécessaire",r.f("needs").isBlank()?"À évaluer":r.f("needs"),List.of("À évaluer","Santé","Hébergement","Santé et hébergement","Aucune"));main.reference("eventId","Événement *",r.f("eventId"),"EVENT",x->true);main.integer("age","Âge (0 si inconnu)",r.intField("age"),0,125);main.choice("sex","Sexe",r.f("sex"),List.of("Inconnu","Féminin","Masculin"));main.choice("triage","Triage",r.f("triage"),List.of("Non évalué","Vert","Jaune","Rouge","Noir"));main.reference("facilityId","Établissement destinataire",r.f("facilityId"),"FACILITY",x->TichyPlan.sameScope(r,x));main.reference("teamId","Équipe intervenante",r.f("teamId"),"TEAM",x->true);main.dateTime("careAt","Prise en charge",r.f("careAt"),true);main.area("injuries","Blessures / observations",r.f("injuries"),3);}
 private void evacuationForm(){main.reference("eventId","Événement *",r.f("eventId"),"EVENT",x->!x.status.equals("CLOS"));main.reference("shelterId","Centre destinataire *",r.f("shelterId"),"SHELTER",x->TichyPlan.sameScope(r,x)&&!x.status.equals("FERMÉ"));main.integer("capacity","Population à évacuer",r.capacity,0,1000000);main.integer("number","Personnes arrivées au centre (cumul)",r.number,0,1000000);main.text("orderRef","Référence de l'ordre",r.f("orderRef"));main.text("gathering","Point de rassemblement",r.f("gathering"));main.text("route","Itinéraire / déviation",r.f("route"));main.text("transport","Moyens de transport",r.f("transport"));}
 private void planForm(){main.choice("type","Type de risque",r.f("type"),Catalog.TYPES);main.area("checklist","Check-list",r.f("checklist"),5);main.area("contacts","Responsabilités / contacts",r.f("contacts"),4);}
 private void alertForm(){main.reference("eventId","Événement",r.f("eventId"),"EVENT",x->true);main.choice("priority","Niveau",r.f("priority").isBlank()?"Urgente":r.f("priority"),Catalog.PRIORITIES);main.choice("recipient","Destinataire",r.f("recipient").isBlank()?"Tous les postes":r.f("recipient"),List.of("Tous les postes","PC02","PC03","PC04","PC05","PC06","PC07"));main.full(new Label("Diffusion par notification interne sur le réseau local."));}
 private void messageForm(){main.choice("recipient","Destinataire",r.f("recipient").isBlank()?"Tous les postes":r.f("recipient"),List.of("Tous les postes","PC01","PC02","PC03","PC04","PC05","PC06","PC07"));main.choice("category","Nature",r.f("category").isBlank()?"Message":r.f("category"),List.of("Message","Ordre","Consigne","Compte rendu","Décision","Demande de renfort"));main.reference("eventId","Dossier événement",r.f("eventId"),"EVENT",x->true);}
 private void setField(String key,String value){for(Form f:forms)f.set(key,value);}
 private void installLocation(){TextField area=(TextField)main.controls.get("area");if(area!=null)SpatialCatalog.attach(area,()->values.get("location").get(),place->{setField("longitude",Double.toString(place.lon()));setField("latitude",Double.toString(place.lat()));r.put("locationRef",place.id()).put("longitude",place.lon()).put("latitude",place.lat());if(locationMap!=null){State preview=state.copy();preview.records.put(r.id,r.copy());locationMap.render(preview,Set.of(r.kind,"EVENT","FACILITY","SHELTER"));locationMap.focus(place.lon(),place.lat());}});
  if(!Set.of("REPORT","EVENT","MISSION","FACILITY","SHELTER","PATIENT","EVACUATION","RESOURCE","TEAM").contains(r.kind))return;Form f=form("Localisation sur carte");f.text("latitude","Latitude GPS",r.f("latitude"));f.text("longitude","Longitude GPS",r.f("longitude"));if(!AppPaths.fire()){
   Record linkedFeature=state.get(r.f("atlasRef"));
   Label linked=new Label(r.f("atlasName")+(linkedFeature==null?"":" · "+linkedFeature.status+(linkedFeature.f("alternative").isBlank()?"":" · Déviation proposée · "+linkedFeature.f("alternative"))));linked.setWrapText(true);
   Button choose=new Button("Choisir sur la carte de Tichy");
   choose.setOnAction(e->TerritoryAtlas.choose(dialog.getDialogPane().getScene().getWindow(),role,state,p->{
       if(!values.get("location").get().equals("Tichy")){error.setText("Choisissez Tichy dans Identification pour utiliser cet objet.");return;}
       setField("longitude",Double.toString(p.lon()));setField("latitude",Double.toString(p.lat()));r.put("atlasRef",p.ref()).put("atlasName",p.name());
       linked.setText(p.name()+" · "+p.ref());error.setText("");
   }));f.full(new VBox(6,choose,linked));}
  if(r.location.equals("Tichy")&&!AppPaths.fire()){
   TichyMap map=new TichyMap(role);map.setMinHeight(160);map.setPrefHeight(280);map.selectExercise(TichyPlan.scope(r));map.render(state);
   if(!r.f("latitude").isBlank()&&!r.f("longitude").isBlank())try{map.focus(Double.parseDouble(r.f("longitude")),Double.parseDouble(r.f("latitude")));}catch(NumberFormatException ignored){}
   Button locate=new Button("Placer le dossier");
   locate.setOnAction(e->map.placeNext((lon,lat)->{
    setField("longitude",Double.toString(lon));setField("latitude",Double.toString(lat));r.put("longitude",lon).put("latitude",lat);
   }));
   f.full(locate);
   f.full(map);return;
  }BejaiaMap map=new BejaiaMap();locationMap=map;map.setPrefHeight(160);map.setMinHeight(100);map.render(state,Set.of("EVENT","MISSION","FACILITY","SHELTER"));double[] pos=BejaiaMap.position(r,state);if(pos!=null)map.focus(pos[0],pos[1]);Label hint=new Label("Choisir un lieu proposé ou placer précisément le dossier sur la carte.");Button place=new Button("Placer le dossier");place.setOnAction(e->{hint.setText("Cliquez sur la position souhaitée.");map.placeNext((lon,lat)->{setField("longitude",Double.toString(lon));setField("latitude",Double.toString(lat));r.put("longitude",lon).put("latitude",lat);State preview=state.copy();preview.records.put(r.id,r.copy());map.render(preview,Set.of(r.kind,"EVENT","FACILITY","SHELTER"));hint.setText("GPS sélectionné; enregistrer le dossier pour le partager.");});});place.setTooltip(new Tooltip(hint.getText()));f.full(place);f.full(map);}
 private void fillFire(){try{if(r.kind.equals("MISSION")){String selected=ModuleCatalog.canonicalCode(missionModule.getValue());if(selected==null)selected=ModuleCatalog.RESCUE;r.put("module",selected);r.owner=ModuleCatalog.executionContext(selected).name();}Record filled=FireDemo.prefill(r,role,state);if(filled.kind.equals("MISSION")){String selected=ModuleCatalog.missionOwner(filled);if(selected==null)selected=ModuleCatalog.canonicalCode(r.f("module"));if(selected==null)selected=ModuleCatalog.RESCUE;filled.put("module",selected);filled.owner=ModuleCatalog.executionContext(selected).name();if(missionModule!=null)missionModule.setValue(selected);}if(create&&r.kind.equals("MISSION")&&AppPaths.fire()){String id="DEMO-MIS-"+filled.owner;if(state.get(id)==null)r.id=id;}
  for(String key:values.keySet()){String value=switch(key){case "title"->filled.title;case "status"->filled.status;case "owner"->filled.owner;case "location"->filled.location;case "detail"->filled.detail;case "number"->Integer.toString(filled.number);case "capacity"->Integer.toString(filled.capacity);default->filled.f(key);};setField(key,value);}
  for(String key:List.of("locationRef"))if(!filled.f(key).isBlank())r.put(key,filled.f(key));r.fields.remove("photo");r.fields.remove("photoName");Set<String> linked=Catalog.ids(filled.f("reports"));reports.forEach((id,cb)->cb.setSelected(linked.contains(id)));if(locationMap!=null)locationMap.focus(FireDemo.LON,FireDemo.LAT);dialog.setHeaderText(Catalog.kindName(r.kind)+" / "+r.id+" · "+(Exercise.current(state)==null?"Exercice incendie":Exercise.current(state).f("scenario")));error.setText("Prérempli pour l’exercice. Vérifiez puis Enregistrer pour transmettre.");}catch(Exception e){error.setText(e.getMessage());}}
 private Form form(String title){Form f=new Form(title);forms.add(f);return f;}
 private Spinner<Integer> spinner(int min,int max,int n){Spinner<Integer> s=new Spinner<>(min,Math.max(min,max),Math.max(min,Math.min(max,n)));s.setEditable(true);s.getEditor().setTextFormatter(new TextFormatter<String>(change->change.getControlNewText().matches("[0-9]{0,7}")?change:null));s.setMaxWidth(Double.MAX_VALUE);return s;}
 private final class Form {
  final String title;final Map<String,Node> controls=new HashMap<>();final List<Node> blocks=new ArrayList<>();
  Form(String title){this.title=title;}
  @SuppressWarnings("unchecked") void field(String key,String label,Node n,Supplier<String> getter){Node shown=key.equals("status")&&n instanceof ComboBox<?>?UiKit.states((ComboBox<String>)n):n;if(n instanceof Region region)region.setMinWidth(0);VBox block=UiKit.block(label,shown);block.getProperties().put("fieldKey",key);if(n instanceof TextArea||n instanceof HBox)block.getProperties().put("wide",true);blocks.add(block);values.put(key,getter);controls.put(key,n);}
  TextField text(String key,String label,String initial){TextField t=new TextField(initial);field(key,label,t,t::getText);return t;}
  TextArea area(String key,String label,String initial,int rows){TextArea t=new TextArea(initial);t.setWrapText(true);t.setPrefRowCount(rows);t.setMinHeight(48);field(key,label,t,t::getText);return t;}
  ComboBox<String> choice(String key,String label,String initial,List<String> choices){ComboBox<String> c=new ComboBox<>(FXCollections.observableArrayList(choices));c.setValue(initial.isBlank()?choices.get(0):initial);field(key,label,c,()->c.getValue()==null?"":c.getValue());return c;}
  void integer(String key,String label,int initial,int min,int max){Spinner<Integer> s=spinner(min,max,initial);field(key,label,s,()->{s.commitValue();return s.getValue().toString();});}
  ComboBox<String> reference(String key,String label,String initial,String kind,Predicate<Record> predicate){List<String> ids=new ArrayList<>(List.of(""));state.byKind(kind).stream().filter(predicate).forEach(x->ids.add(x.id));ComboBox<String> c=choice(key,label,initial,ids);c.setConverter(new StringConverter<>(){public String toString(String s){Record v=state.get(s);return v==null?"— Sélectionner —":v.id+" · "+v.title;}public String fromString(String s){return s;}});return c;}
  void dateTime(String key,String label,String initial,boolean required){LocalDateTime dt=LocalDateTime.now();boolean has=!initial.isBlank();try{if(has)dt=LocalDateTime.parse(initial,DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));}catch(Exception ignored){}
   CheckBox enabled=new CheckBox();enabled.setSelected(required||has);enabled.setDisable(required);DatePicker date=new DatePicker(dt.toLocalDate());date.setConverter(new javafx.util.converter.LocalDateStringConverter(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"),java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy")));date.setPrefWidth(155);Spinner<Integer> h=spinner(0,23,dt.getHour()),m=spinner(0,59,dt.getMinute());h.setPrefWidth(65);m.setPrefWidth(65);HBox box=new HBox(5,enabled,date,h,new Label(":"),m);box.setAlignment(Pos.CENTER_LEFT);dateSetters.put(key,value->{if(value.isBlank()){enabled.setSelected(false);return;}LocalDateTime next=LocalDateTime.parse(value,DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));enabled.setSelected(true);date.setValue(next.toLocalDate());h.getValueFactory().setValue(next.getHour());m.getValueFactory().setValue(next.getMinute());});field(key,label,box,()->{h.commitValue();m.commitValue();return enabled.isSelected()?String.format("%s %02d:%02d",Objects.requireNonNull(date.getValue(),"Date requise"),h.getValue(),m.getValue()):"";});
  }
  void full(Node n){n.getProperties().put("wide",true);blocks.add(n);if(n instanceof Label l)l.setWrapText(true);}
  @SuppressWarnings("unchecked") void set(String key,String value){if(dateSetters.containsKey(key)){dateSetters.get(key).accept(value);return;}Node n=controls.get(key);if(n instanceof TextInputControl t)t.setText(value);if(n instanceof ComboBox<?> c)((ComboBox<String>)c).setValue(value);if(n instanceof Spinner<?> s)((Spinner<Integer>)s).getValueFactory().setValue(Integer.parseInt(value));}
 }
}
