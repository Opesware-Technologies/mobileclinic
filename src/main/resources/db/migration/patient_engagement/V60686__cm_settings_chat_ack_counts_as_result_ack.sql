-- Wave 6 decision (coordinator default, owner may revise): acknowledging a quoted lab result in a Health Chat, by a clinician entitled to acknowledge that
-- result (ordering / covering / delegate), also records the result acknowledgement. Per tenant; default true.
ALTER TABLE patient_engagement.cm_settings ADD COLUMN chat_ack_counts_as_result_ack boolean NOT NULL DEFAULT true;
