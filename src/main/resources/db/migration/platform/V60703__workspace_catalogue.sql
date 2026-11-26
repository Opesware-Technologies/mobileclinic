-- Workspace catalogue (DATA, not code): what each SERVICE shows, and what each facility TYPE pre-selects. Read by GET /api/v1/platform/workspace, which
-- intersects (common services + the facility's enabled services) with the caller's roles. It only drives what is SHOWN; it never blocks an API call.
-- Global reference data (no tenant rows): readable by any tenant-bound session and by the control-plane role, written only by migrations
-- (tenant-specific changes go to platform.workspace_override, V60704). Bump catalogue_version in workspace_meta whenever a later migration changes it
-- (it feeds the ETag).

CREATE TABLE platform.workspace_meta (
    singleton         boolean PRIMARY KEY DEFAULT true CHECK (singleton),
    catalogue_version int     NOT NULL CHECK (catalogue_version > 0)
);
INSERT INTO platform.workspace_meta (singleton, catalogue_version) VALUES (true, 1);

-- One row per service. common = always on (never stored on a facility). modules = api.<module> switches the service relates to (informational for
-- clients; the flags themselves stay the enforcement). web_screens = web tab ids (src/navigation/tabs.ts) the service shows.
CREATE TABLE platform.workspace_service (
    service_key  varchar(40)  PRIMARY KEY CHECK (service_key ~ '^[a-z][a-z0-9_]{1,39}$'),
    is_common    boolean      NOT NULL,
    sort_order   int          NOT NULL,
    label_en     varchar(80)  NOT NULL,
    label_fr     varchar(80)  NOT NULL,
    modules      text[]       NOT NULL DEFAULT '{}',
    web_screens  text[]       NOT NULL DEFAULT '{}'
);

-- Mobile screens / work queues / home sections / quick actions. services = ANY-OF (empty = common, always shown). roles = staff roles that may see the
-- item (mirrors the server role sets of the endpoints behind it, mobile/src/auth/roles.ts SCREEN_ROLES); empty = every staff role.
CREATE TABLE platform.workspace_item (
    kind        varchar(20)  NOT NULL CHECK (kind IN ('mobile_screen', 'mobile_queue', 'home_section', 'quick_action')),
    item_key    varchar(60)  NOT NULL CHECK (item_key ~ '^[A-Za-z][A-Za-z0-9_]{1,59}$'),
    services    text[]       NOT NULL DEFAULT '{}',
    roles       text[]       NOT NULL DEFAULT '{}',
    route       varchar(120),
    sort_order  int          NOT NULL,
    PRIMARY KEY (kind, item_key)
);

-- Defaults per facility type: the services pre-selected at onboarding, extra web screens of that type (its own dashboard), landing tab per role and
-- home-section order per role (role -> [item_key]).
CREATE TABLE platform.workspace_profile (
    facility_type     varchar(30)  PRIMARY KEY CHECK (facility_type IN ('hospital', 'health_centre', 'clinic', 'pharmacy', 'laboratory', 'imaging_centre', 'diagnostic_centre')),
    label_en          varchar(80)  NOT NULL,
    label_fr          varchar(80)  NOT NULL,
    default_services  text[]       NOT NULL,
    extra_web_screens text[]       NOT NULL DEFAULT '{}',
    landing           jsonb        NOT NULL DEFAULT '{}'::jsonb CHECK (jsonb_typeof(landing) = 'object'),
    home_order        jsonb        NOT NULL DEFAULT '{}'::jsonb CHECK (jsonb_typeof(home_order) = 'object')
);

DO $$
DECLARE t text;
BEGIN
    FOREACH t IN ARRAY ARRAY['workspace_meta', 'workspace_service', 'workspace_item', 'workspace_profile'] LOOP
        EXECUTE format('ALTER TABLE platform.%I ENABLE ROW LEVEL SECURITY', t);
        EXECUTE format('ALTER TABLE platform.%I FORCE ROW LEVEL SECURITY', t);
        -- read-only reference data: any tenant-bound session (opes_app) or the control-plane role; no write grant to either
        EXECUTE format('CREATE POLICY workspace_catalogue_read ON platform.%I AS PERMISSIVE FOR SELECT USING (platform.current_tenant_id() IS NOT NULL OR current_user = ''opes_platform_admin'')', t);
        EXECUTE format('GRANT SELECT ON platform.%I TO opes_app, opes_platform_admin', t);
    END LOOP;
END $$;

-- Seed (owner-approved defaults; mirrors src/platform/facilityTypes.ts and mobile/src/auth/roles.ts so nothing drifts). FORCE binds the owner; lift it for
-- the seed only, in this transaction.
ALTER TABLE platform.workspace_service NO FORCE ROW LEVEL SECURITY;
ALTER TABLE platform.workspace_item NO FORCE ROW LEVEL SECURITY;
ALTER TABLE platform.workspace_profile NO FORCE ROW LEVEL SECURITY;

INSERT INTO platform.workspace_service (service_key, is_common, sort_order, label_en, label_fr, modules, web_screens) VALUES
    -- always on
    ('patient_directory', true, 10, 'Patients and customers', 'Patients et clients', '{patient_access}', '{directory,patient-portal}'),
    ('staff_hr', true, 11, 'Staff, HR, payroll and shifts', 'Personnel, RH, paie et gardes', '{workforce}',
        '{dash-hr,hr-management,payroll,payroll-approval,salaries-setup,scheduling,user-memberships,rbac}'),
    ('billing', true, 12, 'Billing and payments', 'Facturation et paiements', '{revenue_cycle}',
        '{dash-cashier,dash-accountant,desk-cashier,billing,insurance,money-controls,catalogue,prices-setup,pricing-ledger}'),
    ('health_chats', true, 13, 'Health Chats', 'Discussions santé', '{patient_engagement}', '{comm,alerts}'),
    ('settings', true, 14, 'Settings', 'Paramètres', '{platform,governance}',
        '{dash-admin,admin-hub,facility-settings,approvals,rule-policies,templates,standards,system,sync,sync-review,data-import,go-live,api-access,gateway,scheduling-desk}'),
    ('reports', true, 15, 'Reports', 'Rapports', '{analytics_ai}', '{reports}'),
    ('notifications', true, 16, 'Notifications', 'Notifications', '{}', '{}'),
    ('profile', true, 17, 'My profile', 'Mon profil', '{}', '{}'),
    -- chosen at onboarding (pre-selected by the facility type)
    ('consultation', false, 20, 'Consultation (outpatients)', 'Consultation (externes)', '{outpatient_clinical}', '{dash-clinician,consult,followups,desk-doctor,clinics,facility}'),
    ('triage', false, 21, 'Triage', 'Triage', '{outpatient_clinical}', '{dash-nurse,triage,intake,desk-triage}'),
    ('emergency', false, 22, 'Emergency', 'Urgences', '{outpatient_clinical}', '{}'),
    ('pharmacy_dispensing', false, 23, 'Pharmacy: dispensing, sales, stock, e-prescriptions and refills', 'Pharmacie : dispensation, ventes, stock, e-ordonnances et renouvellements',
        '{orders_medication}', '{dash-pharmacist,desk-pharmacy,ordering-desk,pharmacy,pharmacy-data-engine}'),
    ('laboratory', false, 24, 'Laboratory', 'Laboratoire', '{diagnostics}', '{dash-lab,desk-lab,lab}'),
    ('imaging', false, 25, 'Imaging', 'Imagerie', '{diagnostics}', '{desk-imaging,radiology}'),
    ('inpatient', false, 26, 'Inpatients: wards, beds and eMAR', 'Hospitalisation : services, lits et eMAR', '{inpatient_acute}', '{ipd,desk-admission}'),
    ('theatre', false, 27, 'Theatre', 'Bloc opératoire', '{inpatient_acute}', '{}'),
    ('maternity', false, 28, 'Maternity', 'Maternité', '{specialties}', '{}'),
    ('immunisation', false, 29, 'Immunisation', 'Vaccination', '{public_health}', '{}'),
    ('care_plans', false, 30, 'Care plans', 'Plans de soins', '{care_plans}', '{}'),
    ('telehealth', false, 31, 'Telehealth', 'Télésanté', '{telehealth}', '{telehealth}'),
    ('community_outreach', false, 32, 'Community outreach', 'Activités communautaires', '{chw_mobile,public_health}', '{}');

-- Mobile screens (ScreenId of mobile/src/auth/roles.ts; roles = the SCREEN_ROLES of the endpoints each screen calls, plus pharmacy_assistant where it works).
INSERT INTO platform.workspace_item (kind, item_key, services, roles, route, sort_order) VALUES
    ('mobile_screen', 'dashboard', '{}', '{}', NULL, 1),
    ('mobile_screen', 'roleDashboard', '{}', '{admin,clinician,triage_nurse,pharmacist,lab_technician}', NULL, 2),
    ('mobile_screen', 'patients', '{}', '{saas_admin,admin,clinician}', NULL, 3),
    ('mobile_screen', 'patientRegister', '{}', '{admin,clinician}', NULL, 4),
    ('mobile_screen', 'patientDetail', '{}', '{saas_admin,admin,clinician}', NULL, 5),
    ('mobile_screen', 'patientLookup', '{}', '{admin,clinician,triage_nurse,pharmacist,lab_technician,radiographer}', NULL, 6),
    ('mobile_screen', 'patientBanner', '{}', '{admin,clinician,triage_nurse,pharmacist,lab_technician}', NULL, 7),
    ('mobile_screen', 'worklist', '{}', '{saas_admin,admin,clinician,triage_nurse,pharmacist,pharmacy_assistant,cashier,lab_technician,radiographer}', NULL, 8),
    ('mobile_screen', 'notifications', '{}', '{admin}', NULL, 9),
    ('mobile_screen', 'myNotifications', '{}', '{admin,clinician,triage_nurse,pharmacist,pharmacy_assistant,cashier,lab_technician,radiographer}', NULL, 10),
    ('mobile_screen', 'pushDevices', '{}', '{admin,clinician,triage_nurse,pharmacist,pharmacy_assistant,lab_technician,cashier,radiographer}', NULL, 11),
    ('mobile_screen', 'verifyDocument', '{}', '{admin,clinician,triage_nurse,pharmacist,pharmacy_assistant,cashier,lab_technician,radiographer}', NULL, 12),
    ('mobile_screen', 'billing', '{}', '{saas_admin,admin,clinician,cashier,accountant}', NULL, 13),
    -- achievements: GET /workforce/my-achievements (self only, every staff role). nfcTap / nfcWrite: HealthIdTagsController (resolve = banner READ roles, issue = wristband ISSUE roles)
    ('mobile_screen', 'achievements', '{}', '{}', NULL, 14),
    ('mobile_screen', 'nfcTap', '{}', '{admin,clinician,triage_nurse,pharmacist,lab_technician}', NULL, 15),
    ('mobile_screen', 'nfcWrite', '{}', '{admin,clinician,triage_nurse}', NULL, 16),
    ('mobile_screen', 'queue', '{consultation,triage,emergency}', '{admin,clinician,triage_nurse}', NULL, 20),
    ('mobile_screen', 'triage', '{triage,emergency}', '{clinician,triage_nurse}', NULL, 21),
    ('mobile_screen', 'encounter', '{consultation,emergency,inpatient}', '{saas_admin,admin,clinician}', NULL, 22),
    ('mobile_screen', 'inbox', '{consultation,inpatient,emergency}', '{admin,clinician}', NULL, 23),
    ('mobile_screen', 'resultAck', '{consultation,inpatient,emergency}', '{clinician}', NULL, 24),
    ('mobile_screen', 'progressNotes', '{consultation,inpatient,emergency}', '{clinician,triage_nurse}', NULL, 25),
    ('mobile_screen', 'progressNoteWrite', '{consultation,inpatient,emergency}', '{clinician}', NULL, 26),
    ('mobile_screen', 'precautionWrite', '{consultation,triage,inpatient,emergency}', '{clinician,triage_nurse}', NULL, 27),
    ('mobile_screen', 'handover', '{inpatient,emergency,maternity}', '{clinician,triage_nurse}', NULL, 28),
    ('mobile_screen', 'emar', '{inpatient}', '{admin,clinician,triage_nurse}', NULL, 29),
    ('mobile_screen', 'wristbandIssue', '{inpatient,emergency,maternity}', '{admin,clinician,triage_nurse}', NULL, 30),
    ('mobile_screen', 'wristbandScan', '{inpatient,emergency,maternity,laboratory}', '{admin,clinician,triage_nurse,pharmacist,lab_technician}', NULL, 31),
    ('mobile_screen', 'labWorklist', '{laboratory}', '{saas_admin,admin,clinician,lab_technician}', NULL, 32),
    ('mobile_screen', 'pharmacyQueue', '{pharmacy_dispensing}', '{admin,clinician,pharmacist,pharmacy_assistant}', NULL, 33),
    -- work queues (workQueuesFor)
    ('mobile_queue', 'triage', '{triage,emergency}', '{triage_nurse,admin}', '/(staff)/worklist/triage', 1),
    ('mobile_queue', 'doctor', '{consultation,emergency,inpatient}', '{clinician,admin}', '/(staff)/worklist/doctor', 2),
    ('mobile_queue', 'pharmacy', '{pharmacy_dispensing}', '{pharmacist,pharmacy_assistant,admin}', '/(staff)/worklist/pharmacy', 3),
    ('mobile_queue', 'lab', '{laboratory}', '{lab_technician,admin}', '/(staff)/worklist/lab', 4),
    ('mobile_queue', 'imaging', '{imaging}', '{radiographer,admin}', '/(staff)/worklist/imaging', 5),
    ('mobile_queue', 'admission', '{inpatient}', '{triage_nurse,admin}', '/(staff)/worklist/admission', 6),
    ('mobile_queue', 'cashier', '{}', '{cashier,admin}', '/(staff)/worklist/cashier', 7),
    -- home sections (mobile/src/home/plan.ts PLAN ids), default order = sort_order
    ('home_section', 's_criticalResults', '{consultation,inpatient,emergency}', '{clinician,admin}', '/(staff)/lab', 10),
    ('home_section', 's_deteriorating', '{triage,inpatient,emergency}', '{clinician}', '/(staff)/queue', 11),
    ('home_section', 's_myPatients', '{consultation,inpatient,emergency}', '{clinician}', '/(staff)/worklist/doctor', 12),
    ('home_section', 's_urgentChats', '{}', '{clinician}', '/(staff)/notifications', 13),
    ('home_section', 's_todayClinic', '{consultation}', '{clinician}', '/(staff)/queue', 14),
    ('home_section', 's_toSign', '{consultation,inpatient,emergency}', '{clinician}', '/(staff)/(tabs)/inbox', 15),
    ('home_section', 's_handover', '{inpatient,emergency,maternity}', '{clinician}', '/(staff)/handovers', 16),
    ('home_section', 's_queueAcuity', '{triage,emergency,consultation}', '{triage_nurse}', '/(staff)/queue', 20),
    ('home_section', 's_breaches', '{triage,emergency}', '{triage_nurse}', '/(staff)/queue', 21),
    ('home_section', 's_redFlags', '{triage,emergency,inpatient}', '{triage_nurse}', '/(staff)/queue', 22),
    ('home_section', 's_vitalsDue', '{triage,inpatient}', '{triage_nurse}', '/(staff)/worklist/triage', 23),
    ('home_section', 's_dosesOverdue', '{inpatient}', '{triage_nurse}', '/(staff)/emar', 24),
    ('home_section', 's_dosesDue', '{inpatient}', '{triage_nurse}', '/(staff)/emar', 25),
    ('home_section', 's_verifyStat', '{pharmacy_dispensing}', '{pharmacist}', '/(staff)/pharmacy', 30),
    ('home_section', 's_dispense', '{pharmacy_dispensing}', '{pharmacist,pharmacy_assistant}', '/(staff)/pharmacy', 31),
    ('home_section', 's_counterSales', '{pharmacy_dispensing}', '{pharmacy_assistant}', '/(staff)/worklist/pharmacy', 32),
    ('home_section', 's_criticalToPhone', '{laboratory}', '{lab_technician}', '/(staff)/lab', 40),
    ('home_section', 's_statSamples', '{laboratory}', '{lab_technician}', '/(staff)/lab', 41),
    ('home_section', 's_collect', '{laboratory}', '{lab_technician}', '/(staff)/lab', 42),
    ('home_section', 's_inProgress', '{laboratory}', '{lab_technician}', '/(staff)/lab', 43),
    ('home_section', 's_toRelease', '{laboratory}', '{lab_technician}', '/(staff)/worklist/lab', 44),
    ('home_section', 's_urgentStudies', '{imaging}', '{radiographer}', '/(staff)/worklist/imaging', 50),
    ('home_section', 's_pendingPayments', '{}', '{cashier}', '/(staff)/worklist/cashier', 60),
    ('home_section', 's_operational', '{}', '{admin}', '/(staff)/(tabs)/tasks', 70),
    ('home_section', 's_approvals', '{}', '{admin}', '/(staff)/shifts/swaps', 71),
    -- quick actions (the "Me" menu and home shortcuts)
    ('quick_action', 'qa_shifts', '{}', '{}', '/(staff)/shifts', 1),
    ('quick_action', 'qa_handovers', '{inpatient,emergency,maternity}', '{clinician,triage_nurse}', '/(staff)/handovers', 2),
    ('quick_action', 'qa_register', '{}', '{admin,clinician}', '/(staff)/register', 3),
    ('quick_action', 'qa_scan', '{inpatient,emergency,maternity,laboratory}', '{admin,clinician,triage_nurse,pharmacist,lab_technician}', '/(staff)/scan', 4),
    ('quick_action', 'qa_verify', '{}', '{admin,clinician,triage_nurse,pharmacist,pharmacy_assistant,cashier,lab_technician,radiographer}', '/verify', 5),
    ('quick_action', 'qa_pharmacy', '{pharmacy_dispensing}', '{admin,pharmacist,pharmacy_assistant}', '/(staff)/pharmacy', 6),
    ('quick_action', 'qa_lab', '{laboratory}', '{admin,clinician,lab_technician}', '/(staff)/lab', 7);

INSERT INTO platform.workspace_profile (facility_type, label_en, label_fr, default_services, extra_web_screens, landing, home_order) VALUES
    ('hospital', 'Hospital', 'Hôpital',
        '{consultation,triage,emergency,pharmacy_dispensing,laboratory,imaging,inpatient,theatre,maternity,immunisation,care_plans,telehealth,community_outreach}', '{}', '{}', '{}'),
    ('health_centre', 'Health centre', 'Centre de santé',
        '{consultation,triage,pharmacy_dispensing,laboratory,maternity,immunisation,care_plans,community_outreach}', '{}', '{}', '{}'),
    ('clinic', 'Clinic', 'Clinique', '{consultation,triage,laboratory,care_plans,telehealth}', '{}', '{}',
        '{"clinician": ["s_criticalResults", "s_todayClinic", "s_toSign", "s_myPatients", "s_urgentChats"]}'),
    ('pharmacy', 'Pharmacy', 'Pharmacie', '{pharmacy_dispensing}', '{dash-pharmacy}', '{"admin": "dash-pharmacy", "pharmacist": "desk-pharmacy"}',
        '{"pharmacist": ["s_dispense", "s_verifyStat"]}'),
    ('laboratory', 'Laboratory', 'Laboratoire', '{laboratory}', '{dash-laboratory}', '{"admin": "dash-laboratory"}', '{}'),
    ('imaging_centre', 'Imaging centre', 'Centre d’imagerie', '{imaging}', '{dash-imaging}', '{"admin": "dash-imaging", "clinician": "radiology"}', '{}'),
    ('diagnostic_centre', 'Diagnostic centre', 'Centre de diagnostic', '{laboratory,imaging}', '{dash-laboratory,dash-imaging}',
        '{"admin": "dash-laboratory", "clinician": "radiology"}', '{}');

ALTER TABLE platform.workspace_service FORCE ROW LEVEL SECURITY;
ALTER TABLE platform.workspace_item FORCE ROW LEVEL SECURITY;
ALTER TABLE platform.workspace_profile FORCE ROW LEVEL SECURITY;
