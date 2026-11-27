/**
 * Pins the screen -> module-flag map against the server's flag checks (main): a screen whose controller checks api.mobile_practitioner
 * must map to 'practitioner', otherwise switching that flag off would show the screen and fail with 404s (or hide it wrongly).
 */
import { FEATURE_MODULES, moduleOfPath } from '../src/api/capabilities';
import { SCREEN_FEATURE } from '../src/auth/roles';

describe('SCREEN_FEATURE matches the server flag checks', () => {
  it('pins every screen', () => {
    expect(SCREEN_FEATURE).toEqual({
      dashboard: null, verifyDocument: null, emergencyCodes: null,
      patients: 'patients', patientDetail: 'patients',                       // /patient-access/patients (module api.patient_access)
      patientRegister: 'practitioner',                                       // PatientDetailsController.register: api.mobile_practitioner
      queue: 'queue', triage: 'queue', encounter: 'encounters',              // /outpatient-clinical (module)
      emar: 'emar', labWorklist: 'lab', pharmacyQueue: 'worklist', worklist: 'worklist',
      inbox: 'inbox', notifications: 'staffNotifications', billing: 'billing',
      patientLookup: 'practitioner', patientBanner: 'practitioner', wristbandIssue: 'practitioner', wristbandScan: 'practitioner', // MobilePatientController
      resultAck: 'practitioner', roleDashboard: 'practitioner',              // PractitionerController
      myNotifications: 'practitioner', pushDevices: 'practitioner',          // MyNotificationsController, PushDevicesController
      precautionWrite: 'practitioner', handover: 'practitioner', progressNotes: 'practitioner', progressNoteWrite: 'practitioner', // MobilePatient/MobileNotes
      handoff: 'practitioner', // HandoffController (api.mobile_practitioner)
      achievements: 'practitioner',                                          // MyAchievementsController
      nfcTap: 'practitioner', nfcWrite: 'practitioner',                      // HealthIdTagsController.gate
    });
    for (const f of Object.values(SCREEN_FEATURE)) if (f) expect(FEATURE_MODULES[f]).toBeDefined();
  });
  it('runtime learning attributes the practitioner-gated patient-access routes to mobile_practitioner', () => {
    expect(moduleOfPath('/api/v1/patient-access/registrations')).toBe('mobile_practitioner');
    expect(moduleOfPath('/api/v1/patient-access/health-id-tags/resolve')).toBe('mobile_practitioner');
    expect(moduleOfPath('/api/v1/patient-access/patients/p1/emergency-contacts')).toBe('mobile_practitioner');
    expect(moduleOfPath('/api/v1/patient-access/portal/patients/p1/emergency-contacts')).toBe('patient_access');
    expect(moduleOfPath('/api/v1/patient-access/patients')).toBe('patient_access');
  });
});
