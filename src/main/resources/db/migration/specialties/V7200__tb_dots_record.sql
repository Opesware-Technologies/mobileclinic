-- Pass 10E (D480-D482): typed TB DOTS enrolment. Source: TypeScript TbDotsRecord (src/components/SpecializedClinics.tsx:39-47), enrolment in the same file (handleEnroll, localStorage 'mobileemr_tb_dots_v1').
-- The TypeScript only enrolled (adherence fixed at 100, no edit, no scoring): the table is create-only. Phase / GeneXpert / status vocabularies are the TypeScript literals, verbatim.

CREATE TABLE specialties.tb_dots_record (
    tenant_id          varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                 varchar(120) NOT NULL,
    facility_id        varchar(64),
    patient_id         varchar(120) NOT NULL,
    enrollment_date    date         NOT NULL,
    phase              varchar(40)  NOT NULL CHECK (phase IN ('Intensive (2HRZE)', 'Continuation (4HR)')),
    genexpert_status   varchar(40)  NOT NULL CHECK (genexpert_status IN ('MTB Detected / RIF Sensitive', 'Smear Negative / Clinical TB')),
    adherence_pct      integer      NOT NULL CHECK (adherence_pct BETWEEN 0 AND 100),   -- structural bound of a percentage; no clinical threshold
    status             varchar(20)  NOT NULL CHECK (status IN ('active', 'completed')),
    enrolled_by_actor  varchar(120) NOT NULL,
    enrolled_at        timestamptz  NOT NULL,
    version            bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id)
);
CREATE INDEX tb_dots_patient_idx ON specialties.tb_dots_record (tenant_id, patient_id, enrolled_at DESC);
CREATE INDEX tb_dots_page_idx ON specialties.tb_dots_record (tenant_id, enrolled_at DESC, id DESC);

SELECT platform.enable_tenant_rls('specialties.tb_dots_record');
GRANT SELECT, INSERT ON specialties.tb_dots_record TO opes_app;
