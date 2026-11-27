-- feat/rbac-tightening: the workspace catalogue (V60763) learns ward_nurse and follows the role changes of this branch. DATA only; it never blocks an API call.
--  * ward_nurse sees the ward items triage_nurse sees (eMAR, wristbands, banner, progress notes, handover, precautions, scan, notifications), NOT the
--    triage queue / triage screen / worklist queues (the server gives ward_nurse no worklist queue).
--  * ward-nurse home sections, in the owner's order: my patients with due/overdue medication, NEWS2 due, high-alert medication, handover, tasks.
--  * the billing screen no longer lists clinician (clinicians no longer read invoices/payments).
ALTER TABLE platform.workspace_item NO FORCE ROW LEVEL SECURITY;
ALTER TABLE platform.workspace_profile NO FORCE ROW LEVEL SECURITY;
ALTER TABLE platform.workspace_meta NO FORCE ROW LEVEL SECURITY;

UPDATE platform.workspace_item SET roles = array_append(roles, 'ward_nurse')
 WHERE NOT ('ward_nurse' = ANY (roles)) AND (kind, item_key) IN (
    ('mobile_screen', 'roleDashboard'), ('mobile_screen', 'patientLookup'), ('mobile_screen', 'patientBanner'), ('mobile_screen', 'myNotifications'),
    ('mobile_screen', 'pushDevices'), ('mobile_screen', 'verifyDocument'), ('mobile_screen', 'progressNotes'), ('mobile_screen', 'precautionWrite'),
    ('mobile_screen', 'handover'), ('mobile_screen', 'emar'), ('mobile_screen', 'wristbandIssue'), ('mobile_screen', 'wristbandScan'),
    ('quick_action', 'qa_handovers'), ('quick_action', 'qa_scan'), ('quick_action', 'qa_verify'),
    ('home_section', 's_handover'));

UPDATE platform.workspace_item SET roles = array_remove(roles, 'clinician') WHERE kind = 'mobile_screen' AND item_key = 'billing';

INSERT INTO platform.workspace_item (kind, item_key, services, roles, route, sort_order) VALUES
    ('home_section', 's_wardPatients', '{inpatient}', '{ward_nurse}', '/(staff)/emar', 26),
    ('home_section', 's_news2Due', '{inpatient}', '{ward_nurse}', '/(staff)/(tabs)/patients', 27),
    ('home_section', 's_highAlertMeds', '{inpatient}', '{ward_nurse}', '/(staff)/emar', 28),
    ('home_section', 's_wardTasks', '{}', '{ward_nurse}', '/(staff)/(tabs)/tasks', 29)
ON CONFLICT (kind, item_key) DO NOTHING;

UPDATE platform.workspace_profile
   SET home_order = home_order || '{"ward_nurse": ["s_wardPatients", "s_news2Due", "s_highAlertMeds", "s_handover", "s_wardTasks"]}'::jsonb
 WHERE facility_type IN ('hospital', 'health_centre', 'clinic');

UPDATE platform.workspace_meta SET catalogue_version = catalogue_version + 1;

ALTER TABLE platform.workspace_item FORCE ROW LEVEL SECURITY;
ALTER TABLE platform.workspace_profile FORCE ROW LEVEL SECURITY;
ALTER TABLE platform.workspace_meta FORCE ROW LEVEL SECURITY;
