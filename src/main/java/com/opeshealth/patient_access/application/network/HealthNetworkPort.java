package com.opeshealth.patient_access.application.network;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Port to the OPES Health Network (cross-facility patient ID and interoperability layer). The network contract is NOT published yet: this interface is what
 * docs/HEALTH_NETWORK.md assumes (FHIR R4, explicit purpose of use, client-credentials or mTLS) and the adapter is replaced once the owner's documentation
 * arrives. Default bean: {@link DisabledHealthNetworkAdapter} (configured() = false). Rules for every implementation:
 * <ul>
 *   <li>every call carries a purpose of use and the requesting tenant/facility/actor; callers audit every call (NFC_RESOLVE);</li>
 *   <li>nothing returned is stored locally unless a clinician explicitly imports it (import is a TODO);</li>
 *   <li>secrets come from the environment only, never from configuration files.</li>
 * </ul>
 */
public interface HealthNetworkPort {
    /** Purposes of use accepted on network reads (HL7 v3 PurposeOfUse TREAT / ETREAT). */
    Set<String> PURPOSES = Set.of("treatment", "emergency");

    /** Who asks and why. facilityId may be null when the caller is not bound to one facility. */
    record NetworkRequest(String tenantId, String facilityId, String actorId, String purposeOfUse) {}

    /** Minimum-necessary banner of a patient known to the network but not registered locally (never stored). */
    record NetworkPatientSummary(String networkPatientId, String displayName, Integer ageYears, String sex, String homeFacilityName, List<String> allergyFlags) {}

    /** false when the network is not configured: callers answer "network not configured" instead of "unknown tag". */
    boolean configured();

    /** Resolves the health ID reference carried by a tag (already signature-verified by the caller) to a network patient. */
    Optional<NetworkPatientSummary> resolveHealthId(String healthIdRef, NetworkRequest request);

    /**
     * FHIR R4 Bundle (type collection: Patient, AllergyIntolerance, Condition, MedicationStatement, Immunization) as JSON, for a network patient.
     * Empty when not configured or unknown. Not exposed over the API yet (TODO once consent rules are documented).
     */
    Optional<String> fetchSummary(String networkPatientId, NetworkRequest request);
}
