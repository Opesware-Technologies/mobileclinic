package com.opeshealth.diagnostics.domain;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * ABO/Rh compatibility for red cell and plasma components, from the published AABB tables. Pure functions, no I/O.
 * Sources: AABB Technical Manual, 21st edition (2023), ABO and Rh compatibility chapters/tables for red cells and plasma; AABB Standards for Blood Banks and
 * Transfusion Services, 33rd edition (2022), compatibility-testing standards. Certification status: pending (docs/CERTIFICATION_REGISTER.md).
 * CLINICAL-RISK: supports, and never replaces, the transfusion service's own procedure; clinician review required. Rh-D-positive red cells for a D-negative recipient is a
 * medical-director decision and is reported as such, never silently allowed.
 */
public final class BloodCompatibility {
    private BloodCompatibility() {}

    public static final String STANDARD = "AABB Technical Manual 21st ed. (2023) ABO/Rh component compatibility; AABB Standards for Blood Banks and Transfusion Services 33rd ed. (2022)";
    public static final String REVIEW = "Clinician review required: transfusion decisions follow the transfusion service's procedure and medical director.";

    public enum Abo { O, A, B, AB }
    public enum Rh { POSITIVE, NEGATIVE }
    public enum Component { RED_CELLS, PLASMA }
    public enum AntibodyScreen { NEGATIVE, POSITIVE, NOT_DONE }
    public enum Decision { ABO_RH_COMPATIBLE, RH_D_MISMATCH_MEDICAL_DIRECTOR_DECISION, ABO_INCOMPATIBLE_DO_NOT_ISSUE, ANTIBODY_WORKUP_REQUIRED, INSUFFICIENT_DATA }

    private static final Map<Abo, Set<Abo>> RED_CELL_DONOR_FOR_RECIPIENT = new EnumMap<>(Abo.class);
    private static final Map<Abo, Set<Abo>> PLASMA_DONOR_FOR_RECIPIENT = new EnumMap<>(Abo.class);
    static {
        // Red cells: the donor red cells must not carry an antigen the recipient's plasma has an antibody against.
        RED_CELL_DONOR_FOR_RECIPIENT.put(Abo.O, EnumSet.of(Abo.O));
        RED_CELL_DONOR_FOR_RECIPIENT.put(Abo.A, EnumSet.of(Abo.A, Abo.O));
        RED_CELL_DONOR_FOR_RECIPIENT.put(Abo.B, EnumSet.of(Abo.B, Abo.O));
        RED_CELL_DONOR_FOR_RECIPIENT.put(Abo.AB, EnumSet.of(Abo.AB, Abo.A, Abo.B, Abo.O));
        // Plasma: the donor plasma must not carry an antibody against an antigen on the recipient's red cells.
        PLASMA_DONOR_FOR_RECIPIENT.put(Abo.O, EnumSet.of(Abo.O, Abo.A, Abo.B, Abo.AB));
        PLASMA_DONOR_FOR_RECIPIENT.put(Abo.A, EnumSet.of(Abo.A, Abo.AB));
        PLASMA_DONOR_FOR_RECIPIENT.put(Abo.B, EnumSet.of(Abo.B, Abo.AB));
        PLASMA_DONOR_FOR_RECIPIENT.put(Abo.AB, EnumSet.of(Abo.AB));
    }

    /** ABO compatibility of a donor unit's group for a recipient group, for the given component. */
    public static boolean aboCompatible(Component component, Abo recipient, Abo donorUnit) {
        return (component == Component.RED_CELLS ? RED_CELL_DONOR_FOR_RECIPIENT : PLASMA_DONOR_FOR_RECIPIENT).get(recipient).contains(donorUnit);
    }

    /** Every donor group acceptable for the recipient (the published table row), in enum order. */
    public static List<Abo> acceptableDonorGroups(Component component, Abo recipient) {
        return List.copyOf((component == Component.RED_CELLS ? RED_CELL_DONOR_FOR_RECIPIENT : PLASMA_DONOR_FOR_RECIPIENT).get(recipient));
    }

    public record Evaluation(Component component, Decision decision, boolean aboCompatible, boolean rhDMismatch, List<Abo> acceptableDonorAboGroups, List<String> reasons, String standard, String review) {}

    /**
     * Decision record helper. {@code recipientGroupConfirmedTwice}: AABB requires two determinations of the recipient ABO/Rh (current sample plus a historical record or a second sample)
     * before ABO/Rh-only (electronic) release; here it is reported, never assumed. Rh is only considered for red cells.
     */
    public static Evaluation evaluate(Component component, Abo recipientAbo, Rh recipientRh, Abo unitAbo, Rh unitRh, AntibodyScreen screen, boolean recipientGroupConfirmedTwice) {
        List<String> why = new ArrayList<>();
        if (component == null || recipientAbo == null || recipientRh == null || unitAbo == null || unitRh == null || screen == null) {
            return new Evaluation(component, Decision.INSUFFICIENT_DATA, false, false, List.of(), List.of("Every group, the component and the antibody screen result are required; nothing is assumed."), STANDARD, REVIEW);
        }
        boolean abo = aboCompatible(component, recipientAbo, unitAbo);
        boolean rhMismatch = component == Component.RED_CELLS && recipientRh == Rh.NEGATIVE && unitRh == Rh.POSITIVE;
        var acceptable = acceptableDonorGroups(component, recipientAbo);
        Decision d;
        if (!abo) { d = Decision.ABO_INCOMPATIBLE_DO_NOT_ISSUE; why.add("Unit ABO group " + unitAbo + " is not acceptable for a group " + recipientAbo + " recipient (" + component + ")."); }
        else if (component == Component.RED_CELLS && screen != AntibodyScreen.NEGATIVE) {
            d = Decision.ANTIBODY_WORKUP_REQUIRED;
            why.add(screen == AntibodyScreen.POSITIVE ? "Antibody screen is positive: antibody identification and antiglobulin crossmatch per the service procedure." : "Antibody screen not done: it is required before red cell release.");
        } else if (rhMismatch) { d = Decision.RH_D_MISMATCH_MEDICAL_DIRECTOR_DECISION; why.add("D-negative recipient and D-positive red cells: only on the transfusion service medical director's decision."); }
        else { d = Decision.ABO_RH_COMPATIBLE; why.add("ABO" + (component == Component.RED_CELLS ? "/Rh" : "") + " compatible per the published table."); }
        if (d == Decision.ABO_RH_COMPATIBLE && component == Component.RED_CELLS && !recipientGroupConfirmedTwice) {
            why.add("Recipient group is not confirmed by two determinations: a serological crossmatch (not ABO/Rh-only release) is needed.");
        }
        return new Evaluation(component, d, abo, rhMismatch, acceptable, why, STANDARD, REVIEW);
    }
}
