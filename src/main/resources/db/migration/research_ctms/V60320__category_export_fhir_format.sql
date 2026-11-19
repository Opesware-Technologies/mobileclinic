-- The category export job engine (flag api.export_jobs) can render its de-identified, k-anonymised records as a FHIR R4 Bundle (type collection).
-- The privacy pipeline is unchanged; only the output format is new.
ALTER TABLE research_ctms.category_export_job DROP CONSTRAINT category_export_job_format_check;
ALTER TABLE research_ctms.category_export_job ADD CONSTRAINT category_export_job_format_check CHECK (format IN ('json', 'csv', 'fhir'));
