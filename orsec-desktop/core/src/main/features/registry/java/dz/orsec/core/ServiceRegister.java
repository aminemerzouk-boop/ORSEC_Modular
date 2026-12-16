package dz.orsec.core;

import dz.orsec.core.Domain.Record;
import dz.orsec.core.Domain.Role;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Window;
import java.util.*;
import static dz.orsec.core.TichyUi.*;

final class ServiceRegister extends VBox {
    static final String KIND="SERVICE_ENTRY";
    static final List<String> STATES=List.of("Déclaré","À contrôler","Confirmé","Indisponible");
    final Window w;final ClientService client;final Role role;final String code;final Portal.Service service;final Runnable changed;
    final VBox items=new VBox(6);String last="";
    ServiceRegister(Window w,ClientService client,Role role,String code,Runnable changed){
        super(8);this.w=w;this.client=client;this.role=role;this.code=code;this.service=Portal.service(code);this.changed=changed;
        getChildren().addAll(text(service.register(),"section-title"),row(button("Ajouter une entrée",()->edit(null))),items);
    }
    static void validate(Record r,Role actor,Record old){
        if(!r.kind.equals(KIND))return;
        TichyPlan.check(actor==RevisionFlow.post(r.f("module"))&&r.owner.equals(actor.name()),"Le module est rattaché à un autre service.");
        TichyPlan.check(old==null||old.f("module").equals(r.f("module")),"Un registre conserve son module.");
        TichyPlan.check(!r.f("first").isBlank()&&!r.f("second").isBlank(),"Complétez les deux propriétés métier.");
        if(r.status.equals("Confirmé"))TichyPlan.check(!r.f("source").isBlank()&&!r.f("author").isBlank(),"Précisez la source et le vérificateur.");
    }
    void refresh(){List<Record> rows=client.getState().byKind(KIND).stream().filter(r->r.f("module").equals(code)).toList();
        String key=rows.stream().map(r->r.id+r.version+r.fields).toList().toString();if(key.equals(last))return;last=key;items.getChildren().clear();
        if(rows.isEmpty())items.getChildren().add(text("Aucune entrée dans le registre de ce module.","hint"));
        for(Record r:rows)items.getChildren().add(panel(r.title,text(service.first()+" · "+r.f("first")+"    /    "+service.second()+" · "+r.f("second"),"hint"),
            row(text(r.status+" · "+r.location,"insight"),button("Mettre à jour",()->edit(r)))));
    }
    void edit(Record old){Record r=old==null?Record.of(newId("REG"),KIND,"",role.name(),"Déclaré","","Tichy",0,0).put("module",code):old.copy();
        var title=field(r.title);var first=field(r.f("first"));var second=field(r.f("second"));var territory=combo(List.of("Tichy","Sétif"),r.location);
        var status=combo(STATES,r.status);var author=field(r.f("author"));var source=field(r.f("source"));var note=area(r.detail,2);
        new Form(w,service.register(),group("Intitulé",title),row(group("Territoire",territory),group("État",status)),group(service.first(),first),group(service.second(),second),
            group("Référence du constat",source),group("Vérifié par",author),group("Observation",note)).show("Enregistrer",()->{
            r.title=title.getText().trim();TichyPlan.check(!r.title.isBlank(),"Donnez un intitulé à cette entrée.");r.detail=note.getText().trim();r.location=territory.getValue();r.status=status.getValue();
            r.put("first",first.getText().trim()).put("second",second.getText().trim()).put("source",source.getText().trim()).put("author",author.getText().trim());validate(r,role,old);
            save(client,role,r,old,changed);refresh();});
    }
}
