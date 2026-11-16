-- Crossmatch decision record: one more form-record kind (answers keep the evaluation, the method and the staff conclusion). Forced RLS and grants are unchanged.
ALTER TABLE diagnostics.blood_bank_form_record DROP CONSTRAINT IF EXISTS blood_bank_form_record_kind_check;
ALTER TABLE diagnostics.blood_bank_form_record ADD CONSTRAINT blood_bank_form_record_kind_check CHECK (kind IN ('donor_health_screening', 'donor_deferral_notice', 'group_crossmatch_slip', 'cold_chain_issue_voucher', 'transfusion_reaction_investigation', 'unit_discard_log', 'crossmatch_decision'));
