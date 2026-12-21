package dz.orsec.core;

import dz.orsec.core.Domain.Operation;
import dz.orsec.core.Domain.Record;
import dz.orsec.core.Domain.Role;
import dz.orsec.core.Domain.State;
import javafx.beans.property.SimpleStringProperty;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Window;
import javafx.stage.FileChooser;
import java.io.IOException;

import java.time.LocalDate;
import java.util.*;
import java.util.function.Consumer;

import static dz.orsec.core.TichyUi.*;

final class TichyPlanPane extends VBox {
    private final Window window;
    private final ClientService client;
    private final Role role;
    private final Runnable changed;
    private final ComboBox<Record> version=recordBox(), event=recordBox();
    private final ComboBox<String> phase=combo(TichyPlan.PHASES,TichyPlan.PHASES.get(0));
    private final ComboBox<String> hazard=combo(TichyPlan.HAZARDS,TichyPlan.HAZARDS.get(1));
    private final ComboBox<String> mode=combo(List.of(TichyPlan.RECOMMENDED,TichyPlan.FULL),TichyPlan.RECOMMENDED);
    private final TableView<Record> measures=new TableView<>();
    private final Label versionStatus=text("","hint"),decisionStatus=text("","insight"),selectionDetail=text("","muted");
    private final TextArea timeline=output("",5);
    private final Label command=text("","muted");
    private final Button edit, approve,prepare,export,reopen;
    private final TabPane workspace=new TabPane();
    private final TableView<Record> assignments=new TableView<>();
    private final CheckBox missingOnly=new CheckBox("Afficher seulement les affectations incomplètes");
    private final Label assignmentStatus=text("","hint"),reviewStatus=text("","hint");
    private final TextArea reviewChanges=output("",7),reviewMissing=output("",7);
    private Tab activationTab;

    TichyPlanPane(Window window,Role role,ClientService client,Runnable changed,Runnable legacy,Consumer<Integer> openMap){
        this.window=window;this.role=role;this.client=client;this.changed=changed;
        version.setId("tichy-plan-version");event.setId("tichy-plan-event");
        version.setConverter(new javafx.util.StringConverter<>(){
            @Override public String toString(Record r){return r==null?"":r.f("edition")+" · "+r.status;}
            @Override public Record fromString(String value){return null;}
        });
        event.setPromptText("Sélectionner un événement Tichy");
        configureMeasures();
        edit=button("Modifier la version",()->plan(false));
        approve=button("Consigner un visa",this::visa);
        prepare=button("Préparer pour validation",this::prepare);
        export=button("Exporter le dossier Word",this::export);
        reopen=button("Rouvrir le brouillon",this::reopen);
        FlowPane editorial=row(button("Nouvelle version",()->plan(true)),edit);
        editorial.setVisible(role==Role.PC01);editorial.setManaged(role==Role.PC01);
        VBox intro=panel("Version consultée",row(group("Plan / version",version),group("Phase ORSEC",phase)),versionStatus,editorial);
        VBox decision=panel("Activation et levée",row(event),row(group("Aléa",hazard),group("Mode de sélection",mode)),
            decisionStatus,command,timeline);
        if(role==Role.PC01) decision.getChildren().add(row(button("Consigner une décision",this::decision),
            button("Préparer les missions sélectionnées",this::missions),button("Préparer les alertes par mesure",this::alerts)));
        VBox matrix=panel("Mesures et responsabilités",row(group("Aléa",hazardView()),group("Mode de sélection",modeView())),
            measures,selectionDetail);
        FlowPane actions=row(button("Voir la carte de l’aléa",()->openMap.accept(mapPage())));
        if(role==Role.PC01)actions.getChildren().addAll(button("Modifier la mesure",()->{
            Record selected=measures.getSelectionModel().getSelectedItem();
            if(selected==null){message(window,"Mesures ORSEC","Sélectionnez une mesure.");return;}
            editMeasure(selected,false);
        }),
            button("Ajouter une mesure",()->editMeasure(null,false)));
        matrix.getChildren().add(actions);
        activationTab=tab("Activation et levée",decision);
        workspace.getTabs().add(tab("Mesures du plan",matrix));
        if(role==Role.PC01){
            configureAssignments();
            workspace.getTabs().add(tab("Responsables et suppléants",panel("Affectations de la phase sélectionnée",
                assignmentStatus,missingOnly,assignments,
                row(button("Modifier les affectations",()->{
                    Record selected=assignments.getSelectionModel().getSelectedItem();
                    if(selected==null){message(window,"Affectations","Sélectionnez une mesure.");return;}
                    editMeasure(selected,true);
                })))));
            workspace.getTabs().add(tab("Validation",panel("Dossier de validation",
                text("Brouillon → Prêt pour visa APC → Visa APC → Visa daïra","hint"),reviewStatus,
                text("Chaque mesure en service doit avoir un responsable, un suppléant et un contact pour les trois phases.","muted"),
                row(prepare,approve,export,reopen),group("Informations à compléter",reviewMissing),
                group("Modifications depuis la version d’origine",reviewChanges))));
        }
        workspace.getTabs().add(activationTab);
        getChildren().add(page(role==Role.PC01?"Gestion du plan ORSEC":"Plan ORSEC de Tichy",
            "Plan communal de Tichy · Fiches 02 à 10",intro,workspace,row(button("Ouvrir les plans historiques",legacy))));
        version.valueProperty().addListener((o,a,b)->display());
        event.valueProperty().addListener((o,a,b)->{
            Record run=b==null?null:client.getState().get(TichyPlan.scope(b));
            String associated=run==null?TichyPlan.hazard(b):run.f("hazard");
            if(!associated.isBlank())hazard.setValue(associated);
            Record last=b==null?null:TichyPlan.latest(client.getState(),b.id);
            if(last!=null){version.getItems().stream().filter(x->x.id.equals(last.f("planId"))).findFirst().ifPresent(version::setValue);
                phase.setValue(last.f("phase"));hazard.setValue(last.f("hazard"));mode.setValue(last.f("mode"));}
            if(b!=null&&last==null&&TichyPlan.exercise(b))version.getItems().stream()
                .filter(x->x.id.equals(TichyPlan.REFERENCE)).findFirst().ifPresent(version::setValue);
            display();
        });
        phase.valueProperty().addListener((o,a,b)->display());
        hazard.valueProperty().addListener((o,a,b)->display());
        mode.valueProperty().addListener((o,a,b)->display());
        refresh();
    }

    private ComboBox<String> hazardView(){
        ComboBox<String> view=combo(TichyPlan.HAZARDS,hazard.getValue());
        view.valueProperty().bindBidirectional(hazard.valueProperty());
        return view;
    }

    private ComboBox<String> modeView(){
        ComboBox<String> view=combo(List.of(TichyPlan.RECOMMENDED,TichyPlan.FULL),mode.getValue());
        view.valueProperty().bindBidirectional(mode.valueProperty());
        return view;
    }

    private static VBox formFields(List<? extends Node> fields){
        VBox box=new VBox(10);
        box.setPadding(new javafx.geometry.Insets(12,4,8,4));
        box.getChildren().addAll(fields);
        return box;
    }

    private void configureAssignments(){
        addColumn(assignments,"N°",r->r.f("code"),42);
        addColumn(assignments,"Mesure",r->r.title,240);
        addColumn(assignments,"Poste",r->r.f("post"),61);
        addColumn(assignments,"Responsable",r->orBlank(r.f("lead"+phaseIndex())),135);
        addColumn(assignments,"Suppléant",r->orBlank(r.f("deputy"+phaseIndex())),135);
        addColumn(assignments,"Contact",r->orBlank(r.f("contact"+phaseIndex())),110);
        addColumn(assignments,"État",r->!r.status.equals("EN SERVICE")?"Retirée":assignmentIncomplete(r)?"À compléter":"Complet",95);
        assignments.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        assignments.setPrefHeight(420);
        missingOnly.selectedProperty().addListener((o,a,b)->display());
    }

    private int phaseIndex(){return TichyPlan.PHASES.indexOf(phase.getValue());}

    private boolean assignmentIncomplete(Record r){
        int index=phaseIndex();
        return r.status.equals("EN SERVICE")&&List.of("lead","deputy","contact").stream().anyMatch(k->r.f(k+index).isBlank());
    }

    private void displayAssignments(List<Record> rows){
        String selected=id(assignments.getSelectionModel().getSelectedItem());
        long missing=rows.stream().filter(this::assignmentIncomplete).count();
        assignmentStatus.setText(phase.getValue()+" · "+missing+" mesure(s) à compléter sur "+rows.stream()
            .filter(r->r.status.equals("EN SERVICE")).count()+" en service.");
        List<Record> filtered=missingOnly.isSelected()?rows.stream().filter(this::assignmentIncomplete).toList():rows;
        assignments.getItems().setAll(filtered);
        filtered.stream().filter(r->r.id.equals(selected)).findFirst().ifPresent(r->assignments.getSelectionModel().select(r));
    }

    private void displayReview(State state,Record plan){
        TichyPlanReview.Review currentReview=TichyPlanReview.inspect(state,plan);
        int missing=currentReview.missing().size();
        export.setDisable(!Set.of(TichyPlan.READY,TichyPlan.APC,TichyPlan.APPROVED).contains(plan.status)||missing!=0);
        reviewStatus.setText("Version "+plan.f("edition")+" · "+plan.status+" · Version d’origine "+currentReview.base());
        setOutput(reviewMissing,missing==0?"Dossier complet.":String.join("\n",currentReview.missing()));
        setOutput(reviewChanges,currentReview.changes().isEmpty()?"Aucune modification relevée.":String.join("\n",currentReview.changes()));
    }

    private static void setOutput(TextArea area,String value){
        if(!value.equals(area.getText()))area.setText(value);
    }

    private void prepare(){
        Record old=version.getValue();
        if(old==null||!old.status.equals(TichyPlan.DRAFT))return;
        TichyPlanReview.Review review=TichyPlanReview.inspect(client.getState(),old);
        if(!review.missing().isEmpty()){
            message(window,"Dossier à compléter",review.missing().size()+" élément(s) à corriger. Consultez le détail dans Validation.");
            return;
        }
        new Form(window,"Préparer le dossier pour le visa APC",
            text(old.f("edition")+" · Dossier complet · "+review.changes().size()+" changement(s) depuis "+review.base(),"hint"),
            text("La version préparée est figée. Vous pouvez la rouvrir avant le visa APC.","muted")).show("Marquer prêt pour visa APC",()->{
                Record next=old.copy();next.status=TichyPlan.READY;next.put("reviewDigest",review.digest());
                commit(next,old);
            });
    }

    private void reopen(){
        Record old=version.getValue();
        if(old==null||!old.status.equals(TichyPlan.READY))return;
        new Form(window,"Rouvrir le brouillon",
            text("Les corrections devront être vérifiées avant de préparer à nouveau le dossier.","hint")).show("Rouvrir",()->{
            Record next=old.copy();next.status=TichyPlan.DRAFT;next.fields.remove("reviewDigest");commit(next,old);
        });
    }

    private void export(){
        Record plan=version.getValue();
        if(plan==null)return;
        State snapshot=client.getState();
        FileChooser dialog=new FileChooser();
        dialog.setTitle("Exporter le dossier ORSEC pour examen");
        dialog.getExtensionFilters().add(new FileChooser.ExtensionFilter("Document Word","*.docx"));
        dialog.setInitialFileName("ORSEC_Tichy_"+plan.id+".docx");
        java.io.File target=dialog.showSaveDialog(window);
        if(target!=null)try{
            TichyPlanReview.export(snapshot,plan,target.toPath());
            message(window,"Dossier exporté",target.getName());
        } catch(IOException|IllegalArgumentException e){
            message(window,"Export du dossier",e.getMessage());
        }
    }

    private void configureMeasures(){
        col("N°",r->r.f("code"),44);
        col("Mesure",r->r.title,245);
        col("Module ORSEC",r->ModuleCatalog.label(ModuleCatalog.moduleForMeasure(r)),175);
        col("Poste historique",r->r.f("post"),95);
        col("Organisme",r->r.f("organisation"),190);
        col("Sélection",r->r.status.equals("EN SERVICE")&&(mode.getValue().equals(TichyPlan.FULL)||r.f("rules").split("/")[TichyPlan.PHASES.indexOf(phase.getValue())].charAt(TichyPlan.HAZARDS.indexOf(hazard.getValue()))=='1')?"Proposée":"Hors sélection",103);
        measures.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        measures.setPrefHeight(300);
        measures.getSelectionModel().selectedItemProperty().addListener((o,a,b)->showMeasure(b));
    }

    private void col(String name,java.util.function.Function<Record,String> render,double width){
        addColumn(measures,name,render,width);
    }

    private void addColumn(TableView<Record> table,String name,java.util.function.Function<Record,String> render,double width){
        TableColumn<Record,String> column=new TableColumn<>(name);column.setPrefWidth(width);
        column.setCellValueFactory(v->new SimpleStringProperty(render.apply(v.getValue())));
        column.setCellFactory(c->new TableCell<>(){
            @Override protected void updateItem(String value,boolean empty){
                super.updateItem(value,empty);
                setText(empty?null:value);
                setTooltip(empty||value==null||value.isBlank()?null:new Tooltip(value));
            }
        });
        table.getColumns().add(column);
    }

    void reviewVersion(String id){
        version.getItems().stream().filter(p->p.id.equals(id)).findFirst().ifPresent(version::setValue);
        workspace.getTabs().stream().filter(t->t.getText().equals("Validation")).findFirst().ifPresent(workspace.getSelectionModel()::select);
    }
    void selectEvent(String id){
        event.getItems().stream().filter(r->r.id.equals(id)).findFirst().ifPresent(event::setValue);
        workspace.getSelectionModel().select(activationTab);
    }

    void refresh(){
        State s=client.getState();
        options(version,TichyPlan.versions(s),true);
        options(event,s.byKind("EVENT").stream().filter(r->r.location.equals("Tichy")).toList(),false);
        display();
    }

    private List<Record> recommended(){
        return version.getValue()==null?List.of():TichyPlan.recommend(client.getState(),version.getValue(),phase.getValue(),hazard.getValue(),mode.getValue().equals(TichyPlan.FULL));
    }

    private void display(){
        Record p=version.getValue(),e=event.getValue();
        if(p==null)return;
        State s=client.getState();
        edit.setDisable(!p.status.equals(TichyPlan.DRAFT));
        approve.setDisable(!Set.of(TichyPlan.READY,TichyPlan.APC).contains(p.status));
        approve.setText(p.status.equals(TichyPlan.APC)?"Consigner le visa daïra":"Consigner le visa APC");
        prepare.setDisable(!p.status.equals(TichyPlan.DRAFT));
        reopen.setDisable(!p.status.equals(TichyPlan.READY));
        String visa=p.f("apcref").isBlank()?"":" · APC "+p.f("apcref")+" / "+p.f("apcdate")+" / "+p.f("apcauthority");
        if(!p.f("dairaref").isBlank())visa+=" · Daïra "+p.f("dairaref")+" / "+p.f("dairadate")+" / "+p.f("dairaauthority");
        if(p.status.equals(TichyPlan.APPROVED))visa+=" · Réexamen indicatif "+LocalDate.parse(p.f("dairadate")).plusYears(2);
        Record current=s.byKind(TichyPlan.PLAN).stream().filter(r->r.status.equals(TichyPlan.APPROVED)&&!r.f("template").equals("Oui")&&!r.f("trainingOrigin").equals("Oui"))
            .max(Comparator.comparing((Record r)->r.f("dairadate")).thenComparingLong(r->r.updated)).orElse(null);
        versionStatus.setText(p.f("edition")+" · "+p.status+visa+" · Source "+p.f("source")
            +"\nVersion approuvée courante : "+(current==null?"aucune saisie":current.f("edition")));
        command.setText("PCF · "+p.f("pcf")+"\nPCO · "+p.f("pco")+"\nBase logistique · "+p.f("logistics")
            +"\nProcédure · "+p.f("procedure"+TichyPlan.PHASES.indexOf(phase.getValue())));
        Record last=e==null?null:TichyPlan.latest(s,e.id);
        decisionStatus.setText((last==null?"Aucune décision pour cet événement":last.status+" · "+last.f("decidedAt")
            +" · plan "+last.f("planId"))+"   |   "+recommended().size()+" mesure(s) proposée(s)");
        String text=records(s.byKind(TichyPlan.DECISION).stream().filter(r->r.f("eventId").equals(id(e))).toList(),
            r->r.status+" · "+r.f("decidedAt")+" · "+r.f("authority")+" / "+r.f("reference")+" · "+r.f("mode")
                +"\n  Mesures retenues : "+r.f("selected")+" | Hors sélection : "+r.f("excluded")+"\n  Motif : "+r.detail);
        if(!text.equals(timeline.getText()))timeline.setText(text);
        String old=id(measures.getSelectionModel().getSelectedItem());
        List<Record> rows=TichyPlan.measures(s,p);
        measures.getItems().setAll(rows);
        rows.stream().filter(r->r.id.equals(old)).findFirst().ifPresent(r->measures.getSelectionModel().select(r));
        showMeasure(measures.getSelectionModel().getSelectedItem());
        if(role==Role.PC01){
            displayAssignments(rows);
            displayReview(s,p);
        }
    }

    private void showMeasure(Record r){
        if(r==null){selectionDetail.setText("Sélectionnez une mesure pour consulter ses responsabilités et ses ressources planifiées.");return;}
        int p=TichyPlan.PHASES.indexOf(phase.getValue());
        String contacts=role==Role.PC01?"\nResponsable : "+orBlank(r.f("lead"+p))+" · Suppléant : "+orBlank(r.f("deputy"+p))
            +" · Contact : "+orBlank(r.f("contact"+p)):"";
        selectionDetail.setText(r.detail+contacts+"\nMoyens planifiés : "+orBlank(r.f("needs"+p))+" · Carte : "+r.f("maps")+"\nSource : "+r.f("source"));
    }

    private static String orBlank(String s){return s.isBlank()?"À renseigner":s;}

    private void plan(boolean create){
        Record selected=version.getValue();
        if(selected==null)return;
        Record r=selected.copy();
        if(create){
            r.id=newId("T6PLAN");r.status=TichyPlan.DRAFT;
            r.fields.keySet().removeIf(TichyPlanReview.APPROVAL_FIELDS::contains);
            r.put("edition","");r.fields.remove("compiled");
            r.put("base",selected.status.equals(TichyPlan.APPROVED)?selected.id:
                selected.id.equals(TichyPlan.REFERENCE)?TichyPlan.REFERENCE:selected.f("base"));
        }
        TextField name=field(r.title),edition=field(r.f("edition")),source=field(r.f("source"));
        TextArea pcf=area(r.f("pcf"),2),pco=area(r.f("pco"),2),log=area(r.f("logistics"),2);
        List<Node> fields=new ArrayList<>(List.of(group("Titre",name),group("Version / millésime",edition),group("Source / référence",source),
            group("PCF",pcf),group("PCO",pco),group("Base logistique",log)));
        List<TextArea> procedures=new ArrayList<>();
        for(int i=0;i<TichyPlan.PHASES.size();i++){
            TextArea a=area(r.f("procedure"+i),2);procedures.add(a);fields.add(group(TichyPlan.PHASES.get(i),a));
        }
        TabPane sections=new TabPane(tab("Identification",formFields(fields.subList(0,3))),
            tab("Commandement et logistique",formFields(fields.subList(3,6))),
            tab("Procédures par phase",formFields(fields.subList(6,fields.size()))));
        new Form(window,create?"Nouvelle version ORSEC":"Modifier le brouillon",sections).show("Enregistrer",()->{
            r.title=name.getText().trim();
            r.put("edition",edition.getText()).put("source",source.getText()).put("pcf",pcf.getText())
                .put("pco",pco.getText()).put("logistics",log.getText());
            for(int i=0;i<procedures.size();i++)r.put("procedure"+i,procedures.get(i).getText());
            commit(r,create?null:selected);
            version.setValue(client.getState().get(r.id));
        });
    }

    private void visa(){
        Record choice=version.getValue(),r=choice.copy();
        boolean apc=r.status.equals(TichyPlan.READY);
        String prefix=apc?"apc":"daira";
        TextField by=field(""),ref=field("");
        DatePicker date=new DatePicker(LocalDate.now());
        new Form(window,apc?"Consigner la délibération APC":"Consigner l’approbation de la daïra",
            text("Version · "+r.f("edition")+" / "+r.id,"hint"),
            group("Autorité signataire",by),group("Référence du document signé",ref),group("Date du visa",date))
            .show("Consigner le visa",()->{
                r.status=apc?TichyPlan.APC:TichyPlan.APPROVED;
                r.put(prefix+"authority",by.getText()).put(prefix+"ref",ref.getText()).put(prefix+"date",Objects.toString(date.getValue(),""));
                commit(r,choice);
            });
    }

    private void editMeasure(Record existing,boolean assignmentsFirst){
        Record p=version.getValue();
        if(p==null||!p.status.equals(TichyPlan.DRAFT)){
            message(window,"Mesures ORSEC","Créez une version brouillon pour modifier les mesures.");return;
        }
        int code=existing==null?TichyPlan.measures(client.getState(),p).stream().mapToInt(r->r.intField("code")).max().orElse(13)+1:existing.intField("code");
        Record r=existing==null?TichyPlan.record(TichyPlan.measureId(p.id,code),TichyPlan.MEASURE,"","EN SERVICE","")
            .put("planId",p.id).put("code",code).put("rules","0000000000/0000000000/0000000000"):existing.copy();
        Record old=client.getState().get(r.id);
        TextField title=field(r.title),org=field(r.f("organisation")),source=field(r.f("source")),maps=field(r.f("maps"));
        TextArea tasks=area(r.detail,3);
        List<String> measureModules=ModuleCatalog.modules().stream().map(ModuleCatalog.Module::code)
            .filter(moduleSlug->!moduleSlug.equals(ModuleCatalog.GENERAL_SECRETARIAT)).toList();
        String moduleCode=Objects.toString(ModuleCatalog.moduleForMeasure(r),ModuleCatalog.PUBLIC_WORKS);
        ComboBox<String> module=combo(measureModules,moduleCode);
        module.setConverter(new javafx.util.StringConverter<>(){
            @Override public String toString(String moduleSlug){return moduleSlug==null?"":ModuleCatalog.label(moduleSlug);}
            @Override public String fromString(String label){return measureModules.stream()
                .filter(moduleSlug->ModuleCatalog.label(moduleSlug).equals(label)).findFirst().orElse(null);}
        });
        ComboBox<String> post=combo(List.of("PC02","PC03","PC04","PC05","PC06"),r.f("post").isBlank()?"PC06":r.f("post"));
        ComboBox<String> skill=combo(List.of("Sauvetage","Sécurité","Médical","Travaux","Logistique","Polyvalente"),r.f("specialty"));
        ComboBox<String> status=combo(List.of("EN SERVICE","RETIRÉE"),r.status);
        TabPane contacts=new TabPane(), resources=new TabPane(), applicability=new TabPane();
        List<List<CheckBox>> matrix=new ArrayList<>();
        List<List<TextField>> phaseValues=new ArrayList<>();
        String[] rules=r.f("rules").split("/");
        for(int i=0;i<TichyPlan.PHASES.size();i++){
            int index=i;
            List<CheckBox> checks=new ArrayList<>();
            FlowPane wrap=row();
            for(int j=0;j<TichyPlan.HAZARDS.size();j++){
                CheckBox check=new CheckBox(TichyPlan.HAZARDS.get(j));check.setSelected(rules[i].charAt(j)=='1');checks.add(check);wrap.getChildren().add(check);
            }
            List<TextField> values=List.of("lead","deputy","contact","needs").stream().map(k->{
                TextField input=field(r.f(k+index));
                input.setId("plan-measure-"+k+"-"+index);
                return input;
            }).toList();
            matrix.add(checks);phaseValues.add(values);
            contacts.getTabs().add(tab(TichyPlan.PHASES.get(i),formFields(List.of(
                group("Responsable · nom, fonction ou indicatif confirmé",values.get(0)),
                group("Suppléant",values.get(1)),group("Canal de contact interne",values.get(2))))));
            resources.getTabs().add(tab(TichyPlan.PHASES.get(i),formFields(List.of(
                group("Moyens validés · catégorie=quantité",values.get(3))))));
            applicability.getTabs().add(tab(TichyPlan.PHASES.get(i),formFields(List.of(wrap))));
        }
        int phaseIndex=TichyPlan.PHASES.indexOf(phase.getValue());
        for(TabPane pane:List.of(contacts,resources,applicability))pane.getSelectionModel().select(phaseIndex);
        TabPane sections=new TabPane(
            tab("Organisation",formFields(List.of(group("Intitulé",title),group("Organisme responsable",org),
                row(group("Module ORSEC propriétaire",module),group("Contexte opérationnel historique",post)),
                row(group("Spécialité",skill),group("Statut",status)),
                group("Missions et chaîne opérationnelle",tasks)))),
            tab("Responsables",contacts),
            tab("Moyens et cartes",formFields(List.of(group("Source des exigences",source),group("Cartes associées",maps),resources))),
            tab("Aléas",applicability));
        if(assignmentsFirst)sections.getSelectionModel().select(1);
        new Form(window,"Mesure "+code,sections)
            .show("Enregistrer la mesure",()->{
                r.title=title.getText().trim();r.detail=tasks.getText();r.status=status.getValue();
                r.put("organisation",org.getText()).put("source",source.getText()).put("maps",maps.getText())
                    .put("module",module.getValue()).put("post",post.getValue())
                    .put("specialty",Objects.toString(skill.getValue(),""));
                List<String> masks=new ArrayList<>();
                for(int i=0;i<matrix.size();i++){
                    StringBuilder mask=new StringBuilder();for(CheckBox c:matrix.get(i))mask.append(c.isSelected()?'1':'0');
                    masks.add(mask.toString());
                    List<TextField> values=phaseValues.get(i);
                    r.put("lead"+i,values.get(0).getText()).put("deputy"+i,values.get(1).getText())
                        .put("contact"+i,values.get(2).getText()).put("needs"+i,values.get(3).getText());
                }
                r.put("rules",String.join("/",masks));commit(r,old);
            });
    }

    private void decision(){
        Record p=version.getValue(),e=event.getValue();
        if(p==null||e==null){message(window,"Décision ORSEC","Sélectionnez une version et un événement Tichy.");return;}
        Record last=TichyPlan.latest(client.getState(),e.id);
        List<String> next=last==null?List.of(TichyPlan.PRE):last.status.equals(TichyPlan.LIFT)?List.of():
            last.status.equals(TichyPlan.PRE)?List.of(TichyPlan.ACTIVE,TichyPlan.LIFT):List.of(TichyPlan.LIFT);
        if(next.isEmpty()){message(window,"Décision ORSEC","La levée a déjà été consignée.");return;}
        ComboBox<String> action=combo(next,next.get(0));
        TextField by=field(TichyPlan.exercise(e)?"Commandement · exercice":""),ref=field(""),
            pcf=field(p.f("pcf")),pco=field(p.f("pco")),log=field(p.f("logistics"));
        TextArea reason=area("",3);
        List<String> proposed=recommended().stream().map(m->m.f("code")+" "+m.title).toList();
        TabPane sections=new TabPane(
            tab("Décision",formFields(List.of(group("Transition",action),group("Autorité",by),group("Référence",ref),
                group("Motif de la décision",reason)))),
            tab("Commandement",formFields(List.of(group("PCF",pcf),group("PCO",pco),group("Base logistique",log)))),
            tab("Mesures",formFields(List.of(output(String.join("\n",proposed),10)))));
        new Form(window,"Consigner une décision",text(e.title+" · "+p.f("edition"),"hint"),sections).show("Consigner",()->{
                Record r=TichyPlan.record(newId("T6DEC"),TichyPlan.DECISION,"Décision · "+e.title,action.getValue(),reason.getText())
                    .put("eventId",e.id).put("planId",p.id).put("previous",id(last)).put("hazard",hazard.getValue())
                    .put("phase",phase.getValue()).put("mode",mode.getValue()).put("authority",by.getText())
                    .put("reference",ref.getText()).put("pcf",pcf.getText()).put("pco",pco.getText()).put("logistics",log.getText());
                commit(r,null);
            });
    }

    private void missions(){
        Record e=event.getValue();
        State s=client.getState();
        Record decision=TichyPlan.latest(s,id(e));
        if(decision==null||!decision.status.equals(TichyPlan.ACTIVE)){
            message(window,"Missions ORSEC","Consignez le lancement du plan avant de préparer des missions.");return;
        }
        Record p=TichyPlan.version(s,decision.f("planId"));
        Set<String> selected=Catalog.ids(decision.f("selected"));
        List<Record> proposed=TichyPlan.measures(s,p).stream().filter(m->selected.contains(m.f("code")))
            .map(m->TichyPlan.mission(e,p,m)).filter(m->s.get(m.id)==null).toList();
        if(proposed.isEmpty()){message(window,"Missions ORSEC","Les propositions sélectionnées figurent déjà parmi les missions.");return;}
        List<CheckBox> checks=proposed.stream().map(r->{CheckBox c=new CheckBox(r.title+" · "+r.owner);c.setSelected(true);return c;}).toList();
        new Form(window,"Préparer les dossiers de mission",checks.toArray(Node[]::new)).show("Créer les dossiers à affecter",()->{
            for(int i=0;i<proposed.size();i++)if(checks.get(i).isSelected())commit(proposed.get(i),null);
        });
    }

    private void alerts(){
        Record e=event.getValue();State s=client.getState();Record d=TichyPlan.latest(s,id(e));
        if(d==null||d.status.equals(TichyPlan.LIFT)){message(window,"Alertes ORSEC","Consignez la préalerte ou le lancement.");return;}
        Record p=TichyPlan.version(s,d.f("planId"));
        Set<String> codes=Catalog.ids(d.f("selected"));
        List<Record> list=TichyPlan.measures(s,p).stream().filter(r->codes.contains(r.f("code"))).toList();
        List<CheckBox> checks=list.stream().map(m->new CheckBox(m.title+" · "+m.f("post"))).toList();
        int stage=TichyPlan.PHASES.indexOf(d.f("phase"));
        new Form(window,"Préparer des alertes pour les responsables de mesure",checks.toArray(Node[]::new))
            .show("Créer les brouillons",()->{
                for(int i=0;i<list.size();i++)if(checks.get(i).isSelected()){
                    Record m=list.get(i);
                    String title="Alerte ORSEC · mesure "+m.f("code")+" · "+m.title;
                    String key="T6AL-"+dz.orsec.core.Domain.digest(d.id+"|"+m.f("code")).substring(0,24);
                    if(client.getState().get(key)!=null)continue;
                    String detail=d.status+" · "+e.title+"\n"+m.detail;
                    commit(TichyPlan.record(key,"ALERT",title,TichyAlerts.DRAFT,detail).put("tracking","Tichy")
                        .put("eventId",e.id).put("recipients",m.f("post")).put("priority","Urgente").put("remindMinutes",5)
                        .put("measureCode",m.f("code")).put("exerciseId",TichyPlan.scope(e)).put("deputy",m.f("deputy"+stage)),null);
                }
            });
    }

    private void commit(Record r,Record old){
        TichyPlan.check(!r.title.isBlank(),"Indiquez un intitulé.");
        State s=client.getState();
        String error=ServerEngine.validateDraft(s,client,r,old==null);
        TichyPlan.check(error.isBlank(),error);
        Operation op=old==null?client.createOperation(r):client.editOperation(r,old.version);
        TichyPlan.validate(s,op,r,old);
        op.record=r.copy();
        client.perform(op);changed.run();
    }

    private int mapPage(){
        int h=TichyPlan.HAZARDS.indexOf(hazard.getValue());
        return switch(h){case 0->event.getValue()!=null&&event.getValue().f("type").equals("Glissement de terrain")?23:28;
            case 1->24;case 2->22;case 3->26;default->25;};
    }
}
