-- Staff profile (feat/staff-id-profile): the professional profile beside the HR record. Self-editable parts (about, education, work history, languages, years of experience,
-- photo) and HR/admin parts (date of birth, specialty, licence issuing body; department and the licence number/expiry stay on staff_employee). Minimum necessary: date of
-- birth and licence number are returned only to the person and to HR/admin; colleagues get a professional card. Synthetic data only in tests.
CREATE TABLE workforce.staff_profile (
    tenant_id          varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    employee_id        varchar(120) NOT NULL,
    date_of_birth      date CHECK (date_of_birth IS NULL OR date_of_birth > DATE '1900-01-01'),
    about              varchar(1000),
    specialty          varchar(120),
    license_issuing_body varchar(200),
    years_of_experience integer CHECK (years_of_experience IS NULL OR years_of_experience BETWEEN 0 AND 80),
    languages          jsonb        NOT NULL DEFAULT '[]'::jsonb CHECK (jsonb_typeof(languages) = 'array'),
    education          jsonb        NOT NULL DEFAULT '[]'::jsonb CHECK (jsonb_typeof(education) = 'array'),
    work_history       jsonb        NOT NULL DEFAULT '[]'::jsonb CHECK (jsonb_typeof(work_history) = 'array'),
    has_photo          boolean      NOT NULL DEFAULT false,
    version            bigint       NOT NULL DEFAULT 1,
    created_at         timestamptz  NOT NULL DEFAULT now(),
    updated_at         timestamptz  NOT NULL,
    updated_by         varchar(120) NOT NULL,
    PRIMARY KEY (tenant_id, employee_id),
    FOREIGN KEY (tenant_id, employee_id) REFERENCES workforce.staff_employee (tenant_id, id)
);
CREATE INDEX staff_profile_tenant_created ON workforce.staff_profile (tenant_id, created_at DESC, employee_id DESC);
SELECT platform.enable_tenant_rls('workforce.staff_profile');
GRANT SELECT, INSERT, UPDATE ON workforce.staff_profile TO opes_app;

-- Profile photo: re-encoded server side (metadata such as EXIF/GPS is dropped), jpeg or png, at most 2 MB.
CREATE TABLE workforce.staff_photo (
    tenant_id    varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    employee_id  varchar(120) NOT NULL,
    content_type varchar(20)  NOT NULL CHECK (content_type IN ('image/jpeg', 'image/png')),
    bytes        bytea        NOT NULL CHECK (octet_length(bytes) BETWEEN 1 AND 2097152),
    sha256       char(64)     NOT NULL,
    uploaded_at  timestamptz  NOT NULL,
    uploaded_by  varchar(120) NOT NULL,
    created_at   timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, employee_id),
    FOREIGN KEY (tenant_id, employee_id) REFERENCES workforce.staff_employee (tenant_id, id)
);
CREATE INDEX staff_photo_tenant_created ON workforce.staff_photo (tenant_id, created_at DESC, employee_id DESC);
SELECT platform.enable_tenant_rls('workforce.staff_photo');
GRANT SELECT, INSERT, UPDATE ON workforce.staff_photo TO opes_app;

-- Licence expiry reminders to HR (staff notification source "license_expiry"). No default window is bundled: until a clinic sets one, nothing is sent.
CREATE TABLE workforce.staff_profile_settings (
    tenant_id             varchar(64)  NOT NULL PRIMARY KEY REFERENCES platform.tenants (tenant_id),
    license_reminder_days integer      NOT NULL CHECK (license_reminder_days BETWEEN 1 AND 365),
    updated_at            timestamptz  NOT NULL,
    updated_by            varchar(120) NOT NULL,
    version               bigint       NOT NULL DEFAULT 1 CHECK (version >= 1)
);
SELECT platform.enable_tenant_rls('workforce.staff_profile_settings');
GRANT SELECT, INSERT, UPDATE ON workforce.staff_profile_settings TO opes_app;
CREATE INDEX staff_employee_license_expiry ON workforce.staff_employee (tenant_id, license_expiry_date, id) WHERE license_expiry_date IS NOT NULL AND status <> 'offboarded';
