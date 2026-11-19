-- C-10: NEWS2 inputs captured at triage (ACVPU consciousness, supplemental oxygen with device and flow, the SpO2 scale chosen by the clinician, the recorded pregnancy status)
-- and the NEWS2 evaluation computed server-side when the vitals are saved, stored with the vitals record (insert-only, like the rest of the row).
-- news2_status: computed | not_enabled | not_applicable | not_configured | not_requested; every score column is null unless computed (nothing is assumed).
ALTER TABLE outpatient_clinical.triage_vitals
    ADD COLUMN IF NOT EXISTS consciousness          varchar(1)   CHECK (consciousness IN ('A', 'C', 'V', 'P', 'U')),
    ADD COLUMN IF NOT EXISTS on_supplemental_o2     boolean,
    ADD COLUMN IF NOT EXISTS o2_device              varchar(30)  CHECK (o2_device IN ('nasal_cannula', 'simple_mask', 'venturi_mask', 'non_rebreather', 'high_flow', 'other')),
    ADD COLUMN IF NOT EXISTS o2_flow_l_min          numeric(5, 1) CHECK (o2_flow_l_min >= 0),
    ADD COLUMN IF NOT EXISTS spo2_scale             varchar(10)  CHECK (spo2_scale IN ('SCALE_1', 'SCALE_2')),
    ADD COLUMN IF NOT EXISTS pregnancy_status       varchar(15)  CHECK (pregnancy_status IN ('PREGNANT', 'NOT_PREGNANT')),
    ADD COLUMN IF NOT EXISTS news2_status           varchar(20)  CHECK (news2_status IN ('computed', 'not_enabled', 'not_applicable', 'not_configured', 'not_requested')),
    ADD COLUMN IF NOT EXISTS news2_reason           varchar(300),
    ADD COLUMN IF NOT EXISTS news2_score            integer      CHECK (news2_score >= 0),
    ADD COLUMN IF NOT EXISTS news2_risk             varchar(10)  CHECK (news2_risk IN ('low', 'medium', 'high')),
    ADD COLUMN IF NOT EXISTS news2_trigger          varchar(30)  CHECK (news2_trigger IN ('LOW', 'RED_SINGLE_PARAMETER', 'MEDIUM', 'HIGH')),
    ADD COLUMN IF NOT EXISTS news2_red_parameters   varchar(200),
    ADD COLUMN IF NOT EXISTS news2_responder        varchar(200),
    ADD COLUMN IF NOT EXISTS news2_response_time    varchar(200),
    ADD COLUMN IF NOT EXISTS news2_notified         boolean      NOT NULL DEFAULT false,
    ADD COLUMN IF NOT EXISTS news2_policy_version   integer,
    ADD COLUMN IF NOT EXISTS news2_policy_label     varchar(200),
    ADD CONSTRAINT triage_vitals_news2_scored CHECK ((news2_status = 'computed') = (news2_score IS NOT NULL AND news2_risk IS NOT NULL AND news2_trigger IS NOT NULL)),
    ADD CONSTRAINT triage_vitals_o2_detail CHECK (on_supplemental_o2 IS TRUE OR (o2_device IS NULL AND o2_flow_l_min IS NULL));
