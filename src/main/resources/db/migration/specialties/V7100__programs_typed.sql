-- Pass 3C-2: typed antenatal (pregnancy) and HIV/ART programme enrolments (expand step; JSON scaffold tables from V7000 untouched).
-- Source: TypeScript PregnancyRecord/HIVProgramRecord (types/index.ts:443-462), enrollPregnancy/enrollHivProgram (offlineSqlEngine.ts:3496-3530).
-- No clinical rule exists in the TypeScript beyond enrolment, so none is added here (see D38). HIV data is especially sensitive: reads are restricted by role.

CREATE TABLE specialties.pregnancy_record (
    tenant_id              varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                     varchar(120) NOT NULL,
    facility_id            varchar(64),
    patient_id             varchar(120) NOT NULL,
    expected_delivery_date date         NOT NULL,
    gravidity              integer      NOT NULL CHECK (gravidity >= 0),
    parity                 integer      NOT NULL CHECK (parity >= 0),
    status                 varchar(12)  NOT NULL CHECK (status IN ('active', 'completed', 'terminated')),
    risk_factors           jsonb        NOT NULL DEFAULT '[]'::jsonb CHECK (jsonb_typeof(risk_factors) = 'array'),
    enrolled_by_actor      varchar(120) NOT NULL,
    enrolled_at            timestamptz  NOT NULL,
    version                bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id)
);
CREATE INDEX pregnancy_patient_idx ON specialties.pregnancy_record (tenant_id, patient_id, enrolled_at DESC);

CREATE TABLE specialties.hiv_program_record (
    tenant_id          varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                 varchar(120) NOT NULL,
    facility_id        varchar(64),
    patient_id         varchar(120) NOT NULL,
    enrollment_date    date         NOT NULL,
    art_start_date     date,
    regimen            varchar(200) NOT NULL CHECK (btrim(regimen) <> ''),
    latest_viral_load  bigint       CHECK (latest_viral_load >= 0),
    latest_cd4         bigint       CHECK (latest_cd4 >= 0),
    status             varchar(20)  NOT NULL CHECK (status IN ('active', 'lost_to_followup', 'transferred', 'deceased')),
    enrolled_by_actor  varchar(120) NOT NULL,
    enrolled_at        timestamptz  NOT NULL,
    version            bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id)
);
CREATE INDEX hiv_patient_idx ON specialties.hiv_program_record (tenant_id, patient_id, enrolled_at DESC);

SELECT platform.enable_tenant_rls('specialties.pregnancy_record');
SELECT platform.enable_tenant_rls('specialties.hiv_program_record');
GRANT SELECT, INSERT ON specialties.pregnancy_record TO opes_app;      -- enrolment is create-only (no status workflow existed in TypeScript)
GRANT SELECT, INSERT ON specialties.hiv_program_record TO opes_app;
