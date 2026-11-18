package com.opeshealth.device_interop.domain;

import java.util.List;
import java.util.Map;

/**
 * The FHIR R4 (4.0.1) Vital Signs profile (http://hl7.org/fhir/R4/vitalsigns.html) codes this platform accepts from monitoring devices. LOINC (http://loinc.org)
 * codes and UCUM (http://unitsofmeasure.org) units are those named by the profile; nothing else is accepted, so an unknown code is a rejection, not a guess.
 * No clinical thresholds are defined here: only the permitted code/unit pairs (the data model), never what a value means.
 */
public final class VitalSigns {
    public static final String LOINC = "http://loinc.org";
    public static final String UCUM = "http://unitsofmeasure.org";
    public static final String CATEGORY_SYSTEM = "http://terminology.hl7.org/CodeSystem/observation-category";
    public static final String PROFILE = "http://hl7.org/fhir/StructureDefinition/vitalsigns";
    public static final String BP_PANEL = "85354-9";
    public static final String SYSTOLIC = "8480-6";
    public static final String DIASTOLIC = "8462-4";

    public record Spec(String loinc, String display, List<String> ucum) {}

    public static final Map<String, Spec> SPECS = Map.of(
            "8867-4", new Spec("8867-4", "Heart rate", List.of("/min")),
            "9279-1", new Spec("9279-1", "Respiratory rate", List.of("/min")),
            "8310-5", new Spec("8310-5", "Body temperature", List.of("Cel", "[degF]")),
            "59408-5", new Spec("59408-5", "Oxygen saturation in Arterial blood by Pulse oximetry", List.of("%")),
            "2708-6", new Spec("2708-6", "Oxygen saturation in Arterial blood", List.of("%")),
            "29463-7", new Spec("29463-7", "Body weight", List.of("kg", "g", "[lb_av]")),
            BP_PANEL, new Spec(BP_PANEL, "Blood pressure panel with all children optional", List.of("mm[Hg]")),
            SYSTOLIC, new Spec(SYSTOLIC, "Systolic blood pressure", List.of("mm[Hg]")),
            DIASTOLIC, new Spec(DIASTOLIC, "Diastolic blood pressure", List.of("mm[Hg]")));

    /** The codes a stored observation may carry (the components are stored inside the panel row). */
    public static boolean isObservationCode(String c) { return SPECS.containsKey(c) && !SYSTOLIC.equals(c) && !DIASTOLIC.equals(c); }

    private VitalSigns() {}
}
