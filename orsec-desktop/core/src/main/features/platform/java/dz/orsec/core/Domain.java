package dz.orsec.core;

import java.util.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

public final class Domain {
    private Domain() {}
    public enum Role {
        PC01("Coordination de crise", "Commandement • décisions • coordination", "01", "Signalements", "Événements", "Missions", "Équipes", "Personnel", "Ressources", "Carte SIG", "Alertes", "Plan d'urgence", "Santé", "Victimes", "Hébergement", "Évacuations", "Messages", "Journal", "Synchronisation"),
        PC02("Protection Civile", "Intervention & sauvetage", "02", "Missions", "Équipes", "Personnel", "Ressources", "Carte SIG", "Victimes", "Alertes", "Messages", "Journal", "Synchronisation"),
        PC03("Police / Gendarmerie", "Sécurité & routes", "03", "Missions", "Routes", "Équipes", "Personnel", "Ressources", "Carte SIG", "Alertes", "Messages", "Journal", "Synchronisation"),
        PC04("Services de santé", "Soins & hôpitaux", "04", "Missions", "Santé", "Victimes", "Équipes", "Personnel", "Ressources", "Carte SIG", "Alertes", "Messages", "Journal", "Synchronisation"),
        PC05("Travaux publics", "Infrastructure & dégagement", "05", "Missions", "Routes", "Équipes", "Personnel", "Ressources", "Carte SIG", "Alertes", "Messages", "Journal", "Synchronisation"),
        PC06("Commune / Hébergement", "Évacuations & centres d'accueil", "06", "Missions", "Hébergement", "Évacuations", "Équipes", "Personnel", "Ressources", "Carte SIG", "Alertes", "Messages", "Journal", "Synchronisation"),
        PC07("Signalements / Technique", "Opérateur & serveur local", "07", "Signalements", "Événements", "Carte SIG", "Alertes", "Messages", "Journal", "Serveur", "Synchronisation");
        public final String title, subtitle, number;
        public final List<String> sections;
        Role(String title,String subtitle,String number,String...sections){ this.title=title;this.subtitle=subtitle;this.number=number;this.sections=List.of(sections); }
        public static Role parse(String id){try{return Role.valueOf(id);}catch(Exception e){return PC07;}}
    }
    public static final List<String> KINDS = List.of("REPORT","EVENT","MISSION","ROAD","RESOURCE","FACILITY","SHELTER","PATIENT","PLAN","MESSAGE","ALERT","PIN","TEAM","PERSON","EVACUATION","ADMISSION","RECEIPT","EXERCISE","EXERCISE_ACK", TichyPlan.PLAN, TichyPlan.MEASURE, TichyPlan.DECISION,
        TichyExercise.RUN, TichyExercise.CHECK, TichyExercise.REVIEW, TichyAlerts.CONTACT, TichyGeo.FEATURE, TerritoryAtlas.NOTE, ServiceRegister.KIND, CaseAssignments.KIND, HumanitarianModule.TASK_KIND, HumanitarianModule.UPDATE_KIND, "AUDIT_CORRECTION");
    public static class Record {
        public String id="",kind="",title="",owner="",status="",detail="",location="";
        public Map<String,String> fields=new LinkedHashMap<>();
        public String f(String key){return fields.getOrDefault(key, "");}
        public Record put(String key,Object value){fields.put(key,String.valueOf(value));return this;}
        public int intField(String key){try{return Integer.parseInt(f(key));}catch(Exception e){return 0;}}
        public int number=0,capacity=0,version=1;
        public long updated=System.currentTimeMillis();
        @Override public String toString(){return id+" · "+title;}
        public Record copy(){Record r=new Record();r.id=id;r.kind=kind;r.title=title;r.owner=owner;r.status=status;r.detail=detail;r.location=location;r.number=number;r.capacity=capacity;r.version=version;r.updated=updated;r.fields=new LinkedHashMap<>(fields);return r;}
        public static Record of(String id,String kind,String title,String owner,String status,String detail,String location,int number,int capacity){Record r=new Record();r.id=id;r.kind=kind;r.title=title;r.owner=owner;r.status=status;r.detail=detail;r.location=location;r.number=number;r.capacity=capacity;return r;}
    }
    public static class Entry {
        public long index,time;
        public String actor,verb,subject,previousHash,hash;
        public Entry(){}
        public Entry(long index,long time,String actor,String verb,String subject,String prev){this.index=index;this.time=time;this.actor=actor;this.verb=verb;this.subject=subject;this.previousHash=prev;this.hash=digest(index+"|"+time+"|"+actor+"|"+verb+"|"+subject+"|"+prev);}
        public boolean valid(){return hash.equals(digest(index+"|"+time+"|"+actor+"|"+verb+"|"+subject+"|"+previousHash));}
    }
    public static class State {
        public long revision=0;
        public Map<String,Record> records=new LinkedHashMap<>();
        public List<Entry> journal=new ArrayList<>();
        public Set<String> appliedOps=new LinkedHashSet<>();
        public State copy(){State x=new State();x.revision=revision;records.forEach((k,v)->x.records.put(k,v.copy()));x.journal=new ArrayList<>(journal);x.appliedOps=new LinkedHashSet<>(appliedOps);return x;}
        public List<Record> byKind(String kind){return records.values().stream().filter(x->x.kind.equals(kind)).toList();}
        public Record get(String id){return records.get(id);}
        public void log(String actor,String action,String subject){String prev=journal.isEmpty()?"GENESIS":journal.get(journal.size()-1).hash;journal.add(new Entry(journal.size(),System.currentTimeMillis(),actor,action,subject,prev));}
        public boolean verifyJournal(){String prev="GENESIS";long idx=0;for(Entry e:journal){if(!e.valid()||!e.previousHash.equals(prev)||e.index!=idx++)return false;prev=e.hash;}return true;}
    }
    public static class Operation {
        public String opId=UUID.randomUUID().toString(),actor="",module="",mode="",subject="";
        public int baseVersion=0;
        public Record record=new Record();
        public long time=System.currentTimeMillis();
        public Operation(){}
        /** Local-only compatibility adapter for domain fixtures; no account or network request may use this actor. */
        public static Operation createLocalFixture(Role role,Record r){
            Objects.requireNonNull(role,"role");
            Operation o=create(ModuleCatalog.legacyModuleFor(role),r);
            o.actor=role.name();
            return o;
        }
        /** Local-only compatibility adapter for domain fixtures; no account or network request may use this actor. */
        public static Operation editLocalFixture(Role role,Record r,int previousVersion){
            Objects.requireNonNull(role,"role");
            Operation o=edit(ModuleCatalog.legacyModuleFor(role),r,previousVersion);
            o.actor=role.name();
            return o;
        }
        /** Legacy fixture factory retained for older tests and local adapters. */
        @Deprecated public static Operation create(Role role,Record r){return createLocalFixture(role,r);}
        /** Legacy fixture factory retained for older tests and local adapters. */
        @Deprecated public static Operation edit(Role role,Record r,int previousVersion){return editLocalFixture(role,r,previousVersion);}
        public static Operation create(String module,Record r){Operation o=new Operation();o.module=ModuleCatalog.require(module).code();o.actor=o.module;o.mode="CREATE";o.subject=r.id;o.record=r.copy();return o;}
        public static Operation edit(String module,Record r,int previousVersion){Operation o=new Operation();o.module=ModuleCatalog.require(module).code();o.actor=o.module;o.mode="EDIT";o.subject=r.id;o.record=r.copy();o.baseVersion=previousVersion;return o;}
    }
    public static class Result {
        public String code,detail;
        public long revision;
        public int actualVersion;
        public Result(String c,String d,long r,int v){code=c;detail=d;revision=r;actualVersion=v;}
        public boolean ok(){return "OK".equals(code)||"DUPLICATE".equals(code);}
    }
    public static String digest(String s){try{byte[] bs=MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));return HexFormat.of().formatHex(bs);}catch(Exception ex){throw new IllegalStateException(ex);}}
}
