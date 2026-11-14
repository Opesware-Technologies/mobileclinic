-- Pass 3D-1: typed staff chat messages, SMS/notification log and bilingual notification templates (expand step; JSON scaffold tables from V9000 untouched).
-- Source: TypeScript ChatMessage/SmsLog/BilingualNotificationTemplate (types/index.ts:486-503, 1703-1729), sendMessage/logSms (offlineSqlEngine.ts:3569-3595),
-- dispatchNotificationFromTemplate (offlineSqlEngine.ts:6262), renderBilingualTemplateMessage (wave1Engine.ts:296).

CREATE TABLE patient_engagement.chat_message (
    tenant_id    varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id           varchar(120) NOT NULL,
    facility_id  varchar(64),
    channel_id   varchar(120) NOT NULL CHECK (btrim(channel_id) <> ''),
    sender_actor varchar(120) NOT NULL,
    sender_name  varchar(200) NOT NULL,
    body         varchar(4000) NOT NULL CHECK (btrim(body) <> ''),
    sent_at      timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, id)
);
CREATE INDEX chat_channel_idx ON patient_engagement.chat_message (tenant_id, channel_id, sent_at DESC);

CREATE TABLE patient_engagement.notification_template (
    tenant_id     varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id            varchar(120) NOT NULL,
    template_code varchar(80)  NOT NULL CHECK (btrim(template_code) <> ''),
    category      varchar(40)  NOT NULL CHECK (category IN ('Appointments', 'Before & after care', 'Results & medicines', 'Prevention', 'Billing', 'Feedback', 'Account & security', 'Staff-facing')),
    name_en       varchar(200) NOT NULL,
    name_fr       varchar(200) NOT NULL,
    channels      jsonb        NOT NULL CHECK (jsonb_typeof(channels) = 'array' AND jsonb_array_length(channels) > 0),
    subject_en    varchar(300) NOT NULL,
    subject_fr    varchar(300) NOT NULL,
    body_en       text         NOT NULL CHECK (btrim(body_en) <> ''),
    body_fr       text         NOT NULL CHECK (btrim(body_fr) <> ''),
    variables     jsonb        NOT NULL DEFAULT '[]'::jsonb CHECK (jsonb_typeof(variables) = 'array'),
    is_verified_bilingual boolean NOT NULL DEFAULT false,
    is_active     boolean      NOT NULL DEFAULT true,
    created_by_actor varchar(120) NOT NULL,
    created_at    timestamptz  NOT NULL,
    version       bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id)
);
CREATE UNIQUE INDEX template_code_uq ON patient_engagement.notification_template (tenant_id, template_code);

CREATE TABLE patient_engagement.sms_log (
    tenant_id     varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id            varchar(120) NOT NULL,
    facility_id   varchar(64),
    patient_id    varchar(120) NOT NULL,
    phone         varchar(60)  NOT NULL,
    message       text         NOT NULL,
    type          varchar(25)  NOT NULL CHECK (type IN ('appointment_reminder', 'lab_ready', 'medication_alert')),
    channel       varchar(15)  NOT NULL CHECK (channel IN ('sms', 'whatsapp', 'email', 'push', 'voice_ivr')),
    template_code varchar(80),
    -- TypeScript logged every dispatch as 'delivered' although nothing was sent. No gateway exists yet, so a dispatch is only 'queued'; a provider adapter will move it on.
    status        varchar(10)  NOT NULL CHECK (status IN ('queued', 'sent', 'delivered', 'failed')),
    created_by_actor varchar(120) NOT NULL,
    created_at    timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, id)
);
CREATE INDEX sms_patient_idx ON patient_engagement.sms_log (tenant_id, patient_id, created_at DESC);

SELECT platform.enable_tenant_rls('patient_engagement.chat_message');
SELECT platform.enable_tenant_rls('patient_engagement.notification_template');
SELECT platform.enable_tenant_rls('patient_engagement.sms_log');
GRANT SELECT, INSERT ON patient_engagement.chat_message TO opes_app;           -- messages are never edited or deleted
GRANT SELECT, INSERT ON patient_engagement.notification_template TO opes_app;  -- templates are versioned elsewhere in TypeScript (forms); here create-only
GRANT SELECT, INSERT ON patient_engagement.sms_log TO opes_app;                -- status changes will be added with a provider adapter (UPDATE of status only)
