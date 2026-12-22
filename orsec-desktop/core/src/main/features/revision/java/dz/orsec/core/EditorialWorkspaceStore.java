package dz.orsec.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermission;
import java.util.*;

/** Private local review/evaluation history; it never joins ClientService's sync queue or plan records. */
final class EditorialWorkspaceStore {
    private static final Gson JSON=new GsonBuilder().disableHtmlEscaping().create();
    private static final int SCHEMA=1, MAX_FILE_BYTES=24*1024*1024, MAX_ANALYSES=20, MAX_LABS=16, MAX_RUNS=10;
    private final Path root;

    EditorialWorkspaceStore(){this(AppPaths.data().resolve("editorial-workspace"));}
    EditorialWorkspaceStore(Path root){this.root=Objects.requireNonNull(root).toAbsolutePath().normalize();}

    static final class Evidence {
        String ref="",label="",excerpt="";
        Evidence(){}
        Evidence(String ref,String label,String excerpt){this.ref=ref;this.label=label;this.excerpt=excerpt;}
    }
    static final class Finding {
        String id="",category="",severity="",locationRef="",locationLabel="",moduleId="",moduleTitle="";
        String sectionId="",fieldKey="",issue="",suggestion="",uncertainty="",reviewState="UNREVIEWED",reviewerNote="";
        double confidence;
        boolean missingInformation,editableLocation;
        ArrayList<Evidence> evidence=new ArrayList<>();
        Finding(){}
    }
    static final class Analysis {
        String id="",snapshotDigest="",model="",method="",summary="",status="unverified";
        int planVersion;
        long analyzedAtEpochMillis;
        ArrayList<Finding> findings=new ArrayList<>();
        Analysis(){}
    }
    static final class ExpectedFinding {
        String id="",category="",severity="medium",locationRef="",locationLabel="",issue="",expectedCorrection="";
        ArrayList<String> correctionTerms=new ArrayList<>();
        ExpectedFinding(){}
    }
    static final class Metrics {
        int truePositive,falsePositive,falseNegative,expectedCount,observedCount;
        int correctLocations,correctCategories,actionableCorrections,correctionTermsMatched,correctionTermsExpected;
        double precision,recall,localizationAccuracy,classificationAccuracy,correctionCoverage,correctionTermCoverage;
        Metrics(){}
    }
    static final class EvaluationRun {
        String id="",snapshotDigest="",expectedDigest="",model="",method="";
        long runAtEpochMillis;
        Metrics metrics=new Metrics();
        ArrayList<ExpectedFinding> expected=new ArrayList<>();
        ArrayList<Finding> observed=new ArrayList<>();
        EvaluationRun(){}
    }
    static final class EvaluationCase {
        String id="",name="",sourcePlanId="",snapshotJson="",baseDigest="";
        int sourcePlanVersion;
        long createdAtEpochMillis,updatedAtEpochMillis;
        ArrayList<ExpectedFinding> expected=new ArrayList<>();
        ArrayList<EvaluationRun> runs=new ArrayList<>();
        EvaluationCase(){}
    }
    private static final class PlanDocument {int schemaVersion=SCHEMA;ArrayList<Analysis> analyses=new ArrayList<>();}
    private static final class LabDocument {int schemaVersion=SCHEMA;ArrayList<EvaluationCase> cases=new ArrayList<>();}

    synchronized List<Analysis> analyses(String owner,String planId)throws IOException{
        PlanDocument doc=loadPlan(owner,planId);return List.copyOf(doc.analyses);
    }
    synchronized void saveAnalysis(String owner,String planId,Analysis analysis)throws IOException{
        Objects.requireNonNull(analysis);PlanDocument doc=loadPlan(owner,planId);
        for(Analysis prior:doc.analyses)if(prior.snapshotDigest.equals(analysis.snapshotDigest)){
            for(Finding next:analysis.findings)for(Finding old:prior.findings)if(old.id.equals(next.id)){
                next.reviewState=old.reviewState;next.reviewerNote=old.reviewerNote;
                if(old.reviewState.equals("EDITED"))next.suggestion=old.suggestion;
            }
        }
        doc.analyses.removeIf(old->old.id.equals(analysis.id));doc.analyses.add(analysis);
        doc.analyses.sort(Comparator.comparingLong((Analysis a)->a.analyzedAtEpochMillis).reversed());
        while(doc.analyses.size()>MAX_ANALYSES)doc.analyses.remove(doc.analyses.size()-1);
        save(path(owner,planId),doc);
    }
    synchronized void updateFinding(String owner,String planId,String analysisId,String findingId,
                                    String suggestion,String note,String state)throws IOException{
        if(!Set.of("UNREVIEWED","ACCEPTED","REJECTED","EDITED","RESOLVED").contains(state))
            throw new IllegalArgumentException("État de revue invalide.");
        PlanDocument doc=loadPlan(owner,planId);boolean found=false;
        for(Analysis analysis:doc.analyses)if(analysis.id.equals(analysisId))for(Finding finding:analysis.findings)
            if(finding.id.equals(findingId)){
                if(suggestion!=null)finding.suggestion=bounded(suggestion,4000);
                finding.reviewerNote=bounded(Objects.toString(note,""),2000);finding.reviewState=state;found=true;
            }
        if(!found)throw new IOException("Le constat local à mettre à jour n’existe plus.");
        save(path(owner,planId),doc);
    }
    synchronized List<EvaluationCase> labs(String owner)throws IOException{return List.copyOf(loadLabs(owner).cases);}
    synchronized EvaluationCase lab(String owner,String id)throws IOException{
        return loadLabs(owner).cases.stream().filter(c->c.id.equals(id)).findFirst().orElse(null);
    }
    synchronized void saveLab(String owner,EvaluationCase lab)throws IOException{
        Objects.requireNonNull(lab);while(lab.runs.size()>MAX_RUNS)lab.runs.remove(lab.runs.size()-1);LabDocument doc=loadLabs(owner);
        doc.cases.removeIf(old->old.id.equals(lab.id));doc.cases.add(0,lab);
        while(doc.cases.size()>MAX_LABS)doc.cases.remove(doc.cases.size()-1);
        save(labPath(owner),doc);
    }

    private PlanDocument loadPlan(String owner,String planId)throws IOException{
        PlanDocument doc=read(path(owner,planId),PlanDocument.class,new PlanDocument());
        if(doc.schemaVersion!=SCHEMA)throw new IOException("Version de l’historique éditorial incompatible.");
        return doc;
    }
    private LabDocument loadLabs(String owner)throws IOException{
        LabDocument doc=read(labPath(owner),LabDocument.class,new LabDocument());
        if(doc.schemaVersion!=SCHEMA)throw new IOException("Version du laboratoire éditorial incompatible.");
        return doc;
    }
    private Path path(String owner,String planId){return directory(owner).resolve("plan-"+Domain.digest(Objects.toString(planId,""))+".json");}
    private Path labPath(String owner){return directory(owner).resolve("evaluation-lab.json");}
    private Path directory(String owner){return root.resolve(Domain.digest(Objects.toString(owner,"local")).substring(0,32));}

    private <T>T read(Path file,Class<T> type,T fallback)throws IOException{
        verify(file);if(!Files.exists(file,LinkOption.NOFOLLOW_LINKS))return fallback;
        long size=Files.size(file);if(size<1||size>MAX_FILE_BYTES)throw new IOException("Historique éditorial local invalide ou trop volumineux.");
        try{
            byte[] bytes;try(var input=Files.newInputStream(file,LinkOption.NOFOLLOW_LINKS)){bytes=input.readAllBytes();}
            T data=JSON.fromJson(new String(bytes,StandardCharsets.UTF_8),type);
            if(data==null)throw new IOException("Historique éditorial local vide.");
            return data;
        }catch(RuntimeException error){throw new IOException("Impossible de lire l’historique éditorial local.",error);}
    }
    private void save(Path file,Object value)throws IOException{
        byte[] bytes=JSON.toJson(value).getBytes(StandardCharsets.UTF_8);
        if(bytes.length>MAX_FILE_BYTES)throw new IOException("Historique éditorial local dépassant la limite autorisée.");
        verify(file);Files.createDirectories(file.getParent());verify(file);restrict(file.getParent(),true);
        Path temp=Files.createTempFile(file.getParent(),".editorial-",".tmp");
        try{
            Files.write(temp,bytes,StandardOpenOption.WRITE,StandardOpenOption.TRUNCATE_EXISTING);restrict(temp,false);
            try{Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}
            catch(AtomicMoveNotSupportedException unsupported){Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING);}
            restrict(file,false);
        }finally{Files.deleteIfExists(temp);}
    }
    private void verify(Path file)throws IOException{
        Path absolute=file.toAbsolutePath().normalize();if(!absolute.startsWith(root))throw new IOException("Chemin de l’historique éditorial hors du dossier local.");
        Path owner=absolute.getParent();
        for(Path directory:new Path[]{root,owner}){
            if(Files.isSymbolicLink(directory))throw new IOException("Le chemin de l’historique éditorial contient un lien symbolique.");
            if(Files.exists(directory,LinkOption.NOFOLLOW_LINKS)&&!Files.isDirectory(directory,LinkOption.NOFOLLOW_LINKS))
                throw new IOException("Le chemin de l’historique éditorial n’est pas un dossier régulier.");
        }
        if(Files.isSymbolicLink(absolute))throw new IOException("L’historique éditorial ne doit pas être un lien symbolique.");
        if(Files.exists(absolute,LinkOption.NOFOLLOW_LINKS)&&!Files.isRegularFile(absolute,LinkOption.NOFOLLOW_LINKS))
            throw new IOException("L’historique éditorial n’est pas un fichier régulier.");
    }
    private static void restrict(Path path,boolean directory){
        try{Files.setPosixFilePermissions(path,directory
            ?Set.of(PosixFilePermission.OWNER_READ,PosixFilePermission.OWNER_WRITE,PosixFilePermission.OWNER_EXECUTE)
            :Set.of(PosixFilePermission.OWNER_READ,PosixFilePermission.OWNER_WRITE));}
        catch(UnsupportedOperationException|IOException ignored){}
    }
    private static String bounded(String value,int max){String clean=Objects.toString(value,"");return clean.length()<=max?clean:clean.substring(0,max);}
}
