package dz.orsec.core;

import dz.orsec.core.Domain.Record;
import dz.orsec.core.Domain.Role;
import dz.orsec.core.Domain.State;

import java.util.List;
import java.util.Set;

/** Domain rules for the standalone humanitarian coordination module M19. */
public final class HumanitarianModule {
    public static final String TASK_KIND = "HUMANITARIAN_TASK";
    public static final String UPDATE_KIND = "HUMANITARIAN_UPDATE";
    public static final List<String> TASK_STATES = List.of(
        "AFFECTÉE", "ACCEPTÉE", "REFUSÉE", "EN COURS", "TERMINÉE", "ANNULÉE");
    public static final List<String> UPDATE_TYPES = List.of("DISPONIBILITÉ", "STOCK", "DISTRIBUTION");

    private HumanitarianModule() { }

    public static boolean validPartnerUpdate(Record update, State state, String organization, String accountId) {
        if (update == null || !UPDATE_KIND.equals(update.kind) || !"ENREGISTRÉ".equals(update.status)
            || !AccountService.PARTNER_ORGANIZATION.equals(organization)
            || !AccountService.PARTNER_ORGANIZATION.equals(update.f("partnerOrg"))
            || update.f("taskId").isBlank()) return false;
        Record task = state.get(update.f("taskId"));
        if (task == null || !TASK_KIND.equals(task.kind) || !task.f("partnerOrg").equals(organization)
            || Set.of("REFUSÉE", "ANNULÉE").contains(task.status)) return false;
        if (!update.f("reportedByAccount").isBlank() && !update.f("reportedByAccount").equals(accountId)) return false;
        if (!UPDATE_TYPES.contains(update.f("reportType"))) return false;
        int teams = update.intField("teamsAvailable"), volunteers = update.intField("volunteersAvailable");
        int stock = update.intField("stockQuantity"), distributed = update.intField("distributedQuantity");
        if (teams < 0 || volunteers < 0 || stock < 0 || distributed < 0) return false;
        if (update.f("reportType").equals("STOCK") && update.f("stockName").isBlank()) return false;
        if (update.f("reportType").equals("DISTRIBUTION")
            && !Set.of("ACCEPTÉE", "EN COURS", "TERMINÉE").contains(task.status)) return false;
        return true;
    }

    public static boolean validPartnerTransition(Record old, Record next, String organization) {
        if (old == null || next == null || !TASK_KIND.equals(old.kind) || !TASK_KIND.equals(next.kind)
            || !AccountService.PARTNER_ORGANIZATION.equals(organization)
            || !old.f("partnerOrg").equals(organization) || !sameTaskExceptState(old, next)) return false;
        return switch (old.status) {
            case "AFFECTÉE" -> Set.of("ACCEPTÉE", "REFUSÉE").contains(next.status);
            case "ACCEPTÉE" -> Set.of("EN COURS", "TERMINÉE").contains(next.status);
            case "EN COURS" -> next.status.equals("TERMINÉE");
            default -> false;
        };
    }

    private static boolean sameTaskExceptState(Record old, Record next) {
        return old.id.equals(next.id) && old.kind.equals(next.kind) && old.title.equals(next.title)
            && old.owner.equals(next.owner) && old.detail.equals(next.detail) && old.location.equals(next.location)
            && old.number == next.number && old.capacity == next.capacity && old.fields.equals(next.fields);
    }

    public static void validate(State state, Role actorPost, Record proposed, Record old, AccountSession actor) {
        if (TASK_KIND.equals(proposed.kind)) {
            if (actor == null) throw new IllegalArgumentException("Session de compte requise pour la coordination humanitaire.");
            if (actor.profile() == SecurityProfile.PARTENAIRE_HUMANITAIRE) {
                if (old == null || !validPartnerTransition(old, proposed, actor.organization())) {
                    throw new IllegalArgumentException("Le partenaire ne peut modifier que l’état d’une tâche qui lui est attribuée.");
                }
            } else {
                if (actor.profile() != SecurityProfile.RESPONSABLE_CRISE
                    || !Set.of(Role.PC01, Role.PC06).contains(actorPost)) {
                    throw new IllegalArgumentException("La création et la coordination des tâches relèvent de PC01/PC06.");
                }
                if (!proposed.f("partnerOrg").equals(AccountService.PARTNER_ORGANIZATION)
                    || !Set.of("AFFECTÉE", "ACCEPTÉE", "REFUSÉE", "EN COURS", "TERMINÉE", "ANNULÉE").contains(proposed.status)) {
                    throw new IllegalArgumentException("Tâche de coordination humanitaire invalide.");
                }
                if (old == null) {
                    if (!proposed.status.equals("AFFECTÉE") || !proposed.owner.equals(Role.PC06.name())) {
                        throw new IllegalArgumentException("Une tâche partenaire commence affectée au PC06.");
                    }
                } else if (!old.f("partnerOrg").equals(proposed.f("partnerOrg"))) {
                    throw new IllegalArgumentException("Le périmètre du partenaire est immuable.");
                }
            }
        } else if (UPDATE_KIND.equals(proposed.kind)) {
            if (actor == null || actor.profile() != SecurityProfile.PARTENAIRE_HUMANITAIRE || old != null
                || !validPartnerUpdate(proposed, state, actor.organization(), actor.accountId())) {
                throw new IllegalArgumentException("Rapport partenaire ou tâche associée invalide.");
            }
        }
    }
}
