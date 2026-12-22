package dz.orsec.core;

import dz.orsec.core.Domain.Record;
import dz.orsec.core.Domain.Role;
import dz.orsec.core.Domain.State;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Window;
import java.time.*;
import java.nio.file.*;
import java.io.*;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import static dz.orsec.core.TichyUi.*;
import static dz.orsec.core.PlanWorkshop.*;

final class WorkshopPane extends VBox {
    private final Window window;
    private final ClientService client;
    private final Role role;
    private final Runnable changed;
    private final Consumer<String> validatePlan;
    private final ComboBox<Record> versions=recordBox();
    private final VBox content=new VBox(12);
    private String stamp="";
    private int step=0;
    private String focusCode="";
    private boolean firstFocus=true;
    private final java.util.prefs.Preferences prefs=java.util.prefs.Preferences.userNodeForPackage(WorkshopPane.class);
    private String activeModule(){return client!=null&&!client.moduleCode().isBlank()?client.moduleCode():ModuleCatalog.legacyModuleFor(role);}
    private boolean command(){return ModuleCatalog.GENERAL_SECRETARIAT.equals(activeModule());}
    private boolean ownerModule(Record measure){return activeModule().equals(ModuleCatalog.moduleForMeasure(measure));}
    private String memoKey(Record p){return "stage-"+Integer.toHexString(Objects.hash(p.id,role,focusCode));}
    void openStage(int target){if(bureau!=null)bureau.show(target);else go(target);}
    private void go(int target){step=target;Record p=versions.getValue();if(p!=null)prefs.putInt(memoKey(p),step);stamp="";refreshBody();}

    void focusModule(String code){if(!focusCode.equals(code))firstFocus=true;focusCode=code;stamp="";refreshBody();}
    WorkshopPane(Window w,ClientService client,Role role,Runnable changed,Consumer<String> validatePlan){
        this.window=w;this.client=client;this.role=role;this.changed=changed;this.validatePlan=validatePlan;
        FlowPane actions=row(group("Dossier de rédaction",versions));
        if(command())actions.getChildren().add(button("Ouvrir une campagne",this::start));
        if(command()){bureau=new Bureau();getChildren().add(bureau);VBox.setVgrow(bureau,Priority.ALWAYS);}else getChildren().add(page("Rédaction du plan ORSEC","Fiches et échanges du module affecté",actions,content));
        versions.setConverter(new javafx.util.StringConverter<>(){
            public String toString(Record p){return p==null?"":p.f("edition")+" · "+p.status;}
            public Record fromString(String s){return null;}
        });
        versions.setMaxWidth(480);versions.setPromptText("Choisir un dossier");
        versions.valueProperty().addListener((o,a,b)->{firstFocus=true;stamp="";refreshBody();});refresh();
    }
    void refresh(){
        State s=client.getState();
        options(versions,TichyPlan.versions(s).stream().filter(p->"Oui".equals(p.f("guided"))).toList(),true);
        refreshBody();
    }
    private void refreshBody(){
        if(bureau!=null){bureau.render();return;}
        Record p=versions.getValue();
        if(p==null){content.getChildren().setAll(panel("Aucune campagne en cours",text(command()?"Ouvrez une campagne pour demander les fiches aux modules.":"Le Secrétariat général ouvre la campagne et les demandes de contribution.","hint")));return;}
        State s=client.getState();var h=history(s,p);
        if(firstFocus){step=Math.max(0,Math.min(11,prefs.getInt(memoKey(p),focusCode.isEmpty()?0:4)));firstFocus=false;}
        String key=p.id+"/"+p.version+"/"+step+"/"+focusCode+"/"+s.revision+"/"+h.stream().map(m->m.id).toList();
        if(stamp.equals(key))return;stamp=key;boolean sg=command(),editable=p.status.equals(TichyPlan.DRAFT);
        List<Record> list=modules(s,p).stream().filter(m->focusCode.isBlank()?(sg||ownerModule(m))
            :PlanWorkshop.moduleIdentity(focusCode).equals(ModuleCatalog.moduleForMeasure(m))).toList();
        List<String> stages=new ArrayList<>();for(int i=0;i<12;i++)stages.add(String.format("%02d   %s",i+1,RevisionFlow.STEPS[i]));
        ComboBox<String> trail=combo(stages,stages.get(step));trail.setAccessibleText("Étape du parcours");trail.setOnAction(e->go(trail.getSelectionModel().getSelectedIndex()));
        Button back=button("Précédente",()->go(step-1)),next=button("Suivante",()->go(step+1));back.setDisable(step==0);next.setDisable(step==11);
        String version=p.f("template").equals("Oui")?"Exemple entièrement fictif · "+p.f("hazard"):p.status+" · "+p.f("hazard");
        FlowPane phases=row();String[] groups={"Préparer","Concerter","Publier et exercer"};int[] begin={0,5,9};
        for(int i=0;i<3;i++){int t=begin[i];Button b=button(groups[i],()->go(t));b.getStyleClass().add(step>=t&&(i==2||step<begin[i+1])?"current-phase":"other-phase");phases.getChildren().add(b);}
        content.getChildren().setAll(phases,row(back,trail,next),text(version+"   /   "+p.id,"insight"));
        var missing=pending(s,p);Record meet=last(h,MEETING,""),pv=last(h,MINUTES,"");
        switch(step){
            case 0->{
                long count=modules(s,p).stream().filter(m->last(h,SHEET,ModuleCatalog.moduleForMeasure(m))!=null).count();
                content.getChildren().add(panel("Révision en cours",text(p.f("edition"),"section-title"),text("Territoire · "+p.location+"    |    Source · "+p.f("source"),"hint"),
                    text("Motif · "+value(p.f("reason"))+"    |    Périmètre · "+value(p.f("scope"))+"    |    Échéance · "+value(p.f("due")),"hint"),
                    text(count+" / 13 contributions reçues"+(sg?" · "+missing.size()+" point(s) de concertation à traiter":""),"hint")));
                if(sg){int target=!editable?9:count<13?1:pv==null?6:!missing.isEmpty()?8:9;
                    Button action=button("Continuer · "+RevisionFlow.STEPS[target],()->go(target));action.getStyleClass().add("primary");content.getChildren().add(action);}
                if(!p.f("base").isBlank())for(Record item:s.byKind("MESSAGE"))if(item.f("workType").equals(RevisionFlow.GAP)&&item.f("workPlan").equals(p.f("base")))
                    content.getChildren().add(panel("Action héritée de la version précédente",text(RevisionFlow.evidenceText(item),"hint")));
            }
            case 1,2,3,4->{
                if(step==1&&sg&&editable)content.getChildren().add(button("Envoyer la demande aux 13 services",()->collectAll(p)));
                if((step==2||step==3)&&!sg){
                    List<Record> stock=s.records.values().stream().filter(r->ModuleCatalog.recordBelongsToModule(r,activeModule())
                        &&r.location.equals(p.location)&&TichyPlan.scope(r).equals(p.f("inventoryScope"))
                        &&(step==2?r.kind.equals("TEAM"):Set.of("RESOURCE","FACILITY","SHELTER").contains(r.kind))).toList();
                    for(Record r:stock){Button verify=button("Vérifier",()->TichyUi.verify(window,client,role,r,()->{stamp="";changed.run();refresh();}));
                        content.getChildren().add(panel(r.title,text(r.status+" · "+(TichyInventory.verified(r)?"Confirmé par "+r.f("verifiedBy"):"Déclaré, à vérifier"),"hint"),verify));}
                }
                for(Record m:list){
                    String module=ModuleCatalog.moduleForMeasure(m);Record f=last(h,SHEET,module),req=last(h,RevisionFlow.ASK,module);
                    String line=switch(step){case 1->f!=null?"Répondu":req==null?"Demande à envoyer":receipt(s,req,m);
                        case 2->f==null?"Affectations à renseigner":phaseSummary(f);case 3->f==null?"Inventaire attendu":f.f("means");default->f==null?"Fiche à rédiger":f.detail;};
                    VBox card=panel(m.title,text(line,"hint"));if(req!=null&&step==1)card.getChildren().add(text("Titulaire · "+req.f("lead")+"   /   Suppléant · "+req.f("deputy")+"   /   Échéance · "+req.f("due"),"muted"));
                    FlowPane controls=row();if(sg&&editable&&step==1)controls.getChildren().add(button(req==null?"Attribuer la demande":"Relancer le module",()->ask(p,m,req)));
                    if(req!=null&&editable&&!sg&&step==1&&ownerModule(m))controls.getChildren().add(button("Ouvrir la demande",()->{
                        mark(p,req,RevisionFlow.READ);TichyUi.message(window,req.title,req.detail+"\nÉchéance · "+req.f("due"));}));
                    if(f!=null)controls.getChildren().add(button("Lire la fiche",()->read(f)));
                    if(ownerModule(m)&&editable)controls.getChildren().add(button(f==null?"Préparer ma fiche":"Transmettre une correction",()->{if(req!=null)mark(p,req,RevisionFlow.STARTED);contribute(p,m,f);}));
                    if(!controls.getChildren().isEmpty())card.getChildren().add(controls);content.getChildren().add(card);
                }
            }
            case 5->{
                if(editable&&!list.isEmpty()&&!sg)content.getChildren().add(button("Demander un appui à un service",()->support(p,list)));
                boolean any=false;for(Record req:h)if(req.f("workType").equals(RevisionFlow.SUPPORT)&&(sg||focusCode.isBlank()
                    ||PlanWorkshop.moduleIdentity(req.f("provider")).equals(PlanWorkshop.moduleIdentity(focusCode))
                    ||PlanWorkshop.moduleIdentity(req.f("module")).equals(PlanWorkshop.moduleIdentity(focusCode)))){
                    any=true;Record ack=RevisionFlow.linked(h,RevisionFlow.ACCEPT,req.id,"");
                    VBox card=panel(Portal.service(req.f("module")).shortName()+" → "+Portal.service(req.f("provider")).shortName(),text(RevisionFlow.evidenceText(req),"hint"),
                        text(ack==null?"Accord attendu":ack.f("result")+" · "+ack.detail,"insight"));
                    if(editable&&RevisionFlow.moduleActor(role,req.f("provider"),client.moduleCode())
                        &&(focusCode.isBlank()||PlanWorkshop.moduleIdentity(focusCode).equals(PlanWorkshop.moduleIdentity(req.f("provider")))))
                        card.getChildren().add(button("Répondre à la demande",()->answer(p,req)));
                    content.getChildren().add(card);}
                if(!any)content.getChildren().add(text("Aucun appui interservices demandé pour cette version.","hint"));
            }
            case 6,7->{
                if(step==6){content.getChildren().add(panel("Ordre du jour proposé",output(agenda(s,p),5)));if(sg&&editable)content.getChildren().add(button("Modifier l’ordre du jour et convoquer",()->broadcast(p,true)));}
                if(meet!=null)content.getChildren().add(panel("Convocation · "+meet.f("date"),text(meet.detail,"hint")));
                if(step==7&&sg&&editable)content.getChildren().add(button("Consigner la décision et diffuser le PV",()->minutes(p)));
                if(pv!=null)content.getChildren().add(panel("Procès-verbal",text(RevisionFlow.evidenceText(pv),"hint"),button("Lire les arbitrages",()->read(pv))));
                if(meet==null&&step==7)content.getChildren().add(button("Préparer la réunion",()->go(6)));
            }
            case 8->{
                content.getChildren().add(panel("Contrôle de la concertation",text(missing.isEmpty()?"Concertation complète":String.join("\n",missing),"hint")));
                if(pv!=null&&!pv.f("routeB").isBlank()){
                    content.getChildren().add(button("Voir le tronçon B sur la carte",()->TerritoryAtlas.inspectRoad(window,role,s,pv.f("routeB"))));
                    for(String module:RevisionFlow.ROUTE_PROOF_MODULES){Record f=RevisionFlow.linked(h,RevisionFlow.PROOF,pv.id,module);
                        VBox card=panel(Portal.service(module).shortName(),text(f==null?"Preuve attendue pour "+pv.f("routeB"):RevisionFlow.evidenceText(f),"hint"));
                        if(editable&&RevisionFlow.moduleActor(role,module,activeModule())
                            &&(focusCode.isEmpty()||PlanWorkshop.moduleIdentity(focusCode).equals(module)))
                            card.getChildren().add(button("Déposer le constat",()->proof(p,pv,module)));
                        content.getChildren().add(card);}
                    if(editable&&sg)content.getChildren().add(button("Arrêter le trajet et le repli",()->finalRoute(p,pv,h)));
                }
                for(Record m:h)if(m.f("workType").equals(RevisionFlow.FINAL))content.getChildren().add(panel("Décision consignée dans le journal",text(RevisionFlow.evidenceText(m),"hint")));
            }
            case 9,10->{
                if(step==9){content.getChildren().add(panel("Aperçu du document",output(preview(s,p),10)));
                    if(sg&&editable)content.getChildren().add(button("Intégrer les contributions au brouillon",()->persist(p.copy().put("compiled",signature(s,p)),p)));}
                else content.getChildren().add(panel("Circuit de visa · "+p.status,text("APC · "+value(p.f("apcref"))+"    /    Daïra · "+value(p.f("dairaref")),"hint")));
                if(sg)content.getChildren().add(button(step==9?"Contrôler et exporter en Word":"Enregistrer les visas",()->validatePlan.accept(p.id)));
                if(step==10&&sg&&p.status.equals(TichyPlan.APPROVED))content.getChildren().add(button("Diffuser cette version aux services",()->post(p,RevisionFlow.DISTRIBUTE,"","Version "+p.id+" à consulter dans le dossier de rédaction.")));
                if(step==10)for(Record item:h)if(item.f("workType").equals(RevisionFlow.DISTRIBUTE))content.getChildren().add(text("Diffusée · "+item.id+" · "+Communications.missing(s,item).size()+" accusé(s) en attente","hint"));
            }
            case 11->{
                if(!p.status.equals(TichyPlan.APPROVED))content.getChildren().add(text("L’exercice de version s’ouvre après enregistrement des deux visas.","hint"));
                else if(sg)content.getChildren().add(button("Lancer un exercice sur cette version",()->exercise(p,list,null)));
                if(pv!=null){Record decision=RevisionFlow.linked(h,RevisionFlow.FINAL,pv.id,"");if(decision!=null)content.getChildren().add(panel("Décision de trajet utilisée",text(RevisionFlow.evidenceText(decision),"hint")));}
                for(Record item:h)if(item.f("workType").equals(RevisionFlow.RUN)){VBox card=panel(item.detail,text("Version "+p.id+" · "+Portal.service(item.f("module")).shortName(),"hint"));
                    if(!list.isEmpty())card.getChildren().add(button("Consigner un écart pour la prochaine révision",()->exercise(p,list,item)));content.getChildren().add(card);}
                else if(item.f("workType").equals(RevisionFlow.GAP))content.getChildren().add(panel("Action de révision",text(RevisionFlow.evidenceText(item),"hint")));
            }
        }
    }
    private static String value(String s){return s.isBlank()?"À renseigner":s;}
    private String phaseSummary(Record f){StringJoiner lines=new StringJoiner("\n");for(int i=0;i<3;i++)lines.add(TichyPlan.PHASES.get(i)+" · "+value(f.f("lead"+i))+" / "+value(f.f("deputy"+i)));return lines.toString();}
    private String receipt(State s,Record req,Record m){String module=ModuleCatalog.moduleForMeasure(m);Role service=ModuleCatalog.executionContext(module);if(!req.f("due").isBlank()&&req.f("due").compareTo(LocalDate.now().toString())<0)return "En retard · relance à prévoir";
        var h=history(s,s.get(req.f("workPlan")));if(RevisionFlow.linked(h,RevisionFlow.STARTED,req.id,module)!=null)return "En cours";
        if(RevisionFlow.linked(h,RevisionFlow.READ,req.id,module)!=null)return "Ouvert par le module";
        return Communications.has(s,req,service,"REÇU")?"Reçu sur le poste":"Envoyé";}
    private void mark(Record p,Record req,String type){String module=PlanWorkshop.moduleIdentity(req.f("module"));if(RevisionFlow.linked(history(client.getState(),p),type,req.id,module)!=null)return;
        persist(PlanWorkshop.message(p,role,type,module,ModuleCatalog.GENERAL_SECRETARIAT,type+" · "+Portal.service(module).shortName()).put("parent",req.id),null);}
    private String agenda(State s,Record p){List<String> out=new ArrayList<>();var h=history(s,p);
        for(Record m:modules(s,p)){Record f=last(h,SHEET,ModuleCatalog.moduleForMeasure(m));if(f==null)out.add(m.title+" · fiche attendue");else if(!f.f("objection").isBlank())out.add(m.title+" · "+f.f("objection")+" · option "+f.f("alternative")+" ["+f.id+"]");}
        out.addAll(RevisionFlow.gaps(s,p));return out.isEmpty()?"Revue des contributions et préparation de la diffusion.":String.join("\n",out);}
    private void ask(Record p,Record m,Record old){
        TextField lead=field(old==null?"":old.f("lead")),deputy=field(old==null?"":old.f("deputy"));
        DatePicker due=new DatePicker(LocalDate.now().plusDays(2));TextArea msg=area("Confirmer les titulaires, moyens, consignes et contraintes du module.",3);
        new Form(window,"Demande · "+m.title,group("Responsable",lead),group("Suppléant",deputy),group("Date attendue",due),group("Travail demandé",msg)).show("Transmettre",()->{
            String module=ModuleCatalog.moduleForMeasure(m);
            Record r=PlanWorkshop.message(p,role,RevisionFlow.ASK,module,module,msg.getText()).put("due",due.getValue()).put("lead",lead.getText().trim()).put("deputy",deputy.getText().trim());
            if(old!=null)r.put("reminderOf",old.id);persist(r,null);});
    }
    private ComboBox<Record> modulesBox(List<Record> list){var cb=recordBox();options(cb,list,true);cb.setConverter(new javafx.util.StringConverter<>(){
        public String toString(Record r){return r==null?"":r.title;}public Record fromString(String s){return null;}});return cb;}
    private void support(Record p,List<Record> own){var from=modulesBox(own);var provider=modulesBox(modules(client.getState(),p));var reason=area("",2);var qty=field("");var place=field("");var due=new DatePicker(LocalDate.now().plusDays(1));
        new Form(window,"Demander un appui",group("Demandeur",from),group("Service fournisseur",provider),group("Besoin",reason),row(group("Quantité",qty),group("Lieu",place)),group("Échéance",due)).show("Envoyer la demande",()->{
            Record to=provider.getValue();String requester=ModuleCatalog.moduleForMeasure(from.getValue()),supplier=ModuleCatalog.moduleForMeasure(to);
            persist(PlanWorkshop.message(p,role,RevisionFlow.SUPPORT,requester,
                String.join(",",ModuleCatalog.GENERAL_SECRETARIAT,supplier,requester),reason.getText())
                .put("provider",supplier).put("quantity",qty.getText()).put("place",place.getText()).put("due",due.getValue()),null);});}
    private void answer(Record p,Record req){var result=combo(List.of("Accepté","Refusé"),"Accepté");var notes=area("",3);new Form(window,"Réponse du fournisseur",group("Décision",result),group("Justification ou preuve",notes)).show("Transmettre",()->{
        String requester=PlanWorkshop.moduleIdentity(req.f("module"));
        persist(PlanWorkshop.message(p,role,RevisionFlow.ACCEPT,req.f("provider"),
            String.join(",",ModuleCatalog.GENERAL_SECRETARIAT,requester),notes.getText())
            .put("result",result.getValue()).put("parent",req.id),null);});}
    private void proof(Record p,Record pv,String module){var author=field("");var reference=field("");var day=new DatePicker(LocalDate.now());var result=combo(List.of("À vérifier","Confirmé","Rejeté"),"À vérifier");var note=area("",3);
        new Form(window,"Vérifier le tronçon alternatif",text(pv.f("routeB"),"hint"),group("Vérificateur",author),group("Référence de preuve",reference),row(group("Date",day),group("Résultat",result)),group("Constat",note)).show("Déposer le constat",()->persist(PlanWorkshop.message(p,role,RevisionFlow.PROOF,module,
            String.join(",",ModuleCatalog.GENERAL_SECRETARIAT,ModuleCatalog.HEALTH,ModuleCatalog.PUBLIC_WORKS),note.getText())
            .put("routeB",pv.f("routeB")).put("parent",pv.id).put("author",author.getText()).put("source",reference.getText()).put("result",result.getValue()).put("day",day.getValue()),null));}
    private void finalRoute(Record p,Record pv,List<Record> history){var reason=area("",2);var fallback=field("");new Form(window,"Arbitrage du secrétariat général",group("Motif du choix du tracé B",reason),group("Repli si B est indisponible",fallback)).show("Consigner la décision",()->{
        Record r=PlanWorkshop.message(p,role,RevisionFlow.FINAL,"",ALL,reason.getText()).put("parent",pv.id).put("routeB",pv.f("routeB")).put("fallback",fallback.getText());
        for(String module:RevisionFlow.ROUTE_PROOF_MODULES){Record proof=RevisionFlow.linked(history,RevisionFlow.PROOF,pv.id,module);if(proof!=null)r.put(PlanWorkshop.moduleField("proof",module),proof.id);}persist(r,null);});}
    private void post(Record p,String type,String c,String body){persist(PlanWorkshop.message(p,role,type,c,ALL,body),null);}
    private void exercise(Record p,List<Record> list,Record source){var mod=modulesBox(list);var note=area("",3);var target=field(source==null?p.id:source.f("target"));
        new Form(window,source==null?"Exercice sur table":"Action d’amélioration",group("Module concerné",mod),group("Paragraphe, objet SIG ou ressource",target),group(source==null?"Scénario et événement injecté":"Écart constaté et correction proposée",note)).show("Enregistrer",()->{
            String module=ModuleCatalog.moduleForMeasure(mod.getValue());
            Record r=PlanWorkshop.message(p,role,source==null?RevisionFlow.RUN:RevisionFlow.GAP,module,
                command()?ALL:ModuleCatalog.GENERAL_SECRETARIAT,note.getText()).put("target",target.getText());if(source!=null)r.put("parent",source.id);persist(r,null);});}
    private Bureau bureau;
    Runnable exitOffice=()->{};
    private final class Bureau extends BorderPane {
        final String[] menu={"Tableau de bord","Révision & versions","Contributions","Équipes & moyens","Rédaction des modules","Dépendances","Carte & observations","Réunions & PV","Vérification","Documents & revue","Simulations","Laboratoire IA · copies isolées"};
        final int[] screens={-1,0,1,2,4,5,12,6,8,9,11,17};
        final String[] headings={"Révision & versions","Contributions","Équipes & suppléants","Moyens & disponibilités","Rédaction des modules","Dépendances interservices","Préparer la réunion","Décisions et procès-verbal","Vérification et preuves","Documents & revue","Approbations & diffusion","Simulation et révision","Carte & observations","Mes demandes","Historique et provenance","Centre d’actions","Parcours de rédaction","Laboratoire IA · évaluation isolée"};
        final VBox rail=new VBox(2),main=new VBox(12),left=new VBox(9),right=new VBox(9);
        final Label context=text("","bureau-context"),stageLabel=text("","bureau-badge"),syncState=text("","bureau-sync");
        final List<Button> links=new ArrayList<>();final ScrollPane scroll=new ScrollPane(main);
        final EditorialWorkspaceStore editorialStore=new EditorialWorkspaceStore();
        EditorialAiClient editorialAi;String activeAnalysisId="",labId="",aiNotice="",labStatus="";
        String pendingEditorialModule="",pendingEditorialSection="",pendingEditorialText="";
        int view=-1;String drawn="",module=ModuleCatalog.HEALTH,editorialNoticeKey="",editorialNotice="";Record p;State state;List<Record> h,mods;List<String> gaps;
        BooleanSupplier editorCheckpoint=()->true;
        final javafx.event.EventHandler<javafx.stage.WindowEvent> closeHandler=this::beforeWindowClose;
        Bureau(){
            if(window!=null)window.addEventFilter(javafx.stage.WindowEvent.WINDOW_CLOSE_REQUEST,closeHandler);
            getStyleClass().add("bureau");Region space=new Region();HBox.setHgrow(space,Priority.ALWAYS);
            syncState.getStyleClass().add("bureau-sync");syncState.setWrapText(true);syncState.setMaxWidth(300);
            HBox top=new HBox(12,text("ORSEC  /  Bureau de coordination","bureau-brand"),space,syncState,versions,button("Quitter la rédaction",()->leaveOffice()));top.getStyleClass().add("bureau-top");top.setAlignment(javafx.geometry.Pos.CENTER_LEFT);setTop(top);
            rail.getStyleClass().add("bureau-rail");rail.getChildren().add(text("ESPACE DE TRAVAIL","rail-heading"));
            for(int i=0;i<menu.length;i++){int v=screens[i];Button b=button(menu[i],()->show(v));b.setMaxWidth(Double.MAX_VALUE);b.setWrapText(true);b.getStyleClass().add("rail-link");links.add(b);rail.getChildren().add(b);}
            rail.getChildren().add(text("Secrétaire général","rail-heading"));ScrollPane side=new ScrollPane(rail);side.setFitToWidth(true);side.setFitToHeight(true);side.setPrefWidth(209);side.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);side.getStyleClass().add("bureau-side");setLeft(side);
            scroll.setFitToWidth(true);scroll.setId("page-scroll");setCenter(scroll);main.getStyleClass().add("bureau-body");
        }
        private boolean checkpointEditor(){
            try{return editorCheckpoint.getAsBoolean();}
            catch(RuntimeException error){TichyUi.message(window,"Brouillon local",Objects.toString(error.getMessage(),"Enregistrement local impossible."));return false;}
        }
        private boolean confirmStaleDraft(int baseVersion,int currentVersion){
            ButtonType apply=new ButtonType("Réappliquer à v"+currentVersion,ButtonBar.ButtonData.OK_DONE);
            ButtonType cancel=new ButtonType("Annuler",ButtonBar.ButtonData.CANCEL_CLOSE);
            Alert alert=new Alert(Alert.AlertType.CONFIRMATION,
                "Ce brouillon local provient de la version v"+baseVersion+", tandis que le plan courant est en v"+currentVersion+". "
                    +"Comparez le texte récupéré avec la section actuellement enregistrée, affichée sous l’éditeur. "
                    +"Si vous continuez, le texte de l’éditeur remplacera cette section dans la version courante; aucune fusion automatique n’est effectuée.",
                apply,cancel);
            alert.initOwner(window);alert.setTitle("Réappliquer un brouillon ancien ?");
            alert.setHeaderText("Vérification requise avant remplacement");
            alert.getDialogPane().getStylesheets().add(TichyUi.class.getResource("retro.css").toExternalForm());
            Appearance.inherit(alert.getDialogPane(),window);
            return alert.showAndWait().orElse(cancel).equals(apply);
        }
        private void beforeWindowClose(javafx.stage.WindowEvent event){
            if(!checkpointEditor())event.consume();
            else if(window!=null)window.removeEventFilter(javafx.stage.WindowEvent.WINDOW_CLOSE_REQUEST,closeHandler);
        }
        void leaveOffice(){
            if(!checkpointEditor())return;editorCheckpoint=()->true;
            if(window!=null)window.removeEventFilter(javafx.stage.WindowEvent.WINDOW_CLOSE_REQUEST,closeHandler);
            exitOffice.run();
        }
        void show(int v){if(!checkpointEditor())return;editorCheckpoint=()->true;view=v;drawn="";scroll.setVvalue(0);render();}
        void render(){
            if(!checkpointEditor())return;
            Record selected=versions.getValue();State latest=client.getState();
            String key=(selected==null?"":selected.id+"/"+selected.version)+"/"+latest.revision+"/"+client.queued()+"/"+client.status()+"/"+client.connected()+"/"+view+"/"+module;
            String network=client.localOnly()?"Local · aucune synchronisation réseau":client.connected()?"En ligne · "+client.queued()+" opération(s) en attente":client.status();
            syncState.setText(network.length()>100?network.substring(0,100)+"…":network);
            syncState.setTooltip(new Tooltip(client.status()+" · File locale : "+client.queued()+" opération(s). Enregistrer localement ne confirme pas la réception par le serveur."));
            if(key.equals(drawn)){p=selected;state=latest;return;}
            // Keep both the editor buffer and its original optimistic version while the operator is typing.
            if(p!=null&&selected!=null&&p.id.equals(selected.id)&&p.version==selected.version
                &&drawn.startsWith(p.id+"/"+p.version+"/")&&getScene()!=null&&getScene().getFocusOwner() instanceof TextInputControl)return;
            p=selected;state=latest;
            drawn=key;main.getChildren().clear();left.getChildren().clear();right.getChildren().clear();
            int group=switch(view){case 3->2;case 7->6;case 10->9;case 13->1;case 14->0;case 15->-1;default->view;};
            for(int i=0;i<links.size();i++)links.get(i).pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("active"),screens[i]==group);
            context.setText(p==null?"PLAN ORSEC":"PLAN ORSEC  /  "+p.location.toUpperCase(Locale.ROOT)+"  /  "+p.f("edition"));stageLabel.setText(view>=0&&view<12?String.format("ÉTAPE %02d / 12",view+1):"BUREAU DE COORDINATION");
            Region stretch=new Region();HBox.setHgrow(stretch,Priority.ALWAYS);HBox crumb=new HBox(8,context,stretch,stageLabel);crumb.getStyleClass().add("bureau-crumb");
            main.getChildren().addAll(crumb,text(view<0?"Tableau de bord":view==16?"Parcours de rédaction":headings[view],"bureau-title"));
            if(p==null){main.getChildren().add(button("Ouvrir une révision",WorkshopPane.this::start));return;}
            h=history(state,p);mods=modules(state,p);gaps=pending(state,p);boolean draft=p.status.equals(TichyPlan.DRAFT);
            long count=mods.stream().filter(m->sheet(m)!=null).count();
            if(view==-1){HBox stats=new HBox(8);for(String[] a:new String[][]{{count+"/"+mods.size(),"Contributions reçues"},{""+RevisionFlow.gaps(state,p).stream().filter(x->x.startsWith("Confirmer")).count(),"Preuves attendues"},{""+gaps.size(),"Points à traiter"},{p.status,"Version"}}){VBox b=card(a[1],text(a[0],"bureau-number"));HBox.setHgrow(b,Priority.ALWAYS);stats.getChildren().add(b);}main.getChildren().add(stats);}
            GridPane grid=new GridPane();grid.setHgap(13);for(int n:new int[]{65,35}){ColumnConstraints c=new ColumnConstraints();c.setPercentWidth(n);grid.getColumnConstraints().add(c);}grid.add(left,0,0);grid.add(right,1,0);main.getChildren().add(grid);
            Record pv=last(h,MINUTES,""),meet=last(h,MEETING,"");Record m=mods.stream()
                .filter(r->module.equals(ModuleCatalog.moduleForMeasure(r))).findFirst().orElse(mods.get(0));Record f=sheet(m);
            switch(view){
                case -1->{int next=!draft?9:count<mods.size()?1:pv==null?6:gaps.isEmpty()?9:8;
                    left.getChildren().add(card("À faire ensuite",text(gaps.isEmpty()?"La concertation est complète.":String.join("\n\n",gaps.stream().limit(4).toList()),"hint"),action("Reprendre la prochaine action",()->show(next))));
                    VBox progress=card("Progression de la révision");for(int i:new int[]{0,4,5,6,8,9,11}){int k=i;progress.getChildren().add(button(String.format("%02d  %s",k+1,headings[k]),()->show(k)));}progress.getChildren().add(button("Ouvrir le parcours",()->show(16)));right.getChildren().add(progress);}
                case 0->{revisionForm();right.getChildren().add(card("Données récupérées",text("Provenance · "+p.f("source"),"hint"),text("Version de départ · "+value(p.f("base")),"hint"),text("Chaque donnée reprise doit être reconfirmée par son service.","insight"),button("Historique de la fiche",()->show(14))));}
                case 3->{var table=new TableView<Record>();table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);table.setPrefHeight(345);
                    column(table,"Moyen",r->r.title);column(table,"Quantité",r->String.valueOf(r.capacity));column(table,"Disponibilité",r->r.status);column(table,"Confirmation",r->TichyInventory.verified(r)?"Vérifié":"Déclaré");
                    var stockRows=state.records.values().stream().filter(r->r.kind.equals("RESOURCE")&&r.location.equals(p.location)&&TichyPlan.scope(r).equals(p.f("inventoryScope"))).toList();
                    var pick=combo(List.of("Tous les moyens","À vérifier","Confirmés"),"Tous les moyens");var query=field("");query.setPromptText("Nom du moyen");Label info=text("Sélectionnez un moyen pour consulter son origine et son contrôle.","hint");
                    Runnable apply=()->table.getItems().setAll(stockRows.stream().filter(r->r.title.toLowerCase(Locale.ROOT).contains(query.getText().toLowerCase(Locale.ROOT))&&(pick.getValue().equals("Tous les moyens")||TichyInventory.verified(r)==pick.getValue().equals("Confirmés"))).toList());
                    query.textProperty().addListener(o->apply.run());pick.setOnAction(e->apply.run());apply.run();table.setPlaceholder(text("Aucun stock opérationnel pour ce périmètre. Les moyens déclarés figurent dans les contributions.","muted"));
                    table.getSelectionModel().selectedItemProperty().addListener((o,a,r)->{if(r!=null)info.setText(r.title+"\n"+r.id+" · "+r.owner+"\nVérification · "+value(r.f("verifiedBy"))+"\nDate · "+value(r.f("verifiedAt")));});
                    left.getChildren().add(card("Inventaire et confiance",table));right.getChildren().addAll(card("Filtres utiles",group("Disponibilités et contrôles",pick),query),card("Origine et vérification",info),button("Voir les moyens des contributions",()->show(4)));}
                case 1,2,13->{boolean teams=view==2,stock=false;
                    ComboBox<String> phase=combo(TichyPlan.PHASES,TichyPlan.PHASES.get(0));
                    TableView<Record> table=new TableView<>();table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);table.setPrefHeight(360);
                    column(table,"Module",r->Portal.service(ModuleCatalog.moduleForMeasure(r)).shortName());column(table,stock?"Moyens déclarés":"Responsable",r->{Record x=sheet(r);return x==null?"À confirmer":value(x.f(stock?"means":"lead"+(teams?phase.getSelectionModel().getSelectedIndex():0)));});
                    column(table,teams?"Suppléant":stock?"Source":"Réception",r->{Record x=sheet(r),q=last(h,RevisionFlow.ASK,ModuleCatalog.moduleForMeasure(r));return teams?(x==null?"À confirmer":value(x.f("deputy"+phase.getSelectionModel().getSelectedIndex()))):stock?(x==null?"Attendue":x.id):q==null?(x==null?"À solliciter":"Fiche reçue"):receipt(state,q,r);});
                    if(!stock&&!teams)column(table,"Avancement",r->sheet(r)==null?"En attente":"Répondu");table.getItems().setAll(mods);table.getSelectionModel().select(m);
                    left.getChildren().add(card(teams?"Équipes • phases • disponibilités":stock?"Inventaire et confiance":"Suivi des demandes envoyées",table));
                    if(teams){left.getChildren().add(0,group("Phase d’intervention",phase));phase.setOnAction(e->table.refresh());}
                    Runnable details=()->{Record sel=table.getSelectionModel().getSelectedItem();if(sel==null)return;Record x=sheet(sel);right.getChildren().clear();
                        if(!teams&&!stock&&draft){requestForm(sel);return;}
                        VBox c=card(teams?"Actions requises":stock?"Disponibilité du moyen":"Ma contribution",text(sel.title,"section-title"),text(x==null?"Fiche attendue":teams?phaseSummary(x):stock?value(x.f("inventory")):x.detail,"hint"));if(x!=null)c.getChildren().add(button("Voir la contribution",()->read(x)));right.getChildren().add(c);};details.run();table.getSelectionModel().selectedItemProperty().addListener((o,a,b)->details.run());}
                case 4->{renderEditorialEditor(p,m,f,mods);}
                case 5->{VBox c=card("Chaîne de dépendances");for(Record r:h)if(r.f("workType").equals(RevisionFlow.SUPPORT)){Record a=RevisionFlow.linked(h,RevisionFlow.ACCEPT,r.id,"");c.getChildren().add(text(Portal.service(r.f("module")).shortName()+" → "+Portal.service(r.f("provider")).shortName()+"\n"+r.detail+" · "+(a==null?"Accord attendu":a.f("result")),"hint"));}if(c.getChildren().size()==1)c.getChildren().add(text("Aucune demande d’appui dans cette révision.","muted"));left.getChildren().add(c);right.getChildren().add(card("Contradictions à résoudre",text(String.join("\n",RevisionFlow.gaps(state,p)),"hint")));if(draft)right.getChildren().add(action("Demander un appui",()->support(p,mods)));}
                case 6,7->{left.getChildren().add(card(view==6?"Points proposés automatiquement":"Point à traiter",output(agenda(state,p),8)));right.getChildren().add(card(view==6?"Ordre du jour validé":"Décision et action de suivi",text(view==6?(meet==null?"Convocation à préparer":meet.detail):(pv==null?"Procès-verbal à établir":pv.detail),"hint")));if(draft){if(view==6){TextArea items=area(agenda(state,p),5);DatePicker day=new DatePicker(LocalDate.now().plusDays(1));TextField hour=field("09:00");right.getChildren().add(card("Préparer la convocation",group("Points et participants",items),group("Date",day),group("Heure",hour),action("Valider et convoquer",()->{TichyPlan.check(day.getValue()!=null,"Indiquez la date.");LocalDateTime at=day.getValue().atTime(LocalTime.parse(hour.getText()));persist(PlanWorkshop.message(p,role,MEETING,"",ALL,items.getText()).put("date",at),null);})));}else right.getChildren().add(action("Consigner les décisions",()->minutes(p)));}if(pv!=null)right.getChildren().add(button("Lire le PV",()->read(pv)));}
                case 8->{VBox c=card("Preuves demandées");for(String module:RevisionFlow.ROUTE_PROOF_MODULES){Record v=pv==null?null:RevisionFlow.linked(h,RevisionFlow.PROOF,pv.id,module);c.getChildren().add(text(Portal.service(module).shortName()+"\n"+(v==null?"Aucun constat déposé":RevisionFlow.evidenceText(v)),"hint"));}left.getChildren().add(c);right.getChildren().add(card("Prêt à publier ?",text(gaps.isEmpty()?"Concertation complète":String.join("\n",gaps),"hint")));if(pv!=null&&!pv.f("routeB").isBlank()){right.getChildren().add(button("Voir le tronçon B",()->TerritoryAtlas.inspectRoad(window,role,state,pv.f("routeB"))));if(draft)right.getChildren().add(action("Arrêter le trajet et le repli",()->finalRoute(p,pv,h)));}}
                case 9->{renderDocumentReview(pv,draft);}
                case 10->{left.getChildren().add(card("Circuit d’approbation",text("1   APC   ·   "+value(p.f("apcref")),"section-title"),text("2   Daïra   ·   "+value(p.f("dairaref")),"section-title")));if(Set.of(TichyPlan.READY,TichyPlan.APC).contains(p.status))left.getChildren().add(action("Consigner le visa",this::visa));right.getChildren().add(card("Diffusion contrôlée",text(p.status,"insight")));if(p.status.equals(TichyPlan.APPROVED))right.getChildren().add(action("Diffuser la version",()->post(p,RevisionFlow.DISTRIBUTE,"","Version "+p.id+" à consulter.")));for(Record r:h)if(r.f("workType").equals(RevisionFlow.DISTRIBUTE))right.getChildren().add(text(r.id+" · "+Communications.missing(state,r).size()+" accusés attendus","hint"));}
                case 11->{left.getChildren().add(card("Exercice / scénario",text(p.f("edition")+" · "+p.status,"hint")));if(p.status.equals(TichyPlan.APPROVED))left.getChildren().add(action("Lancer l’exercice",()->exercise(p,mods,null)));right.getChildren().add(card("Retour d’expérience",text("Actions liées à cette version","hint")));for(Record r:h)if(r.f("workType").equals(RevisionFlow.RUN)){left.getChildren().add(text(r.detail,"hint"));right.getChildren().add(button("Consigner un écart · "+r.id,()->exercise(p,mods,r)));}else if(r.f("workType").equals(RevisionFlow.GAP))right.getChildren().add(text(r.detail,"hint"));}
                case 12->{TerritoryAtlas atlas=new TerritoryAtlas(window,role,state,client,changed,null);atlas.setPrefHeight(425);main.getChildren().remove(grid);main.getChildren().add(atlas);VBox obs=card("Observations liées à la version");for(Record x:h)if(!x.f("routeA").isBlank()||!x.f("routeB").isBlank())obs.getChildren().add(text(x.id+" · "+value(x.f("routeA"))+" → "+value(x.f("routeB")),"hint"));main.getChildren().add(obs);}
                case 14->{left.getChildren().add(card("Fiche de la donnée",text(p.f("source"),"hint"),text("Version d’origine · "+p.f("base"),"hint")));VBox log=card("Historique de la fiche");for(Record x:h)log.getChildren().add(text(x.f("workType")+" · "+x.owner+" · "+x.id,"hint"));right.getChildren().add(log);}
                case 16->{VBox prep=card("Préparation et rédaction"),suivi=card("Concertation et publication");for(int i=0;i<12;i++){int target=i;Button jump=button(String.format("%02d   %s",i+1,RevisionFlow.STEPS[i]),()->show(target));jump.setWrapText(true);(i<6?prep:suivi).getChildren().add(jump);}left.getChildren().add(prep);right.getChildren().add(suivi);}
                case 17->{renderEvaluationLab();}
                case 15->{left.getChildren().add(card("Centre d’actions",text(gaps.isEmpty()?"Aucun point de concertation ouvert":String.join("\n",gaps),"hint")));right.getChildren().add(card("Responsabilité",button("Voir les contributions",()->show(1)),button("Ouvrir la vérification",()->show(8))));}
            }
            FlowPane foot=row();if(view>=0&&view<12){foot.getChildren().add(button("Précédente",()->show(view-1)));if(view<11)foot.getChildren().add(button("Étape suivante",()->show(view+1)));}
            foot.getChildren().addAll(button("Mes demandes",()->show(13)),button("Historique",()->show(14)),button("Centre d’actions",()->show(15)));main.getChildren().add(foot);
        }
        private String ownerKey(){return client.session()==null?"local-fixture:"+activeModule():client.session().accountId();}
        private EditorialAiClient editorialClient(){if(editorialAi==null)editorialAi=new EditorialAiClient();return editorialAi;}
        private void renderEditorialEditor(Record plan,Record selectedMeasure,Record selectedSheet,List<Record> measures){
            String moduleId=ModuleCatalog.moduleForMeasure(selectedMeasure);if(moduleId==null)throw new IllegalArgumentException("Module ORSEC absent.");
            ComboBox<Record> select=modulesBox(measures);select.getItems().stream().filter(x->ModuleCatalog.moduleForMeasure(x).equals(moduleId)).findFirst().ifPresent(select::setValue);
            select.setOnAction(event->{Record chosen=select.getValue();if(chosen!=null){module=ModuleCatalog.moduleForMeasure(chosen);show(4);}});
            Record contribution=PlanWorkshop.last(h,PlanWorkshop.SHEET,moduleId);
            String[] questionLabels={"Déclenchement","Qui contacter","Équipe / suppléant","Rassemblement","Moyens / parcours","Dépendances","Compte rendu","Vérification"};
            String[] questionKeys={"trigger","call","team","assembly","means","alternative","destination","evidence"};
            ListView<String> questions=new ListView<>();questions.getItems().setAll(questionLabels);questions.setPrefWidth(155);questions.setPrefHeight(210);
            Label answer=text("","hint"),questionTitle=text("","section-title");
            Runnable selectQuestion=()->{int i=questions.getSelectionModel().getSelectedIndex();if(i>=0){questionTitle.setText(questionLabels[i]);answer.setText(contribution==null?"Aucune réponse transmise pour cette rubrique.":value(contribution.f(questionKeys[i])));}};
            questions.getSelectionModel().selectedIndexProperty().addListener(observable->selectQuestion.run());questions.getSelectionModel().selectFirst();
            left.getChildren().add(card("Contexte · "+Portal.service(moduleId).shortName(),group("Mesure ORSEC",select),
                new HBox(8,questions,card("Contribution réelle du service",questionTitle,answer))));

            Map<String,String> committed=new LinkedHashMap<>();for(EditorialPlanContext.Section section:EditorialPlanContext.SECTIONS)
                committed.put(section.id(),EditorialPlanContext.content(plan,section.id(),moduleId));
            Map<String,String> buffer=new LinkedHashMap<>(committed);
            String planId=plan.id,accountKey=ownerKey();EditorialDraftStore draftStore=new EditorialDraftStore(AppPaths.data().resolve("editorial-drafts"));
            EditorialDraftStore.Draft recovered=null;String recoveryError="";
            try{recovered=draftStore.load(accountKey,planId,moduleId).orElse(null);}
            catch(IOException error){recoveryError=Objects.toString(error.getMessage(),"Lecture impossible.");}
            if(recovered!=null){
                Map<String,String> recoveredContents=EditorialPlanContext.draftContents(recovered.content(),committed);
                if(recoveredContents.equals(committed)){
                    try{draftStore.clear(accountKey,planId,moduleId);recovered=null;}
                    catch(IOException error){recoveryError="Brouillon identique au plan, mais impossible à nettoyer.";recovered=null;}
                }else buffer=recoveredContents;
            }
            int draftBaseVersion=recovered==null?plan.version:recovered.baseVersion();
            String currentSection=EditorialPlanContext.SECTIONS.get(0).id();
            if(!pendingEditorialModule.isBlank()&&pendingEditorialModule.equals(moduleId)&&!pendingEditorialSection.isBlank()){
                currentSection=EditorialPlanContext.section(pendingEditorialSection).id();Map<String,String> candidate=new LinkedHashMap<>(buffer);
                candidate.put(currentSection,pendingEditorialText);
                if(EditorialPlanContext.withinPlanFieldLimits(candidate))buffer.put(currentSection,pendingEditorialText);
                else aiNotice="La correction proposée dépasse la limite du champ de plan; réduisez le texte avant de l’insérer.";
                pendingEditorialModule="";pendingEditorialSection="";pendingEditorialText="";
            }
            boolean insertedProposal=!buffer.equals(committed);
            String initialStatus=recoveryError.isBlank()
                ?"Les brouillons sont conservés en local jusqu’à l’enregistrement explicite dans le plan."
                :"Brouillon local non récupéré · "+recoveryError;
            String statusStyle=recoveryError.isBlank()?"hint":"warning";
            if(recovered!=null){
                String when=java.time.Instant.ofEpochMilli(recovered.savedAtEpochMillis()).atZone(java.time.ZoneId.systemDefault())
                    .format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss"));
                initialStatus=recovered.baseVersion()==plan.version
                    ?"Brouillon local récupéré · v"+recovered.baseVersion()+" · "+when+" · non intégré au plan."
                    :"Brouillon local récupéré depuis v"+recovered.baseVersion()+" · plan courant v"+plan.version+". Comparez avant réapplication.";
                statusStyle=recovered.baseVersion()==plan.version?"hint":"warning";
            }else if(editorialNoticeKey.equals(planId+"/"+moduleId))
                initialStatus=editorialNotice+" File locale · "+client.queued()+" opération(s) en attente. Le serveur n’a pas confirmé la réception.";
            if(insertedProposal){initialStatus="Proposition ou brouillon local dans l’éditeur · non intégré au plan. Enregistrez explicitement après relecture.";statusStyle="warning";}
            if(!EditorialPlanContext.withinPlanFieldLimits(buffer)){
                initialStatus+=" Limite de taille du champ de plan dépassée; réduisez ce brouillon avant l’enregistrement.";statusStyle="warning";
            }
            Label editorialStatus=text(initialStatus,statusStyle);
            ListView<EditorialPlanContext.Section> sectionList=new ListView<>();sectionList.getItems().setAll(EditorialPlanContext.SECTIONS);
            sectionList.setPrefWidth(215);sectionList.setPrefHeight(340);sectionList.setAccessibleText("Sections éditoriales structurées du module");
            final String[] activeSection={currentSection};final boolean[] loading={true},localDirty={false};
            TextArea editor=area(buffer.getOrDefault(currentSection,""),12);editor.setMinHeight(320);editor.setWrapText(true);
            editor.setAccessibleText("Texte de la section "+EditorialPlanContext.section(currentSection).label()+" · "+Portal.service(moduleId).shortName());
            editor.setTooltip(new Tooltip("Brouillon local jusqu’à l’enregistrement explicite. Limites compatibles avec les champs existants du plan : "+EditorialPlanContext.MAX_OVERVIEW_CHARS
                +" caractères pour la présentation; "+EditorialPlanContext.MAX_STRUCTURED_BUNDLE_CHARS+" caractères JSON combinés pour les autres sections du module."));
            editor.setTextFormatter(new TextFormatter<String>(change->{Map<String,String> candidate=new LinkedHashMap<>(buffer);candidate.put(activeSection[0],change.getControlNewText());
                return EditorialPlanContext.canEditWithinPlanFieldLimits(buffer,candidate)?change:null;}));
            sectionList.setCellFactory(list->new ListCell<>(){
                @Override protected void updateItem(EditorialPlanContext.Section section,boolean empty){
                    super.updateItem(section,empty);setWrapText(true);
                    if(empty||section==null){setText(null);return;}
                    String data=buffer.getOrDefault(section.id(),"");setText((data.isBlank()?"○ ":"● ")+section.label());
                }
            });
            ProgressBar sectionProgress=new ProgressBar();sectionProgress.setMaxWidth(Double.MAX_VALUE);
            Label sectionProgressLabel=text("","hint");
            Runnable refreshSectionProgress=()->{
                sectionList.refresh();long done=buffer.values().stream().filter(value->!value.isBlank()).count();
                long all=EditorialPlanContext.SECTIONS.size();
                sectionProgress.setProgress((double)done/all);sectionProgressLabel.setText(done+" / "+all+" sections renseignées pour ce module · contenu éditorial, hors visa administratif.");
            };
            Runnable updateLocalDraft=()->{
                if(!localDirty[0])return;
                try{
                    String serialized=EditorialPlanContext.draftJson(buffer),committedSerialized=EditorialPlanContext.draftJson(committed);
                    if(serialized.equals(committedSerialized))draftStore.clear(accountKey,planId,moduleId);
                    else draftStore.save(accountKey,planId,moduleId,draftBaseVersion,serialized);
                    localDirty[0]=false;
                    editorialStatus.setText(draftBaseVersion==plan.version
                        ?"Brouillon local enregistré · non intégré au plan et non synchronisé."
                        :"Brouillon local enregistré depuis v"+draftBaseVersion+" · version courante v"+plan.version+"; comparaison requise.");
                    editorialStatus.getStyleClass().setAll(draftBaseVersion==plan.version?"hint":"warning");
                }catch(IOException|RuntimeException error){
                    editorialStatus.setText("Échec de la sauvegarde locale · "+Objects.toString(error.getMessage(),"erreur inconnue")+". Le texte reste dans l’éditeur.");
                    editorialStatus.getStyleClass().setAll("warning");
                }
            };
            javafx.animation.PauseTransition autosave=new javafx.animation.PauseTransition(javafx.util.Duration.millis(700));
            autosave.setOnFinished(event->updateLocalDraft.run());
            editor.textProperty().addListener((observable,oldValue,newValue)->{
                if(loading[0])return;buffer.put(activeSection[0],newValue);localDirty[0]=true;
                editorialStatus.setText("Modifications locales en attente de sauvegarde…");editorialStatus.getStyleClass().setAll("warning");
                autosave.playFromStart();refreshSectionProgress.run();
            });
            sectionList.getSelectionModel().selectedItemProperty().addListener((observable,oldValue,chosen)->{
                if(chosen==null||chosen.id().equals(activeSection[0]))return;
                if(!loading[0])buffer.put(activeSection[0],editor.getText());activeSection[0]=chosen.id();loading[0]=true;
                editor.setText(buffer.getOrDefault(chosen.id(),""));editor.setAccessibleText("Texte de la section "+chosen.label()+" · "+Portal.service(moduleId).shortName());loading[0]=false;
            });
            loading[0]=true;sectionList.getSelectionModel().select(EditorialPlanContext.section(currentSection));
            editor.setText(buffer.getOrDefault(currentSection,""));loading[0]=false;refreshSectionProgress.run();
            editorCheckpoint=()->{
                if(!loading[0])buffer.put(activeSection[0],editor.getText());
                if(!localDirty[0])return true;autosave.stop();updateLocalDraft.run();return !localDirty[0];
            };
            if(insertedProposal&&plan.status.equals(TichyPlan.DRAFT)){
                localDirty[0]=true;updateLocalDraft.run();
            }
            if(!plan.status.equals(TichyPlan.DRAFT))editor.setEditable(false);

            TextArea proposalView=output("",6);proposalView.setPrefRowCount(6);proposalView.setWrapText(true);proposalView.setMinHeight(145);
            Label proposalEvidence=text("La proposition n’est pas vérifiée. Références locales non confirmées comme pièces officielles.","warning");
            Button insertProposal=button("Insérer la proposition dans l’éditeur",()->{
                if(!plan.status.equals(TichyPlan.DRAFT))return;
                Map<String,String> candidate=new LinkedHashMap<>(buffer);candidate.put(activeSection[0],proposalView.getText());
                if(!EditorialPlanContext.withinPlanFieldLimits(candidate)){
                    TichyUi.message(window,"Limite du champ de plan","Réduisez le texte ou la proposition avant de l’insérer dans cette section.");return;
                }
                sectionList.getSelectionModel().select(EditorialPlanContext.section(activeSection[0]));
                editor.setText(proposalView.getText());editor.requestFocus();
                editorialStatus.setText("Proposition IA insérée comme brouillon local · relisez, corrigez et enregistrez explicitement.");
                editorialStatus.getStyleClass().setAll("warning");
            });insertProposal.setDisable(true);
            TextArea aiRequest=area("Clarifier la formulation sans ajouter de fait; signaler explicitement les informations manquantes.",2);
            Button[] requestButton={null};requestButton[0]=action("Demander une proposition au modèle local",()->{
                if(!plan.status.equals(TichyPlan.DRAFT)||!checkpointEditor())return;
                String targetSection=activeSection[0],targetRef="module."+moduleId+".editorial."+targetSection;
                JsonObject snapshot=EditorialPlanContext.snapshot(state,plan);
                for(EditorialPlanContext.Section section:EditorialPlanContext.SECTIONS)
                    EditorialPlanContext.setSnapshotEditorialContent(snapshot,moduleId,section.id(),buffer.getOrDefault(section.id(),""));
                String contextDigest=EditorialPlanContext.digest(snapshot);long revisionAtRequest=state.revision;
                requestButton[0].setDisable(true);insertProposal.setDisable(true);proposalEvidence.setText("Analyse locale en cours · aucune donnée envoyée au RAG documentaire.");proposalView.clear();
                try{
                    editorialClient().suggest(snapshot,targetRef,aiRequest.getText()).whenComplete((proposal,error)->javafx.application.Platform.runLater(()->{
                        requestButton[0].setDisable(false);
                        if(error!=null){proposalEvidence.setText("Assistance indisponible · "+cause(error)+". Aucun texte de remplacement n’a été créé.");return;}
                        if(view!=4||!planId.equals(p.id)||!moduleId.equals(module)){aiNotice="Une proposition IA est arrivée après un changement de section; rouvrez la demande avec le même plan et module.";return;}
                        proposalView.setText(proposal.text());
                        State newest=client.getState();Record latest=newest.get(planId);
                        boolean stale=latest==null||latest.version!=plan.version||newest.revision!=revisionAtRequest;
                        String evidence=proposal.evidence().isEmpty()?"Aucune preuve référencée par le modèle.":proposal.evidence().stream()
                            .map(item->item.label+" · "+item.excerpt).collect(java.util.stream.Collectors.joining("\n"));
                        String missing=proposal.missingInformation().isEmpty()?"":"\nÀ confirmer · "+String.join("; ",proposal.missingInformation());
                        proposalEvidence.setText("Proposition non vérifiée · "+proposal.model()+" · "+(stale?"contexte potentiellement ancien; relancez avant insertion":"contexte local courant")
                            +"\nIncertitude · "+proposal.uncertainty()+"\nDonnées référencées · "+evidence+missing
                            +"\nEmpreinte du contexte · "+contextDigest.substring(0,12)+" · non approuvé, non intégré.");
                        insertProposal.setDisable(stale||!plan.status.equals(TichyPlan.DRAFT));
                    }));
                }catch(RuntimeException error){requestButton[0].setDisable(false);proposalEvidence.setText("Configuration locale indisponible · "+cause(error));}
            });
            Button requestAi=requestButton[0];requestAi.setDisable(!plan.status.equals(TichyPlan.DRAFT));
            HBox writing=new HBox(10,sectionList,editor);HBox.setHgrow(editor,Priority.ALWAYS);
            VBox authoring=card(plan.status.equals(TichyPlan.DRAFT)?"Rédaction structurée · brouillon":"Rédaction structurée · lecture seule",
                text("Les propositions et brouillons locaux ne modifient pas la version officielle avant l’action Enregistrer.","insight"),
                writing,sectionProgress,sectionProgressLabel,editorialStatus);
            if(plan.status.equals(TichyPlan.DRAFT))authoring.getChildren().add(action("Enregistrer la rédaction dans la version de travail",()->{
                if(!checkpointEditor())return;
                if(!EditorialPlanContext.withinPlanFieldLimits(buffer)){
                    TichyUi.message(window,"Limite du champ de plan","Réduisez la présentation ou les sections structurées avant l’enregistrement. Le brouillon de récupération local est conservé.");return;
                }
                if(draftBaseVersion!=plan.version&&!confirmStaleDraft(draftBaseVersion,plan.version))return;
                try{
                    Record updated=plan.copy();EditorialPlanContext.putContents(updated,moduleId,buffer);
                    if(updated.fields.size()>100){
                        TichyUi.message(window,"Limite du dossier","Le dossier utilise déjà trop de champs pour cette sauvegarde. Le brouillon local est conservé; aucune écriture au plan n’a été envoyée.");return;
                    }
                    persist(updated,plan);
                    try{draftStore.clear(accountKey,planId,moduleId);editorialNotice="Texte éditorial enregistré dans la version locale.";}
                    catch(IOException error){editorialNotice="Texte enregistré dans le plan local; brouillon de récupération conservé · "+error.getMessage();}
                    editorialNoticeKey=planId+"/"+moduleId;drawn="";render();
                }catch(RuntimeException error){TichyUi.message(window,"Enregistrement éditorial",cause(error)+"\nLe brouillon local reste disponible. Vérifiez le plan et la file de synchronisation avant de réessayer.");}
            }));
            if(recovered!=null&&recovered.baseVersion()!=plan.version)
                authoring.getChildren().add(card("Version actuellement enregistrée · comparez avant remplacement",output(formatEditorial(committed),6)));
            left.getChildren().add(authoring);
            if(plan.status.equals(TichyPlan.DRAFT))left.getChildren().add(card("Aide rédactionnelle IA · modèle local",group("Demande",aiRequest),requestAi,proposalView,proposalEvidence,insertProposal));
            else left.getChildren().add(card("Version figée",text("Créez une nouvelle révision pour poursuivre. Les propositions IA restent désactivées pour cette version.","hint")));

            VBox phases=card("Responsabilités et procédures déclarées · "+selectedMeasure.title);
            Record data=contribution==null?selectedMeasure:contribution;
            for(int i=0;i<TichyPlan.PHASES.size();i++){
                String phase=TichyPlan.PHASES.get(i);
                phases.getChildren().add(text(phase+"\nTitulaire · "+value(data.f("lead"+i))+"\nSuppléant · "+value(data.f("deputy"+i))
                    +"\nContact · "+value(data.f("contact"+i))+"\nProcédure · "+value(data.f("procedure"+i))+"\nMoyens déclarés · "+value(data.f("needs"+i)),"hint"));
            }
            right.getChildren().add(phases);
            right.getChildren().add(card("Moyens et contribution du service",
                text("Moyens retenus · "+value(contribution==null?selectedMeasure.f("means"):contribution.f("means")),"hint"),
                text("Inventaire déclaré · "+value(contribution==null?selectedMeasure.f("inventory"):contribution.f("inventory")),"hint"),
                text("État de vérification · "+(contribution==null?"Aucune contribution reçue":contribution.f("checkDate").isBlank()?"Déclaré, à confirmer":"Date déclarée · "+contribution.f("checkDate")),"hint")));
            LinkedHashSet<String> sourceRefs=new LinkedHashSet<>();for(String source:List.of(plan.f("source"),selectedMeasure.f("source"),contribution==null?"":contribution.f("source")))if(!source.isBlank())sourceRefs.add(source);
            VBox sourceCard=card("Sources et preuves consultables",text("Références déclarées · le contenu des documents n’est pas indexé dans ce panneau.","muted"));
            if(sourceRefs.isEmpty())sourceCard.getChildren().add(text("Aucune référence déclarée pour cet élément.","warning"));
            for(String source:sourceRefs)sourceCard.getChildren().add(button("Insérer la référence · "+source,()->{
                String current=editor.getText(),next=current+(current.isBlank()?"":"\n\n")+"Source déclarée : "+source;
                Map<String,String> candidate=new LinkedHashMap<>(buffer);candidate.put(activeSection[0],next);
                if(!EditorialPlanContext.withinPlanFieldLimits(candidate))TichyUi.message(window,"Limite du champ de plan","La référence ne peut pas être insérée sans dépasser la limite de cette section.");
                else editor.setText(next);
            }));
            Path localSource=declaredSource(plan.f("source"));
            if(localSource!=null)sourceCard.getChildren().add(button("Consulter le document source · "+localSource.getFileName(),()->openSource(localSource)));
            else sourceCard.getChildren().add(text("Le document original n’est pas présent dans les emplacements locaux connus; seule sa référence déclarée est affichée.","muted"));
            if(contribution!=null)sourceCard.getChildren().add(button("Consulter la fiche transmise · "+contribution.id,()->read(contribution)));
            right.getChildren().add(sourceCard);
            right.getChildren().add(card("Questionnaire du module",button("Voir l’aperçu de la version",()->show(9)),
                text("Révision · v"+plan.version+" · "+plan.status+"\nModule · "+ModuleCatalog.label(moduleId)+"\nSource de contribution · "+(contribution==null?"aucune fiche reçue":contribution.id),"hint")));
            if(!aiNotice.isBlank()){right.getChildren().add(card("Suite à la revue",text(aiNotice,"warning")));aiNotice="";}
        }

        private Path declaredSource(String reference){
            return EditorialPlanContext.localDeclaredSource(reference,Path.of(System.getProperty("user.dir","")));
        }
        private void openSource(Path source){
            try{
                if(!EditorialPlanContext.isSafeRegularFile(source))throw new IOException("La source locale n’est plus disponible ou son chemin n’est pas sûr.");
                if(!java.awt.Desktop.isDesktopSupported())throw new IOException("Aucune application de bureau ne peut ouvrir le document sur ce poste.");
                java.awt.Desktop.getDesktop().open(source.toFile());
            }catch(IOException|UnsupportedOperationException|SecurityException error){TichyUi.message(window,"Document source",Objects.toString(error.getMessage(),"Ouverture impossible."));}
        }
        private String formatEditorial(Map<String,String> contents){
            StringBuilder out=new StringBuilder();for(EditorialPlanContext.Section section:EditorialPlanContext.SECTIONS){
                String value=contents.getOrDefault(section.id(),"");if(!value.isBlank())out.append(section.label()).append("\n").append(value).append("\n\n");
            }return out.length()==0?"Aucun texte éditorial enregistré.":out.toString().strip();
        }
        private String cause(Throwable error){
            Throwable current=error;while((current instanceof java.util.concurrent.CompletionException||current instanceof java.util.concurrent.ExecutionException)&&current.getCause()!=null)current=current.getCause();
            return Objects.toString(current.getMessage(),current.getClass().getSimpleName());
        }

        private void renderDocumentReview(Record selectedMinutes,boolean draft){
            JsonObject snapshot=EditorialPlanContext.snapshot(state,p);var review=TichyPlanReview.inspect(state,p);
            ListView<String> toc=new ListView<>();toc.getItems().add("Généralités · "+p.f("edition"));
            for(Record measure:mods)toc.getItems().add(measure.f("code")+" · "+measure.title);
            toc.getItems().add("Décisions et preuves");toc.setPrefWidth(230);toc.setPrefHeight(440);
            TextArea preview=output("",16);preview.setWrapText(true);HBox.setHgrow(preview,Priority.ALWAYS);
            Runnable updatePreview=()->{
                int index=toc.getSelectionModel().getSelectedIndex();
                if(index<=0){StringBuilder text=new StringBuilder(p.title+"\n\n").append(p.detail).append("\n\nSource · ").append(p.f("source"));
                    for(String key:List.of("pcf","pco","logistics","procedure0","procedure1","procedure2"))text.append("\n\n").append(key).append(" · ").append(p.f(key));preview.setText(text.toString());}
                else if(index<=mods.size())preview.setText(previewModule(mods.get(index-1)));
                else preview.setText(selectedMinutes==null?"Aucune décision ou preuve transmise pour cette version.":RevisionFlow.evidenceText(selectedMinutes));
            };
            toc.getSelectionModel().selectedIndexProperty().addListener((observable,oldValue,newValue)->updatePreview.run());toc.getSelectionModel().selectFirst();
            left.getChildren().add(card("Aperçu du dossier · contenu de la version",text("Plan "+p.id+" · v"+p.version+" · état "+p.status,"insight"),new HBox(10,toc,preview),
                button("Ouvrir la rédaction du module sélectionné",()->{
                    int index=toc.getSelectionModel().getSelectedIndex();if(index>0&&index<=mods.size()){
                        module=ModuleCatalog.moduleForMeasure(mods.get(index-1));show(4);
                    }
                })));
            right.getChildren().add(findingCard(review));
            right.getChildren().add(objectiveRuleCard(snapshot));
            right.getChildren().add(aiAnalysisCard(snapshot));
            right.getChildren().add(card("Aide documentaire et limites",text("Les sources affichées sont des références déclarées dans le plan et les contributions. Leur texte n’est pas chargé par le moteur éditorial; aucune source documentaire RAG n’est consultée pour analyser ou rédiger ce plan.","hint"),
                text("L’analyse IA est locale, non vérifiée et non administrative. Une décision humaine explicite reste nécessaire avant toute modification du plan.","warning"),
                button("Ouvrir le laboratoire d’évaluation isolé",()->show(17))));
            if(draft){
                right.getChildren().add(action("Exporter le Word de travail · brouillon non approuvé",this::exportWord));
                right.getChildren().add(button("Intégrer les contributions reçues",()->persist(p.copy().put("compiled",signature(state,p)),p)));
                Button ready=action("Préparer pour visa APC",()->{Record r=p.copy();r.status=TichyPlan.READY;persist(r.put("reviewDigest",review.digest()),p);});
                ready.setDisable(!review.findings().isEmpty());
                right.getChildren().add(card("Préparation administrative",text("La disponibilité du contrôle IA n’équivaut pas à un visa. Les règles déterministes de préparation restent la condition enregistrée pour soumettre la version.","hint"),ready));
            }else right.getChildren().add(action("Exporter le Word du dossier contrôlé",this::exportWord));
        }

        private String previewModule(Record measure){
            String moduleId=ModuleCatalog.moduleForMeasure(measure);Record contribution=PlanWorkshop.last(h,PlanWorkshop.SHEET,moduleId);
            StringBuilder out=new StringBuilder(measure.title).append("\n").append(measure.status).append("\n\n").append(measure.detail)
                .append("\n\nOrganisme déclaré · ").append(value(measure.f("organisation"))).append("\nSource · ").append(value(measure.f("source")));
            for(EditorialPlanContext.Section section:EditorialPlanContext.SECTIONS){String text=EditorialPlanContext.content(p,section.id(),moduleId);
                if(!text.isBlank())out.append("\n\n").append(section.label()).append("\n").append(text);}
            Record data=contribution==null?measure:contribution;
            for(int i=0;i<TichyPlan.PHASES.size();i++)out.append("\n\n").append(TichyPlan.PHASES.get(i)).append("\nTitulaire · ").append(value(data.f("lead"+i))
                ).append("\nSuppléant · ").append(value(data.f("deputy"+i))).append("\nContact · ").append(value(data.f("contact"+i))
                ).append("\nProcédure · ").append(value(data.f("procedure"+i))).append("\nMoyens · ").append(value(data.f("needs"+i)));
            if(contribution!=null)out.append("\n\nContribution ").append(contribution.id).append("\n").append(contribution.detail)
                .append("\nMoyens déclarés · ").append(value(contribution.f("means"))).append("\nInventaire · ").append(value(contribution.f("inventory")));
            return out.toString();
        }

        private VBox objectiveRuleCard(JsonObject snapshot){
            List<EditorialWorkspaceStore.Finding> rules=EditorialRuleChecks.inspect(snapshot);
            ListView<EditorialWorkspaceStore.Finding> list=new ListView<>();list.getItems().setAll(rules);list.setPrefHeight(Math.min(250,Math.max(90,rules.size()*60)));
            list.setPlaceholder(text("Aucun marqueur de texte ou doublon littéral repéré par ces contrôles complémentaires.","muted"));
            list.setCellFactory(view->new ListCell<>(){
                @Override protected void updateItem(EditorialWorkspaceStore.Finding finding,boolean empty){super.updateItem(finding,empty);setWrapText(true);
                    setText(empty||finding==null?null:"RÈGLE · "+finding.severity.toUpperCase(Locale.ROOT)+"\n"+finding.locationLabel+"\n"+finding.issue);}
            });
            Label detail=text("Contrôles locaux reproductibles · aucune interprétation juridique ni règle inventée.","hint");
            list.getSelectionModel().selectedItemProperty().addListener((observable,oldValue,finding)->{
                if(finding==null)return;String evidence=finding.evidence.stream().map(item->item.label+" · "+item.excerpt).collect(java.util.stream.Collectors.joining("\n"));
                detail.setText(finding.issue+"\nSuggestion de vérification · "+finding.suggestion+"\n"+finding.uncertainty+"\nDonnées comparées · "+evidence);
            });
            Button open=button("Ouvrir l’emplacement",()->openEditorialFinding(list.getSelectionModel().getSelectedItem(),false));
            open.disableProperty().bind(list.getSelectionModel().selectedItemProperty().isNull());
            return card("Contrôles objectifs complémentaires · "+rules.size()+" constat(s)",list,detail,open);
        }

        private VBox aiAnalysisCard(JsonObject snapshot){
            List<EditorialWorkspaceStore.Analysis> analyses;String storageError="";
            try{analyses=editorialStore.analyses(ownerKey(),p.id);}catch(IOException error){analyses=List.of();storageError=error.getMessage();}
            EditorialWorkspaceStore.Analysis analysis=analyses.stream().max(Comparator.comparingLong(a->a.analyzedAtEpochMillis)).orElse(null);
            String digest=EditorialPlanContext.digest(snapshot);boolean current=analysis!=null&&analysis.snapshotDigest.equals(digest)&&!analysis.status.equals("stale_snapshot");
            String overview=storageError.isBlank()?analysis==null?"Aucune analyse IA enregistrée pour cette version.":
                "Analyse locale · "+analysis.model+" · "+java.time.Instant.ofEpochMilli(analysis.analyzedAtEpochMillis)
                    +" · "+(current?"empreinte du contenu courant":"analyse d’un contenu antérieur; relancez après modification")
                    +" · "+analysis.findings.size()+" constat(s) · résultats non vérifiés, non administratifs.\nRésumé · "+analysis.summary:"Historique local indisponible · "+storageError;
            Button[] analyzeButton={null};
            Button analyze=action("Analyser le plan entier avec le modèle local",()->requestWholePlanAnalysis(analyzeButton[0],snapshot));
            analyzeButton[0]=analyze;
            analyze.setDisable(!storageError.isBlank());
            VBox card=card("Analyse sémantique IA · tout le plan et ses modules",text(overview,storageError.isBlank()?"hint":"warning"),analyze);
            if(analysis==null||analysis.findings.isEmpty()){
                if(analysis!=null)card.getChildren().add(text("Aucun constat retourné par le modèle pour cette empreinte. Cela ne prouve pas l’absence d’erreur.","warning"));
                if(!aiNotice.isBlank()){card.getChildren().add(text(aiNotice,"warning"));aiNotice="";}
                return card;
            }
            ListView<EditorialWorkspaceStore.Finding> findings=new ListView<>();findings.getItems().setAll(analysis.findings);findings.setPrefHeight(Math.min(330,Math.max(150,analysis.findings.size()*66)));
            findings.setCellFactory(view->new ListCell<>(){
                @Override protected void updateItem(EditorialWorkspaceStore.Finding finding,boolean empty){super.updateItem(finding,empty);setWrapText(true);
                    setText(empty||finding==null?null:"IA · "+finding.severity.toUpperCase(Locale.ROOT)+" · "+finding.reviewState+"\n"+finding.locationLabel+"\n"+finding.issue);}
            });
            Label detail=text("Sélectionnez un constat pour voir les éléments de preuve et l’incertitude.","hint");
            findings.getSelectionModel().selectedItemProperty().addListener((observable,oldValue,finding)->{
                if(finding==null){detail.setText("Sélectionnez un constat pour voir les éléments de preuve et l’incertitude.");return;}
                String evidence=finding.evidence.isEmpty()?"Aucune donnée référencée.":finding.evidence.stream()
                    .map(item->item.label+" · "+item.excerpt+" ["+item.ref+"]").collect(java.util.stream.Collectors.joining("\n"));
                detail.setText("Catégorie · "+finding.category+"\nGravité proposée · "+finding.severity+"\nEmplacement exact · "+finding.locationLabel
                    +"\nConstat · "+finding.issue+"\nCorrection proposée · "+finding.suggestion+"\nPreuves du plan · "+evidence
                    +"\nConfiance auto-déclarée par le modèle · "+String.format(Locale.ROOT,"%.0f%%",finding.confidence*100)
                    +" (non calibrée)\nIncertitude · "+finding.uncertainty+"\nÉtat de revue · "+finding.reviewState
                    +(finding.reviewerNote.isBlank()?"":"\nNote humaine · "+finding.reviewerNote));
            });
            Button accept=button("Accepter le constat (revue humaine)",()->updateFindingReview(analysis,findings.getSelectionModel().getSelectedItem(),"ACCEPTED"));
            Button reject=button("Rejeter le constat",()->updateFindingReview(analysis,findings.getSelectionModel().getSelectedItem(),"REJECTED"));
            Button resolve=button("Marquer comme traité",()->updateFindingReview(analysis,findings.getSelectionModel().getSelectedItem(),"RESOLVED"));
            Button edit=button("Modifier la correction proposée",()->editFindingSuggestion(analysis,findings.getSelectionModel().getSelectedItem()));
            Button open=button("Ouvrir l’emplacement du plan",()->openEditorialFinding(findings.getSelectionModel().getSelectedItem(),false));
            Button insert=button("Insérer la correction comme brouillon",()->openEditorialFinding(findings.getSelectionModel().getSelectedItem(),true));
            java.util.function.Consumer<EditorialWorkspaceStore.Finding> enable=finding->{boolean selected=finding!=null;accept.setDisable(!selected);reject.setDisable(!selected);resolve.setDisable(!selected);edit.setDisable(!selected);
                open.setDisable(!selected);insert.setDisable(!selected||!current||!p.status.equals(TichyPlan.DRAFT)||!finding.editableLocation);};
            enable.accept(null);findings.getSelectionModel().selectedItemProperty().addListener((observable,oldValue,finding)->enable.accept(finding));
            if(!current)card.getChildren().add(text("Constats liés à une empreinte antérieure. Vous pouvez les consulter et annoter leur revue, mais ne les insérez pas dans le contenu courant avant une nouvelle analyse.","warning"));
            card.getChildren().addAll(findings,detail,new FlowPane(8,8,accept,reject,resolve,edit,open,insert));
            if(!aiNotice.isBlank()){card.getChildren().add(text(aiNotice,"warning"));aiNotice="";}
            return card;
        }

        private void requestWholePlanAnalysis(Button button,JsonObject snapshot){
            if(button==null||p==null)return;String planId=p.id;int version=p.version;String digest=EditorialPlanContext.digest(snapshot);
            long revisionAtRequest=state.revision;button.setDisable(true);aiNotice="Analyse du plan entier en cours · les résultats ne modifient aucune donnée du plan.";
            try{editorialClient().analyze(snapshot,version).whenComplete((analysis,error)->javafx.application.Platform.runLater(()->{
                button.setDisable(false);
                if(error!=null){aiNotice="Analyse IA indisponible · "+cause(error)+". Aucun constat simulé ou de remplacement n’a été enregistré.";}
                else{
                    State latest=client.getState();Record latestPlan=latest.get(planId);
                    boolean stale=latestPlan==null||latestPlan.version!=version||latest.revision!=revisionAtRequest;
                    if(stale)analysis.status="stale_snapshot";
                    try{editorialStore.saveAnalysis(ownerKey(),planId,analysis);activeAnalysisId=analysis.id;
                        aiNotice=stale?"Analyse sauvegardée comme historique, mais le plan a changé pendant l’inférence. Relancez l’analyse sur l’empreinte courante.":
                            "Analyse locale enregistrée · "+analysis.findings.size()+" constat(s) · chaque constat reste à examiner.";
                    }catch(IOException saveError){aiNotice="Analyse terminée mais non sauvegardée localement · "+saveError.getMessage();}
                }
                if(view==9&&p!=null&&p.id.equals(planId)){drawn="";render();}
            }));}catch(RuntimeException error){button.setDisable(false);aiNotice="Configuration du modèle local indisponible · "+cause(error);drawn="";render();}
        }

        private void updateFindingReview(EditorialWorkspaceStore.Analysis analysis,EditorialWorkspaceStore.Finding finding,String state){
            if(analysis==null||finding==null)return;
            try{editorialStore.updateFinding(ownerKey(),p.id,analysis.id,finding.id,null,finding.reviewerNote,state);
                aiNotice=switch(state){case "ACCEPTED"->"Constat accepté comme élément de revue · aucun contenu du plan n’a été modifié.";
                    case "REJECTED"->"Constat rejeté et conservé dans l’historique local.";default->"Constat marqué comme traité · conservez la preuve de résolution si nécessaire.";};
                drawn="";render();
            }catch(IOException error){TichyUi.message(window,"Revue IA",error.getMessage());}
        }
        private void editFindingSuggestion(EditorialWorkspaceStore.Analysis analysis,EditorialWorkspaceStore.Finding finding){
            if(analysis==null||finding==null)return;TextArea correction=area(finding.suggestion,5);TextArea note=area(finding.reviewerNote,3);
            new Form(window,"Modifier une proposition · "+finding.locationLabel,group("Correction révisée par l’humain",correction),group("Note de revue",note))
                .show("Enregistrer la revue locale",()->{
                    try{editorialStore.updateFinding(ownerKey(),p.id,analysis.id,finding.id,correction.getText(),note.getText(),"EDITED");
                        aiNotice="Correction éditée par un humain et conservée séparément du plan officiel.";drawn="";render();}
                    catch(IOException error){TichyUi.message(window,"Revue IA",error.getMessage());}
                });
        }
        private void openEditorialFinding(EditorialWorkspaceStore.Finding finding,boolean insert){
            if(finding==null)return;
            if(finding.moduleId!=null&&!finding.moduleId.isBlank()&&ModuleCatalog.isModule(finding.moduleId)){
                module=finding.moduleId;
                if(insert&&!finding.editableLocation){
                    aiNotice="Cette cible est une donnée de responsabilité/contribution détenue par le module. La rédaction SG ne la modifie pas; ouvrez la fiche du service et demandez une confirmation.";
                    show(4);return;
                }
                if(insert){pendingEditorialModule=finding.moduleId;pendingEditorialSection=EditorialPlanContext.section(finding.sectionId).id();pendingEditorialText=finding.suggestion;}
            }else if(insert){aiNotice="La constatation porte sur le plan global. Ouvrez les métadonnées et rédigez une correction après vérification.";show(0);return;}
            show(finding.moduleId!=null&&!finding.moduleId.isBlank()?4:0);
        }

        private void renderEvaluationLab(){
            List<EditorialWorkspaceStore.EvaluationCase> cases;String loadError="";
            try{cases=editorialStore.labs(ownerKey());}catch(IOException error){cases=List.of();loadError=error.getMessage();}
            boolean testPlan=EditorialEvaluation.eligibleTestPlan(p);
            VBox controls=card("Environnement isolé · aucune écriture dans le plan choisi",
                text("Les copies et résultats restent dans l’espace local privé du compte. Les injections ne touchent qu’au JSON de test; elles ne sont jamais envoyées au service ORSEC ni au RAG documentaire.","insight"),
                text("Seules les versions explicitement marquées template/trainingOrigin = Oui sont admises. Les plans opérationnels ordinaires sont refusés, même pour une copie isolée.","warning"),
                text("Le bouton d’analyse appelle réellement le modèle local configuré. Si Ollama est indisponible, aucun résultat simulé n’est créé.","warning"));
            Button copy=action("Créer une copie isolée de la version de test sélectionnée",()->createEvaluationCopy());
            copy.setDisable(p==null||!testPlan||!loadError.isBlank());controls.getChildren().add(copy);
            if(!loadError.isBlank())controls.getChildren().add(text("Historique de laboratoire illisible · "+loadError,"warning"));
            if(cases.isEmpty()){
                left.getChildren().add(controls);
                right.getChildren().add(card("Démarrer un essai",text("Créez d’abord une copie isolée de la version en cours. Injectez ensuite une erreur contrôlée et lancez l’analyse IA réelle.","hint")));
                return;
            }
            ComboBox<EditorialWorkspaceStore.EvaluationCase> select=new ComboBox<>();select.getItems().setAll(cases);
            select.setConverter(new javafx.util.StringConverter<>(){
                @Override public String toString(EditorialWorkspaceStore.EvaluationCase test){return test==null?"":test.name+" · "+test.expected.size()+" défaut(s) · "+test.runs.size()+" analyse(s)";}
                @Override public EditorialWorkspaceStore.EvaluationCase fromString(String value){return null;}
            });
            EditorialWorkspaceStore.EvaluationCase selected=cases.stream().filter(test->test.id.equals(labId)).findFirst().orElse(cases.get(0));
            select.setValue(selected);labId=selected.id;
            select.setOnAction(event->{if(select.getValue()!=null&&!select.getValue().id.equals(labId)){labId=select.getValue().id;drawn="";render();}});
            JsonObject snapshot=EditorialPlanContext.parse(selected.snapshotJson);
            JsonObject planInfo=snapshot.getAsJsonObject("plan");String digest=EditorialPlanContext.digest(snapshot);
            controls.getChildren().add(group("Copie de test",select));
            controls.getChildren().add(text("Copie · "+selected.id+"\nOrigine · "+selected.sourcePlanId+" v"+selected.sourcePlanVersion
                +" · empreinte source "+selected.baseDigest.substring(0,Math.min(12,selected.baseDigest.length()))
                +"\nEmpreinte isolée actuelle · "+digest.substring(0,12)+" · "+planInfo.get("title").getAsString(),"hint"));
            Button anotherCopy=button("Créer une autre copie indépendante",()->createEvaluationCopy());anotherCopy.setDisable(!testPlan);controls.getChildren().add(anotherCopy);
            ComboBox<String> moduleSelect=new ComboBox<>();Map<String,String> moduleTitles=new LinkedHashMap<>();
            for(JsonElement item:snapshot.getAsJsonArray("modules")){JsonObject value=item.getAsJsonObject();moduleTitles.put(value.get("id").getAsString(),value.get("title").getAsString());}
            moduleSelect.getItems().setAll(moduleTitles.keySet());moduleSelect.setConverter(new javafx.util.StringConverter<>(){
                @Override public String toString(String id){return id==null?"":moduleTitles.getOrDefault(id,id);}
                @Override public String fromString(String text){return null;}
            });if(!moduleSelect.getItems().isEmpty())moduleSelect.getSelectionModel().selectFirst();
            ComboBox<EditorialEvaluation.Fault> faultSelect=new ComboBox<>();
            faultSelect.setConverter(new javafx.util.StringConverter<>(){
                @Override public String toString(EditorialEvaluation.Fault fault){return fault==null?"":fault.label;}
                @Override public EditorialEvaluation.Fault fromString(String text){return null;}
            });
            Runnable refreshFaults=()->{
                String selectedModule=moduleSelect.getValue();List<EditorialEvaluation.Fault> available=EditorialEvaluation.available(snapshot,selectedModule);
                Set<String> used=new HashSet<>();for(var expected:selected.expected)used.add(expected.locationRef);
                faultSelect.getItems().setAll(available.stream().filter(fault->!used.contains(faultLocation(selectedModule,fault))).toList());
                if(!faultSelect.getItems().isEmpty())faultSelect.getSelectionModel().selectFirst();
            };
            moduleSelect.setOnAction(event->refreshFaults.run());refreshFaults.run();
            Button inject=action("Injecter dans la copie uniquement",()->{
                try{EditorialEvaluation.Fault fault=faultSelect.getValue();String moduleId=moduleSelect.getValue();
                    if(fault==null||moduleId==null)throw new IllegalArgumentException("Choisissez un défaut et un module qui contient la donnée ciblée.");
                    EditorialEvaluation.inject(selected,moduleId,fault);selected.updatedAtEpochMillis=System.currentTimeMillis();editorialStore.saveLab(ownerKey(),selected);
                    labStatus="Défaut injecté uniquement dans la copie isolée; l’original n’a pas été modifié.";drawn="";render();
                }catch(Exception error){labStatus="Injection refusée · "+cause(error);drawn="";render();}
            });inject.setDisable(faultSelect.getItems().isEmpty());
            controls.getChildren().addAll(row(group("Module ORSEC",moduleSelect),group("Injection contrôlée",faultSelect)),inject);
            if(selected.expected.isEmpty())controls.getChildren().add(text("Injectez au moins une erreur avant d’exécuter les métriques.","warning"));
            if(!labStatus.isBlank())controls.getChildren().add(text(labStatus,"hint"));
            left.getChildren().add(controls);

            VBox expectedCard=card("Erreurs attendues · étiquettes de test contrôlées");
            if(selected.expected.isEmpty())expectedCard.getChildren().add(text("Aucun défaut injecté.","muted"));
            for(var expected:selected.expected)expectedCard.getChildren().add(text(expected.category.toUpperCase(Locale.ROOT)+" · "+expected.severity+"\n"
                +expected.locationLabel+"\nInjection · "+expected.issue+"\nCorrection attendue · "+expected.expectedCorrection,"hint"));
            right.getChildren().add(expectedCard);
            EditorialWorkspaceStore.EvaluationRun latest=selected.runs.isEmpty()?null:selected.runs.get(0);
            String currentExpectedDigest=EditorialEvaluation.expectedDigest(selected.expected);
            Button[] runButton={null};Button run=action(selected.runs.isEmpty()?"Lancer l’analyse IA réelle":"Relancer l’analyse IA · comparer à la précédente",
                ()->runEvaluation(runButton[0],selected,ownerKey()));runButton[0]=run;
            run.setDisable(selected.expected.isEmpty());
            VBox result=card("Analyse réelle et régression",run);
            if(latest==null)result.getChildren().add(text("Aucune observation IA enregistrée. Le bouton d’analyse reste inactif tant qu’aucun défaut n’est injecté.","muted"));
            else{
                var metrics=latest.metrics;
                boolean currentDataset=EditorialEvaluation.currentDataset(latest,digest,currentExpectedDigest);
                result.getChildren().add(text((currentDataset?"RÉSULTATS COURANTS":"MÉTRIQUES OBSOLÈTES · données de test ou copie modifiées")
                    +"\nModèle local · "+latest.model+" · "+java.time.Instant.ofEpochMilli(latest.runAtEpochMillis)
                    +"\nCopie analysée · "+shortDigest(latest.snapshotDigest)+" · jeu attendu · "+metrics.expectedCount+" défaut(s) · "+shortDigest(latest.expectedDigest)
                    +"\nPrécision "+percent(metrics.precision)+" · Rappel "+percent(metrics.recall)
                    +" · TP "+metrics.truePositive+" · FP "+metrics.falsePositive+" · FN "+metrics.falseNegative
                    +"\nLocalisation exacte "+percent(metrics.localizationAccuracy)+" · Classification "+percent(metrics.classificationAccuracy)
                    +"\nCouverture de correction (texte non vide) "+percent(metrics.correctionCoverage)
                    +" · Couverture des termes attendus (proxy lexical) "+percent(metrics.correctionTermCoverage),"insight"));
                if(!currentDataset)result.getChildren().add(text("Le jeu de défauts ou le contenu isolé a changé depuis cette analyse. Ces métriques restent liées aux empreintes affichées; relancez avant d’interpréter la comparaison.","warning"));
                if(selected.runs.size()>1){EditorialWorkspaceStore.EvaluationRun priorRun=selected.runs.get(1);
                    boolean comparable=EditorialEvaluation.comparable(latest,priorRun);
                    if(comparable){EditorialWorkspaceStore.Metrics prior=priorRun.metrics;
                        result.getChildren().add(text("Régression sur la même copie et le même jeu attendu · précédente → actuelle\nΔ précision "+delta(metrics.precision-prior.precision)
                            +" · Δ rappel "+delta(metrics.recall-prior.recall)+" · Δ localisation "+delta(metrics.localizationAccuracy-prior.localizationAccuracy)
                            +" · Δ classification "+delta(metrics.classificationAccuracy-prior.classificationAccuracy)
                            +" · FP "+prior.falsePositive+"→"+metrics.falsePositive+" · FN "+prior.falseNegative+"→"+metrics.falseNegative,"hint"));
                    }else result.getChildren().add(text("Pas de comparaison directe avec l’exécution précédente · copie ou jeu de défauts différent.","warning"));
                }
                ListView<EditorialWorkspaceStore.Finding> observed=new ListView<>();observed.getItems().setAll(latest.observed);
                observed.setPrefHeight(Math.min(280,Math.max(90,latest.observed.size()*65)));
                observed.setCellFactory(view->new ListCell<>(){
                    @Override protected void updateItem(EditorialWorkspaceStore.Finding finding,boolean empty){super.updateItem(finding,empty);setWrapText(true);
                        setText(empty||finding==null?null:finding.category.toUpperCase(Locale.ROOT)+" · "+finding.severity+"\n"+finding.locationLabel+"\n"+finding.issue
                            +"\nCorrection proposée · "+finding.suggestion);}
                });
                result.getChildren().add(observed);
                result.getChildren().add(text("Résultats enregistrés localement · les taux sont calculés contre les erreurs attendues de cette copie. La couverture lexicale est un indicateur approximatif, pas un jugement qualitatif complet.","muted"));
            }
            right.getChildren().add(result);
            VBox historyCard=card("Historique des régressions · "+selected.runs.size()+" exécution(s)");
            for(var runHistory:selected.runs.stream().limit(8).toList())historyCard.getChildren().add(text(
                (EditorialEvaluation.currentDataset(runHistory,digest,currentExpectedDigest)?"COURANT":"OBSOLÈTE")
                +" · "+java.time.Instant.ofEpochMilli(runHistory.runAtEpochMillis)+" · "+runHistory.model
                +" · jeu "+shortDigest(runHistory.expectedDigest)+" / copie "+shortDigest(runHistory.snapshotDigest)
                +" · P "+percent(runHistory.metrics.precision)+" / R "+percent(runHistory.metrics.recall)
                +" · FP "+runHistory.metrics.falsePositive+" · FN "+runHistory.metrics.falseNegative,"hint"));
            right.getChildren().add(historyCard);
        }

        private void createEvaluationCopy(){
            if(p==null){TichyUi.message(window,"Laboratoire IA","Choisissez d’abord une version de plan.");return;}
            if(!EditorialEvaluation.eligibleTestPlan(p)){
                TichyUi.message(window,"Laboratoire IA","Copie refusée. Sélectionnez un plan de test explicitement marqué template=Oui ou trainingOrigin=Oui. Aucun plan opérationnel ordinaire ne peut être utilisé ici.");return;
            }
            try{
                JsonObject snapshot=EditorialPlanContext.snapshot(client.getState(),p);EditorialWorkspaceStore.EvaluationCase test=new EditorialWorkspaceStore.EvaluationCase();
                test.id="LAB-"+UUID.randomUUID();test.name="Copie · "+p.f("edition")+" · "+java.time.LocalDate.now();
                test.sourcePlanId=p.id;test.sourcePlanVersion=p.version;test.baseDigest=EditorialPlanContext.digest(snapshot);
                test.snapshotJson=EditorialPlanContext.json(snapshot);test.createdAtEpochMillis=System.currentTimeMillis();test.updatedAtEpochMillis=test.createdAtEpochMillis;
                editorialStore.saveLab(ownerKey(),test);labId=test.id;labStatus="Copie isolée créée · aucune opération ClientService n’a été émise.";drawn="";render();
            }catch(Exception error){TichyUi.message(window,"Copie isolée",cause(error));}
        }

        private void runEvaluation(Button button,EditorialWorkspaceStore.EvaluationCase test,String owner){
            if(button==null||test.expected.isEmpty())return;JsonObject snapshot;
            try{snapshot=EditorialPlanContext.parse(test.snapshotJson);}catch(RuntimeException error){labStatus="Copie de test illisible · "+cause(error);drawn="";render();return;}
            String digest=EditorialPlanContext.digest(snapshot);List<EditorialWorkspaceStore.ExpectedFinding> expectedAtStart=List.copyOf(test.expected);
            button.setDisable(true);button.setText("Analyse locale en cours…");
            try{editorialClient().analyze(snapshot,test.sourcePlanVersion).whenComplete((analysis,error)->javafx.application.Platform.runLater(()->{
                if(error!=null){labStatus="Analyse réelle indisponible · "+cause(error)+". Aucun résultat fictif n’a été sauvegardé.";}
                else{
                    EditorialWorkspaceStore.EvaluationRun run=EditorialEvaluation.run(analysis.model,analysis.method,digest,expectedAtStart,analysis.findings);
                    test.runs.add(0,run);
                    test.updatedAtEpochMillis=System.currentTimeMillis();
                    try{editorialStore.saveLab(owner,test);labStatus="Analyse réelle enregistrée · "+run.metrics.truePositive+" TP / "+run.metrics.falsePositive+" FP / "+run.metrics.falseNegative+" FN.";}
                    catch(IOException saveError){labStatus="Analyse réelle terminée, mais résultats non sauvegardés · "+saveError.getMessage();}
                }
                if(view==17&&labId.equals(test.id)){drawn="";render();}
            }));}catch(RuntimeException error){labStatus="Service local indisponible · "+cause(error)+". Aucun résultat fictif n’a été créé.";drawn="";render();}
        }
        private String faultLocation(String moduleId,EditorialEvaluation.Fault fault){
            String suffix=switch(fault){case MISSING_CONTACT->"phase.0.contact";case MISSING_PROCEDURE->"phase.0.procedure";
                case REMOVE_SOURCE->"measure.source";case DUPLICATE_RESPONSIBILITY->"phase.0.deputy";};
            return "module."+moduleId+"."+suffix;
        }
        private String percent(double value){return String.format(Locale.ROOT,"%.1f%%",value*100);}
        private String delta(double value){return String.format(Locale.ROOT,"%+.1f pts",value*100);}
        private String shortDigest(String value){String digest=Objects.toString(value,"");return digest.isBlank()?"inconnue":digest.substring(0,Math.min(12,digest.length()));}

        private VBox findingCard(TichyPlanReview.Review review){
            String overview=review.findings().isEmpty()
                ?"Aucun blocage détecté par les contrôles disponibles · cela ne garantit ni l’exhaustivité ni l’approbation du plan."
                :review.findings().size()+" point(s) bloquant(s) pour la préparation · contrôles déterministes uniquement, sans analyse IA.";
            ListView<TichyPlanReview.Finding> findings=new ListView<>();findings.getItems().setAll(review.findings());
            findings.setAccessibleText("Résultats des contrôles déterministes de préparation");
            findings.setPlaceholder(text("Aucun blocage détecté par les règles disponibles.","muted"));
            findings.setPrefHeight(Math.min(360,Math.max(150,review.findings().size()*62)));
            findings.setCellFactory(list->new ListCell<>(){
                @Override protected void updateItem(TichyPlanReview.Finding finding,boolean empty){
                    super.updateItem(finding,empty);setWrapText(true);
                    setText(empty||finding==null?null:"BLOQUANT · "+categoryLabel(finding.category())+"\n"+finding.location()+" · "+finding.message());
                }
            });
            Label detail=text("Sélectionnez un point pour afficher sa règle et son origine de détection.","hint");
            findings.getSelectionModel().selectedItemProperty().addListener((observable,oldValue,finding)->{
                if(finding==null){detail.setText("Sélectionnez un point pour afficher sa règle et son origine de détection.");return;}
                String digest=finding.contentDigest();
                detail.setText("Règle · "+finding.ruleId()+"\nContrôle d’origine · "+finding.detector()+"\nCible · "+finding.planId()+" v"+finding.planVersion()
                    +" · empreinte "+digest.substring(0,Math.min(12,digest.length()))+"\n"+finding.message());
            });
            Button open=button("Ouvrir l’élément concerné",()->openFinding(findings.getSelectionModel().getSelectedItem()));
            open.setDisable(true);open.disableProperty().bind(findings.getSelectionModel().selectedItemProperty().isNull());
            return card("Contrôles déterministes · v"+p.version,text(overview,"hint"),findings,detail,open);
        }
        private String categoryLabel(TichyPlanReview.FindingCategory category){
            return switch(category){
                case ADMINISTRATIVE->"Administratif";case STRUCTURE->"Structure";case OPERATIONAL->"Opérationnel";
                case CONTRIBUTION->"Contribution";case RESPONSIBILITY->"Responsabilité";case COORDINATION->"Coordination";case EVIDENCE->"Source / preuve";
            };
        }
        private void openFinding(TichyPlanReview.Finding finding){
            if(finding==null)return;
            switch(finding.target()){
                case PLAN->show(0);
                case CONTRIBUTIONS->{if(ModuleCatalog.isModule(finding.module()))module=finding.module();show(1);}
                case DEPENDENCIES->show(5);
                case PROOFS->show(8);
                case MEETING->show(finding.message().startsWith("Convoquer")?6:7);
            }
        }
        Record sheet(Record m){return last(h,SHEET,ModuleCatalog.moduleForMeasure(m));}
        VBox card(String title,Node... children){VBox b=new VBox(10,text(title.toUpperCase(Locale.FRANCE),"bureau-caption"));b.getStyleClass().add("bureau-card");b.getChildren().addAll(children);b.setMinWidth(0);return b;}
        Button action(String title,Runnable r){Button b=button(title,()->{try{r.run();}catch(RuntimeException ex){TichyUi.message(window,title,value(ex.getMessage()));}});b.getStyleClass().add("bureau-action");b.setWrapText(true);return b;}
        void column(TableView<Record> t,String name,java.util.function.Function<Record,String> val){var c=new TableColumn<Record,String>(name);c.setCellValueFactory(x->new javafx.beans.property.ReadOnlyStringWrapper(val.apply(x.getValue())));t.getColumns().add(c);}
        void requestForm(Record m){String module=ModuleCatalog.moduleForMeasure(m);Record prev=last(h,RevisionFlow.ASK,module),f=sheet(m);var lead=field(prev!=null?prev.f("lead"):f!=null?f.f("lead0"):"");var dep=field(prev!=null?prev.f("deputy"):f!=null?f.f("deputy0"):"");var msg=area("Confirmer les moyens et les itinéraires.",2);var due=new DatePicker(LocalDate.now().plusDays(2));
            right.getChildren().add(card("Nouvelle demande",text(m.title,"section-title"),group("Responsable",lead),group("Suppléant",dep),group("Livrables demandés",msg),group("Échéance",due),action(prev==null?"Envoyer la demande":"Relancer le service",()->{Record r=PlanWorkshop.message(p,role,RevisionFlow.ASK,module,module,msg.getText()).put("lead",lead.getText()).put("deputy",dep.getText()).put("due",due.getValue());if(prev!=null)r.put("reminderOf",prev.id);persist(r,null);drawn="";render();})));}
        void revisionForm(){var bases=modulesBox(TichyPlan.versions(state).stream().filter(x->x.status.equals(TichyPlan.APPROVED)||x.id.equals(TichyPlan.REFERENCE)).toList());bases.getItems().stream().filter(x->x.id.equals(TichyPlan.REFERENCE)).findFirst().ifPresent(bases::setValue);var name=field("Révision "+LocalDate.now());var why=field("");var due=new DatePicker(LocalDate.now().plusDays(7));var scope=field(p.location);var hazard=combo(TichyPlan.HAZARDS,p.f("hazard"));
            left.getChildren().add(card("Créer une version de travail",group("Plan de départ",bases),group("Version proposée",name),group("Motif de la révision",why),row(group("Date limite des contributions",due),group("Périmètre",scope)),group("Aléa",hazard),action("Créer le brouillon",()->{
                TichyPlan.check(!why.getText().isBlank()&&!scope.getText().isBlank()&&due.getValue()!=null,"Indiquez motif, périmètre et échéance.");Record source=bases.getValue();Record r=draft(name.getText(),hazard.getValue()).put("base",source.id).put("workflow","2").put("scope",scope.getText()).put("due",due.getValue()).put("reason",why.getText());for(String k:List.of("source","procedure0","procedure1","procedure2","pcf","pco","logistics"))r.put(k,source.f(k));if(source.f("template").equals("Oui")||source.f("trainingOrigin").equals("Oui"))r.put("trainingOrigin","Oui");persist(r,null);versions.getItems().stream().filter(x->x.id.equals(r.id)).findFirst().ifPresent(versions::setValue);show(1);}))); }
        void exportWord(){var chooser=new javafx.stage.FileChooser();chooser.setInitialFileName(p.id+".docx");var file=chooser.showSaveDialog(window);if(file!=null)try{if(TichyPlan.DRAFT.equals(p.status))TichyPlanReview.exportDraft(state,p,file.toPath());else TichyPlanReview.export(state,p,file.toPath());}catch(IOException ex){throw new IllegalStateException(ex);}}
        void visa(){Record source=p;boolean apc=source.status.equals(TichyPlan.READY);String k=apc?"apc":"daira";var by=field("");var ref=field("");var date=new DatePicker(LocalDate.now());new Form(window,"Consigner le visa",group("Autorité signataire",by),group("Référence de la décision",ref),group("Date",date)).show("Enregistrer",()->{Record r=source.copy();r.status=apc?TichyPlan.APC:TichyPlan.APPROVED;persist(r.put(k+"authority",by.getText()).put(k+"ref",ref.getText()).put(k+"date",date.getValue()),source);});}
    }

    private void persist(Record r,Record old){
        State s=client.getState();String problem=ServerEngine.validateDraft(s,client,r,old==null);
        TichyPlan.check(problem.isBlank(),problem);
        var op=old==null?client.createOperation(r):client.editOperation(r,old.version);
        TichyPlan.validate(s,op,r,old);client.perform(op);stamp="";changed.run();refresh();
    }
    private void start(){
        TextField name=field("Révision "+LocalDate.now());ComboBox<String> hazard=combo(TichyPlan.HAZARDS,"Inondations");
        var base=modulesBox(TichyPlan.versions(client.getState()).stream().filter(v->v.status.equals(TichyPlan.APPROVED)||v.id.equals(TichyPlan.REFERENCE)).sorted(Comparator.comparing(v->!v.id.equals(TichyPlan.REFERENCE))).toList());
        TextField why=field(""),scope=field("Commune de Tichy");DatePicker due=new DatePicker(LocalDate.now().plusDays(7));
        new Form(window,"Ouvrir une révision",group("Nom de la version",name),group("Source à reprendre",base),group("Aléa étudié",hazard),group("Motif de la révision",why),group("Périmètre",scope),group("Échéance",due))
            .show("Créer le brouillon",()->{TichyPlan.check(!why.getText().isBlank()&&!scope.getText().isBlank()&&due.getValue()!=null,"Complétez le motif, le périmètre et l’échéance.");Record p=draft(name.getText().trim(),hazard.getValue()).put("workflow","2").put("base",base.getValue().id).put("scope",scope.getText().trim()).put("reason",why.getText().trim()).put("due",due.getValue());
                p.put("source",base.getValue().f("source"));if(base.getValue().f("template").equals("Oui"))p.put("trainingOrigin","Oui");for(String k:List.of("procedure0","procedure1","procedure2","pcf","pco","logistics"))p.put(k,base.getValue().f(k));
                persist(p,null);
                versions.getItems().stream().filter(v->v.id.equals(p.id)).findFirst().ifPresent(versions::setValue);});
    }
    private void collectAll(Record p){
        var h=history(client.getState(),p);var date=new DatePicker(LocalDate.now().plusDays(2));TextArea message=area("Vérifier l’équipe, les suppléants, les moyens et les consignes des trois phases.",2);List<Node> body=new ArrayList<>(List.of(group("Travail attendu",message),group("Échéance commune",date)));
        Map<String,TextField[]> people=new LinkedHashMap<>();for(Record m:modules(client.getState(),p)){
            String module=ModuleCatalog.moduleForMeasure(m);if(last(h,RevisionFlow.ASK,module)!=null)continue;Record f=last(h,SHEET,module);
            TextField lead=field(f==null?m.f("lead0"):f.f("lead0")),deputy=field(f==null?m.f("deputy0"):f.f("deputy0"));
            people.put(module,new TextField[]{lead,deputy});body.add(panel(m.title,row(group("Responsable",lead),group("Suppléant",deputy))));}
        if(people.isEmpty()){TichyUi.message(window,"Collecte","Les 13 demandes existent. Pour un rappel, utilisez la relance du module concerné.");return;}
        new Form(window,"Solliciter les responsables",body.toArray(Node[]::new)).show("Transmettre les demandes",()->{
            TichyPlan.check(date.getValue()!=null&&!message.getText().isBlank(),"Indiquez la date et le travail attendu.");
            for(var entry:people.entrySet())for(var input:entry.getValue())TichyPlan.check(!input.getText().isBlank(),"Désignez le titulaire et le suppléant · "+Portal.service(entry.getKey()).shortName());
            for(var entry:people.entrySet()){String module=entry.getKey();if(last(history(client.getState(),p),RevisionFlow.ASK,module)!=null)continue;
                Record r=PlanWorkshop.message(p,role,RevisionFlow.ASK,module,module,message.getText()).put("due",date.getValue()).put("lead",entry.getValue()[0].getText()).put("deputy",entry.getValue()[1].getText());persist(r,null);}});
    }
    private void broadcast(Record p,boolean meeting){
        TextArea body=area(meeting?agenda(client.getState(),p):"Merci de vérifier vos équipes, vos moyens et les contraintes d’accès, puis de transmettre une fiche par module.",4);
        DatePicker date=new DatePicker(LocalDate.now().plusDays(1));TextField hour=field("09:00");
        List<Node> fields=new ArrayList<>();if(meeting)fields.add(row(group("Date",date),group("Heure",hour)));
        fields.add(group(meeting?"Lieu et ordre du jour":"Demande aux responsables",body));
        fields.add(text("Destinataires · les responsables des 13 modules","hint"));
        new Form(window,meeting?"Convoquer une réunion":"Lancer la collecte",fields.toArray(Node[]::new)).show("Transmettre aux postes",()->{
            Record r=PlanWorkshop.message(p,role,meeting?MEETING:REQUEST,"",ALL,body.getText().trim());
            if(meeting){LocalTime t;try{t=LocalTime.parse(hour.getText());}catch(Exception e){throw new IllegalArgumentException("Saisissez l’heure au format 09:00.");}
                TichyPlan.check(date.getValue()!=null,"Choisissez une date.");r.put("date",date.getValue().atTime(t));r.detail=date.getValue()+" à "+t+" · "+r.detail;}
            persist(r,null);});
    }
    private void contribute(Record p,Record m,Record previous){
        String module=ModuleCatalog.moduleForMeasure(m);
        Record f=previous==null?PlanWorkshop.message(p,role,SHEET,module,ModuleCatalog.GENERAL_SECRETARIAT,m.detail):previous.copy();
        f.id=newId("SG");
        String legacyFile=p.id+"-"+m.f("code")+".properties";
        Path local=AppPaths.data().resolve("fiches").resolve(module).resolve(p.id+"-"+module+".properties");
        Path legacyLocal=AppPaths.data().resolve("fiches").resolve(role.name()).resolve(legacyFile);
        Path restoredFrom=Files.isRegularFile(local)?local:legacyLocal;
        boolean restored=Files.isRegularFile(restoredFrom);
        if(restored){
            Properties props=new Properties();
            try(var in=Files.newInputStream(restoredFrom)){props.load(in);}
            catch(IOException ex){TichyUi.message(window,"Lecture du brouillon",ex.getMessage());return;}
            f.detail=props.getProperty("objective",f.detail);
            for(String k:props.stringPropertyNames())if(!k.equals("objective"))f.put(k,props.getProperty(k));
        }
        String baseStock=inventory(client.getState(),module,p.f("inventoryScope"));
        String moduleStock=client.getState().byKind(ServiceRegister.KIND).stream()
            .filter(r->module.equals(ModuleCatalog.moduleForServiceRegister(r))&&r.location.equals(p.location))
            .map(r->r.title+" ["+r.id+"] · "+r.f("first")+" / "+r.f("second")+" · "+r.status)
            .collect(java.util.stream.Collectors.joining("\n"));
        if(previous==null&&!restored&&!m.f("workSheet").isBlank()){
            f.detail=m.detail;for(String k:RevisionFlow.FIELDS.keySet())if(!k.equals("checkDate"))f.put(k,m.f(k));
            for(String k:List.of("means","specific1","specific2","fallback"))f.put(k,m.f(k));
        }
        String stock=moduleStock.isEmpty()?baseStock:moduleStock+"\n"+baseStock;
        TextArea objective=area(f.detail,2),means=area(f.f("means"),2),objection=area(f.f("objection"),2),alt=area(f.f("alternative"),2);
        ComboBox<String> inventoryItems=combo(Arrays.asList(stock.split("\n")),null);inventoryItems.setPromptText("Choisir une ligne de l’inventaire");
        inventoryItems.setPrefWidth(380);
        Button add=button("Ajouter aux moyens retenus",()->{String item=inventoryItems.getValue();if(item!=null&&!means.getText().contains(item))means.appendText((means.getText().isBlank()?"":"\n")+item);});
        add.disableProperty().bind(inventoryItems.valueProperty().isNull());
        TabPane tabs=new TabPane(tab("Moyens",new VBox(8,group("Mission du module",objective),group("Inventaire associé au module",output(stock,4)),
            row(inventoryItems,add),group("Moyens retenus pour ce module et disponibilité confirmée",means))));
        Map<String,TextInputControl> inputs=new LinkedHashMap<>();
        var profile=Portal.service(module);VBox guide=new VBox(8);Map<String,String> fields=new LinkedHashMap<>(RevisionFlow.FIELDS);
        fields.put("specific1",profile.first());fields.put("specific2",profile.second());
        for(var entry:fields.entrySet()){var input=field(f.f(entry.getKey()));inputs.put(entry.getKey(),input);guide.getChildren().add(group(entry.getValue(),input));}
        Label assemblyTip=text("Vous avez affecté une équipe. Où est son point de rassemblement ?","warning");
        var noPoint=inputs.get("team").textProperty().isNotEmpty().and(inputs.get("assembly").textProperty().isEmpty());
        assemblyTip.visibleProperty().bind(noPoint);assemblyTip.managedProperty().bind(noPoint);guide.getChildren().add(0,assemblyTip);
        tabs.getTabs().add(tab("Consignes du module",guide));
        TextArea proposal=area("",5);Label sourceNote=text("Les propositions reprennent les champs de la fiche. Le responsable garde la décision.","hint");
        Button suggest=button("Proposer un paragraphe",()->{String team=inputs.get("team").getText().trim(),point=inputs.get("assembly").getText().trim();
            proposal.setText(m.title+" intervient pour "+p.f("hazard")+". "+(team.isEmpty()?"Équipe à confirmer.":"Équipe déclarée · "+team+". ")+(point.isEmpty()?"Point de rassemblement à confirmer.":"Rassemblement déclaré · "+point+". ")+(means.getText().isBlank()?"Moyens · nombre à confirmer.":"Moyens déclarés · "+means.getText().trim()+"."));
            sourceNote.setText("Sources · "+p.id+" / "+m.id+" · équipe, rassemblement et moyens de la fiche en cours.");});
        Button accept=button("Reprendre dans la mission",()->{if(!proposal.getText().isBlank())objective.setText(proposal.getText());});
        accept.disableProperty().bind(proposal.textProperty().isEmpty());
        tabs.getTabs().add(tab("Aide à la rédaction",new VBox(8,text("Proposition assistée · à relire","section-title"),sourceNote,suggest,proposal,row(accept,button("Écarter",proposal::clear)))));

        for(int i=0;i<3;i++){
            VBox phase=new VBox(8);for(String k:List.of("lead","deputy","contact","procedure")){
                String label=switch(k){case "lead"->"Responsable";case "deputy"->"Suppléant";case "contact"->"Contact ou indicatif";default->"Consigne de la phase";};
                TextField field=field(!f.f(k+i).isBlank()?f.f(k+i):k.equals("procedure")?p.f("procedure"+i):m.f(k+i));inputs.put(k+i,field);phase.getChildren().add(group(label,field));
            }
            if(i>0){
                int phaseIndex=i;
                phase.getChildren().add(button("Reprendre les responsables de la phase d’urgence",()->{
                    for(String k:List.of("lead","deputy","contact"))inputs.get(k+phaseIndex).setText(inputs.get(k+"0").getText());
                }));
            }
            tabs.getTabs().add(tab(TichyPlan.PHASES.get(i),phase));
        }
        tabs.getTabs().add(tab("Contraintes",new VBox(8,group("Objection ou difficulté observée",objection),group("Alternative à examiner en réunion",alt),
            button("Signaler le tronçon A sur la carte",()->TerritoryAtlas.chooseRoad(window,role,client.getState(),
                point->{f.put("routeA",point.ref());objection.appendText(" · "+point.name()+" ["+point.ref()+"]");})))));
        Label saved=text(restored?"Brouillon local repris. Vérifiez les données avant de les transmettre.":"Les modifications sont enregistrées sur ce poste pendant la saisie.","hint");
        Form editor=new Form(window,"Fiche du module · "+m.title,saved,tabs);
        Runnable collect=()->{
            f.detail=objective.getText().trim();f.put("means",means.getText().trim()).put("inventory",stock)
                .put("objection",objection.getText().trim()).put("alternative",alt.getText().trim());
            inputs.forEach((k,v)->f.put(k,v.getText().trim()));
        };
        Runnable saveDraft=()->{
            collect.run();Properties props=new Properties();props.setProperty("objective",f.detail);
            for(String k:inputs.keySet())props.setProperty(k,f.f(k));
            for(String k:List.of("means","objection","alternative","routeA"))props.setProperty(k,f.f(k));
            try{Files.createDirectories(local.getParent());Path tmp=Files.createTempFile(local.getParent(),"fiche-",".tmp");
                try{try(var out=Files.newOutputStream(tmp)){props.store(out,null);}
                    Files.move(tmp,local,StandardCopyOption.REPLACE_EXISTING);}
                finally{Files.deleteIfExists(tmp);}
                if(!legacyLocal.equals(local))Files.deleteIfExists(legacyLocal);
            }catch(IOException ex){throw new IllegalStateException("Le brouillon local n’a pas pu être enregistré.",ex);}
        };
        boolean[] dirty={false},sent={false};
        javafx.animation.PauseTransition pause=new javafx.animation.PauseTransition(javafx.util.Duration.millis(750));
        Runnable checkpoint=()->{saveDraft.run();dirty[0]=false;saved.setText("Brouillon enregistré sur ce poste à "+LocalTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss")));};
        pause.setOnFinished(e->{if(dirty[0])try{checkpoint.run();}catch(RuntimeException ex){saved.setText(ex.getMessage());}});
        List<TextInputControl> watched=new ArrayList<>(inputs.values());watched.addAll(List.of(objective,means,objection,alt));
        for(var input:watched)input.textProperty().addListener((o,a,b)->{dirty[0]=true;pause.playFromStart();});
        editor.secondary("Garder en brouillon",checkpoint);
        editor.show("Transmettre au secrétariat",()->{collect.run();persist(f,null);sent[0]=true;
            try{Files.deleteIfExists(local);Files.deleteIfExists(legacyLocal);}
            catch(IOException ex){local.toFile().deleteOnExit();legacyLocal.toFile().deleteOnExit();}
        });pause.stop();if(dirty[0]&&!sent[0])try{checkpoint.run();}catch(RuntimeException ex){TichyUi.message(window,"Brouillon local",ex.getMessage());}
    }
    private void minutes(Record p){
        State s=client.getState();var h=history(s,p);Record meet=last(h,MEETING,"");
        if(meet==null){TichyUi.message(window,"Réunion","Envoyez d’abord une convocation.");return;}
        TextField attendees=field("");TextArea notes=area("",3);
        List<Node> fields=new ArrayList<>(List.of(group("Participants présents",attendees),group("Décisions communes et actions à suivre",notes)));
        Record pv=PlanWorkshop.message(p,role,MINUTES,"",ALL,"").put("meeting",meet.id);
        Map<String,TextField> decisions=new LinkedHashMap<>();
        for(Record m:modules(s,p)){String module=ModuleCatalog.moduleForMeasure(m);Record f=last(h,SHEET,module);if(f==null||f.f("objection").isBlank())continue;
            TextField result=field("");fields.add(panel(m.title,text(f.f("objection"),"warning"),text("Proposition · "+f.f("alternative"),"hint"),group("Décision, responsable du suivi et échéance",result)));
            pv.put(PlanWorkshop.moduleField("sheet",module),f.id);decisions.put(PlanWorkshop.moduleField("decision",module),result);}
        var routeB=field("");routeB.setEditable(false);var rationale=field("");var expected=field("");var due=new DatePicker(LocalDate.now().plusDays(1));var owner=field("");
        for(Record m:modules(s,p)){Record f=last(h,SHEET,ModuleCatalog.moduleForMeasure(m));if(f!=null&&!f.f("routeA").isBlank())pv.put("routeA",f.f("routeA"));}
        fields.addAll(List.of(group("Motif de l’arbitrage",rationale),group("Responsable du suivi",owner),group("Échéance",due),group("Preuve attendue",expected),group("Tronçon alternatif à vérifier (si concerné)",routeB),button("Choisir le tronçon B sur la carte",()->TerritoryAtlas.chooseRoad(window,role,s,point->routeB.setText(point.ref())))));
        new Form(window,"Consigner les arbitrages",fields.toArray(Node[]::new)).show("Diffuser le compte rendu",()->{
            TichyPlan.check(pv.f("routeA").isBlank()||!routeB.getText().isBlank(),"Choisissez le tronçon alternatif.");pv.put("routeB",routeB.getText()).put("reason",rationale.getText()).put("due",due.getValue()).put("expected",expected.getText()).put("followOwner",owner.getText());pv.detail=notes.getText().trim();pv.put("attendees",attendees.getText().trim());decisions.forEach((k,v)->pv.put(k,v.getText().trim()));persist(pv,null);});
    }
    private void read(Record f){
        StringBuilder b=new StringBuilder(f.detail);
        if(SHEET.equals(f.f("workType"))){b.append("\n\nInventaire du poste\n").append(f.f("inventory")).append("\n\nMoyens retenus · ").append(f.f("means"));
            for(int i=0;i<3;i++)b.append("\n\n").append(TichyPlan.PHASES.get(i)).append("\n").append(f.f("lead"+i)).append(" / ").append(f.f("deputy"+i)).append(" · ").append(f.f("contact"+i)).append("\n").append(f.f("procedure"+i));
            for(var e:RevisionFlow.FIELDS.entrySet())b.append("\n").append(e.getValue()).append(" · ").append(value(f.f(e.getKey())));
            b.append("\n\nObjection · ").append(f.f("objection")).append("\nAlternative · ").append(f.f("alternative"));}
        else {b.append("\n").append(RevisionFlow.evidenceText(f));b.append("\nParticipants · ").append(f.f("attendees"));f.fields.forEach((k,v)->{if(k.startsWith("decision")){String suffix=k.startsWith("decision.")?k.substring(9):k.substring(8);String module=PlanWorkshop.moduleIdentity(suffix);String label=ModuleCatalog.measureIndex(module)>0?Portal.service(module).shortName():suffix;b.append("\nModule ").append(label).append(" · ").append(v);}});}
        Dialog<Void> d=new Dialog<>();d.initOwner(window);d.setTitle(f.title);d.setHeaderText(f.title);
        d.getDialogPane().setContent(output(b.toString(),15));d.getDialogPane().setPrefWidth(620);d.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        d.getDialogPane().getStylesheets().add(getClass().getResource("retro.css").toExternalForm());d.showAndWait();
    }
}
