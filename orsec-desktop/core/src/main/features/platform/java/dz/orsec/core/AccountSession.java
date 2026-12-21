package dz.orsec.core;

import dz.orsec.core.Domain.Role;

import java.util.ArrayList;
import java.util.List;

/** Online identity carries profile and module assignments only. */
public final class AccountSession {
    public String token = "";
    public String accountId = "";
    public String username = "";
    public String displayName = "";
    public SecurityProfile profile = SecurityProfile.OBSERVATEUR;
    public List<String> modules = new ArrayList<>();
    public String organization = "";
    public String personnelId = "";
    public long expiresAt;

    /** Selected module exists only for a running client request; it is never persisted or sent as an account role. */
    private transient String activeModule = "";

    public AccountSession() { }

    public AccountSession(String token, String accountId, String username, String displayName,
                          SecurityProfile profile, List<String> modules, String organization,
                          String personnelId, long expiresAt) {
        this.token = token;
        this.accountId = accountId;
        this.username = username;
        this.displayName = displayName;
        this.profile = profile;
        this.modules = new ArrayList<>(modules == null ? List.of() : modules);
        this.organization = organization == null ? "" : organization;
        this.personnelId = personnelId == null ? "" : personnelId;
        this.expiresAt = expiresAt;
    }

    public String token() { return token; }
    public String accountId() { return accountId; }
    public String username() { return username; }
    public String displayName() { return displayName; }
    public SecurityProfile profile() { return profile; }
    public List<String> modules() { return List.copyOf(modules == null ? List.of() : modules); }
    public String organization() { return organization == null ? "" : organization; }
    public String personnelId() { return personnelId == null ? "" : personnelId; }
    public long expiresAt() { return expiresAt; }
    public String activeModule() { return activeModule == null ? "" : activeModule; }

    public AccountSession withModuleContext(String moduleCode) {
        String canonical = ModuleCatalog.require(moduleCode).code();
        if (!ModuleCatalog.canOpenModule(this, canonical)) throw new SecurityException("Compte non affecté à ce module.");
        AccountSession copy = new AccountSession(token, accountId, username, displayName, profile,
            modules(), organization, personnelId, expiresAt);
        copy.activeModule = canonical;
        return copy;
    }

    /** Internal adapter for legacy domain validation; derived only from the selected module. */
    Role domainActor() {
        if (activeModule == null || activeModule.isBlank()) throw new SecurityException("Contexte de module manquant.");
        return ModuleCatalog.executionContext(activeModule);
    }

    public boolean isHumanitarianPartner() {
        return profile == SecurityProfile.PARTENAIRE_HUMANITAIRE;
    }
}
