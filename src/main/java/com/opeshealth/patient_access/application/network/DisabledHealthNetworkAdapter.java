package com.opeshealth.patient_access.application.network;

import java.util.Optional;

/** Default adapter while the OPES Health Network contract is unpublished: not configured, resolves nothing, calls nothing. */
public final class DisabledHealthNetworkAdapter implements HealthNetworkPort {
    @Override public boolean configured() { return false; }
    @Override public Optional<NetworkPatientSummary> resolveHealthId(String healthIdRef, NetworkRequest request) { return Optional.empty(); }
    @Override public Optional<String> fetchSummary(String networkPatientId, NetworkRequest request) { return Optional.empty(); }
}
