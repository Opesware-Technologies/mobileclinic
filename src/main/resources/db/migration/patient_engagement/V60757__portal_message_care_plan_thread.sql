-- Health Chat: a portal thread scoped to one care-plan enrolment and routed to that plan's care team (not the shared clinic inbox). thread_scope 'clinic' is the
-- existing behaviour. share_kind/share_ref: a released record of the patient's own that the patient shared in the thread (logged in care_plans.chat_disclosure).
ALTER TABLE patient_engagement.portal_message ADD COLUMN thread_scope varchar(10) NOT NULL DEFAULT 'clinic';
ALTER TABLE patient_engagement.portal_message ADD COLUMN enrolment_id varchar(120);
ALTER TABLE patient_engagement.portal_message ADD COLUMN share_kind varchar(20);
ALTER TABLE patient_engagement.portal_message ADD COLUMN share_ref varchar(200);
ALTER TABLE patient_engagement.portal_message ADD CONSTRAINT portal_message_scope_ck CHECK (thread_scope IN ('clinic', 'care_plan') AND (thread_scope = 'care_plan') = (enrolment_id IS NOT NULL)) NOT VALID;
ALTER TABLE patient_engagement.portal_message ADD CONSTRAINT portal_message_share_ck CHECK ((share_kind IS NULL) = (share_ref IS NULL) AND (share_kind IS NULL OR share_kind IN ('lab_result', 'imaging_result'))) NOT VALID;
CREATE INDEX portal_message_thread_idx ON patient_engagement.portal_message (tenant_id, enrolment_id, sent_at DESC, id DESC) WHERE enrolment_id IS NOT NULL;
