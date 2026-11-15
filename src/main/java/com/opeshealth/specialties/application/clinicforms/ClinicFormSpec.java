package com.opeshealth.specialties.application.clinicforms;

import java.util.Map;
import java.util.Set;

/**
 * Static description of one specialty clinic-forms module (Pass 11a, D536): its flag, table, the blueprint form names it accepts and its
 * placeholder role sets (D37). {@code restrictedReadRoles} narrows reads of a sensitive form type further (D539); {@code facilityLevelTypes} are
 * forms about a facility, not a patient (no patient id).
 */
public record ClinicFormSpec(String moduleKey, String flag, String table, String aggregateType, Set<String> formTypes, Set<String> facilityLevelTypes,
                             Set<String> writeRoles, Set<String> readRoles, Map<String, Set<String>> restrictedReadRoles) {
    public ClinicFormSpec {
        formTypes = Set.copyOf(formTypes);
        facilityLevelTypes = Set.copyOf(facilityLevelTypes);
        writeRoles = Set.copyOf(writeRoles);
        readRoles = Set.copyOf(readRoles);
        restrictedReadRoles = Map.copyOf(restrictedReadRoles);
        if (!formTypes.containsAll(facilityLevelTypes) || !formTypes.containsAll(restrictedReadRoles.keySet())) throw new IllegalArgumentException("unknown form type in spec");
    }

    /** Roles allowed to read the given form type. */
    public Set<String> readRolesFor(String formType) { return restrictedReadRoles.getOrDefault(formType, readRoles); }

    /** Form types the given roles may NOT read (filtered out of lists). */
    public Set<String> hiddenTypesFor(Set<String> roles) {
        java.util.Set<String> hidden = new java.util.TreeSet<>();
        restrictedReadRoles.forEach((t, allowed) -> { if (roles.stream().noneMatch(allowed::contains)) hidden.add(t); });
        return hidden;
    }
}
