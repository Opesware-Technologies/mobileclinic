-- W4 (D1100): the per-tenant gate table also holds the trial-scope gates (default OFF = no row). Only the allowed gate names grow; no value is defined here.
ALTER TABLE platform.clinical_gate DROP CONSTRAINT IF EXISTS clinical_gate_gate_check;
ALTER TABLE platform.clinical_gate ADD CONSTRAINT clinical_gate_gate_check CHECK (gate IN (
    'triage_scoring', 'decision_support_alerts', 'news2_scoring', 'dosing_suggestions', 'paediatric_auto_dose',
    'pregnancy_programme', 'hiv_programme', 'remote_consultations', 'messaging', 'partner_api_access', 'patient_portal_real_data',
    'payroll', 'research_data', 'e_signature', 'clinical_forms', 'clinical_terminology', 'workflow_rules'));
