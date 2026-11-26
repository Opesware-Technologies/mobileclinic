-- Care plans (V60689+): missed-visit escalation and review follow-ups use the existing follow_up with origin 'care_plan' and a link to the enrolment.
-- The origin CHECK is rebuilt NOT VALID (no full-table check under ACCESS EXCLUSIVE); V60695 validates it in its own transaction.
ALTER TABLE outpatient_clinical.follow_up ADD COLUMN care_plan_enrolment_id varchar(120);
ALTER TABLE outpatient_clinical.follow_up DROP CONSTRAINT IF EXISTS follow_up_origin_check;
ALTER TABLE outpatient_clinical.follow_up ADD CONSTRAINT follow_up_origin_check CHECK (origin IN ('encounter', 'bulk', 'care_plan')) NOT VALID;
ALTER TABLE outpatient_clinical.follow_up ADD CONSTRAINT follow_up_care_plan_link CHECK ((origin = 'care_plan') = (care_plan_enrolment_id IS NOT NULL)) NOT VALID;
CREATE INDEX follow_up_care_plan_idx ON outpatient_clinical.follow_up (tenant_id, care_plan_enrolment_id) WHERE care_plan_enrolment_id IS NOT NULL;
