-- Pass 11a (module 4 Consent & e-Signature, D504). Generic form-register table (D500): typed common columns, form body in a shape-checked jsonb object.
-- The blueprint lists form names only (no fields); stages are copied verbatim from blueprint Part 13. No clinical rule, value or threshold.
CREATE TABLE patient_access.consent_record (
    tenant_id          varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                 varchar(120) NOT NULL,
    facility_id        varchar(64),
    patient_id         varchar(120),
    form_type          varchar(80)  NOT NULL CHECK (form_type IN ('general_consent_to_treat', 'financial_responsibility_agreement', 'informed_consent_surgery_invasive_procedure', 'informed_consent_anaesthesia', 'informed_consent_blood_transfusion', 'contrast_media_consent', 'consent_telehealth_virtual_consultation', 'hiv_testing_consent', 'genetic_testing_consent', 'cosmetic_before_after_photo_consent', 'authorization_release_medical_information', 'leaving_against_medical_advice_waiver', 'refusal_of_treatment_procedure', 'advance_directive_living_will', 'do_not_resuscitate_order', 'organ_tissue_donation_consent', 'consent_data_research_teaching', 'consent_withdrawal_form', 'minor_guardian_proxy_consent', 'clinical_photography_consent')),
    form_version       varchar(64),
    stage              varchar(40)  NOT NULL CHECK (stage IN ('shown', 'explained', 'signed')),
    answers            jsonb        NOT NULL DEFAULT '{}'::jsonb CHECK (jsonb_typeof(answers) = 'object'),
    notes              text         CHECK (length(notes) <= 8000),
    signatories        jsonb        NOT NULL DEFAULT '[]'::jsonb CHECK (jsonb_typeof(signatories) = 'array'),
    signed_by_actor    varchar(120),
    signed_at          timestamptz,
    withdrawn_by_actor varchar(120),
    withdrawn_at       timestamptz,
    created_by_actor   varchar(120) NOT NULL,
    created_at         timestamptz  NOT NULL,
    updated_at         timestamptz  NOT NULL,
    version            bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    CHECK (patient_id IS NOT NULL),
    CHECK ((signed_by_actor IS NULL) = (signed_at IS NULL)),
    CHECK ((withdrawn_by_actor IS NULL) = (withdrawn_at IS NULL)),
    CHECK (withdrawn_at IS NULL OR signed_at IS NOT NULL)
);
CREATE INDEX consent_record_page_idx ON patient_access.consent_record (tenant_id, created_at DESC, id DESC);
CREATE INDEX consent_record_patient_idx ON patient_access.consent_record (tenant_id, patient_id, created_at DESC);

SELECT platform.enable_tenant_rls('patient_access.consent_record');
GRANT SELECT, INSERT, UPDATE ON patient_access.consent_record TO opes_app;   -- clinical records are never deleted
