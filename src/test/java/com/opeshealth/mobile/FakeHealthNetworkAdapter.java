package com.opeshealth.mobile;

import com.opeshealth.patient_access.application.network.HealthNetworkPort;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/** Test-only OPES Health Network: an in-memory directory of synthetic network patients keyed by healthIdRef; records every request (purpose of use). */
public final class FakeHealthNetworkAdapter implements HealthNetworkPort {
    public final Map<String, NetworkPatientSummary> directory = new ConcurrentHashMap<>();
    public final List<NetworkRequest> requests = new CopyOnWriteArrayList<>();

    @Override public boolean configured() { return true; }

    @Override
    public Optional<NetworkPatientSummary> resolveHealthId(String healthIdRef, NetworkRequest request) {
        requests.add(request);
        return Optional.ofNullable(directory.get(healthIdRef));
    }

    @Override
    public Optional<String> fetchSummary(String networkPatientId, NetworkRequest request) {
        requests.add(request);
        return directory.values().stream().filter(s -> s.networkPatientId().equals(networkPatientId)).findFirst().map(s ->
                "{\"resourceType\":\"Bundle\",\"type\":\"collection\",\"entry\":[{\"resource\":{\"resourceType\":\"Patient\",\"id\":\"" + s.networkPatientId() + "\"}},"
                        + "{\"resource\":{\"resourceType\":\"AllergyIntolerance\"}},{\"resource\":{\"resourceType\":\"Condition\"}},"
                        + "{\"resource\":{\"resourceType\":\"MedicationStatement\"}},{\"resource\":{\"resourceType\":\"Immunization\"}}]}");
    }
}
