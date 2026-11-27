-- Health Chat (clinical secure messaging) file attachments: images (JPEG/PNG, re-encoded server side: EXIF/GPS dropped, pixel cap) and PDFs (magic bytes, size cap).
-- Upload-then-send: a file is uploaded into ONE conversation by a member (bound to tenant + facility + conversation + uploader), then attached to one message
-- by that same uploader. Read / thumbnail / download re-authorise at read time (current member whose visible history covers the message; else 404).
-- Bytes live in Postgres (bytea, the staff-photo pattern). Retention / legal hold: no DELETE grant; the only UPDATE is binding to a message (once).
-- All tables: tenant RLS forced (platform.enable_tenant_rls), opes_app NOBYPASSRLS.

CREATE TABLE patient_engagement.cm_attachment (
    tenant_id       varchar(64)  NOT NULL,
    id              varchar(120) NOT NULL,
    conversation_id varchar(120) NOT NULL,
    facility_id     varchar(64),                          -- copied from the conversation at upload (facility binding)
    patient_id      varchar(120),                         -- copied from the conversation (disclosure log); never shown
    uploader_actor  varchar(120) NOT NULL,
    uploader_name   varchar(200) NOT NULL,
    message_id      varchar(120),                         -- null until sent; set once
    kind            varchar(10)  NOT NULL CHECK (kind IN ('image', 'document')),
    content_type    varchar(40)  NOT NULL CHECK (content_type IN ('image/jpeg', 'image/png', 'application/pdf')),
    file_name       varchar(160) NOT NULL CHECK (btrim(file_name) <> ''),
    byte_size       integer      NOT NULL CHECK (byte_size BETWEEN 1 AND 26214400),
    sha256          char(64)     NOT NULL,
    width           integer,
    height          integer,
    bytes           bytea        NOT NULL CHECK (octet_length(bytes) BETWEEN 1 AND 26214400),
    thumbnail       bytea        CHECK (thumbnail IS NULL OR octet_length(thumbnail) <= 524288),
    uploaded_at     timestamptz  NOT NULL,
    bound_at        timestamptz,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, conversation_id) REFERENCES patient_engagement.cm_conversation (tenant_id, id),
    FOREIGN KEY (tenant_id, message_id) REFERENCES patient_engagement.cm_message (tenant_id, id),
    CONSTRAINT cm_attachment_bound_ck CHECK ((message_id IS NULL) = (bound_at IS NULL)),
    CONSTRAINT cm_attachment_image_ck CHECK (kind <> 'image' OR (width > 0 AND height > 0))
);
CREATE INDEX cm_attachment_message_idx ON patient_engagement.cm_attachment (tenant_id, message_id) WHERE message_id IS NOT NULL;
CREATE INDEX cm_attachment_patient_idx ON patient_engagement.cm_attachment (tenant_id, patient_id, uploaded_at DESC, id DESC) WHERE patient_id IS NOT NULL;   -- files about one patient (disclosure / legal hold)
CREATE INDEX cm_attachment_pending_idx ON patient_engagement.cm_attachment (tenant_id, conversation_id, uploader_actor, uploaded_at DESC) WHERE message_id IS NULL;

-- A message may now consist of files or quoted items only (the old check required text or a template, which also refused items-only messages).
ALTER TABLE patient_engagement.cm_message ADD COLUMN attachment_count smallint NOT NULL DEFAULT 0 CHECK (attachment_count BETWEEN 0 AND 10);
ALTER TABLE patient_engagement.cm_message ADD COLUMN item_count smallint NOT NULL DEFAULT 0 CHECK (item_count BETWEEN 0 AND 10);
ALTER TABLE patient_engagement.cm_message DROP CONSTRAINT cm_message_content_ck;
ALTER TABLE patient_engagement.cm_message ADD CONSTRAINT cm_message_content_ck
    CHECK (kind = 'system' OR body IS NOT NULL OR structured IS NOT NULL OR attachment_count > 0 OR item_count > 0);

-- Tenant attachment policy. No row = safe defaults (service constants): 10 MB, images + PDF on, 5 per message, no external share of patient data.
CREATE TABLE patient_engagement.cm_attachment_settings (
    tenant_id              varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    max_bytes              integer      NOT NULL CHECK (max_bytes BETWEEN 102400 AND 26214400),
    images_enabled         boolean      NOT NULL,
    documents_enabled      boolean      NOT NULL,
    max_per_message        smallint     NOT NULL CHECK (max_per_message BETWEEN 1 AND 10),
    share_patient_data     boolean      NOT NULL DEFAULT false,   -- download / share outside the app for chats with a patient
    share_other            boolean      NOT NULL DEFAULT false,   -- the same for chats without a patient
    updated_by             varchar(120) NOT NULL,
    updated_at             timestamptz  NOT NULL,
    version                integer      NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id)
);

SELECT platform.enable_tenant_rls('patient_engagement.cm_attachment');
SELECT platform.enable_tenant_rls('patient_engagement.cm_attachment_settings');

GRANT SELECT, INSERT ON patient_engagement.cm_attachment TO opes_app;
GRANT UPDATE (message_id, bound_at) ON patient_engagement.cm_attachment TO opes_app;
GRANT SELECT, INSERT, UPDATE ON patient_engagement.cm_attachment_settings TO opes_app;
