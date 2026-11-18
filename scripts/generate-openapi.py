#!/usr/bin/env python3
"""Generates openapi/opes-v1.json (OpenAPI 3.1) and docs/events/domain-events-v1.json from one module/resource table.
Field-level schemas are intentionally minimal (id, tenantId, facilityId, version, timestamps, data); each domain-module PR
elaborates its own schemas. No clinical rules, thresholds or prices are defined here."""
import json
import os

MODULES = {
    "patient_access": ["patients", "appointments", "insurance-policies"],
    "outpatient_clinical": ["encounters", "preconsults", "follow-ups"],
    "orders_medication": ["medication-orders", "prescriptions", "dispensations"],
    "diagnostics": ["lab-orders", "radiology-studies"],
    "inpatient_acute": ["admissions", "beds", "nursing-notes"],
    "specialties": ["pregnancy-records", "hiv-program-records"],
    "public_health": ["public-health-alerts"],
    "patient_engagement": ["messages", "sms-logs"],
    "revenue_cycle": ["invoices", "payments"],
    "hospital_operations": ["resources", "bookings", "inventory-items"],
    "workforce": ["staff-shifts"],
    "governance": ["audit-log-entries", "document-templates"],
    "research_ctms": ["pipelines", "licensing-agreements", "scrubbing-logs"],
    "analytics_ai": ["ner-scrub-requests", "ai-decisions"],
}
# Resources whose creation/payment endpoints require Idempotency-Key
IDEMPOTENT = {"payments", "invoices", "dispensations", "medication-orders"}
READ_ONLY = {"audit-log-entries", "ai-decisions"}
# Resources with hand-typed contracts (see typed_patient_access); the generic placeholder is not generated for them.
TYPED = {("patient_access", "patients"), ("patient_access", "insurance-policies"), ("outpatient_clinical", "encounters"), ("outpatient_clinical", "preconsults"), ("outpatient_clinical", "follow-ups"), ("diagnostics", "lab-orders"), ("diagnostics", "radiology-studies"), ("inpatient_acute", "admissions"), ("inpatient_acute", "beds"), ("inpatient_acute", "nursing-notes"), ("revenue_cycle", "invoices"), ("revenue_cycle", "payments"), ("specialties", "pregnancy-records"), ("specialties", "hiv-program-records"), ("public_health", "public-health-alerts"), ("patient_engagement", "messages"), ("patient_engagement", "sms-logs"), ("hospital_operations", "bookings"), ("hospital_operations", "resources"), ("governance", "audit-log-entries"), ("analytics_ai", "ner-scrub-requests"), ("analytics_ai", "ai-decisions"), ("research_ctms", "licensing-agreements"), ("research_ctms", "pipelines"), ("research_ctms", "scrubbing-logs"), ("workforce", "staff-shifts"), ("workforce", "staff-credentials")}



# Register modules (D650): (flag/tag key, blueprint number, path, product, [(formKey, flow-or-None)])
REGISTER_MODULES = [
    ("data_master", 83, "data-master", "platform-governance", [("generic", None)]),
    ("clinical_media", 100, "clinical-media", "clinical-records", [("capture_log", None), ("access_disclosure_log", None)]),
    ("health_information_mgmt", 79, "health-information-mgmt", "platform-governance", [("record_request_chart_tracer", ["requested", "tracked_out", "tracked_in"]), ("record_amendment_request", None), ("completeness_audit", None), ("retention_destruction_certificate", None)]),
    ("long_term_care", 96, "long-term-care", "clinical-records", [("resident_admission_assessment", None), ("resident_care_plan_review", None), ("adl_chart", None), ("family_visit_log", None)]),
    ('school_health', 97, 'school-health', 'clinical-records', [('student_health_screening', None), ('school_clinic_visit_log', None), ('student_immunisation_record', None), ('parent_notification_referral_letter', None)]),
    ('correctional_health', 98, 'correctional-health', 'clinical-records', [('inmate_intake_screening', None), ('sick_call_request', None), ('supervised_medication_log', None), ('medical_clearance_transfer_court', None)]),
    ('committees_policies', 77, 'committees-policies', 'platform-governance', [('committee_minutes', None), ('policy_sop_approval', ['draft', 'review', 'approved', 'published'])]),
    ('patient_relations', 80, 'patient-relations', 'clinical-records', [('grievance_complaint_feedback', ['received', 'acknowledged', 'investigated', 'response', 'closed']), ('interpreter_request_refusal', None), ('charity_care_application', None), ('safeguarding_report', None), ('social_work_discharge_assessment', None), ('chaplaincy_visit_request', None)]),
    ('infection_control', 75, 'infection-control', 'clinical-records', [('hai_log', ['identified', 'confirmed', 'reported']), ('clabsi_bundle_checklist', None), ('ssi_surveillance', None), ('hand_hygiene_ppe_audit', None), ('needle_stick_exposure_report', None), ('isolation_precaution_entry_log', None)]),
    ('medico_legal_roi', 78, 'medico-legal-roi', 'clinical-records', [('roi_request_fee_invoice', ['requested', 'authority_checked', 'approved', 'redacted', 'released']), ('subpoena_court_order_log', None), ('police_case_documentation', None)]),
    ('document_services', 93, 'document-services', 'platform-governance', [('generic', None)]),
    ('vigilance', 99, 'vigilance', 'clinical-records', [('adr_report', ['reported', 'assessed', 'causality_assessed', 'submitted']), ('adr_authority_notification', None), ('device_incident_report', None), ('product_recall_quarantine', None)]),
    ('analytics_bi', 82, 'analytics-bi', 'analytics-ai', [('generic', None)]),
]


# MODC-BEGIN
MODULES_C = [
    ("biomedical_equipment", 59, "biomedical-equipment", "resource-scheduling", [("equipment_registry_record", None), ("preventive_maintenance_schedule", None), ("calibration_record", None), ("breakdown_ticket", ["reported", "triaged", "repaired", "back_in_service"])]),
    ("inventory_procurement", 58, "inventory-procurement", "resource-scheduling", [("supplier_record", None), ("requisition", ["requested", "approved", "quoted", "ordered", "goods_received"]), ("purchase_order", ["draft", "approved", "sent", "received", "closed"]), ("reorder_level", None)]),
    ("linen_laundry", 63, "linen-laundry", "resource-scheduling", [("linen_count_sheet", ["collected", "counted", "washed", "returned", "stock_updated"])]),
    ("housekeeping", 61, "housekeeping", "resource-scheduling", [("cleaning_request", ["requested", "assigned", "cleaned", "inspected", "available"]), ("terminal_cleaning_signoff", None)]),
    ("cssd", 60, "cssd", "resource-scheduling", [("sterilisation_cycle_log", None), ("tray_count_defect_tag", None)]),
    ("budgeting_treasury_assets", 56, "budgeting-treasury-assets", "platform-governance", [("generic", None)]),
    ("charity_donor_grants", 57, "charity-donor-grants", "platform-governance", [("generic", None)]),
    ("clinical_coding_cdi", 54, "clinical-coding-cdi", "platform-governance", [("generic", None)]),
    ("contact_centre", 49, "contact-centre", "clinical-records", [("generic", None)]),
    ("chw_mobile", 44, "chw-mobile", "public-health-surveillance", [("chw_field_form", None), ("household_registration", None), ("verbal_autopsy", None)]),
    ("immunisation_cold_chain", 43, "immunisation-cold-chain", "public-health-surveillance", [("vaccination_register", None), ("vaccine_stock_wastage_ledger", None), ("international_vaccination_certificate", None), ("fridge_temperature_log", None)]),
    ("dermatology_wound_care", 35, "dermatology-wound-care", "clinical-records", [("body_map_lesion", None), ("burn_surface_area_chart", None), ("wound_dressing_chart", None), ("hbot_dive_pressure_log", None)]),
    ("sports_pain_integrative", 37, "sports-pain-integrative", "clinical-records", [("scat5_concussion", None), ("diabetic_foot_screening", None), ("spinal_manipulation_record", None), ("chronic_pain_body_diagram", None), ("opioid_risk_agreement", None), ("acupuncture_needle_chart", None), ("herbal_formulation_sheet", None)]),
    ("occupational_health", 40, "occupational-health", "clinical-records", [("pre_employment_exam", None), ("workers_comp_claim", None), ("periodic_workplace_screening", None)]),
    ("fertility_ivf", 36, "fertility-ivf", "clinical-records", [("stimulation_follicle_sheet", None), ("semen_analysis_report", None), ("embryo_grading_transfer", None), ("cryopreservation_consent", None), ("gamete_disposal_consent", None)]),
    ("forensic_medico_legal", 41, "forensic-medico-legal", "clinical-records", [("medico_legal_injury_report", None), ("safe_kit_form", None), ("chain_of_custody_specimen", None)]),
    ("transplant_management", 38, "transplant-management", "clinical-records", [("transplant_compatibility_checklist", None), ("post_transplant_followup", None)]),
    ("clinical_nutrition", 34, "clinical-nutrition", "clinical-records", [("must_nutritional_assessment", None), ("enteral_parenteral_order_sheet", None), ("diet_order_to_kitchen", None), ("dysphagia_bedside_evaluation", None)]),
    ("home_health_palliative", 39, "home-health-palliative", "clinical-records", [("caregiver_visit_gps_log", None), ("caregiver_task_checklist", None), ("hospice_care_plan", None), ("bereavement_followup", None)]),
    ("dietary_food_services", 62, "dietary-food-services", "resource-scheduling", [("meal_service_record", ["diet_order", "meal_plan", "production", "delivered", "intake_noted"])]),
]
# MODC-END

MODC_KEYS = [m[0] for m in MODULES_C]


def pascal(s):
    return "".join(p.capitalize() for p in s.replace("_", "-").split("-"))


def singular(s):
    return s[:-3] + "y" if s.endswith("ies") else s[:-1] if s.endswith("s") else s


def ref(n):
    return {"$ref": f"#/components/schemas/{n}"}


def jbody(n):
    return {"required": True, "content": {"application/json": {"schema": ref(n)}}}


def jok(code, desc, schema):
    return {code: {"description": desc, "content": {"application/json": {"schema": schema}}}}


def typed_patient_access(paths, schemas):
    """Typed patient_access contract (Pass 3A-1c). Source of truth for PatientAccessDtos; flag api.patient_access (default OFF)."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    coords = {"type": "object", "required": ["lat", "lng"], "properties": {"lat": s_("number", minimum=-90, maximum=90), "lng": s_("number", minimum=-180, maximum=180)}}
    pat_props = {
        "facilityId": nul("string", description="Registering site; null = organisation-wide"),
        "nationalHealthId": nul("string", description="Cameroon INS (MINSANTE)"),
        "fullName": s_("string", minLength=1), "age": s_("integer", minimum=0, maximum=150),
        "gender": s_("string", enum=["male", "female", "other"]), "phone": s_("string", minLength=1), "village": s_("string", minLength=1),
        "region": nul("string"), "healthDistrict": nul("string"), "coordinates": {"oneOf": [coords, {"type": "null"}]},
        "emergencyContact": nul("string"), "knownAllergies": {"type": "array", "items": s_("string", minLength=1)},
        "chronicConditions": {"type": "array", "items": s_("string", minLength=1)},
        "preferredLanguage": {"type": ["string", "null"], "enum": ["en", "fr", "es", "pidgin", "fulfulde", None]},
    }
    schemas["PatientInput"] = {"type": "object", "required": ["facilityId", "fullName", "age", "gender", "phone", "village"], "properties": pat_props}
    schemas["Patient"] = {"type": "object", "required": ["id", "clinicNumber", "fullName", "age", "gender", "phone", "village", "registeredAt", "version"],
                          "properties": {"id": s_("string"), "clinicNumber": s_("string", description="Starts with the facility prefix (default MC); admin-editable"),
                                         "registeredAt": s_("string", format="date-time"), "version": s_("integer", format="int64"), **{k: v for k, v in pat_props.items()}}}
    schemas["AgeBracketStats"] = {"type": "object", "required": ["total", "pediatric", "adult", "geriatric"], "description": "Counts per age bracket, as offlineSqlEngine.getAgeBracketStats (D1540); total = pediatric + adult + geriatric", "properties": {
        "total": s_("integer"), "pediatric": s_("integer", description="age < 15"), "adult": s_("integer", description="age 15-64"), "geriatric": s_("integer", description="age >= 65")}}
    schemas["PatientPage"] = {"type": "object", "required": ["items"], "properties": {"items": {"type": "array", "items": ref("Patient")}, "nextCursor": nul("string")}}
    schemas["ArchiveRequest"] = {"type": "object", "required": ["reason"], "properties": {"reason": s_("string", minLength=1, maxLength=500)}}
    schemas["ClinicNumberRequest"] = {"type": "object", "required": ["clinicNumber", "reason"], "properties": {
        "clinicNumber": s_("string", maxLength=40, description="Must start with the facility prefix followed by '-'; unique per facility"), "reason": s_("string", minLength=1)}}
    schemas["Numbering"] = {"type": "object", "required": ["prefix", "start"], "properties": {"prefix": s_("string", pattern="^[A-Z0-9]{1,10}$"), "start": s_("integer", format="int64", minimum=0)}}
    schemas["NumberingRequest"] = {"type": "object", "required": ["prefix"], "properties": {"prefix": s_("string", pattern="^[A-Z0-9]{1,10}$"),
                                                                                          "start": nul("integer", format="int64", description="Only changeable before the first number of that facility is issued")}}
    providers = ["CNPS", "AXA Mansard", "Orange Assurance", "MTN Save", "Allianz", "NSIA", "Chanas"]
    pol_props = {"patientId": s_("string"), "provider": s_("string", enum=providers), "policyNumber": s_("string", minLength=1), "groupNumber": nul("string"),
                 "expiryDate": s_("string", format="date"), "coverageLevel": s_("string", enum=["Standard", "Premium", "VIP"]),
                 "status": s_("string", enum=["active", "expired", "suspended", "pending_verification"])}
    schemas["InsurancePolicyInput"] = {"type": "object", "required": ["patientId", "provider", "policyNumber", "expiryDate", "coverageLevel", "status"], "properties": pol_props}
    schemas["InsurancePolicy"] = {"type": "object", "required": ["id", "patientId", "provider", "policyNumber", "expiryDate", "coverageLevel", "status", "version"],
                                  "properties": {"id": s_("string"), "facilityId": nul("string"), "lastVerifiedAt": nul("string", format="date-time"), "version": s_("integer", format="int64"), **pol_props}}
    schemas["VerifyRequest"] = {"type": "object", "properties": {"offlineOverrideReason": nul("string", description="Manual paper-certificate verification; a non-blank reason is mandatory. Omit to ask the insurer.")}}
    schemas["InsurancePolicyPage"] = {"type": "object", "required": ["items"], "properties": {"items": {"type": "array", "items": ref("InsurancePolicy")}, "nextCursor": nul("string")}}
    schemas["InsuranceVerificationPage"] = {"type": "object", "required": ["items"], "properties": {"items": {"type": "array", "items": ref("InsuranceVerification")}, "nextCursor": nul("string")}}
    schemas["InsuranceVerification"] = {"type": "object", "required": ["id", "policyId", "timestamp", "status", "message", "verifiedBy", "isOfflineOverride"], "properties": {
        "id": s_("string"), "policyId": s_("string"), "timestamp": s_("string", format="date-time"), "status": s_("string", enum=["verified", "denied", "error"]),
        "message": s_("string"), "verifiedBy": s_("string", description="Authenticated actor, never client-supplied"), "isOfflineOverride": s_("boolean")}}
    err = {"default": {"$ref": "#/components/responses/Problem"}}
    tag, prod = ["patient_access"], "patient-health-id"
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("string"), "description": "Record version (optimistic concurrency)"}
    base = "/api/v1/patient-access/patients"
    paths[base] = {
        "get": {"tags": tag, "operationId": "listPatients", "x-opes-product": prod, "parameters": [
            {"name": "q", "in": "query", "schema": s_("string"), "description": "Case-insensitive substring over name, clinic number, national id, id, village, district, phone"},
            {"name": "ageBracket", "in": "query", "schema": s_("string", enum=["all", "pediatric", "adult", "geriatric"]), "description": "pediatric <15, adult 15-64, geriatric >=65"},
            {"name": "includeArchived", "in": "query", "schema": s_("boolean", default=False)}, {"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}],
            "responses": {**jok("200", "Page", ref("PatientPage")), **err}},
        "post": {"tags": tag, "operationId": "registerPatient", "x-opes-product": prod, "parameters": [idp], "requestBody": jbody("PatientInput"),
                 "responses": {**jok("201", "Registered", ref("Patient")), "400": {"$ref": "#/components/responses/Problem"}, "409": {"$ref": "#/components/responses/Problem"}, **err}}}
    nb = "/api/v1/patient-access/numbering/{id}"
    nid = {"name": "id", "in": "path", "required": True, "schema": s_("string"), "description": "Facility id, or 'default' for the tenant default"}
    paths[nb] = {
        "get": {"tags": tag, "operationId": "getPatientNumbering", "x-opes-product": prod, "parameters": [nid], "responses": {**jok("200", "Numbering", ref("Numbering")), **err}},
        "put": {"tags": tag, "operationId": "updatePatientNumbering", "x-opes-product": prod, "description": "Admin only.", "parameters": [nid], "requestBody": jbody("NumberingRequest"),
                "responses": {**jok("200", "Updated", ref("Numbering")), "403": {"$ref": "#/components/responses/Problem"}, **err}}}
    paths[base + "/age-bracket-stats"] = {"get": {"tags": tag, "operationId": "getPatientAgeBracketStats", "x-opes-product": prod,
        "description": "Patient counts per age bracket over the caller's facility scope (the patient directory header numbers).",
        "parameters": [{"name": "includeArchived", "in": "query", "schema": s_("boolean", default=False)}],
        "responses": {**jok("200", "Counts", ref("AgeBracketStats")), **err}}}
    paths[base + "/{id}"] = {
        "get": {"tags": tag, "operationId": "getPatient", "x-opes-product": prod, "parameters": [pid], "responses": {**jok("200", "OK", ref("Patient")), "404": {"$ref": "#/components/responses/Problem"}, **err}},
        "put": {"tags": tag, "operationId": "updatePatient", "x-opes-product": prod, "parameters": [pid, ifm], "requestBody": jbody("PatientInput"),
                "responses": {**jok("200", "Updated", ref("Patient")), "412": {"$ref": "#/components/responses/Problem"}, **err}}}
    paths[base + "/{id}/archive"] = {"post": {"tags": tag, "operationId": "archivePatient", "x-opes-product": prod, "description": "Replaces hard delete; the record is kept.",
                                              "parameters": [pid], "requestBody": jbody("ArchiveRequest"), "responses": {"204": {"description": "Archived"}, **err}}}
    paths[base + "/{id}/clinic-number"] = {"put": {"tags": tag, "operationId": "changePatientClinicNumber", "x-opes-product": prod, "description": "Admin only; audited with reason.",
                                                   "parameters": [pid, ifm], "requestBody": jbody("ClinicNumberRequest"),
                                                   "responses": {**jok("200", "Updated", ref("Patient")), "403": {"$ref": "#/components/responses/Problem"}, "412": {"$ref": "#/components/responses/Problem"}, **err}}}
    schemas["MigrationRequest"] = {"type": "object", "required": ["facilityId", "data"], "properties": {
        "facilityId": s_("string", description="Facility the exported browser data belongs to"), "dryRun": s_("boolean", default=False, description="Validate and report only; writes nothing"),
        "data": {"type": "object", "description": "The browser export (offlineDb.exportJson()); only patients, policies and verificationLogs are read, other keys are ignored", "additionalProperties": True,
                 "properties": {"patients": {"type": "array", "maxItems": 10000, "items": {"type": "object"}}, "policies": {"type": "array", "maxItems": 10000, "items": {"type": "object"}},
                                "verificationLogs": {"type": "array", "maxItems": 10000, "items": {"type": "object"}}}}}}
    schemas["MigrationEntityReport"] = {"type": "object", "required": ["entity", "source", "imported", "skippedExisting", "rejected", "sourceChecksum", "targetChecksum", "checksumMatch"], "properties": {
        "entity": s_("string", enum=["patients", "policies", "verificationLogs"]), "source": s_("integer"), "imported": s_("integer"), "skippedExisting": s_("integer"), "rejected": s_("integer"),
        "rejections": {"type": "array", "items": {"type": "object", "properties": {"id": nul("string"), "reason": s_("string")}}, "description": "First 200"},
        "sourceChecksum": s_("string", description="Order-independent SHA-256 over the accepted source records"), "targetChecksum": s_("string", description="Same checksum recomputed from the database"), "checksumMatch": s_("boolean")}}
    schemas["MigrationReport"] = {"type": "object", "required": ["runId", "dryRun", "facilityId", "entities", "reconciled"], "properties": {
        "runId": s_("string"), "dryRun": s_("boolean"), "facilityId": s_("string"), "entities": {"type": "array", "items": ref("MigrationEntityReport")},
        "reconciled": s_("boolean", description="True when every entity's counts add up and source and target checksums match")}}
    paths["/api/v1/patient-access/migrations"] = {"post": {"tags": tag, "operationId": "runPatientAccessMigration", "x-opes-product": prod,
        "description": "Admin only. Idempotent: existing ids are skipped, never overwritten; legacy clinic numbers and registration times are preserved. Each run is audited.",
        "requestBody": jbody("MigrationRequest"), "responses": {**jok("200", "Reconciliation report", ref("MigrationReport")), "403": {"$ref": "#/components/responses/Problem"}, **err}}}
    ip = "/api/v1/patient-access/insurance-policies"
    iprod = "billing-claims"
    paths[ip] = {
        "get": {"tags": tag, "operationId": "listInsurancePolicies", "x-opes-product": iprod, "parameters": [{"name": "patientId", "in": "query", "required": True, "schema": s_("string")}, {"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}],
                "responses": {**jok("200", "Page of the patient's policies", ref("InsurancePolicyPage")), **err}},
        "post": {"tags": tag, "operationId": "enrollInsurancePolicy", "x-opes-product": iprod, "parameters": [idp], "requestBody": jbody("InsurancePolicyInput"),
                 "responses": {**jok("201", "Enrolled", ref("InsurancePolicy")), "400": {"$ref": "#/components/responses/Problem"}, "409": {"$ref": "#/components/responses/Problem"}, **err}}}
    paths[ip + "/{id}"] = {"get": {"tags": tag, "operationId": "getInsurancePolicy", "x-opes-product": iprod, "parameters": [pid],
                                   "responses": {**jok("200", "OK", ref("InsurancePolicy")), "404": {"$ref": "#/components/responses/Problem"}, **err}}}
    paths[ip + "/{id}/verify"] = {"post": {"tags": tag, "operationId": "verifyInsurancePolicy", "x-opes-product": iprod,
                                           "description": "Without an insurer integration the result is 'error' (never an invented success); manual override needs a reason.",
                                           "parameters": [pid], "requestBody": {"required": False, "content": {"application/json": {"schema": ref("VerifyRequest")}}},
                                           "responses": {**jok("200", "Verification recorded", ref("InsuranceVerification")), "400": {"$ref": "#/components/responses/Problem"}, **err}}}
    paths[ip + "/{id}/verifications"] = {"get": {"tags": tag, "operationId": "listInsuranceVerifications", "x-opes-product": iprod, "parameters": [pid, {"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}],
                                                 "responses": {**jok("200", "Page, newest first", ref("InsuranceVerificationPage")), **err}}}


def typed_outpatient_clinical(paths, schemas):
    """Typed outpatient_clinical contract (Pass 3A-2b). Flag api.outpatient_clinical (default OFF). CLINICAL-RISK: triage/decision support await clinical sign-off."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    num = nul("number", minimum=0)
    vit_props = {k: num for k in ["systolicBp", "diastolicBp", "heartRate", "respiratoryRate", "temperatureC", "spO2Percent", "bloodGlucoseMgDl", "weightKg"]}
    schemas["Vitals"] = {"type": "object", "description": "null = not recorded; values must be non-negative", "properties": vit_props}
    acuity = s_("string", enum=["emergency", "urgent", "routine"])
    schemas["TriageRequest"] = {"type": "object", "required": ["patientId", "reasonForVisit", "durationValue", "durationUnit", "tookPriorMedication", "painScore"], "properties": {
        "patientId": s_("string"), "reasonForVisit": s_("string", minLength=1), "symptoms": arr(s_("string", minLength=1)), "symptomNotes": nul("string"), "durationValue": s_("integer", minimum=0),
        "durationUnit": s_("string", enum=["hours", "days", "weeks", "months"]), "tookPriorMedication": s_("boolean"), "priorMedicationDetails": nul("string"),
        "painScore": s_("integer", minimum=0, maximum=10), "vitals": {"oneOf": [ref("Vitals"), {"type": "null"}], "description": "Acuity is computed by the server; it is never accepted from the client"}}}
    schemas["TriageScore"] = {"type": "object", "required": ["score", "acuity", "label", "triggers", "rationale", "recommendedAction"], "properties": {
        "score": s_("integer"), "acuity": acuity, "label": s_("string"), "triggers": arr(s_("string")), "rationale": s_("string"), "recommendedAction": s_("string")}}
    schemas["ClinicalAlert"] = {"type": "object", "required": ["type", "severity", "title", "message", "recommendation", "triggeredBy"], "properties": {
        "type": s_("string", enum=["sepsis", "dehydration", "hypoxia", "hyperglycemia", "hypertension"]), "severity": s_("string", enum=["warning", "critical"]), "title": s_("string"),
        "message": s_("string"), "recommendation": s_("string"), "triggeredBy": arr(s_("string"))}}
    schemas["Preconsult"] = {"type": "object", "required": ["id", "patientId", "patientName", "clinicNumber", "reasonForVisit", "symptoms", "triageAcuity", "status", "createdAt"], "properties": {
        "id": s_("string"), "facilityId": nul("string"), "patientId": s_("string"), "patientName": s_("string"), "clinicNumber": s_("string"), "reasonForVisit": s_("string"), "symptoms": arr(s_("string")),
        "symptomNotes": nul("string"), "durationValue": s_("integer"), "durationUnit": s_("string", enum=["hours", "days", "weeks", "months"]), "tookPriorMedication": s_("boolean"),
        "priorMedicationDetails": nul("string"), "painScore": s_("integer"), "triageAcuity": acuity, "status": s_("string", enum=["waiting", "completed"]), "createdAt": s_("string", format="date-time")}}
    schemas["TriageVitals"] = {"type": ["object", "null"], "properties": {"id": s_("string"), "recordedBy": s_("string"), "recordedAt": s_("string", format="date-time"), "acuity": acuity, "vitals": ref("Vitals")}}
    schemas["TriageOutcome"] = {"type": "object", "required": ["preconsult", "score", "alerts"], "properties": {"preconsult": ref("Preconsult"), "vitals": ref("TriageVitals"), "score": ref("TriageScore"), "alerts": arr(ref("ClinicalAlert"))}}
    schemas["QueueEntry"] = {"type": "object", "required": ["preconsult"], "properties": {"preconsult": ref("Preconsult"), "latestVitals": ref("TriageVitals")}}
    schemas["QueuePage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("QueueEntry")), "nextCursor": nul("string")}}
    schemas["AlertRequest"] = {"type": "object", "required": ["vitals"], "properties": {"vitals": ref("Vitals"), "age": nul("integer", description="Defaults to 30 as in the TypeScript app")}}
    schemas["AlertList"] = {"type": "object", "required": ["alerts"], "properties": {"alerts": arr(ref("ClinicalAlert"))}}
    rx = {"type": "object", "required": ["medicationId", "medicationName", "dosage", "frequency", "durationDays", "quantityDispensed", "instructions"], "properties": {
        "medicationId": s_("string", pattern="^[A-Za-z0-9_-]{1,120}$"), "medicationName": s_("string", minLength=1), "dosage": s_("string"), "frequency": s_("string"), "durationDays": s_("integer", minimum=0),
        "quantityDispensed": s_("integer", minimum=0), "instructions": s_("string")}}
    lab = {"type": "object", "required": ["testName", "result", "conductedAt"], "properties": {"testName": s_("string", minLength=1), "result": s_("string"), "conductedAt": s_("string", format="date-time"), "notes": nul("string")}}
    schemas["PrescribedItem"] = rx
    schemas["LabTest"] = lab
    enc_common = {"patientId": s_("string"), "preconsultId": nul("string"), "clinicianName": s_("string", minLength=1), "clinicianRole": s_("string", enum=["doctor", "nurse"]), "chiefComplaint": s_("string", minLength=1),
                  "examinationNotes": s_("string"), "primaryDiagnosis": s_("string", minLength=1), "secondaryDiagnosis": nul("string"), "vitals": {"oneOf": [ref("Vitals"), {"type": "null"}]},
                  "labTests": arr(ref("LabTest")), "prescriptions": arr(ref("PrescribedItem")), "followUpRequired": s_("boolean"), "followUpDate": nul("string", format="date", description="Required when followUpRequired"),
                  "followUpReason": nul("string"), "encounterNotes": nul("string")}
    schemas["EncounterRequest"] = {"type": "object", "required": ["patientId", "clinicianName", "clinicianRole", "chiefComplaint", "examinationNotes", "primaryDiagnosis", "followUpRequired"], "properties": enc_common}
    schemas["Encounter"] = {"type": "object", "required": ["id", "patientId", "patientName", "clinicNumber", "date", "createdAt"], "properties": {
        "id": s_("string"), "facilityId": nul("string"), "patientName": s_("string"), "clinicNumber": s_("string"), "date": s_("string", format="date"), "createdAt": s_("string", format="date-time"), **enc_common}}
    schemas["EncounterPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("Encounter")), "nextCursor": nul("string")}}
    fu_status = s_("string", enum=["pending", "contacted", "resolved", "requires_visit"])
    schemas["FollowUpNote"] = {"type": "object", "properties": {"text": s_("string"), "notedBy": s_("string"), "notedAt": s_("string", format="date-time")}}
    schemas["FollowUp"] = {"type": "object", "required": ["id", "patientId", "patientName", "patientPhone", "origin", "dueDate", "reason", "assignedStaff", "status", "version"], "properties": {
        "id": s_("string"), "facilityId": nul("string"), "patientId": s_("string"), "patientName": s_("string"), "patientPhone": s_("string"), "encounterId": nul("string", description="null for bulk campaigns"),
        "origin": s_("string", enum=["encounter", "bulk"]), "dueDate": s_("string", format="date"), "reason": s_("string"), "assignedStaff": s_("string"), "status": fu_status,
        "lastContactedAt": nul("string", format="date-time"), "notes": arr(ref("FollowUpNote")), "version": s_("integer", format="int64")}}
    schemas["FollowUpPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("FollowUp")), "nextCursor": nul("string")}}
    schemas["EncounterRecorded"] = {"type": "object", "required": ["encounter", "closedVisits"], "properties": {"encounter": ref("Encounter"), "followUp": {"oneOf": [ref("FollowUp"), {"type": "null"}]},
                                                                                               "closedVisits": s_("integer", description="Waiting triage visits of the patient completed by this encounter")}}
    schemas["FollowUpStatusRequest"] = {"type": "object", "required": ["status"], "properties": {"status": fu_status, "note": nul("string")}}
    schemas["FollowUpBulkRequest"] = {"type": "object", "required": ["patientIds", "dueDate", "reason", "assignedStaff"], "properties": {
        "patientIds": {"type": "array", "maxItems": 500, "items": s_("string")}, "dueDate": s_("string", format="date"), "reason": s_("string", minLength=1), "assignedStaff": s_("string", minLength=1),
        "groupName": nul("string"), "note": nul("string")}}
    schemas["FollowUpBulkResult"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("FollowUp"))}}
    err = {"default": {"$ref": "#/components/responses/Problem"}}
    bad = {"400": {"$ref": "#/components/responses/Problem"}}
    tag, prod = ["outpatient_clinical"], "clinical-records"
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    base = "/api/v1/outpatient-clinical"
    paths[base + "/preconsults"] = {
        "get": {"tags": tag, "operationId": "listWaitingPreconsults", "x-opes-product": prod, "description": "Waiting triage queue, newest first, with each visit's latest vitals.",
                "parameters": [{"name": "q", "in": "query", "schema": s_("string"), "description": "Case-insensitive substring over patient name, clinic number, patient id, id, reason, symptoms"}] + cl,
                "responses": {**jok("200", "Page", ref("QueuePage")), **err}},
        "post": {"tags": tag, "operationId": "recordTriage", "x-opes-product": prod, "description": "CLINICAL-RISK. Acuity (BR-001) and alerts (BR-002) are computed by the server.", "parameters": [idp],
                 "requestBody": jbody("TriageRequest"), "responses": {**jok("201", "Recorded", ref("TriageOutcome")), **bad, "403": {"$ref": "#/components/responses/Problem"}, "409": {"$ref": "#/components/responses/Problem"}, **err}}}
    paths[base + "/decision-support/alerts"] = {"post": {"tags": tag, "operationId": "evaluateClinicalAlerts", "x-opes-product": prod, "description": "CLINICAL-RISK. Stateless; nothing is stored.",
        "requestBody": jbody("AlertRequest"), "responses": {**jok("200", "Alerts raised by the vitals", ref("AlertList")), **bad, **err}}}
    paths[base + "/encounters"] = {
        "get": {"tags": tag, "operationId": "listPatientEncounters", "x-opes-product": prod, "parameters": [{"name": "patientId", "in": "query", "required": True, "schema": s_("string")}] + cl,
                "responses": {**jok("200", "Newest first", ref("EncounterPage")), **err}},
        "post": {"tags": tag, "operationId": "recordEncounter", "x-opes-product": prod, "description": "CLINICAL-RISK. One transaction: encounter + prescriptions + lab tests, optional follow-up, closes the patient's waiting visits, publishes encounter.recorded (stock deduction is done by orders_medication).",
                 "parameters": [idp], "requestBody": jbody("EncounterRequest"), "responses": {**jok("201", "Recorded", ref("EncounterRecorded")), **bad, "403": {"$ref": "#/components/responses/Problem"}, "409": {"$ref": "#/components/responses/Problem"}, **err}}}
    schemas["VitalsHistoryPoint"] = {"type": "object", "required": ["source", "id", "patientId", "recordedAt", "vitals"], "properties": {
        "source": s_("string", enum=["triage", "encounter"], description="triage = pre-consult triage vitals; encounter = vitals taken at the consultation (nurse or doctor, see recordedByRole)"),
        "id": s_("string"), "facilityId": nul("string"), "patientId": s_("string"), "recordedBy": s_("string"), "recordedByRole": s_("string", description="triage, doctor or nurse"),
        "recordedAt": s_("string", format="date-time"), "vitals": ref("Vitals")}}
    schemas["VitalsHistoryPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("VitalsHistoryPoint")), "nextCursor": nul("string")}}
    paths[base + "/patients/{patientId}/vitals-history"] = {"get": {"tags": tag, "operationId": "listPatientVitalsHistory", "x-opes-product": prod,
        "description": "Read-only (D1570). Triage and encounter vitals of one patient as recorded, newest first (recordedAt desc, id desc), cursor-paged. A value that was not recorded is null; nothing is defaulted or interpolated. Rows with no value at all are not returned. Facility-scoped.",
        "parameters": [{"name": "patientId", "in": "path", "required": True, "schema": s_("string")}] + cl,
        "responses": {**jok("200", "Newest first", ref("VitalsHistoryPage")), "403": {"$ref": "#/components/responses/Problem"}, "404": {"$ref": "#/components/responses/Problem"}, **err}}}
    paths[base + "/fhir-bundle"] = {"get": {"tags": tag, "operationId": "exportFhirBundle", "x-opes-product": prod,
        "description": "FHIR R4 transaction bundle (D592), exact port of the TypeScript generateFhirBundle (golden-vector tested). Read-only, facility-scoped. Exactly one of encounterId or patientId; no fallback to another record. CLINICAL-RISK constants kept from the TypeScript are listed in docs/CLINICAL_REVIEW_TODO.md.",
        "parameters": [{"name": "encounterId", "in": "query", "schema": {"type": "string"}}, {"name": "patientId", "in": "query", "schema": {"type": "string"}}],
        "responses": {**jok("200", "FHIR Bundle (resourceType Bundle, type transaction)", {"type": "object", "required": ["resourceType", "type", "entry"], "additionalProperties": True}),
                      "400": {"$ref": "#/components/responses/Problem"}, "403": {"$ref": "#/components/responses/Problem"}, "404": {"$ref": "#/components/responses/Problem"}, **err}}}
    paths[base + "/encounters/{id}"] = {"get": {"tags": tag, "operationId": "getEncounter", "x-opes-product": prod, "parameters": [pid], "responses": {**jok("200", "OK", ref("Encounter")), "404": {"$ref": "#/components/responses/Problem"}, **err}}}
    paths[base + "/follow-ups"] = {"get": {"tags": tag, "operationId": "listFollowUps", "x-opes-product": prod,
        "parameters": [{"name": "status", "in": "query", "schema": fu_status}] + cl, "responses": {**jok("200", "Page", ref("FollowUpPage")), **err}}}
    paths[base + "/follow-ups/{id}"] = {"get": {"tags": tag, "operationId": "getFollowUp", "x-opes-product": prod, "parameters": [pid], "responses": {**jok("200", "OK", ref("FollowUp")), "404": {"$ref": "#/components/responses/Problem"}, **err}}}
    paths[base + "/follow-ups/{id}/status"] = {"post": {"tags": tag, "operationId": "updateFollowUpStatus", "x-opes-product": prod, "description": "Any status may follow any other; every update stamps last contact.",
        "parameters": [pid], "requestBody": jbody("FollowUpStatusRequest"), "responses": {**jok("200", "Updated", ref("FollowUp")), **bad, **err}}}
    paths[base + "/follow-ups/bulk"] = {"post": {"tags": tag, "operationId": "bulkAssignFollowUps", "x-opes-product": prod, "description": "One pending follow-up per known patient; unknown ids are skipped; max 500.",
        "requestBody": jbody("FollowUpBulkRequest"), "responses": {**jok("200", "Created follow-ups", ref("FollowUpBulkResult")), **bad, **err}}}


def typed_orders_medication(paths, schemas):
    """Typed pharmacy stock contract (Pass 3A-3a). Flag api.orders_medication (default OFF)."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    cats = ["antibiotic", "analgesic", "antimalarial", "antidiabetic", "antihypertensive", "respiratory", "supplies"]
    forms = ["tablet", "syrup", "injection", "cream", "solution", "kit"]
    schemas["StockReceiveRequest"] = {"type": "object", "required": ["facilityId", "name", "category", "form", "quantity", "batchNumber"], "properties": {
        "facilityId": s_("string"), "name": s_("string", minLength=1), "genericName": nul("string"), "category": s_("string", enum=cats), "form": s_("string", enum=forms), "unit": nul("string"),
        "quantity": s_("integer", minimum=1), "minThreshold": nul("integer", minimum=0, description="Optional. Written as the item threshold for the site only when none exists yet; never overwrites one set by the pharmacist"), "batchNumber": s_("string", minLength=1),
        "expiryDate": nul("string", format="date", description="An existing batch must keep its expiry; a different expiry needs a new batch number. A lot received WITHOUT an expiry date is quarantined for review and cannot be dispensed (W2, Q-C8).")}}
    schemas["StockLot"] = {"type": "object", "required": ["id", "name", "category", "form", "batchNumber", "stockQuantity", "lowStock", "expired", "version", "status", "usable"], "properties": {
        "id": s_("string"), "facilityId": nul("string"), "name": s_("string"), "genericName": s_("string"), "category": s_("string", enum=cats), "form": s_("string", enum=forms), "unit": s_("string"),
        "minThreshold": nul("integer", description="Per item per site; null = UNSET (never defaulted, such an item is never reported low)"), "thresholdState": s_("string", enum=["set", "UNSET"]), "batchNumber": s_("string"), "expiryDate": nul("string", format="date"), "stockQuantity": s_("integer", minimum=0, description="Projection of the ledger; never negative"),
        "status": s_("string", enum=["available", "quarantined", "recalled", "expired"], description="Effective status today: an available lot past its expiry date reads expired"),
        "usable": s_("boolean", description="True only for an available, unexpired lot; every other lot is a hard dispensing block with no override"),
        "lowStock": s_("boolean", description="stockQuantity <= minThreshold"), "expired": s_("boolean"), "version": s_("integer", format="int64")}}
    schemas["StockLotPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("StockLot")), "nextCursor": nul("string")}}
    schemas["StockSummary"] = {"type": "object", "required": ["lots", "totalUnits", "lowStockLots"], "properties": {"lots": s_("integer"), "totalUnits": s_("integer", format="int64"), "lowStockLots": s_("integer")}}
    schemas["StockMovement"] = {"type": "object", "required": ["id", "lotId", "kind", "quantity", "balanceAfter", "actor", "occurredAt"], "properties": {
        "id": s_("integer", format="int64"), "lotId": s_("string"), "kind": s_("string", enum=["receipt", "dispense"]), "quantity": s_("integer", description="Receipts positive, dispenses negative"),
        "balanceAfter": s_("integer"), "reference": nul("string"), "reason": nul("string"), "expiredLot": s_("boolean", description="Legacy flag; a lot past its expiry can no longer be dispensed (W2)"),
        "actor": s_("string"), "occurredAt": s_("string", format="date-time"),
        "fefoRecommendedLot": nul("string", description="The first-expiring valid lot at the time, when a pharmacist chose a different one"), "fefoOverrideReason": nul("string"), "fefoAuthorisedBy": nul("string")}}
    schemas["StockMovementPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("StockMovement")), "nextCursor": nul("string")}}
    schemas["StockShortfall"] = {"type": "object", "required": ["id", "medicationRef", "reference", "requested", "deducted", "missing", "reason", "status", "createdAt"], "properties": {
        "id": s_("string"), "facilityId": nul("string"), "lotId": nul("string"), "medicationRef": s_("string"), "reference": s_("string", description="Encounter id"), "requested": s_("integer"),
        "deducted": s_("integer"), "missing": s_("integer"), "reason": s_("string"), "status": s_("string", enum=["open", "resolved"]), "resolution": nul("string"), "resolvedBy": nul("string"),
        "resolvedAt": nul("string", format="date-time"), "createdAt": s_("string", format="date-time"),
        "resolutionType": nul("string", enum=["verified_receipt", "approved_substitution_with_revised_order", "transfer", "unfulfilled_cancelled"]), "resolutionRef": nul("string"), "resolutionQuantity": nul("integer"), "resolutionLotId": nul("string")}}
    schemas["StockShortfallPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("StockShortfall")), "nextCursor": nul("string")}}
    schemas["StockShortfallResolveRequest"] = {"type": "object", "required": ["resolution"], "properties": {"resolution": s_("string", minLength=1, maxLength=500)}}
    schemas["StockDecrementRequest"] = {"type": "object", "required": ["quantity"], "properties": {"quantity": s_("integer", minimum=1)}}
    err = {"default": {"$ref": "#/components/responses/Problem"}}
    bad = {"400": {"$ref": "#/components/responses/Problem"}}
    tag, prod = ["orders_medication"], "e-prescribing-pharmacy"
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    base = "/api/v1/orders-medication"
    paths[base + "/stock-lots"] = {
        "get": {"tags": tag, "operationId": "listStockLots", "x-opes-product": prod, "description": "Pharmacy lot list. sort=fefo orders by earliest expiry first (a lot without an expiry date last). Dispensing enforces FEFO.",
                "parameters": [{"name": "q", "in": "query", "schema": s_("string"), "description": "Case-insensitive substring over name, generic name and batch"}, {"name": "category", "in": "query", "schema": s_("string", enum=cats)},
                               {"name": "sort", "in": "query", "schema": s_("string", enum=["name", "fefo"], default="name")}, {"name": "lowOnly", "in": "query", "schema": s_("boolean", default=False)}] + cl,
                "responses": {**jok("200", "Page", ref("StockLotPage")), **bad, **err}},
        "post": {"tags": tag, "operationId": "receiveStock", "x-opes-product": prod, "description": "Receives stock into a new or existing lot (same name + batch + facility); every receipt is a ledger entry.", "parameters": [idp],
                 "requestBody": jbody("StockReceiveRequest"), "responses": {**jok("201", "Lot after the receipt", ref("StockLot")), **bad, "403": {"$ref": "#/components/responses/Problem"}, "409": {"$ref": "#/components/responses/Problem"}, **err}}}
    paths[base + "/stock-lots/{id}"] = {"get": {"tags": tag, "operationId": "getStockLot", "x-opes-product": prod, "parameters": [pid], "responses": {**jok("200", "OK", ref("StockLot")), "404": {"$ref": "#/components/responses/Problem"}, **err}}}
    paths[base + "/stock-lots/{id}/decrements"] = {"post": {"tags": tag, "operationId": "decrementStockLot", "x-opes-product": prod,
        "description": "Manual stock decrement (D590, port of the TypeScript decrementInventory): stock = max(0, stock - quantity), one ledger entry, no shortfall. Idempotent on the key. 409 for an expired, recalled or quarantined lot; 403 when the lot is not the first-expiring valid lot of its item (use POST stock-dispenses with a pharmacist authorisation).",
        "parameters": [pid, idp], "requestBody": jbody("StockDecrementRequest"),
        "responses": {**jok("200", "Lot after the decrement", ref("StockLot")), **bad, "403": {"$ref": "#/components/responses/Problem"}, "404": {"$ref": "#/components/responses/Problem"}, **err}}}
    paths[base + "/stock-lots/{id}/movements"] = {"get": {"tags": tag, "operationId": "listStockMovements", "x-opes-product": prod, "description": "Append-only ledger, newest first.", "parameters": [pid] + cl,
                                                         "responses": {**jok("200", "Page", ref("StockMovementPage")), **err}}}
    paths[base + "/stock-summaries/{id}"] = {"get": {"tags": tag, "operationId": "getStockSummary", "x-opes-product": prod, "parameters": [{"name": "id", "in": "path", "required": True, "schema": s_("string", enum=["current"])}],
                                                    "responses": {**jok("200", "Totals", ref("StockSummary")), "404": {"$ref": "#/components/responses/Problem"}, **err}}}
    paths[base + "/stock-shortfalls"] = {"get": {"tags": tag, "operationId": "listStockShortfalls", "x-opes-product": prod, "description": "Quantities the system could not deduct (insufficient stock, unknown or other-facility lot).",
        "parameters": [{"name": "status", "in": "query", "schema": s_("string", enum=["open", "resolved"])}] + cl, "responses": {**jok("200", "Page", ref("StockShortfallPage")), **bad, **err}}}
    paths[base + "/stock-shortfalls/{id}/resolve"] = {"post": {"tags": tag, "operationId": "resolveStockShortfall", "x-opes-product": prod, "parameters": [pid], "requestBody": jbody("StockShortfallResolveRequest"),
        "responses": {**jok("200", "Resolved", ref("StockShortfall")), **bad, **err}}}


def typed_stock_fefo(paths, schemas):
    """W2 / PR1 (owner answers Q-C8): FEFO dispensing, pharmacist lot choice with a reason, typed lot status with audited transitions."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    prob = {"$ref": "#/components/responses/Problem"}
    statuses = ["available", "quarantined", "recalled", "expired"]
    schemas["StockLotStatusChangeRequest"] = {"type": "object", "required": ["status", "reason", "expectedVersion"], "properties": {
        "status": s_("string", enum=statuses), "reason": s_("string", minLength=1, maxLength=500), "expectedVersion": s_("integer", format="int64", description="The lot version read; a stale value is refused with 409"),
        "expiryDate": nul("string", format="date", description="Required to release a lot that was received without an expiry date; an existing expiry cannot be rewritten")}}
    schemas["StockDispenseRequest"] = {"type": "object", "required": ["facilityId", "medicationRef", "quantity"], "properties": {
        "facilityId": s_("string"), "medicationRef": s_("string", description="Any lot id of the medication; the item is identified by name at the facility"), "quantity": s_("integer", minimum=1),
        "chosenLotId": nul("string", description="Omit for automatic FEFO. A lot other than the first-expiring valid lot needs overrideReason"), "overrideReason": nul("string", maxLength=500)}}
    schemas["StockDispense"] = {"type": "object", "required": ["requested", "deducted", "missing", "replay"], "properties": {
        "lotId": nul("string"), "name": nul("string"), "unit": nul("string"), "requested": s_("integer"), "deducted": s_("integer"), "missing": s_("integer", description="Recorded as an open shortfall"), "replay": s_("boolean")}}
    schemas["StockFefoRecommendation"] = {"type": "object", "required": ["lotId", "usableLots"], "properties": {
        "lotId": s_("string"), "recommended": {"oneOf": [{"$ref": "#/components/schemas/StockLot"}, {"type": "null"}]}, "usableLots": s_("integer")}}
    tag, prod = ["orders_medication"], "e-prescribing-pharmacy"
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    base = "/api/v1/orders-medication"
    paths[base + "/stock-lots/{id}/fefo-recommendation"] = {"get": {"tags": tag, "operationId": "getStockFefoRecommendation", "x-opes-product": prod,
        "description": "The first-expiring valid lot with stock for the item that this lot belongs to. Expired, recalled and quarantined lots are never recommended.", "parameters": [pid],
        "responses": {**jok("200", "Recommendation", ref("StockFefoRecommendation")), "403": prob, "404": prob, "default": prob}}}
    paths[base + "/stock-lots/{id}/status-transitions"] = {"post": {"tags": tag, "operationId": "changeStockLotStatus", "x-opes-product": prod,
        "description": "Pharmacist only. Moves a lot between available, quarantined, recalled and expired with a mandatory reason; audited and written to an append-only event table. Recalled and expired are final.",
        "parameters": [pid, idp], "requestBody": jbody("StockLotStatusChangeRequest"),
        "responses": {**jok("200", "Lot after the change", ref("StockLot")), "400": prob, "403": prob, "404": prob, "409": prob, "default": prob}}}
    paths[base + "/stock-dispenses"] = {"post": {"tags": tag, "operationId": "dispenseStockFefo", "x-opes-product": prod,
        "description": "Pharmacist only. Dispenses from the earliest-expiring valid lot (spilling to the next). A chosen lot that is not the first-expiring one needs overrideReason (recorded on the ledger and audited); an expired, recalled or quarantined lot is refused with 409 whoever asks. Idempotent on the key.",
        "parameters": [idp], "requestBody": jbody("StockDispenseRequest"),
        "responses": {**jok("200", "Dispensed", ref("StockDispense")), "400": prob, "403": prob, "409": prob, "default": prob}}}


def typed_standards_pack(paths, schemas):
    """Published-standards pack: stateless scores, medication safety engine, ABO/Rh compatibility. Every rule cites its standard in docs/CERTIFICATION_REGISTER.md (status pending); gates default OFF."""
    s_ = lambda t, **k: {"type": t, **k}
    prob = {"$ref": "#/components/responses/Problem"}
    obj = lambda d, **k: {"type": "object", "additionalProperties": True, "description": d, **k}
    schemas["ClinicalScoreResult"] = obj("Score with components, interpretation, the cited standard and version, and the notice 'Clinician review required'. Nothing is stored.")
    schemas["RenalFunctionResult"] = obj("Estimated renal function (value, unit, cited standard and version) with the clinician review notice. Nothing is stored.")
    schemas["MedicationSafetyDatasetView"] = obj("Metadata of an imported medication safety dataset version (source, licence, entry count, content hash, active flag).")
    schemas["MedicationSafetyCheckResult"] = obj("Findings (allergy, interaction, duplicate therapy, maximum daily dose, renal adjustment), the list of checks that could not be made, and the clinician review notice.")
    schemas["BloodCompatibilityEvaluation"] = obj("ABO/Rh decision for a red cell or plasma unit (AABB tables), reasons, the cited standard and the clinician review notice. Nothing is stored.")
    gate = lambda g, std: f"CLINICAL-RISK. Role first, then per-tenant gate {g} (default OFF, 403 FEATURE_NOT_ENABLED). Standard: {std}. Certification status: pending (docs/CERTIFICATION_REGISTER.md). Clinician review required."
    body = lambda d: {"required": True, "content": {"application/json": {"schema": obj(d)}}}
    def post(path, op, tag, prod, desc, req, res, extra=None):
        paths[path] = {"post": {"tags": [tag], "operationId": op, "x-opes-product": prod, "description": desc, "parameters": extra or [],
            "requestBody": body(req), "responses": {**jok("200", "Result", ref(res)), "400": prob, "403": prob, "404": prob, "default": prob}}}
    base = "/api/v1/outpatient-clinical/clinical-scores"
    sc = "Gate clinical_scores. Admin or clinician. "
    post(base + "/gcs", "calculateGcs", "outpatient_clinical", "clinical-records", sc + gate("clinical_scores", "Glasgow Coma Scale, Teasdale and Jennett, Lancet 1974"), "eye 1-4, verbal 1-5, motor 1-6", "ClinicalScoreResult")
    post(base + "/qsofa", "calculateQsofa", "outpatient_clinical", "clinical-records", sc + gate("clinical_scores", "qSOFA, Seymour et al., JAMA 2016 (Sepsis-3)"), "respiratoryRate, systolicBp, gcsTotal or alteredMentation", "ClinicalScoreResult")
    post(base + "/curb-65", "calculateCurb65", "outpatient_clinical", "clinical-records", sc + gate("clinical_scores", "CURB-65, Lim et al., Thorax 2003; BTS 2009 grouping"), "confusion, ureaMmolL, respiratoryRate, systolicBp, diastolicBp, ageYears", "ClinicalScoreResult")
    post(base + "/sofa", "calculateSofa", "outpatient_clinical", "clinical-records", sc + gate("clinical_scores", "SOFA, Vincent et al., 1996; Singer et al., JAMA 2016 Table 1"), "paO2FiO2, respiratorySupport, plateletsK, bilirubinMgDl, meanArterialPressure, vasopressor, vasopressorDose, gcsTotal, creatinineMgDl, urineOutputMlDay (any organ system may be omitted)", "ClinicalScoreResult")
    post(base + "/apache-ii", "calculateApacheIi", "outpatient_clinical", "clinical-records", sc + gate("clinical_scores", "APACHE II, Knaus et al., Crit Care Med 1985"), "the twelve physiology values, ageYears, chronicHealthCondition, admissionType", "ClinicalScoreResult")
    post(base + "/egfr/cockcroft-gault", "calculateCockcroftGault", "outpatient_clinical", "clinical-records", sc + gate("clinical_scores", "Cockcroft and Gault, Nephron 1976"), "ageYears, weightKg, creatinineMgDl, female", "RenalFunctionResult")
    post(base + "/egfr/ckd-epi-2021", "calculateCkdEpi2021", "outpatient_clinical", "clinical-records", sc + gate("clinical_scores", "CKD-EPI 2021 race-free creatinine equation, Inker et al., NEJM 2021"), "ageYears, creatinineMgDl, female", "RenalFunctionResult")
    ms = "/api/v1/orders-medication/medication-safety"
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    paths[ms + "/datasets"] = {
        "post": {"tags": ["orders_medication"], "operationId": "importMedicationSafetyDataset", "x-opes-product": "e-prescribing-pharmacy",
            "description": "Admin or pharmacist. Imports a clinic-licensed dataset in the interchange shape opes.medication-safety.dataset/1 (codes: RxNorm, ATC, UNII, SNOMED CT; severity contraindicated|major|moderate|minor; optional NCC MERP harmCategory A-I). Validated completely before anything is written (400 lists the errors), versioned, append-only, audited, Idempotency-Key required. No pharmacology ships with the product. " + gate("medication_safety", "interchange shape; severity per FDA labelling classes and NCC MERP index"),
            "parameters": [idp], "requestBody": body("opes.medication-safety.dataset/1 document"),
            "responses": {**jok("201", "Imported", ref("MedicationSafetyDatasetView")), "400": prob, "403": prob, "404": prob, "409": prob, "default": prob}},
        "get": {"tags": ["orders_medication"], "operationId": "listMedicationSafetyDatasets", "x-opes-product": "e-prescribing-pharmacy", "description": "Dataset versions, newest first. Admin, clinician or pharmacist. Gate medication_safety.",
            "responses": {**jok("200", "Versions", obj("items: MedicationSafetyDatasetView[]")), "403": prob, "404": prob, "default": prob}}}
    paths[ms + "/datasets/active"] = {"get": {"tags": ["orders_medication"], "operationId": "getActiveMedicationSafetyDataset", "x-opes-product": "e-prescribing-pharmacy", "description": "The active dataset version (404 when none imported). Gate medication_safety.",
        "responses": {**jok("200", "Active dataset", ref("MedicationSafetyDatasetView")), "403": prob, "404": prob, "default": prob}}}
    post(ms + "/checks", "checkMedicationSafety", "orders_medication", "e-prescribing-pharmacy", "Admin, clinician or pharmacist. Checks proposed drugs against recorded allergies and current medications using the ACTIVE imported dataset (422 NOT_CONFIGURED while none exists). Absence of a finding never means safe: unchecked items are listed. " + gate("medication_safety", "clinic-imported dataset"),
         "proposed[{drug{system,code},dailyDose,unit}], current[], allergies[{system,code}], egfr, ageGroup", "MedicationSafetyCheckResult")
    paths[ms + "/checks"]["post"]["responses"]["422"] = prob
    post("/api/v1/diagnostics/blood-bank/compatibility-evaluations", "evaluateBloodCompatibility", "diagnostics", "lab-imaging-results", "Flag api.blood_bank. Admin or clinician. " + gate("blood_compatibility", "AABB Technical Manual 21st ed. 2023; AABB Standards for Blood Banks and Transfusion Services 33rd ed. 2022") + " The decision is recorded by staff as a form record of kind crossmatch_decision.",
         "component RED_CELLS|PLASMA, recipientAbo, recipientRh, unitAbo, unitRh, antibodyScreen NEGATIVE|POSITIVE|NOT_DONE, recipientGroupConfirmedTwice", "BloodCompatibilityEvaluation")


def typed_stock_control(paths, schemas):
    """W2 / PR2 (owner answers Q-C9, Q-C10): typed shortfall resolution, per item per site thresholds, signed lot-level opening count."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    prob = {"$ref": "#/components/responses/Problem"}
    cats = ["antibiotic", "analgesic", "antimalarial", "antidiabetic", "antihypertensive", "respiratory", "supplies"]
    forms = ["tablet", "syrup", "injection", "cream", "solution", "kit"]
    schemas["StockShortfallResolutionRequest"] = {"type": "object", "required": ["type", "reason", "reference"], "properties": {
        "type": s_("string", enum=["verified_receipt", "approved_substitution_with_revised_order", "transfer", "unfulfilled_cancelled"]),
        "reason": s_("string", minLength=1, maxLength=500), "reference": s_("string", minLength=1, maxLength=120, description="Receipt, transfer, revised order or cancellation reference"),
        "quantity": nul("integer", minimum=1, description="verified_receipt and transfer: units that create stock"), "lotId": nul("string", description="verified_receipt and transfer: the lot that receives the stock"),
        "sourceLotId": nul("string", description="transfer: the lot at another site the stock leaves (never below zero)")}}
    schemas["StockItemThresholdRequest"] = {"type": "object", "required": ["facilityId", "itemName", "minThreshold"], "properties": {"facilityId": s_("string"), "itemName": s_("string", minLength=1), "minThreshold": s_("integer", minimum=0)}}
    schemas["StockItemThreshold"] = {"type": "object", "required": ["facilityId", "itemName", "minThreshold"], "properties": {"facilityId": s_("string"), "itemName": s_("string"), "minThreshold": s_("integer")}}
    schemas["StockCountLineRequest"] = {"type": "object", "required": ["itemName", "category", "form", "unit", "batchNumber", "shelf", "countedQuantity"], "properties": {
        "itemName": s_("string", minLength=1), "genericName": nul("string"), "category": s_("string", enum=cats), "form": s_("string", enum=forms), "unit": s_("string", minLength=1), "batchNumber": s_("string", minLength=1),
        "expiryDate": nul("string", format="date", description="Null: the lot is received quarantined"), "shelf": s_("string", minLength=1), "countedQuantity": s_("integer", minimum=0)}}
    schemas["StockCountRequest"] = {"type": "object", "required": ["facilityId", "countedOn", "lines"], "properties": {"facilityId": s_("string"), "countedOn": s_("string", format="date"), "lines": {**arr(ref("StockCountLineRequest")), "minItems": 1, "maxItems": 500}}}
    schemas["StockCountLine"] = {"type": "object", "required": ["lineNo", "itemName", "category", "form", "unit", "batchNumber", "shelf", "countedQuantity", "expectedQuantity", "variance"], "properties": {
        "lineNo": s_("integer"), "itemName": s_("string"), "genericName": s_("string"), "category": s_("string", enum=cats), "form": s_("string", enum=forms), "unit": s_("string"), "batchNumber": s_("string"),
        "expiryDate": nul("string", format="date"), "shelf": s_("string"), "countedQuantity": s_("integer"), "expectedQuantity": s_("integer", description="System balance when counted (0 for a lot not yet in the ledger)"), "variance": s_("integer", description="counted minus expected")}}
    schemas["StockCountSignature"] = {"type": "object", "required": ["signerRole", "signer", "signedAt"], "properties": {"signerRole": s_("string", enum=["pharmacist", "clinic_lead"]), "signer": s_("string", description="Authenticated identity"), "signedAt": s_("string", format="date-time")}}
    schemas["StockCount"] = {"type": "object", "required": ["id", "facilityId", "countedOn", "status", "createdBy", "createdAt", "approved", "lines", "signatures"], "properties": {
        "id": s_("string"), "facilityId": s_("string"), "countedOn": s_("string", format="date"), "status": s_("string", enum=["draft", "signed", "applied"]), "createdBy": s_("string"), "createdAt": s_("string", format="date-time"),
        "appliedAt": nul("string", format="date-time"), "approved": s_("boolean", description="Both the pharmacist and the clinic lead signed and they are two different people"), "lines": arr(ref("StockCountLine")), "signatures": arr(ref("StockCountSignature"))}}
    schemas["StockCountPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("StockCount")), "nextCursor": nul("string")}}
    schemas["StockCountSignRequest"] = {"type": "object", "properties": {"signerRole": nul("string", enum=["pharmacist", "clinic_lead", None], description="Optional: derived from the caller (pharmacist role signs as pharmacist, admin role as clinic_lead). A value that does not match the caller is refused with 400")}}
    tag, prod = ["orders_medication"], "e-prescribing-pharmacy"
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    base = "/api/v1/orders-medication"
    paths[base + "/stock-shortfalls/{id}"] = {"get": {"tags": tag, "operationId": "getStockShortfall", "x-opes-product": prod, "parameters": [pid], "responses": {**jok("200", "OK", ref("StockShortfall")), "403": prob, "404": prob, "default": prob}}}
    paths[base + "/stock-shortfalls/{id}/resolutions"] = {"post": {"tags": tag, "operationId": "resolveStockShortfallTyped", "x-opes-product": prod,
        "description": "Pharmacist only. A typed resolution with a mandatory reason and reference. verified_receipt and transfer create stock on the ledger (a transfer deducts the source lot, never below zero); the others carry the revised order or cancellation reference. The old note-only resolve is refused with 422.",
        "parameters": [pid, idp], "requestBody": jbody("StockShortfallResolutionRequest"), "responses": {**jok("200", "Resolved", ref("StockShortfall")), "400": prob, "403": prob, "404": prob, "409": prob, "default": prob}}}
    paths[base + "/stock-item-thresholds"] = {"post": {"tags": tag, "operationId": "setStockItemThreshold", "x-opes-product": prod,
        "description": "Pharmacist only. Sets the minimum threshold of one item at one site (replaces the previous value). No threshold is seeded: an item without one is UNSET and never reported low.",
        "requestBody": jbody("StockItemThresholdRequest"), "responses": {**jok("200", "Threshold", ref("StockItemThreshold")), "400": prob, "403": prob, "404": prob, "default": prob}}}
    paths[base + "/stock-counts"] = {
        "get": {"tags": tag, "operationId": "listStockCounts", "x-opes-product": prod, "description": "Opening count records, newest first. Admin or pharmacist.", "parameters": cl, "responses": {**jok("200", "Page", ref("StockCountPage")), "403": prob, "default": prob}},
        "post": {"tags": tag, "operationId": "createStockCount", "x-opes-product": prod, "description": "Pharmacist only. Records a lot-level opening count as a draft (item, lot, expiry, unit, shelf, quantity, variance). Only for lots not yet in the ledger.",
                 "parameters": [idp], "requestBody": jbody("StockCountRequest"), "responses": {**jok("201", "Draft count", ref("StockCount")), "400": prob, "403": prob, "409": prob, "default": prob}}}
    paths[base + "/stock-counts/{id}"] = {"get": {"tags": tag, "operationId": "getStockCount", "x-opes-product": prod, "parameters": [pid], "responses": {**jok("200", "OK", ref("StockCount")), "403": prob, "404": prob, "default": prob}}}
    paths[base + "/stock-counts/{id}/signatures"] = {"post": {"tags": tag, "operationId": "signStockCount", "x-opes-product": prod,
        "description": "The pharmacist signs as pharmacist, the clinic lead (admin role) as clinic_lead. The two signers must be two different authenticated people; both signatures approve the count.",
        "parameters": [pid], "requestBody": jbody("StockCountSignRequest"), "responses": {**jok("200", "Count with the signature", ref("StockCount")), "400": prob, "403": prob, "404": prob, "409": prob, "default": prob}}}
    paths[base + "/stock-counts/{id}/applications"] = {"post": {"tags": tag, "operationId": "applyStockCount", "x-opes-product": prod,
        "description": "Pharmacist only. Takes opening stock from an approved count: a lot per line (quarantined without an expiry date) and one opening receipt. 409 unless both signatures are in. Once only.",
        "parameters": [pid], "responses": {**jok("200", "Applied count", ref("StockCount")), "403": prob, "404": prob, "409": prob, "default": prob}}}


def typed_diagnostics(paths, schemas):
    """Typed lab + radiology contract (Pass 3B-1). Flag api.diagnostics (default OFF). CLINICAL-RISK (results)."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    cat = ["hematology", "parasitology", "biochemistry", "microbiology", "serology", "urinalysis"]
    spt = ["blood", "serum", "urine", "sputum", "swab", "stool", "csf"]
    sps = ["pending_collection", "collected", "received", "processing", "completed", "rejected"]
    urg = ["routine", "urgent", "stat_emergency"]
    st = ["pending", "in_progress", "completed", "cancelled"]
    flag = ["normal", "high", "low", "critical"]
    schemas["LabOrderRequest"] = {"type": "object", "required": ["patientId", "testCategory", "testName", "specimenType"], "properties": {
        "patientId": s_("string"), "testCategory": s_("string", enum=cat), "testName": s_("string", minLength=1), "specimenType": s_("string", enum=spt),
        "specimenStatus": nul("string", enum=sps), "urgency": s_("string", enum=urg, default="routine"), "clinicalIndication": nul("string"), "requestedBy": nul("string")}}
    schemas["LabResult"] = {"type": "object", "required": ["parameter", "value", "unit", "referenceRange"], "properties": {
        "parameter": s_("string", minLength=1), "value": s_("string"), "unit": s_("string"), "referenceRange": s_("string"),
        "flag": nul("string", enum=flag, description="Supplied by the technician; never computed from the reference range (as in the TypeScript app)")}}
    schemas["LabNote"] = {"type": "object", "required": ["note", "notedBy", "notedAt"], "properties": {"note": s_("string"), "notedBy": s_("string"), "notedAt": s_("string", format="date-time")}}
    schemas["LabResultsRequest"] = {"type": "object", "required": ["results"], "properties": {"results": {**arr(ref("LabResult")), "minItems": 1}, "interpretation": nul("string"), "performedBy": nul("string", description="Technician display name; the authenticated actor is recorded as verifier")}}
    schemas["LabSpecimenRequest"] = {"type": "object", "required": ["specimenStatus"], "properties": {"specimenStatus": s_("string", enum=sps), "note": nul("string")}}
    schemas["LabCancelRequest"] = {"type": "object", "properties": {"reason": nul("string")}}
    schemas["LabOrder"] = {"type": "object", "required": ["id", "accessionNumber", "patientId", "testCategory", "testName", "specimenType", "specimenStatus", "urgency", "status", "results", "hasCriticalResult", "version"], "properties": {
        "id": s_("string"), "facilityId": nul("string"), "accessionNumber": s_("string", description="ACC-YYYY-NNN per facility and year; first number is configurable (TypeScript seeded 81)"),
        "patientId": s_("string"), "patientName": s_("string"), "clinicNumber": s_("string"), "testCategory": s_("string", enum=cat), "testName": s_("string"), "specimenType": s_("string", enum=spt),
        "specimenStatus": s_("string", enum=sps), "urgency": s_("string", enum=urg), "clinicalIndication": s_("string"), "requestedBy": s_("string"), "requestedAt": s_("string", format="date-time"),
        "collectedAt": nul("string", format="date-time"), "receivedAt": nul("string", format="date-time"), "completedAt": nul("string", format="date-time"), "status": s_("string", enum=st),
        "results": arr(ref("LabResult")), "interpretation": nul("string"), "performedBy": nul("string"), "verifiedBy": nul("string"), "hasCriticalResult": s_("boolean"), "cancelReason": nul("string"),
        "notes": arr(ref("LabNote")), "version": s_("integer", format="int64")}}
    schemas["LabOrderPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("LabOrder")), "nextCursor": nul("string")}}
    rtype = ["xray", "ultrasound", "ct", "mri"]
    rst = ["ordered", "performed", "interpreted", "completed", "rejected"]
    schemas["RadiologyRequest"] = {"type": "object", "required": ["patientId", "studyType", "bodyPart"], "properties": {"patientId": s_("string"), "studyType": s_("string", enum=rtype), "bodyPart": s_("string", minLength=1)}}
    schemas["RadiologyCompleteRequest"] = {"type": "object", "required": ["findings", "interpretation"], "properties": {"findings": s_("string", minLength=1), "interpretation": s_("string", minLength=1)}}
    schemas["RadiologyStudy"] = {"type": "object", "required": ["id", "studyNumber", "patientId", "studyType", "bodyPart", "status", "version"], "properties": {
        "id": s_("string"), "facilityId": nul("string"), "studyNumber": s_("string", description="RAD-YYYY-NNN; first number configurable (TypeScript seeded 41)"), "patientId": s_("string"), "patientName": s_("string"),
        "studyType": s_("string", enum=rtype), "bodyPart": s_("string"), "orderedAt": s_("string", format="date-time"), "status": s_("string", enum=rst), "findings": nul("string"),
        "interpretation": nul("string"), "completedAt": nul("string", format="date-time"), "version": s_("integer", format="int64")}}
    schemas["RadiologyStudyPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("RadiologyStudy")), "nextCursor": nul("string")}}
    err = {"default": {"$ref": "#/components/responses/Problem"}}
    bad = {"400": {"$ref": "#/components/responses/Problem"}}
    nf = {"404": {"$ref": "#/components/responses/Problem"}}
    forb = {"403": {"$ref": "#/components/responses/Problem"}, "409": {"$ref": "#/components/responses/Problem"}}
    tag, prod = ["diagnostics"], "lab-imaging-results"
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    base = "/api/v1/diagnostics"
    paths[base + "/lab-orders"] = {
        "get": {"tags": tag, "operationId": "listLabOrders", "x-opes-product": prod, "parameters": [{"name": "patientId", "in": "query", "schema": s_("string")}, {"name": "status", "in": "query", "schema": s_("string", enum=st)},
                {"name": "urgency", "in": "query", "schema": s_("string", enum=urg)}] + cl, "responses": {**jok("200", "Page", ref("LabOrderPage")), **bad, **err}},
        "post": {"tags": tag, "operationId": "orderLabTest", "x-opes-product": prod, "description": "CLINICAL-RISK. Clinician only. Assigns the accession number atomically.", "parameters": [idp],
                 "requestBody": jbody("LabOrderRequest"), "responses": {**jok("201", "Ordered", ref("LabOrder")), **bad, **forb, **err}}}
    paths[base + "/lab-orders/{id}"] = {"get": {"tags": tag, "operationId": "getLabOrder", "x-opes-product": prod, "parameters": [pid], "responses": {**jok("200", "OK", ref("LabOrder")), **nf, **err}}}
    paths[base + "/lab-orders/{id}/specimen"] = {"post": {"tags": tag, "operationId": "updateLabSpecimen", "x-opes-product": prod, "description": "collected/received stamp their time the first time only; completed or cancelled orders are final.",
        "parameters": [pid], "requestBody": jbody("LabSpecimenRequest"), "responses": {**jok("200", "Updated", ref("LabOrder")), **bad, **forb, **nf, **err}}}
    paths[base + "/lab-orders/{id}/results"] = {"post": {"tags": tag, "operationId": "recordLabResults", "x-opes-product": prod, "description": "CLINICAL-RISK. Completes the order; results are insert-only. A critical flag raises diagnostics.lab_result.critical.",
        "parameters": [pid], "requestBody": jbody("LabResultsRequest"), "responses": {**jok("200", "Recorded", ref("LabOrder")), **bad, **forb, **nf, **err}}}
    paths[base + "/lab-orders/{id}/cancel"] = {"post": {"tags": tag, "operationId": "cancelLabOrder", "x-opes-product": prod, "description": "Open orders only; the reason has its own field.",
        "parameters": [pid], "requestBody": jbody("LabCancelRequest"), "responses": {**jok("200", "Cancelled", ref("LabOrder")), **bad, **forb, **nf, **err}}}
    paths[base + "/radiology-studies"] = {
        "get": {"tags": tag, "operationId": "listRadiologyStudies", "x-opes-product": prod, "parameters": [{"name": "patientId", "in": "query", "schema": s_("string")}, {"name": "status", "in": "query", "schema": s_("string", enum=rst)}] + cl,
                "responses": {**jok("200", "Page", ref("RadiologyStudyPage")), **bad, **err}},
        "post": {"tags": tag, "operationId": "orderRadiologyStudy", "x-opes-product": prod, "parameters": [idp], "requestBody": jbody("RadiologyRequest"), "responses": {**jok("201", "Ordered", ref("RadiologyStudy")), **bad, **forb, **err}}}
    paths[base + "/radiology-studies/{id}"] = {"get": {"tags": tag, "operationId": "getRadiologyStudy", "x-opes-product": prod, "parameters": [pid], "responses": {**jok("200", "OK", ref("RadiologyStudy")), **nf, **err}}}
    paths[base + "/radiology-studies/{id}/complete"] = {"post": {"tags": tag, "operationId": "completeRadiologyStudy", "x-opes-product": prod, "description": "CLINICAL-RISK. Records findings and interpretation.",
        "parameters": [pid], "requestBody": jbody("RadiologyCompleteRequest"), "responses": {**jok("200", "Completed", ref("RadiologyStudy")), **bad, **forb, **nf, **err}}}


def typed_inpatient_acute(paths, schemas):
    """Typed wards/beds/admissions/nursing notes (Pass 3B-2). Flag api.inpatient_acute (default OFF)."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    wc = ["general", "pediatric", "maternity", "surgical", "icu"]
    bs = ["available", "occupied", "reserved", "cleaning"]
    ast = ["admitted", "discharged", "transferred"]
    page = lambda name, item: schemas.__setitem__(name, {"type": "object", "required": ["items"], "properties": {"items": arr(ref(item)), "nextCursor": nul("string")}})
    schemas["WardRequest"] = {"type": "object", "required": ["facilityId", "name", "category", "capacity"], "properties": {"facilityId": s_("string"), "name": s_("string", minLength=1), "category": s_("string", enum=wc), "capacity": s_("integer", minimum=0)}}
    schemas["Ward"] = {"type": "object", "required": ["id", "name", "category", "capacity", "version"], "properties": {"id": s_("string"), "facilityId": nul("string"), "name": s_("string"), "category": s_("string", enum=wc), "capacity": s_("integer"), "version": s_("integer", format="int64")}}
    page("WardPage", "Ward")
    schemas["BedRequest"] = {"type": "object", "required": ["label"], "properties": {"label": s_("string", minLength=1)}}
    schemas["Bed"] = {"type": "object", "required": ["id", "wardId", "label", "status", "version"], "properties": {"id": s_("string"), "facilityId": nul("string"), "wardId": s_("string"), "label": s_("string"), "status": s_("string", enum=bs),
        "currentAdmissionId": nul("string"), "version": s_("integer", format="int64")}}
    page("BedPage", "Bed")
    schemas["AdmissionRequest"] = {"type": "object", "required": ["patientId", "bedId", "provisionalDiagnosis"], "properties": {"patientId": s_("string"), "bedId": s_("string"), "wardId": nul("string", description="Optional; must match the bed's ward"),
        "provisionalDiagnosis": s_("string", minLength=1), "admittedBy": nul("string")}}
    schemas["DischargeRequest"] = {"type": "object", "required": ["summary"], "properties": {"summary": s_("string", minLength=1)}}
    schemas["Admission"] = {"type": "object", "required": ["id", "patientId", "wardId", "bedId", "status", "provisionalDiagnosis", "version"], "properties": {"id": s_("string"), "facilityId": nul("string"), "patientId": s_("string"), "patientName": s_("string"),
        "wardId": s_("string"), "bedId": s_("string"), "admittedAt": s_("string", format="date-time"), "admittedBy": s_("string"), "provisionalDiagnosis": s_("string"), "status": s_("string", enum=ast),
        "dischargedAt": nul("string", format="date-time"), "summary": nul("string"), "version": s_("integer", format="int64")}}
    page("AdmissionPage", "Admission")
    schemas["NursingNoteRequest"] = {"type": "object", "required": ["observation"], "properties": {"nurseName": nul("string"), "vitals": {"type": ["object", "null"], "additionalProperties": True, "description": "Vital signs as entered (same shape as the encounter vitals)"},
        "observation": s_("string", minLength=1), "interventions": nul("string")}}
    schemas["NursingNote"] = {"type": "object", "required": ["id", "admissionId", "observation", "notedAt"], "properties": {"id": s_("string"), "admissionId": s_("string"), "nurseName": s_("string"), "vitals": {"type": ["object", "null"], "additionalProperties": True},
        "observation": s_("string"), "interventions": s_("string"), "notedAt": s_("string", format="date-time")}}
    page("NursingNotePage", "NursingNote")
    err = {"default": {"$ref": "#/components/responses/Problem"}}
    bad = {"400": {"$ref": "#/components/responses/Problem"}}
    nf = {"404": {"$ref": "#/components/responses/Problem"}}
    forb = {"403": {"$ref": "#/components/responses/Problem"}, "409": {"$ref": "#/components/responses/Problem"}}
    tag, prod = ["inpatient_acute"], "inpatient-ward-management"
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    base = "/api/v1/inpatient-acute"
    paths[base + "/wards"] = {
        "get": {"tags": tag, "operationId": "listWards", "x-opes-product": prod, "parameters": cl, "responses": {**jok("200", "Page", ref("WardPage")), **err}},
        "post": {"tags": tag, "operationId": "createWard", "x-opes-product": prod, "description": "Admin only (configuration).", "requestBody": jbody("WardRequest"), "responses": {**jok("201", "Created", ref("Ward")), **bad, **forb, **err}}}
    paths[base + "/wards/{id}/beds"] = {"post": {"tags": tag, "operationId": "addBed", "x-opes-product": prod, "description": "Admin only. Bed labels are unique per ward.", "parameters": [pid], "requestBody": jbody("BedRequest"),
        "responses": {**jok("201", "Created", ref("Bed")), **bad, **forb, **nf, **err}}}
    paths[base + "/beds"] = {"get": {"tags": tag, "operationId": "listBeds", "x-opes-product": prod, "parameters": [{"name": "wardId", "in": "query", "schema": s_("string")}, {"name": "status", "in": "query", "schema": s_("string", enum=bs)}] + cl,
        "responses": {**jok("200", "Page", ref("BedPage")), **bad, **err}}}
    paths[base + "/beds/{id}/clean"] = {"post": {"tags": tag, "operationId": "markBedClean", "x-opes-product": prod, "description": "Sanitised -> available. An occupied bed is rejected (TypeScript allowed it, orphaning the admission).",
        "parameters": [pid], "responses": {**jok("200", "Bed", ref("Bed")), **bad, **forb, **nf, **err}}}
    paths[base + "/admissions"] = {
        "get": {"tags": tag, "operationId": "listAdmissions", "x-opes-product": prod, "parameters": [{"name": "patientId", "in": "query", "schema": s_("string")}, {"name": "status", "in": "query", "schema": s_("string", enum=ast)}] + cl,
                "responses": {**jok("200", "Page", ref("AdmissionPage")), **bad, **err}},
        "post": {"tags": tag, "operationId": "admitPatient", "x-opes-product": prod, "description": "CLINICAL-RISK. Only an available bed can be taken (one active admission per bed, enforced by the database).", "parameters": [idp],
                 "requestBody": jbody("AdmissionRequest"), "responses": {**jok("201", "Admitted", ref("Admission")), **bad, **forb, **nf, **err}}}
    paths[base + "/admissions/{id}"] = {"get": {"tags": tag, "operationId": "getAdmission", "x-opes-product": prod, "parameters": [pid], "responses": {**jok("200", "OK", ref("Admission")), **nf, **err}}}
    paths[base + "/admissions/{id}/discharge"] = {"post": {"tags": tag, "operationId": "dischargePatient", "x-opes-product": prod, "description": "CLINICAL-RISK. Summary required; the bed moves to cleaning.", "parameters": [pid],
        "requestBody": jbody("DischargeRequest"), "responses": {**jok("200", "Discharged", ref("Admission")), **bad, **forb, **nf, **err}}}
    paths[base + "/admissions/{id}/nursing-notes"] = {
        "get": {"tags": tag, "operationId": "listNursingNotes", "x-opes-product": prod, "parameters": [pid] + cl, "responses": {**jok("200", "Page", ref("NursingNotePage")), **nf, **err}},
        "post": {"tags": tag, "operationId": "addNursingNote", "x-opes-product": prod, "description": "Append-only bedside round.", "parameters": [pid], "requestBody": jbody("NursingNoteRequest"),
                 "responses": {**jok("201", "Recorded", ref("NursingNote")), **bad, **forb, **nf, **err}}}


def typed_clinical_remainders(paths, schemas):
    """Pass 10B (D420-D429): critical-care flowsheets (flag api.inpatient_acute) and the safe patient portal (flag api.patient_access). Both flags default OFF."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    page = lambda name, item: schemas.__setitem__(name, {"type": "object", "required": ["items"], "properties": {"items": arr(ref(item)), "nextCursor": nul("string")}})
    units = ["ICU", "HDU", "NICU"]
    modes = ["SIMV", "CPAP", "HFNC", "ROOM_AIR"]
    schemas["IcuFlowsheetRequest"] = {"type": "object", "required": ["unitType", "bedCode", "patientId", "sofaScore", "apacheIiScore", "rassSedationScore", "ventilatorMode", "fio2Pct", "peepCmH2o", "fluidBalanceMl24h"],
        "description": "Recorded values as in the TypeScript IcuNicuFlowsheetRecord. The scores and ventilator numbers have no range in the TypeScript, so none is enforced (CLINICAL_REVIEW_TODO).",
        "properties": {"unitType": s_("string", enum=units), "bedCode": s_("string", minLength=1), "patientId": s_("string"), "sofaScore": s_("integer"), "apacheIiScore": s_("integer"), "rassSedationScore": s_("integer"),
                       "ventilatorMode": s_("string", enum=modes), "fio2Pct": s_("integer"), "peepCmH2o": s_("number"), "nicuPhototherapyActive": s_("boolean"), "kangarooMotherCare": s_("boolean"), "fluidBalanceMl24h": s_("integer")}}
    schemas["IcuFlowsheet"] = {"type": "object", "required": ["id", "unitType", "bedCode", "patientId", "ventilatorMode", "recordedAt"], "properties": {"id": s_("string"), "facilityId": nul("string"), "unitType": s_("string", enum=units),
        "bedCode": s_("string"), "patientId": s_("string"), "patientName": s_("string", description="Read from the patient record, never from the client"), "sofaScore": s_("integer"), "apacheIiScore": s_("integer"),
        "rassSedationScore": s_("integer"), "ventilatorMode": s_("string", enum=modes), "fio2Pct": s_("integer"), "peepCmH2o": s_("number"), "nicuPhototherapyActive": s_("boolean"), "kangarooMotherCare": s_("boolean"),
        "fluidBalanceMl24h": s_("integer"), "recordedAt": s_("string", format="date-time")}}
    page("IcuFlowsheetPage", "IcuFlowsheet")
    schemas["PortalLinkRequest"] = {"type": "object", "required": ["patientId", "accountId"], "properties": {"patientId": s_("string"), "accountId": s_("string", minLength=1, description="The subject (sub) of the patient's token")}}
    schemas["PortalLink"] = {"type": "object", "required": ["id", "patientId", "accountId", "status", "linkedBy", "linkedAt"], "properties": {"id": s_("string"), "patientId": s_("string"), "accountId": s_("string"),
        "status": s_("string", enum=["active", "revoked"]), "linkedBy": s_("string"), "linkedAt": s_("string", format="date-time"), "revokedBy": nul("string"), "revokedAt": nul("string", format="date-time")}}
    page("PortalLinkPage", "PortalLink")
    schemas["PortalPatient"] = {"type": "object", "required": ["id", "clinicNumber", "fullName", "ageYears", "gender"], "properties": {"id": s_("string"), "clinicNumber": s_("string"), "fullName": s_("string"),
        "ageYears": s_("integer"), "gender": s_("string"), "preferredLanguage": nul("string")}}
    schemas["PortalPatientList"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("PortalPatient"))}}
    err = {"default": {"$ref": "#/components/responses/Problem"}}
    bad = {"400": {"$ref": "#/components/responses/Problem"}}
    nf = {"404": {"$ref": "#/components/responses/Problem"}}
    forb = {"403": {"$ref": "#/components/responses/Problem"}, "409": {"$ref": "#/components/responses/Problem"}}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    tag, prod = ["inpatient_acute"], "inpatient-ward-management"
    base = "/api/v1/inpatient-acute/icu-flowsheets"
    paths[base] = {
        "get": {"tags": tag, "operationId": "listIcuFlowsheets", "x-opes-product": prod, "parameters": [{"name": "patientId", "in": "query", "schema": s_("string")}, {"name": "unitType", "in": "query", "schema": s_("string", enum=units)}] + cl,
                "responses": {**jok("200", "Page", ref("IcuFlowsheetPage")), **bad, **forb, **err}},
        "post": {"tags": tag, "operationId": "recordIcuFlowsheet", "x-opes-product": prod, "description": "CLINICAL-RISK. Append-only critical-care entry (admin or clinician). Patient name, author and time are the server's. Idempotent on the key.",
                 "parameters": [idp], "requestBody": jbody("IcuFlowsheetRequest"), "responses": {**jok("201", "Recorded", ref("IcuFlowsheet")), **bad, **forb, **nf, **err}}}
    paths[base + "/{id}"] = {"get": {"tags": tag, "operationId": "getIcuFlowsheet", "x-opes-product": prod, "parameters": [pid], "responses": {**jok("200", "OK", ref("IcuFlowsheet")), **forb, **nf, **err}}}
    tag, prod = ["patient_access"], "patient-health-id"
    base = "/api/v1/patient-access"
    paths[base + "/portal-links"] = {
        "get": {"tags": tag, "operationId": "listPortalLinks", "x-opes-product": prod, "description": "Admin only.", "parameters": [{"name": "patientId", "in": "query", "schema": s_("string")}, {"name": "accountId", "in": "query", "schema": s_("string")}] + cl,
                "responses": {**jok("200", "Page", ref("PortalLinkPage")), **bad, **forb, **err}},
        "post": {"tags": tag, "operationId": "linkPortalAccount", "x-opes-product": prod, "description": "Admin only. Links a portal account (the subject of a patient token) to a patient; idempotent (an active link is returned unchanged). Without a link a patient token reads nothing.",
                 "requestBody": jbody("PortalLinkRequest"), "responses": {**jok("201", "Linked", ref("PortalLink")), **bad, **forb, **nf, **err}}}
    paths[base + "/portal-links/{id}/revoke"] = {"post": {"tags": tag, "operationId": "revokePortalLink", "x-opes-product": prod, "description": "Admin only. The link stays as history.", "parameters": [pid],
        "responses": {**jok("200", "Revoked", ref("PortalLink")), **bad, **forb, **nf, **err}}}
    paths[base + "/portal/patients"] = {"get": {"tags": tag, "operationId": "listMyPortalPatients", "x-opes-product": prod, "description": "Role patient only: the patients linked to the caller's account.",
        "responses": {**jok("200", "OK", ref("PortalPatientList")), **forb, **err}}}
    paths[base + "/portal/patients/{id}"] = {"get": {"tags": tag, "operationId": "getMyPortalPatient", "x-opes-product": prod, "description": "Role patient only. A patient that is not linked to the caller answers 404, the same as one that does not exist.", "parameters": [pid],
        "responses": {**jok("200", "OK", ref("PortalPatient")), **forb, **nf, **err}}}


def typed_care_workflow(paths, schemas):
    """Care workflow automation (D370-D389): role worklists, dispense/administration actions (flag api.hospital_operations) and the clinic catalogues (flag api.revenue_cycle). All flags default OFF."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    page = lambda name, item: schemas.__setitem__(name, {"type": "object", "required": ["items"], "properties": {"items": arr(ref(item)), "nextCursor": nul("string")}})
    queues = ["triage", "doctor", "pharmacy", "lab", "imaging", "admission", "cashier"]
    stt = ["open", "done", "cancelled"]
    kinds = ["medication", "lab_test", "imaging", "service", "bed", "package"]
    schemas["WorkItem"] = {"type": "object", "required": ["id", "queue", "patientId", "title", "priority", "status", "version"], "properties": {"id": s_("string"), "facilityId": nul("string"), "queue": s_("string", enum=queues), "patientId": s_("string"),
        "patientName": s_("string"), "refType": s_("string"), "refId": s_("string"), "title": s_("string"), "priority": s_("string", enum=["routine", "urgent", "stat"]), "quantity": nul("integer", description="Pharmacy items: quantity to dispense"),
        "detail": {"type": "object", "additionalProperties": s_("string")}, "status": s_("string", enum=stt), "createdAt": s_("string", format="date-time"), "completedAt": nul("string", format="date-time"), "version": s_("integer", format="int64")}}
    page("WorkItemPage", "WorkItem")
    schemas["CheckInRequest"] = {"type": "object", "required": ["patientId"], "properties": {"patientId": s_("string")}}
    schemas["AdmissionRequestRequest"] = {"type": "object", "required": ["patientId", "provisionalDiagnosis"], "properties": {"patientId": s_("string"), "provisionalDiagnosis": s_("string", minLength=1), "wardCategory": nul("string")}}
    schemas["DispenseResult"] = {"type": "object", "required": ["item", "requested", "deducted", "missing", "unpriced", "replay"], "properties": {"item": ref("WorkItem"), "requested": s_("integer"), "deducted": s_("integer", description="min(on hand, requested): stock never goes below zero"),
        "missing": s_("integer", description="Recorded as an open stock shortfall"), "unpriced": s_("boolean", description="No clinic tariff for the drug: the charge line is flagged for the cashier"), "replay": s_("boolean")}}
    schemas["AdministrationRequest"] = {"type": "object", "required": ["patientId", "kind", "itemRef", "quantity"], "properties": {"patientId": s_("string"), "kind": s_("string", enum=["treatment", "procedure", "service", "medication"]),
        "itemRef": s_("string", minLength=1, description="Catalogue code or name of the service; priced from the clinic tariff"), "description": nul("string"), "quantity": s_("integer", minimum=1)}}
    schemas["Administration"] = {"type": "object", "required": ["id", "patientId", "kind", "itemRef", "quantity", "unpriced", "replay"], "properties": {"id": s_("string"), "patientId": s_("string"), "kind": s_("string"), "itemRef": s_("string"),
        "quantity": s_("integer"), "invoiceId": nul("string"), "unpriced": s_("boolean"), "replay": s_("boolean")}}
    schemas["CatalogueItemRequest"] = {"type": "object", "required": ["kind", "code", "name"], "properties": {"kind": s_("string", enum=kinds), "code": s_("string", minLength=1, description="Unique per kind (case-insensitive)"), "name": s_("string", minLength=1),
        "tariffCode": nul("string", description="The clinic tariff (minsanteTariffCode) that prices this item; none => charges are flagged unpriced")}}
    schemas["CatalogueItemUpdateRequest"] = {"type": "object", "required": ["version"], "properties": {"version": s_("integer", format="int64"), "name": nul("string"), "tariffCode": nul("string"), "active": nul("boolean")}}
    schemas["CatalogueItem"] = {"type": "object", "required": ["id", "kind", "code", "name", "active", "version"], "properties": {"id": s_("string"), "kind": s_("string", enum=kinds), "code": s_("string"), "name": s_("string"), "tariffCode": nul("string"),
        "active": s_("boolean"), "createdAt": s_("string", format="date-time"), "updatedAt": s_("string", format="date-time"), "version": s_("integer", format="int64")}}
    page("CatalogueItemPage", "CatalogueItem")
    schemas["CatalogueImportRow"] = {"type": "object", "required": ["kind", "code", "name"], "properties": {"kind": s_("string", enum=kinds), "code": s_("string"), "name": s_("string"), "tariffCode": nul("string"), "active": nul("boolean")}}
    schemas["CatalogueImportRequest"] = {"type": "object", "description": "Either items (JSON) or csv (header kind,code,name,tariffCode[,active]); at most 2000 rows.", "properties": {"items": arr(ref("CatalogueImportRow")), "csv": nul("string")}}
    schemas["CatalogueImportResult"] = {"type": "object", "required": ["created", "updated", "unchanged"], "properties": {"created": s_("integer"), "updated": s_("integer"), "unchanged": s_("integer")}}
    err = {"default": {"$ref": "#/components/responses/Problem"}}
    bad = {"400": {"$ref": "#/components/responses/Problem"}}
    nf = {"404": {"$ref": "#/components/responses/Problem"}}
    forb = {"403": {"$ref": "#/components/responses/Problem"}, "409": {"$ref": "#/components/responses/Problem"}}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    tag, prod = ["hospital_operations"], "clinical-records"
    base = "/api/v1/hospital-operations"
    paths[base + "/queues/{queue}"] = {"get": {"tags": tag, "operationId": "listWorkQueue", "x-opes-product": prod, "description": "Role worklist, oldest first, facility scoped, cursor paginated. Default status open. Fed automatically by the clinic workflow events.",
        "parameters": [{"name": "queue", "in": "path", "required": True, "schema": s_("string", enum=queues)}, {"name": "status", "in": "query", "schema": s_("string", enum=stt)}, {"name": "patientId", "in": "query", "schema": s_("string")}] + cl,
        "responses": {**jok("200", "Page", ref("WorkItemPage")), **bad, **forb, **err}}}
    paths[base + "/worklist-items/{id}"] = {"get": {"tags": tag, "operationId": "getWorkItem", "x-opes-product": prod, "parameters": [pid], "responses": {**jok("200", "OK", ref("WorkItem")), **nf, **forb, **err}}}
    paths[base + "/worklist-items/{id}/complete"] = {"post": {"tags": tag, "operationId": "completeWorkItem", "x-opes-product": prod, "description": "Admin or clinician. Pharmacy items are completed by dispensing.", "parameters": [pid],
        "responses": {**jok("200", "Done", ref("WorkItem")), **bad, **forb, **nf, **err}}}
    paths[base + "/worklist-items/{id}/dispense"] = {"post": {"tags": tag, "operationId": "dispenseWorkItem", "x-opes-product": prod, "description": "CLINICAL-RISK (stock + billing). Deducts min(on hand, quantity) from the lot (movement record), records a shortfall for the rest, charges the dispensed quantity at the clinic tariff and completes the item, in one transaction. Idempotent.",
        "parameters": [pid], "responses": {**jok("200", "Dispensed", ref("DispenseResult")), **bad, **forb, **nf, **err}}}
    paths[base + "/check-ins"] = {"post": {"tags": tag, "operationId": "checkInPatient", "x-opes-product": prod, "description": "A returning patient joins the triage queue (first registration does it automatically).", "parameters": [idp],
        "requestBody": jbody("CheckInRequest"), "responses": {**jok("201", "Queued", ref("WorkItem")), **bad, **forb, **nf, **err}}}
    paths[base + "/admission-requests"] = {"post": {"tags": tag, "operationId": "requestAdmission", "x-opes-product": prod, "description": "The doctor's admission order: appears in the admission queue until the patient is admitted.", "parameters": [idp],
        "requestBody": jbody("AdmissionRequestRequest"), "responses": {**jok("201", "Queued", ref("WorkItem")), **bad, **forb, **nf, **err}}}
    paths[base + "/administrations"] = {"post": {"tags": tag, "operationId": "recordAdministration", "x-opes-product": prod, "description": "CLINICAL-RISK (billing). A treatment/procedure/service/medication given is charged automatically on the open invoice at the clinic tariff (no tariff => flagged unpriced line). Idempotent on the key.",
        "parameters": [idp], "requestBody": jbody("AdministrationRequest"), "responses": {**jok("201", "Recorded", ref("Administration")), **bad, **forb, **nf, **err}}}
    rtag, rprod = ["revenue_cycle"], "billing-payments"
    rb = "/api/v1/revenue-cycle/catalogue-items"
    paths[rb] = {
        "get": {"tags": rtag, "operationId": "listCatalogueItems", "x-opes-product": rprod, "parameters": [{"name": "kind", "in": "query", "schema": s_("string", enum=kinds)}, {"name": "active", "in": "query", "schema": s_("boolean")}] + cl,
                "responses": {**jok("200", "Page", ref("CatalogueItemPage")), **bad, **forb, **err}},
        "post": {"tags": rtag, "operationId": "createCatalogueItem", "x-opes-product": rprod, "description": "Admin only (placeholder). The clinic's own medication / lab test / imaging / service / bed catalogue; nothing is seeded.", "parameters": [idp],
                 "requestBody": jbody("CatalogueItemRequest"), "responses": {**jok("201", "Created", ref("CatalogueItem")), **bad, **forb, **err}}}
    paths[rb + "/{id}"] = {
        "get": {"tags": rtag, "operationId": "getCatalogueItem", "x-opes-product": rprod, "parameters": [pid], "responses": {**jok("200", "OK", ref("CatalogueItem")), **nf, **forb, **err}},
        "put": {"tags": rtag, "operationId": "updateCatalogueItem", "x-opes-product": rprod, "description": "Admin only. Items are deactivated, never deleted.", "parameters": [pid], "requestBody": jbody("CatalogueItemUpdateRequest"),
                "responses": {**jok("200", "Updated", ref("CatalogueItem")), **bad, **forb, **nf, **err}}}
    paths[rb + "/import"] = {"post": {"tags": rtag, "operationId": "importCatalogueItems", "x-opes-product": rprod, "description": "Admin only. JSON or CSV (also for catalogue data exported from the TypeScript app). Upserts by (kind, code): a second identical import changes nothing. All or nothing.",
        "requestBody": jbody("CatalogueImportRequest"), "responses": {**jok("200", "Imported", ref("CatalogueImportResult")), **bad, **forb, **err}}}


def typed_revenue_cycle(paths, schemas):
    """Typed invoices and payments (Pass 3C-1). Flag api.revenue_cycle (default OFF). CLINICAL-RISK flag: billing. Money is whole XAF."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    cat = ["consultation", "lab", "pharmacy", "ward", "bed", "procedure"]
    meth = ["cash", "mobile_money", "insurance", "bank_transfer"]
    st = ["draft", "unpaid", "partial", "paid", "void"]
    xaf = lambda **k: s_("integer", **{"format": "int64", "minimum": 0, "description": "Whole XAF (no minor unit)", **k})
    page = lambda name, item: schemas.__setitem__(name, {"type": "object", "required": ["items"], "properties": {"items": arr(ref(item)), "nextCursor": nul("string")}})
    schemas["InvoiceLineRequest"] = {"type": "object", "required": ["description", "quantity", "unitPrice", "category"], "properties": {"description": s_("string", minLength=1), "quantity": s_("integer", minimum=1), "unitPrice": xaf(), "category": s_("string", enum=cat)}}
    schemas["InvoiceLine"] = {"type": "object", "required": ["description", "quantity", "unitPrice", "total", "category"], "properties": {"description": s_("string"), "quantity": s_("integer"), "unitPrice": xaf(), "total": xaf(description="quantity x unitPrice, computed by the server"), "category": s_("string", enum=cat),
        "unpriced": s_("boolean", description="Automatic charge with no clinic tariff configured: unit price 0, the cashier must price it"), "tariffCode": nul("string", description="Tariff that priced an automatic charge line")}}
    schemas["InvoiceRequest"] = {"type": "object", "required": ["patientId", "dueDate", "lines"], "properties": {"patientId": s_("string"), "dueDate": s_("string", format="date"), "status": s_("string", enum=["draft", "unpaid"], default="unpaid"),
        "lines": {**arr(ref("InvoiceLineRequest")), "minItems": 1}, "tax": {**xaf(), "default": 0, "description": "Tax AMOUNT in XAF as supplied; the server invents no rate"}, "discount": {**xaf(), "default": 0}, "insurancePolicyId": nul("string")}}
    schemas["Invoice"] = {"type": "object", "required": ["id", "invoiceNumber", "patientId", "status", "lines", "subtotal", "tax", "discount", "totalAmount", "balanceDue", "version"], "properties": {
        "id": s_("string"), "facilityId": nul("string"), "invoiceNumber": s_("string", description="INV-YYYY-NNN per facility and year; first number configurable (TypeScript seeded 81)"), "patientId": s_("string"), "patientName": s_("string"),
        "issuedAt": s_("string", format="date-time"), "dueDate": s_("string", format="date"), "status": s_("string", enum=st), "lines": arr(ref("InvoiceLine")), "subtotal": xaf(description="Sum of line totals, computed by the server"),
        "tax": xaf(), "discount": xaf(), "totalAmount": xaf(description="subtotal + tax - discount, computed by the server"), "balanceDue": xaf(), "insurancePolicyId": nul("string"), "version": s_("integer", format="int64")}}
    page("InvoicePage", "Invoice")
    schemas["PaymentRequest"] = {"type": "object", "required": ["amount", "method"], "properties": {"amount": {**xaf(), "minimum": 1, "description": "Whole XAF; cannot exceed the balance due"}, "method": s_("string", enum=meth), "provider": nul("string", description="MTN, Orange, AXA, CNPS..."),
        "reference": nul("string", description="Required for non-cash; unique per method and provider")}}
    schemas["Payment"] = {"type": "object", "required": ["id", "paymentNumber", "invoiceId", "amount", "method", "paidAt"], "properties": {"id": s_("string"), "facilityId": nul("string"), "paymentNumber": s_("string", description="PAY-YYYY-NNN; first number configurable (TypeScript seeded 101)"),
        "invoiceId": s_("string"), "amount": xaf(), "method": s_("string", enum=meth), "provider": nul("string"), "reference": s_("string"), "paidAt": s_("string", format="date-time"),
        "shiftId": nul("string", description="The recording cashier's open shift, if any (cash/MTN/Orange/insurance totals accrue there)")}}
    page("PaymentPage", "Payment")
    err = {"default": {"$ref": "#/components/responses/Problem"}}
    bad = {"400": {"$ref": "#/components/responses/Problem"}}
    nf = {"404": {"$ref": "#/components/responses/Problem"}}
    forb = {"403": {"$ref": "#/components/responses/Problem"}, "409": {"$ref": "#/components/responses/Problem"}}
    tag, prod = ["revenue_cycle"], "billing-payments"
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    base = "/api/v1/revenue-cycle"
    paths[base + "/invoices"] = {
        "get": {"tags": tag, "operationId": "listInvoices", "x-opes-product": prod, "parameters": [{"name": "patientId", "in": "query", "schema": s_("string")}, {"name": "status", "in": "query", "schema": s_("string", enum=st)}] + cl,
                "responses": {**jok("200", "Page", ref("InvoicePage")), **bad, **err}},
        "post": {"tags": tag, "operationId": "createInvoice", "x-opes-product": prod, "description": "CLINICAL-RISK (billing). Admin only (placeholder). Totals are computed by the server; the patient name comes from the patient record.", "parameters": [idp],
                 "requestBody": jbody("InvoiceRequest"), "responses": {**jok("201", "Issued", ref("Invoice")), **bad, **forb, **nf, **err}}}
    paths[base + "/invoices/{id}"] = {"get": {"tags": tag, "operationId": "getInvoice", "x-opes-product": prod, "parameters": [pid], "responses": {**jok("200", "OK", ref("Invoice")), **nf, **err}}}
    paths[base + "/invoices/{id}/payments"] = {
        "get": {"tags": tag, "operationId": "listInvoicePayments", "x-opes-product": prod, "parameters": [pid] + cl, "responses": {**jok("200", "Page", ref("PaymentPage")), **nf, **err}},
        "post": {"tags": tag, "operationId": "recordPayment", "x-opes-product": prod, "description": "CLINICAL-RISK (billing). Locks the invoice; only unpaid/partial invoices accept payments; overpayment is rejected (TypeScript silently clamped it).",
                 "parameters": [pid, idp], "requestBody": jbody("PaymentRequest"), "responses": {**jok("201", "Recorded", ref("Payment")), **bad, **forb, **nf, **err}}}
    paths[base + "/payments"] = {"get": {"tags": tag, "operationId": "listPayments", "x-opes-product": prod, "parameters": [{"name": "invoiceId", "in": "query", "schema": s_("string")}] + cl, "responses": {**jok("200", "Page", ref("PaymentPage")), **bad, **err}}}
    paths[base + "/invoices/by-patient/{patientId}"] = {"get": {"tags": tag, "operationId": "listPatientInvoices", "x-opes-product": prod, "description": "Invoices of one patient, newest first (patient chart use; staff roles only). The patient must exist in the caller's facility scope.",
        "parameters": [{"name": "patientId", "in": "path", "required": True, "schema": s_("string")}] + cl, "responses": {**jok("200", "Page", ref("InvoicePage")), **bad, **forb, **nf, **err}}}
    paths[base + "/payments/{id}"] = {"get": {"tags": tag, "operationId": "getPayment", "x-opes-product": prod, "parameters": [pid], "responses": {**jok("200", "OK", ref("Payment")), **nf, **err}}}


def typed_programs_and_alerts(paths, schemas):
    """Typed antenatal/HIV enrolments (specialties) and advisories (public_health), Pass 3C-2. Flags api.specialties / api.public_health (default OFF)."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    page = lambda name, item: schemas.__setitem__(name, {"type": "object", "required": ["items"], "properties": {"items": arr(ref(item)), "nextCursor": nul("string")}})
    ps = ["active", "completed", "terminated"]
    hs = ["active", "lost_to_followup", "transferred", "deceased"]
    schemas["PregnancyRequest"] = {"type": "object", "required": ["patientId", "expectedDeliveryDate", "gravidity", "parity"], "properties": {"patientId": s_("string"), "expectedDeliveryDate": s_("string", format="date"),
        "gravidity": s_("integer", minimum=0), "parity": s_("integer", minimum=0), "status": s_("string", enum=ps, default="active"), "riskFactors": arr(s_("string"))}}
    schemas["PregnancyRecord"] = {"type": "object", "required": ["id", "patientId", "expectedDeliveryDate", "gravidity", "parity", "status", "riskFactors", "version"], "properties": {"id": s_("string"), "facilityId": nul("string"),
        "patientId": s_("string"), "expectedDeliveryDate": s_("string", format="date"), "gravidity": s_("integer"), "parity": s_("integer"), "status": s_("string", enum=ps), "riskFactors": arr(s_("string")),
        "enrolledAt": s_("string", format="date-time"), "version": s_("integer", format="int64")}}
    page("PregnancyRecordPage", "PregnancyRecord")
    schemas["HivProgramRequest"] = {"type": "object", "required": ["patientId", "enrollmentDate", "regimen"], "properties": {"patientId": s_("string"), "enrollmentDate": s_("string", format="date"), "artStartDate": nul("string", format="date"),
        "regimen": s_("string", minLength=1), "latestViralLoad": nul("integer", format="int64", minimum=0), "latestCd4": nul("integer", format="int64", minimum=0), "status": s_("string", enum=hs, default="active")}}
    schemas["HivProgramRecord"] = {"type": "object", "required": ["id", "patientId", "enrollmentDate", "regimen", "status", "version"], "properties": {"id": s_("string"), "facilityId": nul("string"), "patientId": s_("string"),
        "enrollmentDate": s_("string", format="date"), "artStartDate": nul("string", format="date"), "regimen": s_("string"), "latestViralLoad": nul("integer", format="int64"), "latestCd4": nul("integer", format="int64"),
        "status": s_("string", enum=hs), "enrolledAt": s_("string", format="date-time"), "version": s_("integer", format="int64")}}
    page("HivProgramRecordPage", "HivProgramRecord")
    cats = ["epidemic", "vaccination", "ministry_notice"]
    sev = ["low", "medium", "high", "critical"]
    schemas["PublicHealthAlertRequest"] = {"type": "object", "required": ["title", "category", "severity", "description"], "properties": {"title": s_("string", minLength=1), "category": s_("string", enum=cats), "severity": s_("string", enum=sev),
        "description": s_("string", minLength=1), "region": nul("string"), "actionRequired": nul("string"), "facilityId": nul("string", description="Omit for a tenant-wide advisory")}}
    schemas["PublicHealthAlert"] = {"type": "object", "required": ["id", "title", "category", "severity", "publishedDate", "description", "version"], "properties": {"id": s_("string"), "facilityId": nul("string"), "title": s_("string"),
        "category": s_("string", enum=cats), "severity": s_("string", enum=sev), "publishedDate": s_("string", format="date"), "description": s_("string"), "region": nul("string"), "actionRequired": nul("string"),
        "version": s_("integer", format="int64")}}
    page("PublicHealthAlertPage", "PublicHealthAlert")
    err = {"default": {"$ref": "#/components/responses/Problem"}}
    bad = {"400": {"$ref": "#/components/responses/Problem"}}
    nf = {"404": {"$ref": "#/components/responses/Problem"}}
    forb = {"403": {"$ref": "#/components/responses/Problem"}, "409": {"$ref": "#/components/responses/Problem"}}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    pq = {"name": "patientId", "in": "query", "schema": s_("string")}
    def crud(base, tag, prod, single, plural, req, item, pg, filters, desc):
        paths[base] = {
            "get": {"tags": tag, "operationId": "list" + plural, "x-opes-product": prod, "parameters": filters + cl, "responses": {**jok("200", "Page", ref(pg)), **bad, **err}},
            "post": {"tags": tag, "operationId": "create" + single, "x-opes-product": prod, "description": desc, "parameters": [idp], "requestBody": jbody(req), "responses": {**jok("201", "Created", ref(item)), **bad, **forb, **nf, **err}}}
        paths[base + "/{id}"] = {"get": {"tags": tag, "operationId": "get" + single, "x-opes-product": prod, "parameters": [pid], "responses": {**jok("200", "OK", ref(item)), **nf, **err}}}
    crud("/api/v1/specialties/pregnancy-records", ["specialties"], "specialty-programs", "PregnancyRecord", "PregnancyRecords", "PregnancyRequest", "PregnancyRecord", "PregnancyRecordPage",
         [pq, {"name": "status", "in": "query", "schema": s_("string", enum=ps)}], "CLINICAL-RISK. Clinician only (placeholder). Enrolment only: the TypeScript had no scoring, schedule or status workflow, none is invented.")
    crud("/api/v1/specialties/hiv-program-records", ["specialties"], "specialty-programs", "HivProgramRecord", "HivProgramRecords", "HivProgramRequest", "HivProgramRecord", "HivProgramRecordPage",
         [pq, {"name": "status", "in": "query", "schema": s_("string", enum=hs)}], "CLINICAL-RISK, highly confidential: reads exclude platform staff. Enrolment only; events carry ids only.")
    crud("/api/v1/public-health/public-health-alerts", ["public_health"], "public-health-surveillance", "PublicHealthAlert", "PublicHealthAlerts", "PublicHealthAlertRequest", "PublicHealthAlert", "PublicHealthAlertPage",
         [{"name": "category", "in": "query", "schema": s_("string", enum=cats)}, {"name": "severity", "in": "query", "schema": s_("string", enum=sev)}, {"name": "region", "in": "query", "schema": s_("string")}],
         "Admin only (placeholder). Published once; the published date is set by the server.")


def typed_tb_and_emergency(paths, schemas):
    """Pass 10E (D480-D487): TB DOTS enrolments (specialties, flag api.specialties) and emergency broadcasts (hospital_operations, flag api.hospital_operations), both default OFF; plus their legacy importers."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items, **k: {"type": "array", "items": items, **k}
    page = lambda name, item: schemas.__setitem__(name, {"type": "object", "required": ["items"], "properties": {"items": arr(ref(item)), "nextCursor": nul("string")}})
    err = {"default": {"$ref": "#/components/responses/Problem"}}
    bad = {"400": {"$ref": "#/components/responses/Problem"}}
    nf = {"404": {"$ref": "#/components/responses/Problem"}}
    forb = {"403": {"$ref": "#/components/responses/Problem"}, "409": {"$ref": "#/components/responses/Problem"}}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    # ---- TB DOTS ----
    phases = ["Intensive (2HRZE)", "Continuation (4HR)"]
    gx = ["MTB Detected / RIF Sensitive", "Smear Negative / Clinical TB"]
    ts_ = ["active", "completed"]
    schemas["TbDotsRequest"] = {"type": "object", "required": ["patientId", "phase", "geneXpertStatus"], "properties": {"patientId": s_("string"), "enrollmentDate": s_("string", format="date", description="Defaults to today (TypeScript)"),
        "phase": s_("string", enum=phases), "geneXpertStatus": s_("string", enum=gx), "adherencePct": s_("integer", minimum=0, maximum=100, default=100, description="TypeScript default 100"), "status": s_("string", enum=ts_, default="active")}}
    schemas["TbDotsRecord"] = {"type": "object", "required": ["id", "patientId", "enrollmentDate", "phase", "geneXpertStatus", "adherencePct", "status", "version"], "properties": {"id": s_("string"), "facilityId": nul("string"), "patientId": s_("string"),
        "enrollmentDate": s_("string", format="date"), "phase": s_("string", enum=phases), "geneXpertStatus": s_("string", enum=gx), "adherencePct": s_("integer"), "status": s_("string", enum=ts_),
        "enrolledAt": s_("string", format="date-time"), "version": s_("integer", format="int64")}}
    page("TbDotsRecordPage", "TbDotsRecord")
    tb = "/api/v1/specialties/tb-dots-records"
    tag, prod = ["specialties"], "specialty-programs"
    paths[tb] = {
        "get": {"tags": tag, "operationId": "listTbDotsRecords", "x-opes-product": prod, "parameters": [{"name": "patientId", "in": "query", "schema": s_("string")}, {"name": "status", "in": "query", "schema": s_("string", enum=ts_)}] + cl,
                "responses": {**jok("200", "Page", ref("TbDotsRecordPage")), **bad, **err}},
        "post": {"tags": tag, "operationId": "createTbDotsRecord", "x-opes-product": prod, "description": "CLINICAL-RISK. Clinician only (placeholder). Enrolment only: the TypeScript had no edit, scoring or schedule (phase/GeneXpert/status are its literals verbatim).",
                 "parameters": [idp], "requestBody": jbody("TbDotsRequest"), "responses": {**jok("201", "Created", ref("TbDotsRecord")), **bad, **forb, **nf, **err}}}
    paths[tb + "/{id}"] = {"get": {"tags": tag, "operationId": "getTbDotsRecord", "x-opes-product": prod, "parameters": [pid], "responses": {**jok("200", "OK", ref("TbDotsRecord")), **nf, **err}}}
    schemas["TbDotsMigrationRequest"] = {"type": "object", "required": ["facilityId", "data"], "properties": {"facilityId": s_("string"), "dryRun": s_("boolean", default=False),
        "data": {"type": "object", "description": "The legacy TB list (localStorage mobileemr_tb_dots_v1) under tbRecords", "additionalProperties": True, "properties": {"tbRecords": arr({"type": "object"}, maxItems=10000)}}}}
    paths[tb.replace("tb-dots-records", "migrations/tb-dots")] = {"post": {"tags": tag, "operationId": "runTbDotsMigration", "x-opes-product": prod,
        "description": "Admin only; flag api.specialties. Idempotent (existing ids skipped, never overwritten). Patients resolve through patient_access and must belong to facilityId. enrolledAt is the import time.",
        "requestBody": jbody("TbDotsMigrationRequest"), "responses": {"200": {"description": "Reconciliation report", "content": {"application/json": {"schema": ref("ReconciliationReport")}}}, "403": {"$ref": "#/components/responses/Problem"}, **err}}}
    # ---- emergency broadcasts ----
    codes = ["code_blue", "code_red", "code_yellow", "code_black", "code_pink", "trauma"]
    sts = ["active", "acknowledged", "resolved"]
    schemas["EmergencyTriggerRequest"] = {"type": "object", "required": ["facilityId", "codeType", "title", "location", "initiatorName", "initiatorRole"], "properties": {"facilityId": s_("string"), "codeType": s_("string", enum=codes), "title": s_("string", minLength=1),
        "location": s_("string", minLength=1), "wardId": nul("string"), "patientId": nul("string"), "patientName": nul("string"), "initiatorName": s_("string", minLength=1), "initiatorRole": s_("string", minLength=1), "notes": nul("string")}}
    schemas["EmergencyAcknowledgeRequest"] = {"type": "object", "required": ["responderName", "role"], "properties": {"responderName": s_("string", minLength=1), "role": s_("string", minLength=1)}}
    schemas["EmergencyToggleRequest"] = {"type": "object", "required": ["responderName"], "properties": {"responderName": s_("string", minLength=1)}}
    schemas["EmergencyStandDownRequest"] = {"type": "object", "required": ["resolverName"], "properties": {"resolverName": s_("string", minLength=1)}}
    schemas["EmergencyBroadcast"] = {"type": "object", "required": ["id", "codeType", "title", "location", "initiatorName", "initiatorRole", "initiatedAt", "status", "acknowledgedBy", "checklist", "delivery", "version"], "properties": {
        "id": s_("string"), "facilityId": nul("string"), "codeType": s_("string", enum=codes), "title": s_("string"), "location": s_("string"), "wardId": nul("string"), "patientId": nul("string"), "patientName": nul("string"),
        "initiatorName": s_("string"), "initiatorRole": s_("string"), "initiatedAt": s_("string", format="date-time"), "notes": nul("string"), "status": s_("string", enum=sts),
        "acknowledgedBy": arr({"type": "object", "required": ["name", "role", "timestamp"], "properties": {"name": s_("string"), "role": s_("string"), "timestamp": s_("string", format="date-time")}}),
        "checklist": arr({"type": "object", "required": ["id", "label", "checked"], "properties": {"id": s_("string"), "label": s_("string"), "checked": s_("boolean"), "checkedBy": nul("string"), "checkedAt": nul("string", format="date-time")}}),
        "resolvedAt": nul("string", format="date-time"), "resolvedBy": nul("string"),
        "delivery": s_("string", enum=["queued"], description="Server-owned delivery state. Always 'queued': there is no push channel, so a broadcast is never reported as delivered"), "version": s_("integer", format="int64")}}
    page("EmergencyBroadcastPage", "EmergencyBroadcast")
    tag, prod = ["hospital_operations"], "resource-scheduling"
    eb = "/api/v1/hospital-operations/emergency-broadcasts"
    paths[eb] = {
        "get": {"tags": tag, "operationId": "listEmergencyBroadcasts", "x-opes-product": prod, "description": "Newest first (history; the TypeScript kept only the last 30).", "parameters": [{"name": "status", "in": "query", "schema": s_("string", enum=sts)},
                {"name": "codeType", "in": "query", "schema": s_("string", enum=codes)}] + cl, "responses": {**jok("200", "Page", ref("EmergencyBroadcastPage")), **bad, **err}},
        "post": {"tags": tag, "operationId": "triggerEmergencyBroadcast", "x-opes-product": prod, "description": "Admin or clinician (placeholder). Starts active with the initiator as first acknowledger and the code's default checklist (TypeScript text, CLINICAL-REVIEW). Delivery stays 'queued'. Audited as UPDATE_SYSTEM_CONFIG.",
                 "parameters": [idp], "requestBody": jbody("EmergencyTriggerRequest"), "responses": {**jok("201", "Triggered", ref("EmergencyBroadcast")), **bad, **forb, **nf, **err}}}
    paths[eb + "/{id}"] = {"get": {"tags": tag, "operationId": "getEmergencyBroadcast", "x-opes-product": prod, "parameters": [pid], "responses": {**jok("200", "OK", ref("EmergencyBroadcast")), **nf, **err}}}
    paths[eb + "/{id}/acknowledge"] = {"post": {"tags": tag, "operationId": "acknowledgeEmergencyBroadcast", "x-opes-product": prod, "description": "A responder already listed (same name) changes nothing; a new one is appended and the status becomes acknowledged. 409 when resolved.",
        "parameters": [pid], "requestBody": jbody("EmergencyAcknowledgeRequest"), "responses": {**jok("200", "OK", ref("EmergencyBroadcast")), **bad, **forb, **nf, **err}}}
    paths[eb + "/{id}/checklist/{itemId}/toggle"] = {"post": {"tags": tag, "operationId": "toggleEmergencyChecklistItem", "x-opes-product": prod, "description": "Flips the item (checking records who and when). Unknown item: 400 (the TypeScript ignored it). A retried Idempotency-Key does not flip it back.",
        "parameters": [pid, {"name": "itemId", "in": "path", "required": True, "schema": s_("string")}, idp], "requestBody": jbody("EmergencyToggleRequest"), "responses": {**jok("200", "OK", ref("EmergencyBroadcast")), **bad, **forb, **nf, **err}}}
    paths[eb + "/{id}/stand-down"] = {"post": {"tags": tag, "operationId": "standDownEmergencyBroadcast", "x-opes-product": prod, "description": "Resolves the broadcast with who and when. 409 when already resolved.",
        "parameters": [pid], "requestBody": jbody("EmergencyStandDownRequest"), "responses": {**jok("200", "OK", ref("EmergencyBroadcast")), **bad, **forb, **nf, **err}}}
    schemas["EmergencyMigrationRequest"] = {"type": "object", "required": ["facilityId", "data"], "properties": {"facilityId": s_("string"), "dryRun": s_("boolean", default=False),
        "data": {"type": "object", "description": "Legacy broadcasts (localStorage mobileemr_emergency_broadcast_history, with the active one) under emergencyBroadcasts", "additionalProperties": True, "properties": {"emergencyBroadcasts": arr({"type": "object"}, maxItems=10000)}}}}
    paths["/api/v1/hospital-operations/migrations/emergency-broadcasts"] = {"post": {"tags": tag, "operationId": "runEmergencyBroadcastMigration", "x-opes-product": prod,
        "description": "Admin only; flag api.hospital_operations. Idempotent (existing ids skipped). All records take facilityId; delivery is always queued; patient names and notes are never echoed in rejection reasons.",
        "requestBody": jbody("EmergencyMigrationRequest"), "responses": {"200": {"description": "Reconciliation report", "content": {"application/json": {"schema": ref("ReconciliationReport")}}}, "403": {"$ref": "#/components/responses/Problem"}, **err}}}


def typed_cash(paths, schemas):
    """Typed payer conventions, letters of guarantee (PEC) and cashier shifts (Pass 3C-3). Same flag as billing (api.revenue_cycle, default OFF). CLINICAL-RISK flag: billing. Whole XAF."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    xaf = lambda **k: s_("integer", **{"format": "int64", "minimum": 0, "description": "Whole XAF (no minor unit)", **k})
    page = lambda name, item: schemas.__setitem__(name, {"type": "object", "required": ["items"], "properties": {"items": arr(ref(item)), "nextCursor": nul("string")}})
    pt = ["national_social_security", "private_insurer", "mutuelle_de_sante", "csu_uhc", "ngo_sponsor"]
    ch = ["API_REST", "EDI_837", "PAPER_BORDEREAU", "PORTAL"]
    cs = ["active", "pending", "suspended", "expired"]
    pct = lambda: s_("integer", minimum=0, maximum=100)
    schemas["PayerConventionRequest"] = {"type": "object", "required": ["payerName", "payerType", "negotiatedDiscountPct", "defaultCoPayPct", "annualCeilingPerBeneficiaryXaf", "claimSubmissionChannel", "paymentTermsDays", "validFrom", "validUntil"], "properties": {
        "payerName": s_("string", minLength=1), "payerType": s_("string", enum=pt), "negotiatedDiscountPct": pct(), "defaultCoPayPct": pct(), "annualCeilingPerBeneficiaryXaf": xaf(), "claimSubmissionChannel": s_("string", enum=ch),
        "paymentTermsDays": s_("integer", minimum=0), "validFrom": s_("string", format="date"), "validUntil": s_("string", format="date"), "status": s_("string", enum=cs, default="active"), "contactPerson": nul("string"), "contactPhone": nul("string")}}
    schemas["PayerConvention"] = {"type": "object", "required": ["id", "conventionCode", "payerName", "payerType", "status", "version"], "properties": {"id": s_("string"), "conventionCode": s_("string", description="CONV-CMR-YYYY-NN, tenant-wide from 1"),
        "payerName": s_("string"), "payerType": s_("string", enum=pt), "negotiatedDiscountPct": pct(), "defaultCoPayPct": pct(), "annualCeilingPerBeneficiaryXaf": xaf(), "claimSubmissionChannel": s_("string", enum=ch),
        "paymentTermsDays": s_("integer"), "validFrom": s_("string", format="date"), "validUntil": s_("string", format="date"), "status": s_("string", enum=cs), "contactPerson": nul("string"), "contactPhone": nul("string"), "version": s_("integer", format="int64")}}
    page("PayerConventionPage", "PayerConvention")
    svc = ["consultation", "laboratory", "pharmacy", "inpatient_bed", "procedure", "imaging"]
    ls = ["active", "exhausted", "expired", "revoked"]
    schemas["LetterOfGuaranteeRequest"] = {"type": "object", "required": ["patientId", "conventionId", "coveragePct", "ceilingAmountXaf", "coveredServices", "issuedAt", "expiresAt"], "properties": {"patientId": s_("string"), "conventionId": s_("string"),
        "coveragePct": pct(), "ceilingAmountXaf": xaf(), "coveredServices": {**arr(s_("string", enum=svc)), "minItems": 1}, "issuedAt": s_("string", format="date"), "expiresAt": s_("string", format="date"), "diagnosisCode": nul("string"), "notes": nul("string")}}
    schemas["LetterOfGuarantee"] = {"type": "object", "required": ["id", "pecNumber", "patientId", "conventionId", "coveragePct", "ceilingAmountXaf", "consumedAmountXaf", "remainingAmountXaf", "status", "version"], "properties": {"id": s_("string"),
        "facilityId": nul("string"), "pecNumber": s_("string", description="PEC-CM-YYYY-NNNN, tenant-wide, first number 8841 (TypeScript seed)"), "patientId": s_("string"), "patientName": s_("string"), "conventionId": s_("string"), "payerName": s_("string"),
        "coveragePct": pct(), "ceilingAmountXaf": xaf(), "consumedAmountXaf": xaf(), "remainingAmountXaf": xaf(), "coveredServices": arr(s_("string", enum=svc)), "issuedAt": s_("string", format="date"), "expiresAt": s_("string", format="date"),
        "diagnosisCode": nul("string"), "status": s_("string", enum=ls), "notes": nul("string"), "version": s_("integer", format="int64")}}
    page("LetterOfGuaranteePage", "LetterOfGuarantee")
    schemas["PecConsumeRequest"] = {"type": "object", "required": ["amountXaf"], "properties": {"amountXaf": {**xaf(), "minimum": 1, "description": "Cannot exceed the remaining ceiling"}, "reference": nul("string")}}
    ss = ["open", "closed_balanced", "closed_variance"]
    schemas["CashierShiftRequest"] = {"type": "object", "required": ["deskName", "openingFloatXaf"], "properties": {"facilityId": nul("string"), "cashierName": nul("string", description="Defaults to the authenticated actor"), "deskName": s_("string", minLength=1),
        "openingFloatXaf": xaf(), "notes": nul("string")}}
    schemas["CashierShift"] = {"type": "object", "required": ["id", "shiftCode", "status", "openingFloatXaf", "cashCollectedXaf", "expectedClosingCashXaf", "version"], "properties": {"id": s_("string"), "facilityId": nul("string"),
        "shiftCode": s_("string", description="CSH-YYYYMMDD-NN per facility and day"), "cashierName": s_("string"), "deskName": s_("string"), "openedAt": s_("string", format="date-time"), "closedAt": nul("string", format="date-time"), "status": s_("string", enum=ss),
        "openingFloatXaf": xaf(), "cashCollectedXaf": xaf(), "mtnMomoCollectedXaf": xaf(), "orangeMoneyCollectedXaf": xaf(), "insurancePecVouchersXaf": xaf(), "refundsDisbursedXaf": xaf(description="No refund workflow exists yet; always 0"),
        "expectedClosingCashXaf": xaf(description="opening float + cash collected - refunds"), "countedPhysicalCashXaf": nul("integer", format="int64"), "varianceXaf": nul("integer", format="int64", description="counted - expected"), "supervisorSignOff": nul("string"),
        "notes": nul("string"), "version": s_("integer", format="int64")}}
    page("CashierShiftPage", "CashierShift")
    schemas["CloseCashierShiftRequest"] = {"type": "object", "required": ["countedPhysicalCashXaf", "supervisorSignOff"], "properties": {"countedPhysicalCashXaf": xaf(), "supervisorSignOff": s_("string", minLength=1), "notes": nul("string")}}
    err = {"default": {"$ref": "#/components/responses/Problem"}}
    bad = {"400": {"$ref": "#/components/responses/Problem"}}
    nf = {"404": {"$ref": "#/components/responses/Problem"}}
    forb = {"403": {"$ref": "#/components/responses/Problem"}, "409": {"$ref": "#/components/responses/Problem"}}
    tag, prod = ["revenue_cycle"], "billing-payments"
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    base = "/api/v1/revenue-cycle"
    def crud(path, single, plural, req, item, pg, filters, desc):
        paths[base + path] = {
            "get": {"tags": tag, "operationId": "list" + plural, "x-opes-product": prod, "parameters": filters + cl, "responses": {**jok("200", "Page", ref(pg)), **bad, **err}},
            "post": {"tags": tag, "operationId": single[0], "x-opes-product": prod, "description": desc, "parameters": [idp], "requestBody": jbody(req), "responses": {**jok("201", "Created", ref(item)), **bad, **forb, **nf, **err}}}
        paths[base + path + "/{id}"] = {"get": {"tags": tag, "operationId": "get" + single[1], "x-opes-product": prod, "parameters": [pid], "responses": {**jok("200", "OK", ref(item)), **nf, **err}}}
    crud("/payer-conventions", ("registerPayerConvention", "PayerConvention"), "PayerConventions", "PayerConventionRequest", "PayerConvention", "PayerConventionPage", [{"name": "status", "in": "query", "schema": s_("string", enum=cs)}],
         "CLINICAL-RISK (billing). Admin only (placeholder). Registered once; the code is assigned by the server.")
    crud("/letters-of-guarantee", ("issueLetterOfGuarantee", "LetterOfGuarantee"), "LettersOfGuarantee", "LetterOfGuaranteeRequest", "LetterOfGuarantee", "LetterOfGuaranteePage",
         [{"name": "patientId", "in": "query", "schema": s_("string")}, {"name": "status", "in": "query", "schema": s_("string", enum=ls)}], "CLINICAL-RISK (billing). Admin only (placeholder). Starts active with nothing consumed.")
    paths[base + "/letters-of-guarantee/{id}/consumptions"] = {"post": {"tags": tag, "operationId": "consumeLetterOfGuarantee", "x-opes-product": prod, "description": "CLINICAL-RISK (billing). Only an active, unexpired letter; the amount cannot exceed the remaining ceiling (TypeScript silently clamped it); reaching the ceiling exhausts the letter.",
        "parameters": [pid], "requestBody": jbody("PecConsumeRequest"), "responses": {**jok("200", "Consumed", ref("LetterOfGuarantee")), **bad, **forb, **nf, **err}}}
    crud("/cashier-shifts", ("openCashierShift", "CashierShift"), "CashierShifts", "CashierShiftRequest", "CashierShift", "CashierShiftPage", [{"name": "status", "in": "query", "schema": s_("string", enum=ss)}],
         "CLINICAL-RISK (billing). Opens the calling cashier's shift (one open shift per cashier); their payments accrue to it.")
    paths[base + "/cashier-shifts/{id}/close"] = {"post": {"tags": tag, "operationId": "closeCashierShift", "x-opes-product": prod, "description": "CLINICAL-RISK (billing). variance = counted cash - (float + cash collected - refunds); zero => closed_balanced else closed_variance. Supervisor sign-off required.",
        "parameters": [pid], "requestBody": jbody("CloseCashierShiftRequest"), "responses": {**jok("200", "Closed", ref("CashierShift")), **bad, **forb, **nf, **err}}}


def typed_tariff_ledger(paths, schemas):
    """Typed tariff price list (checklist 50) and append-only journal (checklist 55), Pass 5i. Flag api.revenue_cycle (default OFF). CLINICAL-RISK flag: billing amounts. Whole XAF."""
    s_ = lambda t, **k: {"type": t, **k}
    arr = lambda items: {"type": "array", "items": items}
    xaf = lambda **k: s_("integer", **{"format": "int64", "minimum": 0, "description": "Whole XAF (no minor unit)", **k})
    nul = lambda t, **k: {"type": [t, "null"], **k}
    page = lambda name, item: schemas.__setitem__(name, {"type": "object", "required": ["items"], "properties": {"items": arr(ref(item)), "nextCursor": nul("string")}})
    cats = ["consultation", "laboratory", "pharmacy", "inpatient_bed", "procedure", "imaging", "package"]
    types = ["patient_billing", "momo_collection", "tariff_adjustment", "cnps_subsidy"]
    pct = lambda: s_("integer", minimum=0, maximum=100)
    schemas["TariffPriceRequest"] = {"type": "object", "required": ["category", "minsanteTariffCode", "name", "standardPriceXaf", "cnpsCoPayPercentage", "subsidizedPriceXaf", "ledgerAccountCode", "ledgerAccountName", "isTaxExempt"], "properties": {
        "category": s_("string", enum=cats), "minsanteTariffCode": s_("string", minLength=1, description="Unique per tenant"), "name": s_("string", minLength=1), "standardPriceXaf": xaf(), "cnpsCoPayPercentage": pct(), "subsidizedPriceXaf": xaf(),
        "ledgerAccountCode": s_("string", minLength=1), "ledgerAccountName": s_("string", minLength=1), "isTaxExempt": s_("boolean")}}
    schemas["TariffPriceUpdateRequest"] = {"type": "object", "required": ["version"], "properties": {"version": s_("integer", format="int64", description="Current version (optimistic concurrency)"), "name": nul("string"), "standardPriceXaf": nul("integer", format="int64", minimum=0),
        "cnpsCoPayPercentage": nul("integer", minimum=0, maximum=100), "subsidizedPriceXaf": nul("integer", format="int64", minimum=0), "ledgerAccountCode": nul("string"), "ledgerAccountName": nul("string"), "isTaxExempt": nul("boolean")}}
    schemas["TariffPrice"] = {"type": "object", "required": ["id", "category", "minsanteTariffCode", "name", "standardPriceXaf", "version"], "properties": {"id": s_("string"), "category": s_("string", enum=cats), "minsanteTariffCode": s_("string"), "name": s_("string"),
        "standardPriceXaf": xaf(), "cnpsCoPayPercentage": pct(), "subsidizedPriceXaf": xaf(), "ledgerAccountCode": s_("string"), "ledgerAccountName": s_("string"), "isTaxExempt": s_("boolean"), "lastModifiedAt": s_("string", format="date-time"),
        "lastModifiedBy": s_("string"), "version": s_("integer", format="int64"),
        "approvalId": nul("string", description="The approved change that produced this tariff as it is now (D1080); null = entered before approval existed"), "retiredAt": nul("string", format="date-time", description="A retired tariff prices no new charge")}}
    page("TariffPricePage", "TariffPrice")
    schemas["TariffChange"] = {"type": "object", "required": ["id", "op", "tariffCode", "proposed", "status", "proposedBy", "proposedAt"], "properties": {"id": s_("string"), "op": s_("string", enum=["create", "update", "retire"]),
        "tariffId": nul("string"), "tariffCode": s_("string"), "baseVersion": nul("integer", format="int64", description="Tariff version the proposal was made against; approval is refused when the tariff moved on"),
        "proposed": {"type": "object", "additionalProperties": True, "description": "The proposed field values (create: all, update: only changed fields, retire: reason)"},
        "status": s_("string", enum=["draft", "approved", "rejected"]), "proposedBy": s_("string"), "proposedAt": s_("string", format="date-time"), "decidedBy": nul("string"), "decidedAt": nul("string", format="date-time"),
        "decisionNote": nul("string"), "appliedTariffId": nul("string")}}
    page("TariffChangePage", "TariffChange")
    schemas["TariffDecisionRequest"] = {"type": "object", "properties": {"note": s_("string", description="Required to reject")}}
    schemas["TariffRetireRequest"] = {"type": "object", "required": ["reason"], "properties": {"reason": s_("string")}}
    schemas["JournalEntryRequest"] = {"type": "object", "required": ["transactionType", "accountDebitCode", "accountDebitName", "accountCreditCode", "accountCreditName", "amountXaf", "referenceId", "description"], "properties": {
        "transactionType": s_("string", enum=types), "accountDebitCode": s_("string", minLength=1), "accountDebitName": s_("string", minLength=1), "accountCreditCode": s_("string", minLength=1), "accountCreditName": s_("string", minLength=1),
        "amountXaf": {**xaf(), "minimum": 1}, "referenceId": s_("string", minLength=1, description="Invoice, payment or tariff id"), "description": s_("string", minLength=1)}}
    schemas["JournalEntry"] = {"type": "object", "required": ["id", "voucherNumber", "transactionType", "amountXaf"], "properties": {"id": s_("string"), "entryDate": s_("string", format="date-time"), "voucherNumber": s_("string", description="JRN-YYYY-MM-NNN, per tenant and month from 1"),
        "transactionType": s_("string", enum=types), "accountDebitCode": s_("string"), "accountDebitName": s_("string"), "accountCreditCode": s_("string"), "accountCreditName": s_("string"), "amountXaf": xaf(), "referenceId": s_("string"),
        "description": s_("string"), "recordedBy": s_("string", description="The authenticated actor")}}
    page("JournalEntryPage", "JournalEntry")
    err = {"default": {"$ref": "#/components/responses/Problem"}}
    bad = {"400": {"$ref": "#/components/responses/Problem"}}
    nf = {"404": {"$ref": "#/components/responses/Problem"}}
    forb = {"403": {"$ref": "#/components/responses/Problem"}, "409": {"$ref": "#/components/responses/Problem"}}
    tag, prod = ["revenue_cycle"], "billing-payments"
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    base = "/api/v1/revenue-cycle"
    paths[base + "/tariff-prices"] = {
        "get": {"tags": tag, "operationId": "listTariffPrices", "x-opes-product": prod, "parameters": [{"name": "category", "in": "query", "schema": s_("string", enum=cats)}] + cl, "responses": {**jok("200", "Page", ref("TariffPricePage")), **bad, **err}},
        "post": {"tags": tag, "operationId": "createTariffPrice", "x-opes-product": prod, "summary": "Propose a tariff", "description": "CLINICAL-RISK (billing amounts). Admin only (placeholder). Tariff code unique per tenant. Maker-checker (D1080): creates a DRAFT change.", "parameters": [idp], "requestBody": jbody("TariffPriceRequest"), "responses": {**jok("202", "Proposed as a draft change; nothing is priced from it until a DIFFERENT admin approves it (D1080)", ref("TariffChange")), **bad, **forb, **err}}}
    paths[base + "/tariff-prices/{id}"] = {
        "get": {"tags": tag, "operationId": "getTariffPrice", "x-opes-product": prod, "parameters": [pid], "responses": {**jok("200", "OK", ref("TariffPrice")), **nf, **err}},
        "put": {"tags": tag, "operationId": "updateTariffPrice", "x-opes-product": prod, "description": "CLINICAL-RISK (billing amounts). Partial update guarded by version, proposed as a DRAFT change (D1080). On approval a standard-price change writes a tariff_adjustment journal entry (debit = ledger account, credit 311000, amount = |new - old|) in the same transaction.",
                "parameters": [pid], "requestBody": jbody("TariffPriceUpdateRequest"), "responses": {**jok("202", "Proposed as a draft change", ref("TariffChange")), **bad, **forb, **nf, **err}}}
    paths[base + "/tariff-prices/{id}/retire"] = {"post": {"tags": tag, "operationId": "retireTariffPrice", "x-opes-product": prod, "description": "Admin. Proposes retiring a tariff (a retired tariff prices no new charge); a different admin approves (D1080).",
        "parameters": [pid], "requestBody": jbody("TariffRetireRequest"), "responses": {**jok("202", "Proposed as a draft change", ref("TariffChange")), **bad, **forb, **nf, **err}}}
    paths[base + "/tariff-changes"] = {"get": {"tags": tag, "operationId": "listTariffChanges", "x-opes-product": prod, "description": "Admin or saas_admin. Proposed, approved and rejected tariff changes, newest first.",
        "parameters": [{"name": "status", "in": "query", "schema": s_("string", enum=["draft", "approved", "rejected"])}] + cl, "responses": {**jok("200", "Page", ref("TariffChangePage")), **bad, **forb, **err}}}
    paths[base + "/tariff-changes/{id}"] = {"get": {"tags": tag, "operationId": "getTariffChange", "x-opes-product": prod, "description": "Admin or saas_admin.", "parameters": [pid], "responses": {**jok("200", "OK", ref("TariffChange")), **forb, **nf, **err}}}
    paths[base + "/tariff-changes/{id}/approve"] = {"post": {"tags": tag, "operationId": "approveTariffChange", "x-opes-product": prod, "description": "Admin. A DIFFERENT user than the proposer (409 SEPARATION_OF_DUTIES otherwise; the database refuses it too). Applies the change to the price list in the same transaction and stamps the approval id on the tariff. 409 when the change was already decided or the tariff moved on since the proposal. Audited.",
        "parameters": [pid], "requestBody": {"required": False, "content": {"application/json": {"schema": ref("TariffDecisionRequest")}}}, "responses": {**jok("200", "Approved and applied", ref("TariffChange")), **bad, **forb, **nf, **err}}}
    paths[base + "/tariff-changes/{id}/reject"] = {"post": {"tags": tag, "operationId": "rejectTariffChange", "x-opes-product": prod, "description": "Admin, not the proposer (409 SEPARATION_OF_DUTIES). A reason is required. Audited.",
        "parameters": [pid], "requestBody": jbody("TariffDecisionRequest"), "responses": {**jok("200", "Rejected", ref("TariffChange")), **bad, **forb, **nf, **err}}}
    paths[base + "/journal-entries"] = {
        "get": {"tags": tag, "operationId": "listJournalEntries", "x-opes-product": prod, "description": "Admin or saas_admin (placeholder).", "parameters": [{"name": "transactionType", "in": "query", "schema": s_("string", enum=types)}] + cl, "responses": {**jok("200", "Page", ref("JournalEntryPage")), **bad, **forb, **err}},
        "post": {"tags": tag, "operationId": "recordJournalEntry", "x-opes-product": prod, "description": "CLINICAL-RISK (billing amounts). Append-only: entries are never edited or deleted. Voucher number assigned by the server.", "parameters": [idp], "requestBody": jbody("JournalEntryRequest"), "responses": {**jok("201", "Recorded", ref("JournalEntry")), **bad, **forb, **err}}}
    paths[base + "/journal-entries/{id}"] = {"get": {"tags": tag, "operationId": "getJournalEntry", "x-opes-product": prod, "parameters": [pid], "responses": {**jok("200", "OK", ref("JournalEntry")), **forb, **nf, **err}}}
    # Module 55 minimal general ledger (flag api.general_ledger). Clinic-entered chart of accounts; maker-checker journal entries.
    gtag = ["general_ledger"]
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("string")}
    schemas["GlAccountRequest"] = {"type": "object", "required": ["code", "name", "accountType"], "properties": {"code": s_("string"), "name": s_("string"), "accountType": s_("string", enum=["asset", "liability", "equity", "revenue", "expense"])}}
    schemas["GlAccount"] = {"type": "object", "required": ["id", "code", "name", "accountType", "createdBy", "createdAt"], "properties": {"id": s_("string"), "code": s_("string"), "name": s_("string"), "accountType": s_("string"), "createdBy": s_("string"), "createdAt": s_("string")}}
    page("GlAccountPage", "GlAccount")
    schemas["GlLine"] = {"type": "object", "required": ["accountCode", "side", "amount"], "properties": {"accountCode": s_("string"), "side": s_("string", enum=["debit", "credit"]), "amount": s_("integer")}}
    schemas["GlEntryRequest"] = {"type": "object", "required": ["entryDate", "description", "lines"], "properties": {"entryDate": s_("string"), "description": s_("string"), "lines": {"type": "array", "items": ref("GlLine")}}}
    schemas["GlEntry"] = {"type": "object", "required": ["id", "entryDate", "description", "lines", "status", "maker", "madeAt"], "properties": {"id": s_("string"), "entryDate": s_("string"), "description": s_("string"), "lines": {"type": "array", "items": ref("GlLine")}, "status": s_("string", enum=["draft", "approved", "rejected"]), "maker": s_("string"), "madeAt": s_("string"), "checker": s_("string"), "decidedAt": s_("string"), "decisionNote": s_("string")}}
    page("GlEntryPage", "GlEntry")
    schemas["GlDecisionRequest"] = {"type": "object", "properties": {"note": s_("string")}}
    gl = base + "/general-ledger"
    paths[gl + "/accounts"] = {
        "get": {"tags": gtag, "operationId": "listGlAccounts", "x-opes-product": prod, "description": "Admin or saas_admin. The clinic's own chart of accounts (nothing is seeded).", "parameters": cl, "responses": {**jok("200", "Page", ref("GlAccountPage")), **bad, **forb, **err}},
        "post": {"tags": gtag, "operationId": "createGlAccount", "x-opes-product": prod, "description": "Admin. Clinic-entered account; the code is unique per tenant. Audited.", "parameters": [idp], "requestBody": jbody("GlAccountRequest"), "responses": {**jok("201", "Created", ref("GlAccount")), **bad, **forb, **err}}}
    paths[gl + "/entries"] = {
        "get": {"tags": gtag, "operationId": "listGlEntries", "x-opes-product": prod, "description": "Admin or saas_admin. Newest first.", "parameters": [{"name": "status", "in": "query", "schema": s_("string", enum=["draft", "approved", "rejected"])}] + cl, "responses": {**jok("200", "Page", ref("GlEntryPage")), **bad, **forb, **err}},
        "post": {"tags": gtag, "operationId": "proposeGlEntry", "x-opes-product": prod, "description": "Admin. Records a DRAFT journal entry (maker). Debits must equal credits (400 otherwise); nothing is posted until a DIFFERENT admin approves. Audited.", "parameters": [idp], "requestBody": jbody("GlEntryRequest"), "responses": {**jok("201", "Draft recorded", ref("GlEntry")), **bad, **forb, **err}}}
    paths[gl + "/entries/{id}"] = {"get": {"tags": gtag, "operationId": "getGlEntry", "x-opes-product": prod, "description": "Admin or saas_admin. Returns an ETag for If-Match on approve/reject.", "parameters": [pid], "responses": {**jok("200", "OK", ref("GlEntry")), **forb, **nf, **err}}}
    paths[gl + "/entries/{id}/approve"] = {"post": {"tags": gtag, "operationId": "approveGlEntry", "x-opes-product": prod, "description": "Admin, a DIFFERENT user than the maker (409 SEPARATION_OF_DUTIES; the database refuses it too). Posts the entry; posted entries are append-only. Period close is an owner decision and not built. Audited.",
        "parameters": [pid, ifm], "requestBody": {"required": False, "content": {"application/json": {"schema": ref("GlDecisionRequest")}}}, "responses": {**jok("200", "Posted", ref("GlEntry")), **bad, **forb, **nf, **err}}}
    paths[gl + "/entries/{id}/reject"] = {"post": {"tags": gtag, "operationId": "rejectGlEntry", "x-opes-product": prod, "description": "Admin, not the maker. A reason is required. Audited.",
        "parameters": [pid, ifm], "requestBody": jbody("GlDecisionRequest"), "responses": {**jok("200", "Rejected", ref("GlEntry")), **bad, **forb, **nf, **err}}}


def typed_patient_engagement(paths, schemas):
    """Typed staff chat, notification templates and dispatch log (Pass 3D-1). Flag api.patient_engagement (default OFF)."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    page = lambda name, item: schemas.__setitem__(name, {"type": "object", "required": ["items"], "properties": {"items": arr(ref(item)), "nextCursor": nul("string")}})
    cats = ["Appointments", "Before & after care", "Results & medicines", "Prevention", "Billing", "Feedback", "Account & security", "Staff-facing"]
    chs = ["sms", "whatsapp", "email", "push", "voice_ivr"]
    sts = ["queued", "sent", "delivered", "failed"]
    schemas["ChatMessageRequest"] = {"type": "object", "required": ["text"], "properties": {"facilityId": nul("string", description="Omit for a tenant-wide channel"), "channelId": s_("string", default="general"), "text": s_("string", minLength=1, maxLength=4000), "senderName": nul("string")}}
    schemas["ChatMessage"] = {"type": "object", "required": ["id", "channelId", "senderId", "senderName", "text", "timestamp"], "properties": {"id": s_("string"), "facilityId": nul("string"), "channelId": s_("string"), "senderId": s_("string", description="The authenticated actor"),
        "senderName": s_("string"), "text": s_("string"), "timestamp": s_("string", format="date-time")}}
    page("ChatMessagePage", "ChatMessage")
    schemas["NotificationTemplateRequest"] = {"type": "object", "required": ["templateCode", "category", "nameEn", "nameFr", "channels", "subjectEn", "subjectFr", "bodyEn", "bodyFr"], "properties": {"templateCode": s_("string", minLength=1), "category": s_("string", enum=cats),
        "nameEn": s_("string"), "nameFr": s_("string"), "channels": {**arr(s_("string", enum=chs)), "minItems": 1}, "subjectEn": s_("string"), "subjectFr": s_("string"), "bodyEn": s_("string", minLength=1, description="Placeholders: {{patientName}}, {{facilityName}}, {{date}}"),
        "bodyFr": s_("string", minLength=1), "variables": arr(s_("string")), "isVerifiedBilingual": s_("boolean", default=False), "isActive": s_("boolean", default=True)}}
    schemas["NotificationTemplate"] = {"type": "object", "required": ["id", "templateCode", "category", "channels", "bodyEn", "bodyFr", "isActive", "version"], "properties": {"id": s_("string"), "templateCode": s_("string"), "category": s_("string", enum=cats), "nameEn": s_("string"),
        "nameFr": s_("string"), "channels": arr(s_("string", enum=chs)), "subjectEn": s_("string"), "subjectFr": s_("string"), "bodyEn": s_("string"), "bodyFr": s_("string"), "variables": arr(s_("string")), "isVerifiedBilingual": s_("boolean"),
        "isActive": s_("boolean"), "version": s_("integer", format="int64")}}
    page("NotificationTemplatePage", "NotificationTemplate")
    schemas["NotificationDispatchRequest"] = {"type": "object", "required": ["templateId", "patientId", "channel", "facilityName"], "properties": {"templateId": s_("string"), "patientId": s_("string"), "channel": s_("string", enum=chs),
        "overrideLanguage": nul("string", enum=["en", "fr"], description="Defaults to the patient's preferred language: English for en and pidgin, French otherwise"), "facilityName": s_("string", minLength=1, description="Facility profile is not converted yet, so the caller supplies it")}}
    schemas["NotificationLog"] = {"type": "object", "required": ["id", "patientId", "message", "type", "channel", "status", "timestamp"], "properties": {"id": s_("string"), "facilityId": nul("string"), "patientId": s_("string"), "phone": s_("string"),
        "message": s_("string"), "type": s_("string", enum=["appointment_reminder", "lab_ready", "medication_alert"]), "channel": s_("string", enum=chs), "templateCode": nul("string"),
        "status": s_("string", enum=sts, description="A dispatch is queued; nothing is sent until a messaging provider adapter exists (TypeScript logged every dispatch as delivered)"), "timestamp": s_("string", format="date-time")}}
    page("NotificationLogPage", "NotificationLog")
    err = {"default": {"$ref": "#/components/responses/Problem"}}
    bad = {"400": {"$ref": "#/components/responses/Problem"}}
    nf = {"404": {"$ref": "#/components/responses/Problem"}}
    forb = {"403": {"$ref": "#/components/responses/Problem"}, "409": {"$ref": "#/components/responses/Problem"}}
    tag, prod = ["patient_engagement"], "patient-messaging"
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    base = "/api/v1/patient-engagement"
    paths[base + "/messages"] = {
        "get": {"tags": tag, "operationId": "listChatMessages", "x-opes-product": prod, "parameters": [{"name": "channelId", "in": "query", "schema": s_("string", default="general")}] + cl, "responses": {**jok("200", "Page (newest first)", ref("ChatMessagePage")), **bad, **err}},
        "post": {"tags": tag, "operationId": "sendChatMessage", "x-opes-product": prod, "description": "Admin or clinician. Messages are never edited or deleted.", "requestBody": jbody("ChatMessageRequest"), "responses": {**jok("201", "Sent", ref("ChatMessage")), **bad, **forb, **err}}}
    paths[base + "/notification-templates"] = {
        "get": {"tags": tag, "operationId": "listNotificationTemplates", "x-opes-product": prod, "parameters": [{"name": "category", "in": "query", "schema": s_("string", enum=cats)}, {"name": "active", "in": "query", "schema": s_("boolean")}] + cl,
                "responses": {**jok("200", "Page", ref("NotificationTemplatePage")), **bad, **err}},
        "post": {"tags": tag, "operationId": "registerNotificationTemplate", "x-opes-product": prod, "description": "Admin only. The template code is unique per tenant.", "parameters": [idp], "requestBody": jbody("NotificationTemplateRequest"),
                 "responses": {**jok("201", "Registered", ref("NotificationTemplate")), **bad, **forb, **err}}}
    paths[base + "/notification-templates/{id}"] = {"get": {"tags": tag, "operationId": "getNotificationTemplate", "x-opes-product": prod, "parameters": [pid], "responses": {**jok("200", "OK", ref("NotificationTemplate")), **nf, **err}}}
    paths[base + "/notifications"] = {
        "get": {"tags": tag, "operationId": "listNotifications", "x-opes-product": prod, "description": "Dispatch log. Admin only.", "parameters": [{"name": "patientId", "in": "query", "schema": s_("string")}, {"name": "status", "in": "query", "schema": s_("string", enum=sts)}] + cl,
                "responses": {**jok("200", "Page", ref("NotificationLogPage")), **bad, **err}},
        "post": {"tags": tag, "operationId": "dispatchNotification", "x-opes-product": prod, "description": "Renders the template for the patient (bilingual, patient language) and QUEUES it. The template must be active and support the channel.",
                 "parameters": [idp], "requestBody": jbody("NotificationDispatchRequest"), "responses": {**jok("201", "Queued", ref("NotificationLog")), **bad, **forb, **nf, **err}}}
    paths[base + "/notifications/{id}"] = {"get": {"tags": tag, "operationId": "getNotification", "x-opes-product": prod, "parameters": [pid], "responses": {**jok("200", "OK", ref("NotificationLog")), **nf, **err}}}
    # module 48 (BUILDING, G2): contact opt-out register
    schemas["ContactOptOutRequest"] = {"type": "object", "required": ["patientId", "channel"], "properties": {"patientId": s_("string"), "channel": s_("string", enum=chs), "reason": nul("string", maxLength=300)}}
    schemas["ContactOptOut"] = {"type": "object", "required": ["id", "patientId", "channel", "recordedBy", "optedOutAt", "active"], "properties": {"id": s_("string"), "facilityId": nul("string"), "patientId": s_("string"), "channel": s_("string", enum=chs),
        "reason": nul("string"), "recordedBy": s_("string"), "optedOutAt": s_("string", format="date-time"), "active": s_("boolean"), "revokedBy": nul("string"), "revokedAt": nul("string", format="date-time")}}
    page("ContactOptOutPage", "ContactOptOut")
    paths[base + "/contact-opt-outs"] = {
        "get": {"tags": tag, "operationId": "listContactOptOuts", "x-opes-product": prod, "description": "Admin or clinician.", "parameters": [{"name": "patientId", "in": "query", "schema": s_("string")}, {"name": "active", "in": "query", "schema": s_("boolean")}] + cl,
                "responses": {**jok("200", "Page", ref("ContactOptOutPage")), **bad, **err}},
        "post": {"tags": tag, "operationId": "recordContactOptOut", "x-opes-product": prod, "description": "Admin or clinician. Idempotent per patient and channel: an active opt-out is returned unchanged. Dispatch refuses an opted-out channel.",
                 "parameters": [idp], "requestBody": jbody("ContactOptOutRequest"), "responses": {**jok("201", "Recorded", ref("ContactOptOut")), **bad, **forb, **nf, **err}}}
    paths[base + "/contact-opt-outs/{id}"] = {"get": {"tags": tag, "operationId": "getContactOptOut", "x-opes-product": prod, "parameters": [pid], "responses": {**jok("200", "OK", ref("ContactOptOut")), **nf, **err}}}
    paths[base + "/contact-opt-outs/{id}/revocations"] = {"post": {"tags": tag, "operationId": "revokeContactOptOut", "x-opes-product": prod, "description": "Opt-outs are revoked, never deleted.", "parameters": [pid],
        "responses": {**jok("200", "Revoked", ref("ContactOptOut")), **bad, **forb, **nf, **err}}}
    # module 74 (D1600-D1609): secure clinical communication. Flag api.secure_comms (default OFF). Nothing is sent externally.
    sc_tag, sc_prod = ["patient_engagement"], "patient-messaging"
    sc_ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("string"), "description": "Record version (optimistic concurrency)"}
    sc_base = base + "/secure-comms"
    schemas["OnCallRequest"] = {"type": "object", "required": ["roleLabel", "staffActor", "staffName", "startsAt", "endsAt"], "properties": {"facilityId": nul("string"), "roleLabel": s_("string", maxLength=120), "staffActor": s_("string"), "staffName": s_("string"),
        "contactNote": nul("string", maxLength=300), "startsAt": s_("string", format="date-time"), "endsAt": s_("string", format="date-time")}}
    schemas["OnCallEntry"] = {"type": "object", "required": ["id", "roleLabel", "staffActor", "staffName", "startsAt", "endsAt", "recordedBy", "recordedAt", "active"], "properties": {"id": s_("string"), "facilityId": nul("string"), "roleLabel": s_("string"), "staffActor": s_("string"), "staffName": s_("string"),
        "contactNote": nul("string"), "startsAt": s_("string", format="date-time"), "endsAt": s_("string", format="date-time"), "recordedBy": s_("string"), "recordedAt": s_("string", format="date-time"), "active": s_("boolean"), "retiredBy": nul("string"), "retiredAt": nul("string", format="date-time")}}
    schemas["OnCallLookup"] = {"type": "object", "required": ["items"], "properties": {"at": nul("string", format="date-time"), "items": arr(ref("OnCallEntry"))}}
    schemas["ThreadMember"] = {"type": "object", "required": ["actorId"], "properties": {"actorId": s_("string"), "displayName": nul("string")}}
    schemas["SecureThreadRequest"] = {"type": "object", "required": ["title"], "properties": {"facilityId": nul("string"), "title": s_("string", maxLength=200), "members": arr(ref("ThreadMember"))}}
    schemas["SecureThread"] = {"type": "object", "required": ["id", "title", "channelId", "createdBy", "createdAt", "open", "version"], "properties": {"id": s_("string"), "facilityId": nul("string"), "title": s_("string"), "channelId": s_("string", description="Messages live in the staff chat under this channel"),
        "createdBy": s_("string"), "createdAt": s_("string", format="date-time"), "open": s_("boolean"), "closedBy": nul("string"), "closedAt": nul("string", format="date-time"), "version": s_("integer"), "members": {"type": ["array", "null"], "items": ref("ThreadMember")}}}
    page("SecureThreadPage", "SecureThread")
    schemas["SecureThreadPostRequest"] = {"type": "object", "required": ["text"], "properties": {"text": s_("string", maxLength=4000)}}
    schemas["SecureThreadPost"] = {"type": "object", "required": ["id", "threadId", "senderActor", "senderName", "text", "sentAt"], "properties": {"id": s_("string"), "threadId": s_("string"), "senderActor": s_("string"), "senderName": s_("string"), "text": s_("string"), "sentAt": s_("string", format="date-time")}}
    page("SecureThreadPostPage", "SecureThreadPost")
    schemas["EscalationRequest"] = {"type": "object", "required": ["subject"], "properties": {"threadId": nul("string"), "onCallEntryId": nul("string", description="When given, the paged person is taken from this roster entry"), "escalatedFrom": nul("string", description="An earlier, unacknowledged escalation"),
        "subject": s_("string", maxLength=300), "pagedActor": nul("string"), "pagedName": nul("string")}}
    schemas["AcknowledgeRequest"] = {"type": "object", "properties": {"note": nul("string", maxLength=300)}}
    schemas["Escalation"] = {"type": "object", "required": ["id", "subject", "pagedActor", "pagedName", "pagedBy", "pagedAt", "acknowledged", "version"], "properties": {"id": s_("string"), "facilityId": nul("string"), "threadId": nul("string"), "onCallEntryId": nul("string"), "escalatedFrom": nul("string"),
        "subject": s_("string"), "pagedActor": s_("string"), "pagedName": s_("string"), "pagedBy": s_("string"), "pagedAt": s_("string", format="date-time"), "acknowledged": s_("boolean"), "ackBy": nul("string"), "ackAt": nul("string", format="date-time"), "ackNote": nul("string"), "version": s_("integer")}}
    page("EscalationPage", "Escalation")
    sc_desc = "Flag api.secure_comms (default OFF => 404); messaging gate applies. Admin or clinician. Nothing is sent externally."
    paths[sc_base + "/on-call"] = {
        "get": {"tags": sc_tag, "operationId": "lookupOnCall", "x-opes-product": sc_prod, "description": sc_desc + " Returns only what the clinic entered as covering at the instant (default now); empty when nothing was entered.",
                "parameters": [{"name": "at", "in": "query", "schema": s_("string", format="date-time")}, {"name": "roleLabel", "in": "query", "schema": s_("string")}], "responses": {**jok("200", "OK", ref("OnCallLookup")), **bad, **forb, **err}},
        "post": {"tags": sc_tag, "operationId": "addOnCallEntry", "x-opes-product": sc_prod, "description": "Admin only. Clinic-entered roster line; no schedule is ever generated.", "parameters": [idp], "requestBody": jbody("OnCallRequest"), "responses": {**jok("201", "Recorded", ref("OnCallEntry")), **bad, **forb, **err}}}
    paths[sc_base + "/on-call/{id}/retirements"] = {"post": {"tags": sc_tag, "operationId": "retireOnCallEntry", "x-opes-product": sc_prod, "description": "Admin only. Entries are retired, never deleted.", "parameters": [pid], "responses": {**jok("200", "Retired", ref("OnCallEntry")), **bad, **forb, **nf, **err}}}
    paths[sc_base + "/threads"] = {
        "get": {"tags": sc_tag, "operationId": "listSecureThreads", "x-opes-product": sc_prod, "description": sc_desc + " Members see their threads; admins see all.", "parameters": cl, "responses": {**jok("200", "Page", ref("SecureThreadPage")), **forb, **err}},
        "post": {"tags": sc_tag, "operationId": "createSecureThread", "x-opes-product": sc_prod, "description": sc_desc, "parameters": [idp], "requestBody": jbody("SecureThreadRequest"), "responses": {**jok("201", "Created", ref("SecureThread")), **bad, **forb, **err}}}
    paths[sc_base + "/threads/{id}"] = {"get": {"tags": sc_tag, "operationId": "getSecureThread", "x-opes-product": sc_prod, "description": "Members and admins. ETag carries the version for If-Match.", "parameters": [pid], "responses": {**jok("200", "OK", ref("SecureThread")), **forb, **nf, **err}}}
    paths[sc_base + "/threads/{id}/closures"] = {"post": {"tags": sc_tag, "operationId": "closeSecureThread", "x-opes-product": sc_prod, "description": "Creator or admin.", "parameters": [pid, sc_ifm], "responses": {**jok("200", "Closed", ref("SecureThread")), **bad, **forb, **nf, **err}}}
    paths[sc_base + "/threads/{id}/messages"] = {
        "get": {"tags": sc_tag, "operationId": "listSecureThreadMessages", "x-opes-product": sc_prod, "description": "Members and admins. Messages are rows of the existing staff chat.", "parameters": [pid] + cl, "responses": {**jok("200", "Page", ref("SecureThreadPostPage")), **forb, **nf, **err}},
        "post": {"tags": sc_tag, "operationId": "postSecureThreadMessage", "x-opes-product": sc_prod, "description": "Members only; the thread must be open.", "parameters": [pid, idp], "requestBody": jbody("SecureThreadPostRequest"), "responses": {**jok("201", "Posted", ref("SecureThreadPost")), **bad, **forb, **nf, **err}}}
    paths[sc_base + "/escalations"] = {
        "get": {"tags": sc_tag, "operationId": "listEscalations", "x-opes-product": sc_prod, "description": sc_desc, "parameters": [{"name": "acknowledged", "in": "query", "schema": s_("boolean")}, {"name": "pagedActor", "in": "query", "schema": s_("string")}] + cl, "responses": {**jok("200", "Page", ref("EscalationPage")), **forb, **err}},
        "post": {"tags": sc_tag, "operationId": "recordEscalation", "x-opes-product": sc_prod, "description": sc_desc + " Records who was paged and when; it does not page anyone.", "parameters": [idp], "requestBody": jbody("EscalationRequest"), "responses": {**jok("201", "Recorded", ref("Escalation")), **bad, **forb, **nf, **err}}}
    paths[sc_base + "/escalations/{id}"] = {"get": {"tags": sc_tag, "operationId": "getEscalation", "x-opes-product": sc_prod, "description": "ETag carries the version for If-Match.", "parameters": [pid], "responses": {**jok("200", "OK", ref("Escalation")), **forb, **nf, **err}}}
    paths[sc_base + "/escalations/{id}/acknowledgements"] = {"post": {"tags": sc_tag, "operationId": "acknowledgeEscalation", "x-opes-product": sc_prod, "description": "The paged person or an admin.", "parameters": [pid, sc_ifm], "requestBody": jbody("AcknowledgeRequest"), "responses": {**jok("200", "Acknowledged", ref("Escalation")), **bad, **forb, **nf, **err}}}


def typed_modules_pack(paths, schemas, tags):
    """Typed modules pack: e-signature (4), access review (87), eMAR (19), referrals (7), credit notes (51), claims register (52). Each has its own flag api.<module> (default OFF => 404).
    Standards are cited in each description and in docs/CERTIFICATION_REGISTER.md."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    pr = {"$ref": "#/components/responses/Problem"}
    err = {"default": pr}
    bad = {"400": pr}
    nf = {"404": pr}
    forb = {"403": pr, "409": pr}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("integer", format="int64"), "description": "Current version (optimistic concurrency; 412 on mismatch)"}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    lim = [{"name": "limit", "in": "query", "schema": s_("integer", minimum=1, maximum=200, default=50)}]
    q = lambda n, **k: {"name": n, "in": "query", "schema": s_("string", **k)}
    def op(tag, prod, oid, desc, params=None, body=None, ok=("200", "OK", None), extra=None):
        o = {"tags": [tag], "operationId": oid, "x-opes-product": prod, "description": desc}
        if params: o["parameters"] = params
        if body: o["requestBody"] = jbody(body)
        code, d, sch = ok
        o["responses"] = {**(jok(code, d, sch) if sch else {code: {"description": d}}), **bad, **forb, **nf, **err, **(extra or {})}
        return o
    for m in ("e_signature", "access_review", "emar", "referrals", "credit_notes", "claims_register"):
        tags.append({"name": m})

    # ---- module 4: electronic signature ----
    t, prod, base = "e_signature", "platform-governance", "/api/v1/governance/e-signatures"
    desc = "Standards: US ESIGN Act 15 U.S.C. 7001 (intent, consent, association with the record, attribution), UETA s.2(8), s.5, s.9; eIDAS Regulation (EU) 910/2014 Art.3(10) simple and Art.26 advanced (advanced only when the session was MFA-verified; qualified is never claimed); SHA-256 per FIPS 180-4. Admin or clinician. "
    schemas["ESignatureRequest"] = {"type": "object", "required": ["documentType", "documentRef", "documentHash", "intentText", "consentElectronic"], "properties": {"documentType": s_("string", maxLength=60), "documentRef": s_("string", maxLength=200),
        "documentHash": s_("string", pattern="^[0-9a-f]{64}$", description="SHA-256 of the document, lowercase hex"), "intentText": s_("string", minLength=10, maxLength=500, description="What the signer intends to sign (ESIGN/UETA intent to sign)"),
        "consentElectronic": s_("boolean", description="Consent to sign electronically; must be true")}}
    schemas["ESignature"] = {"type": "object", "required": ["id", "sequence", "documentHash", "signerId", "intentText", "signatureLevel", "signedAt", "prevHash", "recordHash"], "properties": {"id": s_("string"), "sequence": s_("integer", format="int64"),
        "documentType": s_("string"), "documentRef": s_("string"), "documentHash": s_("string"), "signerId": s_("string", description="The authenticated user; never client-supplied"), "signerRoles": s_("string"), "intentText": s_("string"),
        "signatureLevel": s_("string", enum=["simple", "advanced"]), "signedAt": s_("string", format="date-time"), "prevHash": s_("string"), "recordHash": s_("string", description="SHA-256 over prevHash and every signed field (hash chain)")}}
    schemas["ESignaturePage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("ESignature")), "nextCursor": nul("string")}}
    schemas["ESignatureVerification"] = {"type": "object", "required": ["id", "valid", "chainLinked", "documentMatches"], "properties": {"id": s_("string"), "valid": s_("boolean"), "chainLinked": s_("boolean"), "documentMatches": s_("boolean"), "reason": nul("string")}}
    schemas["ESignatureChainVerification"] = {"type": "object", "required": ["intact", "checked"], "properties": {"intact": s_("boolean"), "checked": s_("integer", format="int64"), "firstBrokenId": nul("string"), "headHash": nul("string")}}
    paths[base] = {"get": op(t, prod, "listESignatures", desc + "Append-only; newest first.", [q("documentRef"), {"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}], ok=("200", "Page", ref("ESignaturePage"))),
                   "post": op(t, prod, "signDocument", desc + "Appends a signature record to the tenant hash chain. There is no update or delete.", [idp], "ESignatureRequest", ("201", "Signed", ref("ESignature")))}
    paths[base + "/chain-verification"] = {"get": op(t, prod, "verifyESignatureChain", desc + "Recomputes the whole hash chain.", ok=("200", "Result", ref("ESignatureChainVerification")))}
    paths[base + "/{id}"] = {"get": op(t, prod, "getESignature", desc, [pid], ok=("200", "OK", ref("ESignature")))}
    paths[base + "/{id}/verification"] = {"get": op(t, prod, "verifyESignature", desc + "Recomputes the record hash, checks the chain link and optionally that a presented document hash equals the signed one.", [pid, q("documentHash", pattern="^[0-9a-fA-F]{64}$")], ok=("200", "Result", ref("ESignatureVerification")))}

    # ---- module 87: access review ----
    t, base = "access_review", "/api/v1/governance/access-reviews"
    desc = "Standard: ISO/IEC 27001:2022 Annex A control 5.18 (access rights) and ISO/IEC 27002:2022 5.18. Admin only. "
    schemas["AccessReviewRow"] = {"type": "object", "required": ["subjectId", "roleKey", "roleName", "grantedAt", "grantedBy", "permissions"], "properties": {"subjectId": s_("string"), "roleKey": s_("string"), "roleName": s_("string"), "grantedAt": s_("string", format="date-time"), "grantedBy": s_("string"), "permissions": arr(s_("string"))}}
    schemas["AccessReviewReport"] = {"type": "object", "required": ["generatedAt", "subjectCount", "assignmentCount", "reportHash", "rows"], "properties": {"generatedAt": s_("string", format="date-time"), "subjectCount": s_("integer"), "assignmentCount": s_("integer"),
        "reportHash": s_("string", description="SHA-256 of the report content; quote it when attesting"), "rows": arr(ref("AccessReviewRow"))}}
    schemas["AccessReviewAttestationRequest"] = {"type": "object", "required": ["decision", "reportHash"], "properties": {"decision": s_("string", enum=["approved", "changes_required"]), "comment": nul("string", maxLength=1000, description="Required for changes_required"), "reportHash": s_("string", pattern="^[0-9a-f]{64}$")}}
    schemas["AccessReviewAttestation"] = {"type": "object", "required": ["id", "sequence", "reviewerId", "decision", "reportHash", "attestedAt"], "properties": {"id": s_("string"), "sequence": s_("integer", format="int64"), "reviewerId": s_("string"), "decision": s_("string", enum=["approved", "changes_required"]),
        "comment": nul("string"), "reportHash": s_("string"), "subjectCount": s_("integer"), "assignmentCount": s_("integer"), "attestedAt": s_("string", format="date-time")}}
    schemas["AccessReviewAttestationPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("AccessReviewAttestation")), "nextCursor": nul("string")}}
    paths[base + "/report"] = {"get": {**op(t, "platform-governance", "getAccessReviewReport", desc + "Read-only: who holds which role and which permissions it grants (current state of the append-only assignment history). format=csv exports RFC 4180 CSV (formula-injection safe) as text/csv.", [q("format", enum=["json", "csv"])], ok=("200", "Report", ref("AccessReviewReport")))}}
    paths[base + "/report"]["get"]["responses"]["200"]["content"]["text/csv"] = {"schema": s_("string")}
    paths[base + "/attestations"] = {"get": op(t, "platform-governance", "listAccessReviewAttestations", desc, [q("cursor")] + lim, ok=("200", "Page", ref("AccessReviewAttestationPage"))),
                                     "post": op(t, "platform-governance", "attestAccessReview", desc + "Reviewer attestation freezing the SHA-256 of the report seen; 409 when assignments changed since. Append-only.", [idp], "AccessReviewAttestationRequest", ("201", "Attested", ref("AccessReviewAttestation")))}

    # ---- module 19: eMAR ----
    t, prod, base = "emar", "e-prescribing-pharmacy", "/api/v1/orders-medication/emar"
    desc = "Standards: five rights of medication administration (ISMP; Joint Commission NPSG.03.06.01; WHO Medication Without Harm), administration windows per CMS 42 CFR 482.23(c) and ISMP timing guidelines (clinic-configurable), high-alert list per ISMP List of High-Alert Medications in Acute Care Settings (2024) held as clinic data. "
    schemas["EmarOrderRequest"] = {"type": "object", "required": ["patientId", "drugCode", "drugName", "doseValue", "doseUnit", "route", "scheduledTimes"], "properties": {"patientId": s_("string"), "drugCode": s_("string"), "drugName": s_("string"), "drugClass": nul("string"),
        "doseValue": s_("number"), "doseUnit": s_("string"), "route": s_("string"), "timeCritical": s_("boolean", default=False), "scheduledTimes": {**arr(s_("string", format="date-time")), "minItems": 1, "maxItems": 200}}}
    schemas["EmarOrder"] = {"type": "object", "required": ["id", "patientId", "drugCode", "doseValue", "doseUnit", "route"], "properties": {"id": s_("string"), "facilityId": nul("string"), "patientId": s_("string"), "drugCode": s_("string"), "drugName": s_("string"), "drugClass": nul("string"),
        "doseValue": s_("number"), "doseUnit": s_("string"), "route": s_("string"), "timeCritical": s_("boolean"), "orderedBy": s_("string"), "createdAt": s_("string", format="date-time")}}
    schemas["EmarTask"] = {"type": "object", "required": ["id", "orderId", "patientId", "scheduledAt", "status"], "properties": {"id": s_("string"), "orderId": s_("string"), "facilityId": nul("string"), "patientId": s_("string"), "scheduledAt": s_("string", format="date-time"),
        "status": s_("string", enum=["scheduled", "given", "held", "refused", "omitted"]), "reasonCode": nul("string"), "reasonNote": nul("string"), "administeredAt": nul("string", format="date-time"), "administeredBy": nul("string"), "secondChecker": nul("string"),
        "withinWindow": nul("boolean"), "lateReason": nul("string")}}
    schemas["EmarOrderWithTasks"] = {"type": "object", "required": ["order", "tasks"], "properties": {"order": ref("EmarOrder"), "tasks": arr(ref("EmarTask"))}}
    schemas["EmarAdministerRequest"] = {"type": "object", "required": ["patientId", "drugCode", "doseValue", "doseUnit", "route"], "properties": {"patientId": s_("string", description="What was scanned/read at the bedside (right patient)"), "drugCode": s_("string"), "doseValue": s_("number"), "doseUnit": s_("string"), "route": s_("string"),
        "secondCheckerId": nul("string", description="Required for a high-alert drug; must differ from the administering user"), "lateReason": nul("string", description="Required when outside the administration window")}}
    rc = ["clinical_hold", "patient_npo", "adverse_reaction_suspected", "patient_refused", "drug_unavailable", "patient_off_unit", "other"]
    schemas["EmarNotGivenRequest"] = {"type": "object", "required": ["status", "reasonCode"], "properties": {"status": s_("string", enum=["held", "refused", "omitted"]), "reasonCode": s_("string", enum=rc), "note": nul("string", maxLength=500, description="Required when reasonCode is other")}}
    schemas["EmarConfigRequest"] = {"type": "object", "required": ["windowMinutes", "timeCriticalWindowMinutes"], "properties": {"windowMinutes": s_("integer", minimum=0, maximum=720), "timeCriticalWindowMinutes": s_("integer", minimum=0, maximum=720)}}
    schemas["EmarConfig"] = {"type": "object", "required": ["version", "windowMinutes", "timeCriticalWindowMinutes", "configured"], "properties": {"version": s_("integer", format="int64"), "windowMinutes": s_("integer"), "timeCriticalWindowMinutes": s_("integer"), "configured": s_("boolean"), "source": s_("string")}}
    schemas["EmarHighAlertRequest"] = {"type": "object", "required": ["drugKey"], "properties": {"drugKey": s_("string", maxLength=120, description="Drug code or drug class, case-insensitive"), "label": nul("string"), "source": nul("string")}}
    schemas["EmarHighAlert"] = {"type": "object", "required": ["drugKey", "label", "source"], "properties": {"drugKey": s_("string"), "label": s_("string"), "source": s_("string")}}
    schemas["EmarIsmpImport"] = {"type": "object", "required": ["added", "source"], "properties": {"added": s_("integer"), "source": s_("string")}}
    ro = "Nurse, clinician or admin. "
    paths[base + "/orders"] = {"get": op(t, prod, "listEmarOrders", desc + ro, [q("patientId")] + lim, ok=("200", "List", arr(ref("EmarOrder")))),
                               "post": op(t, prod, "createEmarOrder", desc + "Clinician or admin. Creates the order and its scheduled administration tasks.", [idp], "EmarOrderRequest", ("201", "Created", ref("EmarOrderWithTasks")))}
    paths[base + "/orders/{id}"] = {"get": op(t, prod, "getEmarOrder", desc + ro, [pid], ok=("200", "OK", ref("EmarOrderWithTasks")))}
    paths[base + "/administrations"] = {"get": op(t, prod, "listEmarAdministrations", desc + ro, [q("patientId"), q("status", enum=["scheduled", "given", "held", "refused", "omitted"]), q("dueBefore", format="date-time")] + lim, ok=("200", "List", arr(ref("EmarTask"))))}
    paths[base + "/administrations/{id}/administer"] = {"post": op(t, prod, "administerEmarTask", desc + ro + "The server verifies the five rights against the order; a mismatch is refused with 422 naming the failed rights and nothing is recorded as given. Outside the window a lateReason is required; a high-alert drug needs a different second checker.",
        [pid, idp], "EmarAdministerRequest", ("200", "Given", ref("EmarTask")), {"422": pr})}
    paths[base + "/administrations/{id}/not-given"] = {"post": op(t, prod, "markEmarTaskNotGiven", desc + ro + "Hold, refuse or omit with a mandatory reason code.", [pid, idp], "EmarNotGivenRequest", ("200", "Recorded", ref("EmarTask")))}
    paths[base + "/config"] = {"get": op(t, prod, "getEmarConfig", desc + ro + "Defaults (60 and 30 minutes) apply until the clinic configures its own.", ok=("200", "OK", ref("EmarConfig"))),
                               "put": op(t, prod, "putEmarConfig", desc + "Admin only. Optimistic concurrency by If-Match (0 on first set); 412 on mismatch.", [ifm], "EmarConfigRequest", ("200", "Saved", ref("EmarConfig")), {"412": pr})}
    paths[base + "/high-alert-drugs"] = {"get": op(t, prod, "listEmarHighAlertDrugs", desc + ro, ok=("200", "List", arr(ref("EmarHighAlert")))),
                                         "post": op(t, prod, "addEmarHighAlertDrug", desc + "Admin only.", [idp], "EmarHighAlertRequest", ("201", "Added", ref("EmarHighAlert")))}
    paths[base + "/high-alert-drugs/ismp-import"] = {"post": op(t, prod, "importEmarIsmpHighAlertList", desc + "Admin only. Loads the ISMP 2024 high-alert classes as clinic data (idempotent; the clinic may then edit it).", [idp], None, ("200", "Imported", ref("EmarIsmpImport")))}
    paths[base + "/high-alert-drugs/{drugKey}"] = {"delete": op(t, prod, "removeEmarHighAlertDrug", desc + "Admin only.", [{"name": "drugKey", "in": "path", "required": True, "schema": s_("string")}], ok=("204", "Removed", None))}

    # ---- module 7: referrals ----
    t, prod, base = "referrals", "clinical-records", "/api/v1/outpatient-clinical"
    desc = "Modelled on HL7 FHIR R4 (4.0.1) ServiceRequest: status (draft|active|on-hold|revoked|completed|entered-in-error|unknown), intent (proposal|plan|directive|order|original-order|reflex-order|filler-order|instance-order|option), priority (routine|urgent|asap|stat). Workflow requested/accepted map to active, declined/cancelled to revoked, completed to completed. Clinician or admin. "
    intents = ["proposal", "plan", "directive", "order", "original-order", "reflex-order", "filler-order", "instance-order", "option"]
    schemas["ReferralRequest"] = {"type": "object", "required": ["patientId", "reason"], "properties": {"patientId": s_("string"), "intent": s_("string", enum=intents, default="order"), "priority": s_("string", enum=["routine", "urgent", "asap", "stat"], default="routine"),
        "reason": s_("string", maxLength=500), "directoryId": nul("string"), "recipientName": nul("string", description="Required when no directoryId")}}
    schemas["Referral"] = {"type": "object", "required": ["id", "patientId", "status", "intent", "priority", "workflowStatus", "reason", "version"], "properties": {"id": s_("string"), "facilityId": nul("string"), "patientId": s_("string"),
        "status": s_("string", enum=["draft", "active", "on-hold", "revoked", "completed", "entered-in-error", "unknown"]), "intent": s_("string", enum=intents), "priority": s_("string", enum=["routine", "urgent", "asap", "stat"]),
        "workflowStatus": s_("string", enum=["requested", "accepted", "declined", "cancelled", "completed"]), "reason": s_("string"), "directoryId": nul("string"), "recipientName": nul("string"), "requestedBy": s_("string"),
        "decisionReason": nul("string"), "decidedBy": nul("string"), "decidedAt": nul("string", format="date-time"), "version": s_("integer", format="int64"), "createdAt": s_("string", format="date-time")}}
    schemas["ReferralTransitionRequest"] = {"type": "object", "properties": {"reason": nul("string", maxLength=500, description="Required to decline or cancel")}}
    schemas["ReferralDirectoryRequest"] = {"type": "object", "required": ["name"], "properties": {"name": s_("string", maxLength=200), "specialty": nul("string"), "phone": nul("string"), "email": nul("string"), "address": nul("string")}}
    schemas["ReferralDirectoryEntry"] = {"type": "object", "required": ["id", "name", "active"], "properties": {"id": s_("string"), "name": s_("string"), "specialty": nul("string"), "phone": nul("string"), "email": nul("string"), "address": nul("string"), "active": s_("boolean")}}
    schemas["ReferralActiveRequest"] = {"type": "object", "required": ["active"], "properties": {"active": s_("boolean")}}
    paths[base + "/referrals"] = {"get": op(t, prod, "listReferrals", desc, [q("patientId"), q("workflowStatus", enum=["requested", "accepted", "declined", "cancelled", "completed"])] + lim, ok=("200", "List", arr(ref("Referral")))),
                                  "post": op(t, prod, "createReferral", desc, [idp], "ReferralRequest", ("201", "Created", ref("Referral")))}
    paths[base + "/referrals/{id}"] = {"get": op(t, prod, "getReferral", desc, [pid], ok=("200", "OK", ref("Referral")))}
    for a, oid, body in (("accept", "acceptReferral", None), ("decline", "declineReferral", "ReferralTransitionRequest"), ("cancel", "cancelReferral", "ReferralTransitionRequest"), ("complete", "completeReferral", "ReferralTransitionRequest")):
        paths[base + f"/referrals/{{id}}/{a}"] = {"post": op(t, prod, oid, desc + f"Transition: {a}. If-Match is the referral version; 412 on mismatch, 409 when the state does not allow it.", [pid, ifm], body, ("200", "Updated", ref("Referral")), {"412": pr})}
    paths[base + "/referral-directory"] = {"get": op(t, prod, "listReferralDirectory", desc + "Clinic-entered directory.", [{"name": "active", "in": "query", "schema": s_("boolean")}] + lim, ok=("200", "List", arr(ref("ReferralDirectoryEntry")))),
                                           "post": op(t, prod, "addReferralDirectoryEntry", desc + "Admin only.", [idp], "ReferralDirectoryRequest", ("201", "Created", ref("ReferralDirectoryEntry")))}
    paths[base + "/referral-directory/{id}/active"] = {"put": op(t, prod, "setReferralDirectoryEntryActive", desc + "Admin only.", [pid], "ReferralActiveRequest", ("200", "Updated", ref("ReferralDirectoryEntry")))}

    # ---- module 51: credit notes ----
    t, prod, base = "credit_notes", "billing-payments", "/api/v1/revenue-cycle/credit-notes"
    desc = "Standard accounting practice (an issued invoice is never edited or deleted; a linked credit note with a reason reverses it; OHADA SYSCOHADA revised 2017). Maker-checker via the database approval guard: the proposer cannot approve. Approval posts the reversing journal entry through the journal API. "
    schemas["CreditNoteRequest"] = {"type": "object", "required": ["invoiceId", "kind", "reason", "debitCode", "debitName", "creditCode", "creditName"], "properties": {"invoiceId": s_("string"), "kind": s_("string", enum=["credit", "void"], description="void = the whole credit still available on the invoice"),
        "amountXaf": nul("integer", format="int64", description="Required for kind credit"), "reason": s_("string", maxLength=500), "debitCode": s_("string"), "debitName": s_("string"), "creditCode": s_("string"), "creditName": s_("string")}}
    schemas["CreditNote"] = {"type": "object", "required": ["id", "invoiceId", "noteNumber", "kind", "amountXaf", "reason", "status", "maker"], "properties": {"id": s_("string"), "facilityId": nul("string"), "invoiceId": s_("string"), "noteNumber": s_("string"), "kind": s_("string", enum=["credit", "void"]),
        "amountXaf": s_("integer", format="int64"), "reason": s_("string"), "debitCode": s_("string"), "debitName": s_("string"), "creditCode": s_("string"), "creditName": s_("string"), "invoiceSnapshot": s_("string", description="Frozen JSON copy of the invoice and its lines at proposal time"),
        "status": s_("string", enum=["draft", "approved", "rejected"]), "maker": s_("string"), "madeAt": s_("string", format="date-time"), "checker": nul("string"), "decidedAt": nul("string", format="date-time"), "decisionNote": nul("string"), "journalEntryId": nul("string")}}
    schemas["CreditNoteDecisionRequest"] = {"type": "object", "properties": {"note": nul("string", maxLength=500, description="Required to reject")}}
    paths[base] = {"get": op(t, prod, "listCreditNotes", desc + "Admin, cashier or saas_admin.", [q("invoiceId"), q("status", enum=["draft", "approved", "rejected"])] + lim, ok=("200", "List", arr(ref("CreditNote")))),
                   "post": op(t, prod, "proposeCreditNote", desc + "Admin or cashier (maker).", [idp], "CreditNoteRequest", ("201", "Proposed", ref("CreditNote")))}
    paths[base + "/{id}"] = {"get": op(t, prod, "getCreditNote", desc, [pid], ok=("200", "OK", ref("CreditNote")))}
    paths[base + "/{id}/approve"] = {"post": op(t, prod, "approveCreditNote", desc + "Admin (checker) other than the maker.", [pid], "CreditNoteDecisionRequest", ("200", "Approved", ref("CreditNote")))}
    paths[base + "/{id}/reject"] = {"post": op(t, prod, "rejectCreditNote", desc + "Admin (checker) other than the maker; a reason is required.", [pid], "CreditNoteDecisionRequest", ("200", "Rejected", ref("CreditNote")))}

    # ---- module 52: claims register ----
    t, prod, base = "claims_register", "billing-payments", "/api/v1/revenue-cycle/claims"
    desc = "Modelled on HL7 FHIR R4 (4.0.1) Claim and ClaimResponse (status, type, use, priority, diagnosis, item, total Money in XAF; outcome, disposition, payment). Payer connectors are interfaces; only a deterministic mock adapter exists. Create: admin; submit and close: admin or cashier; read: admin, cashier or saas_admin. "
    ctype = ["institutional", "oral", "pharmacy", "professional", "vision"]
    schemas["ClaimRequest"] = {"type": "object", "required": ["patientId", "type", "insurerName", "diagnoses", "items"], "properties": {"patientId": s_("string"), "invoiceId": nul("string"), "type": s_("string", enum=ctype), "use": s_("string", enum=["claim", "preauthorization", "predetermination"], default="claim"),
        "priority": s_("string", enum=["stat", "normal", "deferred"], default="normal"), "insurerName": s_("string"), "policyId": nul("string"),
        "diagnoses": {**arr({"type": "object", "required": ["code"], "properties": {"code": s_("string"), "system": nul("string", description="Default http://hl7.org/fhir/sid/icd-10")}}), "minItems": 1},
        "items": {**arr({"type": "object", "required": ["code", "quantity", "unitPriceXaf"], "properties": {"code": s_("string"), "system": nul("string"), "display": nul("string"), "quantity": s_("integer", minimum=1), "unitPriceXaf": s_("integer", format="int64", minimum=0)}}), "minItems": 1, "maxItems": 200}}}
    schemas["Claim"] = {"type": "object", "required": ["id", "claimNumber", "patientId", "status", "type", "use", "priority", "insurerName", "totalXaf", "version"], "properties": {"id": s_("string"), "facilityId": nul("string"), "claimNumber": s_("string"), "patientId": s_("string"), "invoiceId": nul("string"),
        "status": s_("string", enum=["active", "cancelled", "draft", "entered-in-error"]), "type": s_("string", enum=ctype), "use": s_("string"), "priority": s_("string"), "insurerName": s_("string"), "policyId": nul("string"), "totalXaf": s_("integer", format="int64"),
        "diagnoses": {}, "items": {}, "createdBy": s_("string"), "createdAt": s_("string", format="date-time"), "version": s_("integer", format="int64")}}
    schemas["ClaimResponseRecord"] = {"type": "object", "required": ["id", "claimId", "status", "outcome", "paymentXaf"], "properties": {"id": s_("string"), "claimId": s_("string"), "status": s_("string"), "outcome": s_("string", enum=["queued", "complete", "error", "partial"]), "disposition": nul("string"),
        "paymentXaf": s_("integer", format="int64"), "adjudication": {}, "source": s_("string"), "recordedBy": s_("string"), "createdAt": s_("string", format="date-time")}}
    schemas["ClaimCloseRequest"] = {"type": "object", "required": ["status"], "properties": {"status": s_("string", enum=["cancelled", "entered-in-error"])}}
    fhir = lambda rt: {"application/fhir+json": {"schema": {"type": "object", "required": ["resourceType"], "properties": {"resourceType": s_("string", enum=[rt])}, "additionalProperties": True}}}
    paths[base] = {"get": op(t, prod, "listClaims", desc, [q("patientId")] + lim, ok=("200", "List", arr(ref("Claim")))),
                   "post": op(t, prod, "createClaim", desc + "Creates a draft claim.", [idp], "ClaimRequest", ("201", "Created", ref("Claim")))}
    paths[base + "/{id}"] = {"get": op(t, prod, "getClaim", desc, [pid], ok=("200", "OK", ref("Claim")))}
    paths[base + "/{id}/submissions"] = {"post": op(t, prod, "submitClaim", desc + "draft -> active through the payer connector (mock adapter); records the ClaimResponse. Submitted content is frozen. If-Match = claim version.", [pid, ifm], None, ("201", "Submitted", ref("ClaimResponseRecord")), {"412": pr})}
    paths[base + "/{id}/closure"] = {"post": op(t, prod, "closeClaim", desc + "Cancel or mark entered-in-error; final.", [pid, ifm], "ClaimCloseRequest", ("200", "Closed", ref("Claim")), {"412": pr})}
    paths[base + "/{id}/responses"] = {"get": op(t, prod, "listClaimResponses", desc, [pid], ok=("200", "List", arr(ref("ClaimResponseRecord"))))}
    paths[base + "/{id}/fhir"] = {"get": {**op(t, prod, "exportClaimFhir", desc + "Exports the claim as a FHIR R4 Claim resource.", [pid], ok=("200", "FHIR Claim", None))}}
    paths[base + "/{id}/fhir"]["get"]["responses"]["200"] = {"description": "FHIR R4 Claim", "content": fhir("Claim")}
    paths[base + "/{id}/response/fhir"] = {"get": {**op(t, prod, "exportClaimResponseFhir", desc + "Exports the latest response as a FHIR R4 ClaimResponse resource; 404 when none yet.", [pid], ok=("200", "FHIR ClaimResponse", None))}}
    paths[base + "/{id}/response/fhir"]["get"]["responses"]["200"] = {"description": "FHIR R4 ClaimResponse", "content": fhir("ClaimResponse")}

    # the fixed api.<module> flag list grows with these modules (ApiModules.ALL, platform.cp_flag_modules())
    new_modules = ["e_signature", "access_review", "emar", "referrals", "credit_notes", "claims_register"]
    def extend(node):
        if isinstance(node, dict):
            for v in node.values(): extend(v)
        elif isinstance(node, list):
            if node and node[-1] != node[0] and "platform_admin" in node and "webhooks" in node and all(isinstance(x, str) for x in node):
                for m in new_modules:
                    if m not in node: node.append(m)
            else:
                for v in node: extend(v)
    extend(schemas)
    extend(paths)


def typed_governance(paths, schemas):
    """Typed versioned forms, terminology, workflow-rule registry and change requests (Pass 3F-1). Flag api.governance (default OFF). The audit-log-entries resource stays generic."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    page = lambda name, item: schemas.__setitem__(name, {"type": "object", "required": ["items"], "properties": {"items": arr(ref(item)), "nextCursor": nul("string")}})
    ftypes = ["text", "number", "select", "checkbox", "textarea", "date", "score_scale"]
    schemas["FormField"] = {"type": "object", "required": ["key", "labelEn", "labelFr", "type"], "properties": {"id": nul("string"), "key": s_("string", minLength=1), "labelEn": s_("string"), "labelFr": s_("string"), "type": s_("string", enum=ftypes),
        "required": s_("boolean", default=False), "options": arr(s_("string")), "terminologyBinding": nul("string"), "conditionalOnFieldKey": nul("string"), "conditionalEqualsValue": nul("string")}}
    schemas["FormRequest"] = {"type": "object", "required": ["formCode", "blueprintSection", "moduleNumber", "titleEn", "titleFr", "fields"], "properties": {"formCode": s_("string", minLength=1), "blueprintSection": s_("string"), "moduleNumber": s_("integer"),
        "titleEn": s_("string"), "titleFr": s_("string"), "fields": {**arr(ref("FormField")), "minItems": 1}, "changelogNote": nul("string")}}
    schemas["Form"] = {"type": "object", "required": ["id", "formCode", "version", "versionLabel", "status", "fields"], "properties": {"id": s_("string"), "formCode": s_("string"), "blueprintSection": s_("string"), "moduleNumber": s_("integer"),
        "titleEn": s_("string"), "titleFr": s_("string"), "version": s_("integer"), "versionLabel": s_("string"), "status": s_("string", enum=["draft", "published", "archived"]), "updatedAt": s_("string", format="date-time"),
        "changelogNote": s_("string"), "fields": arr(ref("FormField"))}}
    page("FormPage", "Form")
    schemas["FormVersion"] = {"type": "object", "required": ["version", "versionLabel", "fields"], "properties": {"version": s_("integer"), "versionLabel": s_("string"), "blueprintSection": s_("string"), "moduleNumber": s_("integer"), "titleEn": s_("string"),
        "titleFr": s_("string"), "updatedAt": s_("string", format="date-time"), "changelogNote": s_("string"), "fields": arr(ref("FormField"))}}
    page("FormVersionList", "FormVersion")
    schemas["FormSubmissionRequest"] = {"type": "object", "required": ["patientId", "values"], "properties": {"patientId": s_("string"), "values": {"type": "object", "additionalProperties": True, "description": "Validated against the CURRENT version: unknown keys rejected, required fields present, types and select options checked"}}}
    schemas["FormSubmission"] = {"type": "object", "required": ["id", "formId", "lockedVersion", "patientId", "values", "verificationHash"], "properties": {"id": s_("string"), "facilityId": nul("string"), "formId": s_("string"), "formCode": s_("string"), "formTitle": s_("string"),
        "lockedVersion": s_("integer"), "lockedVersionLabel": s_("string"), "patientId": s_("string"), "patientName": s_("string"), "submittedAt": s_("string", format="date-time"), "values": {"type": "object", "additionalProperties": True},
        "verificationHash": s_("string", description="SHA-256 seal over form code, locked version, patient, submitter, time and canonical values (TypeScript used random text)")}}
    page("FormSubmissionPage", "FormSubmission")
    systems = ["ICD-10", "ICD-11", "SNOMED-CT", "LOINC", "ATC", "CENAME-EML"]
    schemas["TerminologyMapping"] = {"type": "object", "required": ["system", "code", "equivalence"], "properties": {"system": s_("string", enum=systems), "code": s_("string"), "display": nul("string"), "equivalence": s_("string", enum=["exact", "narrower", "wider", "related"])}}
    schemas["TerminologyConceptRequest"] = {"type": "object", "required": ["domain", "primaryCode", "primarySystem", "displayEn", "displayFr", "minsanteCategory"], "properties": {"domain": s_("string", enum=["diagnosis", "laboratory", "medication", "procedure"]),
        "primaryCode": s_("string", minLength=1), "primarySystem": s_("string", enum=systems), "displayEn": s_("string"), "displayFr": s_("string"), "minsanteCategory": s_("string"), "mappings": arr(ref("TerminologyMapping"))}}
    schemas["TerminologyConcept"] = {"type": "object", "required": ["id", "domain", "primaryCode", "primarySystem", "status", "mappings"], "properties": {"id": s_("string"), "domain": s_("string"), "primaryCode": s_("string"), "primarySystem": s_("string", enum=systems),
        "displayEn": s_("string"), "displayFr": s_("string"), "minsanteCategory": s_("string"), "status": s_("string", enum=["active", "deprecated"]), "mappings": arr(ref("TerminologyMapping"))}}
    page("TerminologyConceptPage", "TerminologyConcept")
    schemas["WorkflowRuleRequest"] = {"type": "object", "required": ["ruleCode", "nameEn", "nameFr", "moduleNumber", "triggerEvent", "conditionExpression", "actionType", "actionTarget"], "properties": {"ruleCode": s_("string", minLength=1), "nameEn": s_("string"),
        "nameFr": s_("string"), "moduleNumber": s_("integer"), "triggerEvent": s_("string"), "conditionExpression": s_("string"), "actionType": s_("string"), "actionTarget": s_("string"), "isEnabled": s_("boolean", default=True)}}
    schemas["WorkflowRule"] = {"type": "object", "required": ["id", "ruleCode", "isEnabled", "triggerCount", "version"], "properties": {"id": s_("string"), "ruleCode": s_("string"), "nameEn": s_("string"), "nameFr": s_("string"), "moduleNumber": s_("integer"),
        "triggerEvent": s_("string"), "conditionExpression": s_("string", description="Recorded only: nothing evaluates it"), "actionType": s_("string"), "actionTarget": s_("string"), "isEnabled": s_("boolean"), "lastTriggeredAt": nul("string", format="date-time"),
        "triggerCount": s_("integer", format="int64"), "version": s_("integer", format="int64")}}
    page("WorkflowRulePage", "WorkflowRule")
    crs = ["draft", "pending_approval", "approved_deployed", "rolled_back"]
    schemas["ChangeRequestRequest"] = {"type": "object", "required": ["title", "waveOrPhase", "rollbackPlan"], "properties": {"title": s_("string", minLength=1), "waveOrPhase": s_("string"), "modulesAffected": arr(s_("integer")), "additiveOnlyVerified": s_("boolean", default=False),
        "backupSnapshotId": nul("string"), "featureFlagKey": nul("string"), "pilotTenantId": nul("string"), "rollbackPlan": s_("string", minLength=1), "submit": s_("boolean", default=False, description="true => created as pending_approval, else draft")}}
    schemas["ChangeRequest"] = {"type": "object", "required": ["id", "crNumber", "title", "status", "version"], "properties": {"id": s_("string"), "crNumber": s_("string", description="CR-YYYY-WAVE-NNN per tenant"), "title": s_("string"), "waveOrPhase": s_("string"),
        "modulesAffected": arr(s_("integer")), "additiveOnlyVerified": s_("boolean"), "backupSnapshotId": nul("string"), "featureFlagKey": nul("string"), "pilotTenantId": nul("string"), "rollbackPlan": s_("string"), "status": s_("string", enum=crs),
        "requestedBy": s_("string"), "approvedBy": nul("string"), "deployedAt": nul("string", format="date-time"), "version": s_("integer", format="int64")}}
    page("ChangeRequestPage", "ChangeRequest")
    schemas["ChangeRequestTransition"] = {"type": "object", "required": ["status"], "properties": {"status": s_("string", enum=crs[1:])}}
    err = {"default": {"$ref": "#/components/responses/Problem"}}
    bad = {"400": {"$ref": "#/components/responses/Problem"}}
    nf = {"404": {"$ref": "#/components/responses/Problem"}}
    forb = {"403": {"$ref": "#/components/responses/Problem"}, "409": {"$ref": "#/components/responses/Problem"}}
    tag, prod = ["governance"], "platform-governance"
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    base = "/api/v1/governance"
    # generated clinical documents (D593): port of the TypeScript save/get/deleteGeneratedDocument; delete is a VOID (retention)
    tpl = ["medical_certificate", "lab_referral", "immunization_record", "counter_referral", "epidemic_notification", "birth_notification", "death_certificate", "surgical_consent",
           "admission_form", "discharge_summary", "prescription_official", "anc_followup_detailed", "lab_results_report", "radiology_report", "treatment_sheet", "consultation_form",
           "inventory_requisition", "staff_schedule_official"]
    nl = lambda t: {"type": [t, "null"]}
    schemas["GeneratedDocumentRequest"] = {"type": "object", "required": ["templateType", "title", "patientId", "facilityName", "clinicianName", "issuedDate", "contentData"],
        "properties": {"templateType": s_("string", enum=tpl), "title": s_("string", minLength=1, maxLength=300), "patientId": s_("string"), "nationalHealthId": nl("string"),
                       "facilityName": s_("string", minLength=1, maxLength=300), "clinicianName": s_("string", minLength=1, maxLength=200), "minSanteId": nl("string"),
                       "issuedDate": s_("string", minLength=1), "contentData": {"type": "object", "additionalProperties": True, "description": "Template fields as entered (max 64 KiB)"}}}
    schemas["GeneratedDocumentVoidRequest"] = {"type": "object", "required": ["reason", "expectedVersion"], "properties": {"reason": s_("string", minLength=1, maxLength=500), "expectedVersion": s_("integer", format="int64")}}
    schemas["GeneratedDocument"] = {"type": "object", "required": ["id", "templateType", "title", "patientId", "patientName", "facilityName", "clinicianName", "issuedDate", "contentData", "verificationCode", "createdAt", "version"],
        "properties": {"id": s_("string"), "facilityId": nl("string"), "templateType": s_("string", enum=tpl), "title": s_("string"), "patientId": s_("string"),
                       "patientName": s_("string", description="From the patient record"), "nationalHealthId": nl("string"), "facilityName": s_("string"), "clinicianName": s_("string"),
                       "minSanteId": nl("string"), "issuedDate": s_("string"), "contentData": {"type": "object", "additionalProperties": True},
                       "verificationCode": s_("string", description="CM-<TPL>-<year>-<5 base-36 chars>, generated by the server"), "createdAt": s_("string", format="date-time"),
                       "createdBy": s_("string"), "voidedAt": {"type": ["string", "null"], "format": "date-time"}, "voidedBy": nl("string"), "voidReason": nl("string"), "version": s_("integer", format="int64")}}
    schemas["GeneratedDocumentPage"] = {"type": "object", "required": ["items"], "properties": {"items": {"type": "array", "items": ref("GeneratedDocument")}, "nextCursor": nl("string")}}
    paths[base + "/generated-documents"] = {
        "get": {"tags": tag, "operationId": "listGeneratedDocuments", "x-opes-product": prod, "description": "Newest first; voided documents only with includeVoided=true.",
                "parameters": [{"name": "patientId", "in": "query", "schema": s_("string")}, {"name": "includeVoided", "in": "query", "schema": s_("boolean", default=False)}] + cl,
                "responses": {**jok("200", "Page", ref("GeneratedDocumentPage")), **bad, **err}},
        "post": {"tags": tag, "operationId": "saveGeneratedDocument", "x-opes-product": prod, "description": "Audited as GENERATE_DOCUMENT. Patient name and facility come from the patient record.",
                 "parameters": [idp], "requestBody": jbody("GeneratedDocumentRequest"), "responses": {**jok("201", "Saved", ref("GeneratedDocument")), **bad, **forb, **nf, **err}}}
    paths[base + "/generated-documents/{id}"] = {"get": {"tags": tag, "operationId": "getGeneratedDocument", "x-opes-product": prod, "parameters": [pid],
        "responses": {**jok("200", "OK", ref("GeneratedDocument")), **forb, **nf, **err}}}
    paths[base + "/generated-documents/{id}/void"] = {"post": {"tags": tag, "operationId": "voidGeneratedDocument", "x-opes-product": prod,
        "description": "The TypeScript delete, as a void (D593): the document is kept with voidedAt/voidedBy/voidReason for retention. 409 if already voided or stale.",
        "parameters": [pid], "requestBody": jbody("GeneratedDocumentVoidRequest"), "responses": {**jok("200", "Voided", ref("GeneratedDocument")), **bad, **forb, **nf, **err}}}
    # Module 90 terminology catalogue (D1630-D1639): no licensed content is shipped; tenants register their own systems and concepts.
    tb = base + "/terminology"
    obj = lambda req, props: {"type": "object", "required": req, "properties": props}
    schemas["CodeSystem"] = obj(["id", "name", "uri", "version", "status", "rowVersion"], {"id": s_("string"), "name": s_("string"), "uri": s_("string"), "version": s_("string"), "status": s_("string", enum=["draft", "active", "retired"]),
        "createdAt": s_("string", format="date-time"), "createdBy": s_("string"), "rowVersion": s_("integer", format="int64")})
    schemas["CodeSystemRequest"] = obj(["name", "uri", "version"], {"name": s_("string"), "uri": s_("string"), "version": s_("string")})
    schemas["CodeSystemStatusRequest"] = obj(["status"], {"status": s_("string", enum=["active", "retired"])})
    schemas["CodeSystemList"] = obj(["items"], {"items": {"type": "array", "items": ref("CodeSystem")}})
    schemas["CatalogConceptRequest"] = obj(["code", "display"], {"code": s_("string"), "display": s_("string")})
    schemas["CatalogConcept"] = obj(["codeSystemId", "code", "display"], {"codeSystemId": s_("string"), "code": s_("string"), "display": s_("string")})
    schemas["CatalogConceptList"] = obj(["items"], {"items": {"type": "array", "items": ref("CatalogConcept")}})
    schemas["ConceptMap"] = obj(["id", "name", "mapVersion", "sourceSystemId", "targetSystemId"], {"id": s_("string"), "name": s_("string"), "mapVersion": s_("integer"), "sourceSystemId": s_("string"), "targetSystemId": s_("string"),
        "createdAt": s_("string", format="date-time"), "createdBy": s_("string")})
    schemas["ConceptMapRequest"] = obj(["name", "sourceSystemId", "targetSystemId"], {"name": s_("string"), "sourceSystemId": s_("string"), "targetSystemId": s_("string")})
    schemas["ConceptMapList"] = obj(["items"], {"items": {"type": "array", "items": ref("ConceptMap")}})
    schemas["ConceptMapElement"] = obj(["id", "conceptMapId", "sourceCode", "targetCode", "status", "maker"], {"id": s_("string"), "conceptMapId": s_("string"), "sourceCode": s_("string"), "targetCode": s_("string"),
        "status": s_("string", enum=["draft", "approved", "rejected"]), "maker": s_("string"), "madeAt": s_("string", format="date-time"), "checker": {"type": ["string", "null"]}, "decidedAt": {"type": ["string", "null"], "format": "date-time"}, "decisionNote": {"type": ["string", "null"]}})
    schemas["ConceptMapElementRequest"] = obj(["sourceCode", "targetCode"], {"sourceCode": s_("string"), "targetCode": s_("string")})
    schemas["ConceptMapElementList"] = obj(["items"], {"items": {"type": "array", "items": ref("ConceptMapElement")}})
    schemas["ConceptMapDecisionRequest"] = obj(["approve"], {"approve": s_("boolean"), "note": s_("string")})
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("string"), "description": "The code system rowVersion."}
    lim = {"name": "limit", "in": "query", "schema": s_("integer")}
    paths[tb + "/code-systems"] = {
        "get": {"tags": tag, "operationId": "listCodeSystems", "x-opes-product": prod, "parameters": [lim], "responses": {**jok("200", "Items", ref("CodeSystemList")), **err}},
        "post": {"tags": tag, "operationId": "createCodeSystem", "x-opes-product": prod, "description": "Admin only. Registers a code system (name, uri, version) as draft; no licensed content is shipped.", "parameters": [idp], "requestBody": jbody("CodeSystemRequest"), "responses": {**jok("201", "Created", ref("CodeSystem")), **bad, **forb, **err}}}
    paths[tb + "/code-systems/{id}/status"] = {"post": {"tags": tag, "operationId": "setCodeSystemStatus", "x-opes-product": prod, "description": "Admin only. draft to active to retired; If-Match carries rowVersion.", "parameters": [pid, ifm], "requestBody": jbody("CodeSystemStatusRequest"), "responses": {**jok("200", "Updated", ref("CodeSystem")), **bad, **forb, **nf, **err}}}
    paths[tb + "/code-systems/{id}/concepts"] = {"post": {"tags": tag, "operationId": "addCatalogConcept", "x-opes-product": prod, "description": "Admin only. Adds a tenant-supplied concept.", "parameters": [pid], "requestBody": jbody("CatalogConceptRequest"), "responses": {**jok("201", "Added", ref("CatalogConcept")), **bad, **forb, **nf, **err}}}
    paths[tb + "/concepts/search"] = {"get": {"tags": tag, "operationId": "searchCatalogConcepts", "x-opes-product": prod, "description": "Case-insensitive prefix search on code or display, tenant-scoped; at most 50 results.",
        "parameters": [{"name": "q", "in": "query", "required": True, "schema": s_("string")}, {"name": "systemId", "in": "query", "schema": s_("string")}, lim], "responses": {**jok("200", "Items", ref("CatalogConceptList")), **bad, **forb, **err}}}
    paths[tb + "/concept-maps"] = {
        "get": {"tags": tag, "operationId": "listConceptMaps", "x-opes-product": prod, "parameters": [lim], "responses": {**jok("200", "Items", ref("ConceptMapList")), **err}},
        "post": {"tags": tag, "operationId": "createConceptMap", "x-opes-product": prod, "description": "Admin only. Creates the next version of a named map.", "parameters": [idp], "requestBody": jbody("ConceptMapRequest"), "responses": {**jok("201", "Created", ref("ConceptMap")), **bad, **forb, **nf, **err}}}
    paths[tb + "/concept-maps/{id}/elements"] = {
        "get": {"tags": tag, "operationId": "listConceptMapElements", "x-opes-product": prod, "parameters": [pid, lim], "responses": {**jok("200", "Items", ref("ConceptMapElementList")), **err}},
        "post": {"tags": tag, "operationId": "proposeConceptMapElement", "x-opes-product": prod, "description": "Maker: proposes source to target as a draft.", "parameters": [pid, idp], "requestBody": jbody("ConceptMapElementRequest"), "responses": {**jok("201", "Proposed", ref("ConceptMapElement")), **bad, **forb, **nf, **err}}}
    paths[tb + "/concept-maps/{id}/elements/{elementId}/decision"] = {"post": {"tags": tag, "operationId": "decideConceptMapElement", "x-opes-product": prod, "description": "Checker (not the maker): approve or reject; a rejection needs a note. Decided rows are final.",
        "parameters": [pid, {"name": "elementId", "in": "path", "required": True, "schema": s_("string")}], "requestBody": jbody("ConceptMapDecisionRequest"), "responses": {**jok("200", "Decided", ref("ConceptMapElement")), **bad, **forb, **nf, **err}}}
    paths[base + "/forms"] = {
        "get": {"tags": tag, "operationId": "listForms", "x-opes-product": prod, "parameters": [{"name": "status", "in": "query", "schema": s_("string", enum=["draft", "published", "archived"])}] + cl, "responses": {**jok("200", "Page", ref("FormPage")), **bad, **err}},
        "post": {"tags": tag, "operationId": "createForm", "x-opes-product": prod, "description": "Admin only. Publishes version 1.", "parameters": [idp], "requestBody": jbody("FormRequest"), "responses": {**jok("201", "Published", ref("Form")), **bad, **forb, **err}}}
    paths[base + "/forms/{id}"] = {"get": {"tags": tag, "operationId": "getForm", "x-opes-product": prod, "parameters": [pid], "responses": {**jok("200", "Current version", ref("Form")), **nf, **err}}}
    paths[base + "/forms/{id}/versions"] = {
        "get": {"tags": tag, "operationId": "listFormVersions", "x-opes-product": prod, "description": "Every version, oldest first; versions are immutable. The cursor is the last version number seen.", "parameters": [pid] + cl, "responses": {**jok("200", "Versions", ref("FormVersionList")), **nf, **err}},
        "post": {"tags": tag, "operationId": "reviseForm", "x-opes-product": prod, "description": "Admin only. Releases the next version (the form code is fixed); earlier submissions stay locked to their version.", "parameters": [pid], "requestBody": jbody("FormRequest"),
                 "responses": {**jok("201", "Released", ref("Form")), **bad, **forb, **nf, **err}}}
    paths[base + "/forms/{id}/submissions"] = {
        "get": {"tags": tag, "operationId": "listFormSubmissions", "x-opes-product": prod, "parameters": [pid, {"name": "patientId", "in": "query", "schema": s_("string")}] + cl, "responses": {**jok("200", "Page", ref("FormSubmissionPage")), **nf, **err}},
        "post": {"tags": tag, "operationId": "submitForm", "x-opes-product": prod, "description": "CLINICAL-RISK. Clinician or admin. Values are validated against the form and sealed with a SHA-256 hash; submissions are never edited.", "parameters": [pid, idp],
                 "requestBody": jbody("FormSubmissionRequest"), "responses": {**jok("201", "Sealed", ref("FormSubmission")), **bad, **forb, **nf, **err}}}
    paths[base + "/form-submissions/{id}"] = {"get": {"tags": tag, "operationId": "getFormSubmission", "x-opes-product": prod, "parameters": [pid], "responses": {**jok("200", "OK", ref("FormSubmission")), **nf, **err}}}
    paths[base + "/terminology-concepts"] = {
        "get": {"tags": tag, "operationId": "listTerminologyConcepts", "x-opes-product": prod, "parameters": [{"name": "domain", "in": "query", "schema": s_("string", enum=["diagnosis", "laboratory", "medication", "procedure"])},
                {"name": "system", "in": "query", "schema": s_("string", enum=systems)}, {"name": "q", "in": "query", "schema": s_("string"), "description": "Case-insensitive substring over code and both display names"}] + cl, "responses": {**jok("200", "Page", ref("TerminologyConceptPage")), **bad, **err}},
        "post": {"tags": tag, "operationId": "addTerminologyConcept", "x-opes-product": prod, "description": "Admin only. A code is unique within its system.", "parameters": [idp], "requestBody": jbody("TerminologyConceptRequest"), "responses": {**jok("201", "Added", ref("TerminologyConcept")), **bad, **forb, **err}}}
    paths[base + "/terminology-concepts/{id}"] = {"get": {"tags": tag, "operationId": "getTerminologyConcept", "x-opes-product": prod, "parameters": [pid], "responses": {**jok("200", "OK", ref("TerminologyConcept")), **nf, **err}}}
    paths[base + "/workflow-rules"] = {
        "get": {"tags": tag, "operationId": "listWorkflowRules", "x-opes-product": prod, "parameters": [{"name": "enabled", "in": "query", "schema": s_("boolean")}] + cl, "responses": {**jok("200", "Page", ref("WorkflowRulePage")), **bad, **err}},
        "post": {"tags": tag, "operationId": "registerWorkflowRule", "x-opes-product": prod, "description": "Admin only. Registry entry: no engine evaluates the condition or runs the action.", "parameters": [idp], "requestBody": jbody("WorkflowRuleRequest"),
                 "responses": {**jok("201", "Registered", ref("WorkflowRule")), **bad, **forb, **err}}}
    paths[base + "/workflow-rules/{id}"] = {"get": {"tags": tag, "operationId": "getWorkflowRule", "x-opes-product": prod, "parameters": [pid], "responses": {**jok("200", "OK", ref("WorkflowRule")), **nf, **err}}}
    paths[base + "/workflow-rules/{id}/toggle"] = {"post": {"tags": tag, "operationId": "toggleWorkflowRule", "x-opes-product": prod, "description": "Admin only. Flips isEnabled.", "parameters": [pid], "responses": {**jok("200", "Toggled", ref("WorkflowRule")), **forb, **nf, **err}}}
    paths[base + "/change-requests"] = {
        "get": {"tags": tag, "operationId": "listChangeRequests", "x-opes-product": prod, "description": "Admin or platform staff.", "parameters": [{"name": "status", "in": "query", "schema": s_("string", enum=crs)}] + cl, "responses": {**jok("200", "Page", ref("ChangeRequestPage")), **bad, **err}},
        "post": {"tags": tag, "operationId": "logChangeRequest", "x-opes-product": prod, "description": "Admin only. Starts as draft or pending_approval; deployedAt is set only on approval (TypeScript stamped it at creation).", "parameters": [idp],
                 "requestBody": jbody("ChangeRequestRequest"), "responses": {**jok("201", "Logged", ref("ChangeRequest")), **bad, **forb, **err}}}
    paths[base + "/change-requests/{id}"] = {"get": {"tags": tag, "operationId": "getChangeRequest", "x-opes-product": prod, "parameters": [pid], "responses": {**jok("200", "OK", ref("ChangeRequest")), **nf, **err}}}
    paths[base + "/change-requests/{id}/transitions"] = {"post": {"tags": tag, "operationId": "transitionChangeRequest", "x-opes-product": prod,
        "description": "draft -> pending_approval -> approved_deployed (the approver must differ from the requester and additive-only must be verified) -> rolled_back. No other move.", "parameters": [pid], "requestBody": jbody("ChangeRequestTransition"),
        "responses": {**jok("200", "Moved", ref("ChangeRequest")), **bad, **forb, **nf, **err}}}


def typed_staff_payslips(paths, schemas):
    """Typed staff records and payslips (Pass 3E-2). Flag api.workforce (default OFF). Personnel/payroll data: admin only. FINANCE/LEGAL-RISK. Whole XAF. The staff-shifts resource stays generic."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    xaf = lambda **k: s_("integer", **{"format": "int64", "minimum": 0, "description": "Whole XAF (no minor unit)", **k})
    page = lambda name, item: schemas.__setitem__(name, {"type": "object", "required": ["items"], "properties": {"items": arr(ref(item)), "nextCursor": nul("string")}})
    roles = ["Medical Director", "Senior Clinician", "Triage Nurse", "Head Pharmacist", "Lab Scientist", "Billing & Cashier", "Ward Matron", "Community Agent"]
    depts = ["Clinical OPD", "Inpatient IPD", "Pharmacy", "Laboratory", "Revenue & Administration", "Outreach Van"]
    contracts = ["Permanent (CDI)", "Fixed-Term (CDD)", "Ministry Civil Servant", "Community Volunteer"]
    life = ["onboarding", "active", "leave", "appraisal", "offboarded"]
    props = {"facilityId": nul("string"), "fullName": s_("string", minLength=1), "role": s_("string", enum=roles), "systemAppRole": s_("string", enum=["clinician", "admin"]), "department": s_("string", enum=depts), "contractType": s_("string", enum=contracts),
             "onmcLicenseNumber": s_("string", description="National medical/nursing council registration"), "licenseExpiryDate": nul("string", format="date"), "hireDate": s_("string", format="date"), "phone": s_("string"), "email": s_("string", format="email"),
             "status": s_("string", enum=life, default="onboarding"), "emergencyContact": nul("string"), "lastAppraisalScore": nul("integer", minimum=0, maximum=100), "annualLeaveDaysRemaining": s_("integer", minimum=0, default=0),
             "assignedWard": nul("string"), "cnpsMatricule": nul("string", description="Real social-security number; payslips copy it (TypeScript fabricated one)")}
    schemas["StaffEmployeeRequest"] = {"type": "object", "required": ["fullName", "role", "systemAppRole", "department", "contractType", "onmcLicenseNumber", "hireDate", "phone", "email"], "properties": props}
    schemas["StaffEmployee"] = {"type": "object", "required": ["id", "employeeNumber", "fullName", "role", "status", "version"], "properties": {**props, "id": s_("string"), "employeeNumber": s_("string", description="EMP-YYYY-NNN, tenant-wide from 1"), "version": s_("integer", format="int64")}}
    page("StaffEmployeePage", "StaffEmployee")
    schemas["PayslipRequest"] = {"type": "object", "required": ["employeeId", "periodMonth"], "description": "WHO and WHICH month only (D834). Every figure comes from the employee's pay configuration in force on the first day of the month; a salary or allowance sent here is ignored.",
        "properties": {"employeeId": s_("string"), "periodMonth": s_("string", pattern="^[0-9]{4}-(0[1-9]|1[0-2])$"), "paymentMethod": s_("string", minLength=1, description="Optional: the default payment method of the pay period settings is used when absent")}}
    fields = ["baseSalaryXaf", "onCallAllowanceXaf", "clinicalRiskAllowanceXaf", "transportHousingAllowanceXaf", "grossSalaryXaf", "cnpsPvidEmployeeXaf", "irppTaxXaf", "cacSurtaxXaf", "creditFoncierEmployeeXaf", "ravTaxXaf", "tdlTaxXaf",
              "totalEmployeeDeductionsXaf", "cnpsFamilyAllowanceEmployerXaf", "cnpsPvidEmployerXaf", "cnpsWorkInjuryEmployerXaf", "totalEmployerCnpsXaf", "netPayableXaf"]
    schemas["Payslip"] = {"type": "object", "required": ["id", "payslipNumber", "employeeId", "periodMonth", "netPayableXaf", "status", "dipeDeclared", "version"], "properties": {"id": s_("string"),
        "payslipNumber": s_("string", description="PAIE-CM-YYYY-MM-NNN, counted per month"), "employeeId": s_("string"), "employeeNumber": s_("string"), "employeeName": s_("string"), "role": s_("string"), "department": s_("string"), "contractType": s_("string"),
        "cnpsMatricule": nul("string"), "periodMonth": s_("string"), **{f: xaf() for f in fields}, "paymentMethod": s_("string"), "dipeDeclared": s_("boolean"), "status": s_("string", enum=["draft", "approved", "paid"]),
        "approvedBy": nul("string"), "paidAt": nul("string", format="date-time"), "generatedAt": s_("string", format="date-time"), "version": s_("integer", format="int64")}}
    page("PayslipPage", "Payslip")
    err = {"default": {"$ref": "#/components/responses/Problem"}}
    bad = {"400": {"$ref": "#/components/responses/Problem"}}
    nf = {"404": {"$ref": "#/components/responses/Problem"}}
    forb = {"403": {"$ref": "#/components/responses/Problem"}, "409": {"$ref": "#/components/responses/Problem"}}
    tag, prod = ["workforce"], "hr-payroll"
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    base = "/api/v1/workforce"
    paths[base + "/staff-employees"] = {
        "get": {"tags": tag, "operationId": "listStaffEmployees", "x-opes-product": prod, "description": "Admin only (placeholder).", "parameters": [{"name": "status", "in": "query", "schema": s_("string", enum=life)}, {"name": "department", "in": "query", "schema": s_("string", enum=depts)},
                {"name": "q", "in": "query", "schema": s_("string"), "description": "Substring of name or employee number"}] + cl, "responses": {**jok("200", "Page", ref("StaffEmployeePage")), **bad, **err}},
        "post": {"tags": tag, "operationId": "onboardStaffEmployee", "x-opes-product": prod, "description": "Admin only. The employee number is assigned by the server.", "parameters": [idp], "requestBody": jbody("StaffEmployeeRequest"),
                 "responses": {**jok("201", "Onboarded", ref("StaffEmployee")), **bad, **forb, **err}}}
    paths[base + "/staff-employees/{id}"] = {
        "get": {"tags": tag, "operationId": "getStaffEmployee", "x-opes-product": prod, "parameters": [pid], "responses": {**jok("200", "OK", ref("StaffEmployee")), **nf, **err}},
        "put": {"tags": tag, "operationId": "updateStaffEmployee", "x-opes-product": prod, "description": "Replaces the editable fields; an offboarded record cannot be changed.", "parameters": [pid], "requestBody": jbody("StaffEmployeeRequest"),
                "responses": {**jok("200", "Updated", ref("StaffEmployee")), **bad, **forb, **nf, **err}}}
    paths[base + "/staff-employees/{id}/offboard"] = {"post": {"tags": tag, "operationId": "offboardStaffEmployee", "x-opes-product": prod, "description": "Replaces the TypeScript hard delete: the record is kept and marked offboarded.", "parameters": [pid],
        "responses": {**jok("200", "Offboarded", ref("StaffEmployee")), **bad, **forb, **nf, **err}}}
    paths[base + "/payslips"] = {
        "get": {"tags": tag, "operationId": "listPayslips", "x-opes-product": prod, "description": "Admin only.", "parameters": [{"name": "employeeId", "in": "query", "schema": s_("string")}, {"name": "periodMonth", "in": "query", "schema": s_("string")},
                {"name": "status", "in": "query", "schema": s_("string", enum=["draft", "approved", "paid"])}] + cl, "responses": {**jok("200", "Page", ref("PayslipPage")), **bad, **err}},
        "post": {"tags": tag, "operationId": "generatePayslip", "x-opes-product": prod, "description": "FINANCE/LEGAL-RISK. Computes a DRAFT payslip from the employee's OWN pay configuration in force on the first day of the month (D834) and the statutory parameter set in force that day (statutory figures NOT validated against current law). 422 when no pay configuration or no base salary exists (nothing is written). The payslip records the pay-configuration version and statutory set it used (GET /payslips/{id}/pay-source). One payslip per employee and month.",
                 "parameters": [idp], "requestBody": jbody("PayslipRequest"), "responses": {**jok("201", "Draft generated", ref("Payslip")), **bad, **forb, **nf, "422": {"$ref": "#/components/responses/Problem"}, **err}}}
    paths[base + "/payslips/{id}"] = {"get": {"tags": tag, "operationId": "getPayslip", "x-opes-product": prod, "parameters": [pid], "responses": {**jok("200", "OK", ref("Payslip")), **nf, **err}}}
    schemas["PaySource"] = {"type": "object", "required": ["payslipId", "payConfigId", "payConfigVersion", "payConfigEffectiveFrom", "baseFromScale", "statutorySetId", "notApplied"], "properties": {"payslipId": s_("string"), "payConfigId": s_("string"),
        "payConfigVersion": s_("integer", description="Version number of the employee's pay configuration the payslip used"), "payConfigEffectiveFrom": s_("string", format="date"), "gradeCode": nul("string"), "baseFromScale": s_("boolean", description="true when the base salary came from the grade's scale"),
        "statutorySetId": s_("integer", format="int64", description="platform.statutory_parameter_set id used for the deductions"), "otherAllowancesXaf": xaf(), "bonusXaf": xaf(), "fixedDeductionsXaf": xaf(), "overtimeRatePerHourXaf": xaf(),
        "notApplied": arr(s_("string", description="A configured component that is recorded but NOT part of the statutory calculation (D838)")), "createdAt": s_("string", format="date-time"),
        "approvalId": nul("string", description="The approval (pay_change id) of the pay configuration the payslip used; stamped by the database, a payslip cannot be generated without one (D1090)")}}
    paths[base + "/payslips/{id}/pay-source"] = {"get": {"tags": tag, "operationId": "getPayslipPaySource", "x-opes-product": prod, "description": "Admin only. Which pay-configuration version and statutory parameter set produced the payslip. 404 for a payslip generated by a legacy path.",
        "parameters": [pid], "responses": {**jok("200", "OK", ref("PaySource")), **nf, **err}}}
    for seg, op, desc in [("approval", "approvePayslip", "draft -> approved; the approver must differ from the person who generated it."), ("payment", "markPayslipPaid", "approved -> paid."),
                          ("dipe-declaration", "declarePayslipDipe", "Records the CNPS DIPE declaration (approved or paid slips only; TypeScript hard-coded it true).")]:
        paths[base + "/payslips/{id}/" + seg] = {"post": {"tags": tag, "operationId": op, "x-opes-product": prod, "description": "Admin only. " + desc, "parameters": [pid], "responses": {**jok("200", "Updated", ref("Payslip")), **bad, **forb, **nf, **err}}}


def typed_w3_diagnostics(paths, schemas):
    """W3 (D1050-D1061): per-tenant record-control gates (default OFF), laboratory release/corrections/critical escalation, clinic reference data (empty by default), site-scoped
    accession and study numbers, signed radiology final reports and legacy-import provenance. Flag api.diagnostics (default OFF => 404). No clinical value is defined here."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    P = {"$ref": "#/components/responses/Problem"}
    err, bad, forb, nf, pre = {"default": P}, {"400": P}, {"403": P}, {"404": P}, {"412": P}
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("integer", format="int64", minimum=0), "description": "Current version; 412 on mismatch"}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    gate_names = ["lab_release_workflow", "radiology_signed_reports", "inpatient_bed_controls", "consultation_record_controls"]
    # 1. gates
    schemas["W3Gate"] = {"type": "object", "required": ["gate", "rule", "enabled", "version"], "properties": {
        "gate": s_("string", enum=gate_names), "rule": s_("string", description="Owner question id, e.g. Q-C11"),
        "enabled": s_("boolean", description="Default false (OFF) for every tenant"), "signoffReference": nul("string"), "policyVersion": nul("string"), "changedBy": nul("string"),
        "changedAt": nul("string", format="date-time"), "version": s_("integer", format="int64", description="0 = never set")}}
    schemas["W3GateList"] = {"type": "object", "required": ["gates"], "properties": {"gates": arr(ref("W3Gate"))}}
    schemas["W3GateChangeRequest"] = {"type": "object", "required": ["gate", "enabled"], "properties": {"gate": s_("string", enum=gate_names), "enabled": s_("boolean"),
        "signoffReference": nul("string", maxLength=300, description="Required (free text) when enabled=true"), "policyVersion": nul("string", maxLength=80, description="Required (free text) when enabled=true")}}
    schemas["W3GateChange"] = {"type": "object", "required": ["id", "gate", "fromEnabled", "toEnabled", "changedBy", "changedAt"], "properties": {"id": s_("string"), "gate": s_("string"), "fromEnabled": s_("boolean"),
        "toEnabled": s_("boolean"), "signoffReference": nul("string"), "policyVersion": nul("string"), "changedBy": s_("string"), "changedAt": s_("string", format="date-time")}}
    schemas["W3GateChangePage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("W3GateChange")), "nextCursor": nul("string")}}
    tag, prod, sec = ["platform"], "platform", [{"bearerAuth": []}]
    gb = "/api/v1/platform/w3-gates"
    paths[gb] = {"get": {"tags": tag, "operationId": "listW3Gates", "x-opes-product": prod, "security": sec,
        "description": "The four per-tenant record-control gates (laboratory release, signed radiology reports, inpatient bed controls, consultation record controls); every gate is OFF until signed. Admin, platform_admin, saas_admin or clinician.",
        "responses": {**jok("200", "All four gates", ref("W3GateList")), **forb, **err}},
        "put": {"tags": tag, "operationId": "setW3Gate", "x-opes-product": prod, "security": sec,
        "description": "Admin or platform_admin only (role checked before the body). Turning a gate ON needs a sign-off reference and a policy version (free text). Audited and appended to the history. Idempotent on the Idempotency-Key; optimistic concurrency on If-Match.",
        "parameters": [ifm, idp], "requestBody": jbody("W3GateChangeRequest"), "responses": {**jok("200", "Gate state", ref("W3Gate")), **bad, **forb, **pre, "409": P, **err}}}
    paths[gb + "/history"] = {"get": {"tags": tag, "operationId": "listW3GateHistory", "x-opes-product": prod, "security": sec, "description": "Append-only history of gate changes, newest first. Admin or platform_admin.",
        "parameters": cl, "responses": {**jok("200", "Page", ref("W3GateChangePage")), **forb, **err}}}
    # 2. clinic data
    tag, prod = ["diagnostics"], "lab-imaging-results"
    base = "/api/v1/diagnostics"
    gated = " Refused with FEATURE_NOT_ENABLED (403) while the tenant gate is OFF (the default)."
    schemas["SiteCode"] = {"type": "object", "required": ["facilityId", "code", "setBy", "setAt"], "properties": {"facilityId": s_("string"), "code": s_("string", pattern="^[A-Z0-9]{2,8}$", description="The SITE in ACC-{SITE}-{YYYY}-{NNNNNN} and RAD-{SITE}-{YYYY}-{NNNNNN}; clinic data, set once"),
        "setBy": s_("string"), "setAt": s_("string", format="date-time")}}
    schemas["SiteCodeList"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("SiteCode"))}}
    schemas["SiteCodeRequest"] = {"type": "object", "required": ["code"], "properties": {"code": s_("string", pattern="^[A-Za-z0-9]{2,8}$")}}
    paths[base + "/site-codes"] = {"get": {"tags": tag, "operationId": "listSiteCodes", "x-opes-product": prod, "description": "Site codes set so far; empty by default (no code is invented).", "responses": {**jok("200", "OK", ref("SiteCodeList")), **forb, **err}}}
    paths[base + "/site-codes/{facilityId}"] = {"put": {"tags": tag, "operationId": "setSiteCode", "x-opes-product": prod, "description": "Admin only; the role is checked before the body. Sets the facility's site code ONCE (a number already issued keeps its code); the same value again is accepted, a different one is 409.",
        "parameters": [{"name": "facilityId", "in": "path", "required": True, "schema": s_("string")}], "requestBody": jbody("SiteCodeRequest"), "responses": {**jok("200", "Site code", ref("SiteCode")), **bad, **forb, "409": P, **err}}}
    kinds = ["lab_verifier", "radiologist", "responsible_doctor"]
    schemas["AuthorisedSigner"] = {"type": "object", "required": ["id", "kind", "actorId", "displayName", "addedBy", "addedAt", "active", "version"], "properties": {"id": s_("string"), "kind": s_("string", enum=kinds),
        "actorId": s_("string", description="The login subject of the person"), "displayName": s_("string"), "licenceNumber": nul("string"), "addedBy": s_("string"), "addedAt": s_("string", format="date-time"), "active": s_("boolean"),
        "revokedBy": nul("string"), "revokedAt": nul("string", format="date-time"), "revokeReason": nul("string"), "version": s_("integer", format="int64")}}
    schemas["AuthorisedSignerList"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("AuthorisedSigner"))}}
    schemas["AuthorisedSignerRequest"] = {"type": "object", "required": ["kind", "actorId", "displayName"], "properties": {"kind": s_("string", enum=kinds), "actorId": s_("string", maxLength=120), "displayName": s_("string", maxLength=200), "licenceNumber": nul("string", maxLength=80)}}
    schemas["ReasonRequest"] = {"type": "object", "required": ["reason"], "properties": {"reason": s_("string", maxLength=500)}}
    paths[base + "/authorised-signers"] = {
        "get": {"tags": tag, "operationId": "listAuthorisedSigners", "x-opes-product": prod, "description": "People the clinic authorised to release lab results (lab_verifier) or sign final imaging reports (radiologist, responsible_doctor). Empty by default.",
                "parameters": [{"name": "kind", "in": "query", "schema": s_("string", enum=kinds)}, {"name": "activeOnly", "in": "query", "schema": s_("boolean", default=True)}], "responses": {**jok("200", "OK", ref("AuthorisedSignerList")), **bad, **forb, **err}},
        "post": {"tags": tag, "operationId": "addAuthorisedSigner", "x-opes-product": prod, "description": "Admin only (role before body). Audited.", "parameters": [idp], "requestBody": jbody("AuthorisedSignerRequest"),
                 "responses": {**jok("201", "Added", ref("AuthorisedSigner")), **bad, **forb, "409": P, **err}}}
    paths[base + "/authorised-signers/{id}/revoke"] = {"post": {"tags": tag, "operationId": "revokeAuthorisedSigner", "x-opes-product": prod, "description": "Admin only (role before body). The row is kept; earlier signatures stay valid.", "parameters": [pid, ifm],
        "requestBody": jbody("ReasonRequest"), "responses": {**jok("200", "Revoked", ref("AuthorisedSigner")), **bad, **forb, **nf, **pre, "409": P, **err}}}
    schemas["LabWorkflowSetting"] = {"type": "object", "required": ["requireSeparateVerifier", "version"], "properties": {"requireSeparateVerifier": s_("boolean", description="Default true: the person who entered a result cannot release it"),
        "updatedBy": nul("string"), "updatedAt": nul("string", format="date-time"), "version": s_("integer", format="int64", description="0 = never set (the default applies)")}}
    schemas["LabWorkflowSettingRequest"] = {"type": "object", "required": ["requireSeparateVerifier"], "properties": {"requireSeparateVerifier": s_("boolean")}}
    paths[base + "/lab-workflow-settings"] = {
        "get": {"tags": tag, "operationId": "getLabWorkflowSetting", "x-opes-product": prod, "responses": {**jok("200", "OK", ref("LabWorkflowSetting")), **forb, **err}},
        "put": {"tags": tag, "operationId": "setLabWorkflowSetting", "x-opes-product": prod, "description": "Admin only (role before body). If-Match 0 creates it.", "parameters": [ifm], "requestBody": jbody("LabWorkflowSettingRequest"),
                "responses": {**jok("200", "Saved", ref("LabWorkflowSetting")), **bad, **forb, **pre, **err}}}
    num = nul("number")
    schemas["LabTestReference"] = {"type": "object", "required": ["id", "testName", "parameter", "unit", "sex", "active", "version"], "properties": {"id": s_("string"), "testName": s_("string"), "parameter": s_("string"), "unit": s_("string"),
        "method": nul("string"), "sex": s_("string", enum=["any", "female", "male"]), "ageMinYears": nul("integer"), "ageMaxYears": nul("integer"), "low": num, "high": num, "criticalLow": num, "criticalHigh": num,
        "createdBy": s_("string"), "createdAt": s_("string", format="date-time"), "active": s_("boolean"), "retiredAt": nul("string", format="date-time"), "retireReason": nul("string"), "version": s_("integer", format="int64")}}
    schemas["LabTestReferenceList"] = {"type": "object", "required": ["items", "status"], "properties": {"items": arr(ref("LabTestReference")), "status": s_("string", enum=["UNSET", "CONFIGURED"], description="UNSET while the clinic has entered no reference: nothing is assumed")}}
    schemas["LabTestReferenceRequest"] = {"type": "object", "required": ["testName", "parameter", "unit"], "properties": {"testName": s_("string", maxLength=200), "parameter": s_("string", maxLength=200), "unit": s_("string", maxLength=60), "method": nul("string"),
        "sex": s_("string", enum=["any", "female", "male"]), "ageMinYears": nul("integer", minimum=0), "ageMaxYears": nul("integer", minimum=0), "low": num, "high": num, "criticalLow": num, "criticalHigh": num}}
    paths[base + "/lab-test-references"] = {
        "get": {"tags": tag, "operationId": "listLabTestReferences", "x-opes-product": prod, "description": "Per-test reference intervals, units, methods, age/sex applicability and critical limits. Clinic data; EMPTY by default.",
                "parameters": [{"name": "testName", "in": "query", "schema": s_("string")}, {"name": "activeOnly", "in": "query", "schema": s_("boolean", default=True)}], "responses": {**jok("200", "OK", ref("LabTestReferenceList")), **forb, **err}},
        "post": {"tags": tag, "operationId": "addLabTestReference", "x-opes-product": prod, "description": "Admin only (role before body). CLINICAL-RISK: the clinic's own approved values; none is built in. A result beyond an applicable critical limit is flagged critical.", "parameters": [idp],
                 "requestBody": jbody("LabTestReferenceRequest"), "responses": {**jok("201", "Added", ref("LabTestReference")), **bad, **forb, **err}}}
    paths[base + "/lab-test-references/{id}/retire"] = {"post": {"tags": tag, "operationId": "retireLabTestReference", "x-opes-product": prod, "description": "Admin only (role before body). Values never change; the replacement is a new reference.", "parameters": [pid, ifm],
        "requestBody": jbody("ReasonRequest"), "responses": {**jok("200", "Retired", ref("LabTestReference")), **bad, **forb, **nf, **pre, "409": P, **err}}}
    # 3. lab workflow
    schemas["LabResultVersion"] = {"type": "object", "required": ["versionNo", "kind", "results", "reason", "hasCriticalResult", "signedBy", "signedAt"], "properties": {"versionNo": s_("integer"), "kind": s_("string", enum=["original", "correction", "addendum"]),
        "results": arr(ref("LabResult")), "interpretation": nul("string"), "reason": nul("string"), "hasCriticalResult": s_("boolean"), "signedBy": s_("string"), "signedAt": s_("string", format="date-time")}}
    schemas["LabResultVersionList"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("LabResultVersion"))}}
    schemas["LabCorrectionRequest"] = {"type": "object", "required": ["reason"], "properties": {"kind": s_("string", enum=["correction", "addendum"], default="correction"), "reason": s_("string", maxLength=1000),
        "results": arr(ref("LabResult")), "interpretation": nul("string", description="Required for an addendum")}}
    schemas["CriticalEscalationRequest"] = {"type": "object", "required": ["calledPersonName", "calledPersonRole", "method", "calledAt", "readBackConfirmed"], "properties": {"calledPersonName": s_("string", maxLength=200, description="Who was called"),
        "calledPersonRole": s_("string", maxLength=100), "method": s_("string", enum=["telephone", "in_person", "secure_message"]), "calledAt": s_("string", format="date-time"),
        "readBackConfirmed": s_("boolean", description="true only when the recipient read the result back"), "note": nul("string", maxLength=1000)}}
    schemas["CriticalEscalation"] = {"type": "object", "required": ["id", "resultVersionNo", "recordedBy", "calledPersonName", "calledPersonRole", "method", "calledAt", "readBackConfirmed", "recordedAt"], "properties": {"id": s_("string"),
        "resultVersionNo": s_("integer"), "recordedBy": s_("string"), "calledPersonName": s_("string"), "calledPersonRole": s_("string"), "method": s_("string"), "calledAt": s_("string", format="date-time"),
        "readBackConfirmed": s_("boolean"), "note": nul("string"), "recordedAt": s_("string", format="date-time")}}
    schemas["CriticalEscalationList"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("CriticalEscalation"))}}
    schemas["LabWorkflowState"] = {"type": "object", "required": ["releaseState", "resultVersion", "hasCriticalResult", "criticalAcknowledged", "accessionLegacy"], "properties": {
        "releaseState": s_("string", enum=["no_results", "awaiting_release", "released", "legacy_completed"]), "resultVersion": s_("integer", description="Number of signed result versions"), "hasCriticalResult": s_("boolean"),
        "criticalAcknowledged": s_("boolean", description="true only when a direct escalation record with a confirmed read-back exists; an internal event never counts"), "accessionLegacy": s_("boolean", description="true for a pre-W3 ACC-YYYY-NNN number")}}
    lb = base + "/lab-orders/{id}"
    paths[lb + "/release"] = {"post": {"tags": tag, "operationId": "releaseLabResults", "x-opes-product": prod, "description": "CLINICAL-RISK. lab_technician or clinician who is also an active authorised lab verifier; unless the clinic switched separation off, not the person who entered the results. Completes the order and writes signed result version 1. Idempotent; If-Match is the order version." + gated,
        "parameters": [pid, ifm, idp], "responses": {**jok("200", "Released", ref("LabOrder")), **bad, **forb, **nf, **pre, "409": P, **err}}}
    paths[lb + "/corrections"] = {"post": {"tags": tag, "operationId": "correctLabResults", "x-opes-product": prod, "description": "CLINICAL-RISK. A new signed version (correction = the complete corrected results, addendum = a signed comment) of a RELEASED order, with a mandatory reason; earlier versions are kept." + gated,
        "parameters": [pid, ifm, idp], "requestBody": jbody("LabCorrectionRequest"), "responses": {**jok("200", "Order showing the current values", ref("LabOrder")), **bad, **forb, **nf, **pre, "409": P, **err}}}
    paths[lb + "/versions"] = {"get": {"tags": tag, "operationId": "listLabResultVersions", "x-opes-product": prod, "description": "Every signed result version, oldest first." + gated, "parameters": [pid], "responses": {**jok("200", "OK", ref("LabResultVersionList")), **forb, **nf, **err}}}
    paths[lb + "/critical-escalations"] = {
        "get": {"tags": tag, "operationId": "listCriticalEscalations", "x-opes-product": prod, "parameters": [pid], "responses": {**jok("200", "OK", ref("CriticalEscalationList")), **forb, **nf, **err}},
        "post": {"tags": tag, "operationId": "recordCriticalEscalation", "x-opes-product": prod, "description": "CLINICAL-RISK. Records who was called, how, when and whether the read-back was confirmed. Only an order with a critical result can be escalated." + gated, "parameters": [pid, idp],
                 "requestBody": jbody("CriticalEscalationRequest"), "responses": {**jok("201", "Recorded", ref("CriticalEscalation")), **bad, **forb, **nf, "409": P, **err}}}
    paths[lb + "/workflow"] = {"get": {"tags": tag, "operationId": "getLabWorkflowState", "x-opes-product": prod, "description": "Release state, signed version count, critical result and whether a direct escalation was acknowledged." + gated, "parameters": [pid],
        "responses": {**jok("200", "OK", ref("LabWorkflowState")), **forb, **nf, **err}}}
    # existing lab/radiology contract: documented additive behaviour
    ol = paths[base + "/lab-orders"]["post"]
    ol["description"] = ol.get("description", "") + " With the tenant gate lab_release_workflow ON the accession number is ACC-{SITE}-{YYYY}-{NNNNNN} from the facility's site code (422 NOT_CONFIGURED until the code is set); numbers issued earlier stay ACC-YYYY-NNN and are marked legacy."
    ol["responses"]["422"] = P
    rr = paths[base + "/lab-orders/{id}/results"]["post"]
    rr["description"] = rr.get("description", "") + " With the tenant gate lab_release_workflow ON this is result ENTRY only (lab_technician or clinician, once): the order stays in progress until a separate verifier releases it, and a value beyond a clinic-configured critical limit is flagged critical."
    ro = paths[base + "/radiology-studies"]["post"]
    ro["description"] = ro.get("description", "") + " With the tenant gate radiology_signed_reports ON the study number is RAD-{SITE}-{YYYY}-{NNNNNN} (422 NOT_CONFIGURED until the site code is set)."
    ro["responses"]["422"] = P
    rc = paths[base + "/radiology-studies/{id}/complete"]["post"]
    rc["description"] = rc.get("description", "") + " With the tenant gate radiology_signed_reports ON this is refused (400): use final-report."
    # 4. radiology
    schemas["RadiologyFinalReportRequest"] = {"type": "object", "required": ["findings", "interpretation"], "properties": {"findings": s_("string"), "interpretation": s_("string")}}
    schemas["RadiologyProvenance"] = {"type": "object", "required": ["source", "completionTimeKnown"], "properties": {"source": s_("string", enum=["native", "legacy-import"]), "legacySource": nul("string", description="Original source of an imported study"),
        "completionTimeKnown": s_("boolean", description="false for a legacy-import completed study: its completion time is UNKNOWN (completedAt is null); the order time is never used as a stand-in"),
        "signedBy": nul("string"), "signerKind": nul("string", enum=["radiologist", "responsible_doctor"]), "signedAt": nul("string", format="date-time")}}
    rb = base + "/radiology-studies/{id}"
    paths[rb + "/final-report"] = {"post": {"tags": tag, "operationId": "signRadiologyFinalReport", "x-opes-product": prod, "description": "CLINICAL-RISK. A clinician who is also an active authorised radiologist or responsible doctor signs the final report (findings and interpretation). Idempotent; If-Match is the study version." + gated,
        "parameters": [pid, ifm, idp], "requestBody": jbody("RadiologyFinalReportRequest"), "responses": {**jok("200", "Signed", ref("RadiologyStudy")), **bad, **forb, **nf, **pre, "409": P, **err}}}
    paths[rb + "/provenance"] = {"get": {"tags": tag, "operationId": "getRadiologyProvenance", "x-opes-product": prod, "description": "Source (native or legacy-import), original legacy source and signature of a study.", "parameters": [pid],
        "responses": {**jok("200", "OK", ref("RadiologyProvenance")), **forb, **nf, **err}}}


def typed_w3_inpatient(paths, schemas):
    """W3 inpatient bed controls (D1062-D1068): signed census, atomic transfers on the same admission, reservations that always expire, structured signed discharge. Behind the tenant gate
    inpatient_bed_controls (default OFF => 403 FEATURE_NOT_ENABLED) and the flag api.inpatient_acute. No ward, bed, capacity or census value is defined here."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    P = {"$ref": "#/components/responses/Problem"}
    err, bad, forb, nf, pre = {"default": P}, {"400": P}, {"403": P}, {"404": P}, {"412": P}
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("integer", format="int64", minimum=0), "description": "Current version; 412 on mismatch"}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    tag, prod = ["inpatient_acute"], "inpatient-ward-management"
    base = "/api/v1/inpatient-acute"
    gated = " Refused with FEATURE_NOT_ENABLED (403) while the tenant gate inpatient_bed_controls is OFF (the default)."
    schemas["WardCount"] = {"type": "object", "required": ["wardId", "name", "capacity", "beds", "occupied"], "properties": {"wardId": s_("string"), "name": s_("string"), "capacity": s_("integer", description="The clinic's recorded capacity; 0 = not recorded"),
        "beds": s_("integer"), "occupied": s_("integer", description="Active admissions in the ward")}}
    schemas["Census"] = {"type": "object", "required": ["facilityId", "signed", "current", "wards", "problems"], "properties": {"facilityId": s_("string"), "signed": s_("boolean"),
        "current": s_("boolean", description="false when wards, capacities or bed labels changed since the signature"), "reference": nul("string"), "signedBy": nul("string"), "signedAt": nul("string", format="date-time"),
        "wards": arr(ref("WardCount")), "problems": arr(s_("string", description="Why the census cannot be signed yet (a ward without a recorded capacity, more beds than capacity)"))}}
    schemas["CensusSignoffRequest"] = {"type": "object", "required": ["facilityId", "reference"], "properties": {"facilityId": s_("string"), "reference": s_("string", maxLength=300, description="Free text: where the signed paper census is filed")}}
    paths[base + "/census"] = {"get": {"tags": tag, "operationId": "getCensus", "x-opes-product": prod, "description": "The facility's ward and bed census status: signed or not, current or stale." + gated,
        "parameters": [{"name": "facilityId", "in": "query", "required": True, "schema": s_("string")}], "responses": {**jok("200", "OK", ref("Census")), **forb, **err}}}
    paths[base + "/census-signoffs"] = {"post": {"tags": tag, "operationId": "signCensus", "x-opes-product": prod, "description": "Admin, clinician or triage_nurse (role before body). The server snapshots the wards, capacities and bed labels; admission is refused until a current census is signed." + gated,
        "parameters": [idp], "requestBody": jbody("CensusSignoffRequest"), "responses": {**jok("201", "Signed", ref("Census")), **bad, **forb, "409": P, **err}}}
    schemas["AdmissionPolicy"] = {"type": "object", "required": ["facilityId", "maxActivePerPatient"], "properties": {"facilityId": s_("string"), "maxActivePerPatient": s_("integer", minimum=1, description="Active admissions one patient may hold at once in the facility; default 1. Past admissions never count: historical readmission is allowed")}}
    paths[base + "/admission-policy"] = {
        "get": {"tags": tag, "operationId": "getAdmissionPolicy", "x-opes-product": prod, "description": "The facility's limit of overlapping ACTIVE admissions per patient (default 1)." + gated, "parameters": [{"name": "facilityId", "in": "query", "required": True, "schema": s_("string")}], "responses": {**jok("200", "OK", ref("AdmissionPolicy")), **forb, **err}},
        "put": {"tags": tag, "operationId": "setAdmissionPolicy", "x-opes-product": prod, "description": "Admin only (role before body)." + gated, "parameters": [{"name": "facilityId", "in": "query", "required": True, "schema": s_("string")}],
                "requestBody": jbody("AdmissionPolicyRequest"), "responses": {**jok("200", "Saved", ref("AdmissionPolicy")), **bad, **forb, **err}}}
    schemas["AdmissionPolicyRequest"] = {"type": "object", "required": ["maxActivePerPatient"], "properties": {"maxActivePerPatient": s_("integer", minimum=1, maximum=100)}}
    schemas["BedTransferRequest"] = {"type": "object", "required": ["toBedId", "reason"], "properties": {"toBedId": s_("string"), "reason": s_("string", maxLength=500)}}
    schemas["BedTransfer"] = {"type": "object", "required": ["id", "fromWardId", "fromBedId", "toWardId", "toBedId", "reason", "transferredBy", "transferredAt"], "properties": {"id": s_("string"), "fromWardId": s_("string"), "fromBedId": s_("string"),
        "toWardId": s_("string"), "toBedId": s_("string"), "reason": s_("string"), "transferredBy": s_("string"), "transferredAt": s_("string", format="date-time")}}
    schemas["BedTransferList"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("BedTransfer"))}}
    paths[base + "/admissions/{id}/transfer"] = {"post": {"tags": tag, "operationId": "transferAdmission", "x-opes-product": prod, "description": "CLINICAL-RISK. Clinician or triage_nurse. Releases the old bed (cleaning) and occupies the new one in ONE transaction on the SAME admission; the target must be available (or reserved for this patient), in the same facility, inside the ward capacity. Idempotent; If-Match is the admission version." + gated,
        "parameters": [pid, ifm, idp], "requestBody": jbody("BedTransferRequest"), "responses": {**jok("200", "Transferred admission", ref("Admission")), **bad, **forb, **nf, **pre, "409": P, "422": P, **err}}}
    paths[base + "/admissions/{id}/transfers"] = {"get": {"tags": tag, "operationId": "listAdmissionTransfers", "x-opes-product": prod, "description": "The linked transfer history of one admission." + gated, "parameters": [pid],
        "responses": {**jok("200", "OK", ref("BedTransferList")), **forb, **nf, **err}}}
    schemas["StructuredDischargeRequest"] = {"type": "object", "required": ["diagnosis", "course", "medicationReconciliation", "procedures", "condition", "followUp", "referrals", "alerts", "signed"], "properties": {
        "diagnosis": s_("string"), "course": s_("string"), "medicationReconciliation": s_("string"), "procedures": s_("string"), "condition": s_("string", description="Condition at discharge, as the clinician states it"),
        "followUp": s_("string"), "referrals": s_("string"), "alerts": s_("string"), "signed": s_("boolean", description="Must be true: the clinician signs the summary")}}
    schemas["DischargeSummary"] = {"type": "object", "required": ["admissionId", "diagnosis", "course", "medicationReconciliation", "procedures", "condition", "followUp", "referrals", "alerts", "signedBy", "signedAt"], "properties": {
        "admissionId": s_("string"), "diagnosis": s_("string"), "course": s_("string"), "medicationReconciliation": s_("string"), "procedures": s_("string"), "condition": s_("string"), "followUp": s_("string"), "referrals": s_("string"),
        "alerts": s_("string"), "signedBy": s_("string"), "signedAt": s_("string", format="date-time")}}
    paths[base + "/admissions/{id}/structured-discharge"] = {"post": {"tags": tag, "operationId": "dischargeAdmissionSigned", "x-opes-product": prod, "description": "CLINICAL-RISK. Clinician only. Every section is required (write none explicitly); the summary is signed and never edited; the bed moves to cleaning. With the gate ON the plain discharge is refused (400). Idempotent; If-Match is the admission version." + gated,
        "parameters": [pid, ifm, idp], "requestBody": jbody("StructuredDischargeRequest"), "responses": {**jok("200", "Discharged admission", ref("Admission")), **bad, **forb, **nf, **pre, "409": P, **err}}}
    paths[base + "/admissions/{id}/discharge-summary"] = {"get": {"tags": tag, "operationId": "getDischargeSummary", "x-opes-product": prod, "description": "The signed structured discharge summary." + gated, "parameters": [pid],
        "responses": {**jok("200", "OK", ref("DischargeSummary")), **forb, **nf, **err}}}
    schemas["BedReservationRequest"] = {"type": "object", "required": ["bedId", "patientId", "expiresAt"], "properties": {"bedId": s_("string"), "patientId": s_("string"), "expiresAt": s_("string", format="date-time", description="Required: every reservation expires"),
        "reason": nul("string", maxLength=500)}}
    schemas["BedReservation"] = {"type": "object", "required": ["id", "bedId", "patientId", "reservedBy", "reservedAt", "expiresAt", "status", "version"], "properties": {"id": s_("string"), "facilityId": nul("string"), "bedId": s_("string"),
        "patientId": s_("string"), "reason": nul("string"), "reservedBy": s_("string"), "reservedAt": s_("string", format="date-time"), "expiresAt": s_("string", format="date-time"),
        "status": s_("string", enum=["active", "consumed", "expired", "cancelled"]), "closedAt": nul("string", format="date-time"), "version": s_("integer", format="int64")}}
    schemas["BedReservationList"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("BedReservation"))}}
    schemas["ExpiredReservations"] = {"type": "object", "required": ["expired"], "properties": {"expired": s_("integer")}}
    paths[base + "/bed-reservations"] = {
        "get": {"tags": tag, "operationId": "listBedReservations", "x-opes-product": prod, "description": "Newest first, at most 200." + gated, "parameters": [{"name": "activeOnly", "in": "query", "schema": s_("boolean", default=True)}],
                "responses": {**jok("200", "OK", ref("BedReservationList")), **forb, **err}},
        "post": {"tags": tag, "operationId": "reserveBed", "x-opes-product": prod, "description": "Clinician or triage_nurse. An available bed becomes reserved for one patient until expiresAt; only that patient can take it. Lapsed reservations expire when the bed is touched or through the sweep; each is audited." + gated,
                 "parameters": [idp], "requestBody": jbody("BedReservationRequest"), "responses": {**jok("201", "Reserved", ref("BedReservation")), **bad, **forb, **nf, "409": P, **err}}}
    paths[base + "/bed-reservations/{id}/cancel"] = {"post": {"tags": tag, "operationId": "cancelBedReservation", "x-opes-product": prod, "description": "Clinician or triage_nurse." + gated, "parameters": [pid, ifm],
        "responses": {**jok("200", "Cancelled", ref("BedReservation")), **bad, **forb, **nf, **pre, "409": P, **err}}}
    paths[base + "/bed-reservations/expire"] = {"post": {"tags": tag, "operationId": "expireBedReservations", "x-opes-product": prod, "description": "Expires every lapsed reservation of the caller's facilities (admin, clinician, triage_nurse)." + gated,
        "responses": {**jok("200", "Count", ref("ExpiredReservations")), **forb, **err}}}
    # additive behaviour of the existing routes
    ad = paths[base + "/admissions"]["post"]
    ad["description"] = ad.get("description", "") + " With the tenant gate inpatient_bed_controls ON: clinician only; one active admission per patient (409), a signed current census (422 NOT_CONFIGURED), a recorded ward capacity that is not exceeded, and a reserved bed only for its reserved patient."
    ad["responses"]["422"] = P
    dc = paths[base + "/admissions/{id}/discharge"]["post"]
    dc["description"] = dc.get("description", "") + " With the tenant gate inpatient_bed_controls ON this is refused (400): use structured-discharge."


def typed_w3_consultation(paths, schemas):
    """W3 consultation record controls (D1069-D1074): signed immutable notes, addenda with a reason and a link to the original, the access log of every view, addition and correction,
    and the nursing routes. Behind the tenant gate consultation_record_controls (default OFF => 403 FEATURE_NOT_ENABLED) and the flag api.outpatient_clinical."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    P = {"$ref": "#/components/responses/Problem"}
    err, bad, forb, nf = {"default": P}, {"400": P}, {"403": P}, {"404": P}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    tag, prod = ["outpatient_clinical"], "clinical-records"
    base = "/api/v1/outpatient-clinical"
    gated = " Refused with FEATURE_NOT_ENABLED (403) while the tenant gate consultation_record_controls is OFF (the default)."
    schemas["EncounterAddendumRequest"] = {"type": "object", "required": ["reason", "text"], "properties": {"kind": s_("string", enum=["addendum", "correction"], default="addendum"),
        "reason": s_("string", maxLength=1000, description="Mandatory"), "text": s_("string", maxLength=20000), "correctsField": nul("string", maxLength=80, description="Only for a correction: which part of the note it corrects")}}
    schemas["EncounterAddendum"] = {"type": "object", "required": ["id", "encounterId", "seq", "kind", "reason", "text", "author", "authorRole", "createdAt"], "properties": {"id": s_("string"), "encounterId": s_("string", description="The signed note this refers to; the note itself is never changed"),
        "seq": s_("integer", description="1, 2, ... per note"), "kind": s_("string", enum=["addendum", "correction"]), "reason": s_("string"), "text": s_("string"), "correctsField": nul("string"), "author": s_("string"), "authorRole": s_("string"),
        "createdAt": s_("string", format="date-time")}}
    schemas["EncounterAddendumList"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("EncounterAddendum"))}}
    schemas["EncounterSignature"] = {"type": "object", "required": ["encounterId", "signedBy", "signerRole", "signedAt"], "properties": {"encounterId": s_("string"), "signedBy": s_("string"), "signerRole": s_("string"), "signedAt": s_("string", format="date-time")}}
    schemas["RecordAccess"] = {"type": "object", "required": ["id", "occurredAt", "actor", "actorRoles", "patientId", "recordType", "action"], "properties": {"id": s_("string"), "occurredAt": s_("string", format="date-time"), "actor": s_("string"), "actorRoles": s_("string"),
        "facilityId": nul("string"), "patientId": s_("string"), "recordType": s_("string", enum=["encounter", "encounter_list", "encounter_addendum", "fhir_bundle"]), "recordId": nul("string"), "action": s_("string", enum=["view", "add", "correct"])}}
    schemas["RecordAccessPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("RecordAccess")), "nextCursor": nul("string")}}
    paths[base + "/encounters/{id}/addenda"] = {
        "get": {"tags": tag, "operationId": "listEncounterAddenda", "x-opes-product": prod, "description": "The addenda of a signed note, oldest first. Reading them is logged." + gated, "parameters": [pid],
                "responses": {**jok("200", "OK", ref("EncounterAddendumList")), **forb, **nf, **err}},
        "post": {"tags": tag, "operationId": "addEncounterAddendum", "x-opes-product": prod, "description": "CLINICAL-RISK. Clinician only (an administrator and a nurse login cannot). Appends a timestamped, attributable addendum or correction with a mandatory reason and a link to the original; the signed note is never edited. Idempotent." + gated,
                 "parameters": [pid, idp], "requestBody": jbody("EncounterAddendumRequest"), "responses": {**jok("201", "Added", ref("EncounterAddendum")), **bad, **forb, **nf, "409": P, **err}}}
    paths[base + "/encounters/{id}/signature"] = {"get": {"tags": tag, "operationId": "getEncounterSignature", "x-opes-product": prod, "description": "Who signed the note and when (notes recorded while the gate was OFF have none: 404). Logged." + gated, "parameters": [pid],
        "responses": {**jok("200", "OK", ref("EncounterSignature")), **forb, **nf, **err}}}
    paths[base + "/record-access-log"] = {"get": {"tags": tag, "operationId": "listRecordAccessLog", "x-opes-product": prod, "description": "Who viewed, added or corrected which clinical record and when, newest first. Admin only; reading the log is not itself logged." + gated,
        "parameters": [{"name": "patientId", "in": "query", "schema": s_("string")}] + cl, "responses": {**jok("200", "Page", ref("RecordAccessPage")), **forb, **err}}}
    paths[base + "/nursing/preconsults"] = {"post": {"tags": tag, "operationId": "recordNursingTriage", "x-opes-product": prod, "description": "Triage by a nurse (triage_nurse) or a clinician: the same request, checks and effects as POST /preconsults. Idempotent." + gated,
        "parameters": [idp], "requestBody": jbody("TriageRequest"), "responses": {**jok("201", "Recorded", ref("TriageOutcome")), **bad, **forb, **nf, **err}}}
    paths[base + "/nursing/follow-ups/{id}/status"] = {"post": {"tags": tag, "operationId": "updateNursingFollowUpStatus", "x-opes-product": prod, "description": "Nursing follow-up: a nurse (triage_nurse) or a clinician updates the status; same effects as the clinician route." + gated,
        "parameters": [pid], "requestBody": jbody("FollowUpStatusRequest"), "responses": {**jok("200", "Updated", ref("FollowUp")), **bad, **forb, **nf, **err}}}
    # additive behaviour of the existing routes
    en = paths[base + "/encounters"]["post"]
    en["description"] = en.get("description", "") + " With the tenant gate consultation_record_controls ON: a doctor records the consultation (clinicianRole doctor; a nurse login or a nurse-role record is refused with 403); the note is signed by the authenticated clinician and the addition is logged. The note is immutable; corrections are addenda."
    for m, path in (("get", "/encounters"), ("get", "/encounters/{id}")):
        op = paths[base + path][m]
        op["description"] = op.get("description", "") + " With the tenant gate consultation_record_controls ON each view is logged (who, which record, when)."
    fu = paths[base + "/follow-ups/{id}/status"]["post"]
    fu["description"] = fu.get("description", "") + " With the tenant gate consultation_record_controls ON an administrator cannot change a follow-up (403); nurses use /nursing/follow-ups/{id}/status."


def typed_pay_config(paths, schemas):
    """Clinic salary configuration (D830-D839): grades/scales, per-employee pay components (versioned), pay period settings, readiness, CSV tools. Flag api.workforce (default OFF => 404). No salary, rate or grade is defined here: the clinic enters every figure."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    xaf = lambda **k: s_("integer", **{"format": "int64", "minimum": 0, "maximum": 9999999999, "description": "Whole XAF (no minor unit)", **k})
    xafn = lambda **k: {**xaf(**k), "type": ["integer", "null"]}
    pr = {"$ref": "#/components/responses/Problem"}
    comp = {"gradeCode": nul("string", description="The clinic's own grade code (upper-cased); a grade without baseSalaryXaf takes the scale amount in force on the pay period's first day"),
            "baseSalaryXaf": xafn(description="Explicit monthly base; overrides the grade's scale. Give this or gradeCode."),
            "onCallAllowanceXaf": xaf(default=0), "clinicalRiskAllowanceXaf": xaf(default=0), "transportHousingAllowanceXaf": xaf(default=0),
            "otherAllowancesXaf": xaf(default=0, description="Recorded; not part of the statutory payslip calculation (D838)"),
            "bonusXaf": xaf(default=0, description="Recorded; not part of the statutory payslip calculation (D838)"),
            "fixedDeductionsXaf": xaf(default=0, description="Recorded; not part of the statutory payslip calculation (D838)"),
            "overtimeRatePerHourXaf": xaf(default=0, description="Recorded for overtime pay; no overtime hours are computed yet (D838)")}
    schemas["PayConfigRequest"] = {"type": "object", "required": ["effectiveFrom"], "properties": {"effectiveFrom": s_("string", format="date", description="The configuration applies to pay periods whose first day is on or after this date"), **comp,
        "note": nul("string", maxLength=500), "expectedVersion": nul("integer", format="int64", minimum=0, description="Optimistic concurrency: the latest version number you saw (0 when none). 409 when it moved.")}}
    schemas["PayConfig"] = {"type": "object", "required": ["id", "employeeId", "version", "effectiveFrom", "onCallAllowanceXaf", "clinicalRiskAllowanceXaf", "transportHousingAllowanceXaf", "otherAllowancesXaf", "bonusXaf", "fixedDeductionsXaf", "overtimeRatePerHourXaf"],
        "properties": {"id": s_("string"), "employeeId": s_("string"), "version": s_("integer", description="1, 2, 3... per employee; history is insert-only"), "effectiveFrom": s_("string", format="date"), **comp,
                       "note": nul("string"), "createdAt": s_("string", format="date-time"), "createdBy": s_("string")}}
    schemas["PayConfigCurrent"] = {"type": "object", "required": ["baseFromScale"], "properties": {"config": {"oneOf": [ref("PayConfig"), {"type": "null"}], "description": "null when no configuration is in force"},
        "resolvedBaseSalaryXaf": xafn(description="The base the payslip would use: the explicit base, else the grade's scale amount; null when neither exists"), "baseFromScale": s_("boolean")}}
    schemas["EmployeePay"] = {"type": "object", "required": ["employeeId", "employeeNumber", "fullName", "asOf", "current", "history"], "properties": {"employeeId": s_("string"), "employeeNumber": s_("string"), "fullName": s_("string"), "asOf": s_("string", format="date"),
        "current": ref("PayConfigCurrent"), "history": arr(ref("PayConfig"))}}
    schemas["EmployeePayItem"] = {"type": "object", "required": ["employeeId", "employeeNumber", "fullName", "current"], "properties": {"employeeId": s_("string"), "employeeNumber": s_("string"), "fullName": s_("string"), "current": ref("PayConfigCurrent")}}
    schemas["EmployeePayList"] = {"type": "object", "required": ["asOf", "items"], "properties": {"asOf": s_("string", format="date"), "items": arr(ref("EmployeePayItem"))}}
    schemas["PayChange"] = {"type": "object", "required": ["id", "kind", "subjectKey", "proposed", "status", "proposedBy", "proposedAt"], "properties": {"id": s_("string"), "kind": s_("string", enum=["scale", "config"]),
        "subjectKey": s_("string", description="Grade code (scale) or employee id (config)"), "proposed": {"type": "object", "additionalProperties": True, "description": "The proposed values"}, "status": s_("string", enum=["draft", "approved", "rejected"]),
        "proposedBy": s_("string"), "proposedAt": s_("string", format="date-time"), "decidedBy": nul("string"), "decidedAt": nul("string", format="date-time"), "decisionNote": nul("string"), "appliedId": nul("string", description="The version created on approval")}}
    schemas["PayChangeList"] = {"type": "object", "required": ["items"], "properties": {"items": {"type": "array", "items": ref("PayChange")}}}
    schemas["PayChangeDecision"] = {"type": "object", "properties": {"note": s_("string", description="Required to reject")}}
    schemas["PayConfigUpsert"] = {"type": "object", "required": ["created"], "properties": {"change": {"oneOf": [ref("PayChange"), {"type": "null"}]}, "created": s_("boolean", description="true when a DRAFT proposal was created (202); false (200, change null) when the values equal the approved version in force or a proposal already waiting")}}
    schemas["PayScaleRequest"] = {"type": "object", "required": ["effectiveFrom", "baseSalaryXaf"], "properties": {"label": nul("string", maxLength=120), "effectiveFrom": s_("string", format="date"), "baseSalaryXaf": xaf(),
        "expectedVersion": nul("integer", format="int64", minimum=0, description="Latest version of this grade you saw (0 when new)")}}
    schemas["PayScale"] = {"type": "object", "required": ["id", "gradeCode", "effectiveFrom", "baseSalaryXaf", "version"], "properties": {"id": s_("string"), "gradeCode": s_("string"), "label": nul("string"), "effectiveFrom": s_("string", format="date"),
        "baseSalaryXaf": xaf(), "version": s_("integer"), "createdAt": s_("string", format="date-time"), "createdBy": s_("string")}}
    schemas["PayScaleList"] = {"type": "object", "required": ["asOf", "items"], "properties": {"asOf": s_("string", format="date"), "items": arr(ref("PayScale"))}}
    schemas["PayScaleUpsert"] = {"type": "object", "required": ["created"], "properties": {"change": {"oneOf": [ref("PayChange"), {"type": "null"}]}, "created": s_("boolean")}}
    schemas["PayPeriodSettingsRequest"] = {"type": "object", "properties": {"payDayOfMonth": nul("integer", minimum=1, maximum=31), "defaultPaymentMethod": nul("string", maxLength=100, description="Used when a payslip request names no payment method"),
        "expectedVersion": nul("integer", format="int64", minimum=0)}}
    schemas["PayPeriodSettings"] = {"type": "object", "required": ["periodType", "version"], "properties": {"periodType": s_("string", enum=["monthly"]), "payDayOfMonth": nul("integer"), "defaultPaymentMethod": nul("string"),
        "updatedAt": nul("string", format="date-time"), "updatedBy": nul("string"), "version": s_("integer", format="int64", description="0 until the clinic saves its settings")}}
    schemas["PayCsvRequest"] = {"type": "object", "required": ["csv"], "properties": {"csv": s_("string", description="CSV content (header row required; at most 2000 rows)"), "dryRun": nul("boolean", description="true = validate and count only: nothing is written, no audit entry")}}
    schemas["PayCsvReject"] = {"type": "object", "required": ["row", "reason"], "properties": {"row": s_("integer", description="1-based data row of the file"), "reason": s_("string")}}
    schemas["PayCsvResult"] = {"type": "object", "required": ["dryRun", "created", "unchanged", "skipped", "rejected", "rejects", "rejectsTruncated"], "properties": {"dryRun": s_("boolean"), "created": s_("integer", description="New versions"),
        "unchanged": s_("integer"), "skipped": s_("integer", description="Rows with no effective date and no amounts (not filled in yet)"), "rejected": s_("integer"), "rejects": arr(ref("PayCsvReject")), "rejectsTruncated": s_("boolean")}}
    schemas["PayGap"] = {"type": "object", "required": ["employeeId", "employeeNumber", "fullName", "reason"], "properties": {"employeeId": s_("string"), "employeeNumber": s_("string"), "fullName": s_("string"),
        "reason": s_("string", enum=["NO_PAY_CONFIGURATION", "NO_BASE_SALARY"])}}
    schemas["PayReadiness"] = {"type": "object", "required": ["ready", "asOf", "employees", "configured", "unconfigured", "gaps", "gapsTruncated", "gradesDefined", "periodSettingsConfigured"], "properties": {"ready": s_("boolean", description="true when there are active employees and every one has a pay configuration with a base salary"),
        "asOf": s_("string", format="date"), "employees": s_("integer"), "configured": s_("integer"), "unconfigured": s_("integer"), "gaps": arr(ref("PayGap")), "gapsTruncated": s_("boolean", description="true when more than 500 gaps exist"),
        "gradesDefined": s_("integer"), "periodSettingsConfigured": s_("boolean")}}
    schemas["EmployeeLoginLinkRequest"] = {"type": "object", "required": ["subjectId"], "properties": {"subjectId": s_("string", minLength=1, maxLength=120, description="The login subject (the actor id in the token)")}}
    tag, prod = ["workforce"], "hr-payroll"
    asof = {"name": "asOf", "in": "query", "required": False, "schema": s_("string", format="date"), "description": "Default: today (UTC)"}
    eid = {"name": "employeeId", "in": "path", "required": True, "schema": s_("string")}
    base = "/api/v1/workforce"
    wr = "Writes: admin and hr_payroll. The role is checked before the body is read."
    paths[base + "/pay-scales"] = {"get": {"tags": tag, "operationId": "listPayScales", "x-opes-product": prod, "description": "Admin and hr_payroll. The clinic's own grades: the scale in force on asOf per grade, or every version with history=true. Empty until the clinic defines grades.",
        "parameters": [asof, {"name": "history", "in": "query", "required": False, "schema": s_("boolean", default=False)}], "responses": {**jok("200", "Scales", ref("PayScaleList")), "400": pr, "403": pr, "default": pr}}}
    paths[base + "/pay-scales/{gradeCode}"] = {"put": {"tags": tag, "operationId": "putPayScale", "x-opes-product": prod, "description": "PROPOSES a new version of a grade (maker-checker, D1090); a different person approves it. The same values again are a no-op. " + wr + " Audited.",
        "parameters": [{"name": "gradeCode", "in": "path", "required": True, "schema": s_("string")}], "requestBody": jbody("PayScaleRequest"), "responses": {**jok("200", "Nothing to approve (same as the approved scale or a waiting proposal)", ref("PayScaleUpsert")), **jok("202", "Proposed as a draft; a different person approves it (D1090)", ref("PayScaleUpsert")), "400": pr, "403": pr, "409": pr, "default": pr}}}
    paths[base + "/pay-period-settings"] = {
        "get": {"tags": tag, "operationId": "getPayPeriodSettings", "x-opes-product": prod, "description": "Admin and hr_payroll. Version 0 and null fields until the clinic saves its settings.", "responses": {**jok("200", "Settings", ref("PayPeriodSettings")), "403": pr, "default": pr}},
        "put": {"tags": tag, "operationId": "putPayPeriodSettings", "x-opes-product": prod, "description": "Pay day and default payment method (the period is monthly). " + wr + " Audited. 409 on a stale expectedVersion.", "requestBody": jbody("PayPeriodSettingsRequest"),
                "responses": {**jok("200", "Saved", ref("PayPeriodSettings")), "400": pr, "403": pr, "409": pr, "default": pr}}}
    paths[base + "/pay-configurations"] = {"get": {"tags": tag, "operationId": "listPayConfigurations", "x-opes-product": prod, "description": "Admin and hr_payroll. Every active employee with the configuration in force on asOf (current.config is null where none).",
        "parameters": [asof], "responses": {**jok("200", "Employees", ref("EmployeePayList")), "400": pr, "403": pr, "default": pr}}}
    paths[base + "/pay-configurations/readiness"] = {"get": {"tags": tag, "operationId": "getPayConfigurationReadiness", "x-opes-product": prod, "description": "Admin and hr_payroll. Active employees with no pay configuration (or none that yields a base salary) on asOf, with counts.",
        "parameters": [asof], "responses": {**jok("200", "Readiness", ref("PayReadiness")), "400": pr, "403": pr, "default": pr}}}
    paths[base + "/pay-configurations/export"] = {"get": {"tags": tag, "operationId": "exportPayConfigurations", "x-opes-product": prod, "description": "Admin and hr_payroll. CSV, one row per active employee (header employeeNumber,fullName,effectiveFrom,gradeCode,baseSalaryXaf,onCallAllowanceXaf,clinicalRiskAllowanceXaf,transportHousingAllowanceXaf,otherAllowancesXaf,bonusXaf,fixedDeductionsXaf,overtimeRatePerHourXaf,note); blank cells where unconfigured. Audited (EXPORT_DATA).",
        "parameters": [asof], "responses": {"200": {"description": "CSV", "content": {"text/csv": {"schema": s_("string")}}}, "400": pr, "403": pr, "default": pr}}}
    paths[base + "/pay-configurations/import"] = {"post": {"tags": tag, "operationId": "importPayConfigurations", "x-opes-product": prod, "description": "Imports the export format back: employeeNumber and effectiveFrom required; gradeCode or baseSalaryXaf required; blank amount = 0; whole XAF only. dryRun=true lists per-row rejection reasons and writes nothing; apply is all or nothing (any rejected row aborts it, 400) and idempotent; every new version is audited. " + wr,
        "requestBody": jbody("PayCsvRequest"), "responses": {**jok("200", "Result", ref("PayCsvResult")), "400": pr, "403": pr, "default": pr}}}
    paths[base + "/pay-configurations/me"] = {"get": {"tags": tag, "operationId": "getMyPayConfiguration", "x-opes-product": prod, "description": "The caller's OWN pay record: the employee whose login link names the caller (any staff role). 404 when no employee is linked; never another person's record.",
        "parameters": [asof], "responses": {**jok("200", "Own record", ref("EmployeePay")), "400": pr, "403": pr, "404": pr, "default": pr}}}
    paths[base + "/pay-configurations/employees/{employeeId}"] = {
        "get": {"tags": tag, "operationId": "getEmployeePayConfiguration", "x-opes-product": prod, "description": "Admin and hr_payroll. The configuration in force on asOf and the full version history.", "parameters": [eid, asof],
                "responses": {**jok("200", "Record", ref("EmployeePay")), "400": pr, "403": pr, "404": pr, "default": pr}},
        "put": {"tags": tag, "operationId": "putEmployeePayConfiguration", "x-opes-product": prod, "description": "PROPOSES a new version effective from a date (maker-checker, D1090): nothing reaches a payslip until a DIFFERENT person approves it at /pay-changes/{id}/approve. The same values as the approved version for that date are a no-op (created=false). " + wr + " Audited. 409 on a stale expectedVersion; 400 for an unknown grade or an offboarded employee.",
                "parameters": [eid], "requestBody": jbody("PayConfigRequest"), "responses": {**jok("200", "Nothing to approve (same as the approved version or a waiting proposal)", ref("PayConfigUpsert")), **jok("202", "Proposed as a draft; a different person approves it (D1090)", ref("PayConfigUpsert")), "400": pr, "403": pr, "404": pr, "409": pr, "default": pr}}}
    pcid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    paths[base + "/pay-changes"] = {"get": {"tags": tag, "operationId": "listPayChanges", "x-opes-product": prod, "description": "Admin and hr_payroll. Proposed, approved and rejected pay-scale and pay-configuration changes, newest first.",
        "parameters": [{"name": "status", "in": "query", "schema": s_("string", enum=["draft", "approved", "rejected"])}, {"name": "limit", "in": "query", "schema": s_("integer", default=50)}], "responses": {**jok("200", "Changes", ref("PayChangeList")), "400": pr, "403": pr, "default": pr}}}
    paths[base + "/pay-changes/{id}"] = {"get": {"tags": tag, "operationId": "getPayChange", "x-opes-product": prod, "description": "Admin and hr_payroll.", "parameters": [pcid], "responses": {**jok("200", "Change", ref("PayChange")), "403": pr, "404": pr, "default": pr}}}
    paths[base + "/pay-changes/{id}/approve"] = {"post": {"tags": tag, "operationId": "approvePayChange", "x-opes-product": prod, "description": "Admin and hr_payroll, and NOT the proposer (409 SEPARATION_OF_DUTIES; the database refuses it too). Applies the proposal as a new insert-only version carrying the approval id; only then can a payslip use it. 409 when already decided. Audited.",
        "parameters": [pcid], "requestBody": {"required": False, "content": {"application/json": {"schema": ref("PayChangeDecision")}}}, "responses": {**jok("200", "Approved and applied", ref("PayChange")), "400": pr, "403": pr, "404": pr, "409": pr, "default": pr}}}
    paths[base + "/pay-changes/{id}/reject"] = {"post": {"tags": tag, "operationId": "rejectPayChange", "x-opes-product": prod, "description": "Admin and hr_payroll, not the proposer. A reason is required. Audited.",
        "parameters": [pcid], "requestBody": jbody("PayChangeDecision"), "responses": {**jok("200", "Rejected", ref("PayChange")), "400": pr, "403": pr, "404": pr, "409": pr, "default": pr}}}
    paths[base + "/pay-configurations/employees/{employeeId}/login-link"] = {"put": {"tags": tag, "operationId": "linkEmployeeLogin", "x-opes-product": prod, "description": "Names the login subject that IS this employee, so they can read their own record at /pay-configurations/me. " + wr + " Audited.",
        "parameters": [eid], "requestBody": jbody("EmployeeLoginLinkRequest"), "responses": {"204": {"description": "Linked"}, "400": pr, "403": pr, "404": pr, "default": pr}}}


def typed_hospital_operations(paths, schemas):
    """Typed hospital resources and bookings (Pass 3G-1). Flag api.hospital_operations (default OFF). inventory-items stays generic."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    page = lambda name, item: schemas.__setitem__(name, {"type": "object", "required": ["items"], "properties": {"items": arr(ref(item)), "nextCursor": nul("string")}})
    cats = ["room", "equipment", "vehicle"]
    rst = ["available", "maintenance", "out_of_service"]
    bst = ["confirmed", "pending", "cancelled"]
    schemas["HospitalResourceRequest"] = {"type": "object", "required": ["name", "category"], "properties": {"facilityId": nul("string"), "name": s_("string", minLength=1, description="Unique per facility (case-insensitive)"), "category": s_("string", enum=cats),
        "description": nul("string"), "status": s_("string", enum=rst, default="available"), "location": nul("string")}}
    schemas["HospitalResourceUpdate"] = {"type": "object", "properties": {"description": nul("string"), "status": nul("string", enum=rst), "location": nul("string")}}
    schemas["HospitalResource"] = {"type": "object", "required": ["id", "name", "category", "status", "version"], "properties": {"id": s_("string"), "facilityId": nul("string"), "name": s_("string"), "category": s_("string", enum=cats),
        "description": s_("string"), "status": s_("string", enum=rst), "location": s_("string"), "version": s_("integer", format="int64")}}
    page("HospitalResourcePage", "HospitalResource")
    schemas["ResourceBookingRequest"] = {"type": "object", "required": ["resourceId", "purpose", "startTime", "endTime"], "properties": {"resourceId": s_("string"), "purpose": s_("string", minLength=1), "patientId": nul("string"),
        "startTime": s_("string", format="date-time"), "endTime": s_("string", format="date-time", description="Must be after startTime; the slot [start, end) must be free")}}
    schemas["ResourceBooking"] = {"type": "object", "required": ["id", "resourceId", "purpose", "startTime", "endTime", "status", "version"], "properties": {"id": s_("string"), "facilityId": nul("string"), "resourceId": s_("string"), "purpose": s_("string"),
        "patientId": nul("string"), "startTime": s_("string", format="date-time"), "endTime": s_("string", format="date-time"), "bookedBy": s_("string", description="The authenticated actor"), "status": s_("string", enum=bst), "cancelReason": nul("string"),
        "version": s_("integer", format="int64")}}
    page("ResourceBookingPage", "ResourceBooking")
    schemas["BookingCancelRequest"] = {"type": "object", "required": ["reason"], "properties": {"reason": s_("string", minLength=1)}}
    err = {"default": {"$ref": "#/components/responses/Problem"}}
    bad = {"400": {"$ref": "#/components/responses/Problem"}}
    nf = {"404": {"$ref": "#/components/responses/Problem"}}
    forb = {"403": {"$ref": "#/components/responses/Problem"}, "409": {"$ref": "#/components/responses/Problem"}}
    tag, prod = ["hospital_operations"], "resource-scheduling"
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    base = "/api/v1/hospital-operations"
    # facility account profile (D591): tenant singleton, port of the TypeScript getFacilityAccount / updateFacilityAccount
    fa_cat = ["District Hospital", "Sub-Divisional Hospital (CMA)", "Integrated Health Centre (CSI)", "Mobile Outreach Van"]
    fa_onb = ["completed", "in_progress", "pending_verification"]
    gps = {"type": ["object", "null"], "required": ["lat", "lng"], "properties": {"lat": s_("number", minimum=-90, maximum=90), "lng": s_("number", minimum=-180, maximum=180)}}
    fa_props = {"facilityName": nul("string", maxLength=300), "legalEntityName": nul("string"), "minSanteCode": nul("string"), "facilityCategory": nul("string", enum=fa_cat),
                "region": nul("string"), "healthDistrict": nul("string"), "physicalAddress": nul("string"), "gpsCoordinates": gps, "directorName": nul("string"),
                "directorPhone": nul("string"), "emergencyHotline": nul("string"), "operatingHours": nul("string"), "totalBedCapacity": nul("integer", minimum=0),
                "activeAmbulances": nul("integer", minimum=0), "licenseNumber": nul("string"), "licenseValidUntil": nul("string"), "dhis2OrgUnitCode": nul("string"),
                "syncIntervalMinutes": nul("integer", minimum=0), "currency": nul("string", enum=["XAF"]), "onboardingStatus": nul("string", enum=fa_onb)}
    schemas["FacilityAccountUpdate"] = {"type": "object", "required": ["expectedVersion"], "description": "Partial update: absent or null fields keep their value (TypeScript merge).",
                                        "properties": {**fa_props, "expectedVersion": s_("integer", format="int64", minimum=0, description="0 when no profile exists yet")}}
    schemas["FacilityAccount"] = {"type": "object", "required": ["facilityName", "currency", "version", "updatedAt"],
                                  "properties": {**fa_props, "version": s_("integer", format="int64"), "updatedAt": s_("string", format="date-time")}}
    paths[base + "/facility-account"] = {
        "get": {"tags": tag, "operationId": "getFacilityAccount", "x-opes-product": prod, "description": "404 until the tenant admin saves the profile (no demo default).",
                "responses": {**jok("200", "OK", ref("FacilityAccount")), **forb, **nf, **err}},
        "put": {"tags": tag, "operationId": "updateFacilityAccount", "x-opes-product": prod, "description": "Admin only (placeholder). Audited as UPDATE_FACILITY. 409 on a stale expectedVersion.",
                "requestBody": jbody("FacilityAccountUpdate"), "responses": {**jok("200", "Updated", ref("FacilityAccount")), **bad, **forb, "409": {"$ref": "#/components/responses/Problem"}, **err}}}
    paths[base + "/resources"] = {
        "get": {"tags": tag, "operationId": "listHospitalResources", "x-opes-product": prod, "parameters": [{"name": "category", "in": "query", "schema": s_("string", enum=cats)}, {"name": "status", "in": "query", "schema": s_("string", enum=rst)}] + cl,
                "responses": {**jok("200", "Page", ref("HospitalResourcePage")), **bad, **err}},
        "post": {"tags": tag, "operationId": "createHospitalResource", "x-opes-product": prod, "description": "Admin only (placeholder).", "parameters": [idp], "requestBody": jbody("HospitalResourceRequest"),
                 "responses": {**jok("201", "Created", ref("HospitalResource")), **bad, **forb, **err}}}
    paths[base + "/resources/{id}"] = {
        "get": {"tags": tag, "operationId": "getHospitalResource", "x-opes-product": prod, "parameters": [pid], "responses": {**jok("200", "OK", ref("HospitalResource")), **nf, **err}},
        "put": {"tags": tag, "operationId": "updateHospitalResource", "x-opes-product": prod, "description": "Admin only. Existing bookings are kept; a resource that is not available accepts no new booking.", "parameters": [pid],
                "requestBody": jbody("HospitalResourceUpdate"), "responses": {**jok("200", "Updated", ref("HospitalResource")), **bad, **forb, **nf, **err}}}
    paths[base + "/bookings"] = {
        "get": {"tags": tag, "operationId": "listResourceBookings", "x-opes-product": prod, "description": "Ordered by start time. from/to select bookings overlapping the window.", "parameters": [{"name": "resourceId", "in": "query", "schema": s_("string")},
                {"name": "patientId", "in": "query", "schema": s_("string")}, {"name": "status", "in": "query", "schema": s_("string", enum=bst)}, {"name": "from", "in": "query", "schema": s_("string", format="date-time")},
                {"name": "to", "in": "query", "schema": s_("string", format="date-time")}] + cl, "responses": {**jok("200", "Page", ref("ResourceBookingPage")), **bad, **err}},
        "post": {"tags": tag, "operationId": "bookResource", "x-opes-product": prod, "description": "Admin or clinician. Confirms immediately. 409 when the slot overlaps another active booking (TypeScript double-booked freely); only an available resource can be booked.",
                 "parameters": [idp], "requestBody": jbody("ResourceBookingRequest"), "responses": {**jok("201", "Confirmed", ref("ResourceBooking")), **bad, **forb, **nf, **err}}}
    paths[base + "/bookings/{id}"] = {"get": {"tags": tag, "operationId": "getResourceBooking", "x-opes-product": prod, "parameters": [pid], "responses": {**jok("200", "OK", ref("ResourceBooking")), **nf, **err}}}
    paths[base + "/bookings/{id}/cancel"] = {"post": {"tags": tag, "operationId": "cancelResourceBooking", "x-opes-product": prod, "description": "Frees the slot. A reason is required; a booking that already ended cannot be cancelled.", "parameters": [pid],
        "requestBody": jbody("BookingCancelRequest"), "responses": {**jok("200", "Cancelled", ref("ResourceBooking")), **bad, **forb, **nf, **err}}}


def typed_payment_gateways(paths, schemas):
    """Module 53 remainders (D400-D409): mobile-money gateway configuration records, ping (fails closed, never contacts a provider) and the append-only gateway log. Flag api.revenue_cycle (default OFF => 404)."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    prov, env, scp = ["MTN MoMo", "Orange Money"], ["sandbox", "production"], ["hospital_collection", "platform_subscription"]
    refd = "A REFERENCE (name) in the secret store; a key value is never accepted or returned"
    schemas["PaymentGatewayRequest"] = {"type": "object", "required": ["provider", "environment", "apiEndpoint", "merchantCode", "callbackWebhookUrl", "scopes"], "properties": {"provider": s_("string", enum=prov), "environment": s_("string", enum=env),
        "apiEndpoint": s_("string", description="https URL"), "merchantCode": s_("string", minLength=1), "callbackWebhookUrl": s_("string", description="https URL"), "scopes": {**arr(s_("string", enum=scp)), "minItems": 1},
        "disbursementEnabled": nul("boolean"), "primaryKeyRef": nul("string", description=refd), "secondaryKeyRef": nul("string", description=refd)}}
    schemas["PaymentGatewayUpdateRequest"] = {"type": "object", "required": ["version"], "properties": {"version": s_("integer", format="int64"), "environment": nul("string", enum=env), "apiEndpoint": nul("string"), "merchantCode": nul("string"),
        "callbackWebhookUrl": nul("string"), "scopes": {**arr(s_("string", enum=scp)), "minItems": 1}, "isActive": nul("boolean", description="Activation requires a primaryKeyRef"), "disbursementEnabled": nul("boolean"),
        "primaryKeyRef": nul("string", description=refd), "secondaryKeyRef": nul("string", description=refd)}}
    schemas["PaymentGateway"] = {"type": "object", "required": ["id", "provider", "environment", "apiEndpoint", "merchantCode", "callbackWebhookUrl", "currency", "scope", "isActive", "disbursementEnabled", "version"], "properties": {"id": s_("string"),
        "provider": s_("string", enum=prov), "environment": s_("string", enum=env), "apiEndpoint": s_("string"), "merchantCode": s_("string"), "callbackWebhookUrl": s_("string"), "currency": s_("string", enum=["XAF"]), "scope": arr(s_("string", enum=scp)),
        "isActive": s_("boolean"), "disbursementEnabled": s_("boolean"), "primaryKeyRef": nul("string"), "secondaryKeyRef": nul("string"), "lastPingStatus": nul("string", enum=["healthy", "degraded", "offline"]),
        "lastPingTimestamp": nul("string", format="date-time"), "createdAt": s_("string", format="date-time"), "updatedAt": s_("string", format="date-time"), "version": s_("integer", format="int64")}}
    schemas["PaymentGatewayPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("PaymentGateway")), "nextCursor": nul("string")}}
    schemas["PaymentGatewayPing"] = {"type": "object", "required": ["status", "reason", "pingedAt", "gateway"], "properties": {"status": s_("string", enum=["healthy", "degraded", "offline"]), "reason": s_("string"), "pingedAt": s_("string", format="date-time"), "gateway": ref("PaymentGateway")}}
    schemas["GatewayLogRequest"] = {"type": "object", "required": ["provider", "scope", "endpoint", "httpStatus", "phone", "amount", "reference", "transactionStatus"], "properties": {"provider": s_("string", enum=prov), "scope": s_("string", enum=scp),
        "endpoint": s_("string", minLength=1), "httpStatus": s_("integer", minimum=100, maximum=599), "phone": s_("string", description="Stored masked (last three digits only)"), "amount": s_("integer", format="int64", minimum=0, description="Whole XAF"),
        "reference": s_("string", minLength=1), "transactionStatus": s_("string", enum=["SUCCESSFUL", "PENDING", "FAILED"]), "rawResponseSnippet": nul("string", maxLength=500, description="Truncated to 500 characters; must not contain credentials")}}
    schemas["GatewayLog"] = {"type": "object", "required": ["id", "timestamp", "provider", "scope", "endpoint", "httpStatus", "phone", "amount", "reference", "transactionStatus"], "properties": {"id": s_("string"), "timestamp": s_("string", format="date-time"),
        "provider": s_("string", enum=prov), "scope": s_("string", enum=scp), "endpoint": s_("string"), "httpStatus": s_("integer"), "phone": s_("string"), "amount": s_("integer", format="int64"), "reference": s_("string"),
        "transactionStatus": s_("string", enum=["SUCCESSFUL", "PENDING", "FAILED"]), "rawResponseSnippet": s_("string")}}
    schemas["GatewayLogPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("GatewayLog")), "nextCursor": nul("string")}}
    err = {"default": {"$ref": "#/components/responses/Problem"}}
    bad = {"400": {"$ref": "#/components/responses/Problem"}}
    nf = {"404": {"$ref": "#/components/responses/Problem"}}
    forb = {"403": {"$ref": "#/components/responses/Problem"}, "409": {"$ref": "#/components/responses/Problem"}}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    rtag, rprod, b = ["revenue_cycle"], "billing-payments", "/api/v1/revenue-cycle"
    paths[b + "/payment-gateways"] = {
        "get": {"tags": rtag, "operationId": "listPaymentGateways", "x-opes-product": rprod, "description": "Admin or saas_admin (placeholder roles). One record per provider and environment; nothing is seeded.", "parameters": cl, "responses": {**jok("200", "Page", ref("PaymentGatewayPage")), **bad, **forb, **err}},
        "post": {"tags": rtag, "operationId": "createPaymentGateway", "x-opes-product": rprod, "description": "FINANCE-RISK. Admin only. Stores configuration and secret REFERENCES only; starts inactive. No provider is contacted.", "parameters": [idp],
                 "requestBody": jbody("PaymentGatewayRequest"), "responses": {**jok("201", "Created", ref("PaymentGateway")), **bad, **forb, **err}}}
    paths[b + "/payment-gateways/{id}"] = {
        "get": {"tags": rtag, "operationId": "getPaymentGateway", "x-opes-product": rprod, "parameters": [pid], "responses": {**jok("200", "OK", ref("PaymentGateway")), **nf, **forb, **err}},
        "put": {"tags": rtag, "operationId": "updatePaymentGateway", "x-opes-product": rprod, "description": "Admin only. Partial update (optimistic version); gateways are deactivated, never deleted.", "parameters": [pid],
                "requestBody": jbody("PaymentGatewayUpdateRequest"), "responses": {**jok("200", "Updated", ref("PaymentGateway")), **bad, **forb, **nf, **err}}}
    paths[b + "/payment-gateways/{id}/ping"] = {"post": {"tags": rtag, "operationId": "pingPaymentGateway", "x-opes-product": rprod, "description": "Admin only. FAILS CLOSED: reports offline and records lastPing*; no provider is contacted (no adapter exists). The TypeScript random latency is not ported.",
        "parameters": [pid], "responses": {**jok("200", "Ping result", ref("PaymentGatewayPing")), **forb, **nf, **err}}}
    paths[b + "/gateway-logs"] = {
        "get": {"tags": rtag, "operationId": "listGatewayLogs", "x-opes-product": rprod, "description": "Admin or saas_admin. Newest first, cursor paginated (the TypeScript kept only the newest 50).", "parameters": [{"name": "provider", "in": "query", "schema": s_("string", enum=prov)}] + cl,
                "responses": {**jok("200", "Page", ref("GatewayLogPage")), **bad, **forb, **err}},
        "post": {"tags": rtag, "operationId": "recordGatewayLog", "x-opes-product": rprod, "description": "Admin or system. Append-only; the phone number is stored masked.", "parameters": [idp], "requestBody": jbody("GatewayLogRequest"),
                 "responses": {**jok("201", "Recorded", ref("GatewayLog")), **bad, **forb, **err}}}


def typed_audit_and_ai(paths, schemas):
    """Typed audit trail (governance, flag api.governance) and AI decision log / NER scrub (analytics_ai, flag api.analytics_ai); Pass 4B. Both default OFF.
    The audit trail is read-only over HTTP: it is written only by services through the AuditTrail port."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    page = lambda name, item: schemas.__setitem__(name, {"type": "object", "required": ["items"], "properties": {"items": arr(ref(item)), "nextCursor": nul("string")}})
    tenant_actions = ["LOGIN", "LOGOUT", "CREATE_PATIENT", "UPDATE_PATIENT", "DELETE_PATIENT", "GENERATE_DOCUMENT", "CREATE_ENCOUNTER", "CREATE_TRIAGE", "EXPORT_DATA", "IMPORT_DATA", "UPDATE_SYSTEM_CONFIG",
        "RESTOCK_INVENTORY", "DISPENSE_INVENTORY", "VERIFY_INSURANCE", "ENROLL_INSURANCE", "BOOK_RESOURCE", "CREATE_SHIFT", "CREATE_LAB_ORDER", "UPDATE_LAB_ORDER", "DELETE_LAB_ORDER", "CREATE_INVOICE", "RECORD_PAYMENT",
        "UPDATE_FACILITY", "CREATE_STAFF", "UPDATE_STAFF", "DELETE_STAFF", "UPDATE_TARIFF", "UPDATE_RBAC", "CREATE_TENANT", "UPDATE_TENANT", "DELETE_TENANT", "IMPERSONATE_TENANT", "ISSUE_PRISE_EN_CHARGE",
        "CREATE_PAYER_CONVENTION", "OPEN_CASHIER_SHIFT", "CLOSE_CASHIER_SHIFT", "GENERATE_PAYSLIP", "DECLARE_CNPS_DIPE", "CREATE_FORM_VERSION", "SUBMIT_VERSIONED_FORM", "UPDATE_WORKFLOW_RULE",
        "ADD_TERMINOLOGY_CONCEPT", "DISPATCH_NOTIFICATION_TEMPLATE", "CREATE_CHANGE_REQUEST"]
    platform_actions = ["FACILITY_PROVISIONED", "CONFIG_UPDATED", "ADMIN_LOGIN", "SUBSCRIPTION_CHANGE", "STATUS_TOGGLED", "CLINICAL_ACCESS", "SCHEMA_MIGRATION", "DISPENSATION_AUDIT"]
    schemas["AuditEntry"] = {"type": "object", "required": ["id", "sequence", "timestamp", "actorId", "actorRoles", "action", "details", "status", "previousHash", "entryHash"], "properties": {
        "id": s_("string", format="uuid"), "sequence": s_("integer", format="int64", description="Position in the tenant's chain, starting at 1"), "timestamp": s_("string", format="date-time"),
        "facilityId": nul("string"), "facilityName": nul("string", description="Platform entries only"), "actorId": s_("string", description="The authenticated actor; never client-supplied (legacy imports: legacy:<legacy actor>, see legacyId)"),
        "actorRoles": s_("string"), "action": s_("string", enum=tenant_actions + platform_actions, description="Tenant chain: TypeScript AuditAction; platform chain: PlatformGlobalAuditEntry.actionType"),
        "entityId": nul("string"), "details": s_("string", maxLength=1000), "status": s_("string", enum=["success", "failure"]),
        "previousHash": s_("string", description="entryHash of the previous entry (64 zeros for the first)"), "entryHash": s_("string", description="SHA-256 over previousHash and the canonical entry content"),
        "legacyId": nul("string", description="Set only on entries imported from the legacy offline export (D212): the legacy id verbatim; covered by entryHash. null = live entry"),
        "legacyActorName": nul("string", description="Legacy entries only: the legacy actor display name verbatim (actorId is then legacy:<legacy user id or actor name>)")}}
    page("AuditEntryPage", "AuditEntry")
    schemas["AuditChainVerification"] = {"type": "object", "required": ["intact", "entries"], "properties": {"intact": s_("boolean"), "entries": s_("integer", format="int64"),
        "firstBrokenSequence": nul("integer", format="int64"), "reason": nul("string")}}
    err = {"default": {"$ref": "#/components/responses/Problem"}}
    bad = {"400": {"$ref": "#/components/responses/Problem"}}
    nf = {"404": {"$ref": "#/components/responses/Problem"}}
    forb = {"403": {"$ref": "#/components/responses/Problem"}}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string", format="uuid")}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    filt = [{"name": "action", "in": "query", "schema": s_("string", enum=tenant_actions + platform_actions)}, {"name": "status", "in": "query", "schema": s_("string", enum=["success", "failure"])},
            {"name": "actorId", "in": "query", "schema": s_("string")}, {"name": "entityId", "in": "query", "schema": s_("string")}]
    tag, prod = ["governance"], "platform-governance"
    for base, who, name in (("/api/v1/governance/audit-log-entries", "admin only (placeholder)", "AuditLog"), ("/api/v1/governance/platform-audit-entries", "saas_admin only (placeholder)", "PlatformAudit")):
        paths[base] = {"get": {"tags": tag, "operationId": f"list{name}Entries", "x-opes-product": prod, "description": f"Append-only trail, newest first; {who}. Read-only: entries are written by the services, never over HTTP.",
                               "parameters": filt + cl, "responses": {**jok("200", "Page", ref("AuditEntryPage")), **bad, **forb, **err}}}
        paths[base + "/verifications"] = {"post": {"tags": tag, "operationId": f"verify{name}Chain", "x-opes-product": prod, "description": f"Read-only despite POST (no state is written, no Idempotency-Key needed): recomputes every hash link of the chain; {who}. Tenant chain needs access to every facility.",
                                                 "responses": {**jok("200", "Result", ref("AuditChainVerification")), **forb, **err}}}
        paths[base + "/{id}"] = {"get": {"tags": tag, "operationId": f"get{name}Entry", "x-opes-product": prod, "parameters": [pid], "responses": {**jok("200", "OK", ref("AuditEntry")), **forb, **nf, **err}}}

    decisions = ["ACCEPTED", "REJECTED", "EDITED"]
    schemas["NerScrubRequest"] = {"type": "object", "required": ["rawText"], "properties": {"rawText": s_("string", minLength=1), "patientNameHint": nul("string"), "facilityId": nul("string")}}
    schemas["NerScrubOutcome"] = {"type": "object", "required": ["auditId", "scrubbedInput", "suggestion", "redactionCount"], "properties": {"auditId": s_("string", format="uuid"),
        "scrubbedInput": s_("string", description="Stage-1 regex scrub of the input; the only text a model ever sees"), "suggestion": s_("string", description="Model output, re-scrubbed"), "redactionCount": s_("integer")}}
    schemas["AiDecisionRequest"] = {"type": "object", "required": ["decision"], "properties": {"decision": s_("string", enum=decisions)}}
    schemas["AiDecision"] = {"type": "object", "required": ["id", "actorId", "model", "requestHash", "redactionCount", "humanDecision", "createdAt"], "properties": {"id": s_("string", format="uuid"), "facilityId": nul("string"),
        "actorId": s_("string"), "model": s_("string", description="Configured model name (OPES_AI_MODEL)"), "requestHash": s_("string", description="SHA-256 of the scrubbed prompt; no text is stored"),
        "redactionCount": s_("integer"), "responseHash": nul("string"), "humanDecision": s_("string", enum=["PENDING_HUMAN_REVIEW"] + decisions, description="One-way: PENDING_HUMAN_REVIEW to a final decision, recorded once"),
        "decidedBy": nul("string"), "decidedAt": nul("string", format="date-time"), "createdAt": s_("string", format="date-time")}}
    page("AiDecisionPage", "AiDecision")
    tag, prod = ["analytics_ai"], "analytics-ai"
    base = "/api/v1/analytics-ai"
    paths[base + "/ner-scrub-requests"] = {"post": {"tags": tag, "operationId": "requestNerScrub", "x-opes-product": prod, "description": "Admin or clinician (placeholder). 403 when the tenant has not enabled AI. Regex scrub first, model sees scrubbed text only, "
        "output re-scrubbed, one audit row (hashes only). Fails closed when no model is configured.", "requestBody": jbody("NerScrubRequest"), "responses": {**jok("200", "Suggestion awaiting human review", ref("NerScrubOutcome")), **bad, **forb, **err}}}
    paths[base + "/ai-decisions"] = {"get": {"tags": tag, "operationId": "listAiDecisions", "x-opes-product": prod, "description": "Admin only (placeholder).", "parameters": [{"name": "humanDecision", "in": "query", "schema": s_("string", enum=["PENDING_HUMAN_REVIEW"] + decisions)}] + cl,
        "responses": {**jok("200", "Page", ref("AiDecisionPage")), **bad, **forb, **err}}}
    paths[base + "/ai-decisions/{id}"] = {
        "get": {"tags": tag, "operationId": "getAiDecision", "x-opes-product": prod, "parameters": [pid], "responses": {**jok("200", "OK", ref("AiDecision")), **forb, **nf, **err}},
        "put": {"tags": tag, "operationId": "recordAiDecision", "x-opes-product": prod, "description": "Records the human decision once; a second attempt is rejected (the database seals the row).", "parameters": [pid], "requestBody": jbody("AiDecisionRequest"),
                "responses": {"204": {"description": "Recorded"}, **bad, **forb, **nf, **err}}}

    # Module 84 AI services governance (D1620-D1629): flag api.ai_services (default OFF, 404 when OFF); insert-only logs; no model is called.
    idem = {"name": "Idempotency-Key", "in": "header", "required": True, "schema": s_("string", maxLength=120)}
    sdec = ["ACCEPT", "EDIT", "REJECT"]
    schemas["AiServicesDecisionRequest"] = {"type": "object", "required": ["suggestionRef", "decision", "signoffReference"], "properties": {"facilityId": nul("string"), "suggestionRef": s_("string", maxLength=200),
        "decision": s_("string", enum=sdec), "editedText": nul("string", maxLength=4000, description="Required for EDIT, forbidden otherwise"), "reason": nul("string", maxLength=1000, description="Required for REJECT"),
        "signoffReference": s_("string", maxLength=300)}}
    schemas["AiServicesDecision"] = {"type": "object", "required": ["id", "suggestionRef", "decision", "signoffReference", "decidedBy", "createdAt"], "properties": {"id": s_("string", format="uuid"), "facilityId": nul("string"),
        "suggestionRef": s_("string"), "decision": s_("string", enum=sdec), "editedText": nul("string"), "reason": nul("string"), "signoffReference": s_("string"), "decidedBy": s_("string"), "createdAt": s_("string", format="date-time")}}
    page("AiServicesDecisionPage", "AiServicesDecision")
    schemas["AiServicesMonitoringRequest"] = {"type": "object", "required": ["modelName", "metricName", "metricValue", "periodStart", "periodEnd"], "properties": {"facilityId": nul("string"), "modelName": s_("string", maxLength=120),
        "modelVersion": nul("string", maxLength=60), "metricName": s_("string", maxLength=80), "metricValue": s_("number"), "sampleSize": nul("integer", minimum=0), "periodStart": s_("string", format="date"),
        "periodEnd": s_("string", format="date"), "notes": nul("string", maxLength=1000)}}
    schemas["AiServicesMonitoringRecord"] = {"type": "object", "required": ["id", "modelName", "metricName", "metricValue", "periodStart", "periodEnd", "recordedBy", "createdAt"], "properties": {"id": s_("string", format="uuid"),
        "facilityId": nul("string"), "modelName": s_("string"), "modelVersion": nul("string"), "metricName": s_("string"), "metricValue": s_("number"), "sampleSize": nul("integer"), "periodStart": s_("string", format="date"),
        "periodEnd": s_("string", format="date"), "notes": nul("string"), "recordedBy": s_("string"), "createdAt": s_("string", format="date-time")}}
    page("AiServicesMonitoringPage", "AiServicesMonitoringRecord")
    lim = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    sb = base + "/ai-services"
    paths[sb + "/decisions"] = {
        "post": {"tags": tag, "operationId": "recordAiServicesDecision", "x-opes-product": prod, "description": "Admin or clinician. Flag api.ai_services (404 when OFF). Logs a human ACCEPT / EDIT / REJECT of an AI suggestion with a sign-off reference; insert-only (no update, no If-Match). Idempotency-Key required.",
                 "parameters": [idem], "requestBody": jbody("AiServicesDecisionRequest"), "responses": {**jok("201", "Recorded", ref("AiServicesDecision")), **bad, **forb, **nf, **err}},
        "get": {"tags": tag, "operationId": "listAiServicesDecisions", "x-opes-product": prod, "description": "Admin only. Newest first.", "parameters": [{"name": "suggestionRef", "in": "query", "schema": s_("string")}] + lim,
                "responses": {**jok("200", "Page", ref("AiServicesDecisionPage")), **bad, **forb, **nf, **err}}}
    paths[sb + "/decisions/{id}"] = {"get": {"tags": tag, "operationId": "getAiServicesDecision", "x-opes-product": prod, "description": "Admin only.", "parameters": [pid], "responses": {**jok("200", "OK", ref("AiServicesDecision")), **forb, **nf, **err}}}
    paths[sb + "/monitoring-records"] = {
        "post": {"tags": tag, "operationId": "recordAiServicesMonitoring", "x-opes-product": prod, "description": "Admin only. Flag api.ai_services (404 when OFF). A clinic-entered model metric; insert-only. Idempotency-Key required.",
                 "parameters": [idem], "requestBody": jbody("AiServicesMonitoringRequest"), "responses": {**jok("201", "Recorded", ref("AiServicesMonitoringRecord")), **bad, **forb, **nf, **err}},
        "get": {"tags": tag, "operationId": "listAiServicesMonitoring", "x-opes-product": prod, "description": "Admin only. Newest first.", "parameters": lim, "responses": {**jok("200", "Page", ref("AiServicesMonitoringPage")), **bad, **forb, **nf, **err}}}


def typed_migrations(paths, schemas):
    """Legacy-export importers (Pass 4C): outpatient_clinical, orders_medication (stock), revenue_cycle. Admin only, flag api.<module>, one shared reconciliation report."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items, **k: {"type": "array", "items": items, **k}
    err = {"default": {"$ref": "#/components/responses/Problem"}}
    schemas["ReconciliationEntityReport"] = {"type": "object", "required": ["entity", "source", "imported", "skippedExisting", "rejected", "sourceChecksum", "targetChecksum", "checksumMatch"], "properties": {
        "entity": s_("string"), "source": s_("integer"), "imported": s_("integer"), "skippedExisting": s_("integer"), "rejected": s_("integer", description="source = imported + skippedExisting + rejected: nothing is silently dropped"),
        "rejections": arr({"type": "object", "properties": {"id": nul("string"), "reason": s_("string")}}, description="First 200, each with the reason"),
        "sourceChecksum": s_("string", description="Order-independent SHA-256 over the canonical source records"), "targetChecksum": s_("string", description="Same checksum recomputed from the database (a dry run reconciles the parsed records with themselves)"),
        "checksumMatch": s_("boolean")}}
    schemas["ReconciliationReport"] = {"type": "object", "required": ["runId", "module", "dryRun", "facilityId", "entities", "reconciled"], "properties": {
        "runId": s_("string"), "module": s_("string"), "dryRun": s_("boolean"), "facilityId": nul("string", description="Null for tenant-wide imports (governance)"), "entities": arr(ref("ReconciliationEntityReport")),
        "reconciled": s_("boolean", description="True when every entity's counts add up and source and target checksums match"),
        "warnings": arr(s_("string"), description="Cross-record findings that are not a per-record rejection, e.g. an invoice whose payments do not add up to the legacy balance; nothing is adjusted")}}
    def req(name, keys, desc):
        schemas[name] = {"type": "object", "required": ["facilityId", "data"], "properties": {
            "facilityId": s_("string", description="Facility the exported browser data belongs to"), "dryRun": s_("boolean", default=False, description="Validate and report only; writes nothing. Counts equal those of the real run"),
            "data": {"type": "object", "description": desc, "additionalProperties": True, "properties": {k: arr({"type": "object"}, maxItems=10000) for k in keys}}}}
    req("OutpatientMigrationRequest", ["preconsults", "vitals", "encounters", "followups"], "The legacy offline state (exportJson()); only preconsults, vitals, encounters and followups are read, other keys are ignored")
    req("StockMigrationRequest", ["inventory"], "The legacy offline state; only inventory is read")
    schemas["StockMigrationRequest"]["properties"]["countId"] = {"type": ["string", "null"], "description": "W2: the signed lot-level count record. A real run without it is refused (409); a lot is imported only when the count has the same item, batch, expiry and quantity"}
    req("BillingMigrationRequest", ["invoices", "payments"], "The legacy offline state; only invoices and payments are read. Money must be whole XAF")
    forbid = {"$ref": "#/components/responses/Problem"}
    def route(path, op, tag, prod, reqname, desc):
        paths[path] = {"post": {"tags": [tag], "operationId": op, "x-opes-product": prod, "description": desc, "requestBody": {"required": True, "content": {"application/json": {"schema": ref(reqname)}}},
                                "responses": {"200": {"description": "Reconciliation report", "content": {"application/json": {"schema": ref("ReconciliationReport")}}}, "403": forbid, **err}}}
    route("/api/v1/outpatient-clinical/migrations", "runOutpatientMigration", "outpatient_clinical", "clinical-records", "OutpatientMigrationRequest",
          "Admin only. Idempotent (existing ids skipped, never overwritten). CLINICAL-RISK: historical triage acuity is the stored legacy value, not re-scored; imported encounters raise NO stock event; patients resolve through patient_access only.")
    route("/api/v1/orders-medication/migrations", "runStockMigration", "orders_medication", "e-prescribing-pharmacy", "StockMigrationRequest",
          "Admin only. W2: a real run needs countId of a signed count record (409 otherwise); a dry run writes nothing. Each lot's legacy quantity becomes one opening RECEIPT ledger entry so on_hand stays the projection of the ledger. A re-run never resets a balance.")
    route("/api/v1/revenue-cycle/migrations", "runBillingMigration", "revenue_cycle", "billing-payments", "BillingMigrationRequest",
          "Admin only. Money is whole XAF: a fraction is rejected, never rounded. Totals are checked, not recomputed. Numbering counters are raised past the imported numbers.")


def typed_w1_rx(paths, schemas):
    """W1 prescription order lifecycle (D1014-D1024; owner answer Q-C7): ordered -> pharmacist_verified -> partially_dispensed | dispensed, or cancelled; rejected returns to the prescriber.
    Flag api.orders_medication (default OFF => 404). Only a licensed prescriber (clinician) orders, amends and cancels; only a pharmacist verifies, rejects, dispenses and takes returns."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    P = {"$ref": "#/components/responses/Problem"}
    err, bad, forb, nf, pre, conf = {"default": P}, {"400": P}, {"403": P}, {"404": P}, {"412": P}, {"409": P}
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("integer", format="int64", minimum=1), "description": "Current version of the order (optimistic concurrency; 412 on mismatch)"}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    state = s_("string", enum=["ordered", "pharmacist_verified", "partially_dispensed", "dispensed", "cancelled", "rejected"])
    schemas["PrescriptionOrderLineRequest"] = {"type": "object", "required": ["medicationId", "medicationName", "quantity"], "properties": {
        "medicationId": s_("string", description="The stock item (lot) id, the drug identifier"), "medicationName": s_("string", minLength=1), "dosage": nul("string"), "frequency": nul("string"),
        "durationDays": nul("integer", minimum=0), "quantity": s_("integer", minimum=1, description="Quantity to supply; dispensing may be partial"), "instructions": nul("string")}}
    schemas["PrescriptionOrderRequest"] = {"type": "object", "required": ["encounterId", "lines", "prescriberLicenceNumber", "signatureRef"], "properties": {
        "encounterId": s_("string", description="The consultation (encounter) the prescription belongs to; the patient and facility come from it"), "lines": {"type": "array", "minItems": 1, "maxItems": 50, "items": ref("PrescriptionOrderLineRequest")},
        "prescriberLicenceNumber": s_("string", maxLength=80), "signatureRef": s_("string", maxLength=300, description="Reference of the prescriber's signature record")}}
    schemas["PrescriptionOrderAmendRequest"] = {"type": "object", "required": ["lines", "prescriberLicenceNumber", "signatureRef"], "properties": {
        "lines": {"type": "array", "minItems": 1, "maxItems": 50, "items": ref("PrescriptionOrderLineRequest")}, "prescriberLicenceNumber": s_("string", maxLength=80), "signatureRef": s_("string", maxLength=300)}}
    schemas["PrescriptionOrderReasonRequest"] = {"type": "object", "required": ["reason"], "properties": {"reason": s_("string", minLength=1, maxLength=500)}}
    schemas["PrescriptionOrderLine"] = {"type": "object", "required": ["lineNo", "medicationId", "medicationName", "quantityOrdered", "quantityDispensed", "quantityReturned"], "properties": {
        "lineNo": s_("integer"), "medicationId": s_("string"), "medicationName": s_("string"), "dosage": s_("string"), "frequency": s_("string"), "durationDays": s_("integer"), "quantityOrdered": s_("integer"),
        "quantityDispensed": s_("integer", description="Projection of the dispensing records: what was actually supplied"), "quantityReturned": s_("integer"), "instructions": s_("string")}}
    schemas["PrescriptionOrder"] = {"type": "object", "required": ["id", "facilityId", "patientId", "encounterId", "state", "origin", "createdAt", "updatedAt", "version", "lines"], "properties": {
        "id": s_("string"), "facilityId": s_("string"), "patientId": s_("string"), "encounterId": s_("string"), "state": state, "origin": s_("string", enum=["native", "legacy_prescriptions", "legacy_medication_orders"]),
        "prescriberId": nul("string"), "prescriberLicenceNumber": nul("string"), "signatureRef": nul("string"), "verifiedBy": nul("string"), "verifiedAt": nul("string", format="date-time"), "rejectReason": nul("string"),
        "cancelReason": nul("string"), "legacyRef": nul("string", description="Provenance: id of the old record an imported order was mapped from"), "createdAt": s_("string", format="date-time"),
        "updatedAt": s_("string", format="date-time"), "version": s_("integer", format="int64"), "lines": arr(ref("PrescriptionOrderLine"))}}
    schemas["PrescriptionOrderPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("PrescriptionOrder")), "nextCursor": nul("string")}}
    schemas["PrescriptionDispensing"] = {"type": "object", "required": ["id", "orderId", "lineNo", "kind", "quantity", "requested", "actor", "occurredAt"], "properties": {
        "id": s_("string"), "orderId": s_("string"), "lineNo": s_("integer"), "kind": s_("string", enum=["dispense", "return"]), "quantity": s_("integer", description="The quantity ACTUALLY supplied (or returned)"),
        "requested": s_("integer", description="What the pharmacist asked for; larger than quantity when stock ran short"), "lotId": nul("string"), "billingRef": nul("string", description="Source key of the invoice line; unique (double-billing guard)"),
        "reason": nul("string"), "actor": s_("string"), "occurredAt": s_("string", format="date-time")}}
    schemas["PrescriptionDispensingPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("PrescriptionDispensing")), "nextCursor": nul("string")}}
    schemas["PrescriptionDispenseRequest"] = {"type": "object", "required": ["items"], "properties": {"items": {"type": "array", "minItems": 1, "maxItems": 50, "items": {"type": "object", "required": ["lineNo", "quantity"],
        "properties": {"lineNo": s_("integer", minimum=0), "quantity": s_("integer", minimum=1, description="At most what is left on the line")}}}}}
    schemas["PrescriptionReturnRequest"] = {"type": "object", "required": ["items"], "properties": {"items": {"type": "array", "minItems": 1, "maxItems": 50, "items": {"type": "object", "required": ["lineNo", "quantity", "reason"],
        "properties": {"lineNo": s_("integer", minimum=0), "quantity": s_("integer", minimum=1), "reason": s_("string", minLength=1, maxLength=500)}}}}}
    schemas["PrescriptionDispenseOutcome"] = {"type": "object", "required": ["order", "dispensings", "missing", "unpriced", "replay"], "properties": {"order": ref("PrescriptionOrder"), "dispensings": arr(ref("PrescriptionDispensing")),
        "missing": s_("integer", description="Quantity asked for but not supplied because stock ran short (an open shortfall exists)"), "unpriced": s_("boolean", description="true when the clinic has no tariff for a billed line (flagged for the cashier)"),
        "replay": s_("boolean", description="true when the same Idempotency-Key was already applied: nothing was supplied or billed again")}}
    tag, prod = ["orders_medication"], "platform"
    base = "/api/v1/orders-medication/prescription-orders"
    paths[base] = {
        "get": {"tags": tag, "operationId": "listPrescriptionOrders", "x-opes-product": prod, "description": "Facility-scoped, newest first. Admin, clinician, pharmacist or saas_admin.",
                "parameters": [{"name": "patientId", "in": "query", "schema": s_("string")}, {"name": "encounterId", "in": "query", "schema": s_("string")}, {"name": "state", "in": "query", "schema": state}] + cl,
                "responses": {**jok("200", "Page", ref("PrescriptionOrderPage")), **bad, **forb, **err}},
        "post": {"tags": tag, "operationId": "createPrescriptionOrder", "x-opes-product": prod,
                 "description": "CLINICAL-RISK. Only a licensed prescriber (clinician). Linked to the consultation; the licence number and signature reference are stored. Nothing is deducted from stock. No dose, allergy or interaction check runs (PrescribingGuard is NOT_CONFIGURED). Controlled-drug rules are a placeholder only. Idempotent; a replay re-checks the facility.",
                 "parameters": [idp], "requestBody": jbody("PrescriptionOrderRequest"), "responses": {**jok("201", "Ordered", ref("PrescriptionOrder")), **bad, **forb, **nf, "409": P, **err}}}
    paths[base + "/{id}"] = {
        "get": {"tags": tag, "operationId": "getPrescriptionOrder", "x-opes-product": prod, "description": "Admin, clinician, pharmacist or saas_admin.", "parameters": [pid], "responses": {**jok("200", "OK", ref("PrescriptionOrder")), **forb, **nf, **err}},
        "put": {"tags": tag, "operationId": "amendPrescriptionOrder", "x-opes-product": prod, "description": "Only the licensed prescriber, only while the order is ordered or returned (rejected); the earlier version of the lines is kept. Goes back to ordered.",
                "parameters": [pid, ifm], "requestBody": jbody("PrescriptionOrderAmendRequest"), "responses": {**jok("200", "Amended", ref("PrescriptionOrder")), **bad, **forb, **nf, **conf, **pre, **err}}}
    paths[base + "/{id}/verification"] = {"post": {"tags": tag, "operationId": "verifyPrescriptionOrder", "x-opes-product": prod, "description": "Only a pharmacist. ordered -> pharmacist_verified. Dispensing through the prescription workflow requires this state.",
        "parameters": [pid, ifm], "responses": {**jok("200", "Verified", ref("PrescriptionOrder")), **forb, **nf, **conf, **pre, **err}}}
    paths[base + "/{id}/rejection"] = {"post": {"tags": tag, "operationId": "rejectPrescriptionOrder", "x-opes-product": prod, "description": "Only a pharmacist, with a reason. ordered -> rejected: the order returns to the prescriber.",
        "parameters": [pid, ifm], "requestBody": jbody("PrescriptionOrderReasonRequest"), "responses": {**jok("200", "Rejected", ref("PrescriptionOrder")), **bad, **forb, **nf, **conf, **pre, **err}}}
    paths[base + "/{id}/cancellation"] = {"post": {"tags": tag, "operationId": "cancelPrescriptionOrder", "x-opes-product": prod, "description": "Only the licensed prescriber, with a reason, and only before anything was supplied.",
        "parameters": [pid, ifm], "requestBody": jbody("PrescriptionOrderReasonRequest"), "responses": {**jok("200", "Cancelled", ref("PrescriptionOrder")), **bad, **forb, **nf, **conf, **pre, **err}}}
    paths[base + "/{id}/dispensings"] = {
        "get": {"tags": tag, "operationId": "listPrescriptionDispensings", "x-opes-product": prod, "description": "Dispensing and return records of one order, oldest first. Admin, clinician, pharmacist or saas_admin.", "parameters": [pid] + cl,
                "responses": {**jok("200", "Page", ref("PrescriptionDispensingPage")), **forb, **nf, **err}},
        "post": {"tags": tag, "operationId": "dispensePrescriptionOrder", "x-opes-product": prod,
                 "description": "CLINICAL-RISK. Only a pharmacist, only for a pharmacist-verified or partially dispensed order. Partial dispensing is supported: each item deducts ONLY the quantity actually supplied (never below zero; a shortfall is recorded) and posts ONE invoice line for exactly that quantity, keyed by the dispensing (cannot be billed twice). Idempotent; a replay re-checks the facility and supplies nothing again.",
                 "parameters": [pid, ifm, idp], "requestBody": jbody("PrescriptionDispenseRequest"), "responses": {**jok("200", "Dispensed", ref("PrescriptionDispenseOutcome")), **bad, **forb, **nf, **conf, **pre, **err}}}
    paths[base + "/{id}/returns"] = {"post": {"tags": tag, "operationId": "returnPrescriptionDispensing", "x-opes-product": prod,
        "description": "Only a pharmacist, with a reason per item. The ONLY way dispensed stock is reversed: an append-only return movement on the stock ledger plus a return record, audited. Billing is not reversed here.",
        "parameters": [pid, ifm, idp], "requestBody": jbody("PrescriptionReturnRequest"), "responses": {**jok("200", "Returned", ref("PrescriptionDispenseOutcome")), **bad, **forb, **nf, **conf, **pre, **err}}}
    schemas["PrescriptionMigrationRequest"] = {"type": "object", "properties": {"dryRun": s_("boolean", default=False, description="Validate and report only; writes nothing")}}
    paths["/api/v1/orders-medication/migrations/prescription-orders"] = {"post": {"tags": tag, "operationId": "runPrescriptionOrderMigration", "x-opes-product": "e-prescribing-pharmacy",
        "description": "Admin only. Maps the two old generic prescription tables (prescriptions, medication_orders) into order records with provenance (origin, legacy id). An unmappable record is rejected with the reason, never guessed. Imported orders are closed history: they cannot be dispensed or returned and move no stock. Idempotent.",
        "requestBody": {"required": False, "content": {"application/json": {"schema": ref("PrescriptionMigrationRequest")}}}, "responses": {**jok("200", "Reconciliation report", ref("ReconciliationReport")), **forb, **err}}}
    # the existing worklist dispense now runs through a verified order and is narrowed to the pharmacist
    wd = paths["/api/v1/hospital-operations/worklist-items/{id}/dispense"]["post"]
    wd["description"] += " W1 (D1018): dispensing goes through a PHARMACIST-VERIFIED prescription order of the same consultation (400 when there is none) and is narrowed to the pharmacist; the stock, dispensing record and invoice line are tied to that order."


def typed_g1_ordering(paths, schemas):
    """G1 modules 8, 9, 10 (D1330-D1344): order-set catalogue, verbal orders, ordering settings, medication reconciliation, refill worklist, CDS rule catalogue. Flag api.orders_medication (default OFF => 404).
    Catalogues start empty and settings UNSET; nothing clinical is defined by the platform."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    P = {"$ref": "#/components/responses/Problem"}
    err, bad, forb, nf, pre, conf, unp = {"default": P}, {"400": P}, {"403": P}, {"404": P}, {"412": P}, {"409": P}, {"422": P}
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("integer", format="int64", minimum=0), "description": "Current version of the record (optimistic concurrency; 412 on mismatch)"}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    q = lambda n, **k: {"name": n, "in": "query", "schema": s_("string", **k)}
    tag, prod = ["orders_medication"], "platform"
    root = "/api/v1/orders-medication"
    dt = lambda: s_("string", format="date-time")
    page = lambda name, item: schemas.__setitem__(name, {"type": "object", "required": ["items"], "properties": {"items": arr(ref(item)), "nextCursor": nul("string")}})
    # ---- order sets ----
    schemas["OrderSetItem"] = {"type": "object", "required": ["kind", "reference", "label"], "properties": {"kind": s_("string", enum=["medication", "lab", "imaging", "procedure", "consult", "other"]),
        "reference": s_("string", maxLength=200), "label": s_("string", maxLength=200), "note": nul("string", maxLength=500)}}
    schemas["OrderSetRequest"] = {"type": "object", "required": ["facilityId", "name"], "properties": {"facilityId": s_("string"), "name": s_("string", minLength=1, maxLength=200), "description": nul("string", maxLength=1000),
        "items": {"type": "array", "maxItems": 100, "items": ref("OrderSetItem")}}}
    schemas["OrderSet"] = {"type": "object", "required": ["id", "facilityId", "name", "status", "items", "contentRev", "version"], "properties": {"id": s_("string"), "facilityId": s_("string"), "name": s_("string"), "description": s_("string"),
        "status": s_("string", enum=["draft", "active", "retired"]), "items": arr(ref("OrderSetItem")), "contentRev": s_("integer"), "createdBy": s_("string"), "updatedBy": s_("string"), "createdAt": dt(), "updatedAt": dt(), "version": s_("integer", format="int64")}}
    page("OrderSetPage", "OrderSet")
    paths[root + "/order-sets"] = {
        "get": {"tags": tag, "operationId": "listOrderSets", "x-opes-product": prod, "description": "Clinic-authored order sets (empty until the clinic writes one). Admin, clinician or saas_admin.", "parameters": [q("status", enum=["draft", "active", "retired"])] + cl,
                "responses": {**jok("200", "Page", ref("OrderSetPage")), **bad, **forb, **err}},
        "post": {"tags": tag, "operationId": "createOrderSet", "x-opes-product": prod, "description": "Admin only. Created as draft. The platform ships no order-set content. Idempotent.", "parameters": [idp],
                 "requestBody": jbody("OrderSetRequest"), "responses": {**jok("201", "Created", ref("OrderSet")), **bad, **forb, **conf, **err}}}
    paths[root + "/order-sets/{id}"] = {
        "get": {"tags": tag, "operationId": "getOrderSet", "x-opes-product": prod, "description": "Admin, clinician or saas_admin.", "parameters": [pid], "responses": {**jok("200", "OK", ref("OrderSet")), **forb, **nf, **err}},
        "put": {"tags": tag, "operationId": "updateOrderSet", "x-opes-product": prod, "description": "Admin only. Keeps the earlier content as a revision; the set returns to draft.", "parameters": [pid, ifm],
                "requestBody": jbody("OrderSetRequest"), "responses": {**jok("200", "Updated", ref("OrderSet")), **bad, **forb, **nf, **conf, **pre, **err}}}
    for act, op, d in (("activation", "activateOrderSet", "draft -> active; an empty set is refused (422)."), ("retirement", "retireOrderSet", "Retires the set.")):
        paths[root + "/order-sets/{id}/" + act] = {"post": {"tags": tag, "operationId": op, "x-opes-product": prod, "description": "Admin only. " + d, "parameters": [pid, ifm],
            "responses": {**jok("200", "OK", ref("OrderSet")), **forb, **nf, **conf, **pre, **unp, **err}}}
    # ---- verbal orders ----
    vstate = s_("string", enum=["recorded", "cosigned", "rejected"])
    schemas["VerbalOrderRequest"] = {"type": "object", "required": ["facilityId", "patientId", "channel", "orderText", "prescriberId", "readBack"], "properties": {"facilityId": s_("string"), "patientId": s_("string"),
        "encounterId": nul("string"), "channel": s_("string", enum=["verbal", "telephone"]), "orderText": s_("string", minLength=1, maxLength=2000), "prescriberId": s_("string", description="The prescriber who gave the order; must differ from the recorder"),
        "readBack": s_("boolean", description="Must be true: the order was read back to the prescriber")}}
    schemas["VerbalOrder"] = {"type": "object", "required": ["id", "facilityId", "patientId", "channel", "orderText", "prescriberId", "recordedBy", "readBack", "state", "version"], "properties": {"id": s_("string"), "facilityId": s_("string"),
        "patientId": s_("string"), "encounterId": nul("string"), "channel": s_("string"), "orderText": s_("string"), "prescriberId": s_("string"), "recordedBy": s_("string"), "readBack": s_("boolean"), "state": vstate,
        "decidedBy": nul("string"), "decidedAt": nul("string", format="date-time"), "rejectReason": nul("string"), "overdue": nul("boolean", description="null while the clinic has not set verbal_order_cosign_hours (UNSET)"),
        "createdAt": dt(), "updatedAt": dt(), "version": s_("integer", format="int64")}}
    page("VerbalOrderPage", "VerbalOrder")
    schemas["OrderingReasonRequest"] = {"type": "object", "required": ["reason"], "properties": {"reason": s_("string", minLength=1, maxLength=500)}}
    paths[root + "/verbal-orders"] = {
        "get": {"tags": tag, "operationId": "listVerbalOrders", "x-opes-product": prod, "description": "Admin, clinician or saas_admin.", "parameters": [q("patientId"), q("state", enum=["recorded", "cosigned", "rejected"])] + cl,
                "responses": {**jok("200", "Page", ref("VerbalOrderPage")), **bad, **forb, **err}},
        "post": {"tags": tag, "operationId": "recordVerbalOrder", "x-opes-product": prod, "description": "CLINICAL-RISK. Clinician only. Needs readBack = true and a prescriber other than the recorder. Idempotent.", "parameters": [idp],
                 "requestBody": jbody("VerbalOrderRequest"), "responses": {**jok("201", "Recorded", ref("VerbalOrder")), **bad, **forb, **conf, **err}}}
    paths[root + "/verbal-orders/{id}"] = {"get": {"tags": tag, "operationId": "getVerbalOrder", "x-opes-product": prod, "description": "Admin, clinician or saas_admin.", "parameters": [pid],
        "responses": {**jok("200", "OK", ref("VerbalOrder")), **forb, **nf, **err}}}
    paths[root + "/verbal-orders/{id}/cosignature"] = {"post": {"tags": tag, "operationId": "cosignVerbalOrder", "x-opes-product": prod, "description": "Clinician only, and only the prescriber named on the order (never the recorder).",
        "parameters": [pid, ifm], "responses": {**jok("200", "Co-signed", ref("VerbalOrder")), **forb, **nf, **conf, **pre, **err}}}
    paths[root + "/verbal-orders/{id}/rejection"] = {"post": {"tags": tag, "operationId": "rejectVerbalOrder", "x-opes-product": prod, "description": "Clinician only, only the named prescriber, with a reason.",
        "parameters": [pid, ifm], "requestBody": jbody("OrderingReasonRequest"), "responses": {**jok("200", "Rejected", ref("VerbalOrder")), **bad, **forb, **nf, **conf, **pre, **err}}}
    # ---- settings ----
    skey = s_("string", enum=["verbal_order_cosign_hours", "refill_request_expiry_days"])
    schemas["OrderingSetting"] = {"type": "object", "required": ["key", "value", "version"], "properties": {"key": skey, "value": s_("integer"), "setBy": s_("string"), "updatedAt": dt(), "version": s_("integer", format="int64")}}
    schemas["OrderingSettingList"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("OrderingSetting"))}}
    schemas["OrderingSettingRequest"] = {"type": "object", "required": ["value"], "properties": {"value": s_("integer", minimum=1, maximum=100000)}}
    paths[root + "/ordering-settings"] = {"get": {"tags": tag, "operationId": "listOrderingSettings", "x-opes-product": prod, "description": "Only the settings the clinic has set; a setting with no row is UNSET.",
        "responses": {**jok("200", "Settings", ref("OrderingSettingList")), **forb, **err}}}
    paths[root + "/ordering-settings/{key}"] = {"put": {"tags": tag, "operationId": "putOrderingSetting", "x-opes-product": prod, "description": "Admin only. If-Match is the current version, 0 while UNSET. Versioned and audited.",
        "parameters": [{"name": "key", "in": "path", "required": True, "schema": skey}, ifm], "requestBody": jbody("OrderingSettingRequest"), "responses": {**jok("200", "Set", ref("OrderingSetting")), **bad, **forb, **pre, **err}}}
    # ---- reconciliation ----
    schemas["ReconciliationLineInput"] = {"type": "object", "required": ["medicationName", "source"], "properties": {"medicationName": s_("string", minLength=1, maxLength=200), "dose": nul("string"), "frequency": nul("string"),
        "source": s_("string", enum=["patient_reported", "prescription", "pharmacy_record", "other"]), "decision": s_("string", enum=["unreviewed", "continue", "stop", "change"], default="unreviewed"), "note": nul("string", maxLength=500)}}
    schemas["MedicationReconciliationRequest"] = {"type": "object", "required": ["facilityId", "patientId", "context"], "properties": {"facilityId": s_("string"), "patientId": s_("string"), "encounterId": nul("string"),
        "context": s_("string", enum=["outpatient", "admission", "transfer", "discharge"]), "lines": {"type": "array", "maxItems": 100, "items": ref("ReconciliationLineInput")}}}
    schemas["MedicationReconciliationLines"] = {"type": "object", "required": ["lines"], "properties": {"lines": {"type": "array", "maxItems": 100, "items": ref("ReconciliationLineInput")}}}
    schemas["MedicationReconciliation"] = {"type": "object", "required": ["id", "facilityId", "patientId", "context", "state", "lines", "version"], "properties": {"id": s_("string"), "facilityId": s_("string"), "patientId": s_("string"),
        "encounterId": nul("string"), "context": s_("string"), "state": s_("string", enum=["draft", "completed"]), "lines": arr(ref("ReconciliationLineInput")), "completedBy": nul("string"), "completedAt": nul("string", format="date-time"),
        "createdBy": s_("string"), "createdAt": dt(), "updatedAt": dt(), "version": s_("integer", format="int64")}}
    page("MedicationReconciliationPage", "MedicationReconciliation")
    paths[root + "/medication-reconciliations"] = {
        "get": {"tags": tag, "operationId": "listMedicationReconciliations", "x-opes-product": prod, "description": "Admin, clinician, pharmacist or saas_admin.", "parameters": [q("patientId"), q("state", enum=["draft", "completed"])] + cl,
                "responses": {**jok("200", "Page", ref("MedicationReconciliationPage")), **bad, **forb, **err}},
        "post": {"tags": tag, "operationId": "createMedicationReconciliation", "x-opes-product": prod, "description": "Clinician only. The clinician decides every line; the platform suggests nothing. Idempotent.", "parameters": [idp],
                 "requestBody": jbody("MedicationReconciliationRequest"), "responses": {**jok("201", "Created", ref("MedicationReconciliation")), **bad, **forb, **conf, **err}}}
    paths[root + "/medication-reconciliations/{id}"] = {
        "get": {"tags": tag, "operationId": "getMedicationReconciliation", "x-opes-product": prod, "description": "Admin, clinician, pharmacist or saas_admin.", "parameters": [pid], "responses": {**jok("200", "OK", ref("MedicationReconciliation")), **forb, **nf, **err}},
        "put": {"tags": tag, "operationId": "updateMedicationReconciliation", "x-opes-product": prod, "description": "Clinician only, draft only; replaces the lines.", "parameters": [pid, ifm],
                "requestBody": jbody("MedicationReconciliationLines"), "responses": {**jok("200", "Updated", ref("MedicationReconciliation")), **bad, **forb, **nf, **conf, **pre, **err}}}
    paths[root + "/medication-reconciliations/{id}/completion"] = {"post": {"tags": tag, "operationId": "completeMedicationReconciliation", "x-opes-product": prod,
        "description": "Clinician only. Needs at least one line and no unreviewed line.", "parameters": [pid, ifm], "responses": {**jok("200", "Completed", ref("MedicationReconciliation")), **forb, **nf, **conf, **pre, **err}}}
    # ---- refill worklist ----
    schemas["RefillRequestBody"] = {"type": "object", "required": ["facilityId", "patientId", "medicationName", "kind"], "properties": {"facilityId": s_("string"), "patientId": s_("string"), "prescriptionOrderId": nul("string"),
        "medicationName": s_("string", minLength=1, maxLength=200), "kind": s_("string", enum=["refill", "renewal"]), "note": nul("string", maxLength=500)}}
    schemas["RefillRequest"] = {"type": "object", "required": ["id", "facilityId", "patientId", "medicationName", "kind", "state", "version"], "properties": {"id": s_("string"), "facilityId": s_("string"), "patientId": s_("string"),
        "prescriptionOrderId": nul("string"), "medicationName": s_("string"), "kind": s_("string"), "note": s_("string"), "state": s_("string", enum=["requested", "approved", "denied"]), "requestedBy": s_("string"),
        "decidedBy": nul("string"), "decidedAt": nul("string", format="date-time"), "denyReason": nul("string"), "expired": nul("boolean", description="null while refill_request_expiry_days is UNSET"),
        "createdAt": dt(), "updatedAt": dt(), "version": s_("integer", format="int64")}}
    page("RefillRequestPage", "RefillRequest")
    paths[root + "/refill-requests"] = {
        "get": {"tags": tag, "operationId": "listRefillRequests", "x-opes-product": prod, "description": "The refill / renewal worklist. Admin, clinician, pharmacist or saas_admin.", "parameters": [q("patientId"), q("state", enum=["requested", "approved", "denied"])] + cl,
                "responses": {**jok("200", "Page", ref("RefillRequestPage")), **bad, **forb, **err}},
        "post": {"tags": tag, "operationId": "createRefillRequest", "x-opes-product": prod, "description": "Admin or clinician. Idempotent.", "parameters": [idp], "requestBody": jbody("RefillRequestBody"),
                 "responses": {**jok("201", "Requested", ref("RefillRequest")), **bad, **forb, **conf, **err}}}
    paths[root + "/refill-requests/{id}"] = {"get": {"tags": tag, "operationId": "getRefillRequest", "x-opes-product": prod, "description": "Admin, clinician, pharmacist or saas_admin.", "parameters": [pid],
        "responses": {**jok("200", "OK", ref("RefillRequest")), **forb, **nf, **err}}}
    paths[root + "/refill-requests/{id}/approval"] = {"post": {"tags": tag, "operationId": "approveRefillRequest", "x-opes-product": prod, "description": "Clinician only. Creates no prescription and moves no stock.",
        "parameters": [pid, ifm], "responses": {**jok("200", "Approved", ref("RefillRequest")), **forb, **nf, **conf, **pre, **err}}}
    paths[root + "/refill-requests/{id}/denial"] = {"post": {"tags": tag, "operationId": "denyRefillRequest", "x-opes-product": prod, "description": "Clinician only, with a reason.",
        "parameters": [pid, ifm], "requestBody": jbody("OrderingReasonRequest"), "responses": {**jok("200", "Denied", ref("RefillRequest")), **bad, **forb, **nf, **conf, **pre, **err}}}
    # ---- CDS rules ----
    kinds = ["drug_drug", "drug_allergy", "drug_condition", "critical_value", "preventive_reminder"]
    params = {"type": "object", "additionalProperties": nul("string"), "description": "name -> value; null = UNSET. critical_value uses analyte, low, high (decimal strings)."}
    schemas["CdsRuleRequest"] = {"type": "object", "required": ["facilityId", "kind", "name", "severity"], "properties": {"facilityId": s_("string"), "kind": s_("string", enum=kinds), "name": s_("string", minLength=1, maxLength=200),
        "severity": s_("string", enum=["info", "warning", "critical"], description="A display label chosen by the clinic, not a clinical grading"), "message": nul("string", maxLength=1000), "params": params}}
    schemas["CdsRuleUpdateRequest"] = {"type": "object", "required": ["name", "severity"], "properties": {"name": s_("string", minLength=1, maxLength=200), "severity": s_("string", enum=["info", "warning", "critical"]),
        "message": nul("string", maxLength=1000), "params": params}}
    schemas["CdsRule"] = {"type": "object", "required": ["id", "facilityId", "kind", "name", "severity", "params", "status", "contentRev", "version"], "properties": {"id": s_("string"), "facilityId": s_("string"), "kind": s_("string", enum=kinds),
        "name": s_("string"), "severity": s_("string"), "message": s_("string"), "params": params, "status": s_("string", enum=["draft", "active", "retired"]), "contentRev": s_("integer"), "createdBy": s_("string"), "updatedBy": s_("string"),
        "createdAt": dt(), "updatedAt": dt(), "version": s_("integer", format="int64")}}
    page("CdsRulePage", "CdsRule")
    schemas["CdsEvaluationRequest"] = {"type": "object", "required": ["facilityId", "analyte", "value"], "properties": {"facilityId": s_("string"), "analyte": s_("string"), "value": s_("number")}}
    schemas["CdsEvaluation"] = {"type": "object", "required": ["configured", "alerts"], "properties": {"configured": s_("boolean", description="false when the clinic has no active critical-value rule for the analyte: nothing was checked and nothing is implied"),
        "alerts": arr({"type": "object", "required": ["ruleId", "name", "severity", "direction"], "properties": {"ruleId": s_("string"), "name": s_("string"), "severity": s_("string"), "message": s_("string"),
            "direction": s_("string", enum=["below_low", "above_high"])}})}}
    cr = root + "/cds-rules"
    paths[cr] = {
        "get": {"tags": tag, "operationId": "listCdsRules", "x-opes-product": prod, "description": "Clinic-authored decision-support rules (empty until the clinic writes one). Admin, clinician or saas_admin.",
                "parameters": [q("kind", enum=kinds), q("status", enum=["draft", "active", "retired"])] + cl, "responses": {**jok("200", "Page", ref("CdsRulePage")), **bad, **forb, **err}},
        "post": {"tags": tag, "operationId": "createCdsRule", "x-opes-product": prod, "description": "CLINICAL-RISK. Admin only. Created as draft; the platform defines no rule or threshold. Idempotent.", "parameters": [idp],
                 "requestBody": jbody("CdsRuleRequest"), "responses": {**jok("201", "Created", ref("CdsRule")), **bad, **forb, **conf, **err}}}
    paths[cr + "/{id}"] = {
        "get": {"tags": tag, "operationId": "getCdsRule", "x-opes-product": prod, "description": "Admin, clinician or saas_admin.", "parameters": [pid], "responses": {**jok("200", "OK", ref("CdsRule")), **forb, **nf, **err}},
        "put": {"tags": tag, "operationId": "updateCdsRule", "x-opes-product": prod, "description": "Admin only. Keeps the earlier version; the rule returns to draft.", "parameters": [pid, ifm],
                "requestBody": jbody("CdsRuleUpdateRequest"), "responses": {**jok("200", "Updated", ref("CdsRule")), **bad, **forb, **nf, **conf, **pre, **err}}}
    for act, op, d in (("activation", "activateCdsRule", "draft -> active. A critical_value rule with an UNSET analyte or both bounds UNSET is refused (422)."), ("retirement", "retireCdsRule", "Retires the rule.")):
        paths[cr + "/{id}/" + act] = {"post": {"tags": tag, "operationId": op, "x-opes-product": prod, "description": "Admin only. " + d, "parameters": [pid, ifm], "responses": {**jok("200", "OK", ref("CdsRule")), **forb, **nf, **conf, **pre, **unp, **err}}}
    paths[cr + "/evaluations"] = {"post": {"tags": tag, "operationId": "evaluateCdsCriticalValue", "x-opes-product": prod,
        "description": "Admin or clinician. Compares a value with the clinic's OWN active critical-value bounds (strictly below low or above high). Writes nothing. configured=false means no rule exists: it never implies the value is safe.",
        "requestBody": jbody("CdsEvaluationRequest"), "responses": {**jok("200", "Evaluation", ref("CdsEvaluation")), **bad, **forb, **err}}}


def typed_research(paths, schemas):
    """Typed data-licensing agreements, scrubbing log and de-identification pipeline configuration (Pass 4A, D46-D48). Flag api.research_ctms (default OFF). FINANCE/LEGAL-RISK. Whole XAF. export-jobs stays generic (D49)."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    xaf = lambda **k: s_("integer", **{"format": "int64", "minimum": 0, "description": "Whole XAF (no minor unit)", **k})
    page = lambda name, item: schemas.__setitem__(name, {"type": "object", "required": ["items"], "properties": {"items": arr(ref(item)), "nextCursor": nul("string")}})
    lic = ["Academic & Clinical Research License", "Public Health & Epidemiological Surveillance License", "Commercial Life Sciences & AI Training License", "Enterprise Research & Public Health License", "Academic Non-Profit Grant", "Restricted Surveillance Only"]
    purposes = ["epidemiological_surveillance", "pharmacovigilance_amr", "academic_clinical_research", "supply_chain_logistics", "commercial_ai_training"]
    standards = ["HIPAA_SAFE_HARBOR", "AU_DATA_CONVENTION_MINSANTE", "GDPR_HEALTH_COMPLIANT"]
    models = ["cash_xaf", "medication_shipment", "hospital_beds", "diagnostic_equipment", "hybrid_split"]
    kinds = ["Medications", "Beds & Furniture", "Diagnostic Equipment"]
    cats = ["clinical_medicine_research", "ai_machine_learning_training", "drug_betterment_pharmacology", "epidemiological_surveillance", "health_economics_supply_chain", "pharmacy_safe_harbor", "pharmacy_authorized_identified", "batch_custom_pipeline"]
    ops = ["RESEARCH_EXPORT_DOWNLOAD", "RESEARCH_EXPORT_CLIPBOARD", "PHARMACY_DATASET_DOWNLOAD", "BATCH_PIPELINE_DOWNLOAD"]
    fmts = ["json", "csv", "sql", "jsonl", "fhir_json"]
    origins = ["hipaa_safe_harbor", "strict_ai_corpus", "pharmacovigilance_regional", "custom"]
    ages = ["safe_harbor_5yr_90plus", "decade_10yr_90plus", "broad_lifecycle_strata", "suppress_age"]
    temporals = ["year_quarter_offset", "year_only", "epi_week", "redact_all_dates"]
    geos = ["region_only", "country_only", "redact_all_geo"]
    rtypes = ["regex", "keyword_list", "field_suppress", "hash_pseudonymize"]
    scopes = ["free_text", "structured_fields", "all"]
    pur = arr(s_("string", enum=purposes))
    schemas["LicensingAgreementRequest"] = {"type": "object", "required": ["facilityId", "facilityName", "facilityCode", "licenseType", "purposesAllowed", "complianceStandard", "compensationModel", "cashPerHundredRecordsXaf"], "properties": {
        "facilityId": s_("string", description="One agreement per facility; the agreement is addressed by this id"), "facilityName": s_("string", minLength=1), "facilityCode": s_("string", minLength=1), "licenseType": s_("string", enum=lic),
        "purposesAllowed": {**pur, "minItems": 1}, "complianceStandard": s_("string", enum=standards), "enforceSafeHarborDeidentification": s_("boolean", default=True), "prohibitReidentificationClause": s_("boolean", default=True),
        "compensationModel": s_("string", enum=models), "cashPerHundredRecordsXaf": xaf(minimum=1, description="Price per hundred records in whole XAF; must be stated explicitly (TypeScript defaulted to 500)"),
        "hybridCashPercentage": nul("integer", minimum=0, maximum=100), "hybridInKindPercentage": nul("integer", minimum=0, maximum=100, description="For hybrid_split the two percentages must add up to 100"),
        "preferredPartnerId": nul("string"), "preferredInKindCategory": nul("string", enum=kinds)}}
    schemas["LicensingAgreementUpdate"] = {"type": "object", "properties": {"licenseType": nul("string", enum=lic), "purposesAllowed": {**pur, "minItems": 1}, "complianceStandard": nul("string", enum=standards), "compensationModel": nul("string", enum=models),
        "hybridCashPercentage": nul("integer", minimum=0, maximum=100), "hybridInKindPercentage": nul("integer", minimum=0, maximum=100), "preferredPartnerId": nul("string"), "preferredInKindCategory": nul("string", enum=kinds)},
        "description": "Only the given fields change. licenseType, purposesAllowed and complianceStandard are sealed by the signature and cannot change on an active agreement."}
    schemas["LicensingAgreement"] = {"type": "object", "required": ["id", "facilityId", "status", "licenseType", "cashPerHundredRecordsXaf", "accruedCompensationBalanceXaf", "version"], "properties": {"id": s_("string"), "facilityId": s_("string"), "facilityName": s_("string"),
        "facilityCode": s_("string"), "status": s_("string", enum=["active", "pending_signature", "suspended"]), "licenseType": s_("string", enum=lic), "purposesAllowed": pur, "complianceStandard": s_("string", enum=standards),
        "enforceSafeHarborDeidentification": s_("boolean"), "prohibitReidentificationClause": s_("boolean"), "compensationModel": s_("string", enum=models), "cashPerHundredRecordsXaf": xaf(), "hybridCashPercentage": nul("integer"),
        "hybridInKindPercentage": nul("integer"), "preferredPartnerId": nul("string"), "preferredInKindCategory": nul("string", enum=kinds), "totalRecordsContributed": s_("integer", format="int64"), "accruedCompensationBalanceXaf": xaf(),
        "totalCashDisbursedXaf": xaf(), "totalInKindClaimedValueXaf": xaf(), "signatoryDirectorName": nul("string"), "signatoryTitle": nul("string"), "signedDate": nul("string", format="date-time"),
        "legalContractHash": nul("string", description="SHA-256 seal of the signed terms (SHA256:<64 hex>); null until signed"), "version": s_("integer", format="int64")}}
    page("LicensingAgreementPage", "LicensingAgreement")
    schemas["LicensingSignRequest"] = {"type": "object", "required": ["signatoryDirectorName", "signatoryTitle"], "properties": {"signatoryDirectorName": s_("string", minLength=1), "signatoryTitle": s_("string", minLength=1)}}
    schemas["CashPayoutRequest"] = {"type": "object", "required": ["amountXaf", "payoutMethod", "accountDetails"], "properties": {"amountXaf": xaf(minimum=1), "payoutMethod": s_("string", minLength=1, maxLength=40),
        "accountDetails": s_("string", minLength=1, description="Only the last four characters are stored")}}
    schemas["InKindClaimRequest"] = {"type": "object", "required": ["productId"], "properties": {"productId": s_("string", description="A product of the in-kind catalogue"), "quantity": s_("integer", minimum=1, default=1)}}
    schemas["LicensingLedgerEntry"] = {"type": "object", "required": ["id", "facilityId", "kind", "amountXaf", "balanceAfterXaf", "reference"], "properties": {"id": s_("string"), "facilityId": s_("string"), "kind": s_("string", enum=["accrual", "cash_payout", "in_kind_claim"]),
        "amountXaf": xaf(), "records": s_("integer", format="int64"), "balanceAfterXaf": xaf(), "reference": s_("string", description="Ledger reference. A cash payout is an instruction only: no payment gateway is called"), "payoutMethod": nul("string"),
        "accountHint": nul("string"), "productId": nul("string"), "productName": nul("string"), "partnerName": nul("string"), "quantity": nul("integer"), "deliveryStatus": nul("string", enum=["pending_dispatch", "in_transit", "delivered"]),
        "estimatedArrival": nul("string", format="date-time"), "actor": s_("string"), "createdAt": s_("string", format="date-time")}}
    page("LicensingLedgerPage", "LicensingLedgerEntry")
    schemas["ScrubbingLogRequest"] = {"type": "object", "required": ["operationType", "selectedCategory", "categoryLabel", "outputFormat", "recordCount", "piiFieldsScrubbedCount", "complianceStandard", "schemaValidationStatus", "certificateDigestShort", "zeroPhiAttested"],
        "properties": {"operationType": s_("string", enum=ops), "selectedCategory": s_("string", enum=cats), "categoryLabel": s_("string", minLength=1), "outputFormat": s_("string", enum=fmts), "recordCount": s_("integer", format="int64", minimum=0),
                       "piiFieldsScrubbedCount": s_("integer", format="int64", minimum=0), "complianceStandard": s_("string", minLength=1), "rulesApplied": arr(s_("string")), "schemaValidationStatus": s_("string", enum=["VERIFIED", "NOT_APPLICABLE"]),
                       "certificateDigestShort": s_("string", minLength=1), "zeroPhiAttested": s_("boolean", description="Cannot be true for pharmacy_authorized_identified"), "timestamp": nul("string", format="date-time")}}
    schemas["ScrubbingLogEntry"] = {"type": "object", "required": ["logId", "timestamp", "operationType", "selectedCategory", "recordCount", "zeroPhiAttested"], "properties": {"logId": s_("string", description="SCRUB-YYYYMMDD-NNN, counted per tenant and day from 101"),
        "timestamp": s_("string", format="date-time"), "operationType": s_("string", enum=ops), "selectedCategory": s_("string", enum=cats), "categoryLabel": s_("string"), "outputFormat": s_("string", enum=fmts), "recordCount": s_("integer", format="int64"),
        "piiFieldsScrubbedCount": s_("integer", format="int64"), "complianceStandard": s_("string"), "rulesApplied": arr(s_("string")), "schemaValidationStatus": s_("string", enum=["VERIFIED", "NOT_APPLICABLE"]), "certificateDigestShort": s_("string"),
        "zeroPhiAttested": s_("boolean"), "recordedBy": s_("string")}}
    page("ScrubbingLogPage", "ScrubbingLogEntry")
    std = {"type": "object", "required": ["scrubNames", "scrubPhones", "scrubEmails", "scrubDates", "scrubNationalIds", "scrubLocations", "clampOver89"], "properties": {k: s_("boolean") for k in ["scrubNames", "scrubPhones", "scrubEmails", "scrubDates", "scrubNationalIds", "scrubLocations", "clampOver89"]}}
    rule = {"type": "object", "required": ["name", "ruleType", "pattern", "replacement", "scope"], "properties": {"id": nul("string", description="Server-generated when omitted"), "name": s_("string", minLength=1), "description": nul("string"), "ruleType": s_("string", enum=rtypes),
            "pattern": s_("string", minLength=1, maxLength=500, description="A regex rule must compile"), "replacement": s_("string"), "scope": s_("string", enum=scopes), "caseSensitive": s_("boolean", default=False), "enabled": s_("boolean", default=True)}}
    schemas["DeidPipelineRequest"] = {"type": "object", "required": ["name", "presetOrigin", "pseudonymPrefix", "ageStrategy", "temporalStrategy", "geoStrategy", "standardRules"], "properties": {"name": s_("string", minLength=1, description="Unique among live pipelines (case-insensitive)"),
        "description": nul("string"), "presetOrigin": s_("string", enum=origins, description="Fixed at creation"), "pseudonymSalt": nul("string", writeOnly=True, description="Write-only secret; a random one is generated when omitted on creation, the stored one is kept when omitted on update"),
        "pseudonymPrefix": s_("string", minLength=1), "ageStrategy": s_("string", enum=ages), "temporalStrategy": s_("string", enum=temporals), "geoStrategy": s_("string", enum=geos), "standardRules": std, "customRules": arr(rule)}}
    schemas["DeidPipeline"] = {"type": "object", "required": ["id", "name", "presetOrigin", "hasPseudonymSalt", "version"], "properties": {"id": s_("string"), "name": s_("string"), "description": s_("string"), "presetOrigin": s_("string", enum=origins),
        "hasPseudonymSalt": s_("boolean", description="The salt itself is never returned"), "pseudonymPrefix": s_("string"), "ageStrategy": s_("string", enum=ages), "temporalStrategy": s_("string", enum=temporals), "geoStrategy": s_("string", enum=geos),
        "standardRules": std, "customRules": arr({**rule, "required": ["id", "name", "ruleType", "pattern", "replacement", "scope", "caseSensitive", "enabled"]}), "createdAt": s_("string", format="date-time"), "updatedAt": s_("string", format="date-time"),
        "retiredAt": nul("string", format="date-time"), "version": s_("integer", format="int64")}}
    page("DeidPipelinePage", "DeidPipeline")
    err = {"default": {"$ref": "#/components/responses/Problem"}}
    bad = {"400": {"$ref": "#/components/responses/Problem"}}
    nf = {"404": {"$ref": "#/components/responses/Problem"}}
    forb = {"403": {"$ref": "#/components/responses/Problem"}, "409": {"$ref": "#/components/responses/Problem"}}
    tag, prod = ["research_ctms"], "de-identified-research-data"
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    fid = {"name": "facilityId", "in": "path", "required": True, "schema": s_("string")}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    base = "/api/v1/research-ctms"
    la = base + "/licensing-agreements"
    paths[la] = {
        "get": {"tags": tag, "operationId": "listLicensingAgreements", "x-opes-product": prod, "description": "Admin, research officer, platform admin.", "parameters": cl, "responses": {**jok("200", "Page", ref("LicensingAgreementPage")), **bad, **err}},
        "post": {"tags": tag, "operationId": "createLicensingAgreement", "x-opes-product": prod, "description": "FINANCE/LEGAL-RISK. Admin only. Starts pending_signature with zero balance (TypeScript invented 4,200 records and 21,000 XAF). One agreement per facility.",
                 "parameters": [idp], "requestBody": jbody("LicensingAgreementRequest"), "responses": {**jok("201", "Created", ref("LicensingAgreement")), **bad, **forb, **err}}}
    paths[la + "/{facilityId}"] = {
        "get": {"tags": tag, "operationId": "getLicensingAgreement", "x-opes-product": prod, "parameters": [fid], "responses": {**jok("200", "OK", ref("LicensingAgreement")), **nf, **err}},
        "put": {"tags": tag, "operationId": "updateLicensingAgreement", "x-opes-product": prod, "description": "Admin only. Partial update; the sealed terms of an active agreement are frozen.", "parameters": [fid], "requestBody": jbody("LicensingAgreementUpdate"),
                "responses": {**jok("200", "Updated", ref("LicensingAgreement")), **bad, **forb, **nf, **err}}}
    paths[la + "/{facilityId}/signature"] = {"post": {"tags": tag, "operationId": "signLicensingAgreement", "x-opes-product": prod, "description": "Admin only. pending_signature -> active; seals the terms with a real SHA-256 hash.", "parameters": [fid],
        "requestBody": jbody("LicensingSignRequest"), "responses": {**jok("200", "Signed", ref("LicensingAgreement")), **bad, **forb, **nf, **err}}}
    paths[la + "/{facilityId}/cash-payouts"] = {"post": {"tags": tag, "operationId": "recordCashPayout", "x-opes-product": prod, "description": "FINANCE-RISK. Admin only, active agreements only. Records the payout instruction against the balance; NO payment is executed.",
        "parameters": [fid, idp], "requestBody": jbody("CashPayoutRequest"), "responses": {**jok("201", "Recorded", ref("LicensingLedgerEntry")), **bad, **forb, **nf, **err}}}
    paths[la + "/{facilityId}/in-kind-claims"] = {"post": {"tags": tag, "operationId": "claimInKindCompensation", "x-opes-product": prod, "description": "FINANCE-RISK. Admin only, active agreements only. Deducts the catalogue value; out-of-stock products and non-positive quantities are rejected.",
        "parameters": [fid, idp], "requestBody": jbody("InKindClaimRequest"), "responses": {**jok("201", "Claimed", ref("LicensingLedgerEntry")), **bad, **forb, **nf, **err}}}
    paths[la + "/{facilityId}/ledger"] = {"get": {"tags": tag, "operationId": "listLicensingLedger", "x-opes-product": prod, "description": "Insert-only trail of accruals, payouts and in-kind claims, newest first.", "parameters": [fid] + cl,
        "responses": {**jok("200", "Page", ref("LicensingLedgerPage")), **nf, **err}}}
    sl = base + "/scrubbing-logs"
    paths[sl] = {
        "get": {"tags": tag, "operationId": "listScrubbingLogs", "x-opes-product": prod, "description": "Holders of the RESEARCH_DEID_EXPORT permission. Newest first.", "parameters": [{"name": "category", "in": "query", "schema": s_("string", enum=cats)},
                {"name": "operationType", "in": "query", "schema": s_("string", enum=ops)}] + cl, "responses": {**jok("200", "Page", ref("ScrubbingLogPage")), **bad, **err}},
        "post": {"tags": tag, "operationId": "recordScrubbingLog", "x-opes-product": prod, "description": "Appends a non-sensitive audit entry; entries are never changed or removed. No PHI is stored.", "requestBody": jbody("ScrubbingLogRequest"),
                 "responses": {**jok("201", "Recorded", ref("ScrubbingLogEntry")), **bad, **forb, **err}}}
    pl = base + "/pipelines"
    paths[pl] = {
        "get": {"tags": tag, "operationId": "listDeidPipelines", "x-opes-product": prod, "description": "Configuration only. Retired pipelines are hidden unless includeRetired.", "parameters": [{"name": "presetOrigin", "in": "query", "schema": s_("string", enum=origins)},
                {"name": "includeRetired", "in": "query", "schema": s_("boolean", default=False)}] + cl, "responses": {**jok("200", "Page", ref("DeidPipelinePage")), **bad, **err}},
        "post": {"tags": tag, "operationId": "createDeidPipeline", "x-opes-product": prod, "description": "Admin or research officer. Configuration only: running a pipeline is not part of this API.", "parameters": [idp], "requestBody": jbody("DeidPipelineRequest"),
                 "responses": {**jok("201", "Created", ref("DeidPipeline")), **bad, **forb, **err}}}
    paths[pl + "/{id}"] = {
        "get": {"tags": tag, "operationId": "getDeidPipeline", "x-opes-product": prod, "parameters": [pid], "responses": {**jok("200", "OK", ref("DeidPipeline")), **nf, **err}},
        "put": {"tags": tag, "operationId": "updateDeidPipeline", "x-opes-product": prod, "description": "Full replacement of the editable fields; the origin never changes and an omitted salt keeps the stored one.", "parameters": [pid],
                "requestBody": jbody("DeidPipelineRequest"), "responses": {**jok("200", "Updated", ref("DeidPipeline")), **bad, **forb, **nf, **err}}}
    paths[pl + "/{id}/retirement"] = {"post": {"tags": tag, "operationId": "retireDeidPipeline", "x-opes-product": prod, "description": "Replaces the TypeScript hard delete. Only custom pipelines can be retired.", "parameters": [pid],
        "responses": {**jok("200", "Retired", ref("DeidPipeline")), **bad, **forb, **nf, **err}}}

    # Module 81 (D1610-D1616): pharmacy dispensation ingest, study-salt rotation, scrubbing-log export. Nothing licenses or pays out data.
    schemas["PharmacyIngestRequest"] = {"type": "object", "required": ["bundle"], "properties": {"bundle": {"type": "object", "description": "HL7 FHIR R4 Bundle containing MedicationDispense resources", "additionalProperties": True}, "facilityId": nul("string")}}
    schemas["PharmacyIngestResult"] = {"type": "object", "required": ["ingestedCount", "skippedDuplicatesCount", "deadLettered", "errors"], "properties": {"ingestedCount": s_("integer", minimum=0), "skippedDuplicatesCount": s_("integer", minimum=0),
        "deadLettered": s_("boolean", description="A rejected bundle is dead-lettered (digest only) and ingests nothing"), "errors": arr(s_("string"))}}
    schemas["StudySaltRotation"] = {"type": "object", "required": ["protocolId", "keyVersion", "rotatedAt"], "properties": {"protocolId": s_("string"), "keyVersion": s_("integer", minimum=2, description="Never returns the salt value"), "rotatedAt": s_("string", format="date-time")}}
    paths[base + "/pharmacy-dispensations/ingest"] = {"post": {"tags": tag, "operationId": "ingestPharmacyDispensations", "x-opes-product": prod, "description": "Admin or research officer. Idempotent per FHIR external key (replays skip duplicates). A rejected bundle is dead-lettered. No price is invented: cost stays null unless a unit price is configured.",
        "parameters": [idp], "requestBody": jbody("PharmacyIngestRequest"), "responses": {**jok("200", "Ingested", ref("PharmacyIngestResult")), **bad, **forb, **err}}}
    paths[base + "/study-salts/{protocolId}/rotation"] = {"post": {"tags": tag, "operationId": "rotateStudySalt", "x-opes-product": prod, "description": "Admin only. Starts a new salt version: new pseudonyms are unlinkable to earlier versions by design; issued pseudonyms stay tied to their version. The salt value is never returned.",
        "parameters": [idp, {"name": "protocolId", "in": "path", "required": True, "schema": s_("string")}], "responses": {**jok("200", "Rotated", ref("StudySaltRotation")), **bad, **forb, **err}}}
    paths[base + "/scrubbing-logs/export"] = {"get": {"tags": tag, "operationId": "exportScrubbingLogs", "x-opes-product": prod, "description": "Holders of the RESEARCH_DEID_EXPORT permission. Non-sensitive ledger metadata only (CSV or JSON).",
        "parameters": [{"name": "format", "in": "query", "schema": s_("string", enum=["csv", "json"], default="csv")}], "responses": {"200": {"description": "Export", "content": {"text/csv": {"schema": s_("string")}, "application/json": {"schema": {"type": "object", "additionalProperties": True}}}}, **bad, **forb, **err}}}


def typed_deid_exports(paths, schemas):
    """Typed de-identified export jobs (Pass 6C, D135-D139). Flag api.research_ctms (default OFF). CLINICAL-RISK. Produces the payload artefact RECORD and checksum only: no payload, download or release route exists."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    schemas["DeidExportRequest"] = {"type": "object", "required": ["pipelineId", "irbProtocol", "intendedUse", "kAnonymityThreshold", "facilityIds"], "properties": {
        "pipelineId": s_("string", description="A live (not retired) de-identification pipeline; every standard rule must be on. Its version is recorded on the job."),
        "irbProtocol": s_("string", minLength=1, maxLength=120, description="Required; there is no default protocol (TypeScript silently used IRB-2026-MINSANTE-084)"),
        "intendedUse": s_("string", minLength=1, maxLength=300),
        "kAnonymityThreshold": s_("integer", minimum=5, description="Required, at least 5; there is no default"),
        "facilityIds": {**arr(s_("string", minLength=1)), "minItems": 1, "maxItems": 100, "description": "More than one facility needs a research role; then only facilities with an active licensing agreement (consent) are included and the rest are listed as excluded."}}}
    schemas["DeidExportArtefact"] = {"type": "object", "required": ["filename", "mimeType", "recordCount", "sourceRecordCount", "removedByKAnonymity", "recordsByFacility", "checksumSha256", "byteSize", "zeroPhiAttested", "residualPhiHits", "certificateId", "certificateStatus", "scrubbingLogId", "createdAt"],
        "description": "The payload artefact RECORD. The payload itself is never returned and there is no download or release route (owner decision).", "properties": {
        "filename": s_("string"), "mimeType": s_("string"), "recordCount": s_("integer", format="int64", description="Records actually in the payload (attested; the database re-checks it against the payload)"),
        "sourceRecordCount": s_("integer", format="int64"), "removedByKAnonymity": s_("integer", format="int64"),
        "recordsByFacility": {"type": "object", "additionalProperties": s_("integer", format="int64"), "description": "Adds up to recordCount"},
        "checksumSha256": s_("string", pattern="^[0-9a-f]{64}$"), "byteSize": s_("integer", format="int64"),
        "zeroPhiAttested": s_("boolean", description="True only when the residual identifier scan found nothing"), "residualPhiHits": s_("integer", format="int64"),
        "certificateId": s_("string"), "certificateStatus": s_("string", enum=["COMPLIANT_ZERO_PHI", "NOT_ATTESTED"]), "scrubbingLogId": s_("string"), "createdAt": s_("string", format="date-time")}}
    schemas["DeidExportJob"] = {"type": "object", "required": ["id", "status", "pipelineId", "pipelineVersion", "irbProtocol", "intendedUse", "kAnonymityThreshold", "requestedFacilityIds", "includedFacilityIds", "excludedFacilityIds", "crossFacility", "requestedBy", "requestedAt", "version"], "properties": {
        "id": s_("string"), "status": s_("string", enum=["queued", "running", "completed", "failed"]), "pipelineId": s_("string"), "pipelineVersion": s_("integer", format="int64"), "irbProtocol": s_("string"), "intendedUse": s_("string"),
        "kAnonymityThreshold": s_("integer"), "requestedFacilityIds": arr(s_("string")), "includedFacilityIds": arr(s_("string")), "excludedFacilityIds": arr(s_("string")), "crossFacility": s_("boolean"), "requestedBy": s_("string"),
        "requestedAt": s_("string", format="date-time"), "startedAt": nul("string", format="date-time"), "finishedAt": nul("string", format="date-time"),
        "errorCode": nul("string", enum=["NO_ELIGIBLE_FACILITY", "NO_RECORDS", "K_ANONYMITY_REMOVED_ALL", "PHI_RESIDUAL_DETECTED", "RULE_BUDGET_EXCEEDED"]), "errorMessage": nul("string"),
        "artefact": {"oneOf": [ref("DeidExportArtefact"), {"type": "null"}], "description": "Present on a completed job (not in list pages)"}, "version": s_("integer", format="int64")}}
    schemas["DeidExportJobPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("DeidExportJob")), "nextCursor": nul("string")}}
    err = {"default": {"$ref": "#/components/responses/Problem"}}
    bad = {"400": {"$ref": "#/components/responses/Problem"}}
    nf = {"404": {"$ref": "#/components/responses/Problem"}}
    forb = {"403": {"$ref": "#/components/responses/Problem"}, "409": {"$ref": "#/components/responses/Problem"}}
    tag, prod = ["research_ctms"], "de-identified-research-data"
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    base = "/api/v1/research-ctms/deid-exports"
    paths[base] = {
        "get": {"tags": tag, "operationId": "listDeidExports", "x-opes-product": prod, "description": "Holders of RESEARCH_DEID_EXPORT. Only jobs whose facilities the caller may access.",
                "parameters": [{"name": "status", "in": "query", "schema": s_("string", enum=["queued", "running", "completed", "failed"])}] + cl, "responses": {**jok("200", "Page", ref("DeidExportJobPage")), **bad, **err}},
        "post": {"tags": tag, "operationId": "createDeidExport", "x-opes-product": prod, "description": "CLINICAL-RISK. Runs the de-identification, consent gate, k-anonymity and residual-identifier scan in one transaction and records the payload artefact and its checksum. Never transmits or releases data. A gate that fails after acceptance leaves a failed job with a code and stores no payload.",
                 "parameters": [idp], "requestBody": jbody("DeidExportRequest"), "responses": {**jok("201", "Created (completed or failed)", ref("DeidExportJob")), **bad, **forb, **nf, **err}}}
    paths[base + "/{id}"] = {"get": {"tags": tag, "operationId": "getDeidExport", "x-opes-product": prod, "parameters": [{"name": "id", "in": "path", "required": True, "schema": s_("string")}],
        "responses": {**jok("200", "OK", ref("DeidExportJob")), **nf, **err}}}


def typed_staff_credentials(paths, schemas):
    """Staff licence and credential register (module 70, BUILDING, D1390). Flag api.workforce (default OFF). Reads: admin/clinician; writes: admin. No licence rules built in."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    sst = ["active", "suspended", "revoked"]
    schemas["StaffCredentialRequest"] = {"type": "object", "required": ["staffId", "kind", "number", "issuer", "issuedOn"], "properties": {"facilityId": nul("string"), "staffId": s_("string", minLength=1), "kind": s_("string", minLength=1, description="Free text per clinic; no licence types are bundled"),
        "number": s_("string", minLength=1), "issuer": s_("string", minLength=1), "issuedOn": s_("string", format="date"), "expiresOn": nul("string", format="date", description="Not before issuedOn"), "note": nul("string", maxLength=500)}}
    schemas["StaffCredentialStatusRequest"] = {"type": "object", "required": ["status"], "properties": {"status": s_("string", enum=sst)}}
    schemas["StaffCredentialRenewalRequest"] = {"type": "object", "required": ["expiresOn"], "properties": {"expiresOn": s_("string", format="date")}}
    schemas["StaffCredential"] = {"type": "object", "required": ["id", "staffId", "kind", "number", "issuer", "issuedOn", "status", "version"], "properties": {"id": s_("string"), "facilityId": nul("string"), "staffId": s_("string"), "kind": s_("string"), "number": s_("string"), "issuer": s_("string"),
        "issuedOn": s_("string", format="date"), "expiresOn": nul("string", format="date"), "status": s_("string", enum=sst), "note": nul("string"), "createdAt": s_("string", format="date-time"), "updatedAt": s_("string", format="date-time"), "version": s_("integer", format="int64")}}
    schemas["StaffCredentialPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("StaffCredential")), "nextCursor": nul("string")}}
    err = {"default": {"$ref": "#/components/responses/Problem"}}
    bad = {"400": {"$ref": "#/components/responses/Problem"}}
    nf = {"404": {"$ref": "#/components/responses/Problem"}}
    forb = {"403": {"$ref": "#/components/responses/Problem"}, "409": {"$ref": "#/components/responses/Problem"}}
    tag, prod = ["workforce"], "hr-payroll"
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("string"), "description": "The credential version being changed; 409 on mismatch"}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    base = "/api/v1/workforce/staff-credentials"
    paths[base] = {
        "get": {"tags": tag, "operationId": "listStaffCredentials", "x-opes-product": prod, "description": "Admin or clinician. Ordered by id.", "parameters": [{"name": "staffId", "in": "query", "schema": s_("string")}, {"name": "status", "in": "query", "schema": s_("string", enum=sst)}] + cl,
                "responses": {**jok("200", "Page", ref("StaffCredentialPage")), **bad, **err}},
        "post": {"tags": tag, "operationId": "registerStaffCredential", "x-opes-product": prod, "description": "Admin only. Created active. 400 when the same staff/kind/number exists.", "parameters": [idp], "requestBody": jbody("StaffCredentialRequest"),
                 "responses": {**jok("201", "Registered", ref("StaffCredential")), **bad, **forb, **err}}}
    paths[base + "/expiring"] = {"get": {"tags": tag, "operationId": "listExpiringStaffCredentials", "x-opes-product": prod, "description": "Admin or clinician. Active credentials expiring on or before today + withinDays (UTC), soonest first, already expired included. The window is the caller's choice; there is no default.",
        "parameters": [{"name": "withinDays", "in": "query", "required": True, "schema": s_("integer", minimum=0, maximum=3660)}] + cl, "responses": {**jok("200", "Page", ref("StaffCredentialPage")), **bad, **err}}}
    paths[base + "/{id}"] = {"get": {"tags": tag, "operationId": "getStaffCredential", "x-opes-product": prod, "parameters": [pid], "responses": {**jok("200", "OK", ref("StaffCredential")), **nf, **err}}}
    paths[base + "/{id}/status"] = {"post": {"tags": tag, "operationId": "changeStaffCredentialStatus", "x-opes-product": prod, "description": "Admin only. active <-> suspended, or revoked (terminal).", "parameters": [pid, ifm],
        "requestBody": jbody("StaffCredentialStatusRequest"), "responses": {**jok("200", "Updated", ref("StaffCredential")), **bad, **forb, **nf, **err}}}
    paths[base + "/{id}/renewal"] = {"post": {"tags": tag, "operationId": "renewStaffCredential", "x-opes-product": prod, "description": "Admin only. Sets a new expiry date; revoked credentials cannot be renewed.", "parameters": [pid, ifm],
        "requestBody": jbody("StaffCredentialRenewalRequest"), "responses": {**jok("200", "Renewed", ref("StaffCredential")), **bad, **forb, **nf, **err}}}


def typed_staff_shifts(paths, schemas):
    """Typed staff shift roster (Pass 4A, D45). Flag api.workforce (default OFF). Reads: admin/clinician; writes: admin (placeholder)."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    sst = ["scheduled", "active", "completed", "absent"]
    schemas["StaffShiftRequest"] = {"type": "object", "required": ["userId", "userName", "startTime", "endTime", "role", "assignedArea"], "properties": {"facilityId": nul("string"), "userId": s_("string", minLength=1, description="The person the shift is for (TypeScript invented staff-NNNN in the UI)"),
        "userName": s_("string", minLength=1), "startTime": s_("string", format="date-time"), "endTime": s_("string", format="date-time", description="Must be after startTime"), "role": s_("string", minLength=1), "assignedArea": s_("string", minLength=1)}}
    schemas["StaffShift"] = {"type": "object", "required": ["id", "userId", "userName", "startTime", "endTime", "role", "assignedArea", "status", "version"], "properties": {"id": s_("string"), "facilityId": nul("string"), "userId": s_("string"), "userName": s_("string"),
        "startTime": s_("string", format="date-time"), "endTime": s_("string", format="date-time"), "role": s_("string"), "assignedArea": s_("string"), "status": s_("string", enum=sst), "version": s_("integer", format="int64")}}
    schemas["StaffShiftPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("StaffShift")), "nextCursor": nul("string")}}
    err = {"default": {"$ref": "#/components/responses/Problem"}}
    bad = {"400": {"$ref": "#/components/responses/Problem"}}
    nf = {"404": {"$ref": "#/components/responses/Problem"}}
    forb = {"403": {"$ref": "#/components/responses/Problem"}, "409": {"$ref": "#/components/responses/Problem"}}
    tag, prod = ["workforce"], "hr-payroll"
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    base = "/api/v1/workforce/staff-shifts"
    paths[base] = {
        "get": {"tags": tag, "operationId": "listStaffShifts", "x-opes-product": prod, "description": "Admin or clinician. Ordered by start time, newest first. from/to select shifts overlapping the window.", "parameters": [{"name": "userId", "in": "query", "schema": s_("string")},
                {"name": "status", "in": "query", "schema": s_("string", enum=sst)}, {"name": "from", "in": "query", "schema": s_("string", format="date-time")}, {"name": "to", "in": "query", "schema": s_("string", format="date-time")}] + cl,
                "responses": {**jok("200", "Page", ref("StaffShiftPage")), **bad, **err}},
        "post": {"tags": tag, "operationId": "scheduleStaffShift", "x-opes-product": prod, "description": "Admin only (placeholder). Created as scheduled. 409 when the person already has a non-absent shift overlapping the period (TypeScript allowed it).",
                 "parameters": [idp], "requestBody": jbody("StaffShiftRequest"), "responses": {**jok("201", "Scheduled", ref("StaffShift")), **bad, **forb, **err}}}
    paths[base + "/{id}"] = {"get": {"tags": tag, "operationId": "getStaffShift", "x-opes-product": prod, "parameters": [pid], "responses": {**jok("200", "OK", ref("StaffShift")), **nf, **err}}}
    for seg, op, desc in [("start", "startStaffShift", "scheduled -> active."), ("completion", "completeStaffShift", "active -> completed."),
                          ("absence", "markStaffShiftAbsent", "scheduled or active -> absent. Replaces deletion: the shift is kept and frees the person's slot.")]:
        paths[base + "/{id}/" + seg] = {"post": {"tags": tag, "operationId": op, "x-opes-product": prod, "description": "Admin only. " + desc, "parameters": [pid], "responses": {**jok("200", "Updated", ref("StaffShift")), **bad, **forb, **nf, **err}}}


def typed_ops_remainders_10c(paths, schemas):
    """Pass 10C (D440-D459): notification delivery engine (module 92) and the generic terminology importer (module 90). Extends NotificationDispatchRequest; adds 2 operations."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    schemas["NotificationDispatchRequest"]["properties"]["scheduledFor"] = nul("string", format="date-time", description="Optional. Not in the past. The delivery engine does not send before this time")
    schemas["NotificationDelivery"] = {"type": "object", "required": ["logId", "status", "attempts", "nextAttemptAt", "updatedAt"], "properties": {"logId": s_("string"), "status": s_("string", enum=["queued", "sent", "failed", "delivered"], description="sent only with a provider reference; delivered only through a provider receipt (POST .../receipt, D1480)"),
        "attempts": s_("integer"), "scheduledFor": nul("string", format="date-time"), "nextAttemptAt": s_("string", format="date-time"), "lastError": nul("string", description="Machine code only, never message content"), "providerRef": nul("string"), "updatedAt": s_("string", format="date-time"), "receiptAt": nul("string", format="date-time", description="Set when a provider receipt was recorded")}}
    schemas["NotificationReceiptRequest"] = {"type": "object", "required": ["outcome", "providerRef"], "properties": {"outcome": s_("string", enum=["delivered", "failed"]), "providerRef": s_("string", description="Must equal the reference stored when the message was sent"), "reason": nul("string", maxLength=100, description="Machine code for a failed receipt; never message content")}}
    schemas["TerminologyImportRequest"] = {"type": "object", "required": ["codeSystem", "domain", "minsanteCategory", "codeColumn", "displayEnColumn", "csv"], "properties": {"codeSystem": s_("string", enum=["ICD-10", "ICD-11", "SNOMED-CT", "LOINC", "ATC", "CENAME-EML"]),
        "domain": s_("string", enum=["diagnosis", "laboratory", "medication", "procedure"]), "minsanteCategory": s_("string", minLength=1, description="Applied to every imported concept; supplied by the owner, never guessed"),
        "codeColumn": s_("string", description="Header name of the code column (case-insensitive)"), "displayEnColumn": s_("string"), "displayFrColumn": nul("string", description="Omit only together with displayFrFallsBackToEn"),
        "displayFrFallsBackToEn": s_("boolean", default=False, description="Explicit owner choice: use the English display when there is no French one"), "delimiter": s_("string", default=",", description="One character, or \\t for tab"),
        "csv": s_("string", description="The owner-supplied file content with a header row. Licensed code sets are never bundled with the platform"), "dryRun": s_("boolean", default=False)}}
    schemas["TerminologyImportReject"] = {"type": "object", "required": ["row", "reason"], "properties": {"row": s_("integer", description="Spreadsheet-style row number (header = 1)"), "reason": s_("string")}}
    schemas["TerminologyImportResult"] = {"type": "object", "required": ["dryRun", "rowsRead", "created", "skippedExisting", "rejected", "rejects", "rejectsTruncated"], "properties": {"dryRun": s_("boolean"), "rowsRead": s_("integer"), "created": s_("integer"),
        "skippedExisting": s_("integer", description="Already present (code system + code): left unchanged, so repeating a file is safe"), "rejected": s_("integer"), "rejects": arr(ref("TerminologyImportReject")), "rejectsTruncated": s_("boolean", description="Only the first 100 rejects are listed")}}
    err = {"default": {"$ref": "#/components/responses/Problem"}}
    bad = {"400": {"$ref": "#/components/responses/Problem"}}
    nf = {"404": {"$ref": "#/components/responses/Problem"}}
    forb = {"403": {"$ref": "#/components/responses/Problem"}, "409": {"$ref": "#/components/responses/Problem"}}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    paths["/api/v1/patient-engagement/notifications/{id}/delivery"] = {"get": {"tags": ["patient_engagement"], "operationId": "getNotificationDelivery", "x-opes-product": "patient-messaging", "parameters": [pid],
        "description": "Admin only. Delivery state of a dispatch. No messaging provider ships: until the owner supplies one for the channel the dispatch stays queued.", "responses": {**jok("200", "OK", ref("NotificationDelivery")), **forb, **nf, **err}}}
    paths["/api/v1/patient-engagement/notifications/{id}/receipt"] = {"post": {"tags": ["patient_engagement"], "operationId": "recordNotificationReceipt", "x-opes-product": "patient-messaging", "parameters": [pid, {"$ref": "#/components/parameters/IdempotencyKeyRequired"}],
        "description": "Admin only; flag api.patient_engagement and gate messaging. Records a provider delivery receipt for a SENT message (sent -> delivered | failed). The receipt must quote the stored provider reference (400 otherwise). Replaying the same outcome returns the stored state; a different outcome after a final one is 409. Audited; outbox event patient_engagement.notification.delivered|failed.",
        "requestBody": jbody("NotificationReceiptRequest"), "responses": {**jok("200", "Receipt recorded", ref("NotificationDelivery")), **bad, **forb, **nf, **err}}}
    paths["/api/v1/governance/terminology-imports"] = {"post": {"tags": ["governance"], "operationId": "importTerminologyCodes", "x-opes-product": "platform-governance",
        "description": "Admin only; flag api.governance. Generic importer for an owner-supplied code-system file (ICD-10, LOINC, ATC...). Existing codes are skipped, invalid rows are reported by row number, dryRun writes nothing.",
        "requestBody": jbody("TerminologyImportRequest"), "responses": {**jok("200", "Import result", ref("TerminologyImportResult")), **bad, **forb, **err}}}


def typed_migrations_5b(paths, schemas):
    """Legacy-export importers (Pass 5B): diagnostics (lab orders, radiology) and inpatient_acute (wards, beds, admissions, nursing notes). Reuses the shared ReconciliationReport."""
    s_ = lambda t, **k: {"type": t, **k}
    arr = lambda items, **k: {"type": "array", "items": items, **k}
    err = {"default": {"$ref": "#/components/responses/Problem"}}
    def req(name, keys, desc):
        schemas[name] = {"type": "object", "required": ["facilityId", "data"], "properties": {
            "facilityId": s_("string", description="Facility the exported browser data belongs to"), "dryRun": s_("boolean", default=False, description="Validate and report only; writes nothing. Counts equal those of the real run"),
            "data": {"type": "object", "description": desc, "additionalProperties": True, "properties": {k: arr({"type": "object"}, maxItems=10000) for k in keys}}}}
    req("DiagnosticsMigrationRequest", ["labOrders", "radiologyStudies"], "The legacy offline state (exportJson()); only labOrders and radiologyStudies are read, other keys are ignored")
    req("InpatientMigrationRequest", ["wards", "beds", "admissions", "nursingNotes"], "The legacy offline state; only wards, beds, admissions and nursingNotes are read")
    def route(path, op, tag, prod, reqname, desc):
        paths[path] = {"post": {"tags": [tag], "operationId": op, "x-opes-product": prod, "description": desc, "requestBody": {"required": True, "content": {"application/json": {"schema": ref(reqname)}}},
                                "responses": {"200": {"description": "Reconciliation report", "content": {"application/json": {"schema": ref("ReconciliationReport")}}}, "403": {"$ref": "#/components/responses/Problem"}, **err}}}
    route("/api/v1/diagnostics/migrations", "runDiagnosticsMigration", "diagnostics", "lab-imaging-results", "DiagnosticsMigrationRequest",
          "Admin only; flag api.diagnostics. Idempotent (existing ids skipped, never overwritten). Legacy accession and study numbers, status and timestamps are kept; a completed order must carry results, completion time and verifier or it is rejected; the numbering counters are raised past the imported numbers. CLINICAL-RISK: a completed legacy radiology study has no completion time, so completedAt = orderedAt is used and reported as a warning.")
    route("/api/v1/inpatient-acute/migrations", "runInpatientMigration", "inpatient_acute", "inpatient-ward-management", "InpatientMigrationRequest",
          "Admin only; flag api.inpatient_acute. Idempotent. Bed occupancy is validated across records: an occupied bed must point at an imported or existing admitted admission naming that bed and ward, otherwise the bed is rejected; a second active admission for one bed is rejected. Wards, beds, admissions and nursing notes keep their ids and timestamps; patients resolve through patient_access only.")


def typed_migrations_6e(paths, schemas):
    """Legacy-export importers (Pass 6E, D161/D162): specialties (pregnancy and HIV/ART programme records) and public_health (alerts). Reuses the shared ReconciliationReport."""
    s_ = lambda t, **k: {"type": t, **k}
    arr = lambda items, **k: {"type": "array", "items": items, **k}
    err = {"default": {"$ref": "#/components/responses/Problem"}}
    def req(name, keys, desc):
        schemas[name] = {"type": "object", "required": ["facilityId", "data"], "properties": {
            "facilityId": s_("string", description="Facility the exported browser data belongs to"), "dryRun": s_("boolean", default=False, description="Validate and report only; writes nothing. Counts equal those of the real run"),
            "data": {"type": "object", "description": desc, "additionalProperties": True, "properties": {k: arr({"type": "object"}, maxItems=10000) for k in keys}}}}
    req("SpecialtiesMigrationRequest", ["pregnancyRecords", "hivRecords"], "The legacy offline state (exportJson()); only pregnancyRecords and hivRecords are read, other keys are ignored")
    req("PublicHealthMigrationRequest", ["alerts"], "The legacy offline state; only alerts are read")
    def route(path, op, tag, prod, reqname, desc):
        paths[path] = {"post": {"tags": [tag], "operationId": op, "x-opes-product": prod, "description": desc, "requestBody": {"required": True, "content": {"application/json": {"schema": ref(reqname)}}},
                                "responses": {"200": {"description": "Reconciliation report", "content": {"application/json": {"schema": ref("ReconciliationReport")}}}, "403": {"$ref": "#/components/responses/Problem"}, **err}}}
    route("/api/v1/specialties/migrations", "runSpecialtiesMigration", "specialties", "specialty-programs", "SpecialtiesMigrationRequest",
          "Admin only; flag api.specialties. Idempotent (existing ids skipped, never overwritten). Pregnancy and HIV/ART enrolments keep their ids; patients resolve through patient_access only and must belong to facilityId. HIV values are never echoed: a rejection reason names the field only. enrolledAt is the import time (the legacy records have none).")
    route("/api/v1/public-health/migrations", "runPublicHealthMigration", "public_health", "public-health-surveillance", "PublicHealthMigrationRequest",
          "Admin only; flag api.public_health. Idempotent (existing ids skipped, never overwritten). Alerts keep their ids and publishedDate (publishedAt = that date 00:00 UTC) and are scoped to facilityId.")


def typed_migrations_6e_admin(paths, schemas):
    """Legacy-export importers (Pass 6E): governance (sealed form submissions), patient_engagement (staff chat), workforce (staff shifts). Reuses the shared ReconciliationReport."""
    s_ = lambda t, **k: {"type": t, **k}
    arr = lambda items, **k: {"type": "array", "items": items, **k}
    err = {"default": {"$ref": "#/components/responses/Problem"}}
    def req(name, keys, desc):
        schemas[name] = {"type": "object", "required": ["facilityId", "data"], "properties": {
            "facilityId": s_("string", description="Facility the exported browser data belongs to"), "dryRun": s_("boolean", default=False, description="Validate and report only; writes nothing. Counts equal those of the real run"),
            "data": {"type": "object", "description": desc, "additionalProperties": True, "properties": {k: arr({"type": "object"}, maxItems=10000) for k in keys}}}}
    req("FormSubmissionMigrationRequest", ["formSubmissions"], "The legacy offline state (exportJson()); only formSubmissions is read, other keys are ignored")
    req("ChatMigrationRequest", ["chatMessages"], "The legacy offline state; only chatMessages is read")
    req("ShiftMigrationRequest", ["staffShifts"], "The legacy offline state; only staffShifts is read")
    def route(path, op, tag, prod, reqname, desc):
        paths[path] = {"post": {"tags": [tag], "operationId": op, "x-opes-product": prod, "description": desc, "requestBody": {"required": True, "content": {"application/json": {"schema": ref(reqname)}}},
                                "responses": {"200": {"description": "Reconciliation report", "content": {"application/json": {"schema": ref("ReconciliationReport")}}}, "403": {"$ref": "#/components/responses/Problem"}, **err}}}
    route("/api/v1/governance/migrations/form-submissions", "runFormSubmissionMigration", "governance", "platform-governance", "FormSubmissionMigrationRequest",
          "Admin only; flag api.governance. Idempotent (existing ids skipped, never overwritten). Each submission's seal is re-computed with the server algorithm; a record whose legacy verificationHash differs is rejected ('seal mismatch') and never re-sealed. The locked form version must exist; patients resolve through patient_access only.")
    route("/api/v1/patient-engagement/migrations/chat-messages", "runChatMigration", "patient_engagement", "patient-messaging", "ChatMigrationRequest",
          "Admin only; flag api.patient_engagement. Idempotent. Message bodies may contain PHI and never appear in rejection reasons, logs or events.")
    route("/api/v1/workforce/migrations/staff-shifts", "runShiftMigration", "workforce", "hr-payroll", "ShiftMigrationRequest",
          "Admin only; flag api.workforce. Idempotent. endTime must be after startTime; a shift overlapping another non-absent shift of the same person (in the database or earlier in the same file) is rejected.")


def typed_migrations_6e_tariff(paths, schemas):
    """Legacy-export importer (Pass 6E, D166-D167): revenue_cycle tariff price list and append-only accounting journal. Reuses the shared ReconciliationReport."""
    s_ = lambda t, **k: {"type": t, **k}
    arr = lambda items, **k: {"type": "array", "items": items, **k}
    schemas["TariffLedgerMigrationRequest"] = {"type": "object", "required": ["facilityId", "data"], "properties": {
        "facilityId": s_("string", description="Facility the exported browser data belongs to"), "dryRun": s_("boolean", default=False, description="Validate and report only; writes nothing. Counts equal those of the real run"),
        "data": {"type": "object", "description": "The legacy offline state; only tariffPrices and accountingJournal are read. Money must be whole XAF", "additionalProperties": True,
                 "properties": {k: arr({"type": "object"}, maxItems=10000) for k in ["tariffPrices", "accountingJournal"]}}}}
    paths["/api/v1/revenue-cycle/tariff-migrations"] = {"post": {"tags": ["revenue_cycle"], "operationId": "runTariffLedgerMigration", "x-opes-product": "billing-payments",
        "description": "Admin only; flag api.revenue_cycle. Idempotent (existing ids skipped, never overwritten). Journal entries are checked and rejected, never fixed: whole positive XAF, distinct debit/credit accounts, tariff-update amounts recomputed as |new - old|. Legacy voucher numbers are kept when valid and unique; the voucher counter is raised past them.",
        "requestBody": {"required": True, "content": {"application/json": {"schema": ref("TariffLedgerMigrationRequest")}}},
        "responses": {"200": {"description": "Reconciliation report", "content": {"application/json": {"schema": ref("ReconciliationReport")}}}, "403": {"$ref": "#/components/responses/Problem"}, "default": {"$ref": "#/components/responses/Problem"}}}}


def typed_migrations_6j_research(paths, schemas):
    """Legacy-export importer (Pass 6J, D214-D216): research_ctms licensing agreements (+ insert-only ledger), scrubbing log, de-identification pipelines. Reuses the shared ReconciliationReport."""
    s_ = lambda t, **k: {"type": t, **k}
    arr = lambda items, **k: {"type": "array", "items": items, **k}
    schemas["ResearchMigrationRequest"] = {"type": "object", "required": ["facilityId", "data"], "properties": {
        "facilityId": s_("string", description="Facility the exported browser data belongs to"), "dryRun": s_("boolean", default=False, description="Validate and report only; writes nothing. Counts equal those of the real run"),
        "data": {"type": "object", "description": "The legacy offline state (exportJson()); only licensingAgreements, scrubbingLogs and deidentificationPipelines are read, other keys are ignored. Money must be whole XAF", "additionalProperties": True,
                 "properties": {k: arr({"type": "object"}, maxItems=10000) for k in ["licensingAgreements", "scrubbingLogs", "deidentificationPipelines"]}}}}
    paths["/api/v1/research-ctms/migrations"] = {"post": {"tags": ["research_ctms"], "operationId": "runResearchMigration", "x-opes-product": "de-identified-research-data",
        "description": "Admin only; flag api.research_ctms. Idempotent (existing ids skipped, never overwritten). Licensing: whole XAF only (fractional or negative rejected, never rounded); a signed agreement's seal is re-computed with the server algorithm and a mismatch is rejected ('seal mismatch'), never re-sealed; deliveries become insert-only ledger rows. Scrubbing log: insert-only; reasons name fields, never free text. Pipelines: a pipeline without a storable salt is rejected, no salt is generated; salts never appear in reasons, events or the report.",
        "requestBody": {"required": True, "content": {"application/json": {"schema": ref("ResearchMigrationRequest")}}},
        "responses": {"200": {"description": "Reconciliation report", "content": {"application/json": {"schema": ref("ReconciliationReport")}}}, "403": {"$ref": "#/components/responses/Problem"}, "default": {"$ref": "#/components/responses/Problem"}}}}


def typed_interop_partners(paths, schemas):
    """Module 86: partner endpoint registry (clinic-entered, never called) and FHIR R4 dry-run validator (stores nothing). Flag api.interop_partners (default OFF). Admin only."""
    s_ = lambda t, **k: {"type": t, **k}
    prob = {"$ref": "#/components/responses/Problem"}
    proto = s_("string", enum=["HL7-FHIR-R4", "DHIS2-REST", "MINSANTE-MPI-SOAP/REST"])
    pprops = {"name": s_("string", maxLength=120), "baseUrl": s_("string", description="https:// URL, max 500"), "active": s_("boolean", description="Create: defaults to true. Update: defaults to true when omitted.")}
    schemas["InteropPartnerCreateRequest"] = {"type": "object", "required": ["name", "protocol", "baseUrl"], "properties": {**pprops, "protocol": proto}}
    schemas["InteropPartnerUpdateRequest"] = {"type": "object", "required": ["name", "baseUrl"], "properties": {**pprops, "protocol": {**proto, "description": "Optional; omitted keeps the current protocol, otherwise it is validated and persisted."}}}
    schemas["InteropPartnerView"] = {"type": "object", "required": ["id", "name", "protocol", "baseUrl", "active", "version"], "properties": {"id": s_("string"), "name": s_("string"), "protocol": proto, "baseUrl": s_("string"), "active": s_("boolean"),
        "version": s_("integer"), "createdBy": s_("string"), "createdAt": s_("string", format="date-time"), "updatedAt": s_("string", format="date-time")}}
    schemas["InteropPartnerPage"] = {"type": "object", "required": ["items"], "properties": {"items": {"type": "array", "items": ref("InteropPartnerView")}, "nextCursor": {"type": ["string", "null"]}}}
    schemas["FhirDryRunResult"] = {"type": "object", "required": ["valid", "errors", "medicationDispenseCount"], "properties": {"valid": s_("boolean"), "errors": {"type": "array", "items": s_("string")}, "medicationDispenseCount": s_("integer")}}
    base = "/api/v1/research-ctms/interop-partners"
    common = {"tags": ["interop_partners"], "x-opes-product": "de-identified-research-data"}
    idem = {"name": "Idempotency-Key", "in": "header", "required": True, "schema": s_("string")}
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("string"), "description": "Version from the ETag of the last read"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    body = lambda n: {"required": True, "content": {"application/json": {"schema": ref(n)}}}
    ok = lambda d, n: {"description": d, "content": {"application/json": {"schema": ref(n)}}}
    paths[base] = {
        "get": {**common, "operationId": "listInteropPartners", "description": "Admin only; flag api.interop_partners.", "parameters": [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}],
                "responses": {"200": ok("Page", "InteropPartnerPage"), "403": prob, "default": prob}},
        "post": {**common, "operationId": "createInteropPartner", "description": "Admin only. Records a partner endpoint; nothing is called.", "parameters": [idem], "requestBody": body("InteropPartnerCreateRequest"),
                 "responses": {"201": ok("Created", "InteropPartnerView"), "403": prob, "default": prob}}}
    paths[base + "/{id}"] = {
        "get": {**common, "operationId": "getInteropPartner", "description": "Admin only. ETag carries the version.", "parameters": [pid], "responses": {"200": ok("Partner", "InteropPartnerView"), "403": prob, "default": prob}},
        "put": {**common, "operationId": "updateInteropPartner", "description": "Admin only; If-Match required (409 on mismatch).", "parameters": [pid, ifm], "requestBody": body("InteropPartnerUpdateRequest"),
                "responses": {"200": ok("Updated", "InteropPartnerView"), "403": prob, "default": prob}}}
    paths[base + "/fhir-dry-run"] = {"post": {**common, "operationId": "dryRunFhirBundle", "description": "Admin only. DRY RUN: validates the structure of a FHIR R4 Bundle; stores nothing, calls nothing.",
        "requestBody": {"required": True, "content": {"application/json": {"schema": {"type": "object", "additionalProperties": True}}}}, "responses": {"200": ok("Validation result", "FhirDryRunResult"), "403": prob, "default": prob}}}


def typed_remote_consults(paths, schemas):
    """Typed remote (tele) consultations (Pass 5D, D80). Flag api.outpatient_clinical (default OFF). Status vocabulary and 'any status may follow any other' are exactly the TypeScript behaviour; no routing rules."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    st = s_("string", enum=["queued", "active", "completed", "canceled"])
    pr = s_("string", enum=["routine", "urgent", "emergency"])
    ty = ["video", "audio"]
    schemas["RemoteConsultRequest"] = {"type": "object", "required": ["patientId", "priority", "reason"], "properties": {"patientId": s_("string"), "requestingClinician": nul("string", description="Defaults to the authenticated actor"),
        "consultantName": nul("string"), "priority": pr, "consultationType": nul("string", enum=ty + [None]), "reason": s_("string", minLength=1), "meetingUrl": nul("string", description="Supplied by the caller; the server invents no meeting host")}}
    schemas["RemoteConsult"] = {"type": "object", "required": ["id", "patientId", "patientName", "requestingClinician", "priority", "status", "reason", "requestedAt", "version"], "properties": {
        "id": s_("string"), "facilityId": nul("string"), "patientId": s_("string"), "patientName": s_("string"), "clinicNumber": nul("string"), "requestingClinician": s_("string"), "consultantName": nul("string"),
        "priority": pr, "status": st, "reason": s_("string"), "meetingUrl": nul("string"), "consultationType": nul("string", enum=ty + [None]), "durationMinutes": nul("integer", minimum=1), "consultationNotes": nul("string"),
        "followUpId": nul("string", description="Set when escalated from a follow-up"), "requestedAt": s_("string", format="date-time"), "completedAt": nul("string", format="date-time"), "version": s_("integer", format="int64")}}
    schemas["RemoteConsultPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("RemoteConsult")), "nextCursor": nul("string")}}
    schemas["RemoteConsultStatusRequest"] = {"type": "object", "required": ["status"], "properties": {"status": st, "notes": nul("string"), "durationMinutes": nul("integer", minimum=1)}}
    schemas["FollowUpEscalateRequest"] = {"type": "object", "required": ["consultantName"], "properties": {"consultantName": s_("string", minLength=1), "meetingUrl": nul("string")}}
    schemas["FollowUpEscalation"] = {"type": "object", "required": ["consult", "followUp"], "properties": {"consult": ref("RemoteConsult"), "followUp": ref("FollowUp")}}
    err = {"default": {"$ref": "#/components/responses/Problem"}}
    bad = {"400": {"$ref": "#/components/responses/Problem"}}
    nf = {"404": {"$ref": "#/components/responses/Problem"}}
    tag, prod = ["outpatient_clinical"], "clinical-records"
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    base = "/api/v1/outpatient-clinical"
    paths[base + "/remote-consults"] = {
        "get": {"tags": tag, "operationId": "listRemoteConsults", "x-opes-product": prod, "description": "Newest first. The clinician inbox is status=queued; no routing or priority ordering exists in the TypeScript app.",
                "parameters": [{"name": "status", "in": "query", "schema": st}, {"name": "patientId", "in": "query", "schema": s_("string")}] + cl, "responses": {**jok("200", "Page", ref("RemoteConsultPage")), **err}},
        "post": {"tags": tag, "operationId": "createRemoteConsult", "x-opes-product": prod, "parameters": [idp], "requestBody": jbody("RemoteConsultRequest"),
                 "responses": {**jok("201", "Queued", ref("RemoteConsult")), **bad, "403": {"$ref": "#/components/responses/Problem"}, **nf, "409": {"$ref": "#/components/responses/Problem"}, **err}}}
    paths[base + "/remote-consults/{id}"] = {"get": {"tags": tag, "operationId": "getRemoteConsult", "x-opes-product": prod, "parameters": [pid], "responses": {**jok("200", "OK", ref("RemoteConsult")), **nf, **err}}}
    paths[base + "/remote-consults/{id}/status"] = {"post": {"tags": tag, "operationId": "updateRemoteConsultStatus", "x-opes-product": prod, "description": "Any status may follow any other; completed stamps completedAt; notes and duration replace the stored value only when supplied.",
        "parameters": [pid], "requestBody": jbody("RemoteConsultStatusRequest"), "responses": {**jok("200", "Updated", ref("RemoteConsult")), **bad, **nf, **err}}}
    paths[base + "/follow-ups/{id}/escalate-to-consult"] = {"post": {"tags": tag, "operationId": "escalateFollowUpToConsult", "x-opes-product": prod,
        "description": "Queues a video consult (urgent when the follow-up requires a visit, otherwise routine) and marks the follow-up contacted, in one transaction.", "parameters": [pid, idp],
        "requestBody": jbody("FollowUpEscalateRequest"), "responses": {**jok("201", "Escalated", ref("FollowUpEscalation")), **bad, **nf, "409": {"$ref": "#/components/responses/Problem"}, **err}}}


def typed_api_keys(paths, schemas):
    """API clients, keys, usage (Pass 7.1/7.2 part 1). Platform flag opes.api-keys.enabled AND tenant flag api.keys (both default OFF => 404). Admin login only."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    prods = ["analytics-ai", "billing-claims", "billing-payments", "clinical-records", "e-prescribing-pharmacy", "hr-payroll", "inpatient-ward-management", "lab-imaging-results",
             "patient-health-id", "patient-messaging", "platform-governance", "public-health-surveillance", "resource-scheduling", "specialty-programs"]
    schemas["ApiClientRequest"] = {"type": "object", "required": ["name"], "properties": {"name": s_("string", minLength=1, maxLength=120, description="Unique among active clients (case-insensitive)"),
        "facilityIds": arr(s_("string")), "rateLimitPerMinute": nul("integer", minimum=1, maximum=100000, description="Overrides the per-key default limit of this client's keys")}}
    schemas["ApiClient"] = {"type": "object", "required": ["id", "name", "status", "facilityIds", "createdAt"], "properties": {"id": s_("string"), "name": s_("string"), "status": s_("string", enum=["active", "revoked"]),
        "facilityIds": arr(s_("string")), "rateLimitPerMinute": nul("integer"), "createdAt": s_("string", format="date-time"), "revokedAt": nul("string", format="date-time")},
        "description": "facilityIds empty = whole tenant (facility scope is optional)."}
    schemas["ApiClientPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("ApiClient")), "nextCursor": nul("string")}}
    schemas["ApiKeyScope"] = {"type": "object", "required": ["product", "access"], "properties": {"product": s_("string", enum=prods, description="An x-opes-product value"), "access": s_("string", enum=["read", "write"], description="read = GET/HEAD; write = every method (includes read)")}}
    schemas["ApiKeyRequest"] = {"type": "object", "required": ["scopes"], "properties": {"scopes": {"type": "array", "minItems": 1, "items": ref("ApiKeyScope")}, "ttlDays": nul("integer", minimum=1, description="Placeholder default 90, maximum 365 (owner input)")}}
    schemas["ApiKeyRotateRequest"] = {"type": "object", "properties": {"overlapDays": nul("integer", minimum=0, description="The old key keeps working this long (placeholder default 7, max 30)"), "ttlDays": nul("integer", minimum=1)}}
    schemas["ApiKeyView"] = {"type": "object", "required": ["id", "clientId", "prefix", "scopes", "status", "createdAt", "expiresAt"], "properties": {"id": s_("string"), "clientId": s_("string"), "prefix": s_("string", description="Public lookup handle; not secret"),
        "scopes": arr(ref("ApiKeyScope")), "status": s_("string", enum=["active", "expired", "revoked"]), "createdAt": s_("string", format="date-time"), "expiresAt": s_("string", format="date-time"),
        "revokedAt": nul("string", format="date-time"), "rotatedTo": nul("string")}}
    schemas["ApiKeyPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("ApiKeyView")), "nextCursor": nul("string")}}
    schemas["ApiKeyIssued"] = {"type": "object", "required": ["key", "apiKey"], "properties": {"key": ref("ApiKeyView"), "apiKey": s_("string", description="The full key (opk_<prefix>_<secret>), returned ONLY in this response. Only its SHA-256 is stored. Send as 'Authorization: ApiKey <key>'.")}}
    schemas["ApiUsageRow"] = {"type": "object", "required": ["day", "keyId", "productId", "calls", "errors", "rateLimited"], "properties": {"day": s_("string", format="date"), "keyId": s_("string"), "productId": s_("string", description="'-' when the path belongs to no product"),
        "calls": s_("integer", format="int64"), "errors": s_("integer", format="int64", description="Responses with status >= 400, excluding rate-limited"), "rateLimited": s_("integer", format="int64")}}
    schemas["ApiUsagePage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("ApiUsageRow")), "nextCursor": nul("string")}}
    err = {"default": {"$ref": "#/components/responses/Problem"}}
    bad = {"400": {"$ref": "#/components/responses/Problem"}}
    nf = {"404": {"$ref": "#/components/responses/Problem"}}
    forb = {"403": {"$ref": "#/components/responses/Problem"}, "409": {"$ref": "#/components/responses/Problem"}}
    tag, prod = ["platform"], "platform"
    sec = [{"bearerAuth": []}]
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    base = "/api/v1/platform"
    paths[base + "/api-clients"] = {
        "get": {"tags": tag, "operationId": "listApiClients", "x-opes-product": prod, "security": sec, "description": "Tenant admin only (own tenant).", "parameters": cl, "responses": {**jok("200", "Page", ref("ApiClientPage")), **forb, **err}},
        "post": {"tags": tag, "operationId": "createApiClient", "x-opes-product": prod, "security": sec, "description": "Tenant admin only. A facility-limited admin can only list its own facilities.", "requestBody": jbody("ApiClientRequest"),
                 "responses": {**jok("201", "Created", ref("ApiClient")), **bad, **forb, **err}}}
    paths[base + "/api-clients/{id}/revoke"] = {"post": {"tags": tag, "operationId": "revokeApiClient", "x-opes-product": prod, "security": sec, "description": "Revokes the client and every key it has; idempotent.", "parameters": [pid],
        "responses": {**jok("200", "Revoked", ref("ApiClient")), **forb, **nf, **err}}}
    paths[base + "/api-clients/{id}/keys"] = {
        "get": {"tags": tag, "operationId": "listApiKeys", "x-opes-product": prod, "security": sec, "description": "Never returns a secret.", "parameters": [pid] + cl, "responses": {**jok("200", "Page", ref("ApiKeyPage")), **forb, **nf, **err}},
        "post": {"tags": tag, "operationId": "issueApiKey", "x-opes-product": prod, "security": sec, "description": "The full key is in this response only (shown once).", "parameters": [pid], "requestBody": jbody("ApiKeyRequest"),
                 "responses": {**jok("201", "Issued", ref("ApiKeyIssued")), **bad, **forb, **nf, **err}}}
    paths[base + "/api-keys/{id}/revoke"] = {"post": {"tags": tag, "operationId": "revokeApiKey", "x-opes-product": prod, "security": sec, "description": "Immediate and final; idempotent.", "parameters": [pid],
        "responses": {**jok("200", "Revoked", ref("ApiKeyView")), **forb, **nf, **err}}}
    paths[base + "/api-keys/{id}/rotate"] = {"post": {"tags": tag, "operationId": "rotateApiKey", "x-opes-product": prod, "security": sec,
        "description": "Issues a successor with the same scopes; the old key stops working after overlapDays (never extended).", "parameters": [pid],
        "requestBody": {"required": False, "content": {"application/json": {"schema": ref("ApiKeyRotateRequest")}}}, "responses": {**jok("201", "Rotated", ref("ApiKeyIssued")), **bad, **forb, **nf, **err}}}
    paths[base + "/api-usage"] = {"get": {"tags": tag, "operationId": "getApiUsage", "x-opes-product": prod, "security": sec,
        "description": "The caller's own tenant, aggregated per day, key and product (UTC days, at most 92 days). Counts only: no payloads or personal data.",
        "parameters": [{"name": "from", "in": "query", "schema": s_("string", format="date")}, {"name": "to", "in": "query", "schema": s_("string", format="date")},
                       {"name": "product", "in": "query", "schema": s_("string", enum=prods)}, {"name": "keyId", "in": "query", "schema": s_("string")}] + cl,
        "responses": {**jok("200", "Page", ref("ApiUsagePage")), **bad, **forb, **err}}}


def typed_integration_gateway(paths, schemas):
    """D1590: integration gateway contracts under patient-access. Admin only for nodes and test runs; flag api.integration_gateway (default OFF => 404). Metadata only, no secrets, no outbound calls."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    P = {"$ref": "#/components/responses/Problem"}
    err, bad, forb, nf, pre, conf = {"default": P}, {"400": P}, {"403": P}, {"404": P}, {"412": P}, {"409": P}
    tag, prod = ["patient_access"], "patient-health-id"
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("integer", format="int64", minimum=1), "description": "Current version of the node (412 on mismatch)"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    kinds = s_("string", enum=["mpi", "fhir", "hl7v2", "other"])
    schemas["GatewayNodeInput"] = {"type": "object", "required": ["name", "kind", "endpointUrl"], "properties": {
        "name": s_("string", maxLength=120), "kind": kinds, "endpointUrl": s_("string", maxLength=500, description="https only; no embedded credentials"),
        "secretRef": nul("string", description="The NAME of a secret held elsewhere; never a secret value"), "enabled": s_("boolean", default=False)}}
    schemas["GatewayNode"] = {"type": "object", "required": ["id", "name", "kind", "endpointUrl", "enabled", "version", "updatedAt"], "properties": {
        "id": s_("string"), "name": s_("string"), "kind": kinds, "endpointUrl": s_("string"), "secretRef": nul("string"), "enabled": s_("boolean"), "version": s_("integer", format="int64"), "updatedAt": s_("string", format="date-time")}}
    schemas["InteropTestRunInput"] = {"type": "object", "required": ["outcome"], "properties": {"outcome": s_("string", enum=["passed", "failed", "skipped"]), "note": nul("string", maxLength=500)}}
    schemas["InteropTestRun"] = {"type": "object", "required": ["id", "nodeId", "outcome", "recordedBy", "recordedAt"], "properties": {
        "id": s_("string"), "nodeId": s_("string"), "outcome": s_("string"), "note": nul("string"), "recordedBy": s_("string"), "recordedAt": s_("string", format="date-time")}}
    schemas["MpiQuery"] = {"type": "object", "properties": {"nationalHealthId": nul("string"), "phone": nul("string")}, "description": "At least one of the two is required"}
    schemas["MpiMatch"] = {"type": "object", "required": ["patientId", "clinicNumber", "fullName", "matchedFields"], "properties": {
        "patientId": s_("string"), "clinicNumber": s_("string"), "fullName": s_("string"), "matchedFields": arr(s_("string", enum=["nationalHealthId", "phone"]))}}
    schemas["MpiImportCheck"] = {"type": "object", "required": ["status", "matches"], "properties": {"status": s_("string", enum=["new", "duplicate"]), "matches": arr(ref("MpiMatch"))}}
    b = "/api/v1/patient-access/gateway"
    paths[b + "/nodes"] = {
        "get": {"tags": tag, "operationId": "listGatewayNodes", "x-opes-product": prod, "description": "Admin only.", "responses": {**jok("200", "Nodes", arr(ref("GatewayNode"))), **forb, **nf, **err}},
        "post": {"tags": tag, "operationId": "createGatewayNode", "x-opes-product": prod, "description": "Admin only. Metadata only; the server never calls the endpoint. Idempotent per Idempotency-Key.", "parameters": [idp], "requestBody": jbody("GatewayNodeInput"),
                 "responses": {**jok("201", "Created", ref("GatewayNode")), **bad, **forb, **nf, **conf, **err}}}
    paths[b + "/nodes/{id}"] = {
        "put": {"tags": tag, "operationId": "updateGatewayNode", "x-opes-product": prod, "description": "Admin only.", "parameters": [pid, ifm], "requestBody": jbody("GatewayNodeInput"),
                "responses": {**jok("200", "Updated", ref("GatewayNode")), **bad, **forb, **nf, **pre, **err}},
        "delete": {"tags": tag, "operationId": "deleteGatewayNode", "x-opes-product": prod, "description": "Admin only. 412 when the version differs or runs reference the node (disable it instead).", "parameters": [pid, ifm],
                   "responses": {"204": {"description": "Deleted"}, **forb, **nf, **pre, **err}}}
    paths[b + "/nodes/{id}/test-runs"] = {
        "get": {"tags": tag, "operationId": "listInteropTestRuns", "x-opes-product": prod, "description": "Admin only. Newest first, at most 100.", "parameters": [pid], "responses": {**jok("200", "Runs", arr(ref("InteropTestRun"))), **forb, **nf, **err}},
        "post": {"tags": tag, "operationId": "recordInteropTestRun", "x-opes-product": prod, "description": "Admin only. Insert-only log of an operator-supplied result; nothing is dispatched.", "parameters": [pid, idp], "requestBody": jbody("InteropTestRunInput"),
                 "responses": {**jok("201", "Recorded", ref("InteropTestRun")), **bad, **forb, **nf, **conf, **err}}}
    paths[b + "/mpi/search"] = {"post": {"tags": tag, "operationId": "searchMpiLocal", "x-opes-product": prod, "description": "Searches the LOCAL registry with the existing duplicate rule (national health id or phone). No external call.",
        "requestBody": jbody("MpiQuery"), "responses": {**jok("200", "Matches", arr(ref("MpiMatch"))), **bad, **nf, **err}}}
    paths[b + "/mpi/import-check"] = {"post": {"tags": tag, "operationId": "checkMpiImport", "x-opes-product": prod, "description": "Reports whether an MPI patient would duplicate a local one. Creates nothing; import dispatch is configuration only.",
        "requestBody": jbody("MpiQuery"), "responses": {**jok("200", "Result", ref("MpiImportCheck")), **bad, **nf, **err}}}


def typed_my_subscription(paths, schemas):
    """D1580: the calling tenant's own platform subscription (read only). Admin only; flag api.platform_subscription (default OFF => 404). Unset values stay null and are listed in `unconfigured`."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    P = {"$ref": "#/components/responses/Problem"}
    schemas["MySubscriptionEntitlements"] = {"type": "object", "properties": {
        "maxBeds": nul("integer"), "maxActiveStaffUsers": nul("integer"), "maxFacilities": nul("integer"), "apiModules": arr(s_("string"))}}
    schemas["MySubscription"] = {"type": "object", "required": ["planId", "planName", "status", "billingCycle", "currency", "entitlements", "unconfigured"], "properties": {
        "planId": s_("string", description="UNCONFIGURED when the tenant has no subscription"), "planName": s_("string"), "status": s_("string"), "billingCycle": s_("string"),
        "monthlyFeeXaf": nul("integer", format="int64", description="Whole XAF; null = UNCONFIGURED"), "currency": s_("string", enum=["XAF"]),
        "trialStartedAt": nul("string", format="date-time"), "trialEndsAt": nul("string", format="date-time"), "entitlements": ref("MySubscriptionEntitlements"),
        "unconfigured": arr(s_("string", description="Names of fields the platform admin has not configured"))}}
    paths["/api/v1/platform/my-subscription"] = {"get": {"tags": ["platform"], "operationId": "getMySubscription", "x-opes-product": "platform", "security": [{"bearerAuth": []}],
        "description": "Tenant admin only (own tenant). Read only; values are exactly what the platform admin configured. Billing standing is a separate endpoint (GET /api/v1/platform/billing-standing).",
        "responses": {**jok("200", "The subscription", ref("MySubscription")), "403": P, "404": P, "default": P}}}


def typed_sync_review(paths, schemas):
    """Human review queue of the offline sync (Pass 6L, D260). Registered with opes.sync.enabled. Admin login only; product 'platform' (no API-key access)."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    P = {"$ref": "#/components/responses/Problem"}
    tag, prod, sec = ["platform"], "platform", [{"bearerAuth": []}]
    schemas["SyncReviewResolution"] = {"type": "object", "required": ["decision", "resolvedBy", "resultStatus", "resolvedAt"], "properties": {
        "decision": s_("string", enum=["accept_server", "reapply_client", "reject"]), "resolvedBy": s_("string"), "note": nul("string"),
        "resultStatus": s_("string", enum=["kept_server", "applied", "rejected"]), "resultVersion": nul("integer", format="int64"), "resultDetail": nul("string"),
        "resolvedAt": s_("string", format="date-time")}}
    schemas["SyncReviewItem"] = {"type": "object", "required": ["reviewId", "entity", "recordId", "clientVersion", "serverVersion", "payloadJson", "reason", "status", "createdAt"], "properties": {
        "reviewId": s_("string", format="uuid"), "facilityId": nul("string"), "entity": s_("string"), "recordId": s_("string"), "clientVersion": s_("integer", format="int64"),
        "serverVersion": s_("integer", format="int64"), "payloadJson": s_("string", description="The parked client change, verbatim"), "reason": s_("string"),
        "status": s_("string", enum=["pending", "resolved"]), "createdAt": s_("string", format="date-time"), "resolution": {"oneOf": [ref("SyncReviewResolution"), {"type": "null"}]}}}
    schemas["SyncReviewPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("SyncReviewItem")), "nextCursor": nul("string")}}
    schemas["SyncReviewResolveRequest"] = {"type": "object", "required": ["decision"], "properties": {"decision": s_("string", enum=["accept_server", "reapply_client", "reject"]), "note": nul("string", maxLength=500)}}
    adm = "Tenant admin only; facility-scoped (items of facilities the caller may not access are invisible)."
    base = "/api/v1/platform/sync-review"
    rid = {"name": "reviewId", "in": "path", "required": True, "schema": s_("string", format="uuid")}
    paths[base] = {"get": {"tags": tag, "operationId": "listSyncReviewItems", "x-opes-product": prod, "security": sec, "description": adm + " Oldest first; cursor = last reviewId of the previous page.",
        "parameters": [{"name": "status", "in": "query", "schema": s_("string", enum=["pending", "resolved"])}, {"name": "entity", "in": "query", "schema": s_("string")},
                       {"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}],
        "responses": {**jok("200", "Page of review items", ref("SyncReviewPage")), "400": P, "403": P, "default": P}}}
    schemas["SyncReviewHealth"] = {"type": "object", "required": ["pending", "resolved", "resolvedLast24h", "rejectedLast24h"], "properties": {
        "pending": s_("integer", format="int64"), "resolved": s_("integer", format="int64"), "oldestPendingAt": nul("string", format="date-time"),
        "resolvedLast24h": s_("integer", format="int64"), "rejectedLast24h": s_("integer", format="int64")}}
    paths[base + "/health"] = {"get": {"tags": tag, "operationId": "getSyncReviewHealth", "x-opes-product": prod, "security": sec, "description": adm + " Counts only items the caller may see.",
        "responses": {**jok("200", "Sync review health", ref("SyncReviewHealth")), "403": P, "default": P}}}
    paths[base + "/{reviewId}"] = {"get": {"tags": tag, "operationId": "getSyncReviewItem", "x-opes-product": prod, "security": sec, "description": adm, "parameters": [rid],
        "responses": {**jok("200", "Review item", ref("SyncReviewItem")), "403": P, "404": P, "default": P}}}
    paths[base + "/{reviewId}/resolution"] = {"post": {"tags": tag, "operationId": "resolveSyncReviewItem", "x-opes-product": prod, "security": sec,
        "description": adm + " Resolves once and appends a resolution record. accept_server / reject write nothing to business data; reapply_client pushes the parked change again through the normal sync path against the current server version (the module handler validates it). Repeating the same decision returns the existing resolution; a different one is 409.",
        "parameters": [rid, {"name": "If-Match", "in": "header", "required": False, "schema": s_("string"), "description": "ETag from GET of the item; a stale tag on a pending item is 412."},
                       {"name": "Idempotency-Key", "in": "header", "required": False, "schema": s_("string", maxLength=128)}], "requestBody": jbody("SyncReviewResolveRequest"),
        "responses": {**jok("200", "Resolved item", ref("SyncReviewItem")), "400": P, "403": P, "404": P, "409": P, "412": P, "default": P}}}

    # Sync recovery: rejected operations (retry once manually / discard) and per-device listing
    OPST = ["pending", "retried", "discarded"]
    schemas["SyncRejectedOp"] = {"type": "object", "required": ["rejectedId", "opId", "entity", "recordId", "baseVersion", "action", "payloadJson", "reason", "status", "createdAt"], "properties": {
        "rejectedId": s_("string", format="uuid"), "opId": s_("string"), "deviceId": nul("string"), "facilityId": nul("string"), "entity": s_("string"), "recordId": s_("string"),
        "baseVersion": s_("integer", format="int64"), "action": s_("string"), "payloadJson": s_("string", description="The rejected change, as received"), "reason": s_("string"),
        "status": s_("string", enum=OPST), "createdAt": s_("string", format="date-time"), "handledBy": nul("string"), "handledAt": nul("string", format="date-time"), "handledNote": nul("string"),
        "retryStatus": nul("string", enum=["APPLIED", "DUPLICATE", "CONFLICT", "REVIEW_QUEUED", "REJECTED", None]), "retryVersion": nul("integer", format="int64"), "retryDetail": nul("string")}}
    schemas["SyncRejectedOpPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("SyncRejectedOp")), "nextCursor": nul("string")}}
    schemas["SyncRecoveryHandleRequest"] = {"type": "object", "properties": {"note": nul("string", maxLength=500)}}
    schemas["SyncDevice"] = {"type": "object", "required": ["deviceId", "operations", "pendingRejected"], "properties": {"deviceId": s_("string"), "operations": s_("integer", format="int64"),
        "lastOperationAt": nul("string", format="date-time"), "pendingRejected": s_("integer", format="int64")}}
    schemas["SyncDevicePage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("SyncDevice")), "nextCursor": nul("string")}}
    schemas["SyncDeviceOperation"] = {"type": "object", "required": ["opId", "status", "createdAt"], "properties": {"opId": s_("string"), "status": s_("string"), "facilityId": nul("string"),
        "createdAt": s_("string", format="date-time"), "rejectedId": nul("string", format="uuid"), "rejectedStatus": nul("string", enum=OPST + [None]), "reason": nul("string")}}
    schemas["SyncDeviceOperationPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("SyncDeviceOperation")), "nextCursor": nul("string")}}
    rec = "/api/v1/platform/sync-recovery/operations"
    oid = {"name": "id", "in": "path", "required": True, "schema": s_("string", format="uuid")}
    hdrs = [{"name": "If-Match", "in": "header", "required": True, "schema": s_("string"), "description": "ETag from GET of the operation; stale is 412, missing is 428."},
            {"name": "Idempotency-Key", "in": "header", "required": True, "schema": s_("string", maxLength=128), "description": "Repeating the same key and operation returns the stored outcome; a different operation under the same key is 409."}]
    rad = "Tenant admin only (role is checked before the headers or body); facility-scoped. No automatic retry exists."
    paths[rec] = {"get": {"tags": tag, "operationId": "listSyncRejectedOperations", "x-opes-product": prod, "security": sec,
        "description": rad + " Oldest first; limit is 1-200; cursor = last rejectedId of the previous page.",
        "parameters": [{"name": "status", "in": "query", "schema": s_("string", enum=OPST)}, {"name": "entity", "in": "query", "schema": s_("string")}, {"name": "deviceId", "in": "query", "schema": s_("string")},
                       {"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}],
        "responses": {**jok("200", "Page of rejected operations", ref("SyncRejectedOpPage")), "400": P, "403": P, "404": P, "default": P}}}
    paths[rec + "/{id}"] = {"get": {"tags": tag, "operationId": "getSyncRejectedOperation", "x-opes-product": prod, "security": sec, "description": rad + " Returns an ETag for If-Match.", "parameters": [oid],
        "responses": {**jok("200", "Rejected operation", ref("SyncRejectedOp")), "403": P, "404": P, "default": P}}}
    paths[rec + "/{id}/retry"] = {"post": {"tags": tag, "operationId": "retrySyncRejectedOperation", "x-opes-product": prod, "security": sec,
        "description": rad + " Re-submits the stored change ONCE through the normal sync path (operation id retry:<id>, original base version); the outcome is stored on the row. A refused retry is not queued again.",
        "parameters": [oid] + hdrs, "requestBody": {"required": False, "content": {"application/json": {"schema": ref("SyncRecoveryHandleRequest")}}},
        "responses": {**jok("200", "Handled operation", ref("SyncRejectedOp")), "400": P, "403": P, "404": P, "409": P, "412": P, "428": P, "default": P}}}
    paths[rec + "/{id}/discard"] = {"post": {"tags": tag, "operationId": "discardSyncRejectedOperation", "x-opes-product": prod, "security": sec,
        "description": rad + " Marks the operation discarded; nothing is re-submitted.", "parameters": [oid] + hdrs,
        "requestBody": {"required": False, "content": {"application/json": {"schema": ref("SyncRecoveryHandleRequest")}}},
        "responses": {**jok("200", "Handled operation", ref("SyncRejectedOp")), "400": P, "403": P, "404": P, "409": P, "412": P, "428": P, "default": P}}}
    paths["/api/v1/platform/sync/devices"] = {"get": {"tags": tag, "operationId": "listSyncDevices", "x-opes-product": prod, "security": sec,
        "description": "Tenant admin only; devices that sent X-Device-Id on push, facility-scoped. Ordered by deviceId; limit 1-200; cursor = last deviceId.",
        "parameters": [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}],
        "responses": {**jok("200", "Page of devices", ref("SyncDevicePage")), "403": P, "default": P}}}
    paths["/api/v1/platform/sync/devices/{deviceId}/operations"] = {"get": {"tags": tag, "operationId": "listSyncDeviceOperations", "x-opes-product": prod, "security": sec,
        "description": "Tenant admin only; operations one device pushed, oldest first; limit 1-200; cursor = last opId.",
        "parameters": [{"name": "deviceId", "in": "path", "required": True, "schema": s_("string")}, {"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}],
        "responses": {**jok("200", "Page of operations", ref("SyncDeviceOperationPage")), "403": P, "404": P, "default": P}}}


def typed_roles(paths, schemas):
    """Role and permission catalogue (module 87, D140-D144). Kernel (no flag). Admin login only, default deny; product 'platform' (no API-key access)."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    schemas["RolePermissionState"] = {"type": "object", "required": ["code", "label", "allowed"], "properties": {"code": s_("string"), "label": s_("string"), "allowed": s_("boolean")}}
    schemas["RoleView"] = {"type": "object", "required": ["roleKey", "name", "badge", "description", "permissions"], "properties": {"roleKey": s_("string"), "name": s_("string"), "badge": s_("string"),
        "description": s_("string"), "permissions": arr(ref("RolePermissionState"))}}
    schemas["RoleList"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("RoleView"))}}
    schemas["RolePermissionChange"] = {"type": "object", "required": ["allowed"], "properties": {"allowed": s_("boolean"), "reason": nul("string", maxLength=500)}}
    schemas["RoleAssignmentChange"] = {"type": "object", "required": ["subjectId", "roleKey"], "properties": {"subjectId": s_("string", maxLength=120), "roleKey": s_("string"), "reason": nul("string", maxLength=500)}}
    schemas["RoleAssignments"] = {"type": "object", "required": ["subjectId", "roles"], "properties": {"subjectId": s_("string"), "roles": arr(s_("string"))}}
    schemas["RoleAssignmentEvent"] = {"type": "object", "required": ["eventId", "subjectId", "roleKey", "action", "actorId", "occurredAt"], "properties": {"eventId": s_("string"), "subjectId": s_("string"), "roleKey": s_("string"),
        "action": s_("string", enum=["grant", "revoke"]), "actorId": s_("string"), "reason": nul("string"), "occurredAt": s_("string", format="date-time")}}
    schemas["RoleAssignmentEventList"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("RoleAssignmentEvent"))}}
    schemas["RolePermissionEvent"] = {"type": "object", "required": ["eventId", "roleKey", "permissionCode", "allowed", "actorId", "occurredAt"], "properties": {"eventId": s_("string"), "roleKey": s_("string"),
        "permissionCode": s_("string"), "allowed": s_("boolean"), "actorId": s_("string"), "reason": nul("string"), "occurredAt": s_("string", format="date-time")}}
    schemas["RolePermissionEventList"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("RolePermissionEvent"))}}
    P = {"$ref": "#/components/responses/Problem"}
    bad, forb, nf, err = {"400": P}, {"403": P}, {"404": P}, {"default": P}
    tag, prod, sec = ["platform"], "platform", [{"bearerAuth": []}]
    adm = "Tenant admin only (default deny); cannot escalate: only a role the caller holds, or whose every permission the caller holds."
    base = "/api/v1/platform/roles"
    lim = {"name": "limit", "in": "query", "schema": s_("integer", minimum=1, maximum=200)}
    paths[base] = {"get": {"tags": tag, "operationId": "listRoles", "x-opes-product": prod, "security": sec, "description": adm, "responses": {**jok("200", "Roles with permissions", ref("RoleList")), **forb, **err}}}
    paths[base + "/{roleKey}/permissions/{code}"] = {"put": {"tags": tag, "operationId": "setRolePermission", "x-opes-product": prod, "security": sec, "description": adm + " Appends a permission-history event.",
        "parameters": [{"name": "roleKey", "in": "path", "required": True, "schema": s_("string")}, {"name": "code", "in": "path", "required": True, "schema": s_("string")}], "requestBody": jbody("RolePermissionChange"),
        "responses": {**jok("200", "Updated role", ref("RoleView")), **bad, **forb, **nf, **err}}}
    paths[base + "/permission-history"] = {"get": {"tags": tag, "operationId": "listRolePermissionHistory", "x-opes-product": prod, "security": sec, "description": adm, "parameters": [{"name": "roleKey", "in": "query", "schema": s_("string")}, lim],
        "responses": {**jok("200", "Newest first", ref("RolePermissionEventList")), **forb, **err}}}
    paths[base + "/assignments"] = {"get": {"tags": tag, "operationId": "getRoleAssignments", "x-opes-product": prod, "security": sec, "description": adm, "parameters": [{"name": "subjectId", "in": "query", "required": True, "schema": s_("string")}],
        "responses": {**jok("200", "Active roles", ref("RoleAssignments")), **bad, **forb, **err}}}
    for op, name in (("grant", "grantRole"), ("revoke", "revokeRole")):
        paths[base + "/assignments/" + op] = {"post": {"tags": tag, "operationId": name, "x-opes-product": prod, "security": sec, "description": adm + " Idempotent; appends an event only when the state changes. Never deletes.",
            "requestBody": jbody("RoleAssignmentChange"), "responses": {**jok("200", "Active roles of the subject", ref("RoleAssignments")), **bad, **forb, **nf, **err}}}
    paths[base + "/assignment-history"] = {"get": {"tags": tag, "operationId": "listRoleAssignmentHistory", "x-opes-product": prod, "security": sec, "description": adm,
        "parameters": [{"name": "subjectId", "in": "query", "schema": s_("string")}, {"name": "roleKey", "in": "query", "schema": s_("string")}, lim], "responses": {**jok("200", "Newest first", ref("RoleAssignmentEventList")), **forb, **err}}}


def typed_user_memberships(paths, schemas):
    """User membership (identity bridge, D232). Kernel (no flag). Tenant admin login only, default deny; product 'platform' (no API-key access)."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    schemas["UserMembership"] = {"type": "object", "required": ["subjectId", "status", "facilityIds", "version"], "properties": {"subjectId": s_("string", maxLength=120, description="External identity (Firebase uid); belongs to exactly one tenant"),
        "displayName": nul("string"), "status": s_("string", enum=["active", "suspended"]), "facilityIds": arr(s_("string")), "version": s_("integer", format="int64"), "createdAt": s_("string", format="date-time"),
        "createdBy": s_("string"), "updatedAt": s_("string", format="date-time"), "updatedBy": s_("string")}}
    schemas["UserMembershipList"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("UserMembership"))}}
    schemas["UserMembershipCreate"] = {"type": "object", "required": ["subjectId"], "properties": {"subjectId": s_("string", maxLength=120), "displayName": nul("string", maxLength=160),
        "facilityIds": arr(s_("string", maxLength=64)), "reason": nul("string", maxLength=500)}}
    schemas["UserMembershipStatusChange"] = {"type": "object", "required": ["version"], "properties": {"version": s_("integer", format="int64"), "reason": nul("string", maxLength=500)}}
    schemas["UserMembershipFacilitiesChange"] = {"type": "object", "required": ["version", "facilityIds"], "properties": {"version": s_("integer", format="int64"), "facilityIds": arr(s_("string", maxLength=64)),
        "reason": nul("string", maxLength=500)}}
    schemas["UserMembershipEvent"] = {"type": "object", "required": ["eventId", "subjectId", "action", "actorId", "occurredAt"], "properties": {"eventId": s_("string"), "subjectId": s_("string"),
        "action": s_("string", enum=["create", "suspend", "reactivate", "set_facilities", "rename", "claims_publish"]), "detail": nul("string"), "actorId": s_("string"), "reason": nul("string"),
        "occurredAt": s_("string", format="date-time")}}
    schemas["UserMembershipEventList"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("UserMembershipEvent"))}}
    schemas["UserClaimSet"] = {"type": "object", "required": ["subjectId", "tenantId", "allowedFacilityIds", "roles", "enabled"], "description": "The claims that belong in the user's identity token (tenant_id, allowed_facility_ids, roles); derived on the server only",
        "properties": {"subjectId": s_("string"), "tenantId": s_("string"), "allowedFacilityIds": arr(s_("string")), "roles": arr(s_("string")), "enabled": s_("boolean")}}
    schemas["UserClaimsPublication"] = {"type": "object", "required": ["published", "detail"], "properties": {"published": s_("boolean", description="false when no claims publisher is configured (default)"), "detail": s_("string")}}
    schemas["UserMembershipReason"] = {"type": "object", "properties": {"reason": nul("string", maxLength=500)}}
    P = {"$ref": "#/components/responses/Problem"}
    bad, forb, nf, conf, err = {"400": P}, {"403": P}, {"404": P}, {"409": P}, {"default": P}
    tag, prod, sec = ["platform"], "platform", [{"bearerAuth": []}]
    adm = "Tenant admin only (default deny). A caller can only assign facilities it can itself access. Never deletes; every change is an append-only event."
    base = "/api/v1/platform/user-memberships"
    sub = {"name": "subjectId", "in": "path", "required": True, "schema": s_("string")}
    lim = {"name": "limit", "in": "query", "schema": s_("integer", minimum=1, maximum=200)}
    paths[base] = {
        "get": {"tags": tag, "operationId": "listUserMemberships", "x-opes-product": prod, "security": sec, "description": adm, "parameters": [lim], "responses": {**jok("200", "Memberships of this tenant", ref("UserMembershipList")), **forb, **err}},
        "post": {"tags": tag, "operationId": "createUserMembership", "x-opes-product": prod, "security": sec, "description": adm + " One identity belongs to ONE tenant: provisioning an identity that already exists elsewhere is a 409.",
            "requestBody": jbody("UserMembershipCreate"), "responses": {**jok("201", "Created", ref("UserMembership")), **bad, **forb, **conf, **err}}}
    paths[base + "/{subjectId}"] = {"get": {"tags": tag, "operationId": "getUserMembership", "x-opes-product": prod, "security": sec, "description": adm, "parameters": [sub],
        "responses": {**jok("200", "Membership", ref("UserMembership")), **forb, **nf, **err}}}
    for op, name, text in (("suspension", "suspendUserMembership", "Suspends the identity (claims become empty and disabled). You cannot suspend yourself."), ("reactivation", "reactivateUserMembership", "Reactivates a suspended identity.")):
        paths[base + "/{subjectId}/" + op] = {"post": {"tags": tag, "operationId": name, "x-opes-product": prod, "security": sec, "description": adm + " " + text + " Optimistic version check.", "parameters": [sub],
            "requestBody": jbody("UserMembershipStatusChange"), "responses": {**jok("200", "Updated membership", ref("UserMembership")), **bad, **forb, **nf, **conf, **err}}}
    paths[base + "/{subjectId}/facilities"] = {"put": {"tags": tag, "operationId": "setUserMembershipFacilities", "x-opes-product": prod, "security": sec, "description": adm + " Optimistic version check.", "parameters": [sub],
        "requestBody": jbody("UserMembershipFacilitiesChange"), "responses": {**jok("200", "Updated membership", ref("UserMembership")), **bad, **forb, **nf, **conf, **err}}}
    paths[base + "/{subjectId}/history"] = {"get": {"tags": tag, "operationId": "listUserMembershipHistory", "x-opes-product": prod, "security": sec, "description": adm, "parameters": [sub, lim],
        "responses": {**jok("200", "Newest first", ref("UserMembershipEventList")), **forb, **nf, **err}}}
    paths[base + "/{subjectId}/claims"] = {"get": {"tags": tag, "operationId": "getUserClaims", "x-opes-product": prod, "security": sec, "description": adm + " The claim set derived from the membership and the active role assignments.",
        "parameters": [sub], "responses": {**jok("200", "Claim set", ref("UserClaimSet")), **forb, **nf, **err}}}
    paths[base + "/{subjectId}/claims-publication"] = {"post": {"tags": tag, "operationId": "publishUserClaims", "x-opes-product": prod, "security": sec, "description": adm + " Hands the claim set to the identity-provider port. The default adapter publishes nothing and reports published=false.",
        "parameters": [sub], "requestBody": {"required": False, "content": {"application/json": {"schema": ref("UserMembershipReason")}}}, "responses": {**jok("200", "Result", ref("UserClaimsPublication")), **forb, **nf, **err}}}


# Pass 11a group B (D512-D523): generic clinical record resources. Each entry: (base path, tag, product, flag, opId stem, kinds, states, outcomes, read roles, write roles, note)
CLINICAL_RECORDS_11A_B = [
    ("/api/v1/inpatient-acute/neonatal/form-records", "inpatient_acute", "inpatient-ward-management", "api.neonatal", "NeonatalFormRecord",
     ["newborn_assessment_apgar", "birth_notification", "live_birth_certificate", "newborn_discharge_exam", "immunisation_record", "growth_curve", "developmental_milestones",
      "imci_sick_child", "perinatal_death_notification", "nicu_flow_sheet", "phototherapy_bilirubin_chart", "kangaroo_mother_care_log", "neonatal_feeding_chart"], [], [],
     "admin|clinician", "clinician", "Module 24 (blueprint 2.9 + NICU part of 2.6). Answers stored as entered: nothing is scored or plotted. linkedPatientId links a newborn to the mother."),
    ("/api/v1/diagnostics/blood-bank/form-records", "diagnostics", "lab-imaging-results", "api.blood_bank", "BloodBankFormRecord",
     ["donor_health_screening", "donor_deferral_notice", "group_crossmatch_slip", "cold_chain_issue_voucher", "transfusion_reaction_investigation", "unit_discard_log", "crossmatch_decision"], [], [],
     "admin|clinician", "clinician", "Module 17 (blueprint 2.13). CLINICAL-RISK: no compatibility or cross-match rule is computed; the slip stores the result recorded by staff. patientId optional (donor forms)."),
    ("/api/v1/diagnostics/blood-bank/units", "diagnostics", "lab-imaging-results", "api.blood_bank", "BloodUnit", ["blood_unit"], [], [],
     "admin|clinician", "admin|clinician", "Module 17 blood unit (bag) register, records only: reference = unit number, unique per tenant (409 on duplicate); facilityId required."),
    ("/api/v1/inpatient-acute/theatre/form-records", "inpatient_acute", "inpatient-ward-management", "api.theatre", "TheatreFormRecord",
     ["preop_anaesthesia_airway_assessment", "preop_nursing_checklist", "surgical_site_marking", "who_surgical_safety_checklist", "intraop_anaesthesia_chart",
      "intraop_nursing_count_sheet", "operative_procedure_report", "implant_prosthesis_log", "pacu_aldrete_recovery", "day_surgery_discharge"], [], [],
     "admin|clinician", "clinician", "Module 22 (blueprint 2.7). ASA/Aldrete/checklist answers stored as entered: nothing is scored."),
    ("/api/v1/inpatient-acute/theatre/cases", "inpatient_acute", "inpatient-ward-management", "api.theatre", "TheatreCase", ["theatre_case"],
     ["booked", "pre_op", "safety_checklist", "operation", "pacu", "transferred"], ["ward", "home"],
     "admin|clinician", "clinician", "Module 22 theatre case (13.5): created in state booked; audited BOOK_RESOURCE. No theatre fee or consumable is charged (no tariff exists)."),
    ("/api/v1/outpatient-clinical/emergency/form-records", "outpatient_clinical", "clinical-records", "api.emergency", "EmergencyFormRecord",
     ["trauma_resuscitation_flow_sheet", "sepsis_screening", "code_blue_cpr_record", "rapid_response_call", "restraint_seclusion_log", "elopement_risk_incident",
      "mci_triage_tag", "ambulance_handover"], [], [],
     "admin|clinician", "clinician", "Module 20 (blueprint 2.4, ED parts). Triage acuity stays in module 5 (preconsults); pre-hospital ePCR is module 67. Answers stored as entered."),
    ("/api/v1/outpatient-clinical/emergency/visits", "outpatient_clinical", "clinical-records", "api.emergency", "EmergencyVisit", ["emergency_visit"],
     ["arrival", "triage", "bay", "treatment", "disposition"], ["discharge", "admit", "theatre", "transfer", "death"],
     "admin|clinician", "clinician", "Module 20 ED visit (13.2): created in state arrival; audited CREATE_ENCOUNTER. Disposition records its time (outcomeAt, default now)."),
    # G1 (D1360-D1362): modules 19, 21, 23 as generic records, on the existing module flags (no new flag)
    ("/api/v1/inpatient-acute/nursing/form-records", "inpatient_acute", "inpatient-ward-management", "api.inpatient_acute", "NursingFormRecord",
     ["inpatient_admission_assessment", "nursing_care_plan", "sbar_handover", "intake_output_chart", "blood_glucose_insulin_chart", "iv_infusion_cannula_chart", "patient_education_record",
      "discharge_planning_checklist", "inpatient_discharge_summary", "braden_scale", "morse_fall_risk", "neuro_observation_gcs", "pain_assessment", "vte_risk_assessment",
      "pressure_injury_wound", "medication_administration_record", "controlled_substance_count_log", "high_alert_double_check", "blood_transfusion_monitoring"], [], [],
     "admin|clinician", "clinician", "Module 19 (blueprint 2.5). Answers stored as entered: no Braden, Morse, GCS, pain, VTE or high-alert rule is computed or enforced."),
    ("/api/v1/inpatient-acute/critical-care/form-records", "inpatient_acute", "inpatient-ward-management", "api.inpatient_acute", "CriticalCareFormRecord",
     ["sofa_apache_score_sheet", "sedation_delirium_chart", "ventilator_weaning_flow_sheet", "abg_log", "central_arterial_line_record", "tele_icu_escalation_log", "icu_admission_discharge_criteria"], [], [],
     "admin|clinician", "clinician", "Module 21 (blueprint 2.6). SOFA, APACHE II, RASS and CAM-ICU are stored as entered: nothing is scored and no escalation is triggered."),
    ("/api/v1/specialties/maternity/form-records", "specialties", "specialty-programs", "api.specialties", "MaternityFormRecord",
     ["anc_card", "birth_preparedness_plan", "partograph", "labour_delivery_record", "caesarean_checklist", "postnatal_care_mother", "pmtct_pair_register", "family_planning_log",
      "cervical_screening", "maternal_death_notification"], [], [],
     "admin|clinician", "clinician", "Module 23 (blueprint 2.8). Answers stored as entered: no partograph alert line, ANC schedule or risk threshold is computed. linkedPatientId links the infant of a PMTCT pair."),
]


def typed_11a_b(paths, schemas):
    """Pass 11a group B (D512-D523): blood bank (17), emergency department (20), theatre (22), neonatal/NICU (24) as generic records (the blueprint names
    the forms but lists no fields). Flag per module (default OFF => 404), then role (403) before the body is read, Idempotency-Key on create, If-Match on update."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    pr = {"$ref": "#/components/responses/Problem"}
    obj = {"type": "object", "additionalProperties": True, "description": "Form answers as entered (JSON object; shape-checked only, no field list is defined yet)"}
    schemas["ClinicalRecord"] = {"type": "object", "required": ["id", "kind", "answers", "recordedBy", "recordedAt", "updatedBy", "updatedAt", "version"], "properties": {
        "id": s_("string"), "facilityId": nul("string"), "patientId": nul("string"), "linkedPatientId": nul("string"), "kind": s_("string"), "reference": nul("string"),
        "status": nul("string"), "outcome": nul("string"), "outcomeAt": nul("string", format="date-time"), "answers": obj, "notes": nul("string"),
        "recordedBy": s_("string"), "recordedAt": s_("string", format="date-time"), "updatedBy": s_("string"), "updatedAt": s_("string", format="date-time"), "version": s_("integer", format="int64")}}
    schemas["ClinicalRecordPage"] = {"type": "object", "required": ["items"], "properties": {"items": {"type": "array", "items": ref("ClinicalRecord")}, "nextCursor": nul("string")}}
    schemas["ClinicalRecordUpdateRequest"] = {"type": "object", "description": "Absent/null fields keep the stored value.", "properties": {"reference": nul("string", maxLength=120), "answers": obj, "notes": nul("string", maxLength=4000)}}
    schemas["ClinicalRecordTransitionRequest"] = {"type": "object", "required": ["to"], "properties": {"to": s_("string", description="Must be the next state in the blueprint order"),
        "outcome": nul("string", description="Required on the final state only"), "outcomeAt": nul("string", format="date-time", description="Defaults to now")}}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("string"), "description": "Record version (optimistic concurrency)"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    for base, tag, prod, flag, stem, kinds, states, outcomes, rr, wr, note in CLINICAL_RECORDS_11A_B:
        req = stem + "Request"
        props = {"kind": s_("string", enum=kinds), "patientId": nul("string"), "facilityId": nul("string", description="Used only when no patient is named"),
                 "reference": nul("string", maxLength=120), "answers": obj, "notes": nul("string", maxLength=4000)}
        if "linkedPatientId" in note:
            props["linkedPatientId"] = nul("string")
        schemas[req] = {"type": "object", "required": ["kind"], "properties": props}
        filt = [{"name": "kind", "in": "query", "schema": s_("string", enum=kinds)}, {"name": "patientId", "in": "query", "schema": s_("string")}]
        if states:
            filt.append({"name": "status", "in": "query", "schema": s_("string", enum=states)})
        gate = f"Flag {flag} (default OFF => 404). Read: {rr}; write: {wr}. "
        t = [tag]
        plural = stem + "s"
        paths[base] = {
            "get": {"tags": t, "operationId": "list" + plural, "x-opes-product": prod, "description": gate + note + " Newest first.", "parameters": filt + cl,
                    "responses": {**jok("200", "Page", ref("ClinicalRecordPage")), "400": pr, "403": pr, "404": pr, "default": pr}},
            "post": {"tags": t, "operationId": "create" + stem, "x-opes-product": prod, "description": gate + note, "parameters": [idp], "requestBody": jbody(req),
                     "responses": {**jok("201", "Created", ref("ClinicalRecord")), "400": pr, "403": pr, "404": pr, "409": pr, "default": pr}}}
        paths[base + "/{id}"] = {
            "get": {"tags": t, "operationId": "get" + stem, "x-opes-product": prod, "description": gate, "parameters": [pid], "responses": {**jok("200", "OK", ref("ClinicalRecord")), "403": pr, "404": pr, "default": pr}},
            "put": {"tags": t, "operationId": "update" + stem, "x-opes-product": prod, "description": gate + "Kind, patient and status are not changed here.", "parameters": [pid, ifm],
                    "requestBody": jbody("ClinicalRecordUpdateRequest"), "responses": {**jok("200", "Updated", ref("ClinicalRecord")), "400": pr, "403": pr, "404": pr, "409": pr, "412": pr, "default": pr}}}
        if states:
            paths[base + "/{id}/transition"] = {"post": {"tags": t, "operationId": "transition" + stem, "x-opes-product": prod,
                "description": gate + "Forward only, to the next state of: " + " -> ".join(states) + ". Final state requires outcome (" + ", ".join(outcomes) + ") and records its time.",
                "parameters": [pid, ifm], "requestBody": jbody("ClinicalRecordTransitionRequest"),
                "responses": {**jok("200", "Moved", ref("ClinicalRecord")), "400": pr, "403": pr, "404": pr, "412": pr, "default": pr}}}


def typed_identity(paths, schemas):
    """Membership-enforced identity bridge (8A part 2, D237-D249), on top of the user membership of D232: who am I, the login roles of a membership,
    token exchange (option B, only when enabled). Kernel (no flag). Product 'platform' (no API-key access). Tenant, facilities and roles always
    come from verified server-side data, never from the request."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    schemas["IdentityMe"] = {"type": "object", "required": ["tenantId", "actorId", "roles", "facilityIds", "mfaVerified", "permissions"], "properties": {
        "tenantId": s_("string"), "actorId": s_("string"), "roles": arr(s_("string")), "facilityIds": {**arr(s_("string")), "description": "Server facility ids the caller may access; '*' = whole tenant"},
        "mfaVerified": s_("boolean"), "permissions": arr(s_("string")),
        "tenantStatus": nul("string", description="Subscription status of the caller's organisation; null when it has no control-plane record"),
        "warnings": {**arr(s_("string", enum=["tenant_suspended"])), "description": "Conditions the user must be told about. tenant_suspended: the organisation's subscription is suspended; work continues and nothing is deleted"}}}
    schemas["MembershipLoginRoles"] = {"type": "object", "required": ["subjectId", "roles", "version"], "properties": {"subjectId": s_("string"),
        "roles": {**arr(s_("string")), "description": "Login roles of the membership (the roles the modules check today, e.g. admin, clinician)"},
        "version": s_("integer", format="int64", description="Version of the membership (shared optimistic lock with the other membership changes)")}}
    schemas["MembershipLoginRolesChange"] = {"type": "object", "required": ["roles", "version", "reason"], "properties": {
        "roles": {**arr(s_("string")), "description": "The complete new set. A tenant admin may grant only the grantable roles (placeholder default: admin, clinician and the five desk roles triage_nurse, pharmacist, cashier, lab_technician, radiographer, D760); never saas_admin, platform_admin, research_officer, patient or fhir_partner"},
        "version": s_("integer", format="int64"), "reason": s_("string", maxLength=500)}}
    schemas["TokenExchangeRequest"] = {"type": "object", "required": ["subjectToken"], "properties": {"subjectToken": s_("string", description="The upstream (Firebase) ID token")}}
    schemas["TokenExchangeResponse"] = {"type": "object", "required": ["accessToken", "tokenType", "expiresIn"], "properties": {"accessToken": s_("string"), "tokenType": s_("string", enum=["Bearer"]), "expiresIn": s_("integer", description="Seconds")}}
    P = {"$ref": "#/components/responses/Problem"}
    bad, una, forb, nf, conf, err = {"400": P}, {"401": P}, {"403": P}, {"404": P}, {"409": P}, {"default": P}
    tag, prod, sec = ["platform"], "platform", [{"bearerAuth": []}]
    sid = {"name": "subjectId", "in": "path", "required": True, "schema": s_("string")}
    adm = "Tenant admin only (default deny). An admin cannot change its own login roles, grant a role outside the grantable list, or touch a user whose facility scope exceeds its own. "
    paths["/api/v1/platform/identity/me"] = {"get": {"tags": tag, "operationId": "getIdentityMe", "x-opes-product": prod, "security": sec,
        "description": "The caller as the server sees it (tenant, server facility ids, roles, permissions). Any authenticated caller.", "responses": {**jok("200", "Caller identity", ref("IdentityMe")), **una, **forb, **err}}}
    paths["/api/v1/platform/user-memberships/{subjectId}/login-roles"] = {
        "get": {"tags": tag, "operationId": "getMembershipLoginRoles", "x-opes-product": prod, "security": sec, "description": adm, "parameters": [sid],
            "responses": {**jok("200", "Login roles", ref("MembershipLoginRoles")), **forb, **nf, **err}},
        "put": {"tags": tag, "operationId": "setMembershipLoginRoles", "x-opes-product": prod, "security": sec,
            "description": adm + "Used when tenant, facilities and roles are read from the membership on every request (opes.security.identity.claim-source=membership): takes effect on the user's next request. Appends a membership history event.",
            "parameters": [sid], "requestBody": jbody("MembershipLoginRolesChange"), "responses": {**jok("200", "Updated", ref("MembershipLoginRoles")), **bad, **forb, **nf, **conf, **err}}}
    paths["/api/v1/platform/identity/token-exchange"] = {"post": {"tags": tag, "operationId": "exchangeIdentityToken", "x-opes-product": prod, "security": [],
        "description": "Option B only (opes.security.identity.exchange.enabled=true in firebase mode; 404 otherwise). Swaps a verified upstream ID token for a short-lived backend bearer. The subject must hold an active membership.",
        "requestBody": jbody("TokenExchangeRequest"), "responses": {**jok("200", "Backend token", ref("TokenExchangeResponse")), **una, **forb, **err}}}




def typed_webhooks(paths, schemas):
    """Outbound webhooks (Pass 7.3, API as a product). Flag api.webhooks (default OFF => 404). Admin only (placeholder). The signing secret appears only in create/rotate responses."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    page = lambda name, item: schemas.__setitem__(name, {"type": "object", "required": ["items"], "properties": {"items": arr(ref(item)), "nextCursor": nul("string")}})
    sst = ["active", "paused", "disabled"]
    dst = ["pending", "delivered", "retrying", "dead"]
    schemas["WebhookSubscriptionRequest"] = {"type": "object", "required": ["url", "eventTypes"], "properties": {
        "url": s_("string", format="uri", description="HTTPS only; no private, loopback or link-local targets (SSRF-safe); re-checked before every delivery"),
        "eventTypes": {**arr(s_("string")), "minItems": 1, "description": "Event types from the catalogue (GET .../event-types); no wildcards"},
        "description": nul("string", maxLength=500), "status": s_("string", enum=sst, description="Used by PUT only (absent = active)")}}
    schemas["WebhookSubscription"] = {"type": "object", "required": ["id", "url", "eventTypes", "status", "secretFingerprint", "version"], "properties": {
        "id": s_("string", format="uuid"), "url": s_("string"), "eventTypes": arr(s_("string")), "description": nul("string"), "status": s_("string", enum=sst),
        "secretFingerprint": s_("string", description="First 8 hex of SHA-256 of the secret: identifies which secret is active, reveals nothing"), "version": s_("integer", format="int64"),
        "createdBy": s_("string"), "createdAt": s_("string", format="date-time"), "updatedAt": s_("string", format="date-time")}}
    schemas["WebhookSubscriptionCreated"] = {"type": "object", "required": ["subscription"], "properties": {"subscription": ref("WebhookSubscription"),
        "secret": nul("string", description="Signing secret, shown ONCE (create or rotate). null on an idempotent replay.")}}
    page("WebhookSubscriptionPage", "WebhookSubscription")
    schemas["WebhookDelivery"] = {"type": "object", "required": ["id", "subscriptionId", "eventId", "eventType", "status", "attemptCount"], "properties": {
        "id": s_("string", format="uuid"), "subscriptionId": s_("string", format="uuid"), "eventId": s_("string"), "eventType": s_("string"), "status": s_("string", enum=dst),
        "attemptCount": s_("integer"), "nextAttemptAt": nul("string", format="date-time"), "lastStatusCode": nul("integer"), "lastError": nul("string"),
        "createdAt": s_("string", format="date-time"), "updatedAt": s_("string", format="date-time")}}
    page("WebhookDeliveryPage", "WebhookDelivery")
    schemas["WebhookDeliveryAttempt"] = {"type": "object", "required": ["attemptNo", "outcome"], "properties": {"attemptNo": s_("integer"), "attemptedAt": s_("string", format="date-time"),
        "outcome": s_("string", enum=["success", "failure", "blocked"]), "statusCode": nul("integer"), "error": nul("string"), "durationMs": nul("integer")}}
    schemas["WebhookDeliveryDetail"] = {"type": "object", "required": ["delivery", "attempts"], "properties": {"delivery": ref("WebhookDelivery"), "attempts": arr(ref("WebhookDeliveryAttempt"))}}
    schemas["WebhookEventTypes"] = {"type": "object", "required": ["eventTypes"], "properties": {"eventTypes": arr(s_("string"))}}
    err = {"default": {"$ref": "#/components/responses/Problem"}}
    bad = {"400": {"$ref": "#/components/responses/Problem"}}
    nf = {"404": {"$ref": "#/components/responses/Problem"}}
    forb = {"403": {"$ref": "#/components/responses/Problem"}, "409": {"$ref": "#/components/responses/Problem"}}
    tag, prod = ["platform"], "platform"
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    base = "/api/v1/platform/webhooks"
    sig = ("Deliveries are POSTed as JSON with headers Opes-Signature (t=<unix>,v1=<hex HMAC-SHA256(secret, t + '.' + body)>), Opes-Event-Id, Opes-Event-Type, Opes-Delivery-Id. "
           "Bodies carry the event envelope and the aggregate id only (no clinical or personal values). At-least-once: dedupe on Opes-Event-Id.")
    paths[base + "/event-types"] = {"get": {"tags": tag, "operationId": "listWebhookEventTypes", "x-opes-product": prod, "description": "The subscribable event types (the event catalogue).",
        "responses": {**jok("200", "Event types", ref("WebhookEventTypes")), **nf, **err}}}
    paths[base + "/subscriptions"] = {
        "get": {"tags": tag, "operationId": "listWebhookSubscriptions", "x-opes-product": prod, "parameters": cl, "responses": {**jok("200", "Page", ref("WebhookSubscriptionPage")), **bad, **forb, **nf, **err}},
        "post": {"tags": tag, "operationId": "createWebhookSubscription", "x-opes-product": prod, "description": "Admin only (placeholder). " + sig, "parameters": [idp], "requestBody": jbody("WebhookSubscriptionRequest"),
                 "responses": {**jok("201", "Created; the secret is returned once", ref("WebhookSubscriptionCreated")), **bad, **forb, **nf, **err}}}
    paths[base + "/subscriptions/{id}"] = {
        "get": {"tags": tag, "operationId": "getWebhookSubscription", "x-opes-product": prod, "parameters": [pid], "responses": {**jok("200", "OK", ref("WebhookSubscription")), **forb, **nf, **err}},
        "put": {"tags": tag, "operationId": "updateWebhookSubscription", "x-opes-product": prod, "description": "Replaces url, eventTypes, description and status. There is no hard delete: set status to disabled.", "parameters": [pid],
                "requestBody": jbody("WebhookSubscriptionRequest"), "responses": {**jok("200", "Updated", ref("WebhookSubscription")), **bad, **forb, **nf, **err}}}
    paths[base + "/subscriptions/{id}/rotate-secret"] = {"post": {"tags": tag, "operationId": "rotateWebhookSecret", "x-opes-product": prod, "description": "The old secret stops signing immediately; the new one is returned once.", "parameters": [pid],
        "responses": {**jok("200", "New secret", ref("WebhookSubscriptionCreated")), **forb, **nf, **err}}}
    paths[base + "/deliveries"] = {"get": {"tags": tag, "operationId": "listWebhookDeliveries", "x-opes-product": prod, "description": "Newest first.", "parameters": [{"name": "subscriptionId", "in": "query", "schema": s_("string")},
        {"name": "status", "in": "query", "schema": s_("string", enum=dst)}] + cl, "responses": {**jok("200", "Page", ref("WebhookDeliveryPage")), **bad, **forb, **nf, **err}}}
    paths[base + "/deliveries/{id}"] = {"get": {"tags": tag, "operationId": "getWebhookDelivery", "x-opes-product": prod, "description": "Includes the append-only attempt log.", "parameters": [pid],
        "responses": {**jok("200", "OK", ref("WebhookDeliveryDetail")), **forb, **nf, **err}}}
    paths[base + "/deliveries/{id}/redeliver"] = {"post": {"tags": tag, "operationId": "redeliverWebhook", "x-opes-product": prod, "description": "Requeues a dead or delivered delivery for a fresh retry cycle (409 when already queued).", "parameters": [pid],
        "responses": {**jok("202", "Queued", ref("WebhookDelivery")), **forb, **nf, **err}}}


def typed_migrations_5c(paths, schemas):
    """Legacy-export importers (Pass 5C): revenue_cycle cash entities, hospital_operations, workforce, governance, patient_engagement. Same report as typed_migrations."""
    s_ = lambda t, **k: {"type": t, **k}
    arr = lambda items, **k: {"type": "array", "items": items, **k}
    err = {"default": {"$ref": "#/components/responses/Problem"}}
    def req(name, keys, desc, facility=True):
        props = {"dryRun": s_("boolean", default=False, description="Validate and report only; writes nothing. Counts equal those of the real run"),
                 "data": {"type": "object", "description": desc, "additionalProperties": True, "properties": {k: arr({"type": "object"}, maxItems=10000) for k in keys}}}
        if facility: props["facilityId"] = s_("string", description="Facility the exported browser data belongs to")
        schemas[name] = {"type": "object", "required": (["facilityId"] if facility else []) + ["data"], "properties": props}
    req("CashMigrationRequest", ["conventions", "letters", "shifts"], "Payer conventions, letters of guarantee (consumed total rebuilt as ONE ledger entry) and CLOSED cashier shifts; an open shift is rejected")
    req("OperationsMigrationRequest", ["resources", "bookings"], "Resources and bookings; an overlapping non-cancelled booking or an end before the start is rejected")
    req("WorkforceMigrationRequest", ["staffEmployees", "payrollSlips"], "Staff records and payslips. Payslips are RECOMPUTED with the ported statutory rule and rejected on any mismatch; only drafts are imported")
    req("GovernanceMigrationRequest", ["terminologyConcepts", "formTemplates", "workflowRules", "changeRequests"], "Tenant-wide governance data; every record of formTemplates with one id is one version of that form; change requests are imported as draft or pending only", facility=False)
    req("EngagementMigrationRequest", ["notificationTemplates", "smsLogs"], "Templates and the SMS log; no imported log is ever 'delivered' (queued, or failed when the legacy record failed)")
    forbid = {"$ref": "#/components/responses/Problem"}
    def route(path, op, tag, prod, reqname, desc):
        paths[path] = {"post": {"tags": [tag], "operationId": op, "x-opes-product": prod, "description": desc, "requestBody": {"required": True, "content": {"application/json": {"schema": ref(reqname)}}},
                                "responses": {"200": {"description": "Reconciliation report", "content": {"application/json": {"schema": ref("ReconciliationReport")}}}, "403": forbid, **err}}}
    route("/api/v1/revenue-cycle/migrations/cash", "runCashMigration", "revenue_cycle", "billing-payments", "CashMigrationRequest", "Admin only. Whole XAF; ledger rebuilt; shift variance recomputed; counters raised past imported numbers.")
    route("/api/v1/hospital-operations/migrations", "runOperationsMigration", "hospital_operations", "resource-scheduling", "OperationsMigrationRequest", "Admin only. Overlaps rejected; a cancelled legacy booking keeps an explicit 'reason not recorded' text.")
    route("/api/v1/workforce/migrations", "runWorkforceMigration", "workforce", "hr-payroll", "WorkforceMigrationRequest", "Admin only. CLINICAL-RISK (payroll): figures are recomputed with the ported rule, never trusted; no approver, payment date or CNPS matricule is invented.")
    route("/api/v1/governance/migrations", "runGovernanceMigration", "governance", "platform-governance", "GovernanceMigrationRequest", "Admin only. All form versions kept under legacy numbers; a legacy 'approved_deployed' change request is imported as draft with a warning.")
    route("/api/v1/patient-engagement/migrations", "runEngagementMigration", "patient_engagement", "patient-messaging", "EngagementMigrationRequest", "Admin only. Imported log rows carry creator 'legacy-import' and are never 'delivered'.")


def typed_migrations_6j_consults(paths, schemas):
    """Legacy remote-consult importer (Pass 6J, D211): outpatient_clinical state.remoteConsults. Same report as typed_migrations."""
    schemas["RemoteConsultMigrationRequest"] = {"type": "object", "required": ["facilityId", "data"], "properties": {
        "facilityId": {"type": "string", "description": "Facility the exported browser data belongs to"},
        "dryRun": {"type": "boolean", "default": False, "description": "Validate and report only; writes nothing. Counts equal those of the real run"},
        "data": {"type": "object", "description": "Legacy RemoteConsultRequest records; status, priority and timestamps are kept as recorded; bad enums or timestamps are rejected per record",
                 "additionalProperties": True, "properties": {"remoteConsults": {"type": "array", "items": {"type": "object"}, "maxItems": 10000}}}}}
    paths["/api/v1/outpatient-clinical/migrations/remote-consults"] = {"post": {"tags": ["outpatient_clinical"], "operationId": "runRemoteConsultMigration", "x-opes-product": "clinical-records",
        "description": "Admin only. Patients resolved through patient_access and must belong to the facility; existing ids are skipped, never overwritten; creator 'legacy-import'.",
        "requestBody": {"required": True, "content": {"application/json": {"schema": ref("RemoteConsultMigrationRequest")}}},
        "responses": {"200": {"description": "Reconciliation report", "content": {"application/json": {"schema": ref("ReconciliationReport")}}}, "403": {"$ref": "#/components/responses/Problem"},
                      "default": {"$ref": "#/components/responses/Problem"}}}}


def typed_migrations_6j_audit(paths, schemas):
    """Legacy audit-trail importer (Pass 6J, D212): state.auditLogs / state.globalAuditLogs appended to the hash-chained audit trail through the live chain path."""
    s_ = lambda t, **k: {"type": t, **k}
    arr = lambda items, **k: {"type": "array", "items": items, **k}
    err = {"default": {"$ref": "#/components/responses/Problem"}}
    schemas["AuditMigrationRequest"] = {"type": "object", "required": ["facilityId", "data"], "properties": {
        "facilityId": s_("string", description="Facility the exported browser data belongs to; legacy tenant entries are recorded against it"),
        "dryRun": s_("boolean", default=False, description="Validate and report only; writes nothing and does not advance the chain. Counts equal those of the real run"),
        "data": {"type": "object", "description": "The legacy offline state; only auditLogs and globalAuditLogs are read", "additionalProperties": True,
                 "properties": {k: arr({"type": "object"}, maxItems=10000) for k in ["auditLogs", "globalAuditLogs"]}}}}
    paths["/api/v1/governance/migrations/audit-entries"] = {"post": {"tags": ["governance"], "operationId": "runAuditTrailMigration", "x-opes-product": "platform-governance",
        "description": "Admin only; flag api.governance. Each chain is appended in legacy timestamp order (stable by id) through the server's chain-append path: the server computes sequence and SHA-256 hashes; "
                       "legacy time, actor (legacy:<id> + display name), ip and id are kept and hashed. Existing legacy ids are skipped. Unknown action/status values are rejected. "
                       "globalAuditLogs: only entries whose facilityId is the importing facility, and only for a caller who also holds saas_admin; other entries are rejected "
                       "('platform-wide audit entries have no tenant home'). Rejection reasons never echo details text.",
        "requestBody": {"required": True, "content": {"application/json": {"schema": ref("AuditMigrationRequest")}}},
        "responses": {"200": {"description": "Reconciliation report", "content": {"application/json": {"schema": ref("ReconciliationReport")}}}, "403": {"$ref": "#/components/responses/Problem"}, **err}}}


def typed_mpi_duplicates(paths, schemas):
    """Duplicate detection (read only) and merge-REQUEST records, patient_access (D180-D184). Nothing merges or moves data."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    err = {"default": {"$ref": "#/components/responses/Problem"}}
    tag, prod = ["patient_access"], "patient-health-id"
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    schemas["DuplicateSide"] = {"type": "object", "required": ["patientId", "clinicNumber", "fullName"], "properties": {
        "patientId": s_("string"), "facilityId": nul("string"), "clinicNumber": s_("string"), "fullName": s_("string")}}
    schemas["DuplicateCandidate"] = {"type": "object", "required": ["a", "b", "matchedFields"], "properties": {
        "a": ref("DuplicateSide"), "b": ref("DuplicateSide"),
        "matchedFields": {"type": "array", "items": s_("string", enum=["nationalHealthId", "phone"]), "description": "Exact-equality rule ported from offlineSqlEngine.importMpiPatientToLocal; no score, no threshold"}}}
    schemas["DuplicateCandidatePage"] = {"type": "object", "required": ["items"], "properties": {"items": {"type": "array", "items": ref("DuplicateCandidate")}, "nextCursor": nul("string")}}
    schemas["MergeRequestInput"] = {"type": "object", "required": ["patientIdA", "patientIdB", "reason"], "properties": {
        "patientIdA": s_("string"), "patientIdB": s_("string"), "reason": s_("string", maxLength=500)}}
    schemas["MergeDecisionInput"] = {"type": "object", "required": ["decision", "note"], "properties": {"decision": s_("string", enum=["approved", "rejected"]), "note": s_("string", maxLength=500)}}
    schemas["MergeRequest"] = {"type": "object", "required": ["id", "a", "b", "matchedFields", "reason", "requestedBy", "requestedAt", "status"], "properties": {
        "id": s_("string"), "facilityId": nul("string"), "a": ref("DuplicateSide"), "b": ref("DuplicateSide"), "matchedFields": {"type": "array", "items": s_("string")},
        "reason": s_("string"), "requestedBy": s_("string"), "requestedAt": s_("string", format="date-time"),
        "status": s_("string", enum=["pending_review", "approved", "rejected"], description="A decision is a record only: no patient data is merged or moved"),
        "decidedBy": nul("string"), "decidedAt": nul("string", format="date-time"), "decisionNote": nul("string")}}
    schemas["MergeRequestPage"] = {"type": "object", "required": ["items"], "properties": {"items": {"type": "array", "items": ref("MergeRequest")}, "nextCursor": nul("string")}}
    cur, lim = {"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}
    idpath = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    base = "/api/v1/patient-access"
    paths[base + "/duplicate-candidates"] = {"get": {"tags": tag, "operationId": "listDuplicateCandidates", "x-opes-product": prod, "parameters": [cur, lim],
        "description": "Read only. admin|clinician. Only pairs where BOTH patients are inside the caller's facility scope; unarchived patients only.",
        "responses": {**jok("200", "Page of candidate pairs", ref("DuplicateCandidatePage")), "403": {"$ref": "#/components/responses/Problem"}, **err}}}
    paths[base + "/merge-requests"] = {
        "get": {"tags": tag, "operationId": "listMergeRequests", "x-opes-product": prod, "parameters": [
            {"name": "status", "in": "query", "schema": s_("string", enum=["pending_review", "approved", "rejected"])}, cur, lim],
                "responses": {**jok("200", "Page", ref("MergeRequestPage")), **err}},
        "post": {"tags": tag, "operationId": "requestPatientMerge", "x-opes-product": prod, "parameters": [idp], "requestBody": jbody("MergeRequestInput"),
                 "description": "Records a pending_review request for a matching pair (re-verified server-side). No data is merged. Idempotent by Idempotency-Key; one request per pair.",
                 "responses": {**jok("201", "Recorded", ref("MergeRequest")), "400": {"$ref": "#/components/responses/Problem"}, "409": {"$ref": "#/components/responses/Problem"}, **err}}}
    paths[base + "/merge-requests/{id}"] = {"get": {"tags": tag, "operationId": "getMergeRequest", "x-opes-product": prod, "parameters": [idpath],
        "responses": {**jok("200", "OK", ref("MergeRequest")), "404": {"$ref": "#/components/responses/Problem"}, **err}}}
    paths[base + "/merge-requests/{id}/decision"] = {"post": {"tags": tag, "operationId": "decideMergeRequest", "x-opes-product": prod, "parameters": [idpath], "requestBody": jbody("MergeDecisionInput"),
        "description": "Admin only; never the requester (separation of duties). Records the decision; merge execution is an owner decision and is not implemented.",
        "responses": {**jok("200", "Decided", ref("MergeRequest")), "400": {"$ref": "#/components/responses/Problem"}, "403": {"$ref": "#/components/responses/Problem"}, **err}}}
def typed_control_plane(paths, schemas):
    """Platform control plane (module 85, D130-D134): tenants, subscriptions, provisioning, time-boxed impersonation. Product 'platform' (no API key access).
    Tenant flag api.platform_admin (default OFF => 404) on the caller's tenant, then the platform_admin role (placeholder)."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    cats = ["National Referral", "Regional Hospital", "District Hospital", "Sub-Divisional (CMA)", "Integrated Health Centre (CSI)", "Mobile Outreach Fleet", "Faith-Based Mission"]
    sts = ["active", "suspended", "pending", "trial", "past_due", "deprovisioned"]
    schemas["CpTenant"] = {"type": "object", "required": ["tenantId", "displayName", "demo", "facilityIds"], "properties": {"tenantId": s_("string"), "displayName": s_("string"), "demo": s_("boolean"),
        "createdAt": s_("string", format="date-time"), "planId": nul("string"), "status": nul("string", enum=sts + [None]), "monthlyFeeXaf": nul("integer", format="int64", description="Whole XAF"),
        "billingCycle": nul("string", enum=["monthly", "annual", None]), "legalEntity": nul("string"), "minsanteCode": nul("string"), "category": nul("string"), "region": nul("string"),
        "district": nul("string"), "address": nul("string"), "bedCapacity": nul("integer"), "activeModules": arr(s_("string")), "facilityIds": arr(s_("string"))}}
    schemas["CpTenantPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("CpTenant")), "nextCursor": nul("string")}}
    schemas["CpProvisionRequest"] = {"type": "object", "required": ["tenantId", "displayName", "minsanteCode", "category", "region", "district", "address", "adminEmail", "adminName", "bedCapacity", "planId"],
        "description": "No password is accepted or stored: the facility administrator identity is created in the identity provider. Tenant feature flags start OFF.",
        "properties": {"tenantId": s_("string", pattern="^[a-z0-9][a-z0-9_-]{2,62}$"), "displayName": s_("string"), "demo": s_("boolean"), "facilityId": s_("string", description="Default 'main'"),
        "facilityName": nul("string"), "facilityLevel": nul("string"), "legalEntity": nul("string"), "minsanteCode": s_("string", description="Unique (case-insensitive)"),
        "category": s_("string", enum=cats), "region": s_("string"), "district": s_("string"), "address": s_("string"), "directorName": nul("string"), "directorEmail": nul("string"),
        "directorPhone": nul("string"), "adminEmail": s_("string"), "adminName": s_("string"), "bedCapacity": s_("integer", minimum=0), "activeModules": arr(s_("string")),
        "planId": s_("string"), "status": nul("string", enum=["active", "trial", "pending", None]), "monthlyFeeXaf": nul("integer", format="int64", minimum=0, description="Whole XAF. Required unless the plan has a configured price (no silent default)"),
        "billingCycle": nul("string", enum=["monthly", "annual", None])}}
    schemas["CpSubscriptionRequest"] = {"type": "object", "description": "At least one field. 'deprovisioned' is final and needs a reason (soft: the tenant row is kept).", "properties": {"planId": nul("string"),
        "status": nul("string", enum=sts + [None]), "monthlyFeeXaf": nul("integer", format="int64", minimum=0), "billingCycle": nul("string", enum=["monthly", "annual", None]), "reason": nul("string", maxLength=300)}}
    schemas["CpPlan"] = {"type": "object", "required": ["id", "name"], "properties": {"id": s_("string"), "name": s_("string"), "monthlyFeeXaf": nul("integer", format="int64", description="null = not configured (owner decision); no price is shipped")}}
    schemas["CpPlanPriceRequest"] = {"type": "object", "required": ["monthlyFeeXaf"], "properties": {"monthlyFeeXaf": s_("integer", format="int64", minimum=0)}}
    schemas["CpMetrics"] = {"type": "object", "required": ["totalHospitals", "activeHospitals", "trialHospitals", "pastDueHospitals", "totalBeds", "totalMrrXaf"],
        "description": "Port of getPlatformMetrics for stored fields; like TypeScript the fee total sums every non-deprovisioned tenant whatever its status (owner decision).",
        "properties": {k: s_("integer", format="int64") for k in ["totalHospitals", "activeHospitals", "trialHospitals", "pastDueHospitals", "totalBeds", "totalMrrXaf"]}}
    schemas["CpImpersonationRequest"] = {"type": "object", "required": ["reason"], "properties": {"reason": s_("string", minLength=10, maxLength=300, description="Required"),
        "ttlMinutes": nul("integer", minimum=1, description="Placeholder default 30, maximum 120; larger values are rejected, never clamped")}}
    schemas["CpImpersonationGrant"] = {"type": "object", "required": ["sessionId", "tenantId", "startedAt", "expiresAt", "grantedRoles"], "properties": {"sessionId": s_("string"), "tenantId": s_("string"),
        "startedAt": s_("string", format="date-time"), "expiresAt": s_("string", format="date-time"), "grantedRoles": arr(s_("string"))}}
    err = {"default": {"$ref": "#/components/responses/Problem"}}
    bad = {"400": {"$ref": "#/components/responses/Problem"}}
    nf = {"404": {"$ref": "#/components/responses/Problem"}}
    forb = {"403": {"$ref": "#/components/responses/Problem"}, "409": {"$ref": "#/components/responses/Problem"}}
    tag, prod, sec = ["platform"], "platform", [{"bearerAuth": []}]
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    who = "platform_admin only (placeholder role); MFA step-up needed to impersonate. "
    base = "/api/v1/platform/control-plane"
    paths[base + "/tenants"] = {
        "get": {"tags": tag, "operationId": "listCpTenants", "x-opes-product": prod, "security": sec, "description": who + "Cross-tenant registry.", "parameters": cl, "responses": {**jok("200", "Page", ref("CpTenantPage")), **forb, **err}},
        "post": {"tags": tag, "operationId": "provisionCpTenant", "x-opes-product": prod, "security": sec, "description": who + "Creates tenant, first facility, profile and subscription in one transaction; audited (FACILITY_PROVISIONED).",
                 "requestBody": jbody("CpProvisionRequest"), "responses": {**jok("201", "Provisioned", ref("CpTenant")), **bad, **forb, **err}}}
    paths[base + "/tenants/{id}"] = {"get": {"tags": tag, "operationId": "getCpTenant", "x-opes-product": prod, "security": sec, "description": who, "parameters": [pid], "responses": {**jok("200", "OK", ref("CpTenant")), **forb, **nf, **err}}}
    paths[base + "/tenants/{id}/subscription"] = {"put": {"tags": tag, "operationId": "changeCpSubscription", "x-opes-product": prod, "security": sec,
        "description": who + "Status change audited as STATUS_TOGGLED, plan/fee/cycle as SUBSCRIPTION_CHANGE. Replaces the TypeScript hard delete with the final 'deprovisioned' status.", "parameters": [pid],
        "requestBody": jbody("CpSubscriptionRequest"), "responses": {**jok("200", "Updated", ref("CpTenant")), **bad, **forb, **nf, **err}}}
    paths[base + "/plans"] = {"get": {"tags": tag, "operationId": "listCpPlans", "x-opes-product": prod, "security": sec, "description": who, "responses": {**jok("200", "Plans", arr(ref("CpPlan"))), **forb, **err}}}
    paths[base + "/plans/{id}/price"] = {"put": {"tags": tag, "operationId": "setCpPlanPrice", "x-opes-product": prod, "security": sec, "description": who + "PROPOSES the plan price (whole XAF) as a draft (maker-checker, D1100): a DIFFERENT platform_admin approves it at /changes/{id}/approve; the plan stays UNCONFIGURED (or keeps its fee) until then. Band is checked at proposal and again at approval; audited as CONFIG_UPDATED.",
        "parameters": [pid], "requestBody": jbody("CpPlanPriceRequest"), "responses": {**jok("202", "Proposed as a draft", ref("CpChange")), **bad, **forb, **nf, **err}}}
    paths[base + "/metrics"] = {"get": {"tags": tag, "operationId": "getCpMetrics", "x-opes-product": prod, "security": sec, "description": who, "responses": {**jok("200", "Metrics", ref("CpMetrics")), **forb, **err}}}
    paths[base + "/tenants/{id}/impersonations"] = {"post": {"tags": tag, "operationId": "startCpImpersonation", "x-opes-product": prod, "security": sec,
        "description": who + "Reason required, time-boxed. Writes the platform audit chain (CLINICAL_ACCESS) and the target tenant's own chain (IMPERSONATE_TENANT) before returning; the grant is not yet honoured by the request filter (owner decision).",
        "parameters": [pid], "requestBody": jbody("CpImpersonationRequest"), "responses": {**jok("201", "Started", ref("CpImpersonationGrant")), **bad, **forb, **nf, **err}}}
    schemas["CpFirstAdminRequest"] = {"type": "object", "required": ["subjectId", "reason"], "properties": {"subjectId": s_("string", maxLength=120, description="The identity provider's subject (uid) of the first administrator; no credential is ever accepted"),
        "displayName": nul("string", maxLength=160), "facilityIds": arr(s_("string", maxLength=64)), "reason": s_("string", maxLength=500)}}
    schemas["CpFirstAdmin"] = {"type": "object", "required": ["tenantId", "subjectId", "loginRoles", "facilityIds", "status"], "properties": {"tenantId": s_("string"), "subjectId": s_("string"),
        "loginRoles": arr(s_("string")), "facilityIds": arr(s_("string")), "status": s_("string", enum=["active"])}}
    paths[base + "/tenants/{id}/first-admin"] = {"post": {"tags": tag, "operationId": "createCpFirstAdmin", "x-opes-product": prod, "security": sec,
        "description": who + "Creates the FIRST administrator membership (login role admin) of a tenant, audited (CONFIG_UPDATED); 409 when the tenant already has an active admin or the identity is already provisioned. Role is checked before the body (D330). Facilities default to '*' (the whole tenant).",
        "parameters": [pid], "requestBody": jbody("CpFirstAdminRequest"), "responses": {**jok("201", "Created", ref("CpFirstAdmin")), **bad, **forb, **nf, **err}}}
    paths[base + "/impersonations/{id}/end"] = {"post": {"tags": tag, "operationId": "endCpImpersonation", "x-opes-product": prod, "security": sec, "description": who + "Idempotent; only the administrator who started it.",
        "parameters": [pid], "responses": {"200": {"description": "Ended"}, **forb, **nf, **err}}}


def typed_11a_a(paths, schemas):
    """Pass 11a group A (D500-D511): blueprint modules with no TypeScript logic. Generic form registers (typed common columns + shape-checked
    answers object; the blueprint lists form names only) with stages copied verbatim from blueprint Part 13. Each register has its own flag
    (default OFF => 404). Roles are placeholders (D37). No clinical rule, value or threshold is defined here."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    pr = {"$ref": "#/components/responses/Problem"}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("integer", format="int64"), "description": "Current version (optimistic concurrency; 412 on mismatch)"}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    new_modules = []

    def register(name, base, flag, product, tag, form_types, stages, roles, signatory_roles=(), withdrawable=False):
        new_modules.append(flag[len("api."):])
        schemas[name + "Signatory"] = {"type": "object", "required": ["role", "name"], "properties": {"role": s_("string", enum=list(signatory_roles) or ["none"]), "name": s_("string", minLength=1, maxLength=200)}}
        schemas[name + "CreateRequest"] = {"type": "object", "required": ["formType"], "properties": {
            "patientId": nul("string", description="Resolved through the module's PatientDirectory port; the record takes the patient's facility"),
            "facilityId": nul("string", description="Only for a form type that is a log without a patient"),
            "formType": s_("string", enum=sorted(form_types)), "formVersion": nul("string", maxLength=64),
            "answers": {"type": "object", "additionalProperties": True, "description": "Form body; the blueprint lists no fields, so it is checked for shape only (object, max 64 KiB)"},
            "notes": nul("string", maxLength=4000)}}
        schemas[name + "UpdateRequest"] = {"type": "object", "properties": {"answers": {"type": "object", "additionalProperties": True}, "notes": nul("string", maxLength=4000)}}
        schemas[name + "Record"] = {"type": "object", "required": ["id", "formType", "answers", "signatories", "createdBy", "createdAt", "updatedAt", "version"], "properties": {
            "id": s_("string"), "facilityId": nul("string"), "patientId": nul("string"), "formType": s_("string", enum=sorted(form_types)), "formVersion": nul("string"),
            "stage": nul("string", enum=list(stages) + [None]) if stages else s_("null"), "answers": {"type": "object", "additionalProperties": True}, "notes": nul("string"),
            "signatories": arr(ref(name + "Signatory")), "signedBy": nul("string", description="Verified actor from the token, never a client value"), "signedAt": nul("string", format="date-time"),
            "withdrawnBy": nul("string"), "withdrawnAt": nul("string", format="date-time"), "createdBy": s_("string"), "createdAt": s_("string", format="date-time"),
            "updatedAt": s_("string", format="date-time"), "version": s_("integer", format="int64")}}
        schemas[name + "Page"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref(name + "Record")), "nextCursor": nul("string")}}
        schemas[name + "Summary"] = {"type": "object", "required": ["counts"], "properties": {"counts": arr({"type": "object", "required": ["formType", "count"], "properties": {
            "formType": s_("string"), "stage": nul("string"), "count": s_("integer", format="int64")}})}}
        op = lambda verb: verb + name
        common = {"tags": [tag], "x-opes-product": product} if product else {"tags": [tag]}
        flagd = f"Flag {flag} (default OFF => 404). {roles} "
        filt = [{"name": "patientId", "in": "query", "schema": s_("string")}, {"name": "formType", "in": "query", "schema": s_("string", enum=sorted(form_types))}]
        if stages: filt.append({"name": "stage", "in": "query", "schema": s_("string", enum=list(stages))})
        paths[base] = {
            "get": {**common, "operationId": op("list") + "s", "description": flagd + "Newest first; facility-scoped.", "parameters": filt + cl, "responses": {**jok("200", "Page", ref(name + "Page")), "400": pr, "403": pr, "404": pr, "default": pr}},
            "post": {**common, "operationId": op("create"), "description": flagd + "Emits an outbox event (ids, form type and stage only).", "parameters": [idp], "requestBody": jbody(name + "CreateRequest"),
                     "responses": {**jok("201", "Created", ref(name + "Record")), "400": pr, "403": pr, "404": pr, "409": pr, "default": pr}}}
        paths[base + "/summary"] = {"get": {**common, "operationId": op("summarize"), "description": flagd + "Counts by form type and stage (no derived figures).",
            "responses": {**jok("200", "Counts", ref(name + "Summary")), "403": pr, "404": pr, "default": pr}}}
        paths[base + "/{id}"] = {
            "get": {**common, "operationId": op("get"), "parameters": [pid], "responses": {**jok("200", "OK", ref(name + "Record")), "403": pr, "404": pr, "default": pr}},
            "put": {**common, "operationId": op("update"), "description": flagd + "Replaces answers and notes; refused (409) once signed.", "parameters": [pid, ifm], "requestBody": jbody(name + "UpdateRequest"),
                    "responses": {**jok("200", "Updated", ref(name + "Record")), "400": pr, "403": pr, "404": pr, "409": pr, "412": pr, "default": pr}}}
        if stages:
            schemas[name + "AdvanceRequest"] = {"type": "object", "required": ["toStage"], "properties": {"toStage": s_("string", enum=list(stages)),
                "signatories": arr(ref(name + "Signatory"))}}
            paths[base + "/{id}/advance"] = {"post": {**common, "operationId": op("advance"), "description": flagd + "Exactly one step forward along: " + " -> ".join(stages)
                + ". Entering the sign stage stamps the verified actor and time.", "parameters": [pid, ifm], "requestBody": jbody(name + "AdvanceRequest"),
                "responses": {**jok("200", "Advanced", ref(name + "Record")), "400": pr, "403": pr, "404": pr, "409": pr, "412": pr, "default": pr}}}
        if withdrawable:
            schemas[name + "WithdrawRequest"] = {"type": "object", "properties": {"reason": nul("string", maxLength=4000)}}
            paths[base + "/{id}/withdraw"] = {"post": {**common, "operationId": op("withdraw"), "description": flagd + "Withdraws a signed record; stamps the verified actor and time.",
                "parameters": [pid, ifm], "requestBody": jbody(name + "WithdrawRequest"),
                "responses": {**jok("200", "Withdrawn", ref(name + "Record")), "400": pr, "403": pr, "404": pr, "409": pr, "412": pr, "default": pr}}}

    #@@11A_A_REGISTERS@@
    register("ConsentRecord", "/api/v1/patient-access/consent-records", "api.consent", None, "consent",
             ["general_consent_to_treat", "financial_responsibility_agreement", "informed_consent_surgery_invasive_procedure", "informed_consent_anaesthesia",
              "informed_consent_blood_transfusion", "contrast_media_consent", "consent_telehealth_virtual_consultation", "hiv_testing_consent", "genetic_testing_consent",
              "cosmetic_before_after_photo_consent", "authorization_release_medical_information", "leaving_against_medical_advice_waiver", "refusal_of_treatment_procedure",
              "advance_directive_living_will", "do_not_resuscitate_order", "organ_tissue_donation_consent", "consent_data_research_teaching", "consent_withdrawal_form",
              "minor_guardian_proxy_consent", "clinical_photography_consent"],
             ["shown", "explained", "signed"], "Read, write and sign admin|clinician (placeholders). Signing names at least one signatory (patient, guardian, witness). Not exposed to API keys.",
             signatory_roles=("patient", "guardian", "witness"), withdrawable=True)
    register("PathologyRecord", "/api/v1/diagnostics/pathology-records", "api.anatomic_pathology", "lab-imaging-results", "anatomic_pathology",
             ["histopathology_cytology_biopsy_requisition", "microscopic_pathology_report", "grossing_worksheet", "block_slide_archive_log", "frozen_section_report"],
             ["specimen_received", "grossing", "blocks_and_slides", "microscopy", "report_signed", "archived"], "Read admin|clinician; write and sign clinician.")
    register("ProcedureRecord", "/api/v1/diagnostics/procedure-records", "api.procedure_diagnostics", "lab-imaging-results", "procedure_diagnostics",
             ["ecg_holter_interpretation", "echocardiogram_stress_test_report", "spirometry_pft_report", "cardiac_catheterisation_report", "endoscopy_colonoscopy_procedure_sedation_record",
              "bowel_preparation_instructions_consent", "liver_biopsy_paracentesis_procedure_note", "endoscope_reprocessing_log"],
             ["ordered", "test_on_device", "data_imported", "interpreted", "report_signed"], "Read admin|clinician; write and sign clinician. endoscope_reprocessing_log may be recorded without a patient.")

    # module 6 clinician inbox (D505): typed from the TypeScript ClinicianInboxTask; sign = signClinicianInboxTaskRecord with the verified signer
    new_modules.append("clinician_inbox")
    new_modules += ["quality_incidents", "clinical_comms", "ctms_studies", "ai_services"]
    ttypes, prios, sts = ["result_sign_off", "resident_cosign", "verbal_order", "shift_handoff"], ["critical", "high", "routine"], ["pending", "signed", "escalated"]
    schemas["ClinicianInboxTaskCreateRequest"] = {"type": "object", "required": ["patientId", "taskType", "priority", "assignedClinician", "summaryEn", "summaryFr"], "properties": {
        "patientId": s_("string"), "taskType": s_("string", enum=ttypes), "priority": s_("string", enum=prios), "assignedClinician": s_("string", minLength=1, maxLength=120, description="Assignee's actor id"),
        "taskCode": nul("string", maxLength=64, description="Optional, unique per tenant; no numbering scheme is generated"),
        "summaryEn": s_("string", minLength=1, maxLength=1000), "summaryFr": s_("string", minLength=1, maxLength=1000)}}
    schemas["ClinicianInboxTask"] = {"type": "object", "required": ["id", "taskType", "priority", "patientId", "assignedClinician", "summaryEn", "summaryFr", "status", "createdBy", "createdAt", "updatedAt", "version"], "properties": {
        "id": s_("string"), "facilityId": nul("string"), "taskCode": nul("string"), "taskType": s_("string", enum=ttypes), "priority": s_("string", enum=prios), "patientId": s_("string"),
        "assignedClinician": s_("string"), "summaryEn": s_("string"), "summaryFr": s_("string"), "status": s_("string", enum=sts),
        "signedBy": nul("string", description="Verified actor from the token"), "signedAt": nul("string", format="date-time"), "createdBy": s_("string"),
        "createdAt": s_("string", format="date-time"), "updatedAt": s_("string", format="date-time"), "version": s_("integer", format="int64")}}
    schemas["ClinicianInboxTaskPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("ClinicianInboxTask")), "nextCursor": nul("string")}}
    schemas["ClinicianInboxSummary"] = {"type": "object", "required": ["counts"], "properties": {"counts": arr({"type": "object", "required": ["taskType", "status", "count"], "properties": {
        "taskType": s_("string", enum=ttypes), "status": s_("string", enum=sts), "count": s_("integer", format="int64")}})}}
    ib, ic = "/api/v1/outpatient-clinical/clinician-inbox-tasks", {"tags": ["clinician_inbox"], "x-opes-product": "clinical-records"}
    fl = "Flag api.clinician_inbox (default OFF => 404). Read and create admin|clinician; sign clinician (placeholders). "
    paths[ib] = {
        "get": {**ic, "operationId": "listClinicianInboxTasks", "description": fl + "Newest first; facility-scoped.", "parameters": [{"name": "patientId", "in": "query", "schema": s_("string")},
            {"name": "assignedClinician", "in": "query", "schema": s_("string")}, {"name": "status", "in": "query", "schema": s_("string", enum=sts)}, {"name": "taskType", "in": "query", "schema": s_("string", enum=ttypes)}] + cl,
            "responses": {**jok("200", "Page", ref("ClinicianInboxTaskPage")), "400": pr, "403": pr, "404": pr, "default": pr}},
        "post": {**ic, "operationId": "createClinicianInboxTask", "description": fl + "Always created pending. Which events create tasks automatically is an owner decision (none do yet).", "parameters": [idp],
            "requestBody": jbody("ClinicianInboxTaskCreateRequest"), "responses": {**jok("201", "Created", ref("ClinicianInboxTask")), "400": pr, "403": pr, "404": pr, "409": pr, "default": pr}}}
    paths[ib + "/summary"] = {"get": {**ic, "operationId": "summarizeClinicianInboxTasks", "description": fl + "Counts by task type and status.", "responses": {**jok("200", "Counts", ref("ClinicianInboxSummary")), "403": pr, "404": pr, "default": pr}}}
    paths[ib + "/{id}"] = {"get": {**ic, "operationId": "getClinicianInboxTask", "parameters": [pid], "responses": {**jok("200", "OK", ref("ClinicianInboxTask")), "403": pr, "404": pr, "default": pr}}}
    paths[ib + "/{id}/sign"] = {"post": {**ic, "operationId": "signClinicianInboxTask", "description": fl + "Pending or escalated -> signed; signedBy = the verified actor, signedAt = now. 409 when already signed.",
        "parameters": [pid, ifm], "responses": {**jok("200", "Signed", ref("ClinicianInboxTask")), "403": pr, "404": pr, "409": pr, "412": pr, "default": pr}}}

    # the fixed api.<module> flag list grows with these modules (ApiModules.ALL, platform.cp_flag_modules())
    def extend(node):
        if isinstance(node, dict):
            for v in node.values(): extend(v)
        elif isinstance(node, list):
            if node and node[-1] != node[0] and "platform_admin" in node and "webhooks" in node and all(isinstance(x, str) for x in node):
                for m in new_modules:
                    if m not in node: node.append(m)
            else:
                for v in node: extend(v)
    extend(schemas)
    extend(paths)


def typed_g3_quality(paths, schemas):
    """G3 module 76 incident, risk and quality (D1421-D1424). Flag api.quality_incidents (default OFF => 404). Roles placeholders: any staff desk reports, admin manages."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    pr = {"$ref": "#/components/responses/Problem"}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("integer", format="int64"), "description": "Current version (optimistic concurrency; 412 on mismatch)"}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    types, sts = ["adverse_event", "near_miss", "medication_error", "other"], ["reported", "triaged", "investigating", "actions", "closed"]
    ck, cs = ["corrective", "preventive"], ["open", "in_progress", "done", "cancelled"]
    dt = lambda: s_("string", format="date-time")
    schemas["QualityReportRequest"] = {"type": "object", "required": ["facilityId", "type", "occurredAt", "description"], "properties": {"facilityId": s_("string"), "type": s_("string", enum=types),
        "anonymous": s_("boolean", description="true: the reporter id is never stored"), "patientId": nul("string"), "occurredAt": dt(), "location": nul("string", maxLength=200), "description": s_("string", minLength=1, maxLength=4000)}}
    schemas["QualityIncident"] = {"type": "object", "required": ["id", "facilityId", "type", "anonymous", "occurredAt", "description", "status", "createdAt", "updatedAt", "version"], "properties": {
        "id": s_("string"), "facilityId": s_("string"), "type": s_("string", enum=types), "anonymous": s_("boolean"), "reportedBy": nul("string"), "patientId": nul("string"), "occurredAt": dt(),
        "location": nul("string"), "description": s_("string"), "status": s_("string", enum=sts), "severityCode": nul("string"), "severityVersion": nul("integer", format="int64"), "triagedBy": nul("string"),
        "triagedAt": nul("string", format="date-time"), "closedBy": nul("string"), "closedAt": nul("string", format="date-time"), "closureSummary": nul("string"), "lessons": nul("string"),
        "lessonsSharedBy": nul("string"), "lessonsSharedAt": nul("string", format="date-time"), "createdAt": dt(), "updatedAt": dt(), "version": s_("integer", format="int64")}}
    schemas["QualityIncidentPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/QualityIncident"}), "nextCursor": nul("string")}}
    schemas["QualitySeverityLevelRequest"] = {"type": "object", "required": ["labelEn", "labelFr", "rank"], "properties": {"labelEn": s_("string", maxLength=120), "labelFr": s_("string", maxLength=120), "rank": s_("integer", minimum=0),
        "requiresRca": s_("boolean"), "active": s_("boolean")}}
    schemas["QualitySeverityLevel"] = {"type": "object", "required": ["code", "labelEn", "labelFr", "rank", "requiresRca", "active", "updatedBy", "updatedAt", "version"], "properties": {"code": s_("string"),
        "labelEn": s_("string"), "labelFr": s_("string"), "rank": s_("integer"), "requiresRca": s_("boolean"), "active": s_("boolean"), "updatedBy": s_("string"), "updatedAt": dt(), "version": s_("integer", format="int64")}}
    schemas["QualitySeverityLevelList"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/QualitySeverityLevel"})}}
    schemas["QualityTriageRequest"] = {"type": "object", "required": ["severityCode"], "properties": {"severityCode": s_("string")}}
    schemas["QualityCloseRequest"] = {"type": "object", "required": ["closureSummary"], "properties": {"closureSummary": s_("string", maxLength=2000)}}
    schemas["QualityLessonsRequest"] = {"type": "object", "required": ["lessons"], "properties": {"lessons": s_("string", maxLength=4000)}}
    schemas["QualityRcaRequest"] = {"type": "object", "required": ["findings", "rootCauses"], "properties": {"method": nul("string", maxLength=200), "findings": s_("string", maxLength=4000), "rootCauses": s_("string", maxLength=4000)}}
    schemas["QualityRca"] = {"type": "object", "required": ["incidentId", "findings", "rootCauses", "completedBy", "completedAt", "updatedAt"], "properties": {"incidentId": s_("string"), "method": nul("string"),
        "findings": s_("string"), "rootCauses": s_("string"), "completedBy": s_("string"), "completedAt": dt(), "updatedAt": dt()}}
    schemas["QualityCapaRequest"] = {"type": "object", "required": ["kind", "description", "ownerId", "dueDate"], "properties": {"kind": s_("string", enum=ck), "description": s_("string", maxLength=2000), "ownerId": s_("string"),
        "dueDate": s_("string", format="date", description="Typed by the quality lead; no default deadline")}}
    schemas["QualityCapaStatusRequest"] = {"type": "object", "required": ["status"], "properties": {"status": s_("string", enum=cs), "completionNote": nul("string", maxLength=2000, description="Required for done")}}
    schemas["QualityCapa"] = {"type": "object", "required": ["id", "incidentId", "kind", "description", "ownerId", "dueDate", "status", "createdBy", "createdAt", "updatedAt", "version"], "properties": {"id": s_("string"),
        "incidentId": s_("string"), "kind": s_("string", enum=ck), "description": s_("string"), "ownerId": s_("string"), "dueDate": s_("string", format="date"), "status": s_("string", enum=cs), "completionNote": nul("string"),
        "completedAt": nul("string", format="date-time"), "createdBy": s_("string"), "createdAt": dt(), "updatedAt": dt(), "version": s_("integer", format="int64")}}
    schemas["QualityCapaList"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/QualityCapa"})}}
    c = {"tags": ["governance"], "x-opes-product": "platform-governance"}
    fl = "Flag api.quality_incidents (default OFF => 404). Report: any staff desk; everything else admin only (placeholders). "
    code = {"name": "code", "in": "path", "required": True, "schema": s_("string")}
    cid = {"name": "capaId", "in": "path", "required": True, "schema": s_("string")}
    base = "/api/v1/governance/quality-incidents"
    def op(oid, desc, params, body, okc, okd, okschema, extra=None):
        d = {**c, "operationId": oid, "description": fl + desc, "parameters": params, "responses": {**jok(okc, okd, ref(okschema)), "400": pr, "403": pr, "404": pr, "409": pr, "412": pr, "default": pr}}
        if body: d["requestBody"] = jbody(body)
        return d
    paths["/api/v1/governance/quality-severity-levels"] = {"get": op("listQualitySeverityLevels", "The clinic's configured severity scale (ships empty).", [], None, "200", "OK", "QualitySeverityLevelList")}
    paths["/api/v1/governance/quality-severity-levels/{code}"] = {"put": op("putQualitySeverityLevel", "Create (no If-Match) or replace (If-Match = current version) a level; versioned and audited.",
        [code, {"name": "If-Match", "in": "header", "required": False, "schema": s_("integer", format="int64")}], "QualitySeverityLevelRequest", "200", "Saved", "QualitySeverityLevel")}
    paths[base] = {"post": op("reportQualityIncident", "Anonymous reports store no reporter.", [idp], "QualityReportRequest", "201", "Created", "QualityIncident"),
        "get": op("listQualityIncidents", "Newest first; facility-scoped.", [{"name": "status", "in": "query", "schema": s_("string", enum=sts)}, {"name": "type", "in": "query", "schema": s_("string", enum=types)}] + cl, None, "200", "Page", "QualityIncidentPage")}
    paths[base + "/{id}"] = {"get": op("getQualityIncident", "", [pid], None, "200", "OK", "QualityIncident")}
    paths[base + "/{id}/triage"] = {"post": op("triageQualityIncident", "Needs a configured, active severity level.", [pid, ifm], "QualityTriageRequest", "200", "Triaged", "QualityIncident")}
    paths[base + "/{id}/investigation"] = {"post": op("startQualityInvestigation", "triaged -> investigating.", [pid, ifm], None, "200", "OK", "QualityIncident")}
    paths[base + "/{id}/rca"] = {"put": op("saveQualityRca", "While investigating or in actions.", [pid], "QualityRcaRequest", "200", "Saved", "QualityRca"),
        "get": op("getQualityRca", "", [pid], None, "200", "OK", "QualityRca")}
    paths[base + "/{id}/capas"] = {"post": op("addQualityCapa", "Moves investigating -> actions.", [pid, idp], "QualityCapaRequest", "201", "Created", "QualityCapa"),
        "get": op("listQualityCapas", "", [pid], None, "200", "OK", "QualityCapaList")}
    paths[base + "/{id}/closure"] = {"post": op("closeQualityIncident", "Needs every action finished, and an RCA when the level requires it.", [pid, ifm], "QualityCloseRequest", "200", "Closed", "QualityIncident")}
    paths[base + "/{id}/lessons"] = {"post": op("shareQualityLessons", "After closure, once.", [pid, ifm], "QualityLessonsRequest", "200", "Shared", "QualityIncident")}
    paths["/api/v1/governance/quality-capas/{capaId}/status"] = {"post": op("updateQualityCapaStatus", "open -> in_progress -> done; cancel allowed.", [cid, ifm], "QualityCapaStatusRequest", "200", "OK", "QualityCapa")}


def typed_g5_policy(paths, schemas):
    """Module 77 policy document control: review dates and read-receipts (ISO 9001:2015 7.5, ISO 15189:2022 8.3; verification required). Flag api.committees_policies (default OFF => 404)."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    pr = {"$ref": "#/components/responses/Problem"}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("integer", format="int64"), "description": "Current version (optimistic concurrency; 412 on mismatch)"}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    dt = lambda: s_("string", format="date-time")
    sts = ["draft", "published", "retired"]
    schemas["PolicyDocumentRequest"] = {"type": "object", "required": ["title", "body", "ownerId", "reviewIntervalDays"], "properties": {"title": s_("string", maxLength=200), "body": s_("string", maxLength=20000),
        "ownerId": s_("string"), "reviewIntervalDays": s_("integer", minimum=1, maximum=3660, description="Typed by the owner; no default interval")}}
    schemas["PolicyDocument"] = {"type": "object", "required": ["id", "title", "body", "ownerId", "reviewIntervalDays", "docVersion", "status", "createdBy", "createdAt", "updatedAt", "version"], "properties": {
        "id": s_("string"), "title": s_("string"), "body": s_("string"), "ownerId": s_("string"), "reviewIntervalDays": s_("integer"), "docVersion": s_("integer"), "status": s_("string", enum=sts),
        "publishedAt": nul("string", format="date-time"), "publishedBy": nul("string"), "nextReviewDate": nul("string", format="date"), "createdBy": s_("string"), "createdAt": dt(), "updatedAt": dt(),
        "version": s_("integer", format="int64")}}
    schemas["PolicyDocumentPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/PolicyDocument"}), "nextCursor": nul("string")}}
    schemas["PolicyDocumentList"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/PolicyDocument"})}}
    schemas["PolicyReadReceipt"] = {"type": "object", "required": ["policyId", "docVersion", "staffId", "acknowledgedAt"], "properties": {"policyId": s_("string"), "docVersion": s_("integer"), "staffId": s_("string"), "acknowledgedAt": dt()}}
    schemas["PolicyAcknowledgementList"] = {"type": "object", "required": ["policyId", "docVersion", "count", "items"], "properties": {"policyId": s_("string"), "docVersion": s_("integer"), "count": s_("integer"),
        "items": arr({"$ref": "#/components/schemas/PolicyReadReceipt"})}}
    c = {"tags": ["committees_policies"], "x-opes-product": "platform-governance"}
    fl = "Flag api.committees_policies (default OFF => 404). Admin controls documents; every staff desk reads and acknowledges (placeholder roles). Verification required against ISO 9001:2015 7.5 / ISO 15189:2022 8.3. "
    base = "/api/v1/policy-control/policy-documents"
    def op(oid, desc, params, body, okc, okd, okschema):
        d = {**c, "operationId": oid, "description": fl + desc, "parameters": params, "responses": {**jok(okc, okd, ref(okschema)), "400": pr, "403": pr, "404": pr, "409": pr, "412": pr, "default": pr}}
        if body: d["requestBody"] = jbody(body)
        return d
    paths[base] = {"post": op("createPolicyDocument", "Creates a draft (version 1).", [idp], "PolicyDocumentRequest", "201", "Created", "PolicyDocument"),
        "get": op("listPolicyDocuments", "Newest first.", [{"name": "status", "in": "query", "schema": s_("string", enum=sts)}] + cl, None, "200", "Page", "PolicyDocumentPage")}
    paths[base + "/review-due"] = {"get": op("listPolicyDocumentsReviewDue", "Published documents whose next review date is on or before asOf (default today, UTC).", [{"name": "asOf", "in": "query", "schema": s_("string", format="date")}], None, "200", "OK", "PolicyDocumentList")}
    paths[base + "/{id}"] = {"get": op("getPolicyDocument", "", [pid], None, "200", "OK", "PolicyDocument")}
    paths[base + "/{id}/publication"] = {"post": op("publishPolicyDocument", "draft -> published; next review date = publication date + the owner's interval.", [pid, ifm], None, "200", "Published", "PolicyDocument")}
    paths[base + "/{id}/revision"] = {"post": op("revisePolicyDocument", "published -> draft with version + 1; staff must acknowledge the new version.", [pid, ifm], "PolicyDocumentRequest", "200", "Revised", "PolicyDocument")}
    paths[base + "/{id}/retirement"] = {"post": op("retirePolicyDocument", "Retires a document; never deleted.", [pid, ifm], None, "200", "Retired", "PolicyDocument")}
    paths[base + "/{id}/acknowledgements"] = {"post": op("acknowledgePolicyDocument", "The caller acknowledges the current published version; repeating is harmless.", [pid, idp], None, "201", "Acknowledged", "PolicyReadReceipt"),
        "get": op("listPolicyAcknowledgements", "Receipts for a version (default the current one); admin only.", [pid, {"name": "docVersion", "in": "query", "schema": s_("integer")}], None, "200", "OK", "PolicyAcknowledgementList")}


def typed_g5_docservices(paths, schemas):
    """Module 93 document rendering and verification (NIST FIPS 180-4, ISO/IEC 18004:2015; verification required). Flag api.document_services (default OFF => 404)."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    pr = {"$ref": "#/components/responses/Problem"}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("integer", format="int64"), "description": "Current version (optimistic concurrency; 412 on mismatch)"}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    dt = lambda: s_("string", format="date-time")
    schemas["IssuedDocumentRequest"] = {"type": "object", "required": ["facilityId", "kind", "templateRef", "templateText"], "properties": {"facilityId": s_("string"), "kind": s_("string", pattern="^[a-z][a-z0-9_]{0,59}$"),
        "templateRef": s_("string", maxLength=120), "templateText": s_("string", maxLength=50000, description="Clinic-supplied text with {{name}} placeholders"), "values": {"type": "object", "additionalProperties": s_("string")}}}
    schemas["IssuedDocument"] = {"type": "object", "required": ["id", "facilityId", "kind", "templateRef", "renderedText", "contentSha256", "verificationCode", "status", "issuedBy", "issuedAt", "version"], "properties": {
        "id": s_("string"), "facilityId": s_("string"), "kind": s_("string"), "templateRef": s_("string"), "renderedText": s_("string"), "contentSha256": s_("string", description="SHA-256 (FIPS 180-4) of the rendered text"),
        "verificationCode": s_("string", description="128-bit random code; the client draws it as a QR Code (ISO/IEC 18004:2015)"), "status": s_("string", enum=["issued", "revoked"]), "issuedBy": s_("string"), "issuedAt": dt(),
        "revokedBy": nul("string"), "revokedAt": nul("string", format="date-time"), "revocationReason": nul("string"), "version": s_("integer", format="int64")}}
    schemas["IssuedDocumentPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/IssuedDocument"}), "nextCursor": nul("string")}}
    schemas["IssuedDocumentRevokeRequest"] = {"type": "object", "required": ["reason"], "properties": {"reason": s_("string", maxLength=500)}}
    schemas["DocumentVerificationRequest"] = {"type": "object", "required": ["code"], "properties": {"code": s_("string"), "contentSha256": nul("string", description="Optional SHA-256 of the printed text to compare")}}
    schemas["DocumentVerification"] = {"type": "object", "required": ["outcome"], "properties": {"outcome": s_("string", enum=["valid", "revoked", "not_found", "mismatch"]), "documentId": nul("string"), "kind": nul("string"), "issuedAt": nul("string", format="date-time")}}
    c = {"tags": ["document_services"], "x-opes-product": "platform-governance"}
    fl = "Flag api.document_services (default OFF => 404). Admin and clinician issue, admin revokes, every staff desk verifies (placeholder roles). Verification required against NIST FIPS 180-4 / ISO/IEC 18004:2015. "
    base = "/api/v1/document-verification/rendered-documents"
    def op(oid, desc, params, body, okc, okd, okschema):
        d = {**c, "operationId": oid, "description": fl + desc, "parameters": params, "responses": {**jok(okc, okd, ref(okschema)), "400": pr, "403": pr, "404": pr, "409": pr, "412": pr, "default": pr}}
        if body: d["requestBody"] = jbody(body)
        return d
    paths[base] = {"post": op("issueRenderedDocument", "Renders the clinic's template with the values (a missing value is a 400) and issues a verification code.", [idp], "IssuedDocumentRequest", "201", "Issued", "IssuedDocument"),
        "get": op("listRenderedDocuments", "Newest first; facility-scoped.", cl, None, "200", "Page", "IssuedDocumentPage")}
    paths[base + "/{id}"] = {"get": op("getRenderedDocument", "", [pid], None, "200", "OK", "IssuedDocument")}
    paths[base + "/{id}/revocation"] = {"post": op("revokeRenderedDocument", "Revokes; never deleted.", [pid, ifm], "IssuedDocumentRevokeRequest", "200", "Revoked", "IssuedDocument")}
    paths["/api/v1/document-verification/verifications"] = {"post": op("verifyRenderedDocument", "Checks a code (and optionally the content digest) in the caller's tenant; every attempt is logged; the text is never returned.", [], "DocumentVerificationRequest", "200", "Result", "DocumentVerification")}


def typed_g5_roi(paths, schemas):
    """Module 78 release of information and disclosure accounting (HIPAA 45 CFR 164.528 / 164.514(h) / 164.508 / 164.502(b); verification required). Flag api.medico_legal_roi (default OFF => 404)."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    pr = {"$ref": "#/components/responses/Problem"}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("integer", format="int64"), "description": "Current version (optimistic concurrency; 412 on mismatch)"}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    dt = lambda: s_("string", format="date-time")
    kinds, sts = ["patient", "representative", "insurer", "court", "authority", "other"], ["requested", "authority_checked", "approved", "released", "denied"]
    schemas["RoiRequestCreate"] = {"type": "object", "required": ["facilityId", "patientId", "requesterName", "requesterKind", "purpose"], "properties": {"facilityId": s_("string"), "patientId": s_("string"),
        "requesterName": s_("string", maxLength=200), "requesterKind": s_("string", enum=kinds), "purpose": s_("string", maxLength=1000)}}
    schemas["RoiRequest"] = {"type": "object", "required": ["id", "facilityId", "patientId", "requesterName", "requesterKind", "purpose", "status", "createdBy", "createdAt", "updatedAt", "version"], "properties": {
        "id": s_("string"), "facilityId": s_("string"), "patientId": s_("string"), "requesterName": s_("string"), "requesterKind": s_("string", enum=kinds), "purpose": s_("string"), "status": s_("string", enum=sts),
        "authorityBasis": nul("string"), "authorityCheckedBy": nul("string"), "authorityCheckedAt": nul("string", format="date-time"), "decidedBy": nul("string"), "decidedAt": nul("string", format="date-time"),
        "denialReason": nul("string"), "releasedBy": nul("string"), "releasedAt": nul("string", format="date-time"), "createdBy": s_("string"), "createdAt": dt(), "updatedAt": dt(), "version": s_("integer", format="int64")}}
    schemas["RoiRequestPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/RoiRequest"}), "nextCursor": nul("string")}}
    schemas["RoiAuthorityRequest"] = {"type": "object", "required": ["authorityBasis"], "properties": {"authorityBasis": s_("string", maxLength=1000, description="How identity and authority were verified")}}
    schemas["RoiRedactionRequest"] = {"type": "object", "required": ["itemRef", "reason"], "properties": {"itemRef": s_("string", maxLength=200), "reason": s_("string", maxLength=500)}}
    schemas["RoiRedaction"] = {"type": "object", "required": ["id", "requestId", "itemRef", "reason", "createdBy", "createdAt"], "properties": {"id": s_("string"), "requestId": s_("string"), "itemRef": s_("string"),
        "reason": s_("string"), "createdBy": s_("string"), "createdAt": dt()}}
    schemas["RoiRedactionList"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/RoiRedaction"})}}
    schemas["RoiDenialRequest"] = {"type": "object", "required": ["reason"], "properties": {"reason": s_("string", maxLength=1000)}}
    schemas["RoiReleaseRequest"] = {"type": "object", "required": ["recipientName", "description"], "properties": {"recipientName": s_("string", maxLength=200), "recipientAddress": nul("string", maxLength=500),
        "description": s_("string", maxLength=1000, description="Description of the information disclosed")}}
    schemas["RoiDisclosure"] = {"type": "object", "required": ["id", "facilityId", "patientId", "requestId", "disclosedAt", "recipientName", "description", "purpose", "disclosedBy"], "properties": {"id": s_("string"),
        "facilityId": s_("string"), "patientId": s_("string"), "requestId": s_("string"), "disclosedAt": dt(), "recipientName": s_("string"), "recipientAddress": nul("string"), "description": s_("string"),
        "purpose": s_("string"), "disclosedBy": s_("string")}}
    schemas["RoiDisclosureList"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/RoiDisclosure"})}}
    c = {"tags": ["medico_legal_roi"], "x-opes-product": "clinical-records"}
    fl = "Flag api.medico_legal_roi (default OFF => 404). Any staff desk logs a request; everything else admin only (placeholder roles). Verification required against HIPAA 45 CFR 164.528 / 164.514(h) / 164.508 / 164.502(b). "
    base = "/api/v1/release-of-information/requests"
    def op(oid, desc, params, body, okc, okd, okschema):
        d = {**c, "operationId": oid, "description": fl + desc, "parameters": params, "responses": {**jok(okc, okd, ref(okschema)), "400": pr, "403": pr, "404": pr, "409": pr, "412": pr, "default": pr}}
        if body: d["requestBody"] = jbody(body)
        return d
    paths[base] = {"post": op("createRoiRequest", "Logs a release-of-information request for a patient of the facility.", [idp], "RoiRequestCreate", "201", "Created", "RoiRequest"),
        "get": op("listRoiRequests", "Newest first; facility-scoped.", [{"name": "status", "in": "query", "schema": s_("string", enum=sts)}] + cl, None, "200", "Page", "RoiRequestPage")}
    paths[base + "/{id}"] = {"get": op("getRoiRequest", "", [pid], None, "200", "OK", "RoiRequest")}
    paths[base + "/{id}/authority-check"] = {"post": op("checkRoiAuthority", "requested -> authority_checked.", [pid, ifm], "RoiAuthorityRequest", "200", "Checked", "RoiRequest")}
    paths[base + "/{id}/redactions"] = {"post": op("addRoiRedaction", "Records a part withheld or masked; not after release or denial.", [pid], "RoiRedactionRequest", "201", "Created", "RoiRedaction"),
        "get": op("listRoiRedactions", "", [pid], None, "200", "OK", "RoiRedactionList")}
    paths[base + "/{id}/approval"] = {"post": op("approveRoiRequest", "authority_checked -> approved.", [pid, ifm], None, "200", "Approved", "RoiRequest")}
    paths[base + "/{id}/denial"] = {"post": op("denyRoiRequest", "Denies with a reason before release.", [pid, ifm], "RoiDenialRequest", "200", "Denied", "RoiRequest")}
    paths[base + "/{id}/release"] = {"post": op("releaseRoiRequest", "approved -> released; writes the accounting-of-disclosures row.", [pid, ifm], "RoiReleaseRequest", "200", "Released", "RoiDisclosure")}
    paths["/api/v1/release-of-information/disclosure-accounting"] = {"get": op("getRoiDisclosureAccounting", "Disclosures of one patient over [from, to); no built-in period.",
        [{"name": "patientId", "in": "query", "required": True, "schema": s_("string")}, {"name": "from", "in": "query", "schema": s_("string", format="date-time")}, {"name": "to", "in": "query", "schema": s_("string", format="date-time")}],
        None, "200", "OK", "RoiDisclosureList")}


def typed_g5_him(paths, schemas):
    """Module 79 chart tracking and retention schedules (ISO 15489-1:2016; verification required). Flag api.health_information_mgmt (default OFF => 404)."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    pr = {"$ref": "#/components/responses/Problem"}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("integer", format="int64"), "description": "Current version (optimistic concurrency; 412 on mismatch)"}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    dt = lambda: s_("string", format="date-time")
    sts = ["filed", "checked_out", "destroyed"]
    schemas["HimRetentionRuleRequest"] = {"type": "object", "required": ["labelEn", "labelFr", "retentionYears", "authorityRef"], "properties": {"labelEn": s_("string", maxLength=120), "labelFr": s_("string", maxLength=120),
        "retentionYears": s_("integer", minimum=1, maximum=200, description="Typed by the clinic; no default"), "authorityRef": s_("string", maxLength=300, description="The law or policy that sets the period"), "active": s_("boolean")}}
    schemas["HimRetentionRule"] = {"type": "object", "required": ["recordClass", "labelEn", "labelFr", "retentionYears", "authorityRef", "active", "updatedBy", "updatedAt", "version"], "properties": {"recordClass": s_("string"),
        "labelEn": s_("string"), "labelFr": s_("string"), "retentionYears": s_("integer"), "authorityRef": s_("string"), "active": s_("boolean"), "updatedBy": s_("string"), "updatedAt": dt(), "version": s_("integer", format="int64")}}
    schemas["HimRetentionRuleList"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/HimRetentionRule"})}}
    schemas["HimChartRegisterRequest"] = {"type": "object", "required": ["facilityId", "patientId", "recordClass", "closedOn", "location"], "properties": {"facilityId": s_("string"), "patientId": s_("string"),
        "recordClass": s_("string"), "closedOn": s_("string", format="date"), "location": s_("string", maxLength=200)}}
    schemas["HimChart"] = {"type": "object", "required": ["id", "facilityId", "patientId", "recordClass", "closedOn", "retentionDue", "ruleVersion", "location", "status", "createdBy", "createdAt", "updatedAt", "version"], "properties": {
        "id": s_("string"), "facilityId": s_("string"), "patientId": s_("string"), "recordClass": s_("string"), "closedOn": s_("string", format="date"), "retentionDue": s_("string", format="date"),
        "ruleVersion": s_("integer", format="int64"), "location": s_("string"), "status": s_("string", enum=sts), "destroyedAt": nul("string", format="date-time"), "destroyedBy": nul("string"),
        "authorisedBy": nul("string"), "certificateRef": nul("string"), "createdBy": s_("string"), "createdAt": dt(), "updatedAt": dt(), "version": s_("integer", format="int64")}}
    schemas["HimChartPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/HimChart"}), "nextCursor": nul("string")}}
    schemas["HimChartList"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/HimChart"})}}
    schemas["HimCheckOutRequest"] = {"type": "object", "required": ["borrower"], "properties": {"borrower": s_("string", maxLength=200), "reason": nul("string", maxLength=500)}}
    schemas["HimCheckInRequest"] = {"type": "object", "required": ["location"], "properties": {"location": s_("string", maxLength=200)}}
    schemas["HimDestroyRequest"] = {"type": "object", "required": ["authorisedBy", "certificateRef"], "properties": {"authorisedBy": s_("string", maxLength=120), "certificateRef": s_("string", maxLength=120)}}
    schemas["HimMovement"] = {"type": "object", "required": ["id", "chartId", "movement", "party", "movedBy", "movedAt"], "properties": {"id": s_("string"), "chartId": s_("string"), "movement": s_("string", enum=["out", "in"]),
        "party": s_("string"), "reason": nul("string"), "movedBy": s_("string"), "movedAt": dt()}}
    schemas["HimMovementList"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/HimMovement"})}}
    c = {"tags": ["health_information_mgmt"], "x-opes-product": "platform-governance"}
    fl = "Flag api.health_information_mgmt (default OFF => 404). Admin configures and destroys; admin, clinician and triage_nurse track charts (placeholder roles). Verification required against ISO 15489-1:2016. "
    base = "/api/v1/chart-tracking/charts"
    def op(oid, desc, params, body, okc, okd, okschema):
        d = {**c, "operationId": oid, "description": fl + desc, "parameters": params, "responses": {**jok(okc, okd, ref(okschema)), "400": pr, "403": pr, "404": pr, "409": pr, "412": pr, "default": pr}}
        if body: d["requestBody"] = jbody(body)
        return d
    paths["/api/v1/chart-tracking/retention-rules"] = {"get": op("listHimRetentionRules", "The clinic's retention schedule (ships empty).", [], None, "200", "OK", "HimRetentionRuleList")}
    paths["/api/v1/chart-tracking/retention-rules/{recordClass}"] = {"put": op("putHimRetentionRule", "Create (no If-Match) or replace (If-Match = current version) a rule; versioned and audited.",
        [{"name": "recordClass", "in": "path", "required": True, "schema": s_("string")}, {"name": "If-Match", "in": "header", "required": False, "schema": s_("integer", format="int64")}], "HimRetentionRuleRequest", "200", "Saved", "HimRetentionRule")}
    paths[base] = {"post": op("registerHimChart", "Registers a chart; the retention due date is closure + the configured years (refused when the class has no active rule).", [idp], "HimChartRegisterRequest", "201", "Created", "HimChart"),
        "get": op("listHimCharts", "Newest first; facility-scoped.", [{"name": "status", "in": "query", "schema": s_("string", enum=sts)}] + cl, None, "200", "Page", "HimChartPage")}
    paths[base + "/destruction-due"] = {"get": op("listHimChartsDestructionDue", "Filed charts past their retention due date (asOf default today, UTC); admin only.", [{"name": "asOf", "in": "query", "schema": s_("string", format="date")}], None, "200", "OK", "HimChartList")}
    paths[base + "/{id}"] = {"get": op("getHimChart", "", [pid], None, "200", "OK", "HimChart")}
    paths[base + "/{id}/movements"] = {"get": op("listHimChartMovements", "Insert-only movement log.", [pid], None, "200", "OK", "HimMovementList")}
    paths[base + "/{id}/check-out"] = {"post": op("checkOutHimChart", "filed -> checked_out.", [pid, ifm], "HimCheckOutRequest", "200", "OK", "HimChart")}
    paths[base + "/{id}/check-in"] = {"post": op("checkInHimChart", "checked_out -> filed at the stated location.", [pid, ifm], "HimCheckInRequest", "200", "OK", "HimChart")}
    paths[base + "/{id}/destruction"] = {"post": op("destroyHimChart", "Only after the retention due date; needs the authorising person and certificate reference.", [pid, ifm], "HimDestroyRequest", "200", "Destroyed", "HimChart")}


def typed_g5_sw(paths, schemas):
    """Module 80 Social Work Case Flow (NASW Standards for Social Work Practice in Health Care Settings (2016); verification required). Flag api.patient_relations (default OFF => 404)."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    pr = {"$ref": "#/components/responses/Problem"}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("integer", format="int64"), "description": "Current version (optimistic concurrency; 412 on mismatch)"}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    sts = ["referred", "assessed", "planned", "closed"]
    schemas["SocialWorkCaseCreateRequest"] = {"type": "object", "required": ["facilityId", "patientId", "referralReason", "urgency"], "properties": {"facilityId": {"type": "string"}, "patientId": {"type": "string"}, "referralReason": {"type": "string", "maxLength": 2000}, "urgency": {"type": "string", "enum": ["routine", "urgent"]}}}
    schemas["SocialWorkCase"] = {"type": "object", "required": ["id", "facilityId", "patientId", "values", "status", "createdBy", "createdAt", "updatedAt", "version"], "properties": {"id": s_("string"), "facilityId": s_("string"), "patientId": s_("string"), "values": {"type": "object", "additionalProperties": s_("string"), "description": "Typed values as entered, plus <action>By / <action>At for each completed step"},
        "status": s_("string", enum=sts), "createdBy": s_("string"), "createdAt": s_("string", format="date-time"), "updatedAt": s_("string", format="date-time"), "version": s_("integer", format="int64")}}
    schemas["SocialWorkCasePage"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/SocialWorkCase"}), "nextCursor": nul("string")}}
    schemas["SocialWorkCaseList"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/SocialWorkCase"})}}
    schemas["SocialWorkCaseAssessmentRequest"] = {"type": "object", "required": ["assessmentSummary"], "properties": {"assessmentSummary": {"type": "string", "maxLength": 4000}, "needs": {"type": "string", "maxLength": 2000}}}
    schemas["SocialWorkCasePlanRequest"] = {"type": "object", "required": ["goals", "planReviewDate"], "properties": {"goals": {"type": "string", "maxLength": 4000}, "planReviewDate": {"type": "string", "format": "date"}}}
    schemas["SocialWorkCaseClosureRequest"] = {"type": "object", "required": ["outcome"], "properties": {"outcome": {"type": "string", "maxLength": 2000}}}
    c = {"tags": ["patient_relations"], "x-opes-product": "clinical-records"}
    fl = "Flag api.patient_relations (default OFF => 404). Roles are placeholders (docs/CLINICAL_REVIEW_TODO.md). Verification required against NASW Standards for Social Work Practice in Health Care Settings (2016). "
    base = "/api/v1/social-work/social-work-cases"
    def op(oid, desc, params, body, okc, okd, okschema):
        d = {**c, "operationId": oid, "description": fl + desc, "parameters": params, "responses": {**jok(okc, okd, ref(okschema)), "400": pr, "403": pr, "404": pr, "409": pr, "412": pr, "default": pr}}
        if body: d["requestBody"] = jbody(body)
        return d
    paths[base] = {"post": op("createSocialWorkCase", "Creates a record in state referred.", [idp], "SocialWorkCaseCreateRequest", "201", "Created", "SocialWorkCase"),
        "get": op("listSocialWorkCase", "Newest first; facility-scoped.", [{"name": "status", "in": "query", "schema": s_("string", enum=sts)}] + cl, None, "200", "Page", "SocialWorkCasePage")}
    paths[base + "/plan-review-due"] = {"get": op("listSocialWorkCasePlanReviewDue", "Records in planned whose planReviewDate is on or before asOf (default today, UTC).", [{"name": "asOf", "in": "query", "schema": s_("string", format="date")}], None, "200", "OK", "SocialWorkCaseList")}
    paths[base + "/{id}"] = {"get": op("getSocialWorkCase", "", [pid], None, "200", "OK", "SocialWorkCase")}
    paths[base + "/{id}/assessment"] = {"post": op("assessmentSocialWorkCase", "referred -> assessed.", [pid, ifm], "SocialWorkCaseAssessmentRequest", "200", "OK", "SocialWorkCase")}
    paths[base + "/{id}/plan"] = {"post": op("planSocialWorkCase", "assessed -> planned.", [pid, ifm], "SocialWorkCasePlanRequest", "200", "OK", "SocialWorkCase")}
    paths[base + "/{id}/closure"] = {"post": op("closureSocialWorkCase", "assessed/planned -> closed.", [pid, ifm], "SocialWorkCaseClosureRequest", "200", "OK", "SocialWorkCase")}


def typed_g5_ltc(paths, schemas):
    """Module 96 Long-Term Care Resident Plan (US 42 CFR 483.20 (resident assessment and comprehensive care plan, reviewed periodically) and WHO Integrated care for older people (ICOPE) 2019; verification required). Flag api.long_term_care (default OFF => 404)."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    pr = {"$ref": "#/components/responses/Problem"}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("integer", format="int64"), "description": "Current version (optimistic concurrency; 412 on mismatch)"}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    sts = ["admitted", "care_planned", "discharged"]
    schemas["LtcResidentPlanCreateRequest"] = {"type": "object", "required": ["facilityId", "patientId", "admissionSummary"], "properties": {"facilityId": {"type": "string"}, "patientId": {"type": "string"}, "admissionSummary": {"type": "string", "maxLength": 2000}}}
    schemas["LtcResidentPlan"] = {"type": "object", "required": ["id", "facilityId", "patientId", "values", "status", "createdBy", "createdAt", "updatedAt", "version"], "properties": {"id": s_("string"), "facilityId": s_("string"), "patientId": s_("string"), "values": {"type": "object", "additionalProperties": s_("string"), "description": "Typed values as entered, plus <action>By / <action>At for each completed step"},
        "status": s_("string", enum=sts), "createdBy": s_("string"), "createdAt": s_("string", format="date-time"), "updatedAt": s_("string", format="date-time"), "version": s_("integer", format="int64")}}
    schemas["LtcResidentPlanPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/LtcResidentPlan"}), "nextCursor": nul("string")}}
    schemas["LtcResidentPlanList"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/LtcResidentPlan"})}}
    schemas["LtcResidentPlanCarePlanRequest"] = {"type": "object", "required": ["carePlan", "nextReviewDate"], "properties": {"carePlan": {"type": "string", "maxLength": 4000}, "nextReviewDate": {"type": "string", "format": "date"}}}
    schemas["LtcResidentPlanReviewRequest"] = {"type": "object", "required": ["reviewNote", "nextReviewDate"], "properties": {"reviewNote": {"type": "string", "maxLength": 4000}, "nextReviewDate": {"type": "string", "format": "date"}}}
    schemas["LtcResidentPlanDischargeRequest"] = {"type": "object", "required": ["dischargeNote"], "properties": {"dischargeNote": {"type": "string", "maxLength": 2000}}}
    c = {"tags": ["long_term_care"], "x-opes-product": "clinical-records"}
    fl = "Flag api.long_term_care (default OFF => 404). Roles are placeholders (docs/CLINICAL_REVIEW_TODO.md). Verification required against US 42 CFR 483.20 (resident assessment and comprehensive care plan, reviewed periodically) and WHO Integrated care for older people (ICOPE) 2019. "
    base = "/api/v1/resident-care/resident-plans"
    def op(oid, desc, params, body, okc, okd, okschema):
        d = {**c, "operationId": oid, "description": fl + desc, "parameters": params, "responses": {**jok(okc, okd, ref(okschema)), "400": pr, "403": pr, "404": pr, "409": pr, "412": pr, "default": pr}}
        if body: d["requestBody"] = jbody(body)
        return d
    paths[base] = {"post": op("createLtcResidentPlan", "Creates a record in state admitted.", [idp], "LtcResidentPlanCreateRequest", "201", "Created", "LtcResidentPlan"),
        "get": op("listLtcResidentPlan", "Newest first; facility-scoped.", [{"name": "status", "in": "query", "schema": s_("string", enum=sts)}] + cl, None, "200", "Page", "LtcResidentPlanPage")}
    paths[base + "/review-due"] = {"get": op("listLtcResidentPlanReviewDue", "Records in care_planned whose nextReviewDate is on or before asOf (default today, UTC).", [{"name": "asOf", "in": "query", "schema": s_("string", format="date")}], None, "200", "OK", "LtcResidentPlanList")}
    paths[base + "/{id}"] = {"get": op("getLtcResidentPlan", "", [pid], None, "200", "OK", "LtcResidentPlan")}
    paths[base + "/{id}/care-plan"] = {"post": op("carePlanLtcResidentPlan", "admitted -> care_planned.", [pid, ifm], "LtcResidentPlanCarePlanRequest", "200", "OK", "LtcResidentPlan")}
    paths[base + "/{id}/review"] = {"post": op("reviewLtcResidentPlan", "care_planned -> care_planned.", [pid, ifm], "LtcResidentPlanReviewRequest", "200", "OK", "LtcResidentPlan")}
    paths[base + "/{id}/discharge"] = {"post": op("dischargeLtcResidentPlan", "admitted/care_planned -> discharged.", [pid, ifm], "LtcResidentPlanDischargeRequest", "200", "OK", "LtcResidentPlan")}


def typed_g5_school(paths, schemas):
    """Module 97 School Health Screening and Parent Notification (WHO and UNESCO Global standards for health-promoting schools (2021); verification required). Flag api.school_health (default OFF => 404)."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    pr = {"$ref": "#/components/responses/Problem"}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("integer", format="int64"), "description": "Current version (optimistic concurrency; 412 on mismatch)"}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    sts = ["screened", "assessed", "notified", "referred", "closed"]
    schemas["SchoolScreeningCreateRequest"] = {"type": "object", "required": ["facilityId", "patientId", "schoolRef", "screeningReason"], "properties": {"facilityId": {"type": "string"}, "patientId": {"type": "string"}, "schoolRef": {"type": "string", "maxLength": 120}, "screeningReason": {"type": "string", "maxLength": 1000}}}
    schemas["SchoolScreening"] = {"type": "object", "required": ["id", "facilityId", "patientId", "values", "status", "createdBy", "createdAt", "updatedAt", "version"], "properties": {"id": s_("string"), "facilityId": s_("string"), "patientId": s_("string"), "values": {"type": "object", "additionalProperties": s_("string"), "description": "Typed values as entered, plus <action>By / <action>At for each completed step"},
        "status": s_("string", enum=sts), "createdBy": s_("string"), "createdAt": s_("string", format="date-time"), "updatedAt": s_("string", format="date-time"), "version": s_("integer", format="int64")}}
    schemas["SchoolScreeningPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/SchoolScreening"}), "nextCursor": nul("string")}}
    schemas["SchoolScreeningList"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/SchoolScreening"})}}
    schemas["SchoolScreeningAssessmentRequest"] = {"type": "object", "required": ["findings", "referralNeeded"], "properties": {"findings": {"type": "string", "maxLength": 4000}, "referralNeeded": {"type": "boolean"}}}
    schemas["SchoolScreeningParentNotificationRequest"] = {"type": "object", "required": ["notifiedOn", "notificationMethod"], "properties": {"notifiedOn": {"type": "string", "format": "date"}, "notificationMethod": {"type": "string", "enum": ["phone", "letter", "in_person", "sms"]}, "consentRef": {"type": "string", "maxLength": 120}}}
    schemas["SchoolScreeningReferralRequest"] = {"type": "object", "required": ["referredTo"], "properties": {"referredTo": {"type": "string", "maxLength": 200}}}
    schemas["SchoolScreeningClosureRequest"] = {"type": "object", "required": ["outcome"], "properties": {"outcome": {"type": "string", "maxLength": 2000}}}
    c = {"tags": ["school_health"], "x-opes-product": "clinical-records"}
    fl = "Flag api.school_health (default OFF => 404). Roles are placeholders (docs/CLINICAL_REVIEW_TODO.md). Verification required against WHO and UNESCO Global standards for health-promoting schools (2021). "
    base = "/api/v1/school-screening/screenings"
    def op(oid, desc, params, body, okc, okd, okschema):
        d = {**c, "operationId": oid, "description": fl + desc, "parameters": params, "responses": {**jok(okc, okd, ref(okschema)), "400": pr, "403": pr, "404": pr, "409": pr, "412": pr, "default": pr}}
        if body: d["requestBody"] = jbody(body)
        return d
    paths[base] = {"post": op("createSchoolScreening", "Creates a record in state screened.", [idp], "SchoolScreeningCreateRequest", "201", "Created", "SchoolScreening"),
        "get": op("listSchoolScreening", "Newest first; facility-scoped.", [{"name": "status", "in": "query", "schema": s_("string", enum=sts)}] + cl, None, "200", "Page", "SchoolScreeningPage")}
    paths[base + "/{id}"] = {"get": op("getSchoolScreening", "", [pid], None, "200", "OK", "SchoolScreening")}
    paths[base + "/{id}/assessment"] = {"post": op("assessmentSchoolScreening", "screened -> assessed.", [pid, ifm], "SchoolScreeningAssessmentRequest", "200", "OK", "SchoolScreening")}
    paths[base + "/{id}/parent-notification"] = {"post": op("parentNotificationSchoolScreening", "assessed -> notified.", [pid, ifm], "SchoolScreeningParentNotificationRequest", "200", "OK", "SchoolScreening")}
    paths[base + "/{id}/referral"] = {"post": op("referralSchoolScreening", "notified -> referred.", [pid, ifm], "SchoolScreeningReferralRequest", "200", "OK", "SchoolScreening")}
    paths[base + "/{id}/closure"] = {"post": op("closureSchoolScreening", "assessed/notified/referred -> closed.", [pid, ifm], "SchoolScreeningClosureRequest", "200", "OK", "SchoolScreening")}


def typed_g5_corr(paths, schemas):
    """Module 98 Correctional Sick-Call Requests (UN Standard Minimum Rules for the Treatment of Prisoners (Mandela Rules, 2015) rules 24-35 and NCCHC Standards for Health Services in Jails (2018); verification required). Flag api.correctional_health (default OFF => 404)."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    pr = {"$ref": "#/components/responses/Problem"}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("integer", format="int64"), "description": "Current version (optimistic concurrency; 412 on mismatch)"}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    sts = ["received", "triaged", "seen", "closed"]
    schemas["SickCallRequestCreateRequest"] = {"type": "object", "required": ["facilityId", "patientId", "complaint"], "properties": {"facilityId": {"type": "string"}, "patientId": {"type": "string"}, "complaint": {"type": "string", "maxLength": 2000}}}
    schemas["SickCallRequest"] = {"type": "object", "required": ["id", "facilityId", "patientId", "values", "status", "createdBy", "createdAt", "updatedAt", "version"], "properties": {"id": s_("string"), "facilityId": s_("string"), "patientId": s_("string"), "values": {"type": "object", "additionalProperties": s_("string"), "description": "Typed values as entered, plus <action>By / <action>At for each completed step"},
        "status": s_("string", enum=sts), "createdBy": s_("string"), "createdAt": s_("string", format="date-time"), "updatedAt": s_("string", format="date-time"), "version": s_("integer", format="int64")}}
    schemas["SickCallRequestPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/SickCallRequest"}), "nextCursor": nul("string")}}
    schemas["SickCallRequestList"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/SickCallRequest"})}}
    schemas["SickCallRequestTriageRequest"] = {"type": "object", "required": ["urgency", "triageNote"], "properties": {"urgency": {"type": "string", "enum": ["routine", "urgent", "emergency"]}, "triageNote": {"type": "string", "maxLength": 2000}, "followUpBy": {"type": "string", "format": "date"}}}
    schemas["SickCallRequestConsultationRequest"] = {"type": "object", "required": ["clinicalNote"], "properties": {"clinicalNote": {"type": "string", "maxLength": 4000}}}
    schemas["SickCallRequestClosureRequest"] = {"type": "object", "required": ["outcome"], "properties": {"outcome": {"type": "string", "maxLength": 2000}}}
    c = {"tags": ["correctional_health"], "x-opes-product": "clinical-records"}
    fl = "Flag api.correctional_health (default OFF => 404). Roles are placeholders (docs/CLINICAL_REVIEW_TODO.md). Verification required against UN Standard Minimum Rules for the Treatment of Prisoners (Mandela Rules, 2015) rules 24-35 and NCCHC Standards for Health Services in Jails (2018). "
    base = "/api/v1/sick-call/sick-call-requests"
    def op(oid, desc, params, body, okc, okd, okschema):
        d = {**c, "operationId": oid, "description": fl + desc, "parameters": params, "responses": {**jok(okc, okd, ref(okschema)), "400": pr, "403": pr, "404": pr, "409": pr, "412": pr, "default": pr}}
        if body: d["requestBody"] = jbody(body)
        return d
    paths[base] = {"post": op("createSickCallRequest", "Creates a record in state received.", [idp], "SickCallRequestCreateRequest", "201", "Created", "SickCallRequest"),
        "get": op("listSickCallRequest", "Newest first; facility-scoped.", [{"name": "status", "in": "query", "schema": s_("string", enum=sts)}] + cl, None, "200", "Page", "SickCallRequestPage")}
    paths[base + "/follow-up-due"] = {"get": op("listSickCallRequestFollowUpDue", "Records in triaged whose followUpBy is on or before asOf (default today, UTC).", [{"name": "asOf", "in": "query", "schema": s_("string", format="date")}], None, "200", "OK", "SickCallRequestList")}
    paths[base + "/{id}"] = {"get": op("getSickCallRequest", "", [pid], None, "200", "OK", "SickCallRequest")}
    paths[base + "/{id}/triage"] = {"post": op("triageSickCallRequest", "received -> triaged.", [pid, ifm], "SickCallRequestTriageRequest", "200", "OK", "SickCallRequest")}
    paths[base + "/{id}/consultation"] = {"post": op("consultationSickCallRequest", "triaged -> seen.", [pid, ifm], "SickCallRequestConsultationRequest", "200", "OK", "SickCallRequest")}
    paths[base + "/{id}/closure"] = {"post": op("closureSickCallRequest", "seen -> closed.", [pid, ifm], "SickCallRequestClosureRequest", "200", "OK", "SickCallRequest")}


def typed_g5_vig(paths, schemas):
    """Module 99 Adverse Drug Reaction Reports (WHO-UMC causality assessment system; ICH E2A (1994) seriousness criteria; ICH E2B(R3) individual case safety report; verification required). Flag api.vigilance (default OFF => 404)."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    pr = {"$ref": "#/components/responses/Problem"}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("integer", format="int64"), "description": "Current version (optimistic concurrency; 412 on mismatch)"}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    sts = ["reported", "assessed", "submitted", "closed"]
    schemas["AdrReportCreateRequest"] = {"type": "object", "required": ["facilityId", "patientId", "suspectProduct", "reactionDescription", "onsetDate", "serious"], "properties": {"facilityId": {"type": "string"}, "patientId": {"type": "string"}, "suspectProduct": {"type": "string", "maxLength": 200}, "reactionDescription": {"type": "string", "maxLength": 2000}, "onsetDate": {"type": "string", "format": "date"}, "serious": {"type": "boolean"}, "seriousnessCriterion": {"type": "string", "enum": ["death", "life_threatening", "hospitalisation", "disability", "congenital_anomaly", "other_medically_important"]}}}
    schemas["AdrReport"] = {"type": "object", "required": ["id", "facilityId", "patientId", "values", "status", "createdBy", "createdAt", "updatedAt", "version"], "properties": {"id": s_("string"), "facilityId": s_("string"), "patientId": s_("string"), "values": {"type": "object", "additionalProperties": s_("string"), "description": "Typed values as entered, plus <action>By / <action>At for each completed step"},
        "status": s_("string", enum=sts), "createdBy": s_("string"), "createdAt": s_("string", format="date-time"), "updatedAt": s_("string", format="date-time"), "version": s_("integer", format="int64")}}
    schemas["AdrReportPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/AdrReport"}), "nextCursor": nul("string")}}
    schemas["AdrReportList"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/AdrReport"})}}
    schemas["AdrReportCausalityAssessmentRequest"] = {"type": "object", "required": ["causality", "rationale"], "properties": {"causality": {"type": "string", "enum": ["certain", "probable", "possible", "unlikely", "conditional", "unassessable"]}, "rationale": {"type": "string", "maxLength": 2000}}}
    schemas["AdrReportRegulatorSubmissionRequest"] = {"type": "object", "required": ["regulatorRef", "submittedOn"], "properties": {"regulatorRef": {"type": "string", "maxLength": 120}, "submittedOn": {"type": "string", "format": "date"}}}
    schemas["AdrReportClosureRequest"] = {"type": "object", "required": ["outcome"], "properties": {"outcome": {"type": "string", "maxLength": 2000}}}
    c = {"tags": ["vigilance"], "x-opes-product": "clinical-records"}
    fl = "Flag api.vigilance (default OFF => 404). Roles are placeholders (docs/CLINICAL_REVIEW_TODO.md). Verification required against WHO-UMC causality assessment system; ICH E2A (1994) seriousness criteria; ICH E2B(R3) individual case safety report. "
    base = "/api/v1/adr-reporting/adr-reports"
    def op(oid, desc, params, body, okc, okd, okschema):
        d = {**c, "operationId": oid, "description": fl + desc, "parameters": params, "responses": {**jok(okc, okd, ref(okschema)), "400": pr, "403": pr, "404": pr, "409": pr, "412": pr, "default": pr}}
        if body: d["requestBody"] = jbody(body)
        return d
    paths[base] = {"post": op("createAdrReport", "Creates a record in state reported.", [idp], "AdrReportCreateRequest", "201", "Created", "AdrReport"),
        "get": op("listAdrReport", "Newest first; facility-scoped.", [{"name": "status", "in": "query", "schema": s_("string", enum=sts)}] + cl, None, "200", "Page", "AdrReportPage")}
    paths[base + "/{id}"] = {"get": op("getAdrReport", "", [pid], None, "200", "OK", "AdrReport")}
    paths[base + "/{id}/causality-assessment"] = {"post": op("causalityAssessmentAdrReport", "reported -> assessed.", [pid, ifm], "AdrReportCausalityAssessmentRequest", "200", "OK", "AdrReport")}
    paths[base + "/{id}/regulator-submission"] = {"post": op("regulatorSubmissionAdrReport", "assessed -> submitted.", [pid, ifm], "AdrReportRegulatorSubmissionRequest", "200", "OK", "AdrReport")}
    paths[base + "/{id}/closure"] = {"post": op("closureAdrReport", "assessed/submitted -> closed.", [pid, ifm], "AdrReportClosureRequest", "200", "OK", "AdrReport")}


def typed_g5_mdm(paths, schemas):
    """Module 83 Master Data Items (ISO 8000-110:2021 (master data quality, exchange of characteristic data) and DAMA-DMBOK 2 (data stewardship); verification required). Flag api.data_master (default OFF => 404)."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    pr = {"$ref": "#/components/responses/Problem"}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("integer", format="int64"), "description": "Current version (optimistic concurrency; 412 on mismatch)"}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    sts = ["draft", "approved", "retired"]
    schemas["MasterDataItemCreateRequest"] = {"type": "object", "required": ["domain", "code", "nameEn", "nameFr"], "properties": {"domain": {"type": "string", "maxLength": 40}, "code": {"type": "string", "maxLength": 60}, "nameEn": {"type": "string", "maxLength": 200}, "nameFr": {"type": "string", "maxLength": 200}}}
    schemas["MasterDataItem"] = {"type": "object", "required": ["id", "values", "status", "createdBy", "createdAt", "updatedAt", "version"], "properties": {"id": s_("string"), "values": {"type": "object", "additionalProperties": s_("string"), "description": "Typed values as entered, plus <action>By / <action>At for each completed step"},
        "status": s_("string", enum=sts), "createdBy": s_("string"), "createdAt": s_("string", format="date-time"), "updatedAt": s_("string", format="date-time"), "version": s_("integer", format="int64")}}
    schemas["MasterDataItemPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/MasterDataItem"}), "nextCursor": nul("string")}}
    schemas["MasterDataItemList"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/MasterDataItem"})}}
    schemas["MasterDataItemApprovalRequest"] = {"type": "object", "required": [], "properties": {"approvalNote": {"type": "string", "maxLength": 500}}}
    schemas["MasterDataItemRetirementRequest"] = {"type": "object", "required": ["retirementReason"], "properties": {"retirementReason": {"type": "string", "maxLength": 500}}}
    c = {"tags": ["data_master"], "x-opes-product": "platform-governance"}
    fl = "Flag api.data_master (default OFF => 404). Roles are placeholders (docs/CLINICAL_REVIEW_TODO.md). Verification required against ISO 8000-110:2021 (master data quality, exchange of characteristic data) and DAMA-DMBOK 2 (data stewardship). "
    base = "/api/v1/master-data-items/items"
    def op(oid, desc, params, body, okc, okd, okschema):
        d = {**c, "operationId": oid, "description": fl + desc, "parameters": params, "responses": {**jok(okc, okd, ref(okschema)), "400": pr, "403": pr, "404": pr, "409": pr, "412": pr, "default": pr}}
        if body: d["requestBody"] = jbody(body)
        return d
    paths[base] = {"post": op("createMasterDataItem", "Creates a record in state draft.", [idp], "MasterDataItemCreateRequest", "201", "Created", "MasterDataItem"),
        "get": op("listMasterDataItem", "Newest first.", [{"name": "status", "in": "query", "schema": s_("string", enum=sts)}] + cl, None, "200", "Page", "MasterDataItemPage")}
    paths[base + "/{id}"] = {"get": op("getMasterDataItem", "", [pid], None, "200", "OK", "MasterDataItem")}
    paths[base + "/{id}/approval"] = {"post": op("approvalMasterDataItem", "draft -> approved.", [pid, ifm], "MasterDataItemApprovalRequest", "200", "OK", "MasterDataItem")}
    paths[base + "/{id}/retirement"] = {"post": op("retirementMasterDataItem", "approved -> retired.", [pid, ifm], "MasterDataItemRetirementRequest", "200", "OK", "MasterDataItem")}


def typed_g5_population(paths, schemas):
    """Module 82 population health read model (CMS cell size suppression policy, HIPAA 45 CFR 164.514(b); verification required). Flag api.analytics_bi (default OFF => 404). Read-only."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    pr = {"$ref": "#/components/responses/Problem"}
    schemas["PopulationCell"] = {"type": "object", "required": ["facilityId", "gender", "bandStartYears", "bandWidthYears", "suppressed"], "properties": {"facilityId": s_("string"), "gender": s_("string"),
        "bandStartYears": s_("integer"), "bandWidthYears": s_("integer"), "count": nul("integer", description="null when suppressed"), "suppressed": s_("boolean")}}
    schemas["PopulationRegistrations"] = {"type": "object", "required": ["bandWidthYears", "minCellSize", "cells"], "properties": {"bandWidthYears": s_("integer"), "minCellSize": s_("integer"),
        "cells": arr({"$ref": "#/components/schemas/PopulationCell"})}}
    params = [{"name": "bandWidthYears", "in": "query", "required": True, "schema": s_("integer", minimum=1, maximum=150), "description": "Age band width; no default"},
              {"name": "minCellSize", "in": "query", "required": True, "schema": s_("integer", minimum=1), "description": "Cells below this are suppressed; no default"},
              {"name": "from", "in": "query", "schema": s_("string", format="date-time")}, {"name": "to", "in": "query", "schema": s_("string", format="date-time")}]
    paths["/api/v1/population-health/registrations"] = {"get": {"tags": ["analytics_bi"], "x-opes-product": "analytics-ai", "operationId": "getPopulationRegistrations",
        "description": "Flag api.analytics_bi (default OFF => 404). Admin only (placeholder role). Registration counts per facility, gender and age band with small-cell suppression; aggregates only, no complementary suppression. Verification required against the CMS cell size suppression policy and 45 CFR 164.514(b).",
        "parameters": params, "responses": {**jok("200", "OK", ref("PopulationRegistrations")), "400": pr, "403": pr, "404": pr, "default": pr}}}


SPECIALTY_PACK_MODULES = [
    # (flag module, path prefix, PascalCase, product): D5500 standards-based typed depth of modules 13, 15, 25, 26, 27, 30, 31
    ("anatomic_pathology", "/api/v1/diagnostics/standards/anatomic-pathology", "AnatomicPathology", "lab-imaging-results"),
    ("procedure_diagnostics", "/api/v1/diagnostics/standards/procedure-diagnostics", "ProcedureDiagnostics", "lab-imaging-results"),
    ("dental", "/api/v1/specialties/standards/dental", "Dental", "specialty-programs"),
    ("ophthalmology", "/api/v1/specialties/standards/ophthalmology", "Ophthalmology", "specialty-programs"),
    ("ent", "/api/v1/specialties/standards/ent", "Ent", "specialty-programs"),
    ("cardiology", "/api/v1/specialties/standards/cardiology", "Cardiology", "specialty-programs"),
    ("neurology", "/api/v1/specialties/standards/neurology", "Neurology", "specialty-programs"),
]


def typed_specialty_pack(paths, schemas):
    """Standards-based typed depth for modules 13, 15, 25, 26, 27, 30, 31 (D5500). Existing flags api.<module> (default OFF => 404). Roles are placeholders: read admin|clinician|saas_admin, write and review admin|clinician, parameters and checklist import admin."""
    s_ = lambda t, **kw: {"type": t, **kw}
    nul = lambda t, **kw: {"type": [t, "null"], **kw}
    arr = lambda items: {"type": "array", "items": items}
    pr = {"$ref": "#/components/responses/Problem"}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("integer", format="int64"), "description": "Current version (optimistic concurrency; 412 on mismatch)"}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    dt = lambda: s_("string", format="date-time")
    sc = "SpecialtyPack"
    anyv = {"description": "number, boolean, text, a list or (CAP synoptic answers) an object"}
    schemas[sc + "AssessmentRequest"] = {"type": "object", "required": ["facilityId", "ruleCode", "inputs"], "properties": {"facilityId": s_("string"), "ruleCode": s_("string"), "subjectRef": nul("string", maxLength=200, description="Free reference (a patient or case); not validated against another module"),
        "inputs": {"type": "object", "additionalProperties": anyv, "description": "Typed inputs of the chosen rule (see GET standards); unknown or out-of-range inputs are refused"}}}
    schemas[sc + "Assessment"] = {"type": "object", "required": ["id", "facilityId", "module", "ruleCode", "inputs", "paramsUsed", "band", "flags", "details", "ruleEdition", "status", "recordedBy", "recordedAt", "updatedAt", "version"], "properties": {
        "id": s_("string"), "facilityId": s_("string"), "module": s_("string"), "ruleCode": s_("string"), "subjectRef": nul("string"), "inputs": {"type": "object", "additionalProperties": anyv},
        "paramsUsed": {"type": "object", "additionalProperties": s_("string"), "description": "The clinic parameters (and checklist code and version) in force when the rule ran"}, "score": nul("number"), "band": s_("string"),
        "flags": arr(s_("string")), "details": {"type": "object", "additionalProperties": True}, "ruleEdition": s_("string"), "status": s_("string", enum=["recorded", "reviewed"]), "recordedBy": s_("string"),
        "recordedAt": dt(), "reviewedBy": nul("string"), "reviewedAt": nul("string", format="date-time"), "reviewNote": nul("string"), "updatedAt": dt(), "version": s_("integer", format="int64")}}
    schemas[sc + "AssessmentPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/" + sc + "Assessment"}), "nextCursor": nul("string")}}
    schemas[sc + "ReviewRequest"] = {"type": "object", "properties": {"note": nul("string", maxLength=2000, description="Required when the assessment has flags")}}
    schemas[sc + "ConfigRequest"] = {"type": "object", "required": ["params"], "properties": {"params": {"type": "object", "additionalProperties": s_("string", maxLength=60), "description": "Only the parameter names the rule declares; numbers as text"}}}
    schemas[sc + "RuleConfig"] = {"type": "object", "required": ["module", "ruleCode", "params", "updatedBy", "updatedAt", "version"], "properties": {"module": s_("string"), "ruleCode": s_("string"),
        "params": {"type": "object", "additionalProperties": s_("string")}, "updatedBy": s_("string"), "updatedAt": dt(), "version": s_("integer", format="int64")}}
    schemas[sc + "Rule"] = {"type": "object", "required": ["module", "code", "title", "standard", "edition", "citation", "inputs", "params"], "properties": {"module": s_("string"), "code": s_("string"), "title": s_("string"), "standard": s_("string"),
        "edition": s_("string"), "citation": s_("string"), "inputs": arr(s_("string")), "params": arr(s_("string"))}}
    schemas[sc + "ChecklistSummary"] = {"type": "object", "required": ["code", "protocol", "protocolVersion", "importedBy", "importedAt", "version"], "properties": {"code": s_("string"), "protocol": s_("string"), "protocolVersion": s_("string"),
        "importedBy": s_("string"), "importedAt": dt(), "version": s_("integer", format="int64")}}
    schemas[sc + "Checklist"] = {"type": "object", "required": ["code", "protocol", "protocolVersion", "definition", "importedBy", "importedAt", "version"], "properties": {"code": s_("string"), "protocol": s_("string"), "protocolVersion": s_("string"),
        "definition": {"type": "object", "additionalProperties": True}, "importedBy": s_("string"), "importedAt": dt(), "version": s_("integer", format="int64")}}
    schemas[sc + "ChecklistDefinition"] = {"type": "object", "required": ["protocol", "version", "sections"], "description": "A CAP cancer protocol checklist converted by the clinic to this shape (nothing is shipped): sections[].questions[] with id, text, type single|multi|text|number, required, choices, allowOther, requiredWhen{id,equals}, min, max",
        "properties": {"protocol": s_("string", maxLength=200), "version": s_("string", maxLength=80), "sections": arr({"type": "object", "additionalProperties": True})}}
    schemas[sc + "Standards"] = {"type": "object", "required": ["banner", "items", "configs", "checklists"], "properties": {"banner": s_("string", description="verification required banner"), "items": arr({"$ref": "#/components/schemas/" + sc + "Rule"}),
        "configs": arr({"$ref": "#/components/schemas/" + sc + "RuleConfig"}), "checklists": arr({"$ref": "#/components/schemas/" + sc + "ChecklistSummary"})}}
    fl = "Flag api.<module> (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md); limits the standard leaves to the clinic are clinic parameters, refused as not configured until set. "
    for mod, base, P, prod in SPECIALTY_PACK_MODULES:
        c = {"tags": [mod], "x-opes-product": prod}
        def op(oid, desc, params, body, okc, okd, okschema, c=c):
            d = {**c, "operationId": oid, "description": fl + desc, "parameters": params, "responses": {**jok(okc, okd, ref(okschema)), "400": pr, "403": pr, "404": pr, "409": pr, "412": pr, "default": pr}}
            if body: d["requestBody"] = jbody(body)
            return d
        paths[base + "/standards"] = {"get": op("listSpecialtyPack" + P + "Standards", "The published rules of this module with standard, edition, citation, typed inputs, the clinic parameters each needs and the parameters currently configured. Roles admin, clinician, saas_admin.", [], None, "200", "OK", sc + "Standards")}
        paths[base + "/rule-config/{ruleCode}"] = {"put": op("setSpecialtyPack" + P + "RuleConfig", "Admin only. Sets (merges) the clinic parameters of one rule; If-Match is the current version, 0 when none exists yet.",
            [{"name": "ruleCode", "in": "path", "required": True, "schema": s_("string")}, ifm], sc + "ConfigRequest", "200", "Saved", sc + "RuleConfig")}
        paths[base + "/assessments"] = {"post": op("recordSpecialtyPack" + P + "Assessment", "Admin or clinician. Idempotent. Score, band and flags are computed server side from the rule and the clinic parameters; never client values.", [idp], sc + "AssessmentRequest", "201", "Created", sc + "Assessment"),
            "get": op("listSpecialtyPack" + P + "Assessments", "Newest first; facility-scoped. Roles admin, clinician, saas_admin.", [{"name": "ruleCode", "in": "query", "schema": s_("string")}, {"name": "status", "in": "query", "schema": s_("string", enum=["recorded", "reviewed"])}] + cl, None, "200", "Page", sc + "AssessmentPage")}
        paths[base + "/assessments/{id}"] = {"get": op("getSpecialtyPack" + P + "Assessment", "Roles admin, clinician, saas_admin.", [pid], None, "200", "OK", sc + "Assessment")}
        paths[base + "/assessments/{id}/review"] = {"post": op("reviewSpecialtyPack" + P + "Assessment", "Admin or clinician. recorded -> reviewed, once; a flagged assessment needs a note.", [pid, ifm], sc + "ReviewRequest", "200", "Reviewed", sc + "Assessment")}
        if mod == "anatomic_pathology":
            paths[base + "/checklists/{code}"] = {"put": op("importSpecialtyPack" + P + "Checklist", "Admin only. Imports (or replaces) a CAP cancer protocol checklist definition the clinic is licensed to use; If-Match is the current version, 0 when new. Synoptic reports (rule cap_synoptic) record the checklist code and protocol version.",
                [{"name": "code", "in": "path", "required": True, "schema": s_("string", pattern="^[a-z][a-z0-9_]{0,79}$")}, ifm], sc + "ChecklistDefinition", "200", "Imported", sc + "Checklist")}



def typed_std_behavioural_health(paths, schemas):
    """Module 32 Behavioural health and psychiatry: standards-based typed assessments (D5320). Flag api.behavioural_health (default OFF => 404). Roles are placeholders: write clinician, read clinician, review clinician."""
    s_ = lambda t, **kw: {"type": t, **kw}
    nul = lambda t, **kw: {"type": [t, "null"], **kw}
    arr = lambda items: {"type": "array", "items": items}
    pr = {"$ref": "#/components/responses/Problem"}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("integer", format="int64"), "description": "Current version (optimistic concurrency; 412 on mismatch)"}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    dt = lambda: s_("string", format="date-time")
    sc = "BehaviouralHealth"
    anyv = {"oneOf": [s_("number"), s_("boolean"), s_("string")]}
    schemas[sc + "AssessmentRequest"] = {"type": "object", "required": ["facilityId", "instrument", "inputs"], "properties": {"facilityId": s_("string"), "patientId": nul("string"), "instrument": s_("string"),
        "inputs": {"type": "object", "additionalProperties": anyv, "description": "Typed inputs of the chosen instrument (see GET standards); unknown or out-of-range inputs are refused"}}}
    schemas[sc + "Assessment"] = {"type": "object", "required": ["id", "facilityId", "instrument", "inputs", "band", "flags", "details", "ruleEdition", "status", "recordedBy", "recordedAt", "updatedAt", "version"], "properties": {
        "id": s_("string"), "facilityId": s_("string"), "patientId": nul("string"), "instrument": s_("string"), "inputs": {"type": "object", "additionalProperties": anyv}, "score": nul("number"), "band": s_("string"),
        "flags": arr(s_("string")), "details": {"type": "object", "additionalProperties": True}, "ruleEdition": s_("string"), "status": s_("string", enum=["recorded", "reviewed"]), "recordedBy": s_("string"),
        "recordedAt": dt(), "reviewedBy": nul("string"), "reviewedAt": nul("string", format="date-time"), "reviewNote": nul("string"), "updatedAt": dt(), "version": s_("integer", format="int64")}}
    schemas[sc + "AssessmentPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/" + sc + "Assessment"}), "nextCursor": nul("string")}}
    schemas[sc + "ReviewRequest"] = {"type": "object", "properties": {"note": nul("string", maxLength=2000, description="Required when the assessment has flags")}}
    schemas[sc + "Rule"] = {"type": "object", "required": ["code", "title", "standard", "edition", "citation", "inputs"], "properties": {"code": s_("string"), "title": s_("string"), "standard": s_("string"),
        "edition": s_("string"), "citation": s_("string"), "inputs": arr(s_("string"))}}
    schemas[sc + "Standards"] = {"type": "object", "required": ["banner", "items"], "properties": {"banner": s_("string", description="verification required banner"), "items": arr({"$ref": "#/components/schemas/" + sc + "Rule"})}}
    c = {"tags": ["behavioural_health"], "x-opes-product": "specialty-programs"}
    fl = "Flag api.behavioural_health (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). "
    def op(oid, desc, params, body, okc, okd, okschema):
        d = {**c, "operationId": oid, "description": fl + desc, "parameters": params, "responses": {**jok(okc, okd, ref(okschema)), "400": pr, "403": pr, "404": pr, "409": pr, "412": pr, "default": pr}}
        if body: d["requestBody"] = jbody(body)
        return d
    base = "/api/v1/standards-pack/behavioural-health"
    paths[base + "/standards"] = {"get": op("listBehaviouralHealthStandards", "The published rules applied, with standard, edition and citation.", [], None, "200", "OK", sc + "Standards")}
    paths[base + "/assessments"] = {"post": op("recordBehaviouralHealthAssessment", "Score and band are computed server side from the instrument; never client values.", [idp], sc + "AssessmentRequest", "201", "Created", sc + "Assessment"),
        "get": op("listBehaviouralHealthAssessments", "Newest first; facility-scoped.", [{"name": "instrument", "in": "query", "schema": s_("string")}, {"name": "status", "in": "query", "schema": s_("string", enum=["recorded", "reviewed"])}, {"name": "patientId", "in": "query", "schema": s_("string")}] + cl, None, "200", "Page", sc + "AssessmentPage")}
    paths[base + "/assessments/{id}"] = {"get": op("getBehaviouralHealthAssessment", "", [pid], None, "200", "OK", sc + "Assessment")}
    paths[base + "/assessments/{id}/review"] = {"post": op("reviewBehaviouralHealthAssessment", "recorded -> reviewed, once; a flagged assessment needs a note.", [pid, ifm], sc + "ReviewRequest", "200", "Reviewed", sc + "Assessment")}


def typed_std_rehabilitation(paths, schemas):
    """Module 33 Rehabilitation and physiotherapy: standards-based typed assessments (D5330). Flag api.rehabilitation (default OFF => 404). Roles are placeholders: write clinician, read admin/clinician, review clinician."""
    s_ = lambda t, **kw: {"type": t, **kw}
    nul = lambda t, **kw: {"type": [t, "null"], **kw}
    arr = lambda items: {"type": "array", "items": items}
    pr = {"$ref": "#/components/responses/Problem"}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("integer", format="int64"), "description": "Current version (optimistic concurrency; 412 on mismatch)"}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    dt = lambda: s_("string", format="date-time")
    sc = "Rehabilitation"
    anyv = {"oneOf": [s_("number"), s_("boolean"), s_("string")]}
    schemas[sc + "AssessmentRequest"] = {"type": "object", "required": ["facilityId", "instrument", "inputs"], "properties": {"facilityId": s_("string"), "patientId": nul("string"), "instrument": s_("string"),
        "inputs": {"type": "object", "additionalProperties": anyv, "description": "Typed inputs of the chosen instrument (see GET standards); unknown or out-of-range inputs are refused"}}}
    schemas[sc + "Assessment"] = {"type": "object", "required": ["id", "facilityId", "instrument", "inputs", "band", "flags", "details", "ruleEdition", "status", "recordedBy", "recordedAt", "updatedAt", "version"], "properties": {
        "id": s_("string"), "facilityId": s_("string"), "patientId": nul("string"), "instrument": s_("string"), "inputs": {"type": "object", "additionalProperties": anyv}, "score": nul("number"), "band": s_("string"),
        "flags": arr(s_("string")), "details": {"type": "object", "additionalProperties": True}, "ruleEdition": s_("string"), "status": s_("string", enum=["recorded", "reviewed"]), "recordedBy": s_("string"),
        "recordedAt": dt(), "reviewedBy": nul("string"), "reviewedAt": nul("string", format="date-time"), "reviewNote": nul("string"), "updatedAt": dt(), "version": s_("integer", format="int64")}}
    schemas[sc + "AssessmentPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/" + sc + "Assessment"}), "nextCursor": nul("string")}}
    schemas[sc + "ReviewRequest"] = {"type": "object", "properties": {"note": nul("string", maxLength=2000, description="Required when the assessment has flags")}}
    schemas[sc + "Rule"] = {"type": "object", "required": ["code", "title", "standard", "edition", "citation", "inputs"], "properties": {"code": s_("string"), "title": s_("string"), "standard": s_("string"),
        "edition": s_("string"), "citation": s_("string"), "inputs": arr(s_("string"))}}
    schemas[sc + "Standards"] = {"type": "object", "required": ["banner", "items"], "properties": {"banner": s_("string", description="verification required banner"), "items": arr({"$ref": "#/components/schemas/" + sc + "Rule"})}}
    c = {"tags": ["rehabilitation"], "x-opes-product": "specialty-programs"}
    fl = "Flag api.rehabilitation (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). "
    def op(oid, desc, params, body, okc, okd, okschema):
        d = {**c, "operationId": oid, "description": fl + desc, "parameters": params, "responses": {**jok(okc, okd, ref(okschema)), "400": pr, "403": pr, "404": pr, "409": pr, "412": pr, "default": pr}}
        if body: d["requestBody"] = jbody(body)
        return d
    base = "/api/v1/standards-pack/rehabilitation"
    paths[base + "/standards"] = {"get": op("listRehabilitationStandards", "The published rules applied, with standard, edition and citation.", [], None, "200", "OK", sc + "Standards")}
    paths[base + "/assessments"] = {"post": op("recordRehabilitationAssessment", "Score and band are computed server side from the instrument; never client values.", [idp], sc + "AssessmentRequest", "201", "Created", sc + "Assessment"),
        "get": op("listRehabilitationAssessments", "Newest first; facility-scoped.", [{"name": "instrument", "in": "query", "schema": s_("string")}, {"name": "status", "in": "query", "schema": s_("string", enum=["recorded", "reviewed"])}, {"name": "patientId", "in": "query", "schema": s_("string")}] + cl, None, "200", "Page", sc + "AssessmentPage")}
    paths[base + "/assessments/{id}"] = {"get": op("getRehabilitationAssessment", "", [pid], None, "200", "OK", sc + "Assessment")}
    paths[base + "/assessments/{id}/review"] = {"post": op("reviewRehabilitationAssessment", "recorded -> reviewed, once; a flagged assessment needs a note.", [pid, ifm], sc + "ReviewRequest", "200", "Reviewed", sc + "Assessment")}


def typed_std_clinical_nutrition(paths, schemas):
    """Module 34 Clinical nutrition and dietetics: standards-based typed assessments (D5340). Flag api.clinical_nutrition (default OFF => 404). Roles are placeholders: write clinician, read admin/clinician, review clinician."""
    s_ = lambda t, **kw: {"type": t, **kw}
    nul = lambda t, **kw: {"type": [t, "null"], **kw}
    arr = lambda items: {"type": "array", "items": items}
    pr = {"$ref": "#/components/responses/Problem"}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("integer", format="int64"), "description": "Current version (optimistic concurrency; 412 on mismatch)"}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    dt = lambda: s_("string", format="date-time")
    sc = "ClinicalNutrition"
    anyv = {"oneOf": [s_("number"), s_("boolean"), s_("string")]}
    schemas[sc + "AssessmentRequest"] = {"type": "object", "required": ["facilityId", "instrument", "inputs"], "properties": {"facilityId": s_("string"), "patientId": nul("string"), "instrument": s_("string"),
        "inputs": {"type": "object", "additionalProperties": anyv, "description": "Typed inputs of the chosen instrument (see GET standards); unknown or out-of-range inputs are refused"}}}
    schemas[sc + "Assessment"] = {"type": "object", "required": ["id", "facilityId", "instrument", "inputs", "band", "flags", "details", "ruleEdition", "status", "recordedBy", "recordedAt", "updatedAt", "version"], "properties": {
        "id": s_("string"), "facilityId": s_("string"), "patientId": nul("string"), "instrument": s_("string"), "inputs": {"type": "object", "additionalProperties": anyv}, "score": nul("number"), "band": s_("string"),
        "flags": arr(s_("string")), "details": {"type": "object", "additionalProperties": True}, "ruleEdition": s_("string"), "status": s_("string", enum=["recorded", "reviewed"]), "recordedBy": s_("string"),
        "recordedAt": dt(), "reviewedBy": nul("string"), "reviewedAt": nul("string", format="date-time"), "reviewNote": nul("string"), "updatedAt": dt(), "version": s_("integer", format="int64")}}
    schemas[sc + "AssessmentPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/" + sc + "Assessment"}), "nextCursor": nul("string")}}
    schemas[sc + "ReviewRequest"] = {"type": "object", "properties": {"note": nul("string", maxLength=2000, description="Required when the assessment has flags")}}
    schemas[sc + "Rule"] = {"type": "object", "required": ["code", "title", "standard", "edition", "citation", "inputs"], "properties": {"code": s_("string"), "title": s_("string"), "standard": s_("string"),
        "edition": s_("string"), "citation": s_("string"), "inputs": arr(s_("string"))}}
    schemas[sc + "Standards"] = {"type": "object", "required": ["banner", "items"], "properties": {"banner": s_("string", description="verification required banner"), "items": arr({"$ref": "#/components/schemas/" + sc + "Rule"})}}
    c = {"tags": ["clinical_nutrition"], "x-opes-product": "clinical-records"}
    fl = "Flag api.clinical_nutrition (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). "
    def op(oid, desc, params, body, okc, okd, okschema):
        d = {**c, "operationId": oid, "description": fl + desc, "parameters": params, "responses": {**jok(okc, okd, ref(okschema)), "400": pr, "403": pr, "404": pr, "409": pr, "412": pr, "default": pr}}
        if body: d["requestBody"] = jbody(body)
        return d
    base = "/api/v1/standards-pack/clinical-nutrition"
    paths[base + "/standards"] = {"get": op("listClinicalNutritionStandards", "The published rules applied, with standard, edition and citation.", [], None, "200", "OK", sc + "Standards")}
    paths[base + "/assessments"] = {"post": op("recordClinicalNutritionAssessment", "Score and band are computed server side from the instrument; never client values.", [idp], sc + "AssessmentRequest", "201", "Created", sc + "Assessment"),
        "get": op("listClinicalNutritionAssessments", "Newest first; facility-scoped.", [{"name": "instrument", "in": "query", "schema": s_("string")}, {"name": "status", "in": "query", "schema": s_("string", enum=["recorded", "reviewed"])}, {"name": "patientId", "in": "query", "schema": s_("string")}] + cl, None, "200", "Page", sc + "AssessmentPage")}
    paths[base + "/assessments/{id}"] = {"get": op("getClinicalNutritionAssessment", "", [pid], None, "200", "OK", sc + "Assessment")}
    paths[base + "/assessments/{id}/review"] = {"post": op("reviewClinicalNutritionAssessment", "recorded -> reviewed, once; a flagged assessment needs a note.", [pid, ifm], sc + "ReviewRequest", "200", "Reviewed", sc + "Assessment")}


def typed_std_dermatology_wound_care(paths, schemas):
    """Module 35 Dermatology and wound care: standards-based typed assessments (D5350). Flag api.dermatology_wound_care (default OFF => 404). Roles are placeholders: write clinician/triage_nurse, read admin/clinician/triage_nurse, review clinician."""
    s_ = lambda t, **kw: {"type": t, **kw}
    nul = lambda t, **kw: {"type": [t, "null"], **kw}
    arr = lambda items: {"type": "array", "items": items}
    pr = {"$ref": "#/components/responses/Problem"}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("integer", format="int64"), "description": "Current version (optimistic concurrency; 412 on mismatch)"}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    dt = lambda: s_("string", format="date-time")
    sc = "DermatologyWoundCare"
    anyv = {"oneOf": [s_("number"), s_("boolean"), s_("string")]}
    schemas[sc + "AssessmentRequest"] = {"type": "object", "required": ["facilityId", "instrument", "inputs"], "properties": {"facilityId": s_("string"), "patientId": nul("string"), "instrument": s_("string"),
        "inputs": {"type": "object", "additionalProperties": anyv, "description": "Typed inputs of the chosen instrument (see GET standards); unknown or out-of-range inputs are refused"}}}
    schemas[sc + "Assessment"] = {"type": "object", "required": ["id", "facilityId", "instrument", "inputs", "band", "flags", "details", "ruleEdition", "status", "recordedBy", "recordedAt", "updatedAt", "version"], "properties": {
        "id": s_("string"), "facilityId": s_("string"), "patientId": nul("string"), "instrument": s_("string"), "inputs": {"type": "object", "additionalProperties": anyv}, "score": nul("number"), "band": s_("string"),
        "flags": arr(s_("string")), "details": {"type": "object", "additionalProperties": True}, "ruleEdition": s_("string"), "status": s_("string", enum=["recorded", "reviewed"]), "recordedBy": s_("string"),
        "recordedAt": dt(), "reviewedBy": nul("string"), "reviewedAt": nul("string", format="date-time"), "reviewNote": nul("string"), "updatedAt": dt(), "version": s_("integer", format="int64")}}
    schemas[sc + "AssessmentPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/" + sc + "Assessment"}), "nextCursor": nul("string")}}
    schemas[sc + "ReviewRequest"] = {"type": "object", "properties": {"note": nul("string", maxLength=2000, description="Required when the assessment has flags")}}
    schemas[sc + "Rule"] = {"type": "object", "required": ["code", "title", "standard", "edition", "citation", "inputs"], "properties": {"code": s_("string"), "title": s_("string"), "standard": s_("string"),
        "edition": s_("string"), "citation": s_("string"), "inputs": arr(s_("string"))}}
    schemas[sc + "Standards"] = {"type": "object", "required": ["banner", "items"], "properties": {"banner": s_("string", description="verification required banner"), "items": arr({"$ref": "#/components/schemas/" + sc + "Rule"})}}
    c = {"tags": ["dermatology_wound_care"], "x-opes-product": "clinical-records"}
    fl = "Flag api.dermatology_wound_care (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). "
    def op(oid, desc, params, body, okc, okd, okschema):
        d = {**c, "operationId": oid, "description": fl + desc, "parameters": params, "responses": {**jok(okc, okd, ref(okschema)), "400": pr, "403": pr, "404": pr, "409": pr, "412": pr, "default": pr}}
        if body: d["requestBody"] = jbody(body)
        return d
    base = "/api/v1/standards-pack/dermatology-wound-care"
    paths[base + "/standards"] = {"get": op("listDermatologyWoundCareStandards", "The published rules applied, with standard, edition and citation.", [], None, "200", "OK", sc + "Standards")}
    paths[base + "/assessments"] = {"post": op("recordDermatologyWoundCareAssessment", "Score and band are computed server side from the instrument; never client values.", [idp], sc + "AssessmentRequest", "201", "Created", sc + "Assessment"),
        "get": op("listDermatologyWoundCareAssessments", "Newest first; facility-scoped.", [{"name": "instrument", "in": "query", "schema": s_("string")}, {"name": "status", "in": "query", "schema": s_("string", enum=["recorded", "reviewed"])}, {"name": "patientId", "in": "query", "schema": s_("string")}] + cl, None, "200", "Page", sc + "AssessmentPage")}
    paths[base + "/assessments/{id}"] = {"get": op("getDermatologyWoundCareAssessment", "", [pid], None, "200", "OK", sc + "Assessment")}
    paths[base + "/assessments/{id}/review"] = {"post": op("reviewDermatologyWoundCareAssessment", "recorded -> reviewed, once; a flagged assessment needs a note.", [pid, ifm], sc + "ReviewRequest", "200", "Reviewed", sc + "Assessment")}


def typed_std_fertility_ivf(paths, schemas):
    """Module 36 Fertility, IVF and reproductive health: standards-based typed assessments (D5360). Flag api.fertility_ivf (default OFF => 404). Roles are placeholders: write clinician, read admin/clinician, review clinician."""
    s_ = lambda t, **kw: {"type": t, **kw}
    nul = lambda t, **kw: {"type": [t, "null"], **kw}
    arr = lambda items: {"type": "array", "items": items}
    pr = {"$ref": "#/components/responses/Problem"}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("integer", format="int64"), "description": "Current version (optimistic concurrency; 412 on mismatch)"}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    dt = lambda: s_("string", format="date-time")
    sc = "FertilityIvf"
    anyv = {"oneOf": [s_("number"), s_("boolean"), s_("string")]}
    schemas[sc + "AssessmentRequest"] = {"type": "object", "required": ["facilityId", "instrument", "inputs"], "properties": {"facilityId": s_("string"), "patientId": nul("string"), "instrument": s_("string"),
        "inputs": {"type": "object", "additionalProperties": anyv, "description": "Typed inputs of the chosen instrument (see GET standards); unknown or out-of-range inputs are refused"}}}
    schemas[sc + "Assessment"] = {"type": "object", "required": ["id", "facilityId", "instrument", "inputs", "band", "flags", "details", "ruleEdition", "status", "recordedBy", "recordedAt", "updatedAt", "version"], "properties": {
        "id": s_("string"), "facilityId": s_("string"), "patientId": nul("string"), "instrument": s_("string"), "inputs": {"type": "object", "additionalProperties": anyv}, "score": nul("number"), "band": s_("string"),
        "flags": arr(s_("string")), "details": {"type": "object", "additionalProperties": True}, "ruleEdition": s_("string"), "status": s_("string", enum=["recorded", "reviewed"]), "recordedBy": s_("string"),
        "recordedAt": dt(), "reviewedBy": nul("string"), "reviewedAt": nul("string", format="date-time"), "reviewNote": nul("string"), "updatedAt": dt(), "version": s_("integer", format="int64")}}
    schemas[sc + "AssessmentPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/" + sc + "Assessment"}), "nextCursor": nul("string")}}
    schemas[sc + "ReviewRequest"] = {"type": "object", "properties": {"note": nul("string", maxLength=2000, description="Required when the assessment has flags")}}
    schemas[sc + "Rule"] = {"type": "object", "required": ["code", "title", "standard", "edition", "citation", "inputs"], "properties": {"code": s_("string"), "title": s_("string"), "standard": s_("string"),
        "edition": s_("string"), "citation": s_("string"), "inputs": arr(s_("string"))}}
    schemas[sc + "Standards"] = {"type": "object", "required": ["banner", "items"], "properties": {"banner": s_("string", description="verification required banner"), "items": arr({"$ref": "#/components/schemas/" + sc + "Rule"})}}
    c = {"tags": ["fertility_ivf"], "x-opes-product": "clinical-records"}
    fl = "Flag api.fertility_ivf (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). "
    def op(oid, desc, params, body, okc, okd, okschema):
        d = {**c, "operationId": oid, "description": fl + desc, "parameters": params, "responses": {**jok(okc, okd, ref(okschema)), "400": pr, "403": pr, "404": pr, "409": pr, "412": pr, "default": pr}}
        if body: d["requestBody"] = jbody(body)
        return d
    base = "/api/v1/standards-pack/fertility-ivf"
    paths[base + "/standards"] = {"get": op("listFertilityIvfStandards", "The published rules applied, with standard, edition and citation.", [], None, "200", "OK", sc + "Standards")}
    paths[base + "/assessments"] = {"post": op("recordFertilityIvfAssessment", "Score and band are computed server side from the instrument; never client values.", [idp], sc + "AssessmentRequest", "201", "Created", sc + "Assessment"),
        "get": op("listFertilityIvfAssessments", "Newest first; facility-scoped.", [{"name": "instrument", "in": "query", "schema": s_("string")}, {"name": "status", "in": "query", "schema": s_("string", enum=["recorded", "reviewed"])}, {"name": "patientId", "in": "query", "schema": s_("string")}] + cl, None, "200", "Page", sc + "AssessmentPage")}
    paths[base + "/assessments/{id}"] = {"get": op("getFertilityIvfAssessment", "", [pid], None, "200", "OK", sc + "Assessment")}
    paths[base + "/assessments/{id}/review"] = {"post": op("reviewFertilityIvfAssessment", "recorded -> reviewed, once; a flagged assessment needs a note.", [pid, ifm], sc + "ReviewRequest", "200", "Reviewed", sc + "Assessment")}


def typed_std_sports_pain_integrative(paths, schemas):
    """Module 37 Sports medicine, pain and integrative care: standards-based typed assessments (D5370). Flag api.sports_pain_integrative (default OFF => 404). Roles are placeholders: write clinician, read admin/clinician, review clinician."""
    s_ = lambda t, **kw: {"type": t, **kw}
    nul = lambda t, **kw: {"type": [t, "null"], **kw}
    arr = lambda items: {"type": "array", "items": items}
    pr = {"$ref": "#/components/responses/Problem"}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("integer", format="int64"), "description": "Current version (optimistic concurrency; 412 on mismatch)"}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    dt = lambda: s_("string", format="date-time")
    sc = "SportsPainIntegrative"
    anyv = {"oneOf": [s_("number"), s_("boolean"), s_("string")]}
    schemas[sc + "AssessmentRequest"] = {"type": "object", "required": ["facilityId", "instrument", "inputs"], "properties": {"facilityId": s_("string"), "patientId": nul("string"), "instrument": s_("string"),
        "inputs": {"type": "object", "additionalProperties": anyv, "description": "Typed inputs of the chosen instrument (see GET standards); unknown or out-of-range inputs are refused"}}}
    schemas[sc + "Assessment"] = {"type": "object", "required": ["id", "facilityId", "instrument", "inputs", "band", "flags", "details", "ruleEdition", "status", "recordedBy", "recordedAt", "updatedAt", "version"], "properties": {
        "id": s_("string"), "facilityId": s_("string"), "patientId": nul("string"), "instrument": s_("string"), "inputs": {"type": "object", "additionalProperties": anyv}, "score": nul("number"), "band": s_("string"),
        "flags": arr(s_("string")), "details": {"type": "object", "additionalProperties": True}, "ruleEdition": s_("string"), "status": s_("string", enum=["recorded", "reviewed"]), "recordedBy": s_("string"),
        "recordedAt": dt(), "reviewedBy": nul("string"), "reviewedAt": nul("string", format="date-time"), "reviewNote": nul("string"), "updatedAt": dt(), "version": s_("integer", format="int64")}}
    schemas[sc + "AssessmentPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/" + sc + "Assessment"}), "nextCursor": nul("string")}}
    schemas[sc + "ReviewRequest"] = {"type": "object", "properties": {"note": nul("string", maxLength=2000, description="Required when the assessment has flags")}}
    schemas[sc + "Rule"] = {"type": "object", "required": ["code", "title", "standard", "edition", "citation", "inputs"], "properties": {"code": s_("string"), "title": s_("string"), "standard": s_("string"),
        "edition": s_("string"), "citation": s_("string"), "inputs": arr(s_("string"))}}
    schemas[sc + "Standards"] = {"type": "object", "required": ["banner", "items"], "properties": {"banner": s_("string", description="verification required banner"), "items": arr({"$ref": "#/components/schemas/" + sc + "Rule"})}}
    c = {"tags": ["sports_pain_integrative"], "x-opes-product": "clinical-records"}
    fl = "Flag api.sports_pain_integrative (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). "
    def op(oid, desc, params, body, okc, okd, okschema):
        d = {**c, "operationId": oid, "description": fl + desc, "parameters": params, "responses": {**jok(okc, okd, ref(okschema)), "400": pr, "403": pr, "404": pr, "409": pr, "412": pr, "default": pr}}
        if body: d["requestBody"] = jbody(body)
        return d
    base = "/api/v1/standards-pack/sports-pain-integrative"
    paths[base + "/standards"] = {"get": op("listSportsPainIntegrativeStandards", "The published rules applied, with standard, edition and citation.", [], None, "200", "OK", sc + "Standards")}
    paths[base + "/assessments"] = {"post": op("recordSportsPainIntegrativeAssessment", "Score and band are computed server side from the instrument; never client values.", [idp], sc + "AssessmentRequest", "201", "Created", sc + "Assessment"),
        "get": op("listSportsPainIntegrativeAssessments", "Newest first; facility-scoped.", [{"name": "instrument", "in": "query", "schema": s_("string")}, {"name": "status", "in": "query", "schema": s_("string", enum=["recorded", "reviewed"])}, {"name": "patientId", "in": "query", "schema": s_("string")}] + cl, None, "200", "Page", sc + "AssessmentPage")}
    paths[base + "/assessments/{id}"] = {"get": op("getSportsPainIntegrativeAssessment", "", [pid], None, "200", "OK", sc + "Assessment")}
    paths[base + "/assessments/{id}/review"] = {"post": op("reviewSportsPainIntegrativeAssessment", "recorded -> reviewed, once; a flagged assessment needs a note.", [pid, ifm], sc + "ReviewRequest", "200", "Reviewed", sc + "Assessment")}


def typed_std_transplant_management(paths, schemas):
    """Module 38 Transplant management: standards-based typed assessments (D5380). Flag api.transplant_management (default OFF => 404). Roles are placeholders: write clinician, read admin/clinician, review clinician."""
    s_ = lambda t, **kw: {"type": t, **kw}
    nul = lambda t, **kw: {"type": [t, "null"], **kw}
    arr = lambda items: {"type": "array", "items": items}
    pr = {"$ref": "#/components/responses/Problem"}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("integer", format="int64"), "description": "Current version (optimistic concurrency; 412 on mismatch)"}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    dt = lambda: s_("string", format="date-time")
    sc = "TransplantManagement"
    anyv = {"oneOf": [s_("number"), s_("boolean"), s_("string")]}
    schemas[sc + "AssessmentRequest"] = {"type": "object", "required": ["facilityId", "instrument", "inputs"], "properties": {"facilityId": s_("string"), "patientId": nul("string"), "instrument": s_("string"),
        "inputs": {"type": "object", "additionalProperties": anyv, "description": "Typed inputs of the chosen instrument (see GET standards); unknown or out-of-range inputs are refused"}}}
    schemas[sc + "Assessment"] = {"type": "object", "required": ["id", "facilityId", "instrument", "inputs", "band", "flags", "details", "ruleEdition", "status", "recordedBy", "recordedAt", "updatedAt", "version"], "properties": {
        "id": s_("string"), "facilityId": s_("string"), "patientId": nul("string"), "instrument": s_("string"), "inputs": {"type": "object", "additionalProperties": anyv}, "score": nul("number"), "band": s_("string"),
        "flags": arr(s_("string")), "details": {"type": "object", "additionalProperties": True}, "ruleEdition": s_("string"), "status": s_("string", enum=["recorded", "reviewed"]), "recordedBy": s_("string"),
        "recordedAt": dt(), "reviewedBy": nul("string"), "reviewedAt": nul("string", format="date-time"), "reviewNote": nul("string"), "updatedAt": dt(), "version": s_("integer", format="int64")}}
    schemas[sc + "AssessmentPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/" + sc + "Assessment"}), "nextCursor": nul("string")}}
    schemas[sc + "ReviewRequest"] = {"type": "object", "properties": {"note": nul("string", maxLength=2000, description="Required when the assessment has flags")}}
    schemas[sc + "Rule"] = {"type": "object", "required": ["code", "title", "standard", "edition", "citation", "inputs"], "properties": {"code": s_("string"), "title": s_("string"), "standard": s_("string"),
        "edition": s_("string"), "citation": s_("string"), "inputs": arr(s_("string"))}}
    schemas[sc + "Standards"] = {"type": "object", "required": ["banner", "items"], "properties": {"banner": s_("string", description="verification required banner"), "items": arr({"$ref": "#/components/schemas/" + sc + "Rule"})}}
    c = {"tags": ["transplant_management"], "x-opes-product": "clinical-records"}
    fl = "Flag api.transplant_management (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). "
    def op(oid, desc, params, body, okc, okd, okschema):
        d = {**c, "operationId": oid, "description": fl + desc, "parameters": params, "responses": {**jok(okc, okd, ref(okschema)), "400": pr, "403": pr, "404": pr, "409": pr, "412": pr, "default": pr}}
        if body: d["requestBody"] = jbody(body)
        return d
    base = "/api/v1/standards-pack/transplant-management"
    paths[base + "/standards"] = {"get": op("listTransplantManagementStandards", "The published rules applied, with standard, edition and citation.", [], None, "200", "OK", sc + "Standards")}
    paths[base + "/assessments"] = {"post": op("recordTransplantManagementAssessment", "Score and band are computed server side from the instrument; never client values.", [idp], sc + "AssessmentRequest", "201", "Created", sc + "Assessment"),
        "get": op("listTransplantManagementAssessments", "Newest first; facility-scoped.", [{"name": "instrument", "in": "query", "schema": s_("string")}, {"name": "status", "in": "query", "schema": s_("string", enum=["recorded", "reviewed"])}, {"name": "patientId", "in": "query", "schema": s_("string")}] + cl, None, "200", "Page", sc + "AssessmentPage")}
    paths[base + "/assessments/{id}"] = {"get": op("getTransplantManagementAssessment", "", [pid], None, "200", "OK", sc + "Assessment")}
    paths[base + "/assessments/{id}/review"] = {"post": op("reviewTransplantManagementAssessment", "recorded -> reviewed, once; a flagged assessment needs a note.", [pid, ifm], sc + "ReviewRequest", "200", "Reviewed", sc + "Assessment")}


def typed_std_home_health_palliative(paths, schemas):
    """Module 39 Home health and palliative care: standards-based typed assessments (D5390). Flag api.home_health_palliative (default OFF => 404). Roles are placeholders: write clinician/triage_nurse, read admin/clinician/triage_nurse, review clinician."""
    s_ = lambda t, **kw: {"type": t, **kw}
    nul = lambda t, **kw: {"type": [t, "null"], **kw}
    arr = lambda items: {"type": "array", "items": items}
    pr = {"$ref": "#/components/responses/Problem"}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("integer", format="int64"), "description": "Current version (optimistic concurrency; 412 on mismatch)"}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    dt = lambda: s_("string", format="date-time")
    sc = "HomeHealthPalliative"
    anyv = {"oneOf": [s_("number"), s_("boolean"), s_("string")]}
    schemas[sc + "AssessmentRequest"] = {"type": "object", "required": ["facilityId", "instrument", "inputs"], "properties": {"facilityId": s_("string"), "patientId": nul("string"), "instrument": s_("string"),
        "inputs": {"type": "object", "additionalProperties": anyv, "description": "Typed inputs of the chosen instrument (see GET standards); unknown or out-of-range inputs are refused"}}}
    schemas[sc + "Assessment"] = {"type": "object", "required": ["id", "facilityId", "instrument", "inputs", "band", "flags", "details", "ruleEdition", "status", "recordedBy", "recordedAt", "updatedAt", "version"], "properties": {
        "id": s_("string"), "facilityId": s_("string"), "patientId": nul("string"), "instrument": s_("string"), "inputs": {"type": "object", "additionalProperties": anyv}, "score": nul("number"), "band": s_("string"),
        "flags": arr(s_("string")), "details": {"type": "object", "additionalProperties": True}, "ruleEdition": s_("string"), "status": s_("string", enum=["recorded", "reviewed"]), "recordedBy": s_("string"),
        "recordedAt": dt(), "reviewedBy": nul("string"), "reviewedAt": nul("string", format="date-time"), "reviewNote": nul("string"), "updatedAt": dt(), "version": s_("integer", format="int64")}}
    schemas[sc + "AssessmentPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/" + sc + "Assessment"}), "nextCursor": nul("string")}}
    schemas[sc + "ReviewRequest"] = {"type": "object", "properties": {"note": nul("string", maxLength=2000, description="Required when the assessment has flags")}}
    schemas[sc + "Rule"] = {"type": "object", "required": ["code", "title", "standard", "edition", "citation", "inputs"], "properties": {"code": s_("string"), "title": s_("string"), "standard": s_("string"),
        "edition": s_("string"), "citation": s_("string"), "inputs": arr(s_("string"))}}
    schemas[sc + "Standards"] = {"type": "object", "required": ["banner", "items"], "properties": {"banner": s_("string", description="verification required banner"), "items": arr({"$ref": "#/components/schemas/" + sc + "Rule"})}}
    c = {"tags": ["home_health_palliative"], "x-opes-product": "clinical-records"}
    fl = "Flag api.home_health_palliative (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). "
    def op(oid, desc, params, body, okc, okd, okschema):
        d = {**c, "operationId": oid, "description": fl + desc, "parameters": params, "responses": {**jok(okc, okd, ref(okschema)), "400": pr, "403": pr, "404": pr, "409": pr, "412": pr, "default": pr}}
        if body: d["requestBody"] = jbody(body)
        return d
    base = "/api/v1/standards-pack/home-health-palliative"
    paths[base + "/standards"] = {"get": op("listHomeHealthPalliativeStandards", "The published rules applied, with standard, edition and citation.", [], None, "200", "OK", sc + "Standards")}
    paths[base + "/assessments"] = {"post": op("recordHomeHealthPalliativeAssessment", "Score and band are computed server side from the instrument; never client values.", [idp], sc + "AssessmentRequest", "201", "Created", sc + "Assessment"),
        "get": op("listHomeHealthPalliativeAssessments", "Newest first; facility-scoped.", [{"name": "instrument", "in": "query", "schema": s_("string")}, {"name": "status", "in": "query", "schema": s_("string", enum=["recorded", "reviewed"])}, {"name": "patientId", "in": "query", "schema": s_("string")}] + cl, None, "200", "Page", sc + "AssessmentPage")}
    paths[base + "/assessments/{id}"] = {"get": op("getHomeHealthPalliativeAssessment", "", [pid], None, "200", "OK", sc + "Assessment")}
    paths[base + "/assessments/{id}/review"] = {"post": op("reviewHomeHealthPalliativeAssessment", "recorded -> reviewed, once; a flagged assessment needs a note.", [pid, ifm], sc + "ReviewRequest", "200", "Reviewed", sc + "Assessment")}


def typed_std_occupational_health(paths, schemas):
    """Module 40 Occupational health: standards-based typed assessments (D5400). Flag api.occupational_health (default OFF => 404). Roles are placeholders: write clinician, read admin/clinician, review clinician."""
    s_ = lambda t, **kw: {"type": t, **kw}
    nul = lambda t, **kw: {"type": [t, "null"], **kw}
    arr = lambda items: {"type": "array", "items": items}
    pr = {"$ref": "#/components/responses/Problem"}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("integer", format="int64"), "description": "Current version (optimistic concurrency; 412 on mismatch)"}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    dt = lambda: s_("string", format="date-time")
    sc = "OccupationalHealth"
    anyv = {"oneOf": [s_("number"), s_("boolean"), s_("string")]}
    schemas[sc + "AssessmentRequest"] = {"type": "object", "required": ["facilityId", "instrument", "inputs"], "properties": {"facilityId": s_("string"), "patientId": nul("string"), "instrument": s_("string"),
        "inputs": {"type": "object", "additionalProperties": anyv, "description": "Typed inputs of the chosen instrument (see GET standards); unknown or out-of-range inputs are refused"}}}
    schemas[sc + "Assessment"] = {"type": "object", "required": ["id", "facilityId", "instrument", "inputs", "band", "flags", "details", "ruleEdition", "status", "recordedBy", "recordedAt", "updatedAt", "version"], "properties": {
        "id": s_("string"), "facilityId": s_("string"), "patientId": nul("string"), "instrument": s_("string"), "inputs": {"type": "object", "additionalProperties": anyv}, "score": nul("number"), "band": s_("string"),
        "flags": arr(s_("string")), "details": {"type": "object", "additionalProperties": True}, "ruleEdition": s_("string"), "status": s_("string", enum=["recorded", "reviewed"]), "recordedBy": s_("string"),
        "recordedAt": dt(), "reviewedBy": nul("string"), "reviewedAt": nul("string", format="date-time"), "reviewNote": nul("string"), "updatedAt": dt(), "version": s_("integer", format="int64")}}
    schemas[sc + "AssessmentPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/" + sc + "Assessment"}), "nextCursor": nul("string")}}
    schemas[sc + "ReviewRequest"] = {"type": "object", "properties": {"note": nul("string", maxLength=2000, description="Required when the assessment has flags")}}
    schemas[sc + "Rule"] = {"type": "object", "required": ["code", "title", "standard", "edition", "citation", "inputs"], "properties": {"code": s_("string"), "title": s_("string"), "standard": s_("string"),
        "edition": s_("string"), "citation": s_("string"), "inputs": arr(s_("string"))}}
    schemas[sc + "Standards"] = {"type": "object", "required": ["banner", "items"], "properties": {"banner": s_("string", description="verification required banner"), "items": arr({"$ref": "#/components/schemas/" + sc + "Rule"})}}
    c = {"tags": ["occupational_health"], "x-opes-product": "clinical-records"}
    fl = "Flag api.occupational_health (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). "
    def op(oid, desc, params, body, okc, okd, okschema):
        d = {**c, "operationId": oid, "description": fl + desc, "parameters": params, "responses": {**jok(okc, okd, ref(okschema)), "400": pr, "403": pr, "404": pr, "409": pr, "412": pr, "default": pr}}
        if body: d["requestBody"] = jbody(body)
        return d
    base = "/api/v1/standards-pack/occupational-health"
    paths[base + "/standards"] = {"get": op("listOccupationalHealthStandards", "The published rules applied, with standard, edition and citation.", [], None, "200", "OK", sc + "Standards")}
    paths[base + "/assessments"] = {"post": op("recordOccupationalHealthAssessment", "Score and band are computed server side from the instrument; never client values.", [idp], sc + "AssessmentRequest", "201", "Created", sc + "Assessment"),
        "get": op("listOccupationalHealthAssessments", "Newest first; facility-scoped.", [{"name": "instrument", "in": "query", "schema": s_("string")}, {"name": "status", "in": "query", "schema": s_("string", enum=["recorded", "reviewed"])}, {"name": "patientId", "in": "query", "schema": s_("string")}] + cl, None, "200", "Page", sc + "AssessmentPage")}
    paths[base + "/assessments/{id}"] = {"get": op("getOccupationalHealthAssessment", "", [pid], None, "200", "OK", sc + "Assessment")}
    paths[base + "/assessments/{id}/review"] = {"post": op("reviewOccupationalHealthAssessment", "recorded -> reviewed, once; a flagged assessment needs a note.", [pid, ifm], sc + "ReviewRequest", "200", "Reviewed", sc + "Assessment")}


def typed_std_forensic_medico_legal(paths, schemas):
    """Module 41 Forensic and medico-legal medicine: standards-based typed assessments (D5410). Flag api.forensic_medico_legal (default OFF => 404). Roles are placeholders: write clinician, read admin/clinician, review clinician."""
    s_ = lambda t, **kw: {"type": t, **kw}
    nul = lambda t, **kw: {"type": [t, "null"], **kw}
    arr = lambda items: {"type": "array", "items": items}
    pr = {"$ref": "#/components/responses/Problem"}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("integer", format="int64"), "description": "Current version (optimistic concurrency; 412 on mismatch)"}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    dt = lambda: s_("string", format="date-time")
    sc = "ForensicMedicoLegal"
    anyv = {"oneOf": [s_("number"), s_("boolean"), s_("string")]}
    schemas[sc + "AssessmentRequest"] = {"type": "object", "required": ["facilityId", "instrument", "inputs"], "properties": {"facilityId": s_("string"), "patientId": nul("string"), "instrument": s_("string"),
        "inputs": {"type": "object", "additionalProperties": anyv, "description": "Typed inputs of the chosen instrument (see GET standards); unknown or out-of-range inputs are refused"}}}
    schemas[sc + "Assessment"] = {"type": "object", "required": ["id", "facilityId", "instrument", "inputs", "band", "flags", "details", "ruleEdition", "status", "recordedBy", "recordedAt", "updatedAt", "version"], "properties": {
        "id": s_("string"), "facilityId": s_("string"), "patientId": nul("string"), "instrument": s_("string"), "inputs": {"type": "object", "additionalProperties": anyv}, "score": nul("number"), "band": s_("string"),
        "flags": arr(s_("string")), "details": {"type": "object", "additionalProperties": True}, "ruleEdition": s_("string"), "status": s_("string", enum=["recorded", "reviewed"]), "recordedBy": s_("string"),
        "recordedAt": dt(), "reviewedBy": nul("string"), "reviewedAt": nul("string", format="date-time"), "reviewNote": nul("string"), "updatedAt": dt(), "version": s_("integer", format="int64")}}
    schemas[sc + "AssessmentPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/" + sc + "Assessment"}), "nextCursor": nul("string")}}
    schemas[sc + "ReviewRequest"] = {"type": "object", "properties": {"note": nul("string", maxLength=2000, description="Required when the assessment has flags")}}
    schemas[sc + "Rule"] = {"type": "object", "required": ["code", "title", "standard", "edition", "citation", "inputs"], "properties": {"code": s_("string"), "title": s_("string"), "standard": s_("string"),
        "edition": s_("string"), "citation": s_("string"), "inputs": arr(s_("string"))}}
    schemas[sc + "Standards"] = {"type": "object", "required": ["banner", "items"], "properties": {"banner": s_("string", description="verification required banner"), "items": arr({"$ref": "#/components/schemas/" + sc + "Rule"})}}
    c = {"tags": ["forensic_medico_legal"], "x-opes-product": "clinical-records"}
    fl = "Flag api.forensic_medico_legal (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). "
    def op(oid, desc, params, body, okc, okd, okschema):
        d = {**c, "operationId": oid, "description": fl + desc, "parameters": params, "responses": {**jok(okc, okd, ref(okschema)), "400": pr, "403": pr, "404": pr, "409": pr, "412": pr, "default": pr}}
        if body: d["requestBody"] = jbody(body)
        return d
    base = "/api/v1/standards-pack/forensic-medico-legal"
    paths[base + "/standards"] = {"get": op("listForensicMedicoLegalStandards", "The published rules applied, with standard, edition and citation.", [], None, "200", "OK", sc + "Standards")}
    paths[base + "/assessments"] = {"post": op("recordForensicMedicoLegalAssessment", "Score and band are computed server side from the instrument; never client values.", [idp], sc + "AssessmentRequest", "201", "Created", sc + "Assessment"),
        "get": op("listForensicMedicoLegalAssessments", "Newest first; facility-scoped.", [{"name": "instrument", "in": "query", "schema": s_("string")}, {"name": "status", "in": "query", "schema": s_("string", enum=["recorded", "reviewed"])}, {"name": "patientId", "in": "query", "schema": s_("string")}] + cl, None, "200", "Page", sc + "AssessmentPage")}
    paths[base + "/assessments/{id}"] = {"get": op("getForensicMedicoLegalAssessment", "", [pid], None, "200", "OK", sc + "Assessment")}
    paths[base + "/assessments/{id}/review"] = {"post": op("reviewForensicMedicoLegalAssessment", "recorded -> reviewed, once; a flagged assessment needs a note.", [pid, ifm], sc + "ReviewRequest", "200", "Reviewed", sc + "Assessment")}


def typed_std_chw_mobile(paths, schemas):
    """Module 44 Community health worker mobile: standards-based typed assessments (D5440). Flag api.chw_mobile (default OFF => 404). Roles are placeholders: write clinician/triage_nurse, read admin/clinician/triage_nurse, review clinician."""
    s_ = lambda t, **kw: {"type": t, **kw}
    nul = lambda t, **kw: {"type": [t, "null"], **kw}
    arr = lambda items: {"type": "array", "items": items}
    pr = {"$ref": "#/components/responses/Problem"}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("integer", format="int64"), "description": "Current version (optimistic concurrency; 412 on mismatch)"}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    dt = lambda: s_("string", format="date-time")
    sc = "ChwMobile"
    anyv = {"oneOf": [s_("number"), s_("boolean"), s_("string")]}
    schemas[sc + "AssessmentRequest"] = {"type": "object", "required": ["facilityId", "instrument", "inputs"], "properties": {"facilityId": s_("string"), "patientId": nul("string"), "instrument": s_("string"),
        "inputs": {"type": "object", "additionalProperties": anyv, "description": "Typed inputs of the chosen instrument (see GET standards); unknown or out-of-range inputs are refused"}}}
    schemas[sc + "Assessment"] = {"type": "object", "required": ["id", "facilityId", "instrument", "inputs", "band", "flags", "details", "ruleEdition", "status", "recordedBy", "recordedAt", "updatedAt", "version"], "properties": {
        "id": s_("string"), "facilityId": s_("string"), "patientId": nul("string"), "instrument": s_("string"), "inputs": {"type": "object", "additionalProperties": anyv}, "score": nul("number"), "band": s_("string"),
        "flags": arr(s_("string")), "details": {"type": "object", "additionalProperties": True}, "ruleEdition": s_("string"), "status": s_("string", enum=["recorded", "reviewed"]), "recordedBy": s_("string"),
        "recordedAt": dt(), "reviewedBy": nul("string"), "reviewedAt": nul("string", format="date-time"), "reviewNote": nul("string"), "updatedAt": dt(), "version": s_("integer", format="int64")}}
    schemas[sc + "AssessmentPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/" + sc + "Assessment"}), "nextCursor": nul("string")}}
    schemas[sc + "ReviewRequest"] = {"type": "object", "properties": {"note": nul("string", maxLength=2000, description="Required when the assessment has flags")}}
    schemas[sc + "Rule"] = {"type": "object", "required": ["code", "title", "standard", "edition", "citation", "inputs"], "properties": {"code": s_("string"), "title": s_("string"), "standard": s_("string"),
        "edition": s_("string"), "citation": s_("string"), "inputs": arr(s_("string"))}}
    schemas[sc + "Standards"] = {"type": "object", "required": ["banner", "items"], "properties": {"banner": s_("string", description="verification required banner"), "items": arr({"$ref": "#/components/schemas/" + sc + "Rule"})}}
    c = {"tags": ["chw_mobile"], "x-opes-product": "public-health-surveillance"}
    fl = "Flag api.chw_mobile (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). "
    def op(oid, desc, params, body, okc, okd, okschema):
        d = {**c, "operationId": oid, "description": fl + desc, "parameters": params, "responses": {**jok(okc, okd, ref(okschema)), "400": pr, "403": pr, "404": pr, "409": pr, "412": pr, "default": pr}}
        if body: d["requestBody"] = jbody(body)
        return d
    base = "/api/v1/standards-pack/chw-mobile"
    paths[base + "/standards"] = {"get": op("listChwMobileStandards", "The published rules applied, with standard, edition and citation.", [], None, "200", "OK", sc + "Standards")}
    paths[base + "/assessments"] = {"post": op("recordChwMobileAssessment", "Score and band are computed server side from the instrument; never client values.", [idp], sc + "AssessmentRequest", "201", "Created", sc + "Assessment"),
        "get": op("listChwMobileAssessments", "Newest first; facility-scoped.", [{"name": "instrument", "in": "query", "schema": s_("string")}, {"name": "status", "in": "query", "schema": s_("string", enum=["recorded", "reviewed"])}, {"name": "patientId", "in": "query", "schema": s_("string")}] + cl, None, "200", "Page", sc + "AssessmentPage")}
    paths[base + "/assessments/{id}"] = {"get": op("getChwMobileAssessment", "", [pid], None, "200", "OK", sc + "Assessment")}
    paths[base + "/assessments/{id}/review"] = {"post": op("reviewChwMobileAssessment", "recorded -> reviewed, once; a flagged assessment needs a note.", [pid, ifm], sc + "ReviewRequest", "200", "Reviewed", sc + "Assessment")}


def typed_std_contact_centre(paths, schemas):
    """Module 49 Contact centre and tele-triage: standards-based typed assessments (D5490). Flag api.contact_centre (default OFF => 404). Roles are placeholders: write clinician/triage_nurse, read admin/clinician/triage_nurse, review clinician/triage_nurse."""
    s_ = lambda t, **kw: {"type": t, **kw}
    nul = lambda t, **kw: {"type": [t, "null"], **kw}
    arr = lambda items: {"type": "array", "items": items}
    pr = {"$ref": "#/components/responses/Problem"}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("integer", format="int64"), "description": "Current version (optimistic concurrency; 412 on mismatch)"}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    dt = lambda: s_("string", format="date-time")
    sc = "ContactCentre"
    anyv = {"oneOf": [s_("number"), s_("boolean"), s_("string")]}
    schemas[sc + "AssessmentRequest"] = {"type": "object", "required": ["facilityId", "instrument", "inputs"], "properties": {"facilityId": s_("string"), "patientId": nul("string"), "instrument": s_("string"),
        "inputs": {"type": "object", "additionalProperties": anyv, "description": "Typed inputs of the chosen instrument (see GET standards); unknown or out-of-range inputs are refused"}}}
    schemas[sc + "Assessment"] = {"type": "object", "required": ["id", "facilityId", "instrument", "inputs", "band", "flags", "details", "ruleEdition", "status", "recordedBy", "recordedAt", "updatedAt", "version"], "properties": {
        "id": s_("string"), "facilityId": s_("string"), "patientId": nul("string"), "instrument": s_("string"), "inputs": {"type": "object", "additionalProperties": anyv}, "score": nul("number"), "band": s_("string"),
        "flags": arr(s_("string")), "details": {"type": "object", "additionalProperties": True}, "ruleEdition": s_("string"), "status": s_("string", enum=["recorded", "reviewed"]), "recordedBy": s_("string"),
        "recordedAt": dt(), "reviewedBy": nul("string"), "reviewedAt": nul("string", format="date-time"), "reviewNote": nul("string"), "updatedAt": dt(), "version": s_("integer", format="int64")}}
    schemas[sc + "AssessmentPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/" + sc + "Assessment"}), "nextCursor": nul("string")}}
    schemas[sc + "ReviewRequest"] = {"type": "object", "properties": {"note": nul("string", maxLength=2000, description="Required when the assessment has flags")}}
    schemas[sc + "Rule"] = {"type": "object", "required": ["code", "title", "standard", "edition", "citation", "inputs"], "properties": {"code": s_("string"), "title": s_("string"), "standard": s_("string"),
        "edition": s_("string"), "citation": s_("string"), "inputs": arr(s_("string"))}}
    schemas[sc + "Standards"] = {"type": "object", "required": ["banner", "items"], "properties": {"banner": s_("string", description="verification required banner"), "items": arr({"$ref": "#/components/schemas/" + sc + "Rule"})}}
    c = {"tags": ["contact_centre"], "x-opes-product": "clinical-records"}
    fl = "Flag api.contact_centre (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). "
    def op(oid, desc, params, body, okc, okd, okschema):
        d = {**c, "operationId": oid, "description": fl + desc, "parameters": params, "responses": {**jok(okc, okd, ref(okschema)), "400": pr, "403": pr, "404": pr, "409": pr, "412": pr, "default": pr}}
        if body: d["requestBody"] = jbody(body)
        return d
    base = "/api/v1/standards-pack/contact-centre"
    paths[base + "/standards"] = {"get": op("listContactCentreStandards", "The published rules applied, with standard, edition and citation.", [], None, "200", "OK", sc + "Standards")}
    paths[base + "/assessments"] = {"post": op("recordContactCentreAssessment", "Score and band are computed server side from the instrument; never client values.", [idp], sc + "AssessmentRequest", "201", "Created", sc + "Assessment"),
        "get": op("listContactCentreAssessments", "Newest first; facility-scoped.", [{"name": "instrument", "in": "query", "schema": s_("string")}, {"name": "status", "in": "query", "schema": s_("string", enum=["recorded", "reviewed"])}, {"name": "patientId", "in": "query", "schema": s_("string")}] + cl, None, "200", "Page", sc + "AssessmentPage")}
    paths[base + "/assessments/{id}"] = {"get": op("getContactCentreAssessment", "", [pid], None, "200", "OK", sc + "Assessment")}
    paths[base + "/assessments/{id}/review"] = {"post": op("reviewContactCentreAssessment", "recorded -> reviewed, once; a flagged assessment needs a note.", [pid, ifm], sc + "ReviewRequest", "200", "Reviewed", sc + "Assessment")}


def typed_std_clinical_coding_cdi(paths, schemas):
    """Module 54 Clinical coding and CDI: standards-based typed assessments (D5540). Flag api.clinical_coding_cdi (default OFF => 404). Roles are placeholders: write admin/clinician, read admin/clinician, review admin/clinician."""
    s_ = lambda t, **kw: {"type": t, **kw}
    nul = lambda t, **kw: {"type": [t, "null"], **kw}
    arr = lambda items: {"type": "array", "items": items}
    pr = {"$ref": "#/components/responses/Problem"}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("integer", format="int64"), "description": "Current version (optimistic concurrency; 412 on mismatch)"}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    dt = lambda: s_("string", format="date-time")
    sc = "ClinicalCodingCdi"
    anyv = {"oneOf": [s_("number"), s_("boolean"), s_("string")]}
    schemas[sc + "AssessmentRequest"] = {"type": "object", "required": ["facilityId", "instrument", "inputs"], "properties": {"facilityId": s_("string"), "patientId": nul("string"), "instrument": s_("string"),
        "inputs": {"type": "object", "additionalProperties": anyv, "description": "Typed inputs of the chosen instrument (see GET standards); unknown or out-of-range inputs are refused"}}}
    schemas[sc + "Assessment"] = {"type": "object", "required": ["id", "facilityId", "instrument", "inputs", "band", "flags", "details", "ruleEdition", "status", "recordedBy", "recordedAt", "updatedAt", "version"], "properties": {
        "id": s_("string"), "facilityId": s_("string"), "patientId": nul("string"), "instrument": s_("string"), "inputs": {"type": "object", "additionalProperties": anyv}, "score": nul("number"), "band": s_("string"),
        "flags": arr(s_("string")), "details": {"type": "object", "additionalProperties": True}, "ruleEdition": s_("string"), "status": s_("string", enum=["recorded", "reviewed"]), "recordedBy": s_("string"),
        "recordedAt": dt(), "reviewedBy": nul("string"), "reviewedAt": nul("string", format="date-time"), "reviewNote": nul("string"), "updatedAt": dt(), "version": s_("integer", format="int64")}}
    schemas[sc + "AssessmentPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/" + sc + "Assessment"}), "nextCursor": nul("string")}}
    schemas[sc + "ReviewRequest"] = {"type": "object", "properties": {"note": nul("string", maxLength=2000, description="Required when the assessment has flags")}}
    schemas[sc + "Rule"] = {"type": "object", "required": ["code", "title", "standard", "edition", "citation", "inputs"], "properties": {"code": s_("string"), "title": s_("string"), "standard": s_("string"),
        "edition": s_("string"), "citation": s_("string"), "inputs": arr(s_("string"))}}
    schemas[sc + "Standards"] = {"type": "object", "required": ["banner", "items"], "properties": {"banner": s_("string", description="verification required banner"), "items": arr({"$ref": "#/components/schemas/" + sc + "Rule"})}}
    c = {"tags": ["clinical_coding_cdi"], "x-opes-product": "platform-governance"}
    fl = "Flag api.clinical_coding_cdi (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). "
    def op(oid, desc, params, body, okc, okd, okschema):
        d = {**c, "operationId": oid, "description": fl + desc, "parameters": params, "responses": {**jok(okc, okd, ref(okschema)), "400": pr, "403": pr, "404": pr, "409": pr, "412": pr, "default": pr}}
        if body: d["requestBody"] = jbody(body)
        return d
    base = "/api/v1/standards-pack/clinical-coding-cdi"
    paths[base + "/standards"] = {"get": op("listClinicalCodingCdiStandards", "The published rules applied, with standard, edition and citation.", [], None, "200", "OK", sc + "Standards")}
    paths[base + "/assessments"] = {"post": op("recordClinicalCodingCdiAssessment", "Score and band are computed server side from the instrument; never client values.", [idp], sc + "AssessmentRequest", "201", "Created", sc + "Assessment"),
        "get": op("listClinicalCodingCdiAssessments", "Newest first; facility-scoped.", [{"name": "instrument", "in": "query", "schema": s_("string")}, {"name": "status", "in": "query", "schema": s_("string", enum=["recorded", "reviewed"])}, {"name": "patientId", "in": "query", "schema": s_("string")}] + cl, None, "200", "Page", sc + "AssessmentPage")}
    paths[base + "/assessments/{id}"] = {"get": op("getClinicalCodingCdiAssessment", "", [pid], None, "200", "OK", sc + "Assessment")}
    paths[base + "/assessments/{id}/review"] = {"post": op("reviewClinicalCodingCdiAssessment", "recorded -> reviewed, once; a flagged assessment needs a note.", [pid, ifm], sc + "ReviewRequest", "200", "Reviewed", sc + "Assessment")}


def typed_std_budgeting_treasury_assets(paths, schemas):
    """Module 56 Budgeting, treasury and fixed assets: standards-based typed assessments (D5560). Flag api.budgeting_treasury_assets (default OFF => 404). Roles are placeholders: write admin, read admin, review admin."""
    s_ = lambda t, **kw: {"type": t, **kw}
    nul = lambda t, **kw: {"type": [t, "null"], **kw}
    arr = lambda items: {"type": "array", "items": items}
    pr = {"$ref": "#/components/responses/Problem"}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("integer", format="int64"), "description": "Current version (optimistic concurrency; 412 on mismatch)"}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    dt = lambda: s_("string", format="date-time")
    sc = "BudgetingTreasuryAssets"
    anyv = {"oneOf": [s_("number"), s_("boolean"), s_("string")]}
    schemas[sc + "AssessmentRequest"] = {"type": "object", "required": ["facilityId", "instrument", "inputs"], "properties": {"facilityId": s_("string"), "patientId": nul("string"), "instrument": s_("string"),
        "inputs": {"type": "object", "additionalProperties": anyv, "description": "Typed inputs of the chosen instrument (see GET standards); unknown or out-of-range inputs are refused"}}}
    schemas[sc + "Assessment"] = {"type": "object", "required": ["id", "facilityId", "instrument", "inputs", "band", "flags", "details", "ruleEdition", "status", "recordedBy", "recordedAt", "updatedAt", "version"], "properties": {
        "id": s_("string"), "facilityId": s_("string"), "patientId": nul("string"), "instrument": s_("string"), "inputs": {"type": "object", "additionalProperties": anyv}, "score": nul("number"), "band": s_("string"),
        "flags": arr(s_("string")), "details": {"type": "object", "additionalProperties": True}, "ruleEdition": s_("string"), "status": s_("string", enum=["recorded", "reviewed"]), "recordedBy": s_("string"),
        "recordedAt": dt(), "reviewedBy": nul("string"), "reviewedAt": nul("string", format="date-time"), "reviewNote": nul("string"), "updatedAt": dt(), "version": s_("integer", format="int64")}}
    schemas[sc + "AssessmentPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/" + sc + "Assessment"}), "nextCursor": nul("string")}}
    schemas[sc + "ReviewRequest"] = {"type": "object", "properties": {"note": nul("string", maxLength=2000, description="Required when the assessment has flags")}}
    schemas[sc + "Rule"] = {"type": "object", "required": ["code", "title", "standard", "edition", "citation", "inputs"], "properties": {"code": s_("string"), "title": s_("string"), "standard": s_("string"),
        "edition": s_("string"), "citation": s_("string"), "inputs": arr(s_("string"))}}
    schemas[sc + "Standards"] = {"type": "object", "required": ["banner", "items"], "properties": {"banner": s_("string", description="verification required banner"), "items": arr({"$ref": "#/components/schemas/" + sc + "Rule"})}}
    c = {"tags": ["budgeting_treasury_assets"], "x-opes-product": "platform-governance"}
    fl = "Flag api.budgeting_treasury_assets (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). "
    def op(oid, desc, params, body, okc, okd, okschema):
        d = {**c, "operationId": oid, "description": fl + desc, "parameters": params, "responses": {**jok(okc, okd, ref(okschema)), "400": pr, "403": pr, "404": pr, "409": pr, "412": pr, "default": pr}}
        if body: d["requestBody"] = jbody(body)
        return d
    base = "/api/v1/standards-pack/budgeting-treasury-assets"
    paths[base + "/standards"] = {"get": op("listBudgetingTreasuryAssetsStandards", "The published rules applied, with standard, edition and citation.", [], None, "200", "OK", sc + "Standards")}
    paths[base + "/assessments"] = {"post": op("recordBudgetingTreasuryAssetsAssessment", "Score and band are computed server side from the instrument; never client values.", [idp], sc + "AssessmentRequest", "201", "Created", sc + "Assessment"),
        "get": op("listBudgetingTreasuryAssetsAssessments", "Newest first; facility-scoped.", [{"name": "instrument", "in": "query", "schema": s_("string")}, {"name": "status", "in": "query", "schema": s_("string", enum=["recorded", "reviewed"])}, {"name": "patientId", "in": "query", "schema": s_("string")}] + cl, None, "200", "Page", sc + "AssessmentPage")}
    paths[base + "/assessments/{id}"] = {"get": op("getBudgetingTreasuryAssetsAssessment", "", [pid], None, "200", "OK", sc + "Assessment")}
    paths[base + "/assessments/{id}/review"] = {"post": op("reviewBudgetingTreasuryAssetsAssessment", "recorded -> reviewed, once; a flagged assessment needs a note.", [pid, ifm], sc + "ReviewRequest", "200", "Reviewed", sc + "Assessment")}


def typed_std_charity_donor_grants(paths, schemas):
    """Module 57 Charity, donor and grant management: standards-based typed assessments (D5570). Flag api.charity_donor_grants (default OFF => 404). Roles are placeholders: write admin, read admin, review admin."""
    s_ = lambda t, **kw: {"type": t, **kw}
    nul = lambda t, **kw: {"type": [t, "null"], **kw}
    arr = lambda items: {"type": "array", "items": items}
    pr = {"$ref": "#/components/responses/Problem"}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("integer", format="int64"), "description": "Current version (optimistic concurrency; 412 on mismatch)"}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    dt = lambda: s_("string", format="date-time")
    sc = "CharityDonorGrants"
    anyv = {"oneOf": [s_("number"), s_("boolean"), s_("string")]}
    schemas[sc + "AssessmentRequest"] = {"type": "object", "required": ["facilityId", "instrument", "inputs"], "properties": {"facilityId": s_("string"), "patientId": nul("string"), "instrument": s_("string"),
        "inputs": {"type": "object", "additionalProperties": anyv, "description": "Typed inputs of the chosen instrument (see GET standards); unknown or out-of-range inputs are refused"}}}
    schemas[sc + "Assessment"] = {"type": "object", "required": ["id", "facilityId", "instrument", "inputs", "band", "flags", "details", "ruleEdition", "status", "recordedBy", "recordedAt", "updatedAt", "version"], "properties": {
        "id": s_("string"), "facilityId": s_("string"), "patientId": nul("string"), "instrument": s_("string"), "inputs": {"type": "object", "additionalProperties": anyv}, "score": nul("number"), "band": s_("string"),
        "flags": arr(s_("string")), "details": {"type": "object", "additionalProperties": True}, "ruleEdition": s_("string"), "status": s_("string", enum=["recorded", "reviewed"]), "recordedBy": s_("string"),
        "recordedAt": dt(), "reviewedBy": nul("string"), "reviewedAt": nul("string", format="date-time"), "reviewNote": nul("string"), "updatedAt": dt(), "version": s_("integer", format="int64")}}
    schemas[sc + "AssessmentPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/" + sc + "Assessment"}), "nextCursor": nul("string")}}
    schemas[sc + "ReviewRequest"] = {"type": "object", "properties": {"note": nul("string", maxLength=2000, description="Required when the assessment has flags")}}
    schemas[sc + "Rule"] = {"type": "object", "required": ["code", "title", "standard", "edition", "citation", "inputs"], "properties": {"code": s_("string"), "title": s_("string"), "standard": s_("string"),
        "edition": s_("string"), "citation": s_("string"), "inputs": arr(s_("string"))}}
    schemas[sc + "Standards"] = {"type": "object", "required": ["banner", "items"], "properties": {"banner": s_("string", description="verification required banner"), "items": arr({"$ref": "#/components/schemas/" + sc + "Rule"})}}
    c = {"tags": ["charity_donor_grants"], "x-opes-product": "platform-governance"}
    fl = "Flag api.charity_donor_grants (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). "
    def op(oid, desc, params, body, okc, okd, okschema):
        d = {**c, "operationId": oid, "description": fl + desc, "parameters": params, "responses": {**jok(okc, okd, ref(okschema)), "400": pr, "403": pr, "404": pr, "409": pr, "412": pr, "default": pr}}
        if body: d["requestBody"] = jbody(body)
        return d
    base = "/api/v1/standards-pack/charity-donor-grants"
    paths[base + "/standards"] = {"get": op("listCharityDonorGrantsStandards", "The published rules applied, with standard, edition and citation.", [], None, "200", "OK", sc + "Standards")}
    paths[base + "/assessments"] = {"post": op("recordCharityDonorGrantsAssessment", "Score and band are computed server side from the instrument; never client values.", [idp], sc + "AssessmentRequest", "201", "Created", sc + "Assessment"),
        "get": op("listCharityDonorGrantsAssessments", "Newest first; facility-scoped.", [{"name": "instrument", "in": "query", "schema": s_("string")}, {"name": "status", "in": "query", "schema": s_("string", enum=["recorded", "reviewed"])}, {"name": "patientId", "in": "query", "schema": s_("string")}] + cl, None, "200", "Page", sc + "AssessmentPage")}
    paths[base + "/assessments/{id}"] = {"get": op("getCharityDonorGrantsAssessment", "", [pid], None, "200", "OK", sc + "Assessment")}
    paths[base + "/assessments/{id}/review"] = {"post": op("reviewCharityDonorGrantsAssessment", "recorded -> reviewed, once; a flagged assessment needs a note.", [pid, ifm], sc + "ReviewRequest", "200", "Reviewed", sc + "Assessment")}


def typed_m24_paediatrics(paths, schemas):
    """Module 24 paediatrics: WHO LMS growth z-scores and the immunisation due/overdue logic over clinic-imported reference tables. Flag api.neonatal (the module's existing flag; default OFF => 404)."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    pr = {"$ref": "#/components/responses/Problem"}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    dt = lambda: s_("string", format="date-time")
    inds = ["weight_for_age", "length_for_age", "height_for_age", "bmi_for_age", "head_circumference_for_age"]
    sexes = ["female", "male"]
    schemas["PaediatricGrowthRow"] = {"type": "object", "required": ["age", "l", "m", "s"], "properties": {"age": s_("number", minimum=0, description="Age in the table's unit (days or months)"), "l": s_("number"), "m": s_("number", exclusiveMinimum=0), "s": s_("number", exclusiveMinimum=0)}}
    schemas["PaediatricGrowthImportRequest"] = {"type": "object", "required": ["indicator", "sex", "ageUnit", "source", "version", "rows"], "properties": {"indicator": s_("string", enum=inds), "sex": s_("string", enum=sexes),
        "ageUnit": s_("string", enum=["days", "months"]), "tailAdjustment": s_("boolean", description="Apply the published restricted adjustment beyond +/-3 SD (set from the imported table's own documentation); default false"),
        "source": s_("string", maxLength=300, description="Where the table comes from (publication, edition, URL)"), "version": s_("string", maxLength=60), "rows": arr({"$ref": "#/components/schemas/PaediatricGrowthRow"})}}
    schemas["PaediatricDose"] = {"type": "object", "required": ["vaccineCode", "doseNumber", "label", "minAgeDays", "dueAgeDays"], "properties": {"vaccineCode": s_("string", maxLength=40), "doseNumber": s_("integer", minimum=1, maximum=20), "label": s_("string", maxLength=200),
        "minAgeDays": s_("integer", minimum=0), "dueAgeDays": s_("integer", minimum=0), "overdueAfterDays": nul("integer", minimum=0, description="Age in days after which the dose is overdue; null = never overdue"), "minIntervalDays": nul("integer", minimum=0, description="Minimum days after the previous dose of the same vaccine")}}
    schemas["PaediatricScheduleImportRequest"] = {"type": "object", "required": ["source", "version", "doses"], "properties": {"source": s_("string", maxLength=300), "version": s_("string", maxLength=60), "doses": arr({"$ref": "#/components/schemas/PaediatricDose"})}}
    schemas["PaediatricReferenceSet"] = {"type": "object", "required": ["id", "kind", "ageUnit", "tailAdjustment", "source", "version", "rowCount", "active", "importedBy", "importedAt"], "properties": {"id": s_("string"), "kind": s_("string", enum=["growth_lms", "epi_schedule"]),
        "indicator": nul("string", enum=inds + [None]), "sex": nul("string", enum=sexes + [None]), "ageUnit": nul("string"), "tailAdjustment": s_("boolean"), "source": s_("string"), "version": s_("string"), "rowCount": s_("integer"), "active": s_("boolean"), "importedBy": s_("string"), "importedAt": dt()}}
    schemas["PaediatricReferenceSetList"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/PaediatricReferenceSet"})}}
    schemas["PaediatricZScoreRequest"] = {"type": "object", "required": ["indicator", "sex", "dateOfBirth", "measuredOn", "value"], "properties": {"indicator": s_("string", enum=inds), "sex": s_("string", enum=sexes), "dateOfBirth": s_("string", format="date"),
        "measuredOn": s_("string", format="date"), "value": s_("number", exclusiveMinimum=0, description="kg for weight, cm for length/height/head circumference, kg/m2 for BMI (the unit of the imported table)")}}
    schemas["PaediatricZScore"] = {"type": "object", "required": ["indicator", "sex", "ageDays", "age", "ageUnit", "zScore", "interpolated", "tailAdjusted", "referenceSetId", "source", "version"], "properties": {"indicator": s_("string"), "sex": s_("string"),
        "ageDays": s_("integer", format="int64"), "age": s_("number", description="Age in the imported table's unit"), "ageUnit": s_("string"), "zScore": s_("number"), "interpolated": s_("boolean", description="L, M, S linearly interpolated between two table rows"),
        "tailAdjusted": s_("boolean"), "referenceSetId": s_("string"), "source": s_("string"), "version": s_("string")}}
    schemas["PaediatricGivenDose"] = {"type": "object", "required": ["vaccineCode", "doseNumber", "givenOn"], "properties": {"vaccineCode": s_("string"), "doseNumber": s_("integer"), "givenOn": s_("string", format="date")}}
    schemas["PaediatricAssessmentRequest"] = {"type": "object", "required": ["dateOfBirth", "asOf"], "properties": {"dateOfBirth": s_("string", format="date"), "asOf": s_("string", format="date"), "given": arr({"$ref": "#/components/schemas/PaediatricGivenDose"})}}
    schemas["PaediatricDoseStatus"] = {"type": "object", "required": ["vaccineCode", "doseNumber", "label", "status", "dueOn"], "properties": {"vaccineCode": s_("string"), "doseNumber": s_("integer"), "label": s_("string"),
        "status": s_("string", enum=["given", "upcoming", "due", "overdue"]), "dueOn": s_("string", format="date"), "overdueFrom": nul("string", format="date"), "givenOn": nul("string", format="date")}}
    schemas["PaediatricAssessment"] = {"type": "object", "required": ["scheduleId", "source", "version", "ageDays", "doses"], "properties": {"scheduleId": s_("string"), "source": s_("string"), "version": s_("string"), "ageDays": s_("integer", format="int64"), "doses": arr({"$ref": "#/components/schemas/PaediatricDoseStatus"})}}
    c = {"tags": ["neonatal"], "x-opes-product": "inpatient-ward-management"}
    fl = "Flag api.neonatal (default OFF => 404). CLINICAL-RISK: decision support only; the reference table is imported by the clinic (nothing numeric is shipped), 422 NOT_CONFIGURED until then. "
    base = "/api/v1/inpatient-acute/paediatrics"
    def op(oid, desc, params, body, okc, okd, okschema):
        d = {**c, "operationId": oid, "description": fl + desc, "parameters": params, "responses": {**jok(okc, okd, ref(okschema)), "400": pr, "403": pr, "404": pr, "409": pr, "422": pr, "default": pr}}
        if body: d["requestBody"] = jbody(body)
        return d
    paths[base + "/growth-references"] = {"post": op("importPaediatricGrowthReference", "admin. Imports one LMS table (indicator + sex) with its source and version; becomes the active set, the earlier one is kept inactive. Audited UPDATE_SYSTEM_CONFIG.", [idp], "PaediatricGrowthImportRequest", "201", "Imported", "PaediatricReferenceSet"),
        "get": op("listPaediatricGrowthReferences", "admin|clinician; newest first, at most 200, without the rows.", [], None, "200", "OK", "PaediatricReferenceSetList")}
    paths[base + "/growth-zscores"] = {"post": op("calculatePaediatricZScore", "admin|clinician|triage_nurse. LMS z-score from the active imported table; stores nothing. Age is interpolated between rows and refused outside the table.", [], "PaediatricZScoreRequest", "200", "OK", "PaediatricZScore")}
    paths[base + "/immunisation-schedules"] = {"post": op("importPaediatricImmunisationSchedule", "admin. Imports the clinic's immunisation schedule (the WHO EPI schedule as the clinic adopts it) with source and version. Audited UPDATE_SYSTEM_CONFIG.", [idp], "PaediatricScheduleImportRequest", "201", "Imported", "PaediatricReferenceSet"),
        "get": op("listPaediatricImmunisationSchedules", "admin|clinician; newest first, at most 200.", [], None, "200", "OK", "PaediatricReferenceSetList")}
    paths[base + "/immunisation-assessments"] = {"post": op("assessPaediatricImmunisation", "admin|clinician|triage_nurse. Due / overdue / upcoming / given per scheduled dose against the date of birth; stores nothing.", [], "PaediatricAssessmentRequest", "200", "OK", "PaediatricAssessment")}


def typed_m28_oncology_reference(paths, schemas):
    """Module 28 oncology reference data and records: TNM stage grouping (AJCC/UICC edition per record), CTCAE grading with imported term catalogue and grade bounds, ICD-O format check. Flag api.oncology (existing; default OFF => 404)."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
OPS_PACK_MODULES = [
    # (flag module, path segment, PascalCase, product): D5400 standards-based typed depth of modules 60-69, 72, 73, 75
    ("cssd", "cssd", "Cssd", "resource-scheduling"),
    ("housekeeping", "housekeeping", "Housekeeping", "resource-scheduling"),
    ("dietary_food_services", "dietary-food-services", "DietaryFoodServices", "resource-scheduling"),
    ("linen_laundry", "linen-laundry", "LinenLaundry", "resource-scheduling"),
    ("medical_waste", "medical-waste", "MedicalWaste", "resource-scheduling"),
    ("mortuary", "mortuary", "Mortuary", "clinical-records"),
    ("patient_transport", "patient-transport", "PatientTransport", "resource-scheduling"),
    ("ambulance_fleet", "ambulance-fleet", "AmbulanceFleet", "resource-scheduling"),
    ("visitor_security", "visitor-security", "VisitorSecurity", "resource-scheduling"),
    ("facility_preparedness", "facility-preparedness", "FacilityPreparedness", "resource-scheduling"),
    ("staff_learning", "staff-learning", "StaffLearning", "hr-payroll"),
    ("medical_education", "medical-education", "MedicalEducation", "hr-payroll"),
    ("infection_control", "infection-control", "InfectionControl", "clinical-records"),
]


def typed_operations_pack(paths, schemas):
    """Standards-based typed depth for modules 60-69, 72, 73, 75 (D5400). Existing flags api.<module> (default OFF => 404). Roles are placeholders: read admin|clinician|saas_admin, write and review admin|clinician, parameters admin."""
    s_ = lambda t, **kw: {"type": t, **kw}
    nul = lambda t, **kw: {"type": [t, "null"], **kw}
    arr = lambda items: {"type": "array", "items": items}
    pr = {"$ref": "#/components/responses/Problem"}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    dt = lambda: s_("string", format="date-time")
    pat = {"name": "patientId", "in": "query", "schema": s_("string")}
    schemas["OncologyTnmRule"] = {"type": "object", "required": ["t", "n", "m", "stageGroup"], "properties": {"t": s_("string", maxLength=12, description="T category as the imported table spells it; '*' = any"), "n": s_("string", maxLength=12), "m": s_("string", maxLength=12), "stageGroup": s_("string", maxLength=40)}}
    schemas["OncologyTnmImportRequest"] = {"type": "object", "required": ["siteCode", "stagingSystem", "edition", "source", "rules"], "properties": {"siteCode": s_("string", maxLength=40, description="The clinic's own key for the cancer site / staging chapter"),
        "stagingSystem": s_("string", enum=["AJCC", "UICC"]), "edition": s_("string", maxLength=40, description="Edition of the manual the table comes from"), "source": s_("string", maxLength=300), "rules": arr({"$ref": "#/components/schemas/OncologyTnmRule"})}}
    schemas["OncologyCtcaeTerm"] = {"type": "object", "required": ["code", "name", "grades"], "properties": {"code": s_("string", maxLength=40), "name": s_("string", maxLength=300), "soc": nul("string", maxLength=200), "grades": arr(s_("integer", minimum=1, maximum=5), ) | {"description": "Grades the imported term defines, 1-5 strictly increasing"}}}
    schemas["OncologyCtcaeImportRequest"] = {"type": "object", "required": ["edition", "source", "terms"], "properties": {"edition": s_("string", maxLength=40, description="CTCAE version, e.g. the label printed on the imported file"), "source": s_("string", maxLength=300), "terms": arr({"$ref": "#/components/schemas/OncologyCtcaeTerm"})}}
    schemas["OncologyReferenceSet"] = {"type": "object", "required": ["id", "kind", "edition", "source", "rowCount", "active", "importedBy", "importedAt"], "properties": {"id": s_("string"), "kind": s_("string", enum=["tnm_grouping", "ctcae_catalogue"]), "siteCode": nul("string"),
        "stagingSystem": nul("string", enum=["AJCC", "UICC", None]), "edition": s_("string"), "source": s_("string"), "rowCount": s_("integer"), "active": s_("boolean"), "importedBy": s_("string"), "importedAt": dt()}}
    schemas["OncologyReferenceSetList"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/OncologyReferenceSet"})}}
    schemas["OncologyCtcaeTermView"] = {"type": "object", "required": ["code", "name", "grades"], "properties": {"code": s_("string"), "name": s_("string"), "soc": nul("string"), "grades": arr(s_("integer"))}}
    schemas["OncologyCtcaeTermPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/OncologyCtcaeTermView"}), "nextCursor": nul("string")}}
    schemas["OncologyIcdoCheck"] = {"type": "object", "required": ["valid"], "properties": {"valid": s_("boolean"), "reason": nul("string")}}
    schemas["OncologyIcdoValidation"] = {"type": "object", "required": ["valid", "topography", "morphology"], "properties": {"valid": s_("boolean", description="FORMAT only: whether the code exists is not checked"), "topography": {"$ref": "#/components/schemas/OncologyIcdoCheck"}, "morphology": {"$ref": "#/components/schemas/OncologyIcdoCheck"}}}
    schemas["OncologyStagingRequest"] = {"type": "object", "required": ["facilityId", "patientId", "tnmReferenceId", "basis", "t", "n", "m", "stagedOn"], "properties": {"facilityId": s_("string"), "patientId": s_("string"), "tnmReferenceId": s_("string", description="The imported TNM grouping whose edition applies; recorded on the staging"),
        "basis": s_("string", enum=["clinical", "pathological"]), "t": s_("string"), "n": s_("string"), "m": s_("string"), "stagedOn": s_("string", format="date"), "icdoTopography": nul("string"), "icdoMorphology": nul("string"), "note": nul("string", maxLength=2000)}}
    schemas["OncologyStaging"] = {"type": "object", "required": ["id", "facilityId", "patientId", "tnmReferenceId", "stagingSystem", "edition", "siteCode", "basis", "t", "n", "m", "stageGroup", "stagedOn", "recordedBy", "createdAt"], "properties": {"id": s_("string"), "facilityId": s_("string"),
        "patientId": s_("string"), "tnmReferenceId": s_("string"), "stagingSystem": s_("string", enum=["AJCC", "UICC"]), "edition": s_("string"), "siteCode": s_("string"), "basis": s_("string", enum=["clinical", "pathological"]), "t": s_("string"), "n": s_("string"), "m": s_("string"),
        "stageGroup": s_("string", description="From the imported grouping table; never computed from built-in rules"), "icdoTopography": nul("string"), "icdoMorphology": nul("string"), "stagedOn": s_("string", format="date"), "note": nul("string"), "recordedBy": s_("string"), "createdAt": dt()}}
    schemas["OncologyStagingPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/OncologyStaging"}), "nextCursor": nul("string")}}
    schemas["OncologyAdverseEventRequest"] = {"type": "object", "required": ["facilityId", "patientId", "catalogueId", "termCode", "grade", "onsetDate"], "properties": {"facilityId": s_("string"), "patientId": s_("string"), "catalogueId": s_("string"), "termCode": s_("string"),
        "grade": s_("integer", minimum=1, maximum=5, description="Must be one of the grades the imported term defines"), "onsetDate": s_("string", format="date"), "note": nul("string", maxLength=2000)}}
    schemas["OncologyAdverseEvent"] = {"type": "object", "required": ["id", "facilityId", "patientId", "catalogueId", "edition", "termCode", "termName", "grade", "onsetDate", "recordedBy", "createdAt"], "properties": {"id": s_("string"), "facilityId": s_("string"), "patientId": s_("string"),
        "catalogueId": s_("string"), "edition": s_("string"), "termCode": s_("string"), "termName": s_("string"), "grade": s_("integer"), "onsetDate": s_("string", format="date"), "note": nul("string"), "recordedBy": s_("string"), "createdAt": dt()}}
    schemas["OncologyAdverseEventPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/OncologyAdverseEvent"}), "nextCursor": nul("string")}}
    c = {"tags": ["oncology"], "x-opes-product": "specialty-programs"}
    fl = "Module 28 oncology; flag api.oncology (default OFF => 404). CLINICAL-RISK: reference data is imported by the clinic with its edition (nothing is shipped), 422 NOT_CONFIGURED until then. "
    base = "/api/v1/specialties/oncology"
    def op(oid, desc, params, body, okc, okd, okschema):
        d = {**c, "operationId": oid, "description": fl + desc, "parameters": params, "responses": {**jok(okc, okd, ref(okschema)), "400": pr, "403": pr, "404": pr, "409": pr, "422": pr, "default": pr}}
        if body: d["requestBody"] = jbody(body)
        return d
    paths[base + "/tnm-references"] = {"post": op("importOncologyTnmReference", "admin. Imports one stage-grouping table (site + AJCC/UICC + edition); becomes the active set for that site and system. Audited UPDATE_SYSTEM_CONFIG.", [idp], "OncologyTnmImportRequest", "201", "Imported", "OncologyReferenceSet"),
        "get": op("listOncologyTnmReferences", "admin|clinician; newest first, at most 200.", [], None, "200", "OK", "OncologyReferenceSetList")}
    paths[base + "/ctcae-catalogues"] = {"post": op("importOncologyCtcaeCatalogue", "admin. Imports the CTCAE term catalogue with each term's defined grades and the CTCAE version. Audited UPDATE_SYSTEM_CONFIG.", [idp], "OncologyCtcaeImportRequest", "201", "Imported", "OncologyReferenceSet"),
        "get": op("listOncologyCtcaeCatalogues", "admin|clinician; newest first, at most 200.", [], None, "200", "OK", "OncologyReferenceSetList")}
    paths[base + "/ctcae-catalogues/{id}/terms"] = {"get": op("listOncologyCtcaeTerms", "admin|clinician; ordered by code; q matches code or name.", [pid, {"name": "q", "in": "query", "schema": s_("string", maxLength=100)}] + cl, None, "200", "Page", "OncologyCtcaeTermPage")}
    paths[base + "/icdo-validation"] = {"get": op("validateOncologyIcdo", "admin|clinician. ICD-O-3 FORMAT check of a topography (C00-C80) and/or morphology (nnnn/b[g]); does not check that the code exists.",
        [{"name": "topography", "in": "query", "schema": s_("string")}, {"name": "morphology", "in": "query", "schema": s_("string")}], None, "200", "OK", "OncologyIcdoValidation")}
    paths[base + "/staging-records"] = {"post": op("createOncologyStaging", "clinician. Stage group from the imported grouping table; the AJCC/UICC edition is recorded on the record. Immutable; emits specialties.oncology.staging_recorded (ids only); audited CREATE_ENCOUNTER.", [idp], "OncologyStagingRequest", "201", "Created", "OncologyStaging"),
        "get": op("listOncologyStagings", "admin|clinician; newest first, in the caller's facility scope.", [pat] + cl, None, "200", "Page", "OncologyStagingPage")}
    paths[base + "/staging-records/{id}"] = {"get": op("getOncologyStaging", "admin|clinician.", [pid], None, "200", "OK", "OncologyStaging")}
    paths[base + "/adverse-events"] = {"post": op("createOncologyAdverseEvent", "clinician. The grade must be one the imported CTCAE term defines. Immutable; emits specialties.oncology.adverse_event_recorded (ids and grade only); audited CREATE_ENCOUNTER.", [idp], "OncologyAdverseEventRequest", "201", "Created", "OncologyAdverseEvent"),
        "get": op("listOncologyAdverseEvents", "admin|clinician; newest first, in the caller's facility scope.", [pat] + cl, None, "200", "Page", "OncologyAdverseEventPage")}
    paths[base + "/adverse-events/{id}"] = {"get": op("getOncologyAdverseEvent", "admin|clinician.", [pid], None, "200", "OK", "OncologyAdverseEvent")}
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("integer", format="int64"), "description": "Current version (optimistic concurrency; 412 on mismatch)"}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    dt = lambda: s_("string", format="date-time")
    sc = "OpsPack"
    anyv = {"oneOf": [s_("number"), s_("boolean"), s_("string")]}
    schemas[sc + "AssessmentRequest"] = {"type": "object", "required": ["facilityId", "ruleCode", "inputs"], "properties": {"facilityId": s_("string"), "ruleCode": s_("string"), "subjectRef": nul("string", maxLength=200, description="Free reference (a case, load, vehicle or course); not validated against another module"),
        "inputs": {"type": "object", "additionalProperties": anyv, "description": "Typed inputs of the chosen rule (see GET standards); unknown or out-of-range inputs are refused"}}}
    schemas[sc + "Assessment"] = {"type": "object", "required": ["id", "facilityId", "module", "ruleCode", "inputs", "paramsUsed", "band", "flags", "details", "ruleEdition", "status", "recordedBy", "recordedAt", "updatedAt", "version"], "properties": {
        "id": s_("string"), "facilityId": s_("string"), "module": s_("string"), "ruleCode": s_("string"), "subjectRef": nul("string"), "inputs": {"type": "object", "additionalProperties": anyv},
        "paramsUsed": {"type": "object", "additionalProperties": s_("string"), "description": "The clinic parameters in force when the rule ran"}, "score": nul("number"), "band": s_("string"),
        "flags": arr(s_("string")), "details": {"type": "object", "additionalProperties": True}, "ruleEdition": s_("string"), "status": s_("string", enum=["recorded", "reviewed"]), "recordedBy": s_("string"),
        "recordedAt": dt(), "reviewedBy": nul("string"), "reviewedAt": nul("string", format="date-time"), "reviewNote": nul("string"), "updatedAt": dt(), "version": s_("integer", format="int64")}}
    schemas[sc + "AssessmentPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/" + sc + "Assessment"}), "nextCursor": nul("string")}}
    schemas[sc + "ReviewRequest"] = {"type": "object", "properties": {"note": nul("string", maxLength=2000, description="Required when the assessment has flags")}}
    schemas[sc + "ConfigRequest"] = {"type": "object", "required": ["params"], "properties": {"params": {"type": "object", "additionalProperties": s_("string", maxLength=60), "description": "Only the parameter names the rule declares; numbers as text"}}}
    schemas[sc + "RuleConfig"] = {"type": "object", "required": ["module", "ruleCode", "params", "updatedBy", "updatedAt", "version"], "properties": {"module": s_("string"), "ruleCode": s_("string"),
        "params": {"type": "object", "additionalProperties": s_("string")}, "updatedBy": s_("string"), "updatedAt": dt(), "version": s_("integer", format="int64")}}
    schemas[sc + "Rule"] = {"type": "object", "required": ["module", "code", "title", "standard", "edition", "citation", "inputs", "params"], "properties": {"module": s_("string"), "code": s_("string"), "title": s_("string"), "standard": s_("string"),
        "edition": s_("string"), "citation": s_("string"), "inputs": arr(s_("string")), "params": arr(s_("string"))}}
    schemas[sc + "Standards"] = {"type": "object", "required": ["banner", "items", "configs"], "properties": {"banner": s_("string", description="verification required banner"), "items": arr({"$ref": "#/components/schemas/" + sc + "Rule"}),
        "configs": arr({"$ref": "#/components/schemas/" + sc + "RuleConfig"})}}
    fl = "Flag api.<module> (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md); limits the standard leaves to the facility are clinic parameters, refused as not configured until set. "
    for mod, path, P, prod in OPS_PACK_MODULES:
        c = {"tags": [mod], "x-opes-product": prod}
        def op(oid, desc, params, body, okc, okd, okschema, extra=None, c=c):
            d = {**c, "operationId": oid, "description": fl + desc, "parameters": params, "responses": {**jok(okc, okd, ref(okschema)), "400": pr, "403": pr, "404": pr, "409": pr, "412": pr, "default": pr}}
            if body: d["requestBody"] = jbody(body)
            return d
        base = "/api/v1/operations-pack/" + path
        paths[base + "/standards"] = {"get": op("listOpsPack" + P + "Standards", "The published rules of this module with standard, edition, citation, typed inputs, the clinic parameters each needs and the parameters currently configured. Roles admin, clinician, saas_admin.", [], None, "200", "OK", sc + "Standards")}
        paths[base + "/rule-config/{ruleCode}"] = {"put": op("setOpsPack" + P + "RuleConfig", "Admin only. Sets (merges) the clinic parameters of one rule; If-Match is the current version, 0 when none exists yet.",
            [{"name": "ruleCode", "in": "path", "required": True, "schema": s_("string")}, ifm], sc + "ConfigRequest", "200", "Saved", sc + "RuleConfig")}
        paths[base + "/assessments"] = {"post": op("recordOpsPack" + P + "Assessment", "Admin or clinician. Idempotent. Score, band and flags are computed server side from the rule and the clinic parameters; never client values.", [idp], sc + "AssessmentRequest", "201", "Created", sc + "Assessment"),
            "get": op("listOpsPack" + P + "Assessments", "Newest first; facility-scoped. Roles admin, clinician, saas_admin.", [{"name": "ruleCode", "in": "query", "schema": s_("string")}, {"name": "status", "in": "query", "schema": s_("string", enum=["recorded", "reviewed"])}] + cl, None, "200", "Page", sc + "AssessmentPage")}
        paths[base + "/assessments/{id}"] = {"get": op("getOpsPack" + P + "Assessment", "Roles admin, clinician, saas_admin.", [pid], None, "200", "OK", sc + "Assessment")}
        paths[base + "/assessments/{id}/review"] = {"post": op("reviewOpsPack" + P + "Assessment", "Admin or clinician. recorded -> reviewed, once; a flagged assessment needs a note.", [pid, ifm], sc + "ReviewRequest", "200", "Reviewed", sc + "Assessment")}


def typed_g1_flow(paths, schemas):
    """G1 modules 2, 3, 7 (D1300-D1314): scheduling and patient queue (referrals use the typed referral module). Flag api.outpatient_clinical (default OFF => 404). Roles are placeholders (D37)."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    pr = {"$ref": "#/components/responses/Problem"}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("integer", format="int64"), "description": "Current version (optimistic concurrency; 412 on mismatch)"}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    q = lambda n: {"name": n, "in": "query", "schema": s_("string")}
    obj = lambda desc: {"type": "object", "additionalProperties": True, "description": desc}
    fl = "Flag api.outpatient_clinical (default OFF => 404). "
    base = "/api/v1/outpatient-clinical"
    for n, d in [("FlowSetting", "Clinic setting; value null = UNSET"), ("VisitType", "Clinic-authored visit type"), ("Appointment", "Appointment (status requested, confirmed, checked_in, no_show, cancelled, rescheduled)"),
                 ("WaitlistEntry", "Waitlist entry (waiting, booked, cancelled)"), ("ServicePoint", "Clinic-authored service point"), ("QueueTicketView", "Ticket with movements, wait minutes and targetState UNSET|WITHIN|EXCEEDED"),
                 ("QueueBoardRow", "Token label and status only"), ("FlowPage", "Keyset page: items and nextCursor"), ("FlowRequest", "Request body, see the operation description")]:
        schemas["G1" + n] = obj(d)
    R = lambda n: ref("G1" + n)
    def op(method, path, oid, desc, tag, product, roles_note, params=None, body=None, out="FlowPage", code="200", errs=("400", "403", "404", "409", "412")):
        o = {"tags": [tag], "operationId": oid, "x-opes-product": product, "description": fl + desc + " " + roles_note, "parameters": params or [],
             "responses": {**jok(code, "OK", R(out) if not out.startswith("[") else arr(R(out[1:-1]))), **{e: pr for e in errs}, "default": pr}}
        if body: o["requestBody"] = jbody("G1FlowRequest")
        paths.setdefault(path, {})[method] = o
    sc, qu = base + "/scheduling", base + "/patient-queue"
    P, W = "clinical-records", "clinical-records"
    rn = "Read and operate admin|clinician|triage_nurse (placeholders)."
    cn = "Admin only."
    # module 2
    for t, b, tag in [("scheduling", sc, "outpatient_clinical"), ("queue", qu, "outpatient_clinical")]:
        N = {"scheduling": "Scheduling", "queue": "PatientQueue"}[t]
        op("get", b + "/settings", "list%sSettings" % N, "Settings of this module; value null = UNSET.", tag, P, rn, out="[FlowSetting]", errs=("403", "404"))
        op("put", b + "/settings/{key}", "put%sSetting" % N, "Records a clinic decision (value, decisionReference); admin only, audited, versioned (If-Match 0 for the first value).", tag, P, cn, params=[{"name": "key", "in": "path", "required": True, "schema": s_("string")}, ifm], body=True, out="FlowSetting")
    op("get", sc + "/visit-types", "listVisitTypes", "Clinic-authored catalogue.", "outpatient_clinical", P, rn, out="[VisitType]", errs=("403", "404"))
    op("post", sc + "/visit-types", "createVisitType", "Creates a visit type (code, nameEn, nameFr, colour, defaultMinutes, active).", "outpatient_clinical", P, cn, params=[idp], body=True, out="VisitType", code="201")
    op("put", sc + "/visit-types/{code}", "updateVisitType", "Updates a visit type.", "outpatient_clinical", P, cn, params=[{"name": "code", "in": "path", "required": True, "schema": s_("string")}, ifm], body=True, out="VisitType")
    op("get", sc + "/appointments", "listSchedulingAppointments", "Keyset page, newest start first; facility-scoped.", "outpatient_clinical", P, rn, params=[q(x) for x in ("patientId", "providerId", "roomId", "facilityId", "status", "from", "to")] + cl, errs=("400", "403", "404"))
    op("post", sc + "/appointments", "createSchedulingAppointment", "Books a slot (facilityId, patientId, visitTypeCode, providerId, roomId, startsAt, endsAt, channel desk|phone|portal). 409 when the slot is full (overbooking limit UNSET = 0).", "outpatient_clinical", P, rn, params=[idp], body=True, out="Appointment", code="201")
    op("post", sc + "/appointments/series", "createSchedulingAppointmentSeries", "Recurring visits (first, intervalDays, occurrences); needs the recurrence_max_occurrences setting; all or none.", "outpatient_clinical", P, rn, params=[idp], body=True, out="[Appointment]", code="201")
    op("get", sc + "/appointments/{id}", "getSchedulingAppointment", "One appointment.", "outpatient_clinical", P, rn, params=[pid], out="Appointment", errs=("403", "404"))
    op("post", sc + "/appointments/{id}/transitions", "transitionSchedulingAppointment", "action confirm|check_in|no_show|cancel (+ reason).", "outpatient_clinical", P, rn, params=[pid, ifm], body=True, out="Appointment")
    op("post", sc + "/appointments/{id}/reschedule", "rescheduleSchedulingAppointment", "New slot (startsAt, endsAt, providerId, roomId); the old appointment becomes rescheduled.", "outpatient_clinical", P, rn, params=[pid, ifm], body=True, out="Appointment")
    op("get", sc + "/waitlist", "listAppointmentWaitlist", "Waitlist, oldest first.", "outpatient_clinical", P, rn, params=[q("status")] + cl, errs=("400", "403", "404"))
    op("post", sc + "/waitlist", "addToAppointmentWaitlist", "Adds a patient to the waitlist.", "outpatient_clinical", P, rn, params=[idp], body=True, out="WaitlistEntry", code="201")
    op("post", sc + "/waitlist/{id}/resolutions", "resolveAppointmentWaitlistEntry", "action book (+ appointmentId) or cancel.", "outpatient_clinical", P, rn, params=[pid, ifm], body=True, out="WaitlistEntry")
    # module 3
    op("get", qu + "/service-points", "listServicePoints", "Clinic-authored service points.", "outpatient_clinical", P, rn, out="[ServicePoint]", errs=("403", "404"))
    op("post", qu + "/service-points", "createServicePoint", "Creates a service point.", "outpatient_clinical", P, cn, params=[idp], body=True, out="ServicePoint", code="201")
    op("put", qu + "/service-points/{code}", "updateServicePoint", "Updates a service point.", "outpatient_clinical", P, cn, params=[{"name": "code", "in": "path", "required": True, "schema": s_("string")}, ifm], body=True, out="ServicePoint")
    op("post", qu + "/tickets", "checkInQueueTicket", "Check-in: facilityId, patientId, servicePointCode, appointmentId optional. Token label is service point code plus a per-day number.", "outpatient_clinical", P, rn, params=[idp], body=True, out="QueueTicketView", code="201")
    op("get", qu + "/tickets", "listQueueTickets", "Newest check-in first; facility-scoped.", "outpatient_clinical", P, rn, params=[q(x) for x in ("facilityId", "servicePointCode", "status", "patientId")] + cl, errs=("400", "403", "404"))
    op("get", qu + "/tickets/summary", "summarizeQueueTickets", "Counts by service point and status.", "outpatient_clinical", P, rn, out="FlowPage", errs=("403", "404"))
    op("get", qu + "/tickets/{id}", "getQueueTicket", "One ticket with its location trail.", "outpatient_clinical", P, rn, params=[pid], out="QueueTicketView", errs=("403", "404"))
    op("post", qu + "/tickets/{id}/transitions", "transitionQueueTicket", "action call|serve|route (+ servicePointCode)|exit (+ reason).", "outpatient_clinical", P, rn, params=[pid, ifm], body=True, out="QueueTicketView")
    op("get", qu + "/board", "getQueueBoard", "Waiting-room display feed: token labels only, no patient data.", "outpatient_clinical", P, rn, params=[{"name": "facilityId", "in": "query", "required": True, "schema": s_("string")}, q("servicePointCode")], out="[QueueBoardRow]", errs=("400", "403", "404"))
    # module 7
    cn2 = "Directory writes admin; clinical work admin|clinician."


def typed_tenant_flag_admin(paths, schemas):
    """Tenant api.<module> flag administration (D200-D204). Product 'platform' (no API key access). Flag api.platform_admin on the caller's tenant, then the platform_admin role."""
    s_ = lambda t, **k: {"type": t, **k}
    mods = ["patient_access", "outpatient_clinical", "orders_medication", "diagnostics", "inpatient_acute", "specialties", "public_health", "patient_engagement", "revenue_cycle",
            "hospital_operations", "workforce", "governance", "research_ctms", "analytics_ai", "platform_admin", "keys", "webhooks"] + ['data_master', 'clinical_media', 'health_information_mgmt', 'long_term_care', 'school_health', 'correctional_health', 'committees_policies', 'patient_relations', 'infection_control', 'medico_legal_roi', 'document_services', 'vigilance', 'analytics_bi'] + MODC_KEYS + ['anatomic_pathology', 'procedure_diagnostics', 'consent', 'clinician_inbox', 'ent', 'ophthalmology', 'dental', 'oncology', 'rehabilitation', 'neurology', 'cardiology', 'nephrology', 'behavioural_health', 'blood_bank', 'emergency', 'theatre', 'neonatal']
    schemas["CpFlagState"] = {"type": "object", "required": ["module", "enabled", "explicit"], "properties": {"module": s_("string", enum=mods), "enabled": s_("boolean"),
        "explicit": s_("boolean", description="false = no row (default OFF)")}}
    schemas["CpTenantFlags"] = {"type": "object", "required": ["tenantId", "flags"], "description": "Only the fixed module list; no arbitrary flag name is ever returned.",
        "properties": {"tenantId": s_("string"), "flags": {"type": "array", "items": {"$ref": "#/components/schemas/CpFlagState"}}}}
    schemas["CpFlagRequest"] = {"type": "object", "required": ["enabled"], "properties": {"enabled": s_("boolean")}}
    schemas["CpFlagResult"] = {"type": "object", "required": ["tenantId", "flag", "replayed"], "properties": {"tenantId": s_("string"), "flag": {"$ref": "#/components/schemas/CpFlagState"},
        "previous": {"anyOf": [{"$ref": "#/components/schemas/CpFlagState"}, {"type": "null"}], "description": "null on an idempotent replay"}, "replayed": s_("boolean")}}
    pr = {"$ref": "#/components/responses/Problem"}
    tag, prod, sec = ["platform"], "platform", [{"bearerAuth": []}]
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    pmod = {"name": "module", "in": "path", "required": True, "schema": s_("string", enum=mods)}
    who = "platform_admin only. "
    base = "/api/v1/platform/control-plane/tenants/{id}/api-flags"
    paths[base] = {"get": {"tags": tag, "operationId": "getCpTenantFlags", "x-opes-product": prod, "security": sec, "description": who + "Reads the api.<module> switches of ONE tenant (fixed module list).",
        "parameters": [pid], "responses": {**jok("200", "Flags", {"$ref": "#/components/schemas/CpTenantFlags"}), "403": pr, "404": pr, "default": pr}}}
    paths[base + "/{module}"] = {
        "put": {"tags": tag, "operationId": "setCpTenantFlag", "x-opes-product": prod, "security": sec,
                "description": who + "Sets api.<module> on or off for the tenant. Only the fixed module list. Audited in the platform chain (CONFIG_UPDATED: actor, tenant, flag, old and new value) in the same transaction.",
                "parameters": [pid, pmod, idp], "requestBody": jbody("CpFlagRequest"), "responses": {**jok("200", "Set", {"$ref": "#/components/schemas/CpFlagResult"}), "400": pr, "403": pr, "404": pr, "409": pr, "default": pr}},
        "delete": {"tags": tag, "operationId": "clearCpTenantFlag", "x-opes-product": prod, "security": sec,
                   "description": who + "Clears the flag (row removed, back to default OFF). Audited like a set.",
                   "parameters": [pid, pmod, idp], "responses": {**jok("200", "Cleared", {"$ref": "#/components/schemas/CpFlagResult"}), "400": pr, "403": pr, "404": pr, "409": pr, "default": pr}}}


def typed_pricing_config(paths, schemas):
    """Easy pricing configuration for a clinic (D801-D809) and statutory parameter sets as data (D800). No price, rate or ceiling is defined here: every value is configured by the clinic or the platform admin."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    pr = {"$ref": "#/components/responses/Problem"}
    kinds = ["medication", "lab_test", "imaging", "service", "bed", "package"]
    schemas["PricingCsvRequest"] = {"type": "object", "required": ["csv"], "properties": {"csv": s_("string", description="The CSV file content (header row required; at most 2000 rows)"),
        "dryRun": nul("boolean", description="true = validate and count only, nothing is written (no row, no audit entry). Default false.")}}
    schemas["PricingReject"] = {"type": "object", "required": ["row", "reason"], "properties": {"row": s_("integer", description="1-based data row of the file"), "reason": s_("string")}}
    schemas["PriceImportResult"] = {"type": "object", "required": ["dryRun", "created", "updated", "unchanged", "linked", "rejected", "rejects", "rejectsTruncated"], "properties": {
        "dryRun": s_("boolean"), "created": s_("integer", description="New tariffs"), "updated": s_("integer", description="Existing tariffs whose price or fields changed"), "unchanged": s_("integer"),
        "linked": s_("integer", description="Catalogue items newly linked to their tariff"), "rejected": s_("integer", description="Dry run only (a real import fails whole on the first bad row)"),
        "rejects": arr(ref("PricingReject")), "rejectsTruncated": s_("boolean")}}
    schemas["StarterImportResult"] = {"type": "object", "required": ["dryRun", "created", "unchanged", "rejected", "rejects", "rejectsTruncated", "itemsNeedingPrice"], "properties": {
        "dryRun": s_("boolean"), "created": s_("integer", description="New catalogue items, created with NO price"), "unchanged": s_("integer"), "rejected": s_("integer"), "rejects": arr(ref("PricingReject")),
        "rejectsTruncated": s_("boolean"), "itemsNeedingPrice": s_("integer", description="Items created by this call; they stay unpriced until the clinic prices them")}}
    schemas["PricingCategoryCount"] = {"type": "object", "required": ["category", "catalogued", "priced", "unpriced", "zeroPriced"], "properties": {"category": s_("string", enum=kinds), "catalogued": s_("integer"), "priced": s_("integer"),
        "unpriced": s_("integer", description="No tariff linked, or the linked tariff does not exist"), "zeroPriced": s_("integer", description="Linked tariff has price 0: confirm it is really free")}}
    schemas["PricingGap"] = {"type": "object", "required": ["category", "code", "name", "reason"], "properties": {"category": s_("string", enum=kinds), "code": s_("string"), "name": s_("string"),
        "reason": s_("string", enum=["NO_TARIFF_LINKED", "TARIFF_NOT_FOUND", "ZERO_PRICE"])}}
    schemas["PricingReadiness"] = {"type": "object", "required": ["ready", "catalogued", "unpricedItems", "zeroPricedItems", "unpricedInvoiceLines", "wardsWithoutBedPrice", "categories", "gaps", "gapsTruncated", "currencyConfigured", "taxConfigured"], "properties": {
        "ready": s_("boolean", description="true when something is catalogued and no item, ward category or posted invoice line is unpriced"), "catalogued": s_("integer"), "unpricedItems": s_("integer"), "zeroPricedItems": s_("integer"),
        "unpricedInvoiceLines": s_("integer", format="int64", description="Charge lines posted with no tariff and not yet priced by the cashier"), "wardsWithoutBedPrice": arr(s_("string", description="Ward category (e.g. icu) with no priced bed tariff")),
        "categories": arr(ref("PricingCategoryCount")), "gaps": arr(ref("PricingGap")), "gapsTruncated": s_("boolean", description="true when more than 500 gaps exist (only the first 500 are listed)"),
        "currencyConfigured": s_("boolean"), "taxConfigured": s_("boolean")}}
    schemas["PricingSettings"] = {"type": "object", "required": ["version"], "properties": {"currencyCode": nul("string"), "currencySymbol": nul("string"), "currencyDecimals": nul("integer", minimum=0, maximum=4), "taxLabel": nul("string"),
        "defaultTaxRateBp": nul("integer", minimum=0, maximum=10000, description="Basis points (100 = 1 %). Stored and shown; not applied to invoices automatically."), "updatedAt": nul("string"), "updatedBy": nul("string"), "version": s_("integer", format="int64")}}
    schemas["PricingSettingsRequest"] = {"type": "object", "description": "Full replace: an absent field clears it. Nothing is defaulted.", "properties": {"currencyCode": nul("string", pattern="^[A-Za-z]{3,8}$"), "currencySymbol": nul("string", maxLength=8),
        "currencyDecimals": nul("integer", minimum=0, maximum=4), "taxLabel": nul("string", maxLength=40), "defaultTaxRateBp": nul("integer", minimum=0, maximum=10000)}}
    tag, prod = ["revenue_cycle"], "billing-payments"
    base = "/api/v1/revenue-cycle/pricing"
    paths[base + "/readiness"] = {"get": {"tags": tag, "operationId": "getPricingReadiness", "x-opes-product": prod, "description": "Every catalogued item, ward category and posted invoice line that has no price, with counts per category and a ready flag. Read: admin, clinician, saas_admin.",
        "responses": {**jok("200", "Readiness", ref("PricingReadiness")), "403": pr, "default": pr}}}
    paths[base + "/export"] = {"get": {"tags": tag, "operationId": "exportPriceList", "x-opes-product": prod, "description": "The clinic's whole price list as CSV in the import format (header kind,code,name,tariffCode,category,standardPriceXaf,subsidizedPriceXaf,cnpsCoPayPercentage,isTaxExempt,ledgerAccountCode,ledgerAccountName). Unpriced items have blank price columns. Audited (EXPORT_DATA).",
        "responses": {"200": {"description": "CSV", "content": {"text/csv": {"schema": s_("string")}}}, "403": pr, "default": pr}}}
    paths[base + "/import"] = {"post": {"tags": tag, "operationId": "importPriceList", "x-opes-product": prod, "description": "Admin only. Upserts tariffs from CSV (standardPriceXaf required; tariffCode or code; optional kind, name, category, subsidizedPriceXaf, cnpsCoPayPercentage, isTaxExempt, ledgerAccountCode, ledgerAccountName). kind+code also links the catalogue item to the tariff. Whole XAF only. dryRun=true counts and lists per-row reasons; apply is all or nothing and idempotent; every change is audited and a price change writes the tariff journal entry.",
        "requestBody": jbody("PricingCsvRequest"), "responses": {**jok("200", "Result", ref("PriceImportResult")), "400": pr, "403": pr, "409": pr, "default": pr}}}
    paths[base + "/starter-template"] = {"post": {"tags": tag, "operationId": "importStarterTemplate", "x-opes-product": prod, "description": "Admin only. CSV of item NAMES only (header kind,name[,code]) into the catalogue with NO price; the clinic then fills the prices. A price column is refused. Idempotent.",
        "requestBody": jbody("PricingCsvRequest"), "responses": {**jok("200", "Result", ref("StarterImportResult")), "400": pr, "403": pr, "default": pr}}}
    paths[base + "/settings"] = {
        "get": {"tags": tag, "operationId": "getPricingSettings", "x-opes-product": prod, "description": "The clinic's currency display and default tax rate (all null until configured).", "responses": {**jok("200", "Settings", ref("PricingSettings")), "403": pr, "default": pr}},
        "put": {"tags": tag, "operationId": "setPricingSettings", "x-opes-product": prod, "description": "Admin only. Full replace; audited.", "requestBody": jbody("PricingSettingsRequest"), "responses": {**jok("200", "Updated", ref("PricingSettings")), "400": pr, "403": pr, "default": pr}}}
    # statutory parameter sets (platform admin; product platform, no API key access)
    schemas["CpStatutorySet"] = {"type": "object", "required": ["id", "code", "effectiveFrom", "status", "params", "sourceNote"], "properties": {"id": s_("integer", format="int64"), "code": s_("string", description="e.g. cm_payroll"),
        "effectiveFrom": s_("string", format="date"), "status": s_("string", enum=["unconfirmed", "confirmed"]), "params": s_("string", description="The JSON document of the set, as text"), "sourceNote": s_("string"),
        "createdAt": s_("string", format="date-time"), "createdBy": s_("string")}}
    schemas["CpStatutorySetRequest"] = {"type": "object", "required": ["code", "effectiveFrom", "params", "sourceNote"], "properties": {"code": s_("string", pattern="^[a-z][a-z0-9_]{1,39}$"), "effectiveFrom": s_("string", format="date"),
        "params": {"type": "object", "description": "The parameter document. For cm_payroll the keys are listed in docs/PRICING.md; a payroll set that does not parse completely is refused."},
        "status": s_("string", enum=["unconfirmed", "confirmed"], default="unconfirmed", description="confirmed only after a payroll expert confirmed the values"), "sourceNote": s_("string", minLength=1, maxLength=500, description="The legal source")}}
    ptag, pprod, sec = ["platform"], "platform", [{"bearerAuth": []}]
    cb = "/api/v1/platform/control-plane/statutory-parameters"
    paths[cb] = {
        "get": {"tags": ptag, "operationId": "listCpStatutoryParameters", "x-opes-product": pprod, "security": sec, "description": "platform_admin only. Versioned statutory parameter sets (law as data), newest first.",
                "parameters": [{"name": "code", "in": "query", "required": False, "schema": s_("string")}], "responses": {**jok("200", "Sets", arr(ref("CpStatutorySet"))), "403": pr, "default": pr}},
        "post": {"tags": ptag, "operationId": "addCpStatutoryParameterSet", "x-opes-product": pprod, "security": sec, "description": "platform_admin only. Adds a NEW set (insert-only; a correction is a later effective date). Role checked before the body. Audited (CONFIG_UPDATED).",
                 "requestBody": jbody("CpStatutorySetRequest"), "responses": {**jok("201", "Added", ref("CpStatutorySet")), "400": pr, "403": pr, "409": pr, "default": pr}}}


def typed_pricing(paths, schemas):
    """Configurable SaaS pricing (D360-D369): price band, cycle discounts, trial length, per-plan entitlements, invoice preview, tenant health. Product 'platform' (no API key access).
    No price, limit, discount or module set is defined here or shipped: all are owner-configured values."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    mods = ["patient_access", "outpatient_clinical", "orders_medication", "diagnostics", "inpatient_acute", "specialties", "public_health", "patient_engagement", "revenue_cycle",
            "hospital_operations", "workforce", "governance", "research_ctms", "analytics_ai", "platform_admin", "keys", "webhooks"] + ['data_master', 'clinical_media', 'health_information_mgmt', 'long_term_care', 'school_health', 'correctional_health', 'committees_policies', 'patient_relations', 'infection_control', 'medico_legal_roi', 'document_services', 'vigilance', 'analytics_bi'] + MODC_KEYS + ['anatomic_pathology', 'procedure_diagnostics', 'consent', 'clinician_inbox', 'ent', 'ophthalmology', 'dental', 'oncology', 'rehabilitation', 'neurology', 'cardiology', 'nephrology', 'behavioural_health', 'blood_bank', 'emergency', 'theatre', 'neonatal']
    cycles = ["monthly", "quarterly", "annual"]
    # additive changes to the D130 schemas: quarterly cycle, entitlements on the plan
    schemas["CpTenant"]["properties"]["billingCycle"] = nul("string", enum=cycles + [None])
    schemas["CpProvisionRequest"]["properties"]["billingCycle"] = nul("string", enum=cycles + [None])
    schemas["CpSubscriptionRequest"]["properties"]["billingCycle"] = nul("string", enum=cycles + [None])
    schemas["CpPlan"]["properties"].update({
        "maxBeds": nul("integer", minimum=0, description="null = unlimited (no limit configured)"),
        "maxActiveStaffUsers": nul("integer", minimum=0, description="null = unlimited"),
        "maxFacilities": nul("integer", minimum=0, description="null = unlimited"),
        "apiModules": arr(s_("string", enum=mods))})
    schemas["CpPlanEntitlementRequest"] = {"type": "object", "description": "Full replace. A null limit means unlimited; empty apiModules means none.", "properties": {
        "maxBeds": nul("integer", minimum=0), "maxActiveStaffUsers": nul("integer", minimum=0), "maxFacilities": nul("integer", minimum=0), "apiModules": arr(s_("string", enum=mods))}}
    schemas["CpPricingSettings"] = {"type": "object", "required": ["minMonthlyFeeXaf", "maxMonthlyFeeXaf", "quarterlyDiscountPct", "annualDiscountPct", "trialMonths"], "properties": {
        "minMonthlyFeeXaf": nul("integer", format="int64", minimum=0), "maxMonthlyFeeXaf": nul("integer", format="int64", minimum=0),
        "quarterlyDiscountPct": nul("integer", minimum=0, maximum=100), "annualDiscountPct": nul("integer", minimum=0, maximum=100), "trialMonths": nul("integer", minimum=0, maximum=24)}}   # null = UNCONFIGURED (W5, D1076)
    schemas["CpPricingView"] = {"type": "object", "required": ["settings"], "properties": {"settings": ref("CpPricingSettings"), "updatedAt": nul("string", format="date-time"), "updatedBy": nul("string"), "unconfigured": {"type": "array", "items": {"type": "string"}, "description": "Names of settings nobody has configured (UNCONFIGURED)."}}}
    schemas["CpPricingRequest"] = {"type": "object", "description": "Null/absent fields keep the current value. Existing subscription fees are not re-validated; the band applies to every later set-fee, provisioning and subscription change.",
        "properties": {k: nul(v[0], **v[1]) for k, v in {"minMonthlyFeeXaf": ("integer", {"format": "int64", "minimum": 0}), "maxMonthlyFeeXaf": ("integer", {"format": "int64", "minimum": 0}),
        "quarterlyDiscountPct": ("integer", {"minimum": 0, "maximum": 100}), "annualDiscountPct": ("integer", {"minimum": 0, "maximum": 100}), "trialMonths": ("integer", {"minimum": 0, "maximum": 24})}.items()}}
    schemas["CpInvoice"] = {"type": "object", "required": ["billingCycle", "periodMonths", "monthlyFeeXaf", "grossXaf", "discountPct", "discountXaf", "amountDueXaf", "currency"],
        "description": "One billing period, whole XAF integer math: gross = monthly fee x months; discount = floor(gross x pct / 100); no tax.", "properties": {
        "billingCycle": s_("string", enum=cycles), "periodMonths": s_("integer"), "monthlyFeeXaf": s_("integer", format="int64"), "grossXaf": s_("integer", format="int64"),
        "discountPct": s_("integer"), "discountXaf": s_("integer", format="int64"), "amountDueXaf": s_("integer", format="int64"), "currency": s_("string", enum=["XAF"])}}
    schemas["CpTrialHealth"] = {"type": "object", "required": ["state"], "description": "EXPIRED = status still 'trial' past the end date; nothing is suspended automatically (owner decision).", "properties": {
        "state": s_("string", enum=["NONE", "ACTIVE", "EXPIRED", "CONVERTED"]), "startedAt": nul("string", format="date-time"), "endsAt": nul("string", format="date-time"),
        "daysRemaining": nul("integer", format="int64"), "daysOverdue": nul("integer", format="int64")}}
    schemas["CpInvoicePreview"] = {"type": "object", "required": ["tenantId", "invoice", "trial"], "properties": {"tenantId": s_("string"), "planId": nul("string"), "status": nul("string"),
        "invoice": ref("CpInvoice"), "trial": ref("CpTrialHealth"), "note": s_("string"), "unconfigured": {"type": "array", "items": {"type": "string"}}}}
    schemas["CpTenantHealth"]["properties"].update({"planId": nul("string"), "status": nul("string"), "trial": ref("CpTrialHealth")})   # D369: trial state added to the D351 health view
    pr = {"$ref": "#/components/responses/Problem"}
    tag, prod, sec = ["platform"], "platform", [{"bearerAuth": []}]
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    who = "platform_admin only. "
    base = "/api/v1/platform/control-plane"
    paths[base + "/plans/{id}/entitlements"] = {"put": {"tags": tag, "operationId": "setCpPlanEntitlements", "x-opes-product": prod, "security": sec,
        "description": who + "Sets a plan's limits (beds, active staff users, facilities) and included api.<module> flags; audited (CONFIG_UPDATED). Limits are enforced only when set; modules are applied at provisioning.",
        "parameters": [pid], "requestBody": jbody("CpPlanEntitlementRequest"), "responses": {**jok("200", "Updated", ref("CpPlan")), "400": pr, "403": pr, "404": pr, "default": pr}}}
    paths[base + "/pricing-settings"] = {
        "get": {"tags": tag, "operationId": "getCpPricingSettings", "x-opes-product": prod, "security": sec, "description": who + "Price band, cycle discounts and trial length (all UNCONFIGURED until a platform admin sets them; W5 D1076).",
                "responses": {**jok("200", "Settings", ref("CpPricingView")), "403": pr, "default": pr}},
        "put": {"tags": tag, "operationId": "setCpPricingSettings", "x-opes-product": prod, "security": sec, "description": who + "Changes the band, discounts or trial length; audited (CONFIG_UPDATED).",
                "requestBody": jbody("CpPricingRequest"), "responses": {**jok("200", "Updated", ref("CpPricingView")), "400": pr, "403": pr, "default": pr}}}
    paths[base + "/tenants/{id}/invoice-preview"] = {"get": {"tags": tag, "operationId": "previewCpInvoice", "x-opes-product": prod, "security": sec,
        "description": who + "Read-only preview of one billing period for the tenant's current fee; optional what-if cycle. Nothing is stored or invoiced.",
        "parameters": [pid, {"name": "cycle", "in": "query", "required": False, "schema": s_("string", enum=cycles)}], "responses": {**jok("200", "Preview", ref("CpInvoicePreview")), "400": pr, "403": pr, "404": pr, "default": pr}}}
    # the set-fee / provisioning / subscription endpoints now also answer 422 (price outside the configured band)
    for path, method in ((base + "/plans/{id}/price", "put"), (base + "/tenants", "post"), (base + "/tenants/{id}/subscription", "put")):
        paths[path][method]["responses"]["422"] = {"$ref": "#/components/responses/Problem"}   # monthly fee outside the configured price band (title PRICE_BAND)


def typed_platform_pricing(paths, schemas):
    """Platform price catalogue for the SaaS administrator (D850-D869): per-module prices, add-ons, storage/data, metering, support, licences, research licences, messaging, discounts, tax,
    per-tenant overrides, readiness, CSV. Product 'platform' (no API key access). Flag api.platform_admin on the caller's tenant (404), then platform_admin (403) before any body. No amount is defined here."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    kinds = ["plan", "module", "addon", "storage", "data", "api_metering", "support", "licence", "research_licence", "messaging", "discount", "tax"]
    use_kinds = ["module", "addon", "storage", "data", "support", "licence", "research_licence", "messaging", "discount"]
    units = ["per_month", "per_year", "once", "per_unit", "per_1000", "percent_bp"]
    schemas["CpPriceRequest"] = {"type": "object", "required": ["kind", "code", "unit", "amount", "currency", "effectiveFrom"], "description": "One new price version. Nothing is defaulted: amount and currency are required. Insert-only: a change is a later effectiveFrom; active=false withdraws the item from that date. Discount and tax use unit percent_bp (basis points, 100 = 1 %). A per-tenant override also needs a note (the reason).", "properties": {
        "kind": s_("string", enum=kinds), "code": s_("string", pattern="^[a-z0-9][a-z0-9_.:-]{0,59}$", description="Item code (for kind plan: the plan id; for api_metering: api_calls.<module> or domain_events.<module>; for tax: platform_tax)"),
        "unit": s_("string", enum=units, description="per_month (x quantity x months), per_year (x quantity x months / 12), once (when the use starts in the period), per_unit (x quantity), per_1000 (x quantity / 1000), percent_bp"),
        "amount": s_("integer", format="int64", minimum=0, description="Whole units of the currency; basis points for percent_bp (0-10000)"), "currency": s_("string", pattern="^[A-Z]{3}$"),
        "effectiveFrom": s_("string", format="date"), "active": nul("boolean", description="default true; false withdraws the item from effectiveFrom"), "note": nul("string", maxLength=300)}}
    schemas["CpPriceVersion"] = {"type": "object", "required": ["id", "kind", "code", "unit", "amount", "currency", "effectiveFrom", "active"], "properties": {"id": s_("integer", format="int64"), "tenantId": nul("string", description="null = catalogue; set = per-tenant override"),
        "kind": s_("string", enum=kinds), "code": s_("string"), "unit": s_("string", enum=units), "amount": s_("integer", format="int64"), "currency": s_("string"), "effectiveFrom": s_("string", format="date"),
        "active": s_("boolean"), "note": nul("string"), "createdAt": s_("string", format="date-time"), "createdBy": s_("string")}}
    schemas["CpChange"] = {"type": "object", "required": ["id", "kind", "subjectKey", "proposed", "status", "proposedBy", "proposedAt"], "properties": {"id": s_("integer", format="int64"),
        "kind": s_("string", enum=["catalogue_item", "tenant_override", "plan_fee", "trial_campaign", "contract_terms"]), "subjectKey": s_("string"), "proposed": {"type": "object", "additionalProperties": True, "description": "The proposed values"},
        "status": s_("string", enum=["draft", "approved", "rejected"]), "proposedBy": s_("string"), "proposedAt": s_("string", format="date-time"), "decidedBy": nul("string"), "decidedAt": nul("string", format="date-time"),
        "decisionNote": nul("string"), "appliedRef": nul("string", description="What approval created (a row id, or the plan id)")}}
    schemas["CpDecisionRequest"] = {"type": "object", "properties": {"note": s_("string", description="Required to reject")}}
    schemas["CpTrialCampaignRequest"] = {"type": "object", "required": ["code", "effectiveFrom"], "properties": {"code": s_("string"), "tenantId": nul("string", description="null = open to any clinic that meets the eligibility text"), "effectiveFrom": s_("string", format="date"),
        "active": s_("boolean", description="default true; false retires the campaign from that date"), "label": nul("string", maxLength=120), "startsOn": nul("string", format="date"), "endsOn": nul("string", format="date"), "durationDays": nul("integer"),
        "creditXaf": nul("integer", format="int64"), "eligibility": nul("string", maxLength=500), "conversionTerms": nul("string", maxLength=1000), "note": nul("string", maxLength=300)}}
    schemas["CpTrialCampaign"] = {"type": "object", "required": ["id", "code", "effectiveFrom", "active", "approvalId"], "properties": {"id": s_("integer", format="int64"), "code": s_("string"), "tenantId": nul("string"), "effectiveFrom": s_("string", format="date"),
        "active": s_("boolean"), "label": nul("string"), "startsOn": nul("string", format="date"), "endsOn": nul("string", format="date"), "durationDays": nul("integer"), "creditXaf": nul("integer", format="int64"), "eligibility": nul("string"),
        "conversionTerms": nul("string"), "note": nul("string"), "approvalId": s_("integer", format="int64"), "createdAt": s_("string", format="date-time"), "createdBy": s_("string")}}
    schemas["CpContractTermsRequest"] = {"type": "object", "required": ["effectiveFrom"], "properties": {"effectiveFrom": s_("string", format="date"), "active": s_("boolean", description="default true; false withdraws the terms from that date"),
        "billingCycle": nul("string", enum=["monthly", "quarterly", "annual"]), "gracePeriodDays": nul("integer"), "postGraceAction": nul("string", enum=["notify_only", "restrict_new_registrations", "suspend_non_emergency"],
        description="What follows the grace period. Emergency care and access to existing records are never blocked: that safety rule is in code, not a term."), "note": nul("string", maxLength=300)}}
    schemas["CpContractTerms"] = {"type": "object", "required": ["id", "tenantId", "effectiveFrom", "active", "approvalId"], "properties": {"id": s_("integer", format="int64"), "tenantId": s_("string"), "effectiveFrom": s_("string", format="date"), "active": s_("boolean"),
        "billingCycle": nul("string"), "gracePeriodDays": nul("integer"), "postGraceAction": nul("string"), "note": nul("string"), "approvalId": s_("integer", format="int64"), "createdAt": s_("string", format="date-time"), "createdBy": s_("string")}}
    schemas["CpCatalogueItem"] = {"type": "object", "required": ["kind", "code", "state"], "description": "The item as it stands on asOf. scheduled = no version has started yet (amount fields null).", "properties": {
        "kind": s_("string", enum=kinds), "code": s_("string"), "unit": nul("string", enum=units + [None]), "amount": nul("integer", format="int64"), "currency": nul("string"), "effectiveFrom": nul("string", format="date"),
        "active": nul("boolean"), "note": nul("string"), "state": s_("string", enum=["in_force", "withdrawn", "scheduled"]), "nextChangeFrom": nul("string", format="date", description="effective date of the next later version")}}
    schemas["CpCatalogue"] = {"type": "object", "required": ["asOf", "items"], "properties": {"asOf": s_("string", format="date"), "items": arr(ref("CpCatalogueItem"))}}
    schemas["CpItemRequest"] = {"type": "object", "required": ["kind", "code", "quantity", "effectiveFrom"], "description": "Assign an item to a tenant from a date (insert-only). quantity is a count of units (GB, messages ...) or 1 for a flat item; 0 ends the use.", "properties": {
        "kind": s_("string", enum=use_kinds), "code": s_("string", pattern="^[a-z0-9][a-z0-9_.:-]{0,59}$"), "quantity": s_("integer", format="int64", minimum=0), "effectiveFrom": s_("string", format="date"), "note": nul("string", maxLength=300)}}
    schemas["CpItemUse"] = {"type": "object", "required": ["id", "tenantId", "kind", "code", "quantity", "effectiveFrom"], "properties": {"id": s_("integer", format="int64"), "tenantId": s_("string"), "kind": s_("string", enum=use_kinds), "code": s_("string"),
        "quantity": s_("integer", format="int64"), "effectiveFrom": s_("string", format="date"), "note": nul("string"), "createdAt": s_("string", format="date-time"), "createdBy": s_("string")}}
    schemas["CpPriceGap"] = {"type": "object", "required": ["kind", "code", "reason", "tenantsAffected", "tenantIds", "tenantIdsTruncated"], "properties": {"kind": s_("string", enum=kinds), "code": s_("string"),
        "reason": s_("string", enum=["NO_PRICE", "WITHDRAWN", "CURRENCY_MISMATCH"]), "tenantsAffected": s_("integer"), "tenantIds": arr(s_("string")), "tenantIdsTruncated": s_("boolean", description="true when more than 20 tenants are affected")}}
    schemas["CpPriceReadiness"] = {"type": "object", "required": ["asOf", "ready", "taxConfigured", "tenantsChecked", "gaps"], "description": "Platform items used or metered by a live tenant with no usable price. ready = no gaps.", "properties": {
        "asOf": s_("string", format="date"), "ready": s_("boolean"), "taxConfigured": s_("boolean", description="true when a platform_tax price is in force"), "tenantsChecked": s_("integer"), "gaps": arr(ref("CpPriceGap"))}}
    schemas["CpPriceCsvRequest"] = {"type": "object", "required": ["csv"], "properties": {"csv": s_("string", description="Header tenantId,kind,code,unit,amount,currency,effectiveFrom,active,note; one row per price version; blank tenantId = catalogue row, filled = per-tenant override (note = reason). At most 2000 rows."),
        "dryRun": nul("boolean", description="true = validate and count only: nothing written, no audit entry")}}
    schemas["CpPriceImportResult"] = {"type": "object", "required": ["dryRun", "applied", "created", "unchanged", "rejected", "rejects", "rejectsTruncated"], "description": "All or nothing: if any row is rejected nothing is written and applied is false. Re-importing the same file creates nothing (created 0, unchanged N).", "properties": {
        "dryRun": s_("boolean"), "applied": s_("boolean"), "created": s_("integer", description="new versions (would be created, on a dry run)"), "unchanged": s_("integer"), "rejected": s_("integer"),
        "rejects": arr({"type": "object", "required": ["row", "reason"], "properties": {"row": s_("integer", description="1-based data row"), "reason": s_("string")}}), "rejectsTruncated": s_("boolean")}}
    schemas["CpPlatformCharges"] = {"type": "object", "description": "Charges beyond the plan fee for one billing period, priced ONLY from the price catalogue and the tenant's overrides. Unpriced items are flagged and left out; complete=false then.", "required": ["currency", "lines", "chargesXaf", "totalDueXaf", "unpriced", "complete", "taxConfigured"], "properties": {
        "currency": s_("string"), "lines": arr({"type": "object", "required": ["kind", "code", "quantity", "unpriced"], "properties": {"kind": s_("string"), "code": s_("string"), "unit": nul("string"), "quantity": s_("integer", format="int64"),
            "unitAmount": nul("integer", format="int64"), "currency": nul("string"), "source": s_("string", enum=["override", "catalogue", "none"]), "amount": nul("integer", format="int64", description="negative for a discount line; null when unpriced"),
            "unpriced": s_("boolean"), "reason": nul("string", description="NO_PRICE | WITHDRAWN | CURRENCY_MISMATCH when unpriced")}}),
        "chargesXaf": s_("integer", format="int64"), "cycleDiscountXaf": s_("integer", format="int64"), "extraDiscountXaf": s_("integer", format="int64"), "taxableXaf": s_("integer", format="int64"),
        "taxBp": nul("integer"), "taxConfigured": s_("boolean"), "taxXaf": s_("integer", format="int64"), "totalDueXaf": s_("integer", format="int64", description="plan amount due + charges - discounts + tax"),
        "unpriced": arr(s_("string", description="kind/code")), "complete": s_("boolean")}}
    schemas["CpInvoicePreview"]["properties"]["charges"] = {"anyOf": [ref("CpPlatformCharges"), {"type": "null"}]}
    pr = {"$ref": "#/components/responses/Problem"}
    tag, prod, sec = ["platform"], "platform", [{"bearerAuth": []}]
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    who = "platform_admin only; role checked before the body. "
    base = "/api/v1/platform/control-plane"
    paths[base + "/price-catalogue"] = {"get": {"tags": tag, "operationId": "getCpPriceCatalogue", "x-opes-product": prod, "security": sec, "description": who + "The platform price catalogue as it stands on asOf (default today), one entry per item. Empty until the owner enters prices; nothing is defaulted.",
        "parameters": [{"name": "kind", "in": "query", "required": False, "schema": s_("string", enum=kinds)}, {"name": "asOf", "in": "query", "required": False, "schema": s_("string", format="date")}],
        "responses": {**jok("200", "Catalogue", ref("CpCatalogue")), "400": pr, "403": pr, "default": pr}}}
    paths[base + "/price-catalogue/history"] = {"get": {"tags": tag, "operationId": "getCpPriceHistory", "x-opes-product": prod, "security": sec, "description": who + "Every stored version of one catalogue item, oldest first.",
        "parameters": [{"name": "kind", "in": "query", "required": True, "schema": s_("string", enum=kinds)}, {"name": "code", "in": "query", "required": True, "schema": s_("string")}],
        "responses": {**jok("200", "Versions", arr(ref("CpPriceVersion"))), "403": pr, "default": pr}}}
    paths[base + "/price-catalogue/items"] = {"post": {"tags": tag, "operationId": "addCpPrice", "x-opes-product": prod, "security": sec, "description": who + "PROPOSES ONE new price version (maker-checker, D1100: a different platform_admin approves it; insert-only, a change is a later effectiveFrom). Audited (CONFIG_UPDATED). 409 when the item already has a version with that date.",
        "requestBody": jbody("CpPriceRequest"), "responses": {**jok("202", "Proposed as a draft", ref("CpChange")), "400": pr, "403": pr, "409": pr, "default": pr}}}
    paths[base + "/price-catalogue/export"] = {"get": {"tags": tag, "operationId": "exportCpPriceList", "x-opes-product": prod, "security": sec, "description": who + "Every catalogue version and per-tenant override as CSV in the import format. Audited.",
        "responses": {"200": {"description": "CSV", "content": {"text/csv": {"schema": s_("string")}}}, "403": pr, "default": pr}}}
    paths[base + "/price-catalogue/import"] = {"post": {"tags": tag, "operationId": "importCpPriceList", "x-opes-product": prod, "security": sec, "description": who + "Dry run (dryRun=true: per-row reasons, nothing written) or apply (all or nothing, idempotent, every created version audited).",
        "requestBody": jbody("CpPriceCsvRequest"), "responses": {**jok("200", "Result", ref("CpPriceImportResult")), "400": pr, "403": pr, "default": pr}}}
    paths[base + "/price-readiness"] = {"get": {"tags": tag, "operationId": "getCpPriceReadiness", "x-opes-product": prod, "security": sec, "description": who + "Platform items used or metered by a live tenant that have no usable price (UNPRICED).",
        "responses": {**jok("200", "Readiness", ref("CpPriceReadiness")), "403": pr, "default": pr}}}
    paths[base + "/tenants/{id}/price-overrides"] = {
        "get": {"tags": tag, "operationId": "listCpTenantPriceOverrides", "x-opes-product": prod, "security": sec, "description": who + "Every override version of ONE tenant.", "parameters": [pid],
                "responses": {**jok("200", "Overrides", arr(ref("CpPriceVersion"))), "400": pr, "403": pr, "404": pr, "default": pr}},
        "post": {"tags": tag, "operationId": "addCpTenantPriceOverride", "x-opes-product": prod, "security": sec, "description": who + "PROPOSES a custom price for ONE tenant (maker-checker, D1100); once a different platform_admin approves it, it beats the catalogue from its effective date. Needs a note (the reason). Insert-only; audited.", "parameters": [pid],
                 "requestBody": jbody("CpPriceRequest"), "responses": {**jok("202", "Proposed as a draft", ref("CpChange")), "400": pr, "403": pr, "404": pr, "409": pr, "default": pr}}}
    paths[base + "/tenants/{id}/items"] = {
        "get": {"tags": tag, "operationId": "listCpTenantItems", "x-opes-product": prod, "security": sec, "description": who + "Items assigned to ONE tenant (add-ons, support tier, storage, messaging, discounts ...), every version.", "parameters": [pid],
                "responses": {**jok("200", "Items", arr(ref("CpItemUse"))), "400": pr, "403": pr, "404": pr, "default": pr}},
        "post": {"tags": tag, "operationId": "addCpTenantItem", "x-opes-product": prod, "security": sec, "description": who + "Assigns an item to a tenant from a date (insert-only; quantity 0 ends it). Audited.", "parameters": [pid],
                 "requestBody": jbody("CpItemRequest"), "responses": {**jok("201", "Added", ref("CpItemUse")), "400": pr, "403": pr, "404": pr, "409": pr, "default": pr}}}
    cid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    paths[base + "/changes"] = {"get": {"tags": tag, "operationId": "listCpChanges", "x-opes-product": prod, "security": sec, "description": who + "The maker-checker inbox: proposed, approved and rejected commercial changes (catalogue prices, overrides, plan fees, trial campaigns, contract terms), newest first.",
        "parameters": [{"name": "status", "in": "query", "schema": s_("string", enum=["draft", "approved", "rejected"])}, {"name": "limit", "in": "query", "schema": s_("integer", default=50)}], "responses": {**jok("200", "Changes", arr(ref("CpChange"))), "400": pr, "403": pr, "default": pr}}}
    paths[base + "/changes/{id}"] = {"get": {"tags": tag, "operationId": "getCpChange", "x-opes-product": prod, "security": sec, "description": who, "parameters": [cid], "responses": {**jok("200", "Change", ref("CpChange")), "403": pr, "404": pr, "default": pr}}}
    paths[base + "/changes/{id}/approve"] = {"post": {"tags": tag, "operationId": "approveCpChange", "x-opes-product": prod, "security": sec, "description": who + "A DIFFERENT platform_admin than the proposer (409 SEPARATION_OF_DUTIES otherwise; the database refuses it too). Applies the change in the same transaction (the cp_apply_* functions refuse to write without such a draft); a plan fee is band-checked again (422). 409 when already decided or the version exists. Audited.",
        "parameters": [cid], "requestBody": {"required": False, "content": {"application/json": {"schema": ref("CpDecisionRequest")}}}, "responses": {**jok("200", "Approved and applied", ref("CpChange")), "400": pr, "403": pr, "404": pr, "409": pr, "422": pr, "default": pr}}}
    paths[base + "/changes/{id}/reject"] = {"post": {"tags": tag, "operationId": "rejectCpChange", "x-opes-product": prod, "security": sec, "description": who + "Not the proposer (409 SEPARATION_OF_DUTIES). A reason is required. Audited.",
        "parameters": [cid], "requestBody": jbody("CpDecisionRequest"), "responses": {**jok("200", "Rejected", ref("CpChange")), "400": pr, "403": pr, "404": pr, "409": pr, "default": pr}}}
    paths[base + "/trial-campaigns"] = {
        "get": {"tags": tag, "operationId": "listCpTrialCampaigns", "x-opes-product": prod, "security": sec, "description": who + "Approved trial-campaign versions (free-trial eligibility, dates, duration, credit, conversion terms). Empty until configured: nothing is seeded.", "responses": {**jok("200", "Campaigns", arr(ref("CpTrialCampaign"))), "403": pr, "default": pr}},
        "post": {"tags": tag, "operationId": "proposeCpTrialCampaign", "x-opes-product": prod, "security": sec, "description": who + "PROPOSES one campaign version (insert-only; a later effectiveFrom changes it, active=false retires it); a different platform_admin approves. Nothing is defaulted.",
                 "requestBody": jbody("CpTrialCampaignRequest"), "responses": {**jok("202", "Proposed as a draft", ref("CpChange")), "400": pr, "403": pr, "404": pr, "default": pr}}}
    paths[base + "/tenants/{id}/contract-terms"] = {
        "get": {"tags": tag, "operationId": "listCpContractTerms", "x-opes-product": prod, "security": sec, "description": who + "Approved contract-term versions of ONE tenant (billing cycle, grace period, what follows it). Empty = UNCONFIGURED.", "parameters": [pid], "responses": {**jok("200", "Terms", arr(ref("CpContractTerms"))), "400": pr, "403": pr, "default": pr}},
        "post": {"tags": tag, "operationId": "proposeCpContractTerms", "x-opes-product": prod, "security": sec, "description": who + "PROPOSES one version of a clinic's contract terms (insert-only); a different platform_admin approves. Emergency care is never blocked by any value.", "parameters": [pid],
                 "requestBody": jbody("CpContractTermsRequest"), "responses": {**jok("202", "Proposed as a draft", ref("CpChange")), "400": pr, "403": pr, "404": pr, "default": pr}}}


def typed_platform_ops_6n(paths, schemas):
    """Pass 6N (D350-D352): per-tenant usage (existing metering only) and tenant health for the platform administrator. Product 'platform' (no API key access).
    Flag api.platform_admin on the caller's tenant (default OFF => 404), then the platform_admin role (403). Ids, counts and times only: no PHI."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    schemas["CpUsageItem"] = {"type": "object", "required": ["month", "source", "module", "count"], "properties": {
        "month": s_("string", pattern="^[0-9]{4}-[0-9]{2}$", description="UTC month"),
        "source": s_("string", enum=["api_calls", "domain_events"], description="api_calls = API usage metering (D114) per API product; domain_events = transactional outbox events per module"),
        "module": s_("string", description="API product id ('unattributed' when none) or the module prefix of the event type"), "count": s_("integer", format="int64")}}
    schemas["CpTenantUsage"] = {"type": "object", "required": ["tenantId", "from", "to", "items"], "properties": {"tenantId": s_("string"), "from": s_("string"), "to": s_("string"),
        "items": {"type": "array", "items": ref("CpUsageItem")}}}
    schemas["CpChainCheck"] = {"type": "object", "required": ["chain"], "description": "Last scheduled audit-chain verification; null fields = never verified.", "properties": {
        "chain": s_("string", enum=["tenant", "platform"]), "outcome": nul("string", enum=["intact", "broken", "error", None]), "intact": nul("boolean"),
        "entriesChecked": nul("integer", format="int64"), "firstBrokenSeq": nul("integer", format="int64"), "verifiedAt": nul("string", format="date-time")}}
    schemas["CpTenantHealth"] = {"type": "object", "required": ["tenantId", "outboxUnpublished", "auditChains"], "properties": {"tenantId": s_("string"),
        "lastSyncPushAt": nul("string", format="date-time"), "outboxUnpublished": s_("integer", format="int64"), "outboxOldestUnpublishedAt": nul("string", format="date-time"),
        "outboxOldestUnpublishedAgeSeconds": nul("integer", format="int64"), "auditChains": {"type": "array", "items": ref("CpChainCheck")}}}
    pr = {"$ref": "#/components/responses/Problem"}
    tag, prod, sec = ["platform"], "platform", [{"bearerAuth": []}]
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    ym = lambda n, d: {"name": n, "in": "query", "required": False, "schema": s_("string", pattern="^[0-9]{4}-[0-9]{2}$"), "description": d}
    who = "platform_admin only. "
    base = "/api/v1/platform/control-plane/tenants/{id}"
    paths[base + "/usage"] = {"get": {"tags": tag, "operationId": "getCpTenantUsage", "x-opes-product": prod, "security": sec,
        "description": who + "Counts per month per module of ONE tenant from existing metering (API calls, domain events); inclusive months, at most 24; default the current month. No PHI.",
        "parameters": [pid, ym("from", "First month YYYY-MM (inclusive)"), ym("to", "Last month YYYY-MM (inclusive)")],
        "responses": {**jok("200", "Usage", ref("CpTenantUsage")), "400": pr, "403": pr, "404": pr, "default": pr}}}
    paths[base + "/health"] = {"get": {"tags": tag, "operationId": "getCpTenantHealth", "x-opes-product": prod, "security": sec,
        "description": who + "Last sync push, outbox backlog and the last scheduled audit-chain verification per chain. Ids, counts and times only.",
        "parameters": [pid], "responses": {**jok("200", "Health", ref("CpTenantHealth")), "403": pr, "404": pr, "default": pr}}}

# Pass 11a group C (D524-D535): specialty clinic modules on the shared form-record engine. key -> (title, blueprint form codes, facility-level codes)
SPECIALTY_11A_C = {
    "ent": ("Module 27 ENT & audiology (blueprint 2.23)", ["pure_tone_audiogram_tympanometry", "nasal_endoscopy_laryngoscopy", "hearing_aid_fitting"], []),
    "ophthalmology": ("Module 26 ophthalmology & optometry (blueprint 2.23)", ["visual_acuity_refraction", "intraocular_pressure_log", "slit_lamp_exam", "eyeglass_contact_lens_prescription", "cataract_surgery_biometry"], []),
    "dental": ("Module 25 dental & oral health (blueprint 2.22)", ["odontogram", "periodontal_chart", "endodontic_treatment", "dental_lab_work_order", "orthodontic_treatment_plan"], []),
    "oncology": ("Module 28 oncology, chemotherapy & radiation oncology (blueprint 2.19 and the radiation-oncology forms of 2.14)", ["tnm_staging", "tumour_board_case_summary", "bsa_chemotherapy_dosing_administration", "chemotherapy_toxicity_grading_ctcae", "chemotherapy_spill_cleanup_checklist", "radiation_therapy_dosimetry_plan", "radiotherapy_daily_treatment_record"], ["chemotherapy_spill_cleanup_checklist"]),
}


def typed_11a_c(paths, schemas, tags):
    """Pass 11a group C: specialty clinic form records (D524-D535). Each module: flag api.<key> (default OFF => 404), tag <key>, product specialty-programs.
    The blueprint names the forms but lists no fields: a record holds the form code, notes and a JSON-object answers payload validated for shape only. No clinical rule is defined."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    pr = {"$ref": "#/components/responses/Problem"}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("string"), "description": "Record version (optimistic concurrency); 412 when stale"}
    prod = "specialty-programs"
    schemas["SpecialtyTypeCount"] = {"type": "object", "required": ["formType", "count"], "properties": {"formType": s_("string"), "count": s_("integer", format="int64")}}
    schemas["SpecialtyActivityReport"] = {"type": "object", "required": ["from", "to", "byFormType", "distinctPatients"],
        "description": "Blueprint staff report 'patients seen, procedures or sessions completed': record counts per form and distinct patients, in the caller's facility scope. Counts only.",
        "properties": {"from": s_("string", format="date"), "to": s_("string", format="date"), "byFormType": {"type": "array", "items": ref("SpecialtyTypeCount")}, "distinctPatients": s_("integer", format="int64")}}
    for key, (title, codes, facility_codes) in SPECIALTY_11A_C.items():
        tags.append({"name": key})
        P = "".join(w.capitalize() for w in key.split("_"))
        req, rev, rec, page = f"{P}FormRequest", f"{P}FormRevision", f"{P}FormRecord", f"{P}FormRecordPage"
        answers = s_("object", additionalProperties=True, description="Form answers; validated for shape only (a JSON object, at most 65536 characters). The blueprint lists no fields for this form.")
        regimen = {"regimenId": nul("string", description="Id of an ACTIVE entry of the clinic-configured regimen catalogue (empty by default); a reference only, nothing is computed from it")} if key == "oncology" else {}
        schemas[req] = {"type": "object", "required": ["formType"], "properties": {
            "patientId": nul("string", description="Required except for facility-level forms" + (f" ({', '.join(facility_codes)})" if facility_codes else "")),
            "facilityId": nul("string", description="Facility-level forms only; patient forms take the patient's facility"),
            "formType": s_("string", enum=codes), "notes": nul("string", maxLength=4000), "answers": answers, **regimen}}
        schemas[rev] = {"type": "object", "description": "Full replace of notes and answers; the form code and patient never change.", "properties": {"notes": nul("string", maxLength=4000), "answers": answers, **regimen}}
        schemas[rec] = {"type": "object", "required": ["id", "formType", "answers", "recordedBy", "recordedAt", "version"], "properties": {
            "id": s_("string"), "facilityId": nul("string"), "patientId": nul("string"), "formType": s_("string", enum=codes), "notes": nul("string"), "answers": s_("object", additionalProperties=True),
            **({"regimenId": nul("string")} if key == "oncology" else {"regimenId": nul("string", description="Always null for this module")}),
            "recordedBy": s_("string"), "recordedAt": s_("string", format="date-time"), "updatedBy": s_("string"), "updatedAt": s_("string", format="date-time"), "version": s_("integer", format="int64")}}
        schemas[page] = {"type": "object", "required": ["items"], "properties": {"items": {"type": "array", "items": ref(rec)}, "nextCursor": nul("string")}}
        base = f"/api/v1/specialties/{key}"
        tag = [key]
        who = f"{title}; flag api.{key}. "
        paths[base + "/records"] = {
            "get": {"tags": tag, "operationId": f"list{P}FormRecords", "x-opes-product": prod, "description": who + "admin|clinician; newest first, in the caller's facility scope.",
                    "parameters": [{"name": "patientId", "in": "query", "schema": s_("string")}, {"name": "formType", "in": "query", "schema": s_("string", enum=codes)}] + cl,
                    "responses": {**jok("200", "Page", ref(page)), "400": pr, "403": pr, "404": pr, "default": pr}},
            "post": {"tags": tag, "operationId": f"create{P}FormRecord", "x-opes-product": prod, "description": who + "clinician. Emits specialties." + key + ".record_created (ids only); audited CREATE_ENCOUNTER for patient forms.",
                     "parameters": [idp], "requestBody": jbody(req), "responses": {**jok("201", "Created", ref(rec)), "400": pr, "403": pr, "404": pr, "409": pr, "default": pr}}}
        paths[base + "/records/{id}"] = {
            "get": {"tags": tag, "operationId": f"get{P}FormRecord", "x-opes-product": prod, "description": who + "admin|clinician.", "parameters": [pid],
                    "responses": {**jok("200", "OK", ref(rec)), "403": pr, "404": pr, "default": pr}},
            "put": {"tags": tag, "operationId": f"update{P}FormRecord", "x-opes-product": prod, "description": who + "clinician. Revises notes and answers; emits specialties." + key + ".record_updated. Records are never deleted.",
                    "parameters": [pid, ifm], "requestBody": jbody(rev), "responses": {**jok("200", "Updated", ref(rec)), "400": pr, "403": pr, "404": pr, "412": pr, "default": pr}}}
        paths[base + "/reports/activity"] = {"get": {"tags": tag, "operationId": f"get{P}ActivityReport", "x-opes-product": prod, "description": who + "admin|clinician. Inclusive dates (UTC), at most 366 days.",
            "parameters": [{"name": "from", "in": "query", "required": True, "schema": s_("string", format="date")}, {"name": "to", "in": "query", "required": True, "schema": s_("string", format="date")}],
            "responses": {**jok("200", "Report", ref("SpecialtyActivityReport")), "400": pr, "403": pr, "404": pr, "default": pr}}}
        if key == "oncology":
            schemas["OncologyRegimenRequest"] = {"type": "object", "required": ["name"], "description": "A clinic-written catalogue entry: a name and free description only (no drug, dose, cycle or BSA field; nothing is computed).",
                "properties": {"name": s_("string", minLength=1, maxLength=200), "description": nul("string", maxLength=4000), "active": nul("boolean", description="Default true on create; omitted on update keeps the current value")}}
            schemas["OncologyRegimen"] = {"type": "object", "required": ["id", "name", "active", "version"], "properties": {"id": s_("string"), "name": s_("string"), "description": nul("string"), "active": s_("boolean"),
                "createdBy": s_("string"), "createdAt": s_("string", format="date-time"), "updatedBy": s_("string"), "updatedAt": s_("string", format="date-time"), "version": s_("integer", format="int64")}}
            schemas["OncologyRegimenPage"] = {"type": "object", "required": ["items"], "properties": {"items": {"type": "array", "items": ref("OncologyRegimen")}, "nextCursor": nul("string")}}
            rw = who + "CLINICAL-RISK: the clinic's own regimen catalogue, EMPTY by default (nothing is seeded). "
            paths[base + "/regimens"] = {
                "get": {"tags": tag, "operationId": "listOncologyRegimens", "x-opes-product": prod, "description": rw + "admin|clinician.", "parameters": [{"name": "active", "in": "query", "schema": s_("boolean")}] + cl,
                        "responses": {**jok("200", "Page", ref("OncologyRegimenPage")), "400": pr, "403": pr, "404": pr, "default": pr}},
                "post": {"tags": tag, "operationId": "createOncologyRegimen", "x-opes-product": prod, "description": rw + "admin. Audited UPDATE_SYSTEM_CONFIG; emits specialties.oncology.regimen_created.",
                         "parameters": [idp], "requestBody": jbody("OncologyRegimenRequest"), "responses": {**jok("201", "Created", ref("OncologyRegimen")), "400": pr, "403": pr, "404": pr, "409": pr, "default": pr}}}
            paths[base + "/regimens/{id}"] = {
                "get": {"tags": tag, "operationId": "getOncologyRegimen", "x-opes-product": prod, "description": rw + "admin|clinician.", "parameters": [pid],
                        "responses": {**jok("200", "OK", ref("OncologyRegimen")), "403": pr, "404": pr, "default": pr}},
                "put": {"tags": tag, "operationId": "updateOncologyRegimen", "x-opes-product": prod, "description": rw + "admin. Renames, re-describes or (de)activates; never deleted. Audited UPDATE_SYSTEM_CONFIG.",
                        "parameters": [pid, ifm], "requestBody": jbody("OncologyRegimenRequest"), "responses": {**jok("200", "Updated", ref("OncologyRegimen")), "400": pr, "403": pr, "404": pr, "412": pr, "default": pr}}}
CLINIC_FORMS_11A_D = [
    # (tag/module key, url segment, operation stem, form types, facility-level types, restricted {type: roles}, description)
    ("rehabilitation", "rehabilitation", "Rehabilitation", ["rom_muscle_strength_chart", "functional_independence_measure", "rehabilitation_progress", "limb_measurement_casting",
        "prosthetic_fitting_delivery_signoff", "speech_language_assessment", "occupational_therapy_assessment"], [], {},
     "Module 33 rehabilitation and physiotherapy (blueprint 2.25; nutrition forms are module 34). No ROM, strength or FIM score is computed."),
    ("neurology", "neurology", "Neurology", ["eeg_interpretation", "emg_nerve_conduction", "polysomnography_cpap_titration", "epworth_sleepiness_scale", "insomnia_severity_index",
        "nihss", "seizure_chart", "family_pedigree_chart", "genetic_counselling_wgs_consent"], [], {},
     "Module 31 neurology, sleep medicine and genetics (blueprint 2.20). No scale total (Epworth, ISI, NIHSS) is computed."),
    ("cardiology", "cardiology", "Cardiology", ["anticoagulation_inr_monitoring", "cardiac_rehabilitation_session"], [], {},
     "Module 30 cardiology and pulmonology clinic follow-up (blueprint 2.16). Procedures and functional tests (ECG, echo, spirometry, catheterisation) belong to module 15. No INR range or dose rule."),
    ("nephrology", "nephrology", "Nephrology", ["dialysis_session_flow_sheet", "vascular_access_log", "dialysis_water_quality_log", "uroflowmetry_post_void_residual",
        "urinary_catheter_cauti_bundle", "kidney_transplant_compatibility_checklist", "post_transplant_follow_up"], ["dialysis_water_quality_log"], {},
     "Module 29 nephrology, urology and dialysis (blueprint 2.18; transplant forms as plain records). dialysis_water_quality_log is facility-level: facilityId, no patientId."),
    ("behavioural_health", "behavioural-health", "BehaviouralHealth", ["psychiatric_intake_evaluation", "standardised_rating_scale", "suicide_risk_assessment",
        "group_therapy_attendance_note", "segregated_psychotherapy_note", "involuntary_admission_detention", "mental_state_examination", "safety_plan"], [],
     {"segregated_psychotherapy_note": ["clinician"]},
     "Module 32 behavioural health and psychiatry (blueprint 2.21). CONFIDENTIAL: platform staff never read; segregated_psychotherapy_note is clinician-only and omitted from other roles' lists. No rating-scale total or risk level is computed."),
]


def typed_11a_d(paths, schemas):
    """Pass 11a group D (D536-D541): specialty clinic forms of modules 29-33 under /api/v1/specialties/<module>. The blueprint names the forms but
    lists no fields: a record = form type + notes + an answers JSON object validated for shape only. Flag api.<module> (default OFF => 404),
    then the role (placeholder, D37): write = clinician, read = admin|clinician. Events carry ids only."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    pr = {"$ref": "#/components/responses/Problem"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("string"), "description": "Record version (optimistic concurrency)"}
    answers = {"type": "object", "additionalProperties": True, "description": "Form answers as entered; validated for shape only (object, at most 8 levels, 64 KiB). Never interpreted or scored."}
    for tag, seg, stem, types, fac, restricted, desc in CLINIC_FORMS_11A_D:
        n = stem + "Form"
        schemas[n + "Request"] = {"type": "object", "required": ["formType"], "properties": {
            "formType": s_("string", enum=types), "patientId": nul("string", description="Required, except for facility-level forms (" + (", ".join(fac) or "none") + ")"),
            "facilityId": nul("string", description="Only for facility-level forms; otherwise the patient's facility is used"),
            "notes": nul("string", maxLength=10000), "answers": answers}}
        schemas[n + "UpdateRequest"] = {"type": "object", "properties": {"notes": nul("string", maxLength=10000), "answers": answers},
                                        "description": "Replaces notes and answers; form type, patient and facility never change."}
        schemas[n] = {"type": "object", "required": ["id", "formType", "answers", "createdBy", "createdAt", "updatedBy", "updatedAt", "version"], "properties": {
            "id": s_("string"), "facilityId": nul("string"), "patientId": nul("string"), "formType": s_("string", enum=types), "notes": nul("string"), "answers": answers,
            "createdBy": s_("string"), "createdAt": s_("string", format="date-time"), "updatedBy": s_("string"), "updatedAt": s_("string", format="date-time"),
            "version": s_("integer", format="int64")}}
        schemas[n + "Page"] = {"type": "object", "required": ["items"], "properties": {"items": {"type": "array", "items": ref(n)}, "nextCursor": nul("string")}}
        schemas[n + "Counts"] = {"type": "object", "required": ["from", "to", "items"], "properties": {"from": s_("string", format="date-time"), "to": s_("string", format="date-time"),
            "items": {"type": "array", "items": {"type": "object", "required": ["formType", "count"], "properties": {"formType": s_("string", enum=types), "count": s_("integer", format="int64")}}}}}
        t, prod, base = [tag], "specialty-programs", "/api/v1/specialties/" + seg
        extra = (" Restricted reads: " + ", ".join(k + " = " + "|".join(v) for k, v in restricted.items()) + ".") if restricted else ""
        paths[base + "/records"] = {
            "get": {"tags": t, "operationId": "list" + stem + "Forms", "x-opes-product": prod, "description": desc + extra + " admin|clinician.",
                    "parameters": [{"name": "patientId", "in": "query", "schema": s_("string")}, {"name": "formType", "in": "query", "schema": s_("string", enum=types)},
                                   {"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}],
                    "responses": {**jok("200", "Page", ref(n + "Page")), "400": pr, "403": pr, "404": pr, "default": pr}},
            "post": {"tags": t, "operationId": "create" + stem + "Form", "x-opes-product": prod, "description": desc + " Clinician only (placeholder). Audited CREATE_ENCOUNTER.",
                     "parameters": [idp], "requestBody": jbody(n + "Request"),
                     "responses": {**jok("201", "Recorded", ref(n)), "400": pr, "403": pr, "404": pr, "409": pr, "default": pr}}}
        paths[base + "/records/{id}"] = {
            "get": {"tags": t, "operationId": "get" + stem + "Form", "x-opes-product": prod, "description": "admin|clinician." + extra, "parameters": [pid],
                    "responses": {**jok("200", "OK", ref(n)), "403": pr, "404": pr, "default": pr}},
            "put": {"tags": t, "operationId": "update" + stem + "Form", "x-opes-product": prod, "description": "Clinician only (placeholder). Optimistic: If-Match = current version.",
                    "parameters": [pid, ifm], "requestBody": jbody(n + "UpdateRequest"),
                    "responses": {**jok("200", "Updated", ref(n)), "400": pr, "403": pr, "404": pr, "412": pr, "default": pr}}}
        paths[base + "/reports/record-counts"] = {"get": {"tags": t, "operationId": "count" + stem + "Forms", "x-opes-product": prod,
            "description": "Blueprint specialist report 'sessions completed': records per form type created in [from, to). Counts only, no PHI. admin|clinician.",
            "parameters": [{"name": "from", "in": "query", "required": True, "schema": s_("string", format="date-time")},
                           {"name": "to", "in": "query", "required": True, "schema": s_("string", format="date-time")}],
            "responses": {**jok("200", "Counts", ref(n + "Counts")), "400": pr, "403": pr, "404": pr, "default": pr}}}
# D600: operational registers (blueprint modules 64, 65, 66, 67, 68, 69, 72, 73): (flag/tag key, URL segment, API product, operationId stem)
REGISTERS = [
    ("medical_waste", "medical-waste", "resource-scheduling", "MedicalWaste"),
    ("facility_preparedness", "facility-preparedness", "resource-scheduling", "FacilityPreparedness"),
    ("staff_learning", "staff-learning", "hr-payroll", "StaffLearning"),
    ("medical_education", "medical-education", "hr-payroll", "MedicalEducation"),
    ("patient_transport", "patient-transport", "resource-scheduling", "PatientTransport"),
    ("ambulance_fleet", "ambulance-fleet", "resource-scheduling", "AmbulanceFleet"),
    ("mortuary", "mortuary", "clinical-records", "Mortuary"),
    ("visitor_security", "visitor-security", "resource-scheduling", "VisitorSecurity"),
]


def typed_op_registers(paths, schemas):
    """Configurable operational registers (D600). One contract shape, eleven operations per module; flag api.<module> (default OFF)."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    num = {"type": "number"}
    schemas["RegisterField"] = {"type": "object", "required": ["name", "type"], "properties": {"name": s_("string", pattern="^[a-zA-Z][a-zA-Z0-9_]{0,39}$"),
        "type": s_("string", enum=["text", "number", "date", "boolean", "choice"]), "required": s_("boolean", default=False), "choices": arr(s_("string"))}}
    item_props = {"code": s_("string", pattern="^[a-z0-9][a-z0-9_-]{0,59}$"), "name": s_("string", minLength=1, maxLength=200), "active": s_("boolean", default=True),
        "flow": arr(s_("string")), "fields": arr(ref("RegisterField")), "minValue": nul("number"), "maxValue": nul("number"), "requiresReleaseCheck": s_("boolean", default=False)}
    schemas["RegisterTypeRequest"] = {"type": "object", "required": ["code", "name"], "properties": {**item_props, "version": nul("integer", format="int64", description="Required on update (optimistic concurrency)")},
        "description": "A clinic-defined record type. flow = an ordered subset of the module's blueprint states (default: all). minValue/maxValue = optional limits on a record's quantity; none is seeded."}
    schemas["RegisterType"] = {"type": "object", "required": ["id", "code", "name", "active", "flow", "fields", "version"], "properties": {"id": s_("string"), **item_props, "version": s_("integer", format="int64"),
        "createdAt": s_("string", format="date-time")}}
    schemas["RegisterTypePage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("RegisterType")), "nextCursor": nul("string")}}
    rec_in = {"title": s_("string", minLength=1, maxLength=300), "subjectRef": nul("string", maxLength=200), "occurredAt": nul("string", format="date-time", description="Defaults to now"),
              "quantity": nul("number"), "unit": nul("string", maxLength=30, description="Required with a quantity"),
              "payload": {"type": "object", "additionalProperties": True, "description": "Form content; keys and types must match the record type's field definitions"}}
    schemas["RegisterRecordRequest"] = {"type": "object", "required": ["kind", "title"], "properties": {"facilityId": nul("string"), "kind": s_("string", description="Code of an active record type"), **rec_in,
        "linkedRecordId": nul("string", description="visitor_security only: the mortuary record a visitor exit is checked against")}}
    schemas["RegisterRecordUpdate"] = {"type": "object", "required": ["title", "version"], "properties": {**rec_in, "version": s_("integer", format="int64")}}
    schemas["RegisterTransitionRequest"] = {"type": "object", "required": ["to"], "properties": {"to": s_("string", description="A later state of the record type's flow; skipped states must be optional in the blueprint flow"), "note": nul("string", maxLength=500)}}
    schemas["RegisterRecord"] = {"type": "object", "required": ["id", "kind", "status", "title", "occurredAt", "payload", "flagged", "version"], "properties": {"id": s_("string"), "facilityId": nul("string"), "kind": s_("string"),
        "status": s_("string"), "title": s_("string"), "subjectRef": nul("string"), "occurredAt": s_("string", format="date-time"), "quantity": nul("number"), "unit": nul("string"),
        "payload": {"type": "object", "additionalProperties": True}, "flagged": s_("boolean", description="quantity is outside the limits configured on the record type"), "linkedRecordId": nul("string"),
        "createdAt": s_("string", format="date-time"), "updatedAt": s_("string", format="date-time"), "version": s_("integer", format="int64")}}
    schemas["RegisterRecordPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("RegisterRecord")), "nextCursor": nul("string")}}
    schemas["RegisterStatusEvent"] = {"type": "object", "required": ["toStatus", "at", "actor"], "properties": {"fromStatus": nul("string"), "toStatus": s_("string"), "at": s_("string", format="date-time"), "actor": s_("string"), "note": nul("string")}}
    schemas["RegisterHistory"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("RegisterStatusEvent"))}}
    schemas["RegisterSummary"] = {"type": "object", "required": ["module", "groups"], "properties": {"module": s_("string"), "groups": arr({"type": "object", "required": ["kind", "status", "count", "flaggedCount"], "properties": {
        "kind": s_("string"), "status": s_("string"), "unit": nul("string"), "count": s_("integer", format="int64"), "totalQuantity": nul("number", description="Plain sum of the recorded quantities in that unit"),
        "flaggedCount": s_("integer", format="int64")}})}}
    schemas["RegisterTimedRecord"] = {"type": "object", "required": ["recordId", "kind", "status", "occurredAt", "transitions"], "properties": {"recordId": s_("string"), "kind": s_("string"), "status": s_("string"),
        "occurredAt": s_("string", format="date-time"), "transitions": arr(ref("RegisterStatusEvent"))}}
    schemas["RegisterTimedRecordPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("RegisterTimedRecord")), "nextCursor": nul("string")}}
    bad = {"400": {"$ref": "#/components/responses/Problem"}}
    nf = {"404": {"$ref": "#/components/responses/Problem"}}
    forb = {"403": {"$ref": "#/components/responses/Problem"}, "409": {"$ref": "#/components/responses/Problem"}}
    err = {"default": {"$ref": "#/components/responses/Problem"}}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    q = lambda n, **k: {"name": n, "in": "query", "schema": s_("string", **k)}
    period = [q("from", format="date-time"), q("to", format="date-time")]
    for key, url, prod, stem in REGISTERS:
        base, tag = f"/api/v1/{url}", [key]
        op = lambda oid, desc=None, **k: {"tags": tag, "operationId": oid, "x-opes-product": prod, **({"description": desc} if desc else {}), **k}
        paths[base + "/catalogue"] = {
            "get": op("list" + stem + "Types", parameters=[{"name": "active", "in": "query", "schema": s_("boolean")}] + cl, responses={**jok("200", "Page", ref("RegisterTypePage")), **bad, **err}),
            "post": op("create" + stem + "Type", "Admin only (placeholder). Defines a record type of this module; nothing is seeded.", parameters=[idp], requestBody=jbody("RegisterTypeRequest"),
                       responses={**jok("201", "Created", ref("RegisterType")), **bad, **forb, **err})}
        paths[base + "/catalogue/{id}"] = {"put": op("update" + stem + "Type", "Admin only. The code never changes; the flow cannot change once records of the type exist.", parameters=[pid], requestBody=jbody("RegisterTypeRequest"),
                       responses={**jok("200", "Updated", ref("RegisterType")), **bad, **forb, **nf, **err})}
        paths[base + "/records"] = {
            "get": op("list" + stem + "Records", parameters=[q("kind"), q("status"), {"name": "flagged", "in": "query", "schema": s_("boolean")}, q("subjectRef")] + period + cl, responses={**jok("200", "Page", ref("RegisterRecordPage")), **bad, **err}),
            "post": op("create" + stem + "Record", "Admin or clinician (placeholder). Starts in the first state of the record type's flow.", parameters=[idp], requestBody=jbody("RegisterRecordRequest"),
                       responses={**jok("201", "Created", ref("RegisterRecord")), **bad, **forb, **nf, **err})}
        paths[base + "/records/{id}"] = {
            "get": op("get" + stem + "Record", parameters=[pid], responses={**jok("200", "OK", ref("RegisterRecord")), **nf, **err}),
            "put": op("update" + stem + "Record", "Replaces the editable content; refused once the last state of the flow is reached.", parameters=[pid], requestBody=jbody("RegisterRecordUpdate"),
                      responses={**jok("200", "Updated", ref("RegisterRecord")), **bad, **forb, **nf, **err})}
        paths[base + "/records/{id}/transitions"] = {"post": op("move" + stem + "Record", "Moves the record to a later state of its flow; the time and actor are kept in the history.", parameters=[pid], requestBody=jbody("RegisterTransitionRequest"),
                      responses={**jok("200", "Moved", ref("RegisterRecord")), **bad, **forb, **nf, **err})}
        paths[base + "/records/{id}/history"] = {"get": op("get" + stem + "RecordHistory", parameters=[pid], responses={**jok("200", "OK", ref("RegisterHistory")), **nf, **err})}
        paths[base + "/reports/summary"] = {"get": op("get" + stem + "Summary", "Counts per record type and state (plain sums of recorded quantities per unit); no formula.", parameters=period, responses={**jok("200", "OK", ref("RegisterSummary")), **bad, **err})}
        paths[base + "/reports/status-times"] = {"get": op("list" + stem + "StatusTimes", "Records of the period with the time of each state they passed through.", parameters=period + cl, responses={**jok("200", "Page", ref("RegisterTimedRecordPage")), **bad, **err})}


def typed_registers(paths, schemas):
    """Configurable blueprint register modules (D650, batch 11d). One identical 7-operation contract per module; flag api.<module> default OFF. Forms/states are the blueprint's; no field rules are invented."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    obj = {"type": "object", "additionalProperties": True}
    for mod, num, path, prod, forms in REGISTER_MODULES:
        P = "".join(w.capitalize() for w in mod.split("_"))
        fkeys = [f[0] for f in forms]
        sts = []
        for f in forms:
            for st in (f[1] or ["recorded"]):
                if st not in sts:
                    sts.append(st)
        schemas[P + "RecordRequest"] = {"type": "object", "required": ["formKey", "title"], "properties": {"formKey": s_("string", enum=fkeys), "facilityId": nul("string"), "title": s_("string", minLength=1, maxLength=200),
            "subjectRef": nul("string", maxLength=120, description="Free reference (e.g. a patient or resident number); not validated against another module"), "data": {**obj, "description": "The form's content as a JSON object (blueprint lists no fields)"}}}
        schemas[P + "RecordUpdate"] = {"type": "object", "required": ["expectedVersion"], "properties": {"expectedVersion": s_("integer", format="int64"), "title": nul("string"), "data": {**obj, "type": ["object", "null"]},
            "status": nul("string", enum=sts, description="Only the blueprint's next state for forms that have a flow; states cannot be skipped or reversed")}}
        schemas[P + "Record"] = {"type": "object", "required": ["id", "formKey", "title", "status", "version"], "properties": {"id": s_("string"), "formKey": s_("string", enum=fkeys), "facilityId": nul("string"), "title": s_("string"),
            "subjectRef": nul("string"), "data": obj, "status": s_("string", enum=sts), "createdBy": s_("string"), "createdAt": s_("string", format="date-time"), "updatedAt": s_("string", format="date-time"), "version": s_("integer", format="int64")}}
        schemas[P + "RecordPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref(P + "Record")), "nextCursor": nul("string")}}
        schemas[P + "CatalogueRequest"] = {"type": "object", "required": ["catalogueKey", "code", "labelEn"], "properties": {"catalogueKey": s_("string", minLength=1, maxLength=60), "code": s_("string", minLength=1, maxLength=60),
            "labelEn": s_("string", minLength=1), "labelFr": nul("string")}}
        schemas[P + "CatalogueEntry"] = {"type": "object", "required": ["id", "catalogueKey", "code", "labelEn", "active"], "properties": {"id": s_("string"), "catalogueKey": s_("string"), "code": s_("string"), "labelEn": s_("string"),
            "labelFr": nul("string"), "active": s_("boolean"), "createdAt": s_("string", format="date-time")}}
        schemas[P + "CataloguePage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref(P + "CatalogueEntry")), "nextCursor": nul("string")}}
        schemas[P + "Counts"] = {"type": "object", "required": ["module", "items"], "properties": {"module": s_("string"), "items": arr({"type": "object", "required": ["formKey", "status", "count"],
            "properties": {"formKey": s_("string"), "status": s_("string"), "count": s_("integer", format="int64")}})}}
        err = {"default": {"$ref": "#/components/responses/Problem"}}
        bad = {"400": {"$ref": "#/components/responses/Problem"}}
        nf = {"404": {"$ref": "#/components/responses/Problem"}}
        forb = {"403": {"$ref": "#/components/responses/Problem"}, "409": {"$ref": "#/components/responses/Problem"}}
        tag = [mod]
        idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
        pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
        cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
        base = "/api/v1/" + path
        paths[base + "/records"] = {
            "get": {"tags": tag, "operationId": "list" + P + "Records", "x-opes-product": prod, "parameters": [{"name": "formKey", "in": "query", "schema": s_("string", enum=fkeys)}, {"name": "status", "in": "query", "schema": s_("string", enum=sts)}] + cl,
                    "description": f"Blueprint module {num}. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).", "responses": {**jok("200", "Page", ref(P + "RecordPage")), **bad, **err}},
            "post": {"tags": tag, "operationId": "create" + P + "Record", "x-opes-product": prod, "description": "Admin or clinician (placeholder). Idempotent.", "parameters": [idp], "requestBody": jbody(P + "RecordRequest"),
                     "responses": {**jok("201", "Created", ref(P + "Record")), **bad, **forb, **err}}}
        paths[base + "/records/{id}"] = {
            "get": {"tags": tag, "operationId": "get" + P + "Record", "x-opes-product": prod, "parameters": [pid], "responses": {**jok("200", "OK", ref(P + "Record")), **nf, **err}},
            "patch": {"tags": tag, "operationId": "update" + P + "Record", "x-opes-product": prod, "description": "Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.", "parameters": [pid],
                      "requestBody": jbody(P + "RecordUpdate"), "responses": {**jok("200", "Updated", ref(P + "Record")), **bad, **forb, **nf, **err}}}
        paths[base + "/catalogue-entries"] = {
            "get": {"tags": tag, "operationId": "list" + P + "CatalogueEntries", "x-opes-product": prod, "description": "Clinic-configurable catalogue (nothing is seeded).", "parameters": [{"name": "catalogueKey", "in": "query", "schema": s_("string")}] + cl,
                    "responses": {**jok("200", "Page", ref(P + "CataloguePage")), **bad, **err}},
            "post": {"tags": tag, "operationId": "create" + P + "CatalogueEntry", "x-opes-product": prod, "description": "Admin only. A code is unique per catalogue (case-insensitive).", "parameters": [idp], "requestBody": jbody(P + "CatalogueRequest"),
                     "responses": {**jok("201", "Created", ref(P + "CatalogueEntry")), **bad, **forb, **err}}}
        paths[base + "/reports/counts"] = {"get": {"tags": tag, "operationId": "get" + P + "Counts", "x-opes-product": prod, "description": "Record counts per form and status (plain counts, no formulas).", "responses": {**jok("200", "Counts", ref(P + "Counts")), **err}}}


def typed_modules_c(paths, schemas):
    """Configurable blueprint register modules 34-63 (D550, batch 11b). One identical 7-operation contract per module; flag api.<module> default OFF. Forms/states are the blueprint's; no field rules are invented."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    obj = {"type": "object", "additionalProperties": True}
    for mod, num, path, prod, forms in MODULES_C:
        P = "".join(w.capitalize() for w in mod.split("_"))
        fkeys = [f[0] for f in forms]
        sts = []
        for f in forms:
            for st in (f[1] or ["recorded"]):
                if st not in sts:
                    sts.append(st)
        schemas[P + "RecordRequest"] = {"type": "object", "required": ["formKey", "title"], "properties": {"formKey": s_("string", enum=fkeys), "facilityId": nul("string"), "title": s_("string", minLength=1, maxLength=200),
            "subjectRef": nul("string", maxLength=120, description="Free reference (e.g. a patient or resident number); not validated against another module"), "data": {**obj, "description": "The form's content as a JSON object (blueprint lists no fields)"}}}
        schemas[P + "RecordUpdate"] = {"type": "object", "required": ["expectedVersion"], "properties": {"expectedVersion": s_("integer", format="int64"), "title": nul("string"), "data": {**obj, "type": ["object", "null"]},
            "status": nul("string", enum=sts, description="Only the blueprint's next state for forms that have a flow; states cannot be skipped or reversed")}}
        schemas[P + "Record"] = {"type": "object", "required": ["id", "formKey", "title", "status", "version"], "properties": {"id": s_("string"), "formKey": s_("string", enum=fkeys), "facilityId": nul("string"), "title": s_("string"),
            "subjectRef": nul("string"), "data": obj, "status": s_("string", enum=sts), "createdBy": s_("string"), "createdAt": s_("string", format="date-time"), "updatedAt": s_("string", format="date-time"), "version": s_("integer", format="int64")}}
        schemas[P + "RecordPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref(P + "Record")), "nextCursor": nul("string")}}
        schemas[P + "CatalogueRequest"] = {"type": "object", "required": ["catalogueKey", "code", "labelEn"], "properties": {"catalogueKey": s_("string", minLength=1, maxLength=60), "code": s_("string", minLength=1, maxLength=60),
            "labelEn": s_("string", minLength=1), "labelFr": nul("string")}}
        schemas[P + "CatalogueEntry"] = {"type": "object", "required": ["id", "catalogueKey", "code", "labelEn", "active"], "properties": {"id": s_("string"), "catalogueKey": s_("string"), "code": s_("string"), "labelEn": s_("string"),
            "labelFr": nul("string"), "active": s_("boolean"), "createdAt": s_("string", format="date-time")}}
        schemas[P + "CataloguePage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref(P + "CatalogueEntry")), "nextCursor": nul("string")}}
        schemas[P + "Counts"] = {"type": "object", "required": ["module", "items"], "properties": {"module": s_("string"), "items": arr({"type": "object", "required": ["formKey", "status", "count"],
            "properties": {"formKey": s_("string"), "status": s_("string"), "count": s_("integer", format="int64")}})}}
        err = {"default": {"$ref": "#/components/responses/Problem"}}
        bad = {"400": {"$ref": "#/components/responses/Problem"}}
        nf = {"404": {"$ref": "#/components/responses/Problem"}}
        forb = {"403": {"$ref": "#/components/responses/Problem"}, "409": {"$ref": "#/components/responses/Problem"}}
        tag = [mod]
        idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
        pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
        cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
        base = "/api/v1/" + path
        paths[base + "/records"] = {
            "get": {"tags": tag, "operationId": "list" + P + "Records", "x-opes-product": prod, "parameters": [{"name": "formKey", "in": "query", "schema": s_("string", enum=fkeys)}, {"name": "status", "in": "query", "schema": s_("string", enum=sts)}] + cl,
                    "description": f"Blueprint module {num}. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).", "responses": {**jok("200", "Page", ref(P + "RecordPage")), **bad, **err}},
            "post": {"tags": tag, "operationId": "create" + P + "Record", "x-opes-product": prod, "description": "Admin or clinician (placeholder). Idempotent.", "parameters": [idp], "requestBody": jbody(P + "RecordRequest"),
                     "responses": {**jok("201", "Created", ref(P + "Record")), **bad, **forb, **err}}}
        paths[base + "/records/{id}"] = {
            "get": {"tags": tag, "operationId": "get" + P + "Record", "x-opes-product": prod, "parameters": [pid], "responses": {**jok("200", "OK", ref(P + "Record")), **nf, **err}},
            "patch": {"tags": tag, "operationId": "update" + P + "Record", "x-opes-product": prod, "description": "Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.", "parameters": [pid],
                      "requestBody": jbody(P + "RecordUpdate"), "responses": {**jok("200", "Updated", ref(P + "Record")), **bad, **forb, **nf, **err}}}
        paths[base + "/catalogue-entries"] = {
            "get": {"tags": tag, "operationId": "list" + P + "CatalogueEntries", "x-opes-product": prod, "description": "Clinic-configurable catalogue (nothing is seeded).", "parameters": [{"name": "catalogueKey", "in": "query", "schema": s_("string")}] + cl,
                    "responses": {**jok("200", "Page", ref(P + "CataloguePage")), **bad, **err}},
            "post": {"tags": tag, "operationId": "create" + P + "CatalogueEntry", "x-opes-product": prod, "description": "Admin only. A code is unique per catalogue (case-insensitive).", "parameters": [idp], "requestBody": jbody(P + "CatalogueRequest"),
                     "responses": {**jok("201", "Created", ref(P + "CatalogueEntry")), **bad, **forb, **err}}}
        paths[base + "/reports/counts"] = {"get": {"tags": tag, "operationId": "get" + P + "Counts", "x-opes-product": prod, "description": "Record counts per form and status (plain counts, no formulas).", "responses": {**jok("200", "Counts", ref(P + "Counts")), **err}}}


def typed_desk_roles(paths, schemas):
    """Desk login roles (D760-D766): the bed check-in action (hospital_operations), pricing an unpriced invoice line (revenue_cycle) and the server-side dry run of the catalogue import.
    Also records, on the operations the five DESK roles may call, which desk role is allowed (docs only: the roles themselves live in the services and in the expected-roles table)."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    err = {"default": {"$ref": "#/components/responses/Problem"}}
    bad = {"400": {"$ref": "#/components/responses/Problem"}}
    nf = {"404": {"$ref": "#/components/responses/Problem"}}
    forb = {"403": {"$ref": "#/components/responses/Problem"}, "409": {"$ref": "#/components/responses/Problem"}}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    # 1. bed check-in
    schemas["BedAssignmentRequest"] = {"type": "object", "required": ["bedId"], "properties": {"bedId": s_("string", minLength=1, description="A bed of inpatient_acute; it must be available"), "wardId": nul("string", description="Optional: must be the ward the bed belongs to")}}
    schemas["BedAssignment"] = {"type": "object", "required": ["item", "admissionId", "bedId", "replay"], "properties": {"item": ref("WorkItem"), "admissionId": s_("string", description="The inpatient_acute admission this created"), "bedId": s_("string"), "wardId": nul("string"),
        "replay": s_("boolean", description="true when the same Idempotency-Key was already applied: nothing new was admitted")}}
    paths["/api/v1/hospital-operations/worklist-items/{id}/bed-assignment"] = {"post": {"tags": ["hospital_operations"], "operationId": "assignBedToAdmissionRequest", "x-opes-product": "clinical-records",
        "description": "CLINICAL-RISK (bed occupancy). Admin or clinician. Bed check-in: puts the patient of an OPEN admission-queue item (the doctor's admission order) in a bed through inpatient_acute's own admission (bed occupied, admission recorded, event and audit there; nothing duplicated) and marks the request done. Only admission requests; a done or cancelled request is refused. Idempotent on the Idempotency-Key.",
        "parameters": [pid, idp], "requestBody": jbody("BedAssignmentRequest"), "responses": {**jok("201", "Admitted to the bed", ref("BedAssignment")), **bad, **forb, **nf, **err}}}
    # 2. price an unpriced invoice line
    schemas["PriceLineRequest"] = {"type": "object", "required": ["unitPrice"], "properties": {"unitPrice": s_("integer", format="int64", minimum=1, description="Whole XAF per unit, supplied by the caller. The server never guesses or looks up a price.")}}
    schemas["PricedInvoiceLine"] = {"type": "object", "required": ["invoice", "position", "replay"], "properties": {"invoice": ref("Invoice"), "position": s_("integer", description="Index of the line in invoice.lines"), "replay": s_("boolean", description="true when the line was already priced at exactly this price: nothing changed")}}
    paths["/api/v1/revenue-cycle/invoices/{id}/lines/{position}/price"] = {"post": {"tags": ["revenue_cycle"], "operationId": "priceInvoiceLine", "x-opes-product": "billing-payments",
        "description": "CLINICAL-RISK (billing). Admin or cashier. Prices ONE unpriced charge line (the clinic had no tariff for it) of an open invoice (draft, unpaid or partial) at the unit price supplied; subtotal, total and balance are recalculated from the lines in whole XAF. Locks the invoice; a paid or void invoice is refused (400); a line that is already priced is refused (400), pricing it again at the SAME price is a replay (nothing changes), at another price is 409. Audited; the pricing (who, when, price) is stored insert-only.",
        "parameters": [pid, {"name": "position", "in": "path", "required": True, "description": "Index of the line in invoice.lines (0 based)", "schema": s_("string")}], "requestBody": jbody("PriceLineRequest"),
        "responses": {**jok("200", "Priced", ref("PricedInvoiceLine")), **bad, **forb, **nf, **err}}}
    # 3. server-side dry run of the catalogue import
    imp = schemas["CatalogueImportRequest"]
    imp["description"] = "Either items (JSON) or csv (header kind,code,name,tariffCode[,active]); at most 2000 rows. With dryRun=true nothing is written: the response carries the would-be counts."
    imp["properties"]["dryRun"] = nul("boolean", description="true = validate and count only: no row, no audit entry is written. Default false.")
    schemas["CatalogueImportReject"] = {"type": "object", "required": ["row", "reason"], "properties": {"row": s_("integer", description="1-based row of the file"), "reason": s_("string")}}
    res = schemas["CatalogueImportResult"]
    res["required"] = ["created", "updated", "unchanged", "dryRun", "rejected", "rejects", "rejectsTruncated"]
    res["properties"].update({"dryRun": s_("boolean"), "rejected": s_("integer", description="Dry run only: rows that would be refused (a real import fails whole on the first bad row, so it is always 0 there)"),
        "rejects": arr(ref("CatalogueImportReject")), "rejectsTruncated": s_("boolean", description="true when more than 50 rows were rejected (only the first 50 are listed)")})
    op = paths["/api/v1/revenue-cycle/catalogue-items/import"]["post"]
    op["description"] += " dryRun=true (D766): the same validation and the same created/updated/unchanged decision per row, but nothing is written and a bad row is counted as rejected (with row number and reason) instead of failing the file."
    # 4. which DESK role may call what (documentation of the expected-roles table)
    def note(path, method, text):
        o = paths[path][method]
        o["description"] = (o.get("description", "") + " " + text).strip()
    hb = "/api/v1/hospital-operations"
    note(hb + "/queues/{queue}", "get", "Desk roles (D760) see ONLY their own queue (triage_nurse: triage, pharmacist: pharmacy, cashier: cashier, lab_technician: lab, radiographer: imaging); another queue is 403.")
    note(hb + "/worklist-items/{id}", "get", "A desk role reads only an item of its own queue (403 otherwise).")
    note(hb + "/worklist-items/{id}/complete", "post", "Also triage_nurse, lab_technician and radiographer for items of their own queue only (the cashier queue closes when the bill is paid).")
    note(hb + "/worklist-items/{id}/dispense", "post", "Also the pharmacist (pharmacy items only).")
    note(hb + "/check-ins", "post", "Also the triage_nurse.")
    rb = "/api/v1/revenue-cycle"
    for path, method in [(rb + "/invoices", "get"), (rb + "/invoices/{id}", "get"), (rb + "/invoices/{id}/payments", "get"), (rb + "/payments", "get"), (rb + "/payments/{id}", "get")]:
        note(path, method, "Also the cashier (D760).")
    note(rb + "/invoices/{id}/payments", "post", "Also the cashier (D760); invoices are still created by an admin.")
    db = "/api/v1/diagnostics"
    for path, method in [(db + "/lab-orders", "get"), (db + "/lab-orders/{id}", "get"), (db + "/lab-orders/{id}/specimen", "post"), (db + "/lab-orders/{id}/results", "post")]:
        note(path, method, "Also the lab_technician (D760); a lab technician cannot order or cancel.")
    for path, method in [(db + "/radiology-studies", "get"), (db + "/radiology-studies/{id}", "get"), (db + "/radiology-studies/{id}/complete", "post")]:
        note(path, method, "Also the radiographer (D760); a radiographer cannot order.")


def typed_w1_gates(paths, schemas):
    """W1 (D1000-D1013): per-tenant clinical logic gates (default OFF, FEATURE_NOT_ENABLED), gated dosing suggestions (BR-008/BR-009) with the clinic's drug-identifier mapping, and gated NEWS2 (BR-003)
    with clinic-configurable escalation levels (empty = UNSET). Also records the additive changes to the triage and decision-support contract."""


def typed_tenant_flag_admin(paths, schemas):
    """Tenant api.<module> flag administration (D200-D204). Product 'platform' (no API key access). Flag api.platform_admin on the caller's tenant, then the platform_admin role."""
    s_ = lambda t, **k: {"type": t, **k}
    mods = ["patient_access", "outpatient_clinical", "orders_medication", "diagnostics", "inpatient_acute", "specialties", "public_health", "patient_engagement", "revenue_cycle",
            "hospital_operations", "workforce", "governance", "research_ctms", "analytics_ai", "platform_admin", "keys", "webhooks"] + ['data_master', 'clinical_media', 'health_information_mgmt', 'long_term_care', 'school_health', 'correctional_health', 'committees_policies', 'patient_relations', 'infection_control', 'medico_legal_roi', 'document_services', 'vigilance', 'analytics_bi'] + MODC_KEYS + ['anatomic_pathology', 'procedure_diagnostics', 'consent', 'clinician_inbox', 'ent', 'ophthalmology', 'dental', 'oncology', 'rehabilitation', 'neurology', 'cardiology', 'nephrology', 'behavioural_health', 'blood_bank', 'emergency', 'theatre', 'neonatal']
    schemas["CpFlagState"] = {"type": "object", "required": ["module", "enabled", "explicit"], "properties": {"module": s_("string", enum=mods), "enabled": s_("boolean"),
        "explicit": s_("boolean", description="false = no row (default OFF)")}}
    schemas["CpTenantFlags"] = {"type": "object", "required": ["tenantId", "flags"], "description": "Only the fixed module list; no arbitrary flag name is ever returned.",
        "properties": {"tenantId": s_("string"), "flags": {"type": "array", "items": {"$ref": "#/components/schemas/CpFlagState"}}}}
    schemas["CpFlagRequest"] = {"type": "object", "required": ["enabled"], "properties": {"enabled": s_("boolean")}}
    schemas["CpFlagResult"] = {"type": "object", "required": ["tenantId", "flag", "replayed"], "properties": {"tenantId": s_("string"), "flag": {"$ref": "#/components/schemas/CpFlagState"},
        "previous": {"anyOf": [{"$ref": "#/components/schemas/CpFlagState"}, {"type": "null"}], "description": "null on an idempotent replay"}, "replayed": s_("boolean")}}
    pr = {"$ref": "#/components/responses/Problem"}
    tag, prod, sec = ["platform"], "platform", [{"bearerAuth": []}]
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    pmod = {"name": "module", "in": "path", "required": True, "schema": s_("string", enum=mods)}
    who = "platform_admin only. "
    base = "/api/v1/platform/control-plane/tenants/{id}/api-flags"
    paths[base] = {"get": {"tags": tag, "operationId": "getCpTenantFlags", "x-opes-product": prod, "security": sec, "description": who + "Reads the api.<module> switches of ONE tenant (fixed module list).",
        "parameters": [pid], "responses": {**jok("200", "Flags", {"$ref": "#/components/schemas/CpTenantFlags"}), "403": pr, "404": pr, "default": pr}}}
    paths[base + "/{module}"] = {
        "put": {"tags": tag, "operationId": "setCpTenantFlag", "x-opes-product": prod, "security": sec,
                "description": who + "Sets api.<module> on or off for the tenant. Only the fixed module list. Audited in the platform chain (CONFIG_UPDATED: actor, tenant, flag, old and new value) in the same transaction.",
                "parameters": [pid, pmod, idp], "requestBody": jbody("CpFlagRequest"), "responses": {**jok("200", "Set", {"$ref": "#/components/schemas/CpFlagResult"}), "400": pr, "403": pr, "404": pr, "409": pr, "default": pr}},
        "delete": {"tags": tag, "operationId": "clearCpTenantFlag", "x-opes-product": prod, "security": sec,
                   "description": who + "Clears the flag (row removed, back to default OFF). Audited like a set.",
                   "parameters": [pid, pmod, idp], "responses": {**jok("200", "Cleared", {"$ref": "#/components/schemas/CpFlagResult"}), "400": pr, "403": pr, "404": pr, "409": pr, "default": pr}}}


def typed_pricing_config(paths, schemas):
    """Easy pricing configuration for a clinic (D801-D809) and statutory parameter sets as data (D800). No price, rate or ceiling is defined here: every value is configured by the clinic or the platform admin."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    pr = {"$ref": "#/components/responses/Problem"}
    kinds = ["medication", "lab_test", "imaging", "service", "bed", "package"]
    schemas["PricingCsvRequest"] = {"type": "object", "required": ["csv"], "properties": {"csv": s_("string", description="The CSV file content (header row required; at most 2000 rows)"),
        "dryRun": nul("boolean", description="true = validate and count only, nothing is written (no row, no audit entry). Default false.")}}
    schemas["PricingReject"] = {"type": "object", "required": ["row", "reason"], "properties": {"row": s_("integer", description="1-based data row of the file"), "reason": s_("string")}}
    schemas["PriceImportResult"] = {"type": "object", "required": ["dryRun", "created", "updated", "unchanged", "linked", "rejected", "rejects", "rejectsTruncated"], "properties": {
        "dryRun": s_("boolean"), "created": s_("integer", description="New tariffs"), "updated": s_("integer", description="Existing tariffs whose price or fields changed"), "unchanged": s_("integer"),
        "linked": s_("integer", description="Catalogue items newly linked to their tariff"), "rejected": s_("integer", description="Dry run only (a real import fails whole on the first bad row)"),
        "rejects": arr(ref("PricingReject")), "rejectsTruncated": s_("boolean")}}
    schemas["StarterImportResult"] = {"type": "object", "required": ["dryRun", "created", "unchanged", "rejected", "rejects", "rejectsTruncated", "itemsNeedingPrice"], "properties": {
        "dryRun": s_("boolean"), "created": s_("integer", description="New catalogue items, created with NO price"), "unchanged": s_("integer"), "rejected": s_("integer"), "rejects": arr(ref("PricingReject")),
        "rejectsTruncated": s_("boolean"), "itemsNeedingPrice": s_("integer", description="Items created by this call; they stay unpriced until the clinic prices them")}}
    schemas["PricingCategoryCount"] = {"type": "object", "required": ["category", "catalogued", "priced", "unpriced", "zeroPriced"], "properties": {"category": s_("string", enum=kinds), "catalogued": s_("integer"), "priced": s_("integer"),
        "unpriced": s_("integer", description="No tariff linked, or the linked tariff does not exist"), "zeroPriced": s_("integer", description="Linked tariff has price 0: confirm it is really free")}}
    schemas["PricingGap"] = {"type": "object", "required": ["category", "code", "name", "reason"], "properties": {"category": s_("string", enum=kinds), "code": s_("string"), "name": s_("string"),
        "reason": s_("string", enum=["NO_TARIFF_LINKED", "TARIFF_NOT_FOUND", "ZERO_PRICE"])}}
    schemas["PricingReadiness"] = {"type": "object", "required": ["ready", "catalogued", "unpricedItems", "zeroPricedItems", "unpricedInvoiceLines", "wardsWithoutBedPrice", "categories", "gaps", "gapsTruncated", "currencyConfigured", "taxConfigured"], "properties": {
        "ready": s_("boolean", description="true when something is catalogued and no item, ward category or posted invoice line is unpriced"), "catalogued": s_("integer"), "unpricedItems": s_("integer"), "zeroPricedItems": s_("integer"),
        "unpricedInvoiceLines": s_("integer", format="int64", description="Charge lines posted with no tariff and not yet priced by the cashier"), "wardsWithoutBedPrice": arr(s_("string", description="Ward category (e.g. icu) with no priced bed tariff")),
        "categories": arr(ref("PricingCategoryCount")), "gaps": arr(ref("PricingGap")), "gapsTruncated": s_("boolean", description="true when more than 500 gaps exist (only the first 500 are listed)"),
        "currencyConfigured": s_("boolean"), "taxConfigured": s_("boolean")}}
    schemas["PricingSettings"] = {"type": "object", "required": ["version"], "properties": {"currencyCode": nul("string"), "currencySymbol": nul("string"), "currencyDecimals": nul("integer", minimum=0, maximum=4), "taxLabel": nul("string"),
        "defaultTaxRateBp": nul("integer", minimum=0, maximum=10000, description="Basis points (100 = 1 %). Stored and shown; not applied to invoices automatically."), "updatedAt": nul("string"), "updatedBy": nul("string"), "version": s_("integer", format="int64")}}
    schemas["PricingSettingsRequest"] = {"type": "object", "description": "Full replace: an absent field clears it. Nothing is defaulted.", "properties": {"currencyCode": nul("string", pattern="^[A-Za-z]{3,8}$"), "currencySymbol": nul("string", maxLength=8),
        "currencyDecimals": nul("integer", minimum=0, maximum=4), "taxLabel": nul("string", maxLength=40), "defaultTaxRateBp": nul("integer", minimum=0, maximum=10000)}}
    tag, prod = ["revenue_cycle"], "billing-payments"
    base = "/api/v1/revenue-cycle/pricing"
    paths[base + "/readiness"] = {"get": {"tags": tag, "operationId": "getPricingReadiness", "x-opes-product": prod, "description": "Every catalogued item, ward category and posted invoice line that has no price, with counts per category and a ready flag. Read: admin, clinician, saas_admin.",
        "responses": {**jok("200", "Readiness", ref("PricingReadiness")), "403": pr, "default": pr}}}
    paths[base + "/export"] = {"get": {"tags": tag, "operationId": "exportPriceList", "x-opes-product": prod, "description": "The clinic's whole price list as CSV in the import format (header kind,code,name,tariffCode,category,standardPriceXaf,subsidizedPriceXaf,cnpsCoPayPercentage,isTaxExempt,ledgerAccountCode,ledgerAccountName). Unpriced items have blank price columns. Audited (EXPORT_DATA).",
        "responses": {"200": {"description": "CSV", "content": {"text/csv": {"schema": s_("string")}}}, "403": pr, "default": pr}}}
    paths[base + "/import"] = {"post": {"tags": tag, "operationId": "importPriceList", "x-opes-product": prod, "description": "Admin only. Upserts tariffs from CSV (standardPriceXaf required; tariffCode or code; optional kind, name, category, subsidizedPriceXaf, cnpsCoPayPercentage, isTaxExempt, ledgerAccountCode, ledgerAccountName). kind+code also links the catalogue item to the tariff. Whole XAF only. dryRun=true counts and lists per-row reasons; apply is all or nothing and idempotent; every change is audited and a price change writes the tariff journal entry.",
        "requestBody": jbody("PricingCsvRequest"), "responses": {**jok("200", "Result", ref("PriceImportResult")), "400": pr, "403": pr, "409": pr, "default": pr}}}
    paths[base + "/starter-template"] = {"post": {"tags": tag, "operationId": "importStarterTemplate", "x-opes-product": prod, "description": "Admin only. CSV of item NAMES only (header kind,name[,code]) into the catalogue with NO price; the clinic then fills the prices. A price column is refused. Idempotent.",
        "requestBody": jbody("PricingCsvRequest"), "responses": {**jok("200", "Result", ref("StarterImportResult")), "400": pr, "403": pr, "default": pr}}}
    paths[base + "/settings"] = {
        "get": {"tags": tag, "operationId": "getPricingSettings", "x-opes-product": prod, "description": "The clinic's currency display and default tax rate (all null until configured).", "responses": {**jok("200", "Settings", ref("PricingSettings")), "403": pr, "default": pr}},
        "put": {"tags": tag, "operationId": "setPricingSettings", "x-opes-product": prod, "description": "Admin only. Full replace; audited.", "requestBody": jbody("PricingSettingsRequest"), "responses": {**jok("200", "Updated", ref("PricingSettings")), "400": pr, "403": pr, "default": pr}}}
    # statutory parameter sets (platform admin; product platform, no API key access)
    schemas["CpStatutorySet"] = {"type": "object", "required": ["id", "code", "effectiveFrom", "status", "params", "sourceNote"], "properties": {"id": s_("integer", format="int64"), "code": s_("string", description="e.g. cm_payroll"),
        "effectiveFrom": s_("string", format="date"), "status": s_("string", enum=["unconfirmed", "confirmed"]), "params": s_("string", description="The JSON document of the set, as text"), "sourceNote": s_("string"),
        "createdAt": s_("string", format="date-time"), "createdBy": s_("string")}}
    schemas["CpStatutorySetRequest"] = {"type": "object", "required": ["code", "effectiveFrom", "params", "sourceNote"], "properties": {"code": s_("string", pattern="^[a-z][a-z0-9_]{1,39}$"), "effectiveFrom": s_("string", format="date"),
        "params": {"type": "object", "description": "The parameter document. For cm_payroll the keys are listed in docs/PRICING.md; a payroll set that does not parse completely is refused."},
        "status": s_("string", enum=["unconfirmed", "confirmed"], default="unconfirmed", description="confirmed only after a payroll expert confirmed the values"), "sourceNote": s_("string", minLength=1, maxLength=500, description="The legal source")}}
    ptag, pprod, sec = ["platform"], "platform", [{"bearerAuth": []}]
    cb = "/api/v1/platform/control-plane/statutory-parameters"
    paths[cb] = {
        "get": {"tags": ptag, "operationId": "listCpStatutoryParameters", "x-opes-product": pprod, "security": sec, "description": "platform_admin only. Versioned statutory parameter sets (law as data), newest first.",
                "parameters": [{"name": "code", "in": "query", "required": False, "schema": s_("string")}], "responses": {**jok("200", "Sets", arr(ref("CpStatutorySet"))), "403": pr, "default": pr}},
        "post": {"tags": ptag, "operationId": "addCpStatutoryParameterSet", "x-opes-product": pprod, "security": sec, "description": "platform_admin only. Adds a NEW set (insert-only; a correction is a later effective date). Role checked before the body. Audited (CONFIG_UPDATED).",
                 "requestBody": jbody("CpStatutorySetRequest"), "responses": {**jok("201", "Added", ref("CpStatutorySet")), "400": pr, "403": pr, "409": pr, "default": pr}}}


def typed_pricing(paths, schemas):
    """Configurable SaaS pricing (D360-D369): price band, cycle discounts, trial length, per-plan entitlements, invoice preview, tenant health. Product 'platform' (no API key access).
    No price, limit, discount or module set is defined here or shipped: all are owner-configured values."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    mods = ["patient_access", "outpatient_clinical", "orders_medication", "diagnostics", "inpatient_acute", "specialties", "public_health", "patient_engagement", "revenue_cycle",
            "hospital_operations", "workforce", "governance", "research_ctms", "analytics_ai", "platform_admin", "keys", "webhooks"] + ['data_master', 'clinical_media', 'health_information_mgmt', 'long_term_care', 'school_health', 'correctional_health', 'committees_policies', 'patient_relations', 'infection_control', 'medico_legal_roi', 'document_services', 'vigilance', 'analytics_bi'] + MODC_KEYS + ['anatomic_pathology', 'procedure_diagnostics', 'consent', 'clinician_inbox', 'ent', 'ophthalmology', 'dental', 'oncology', 'rehabilitation', 'neurology', 'cardiology', 'nephrology', 'behavioural_health', 'blood_bank', 'emergency', 'theatre', 'neonatal']
    cycles = ["monthly", "quarterly", "annual"]
    # additive changes to the D130 schemas: quarterly cycle, entitlements on the plan
    schemas["CpTenant"]["properties"]["billingCycle"] = nul("string", enum=cycles + [None])
    schemas["CpProvisionRequest"]["properties"]["billingCycle"] = nul("string", enum=cycles + [None])
    schemas["CpSubscriptionRequest"]["properties"]["billingCycle"] = nul("string", enum=cycles + [None])
    schemas["CpPlan"]["properties"].update({
        "maxBeds": nul("integer", minimum=0, description="null = unlimited (no limit configured)"),
        "maxActiveStaffUsers": nul("integer", minimum=0, description="null = unlimited"),
        "maxFacilities": nul("integer", minimum=0, description="null = unlimited"),
        "apiModules": arr(s_("string", enum=mods))})
    schemas["CpPlanEntitlementRequest"] = {"type": "object", "description": "Full replace. A null limit means unlimited; empty apiModules means none.", "properties": {
        "maxBeds": nul("integer", minimum=0), "maxActiveStaffUsers": nul("integer", minimum=0), "maxFacilities": nul("integer", minimum=0), "apiModules": arr(s_("string", enum=mods))}}
    schemas["CpPricingSettings"] = {"type": "object", "required": ["minMonthlyFeeXaf", "maxMonthlyFeeXaf", "quarterlyDiscountPct", "annualDiscountPct", "trialMonths"], "properties": {
        "minMonthlyFeeXaf": nul("integer", format="int64", minimum=0), "maxMonthlyFeeXaf": nul("integer", format="int64", minimum=0),
        "quarterlyDiscountPct": nul("integer", minimum=0, maximum=100), "annualDiscountPct": nul("integer", minimum=0, maximum=100), "trialMonths": nul("integer", minimum=0, maximum=24)}}   # null = UNCONFIGURED (W5, D1076)
    schemas["CpPricingView"] = {"type": "object", "required": ["settings"], "properties": {"settings": ref("CpPricingSettings"), "updatedAt": nul("string", format="date-time"), "updatedBy": nul("string"), "unconfigured": {"type": "array", "items": {"type": "string"}, "description": "Names of settings nobody has configured (UNCONFIGURED)."}}}
    schemas["CpPricingRequest"] = {"type": "object", "description": "Null/absent fields keep the current value. Existing subscription fees are not re-validated; the band applies to every later set-fee, provisioning and subscription change.",
        "properties": {k: nul(v[0], **v[1]) for k, v in {"minMonthlyFeeXaf": ("integer", {"format": "int64", "minimum": 0}), "maxMonthlyFeeXaf": ("integer", {"format": "int64", "minimum": 0}),
        "quarterlyDiscountPct": ("integer", {"minimum": 0, "maximum": 100}), "annualDiscountPct": ("integer", {"minimum": 0, "maximum": 100}), "trialMonths": ("integer", {"minimum": 0, "maximum": 24})}.items()}}
    schemas["CpInvoice"] = {"type": "object", "required": ["billingCycle", "periodMonths", "monthlyFeeXaf", "grossXaf", "discountPct", "discountXaf", "amountDueXaf", "currency"],
        "description": "One billing period, whole XAF integer math: gross = monthly fee x months; discount = floor(gross x pct / 100); no tax.", "properties": {
        "billingCycle": s_("string", enum=cycles), "periodMonths": s_("integer"), "monthlyFeeXaf": s_("integer", format="int64"), "grossXaf": s_("integer", format="int64"),
        "discountPct": s_("integer"), "discountXaf": s_("integer", format="int64"), "amountDueXaf": s_("integer", format="int64"), "currency": s_("string", enum=["XAF"])}}
    schemas["CpTrialHealth"] = {"type": "object", "required": ["state"], "description": "EXPIRED = status still 'trial' past the end date; nothing is suspended automatically (owner decision).", "properties": {
        "state": s_("string", enum=["NONE", "ACTIVE", "EXPIRED", "CONVERTED"]), "startedAt": nul("string", format="date-time"), "endsAt": nul("string", format="date-time"),
        "daysRemaining": nul("integer", format="int64"), "daysOverdue": nul("integer", format="int64")}}
    schemas["CpInvoicePreview"] = {"type": "object", "required": ["tenantId", "invoice", "trial"], "properties": {"tenantId": s_("string"), "planId": nul("string"), "status": nul("string"),
        "invoice": ref("CpInvoice"), "trial": ref("CpTrialHealth"), "note": s_("string"), "unconfigured": {"type": "array", "items": {"type": "string"}}}}
    schemas["CpTenantHealth"]["properties"].update({"planId": nul("string"), "status": nul("string"), "trial": ref("CpTrialHealth")})   # D369: trial state added to the D351 health view
    pr = {"$ref": "#/components/responses/Problem"}
    tag, prod, sec = ["platform"], "platform", [{"bearerAuth": []}]
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    who = "platform_admin only. "
    base = "/api/v1/platform/control-plane"
    paths[base + "/plans/{id}/entitlements"] = {"put": {"tags": tag, "operationId": "setCpPlanEntitlements", "x-opes-product": prod, "security": sec,
        "description": who + "Sets a plan's limits (beds, active staff users, facilities) and included api.<module> flags; audited (CONFIG_UPDATED). Limits are enforced only when set; modules are applied at provisioning.",
        "parameters": [pid], "requestBody": jbody("CpPlanEntitlementRequest"), "responses": {**jok("200", "Updated", ref("CpPlan")), "400": pr, "403": pr, "404": pr, "default": pr}}}
    paths[base + "/pricing-settings"] = {
        "get": {"tags": tag, "operationId": "getCpPricingSettings", "x-opes-product": prod, "security": sec, "description": who + "Price band, cycle discounts and trial length (all UNCONFIGURED until a platform admin sets them; W5 D1076).",
                "responses": {**jok("200", "Settings", ref("CpPricingView")), "403": pr, "default": pr}},
        "put": {"tags": tag, "operationId": "setCpPricingSettings", "x-opes-product": prod, "security": sec, "description": who + "Changes the band, discounts or trial length; audited (CONFIG_UPDATED).",
                "requestBody": jbody("CpPricingRequest"), "responses": {**jok("200", "Updated", ref("CpPricingView")), "400": pr, "403": pr, "default": pr}}}
    paths[base + "/tenants/{id}/invoice-preview"] = {"get": {"tags": tag, "operationId": "previewCpInvoice", "x-opes-product": prod, "security": sec,
        "description": who + "Read-only preview of one billing period for the tenant's current fee; optional what-if cycle. Nothing is stored or invoiced.",
        "parameters": [pid, {"name": "cycle", "in": "query", "required": False, "schema": s_("string", enum=cycles)}], "responses": {**jok("200", "Preview", ref("CpInvoicePreview")), "400": pr, "403": pr, "404": pr, "default": pr}}}
    # the set-fee / provisioning / subscription endpoints now also answer 422 (price outside the configured band)
    for path, method in ((base + "/plans/{id}/price", "put"), (base + "/tenants", "post"), (base + "/tenants/{id}/subscription", "put")):
        paths[path][method]["responses"]["422"] = {"$ref": "#/components/responses/Problem"}   # monthly fee outside the configured price band (title PRICE_BAND)


def typed_platform_pricing(paths, schemas):
    """Platform price catalogue for the SaaS administrator (D850-D869): per-module prices, add-ons, storage/data, metering, support, licences, research licences, messaging, discounts, tax,
    per-tenant overrides, readiness, CSV. Product 'platform' (no API key access). Flag api.platform_admin on the caller's tenant (404), then platform_admin (403) before any body. No amount is defined here."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    kinds = ["plan", "module", "addon", "storage", "data", "api_metering", "support", "licence", "research_licence", "messaging", "discount", "tax"]
    use_kinds = ["module", "addon", "storage", "data", "support", "licence", "research_licence", "messaging", "discount"]
    units = ["per_month", "per_year", "once", "per_unit", "per_1000", "percent_bp"]
    schemas["CpPriceRequest"] = {"type": "object", "required": ["kind", "code", "unit", "amount", "currency", "effectiveFrom"], "description": "One new price version. Nothing is defaulted: amount and currency are required. Insert-only: a change is a later effectiveFrom; active=false withdraws the item from that date. Discount and tax use unit percent_bp (basis points, 100 = 1 %). A per-tenant override also needs a note (the reason).", "properties": {
        "kind": s_("string", enum=kinds), "code": s_("string", pattern="^[a-z0-9][a-z0-9_.:-]{0,59}$", description="Item code (for kind plan: the plan id; for api_metering: api_calls.<module> or domain_events.<module>; for tax: platform_tax)"),
        "unit": s_("string", enum=units, description="per_month (x quantity x months), per_year (x quantity x months / 12), once (when the use starts in the period), per_unit (x quantity), per_1000 (x quantity / 1000), percent_bp"),
        "amount": s_("integer", format="int64", minimum=0, description="Whole units of the currency; basis points for percent_bp (0-10000)"), "currency": s_("string", pattern="^[A-Z]{3}$"),
        "effectiveFrom": s_("string", format="date"), "active": nul("boolean", description="default true; false withdraws the item from effectiveFrom"), "note": nul("string", maxLength=300)}}
    schemas["CpPriceVersion"] = {"type": "object", "required": ["id", "kind", "code", "unit", "amount", "currency", "effectiveFrom", "active"], "properties": {"id": s_("integer", format="int64"), "tenantId": nul("string", description="null = catalogue; set = per-tenant override"),
        "kind": s_("string", enum=kinds), "code": s_("string"), "unit": s_("string", enum=units), "amount": s_("integer", format="int64"), "currency": s_("string"), "effectiveFrom": s_("string", format="date"),
        "active": s_("boolean"), "note": nul("string"), "createdAt": s_("string", format="date-time"), "createdBy": s_("string")}}
    schemas["CpChange"] = {"type": "object", "required": ["id", "kind", "subjectKey", "proposed", "status", "proposedBy", "proposedAt"], "properties": {"id": s_("integer", format="int64"),
        "kind": s_("string", enum=["catalogue_item", "tenant_override", "plan_fee", "trial_campaign", "contract_terms"]), "subjectKey": s_("string"), "proposed": {"type": "object", "additionalProperties": True, "description": "The proposed values"},
        "status": s_("string", enum=["draft", "approved", "rejected"]), "proposedBy": s_("string"), "proposedAt": s_("string", format="date-time"), "decidedBy": nul("string"), "decidedAt": nul("string", format="date-time"),
        "decisionNote": nul("string"), "appliedRef": nul("string", description="What approval created (a row id, or the plan id)")}}
    schemas["CpDecisionRequest"] = {"type": "object", "properties": {"note": s_("string", description="Required to reject")}}
    schemas["CpTrialCampaignRequest"] = {"type": "object", "required": ["code", "effectiveFrom"], "properties": {"code": s_("string"), "tenantId": nul("string", description="null = open to any clinic that meets the eligibility text"), "effectiveFrom": s_("string", format="date"),
        "active": s_("boolean", description="default true; false retires the campaign from that date"), "label": nul("string", maxLength=120), "startsOn": nul("string", format="date"), "endsOn": nul("string", format="date"), "durationDays": nul("integer"),
        "creditXaf": nul("integer", format="int64"), "eligibility": nul("string", maxLength=500), "conversionTerms": nul("string", maxLength=1000), "note": nul("string", maxLength=300)}}
    schemas["CpTrialCampaign"] = {"type": "object", "required": ["id", "code", "effectiveFrom", "active", "approvalId"], "properties": {"id": s_("integer", format="int64"), "code": s_("string"), "tenantId": nul("string"), "effectiveFrom": s_("string", format="date"),
        "active": s_("boolean"), "label": nul("string"), "startsOn": nul("string", format="date"), "endsOn": nul("string", format="date"), "durationDays": nul("integer"), "creditXaf": nul("integer", format="int64"), "eligibility": nul("string"),
        "conversionTerms": nul("string"), "note": nul("string"), "approvalId": s_("integer", format="int64"), "createdAt": s_("string", format="date-time"), "createdBy": s_("string")}}
    schemas["CpContractTermsRequest"] = {"type": "object", "required": ["effectiveFrom"], "properties": {"effectiveFrom": s_("string", format="date"), "active": s_("boolean", description="default true; false withdraws the terms from that date"),
        "billingCycle": nul("string", enum=["monthly", "quarterly", "annual"]), "gracePeriodDays": nul("integer"), "postGraceAction": nul("string", enum=["notify_only", "restrict_new_registrations", "suspend_non_emergency"],
        description="What follows the grace period. Emergency care and access to existing records are never blocked: that safety rule is in code, not a term."), "note": nul("string", maxLength=300)}}
    schemas["CpContractTerms"] = {"type": "object", "required": ["id", "tenantId", "effectiveFrom", "active", "approvalId"], "properties": {"id": s_("integer", format="int64"), "tenantId": s_("string"), "effectiveFrom": s_("string", format="date"), "active": s_("boolean"),
        "billingCycle": nul("string"), "gracePeriodDays": nul("integer"), "postGraceAction": nul("string"), "note": nul("string"), "approvalId": s_("integer", format="int64"), "createdAt": s_("string", format="date-time"), "createdBy": s_("string")}}
    schemas["CpCatalogueItem"] = {"type": "object", "required": ["kind", "code", "state"], "description": "The item as it stands on asOf. scheduled = no version has started yet (amount fields null).", "properties": {
        "kind": s_("string", enum=kinds), "code": s_("string"), "unit": nul("string", enum=units + [None]), "amount": nul("integer", format="int64"), "currency": nul("string"), "effectiveFrom": nul("string", format="date"),
        "active": nul("boolean"), "note": nul("string"), "state": s_("string", enum=["in_force", "withdrawn", "scheduled"]), "nextChangeFrom": nul("string", format="date", description="effective date of the next later version")}}
    schemas["CpCatalogue"] = {"type": "object", "required": ["asOf", "items"], "properties": {"asOf": s_("string", format="date"), "items": arr(ref("CpCatalogueItem"))}}
    schemas["CpItemRequest"] = {"type": "object", "required": ["kind", "code", "quantity", "effectiveFrom"], "description": "Assign an item to a tenant from a date (insert-only). quantity is a count of units (GB, messages ...) or 1 for a flat item; 0 ends the use.", "properties": {
        "kind": s_("string", enum=use_kinds), "code": s_("string", pattern="^[a-z0-9][a-z0-9_.:-]{0,59}$"), "quantity": s_("integer", format="int64", minimum=0), "effectiveFrom": s_("string", format="date"), "note": nul("string", maxLength=300)}}
    schemas["CpItemUse"] = {"type": "object", "required": ["id", "tenantId", "kind", "code", "quantity", "effectiveFrom"], "properties": {"id": s_("integer", format="int64"), "tenantId": s_("string"), "kind": s_("string", enum=use_kinds), "code": s_("string"),
        "quantity": s_("integer", format="int64"), "effectiveFrom": s_("string", format="date"), "note": nul("string"), "createdAt": s_("string", format="date-time"), "createdBy": s_("string")}}
    schemas["CpPriceGap"] = {"type": "object", "required": ["kind", "code", "reason", "tenantsAffected", "tenantIds", "tenantIdsTruncated"], "properties": {"kind": s_("string", enum=kinds), "code": s_("string"),
        "reason": s_("string", enum=["NO_PRICE", "WITHDRAWN", "CURRENCY_MISMATCH"]), "tenantsAffected": s_("integer"), "tenantIds": arr(s_("string")), "tenantIdsTruncated": s_("boolean", description="true when more than 20 tenants are affected")}}
    schemas["CpPriceReadiness"] = {"type": "object", "required": ["asOf", "ready", "taxConfigured", "tenantsChecked", "gaps"], "description": "Platform items used or metered by a live tenant with no usable price. ready = no gaps.", "properties": {
        "asOf": s_("string", format="date"), "ready": s_("boolean"), "taxConfigured": s_("boolean", description="true when a platform_tax price is in force"), "tenantsChecked": s_("integer"), "gaps": arr(ref("CpPriceGap"))}}
    schemas["CpPriceCsvRequest"] = {"type": "object", "required": ["csv"], "properties": {"csv": s_("string", description="Header tenantId,kind,code,unit,amount,currency,effectiveFrom,active,note; one row per price version; blank tenantId = catalogue row, filled = per-tenant override (note = reason). At most 2000 rows."),
        "dryRun": nul("boolean", description="true = validate and count only: nothing written, no audit entry")}}
    schemas["CpPriceImportResult"] = {"type": "object", "required": ["dryRun", "applied", "created", "unchanged", "rejected", "rejects", "rejectsTruncated"], "description": "All or nothing: if any row is rejected nothing is written and applied is false. Re-importing the same file creates nothing (created 0, unchanged N).", "properties": {
        "dryRun": s_("boolean"), "applied": s_("boolean"), "created": s_("integer", description="new versions (would be created, on a dry run)"), "unchanged": s_("integer"), "rejected": s_("integer"),
        "rejects": arr({"type": "object", "required": ["row", "reason"], "properties": {"row": s_("integer", description="1-based data row"), "reason": s_("string")}}), "rejectsTruncated": s_("boolean")}}
    schemas["CpPlatformCharges"] = {"type": "object", "description": "Charges beyond the plan fee for one billing period, priced ONLY from the price catalogue and the tenant's overrides. Unpriced items are flagged and left out; complete=false then.", "required": ["currency", "lines", "chargesXaf", "totalDueXaf", "unpriced", "complete", "taxConfigured"], "properties": {
        "currency": s_("string"), "lines": arr({"type": "object", "required": ["kind", "code", "quantity", "unpriced"], "properties": {"kind": s_("string"), "code": s_("string"), "unit": nul("string"), "quantity": s_("integer", format="int64"),
            "unitAmount": nul("integer", format="int64"), "currency": nul("string"), "source": s_("string", enum=["override", "catalogue", "none"]), "amount": nul("integer", format="int64", description="negative for a discount line; null when unpriced"),
            "unpriced": s_("boolean"), "reason": nul("string", description="NO_PRICE | WITHDRAWN | CURRENCY_MISMATCH when unpriced")}}),
        "chargesXaf": s_("integer", format="int64"), "cycleDiscountXaf": s_("integer", format="int64"), "extraDiscountXaf": s_("integer", format="int64"), "taxableXaf": s_("integer", format="int64"),
        "taxBp": nul("integer"), "taxConfigured": s_("boolean"), "taxXaf": s_("integer", format="int64"), "totalDueXaf": s_("integer", format="int64", description="plan amount due + charges - discounts + tax"),
        "unpriced": arr(s_("string", description="kind/code")), "complete": s_("boolean")}}
    schemas["CpInvoicePreview"]["properties"]["charges"] = {"anyOf": [ref("CpPlatformCharges"), {"type": "null"}]}
    pr = {"$ref": "#/components/responses/Problem"}
    tag, prod, sec = ["platform"], "platform", [{"bearerAuth": []}]
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    who = "platform_admin only; role checked before the body. "
    base = "/api/v1/platform/control-plane"
    paths[base + "/price-catalogue"] = {"get": {"tags": tag, "operationId": "getCpPriceCatalogue", "x-opes-product": prod, "security": sec, "description": who + "The platform price catalogue as it stands on asOf (default today), one entry per item. Empty until the owner enters prices; nothing is defaulted.",
        "parameters": [{"name": "kind", "in": "query", "required": False, "schema": s_("string", enum=kinds)}, {"name": "asOf", "in": "query", "required": False, "schema": s_("string", format="date")}],
        "responses": {**jok("200", "Catalogue", ref("CpCatalogue")), "400": pr, "403": pr, "default": pr}}}
    paths[base + "/price-catalogue/history"] = {"get": {"tags": tag, "operationId": "getCpPriceHistory", "x-opes-product": prod, "security": sec, "description": who + "Every stored version of one catalogue item, oldest first.",
        "parameters": [{"name": "kind", "in": "query", "required": True, "schema": s_("string", enum=kinds)}, {"name": "code", "in": "query", "required": True, "schema": s_("string")}],
        "responses": {**jok("200", "Versions", arr(ref("CpPriceVersion"))), "403": pr, "default": pr}}}
    paths[base + "/price-catalogue/items"] = {"post": {"tags": tag, "operationId": "addCpPrice", "x-opes-product": prod, "security": sec, "description": who + "PROPOSES ONE new price version (maker-checker, D1100: a different platform_admin approves it; insert-only, a change is a later effectiveFrom). Audited (CONFIG_UPDATED). 409 when the item already has a version with that date.",
        "requestBody": jbody("CpPriceRequest"), "responses": {**jok("202", "Proposed as a draft", ref("CpChange")), "400": pr, "403": pr, "409": pr, "default": pr}}}
    paths[base + "/price-catalogue/export"] = {"get": {"tags": tag, "operationId": "exportCpPriceList", "x-opes-product": prod, "security": sec, "description": who + "Every catalogue version and per-tenant override as CSV in the import format. Audited.",
        "responses": {"200": {"description": "CSV", "content": {"text/csv": {"schema": s_("string")}}}, "403": pr, "default": pr}}}
    paths[base + "/price-catalogue/import"] = {"post": {"tags": tag, "operationId": "importCpPriceList", "x-opes-product": prod, "security": sec, "description": who + "Dry run (dryRun=true: per-row reasons, nothing written) or apply (all or nothing, idempotent, every created version audited).",
        "requestBody": jbody("CpPriceCsvRequest"), "responses": {**jok("200", "Result", ref("CpPriceImportResult")), "400": pr, "403": pr, "default": pr}}}
    paths[base + "/price-readiness"] = {"get": {"tags": tag, "operationId": "getCpPriceReadiness", "x-opes-product": prod, "security": sec, "description": who + "Platform items used or metered by a live tenant that have no usable price (UNPRICED).",
        "responses": {**jok("200", "Readiness", ref("CpPriceReadiness")), "403": pr, "default": pr}}}
    paths[base + "/tenants/{id}/price-overrides"] = {
        "get": {"tags": tag, "operationId": "listCpTenantPriceOverrides", "x-opes-product": prod, "security": sec, "description": who + "Every override version of ONE tenant.", "parameters": [pid],
                "responses": {**jok("200", "Overrides", arr(ref("CpPriceVersion"))), "400": pr, "403": pr, "404": pr, "default": pr}},
        "post": {"tags": tag, "operationId": "addCpTenantPriceOverride", "x-opes-product": prod, "security": sec, "description": who + "PROPOSES a custom price for ONE tenant (maker-checker, D1100); once a different platform_admin approves it, it beats the catalogue from its effective date. Needs a note (the reason). Insert-only; audited.", "parameters": [pid],
                 "requestBody": jbody("CpPriceRequest"), "responses": {**jok("202", "Proposed as a draft", ref("CpChange")), "400": pr, "403": pr, "404": pr, "409": pr, "default": pr}}}
    paths[base + "/tenants/{id}/items"] = {
        "get": {"tags": tag, "operationId": "listCpTenantItems", "x-opes-product": prod, "security": sec, "description": who + "Items assigned to ONE tenant (add-ons, support tier, storage, messaging, discounts ...), every version.", "parameters": [pid],
                "responses": {**jok("200", "Items", arr(ref("CpItemUse"))), "400": pr, "403": pr, "404": pr, "default": pr}},
        "post": {"tags": tag, "operationId": "addCpTenantItem", "x-opes-product": prod, "security": sec, "description": who + "Assigns an item to a tenant from a date (insert-only; quantity 0 ends it). Audited.", "parameters": [pid],
                 "requestBody": jbody("CpItemRequest"), "responses": {**jok("201", "Added", ref("CpItemUse")), "400": pr, "403": pr, "404": pr, "409": pr, "default": pr}}}
    cid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    paths[base + "/changes"] = {"get": {"tags": tag, "operationId": "listCpChanges", "x-opes-product": prod, "security": sec, "description": who + "The maker-checker inbox: proposed, approved and rejected commercial changes (catalogue prices, overrides, plan fees, trial campaigns, contract terms), newest first.",
        "parameters": [{"name": "status", "in": "query", "schema": s_("string", enum=["draft", "approved", "rejected"])}, {"name": "limit", "in": "query", "schema": s_("integer", default=50)}], "responses": {**jok("200", "Changes", arr(ref("CpChange"))), "400": pr, "403": pr, "default": pr}}}
    paths[base + "/changes/{id}"] = {"get": {"tags": tag, "operationId": "getCpChange", "x-opes-product": prod, "security": sec, "description": who, "parameters": [cid], "responses": {**jok("200", "Change", ref("CpChange")), "403": pr, "404": pr, "default": pr}}}
    paths[base + "/changes/{id}/approve"] = {"post": {"tags": tag, "operationId": "approveCpChange", "x-opes-product": prod, "security": sec, "description": who + "A DIFFERENT platform_admin than the proposer (409 SEPARATION_OF_DUTIES otherwise; the database refuses it too). Applies the change in the same transaction (the cp_apply_* functions refuse to write without such a draft); a plan fee is band-checked again (422). 409 when already decided or the version exists. Audited.",
        "parameters": [cid], "requestBody": {"required": False, "content": {"application/json": {"schema": ref("CpDecisionRequest")}}}, "responses": {**jok("200", "Approved and applied", ref("CpChange")), "400": pr, "403": pr, "404": pr, "409": pr, "422": pr, "default": pr}}}
    paths[base + "/changes/{id}/reject"] = {"post": {"tags": tag, "operationId": "rejectCpChange", "x-opes-product": prod, "security": sec, "description": who + "Not the proposer (409 SEPARATION_OF_DUTIES). A reason is required. Audited.",
        "parameters": [cid], "requestBody": jbody("CpDecisionRequest"), "responses": {**jok("200", "Rejected", ref("CpChange")), "400": pr, "403": pr, "404": pr, "409": pr, "default": pr}}}
    paths[base + "/trial-campaigns"] = {
        "get": {"tags": tag, "operationId": "listCpTrialCampaigns", "x-opes-product": prod, "security": sec, "description": who + "Approved trial-campaign versions (free-trial eligibility, dates, duration, credit, conversion terms). Empty until configured: nothing is seeded.", "responses": {**jok("200", "Campaigns", arr(ref("CpTrialCampaign"))), "403": pr, "default": pr}},
        "post": {"tags": tag, "operationId": "proposeCpTrialCampaign", "x-opes-product": prod, "security": sec, "description": who + "PROPOSES one campaign version (insert-only; a later effectiveFrom changes it, active=false retires it); a different platform_admin approves. Nothing is defaulted.",
                 "requestBody": jbody("CpTrialCampaignRequest"), "responses": {**jok("202", "Proposed as a draft", ref("CpChange")), "400": pr, "403": pr, "404": pr, "default": pr}}}
    paths[base + "/tenants/{id}/contract-terms"] = {
        "get": {"tags": tag, "operationId": "listCpContractTerms", "x-opes-product": prod, "security": sec, "description": who + "Approved contract-term versions of ONE tenant (billing cycle, grace period, what follows it). Empty = UNCONFIGURED.", "parameters": [pid], "responses": {**jok("200", "Terms", arr(ref("CpContractTerms"))), "400": pr, "403": pr, "default": pr}},
        "post": {"tags": tag, "operationId": "proposeCpContractTerms", "x-opes-product": prod, "security": sec, "description": who + "PROPOSES one version of a clinic's contract terms (insert-only); a different platform_admin approves. Emergency care is never blocked by any value.", "parameters": [pid],
                 "requestBody": jbody("CpContractTermsRequest"), "responses": {**jok("202", "Proposed as a draft", ref("CpChange")), "400": pr, "403": pr, "404": pr, "default": pr}}}

    schemas["CpSubscriptionPayment"] = {"type": "object", "required": ["id", "tenantId", "hospitalName", "planName", "amount", "currency", "provider", "idempotencyKey", "recordedAt", "recordedBy"], "properties": {
        "id": {"type": "integer", "format": "int64"}, "tenantId": {"type": "string"}, "hospitalName": {"type": "string"}, "planName": {"type": "string"}, "amount": {"type": "integer", "format": "int64", "description": "Payer-entered amount in minor-unit-free currency units; data, not a price"},
        "currency": {"type": "string", "pattern": "^[A-Z]{3}$"}, "provider": {"type": "string"}, "idempotencyKey": {"type": "string"}, "recordedAt": {"type": "string", "format": "date-time"}, "recordedBy": {"type": "string"}}}
    schemas["CpSubscriptionPaymentRequest"] = {"type": "object", "required": ["planName", "amount", "currency", "provider"], "properties": {
        "planName": {"type": "string", "maxLength": 120}, "amount": {"type": "integer", "format": "int64", "minimum": 0}, "currency": {"type": "string", "pattern": "^[A-Z]{3}$"}, "provider": {"type": "string", "maxLength": 60}}}
    sp = "/api/v1/platform/control-plane"
    idk = {"name": "Idempotency-Key", "in": "header", "required": True, "schema": {"type": "string", "maxLength": 80}}
    paths[sp + "/tenants/{id}/subscription-payments"] = {
        "get": {"tags": tag, "operationId": "listCpTenantSubscriptionPayments", "x-opes-product": prod, "security": sec, "description": who + "One clinic's subscription payment records, newest first (D1450).", "parameters": [pid, {"name": "limit", "in": "query", "schema": {"type": "integer", "default": 50}}], "responses": {**jok("200", "Payments", arr(ref("CpSubscriptionPayment"))), "400": pr, "403": pr, "default": pr}},
        "post": {"tags": tag, "operationId": "recordCpSubscriptionPayment", "x-opes-product": prod, "security": sec, "description": who + "Records what a clinic paid (insert-only; the amount is payer data, never a price). Same Idempotency-Key returns the original; the same key with a different body is 409. Audited.", "parameters": [pid, idk],
                 "requestBody": jbody("CpSubscriptionPaymentRequest"), "responses": {**jok("201", "Recorded", ref("CpSubscriptionPayment")), "400": pr, "403": pr, "404": pr, "409": pr, "default": pr}}}
    paths[sp + "/subscription-payments"] = {"get": {"tags": tag, "operationId": "listCpSubscriptionPayments", "x-opes-product": prod, "security": sec, "description": who + "Every clinic's subscription payment records, newest first, bounded (D1450).",
        "parameters": [{"name": "limit", "in": "query", "schema": {"type": "integer", "default": 50}}], "responses": {**jok("200", "Payments", arr(ref("CpSubscriptionPayment"))), "400": pr, "403": pr, "default": pr}}}


def typed_platform_ops_6n(paths, schemas):
    """Pass 6N (D350-D352): per-tenant usage (existing metering only) and tenant health for the platform administrator. Product 'platform' (no API key access).
    Flag api.platform_admin on the caller's tenant (default OFF => 404), then the platform_admin role (403). Ids, counts and times only: no PHI."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    schemas["CpUsageItem"] = {"type": "object", "required": ["month", "source", "module", "count"], "properties": {
        "month": s_("string", pattern="^[0-9]{4}-[0-9]{2}$", description="UTC month"),
        "source": s_("string", enum=["api_calls", "domain_events"], description="api_calls = API usage metering (D114) per API product; domain_events = transactional outbox events per module"),
        "module": s_("string", description="API product id ('unattributed' when none) or the module prefix of the event type"), "count": s_("integer", format="int64")}}
    schemas["CpTenantUsage"] = {"type": "object", "required": ["tenantId", "from", "to", "items"], "properties": {"tenantId": s_("string"), "from": s_("string"), "to": s_("string"),
        "items": {"type": "array", "items": ref("CpUsageItem")}}}
    schemas["CpChainCheck"] = {"type": "object", "required": ["chain"], "description": "Last scheduled audit-chain verification; null fields = never verified.", "properties": {
        "chain": s_("string", enum=["tenant", "platform"]), "outcome": nul("string", enum=["intact", "broken", "error", None]), "intact": nul("boolean"),
        "entriesChecked": nul("integer", format="int64"), "firstBrokenSeq": nul("integer", format="int64"), "verifiedAt": nul("string", format="date-time")}}
    schemas["CpTenantHealth"] = {"type": "object", "required": ["tenantId", "outboxUnpublished", "auditChains"], "properties": {"tenantId": s_("string"),
        "lastSyncPushAt": nul("string", format="date-time"), "outboxUnpublished": s_("integer", format="int64"), "outboxOldestUnpublishedAt": nul("string", format="date-time"),
        "outboxOldestUnpublishedAgeSeconds": nul("integer", format="int64"), "auditChains": {"type": "array", "items": ref("CpChainCheck")}}}
    pr = {"$ref": "#/components/responses/Problem"}
    tag, prod, sec = ["platform"], "platform", [{"bearerAuth": []}]
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    ym = lambda n, d: {"name": n, "in": "query", "required": False, "schema": s_("string", pattern="^[0-9]{4}-[0-9]{2}$"), "description": d}
    who = "platform_admin only. "
    base = "/api/v1/platform/control-plane/tenants/{id}"
    paths[base + "/usage"] = {"get": {"tags": tag, "operationId": "getCpTenantUsage", "x-opes-product": prod, "security": sec,
        "description": who + "Counts per month per module of ONE tenant from existing metering (API calls, domain events); inclusive months, at most 24; default the current month. No PHI.",
        "parameters": [pid, ym("from", "First month YYYY-MM (inclusive)"), ym("to", "Last month YYYY-MM (inclusive)")],
        "responses": {**jok("200", "Usage", ref("CpTenantUsage")), "400": pr, "403": pr, "404": pr, "default": pr}}}
    paths[base + "/health"] = {"get": {"tags": tag, "operationId": "getCpTenantHealth", "x-opes-product": prod, "security": sec,
        "description": who + "Last sync push, outbox backlog and the last scheduled audit-chain verification per chain. Ids, counts and times only.",
        "parameters": [pid], "responses": {**jok("200", "Health", ref("CpTenantHealth")), "403": pr, "404": pr, "default": pr}}}

# Pass 11a group C (D524-D535): specialty clinic modules on the shared form-record engine. key -> (title, blueprint form codes, facility-level codes)
SPECIALTY_11A_C = {
    "ent": ("Module 27 ENT & audiology (blueprint 2.23)", ["pure_tone_audiogram_tympanometry", "nasal_endoscopy_laryngoscopy", "hearing_aid_fitting"], []),
    "ophthalmology": ("Module 26 ophthalmology & optometry (blueprint 2.23)", ["visual_acuity_refraction", "intraocular_pressure_log", "slit_lamp_exam", "eyeglass_contact_lens_prescription", "cataract_surgery_biometry"], []),
    "dental": ("Module 25 dental & oral health (blueprint 2.22)", ["odontogram", "periodontal_chart", "endodontic_treatment", "dental_lab_work_order", "orthodontic_treatment_plan"], []),
    "oncology": ("Module 28 oncology, chemotherapy & radiation oncology (blueprint 2.19 and the radiation-oncology forms of 2.14)", ["tnm_staging", "tumour_board_case_summary", "bsa_chemotherapy_dosing_administration", "chemotherapy_toxicity_grading_ctcae", "chemotherapy_spill_cleanup_checklist", "radiation_therapy_dosimetry_plan", "radiotherapy_daily_treatment_record"], ["chemotherapy_spill_cleanup_checklist"]),
}


def typed_11a_c(paths, schemas, tags):
    """Pass 11a group C: specialty clinic form records (D524-D535). Each module: flag api.<key> (default OFF => 404), tag <key>, product specialty-programs.
    The blueprint names the forms but lists no fields: a record holds the form code, notes and a JSON-object answers payload validated for shape only. No clinical rule is defined."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    pr = {"$ref": "#/components/responses/Problem"}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("string"), "description": "Record version (optimistic concurrency); 412 when stale"}
    prod = "specialty-programs"
    schemas["SpecialtyTypeCount"] = {"type": "object", "required": ["formType", "count"], "properties": {"formType": s_("string"), "count": s_("integer", format="int64")}}
    schemas["SpecialtyActivityReport"] = {"type": "object", "required": ["from", "to", "byFormType", "distinctPatients"],
        "description": "Blueprint staff report 'patients seen, procedures or sessions completed': record counts per form and distinct patients, in the caller's facility scope. Counts only.",
        "properties": {"from": s_("string", format="date"), "to": s_("string", format="date"), "byFormType": {"type": "array", "items": ref("SpecialtyTypeCount")}, "distinctPatients": s_("integer", format="int64")}}
    for key, (title, codes, facility_codes) in SPECIALTY_11A_C.items():
        tags.append({"name": key})
        P = "".join(w.capitalize() for w in key.split("_"))
        req, rev, rec, page = f"{P}FormRequest", f"{P}FormRevision", f"{P}FormRecord", f"{P}FormRecordPage"
        answers = s_("object", additionalProperties=True, description="Form answers; validated for shape only (a JSON object, at most 65536 characters). The blueprint lists no fields for this form.")
        regimen = {"regimenId": nul("string", description="Id of an ACTIVE entry of the clinic-configured regimen catalogue (empty by default); a reference only, nothing is computed from it")} if key == "oncology" else {}
        schemas[req] = {"type": "object", "required": ["formType"], "properties": {
            "patientId": nul("string", description="Required except for facility-level forms" + (f" ({', '.join(facility_codes)})" if facility_codes else "")),
            "facilityId": nul("string", description="Facility-level forms only; patient forms take the patient's facility"),
            "formType": s_("string", enum=codes), "notes": nul("string", maxLength=4000), "answers": answers, **regimen}}
        schemas[rev] = {"type": "object", "description": "Full replace of notes and answers; the form code and patient never change.", "properties": {"notes": nul("string", maxLength=4000), "answers": answers, **regimen}}
        schemas[rec] = {"type": "object", "required": ["id", "formType", "answers", "recordedBy", "recordedAt", "version"], "properties": {
            "id": s_("string"), "facilityId": nul("string"), "patientId": nul("string"), "formType": s_("string", enum=codes), "notes": nul("string"), "answers": s_("object", additionalProperties=True),
            **({"regimenId": nul("string")} if key == "oncology" else {"regimenId": nul("string", description="Always null for this module")}),
            "recordedBy": s_("string"), "recordedAt": s_("string", format="date-time"), "updatedBy": s_("string"), "updatedAt": s_("string", format="date-time"), "version": s_("integer", format="int64")}}
        schemas[page] = {"type": "object", "required": ["items"], "properties": {"items": {"type": "array", "items": ref(rec)}, "nextCursor": nul("string")}}
        base = f"/api/v1/specialties/{key}"
        tag = [key]
        who = f"{title}; flag api.{key}. "
        paths[base + "/records"] = {
            "get": {"tags": tag, "operationId": f"list{P}FormRecords", "x-opes-product": prod, "description": who + "admin|clinician; newest first, in the caller's facility scope.",
                    "parameters": [{"name": "patientId", "in": "query", "schema": s_("string")}, {"name": "formType", "in": "query", "schema": s_("string", enum=codes)}] + cl,
                    "responses": {**jok("200", "Page", ref(page)), "400": pr, "403": pr, "404": pr, "default": pr}},
            "post": {"tags": tag, "operationId": f"create{P}FormRecord", "x-opes-product": prod, "description": who + "clinician. Emits specialties." + key + ".record_created (ids only); audited CREATE_ENCOUNTER for patient forms.",
                     "parameters": [idp], "requestBody": jbody(req), "responses": {**jok("201", "Created", ref(rec)), "400": pr, "403": pr, "404": pr, "409": pr, "default": pr}}}
        paths[base + "/records/{id}"] = {
            "get": {"tags": tag, "operationId": f"get{P}FormRecord", "x-opes-product": prod, "description": who + "admin|clinician.", "parameters": [pid],
                    "responses": {**jok("200", "OK", ref(rec)), "403": pr, "404": pr, "default": pr}},
            "put": {"tags": tag, "operationId": f"update{P}FormRecord", "x-opes-product": prod, "description": who + "clinician. Revises notes and answers; emits specialties." + key + ".record_updated. Records are never deleted.",
                    "parameters": [pid, ifm], "requestBody": jbody(rev), "responses": {**jok("200", "Updated", ref(rec)), "400": pr, "403": pr, "404": pr, "412": pr, "default": pr}}}
        paths[base + "/reports/activity"] = {"get": {"tags": tag, "operationId": f"get{P}ActivityReport", "x-opes-product": prod, "description": who + "admin|clinician. Inclusive dates (UTC), at most 366 days.",
            "parameters": [{"name": "from", "in": "query", "required": True, "schema": s_("string", format="date")}, {"name": "to", "in": "query", "required": True, "schema": s_("string", format="date")}],
            "responses": {**jok("200", "Report", ref("SpecialtyActivityReport")), "400": pr, "403": pr, "404": pr, "default": pr}}}
        if key == "oncology":
            schemas["OncologyRegimenRequest"] = {"type": "object", "required": ["name"], "description": "A clinic-written catalogue entry: a name and free description only (no drug, dose, cycle or BSA field; nothing is computed).",
                "properties": {"name": s_("string", minLength=1, maxLength=200), "description": nul("string", maxLength=4000), "active": nul("boolean", description="Default true on create; omitted on update keeps the current value")}}
            schemas["OncologyRegimen"] = {"type": "object", "required": ["id", "name", "active", "version"], "properties": {"id": s_("string"), "name": s_("string"), "description": nul("string"), "active": s_("boolean"),
                "createdBy": s_("string"), "createdAt": s_("string", format="date-time"), "updatedBy": s_("string"), "updatedAt": s_("string", format="date-time"), "version": s_("integer", format="int64")}}
            schemas["OncologyRegimenPage"] = {"type": "object", "required": ["items"], "properties": {"items": {"type": "array", "items": ref("OncologyRegimen")}, "nextCursor": nul("string")}}
            rw = who + "CLINICAL-RISK: the clinic's own regimen catalogue, EMPTY by default (nothing is seeded). "
            paths[base + "/regimens"] = {
                "get": {"tags": tag, "operationId": "listOncologyRegimens", "x-opes-product": prod, "description": rw + "admin|clinician.", "parameters": [{"name": "active", "in": "query", "schema": s_("boolean")}] + cl,
                        "responses": {**jok("200", "Page", ref("OncologyRegimenPage")), "400": pr, "403": pr, "404": pr, "default": pr}},
                "post": {"tags": tag, "operationId": "createOncologyRegimen", "x-opes-product": prod, "description": rw + "admin. Audited UPDATE_SYSTEM_CONFIG; emits specialties.oncology.regimen_created.",
                         "parameters": [idp], "requestBody": jbody("OncologyRegimenRequest"), "responses": {**jok("201", "Created", ref("OncologyRegimen")), "400": pr, "403": pr, "404": pr, "409": pr, "default": pr}}}
            paths[base + "/regimens/{id}"] = {
                "get": {"tags": tag, "operationId": "getOncologyRegimen", "x-opes-product": prod, "description": rw + "admin|clinician.", "parameters": [pid],
                        "responses": {**jok("200", "OK", ref("OncologyRegimen")), "403": pr, "404": pr, "default": pr}},
                "put": {"tags": tag, "operationId": "updateOncologyRegimen", "x-opes-product": prod, "description": rw + "admin. Renames, re-describes or (de)activates; never deleted. Audited UPDATE_SYSTEM_CONFIG.",
                        "parameters": [pid, ifm], "requestBody": jbody("OncologyRegimenRequest"), "responses": {**jok("200", "Updated", ref("OncologyRegimen")), "400": pr, "403": pr, "404": pr, "412": pr, "default": pr}}}
CLINIC_FORMS_11A_D = [
    # (tag/module key, url segment, operation stem, form types, facility-level types, restricted {type: roles}, description)
    ("rehabilitation", "rehabilitation", "Rehabilitation", ["rom_muscle_strength_chart", "functional_independence_measure", "rehabilitation_progress", "limb_measurement_casting",
        "prosthetic_fitting_delivery_signoff", "speech_language_assessment", "occupational_therapy_assessment"], [], {},
     "Module 33 rehabilitation and physiotherapy (blueprint 2.25; nutrition forms are module 34). No ROM, strength or FIM score is computed."),
    ("neurology", "neurology", "Neurology", ["eeg_interpretation", "emg_nerve_conduction", "polysomnography_cpap_titration", "epworth_sleepiness_scale", "insomnia_severity_index",
        "nihss", "seizure_chart", "family_pedigree_chart", "genetic_counselling_wgs_consent"], [], {},
     "Module 31 neurology, sleep medicine and genetics (blueprint 2.20). No scale total (Epworth, ISI, NIHSS) is computed."),
    ("cardiology", "cardiology", "Cardiology", ["anticoagulation_inr_monitoring", "cardiac_rehabilitation_session"], [], {},
     "Module 30 cardiology and pulmonology clinic follow-up (blueprint 2.16). Procedures and functional tests (ECG, echo, spirometry, catheterisation) belong to module 15. No INR range or dose rule."),
    ("nephrology", "nephrology", "Nephrology", ["dialysis_session_flow_sheet", "vascular_access_log", "dialysis_water_quality_log", "uroflowmetry_post_void_residual",
        "urinary_catheter_cauti_bundle", "kidney_transplant_compatibility_checklist", "post_transplant_follow_up"], ["dialysis_water_quality_log"], {},
     "Module 29 nephrology, urology and dialysis (blueprint 2.18; transplant forms as plain records). dialysis_water_quality_log is facility-level: facilityId, no patientId."),
    ("behavioural_health", "behavioural-health", "BehaviouralHealth", ["psychiatric_intake_evaluation", "standardised_rating_scale", "suicide_risk_assessment",
        "group_therapy_attendance_note", "segregated_psychotherapy_note", "involuntary_admission_detention", "mental_state_examination", "safety_plan"], [],
     {"segregated_psychotherapy_note": ["clinician"]},
     "Module 32 behavioural health and psychiatry (blueprint 2.21). CONFIDENTIAL: platform staff never read; segregated_psychotherapy_note is clinician-only and omitted from other roles' lists. No rating-scale total or risk level is computed."),
]


def typed_11a_d(paths, schemas):
    """Pass 11a group D (D536-D541): specialty clinic forms of modules 29-33 under /api/v1/specialties/<module>. The blueprint names the forms but
    lists no fields: a record = form type + notes + an answers JSON object validated for shape only. Flag api.<module> (default OFF => 404),
    then the role (placeholder, D37): write = clinician, read = admin|clinician. Events carry ids only."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    pr = {"$ref": "#/components/responses/Problem"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("string"), "description": "Record version (optimistic concurrency)"}
    answers = {"type": "object", "additionalProperties": True, "description": "Form answers as entered; validated for shape only (object, at most 8 levels, 64 KiB). Never interpreted or scored."}
    for tag, seg, stem, types, fac, restricted, desc in CLINIC_FORMS_11A_D:
        n = stem + "Form"
        schemas[n + "Request"] = {"type": "object", "required": ["formType"], "properties": {
            "formType": s_("string", enum=types), "patientId": nul("string", description="Required, except for facility-level forms (" + (", ".join(fac) or "none") + ")"),
            "facilityId": nul("string", description="Only for facility-level forms; otherwise the patient's facility is used"),
            "notes": nul("string", maxLength=10000), "answers": answers}}
        schemas[n + "UpdateRequest"] = {"type": "object", "properties": {"notes": nul("string", maxLength=10000), "answers": answers},
                                        "description": "Replaces notes and answers; form type, patient and facility never change."}
        schemas[n] = {"type": "object", "required": ["id", "formType", "answers", "createdBy", "createdAt", "updatedBy", "updatedAt", "version"], "properties": {
            "id": s_("string"), "facilityId": nul("string"), "patientId": nul("string"), "formType": s_("string", enum=types), "notes": nul("string"), "answers": answers,
            "createdBy": s_("string"), "createdAt": s_("string", format="date-time"), "updatedBy": s_("string"), "updatedAt": s_("string", format="date-time"),
            "version": s_("integer", format="int64")}}
        schemas[n + "Page"] = {"type": "object", "required": ["items"], "properties": {"items": {"type": "array", "items": ref(n)}, "nextCursor": nul("string")}}
        schemas[n + "Counts"] = {"type": "object", "required": ["from", "to", "items"], "properties": {"from": s_("string", format="date-time"), "to": s_("string", format="date-time"),
            "items": {"type": "array", "items": {"type": "object", "required": ["formType", "count"], "properties": {"formType": s_("string", enum=types), "count": s_("integer", format="int64")}}}}}
        t, prod, base = [tag], "specialty-programs", "/api/v1/specialties/" + seg
        extra = (" Restricted reads: " + ", ".join(k + " = " + "|".join(v) for k, v in restricted.items()) + ".") if restricted else ""
        paths[base + "/records"] = {
            "get": {"tags": t, "operationId": "list" + stem + "Forms", "x-opes-product": prod, "description": desc + extra + " admin|clinician.",
                    "parameters": [{"name": "patientId", "in": "query", "schema": s_("string")}, {"name": "formType", "in": "query", "schema": s_("string", enum=types)},
                                   {"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}],
                    "responses": {**jok("200", "Page", ref(n + "Page")), "400": pr, "403": pr, "404": pr, "default": pr}},
            "post": {"tags": t, "operationId": "create" + stem + "Form", "x-opes-product": prod, "description": desc + " Clinician only (placeholder). Audited CREATE_ENCOUNTER.",
                     "parameters": [idp], "requestBody": jbody(n + "Request"),
                     "responses": {**jok("201", "Recorded", ref(n)), "400": pr, "403": pr, "404": pr, "409": pr, "default": pr}}}
        paths[base + "/records/{id}"] = {
            "get": {"tags": t, "operationId": "get" + stem + "Form", "x-opes-product": prod, "description": "admin|clinician." + extra, "parameters": [pid],
                    "responses": {**jok("200", "OK", ref(n)), "403": pr, "404": pr, "default": pr}},
            "put": {"tags": t, "operationId": "update" + stem + "Form", "x-opes-product": prod, "description": "Clinician only (placeholder). Optimistic: If-Match = current version.",
                    "parameters": [pid, ifm], "requestBody": jbody(n + "UpdateRequest"),
                    "responses": {**jok("200", "Updated", ref(n)), "400": pr, "403": pr, "404": pr, "412": pr, "default": pr}}}
        paths[base + "/reports/record-counts"] = {"get": {"tags": t, "operationId": "count" + stem + "Forms", "x-opes-product": prod,
            "description": "Blueprint specialist report 'sessions completed': records per form type created in [from, to). Counts only, no PHI. admin|clinician.",
            "parameters": [{"name": "from", "in": "query", "required": True, "schema": s_("string", format="date-time")},
                           {"name": "to", "in": "query", "required": True, "schema": s_("string", format="date-time")}],
            "responses": {**jok("200", "Counts", ref(n + "Counts")), "400": pr, "403": pr, "404": pr, "default": pr}}}
# D600: operational registers (blueprint modules 64, 65, 66, 67, 68, 69, 72, 73): (flag/tag key, URL segment, API product, operationId stem)
REGISTERS = [
    ("medical_waste", "medical-waste", "resource-scheduling", "MedicalWaste"),
    ("facility_preparedness", "facility-preparedness", "resource-scheduling", "FacilityPreparedness"),
    ("staff_learning", "staff-learning", "hr-payroll", "StaffLearning"),
    ("medical_education", "medical-education", "hr-payroll", "MedicalEducation"),
    ("patient_transport", "patient-transport", "resource-scheduling", "PatientTransport"),
    ("ambulance_fleet", "ambulance-fleet", "resource-scheduling", "AmbulanceFleet"),
    ("mortuary", "mortuary", "clinical-records", "Mortuary"),
    ("visitor_security", "visitor-security", "resource-scheduling", "VisitorSecurity"),
    ("retention_policy", "retention-policy", "clinical-records", "RetentionPolicy"),
    ("partner_ecosystem", "partner-ecosystem", "resource-scheduling", "PartnerEcosystem"),
]


def typed_op_registers(paths, schemas):
    """Configurable operational registers (D600). One contract shape, eleven operations per module; flag api.<module> (default OFF)."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    num = {"type": "number"}
    schemas["RegisterField"] = {"type": "object", "required": ["name", "type"], "properties": {"name": s_("string", pattern="^[a-zA-Z][a-zA-Z0-9_]{0,39}$"),
        "type": s_("string", enum=["text", "number", "date", "boolean", "choice"]), "required": s_("boolean", default=False), "choices": arr(s_("string"))}}
    item_props = {"code": s_("string", pattern="^[a-z0-9][a-z0-9_-]{0,59}$"), "name": s_("string", minLength=1, maxLength=200), "active": s_("boolean", default=True),
        "flow": arr(s_("string")), "fields": arr(ref("RegisterField")), "minValue": nul("number"), "maxValue": nul("number"), "requiresReleaseCheck": s_("boolean", default=False)}
    schemas["RegisterTypeRequest"] = {"type": "object", "required": ["code", "name"], "properties": {**item_props, "version": nul("integer", format="int64", description="Required on update (optimistic concurrency)")},
        "description": "A clinic-defined record type. flow = an ordered subset of the module's blueprint states (default: all). minValue/maxValue = optional limits on a record's quantity; none is seeded."}
    schemas["RegisterType"] = {"type": "object", "required": ["id", "code", "name", "active", "flow", "fields", "version"], "properties": {"id": s_("string"), **item_props, "version": s_("integer", format="int64"),
        "createdAt": s_("string", format="date-time")}}
    schemas["RegisterTypePage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("RegisterType")), "nextCursor": nul("string")}}
    rec_in = {"title": s_("string", minLength=1, maxLength=300), "subjectRef": nul("string", maxLength=200), "occurredAt": nul("string", format="date-time", description="Defaults to now"),
              "quantity": nul("number"), "unit": nul("string", maxLength=30, description="Required with a quantity"),
              "payload": {"type": "object", "additionalProperties": True, "description": "Form content; keys and types must match the record type's field definitions"}}
    schemas["RegisterRecordRequest"] = {"type": "object", "required": ["kind", "title"], "properties": {"facilityId": nul("string"), "kind": s_("string", description="Code of an active record type"), **rec_in,
        "linkedRecordId": nul("string", description="visitor_security only: the mortuary record a visitor exit is checked against")}}
    schemas["RegisterRecordUpdate"] = {"type": "object", "required": ["title", "version"], "properties": {**rec_in, "version": s_("integer", format="int64")}}
    schemas["RegisterTransitionRequest"] = {"type": "object", "required": ["to"], "properties": {"to": s_("string", description="A later state of the record type's flow; skipped states must be optional in the blueprint flow"), "note": nul("string", maxLength=500)}}
    schemas["RegisterRecord"] = {"type": "object", "required": ["id", "kind", "status", "title", "occurredAt", "payload", "flagged", "version"], "properties": {"id": s_("string"), "facilityId": nul("string"), "kind": s_("string"),
        "status": s_("string"), "title": s_("string"), "subjectRef": nul("string"), "occurredAt": s_("string", format="date-time"), "quantity": nul("number"), "unit": nul("string"),
        "payload": {"type": "object", "additionalProperties": True}, "flagged": s_("boolean", description="quantity is outside the limits configured on the record type"), "linkedRecordId": nul("string"),
        "createdAt": s_("string", format="date-time"), "updatedAt": s_("string", format="date-time"), "version": s_("integer", format="int64")}}
    schemas["RegisterRecordPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("RegisterRecord")), "nextCursor": nul("string")}}
    schemas["RegisterStatusEvent"] = {"type": "object", "required": ["toStatus", "at", "actor"], "properties": {"fromStatus": nul("string"), "toStatus": s_("string"), "at": s_("string", format="date-time"), "actor": s_("string"), "note": nul("string")}}
    schemas["RegisterHistory"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("RegisterStatusEvent"))}}
    schemas["RegisterSummary"] = {"type": "object", "required": ["module", "groups"], "properties": {"module": s_("string"), "groups": arr({"type": "object", "required": ["kind", "status", "count", "flaggedCount"], "properties": {
        "kind": s_("string"), "status": s_("string"), "unit": nul("string"), "count": s_("integer", format="int64"), "totalQuantity": nul("number", description="Plain sum of the recorded quantities in that unit"),
        "flaggedCount": s_("integer", format="int64")}})}}
    schemas["RegisterTimedRecord"] = {"type": "object", "required": ["recordId", "kind", "status", "occurredAt", "transitions"], "properties": {"recordId": s_("string"), "kind": s_("string"), "status": s_("string"),
        "occurredAt": s_("string", format="date-time"), "transitions": arr(ref("RegisterStatusEvent"))}}
    schemas["RegisterTimedRecordPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("RegisterTimedRecord")), "nextCursor": nul("string")}}
    bad = {"400": {"$ref": "#/components/responses/Problem"}}
    nf = {"404": {"$ref": "#/components/responses/Problem"}}
    forb = {"403": {"$ref": "#/components/responses/Problem"}, "409": {"$ref": "#/components/responses/Problem"}}
    err = {"default": {"$ref": "#/components/responses/Problem"}}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    q = lambda n, **k: {"name": n, "in": "query", "schema": s_("string", **k)}
    period = [q("from", format="date-time"), q("to", format="date-time")]
    for key, url, prod, stem in REGISTERS:
        base, tag = f"/api/v1/{url}", [key]
        op = lambda oid, desc=None, **k: {"tags": tag, "operationId": oid, "x-opes-product": prod, **({"description": desc} if desc else {}), **k}
        paths[base + "/catalogue"] = {
            "get": op("list" + stem + "Types", parameters=[{"name": "active", "in": "query", "schema": s_("boolean")}] + cl, responses={**jok("200", "Page", ref("RegisterTypePage")), **bad, **err}),
            "post": op("create" + stem + "Type", "Admin only (placeholder). Defines a record type of this module; nothing is seeded.", parameters=[idp], requestBody=jbody("RegisterTypeRequest"),
                       responses={**jok("201", "Created", ref("RegisterType")), **bad, **forb, **err})}
        paths[base + "/catalogue/{id}"] = {"put": op("update" + stem + "Type", "Admin only. The code never changes; the flow cannot change once records of the type exist.", parameters=[pid], requestBody=jbody("RegisterTypeRequest"),
                       responses={**jok("200", "Updated", ref("RegisterType")), **bad, **forb, **nf, **err})}
        paths[base + "/records"] = {
            "get": op("list" + stem + "Records", parameters=[q("kind"), q("status"), {"name": "flagged", "in": "query", "schema": s_("boolean")}, q("subjectRef")] + period + cl, responses={**jok("200", "Page", ref("RegisterRecordPage")), **bad, **err}),
            "post": op("create" + stem + "Record", "Admin or clinician (placeholder). Starts in the first state of the record type's flow.", parameters=[idp], requestBody=jbody("RegisterRecordRequest"),
                       responses={**jok("201", "Created", ref("RegisterRecord")), **bad, **forb, **nf, **err})}
        paths[base + "/records/{id}"] = {
            "get": op("get" + stem + "Record", parameters=[pid], responses={**jok("200", "OK", ref("RegisterRecord")), **nf, **err}),
            "put": op("update" + stem + "Record", "Replaces the editable content; refused once the last state of the flow is reached.", parameters=[pid], requestBody=jbody("RegisterRecordUpdate"),
                      responses={**jok("200", "Updated", ref("RegisterRecord")), **bad, **forb, **nf, **err})}
        paths[base + "/records/{id}/transitions"] = {"post": op("move" + stem + "Record", "Moves the record to a later state of its flow; the time and actor are kept in the history.", parameters=[pid], requestBody=jbody("RegisterTransitionRequest"),
                      responses={**jok("200", "Moved", ref("RegisterRecord")), **bad, **forb, **nf, **err})}
        paths[base + "/records/{id}/history"] = {"get": op("get" + stem + "RecordHistory", parameters=[pid], responses={**jok("200", "OK", ref("RegisterHistory")), **nf, **err})}
        paths[base + "/reports/summary"] = {"get": op("get" + stem + "Summary", "Counts per record type and state (plain sums of recorded quantities per unit); no formula.", parameters=period, responses={**jok("200", "OK", ref("RegisterSummary")), **bad, **err})}
        paths[base + "/reports/status-times"] = {"get": op("list" + stem + "StatusTimes", "Records of the period with the time of each state they passed through.", parameters=period + cl, responses={**jok("200", "Page", ref("RegisterTimedRecordPage")), **bad, **err})}


def typed_registers(paths, schemas):
    """Configurable blueprint register modules (D650, batch 11d). One identical 7-operation contract per module; flag api.<module> default OFF. Forms/states are the blueprint's; no field rules are invented."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    obj = {"type": "object", "additionalProperties": True}
    for mod, num, path, prod, forms in REGISTER_MODULES:
        P = "".join(w.capitalize() for w in mod.split("_"))
        fkeys = [f[0] for f in forms]
        sts = []
        for f in forms:
            for st in (f[1] or ["recorded"]):
                if st not in sts:
                    sts.append(st)
        schemas[P + "RecordRequest"] = {"type": "object", "required": ["formKey", "title"], "properties": {"formKey": s_("string", enum=fkeys), "facilityId": nul("string"), "title": s_("string", minLength=1, maxLength=200),
            "subjectRef": nul("string", maxLength=120, description="Free reference (e.g. a patient or resident number); not validated against another module"), "data": {**obj, "description": "The form's content as a JSON object (blueprint lists no fields)"}}}
        schemas[P + "RecordUpdate"] = {"type": "object", "required": ["expectedVersion"], "properties": {"expectedVersion": s_("integer", format="int64"), "title": nul("string"), "data": {**obj, "type": ["object", "null"]},
            "status": nul("string", enum=sts, description="Only the blueprint's next state for forms that have a flow; states cannot be skipped or reversed")}}
        schemas[P + "Record"] = {"type": "object", "required": ["id", "formKey", "title", "status", "version"], "properties": {"id": s_("string"), "formKey": s_("string", enum=fkeys), "facilityId": nul("string"), "title": s_("string"),
            "subjectRef": nul("string"), "data": obj, "status": s_("string", enum=sts), "createdBy": s_("string"), "createdAt": s_("string", format="date-time"), "updatedAt": s_("string", format="date-time"), "version": s_("integer", format="int64")}}
        schemas[P + "RecordPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref(P + "Record")), "nextCursor": nul("string")}}
        schemas[P + "CatalogueRequest"] = {"type": "object", "required": ["catalogueKey", "code", "labelEn"], "properties": {"catalogueKey": s_("string", minLength=1, maxLength=60), "code": s_("string", minLength=1, maxLength=60),
            "labelEn": s_("string", minLength=1), "labelFr": nul("string")}}
        schemas[P + "CatalogueEntry"] = {"type": "object", "required": ["id", "catalogueKey", "code", "labelEn", "active"], "properties": {"id": s_("string"), "catalogueKey": s_("string"), "code": s_("string"), "labelEn": s_("string"),
            "labelFr": nul("string"), "active": s_("boolean"), "createdAt": s_("string", format="date-time")}}
        schemas[P + "CataloguePage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref(P + "CatalogueEntry")), "nextCursor": nul("string")}}
        schemas[P + "Counts"] = {"type": "object", "required": ["module", "items"], "properties": {"module": s_("string"), "items": arr({"type": "object", "required": ["formKey", "status", "count"],
            "properties": {"formKey": s_("string"), "status": s_("string"), "count": s_("integer", format="int64")}})}}
        err = {"default": {"$ref": "#/components/responses/Problem"}}
        bad = {"400": {"$ref": "#/components/responses/Problem"}}
        nf = {"404": {"$ref": "#/components/responses/Problem"}}
        forb = {"403": {"$ref": "#/components/responses/Problem"}, "409": {"$ref": "#/components/responses/Problem"}}
        tag = [mod]
        idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
        pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
        cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
        base = "/api/v1/" + path
        paths[base + "/records"] = {
            "get": {"tags": tag, "operationId": "list" + P + "Records", "x-opes-product": prod, "parameters": [{"name": "formKey", "in": "query", "schema": s_("string", enum=fkeys)}, {"name": "status", "in": "query", "schema": s_("string", enum=sts)}] + cl,
                    "description": f"Blueprint module {num}. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).", "responses": {**jok("200", "Page", ref(P + "RecordPage")), **bad, **err}},
            "post": {"tags": tag, "operationId": "create" + P + "Record", "x-opes-product": prod, "description": "Admin or clinician (placeholder). Idempotent.", "parameters": [idp], "requestBody": jbody(P + "RecordRequest"),
                     "responses": {**jok("201", "Created", ref(P + "Record")), **bad, **forb, **err}}}
        paths[base + "/records/{id}"] = {
            "get": {"tags": tag, "operationId": "get" + P + "Record", "x-opes-product": prod, "parameters": [pid], "responses": {**jok("200", "OK", ref(P + "Record")), **nf, **err}},
            "patch": {"tags": tag, "operationId": "update" + P + "Record", "x-opes-product": prod, "description": "Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.", "parameters": [pid],
                      "requestBody": jbody(P + "RecordUpdate"), "responses": {**jok("200", "Updated", ref(P + "Record")), **bad, **forb, **nf, **err}}}
        paths[base + "/catalogue-entries"] = {
            "get": {"tags": tag, "operationId": "list" + P + "CatalogueEntries", "x-opes-product": prod, "description": "Clinic-configurable catalogue (nothing is seeded).", "parameters": [{"name": "catalogueKey", "in": "query", "schema": s_("string")}] + cl,
                    "responses": {**jok("200", "Page", ref(P + "CataloguePage")), **bad, **err}},
            "post": {"tags": tag, "operationId": "create" + P + "CatalogueEntry", "x-opes-product": prod, "description": "Admin only. A code is unique per catalogue (case-insensitive).", "parameters": [idp], "requestBody": jbody(P + "CatalogueRequest"),
                     "responses": {**jok("201", "Created", ref(P + "CatalogueEntry")), **bad, **forb, **err}}}
        paths[base + "/reports/counts"] = {"get": {"tags": tag, "operationId": "get" + P + "Counts", "x-opes-product": prod, "description": "Record counts per form and status (plain counts, no formulas).", "responses": {**jok("200", "Counts", ref(P + "Counts")), **err}}}


def typed_modules_c(paths, schemas):
    """Configurable blueprint register modules 34-63 (D550, batch 11b). One identical 7-operation contract per module; flag api.<module> default OFF. Forms/states are the blueprint's; no field rules are invented."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    obj = {"type": "object", "additionalProperties": True}
    for mod, num, path, prod, forms in MODULES_C:
        P = "".join(w.capitalize() for w in mod.split("_"))
        fkeys = [f[0] for f in forms]
        sts = []
        for f in forms:
            for st in (f[1] or ["recorded"]):
                if st not in sts:
                    sts.append(st)
        schemas[P + "RecordRequest"] = {"type": "object", "required": ["formKey", "title"], "properties": {"formKey": s_("string", enum=fkeys), "facilityId": nul("string"), "title": s_("string", minLength=1, maxLength=200),
            "subjectRef": nul("string", maxLength=120, description="Free reference (e.g. a patient or resident number); not validated against another module"), "data": {**obj, "description": "The form's content as a JSON object (blueprint lists no fields)"}}}
        schemas[P + "RecordUpdate"] = {"type": "object", "required": ["expectedVersion"], "properties": {"expectedVersion": s_("integer", format="int64"), "title": nul("string"), "data": {**obj, "type": ["object", "null"]},
            "status": nul("string", enum=sts, description="Only the blueprint's next state for forms that have a flow; states cannot be skipped or reversed")}}
        schemas[P + "Record"] = {"type": "object", "required": ["id", "formKey", "title", "status", "version"], "properties": {"id": s_("string"), "formKey": s_("string", enum=fkeys), "facilityId": nul("string"), "title": s_("string"),
            "subjectRef": nul("string"), "data": obj, "status": s_("string", enum=sts), "createdBy": s_("string"), "createdAt": s_("string", format="date-time"), "updatedAt": s_("string", format="date-time"), "version": s_("integer", format="int64")}}
        schemas[P + "RecordPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref(P + "Record")), "nextCursor": nul("string")}}
        schemas[P + "CatalogueRequest"] = {"type": "object", "required": ["catalogueKey", "code", "labelEn"], "properties": {"catalogueKey": s_("string", minLength=1, maxLength=60), "code": s_("string", minLength=1, maxLength=60),
            "labelEn": s_("string", minLength=1), "labelFr": nul("string")}}
        schemas[P + "CatalogueEntry"] = {"type": "object", "required": ["id", "catalogueKey", "code", "labelEn", "active"], "properties": {"id": s_("string"), "catalogueKey": s_("string"), "code": s_("string"), "labelEn": s_("string"),
            "labelFr": nul("string"), "active": s_("boolean"), "createdAt": s_("string", format="date-time")}}
        schemas[P + "CataloguePage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref(P + "CatalogueEntry")), "nextCursor": nul("string")}}
        schemas[P + "Counts"] = {"type": "object", "required": ["module", "items"], "properties": {"module": s_("string"), "items": arr({"type": "object", "required": ["formKey", "status", "count"],
            "properties": {"formKey": s_("string"), "status": s_("string"), "count": s_("integer", format="int64")}})}}
        err = {"default": {"$ref": "#/components/responses/Problem"}}
        bad = {"400": {"$ref": "#/components/responses/Problem"}}
        nf = {"404": {"$ref": "#/components/responses/Problem"}}
        forb = {"403": {"$ref": "#/components/responses/Problem"}, "409": {"$ref": "#/components/responses/Problem"}}
        tag = [mod]
        idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
        pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
        cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
        base = "/api/v1/" + path
        paths[base + "/records"] = {
            "get": {"tags": tag, "operationId": "list" + P + "Records", "x-opes-product": prod, "parameters": [{"name": "formKey", "in": "query", "schema": s_("string", enum=fkeys)}, {"name": "status", "in": "query", "schema": s_("string", enum=sts)}] + cl,
                    "description": f"Blueprint module {num}. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).", "responses": {**jok("200", "Page", ref(P + "RecordPage")), **bad, **err}},
            "post": {"tags": tag, "operationId": "create" + P + "Record", "x-opes-product": prod, "description": "Admin or clinician (placeholder). Idempotent.", "parameters": [idp], "requestBody": jbody(P + "RecordRequest"),
                     "responses": {**jok("201", "Created", ref(P + "Record")), **bad, **forb, **err}}}
        paths[base + "/records/{id}"] = {
            "get": {"tags": tag, "operationId": "get" + P + "Record", "x-opes-product": prod, "parameters": [pid], "responses": {**jok("200", "OK", ref(P + "Record")), **nf, **err}},
            "patch": {"tags": tag, "operationId": "update" + P + "Record", "x-opes-product": prod, "description": "Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.", "parameters": [pid],
                      "requestBody": jbody(P + "RecordUpdate"), "responses": {**jok("200", "Updated", ref(P + "Record")), **bad, **forb, **nf, **err}}}
        paths[base + "/catalogue-entries"] = {
            "get": {"tags": tag, "operationId": "list" + P + "CatalogueEntries", "x-opes-product": prod, "description": "Clinic-configurable catalogue (nothing is seeded).", "parameters": [{"name": "catalogueKey", "in": "query", "schema": s_("string")}] + cl,
                    "responses": {**jok("200", "Page", ref(P + "CataloguePage")), **bad, **err}},
            "post": {"tags": tag, "operationId": "create" + P + "CatalogueEntry", "x-opes-product": prod, "description": "Admin only. A code is unique per catalogue (case-insensitive).", "parameters": [idp], "requestBody": jbody(P + "CatalogueRequest"),
                     "responses": {**jok("201", "Created", ref(P + "CatalogueEntry")), **bad, **forb, **err}}}
        paths[base + "/reports/counts"] = {"get": {"tags": tag, "operationId": "get" + P + "Counts", "x-opes-product": prod, "description": "Record counts per form and status (plain counts, no formulas).", "responses": {**jok("200", "Counts", ref(P + "Counts")), **err}}}


def typed_desk_roles(paths, schemas):
    """Desk login roles (D760-D766): the bed check-in action (hospital_operations), pricing an unpriced invoice line (revenue_cycle) and the server-side dry run of the catalogue import.
    Also records, on the operations the five DESK roles may call, which desk role is allowed (docs only: the roles themselves live in the services and in the expected-roles table)."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    err = {"default": {"$ref": "#/components/responses/Problem"}}
    bad = {"400": {"$ref": "#/components/responses/Problem"}}
    nf = {"404": {"$ref": "#/components/responses/Problem"}}
    forb = {"403": {"$ref": "#/components/responses/Problem"}, "409": {"$ref": "#/components/responses/Problem"}}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    pid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    # 1. bed check-in
    schemas["BedAssignmentRequest"] = {"type": "object", "required": ["bedId"], "properties": {"bedId": s_("string", minLength=1, description="A bed of inpatient_acute; it must be available"), "wardId": nul("string", description="Optional: must be the ward the bed belongs to")}}
    schemas["BedAssignment"] = {"type": "object", "required": ["item", "admissionId", "bedId", "replay"], "properties": {"item": ref("WorkItem"), "admissionId": s_("string", description="The inpatient_acute admission this created"), "bedId": s_("string"), "wardId": nul("string"),
        "replay": s_("boolean", description="true when the same Idempotency-Key was already applied: nothing new was admitted")}}
    paths["/api/v1/hospital-operations/worklist-items/{id}/bed-assignment"] = {"post": {"tags": ["hospital_operations"], "operationId": "assignBedToAdmissionRequest", "x-opes-product": "clinical-records",
        "description": "CLINICAL-RISK (bed occupancy). Admin or clinician. Bed check-in: puts the patient of an OPEN admission-queue item (the doctor's admission order) in a bed through inpatient_acute's own admission (bed occupied, admission recorded, event and audit there; nothing duplicated) and marks the request done. Only admission requests; a done or cancelled request is refused. Idempotent on the Idempotency-Key.",
        "parameters": [pid, idp], "requestBody": jbody("BedAssignmentRequest"), "responses": {**jok("201", "Admitted to the bed", ref("BedAssignment")), **bad, **forb, **nf, **err}}}
    # 2. price an unpriced invoice line
    schemas["PriceLineRequest"] = {"type": "object", "required": ["unitPrice"], "properties": {"unitPrice": s_("integer", format="int64", minimum=1, description="Whole XAF per unit, supplied by the caller. The server never guesses or looks up a price.")}}
    schemas["PricedInvoiceLine"] = {"type": "object", "required": ["invoice", "position", "replay"], "properties": {"invoice": ref("Invoice"), "position": s_("integer", description="Index of the line in invoice.lines"), "replay": s_("boolean", description="true when the line was already priced at exactly this price: nothing changed")}}
    paths["/api/v1/revenue-cycle/invoices/{id}/lines/{position}/price"] = {"post": {"tags": ["revenue_cycle"], "operationId": "priceInvoiceLine", "x-opes-product": "billing-payments",
        "description": "CLINICAL-RISK (billing). Admin or cashier. Prices ONE unpriced charge line (the clinic had no tariff for it) of an open invoice (draft, unpaid or partial) at the unit price supplied; subtotal, total and balance are recalculated from the lines in whole XAF. Locks the invoice; a paid or void invoice is refused (400); a line that is already priced is refused (400), pricing it again at the SAME price is a replay (nothing changes), at another price is 409. Audited; the pricing (who, when, price) is stored insert-only.",
        "parameters": [pid, {"name": "position", "in": "path", "required": True, "description": "Index of the line in invoice.lines (0 based)", "schema": s_("string")}], "requestBody": jbody("PriceLineRequest"),
        "responses": {**jok("200", "Priced", ref("PricedInvoiceLine")), **bad, **forb, **nf, **err}}}
    # 3. server-side dry run of the catalogue import
    imp = schemas["CatalogueImportRequest"]
    imp["description"] = "Either items (JSON) or csv (header kind,code,name,tariffCode[,active]); at most 2000 rows. With dryRun=true nothing is written: the response carries the would-be counts."
    imp["properties"]["dryRun"] = nul("boolean", description="true = validate and count only: no row, no audit entry is written. Default false.")
    schemas["CatalogueImportReject"] = {"type": "object", "required": ["row", "reason"], "properties": {"row": s_("integer", description="1-based row of the file"), "reason": s_("string")}}
    res = schemas["CatalogueImportResult"]
    res["required"] = ["created", "updated", "unchanged", "dryRun", "rejected", "rejects", "rejectsTruncated"]
    res["properties"].update({"dryRun": s_("boolean"), "rejected": s_("integer", description="Dry run only: rows that would be refused (a real import fails whole on the first bad row, so it is always 0 there)"),
        "rejects": arr(ref("CatalogueImportReject")), "rejectsTruncated": s_("boolean", description="true when more than 50 rows were rejected (only the first 50 are listed)")})
    op = paths["/api/v1/revenue-cycle/catalogue-items/import"]["post"]
    op["description"] += " dryRun=true (D766): the same validation and the same created/updated/unchanged decision per row, but nothing is written and a bad row is counted as rejected (with row number and reason) instead of failing the file."
    # 4. which DESK role may call what (documentation of the expected-roles table)
    def note(path, method, text):
        o = paths[path][method]
        o["description"] = (o.get("description", "") + " " + text).strip()
    hb = "/api/v1/hospital-operations"
    note(hb + "/queues/{queue}", "get", "Desk roles (D760) see ONLY their own queue (triage_nurse: triage, pharmacist: pharmacy, cashier: cashier, lab_technician: lab, radiographer: imaging); another queue is 403.")
    note(hb + "/worklist-items/{id}", "get", "A desk role reads only an item of its own queue (403 otherwise).")
    note(hb + "/worklist-items/{id}/complete", "post", "Also triage_nurse, lab_technician and radiographer for items of their own queue only (the cashier queue closes when the bill is paid).")
    note(hb + "/worklist-items/{id}/dispense", "post", "Also the pharmacist (pharmacy items only).")
    note(hb + "/check-ins", "post", "Also the triage_nurse.")
    rb = "/api/v1/revenue-cycle"
    for path, method in [(rb + "/invoices", "get"), (rb + "/invoices/{id}", "get"), (rb + "/invoices/{id}/payments", "get"), (rb + "/payments", "get"), (rb + "/payments/{id}", "get")]:
        note(path, method, "Also the cashier (D760).")
    note(rb + "/invoices/{id}/payments", "post", "Also the cashier (D760); invoices are still created by an admin.")
    db = "/api/v1/diagnostics"
    for path, method in [(db + "/lab-orders", "get"), (db + "/lab-orders/{id}", "get"), (db + "/lab-orders/{id}/specimen", "post"), (db + "/lab-orders/{id}/results", "post")]:
        note(path, method, "Also the lab_technician (D760); a lab technician cannot order or cancel.")
    for path, method in [(db + "/radiology-studies", "get"), (db + "/radiology-studies/{id}", "get"), (db + "/radiology-studies/{id}/complete", "post")]:
        note(path, method, "Also the radiographer (D760); a radiographer cannot order.")


def typed_w4_billing_standing(paths, schemas):
    """W4/W5 (D1120-D1129): platform billing terms per signed contract (grace days and what follows; UNCONFIGURED restricts nothing) and the tenant's own standing. Read-only never blocks care, reads or user administration."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    P = {"$ref": "#/components/responses/Problem"}
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("integer", format="int64", minimum=0), "description": "Current version of the billing terms (0 = never set)"}
    schemas["BillingTerms"] = {"type": "object", "required": ["tenantId", "version", "state", "unconfigured"], "properties": {
        "tenantId": s_("string"), "contractReference": nul("string"), "graceDays": nul("integer", minimum=0, description="null = UNCONFIGURED"), "afterGraceAction": nul("string", enum=["notify_only", "read_only"], description="null = UNCONFIGURED"),
        "overdueSince": nul("string", format="date-time"), "version": s_("integer", format="int64"), "updatedAt": nul("string", format="date-time"), "updatedBy": nul("string"),
        "state": s_("string", enum=["UNCONFIGURED", "CURRENT", "GRACE", "READ_ONLY", "OVERDUE_NO_RESTRICTION"]), "graceEndsAt": nul("string", format="date-time"), "unconfigured": s_("boolean")}}
    schemas["BillingTermsRequest"] = {"type": "object", "required": ["reason"], "properties": {"contractReference": nul("string", maxLength=120), "graceDays": nul("integer", minimum=0, maximum=3650),
        "afterGraceAction": nul("string", enum=["notify_only", "read_only"]), "reason": s_("string", minLength=1, maxLength=500, description="Set graceDays and afterGraceAction together, or neither (UNCONFIGURED)")}}
    schemas["BillingOverdueRequest"] = {"type": "object", "required": ["reason"], "properties": {"overdueSince": nul("string", format="date-time", description="null clears it"), "reason": s_("string", minLength=1, maxLength=500)}}
    schemas["BillingStanding"] = {"type": "object", "required": ["state", "restrictsWrites"], "properties": {
        "state": s_("string", enum=["UNCONFIGURED", "CURRENT", "GRACE", "READ_ONLY", "OVERDUE_NO_RESTRICTION"]), "graceEndsAt": nul("string", format="date-time"), "overdueSince": nul("string", format="date-time"),
        "restrictsWrites": s_("boolean", description="true only in READ_ONLY. Even then reads, care modules (including emergency), user administration and the sync push are never refused; other writes get 403 BILLING_READ_ONLY")}}
    tag, prod, sec = ["platform"], "platform", [{"bearerAuth": []}]
    tid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    b = "/api/v1/platform/control-plane/tenants/{id}"
    paths[b + "/billing-terms"] = {
        "get": {"tags": tag, "operationId": "getTenantBillingTerms", "x-opes-product": prod, "security": sec, "description": "Role: platform_admin. The tenant's contract billing terms and its computed standing.", "parameters": [tid], "responses": {**jok("200", "Terms", ref("BillingTerms")), "403": P, "404": P, "default": P}},
        "put": {"tags": tag, "operationId": "setTenantBillingTerms", "x-opes-product": prod, "security": sec, "description": "Role: platform_admin (checked before the body). Sets grace days and the action after grace for ONE signed contract; audited with a written reason and kept in an append-only history.",
                "parameters": [tid, ifm], "requestBody": jbody("BillingTermsRequest"), "responses": {**jok("200", "Saved", ref("BillingTerms")), "400": P, "403": P, "404": P, "409": P, "default": P}}}
    paths[b + "/billing-overdue"] = {"put": {"tags": tag, "operationId": "setTenantBillingOverdue", "x-opes-product": prod, "security": sec, "description": "Role: platform_admin. Marks (or clears with null) the date from which the tenant's platform invoice is overdue; audited.",
        "parameters": [tid], "requestBody": jbody("BillingOverdueRequest"), "responses": {**jok("200", "Saved", ref("BillingTerms")), "400": P, "403": P, "404": P, "default": P}}}
    paths["/api/v1/platform/billing-standing"] = {"get": {"tags": tag, "operationId": "getBillingStanding", "x-opes-product": prod, "description": "Roles: admin, saas_admin, clinician. The caller's own organisation's platform billing standing (for a banner).",
        "responses": {**jok("200", "Standing", ref("BillingStanding")), "403": P, "default": P}}}
def typed_w1_gates(paths, schemas):
    """W1 (D1000-D1013): per-tenant clinical logic gates (default OFF, FEATURE_NOT_ENABLED), gated dosing suggestions (BR-008/BR-009) with the clinic's drug-identifier mapping, and gated NEWS2 (BR-003)
    with clinic-configurable escalation levels (empty = UNSET). Also records the additive changes to the triage and decision-support contract."""
def typed_w4_sensitive_reads(paths, schemas):
    """W4 (D1105-D1109): sensitive-read audit (who viewed which HIV / pregnancy / configured record) and its per-tenant category data."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    P = {"$ref": "#/components/responses/Problem"}
    err, bad, forb, nf, pre, unp = {"default": P}, {"400": P}, {"403": P}, {"404": P}, {"412": P}, {"422": P}
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("integer", format="int64", minimum=0), "description": "Current version (0 = never set); 412 or 409 on mismatch"}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    # additive changes to the outpatient contract
    schemas["ClinicalAlert"]["required"].append("notice")
    schemas["ClinicalAlert"]["properties"]["notice"] = s_("string", description="Always says clinician review is required; an alert is decision support, never an automatic treatment order")
    schemas["TriageOutcome"]["required"].append("alertsEnabled")
    schemas["TriageOutcome"]["properties"]["alertsEnabled"] = s_("boolean", description="false: the gate decision_support_alerts is OFF, alerts is empty because the rule did not run")
    schemas["AlertRequest"]["required"] = ["vitals", "age"]
    schemas["AlertRequest"]["properties"]["age"] = s_("integer", minimum=0, maximum=150, description="Required: the age is never assumed")
    ob = paths["/api/v1/outpatient-clinical/preconsults"]["post"]
    ob["description"] += " Refused with FEATURE_NOT_ENABLED (403) while the tenant gate triage_scoring is OFF (the default); alerts are returned only when decision_support_alerts is ON."
    ob["responses"]["403"] = P
    oa = paths["/api/v1/outpatient-clinical/decision-support/alerts"]["post"]
    oa["description"] += " Refused with FEATURE_NOT_ENABLED (403) while the tenant gate decision_support_alerts is OFF (the default)."
    oa["responses"]["403"] = P
    # 1. gates
    schemas["ClinicalGate"] = {"type": "object", "required": ["gate", "rule", "enabled", "version"], "properties": {
        "gate": s_("string", enum=["triage_scoring", "decision_support_alerts", "news2_scoring", "dosing_suggestions", "paediatric_auto_dose"]), "rule": s_("string", description="Business rule id, e.g. BR-001"),
        "enabled": s_("boolean", description="Default false (OFF) for every tenant"), "signoffReference": nul("string"), "policyVersion": nul("string"), "changedBy": nul("string"),
        "changedAt": nul("string", format="date-time"), "version": s_("integer", format="int64", description="0 = never set")}}
    schemas["ClinicalGateList"] = {"type": "object", "required": ["gates"], "properties": {"gates": arr(ref("ClinicalGate"))}}
    schemas["ClinicalGateChangeRequest"] = {"type": "object", "required": ["gate", "enabled"], "properties": {"gate": s_("string", enum=["triage_scoring", "decision_support_alerts", "news2_scoring", "dosing_suggestions", "paediatric_auto_dose"]), "enabled": s_("boolean"),
        "signoffReference": nul("string", maxLength=300, description="Required (free text) when enabled=true"), "policyVersion": nul("string", maxLength=80, description="Required (free text) when enabled=true")}}
    schemas["ClinicalGateChange"] = {"type": "object", "required": ["id", "gate", "fromEnabled", "toEnabled", "changedBy", "changedAt"], "properties": {"id": s_("string"), "gate": s_("string"), "fromEnabled": s_("boolean"),
        "toEnabled": s_("boolean"), "signoffReference": nul("string"), "policyVersion": nul("string"), "changedBy": s_("string"), "changedAt": s_("string", format="date-time")}}
    schemas["ClinicalGateChangePage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("ClinicalGateChange")), "nextCursor": nul("string")}}
    tag, prod, sec = ["platform"], "platform", [{"bearerAuth": []}]
    base = "/api/v1/platform/clinical-gates"
    paths[base] = {"get": {"tags": tag, "operationId": "listClinicalGates", "x-opes-product": prod, "security": sec,
        "description": "The five per-tenant clinical logic gates (BR-001, BR-002, BR-003, BR-008, BR-009); every gate is OFF until signed. For the UI. Admin, platform_admin, saas_admin or clinician.", "responses": {**jok("200", "All five gates", ref("ClinicalGateList")), **forb, **err}}}
    paths[base] = {**paths[base], "put": {"tags": tag, "operationId": "setClinicalGate", "x-opes-product": prod, "security": sec,
        "description": "Admin or platform_admin only (role checked before the body). Turning a gate ON needs a sign-off reference and a policy version (free text). Audited (who, when, from/to, reference) and appended to the history. Idempotent on the Idempotency-Key; optimistic concurrency on If-Match.",
        "parameters": [ifm, idp],
        "requestBody": jbody("ClinicalGateChangeRequest"), "responses": {**jok("200", "Gate state", ref("ClinicalGate")), **bad, **forb, **pre, "409": P, **err}}}
    paths[base + "/history"] = {"get": {"tags": tag, "operationId": "listClinicalGateHistory", "x-opes-product": prod, "security": sec, "description": "Append-only history of gate changes, newest first. Admin or platform_admin.",
        "parameters": cl, "responses": {**jok("200", "Page", ref("ClinicalGateChangePage")), **forb, **err}}}
    # 2. dosing
    regimens = ["ARTEMETHER_LUMEFANTRINE", "PARACETAMOL", "AMOXICILLIN", "ORS", "METFORMIN", "AMLODIPINE", "SALBUTAMOL", "GENERIC"]
    schemas["DosingSuggestionRequest"] = {"type": "object", "required": ["drugId", "weightKg", "ageYears", "form", "unit", "freqTds", "contraindicatedChild"], "properties": {
        "drugId": s_("string", description="Drug identifier (stock item id). Mapped to a regimen by the clinic; never matched by name"), "weightKg": s_("number", exclusiveMinimum=0, description="The MEASURED weight; never estimated from age or sex"),
        "ageYears": s_("integer", minimum=0, maximum=150), "form": s_("string"), "unit": s_("string"), "freqTds": s_("string", description="Translated label supplied by the UI"), "contraindicatedChild": s_("string", description="Translated label supplied by the UI")}}
    schemas["DosingSuggestion"] = {"type": "object", "required": ["suitable", "dosage", "frequency", "durationDays", "quantityDispensed", "instructions", "formulaReason", "pediatricRegimen", "regimen", "pediatric", "guard", "notice"], "properties": {
        "suitable": s_("boolean"), "dosage": s_("string"), "frequency": s_("string"), "durationDays": s_("integer"), "quantityDispensed": s_("integer"), "instructions": s_("string"), "formulaReason": s_("string"), "warningNote": nul("string"),
        "pediatricRegimen": s_("boolean"), "regimen": s_("string", enum=regimens), "pediatric": s_("boolean"), "guard": s_("string", enum=["NOT_CONFIGURED"], description="No prescribing safety guard is active; this is never a safety check"),
        "notice": s_("string", description="Clinician review required")}}
    schemas["PaediatricDoseRequest"] = {"type": "object", "required": ["weightKg", "mgPerKg"], "properties": {"weightKg": s_("number", exclusiveMinimum=0), "mgPerKg": s_("number", exclusiveMinimum=0, description="Chosen by the prescriber; no default"),
        "concentrationMgPerMl": nul("number", exclusiveMinimum=0)}}
    schemas["PaediatricDose"] = {"type": "object", "required": ["mg", "guard", "notice"], "properties": {"mg": s_("number"), "ml": nul("number"), "guard": s_("string", enum=["NOT_CONFIGURED"]), "notice": s_("string")}}
    schemas["RegimenMapRequest"] = {"type": "object", "required": ["regimen", "signoffReference"], "properties": {"regimen": s_("string", enum=regimens), "signoffReference": s_("string", maxLength=300)}}
    schemas["RegimenMapEntry"] = {"type": "object", "required": ["drugId", "regimen", "signoffReference", "updatedBy", "updatedAt", "version"], "properties": {"drugId": s_("string"), "regimen": s_("string", enum=regimens),
        "signoffReference": s_("string"), "updatedBy": s_("string"), "updatedAt": s_("string", format="date-time"), "version": s_("integer", format="int64")}}
    schemas["RegimenMapPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("RegimenMapEntry")), "nextCursor": nul("string")}}
    tag, prod = ["orders_medication"], "platform"
    base = "/api/v1/orders-medication/dosing"
    paths[base + "/suggestions"] = {"post": {"tags": tag, "operationId": "suggestDosing", "x-opes-product": prod,
        "description": "CLINICAL-RISK (BR-008). Refused with FEATURE_NOT_ENABLED while dosing_suggestions is OFF (also paediatric_auto_dose for patients under 12 years or under 40 kg). 422 NOT_CONFIGURED when the clinic has not mapped this drug identifier (empty by default). Admin or clinician. Decision support only; guard is NOT_CONFIGURED.",
        "requestBody": jbody("DosingSuggestionRequest"), "responses": {**jok("200", "Suggestion", ref("DosingSuggestion")), **bad, **forb, **unp, **err}}}
    paths[base + "/paediatric-doses"] = {"post": {"tags": tag, "operationId": "calculatePaediatricDose", "x-opes-product": prod,
        "description": "CLINICAL-RISK (BR-009). Weight x mg/kg arithmetic only, no limits. Refused with FEATURE_NOT_ENABLED while paediatric_auto_dose is OFF. Admin or clinician.",
        "requestBody": jbody("PaediatricDoseRequest"), "responses": {**jok("200", "Dose", ref("PaediatricDose")), **bad, **forb, **err}}}
    paths[base + "/regimen-map"] = {"get": {"tags": tag, "operationId": "listRegimenMap", "x-opes-product": prod, "description": "The clinic's drug identifier to regimen mapping; empty by default (UNSET). Admin or clinician.",
        "parameters": cl, "responses": {**jok("200", "Page", ref("RegimenMapPage")), **forb, **err}}}
    paths[base + "/regimen-map/{drugId}"] = {"put": {"tags": tag, "operationId": "setRegimenMapEntry", "x-opes-product": prod, "description": "Admin only (role before body). Needs a sign-off reference. Optimistic concurrency on If-Match; audited.",
        "parameters": [{"name": "drugId", "in": "path", "required": True, "schema": s_("string")}, ifm], "requestBody": jbody("RegimenMapRequest"), "responses": {**jok("200", "Mapping", ref("RegimenMapEntry")), **bad, **forb, **pre, **err}}}
    # 3. NEWS2
    schemas["News2Request"] = {"type": "object", "required": ["ageYears", "respiratoryRate", "spo2Pct", "spo2Scale", "onSupplementalO2", "systolicBp", "heartRate", "temperatureCelsius", "avpu"], "properties": {
        "ageYears": s_("integer", minimum=18, maximum=150, description="Adults only (18 and over); no paediatric reuse"), "respiratoryRate": s_("number", minimum=0), "spo2Pct": s_("number", minimum=0),
        "spo2Scale": s_("string", enum=["SCALE_1", "SCALE_2"], description="Chosen explicitly by the clinician; SCALE_2 returns 422 until the clinical lead supplies its thresholds"),
        "onSupplementalO2": s_("boolean"), "systolicBp": s_("number", minimum=0), "heartRate": s_("number", minimum=0), "temperatureCelsius": s_("number", minimum=0), "avpu": s_("string", enum=["A", "V", "P", "U"])}}
    schemas["News2EscalationLevel"] = {"type": "object", "required": ["triggerCode", "responder", "responseTime", "signoffReference", "updatedBy", "updatedAt", "version"], "properties": {"triggerCode": s_("string", enum=["LOW", "RED_SINGLE_PARAMETER", "MEDIUM", "HIGH"]),
        "responder": s_("string"), "responseTime": s_("string"), "signoffReference": s_("string"), "updatedBy": s_("string"), "updatedAt": s_("string", format="date-time"), "version": s_("integer", format="int64")}}
    schemas["News2Result"] = {"type": "object", "required": ["score", "riskLevel", "sepsisScreeningRequired", "singleParameterRed", "redParameters", "parameterScores", "triggerCode", "responseConfigured", "notice"], "properties": {
        "score": s_("integer"), "riskLevel": s_("string", enum=["low", "medium", "high"]), "sepsisScreeningRequired": s_("boolean"), "singleParameterRed": s_("boolean", description="Any single parameter scored 3 (published red-score trigger)"),
        "redParameters": arr(s_("string")), "parameterScores": {"type": "object", "additionalProperties": s_("integer")}, "triggerCode": s_("string", enum=["LOW", "RED_SINGLE_PARAMETER", "MEDIUM", "HIGH"]),
        "responseConfigured": s_("boolean", description="false = the clinic has not set the responder for this trigger (UNSET)"), "response": {"oneOf": [ref("News2EscalationLevel"), {"type": "null"}]}, "notice": s_("string")}}
    schemas["News2EscalationLevelList"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("News2EscalationLevel"))}}
    schemas["News2EscalationRequest"] = {"type": "object", "required": ["triggerCode", "responder", "responseTime", "signoffReference"], "properties": {"triggerCode": s_("string", enum=["LOW", "RED_SINGLE_PARAMETER", "MEDIUM", "HIGH"]), "responder": s_("string", maxLength=200), "responseTime": s_("string", maxLength=200), "signoffReference": s_("string", maxLength=300)}}
    tag, prod = ["inpatient_acute"], "inpatient-ward-management"
    base = "/api/v1/inpatient-acute/news2"
    paths[base + "/evaluations"] = {"post": {"tags": tag, "operationId": "evaluateNews2", "x-opes-product": prod,
        "description": "CLINICAL-RISK (BR-003). Stateless, adults only. Refused with FEATURE_NOT_ENABLED while news2_scoring is OFF. Reports the published single-parameter red score; the responder per trigger comes from the clinic's configured levels (UNSET by default). Admin or clinician.",
        "requestBody": jbody("News2Request"), "responses": {**jok("200", "Score", ref("News2Result")), **bad, **forb, **unp, **err}}}
    paths[base + "/escalation-levels"] = {"get": {"tags": tag, "operationId": "listNews2EscalationLevels", "x-opes-product": prod, "description": "At most four rows (one per trigger); empty by default (UNSET).",
        "responses": {**jok("200", "Configured levels", ref("News2EscalationLevelList")), **forb, **err}}}
    paths[base + "/escalation-levels"]["put"] = {"tags": tag, "operationId": "setNews2EscalationLevel", "x-opes-product": prod, "description": "Admin only (role before body). Needs a sign-off reference. Optimistic concurrency on If-Match; audited.",
        "parameters": [ifm], "requestBody": jbody("News2EscalationRequest"),
        "responses": {**jok("200", "Level", ref("News2EscalationLevel")), **bad, **forb, "409": P, **err}}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    schemas["SensitiveReadEntry"] = {"type": "object", "required": ["id", "category", "recordKind", "recordId", "actorId", "actorRoles", "access", "viewedAt"], "properties": {
        "id": s_("string"), "category": s_("string"), "recordKind": s_("string"), "recordId": s_("string"), "patientId": nul("string"), "actorId": s_("string"), "actorRoles": s_("string"),
        "facilityId": nul("string"), "access": s_("string", enum=["view", "list"]), "viewedAt": s_("string", format="date-time")}}
    schemas["SensitiveReadPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/SensitiveReadEntry"}), "nextCursor": nul("string")}}
    schemas["SensitiveCategory"] = {"type": "object", "required": ["recordKind", "category", "enabled", "changedBy", "changedAt"], "properties": {
        "recordKind": s_("string"), "category": s_("string"), "enabled": s_("boolean"), "changedBy": s_("string"), "changedAt": s_("string", format="date-time")}}
    schemas["SensitiveCategoryList"] = {"type": "object", "required": ["categories"], "properties": {"categories": arr({"$ref": "#/components/schemas/SensitiveCategory"})}}
    schemas["SensitiveCategoryRequest"] = {"type": "object", "required": ["recordKind", "category", "enabled"], "properties": {
        "recordKind": s_("string", pattern="^[a-z0-9_]{2,60}$"), "category": s_("string", pattern="^[a-z0-9_]{2,40}$"), "enabled": s_("boolean", description="HIV and pregnancy record kinds are always audited and cannot be switched off")}}
    tag, prod = ["platform"], "platform"
    who = "Roles: admin, platform_admin. "
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    paths["/api/v1/platform/sensitive-reads"] = {"get": {"tags": tag, "operationId": "listSensitiveReads", "x-opes-product": prod, "description": who + "Who viewed which sensitive record and when, newest first (ids only, no clinical content). Append-only.",
        "parameters": [{"name": "patientId", "in": "query", "schema": s_("string")}, {"name": "category", "in": "query", "schema": s_("string")}, {"name": "actorId", "in": "query", "schema": s_("string")}] + cl,
        "responses": {**jok("200", "Page", ref("SensitiveReadPage")), "400": P, "403": P, "default": P}}}
    paths["/api/v1/platform/sensitive-categories"] = {
        "get": {"tags": tag, "operationId": "listSensitiveCategories", "x-opes-product": prod, "description": who + "Record kinds this tenant marks sensitive, beyond the built-in HIV and pregnancy kinds (data; none seeded).",
                "responses": {**jok("200", "Categories", ref("SensitiveCategoryList")), "403": P, "default": P}},
        "put": {"tags": tag, "operationId": "setSensitiveCategory", "x-opes-product": prod, "description": who + "Adds, changes or switches off one record kind. Audited. Idempotent on the key.",
                "parameters": [idp], "requestBody": jbody("SensitiveCategoryRequest"), "responses": {**jok("200", "Saved", ref("SensitiveCategory")), "400": P, "403": P, "409": P, "default": P}}}


def typed_w4_money_rules(paths, schemas):
    """W4 (D1110-D1119): money rules. Off-list price refusal with a supervisor override, manual mobile-money proof and finance reconciliation, refunds with dual control, per-tenant switch. No value is defined here."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    P = {"$ref": "#/components/responses/Problem"}
    err, bad, forb, nf, pre, unp = {"default": P}, {"400": P}, {"403": P}, {"404": P}, {"412": P}, {"422": P}
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("integer", format="int64", minimum=0), "description": "Current version (0 = never set); 412 or 409 on mismatch"}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    # additive changes to the outpatient contract
    schemas["ClinicalAlert"]["required"].append("notice")
    schemas["ClinicalAlert"]["properties"]["notice"] = s_("string", description="Always says clinician review is required; an alert is decision support, never an automatic treatment order")
    schemas["TriageOutcome"]["required"].append("alertsEnabled")
    schemas["TriageOutcome"]["properties"]["alertsEnabled"] = s_("boolean", description="false: the gate decision_support_alerts is OFF, alerts is empty because the rule did not run")
    schemas["AlertRequest"]["required"] = ["vitals", "age"]
    schemas["AlertRequest"]["properties"]["age"] = s_("integer", minimum=0, maximum=150, description="Required: the age is never assumed")
    ob = paths["/api/v1/outpatient-clinical/preconsults"]["post"]
    ob["description"] += " Refused with FEATURE_NOT_ENABLED (403) while the tenant gate triage_scoring is OFF (the default); alerts are returned only when decision_support_alerts is ON."
    ob["responses"]["403"] = P
    oa = paths["/api/v1/outpatient-clinical/decision-support/alerts"]["post"]
    oa["description"] += " Refused with FEATURE_NOT_ENABLED (403) while the tenant gate decision_support_alerts is OFF (the default)."
    oa["responses"]["403"] = P
    # 1. gates
    schemas["ClinicalGate"] = {"type": "object", "required": ["gate", "rule", "enabled", "version"], "properties": {
        "gate": s_("string", enum=["triage_scoring", "decision_support_alerts", "news2_scoring", "dosing_suggestions", "paediatric_auto_dose", "clinical_scores", "medication_safety", "blood_compatibility"]), "rule": s_("string", description="Business rule id, e.g. BR-001"),
        "enabled": s_("boolean", description="Default false (OFF) for every tenant"), "signoffReference": nul("string"), "policyVersion": nul("string"), "changedBy": nul("string"),
        "changedAt": nul("string", format="date-time"), "version": s_("integer", format="int64", description="0 = never set")}}
    schemas["ClinicalGateList"] = {"type": "object", "required": ["gates"], "properties": {"gates": arr(ref("ClinicalGate"))}}
    schemas["ClinicalGateChangeRequest"] = {"type": "object", "required": ["gate", "enabled"], "properties": {"gate": s_("string", enum=["triage_scoring", "decision_support_alerts", "news2_scoring", "dosing_suggestions", "paediatric_auto_dose", "clinical_scores", "medication_safety", "blood_compatibility"]), "enabled": s_("boolean"),
        "signoffReference": nul("string", maxLength=300, description="Required (free text) when enabled=true"), "policyVersion": nul("string", maxLength=80, description="Required (free text) when enabled=true")}}
    schemas["ClinicalGateChange"] = {"type": "object", "required": ["id", "gate", "fromEnabled", "toEnabled", "changedBy", "changedAt"], "properties": {"id": s_("string"), "gate": s_("string"), "fromEnabled": s_("boolean"),
        "toEnabled": s_("boolean"), "signoffReference": nul("string"), "policyVersion": nul("string"), "changedBy": s_("string"), "changedAt": s_("string", format="date-time")}}
    schemas["ClinicalGateChangePage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("ClinicalGateChange")), "nextCursor": nul("string")}}
    tag, prod, sec = ["platform"], "platform", [{"bearerAuth": []}]
    base = "/api/v1/platform/clinical-gates"
    paths[base] = {"get": {"tags": tag, "operationId": "listClinicalGates", "x-opes-product": prod, "security": sec,
        "description": "The five per-tenant clinical logic gates (BR-001, BR-002, BR-003, BR-008, BR-009); every gate is OFF until signed. For the UI. Admin, platform_admin, saas_admin or clinician.", "responses": {**jok("200", "All five gates", ref("ClinicalGateList")), **forb, **err}}}
    paths[base] = {**paths[base], "put": {"tags": tag, "operationId": "setClinicalGate", "x-opes-product": prod, "security": sec,
        "description": "Admin or platform_admin only (role checked before the body). Turning a gate ON needs a sign-off reference and a policy version (free text). Audited (who, when, from/to, reference) and appended to the history. Idempotent on the Idempotency-Key; optimistic concurrency on If-Match.",
        "parameters": [ifm, idp],
        "requestBody": jbody("ClinicalGateChangeRequest"), "responses": {**jok("200", "Gate state", ref("ClinicalGate")), **bad, **forb, **pre, "409": P, **err}}}
    paths[base + "/history"] = {"get": {"tags": tag, "operationId": "listClinicalGateHistory", "x-opes-product": prod, "security": sec, "description": "Append-only history of gate changes, newest first. Admin or platform_admin.",
        "parameters": cl, "responses": {**jok("200", "Page", ref("ClinicalGateChangePage")), **forb, **err}}}
    # 2. dosing
    regimens = ["ARTEMETHER_LUMEFANTRINE", "PARACETAMOL", "AMOXICILLIN", "ORS", "METFORMIN", "AMLODIPINE", "SALBUTAMOL", "GENERIC"]
    schemas["DosingSuggestionRequest"] = {"type": "object", "required": ["drugId", "weightKg", "ageYears", "form", "unit", "freqTds", "contraindicatedChild"], "properties": {
        "drugId": s_("string", description="Drug identifier (stock item id). Mapped to a regimen by the clinic; never matched by name"), "weightKg": s_("number", exclusiveMinimum=0, description="The MEASURED weight; never estimated from age or sex"),
        "ageYears": s_("integer", minimum=0, maximum=150), "form": s_("string"), "unit": s_("string"), "freqTds": s_("string", description="Translated label supplied by the UI"), "contraindicatedChild": s_("string", description="Translated label supplied by the UI")}}
    schemas["DosingSuggestion"] = {"type": "object", "required": ["suitable", "dosage", "frequency", "durationDays", "quantityDispensed", "instructions", "formulaReason", "pediatricRegimen", "regimen", "pediatric", "guard", "notice"], "properties": {
        "suitable": s_("boolean"), "dosage": s_("string"), "frequency": s_("string"), "durationDays": s_("integer"), "quantityDispensed": s_("integer"), "instructions": s_("string"), "formulaReason": s_("string"), "warningNote": nul("string"),
        "pediatricRegimen": s_("boolean"), "regimen": s_("string", enum=regimens), "pediatric": s_("boolean"), "guard": s_("string", enum=["NOT_CONFIGURED"], description="No prescribing safety guard is active; this is never a safety check"),
        "notice": s_("string", description="Clinician review required")}}
    schemas["PaediatricDoseRequest"] = {"type": "object", "required": ["weightKg", "mgPerKg"], "properties": {"weightKg": s_("number", exclusiveMinimum=0), "mgPerKg": s_("number", exclusiveMinimum=0, description="Chosen by the prescriber; no default"),
        "concentrationMgPerMl": nul("number", exclusiveMinimum=0)}}
    schemas["PaediatricDose"] = {"type": "object", "required": ["mg", "guard", "notice"], "properties": {"mg": s_("number"), "ml": nul("number"), "guard": s_("string", enum=["NOT_CONFIGURED"]), "notice": s_("string")}}
    schemas["RegimenMapRequest"] = {"type": "object", "required": ["regimen", "signoffReference"], "properties": {"regimen": s_("string", enum=regimens), "signoffReference": s_("string", maxLength=300)}}
    schemas["RegimenMapEntry"] = {"type": "object", "required": ["drugId", "regimen", "signoffReference", "updatedBy", "updatedAt", "version"], "properties": {"drugId": s_("string"), "regimen": s_("string", enum=regimens),
        "signoffReference": s_("string"), "updatedBy": s_("string"), "updatedAt": s_("string", format="date-time"), "version": s_("integer", format="int64")}}
    schemas["RegimenMapPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("RegimenMapEntry")), "nextCursor": nul("string")}}
    tag, prod = ["orders_medication"], "platform"
    base = "/api/v1/orders-medication/dosing"
    paths[base + "/suggestions"] = {"post": {"tags": tag, "operationId": "suggestDosing", "x-opes-product": prod,
        "description": "CLINICAL-RISK (BR-008). Refused with FEATURE_NOT_ENABLED while dosing_suggestions is OFF (also paediatric_auto_dose for patients under 12 years or under 40 kg). 422 NOT_CONFIGURED when the clinic has not mapped this drug identifier (empty by default). Admin or clinician. Decision support only; guard is NOT_CONFIGURED.",
        "requestBody": jbody("DosingSuggestionRequest"), "responses": {**jok("200", "Suggestion", ref("DosingSuggestion")), **bad, **forb, **unp, **err}}}
    paths[base + "/paediatric-doses"] = {"post": {"tags": tag, "operationId": "calculatePaediatricDose", "x-opes-product": prod,
        "description": "CLINICAL-RISK (BR-009). Weight x mg/kg arithmetic only, no limits. Refused with FEATURE_NOT_ENABLED while paediatric_auto_dose is OFF. Admin or clinician.",
        "requestBody": jbody("PaediatricDoseRequest"), "responses": {**jok("200", "Dose", ref("PaediatricDose")), **bad, **forb, **err}}}
    paths[base + "/regimen-map"] = {"get": {"tags": tag, "operationId": "listRegimenMap", "x-opes-product": prod, "description": "The clinic's drug identifier to regimen mapping; empty by default (UNSET). Admin or clinician.",
        "parameters": cl, "responses": {**jok("200", "Page", ref("RegimenMapPage")), **forb, **err}}}
    paths[base + "/regimen-map/{drugId}"] = {"put": {"tags": tag, "operationId": "setRegimenMapEntry", "x-opes-product": prod, "description": "Admin only (role before body). Needs a sign-off reference. Optimistic concurrency on If-Match; audited.",
        "parameters": [{"name": "drugId", "in": "path", "required": True, "schema": s_("string")}, ifm], "requestBody": jbody("RegimenMapRequest"), "responses": {**jok("200", "Mapping", ref("RegimenMapEntry")), **bad, **forb, **pre, **err}}}
    # 3. NEWS2
    schemas["News2Request"] = {"type": "object", "required": ["ageYears", "respiratoryRate", "spo2Pct", "spo2Scale", "onSupplementalO2", "systolicBp", "heartRate", "temperatureCelsius", "avpu"], "properties": {
        "ageYears": s_("integer", minimum=18, maximum=150, description="Adults only (18 and over); no paediatric reuse"), "respiratoryRate": s_("number", minimum=0), "spo2Pct": s_("number", minimum=0),
        "spo2Scale": s_("string", enum=["SCALE_1", "SCALE_2"], description="Chosen explicitly by the clinician; SCALE_2 returns 422 until the clinical lead supplies its thresholds"),
        "onSupplementalO2": s_("boolean"), "systolicBp": s_("number", minimum=0), "heartRate": s_("number", minimum=0), "temperatureCelsius": s_("number", minimum=0), "avpu": s_("string", enum=["A", "V", "P", "U"])}}
    schemas["News2EscalationLevel"] = {"type": "object", "required": ["triggerCode", "responder", "responseTime", "signoffReference", "updatedBy", "updatedAt", "version"], "properties": {"triggerCode": s_("string", enum=["LOW", "RED_SINGLE_PARAMETER", "MEDIUM", "HIGH"]),
        "responder": s_("string"), "responseTime": s_("string"), "signoffReference": s_("string"), "updatedBy": s_("string"), "updatedAt": s_("string", format="date-time"), "version": s_("integer", format="int64")}}
    schemas["News2Result"] = {"type": "object", "required": ["score", "riskLevel", "sepsisScreeningRequired", "singleParameterRed", "redParameters", "parameterScores", "triggerCode", "responseConfigured", "notice"], "properties": {
        "score": s_("integer"), "riskLevel": s_("string", enum=["low", "medium", "high"]), "sepsisScreeningRequired": s_("boolean"), "singleParameterRed": s_("boolean", description="Any single parameter scored 3 (published red-score trigger)"),
        "redParameters": arr(s_("string")), "parameterScores": {"type": "object", "additionalProperties": s_("integer")}, "triggerCode": s_("string", enum=["LOW", "RED_SINGLE_PARAMETER", "MEDIUM", "HIGH"]),
        "responseConfigured": s_("boolean", description="false = the clinic has not set the responder for this trigger (UNSET)"), "response": {"oneOf": [ref("News2EscalationLevel"), {"type": "null"}]}, "notice": s_("string")}}
    schemas["News2EscalationLevelList"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("News2EscalationLevel"))}}
    schemas["News2EscalationRequest"] = {"type": "object", "required": ["triggerCode", "responder", "responseTime", "signoffReference"], "properties": {"triggerCode": s_("string", enum=["LOW", "RED_SINGLE_PARAMETER", "MEDIUM", "HIGH"]), "responder": s_("string", maxLength=200), "responseTime": s_("string", maxLength=200), "signoffReference": s_("string", maxLength=300)}}
    tag, prod = ["inpatient_acute"], "inpatient-ward-management"
    base = "/api/v1/inpatient-acute/news2"
    paths[base + "/evaluations"] = {"post": {"tags": tag, "operationId": "evaluateNews2", "x-opes-product": prod,
        "description": "CLINICAL-RISK (BR-003). Stateless, adults only. Refused with FEATURE_NOT_ENABLED while news2_scoring is OFF. Reports the published single-parameter red score; the responder per trigger comes from the clinic's configured levels (UNSET by default). Admin or clinician.",
        "requestBody": jbody("News2Request"), "responses": {**jok("200", "Score", ref("News2Result")), **bad, **forb, **unp, **err}}}
    paths[base + "/escalation-levels"] = {"get": {"tags": tag, "operationId": "listNews2EscalationLevels", "x-opes-product": prod, "description": "At most four rows (one per trigger); empty by default (UNSET).",
        "responses": {**jok("200", "Configured levels", ref("News2EscalationLevelList")), **forb, **err}}}
    paths[base + "/escalation-levels"]["put"] = {"tags": tag, "operationId": "setNews2EscalationLevel", "x-opes-product": prod, "description": "Admin only (role before body). Needs a sign-off reference. Optimistic concurrency on If-Match; audited.",
        "parameters": [ifm], "requestBody": jbody("News2EscalationRequest"),
        "responses": {**jok("200", "Level", ref("News2EscalationLevel")), **bad, **forb, "409": P, **err}}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    schemas["InvoiceRequest"]["properties"]["priceOverrideReason"] = nul("string", maxLength=500, description="W4: a line whose unit price is not the clinic tariff price is refused (400) unless a supervisor (admin) gives this written reason; the override is recorded append-only")
    schemas["PaymentRequest"]["properties"]["proofReference"] = nul("string", maxLength=500, description="W4: proof of a manual mobile-money entry (required for mobile_money while the money rules are enforced); the transaction reference stays in reference and is checked for duplicates")
    schemas["PriceLineRequest"]["properties"]["overrideReason"] = nul("string", maxLength=500, description="W4: while the money rules are enforced a line with no list price is priced only by a supervisor (admin), with this written reason")
    schemas["Refund"] = {"type": "object", "required": ["id", "paymentId", "invoiceId", "amount", "reason", "status", "requestedBy", "requestedAt"], "properties": {
        "id": s_("string"), "facilityId": nul("string"), "paymentId": s_("string"), "invoiceId": s_("string"), "amount": s_("integer", format="int64", minimum=1), "reason": s_("string"),
        "status": s_("string", enum=["requested", "approved", "rejected"]), "requestedBy": s_("string"), "requestedAt": s_("string", format="date-time"), "decidedBy": nul("string"), "decidedAt": nul("string", format="date-time"), "decisionReason": nul("string")}}
    schemas["RefundPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/Refund"}), "nextCursor": nul("string")}}
    schemas["RefundRequest"] = {"type": "object", "required": ["paymentId", "amount", "reason"], "properties": {"paymentId": s_("string"), "amount": s_("integer", format="int64", minimum=1, description="Cannot exceed what is left of the payment after requested and approved refunds"), "reason": s_("string", minLength=1, maxLength=500)}}
    schemas["RefundDecisionRequest"] = {"type": "object", "required": ["decision", "reason"], "properties": {"decision": s_("string", enum=["approve", "reject"]), "reason": s_("string", minLength=1, maxLength=500)}}
    schemas["ReconcileRequest"] = {"type": "object", "required": ["statementReference"], "properties": {"statementReference": s_("string", minLength=1, maxLength=200, description="The merchant statement line that was checked"), "note": nul("string", maxLength=500)}}
    schemas["PaymentReconciliation"] = {"type": "object", "required": ["paymentId", "statementReference", "reconciledBy", "reconciledAt"], "properties": {"paymentId": s_("string"), "statementReference": s_("string"), "note": nul("string"), "reconciledBy": s_("string"), "reconciledAt": s_("string", format="date-time")}}
    schemas["PendingReconciliations"] = {"type": "object", "required": ["items"], "properties": {"items": arr({"$ref": "#/components/schemas/Payment"})}}
    schemas["MoneyRules"] = {"type": "object", "required": ["enforced", "tenantSet"], "properties": {"enforced": s_("boolean"), "tenantSet": s_("boolean", description="false: the platform default applies"), "updatedBy": nul("string"), "updatedAt": nul("string", format="date-time")}}
    schemas["MoneyRulesRequest"] = {"type": "object", "required": ["enforce", "reason"], "properties": {"enforce": s_("boolean"), "reason": s_("string", minLength=1, maxLength=500)}}
    tag, prod = ["revenue_cycle"], "billing-payments"
    b = "/api/v1/revenue-cycle"
    paths[b + "/refunds"] = {
        "get": {"tags": tag, "operationId": "listRefunds", "x-opes-product": prod, "description": "Roles: admin, cashier, clinician, saas_admin.", "parameters": [{"name": "status", "in": "query", "schema": s_("string", enum=["requested", "approved", "rejected"])}, {"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}],
                "responses": {**jok("200", "Page", ref("RefundPage")), "400": P, "403": P, "default": P}},
        "post": {"tags": tag, "operationId": "requestRefund", "x-opes-product": prod, "description": "Roles: admin, cashier. Requests a refund of a payment with a written reason. Nothing moves until a DIFFERENT supervisor approves (dual control).",
                 "parameters": [idp], "requestBody": jbody("RefundRequest"), "responses": {**jok("201", "Requested", ref("Refund")), "400": P, "403": P, "404": P, "409": P, "default": P}}}
    paths[b + "/refunds/{id}"] = {"get": {"tags": tag, "operationId": "getRefund", "x-opes-product": prod, "description": "Roles: admin, cashier, clinician, saas_admin.", "parameters": [{"name": "id", "in": "path", "required": True, "schema": s_("string")}],
                                          "responses": {**jok("200", "OK", ref("Refund")), "403": P, "404": P, "default": P}}}
    paths[b + "/refunds/{id}/decision"] = {"post": {"tags": tag, "operationId": "decideRefund", "x-opes-product": prod, "description": "Role: admin (supervisor), and never the person who requested it. A written reason is required for approve and reject. Approval reopens the invoice balance by the refunded amount.",
        "parameters": [{"name": "id", "in": "path", "required": True, "schema": s_("string")}, idp], "requestBody": jbody("RefundDecisionRequest"), "responses": {**jok("200", "Decided", ref("Refund")), "400": P, "403": P, "404": P, "409": P, "default": P}}}
    paths[b + "/payments/{id}/reconciliation"] = {"post": {"tags": tag, "operationId": "reconcilePayment", "x-opes-product": prod, "description": "Role: admin (finance), not the person who recorded the payment. Marks a manual mobile-money, bank or insurance entry reconciled after the merchant statement was checked.",
        "parameters": [{"name": "id", "in": "path", "required": True, "schema": s_("string")}, idp], "requestBody": jbody("ReconcileRequest"), "responses": {**jok("201", "Reconciled", ref("PaymentReconciliation")), "400": P, "403": P, "404": P, "409": P, "default": P}}}
    paths[b + "/reconciliations/pending"] = {"get": {"tags": tag, "operationId": "listPendingReconciliations", "x-opes-product": prod, "description": "Role: admin. Non-cash payments not yet reconciled, oldest first.",
        "parameters": [{"$ref": "#/components/parameters/Limit"}], "responses": {**jok("200", "Pending", ref("PendingReconciliations")), "403": P, "default": P}}}
    paths[b + "/money-rules"] = {
        "get": {"tags": tag, "operationId": "getMoneyRules", "x-opes-product": prod, "description": "Roles: admin, cashier, clinician, saas_admin. Whether the price list and mobile-money proof rules are enforced for this tenant.", "responses": {**jok("200", "Rules", ref("MoneyRules")), "403": P, "default": P}},
        "put": {"tags": tag, "operationId": "setMoneyRules", "x-opes-product": prod, "description": "Role: admin. Switches the rules for this tenant with a written reason; audited.", "parameters": [idp], "requestBody": jbody("MoneyRulesRequest"),
                "responses": {**jok("200", "Saved", ref("MoneyRules")), "400": P, "403": P, "409": P, "default": P}}}


def typed_rule_policies(paths, schemas):
    """D1200-D1210: versioned, effective-dated, maker-checker rule policies (every clinical/commercial rule is data). No rule value is defined here: the default is the legacy-ported set."""
    s_ = lambda t, **k: {"type": t, **k}
    nul = lambda t, **k: {"type": [t, "null"], **k}
    arr = lambda items: {"type": "array", "items": items}
    ref = lambda n: {"$ref": "#/components/schemas/" + n}
    P = {"$ref": "#/components/responses/Problem"}
    err, bad, forb, nf, pre, con = {"default": P}, {"400": P}, {"403": P}, {"404": P}, {"412": P}, {"409": P}
    ifm = {"name": "If-Match", "in": "header", "required": True, "schema": s_("integer", format="int64", minimum=0), "description": "Propose: the family's latest version number you saw (0 = none yet). Approve/reject: the proposal's version number. 412 on mismatch"}
    idp = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
    fam = {"name": "family", "in": "path", "required": True, "schema": s_("string"), "description": "Rule family key, for example triage_scoring"}
    vid = {"name": "id", "in": "path", "required": True, "schema": s_("string")}
    cl = [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}]
    params = {"type": "object", "additionalProperties": True, "description": "The full parameter set of the family (never a patch). Shape is family specific; GET the family to see the default"}
    schemas["RulePolicyFamily"] = {"type": "object", "required": ["family", "rule", "activeVersionNo", "activeLabel", "latestVersionNo", "pendingProposals"], "properties": {"family": s_("string"), "rule": s_("string", description="Business rule id, e.g. BR-001"),
        "activeVersionNo": s_("integer", description="0 = the default legacy-ported policy"), "activeLabel": s_("string"), "latestVersionNo": s_("integer"), "pendingProposals": s_("integer")}}
    schemas["RulePolicyFamilyList"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("RulePolicyFamily"))}}
    schemas["RulePolicy"] = {"type": "object", "required": ["family", "rule", "activeVersionNo", "activeLabel", "activeIsDefault", "activeParams", "defaultParams", "defaultLabel", "latestVersionNo"], "properties": {"family": s_("string"), "rule": s_("string"),
        "activeVersionNo": s_("integer"), "activeLabel": s_("string"), "activeIsDefault": s_("boolean"), "activeParams": params, "defaultParams": params, "defaultLabel": s_("string", description="legacy-ported, owner-provisional"), "latestVersionNo": s_("integer", description="Use as If-Match when proposing")}}
    schemas["RulePolicyVersion"] = {"type": "object", "required": ["id", "family", "versionNo", "label", "signoffReference", "effectiveFrom", "appliesFrom", "params", "status", "maker", "proposedAt"], "properties": {"id": s_("string"), "family": s_("string"), "versionNo": s_("integer"),
        "label": s_("string"), "signoffReference": s_("string"), "effectiveFrom": s_("string", format="date-time"), "appliesFrom": s_("string", format="date-time", description="The later of effectiveFrom and the approval time; a version never applies before it was approved"),
        "params": params, "status": s_("string", enum=["draft", "approved", "rejected"]), "maker": s_("string"), "proposedAt": s_("string", format="date-time"), "checker": nul("string"), "decidedAt": nul("string", format="date-time"), "decisionNote": nul("string")}}
    schemas["RulePolicyVersionPage"] = {"type": "object", "required": ["items"], "properties": {"items": arr(ref("RulePolicyVersion")), "nextCursor": nul("string")}}
    schemas["RulePolicyProposeRequest"] = {"type": "object", "required": ["label", "signoffReference", "params"], "properties": {"label": s_("string", maxLength=200, description="Free text; the default's own label is reserved"), "effectiveFrom": nul("string", format="date-time"),
        "signoffReference": s_("string", maxLength=300), "params": params}}
    schemas["RulePolicyDecisionRequest"] = {"type": "object", "properties": {"note": nul("string", maxLength=1000, description="Required when rejecting")}}
    tag, prod, sec = ["platform"], "platform", [{"bearerAuth": []}]
    base = "/api/v1/platform/rule-policies"
    paths[base] = {"get": {"tags": tag, "operationId": "listRulePolicyFamilies", "x-opes-product": prod, "security": sec, "description": "Every configurable rule family with the version in force. Admin, platform_admin, saas_admin or clinician.",
        "responses": {**{"200": {"description": "Families", "content": {"application/json": {"schema": ref("RulePolicyFamilyList")}}}}, **forb, **err}}}
    paths[base + "/{family}"] = {"get": {"tags": tag, "operationId": "getRulePolicy", "x-opes-product": prod, "security": sec, "parameters": [fam],
        "description": "The parameters in force for this tenant and the legacy-ported default (version 0, 'legacy-ported, owner-provisional'). Admin, platform_admin, saas_admin or clinician.",
        "responses": {**{"200": {"description": "Policy", "content": {"application/json": {"schema": ref("RulePolicy")}}}}, **forb, **nf, **err}}}
    paths[base + "/{family}/versions"] = {"get": {"tags": tag, "operationId": "listRulePolicyVersions", "x-opes-product": prod, "security": sec, "parameters": [fam] + cl,
        "description": "Every version ever proposed, newest first (insert-only: approved, rejected and superseded versions are all kept). Same roles as the read.",
        "responses": {**{"200": {"description": "Page", "content": {"application/json": {"schema": ref("RulePolicyVersionPage")}}}}, **forb, **nf, **err}},
        "post": {"tags": tag, "operationId": "proposeRulePolicyVersion", "x-opes-product": prod, "security": sec, "parameters": [fam, ifm, idp],
        "description": "Admin or platform_admin only (role checked before the path or body). Proposes the full parameter set as a DRAFT; nothing changes until a DIFFERENT admin approves. Idempotent on the Idempotency-Key; If-Match = latest version number. Audited.",
        "requestBody": {"required": True, "content": {"application/json": {"schema": ref("RulePolicyProposeRequest")}}},
        "responses": {**{"200": {"description": "Draft version", "content": {"application/json": {"schema": ref("RulePolicyVersion")}}}}, **bad, **forb, **nf, **pre, **con, **err}}}
    for action, verb in (("approve", "Approves"), ("reject", "Rejects")):
        paths[base + "/{family}/versions/{id}/" + action] = {"post": {"tags": tag, "operationId": action + "RulePolicyVersion", "x-opes-product": prod, "security": sec, "parameters": [fam, vid, ifm, idp],
            "description": verb + " a draft. Admin or platform_admin; the proposer cannot decide their own proposal (409). A decided version is final. " + ("It applies from the later of its effective time and now." if action == "approve" else "A reason (note) is required."),
            "requestBody": {"required": False, "content": {"application/json": {"schema": ref("RulePolicyDecisionRequest")}}},
            "responses": {**{"200": {"description": "Decided version", "content": {"application/json": {"schema": ref("RulePolicyVersion")}}}}, **bad, **forb, **nf, **pre, **con, **err}}}
    schemas["TriageOutcome"]["required"] += ["scorePolicyVersion", "scorePolicyLabel"]
    schemas["TriageOutcome"]["properties"]["scorePolicyVersion"] = s_("integer", description="Rule policy version used for the score (0 = default legacy-ported)")
    schemas["TriageOutcome"]["properties"]["scorePolicyLabel"] = s_("string")
    # D1204/D1205: decision-support alerts and NEWS2 report the policy version they ran under
    schemas["TriageOutcome"]["required"] += ["alertsPolicyVersion", "alertsPolicyLabel"]
    schemas["TriageOutcome"]["properties"]["alertsPolicyVersion"] = s_("integer", description="Rule policy version used for the alerts (0 = default legacy-ported)")
    schemas["TriageOutcome"]["properties"]["alertsPolicyLabel"] = s_("string")
    schemas["AlertList"]["required"] += ["policyVersion", "policyLabel"]
    schemas["AlertList"]["properties"]["policyVersion"] = s_("integer", description="Rule policy version used (0 = default legacy-ported)")
    schemas["AlertList"]["properties"]["policyLabel"] = s_("string")
    schemas["News2Result"]["required"] += ["policyVersion", "policyLabel"]
    schemas["News2Result"]["properties"]["policyVersion"] = s_("integer", description="Rule policy version used (0 = default legacy-ported)")
    schemas["News2Result"]["properties"]["policyLabel"] = s_("string")
    schemas["DosingSuggestion"]["required"] += ["policyVersion", "policyLabel"]
    schemas["DosingSuggestion"]["properties"]["policyVersion"] = s_("integer", description="Rule policy version used (0 = default legacy-ported)")
    schemas["DosingSuggestion"]["properties"]["policyLabel"] = s_("string")


def build():
    paths, schemas, tags = {}, {}, []
    for mod, resources in MODULES.items():
        tags.append({"name": mod})
        for res in resources:
            if (mod, res) in TYPED:
                continue
            name = pascal(singular(res))
            schemas[name] = {
                "type": "object",
                "required": ["id", "tenantId", "version"],
                "properties": {
                    "id": {"type": "string"},
                    "tenantId": {"type": "string"},
                    "facilityId": {"type": ["string", "null"], "description": "null for organisation-wide records"},
                    "version": {"type": "integer", "format": "int64"},
                    "createdAt": {"type": "string", "format": "date-time"},
                    "updatedAt": {"type": "string", "format": "date-time"},
                    "data": {"type": "object", "additionalProperties": True,
                             "description": "Placeholder: module PR defines the typed fields."},
                },
            }
            schemas[name + "Page"] = {
                "type": "object", "required": ["items"],
                "properties": {"items": {"type": "array", "items": {"$ref": f"#/components/schemas/{name}"}},
                               "nextCursor": {"type": ["string", "null"]}},
            }
            base = f"/api/v1/{mod.replace('_', '-')}/{res}"
            err = {"default": {"$ref": "#/components/responses/Problem"}}
            listing = {
                "tags": [mod], "operationId": f"list{pascal(res)}",
                "parameters": [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}],
                "responses": {"200": {"description": "Page", "content": {"application/json": {
                    "schema": {"$ref": f"#/components/schemas/{name}Page"}}}}, **err},
            }
            getter = {
                "tags": [mod], "operationId": f"get{name}",
                "parameters": [{"name": "id", "in": "path", "required": True, "schema": {"type": "string"}}],
                "responses": {"200": {"description": "OK", "content": {"application/json": {
                    "schema": {"$ref": f"#/components/schemas/{name}"}}}},
                              "404": {"$ref": "#/components/responses/Problem"}, **err},
            }
            paths[base] = {"get": listing}
            paths[base + "/{id}"] = {"get": getter}
            if res not in READ_ONLY:
                params = [{"$ref": "#/components/parameters/IdempotencyKey"}] if res in IDEMPOTENT else []
                if res in IDEMPOTENT:
                    params[0] = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
                else:
                    params = [{"$ref": "#/components/parameters/IdempotencyKey"}]
                paths[base]["post"] = {
                    "tags": [mod], "operationId": f"create{name}", "parameters": params,
                    "requestBody": {"required": True, "content": {"application/json": {
                        "schema": {"$ref": f"#/components/schemas/{name}"}}}},
                    "responses": {"201": {"description": "Created", "content": {"application/json": {
                        "schema": {"$ref": f"#/components/schemas/{name}"}}}},
                                  "409": {"$ref": "#/components/responses/Problem"}, **err},
                }
                paths[base + "/{id}"]["put"] = {
                    "tags": [mod], "operationId": f"update{name}",
                    "parameters": [{"name": "id", "in": "path", "required": True, "schema": {"type": "string"}},
                                   {"name": "If-Match", "in": "header", "required": True, "schema": {"type": "string"},
                                    "description": "Record version (optimistic concurrency)"}],
                    "requestBody": {"required": True, "content": {"application/json": {
                        "schema": {"$ref": f"#/components/schemas/{name}"}}}},
                    "responses": {"200": {"description": "Updated", "content": {"application/json": {
                        "schema": {"$ref": f"#/components/schemas/{name}"}}}},
                                  "409": {"$ref": "#/components/responses/Problem"},
                                  "412": {"$ref": "#/components/responses/Problem"}, **err},
                }
    # Generic resources that carry an API product (GovernanceContractTest requires x-opes-product on every governance operation)
    for _p in ("/api/v1/governance/document-templates", "/api/v1/governance/document-templates/{id}"):
        for _op in paths.get(_p, {}).values():
            _op.setdefault("x-opes-product", "platform-governance")
    paths["/api/v1/governance/document-templates/{id}/versions"] = {"get": {"tags": ["governance"], "operationId": "listDocumentTemplateVersions", "x-opes-product": "platform-governance",
        "description": "Immutable version history of a document template, newest first.",
        "parameters": [{"name": "id", "in": "path", "required": True, "schema": {"type": "string"}}, {"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}],
        "responses": {"200": {"description": "Page", "content": {"application/json": {"schema": {"type": "object", "required": ["items"], "properties": {"items": {"type": "array", "items": {"type": "object", "additionalProperties": True}}, "nextCursor": {"type": ["string", "null"]}}}}}},
                      "404": {"$ref": "#/components/responses/Problem"}, "default": {"$ref": "#/components/responses/Problem"}}}}
    typed_patient_access(paths, schemas)
    typed_outpatient_clinical(paths, schemas)
    typed_orders_medication(paths, schemas)
    typed_diagnostics(paths, schemas)
    typed_inpatient_acute(paths, schemas)
    typed_clinical_remainders(paths, schemas)
    typed_revenue_cycle(paths, schemas)
    typed_cash(paths, schemas)
    typed_tariff_ledger(paths, schemas)
    typed_programs_and_alerts(paths, schemas)
    typed_tb_and_emergency(paths, schemas)
    typed_patient_engagement(paths, schemas)
    typed_governance(paths, schemas)
    typed_staff_payslips(paths, schemas)
    typed_hospital_operations(paths, schemas)
    typed_care_workflow(paths, schemas)
    typed_payment_gateways(paths, schemas)
    typed_audit_and_ai(paths, schemas)
    typed_migrations(paths, schemas)
    typed_research(paths, schemas)
    typed_deid_exports(paths, schemas)
    typed_staff_shifts(paths, schemas)
    typed_staff_credentials(paths, schemas)
    typed_remote_consults(paths, schemas)
    typed_migrations_5b(paths, schemas)
    typed_migrations_6e(paths, schemas)
    typed_migrations_6e_tariff(paths, schemas)
    typed_migrations_6e_admin(paths, schemas)
    typed_migrations_6j_research(paths, schemas)
    typed_interop_partners(paths, schemas)
    typed_api_keys(paths, schemas)
    typed_roles(paths, schemas)
    typed_sync_review(paths, schemas)
    typed_integration_gateway(paths, schemas)
    typed_my_subscription(paths, schemas)
    typed_webhooks(paths, schemas)
    typed_migrations_5c(paths, schemas)
    typed_migrations_6j_consults(paths, schemas)
    typed_migrations_6j_audit(paths, schemas)
    typed_mpi_duplicates(paths, schemas)
    typed_control_plane(paths, schemas)
    typed_tenant_flag_admin(paths, schemas)
    typed_platform_ops_6n(paths, schemas)
    typed_ops_remainders_10c(paths, schemas)
    typed_pricing(paths, schemas)
    typed_pricing_config(paths, schemas)
    typed_pay_config(paths, schemas)
    typed_w3_diagnostics(paths, schemas)
    typed_w3_inpatient(paths, schemas)
    typed_w3_consultation(paths, schemas)
    typed_platform_pricing(paths, schemas)
    typed_user_memberships(paths, schemas)
    typed_identity(paths, schemas)
    typed_modules_c(paths, schemas)
    typed_desk_roles(paths, schemas)
    typed_w1_gates(paths, schemas)
    typed_w4_money_rules(paths, schemas)
    typed_g1_flow(paths, schemas)
    typed_w4_billing_standing(paths, schemas)
    typed_w4_sensitive_reads(paths, schemas)
    typed_op_registers(paths, schemas)
    typed_registers(paths, schemas)
    typed_w1_rx(paths, schemas)
    typed_g1_ordering(paths, schemas)
    tags.extend({"name": r[0]} for r in REGISTERS)
    for _m in MODULES_C:
        tags.append({"name": _m[0]})
    for _m in REGISTER_MODULES:
        tags.append({"name": _m[0]})
    typed_11a_a(paths, schemas)
    typed_g3_quality(paths, schemas)
    typed_g5_policy(paths, schemas)
    typed_g5_docservices(paths, schemas)
    typed_g5_roi(paths, schemas)
    typed_g5_him(paths, schemas)
    typed_g5_sw(paths, schemas)
    typed_g5_ltc(paths, schemas)
    typed_g5_school(paths, schemas)
    typed_g5_corr(paths, schemas)
    typed_g5_vig(paths, schemas)
    typed_g5_mdm(paths, schemas)
    typed_g5_population(paths, schemas)
    typed_std_charity_donor_grants(paths, schemas)
    typed_std_budgeting_treasury_assets(paths, schemas)
    typed_std_clinical_coding_cdi(paths, schemas)
    typed_std_contact_centre(paths, schemas)
    typed_std_chw_mobile(paths, schemas)
    typed_std_forensic_medico_legal(paths, schemas)
    typed_std_occupational_health(paths, schemas)
    typed_std_home_health_palliative(paths, schemas)
    typed_std_transplant_management(paths, schemas)
    typed_std_sports_pain_integrative(paths, schemas)
    typed_std_fertility_ivf(paths, schemas)
    typed_std_dermatology_wound_care(paths, schemas)
    typed_std_clinical_nutrition(paths, schemas)
    typed_std_rehabilitation(paths, schemas)
    typed_std_behavioural_health(paths, schemas)
    typed_specialty_pack(paths, schemas)
    typed_m24_paediatrics(paths, schemas)
    typed_m28_oncology_reference(paths, schemas)
    typed_operations_pack(paths, schemas)
    typed_11a_c(paths, schemas, tags)
    typed_11a_d(paths, schemas)
    for m in CLINIC_FORMS_11A_D: tags.append({"name": m[0]})
    typed_11a_b(paths, schemas)
    typed_modules_pack(paths, schemas, tags)
    typed_stock_fefo(paths, schemas)
    typed_stock_control(paths, schemas)
    typed_rule_policies(paths, schemas)
    typed_standards_pack(paths, schemas)
    # platform sync
    schemas["SyncChange"] = {"type": "object", "required": ["opId", "entity", "recordId", "baseVersion", "action"],
                             "properties": {"opId": {"type": "string"}, "entity": {"type": "string"},
                                            "recordId": {"type": "string"}, "facilityId": {"type": ["string", "null"]},
                                            "baseVersion": {"type": "integer", "format": "int64"},
                                            "action": {"type": "string", "enum": ["UPSERT", "DELETE"]},
                                            "payload": {"type": "object", "additionalProperties": True}}}
    schemas["SyncResult"] = {"type": "object", "required": ["opId", "status"],
                             "properties": {"opId": {"type": "string"}, "status": {"type": "string", "enum": [
                                 "APPLIED", "DUPLICATE", "CONFLICT", "REVIEW_QUEUED", "REJECTED"]},
                                            "version": {"type": ["integer", "null"], "format": "int64"},
                                            "detail": {"type": ["string", "null"]}}}
    tags.append({"name": "platform"})
    paths["/api/v1/sync/push"] = {"post": {
        "tags": ["platform"], "operationId": "syncPush", "description": "Feature-flagged (opes.sync.enabled).",
        "parameters": [{"name": "X-Device-Id", "in": "header", "required": False, "schema": {"type": "string", "maxLength": 128, "pattern": "^[A-Za-z0-9._:-]{1,128}$"}, "description": "Optional device identifier recorded with each operation (sync recovery, per-device listing)."}],
        "requestBody": {"required": True, "content": {"application/json": {"schema": {
            "type": "object", "properties": {"changes": {"type": "array", "items": {"$ref": "#/components/schemas/SyncChange"}}}}}}},
        "responses": {"200": {"description": "Per-change results", "content": {"application/json": {"schema": {
            "type": "array", "items": {"$ref": "#/components/schemas/SyncResult"}}}}},
                      "default": {"$ref": "#/components/responses/Problem"}}}}
    paths["/api/v1/sync/pull"] = {"get": {
        "tags": ["platform"], "operationId": "syncPull",
        "parameters": [{"name": "cursor", "in": "query", "schema": {"type": "integer", "format": "int64", "default": 0}},
                       {"$ref": "#/components/parameters/Limit"}],
        "responses": {"200": {"description": "Page"}, "default": {"$ref": "#/components/responses/Problem"}}}}

    for pv in paths.values():
        for op in pv.values():
            op["summary"] = op["operationId"]
    schemas["ApiFlags"] = {"type": "object", "required": ["flags"], "properties": {"flags": {"type": "object", "additionalProperties": {"type": "boolean"},
        "description": "api.<module> switches of the caller's own tenant, keyed by module name (patient_access, ...). false = off."}}}
    paths["/api/v1/platform/api-flags"] = {"get": {"tags": ["platform"], "operationId": "getApiFlags", "x-opes-product": "platform", "security": [{"bearerAuth": []}],
        "description": "Read-only; the tenant comes from the verified token. A module whose flag is off answers 404 on its own endpoints.",
        "responses": {"200": {"description": "Flags", "content": {"application/json": {"schema": ref("ApiFlags")}}}, "default": {"$ref": "#/components/responses/Problem"}}}}
    spec = {
        "openapi": "3.1.0",
        "info": {"title": "OPES Health Platform API", "version": "1.0.0",
                 "description": "Contract-first API (v1). Errors are RFC 9457 problem details; lists use cursor pagination; "
                                "create/payment endpoints take an Idempotency-Key. Generated by scripts/generate-openapi.py."},
        "servers": [{"url": "/"}],
        "security": [{"bearerAuth": []}, {"apiKeyAuth": []}],
        "tags": tags,
        "paths": paths,
        "components": {
            "securitySchemes": {"bearerAuth": {"type": "http", "scheme": "bearer", "bearerFormat": "JWT"},
                                "apiKeyAuth": {"type": "http", "scheme": "ApiKey", "description": "Partner API key, 'Authorization: ApiKey opk_...'. Only when the platform flag opes.api-keys.enabled and the tenant flag api.keys are on; "
                                               "scoped per x-opes-product (read/write); 401 invalid key, 403 missing scope, 429 rate limited with Retry-After."}},
            "parameters": {
                "Cursor": {"name": "cursor", "in": "query", "schema": {"type": "string"}},
                "Limit": {"name": "limit", "in": "query", "schema": {"type": "integer", "minimum": 1, "maximum": 500, "default": 50}},
                "IdempotencyKey": {"name": "Idempotency-Key", "in": "header", "required": False, "schema": {"type": "string", "maxLength": 128}},
                "IdempotencyKeyRequired": {"name": "Idempotency-Key", "in": "header", "required": True, "schema": {"type": "string", "maxLength": 128}},
            },
            "responses": {"Problem": {"description": "RFC 9457 problem details", "content": {
                "application/problem+json": {"schema": {"$ref": "#/components/schemas/ProblemDetail"}}}},
                "RateLimited": {"description": "Rate limit exceeded (API key path); RFC 9457 problem details with a Retry-After header (seconds)", "headers": {"Retry-After": {"schema": {"type": "integer"}}},
                                "content": {"application/problem+json": {"schema": {"$ref": "#/components/schemas/ProblemDetail"}}}}},
            "schemas": {"ProblemDetail": {"type": "object", "properties": {
                "type": {"type": "string", "format": "uri"}, "title": {"type": "string"}, "status": {"type": "integer"},
                "detail": {"type": "string"}, "instance": {"type": "string"}}}, **schemas},
        },
    }

    events = {"version": 1, "envelope": {
        "eventId": "uuid", "tenantId": "string", "facilityId": "string|null", "eventType": "string",
        "schemaVersion": "int", "occurredAt": "date-time", "aggregateType": "string", "aggregateId": "string",
        "payload": "object"}, "modules": {}}
    for mod, resources in MODULES.items():
        evs = []
        for res in resources:
            if (mod, res) in TYPED:
                continue
            agg = singular(res)
            for verb in (["created", "updated"] if res not in READ_ONLY else ["recorded"]):
                evs.append({"eventType": f"{mod}.{agg}.{verb}", "aggregateType": agg, "schemaVersion": 1})
        events["modules"][mod] = evs
    events["modules"]["patient_access"] += [
        {"eventType": t, "aggregateType": a, "schemaVersion": 1} for t, a in [
            ("patient_access.patient.registered", "patient"), ("patient_access.patient.updated", "patient"), ("patient_access.patient.archived", "patient"),
            ("patient_access.patient.clinic_number_changed", "patient"), ("patient_access.migration.completed", "migration"), ("patient_access.numbering.updated", "numbering"),
            ("patient_access.insurance_policy.enrolled", "insurance_policy"), ("patient_access.insurance_policy.verified", "insurance_policy"),
            ("patient_access.merge_request.created", "merge_request"), ("patient_access.merge_request.decided", "merge_request")]]
    events["modules"]["outpatient_clinical"] += [{"eventType": t, "aggregateType": a, "schemaVersion": 1} for t, a in [
        ("outpatient_clinical.preconsult.recorded", "preconsult"), ("outpatient_clinical.encounter.recorded", "encounter"), ("outpatient_clinical.follow_up.created", "follow_up"),
        ("outpatient_clinical.follow_up.status_changed", "follow_up")]]
    events["modules"]["orders_medication"] += [{"eventType": t, "aggregateType": a, "schemaVersion": 1} for t, a in [
        ("orders_medication.stock.received", "stock_lot"), ("orders_medication.stock.shortfall_recorded", "stock_shortfall"), ("orders_medication.stock.shortfall_resolved", "stock_shortfall")]]
    events["modules"]["diagnostics"] += [{"eventType": t, "aggregateType": a, "schemaVersion": 1} for t, a in [
        ("diagnostics.lab_order.ordered", "lab_order"), ("diagnostics.lab_order.specimen_updated", "lab_order"), ("diagnostics.lab_result.recorded", "lab_order"),
        ("diagnostics.lab_result.critical", "lab_order"), ("diagnostics.lab_order.cancelled", "lab_order"), ("diagnostics.radiology_study.ordered", "radiology_study"),
        ("diagnostics.radiology_study.completed", "radiology_study"), ("diagnostics.lab_result.entered", "lab_order"), ("diagnostics.lab_result.released", "lab_order"),
        ("diagnostics.lab_result.corrected", "lab_order"), ("diagnostics.lab_result.critical_escalated", "lab_order")]]
    events["modules"]["inpatient_acute"] += [{"eventType": t, "aggregateType": "admission", "schemaVersion": 1} for t in ["inpatient_acute.admission.admitted", "inpatient_acute.admission.transferred", "inpatient_acute.admission.discharged"]]
    events["modules"]["revenue_cycle"] += [{"eventType": t, "aggregateType": a, "schemaVersion": 1} for t, a in [("revenue_cycle.invoice.issued", "invoice"), ("revenue_cycle.payment.recorded", "payment"), ("revenue_cycle.convention.registered", "payer_convention"), ("revenue_cycle.pec.issued", "letter_of_guarantee"), ("revenue_cycle.pec.consumed", "letter_of_guarantee"), ("revenue_cycle.shift.opened", "cashier_shift"), ("revenue_cycle.shift.closed", "cashier_shift"), ("revenue_cycle.tariff.created", "tariff_price"), ("revenue_cycle.tariff.updated", "tariff_price"), ("revenue_cycle.journal.recorded", "journal_entry")]]
    events["modules"]["specialties"] += [{"eventType": t, "aggregateType": a, "schemaVersion": 1} for t, a in [("specialties.pregnancy.enrolled", "pregnancy_record"), ("specialties.hiv_program.enrolled", "hiv_program_record"), ("specialties.tb_dots.enrolled", "tb_dots_record")]]
    events["modules"]["public_health"] += [{"eventType": "public_health.alert.published", "aggregateType": "alert", "schemaVersion": 1}]
    events["modules"]["patient_engagement"] += [{"eventType": "patient_engagement.notification.queued", "aggregateType": "notification", "schemaVersion": 1}, {"eventType": "patient_engagement.notification.sent", "aggregateType": "notification", "schemaVersion": 1}, {"eventType": "patient_engagement.notification.failed", "aggregateType": "notification", "schemaVersion": 1}, {"eventType": "patient_engagement.notification.delivered", "aggregateType": "notification", "schemaVersion": 1}]
    events["modules"]["governance"] += [{"eventType": "governance.terminology.imported", "aggregateType": "terminology_import", "schemaVersion": 1}]
    events["modules"]["governance"] += [{"eventType": e, "aggregateType": a, "schemaVersion": 1} for e, a in [("governance.form.published", "form"), ("governance.form.submitted", "form_submission"), ("governance.rule.toggled", "workflow_rule"),
        ("governance.change_request.logged", "change_request"), ("governance.change_request.pending_approval", "change_request"), ("governance.change_request.approved_deployed", "change_request"), ("governance.change_request.rolled_back", "change_request")]]
    events["modules"]["hospital_operations"] += [{"eventType": e, "aggregateType": a, "schemaVersion": 1} for e, a in [("hospital_operations.resource.created", "resource"), ("hospital_operations.resource.updated", "resource"),
        ("hospital_operations.booking.confirmed", "booking"), ("hospital_operations.booking.cancelled", "booking"),
        ("hospital_operations.emergency_broadcast.triggered", "emergency_broadcast"), ("hospital_operations.emergency_broadcast.acknowledged", "emergency_broadcast"),
        ("hospital_operations.emergency_broadcast.checklist_toggled", "emergency_broadcast"), ("hospital_operations.emergency_broadcast.resolved", "emergency_broadcast")]]
    events["modules"]["hospital_operations"] += [{"eventType": e, "aggregateType": a, "schemaVersion": 1} for e, a in [("hospital_operations.worklist.completed", "worklist_item"), ("hospital_operations.worklist.dispensed", "worklist_item"), ("hospital_operations.administration.recorded", "administration")]]
    events["modules"]["inpatient_acute"] += [{"eventType": "inpatient_acute.icu_flowsheet.recorded", "aggregateType": "icu_flowsheet", "schemaVersion": 1}]
    events["modules"]["patient_access"] += [{"eventType": e, "aggregateType": "portal_link", "schemaVersion": 1} for e in ["patient_access.portal_link.created", "patient_access.portal_link.revoked"]]
    events["modules"]["revenue_cycle"] += [{"eventType": "revenue_cycle.charge.posted", "aggregateType": "invoice", "schemaVersion": 1}]
    events["modules"]["revenue_cycle"] += [{"eventType": "revenue_cycle.line.priced", "aggregateType": "invoice", "schemaVersion": 1}]   # D764
    for m, n in [("outpatient_clinical", "outpatient_clinical"), ("orders_medication", "orders_medication"), ("revenue_cycle", "revenue_cycle"), ("diagnostics", "diagnostics"), ("inpatient_acute", "inpatient_acute"), ("specialties", "specialties"), ("public_health", "public_health")]:
        events["modules"][m] += [{"eventType": n + ".migration.completed", "aggregateType": "migration_run", "schemaVersion": 1}]
    events["modules"]["research_ctms"] += [{"eventType": e, "aggregateType": a, "schemaVersion": 1} for e, a in [("research_ctms.licence.created", "licensing_agreement"), ("research_ctms.licence.updated", "licensing_agreement"),
        ("research_ctms.licence.signed", "licensing_agreement"), ("research_ctms.licence.accrued", "licensing_agreement"), ("research_ctms.licence.cash_payout_recorded", "licensing_agreement"),
        ("research_ctms.licence.in_kind_claimed", "licensing_agreement"), ("research_ctms.scrubbing_log.recorded", "scrubbing_log"), ("research_ctms.pipeline.saved", "deid_pipeline"), ("research_ctms.pipeline.retired", "deid_pipeline")]]
    events["modules"]["research_ctms"] += [{"eventType": e, "aggregateType": "export_job", "schemaVersion": 1} for e in ["research_ctms.export_job.completed", "research_ctms.export_job.failed"]]
    events["modules"]["workforce"] += [{"eventType": e, "aggregateType": a, "schemaVersion": 1} for e, a in [("workforce.employee.onboarded", "staff_employee"), ("workforce.employee.updated", "staff_employee"), ("workforce.employee.offboarded", "staff_employee"),
        ("workforce.payslip.generated", "payslip"), ("workforce.payslip.approved", "payslip"), ("workforce.payslip.paid", "payslip"), ("workforce.payslip.dipe_declared", "payslip")]]
    events["modules"]["diagnostics"] += [{"eventType": t, "aggregateType": a, "schemaVersion": 1} for t, a in [
        ("diagnostics.lab_order.ordered", "lab_order"), ("diagnostics.lab_order.specimen_updated", "lab_order"), ("diagnostics.lab_result.recorded", "lab_order"),
        ("diagnostics.lab_result.critical", "lab_order"), ("diagnostics.lab_order.cancelled", "lab_order"), ("diagnostics.radiology_study.ordered", "radiology_study"),
        ("diagnostics.radiology_study.completed", "radiology_study")]]
    events["modules"]["outpatient_clinical"] += [{"eventType": t, "aggregateType": "remote_consult", "schemaVersion": 1} for t in ["outpatient_clinical.remote_consult.requested", "outpatient_clinical.remote_consult.status_changed"]]
    events["modules"]["revenue_cycle"] += [{"eventType": t, "aggregateType": a, "schemaVersion": 1} for t, a in [("revenue_cycle.invoice.issued", "invoice"), ("revenue_cycle.payment.recorded", "payment"), ("revenue_cycle.convention.registered", "payer_convention"), ("revenue_cycle.pec.issued", "letter_of_guarantee"), ("revenue_cycle.pec.consumed", "letter_of_guarantee"), ("revenue_cycle.shift.opened", "cashier_shift"), ("revenue_cycle.shift.closed", "cashier_shift"), ("revenue_cycle.tariff.created", "tariff_price"), ("revenue_cycle.tariff.updated", "tariff_price"), ("revenue_cycle.journal.recorded", "journal_entry")]]
    for m, n in [("hospital_operations", "hospital_operations"), ("workforce", "workforce"), ("governance", "governance"), ("patient_engagement", "patient_engagement")]:
        events["modules"][m] += [{"eventType": n + ".migration.completed", "aggregateType": "migration_run", "schemaVersion": 1}]
    events["modules"]["outpatient_clinical"] += [{"eventType": "outpatient_clinical.remote_consult_migration.completed", "aggregateType": "migration_run", "schemaVersion": 1}]
    events["modules"]["research_ctms"] += [{"eventType": "research_ctms.migration.completed", "aggregateType": "migration_run", "schemaVersion": 1}]
    events["modules"]["revenue_cycle"] += [{"eventType": "revenue_cycle.cash_migration.completed", "aggregateType": "migration_run", "schemaVersion": 1}]
    for _m in REGISTER_MODULES:
        events["modules"][_m[0]] = [{"eventType": _m[0] + e, "aggregateType": a, "schemaVersion": 1} for e, a in [(".record.created", "register_record"), (".record.updated", "register_record"), (".record.status_changed", "register_record"), (".catalogue_entry.created", "register_catalogue_entry")]]
    events["modules"]["revenue_cycle"] += [{"eventType": t, "aggregateType": a, "schemaVersion": 1} for t, a in [("revenue_cycle.gateway.created", "payment_gateway"), ("revenue_cycle.gateway.updated", "payment_gateway"), ("revenue_cycle.gateway.pinged", "payment_gateway"), ("revenue_cycle.gateway_log.recorded", "gateway_log")]]
    for key, _u, _p, _s in REGISTERS:   # D600
        events["modules"][key] = [{"eventType": f"{key}.{e}", "aggregateType": a, "schemaVersion": 1} for e, a in [("catalogue_item.saved", "register_record_type"), ("record.created", "register_record"),
            ("record.updated", "register_record"), ("record.status_changed", "register_record"), ("record.out_of_range", "register_record")]]
    events["modules"]["revenue_cycle"] += [{"eventType": t, "aggregateType": a, "schemaVersion": 1} for t, a in [("revenue_cycle.gateway.created", "payment_gateway"), ("revenue_cycle.gateway.updated", "payment_gateway"), ("revenue_cycle.gateway.pinged", "payment_gateway"), ("revenue_cycle.gateway_log.recorded", "gateway_log")]]
    for _m in MODULES_C:
        events["modules"][_m[0]] = [{"eventType": _m[0] + e, "aggregateType": a, "schemaVersion": 1} for e, a in [(".record.created", "modc_record"), (".record.updated", "modc_record"), (".record.status_changed", "modc_record"), (".catalogue_entry.created", "modc_catalogue_entry")]]
    for _m in REGISTER_MODULES:
        events["modules"][_m[0]] = [{"eventType": _m[0] + e, "aggregateType": a, "schemaVersion": 1} for e, a in [(".record.created", "register_record"), (".record.updated", "register_record"), (".record.status_changed", "register_record"), (".catalogue_entry.created", "register_catalogue_entry")]]
    for _m in MODULES_C:
        events["modules"][_m[0]] = [{"eventType": _m[0] + e, "aggregateType": a, "schemaVersion": 1} for e, a in [(".record.created", "modc_record"), (".record.updated", "modc_record"), (".record.status_changed", "modc_record"), (".catalogue_entry.created", "modc_catalogue_entry")]]
    for _m in SPECIALTY_PACK_MODULES:   # D5500
        events["modules"].setdefault(_m[0], []).extend({"eventType": _m[0] + e, "aggregateType": "specialty_pack_assessment", "schemaVersion": 1} for e in (".assessment.recorded", ".assessment.reviewed"))
    for _m in OPS_PACK_MODULES:   # D5400
        events["modules"].setdefault(_m[0], []).extend({"eventType": _m[0] + e, "aggregateType": "operations_pack_assessment", "schemaVersion": 1} for e in (".assessment.recorded", ".assessment.reviewed"))
    events["modules"]["platform"] = [{"eventType": "platform.sync.review_queued", "aggregateType": "sync_review", "schemaVersion": 1}]
    for m, evs in events["modules"].items():   # one entry per event type (earlier merges left the workforce block duplicated)
        seen, uniq = set(), []
        for e in evs:
            if e["eventType"] not in seen:
                seen.add(e["eventType"]); uniq.append(e)
        events["modules"][m] = uniq
    return spec, events
if __name__ == "__main__":
    spec, events = build()
    os.makedirs("openapi", exist_ok=True)
    os.makedirs("docs/events", exist_ok=True)
    json.dump(spec, open("openapi/opes-v1.json", "w"), indent=2)
    json.dump(events, open("docs/events/domain-events-v1.json", "w"), indent=2)
    n = sum(1 for p in spec["paths"].values() for _ in p)
    print("paths", len(spec["paths"]), "operations", n)
