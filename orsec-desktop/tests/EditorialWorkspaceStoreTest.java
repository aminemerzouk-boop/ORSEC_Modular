package dz.orsec.core;

import dz.orsec.core.Domain.Record;
import dz.orsec.core.Domain.State;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.*;

public final class EditorialWorkspaceStoreTest {
    private static void check(boolean condition,String label){if(!condition)throw new AssertionError(label);System.out.println("PASS "+label);}
    public static void main(String[] args)throws Exception{
        var root=Files.createTempDirectory("orsec-editorial-workspace-");
        EditorialWorkspaceStore store=new EditorialWorkspaceStore(root);
        Record operational=Record.of("PLAN-REAL","TICHY_PLAN","Operational","PC01","BROUILLON","","Tichy",0,0);
        Record template=operational.copy().put("template","Oui");
        Record training=operational.copy().put("trainingOrigin","Oui");
        check(!EditorialEvaluation.eligibleTestPlan(operational)&&EditorialEvaluation.eligibleTestPlan(template)
            &&EditorialEvaluation.eligibleTestPlan(training)&&!EditorialEvaluation.eligibleTestPlan(null),
            "evaluation-copy eligibility requires an explicit test-plan marker");
        Path workspace=Path.of(System.getProperty("user.dir","")).toAbsolutePath().normalize();
        Path source=EditorialPlanContext.localDeclaredSource("ORSEC TICHY 2026.docx",workspace);
        check(source!=null&&Files.isRegularFile(source,LinkOption.NOFOLLOW_LINKS)&&EditorialPlanContext.isSafeRegularFile(source)
            &&EditorialPlanContext.localDeclaredSource("other-plan.docx",workspace)==null,
            "only the known local Tichy DOCX can be resolved as a source reference");
        String owner="test-account",plan="PLAN-ISOLATED";
        EditorialWorkspaceStore.Finding finding=new EditorialWorkspaceStore.Finding();finding.id="finding-1";
        finding.category="responsibility";finding.severity="high";finding.locationRef="module-x.phase.0.contact";
        finding.locationLabel="Module X · urgence · contact";finding.issue="Contact absent";finding.suggestion="Demander au service de confirmer le contact.";
        finding.editableLocation=true;finding.sectionId="overview";finding.fieldKey="editorial.module-x";
        finding.evidence.add(new EditorialWorkspaceStore.Evidence("fact-1","Responsable","Equipe A"));
        EditorialWorkspaceStore.Analysis analysis=new EditorialWorkspaceStore.Analysis();analysis.id="analysis-1";
        analysis.snapshotDigest="digest-1";analysis.model="local-test-model";analysis.method="local_model_no_rag";
        analysis.summary="Constat à examiner";analysis.findings.add(finding);analysis.analyzedAtEpochMillis=10;
        store.saveAnalysis(owner,plan,analysis);
        check(store.analyses(owner,plan).size()==1,"analysis saved outside the ClientService plan queue");
        store.updateFinding(owner,plan,"analysis-1","finding-1","Correction relue par un humain.","Vérifier avec le module.","EDITED");
        var reloaded=store.analyses(owner,plan).get(0).findings.get(0);
        check(reloaded.reviewState.equals("EDITED")&&reloaded.suggestion.startsWith("Correction relue"),"review state and human correction persist locally");
        check(reloaded.editableLocation&&reloaded.sectionId.equals("overview")&&reloaded.fieldKey.equals("editorial.module-x"),
            "editable-location metadata survives local JSON serialization");

        Record legacyPlan=TichyPlan.reference().put("editorial3","Ancienne présentation")
            .put(PlanWorkshop.moduleField("editorial_context",ModuleCatalog.HEALTH),"Ancien contexte");
        check(EditorialPlanContext.content(legacyPlan,"overview",ModuleCatalog.HEALTH).equals("Ancienne présentation")
            &&EditorialPlanContext.content(legacyPlan,"context",ModuleCatalog.HEALTH).equals("Ancien contexte"),
            "legacy overview and section-specific fields remain readable");
        Map<String,String> sections=new LinkedHashMap<>();for(EditorialPlanContext.Section section:EditorialPlanContext.SECTIONS)
            sections.put(section.id(),EditorialPlanContext.content(legacyPlan,section.id(),ModuleCatalog.HEALTH));
        EditorialPlanContext.putContents(legacyPlan,ModuleCatalog.HEALTH,sections);
        check(EditorialPlanContext.SECTIONS.stream().allMatch(section->EditorialPlanContext.content(legacyPlan,section.id(),ModuleCatalog.HEALTH)
            .equals(sections.get(section.id()))),"compact migration preserves the exact legacy overview and section contents");
        check(!legacyPlan.fields.containsKey("editorial3")
            &&EditorialPlanContext.SECTIONS.stream().filter(section->!section.id().equals("overview"))
                .noneMatch(section->legacyPlan.fields.containsKey(PlanWorkshop.moduleField(section.prefix(),ModuleCatalog.HEALTH))),
            "saving migrates every obsolete editorial key out of the plan record");
        Record mixedLegacy=TichyPlan.reference().put(PlanWorkshop.moduleField("editorial_context",ModuleCatalog.HEALTH),"Legacy fallback")
            .put(PlanWorkshop.moduleField("editorial_sections",ModuleCatalog.HEALTH),"{\"overview\":\"Packed overview\"}");
        check(EditorialPlanContext.content(mixedLegacy,"overview",ModuleCatalog.HEALTH).equals("Packed overview")
            &&EditorialPlanContext.content(mixedLegacy,"context",ModuleCatalog.HEALTH).equals("Legacy fallback"),
            "valid partial bundles do not hide still-readable legacy section values");
        Map<String,String> boundary=new LinkedHashMap<>();for(EditorialPlanContext.Section section:EditorialPlanContext.SECTIONS)boundary.put(section.id(),"");
        boundary.put("overview","x".repeat(EditorialPlanContext.MAX_OVERVIEW_CHARS));
        check(EditorialPlanContext.withinPlanFieldLimits(boundary),"the overview accepts the full 16,000-character field limit");
        Record overviewBoundary=TichyPlan.reference();EditorialPlanContext.putContents(overviewBoundary,ModuleCatalog.HEALTH,boundary);
        check(overviewBoundary.f(PlanWorkshop.moduleField("editorial",ModuleCatalog.HEALTH)).length()==16_000,
            "an explicit save writes an overview exactly at the existing field limit");
        boundary.put("overview","x".repeat(EditorialPlanContext.MAX_OVERVIEW_CHARS+1));
        check(!EditorialPlanContext.withinPlanFieldLimits(boundary),"the overview rejects content beyond the server field limit");
        boundary.put("overview","");
        int emptyBundleLength=EditorialPlanContext.structuredBundleLength(boundary);
        boundary.put("context","x".repeat(EditorialPlanContext.MAX_STRUCTURED_BUNDLE_CHARS-emptyBundleLength));
        check(EditorialPlanContext.structuredBundleLength(boundary)==EditorialPlanContext.MAX_STRUCTURED_BUNDLE_CHARS
            &&EditorialPlanContext.withinPlanFieldLimits(boundary),"the combined structured JSON accepts exactly 15,000 characters");
        Record bundleBoundary=TichyPlan.reference();EditorialPlanContext.putContents(bundleBoundary,ModuleCatalog.HEALTH,boundary);
        check(bundleBoundary.f(PlanWorkshop.moduleField("editorial_sections",ModuleCatalog.HEALTH)).length()==15_000,
            "an explicit save writes the combined JSON bundle exactly at the existing field limit");
        Map<String,String> overBundle=new LinkedHashMap<>(boundary);overBundle.put("context",overBundle.get("context")+"x");
        Map<String,String> worsening=new LinkedHashMap<>(overBundle);worsening.put("context",worsening.get("context")+"x");
        check(!EditorialPlanContext.withinPlanFieldLimits(overBundle)
            &&EditorialPlanContext.canEditWithinPlanFieldLimits(overBundle,boundary)
            &&!EditorialPlanContext.canEditWithinPlanFieldLimits(overBundle,worsening),
            "structured edits cannot worsen an over-limit draft but can reduce it safely");
        Record unchanged=TichyPlan.reference().put("editorial."+ModuleCatalog.HEALTH,"Before");
        Map<String,String> beforeRejectedSave=new LinkedHashMap<>(unchanged.fields);
        Map<String,String> rejected=new LinkedHashMap<>(boundary);rejected.put("overview","Changed before rejection");
        rejected.put("context","x".repeat(EditorialPlanContext.MAX_STRUCTURED_BUNDLE_CHARS));
        try{EditorialPlanContext.putContents(unchanged,ModuleCatalog.HEALTH,rejected);throw new AssertionError("oversized bundle save should fail");}
        catch(IllegalArgumentException expectedError){check(unchanged.fields.equals(beforeRejectedSave),"rejected bundle save leaves the plan record unchanged");}
        Record compactPlan=TichyPlan.reference();
        for(String module:ModuleCatalog.measureModules()){
            Map<String,String> content=new LinkedHashMap<>();for(EditorialPlanContext.Section section:EditorialPlanContext.SECTIONS)
                content.put(section.id(),("Texte "+module+" · "+section.id()+". ").repeat(20));
            EditorialPlanContext.putContents(compactPlan,module,content);
        }
        check(compactPlan.fields.size()<100,"all 13 modules and 6 sections fit the existing record field-count limit");
        check(compactPlan.fields.entrySet().stream().filter(entry->entry.getKey().startsWith("editorial"))
            .allMatch(entry->entry.getValue().length()<=16_000),"compact editorial fields fit the existing field-length limit");
        Record maximumPlan=TichyPlan.reference();
        for(String module:ModuleCatalog.measureModules()){
            Map<String,String> content=new LinkedHashMap<>();for(EditorialPlanContext.Section section:EditorialPlanContext.SECTIONS)content.put(section.id(),"");
            content.put("overview","x".repeat(EditorialPlanContext.MAX_OVERVIEW_CHARS));
            content.put("context","x".repeat(EditorialPlanContext.MAX_STRUCTURED_BUNDLE_CHARS-EditorialPlanContext.structuredBundleLength(content)));
            EditorialPlanContext.putContents(maximumPlan,module,content);
        }
        JsonObject maximumSnapshot=EditorialPlanContext.snapshot(new State(),maximumPlan);
        check(EditorialPlanContext.json(maximumSnapshot).length()>EditorialPlanContext.MAX_CONTEXT_BYTES,
            "full per-field-valid plan snapshots remain renderable when the optional local-AI context cap is exceeded");

        EditorialWorkspaceStore.ExpectedFinding expected=new EditorialWorkspaceStore.ExpectedFinding();
        expected.id="expected-1";expected.category="responsibility";expected.severity="medium";expected.locationRef=finding.locationRef;
        expected.locationLabel=finding.locationLabel;expected.issue="Le contact manque.";expected.expectedCorrection="Confirmer le contact auprès du service";
        expected.correctionTerms.addAll(List.of("confirmer","contact","service"));
        EditorialWorkspaceStore.Finding actual=new EditorialWorkspaceStore.Finding();actual.id="actual-1";
        actual.category="responsibility";actual.locationRef=finding.locationRef;actual.suggestion=expected.expectedCorrection;
        EditorialWorkspaceStore.Finding falsePositive=new EditorialWorkspaceStore.Finding();falsePositive.id="actual-2";
        falsePositive.category="evidence";falsePositive.locationRef="module-x.source";falsePositive.suggestion="Vérifier.";
        String snapshotDigest="a".repeat(64);
        var run=EditorialEvaluation.run("local-test-model","local_model_no_rag",snapshotDigest,List.of(expected),List.of(actual,falsePositive));
        check(run.expected.size()==1&&run.expected.get(0).id.equals(expected.id)
            &&run.expected.get(0).expectedCorrection.equals(expected.expectedCorrection)
            &&run.expected.get(0).correctionTerms.equals(expected.correctionTerms)
            &&run.expectedDigest.length()==64&&run.snapshotDigest.equals(snapshotDigest),
            "each run stores the exact expected set and both regression fingerprints");
        check(EditorialEvaluation.currentDataset(run,snapshotDigest,EditorialEvaluation.expectedDigest(List.of(expected)))
            &&!EditorialEvaluation.currentDataset(run,"b".repeat(64),run.expectedDigest),
            "an evaluation is current only when both dataset fingerprints match");
        EditorialWorkspaceStore.ExpectedFinding relabeledExpected=new EditorialWorkspaceStore.ExpectedFinding();
        relabeledExpected.id=expected.id;relabeledExpected.category=expected.category;relabeledExpected.severity=expected.severity;
        relabeledExpected.locationRef=expected.locationRef;relabeledExpected.locationLabel=expected.locationLabel+" · libellé modifié";
        relabeledExpected.issue=expected.issue;relabeledExpected.expectedCorrection=expected.expectedCorrection;
        relabeledExpected.correctionTerms.addAll(expected.correctionTerms);
        check(!EditorialEvaluation.expectedDigest(List.of(expected)).equals(EditorialEvaluation.expectedDigest(List.of(relabeledExpected)))
            &&EditorialEvaluation.expectedDigest(List.of(expected,relabeledExpected)).equals(EditorialEvaluation.expectedDigest(List.of(relabeledExpected,expected))),
            "the expected-set digest covers labels and identity while remaining order-independent");
        EditorialWorkspaceStore.ExpectedFinding changedExpected=new EditorialWorkspaceStore.ExpectedFinding();
        changedExpected.id="expected-2";changedExpected.category=expected.category;changedExpected.locationRef=expected.locationRef;
        changedExpected.issue=expected.issue;changedExpected.expectedCorrection="Correction différente à confirmer";
        var changedRun=EditorialEvaluation.run("local-test-model","local_model_no_rag",snapshotDigest,List.of(changedExpected),List.of(actual));
        check(!run.expectedDigest.equals(changedRun.expectedDigest)&&!EditorialEvaluation.comparable(run,changedRun)
            &&!EditorialEvaluation.currentDataset(run,snapshotDigest,changedRun.expectedDigest),
            "changed expected findings mark metrics stale and prevent direct regression comparison");
        var sameDatasetRun=EditorialEvaluation.run("local-test-model","local_model_no_rag",snapshotDigest,List.of(expected),List.of(actual));
        var changedSnapshotRun=EditorialEvaluation.run("local-test-model","local_model_no_rag","b".repeat(64),List.of(expected),List.of(actual));
        check(EditorialEvaluation.comparable(run,sameDatasetRun)&&!EditorialEvaluation.comparable(run,changedSnapshotRun),
            "direct regression comparisons require matching snapshot and expected-set fingerprints");
        EditorialWorkspaceStore.EvaluationRun missingDigests=new EditorialWorkspaceStore.EvaluationRun();
        check(!EditorialEvaluation.comparable(missingDigests,missingDigests),"missing fingerprints never authorize a direct regression comparison");
        check(run.metrics.truePositive==1&&run.metrics.falsePositive==1&&run.metrics.falseNegative==0,"evaluation records true/false positives and false negatives from observed findings");
        check(run.metrics.precision==0.5&&run.metrics.recall==1.0&&run.metrics.localizationAccuracy==1.0,"precision, recall and exact localization metrics are calculated");
        check(run.metrics.correctionTermCoverage==1.0,"correction coverage uses explicit expected terms as a transparent proxy");

        EditorialWorkspaceStore.EvaluationCase isolated=new EditorialWorkspaceStore.EvaluationCase();
        isolated.id="LAB-1";isolated.name="Copy";isolated.sourcePlanId=plan;isolated.sourcePlanVersion=3;
        isolated.snapshotJson="{\"schemaVersion\":1,\"copy\":true}";isolated.baseDigest="source-digest";isolated.expected.add(expected);isolated.runs.add(run);
        store.saveLab(owner,isolated);
        var loadedLab=store.lab(owner,"LAB-1");
        check(loadedLab!=null&&loadedLab.runs.size()==1&&loadedLab.expected.size()==1,"isolated copy and actual evaluation results are saved for regression");
        check(store.analyses(owner,plan).get(0).findings.get(0).reviewState.equals("EDITED"),"lab persistence does not overwrite the plan review history");
        System.out.println("ALL EDITORIAL WORKSPACE STORE CHECKS PASSED");
    }
}
