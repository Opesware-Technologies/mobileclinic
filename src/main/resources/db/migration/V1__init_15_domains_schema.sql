-- =========================================================================
-- OPES Health Platform — Flyway V1 Baseline Schema (Part 7.1 & 7.6)
-- 15 Bounded Context Domains (A through O) + Shared Kernel Transactional Outbox
-- =========================================================================

CREATE TABLE IF NOT EXISTS opes_transactional_outbox (
    event_id VARCHAR(64) PRIMARY KEY,
    event_type VARCHAR(120) NOT NULL,
    domain_code VARCHAR(16) NOT NULL,
    aggregate_type VARCHAR(80) NOT NULL,
    aggregate_id VARCHAR(120) NOT NULL,
    tenant_id VARCHAR(80) NOT NULL,
    actor_name VARCHAR(160),
    payload_json TEXT,
    status VARCHAR(32) NOT NULL,
    occurred_at VARCHAR(64) NOT NULL
);

CREATE TABLE IF NOT EXISTS dom_a_mpi_patients (
    id VARCHAR(64) PRIMARY KEY,
    clinic_number VARCHAR(64),
    national_health_id VARCHAR(80),
    cni_number VARCHAR(64),
    full_name VARCHAR(180),
    age INT,
    gender VARCHAR(24),
    phone VARCHAR(64),
    preferred_language VARCHAR(16),
    village VARCHAR(160),
    region VARCHAR(80),
    health_district VARCHAR(160),
    emergency_contact VARCHAR(180),
    known_allergies VARCHAR(255),
    chronic_conditions VARCHAR(255),
    registered_at VARCHAR(64)
);

CREATE TABLE IF NOT EXISTS dom_b_clinician_tasks (
    id VARCHAR(64) PRIMARY KEY,
    task_type VARCHAR(64),
    priority VARCHAR(32),
    patient_id VARCHAR(64),
    patient_name VARCHAR(180),
    assigned_clinician VARCHAR(160),
    summary VARCHAR(500),
    status VARCHAR(32),
    signed_by VARCHAR(160),
    signed_at VARCHAR(64),
    created_at VARCHAR(64)
);

CREATE TABLE IF NOT EXISTS dom_d_blood_bank_units (
    id VARCHAR(64) PRIMARY KEY,
    bag_serial_number VARCHAR(80),
    abo_rh_group VARCHAR(16),
    component_type VARCHAR(64),
    donor_screening_status VARCHAR(80),
    cross_match_patient_id VARCHAR(64),
    cross_match_patient_name VARCHAR(180),
    storage_temp_celsius DOUBLE PRECISION,
    status VARCHAR(64),
    transfusion_reaction_note VARCHAR(500),
    updated_at VARCHAR(64)
);

CREATE TABLE IF NOT EXISTS dom_e_ed_bays (
    id VARCHAR(64) PRIMARY KEY,
    bay_code VARCHAR(64),
    patient_id VARCHAR(64),
    patient_name VARCHAR(180),
    acuity_level INT,
    news2_score INT,
    chief_complaint VARCHAR(500),
    assigned_nurse VARCHAR(160),
    code_blue_active BOOLEAN,
    status VARCHAR(64),
    updated_at VARCHAR(64)
);

CREATE TABLE IF NOT EXISTS dom_i_payer_conventions (
    id VARCHAR(64) PRIMARY KEY,
    convention_code VARCHAR(64),
    payer_name VARCHAR(180),
    payer_category VARCHAR(64),
    default_coverage_pct INT,
    annual_ceiling_xaf BIGINT,
    status VARCHAR(32)
);

CREATE TABLE IF NOT EXISTS dom_k_cnps_payslips (
    id VARCHAR(64) PRIMARY KEY,
    payslip_number VARCHAR(80),
    employee_name VARCHAR(180),
    role VARCHAR(120),
    cnps_matricule VARCHAR(80),
    period_month VARCHAR(32),
    base_salary_xaf BIGINT,
    allowances_xaf BIGINT,
    gross_salary_xaf BIGINT,
    cnps_employee_xaf BIGINT,
    cnps_employer_xaf BIGINT,
    irpp_tax_xaf BIGINT,
    cac_tax_xaf BIGINT,
    cfc_tax_xaf BIGINT,
    net_payable_xaf BIGINT,
    dipe_declared BOOLEAN,
    generated_at VARCHAR(64)
);
