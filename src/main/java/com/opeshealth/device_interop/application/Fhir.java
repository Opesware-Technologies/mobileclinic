package com.opeshealth.device_interop.application;

import com.opeshealth.device_interop.application.DeviceInteropRepository.ImagingRef;
import com.opeshealth.device_interop.application.DeviceInteropRepository.StoredObservation;
import com.opeshealth.device_interop.domain.DicomWeb;
import com.opeshealth.device_interop.domain.InterfaceParseException;
import com.opeshealth.device_interop.domain.VitalObservation;
import com.opeshealth.device_interop.domain.VitalSigns;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * HL7 FHIR R4 (4.0.1) JSON: reads Observations conforming to the Vital Signs profile (http://hl7.org/fhir/R4/vitalsigns.html) and writes
 * Observation, Bundle (searchset) and ImagingStudy resources (http://hl7.org/fhir/R4/imagingstudy.html; DICOM mapping: identifier system urn:dicom:uid, value urn:oid:UID).
 */
public final class Fhir {
    static final JsonMapper JSON = JsonMapper.builder().build();
    private Fhir() {}

    private static String str(JsonNode n, String f) { JsonNode v = n == null ? null : n.get(f); return v != null && v.isString() ? v.asString() : null; }

    private static InterfaceParseException bad(String m) { return new InterfaceParseException(m); }

    private static String refId(JsonNode ref, String type, String what) {
        String r = str(ref, "reference");
        if (r == null || !r.startsWith(type + "/") || r.length() == type.length() + 1 || r.length() > 140) throw bad(what + ".reference must be " + type + "/<id>");
        return r.substring(type.length() + 1);
    }

    private static BigDecimal quantity(JsonNode q, List<String> ucum, String what) {
        if (q == null || !q.isObject()) throw bad(what + " valueQuantity is required");
        JsonNode v = q.get("value");
        if (v == null || !v.isNumber()) throw bad(what + " valueQuantity.value must be a number");
        BigDecimal d = v.decimalValue();
        if (d.signum() < 0 || d.precision() - d.scale() > 12) throw bad(what + " value out of the storable range");
        if (!VitalSigns.UCUM.equals(str(q, "system"))) throw bad(what + " valueQuantity.system must be " + VitalSigns.UCUM + " (vital-signs profile)");
        String code = str(q, "code");
        if (code == null || !ucum.contains(code)) throw bad(what + " valueQuantity.code must be one of " + ucum + " (UCUM)");
        if (q.get("comparator") != null) throw bad(what + " valueQuantity.comparator is not allowed for a device measurement");
        return d;
    }

    private static String loinc(JsonNode code) {
        JsonNode cs = code == null ? null : code.get("coding");
        if (cs == null || !cs.isArray()) throw bad("code.coding is required");
        for (JsonNode c : cs) if (VitalSigns.LOINC.equals(str(c, "system")) && str(c, "code") != null) return str(c, "code");
        throw bad("code.coding needs a LOINC (" + VitalSigns.LOINC + ") coding");
    }

    /** Validates one Observation against the vital-signs profile subset this platform stores. */
    public static VitalObservation readObservation(JsonNode o) {
        if (o == null || !o.isObject() || !"Observation".equals(str(o, "resourceType"))) throw bad("resourceType must be Observation");
        String status = str(o, "status");
        if (status == null || !List.of("preliminary", "final", "amended", "corrected").contains(status)) throw bad("status must be preliminary, final, amended or corrected");
        boolean vital = false;
        JsonNode cats = o.get("category");
        if (cats != null && cats.isArray()) for (JsonNode c : cats) { JsonNode cs = c.get("coding"); if (cs != null && cs.isArray()) for (JsonNode k : cs)
            if (VitalSigns.CATEGORY_SYSTEM.equals(str(k, "system")) && "vital-signs".equals(str(k, "code"))) vital = true; }
        if (!vital) throw bad("category must include " + VitalSigns.CATEGORY_SYSTEM + "#vital-signs");
        String code = loinc(o.get("code"));
        if (!VitalSigns.isObservationCode(code)) throw bad("LOINC " + code + " is not an accepted vital sign (8867-4, 9279-1, 8310-5, 59408-5, 2708-6, 29463-7, 85354-9)");
        String patient = refId(o.get("subject"), "Patient", "subject");
        String device = refId(o.get("device"), "Device", "device");
        String eff = str(o, "effectiveDateTime");
        Instant at;
        try { at = OffsetDateTime.parse(eff).toInstant(); } catch (RuntimeException e) { throw bad("effectiveDateTime must be a full FHIR dateTime with a time zone"); }
        String sys = "", val = null;
        JsonNode ids = o.get("identifier");
        if (ids != null && ids.isArray() && ids.size() > 0) { sys = str(ids.get(0), "system") == null ? "" : str(ids.get(0), "system"); val = str(ids.get(0), "value"); }
        if (val == null) val = str(o, "id");
        if (val == null || val.isBlank() || val.length() > 240 || sys.length() > 240) throw bad("Observation.identifier[0].value (or id) is required, at most 240 characters: it makes ingest idempotent");
        BigDecimal v1, v2 = null;
        String unit;
        if (VitalSigns.BP_PANEL.equals(code)) {
            JsonNode comps = o.get("component");
            JsonNode sy = null, di = null;
            if (comps != null && comps.isArray()) for (JsonNode c : comps) { String cc = loinc(c.get("code")); if (VitalSigns.SYSTOLIC.equals(cc)) sy = c; else if (VitalSigns.DIASTOLIC.equals(cc)) di = c; }
            if (sy == null || di == null) throw bad("blood pressure panel needs systolic (8480-6) and diastolic (8462-4) components");
            v1 = quantity(sy.get("valueQuantity"), List.of("mm[Hg]"), "systolic");
            v2 = quantity(di.get("valueQuantity"), List.of("mm[Hg]"), "diastolic");
            unit = "mm[Hg]";
        } else {
            JsonNode q = o.get("valueQuantity");
            v1 = quantity(q, VitalSigns.SPECS.get(code).ucum(), "Observation");
            unit = str(q, "code");
        }
        return new VitalObservation(sys, val, status, code, v1, v2, unit, at, patient, device);
    }

    private static BigDecimal plain(BigDecimal b) { return new BigDecimal(b.stripTrailingZeros().toPlainString()); }

    private static ObjectNode quantityNode(BigDecimal v, String unit) {
        ObjectNode q = JSON.createObjectNode();
        q.put("value", plain(v)); q.put("unit", unit); q.put("system", VitalSigns.UCUM); q.put("code", unit);
        return q;
    }

    private static ObjectNode coding(String system, String code, String display) {
        ObjectNode c = JSON.createObjectNode();
        c.put("system", system); c.put("code", code);
        if (display != null) c.put("display", display);
        return c;
    }

    public static ObjectNode writeObservation(StoredObservation s) {
        ObjectNode o = JSON.createObjectNode();
        o.put("resourceType", "Observation");
        o.put("id", s.id());
        o.putObject("meta").putArray("profile").add(VitalSigns.PROFILE);
        ObjectNode id = o.putArray("identifier").addObject();
        if (!s.sourceSystem().isEmpty()) id.put("system", s.sourceSystem());
        id.put("value", s.sourceValue());
        o.put("status", s.status());
        o.putArray("category").addObject().putArray("coding").add(coding(VitalSigns.CATEGORY_SYSTEM, "vital-signs", "Vital Signs"));
        o.putObject("code").putArray("coding").add(coding(VitalSigns.LOINC, s.loinc(), VitalSigns.SPECS.get(s.loinc()).display()));
        o.putObject("subject").put("reference", "Patient/" + s.patientId());
        o.put("effectiveDateTime", s.effectiveAt().toString());
        o.putObject("device").put("reference", "Device/" + s.deviceId());
        if (s.value2() != null) {
            ArrayNode cs = o.putArray("component");
            ObjectNode a = cs.addObject(); a.putObject("code").putArray("coding").add(coding(VitalSigns.LOINC, VitalSigns.SYSTOLIC, "Systolic blood pressure")); a.set("valueQuantity", quantityNode(s.value(), s.unit()));
            ObjectNode b = cs.addObject(); b.putObject("code").putArray("coding").add(coding(VitalSigns.LOINC, VitalSigns.DIASTOLIC, "Diastolic blood pressure")); b.set("valueQuantity", quantityNode(s.value2(), s.unit()));
        } else o.set("valueQuantity", quantityNode(s.value(), s.unit()));
        return o;
    }

    /** FHIR Bundle of type searchset; {@code nextCursor} (if any) is carried as the link relation "next" (opaque cursor, not a URL). */
    public static ObjectNode searchset(List<StoredObservation> items, String nextCursor) {
        ObjectNode b = JSON.createObjectNode();
        b.put("resourceType", "Bundle"); b.put("type", "searchset");
        ArrayNode e = b.putArray("entry");
        for (StoredObservation s : items) { ObjectNode en = e.addObject(); en.put("fullUrl", "Observation/" + s.id()); en.set("resource", writeObservation(s)); en.putObject("search").put("mode", "match"); }
        if (nextCursor != null) { ObjectNode l = b.putArray("link").addObject(); l.put("relation", "next"); l.put("url", "?cursor=" + nextCursor); }
        return b;
    }

    /** FHIR R4 ImagingStudy. The DICOMweb service root is a contained Endpoint (connectionType dicom-wado-rs); no image bytes. */
    public static ObjectNode imagingStudy(ImagingRef r) {
        ObjectNode s = JSON.createObjectNode();
        s.put("resourceType", "ImagingStudy");
        s.put("id", r.id());
        ObjectNode ep = s.putArray("contained").addObject();
        ep.put("resourceType", "Endpoint"); ep.put("id", "dicomweb"); ep.put("status", "active");
        ep.set("connectionType", coding("http://terminology.hl7.org/CodeSystem/endpoint-connection-type", "dicom-wado-rs", null));
        ep.putArray("payloadType").addObject().put("text", "DICOM");
        ep.put("address", r.dicomWebBaseUrl());
        ArrayNode ids = s.putArray("identifier");
        ObjectNode uid = ids.addObject(); uid.put("system", DicomWeb.DICOM_UID_SYSTEM); uid.put("value", "urn:oid:" + r.studyInstanceUid());
        if (r.accessionNumber() != null) {
            ObjectNode a = ids.addObject();
            a.putObject("type").putArray("coding").add(coding("http://terminology.hl7.org/CodeSystem/v2-0203", "ACSN", null));
            a.put("value", r.accessionNumber());
        }
        s.put("status", switch (r.status()) { case "registered" -> "registered"; case "available" -> "available"; case "cancelled" -> "cancelled"; default -> "entered-in-error"; });
        ArrayNode mod = s.putArray("modality");
        for (String m : DicomWeb.splitModalities(r.modalities())) mod.add(coding(DicomWeb.DCM_SYSTEM, m.trim(), null));
        s.putObject("subject").put("reference", "Patient/" + r.patientId());
        if (r.startedAt() != null) s.put("started", r.startedAt().toString());
        if (r.numberOfSeries() != null) s.put("numberOfSeries", r.numberOfSeries());
        if (r.numberOfInstances() != null) s.put("numberOfInstances", r.numberOfInstances());
        s.putArray("endpoint").addObject().put("reference", "#dicomweb");
        if (r.description() != null) s.put("description", r.description());
        return s;
    }
}
