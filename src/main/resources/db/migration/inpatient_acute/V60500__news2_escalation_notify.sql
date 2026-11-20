-- C-10: per escalation trigger the clinic chooses whether a recorded vitals set reaching it raises a staff notification to the responsible clinician.
-- Default false: no level notifies until the clinical and nursing leads configure it (no threshold is defined here).
ALTER TABLE inpatient_acute.news2_escalation_level ADD COLUMN IF NOT EXISTS notify_responsible_clinician boolean NOT NULL DEFAULT false;
