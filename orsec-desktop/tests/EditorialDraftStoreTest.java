package dz.orsec.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
public final class EditorialDraftStoreTest {
    private static int checks;

    private static void check(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
        System.out.println("PASS " + (++checks) + " · " + label);
    }

    private static void rejects(Runnable action, String label) {
        try {
            action.run();
            throw new AssertionError("Expected rejection: " + label);
        } catch (IllegalArgumentException expected) {
            check(true, label);
        }
    }

    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("orsec-editorial-drafts-");
        EditorialDraftStore store = new EditorialDraftStore(root);
        String content = "Responsabilité à confirmer.\nÉquipe · titulaire / suppléant\nRéférences : fiche 06.";

        check(store.load("account-a", "PLAN-A", ModuleCatalog.GENERAL_SECRETARIAT).isEmpty(),
            "a new section has no recovery draft");
        store.save("account-a", "PLAN-A", ModuleCatalog.GENERAL_SECRETARIAT, 3, content);
        EditorialDraftStore.Draft recovered = new EditorialDraftStore(root)
            .load("account-a", "PLAN-A", ModuleCatalog.GENERAL_SECRETARIAT).orElseThrow();
        check(recovered.baseVersion() == 3 && recovered.content().equals(content) && recovered.savedAtEpochMillis() > 0,
            "Unicode and multiline text recover with their original plan version");
        check(store.load("account-b", "PLAN-A", ModuleCatalog.GENERAL_SECRETARIAT).isEmpty(),
            "another account cannot see the local draft");
        check(store.load("account-a", "PLAN-B", ModuleCatalog.GENERAL_SECRETARIAT).isEmpty(),
            "another plan cannot see the local draft");
        check(store.load("account-a", "PLAN-A", ModuleCatalog.TRANSPORT).isEmpty(),
            "another module cannot see the local draft");

        store.save("account-a", "PLAN-A", ModuleCatalog.TRANSPORT, 1, "Texte transport");
        store.clear("account-a", "PLAN-A", ModuleCatalog.GENERAL_SECRETARIAT);
        check(store.load("account-a", "PLAN-A", ModuleCatalog.GENERAL_SECRETARIAT).isEmpty()
            && store.load("account-a", "PLAN-A", ModuleCatalog.TRANSPORT).isPresent(),
            "clearing one section preserves sibling drafts");
        store.clear("account-a", "PLAN-A", ModuleCatalog.TRANSPORT);
        check(store.load("account-a", "PLAN-A", ModuleCatalog.TRANSPORT).isEmpty(),
            "explicitly saved plan content can clear its recovery copy");

        Path corruptFile = root.resolve(Domain.digest("corrupt-account"))
            .resolve(Domain.digest("PLAN-A")).resolve(ModuleCatalog.GENERAL_SECRETARIAT + ".properties");
        Files.createDirectories(corruptFile.getParent());
        Files.writeString(corruptFile, "schemaVersion=" + "\\" + "u00G0\n");
        try {
            store.load("corrupt-account", "PLAN-A", ModuleCatalog.GENERAL_SECRETARIAT);
            throw new AssertionError("Malformed recovery data must be rejected.");
        } catch (IOException expected) {
            check(true, "malformed properties are reported as a recoverable I/O error");
        }

        Path linkedAccount = root.resolve(Domain.digest("linked-account"));
        boolean symlinkCreated;
        try {
            Files.createSymbolicLink(linkedAccount, Files.createTempDirectory("orsec-editorial-outside-"));
            symlinkCreated = true;
        } catch (IOException | UnsupportedOperationException | SecurityException unavailable) {
            symlinkCreated = false;
            System.out.println("SKIP · symlink rejection check unavailable on this file system");
        }
        if (symlinkCreated) {
            try {
                store.load("linked-account", "PLAN-A", ModuleCatalog.GENERAL_SECRETARIAT);
                throw new AssertionError("Symbolic-link directories must not be followed.");
            } catch (IOException expected) {
                check(true, "symbolic-link account directories are rejected");
            }
        }

        rejects(() -> {
            try { store.save("account-a", "PLAN-A", "PC01", 1, "legacy identity"); }
            catch (java.io.IOException error) { throw new AssertionError(error); }
        }, "legacy post identifiers are not accepted as module paths");
        rejects(() -> {
            try { store.save("account-a", "PLAN-A", ModuleCatalog.GENERAL_SECRETARIAT, 1,
                "x".repeat(EditorialDraftStore.MAX_CONTENT_CHARS + 1)); }
            catch (java.io.IOException error) { throw new AssertionError(error); }
        }, "oversized drafts are rejected before writing");
        System.out.println("ALL " + checks + " EDITORIAL DRAFT STORE CHECKS PASSED");
    }
}
