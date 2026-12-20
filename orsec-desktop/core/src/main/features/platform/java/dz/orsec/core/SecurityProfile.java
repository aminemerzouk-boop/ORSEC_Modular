package dz.orsec.core;

/** Cahier security profiles are independent of the operational PC post. */
public enum SecurityProfile {
    ADMINISTRATEUR("Administrateur"),
    DIRECTEUR("Directeur"),
    RESPONSABLE_CRISE("Responsable de crise"),
    COORDINATEUR("Coordinateur"),
    OPERATEUR("Opérateur"),
    OBSERVATEUR("Observateur"),
    AUDITEUR("Auditeur"),
    PARTENAIRE_HUMANITAIRE("Partenaire humanitaire");

    private final String label;

    SecurityProfile(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public static SecurityProfile parse(String value) {
        if (value == null) throw new IllegalArgumentException("Profil de sécurité manquant");
        for (SecurityProfile profile : values()) {
            if (profile.name().equalsIgnoreCase(value) || profile.label.equalsIgnoreCase(value)) return profile;
        }
        throw new IllegalArgumentException("Profil de sécurité inconnu");
    }
}
