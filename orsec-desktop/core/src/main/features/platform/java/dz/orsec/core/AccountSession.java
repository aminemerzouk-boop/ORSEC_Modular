package dz.orsec.core;

import dz.orsec.core.Domain.Role;

import java.util.List;

/** An online-authenticated session; its token is never written to the local cache. */
public record AccountSession(
    String token,
    String accountId,
    String username,
    String displayName,
    SecurityProfile profile,
    Role post,
    List<String> modules,
    String organization,
    String personnelId,
    long expiresAt
) {
    public AccountSession {
        modules = List.copyOf(modules == null ? List.of() : modules);
        organization = organization == null ? "" : organization;
        personnelId = personnelId == null ? "" : personnelId;
    }

    public boolean isHumanitarianPartner() {
        return profile == SecurityProfile.PARTENAIRE_HUMANITAIRE;
    }
}
