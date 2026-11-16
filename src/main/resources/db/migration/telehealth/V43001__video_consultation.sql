-- Module 47 video consultation: session records + WebRTC signalling relay (RFC 8825 / RFC 8829 JSEP). No media is ever stored here; this holds
-- session metadata, roster, consent, single-use join tokens (hash only) and short-lived SDP/ICE messages (purged when the session ends).
CREATE SCHEMA IF NOT EXISTS telehealth;
GRANT USAGE ON SCHEMA telehealth TO opes_app;

CREATE TABLE telehealth.video_settings (
    tenant_id         varchar(64) PRIMARY KEY REFERENCES platform.tenants (tenant_id),
    recording_allowed boolean     NOT NULL DEFAULT false,
    updated_by        varchar(120) NOT NULL,
    updated_at        timestamptz NOT NULL DEFAULT now(),
    version           bigint      NOT NULL DEFAULT 1
);

CREATE TABLE telehealth.video_session (
    session_id          uuid         PRIMARY KEY,
    tenant_id           varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    facility_id         varchar(64),
    patient_id          varchar(120) NOT NULL,
    consult_ref         varchar(200),
    scheduled_for       timestamptz,
    status              varchar(12)  NOT NULL DEFAULT 'SCHEDULED' CHECK (status IN ('SCHEDULED', 'ACTIVE', 'ENDED', 'CANCELLED')),
    recording_requested boolean      NOT NULL DEFAULT false,
    created_by          varchar(120) NOT NULL,
    started_at          timestamptz,
    ended_at            timestamptz,
    idempotency_key     varchar(120) NOT NULL,
    request_hash        varchar(64)  NOT NULL,
    version             bigint       NOT NULL DEFAULT 1,
    created_at          timestamptz  NOT NULL DEFAULT now(),
    updated_at          timestamptz  NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX video_session_idem ON telehealth.video_session (tenant_id, idempotency_key);
CREATE INDEX video_session_time ON telehealth.video_session (tenant_id, created_at DESC, session_id DESC);
CREATE INDEX video_session_patient ON telehealth.video_session (tenant_id, patient_id, created_at DESC);

CREATE TABLE telehealth.video_participant (
    participant_id uuid         PRIMARY KEY,
    tenant_id      varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    session_id     uuid         NOT NULL REFERENCES telehealth.video_session (session_id),
    role           varchar(12)  NOT NULL CHECK (role IN ('CLINICIAN', 'PATIENT', 'INTERPRETER', 'OBSERVER')),
    display_name   varchar(120) NOT NULL,
    user_ref       varchar(120),
    joined_actor   varchar(120),
    joined_at      timestamptz,
    added_by       varchar(120) NOT NULL,
    created_at     timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX video_participant_session ON telehealth.video_participant (tenant_id, session_id, created_at);

CREATE TABLE telehealth.video_consent (
    consent_id         uuid         PRIMARY KEY,
    tenant_id          varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    session_id         uuid         NOT NULL REFERENCES telehealth.video_session (session_id),
    consent_to_video   boolean      NOT NULL CHECK (consent_to_video),
    consent_to_recording boolean    NOT NULL DEFAULT false,
    given_by           varchar(200) NOT NULL,
    relationship       varchar(60)  NOT NULL,
    statement_version  varchar(60)  NOT NULL,
    captured_by        varchar(120) NOT NULL,
    captured_at        timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX video_consent_session ON telehealth.video_consent (tenant_id, session_id, captured_at DESC);

CREATE TABLE telehealth.video_join_token (
    token_id       uuid         PRIMARY KEY,
    tenant_id      varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    session_id     uuid         NOT NULL REFERENCES telehealth.video_session (session_id),
    participant_id uuid         NOT NULL REFERENCES telehealth.video_participant (participant_id),
    token_hash     varchar(64)  NOT NULL,
    issued_by      varchar(120) NOT NULL,
    expires_at     timestamptz  NOT NULL,
    used_at        timestamptz,
    created_at     timestamptz  NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX video_join_token_hash ON telehealth.video_join_token (tenant_id, token_hash);
CREATE INDEX video_join_token_session ON telehealth.video_join_token (tenant_id, session_id, created_at DESC);

CREATE TABLE telehealth.video_signal (
    seq            bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id      varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    session_id     uuid         NOT NULL REFERENCES telehealth.video_session (session_id),
    from_participant uuid       NOT NULL REFERENCES telehealth.video_participant (participant_id),
    to_participant uuid         NOT NULL REFERENCES telehealth.video_participant (participant_id),
    kind           varchar(12)  NOT NULL CHECK (kind IN ('OFFER', 'ANSWER', 'PRANSWER', 'ROLLBACK', 'CANDIDATE', 'BYE')),
    payload        varchar(16384) NOT NULL,
    created_at     timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX video_signal_to ON telehealth.video_signal (tenant_id, session_id, to_participant, seq);

SELECT platform.enable_tenant_rls('telehealth.video_settings');
SELECT platform.enable_tenant_rls('telehealth.video_session');
SELECT platform.enable_tenant_rls('telehealth.video_participant');
SELECT platform.enable_tenant_rls('telehealth.video_consent');
SELECT platform.enable_tenant_rls('telehealth.video_join_token');
SELECT platform.enable_tenant_rls('telehealth.video_signal');
GRANT SELECT, INSERT, UPDATE ON telehealth.video_settings TO opes_app;
GRANT SELECT, INSERT, UPDATE ON telehealth.video_session TO opes_app;
GRANT SELECT, INSERT, UPDATE ON telehealth.video_participant TO opes_app;
GRANT SELECT, INSERT ON telehealth.video_consent TO opes_app;          -- consent is a record of fact: insert-only
GRANT SELECT, INSERT, UPDATE ON telehealth.video_join_token TO opes_app;  -- only used_at is ever updated (single use)
GRANT SELECT, INSERT, DELETE ON telehealth.video_signal TO opes_app;     -- purged when the session ends

CREATE FUNCTION telehealth.video_consent_seal() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION '% rows are insert-only', TG_TABLE_NAME USING ERRCODE = 'insufficient_privilege';
END
$$;
CREATE TRIGGER video_consent_seal BEFORE UPDATE OR DELETE ON telehealth.video_consent FOR EACH ROW EXECUTE FUNCTION telehealth.video_consent_seal();
